"""Fit the synthetic optical proxy, freeze its graph and export conversion replay cases."""
import argparse
import csv
import hashlib
import json
import math
import os
from pathlib import Path

os.environ.setdefault("TF_CPP_MIN_LOG_LEVEL", "2")
import numpy as np
from PIL import Image
import tensorflow as tf
import yaml


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def grid(source, target):
    return ((2 * np.arange(target) + 1) * source) // (2 * target)


def image_inputs(path, spots):
    rgb = np.asarray(Image.open(path).convert("RGB"), dtype=np.int32)
    gray = ((77 * rgb[:,:,0] + 150 * rgb[:,:,1] + 29 * rgb[:,:,2] + 128) >> 8).astype(np.float32) / 255
    h, w = gray.shape
    window = gray[np.ix_(grid(h,448), grid(w,448))][None,:,:,None]
    tiles, contrasts = [], []
    offsets = grid(128, 224) - 64
    y, x = np.ogrid[-45:46,-45:46]
    radius2 = x*x + y*y
    for cx, cy in spots:
        tiles.append(gray[np.ix_(cy + offsets, cx + offsets)])
        patch = gray[cy-45:cy+46,cx-45:cx+46]
        contrasts.append(max(0., float(patch[(radius2>=1600)&(radius2<=2025)].mean(dtype=np.float64)
                                       - patch[radius2<=900].mean(dtype=np.float64))))
    optical = [[t/c,1.] if c>0 else [0.,0.] for c,t in zip(contrasts[::2], contrasts[1::2])]
    return (window, np.stack(tiles)[:,:,:,None], np.array(optical, dtype=np.float32))


# Fixed lightweight visual descriptors. Training and the exported graph use the same TensorFlow ops.
def descriptors(window, tiles, optical):
    center = tf.reduce_mean(tiles[:,96:128:4,96:128:4,:], axis=(1,2,3))
    corner = tf.reduce_mean(tiles[:,8:40:4,8:40:4,:], axis=(1,2,3))
    dark = tf.reshape(corner-center, [2,2])
    context = tf.reduce_mean(window[:,8::28,8::28,:])
    return tf.stack([dark[:,0],dark[:,1],tf.clip_by_value(optical[:,0],0.,8.),
                     optical[:,1],tf.fill([2],context)], axis=1)


SIGNATURE = [tf.TensorSpec(shape,tf.float32,name) for shape,name in
             [([1,448,448,1],"window"),([4,224,224,1],"tiles"),([2,2],"optical")]]


def fit(x, y, present):
    x = tf.constant(x, dtype=tf.float32)
    target = tf.constant(y, dtype=tf.float32)
    valid = tf.constant(present, dtype=tf.bool)
    missing = tf.cast(~valid,tf.float32)
    weights = tf.Variable(tf.zeros([5,4]))
    bias = tf.Variable([0.1,0.5,1.,0.])
    optimizer = tf.keras.optimizers.Adam(0.03)
    pos_weight = float(np.count_nonzero(present) / np.count_nonzero(~present))

    @tf.function
    def step():
        with tf.GradientTape() as tape:
            pred = x @ weights + bias
            error = tf.boolean_mask(target[:,None]-pred[:,:3], valid)
            tau = tf.constant([.05,.50,.95])
            quant_loss = tf.reduce_mean(tf.maximum(tau*error,(tau-1)*error))
            qc_loss = tf.reduce_mean(tf.nn.weighted_cross_entropy_with_logits(
                labels=missing,logits=pred[:,3],pos_weight=pos_weight))
            loss = quant_loss + qc_loss
        optimizer.apply_gradients(zip(tape.gradient(loss,[weights,bias]),[weights,bias]))
    for _ in range(600):
        step()
    return weights.numpy(), bias.numpy()


def ordered(y):
    # Keep the learned median and enforce nonnegative, noncrossing endpoints.
    mid = tf.maximum(0., y[:,1])
    return tf.stack([tf.maximum(0.,tf.minimum(mid,y[:,0])),mid,tf.maximum(mid,y[:,2]),
                     tf.sigmoid(y[:,3])],axis=1)


def decisions(values):
    missing = values[:,3] >= .5
    codes = ["INV-C-ALL" if all(missing) else "INV-C1" if miss else None for miss in missing]
    bands = ["INVALID" if code else "LOW" if q < .25 else "MID" if q < .75 else "HIGH"
             for code,q in zip(codes,values[:,1])]
    return codes,bands


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("dataset", type=Path)
    ap.add_argument("output", type=Path)
    args = ap.parse_args()
    root = args.dataset / "dot_dataset"
    out = args.output
    out.mkdir(parents=True, exist_ok=True)
    layout = yaml.safe_load((root/"reference/layout.yaml").read_text())["spots"]
    spots = [[round(layout[s]["center_x"]),round(layout[s]["center_y"])]
             for s in ("left_C","left_T","right_C","right_T")]
    with (root/"file_manifest.csv").open() as f:
        manifest = {r["sample_id"]: r for r in csv.DictReader(f)}
    with (root/"annotations/all.csv").open() as f:
        rows = list(csv.DictReader(f))
    ids, hashes = set(), set()
    features, ratios, controls, splits = [], [], [], []
    for row in rows:
        key = row["sample_id"]
        item = manifest[key]
        path = root / row["image_path"]
        digest = sha(path)
        if key in ids or digest in hashes or digest != item["sha256"] or item["split"] != row["split"]:
            raise ValueError(f"Invalid split or image hash at {key}")
        ids.add(key)
        hashes.add(digest)
        features.extend(descriptors(*image_inputs(path,spots)).numpy())
        for side in ("left","right"):
            present = int(row[side+"_C_present"]) == 1
            controls.append(present)
            ratios.append(int(row[side+"_T_intensity"]) / int(row[side+"_C_intensity"])
                          if present and int(row[side+"_T_present"]) else 0.)
            splits.append(row["split"])
    x,y,c,split = map(np.asarray,[features,ratios,controls,splits])
    train = split=="train"
    if len(rows)!=500 or (sum(train),sum(split=="validation"),sum(split=="test"))!=(800,100,100):
        raise ValueError("Unexpected synthetic export")
    mean = x[train].mean(axis=0)
    scale = np.maximum(x[train].std(axis=0),0.01)
    weights,bias = fit((x[train]-mean)/scale,y[train],c[train])
    def predict(features):
        return ordered(((features-mean)/scale) @ tf.constant(weights) + bias)

    val = (split=="validation") & c
    v = predict(tf.constant(x[val])).numpy()
    scores = np.maximum(v[:,0]-y[val],y[val]-v[:,2])
    correction = np.float32(max(0.,np.sort(scores)[min(len(v),math.ceil(.9*(len(v)+1)))-1]))

    @tf.function(input_signature=SIGNATURE)
    def graph(window, tiles, optical):
        q = predict(descriptors(window, tiles, optical))
        return tf.stack([tf.maximum(0.,q[:,0]-correction),q[:,1],q[:,2]+correction,q[:,3]],axis=1)

    model = out/"synthetic-head.tflite"
    model.write_bytes(tf.lite.TFLiteConverter.from_concrete_functions([graph.get_concrete_function()]).convert())
    runner = tf.lite.Interpreter(model_path=str(model),num_threads=1)
    runner.allocate_tensors()
    inputs = runner.get_input_details()
    result_index = runner.get_output_details()[0]["index"]
    cases = []
    max_delta = 0.
    for row in rows:
        if row["split"]!="test" and row["sample_id"] not in {"D0080","D0493","D0382"}:
            continue
        arrays = image_inputs(root/row["image_path"],spots)
        ref = graph(*arrays).numpy()
        by_shape = {array.shape:array for array in arrays}
        for detail in inputs:
            runner.set_tensor(detail["index"],by_shape[tuple(detail["shape"])])
        runner.invoke()
        mobile = runner.get_tensor(result_index)
        delta = float(np.max(np.abs(mobile-ref)))
        max_delta = max(max_delta,delta)
        qc,bands = decisions(ref)
        if not np.isfinite(mobile).all() or delta>1e-4 or decisions(mobile)!=(qc,bands):
            raise ValueError("Conversion mismatch at " + row["sample_id"])
        cases.append(dict(id=row["sample_id"],split=row["split"],sha256=manifest[row["sample_id"]]["sha256"],
                          expected=ref.tolist(),qc=qc,bins=bands))
    output = dict(contract="synthetic-optical-head/1",model_sha256=sha(model),centers=spots,
                  tf_version=tf.__version__,train_images=400,validation_images=50,test_images=50,
                  validation_valid_lanes=int(val.sum()),interval_expansion=float(correction),
                  tf_tflite_max_abs=max_delta,cases=cases)
    (out/"golden.json").write_text(json.dumps(output,indent=2,allow_nan=False)+"\n")


if __name__=="__main__":
    main()
