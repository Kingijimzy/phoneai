"""Merges CC0 Quaternius UAL clips (already retargeted bone-local quaternions, int16) into the motion-director clip JSON.
Usage: python3 tools/npc2clips.py <clips.json> <bundle.json> ual_name=our_name ..."""
import sys, json, base64, numpy as np
MAP = {'Hips':'hips','Spine':'spine','Chest':'chest','Neck':'neck','Head':'head','Shoulder_L':'leftShoulder','UpperArm_L':'leftUpperArm','LowerArm_L':'leftLowerArm','Hand_L':'leftHand','Shoulder_R':'rightShoulder','UpperArm_R':'rightUpperArm','LowerArm_R':'rightLowerArm','Hand_R':'rightHand','UpperLeg_L':'leftUpperLeg','LowerLeg_L':'leftLowerLeg','Foot_L':'leftFoot','UpperLeg_R':'rightUpperLeg','LowerLeg_R':'rightLowerLeg','Foot_R':'rightFoot'}
out, bundle, *pairs = sys.argv[1:]
clips = json.load(open(out)); B = json.load(open(bundle)); ps = B['pscale']
for p in pairs:
    src, name = p.split('=')
    c = B['clips'][src]; n = c['frames']
    res = {'d': round(c['dur'] - (0 if not c['loop'] else 0), 4), 'n': n, 'q': {}, 'h': None}
    for b, data in c['q'].items():
        if b in MAP: res['q'][MAP[b]] = data
    if 'Hips' in c['p']:
        a = np.frombuffer(base64.b64decode(c['p']['Hips']), dtype=np.int16).reshape(n, 3).astype(float) / ps
        H = max(0.5, abs(a[0, 1]) if abs(a[0, 1]) > 0.3 else 0.95)
        arr = np.zeros((n, 3), dtype=np.int16); arr[:, 1] = np.round((a[:, 1] - a[0, 1]) / H * 8000)
        res['h'] = base64.b64encode(arr.tobytes()).decode()
    res['d'] = round((n - 1) / 30.0, 4)
    clips[name] = res; print(name, n, len(res['q']), file=sys.stderr)
json.dump(clips, open(out, 'w'))
