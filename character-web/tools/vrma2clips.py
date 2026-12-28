"""Converts VRMA (VRM Animation) clips into the same compact clip JSON the motion director reads.
Usage: python3 tools/vrma2clips.py <clips.json to merge into> name=file.vrma ...   (VRMA is already in the VRM normalized frame: no retarget)."""
import sys, json, struct, base64, math
import numpy as np
FPS = 30
def read_glb(path):
    b = open(path, 'rb').read()
    jl = struct.unpack('<I', b[12:16])[0]; j = json.loads(b[20:20 + jl]); off = 20 + jl
    cl = struct.unpack('<I', b[off:off + 4])[0]; bin_ = b[off + 8:off + 8 + cl]
    return j, bin_
def acc(j, bin_, i):
    a = j['accessors'][i]; bv = j['bufferViews'][a['bufferView']]
    n = {'SCALAR': 1, 'VEC3': 3, 'VEC4': 4}[a['type']]
    o = bv.get('byteOffset', 0) + a.get('byteOffset', 0)
    return np.frombuffer(bin_, dtype=np.float32, count=a['count'] * n, offset=o).reshape(a['count'], n)
def slerp(a, b, t):
    d = float(np.dot(a, b))
    if d < 0: b = -b; d = -d
    if d > 0.9995: r = a + t * (b - a); return r / np.linalg.norm(r)
    th = math.acos(d); return (math.sin((1 - t) * th) * a + math.sin(t * th) * b) / math.sin(th)
out_path, *pairs = sys.argv[1:]
try: clips = json.load(open(out_path))
except Exception: clips = {}
for p in pairs:
    name, file = p.split('=')
    j, bin_ = read_glb(file)
    ext = j['extensions']['VRMC_vrm_animation']; hb = ext['humanoid']['humanBones']
    node2bone = {v['node']: k for k, v in hb.items()}
    res = {'q': {}, 'h': None}; dur = 0
    tracks = []
    for ch in j['animations'][0]['channels']:
        s = j['animations'][0]['samplers'][ch['sampler']]; node = ch['target']['node']; path = ch['target']['path']
        if node not in node2bone: continue
        t = acc(j, bin_, s['input'])[:, 0]; v = acc(j, bin_, s['output'])
        dur = max(dur, float(t[-1])); tracks.append((node2bone[node], path, t, v))
    n = max(2, round(dur * FPS) + 1)
    for bone, path, t, v in tracks:
        if path == 'rotation':
            arr = np.zeros((n, 4), dtype=np.int16); prev = None
            for i in range(n):
                tt = min(dur, i / FPS); k = int(np.searchsorted(t, tt, side='right') - 1); k = max(0, min(len(t) - 1, k)); k2 = min(len(t) - 1, k + 1)
                f = 0 if k2 == k else (tt - t[k]) / (t[k2] - t[k])
                q = slerp(v[k], v[k2], f) if k2 != k else v[k].copy()
                if prev is not None and np.dot(q, prev) < 0: q = -q
                prev = q; arr[i] = np.round(q * 32767)
            res['q'][bone] = base64.b64encode(arr.tobytes()).decode()
        elif path == 'translation' and bone == 'hips':
            y = np.interp(np.minimum(dur, np.arange(n) / FPS), t, v[:, 1]); H = max(0.5, float(v[0, 1]))
            arr = np.zeros((n, 3), dtype=np.int16); arr[:, 1] = np.round((y - y[0]) / H * 8000)
            res['h'] = base64.b64encode(arr.tobytes()).decode()
    res['d'] = round(dur, 3); res['n'] = n
    clips[name] = res; print(name, dur, len(res['q']), file=sys.stderr)
json.dump(clips, open(out_path, 'w'))
