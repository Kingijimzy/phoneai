// Real motion capture (Mixamo, retargeted offline by tools/fbx2clips.mjs) played by a motion director.
// The director never loops one clip: it hops between segments of the clips that fit her state (random start, speed and length),
// crossfading every hop, so the same capture never visibly repeats. Her mind picks the category; the capture supplies the body.
import * as THREE from 'three';
import CLIPS from '../motions/clips.json';

const FPS = 30;
const b64 = (s) => { const bin = atob(s), u = new Uint8Array(bin.length); for (let i = 0; i < bin.length; i++) u[i] = bin.charCodeAt(i); return new Int16Array(u.buffer); };
const LIB = {};
for (const name in CLIPS) {
  const c = CLIPS[name], q = {};
  for (const bone in c.q) q[bone] = b64(c.q[bone]);
  LIB[name] = { d: c.d, n: c.n, q, h: c.h ? b64(c.h) : null };
}
const SOFT = new Set(['head', 'neck', 'spine', 'chest', 'upperChest']);
const _a = new THREE.Quaternion(), _b = new THREE.Quaternion();
const rnd = (a, b) => a + Math.random() * (b - a);
const tm = (s) => s.t % s.c.d; // every clip here loops seamlessly (end pose == start pose), so a segment is whole repeats of it

function sample(clip, t, bone, out) {
  const arr = clip.q[bone]; if (!arr) return false;
  const f = Math.min(clip.n - 1, Math.max(0, t * FPS)), i = Math.floor(f), j = Math.min(clip.n - 1, i + 1), k = f - i;
  _a.set(arr[i * 4] / 32767, arr[i * 4 + 1] / 32767, arr[i * 4 + 2] / 32767, arr[i * 4 + 3] / 32767);
  _b.set(arr[j * 4] / 32767, arr[j * 4 + 1] / 32767, arr[j * 4 + 2] / 32767, arr[j * 4 + 3] / 32767);
  out.copy(_a).slerp(_b, k); return true;
}
function sampleHipsY(clip, t) {
  if (!clip.h) return 0;
  const f = Math.min(clip.n - 1, Math.max(0, t * FPS)), i = Math.floor(f), j = Math.min(clip.n - 1, i + 1), k = f - i;
  return (clip.h[i * 3 + 1] * (1 - k) + clip.h[j * 3 + 1] * k) / 8000;
}

// categories: which captures fit which state
const HOLD = { idle: [14, 28], listening: [9, 16], speaking: [10, 20], thinking: [8, 12] };
const PICK = {
  idle: [['q_idle', 0.6], ['listen', 0.4]],
  listening: [['listen', 0.5], ['idle', 0.3], ['nod', 0.2]],
  speaking: [['talk', 0.55], ['q_talk', 0.45]],
  thinking: [['think', 0.8], ['q_fold', 0.2]]
};
const pickFor = (state, mind) => { const l = PICK[state]; return (state === 'idle' && mind && mind.s.v > 0.45 && Math.random() < 0.5) ? 'idle' : pickWeighted(l); };
const pickWeighted = (list) => { let r = Math.random(), s = 0; for (const [n, w] of list) { s += w; if (r <= s) return n; } return list[0][0]; };

export class MotionDirector {
  constructor() {
    this.A = null; this.B = null; this.fade = 1; this.fadeDur = 0.45; this.weight = 0; this.enabled = Object.keys(LIB).length > 0;
    this.lastMode = ''; this.hold = 0; this.oneShot = null; this.restY = 1;
  }
  // never a random slice at a random speed: always the capture from its first frame, at its own speed, for whole repeats
  seg(name, state) {
    const c = LIB[name]; if (!c) return null;
    const hold = HOLD[state] || [8, 16], reps = Math.max(1, Math.round(rnd(hold[0], hold[1]) / c.d));
    return { name, c, t: 0, end: c.d * reps - 0.001, speed: 1 };
  }
  go(s, fade) { if (!s) return; this.A = this.B || s; this.B = s; this.fade = this.A === s ? 1 : 0; this.fadeDur = fade || 0.45; }
  // a whole clip once (wave, laugh, shrug, nod): then back to the state's own captures
  play(name, speed) {
    const c = LIB[name]; if (!c) return false;
    this.oneShot = true; this.go({ name, c, t: 0, end: c.d - 0.05, speed: speed || 1 }, 0.6); return true;
  }
  has(name) { return !!LIB[name]; }
  names() { return Object.keys(LIB); }
  // choose by state; called every frame and only acts when a segment ends or the state changes
  update(dt, mode, mind) {
    if (!this.enabled) return;
    const state = mode === 'speaking' ? 'speaking' : mode === 'thinking' ? 'thinking' : mode === 'listening' ? 'listening' : 'idle';
    const changed = state !== this.lastMode; this.lastMode = state;
    const cur = this.B;
    const over = !cur || cur.t >= cur.end;
    if (changed && !this.oneShot) { this.go(this.seg(pickFor(state, mind), state), 1.0); }
    else if (over) {
      this.oneShot = false;
      let n = pickFor(state, mind);
      // an energetic or curious mind leans toward its own kind of capture
      if (state === 'speaking' && mind && mind.s.q > 0.6 && Math.random() < 0.3) n = 'think';
      this.go(this.seg(n, state), 1.1);
    }
    for (const s of [this.A, this.B]) if (s) s.t = Math.min(s.end, s.t + dt * s.speed);
    this.fade = Math.min(1, this.fade + dt / this.fadeDur);
    this.weight += (1 - this.weight) * Math.min(1, dt * 3);
  }
  // writes the capture into the bones (blended over whatever is there by the current weight)
  apply(bones, hips, hipsHeight) {
    if (!this.enabled || !this.B || this.weight < 0.01) return;
    const f = this.fade * this.fade * (3 - 2 * this.fade), q = new THREE.Quaternion(), q2 = new THREE.Quaternion();
    for (const name in bones) {
      if (!sample(this.B.c, tm(this.B), name, q)) continue;
      if (this.A && this.A !== this.B && f < 1 && sample(this.A.c, tm(this.A), name, q2)) q.copy(q2).slerp(q, f);
      const w = this.weight * (SOFT.has(name) ? 0.88 : 1);
      bones[name].quaternion.slerp(q, w);
    }
    if (hips) {
      let y = sampleHipsY(this.B.c, tm(this.B));
      if (this.A && this.A !== this.B && f < 1) y = sampleHipsY(this.A.c, tm(this.A)) * (1 - f) + y * f;
      const off = y * hipsHeight * this.weight;
      hips.position.y += off - (this.lastOff || 0); this.lastOff = off;
    }
  }
}
