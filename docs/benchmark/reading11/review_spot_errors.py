"""Reconcile the frozen full-explanation runs with synthetic spot annotations and pixel measurements."""
import argparse
import csv
import hashlib
import json
import math
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont


def records(path):
    return [json.loads(line) for line in path.read_text().splitlines()]


def contrast(gray, center):
    x, y = center
    delta = np.arange(-45, 46)
    r2 = delta[:, None] ** 2 + delta[None, :] ** 2
    patch = gray[y-45:y+46, x-45:x+46]
    return float(patch[(1600 <= r2) & (r2 <= 2025)].mean(dtype=np.float64)
                 - patch[r2 <= 900].mean(dtype=np.float64))


def review(root, manifest, artifacts, output):
    inputs = {r['id']: r for r in records(manifest)}
    with (root/'annotations/all.csv').open() as stream:
        labels = {r['sample_id']: r for r in csv.DictReader(stream)}
    rows = []
    for split, name in [('validation', 'gemma-explain-full'), ('test', 'gemma-explain-test')]:
        folder = artifacts/name
        android = folder/('adapted-android' if split=='validation' else 'android')/'scores.json'
        scores = json.loads(android.read_text())
        rawfile = folder/'adapted.jsonl'
        assert scores['raw_file_sha256'] == hashlib.sha256(rawfile.read_bytes()).hexdigest()
        outputs = records(rawfile)
        assert [r['id'] for r in outputs] == [i for i,r in inputs.items() if r['split']==split]
        for item in outputs:
            key = item['id']
            source, label = inputs[key], labels[key]
            assert item['sha256']==source['sha256'] and label['split']==split
            if source['qc_hold']:
                assert item['status']=='QC_HOLD'
                continue
            path = root/source['image']
            assert hashlib.sha256(path.read_bytes()).hexdigest()==source['sha256']
            rgb = np.asarray(Image.open(path).convert('RGB'), dtype=np.int32)
            gray = ((77*rgb[:,:,0]+150*rgb[:,:,1]+29*rgb[:,:,2]+128)>>8).astype(np.float32)/255
            prediction = {l['lane']:l['note_code'] for l in json.loads(item['raw'])['lanes']}
            for i,(lane,side) in enumerate([('L1','left'),('L2','right')]):
                prefix = side+'_T_'
                present = int(label[prefix+'present'])
                expected = 'T_SPOT_RETAINED' if present else 'T_SPOT_REDUCED'
                assert source['target'][lane]==expected
                center = source['centers'][2*i+1]
                c = contrast(gray,source['centers'][2*i])
                t = contrast(gray,center)
                m = source['measurements'][lane]
                assert c>0 and abs(max(0,t)/c-m['optical_tc'])<1e-5
                offset = math.dist(center,[float(label[prefix+'center_'+axis]) for axis in 'xy']) if present else None
                rows.append(dict(id=key,split=split,lane=lane,present=present,correct=prediction[lane]==expected,
                                 prediction=prediction[lane],android=scores['scores'][key],
                                 intensity=int(label[prefix+'intensity']),category=label[prefix+'category'],
                                 t_signed=t,c_signed=c,optical_tc=m['optical_tc'],p50=m['quantiles'][1],
                                 offset_px=offset))
    output.mkdir(parents=True,exist_ok=True)
    with (output/'lanes.csv').open('w',newline='') as stream:
        writer=csv.DictWriter(stream,fieldnames=rows[0].keys())
        writer.writeheader()
        writer.writerows(rows)
    bad=[r for r in rows if not r['correct']]
    assert len(bad)==3
    # Native 128 px crops at the model's fixed T center; no contrast adjustment.
    sheet=Image.new('RGB',(660,50+len(bad)*175),'#f6f6f4')
    draw=ImageDraw.Draw(sheet)
    font=ImageFont.truetype('Arial.ttf',16)
    draw.text((18,12),'Error / T crop',fill='black',font=font)
    draw.text((335,12),'Matched correct / T crop',fill='black',font=font)
    for idx,error in enumerate(bad):
        pool=[r for r in rows if r['correct'] and r['present'] and
              (r['split'],r['lane'])==(error['split'],error['lane'])]
        other=min(pool,key=lambda r:(abs(error['intensity']-r['intensity']),r['id']))
        for x,r in [(18,error),(335,other)]:
            y=48+idx*175
            case=inputs[r['id']]
            cx,cy=case['centers'][1 if r['lane']=='L1' else 3]
            with Image.open(root/case['image']) as img:
                sheet.paste(img.convert('RGB').crop((cx-64,cy-64,cx+64,cy+64)),(x,y))
            draw.text((x+138,y+38),r['id']+' '+r['lane'],fill='black',font=font)
            draw.text((x+138,y+67),'intensity '+str(r['intensity']),fill='black',font=font)
            draw.text((x+138,y+95),f"T/C {r['optical_tc']:.3f}",fill='black',font=font)
        print(error['id'],other['id'])
    sheet.save(output/'comparison.png')


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    for name in ('root','manifest','artifacts','output'):
        parser.add_argument(name,type=Path)
    review(**vars(parser.parse_args()))
