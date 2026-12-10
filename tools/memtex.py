"""membrane texture helpers: the pixel pattern (residual over a smooth base), filling, colour transfer"""
import numpy as np
from scipy import ndimage as nd

def smooth(c, a, r=3):
    """alpha-weighted box blur of colour c (H,W,3 float) over mask a"""
    w = nd.uniform_filter(a.astype(float), 2 * r + 1)
    out = np.stack([nd.uniform_filter(c[..., i] * a, 2 * r + 1) for i in range(3)], -1)
    return out / np.maximum(w, 1e-6)[..., None]

def residual(c, a, r=3):
    return (c - smooth(c, a, r)) * a[..., None]

def reflect_take(field, valid, want):
    """field values for pixels in want: own if valid, else mirrored through the nearest valid pixel (keeps the pattern going)"""
    out = field.copy()
    if not valid.any(): return out * 0
    d, (iy, ix) = nd.distance_transform_edt(~valid, return_indices=True)
    H, W = valid.shape
    ys, xs = np.nonzero(want & ~valid)
    qy, qx = iy[ys, xs], ix[ys, xs]
    ry, rx = np.clip(2 * qy - ys, 0, H - 1), np.clip(2 * qx - xs, 0, W - 1)
    ok = valid[ry, rx]
    out[ys, xs] = np.where(ok[:, None], field[ry, rx], field[qy, qx])
    return out

def nearest_take(field, valid, want):
    out = field.copy()
    if not valid.any(): return out
    d, (iy, ix) = nd.distance_transform_edt(~valid, return_indices=True)
    ys, xs = np.nonzero(want & ~valid)
    out[ys, xs] = field[iy[ys, xs], ix[ys, xs]]
    return out

def fit_affine(src, dst):
    """least squares dst = [src,1] @ M  (N,3)->(N,3)"""
    X = np.hstack([src, np.ones((len(src), 1))])
    M, *_ = np.linalg.lstsq(X, dst, rcond=None)
    return M

def apply_affine(M, c):
    sh = c.shape; X = np.hstack([c.reshape(-1, 3), np.ones((c.size // 3, 1))])
    return (X @ M).reshape(sh)

def pattern_tile(img, rect, r=3):
    """the checker pattern of one membrane face, holes filled by mirroring, to tile over other faces"""
    x0, y0, x1, y1 = rect; o = img[y0:y1, x0:x1].astype(float); a = o[..., 3] > 0
    res = residual(o[..., :3], a, r)
    core = nd.binary_erosion(a, iterations=3)
    return reflect_take(res, core, np.ones_like(a))

def tile_at(tile, shape):
    th, tw = tile.shape[:2]; H, W = shape
    yy, xx = np.mgrid[0:H, 0:W]
    return tile[yy % th, xx % tw]

def clean_base(o, a, size=9, r=3):
    """the smooth colour of a face without its dark marks: grey closing (fills dark streaks), then a blur"""
    c = o[..., :3].astype(float).copy()
    filled = nearest_take(c, a, np.ones_like(a))          # so the edges do not pull dark from outside
    cl = np.stack([nd.grey_closing(filled[..., i], size=(size, size)) for i in range(3)], -1)
    return smooth(cl, a, r)
