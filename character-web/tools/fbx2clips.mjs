// Converts Mixamo FBX motion-capture clips (without skin) into compact retargeted clips for the VRM 1.0 normalized humanoid.
// Usage: node tools/fbx2clips.mjs <out.json> <name=file.fbx> ...
// Each bone track is resampled at 30 fps and stored as base64 int16 quaternions; hips travel is stored as a fraction of hips height.
import fs from 'node:fs';
import * as THREE from 'three';
import { FBXLoader } from 'three/examples/jsm/loaders/FBXLoader.js';

const MAP = {
  Hips: 'hips', Spine: 'spine', Spine1: 'chest', Spine2: 'upperChest', Neck: 'neck', Head: 'head',
  LeftShoulder: 'leftShoulder', LeftArm: 'leftUpperArm', LeftForeArm: 'leftLowerArm', LeftHand: 'leftHand',
  RightShoulder: 'rightShoulder', RightArm: 'rightUpperArm', RightForeArm: 'rightLowerArm', RightHand: 'rightHand',
  LeftUpLeg: 'leftUpperLeg', LeftLeg: 'leftLowerLeg', LeftFoot: 'leftFoot', LeftToeBase: 'leftToes',
  RightUpLeg: 'rightUpperLeg', RightLeg: 'rightLowerLeg', RightFoot: 'rightFoot', RightToeBase: 'rightToes'
};
for (const s of ['Left', 'Right']) {
  const L = s.toLowerCase();
  [['Thumb1', 'ThumbMetacarpal'], ['Thumb2', 'ThumbProximal'], ['Thumb3', 'ThumbDistal'],
   ['Index1', 'IndexProximal'], ['Index2', 'IndexIntermediate'], ['Index3', 'IndexDistal'],
   ['Middle1', 'MiddleProximal'], ['Middle2', 'MiddleIntermediate'], ['Middle3', 'MiddleDistal'],
   ['Ring1', 'RingProximal'], ['Ring2', 'RingIntermediate'], ['Ring3', 'RingDistal'],
   ['Pinky1', 'LittleProximal'], ['Pinky2', 'LittleIntermediate'], ['Pinky3', 'LittleDistal']]
    .forEach(([m, v]) => { MAP[s + 'Hand' + m] = L + v; });
}
const FPS = 30;
const [out, ...pairs] = process.argv.slice(2);
const loader = new FBXLoader();
const clips = {};
for (const p of pairs) {
  const [name, file] = p.split('=');
  const buf = fs.readFileSync(file);
  const root = loader.parse(buf.buffer.slice(buf.byteOffset, buf.byteOffset + buf.byteLength), '');
  root.updateMatrixWorld(true);
  const bones = {};
  root.traverse((o) => { if (o.isBone || /mixamorig/.test(o.name)) bones[o.name.replace(/^mixamorig:?/, '')] = o; });
  const clip = root.animations[0];
  if (!clip) { console.error('no animation in', file); continue; }
  const rest = {};
  for (const k in MAP) {
    const b = bones[k]; if (!b) continue;
    const qw = new THREE.Quaternion(); b.getWorldQuaternion(qw);
    const qp = new THREE.Quaternion(); if (b.parent) b.parent.getWorldQuaternion(qp);
    rest[k] = { inv: qw.clone().invert(), parent: qp };
  }
  const hipsRest = new THREE.Vector3(); bones.Hips.getWorldPosition(hipsRest);
  const hipsLocalRest = bones.Hips.position.clone();
  const dur = clip.duration, n = Math.max(2, Math.round(dur * FPS) + 1);
  const result = { d: +dur.toFixed(3), n, q: {}, h: null };
  for (const tr of clip.tracks) {
    const [rawName, prop] = tr.name.split('.');
    const k = rawName.replace(/^mixamorig:?/, '');
    if (prop === 'quaternion' && MAP[k] && rest[k]) {
      const it = tr.createInterpolant();
      const arr = new Int16Array(n * 4), q = new THREE.Quaternion(); let prev = null;
      for (let i = 0; i < n; i++) {
        const t = Math.min(dur, i / FPS); it.evaluate(t);
        q.fromArray(it.resultBuffer);
        q.premultiply(rest[k].parent).multiply(rest[k].inv).normalize();
        if (prev && q.dot(prev) < 0) { q.x = -q.x; q.y = -q.y; q.z = -q.z; q.w = -q.w; }
        prev = prev || new THREE.Quaternion(); prev.copy(q);
        arr[i * 4] = Math.round(q.x * 32767); arr[i * 4 + 1] = Math.round(q.y * 32767); arr[i * 4 + 2] = Math.round(q.z * 32767); arr[i * 4 + 3] = Math.round(q.w * 32767);
      }
      result.q[MAP[k]] = Buffer.from(arr.buffer).toString('base64');
    } else if (prop === 'position' && k === 'Hips') {
      const it = tr.createInterpolant(); const arr = new Int16Array(n * 3);
      const H = hipsRest.y || 1;
      for (let i = 0; i < n; i++) {
        it.evaluate(Math.min(dur, i / FPS));
        // travel relative to the first frame, as a fraction of hips height; x/z root motion is dropped so she stays in place
        const x = 0, z = 0, y = (it.resultBuffer[1] - tr.values[1]) / H;
        arr[i * 3] = Math.round(x * 8000); arr[i * 3 + 1] = Math.round(y * 8000); arr[i * 3 + 2] = Math.round(z * 8000);
      }
      result.h = Buffer.from(arr.buffer).toString('base64');
    }
  }
  clips[name] = result;
  console.error(name, 'dur', result.d, 'bones', Object.keys(result.q).length, 'bytes', JSON.stringify(result).length);
}
fs.writeFileSync(out, JSON.stringify(clips));
