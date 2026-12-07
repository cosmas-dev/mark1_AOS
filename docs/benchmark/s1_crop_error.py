"""Compare a full photo and its unscaled crop against an independent translation estimate."""
import argparse

import cv2 as cv
import numpy as np


def compare(frame, crop):
    if frame is None or crop is None or any(c > f for c, f in zip(crop.shape, frame.shape)):
        raise ValueError("Expected readable images with the crop inside the full photo")
    correlation = cv.matchTemplate(frame, crop, cv.TM_CCOEFF_NORMED)
    _, score, _, origin = cv.minMaxLoc(correlation)
    detector = cv.ORB_create(nfeatures=3500, nlevels=4)
    source, a = detector.detectAndCompute(crop, None)
    target, b = detector.detectAndCompute(frame, None)
    if len(source) < 2 or len(target) < 2:
        raise ValueError("Insufficient image features for matching")
    matcher = cv.BFMatcher(cv.NORM_HAMMING)
    reverse = matcher.knnMatch(b, a, k=2)
    distinct = {}
    for m, n in matcher.knnMatch(a, b, k=2):
        r, s = reverse[m.trainIdx]
        if m.distance < 0.75 * n.distance and r.distance < 0.75 * s.distance and r.trainIdx == m.queryIdx:
            distinct.setdefault(tuple(np.rint(source[m.queryIdx].pt)), m)

    if len(distinct) < 4:
        raise ValueError("Fewer than four distinct feature matches")
    xy = np.float32([source[m.queryIdx].pt for m in distinct.values()])
    uv = np.float32([target[m.trainIdx].pt for m in distinct.values()])
    transform, mask = cv.findHomography(xy, uv, cv.RANSAC, 2.5)
    if transform is None:
        raise ValueError("No consistent homography")
    height, width = crop.shape
    # Quadrants describe spatial coverage in this pair. No physical fiducials are annotated.
    quadrant = (xy[:, 0] >= width / 2).astype(int) + 2 * (xy[:, 1] >= height / 2)
    inliers = mask.ravel().astype(bool)
    corners = np.float32([[[0, 0], [width-1, 0], [width-1, height-1], [0, height-1]]])
    error = np.linalg.norm(cv.perspectiveTransform(corners, transform) - corners - origin, axis=2)
    print(f"OpenCV {cv.__version__}, origin {origin}, correlation {score:.6f}")
    print(f"distinct matches {len(xy)}, inliers TL TR BL BR {np.bincount(quadrant[inliers], minlength=4)}")
    print("corner errors TL TR BR BL (px)", error.round(3).ravel())


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("full_photo")
    parser.add_argument("crop")
    args = parser.parse_args()
    compare(cv.imread(args.full_photo, cv.IMREAD_GRAYSCALE), cv.imread(args.crop, cv.IMREAD_GRAYSCALE))
