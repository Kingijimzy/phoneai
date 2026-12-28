// Orion's living body language: layered gestures (each arm, the head and the body move on their own layers), gestures chosen
// from the words she is saying, weight shifts, eye saccades and gaze aversion, and a varied idle life. Nothing here is a loop of
// one pose: every gesture is a multi-key spline, each one is blended in and out, and choices avoid repeating themselves.
import { Mind } from './mind.js';
const D = Math.PI / 180;
const clamp = (v, a, b) => Math.min(b, Math.max(a, v));
const smooth = (x) => x * x * (3 - 2 * x);
const rnd = (a, b) => a + Math.random() * (b - a);
const pick = (arr) => arr[Math.floor(Math.random() * arr.length)];

// ---------------------------------------------------------------- splines (continuous velocity, no stop at every key)
export function sampleSpline(keys, t, width) {
  const n = keys.length;
  if (!n) return null;
  if (n === 1 || t <= keys[0][0]) return keys[0].slice(1, 1 + width);
  if (t >= keys[n - 1][0]) return keys[n - 1].slice(1, 1 + width);
  let i = 1;
  while (i < n - 1 && t > keys[i][0]) i++;
  const a = keys[i - 1], b = keys[i];
  const h = Math.max(1e-4, b[0] - a[0]), u = (t - a[0]) / h, u2 = u * u, u3 = u2 * u;
  const p0 = keys[Math.max(0, i - 2)], p3 = keys[Math.min(n - 1, i + 1)];
  const h00 = 2 * u3 - 3 * u2 + 1, h10 = u3 - 2 * u2 + u, h01 = -2 * u3 + 3 * u2, h11 = u3 - u2;
  const out = [];
  for (let j = 1; j <= width; j++) {
    const m1 = (b[j] - p0[j]) / Math.max(1e-4, b[0] - p0[0]) * (i - 2 < 0 ? 0.6 : 1);
    const m2 = (p3[j] - a[j]) / Math.max(1e-4, p3[0] - a[0]) * (i + 1 > n - 1 ? 0.6 : 1);
    out.push(h00 * a[j] + h10 * h * m1 + h01 * b[j] + h11 * h * m2);
  }
  return out;
}

// ---------------------------------------------------------------- mirroring (right-hand definitions become left-hand)
const swapName = (n) => (n.startsWith('right') ? 'left' + n.slice(5) : n.startsWith('left') ? 'right' + n.slice(4) : n);
export function mirrorTracks(tr) {
  const o = {};
  for (const b in tr || {}) o[swapName(b)] = tr[b].map((k) => [k[0], k[1], -k[2], -k[3]]);
  return o;
}
const mirrorLook = (l) => (l ? l.map((k) => [k[0], -k[1], k[2]]) : l);

// ---------------------------------------------------------------- gesture library
// Every angle is degrees added to the relaxed base pose. Arm tracks are written for the RIGHT hand and mirrored for the left.
//   arm: tracks that take over the arm (blended in/out); add: tracks added on top of whatever the body is doing.
const R = 'rightUpperArm', RL = 'rightLowerArm', RH = 'rightHand', RS = 'rightShoulder';
export const GESTURES = {
  // ---- hands that talk
  openPalm: { dur: 1.9, arm: { [R]: [[0, -4, 6, -4], [0.4, -8, 30, -22], [1.1, -10, 36, -26], [1.9, -4, 6, -4]], [RL]: [[0, 0, 28, 0], [0.4, 0, 56, 0], [1.1, 0, 62, 0], [1.9, 0, 28, 0]], [RH]: [[0, 0, 0, 0], [0.45, 10, 0, 24], [1.1, 14, 0, 30], [1.9, 0, 0, 0]] }, add: { head: [[0, 0, 0, 0], [0.5, -2, 4, 2], [1.9, 0, 0, 0]] } },
  present: { dur: 2.1, arm: { [R]: [[0, -4, 6, -4], [0.5, -8, 38, -26], [1.3, -10, 44, -30], [2.1, -4, 6, -4]], [RL]: [[0, 0, 28, 0], [0.5, 0, 34, 0], [1.3, 0, 28, 0], [2.1, 0, 28, 0]], [RH]: [[0, 0, 0, 0], [0.5, 22, 0, 14], [1.3, 26, 0, 18], [2.1, 0, 0, 0]] }, add: { chest: [[0, 0, 0, 0], [0.6, -2, 0, 0], [2.1, 0, 0, 0]] } },
  chop: { dur: 1.3, arm: { [R]: [[0, -4, 6, -4], [0.22, -8, 26, -30], [0.38, -12, 32, -30], [0.52, -6, 28, -22], [0.8, -6, 26, -24], [1.3, -4, 6, -4]], [RL]: [[0, 0, 28, 0], [0.22, 0, 66, 0], [0.38, 0, 78, 0], [0.52, 0, 44, 0], [0.8, 0, 50, 0], [1.3, 0, 28, 0]], [RH]: [[0, 0, 0, 0], [0.38, 14, 0, 6], [0.52, -10, 0, 0], [1.3, 0, 0, 0]] }, add: { head: [[0, 0, 0, 0], [0.4, -4, 0, 0], [0.55, 4, 0, 0], [1.3, 0, 0, 0]], spine: [[0, 0, 0, 0], [0.4, -2, 0, 0], [0.55, 3, 0, 0], [1.3, 0, 0, 0]] } },
  pointUp: { dur: 1.9, arm: { [R]: [[0, -4, 6, -4], [0.45, -14, 30, -44], [1.2, -16, 32, -48], [1.9, -4, 6, -4]], [RL]: [[0, 0, 28, 0], [0.45, 0, 96, 0], [1.2, 0, 102, 0], [1.9, 0, 28, 0]], [RH]: [[0, 0, 0, 0], [0.5, 0, 0, -12], [1.9, 0, 0, 0]] }, add: { head: [[0, 0, 0, 0], [0.5, -4, 0, -3], [1.9, 0, 0, 0]] } },
  toChest: { dur: 2.2, arm: { [R]: [[0, -4, 6, -4], [0.5, -14, 24, -20], [1.5, -12, 26, -20], [2.2, -4, 6, -4]], [RL]: [[0, 0, 28, 0], [0.5, 0, 116, 0], [1.5, 0, 120, 0], [2.2, 0, 28, 0]], [RH]: [[0, 0, 0, 0], [0.5, 8, 0, 16], [2.2, 0, 0, 0]] }, add: { head: [[0, 0, 0, 0], [0.6, 5, 0, -4], [1.6, 4, 0, -3], [2.2, 0, 0, 0]], spine: [[0, 0, 0, 0], [0.6, 3, 0, 0], [2.2, 0, 0, 0]] }, expr: { relaxed: [[0, 0], [0.6, 0.3], [2.2, 0]] } },
  flick: { dur: 1.3, arm: { [R]: [[0, -4, 6, -4], [0.3, -6, 24, -24], [0.6, -6, 24, -26], [1.3, -4, 6, -4]], [RL]: [[0, 0, 28, 0], [0.3, 0, 58, 0], [0.5, 0, 66, 0], [0.7, 0, 30, 0], [1.3, 0, 28, 0]], [RH]: [[0, 0, 0, 0], [0.35, -6, 0, -8], [0.55, 8, 0, 34], [0.8, 0, 0, -6], [1.3, 0, 0, 0]] }, add: { head: [[0, 0, 0, 0], [0.5, 2, -5, 4], [1.3, 0, 0, 0]] } },
  count: { dur: 2.6, arm: { [R]: [[0, -4, 6, -4], [0.5, -10, 32, -28], [2.1, -10, 32, -28], [2.6, -4, 6, -4]], [RL]: [[0, 0, 28, 0], [0.5, 0, 76, 0], [2.1, 0, 76, 0], [2.6, 0, 28, 0]], [RH]: [[0, 0, 0, 0], [0.6, 14, 0, 6], [0.9, -8, 0, 6], [1.2, 14, 0, 6], [1.5, -8, 0, 6], [1.8, 14, 0, 6], [2.6, 0, 0, 0]] }, add: { head: [[0, 0, 0, 0], [0.7, 3, 0, 0], [1.2, 5, 0, 0], [1.8, 3, 0, 0], [2.6, 0, 0, 0]] } },
  rockPalm: { dur: 2.0, arm: { [R]: [[0, -4, 6, -4], [0.45, -8, 30, -26], [1.5, -8, 30, -26], [2.0, -4, 6, -4]], [RL]: [[0, 0, 28, 0], [0.45, 0, 62, 0], [1.5, 0, 62, 0], [2.0, 0, 28, 0]], [RH]: [[0, 0, 0, 0], [0.55, 0, 0, 24], [0.9, 0, 0, -16], [1.25, 0, 0, 22], [1.55, 0, 0, -12], [2.0, 0, 0, 0]] }, add: { head: [[0, 0, 0, 0], [0.5, 0, 0, 6], [1.6, 0, 0, 5], [2.0, 0, 0, 0]] }, expr: { relaxed: [[0, 0], [0.5, 0.25], [2.0, 0]] } },
  reach: { dur: 2.0, arm: { [R]: [[0, -4, 6, -4], [0.5, -8, 62, -34], [1.4, -8, 66, -36], [2.0, -4, 6, -4]], [RL]: [[0, 0, 28, 0], [0.5, 0, 14, 0], [1.4, 0, 12, 0], [2.0, 0, 28, 0]], [RH]: [[0, 0, 0, 0], [0.5, 10, 0, 12], [2.0, 0, 0, 0]] }, add: { spine: [[0, 0, 0, 0], [0.6, 5, 0, 0], [2.0, 0, 0, 0]], head: [[0, 0, 0, 0], [0.6, 3, 0, 0], [2.0, 0, 0, 0]] } },
  circle: { dur: 2.4, arm: { [R]: [[0, -4, 6, -4], [0.4, -8, 28, -26], [0.8, -14, 40, -32], [1.2, -6, 30, -22], [1.6, -14, 40, -32], [2.4, -4, 6, -4]], [RL]: [[0, 0, 28, 0], [0.4, 0, 60, 0], [0.8, 0, 70, 0], [1.2, 0, 56, 0], [1.6, 0, 70, 0], [2.4, 0, 28, 0]], [RH]: [[0, 0, 0, 0], [0.8, 14, 0, 16], [1.2, -8, 0, 4], [1.6, 14, 0, 16], [2.4, 0, 0, 0]] } },
  fistPump: { dur: 1.3, arm: { [R]: [[0, -4, 6, -4], [0.3, -20, 22, -44], [0.5, -30, 24, -50], [0.7, -18, 22, -42], [1.3, -4, 6, -4]], [RL]: [[0, 0, 28, 0], [0.3, 0, 100, 0], [0.5, 0, 112, 0], [0.7, 0, 90, 0], [1.3, 0, 28, 0]] }, add: { head: [[0, 0, 0, 0], [0.4, -5, 0, 0], [0.7, 2, 0, 0], [1.3, 0, 0, 0]] }, expr: { happy: [[0, 0], [0.3, 0.7], [1.3, 0]] } },
  tuckHair: { dur: 2.3, arm: { [R]: [[0, -4, 6, -4], [0.6, -14, 8, -118], [1.5, -16, 8, -122], [2.3, -4, 6, -4]], [RL]: [[0, 0, 28, 0], [0.6, 0, 128, 0], [1.3, 0, 132, 0], [1.6, 0, 120, 0], [2.3, 0, 28, 0]], [RH]: [[0, 0, 0, 0], [0.6, 0, 0, 16], [1.4, 8, 0, 22], [2.3, 0, 0, 0]] }, add: { head: [[0, 0, 0, 0], [0.7, 0, 7, -7], [1.6, 0, 6, -6], [2.3, 0, 0, 0]] }, expr: { happy: [[0, 0], [0.8, 0.3], [2.3, 0]] } },
  fidget: { dur: 2.0, arm: { [R]: [[0, -4, 6, -4], [0.5, -10, 12, -6], [1.5, -10, 12, -6], [2.0, -4, 6, -4]], [RL]: [[0, 0, 28, 0], [0.5, 0, 46, 0], [1.0, 0, 52, 0], [1.5, 0, 44, 0], [2.0, 0, 28, 0]], [RH]: [[0, 0, 0, 0], [0.6, 8, 0, 8], [0.9, -6, 0, 2], [1.2, 8, 0, 10], [1.5, -4, 0, 4], [2.0, 0, 0, 0]] } },
  yawn: { dur: 2.8, arm: { [R]: [[0, -4, 6, -4], [0.6, -40, 24, -92], [2.0, -40, 24, -92], [2.8, -4, 6, -4]], [RL]: [[0, 0, 28, 0], [0.6, 0, 128, 0], [2.0, 0, 128, 0], [2.8, 0, 28, 0]], [RH]: [[0, 0, 0, 0], [0.6, 0, 0, 20], [2.8, 0, 0, 0]] }, add: { head: [[0, 0, 0, 0], [0.7, -8, 0, 0], [1.9, -9, 0, 0], [2.8, 0, 0, 0]], chest: [[0, 0, 0, 0], [0.8, -5, 0, 0], [2.0, -5, 0, 0], [2.8, 0, 0, 0]] }, mouth: [[0, 0], [0.7, 0.9], [1.9, 0.9], [2.5, 0]], expr: { relaxed: [[0, 0], [0.5, 0.8], [2.4, 0.8], [2.8, 0]] } },
  // ---- both hands
  openBoth: { both: true, dur: 2.1, arm: { [R]: [[0, -4, 6, -4], [0.5, -8, 34, -24], [1.4, -8, 38, -26], [2.1, -4, 6, -4]], [RL]: [[0, 0, 28, 0], [0.5, 0, 50, 0], [1.4, 0, 54, 0], [2.1, 0, 28, 0]], [RH]: [[0, 0, 0, 0], [0.5, 16, 0, 30], [1.4, 18, 0, 34], [2.1, 0, 0, 0]] }, add: { head: [[0, 0, 0, 0], [0.6, 0, 0, 7], [1.5, 0, 0, 6], [2.1, 0, 0, 0]], leftShoulder: [[0, 0, 0, 0], [0.5, 0, 0, -5], [2.1, 0, 0, 0]], rightShoulder: [[0, 0, 0, 0], [0.5, 0, 0, 5], [2.1, 0, 0, 0]] } },
  presentBoth: { both: true, dur: 2.2, arm: { [R]: [[0, -4, 6, -4], [0.55, -8, 48, -28], [1.5, -8, 52, -30], [2.2, -4, 6, -4]], [RL]: [[0, 0, 28, 0], [0.55, 0, 32, 0], [1.5, 0, 28, 0], [2.2, 0, 28, 0]], [RH]: [[0, 0, 0, 0], [0.55, 22, 0, 16], [2.2, 0, 0, 0]] }, add: { spine: [[0, 0, 0, 0], [0.6, 3, 0, 0], [2.2, 0, 0, 0]] } },
  bigBoth: { both: true, dur: 2.0, arm: { [R]: [[0, -4, 6, -4], [0.45, -8, 24, -38], [1.3, -8, 26, -42], [2.0, -4, 6, -4]], [RL]: [[0, 0, 28, 0], [0.45, 0, 40, 0], [1.3, 0, 36, 0], [2.0, 0, 28, 0]], [RH]: [[0, 0, 0, 0], [0.45, 8, 0, 18], [2.0, 0, 0, 0]] }, add: { chest: [[0, 0, 0, 0], [0.5, -4, 0, 0], [2.0, 0, 0, 0]], head: [[0, 0, 0, 0], [0.5, -5, 0, 0], [2.0, 0, 0, 0]] }, expr: { happy: [[0, 0], [0.5, 0.6], [2.0, 0]] } },
  hugSelf: { both: true, dur: 2.8, arm: { [R]: [[0, -4, 6, -4], [0.7, -30, 10, -18], [2.1, -30, 10, -18], [2.8, -4, 6, -4]], [RL]: [[0, 0, 28, 0], [0.7, 0, 78, 0], [2.1, 0, 78, 0], [2.8, 0, 28, 0]], [RH]: [[0, 0, 0, 0], [0.7, 0, 0, 10], [2.8, 0, 0, 0]] }, add: { head: [[0, 0, 0, 0], [0.8, 4, 0, 4], [2.1, 4, 0, 3], [2.8, 0, 0, 0]], spine: [[0, 0, 0, 0], [0.8, 3, 0, 0], [2.8, 0, 0, 0]] }, expr: { relaxed: [[0, 0], [0.8, 0.4], [2.8, 0]] } },
  stretch: { both: true, dur: 3.6, arm: { [R]: [[0, -4, 6, -4], [0.9, -8, 8, -150], [2.2, -10, 10, -158], [3.6, -4, 6, -4]], [RL]: [[0, 0, 28, 0], [0.9, 0, 10, 0], [2.2, 0, 8, 0], [3.6, 0, 28, 0]], [RH]: [[0, 0, 0, 0], [0.9, 0, 0, 10], [3.6, 0, 0, 0]] }, add: { chest: [[0, 0, 0, 0], [1.0, -9, 0, 0], [2.3, -10, 0, 0], [3.6, 0, 0, 0]], spine: [[0, 0, 0, 0], [1.0, -5, 0, 0], [2.3, -5, 0, 0], [3.6, 0, 0, 0]], head: [[0, 0, 0, 0], [1.0, -12, 0, 0], [2.3, -14, 0, 0], [3.4, 2, 0, 0], [3.6, 0, 0, 0]] }, expr: { relaxed: [[0, 0], [1.0, 0.7], [2.6, 0.7], [3.6, 0]] }, hips: [[0, 0], [1.2, 0.012], [3.6, 0]] },
  // ---- head and body
  headTilt: { dur: 2.0, add: { head: [[0, 0, 0, 0], [0.45, -2, 3, 10], [1.5, -2, 3, 9], [2.0, 0, 0, 0]], neck: [[0, 0, 0, 0], [0.5, 0, 0, 3], [2.0, 0, 0, 0]] } },
  nodSmall: { dur: 1.0, add: { head: [[0, 0, 0, 0], [0.16, 5, 0, 0], [0.34, -1, 0, 0], [0.52, 4, 0, 0], [0.8, 0, 0, 0], [1.0, 0, 0, 0]], neck: [[0, 0, 0, 0], [0.2, 2, 0, 0], [0.8, 0, 0, 0]] } },
  nodDeep: { dur: 1.3, add: { head: [[0, 0, 0, 0], [0.2, 11, 0, 0], [0.45, -2, 0, 0], [0.7, 9, 0, 0], [1.1, 0, 0, 0]], neck: [[0, 0, 0, 0], [0.25, 4, 0, 0], [1.1, 0, 0, 0]], spine: [[0, 0, 0, 0], [0.25, 2, 0, 0], [1.1, 0, 0, 0]] } },
  shakeSmall: { dur: 1.1, add: { head: [[0, 0, 0, 0], [0.16, 0, 9, 0], [0.34, 0, -8, 0], [0.52, 0, 6, 0], [0.9, 0, 0, 0]] } },
  leanIn: { dur: 2.4, add: { spine: [[0, 0, 0, 0], [0.7, 9, 0, 0], [1.7, 9, 0, 0], [2.4, 0, 0, 0]], chest: [[0, 0, 0, 0], [0.7, 4, 0, 0], [2.4, 0, 0, 0]], head: [[0, 0, 0, 0], [0.7, -5, 0, 0], [2.4, 0, 0, 0]] }, hips: [[0, 0], [0.7, -0.004], [2.4, 0]] },
  leanBack: { dur: 2.2, add: { spine: [[0, 0, 0, 0], [0.7, -5, 0, 0], [1.6, -5, 0, 0], [2.2, 0, 0, 0]], head: [[0, 0, 0, 0], [0.7, 3, 0, 0], [2.2, 0, 0, 0]] } },
  sigh: { dur: 2.6, add: { chest: [[0, 0, 0, 0], [0.7, -5, 0, 0], [1.1, -5, 0, 0], [2.0, 4, 0, 0], [2.6, 0, 0, 0]], spine: [[0, 0, 0, 0], [1.3, 5, 0, 0], [2.6, 0, 0, 0]], head: [[0, 0, 0, 0], [0.8, -3, 0, 0], [1.6, 6, 0, 0], [2.6, 0, 0, 0]], leftShoulder: [[0, 0, 0, 0], [0.7, 0, 0, 4], [1.5, 0, 0, -6], [2.6, 0, 0, 0]], rightShoulder: [[0, 0, 0, 0], [0.7, 0, 0, -4], [1.5, 0, 0, 6], [2.6, 0, 0, 0]] }, mouth: [[0, 0], [1.3, 0.28], [2.0, 0.1], [2.4, 0]], expr: { relaxed: [[0, 0], [1.0, 0.5], [2.6, 0]] } },
  shrugLight: { dur: 1.6, add: { leftShoulder: [[0, 0, 0, 0], [0.3, 0, 0, 10], [1.0, 0, 0, 10], [1.6, 0, 0, 0]], rightShoulder: [[0, 0, 0, 0], [0.3, 0, 0, -10], [1.0, 0, 0, -10], [1.6, 0, 0, 0]], head: [[0, 0, 0, 0], [0.3, 0, 0, 6], [1.0, 0, 0, 5], [1.6, 0, 0, 0]] }, expr: { relaxed: [[0, 0], [0.4, 0.4], [1.6, 0]] } },
  thinkAway: { dur: 2.4, add: { head: [[0, 0, 0, 0], [0.5, -6, 14, 4], [1.8, -6, 12, 4], [2.4, 0, 0, 0]], neck: [[0, 0, 0, 0], [0.5, 0, 6, 0], [2.4, 0, 0, 0]] }, look: [[0, 0, 0], [0.4, -0.6, 0.5], [1.8, -0.5, 0.45], [2.4, 0, 0]] },
  smileGlance: { dur: 2.2, add: { head: [[0, 0, 0, 0], [0.5, 2, -5, 4], [1.6, 1, -4, 3], [2.2, 0, 0, 0]] }, look: [[0, 0, 0], [0.3, 0, 0.05], [2.2, 0, 0]], expr: { happy: [[0, 0], [0.4, 0.55], [1.7, 0.45], [2.2, 0]] } },
  lookAround: { dur: 3.4, add: { head: [[0, 0, 0, 0], [0.5, -1, 14, 0], [1.4, 0, 14, 0], [2.0, -2, -12, 0], [2.8, 0, -10, 0], [3.4, 0, 0, 0]], neck: [[0, 0, 0, 0], [0.6, 0, 6, 0], [2.1, 0, -5, 0], [3.4, 0, 0, 0]] }, look: [[0, 0, 0], [0.4, 0.7, 0.1], [1.5, 0.6, 0.05], [1.9, -0.7, 0.1], [2.9, -0.6, 0.05], [3.4, 0, 0]] },
};
GESTURES.waveSmall = { dur: 2.4, arm: { [R]: [[0, -4, 6, -4], [0.45, -58, 16, -70], [1.9, -58, 16, -70], [2.4, -4, 6, -4]], [RL]: [[0, 0, 28, 0], [0.45, 0, 44, 0], [0.7, 12, 52, 0], [0.95, -12, 36, 0], [1.2, 12, 52, 0], [1.45, -12, 36, 0], [1.7, 8, 46, 0], [2.4, 0, 28, 0]], [RH]: [[0, 0, 0, 0], [0.45, 0, 0, 12], [2.4, 0, 0, 0]] }, add: { head: [[0, 0, 0, 0], [0.5, 0, -4, -4], [2.4, 0, 0, 0]] }, expr: { happy: [[0, 0], [0.5, 0.6], [2.4, 0]] } };
export const GESTURE_NAMES = Object.keys(GESTURES);

// What kind of arm motion each gesture needs: used to stay out of the way of poses that already use the arms.
const ARM_BUSY = new Set(['wave', 'hair', 'think', 'celebrate', 'cheer', 'dance', 'dance2', 'laugh', 'work', 'shy', 'wait', 'worry', 'shrug', 'bow', 'surprised']);

// ---------------------------------------------------------------- the layer player
export class Layers {
  constructor() { this.items = []; }
  start(def, now, o = {}) {
    if (!def) return null;
    const left = o.side === 'L';
    const both = def.both || o.both;
    const inst = { def, t0: now, dur: (o.seconds || def.dur) , k: o.k == null ? 1 : o.k, mirror: left, both: !!both, fi: def.fi || 0.28, fo: def.fo || 0.45 };
    const hasArm = def.arm && Object.keys(def.arm).length;
    // A new gesture on an arm retires the one already using it (it fades out while the new one fades in).
    if (hasArm) for (const it of this.items) if (it.def.arm && (it.both || both || it.mirror === left) && !it.fading) { it.fading = now; it.fo = 0.25; }
    this.items.push(inst);
    return inst;
  }
  busyArms(now) { return this.items.some((it) => it.def.arm && !it.fading && now - it.t0 < it.dur); }
  active(now) { return this.items.length > 0; }
  clear(now) { for (const it of this.items) { if (!it.fading) { it.fading = now; it.fo = 0.3; } } }
  // Applies every layer onto `out` ({bones, hipsY, expr, look, mouth}).
  apply(out, now) {
    const keep = [];
    for (const it of this.items) {
      const el = now - it.t0;
      let env;
      if (it.fading) { const f = (now - it.fading) / it.fo; if (f >= 1) continue; env = (1 - f) * clamp(el / it.fi, 0, 1); }
      else { if (el >= it.dur) continue; env = smooth(clamp(Math.min(el / it.fi, (it.dur - el) / it.fo), 0, 1)); }
      env = smooth(clamp(env, 0, 1)) * it.k;
      keep.push(it);
      const tt = clamp(el * (it.def.dur / it.dur), 0, it.def.dur);
      const sides = it.both ? [false, true] : [it.mirror];
      for (const m of sides) {
        const arm = m ? mirrorTracks(it.def.arm) : it.def.arm, add = m ? mirrorTracks(it.def.add) : it.def.add;
        for (const b in arm || {}) {
          const v = sampleSpline(arm[b], tt, 3); if (!v) continue;
          const c = out.bones[b] || [0, 0, 0];
          out.bones[b] = [c[0] + (v[0] - c[0]) * env, c[1] + (v[1] - c[1]) * env, c[2] + (v[2] - c[2]) * env];
        }
        if (m === sides[0] || it.both) for (const b in add || {}) {
          const v = sampleSpline(add[b], tt, 3); if (!v) continue;
          const c = out.bones[b] || [0, 0, 0];
          out.bones[b] = [c[0] + v[0] * env, c[1] + v[1] * env, c[2] + v[2] * env];
        }
      }
      if (it.def.hips) { const h = sampleSpline(it.def.hips, tt, 1); if (h) out.hipsY += h[0] * env; }
      if (it.def.expr) for (const e in it.def.expr) { const v = sampleSpline(it.def.expr[e], tt, 1); if (v) out.expr[e] = Math.max(out.expr[e] || 0, v[0] * env); }
      if (it.def.mouth) { const v = sampleSpline(it.def.mouth, tt, 1); if (v) out.mouth = Math.max(out.mouth || 0, v[0] * env); }
      if (it.def.look && env > 0.2) { const l = sampleSpline(mirrorLookIf(it.def.look, it.mirror), tt, 2); if (l) out.look = [l[0], l[1]]; }
    }
    this.items = keep;
  }
}
const mirrorLookIf = (look, m) => (m ? look.map((k) => [k[0], -k[1], k[2]]) : look);

// ---------------------------------------------------------------- choosing a gesture from what she is saying
const RX = {
  q: /\?\s*$/, me: /\b(i|i'm|i've|i'll|me|my|mine|myself)\b/i, you: /\b(you|your|you're|yours)\b/i,
  neg: /\b(no|not|never|don't|doesn't|didn't|can't|won't|nothing|none|isn't|wasn't)\b/i, ex: /!/,
  num: /\b(\d+|one|two|three|four|five|first|second|third|both|step)\b/i, maybe: /\b(maybe|perhaps|might|probably|depends|kind of|sort of|not sure|guess|hmm|possibly)\b/i,
  idea: /\b(idea|think|remember|important|key|point|actually|because|so that|means)\b/i, greet: /^\s*(hi|hello|hey|good (morning|afternoon|evening)|welcome)\b/i,
  love: /\b(love|care|glad|happy|thank|appreciate|proud|miss)\b/i, big: /\b(everything|all|always|huge|amazing|incredible|whole|world|massive)\b/i,
  tired: /\b(tired|late|sleep|night|rest|yawn)\b/i, here: /\b(here|look|see|show|this|these|check)\b/i,
};
export function chooseGesture(sentence, recent) {
  const s = sentence.trim();
  const c = [];
  const add = (names, w = 1) => { for (const n of names) for (let i = 0; i < w; i++) c.push(n); };
  if (RX.greet.test(s)) add(['waveSmall'], 3);
  if (RX.q.test(s)) add(['openPalm', 'rockPalm', 'openBoth'], 2);
  if (RX.me.test(s) && !RX.q.test(s)) add(['toChest'], 2);
  if (RX.you.test(s)) add(['reach', 'openPalm', 'presentBoth']);
  if (RX.neg.test(s)) add(['chop', 'flick', 'shrugLight']);
  if (RX.ex.test(s)) add(['chop', 'fistPump', 'bigBoth'], 2);
  if (RX.num.test(s)) add(['count', 'pointUp'], 2);
  if (RX.maybe.test(s)) add(['rockPalm', 'openBoth', 'shrugLight'], 2);
  if (RX.idea.test(s)) add(['pointUp', 'circle', 'present']);
  if (RX.love.test(s)) add(['toChest', 'hugSelf'], 2);
  if (RX.big.test(s)) add(['bigBoth', 'present']);
  if (RX.here.test(s)) add(['present', 'pointUp']);
  if (RX.tired.test(s)) add(['sigh', 'fidget']);
  add(['openPalm', 'present', 'circle', 'flick', 'chop', 'fidget', 'openPalm']);
  const fresh = c.filter((n) => !recent.includes(n));
  return pick(fresh.length ? fresh : c);
}
export function headFor(sentence) {
  const s = sentence.trim();
  if (RX.q.test(s)) return 'headTilt';
  if (RX.neg.test(s) && s.length < 40) return 'shakeSmall';
  if (RX.ex.test(s)) return 'nodDeep';
  return Math.random() < 0.6 ? 'nodSmall' : null;
}

// ---------------------------------------------------------------- life: stance, gaze, idle behaviours, listening and speaking habits
export class Life {
  constructor(ch) {
    this.ch = ch; this.sw = 0; this.swT = 0; this.swNext = 4; this.recent = []; this.cool = {};
    this.g = { x: 0, y: 0, tx: 0, ty: 0, jx: 0, jy: 0, jNext: 1, avertUntil: 0, avertNext: 3, ox: 0, oy: 0 };
    this.nextIdle = 6; this.nextBack = 3; this.sayClock = 0; this.say = null; this.lastGestureAt = -9; this.lastBig = -9; this.yawnT = 0;
    this.hour = new Date().getHours();
    this.mind = new Mind();
  }

  daypart() { const h = new Date().getHours(); return h < 5 ? 'night' : h < 11 ? 'morning' : h < 18 ? 'day' : h < 23 ? 'evening' : 'night'; }

  gesture(name, o) {
    const def = GESTURES[name]; if (!def) return false;
    const ch = this.ch;
    const side = o && o.side ? o.side : (Math.random() < 0.62 ? 'R' : 'L');
    if (def.arm && !this.armsFree()) return false;
    ch.layers.start(def, ch.t, { side, k: (o && o.k) || 1, seconds: o && o.seconds });
    this.lastGestureAt = ch.t; this.cool[name] = ch.t;
    if (def.arm) { this.recent.push(name); if (this.recent.length > 4) this.recent.shift(); }
    return true;
  }
  armsFree() {
    const ch = this.ch;
    if (ch.point) return false;
    if (ch.active && ARM_BUSY.has(ch.active.name)) return false;
    if (ch.mode === 'thinking' || ch.mode === 'acting' || ch.mode === 'waiting' || ch.mode === 'error') return false;
    return !ch.layers.busyArms(ch.t);
  }

  // ---- words she is saying: a timeline of head and hand gestures, advanced only while she is actually speaking
  sayText(text, ms) {
    text = String(text || '').replace(/\s+/g, ' ').trim();
    if (!text) return;
    const total = Math.max(1.2, (ms || text.length * 66) / 1000);
    const sentences = text.match(/[^.!?…]+[.!?…]*/g) || [text];
    const events = []; let pos = 0;
    sentences.forEach((s, i) => {
      const at = pos / text.length * total; pos += s.length;
      const end = pos / text.length * total;
      const len = s.trim().length;
      events.push({ at: at + 0.12, s, kind: 'sentence', len });
      if (len > 70) {
        const commas = [...s.matchAll(/[,;:—]/g)].map((m) => m.index);
        const mid = commas.length ? commas[Math.floor(commas.length / 2)] : Math.floor(len / 2);
        events.push({ at: at + (end - at) * (mid / Math.max(1, s.length)), s, kind: 'mid', len });
      }
      if (RX.q.test(s)) events.push({ at: Math.max(at, end - 0.9), s, kind: 'tail', len });
    });
    this.say = { events: events.sort((a, b) => a.at - b.at), i: 0, clock: 0, total };
  }
  stopSaying() { this.say = null; }

  fireSay(ev) {
    return; // no scripted gestures: the Mind moves her from the voice and the feeling
    const t = this.ch.t;
    if (ev.kind === 'tail') { this.gesture('headTilt'); return; }
    const head = headFor(ev.s);
    if (ev.kind === 'sentence') {
      if (head && Math.random() < 0.55) this.gesture(head);
      const chance = ev.len < 22 ? 0.25 : ev.len < 45 ? 0.6 : 0.85;
      const gap = t - this.lastBig;
      if (Math.random() < chance && gap > 1.4) {
        const name = chooseGesture(ev.s, this.recent);
        const big = GESTURES[name] && GESTURES[name].arm;
        if (this.gesture(name, { k: RX.ex.test(ev.s) ? 1.15 : 0.9 + Math.random() * 0.2 }) && big) this.lastBig = t;
        if (RX.ex.test(ev.s) || name === 'chop' || name === 'fistPump' || name === 'bigBoth') this.ch.pushIn(1.12, 1.8);
        else if (RX.love.test(ev.s) || name === 'toChest') this.ch.pushIn(1.08, 2.4);
      }
    } else if (ev.kind === 'mid' && t - this.lastBig > 1.1 && Math.random() < 0.7) {
      const name = chooseGesture(ev.s, this.recent);
      if (this.gesture(name, { k: 0.85 + Math.random() * 0.2 })) this.lastBig = t;
    }
  }

  // The voice has a beat but no words are known (a live call, a streamed voice): small head nods, an occasional hand.
  onBeat(strength) {
    const t = this.ch.t;
    this.mind.beat(strength);
    return;
    if (this.say) return;
    if (t - this.lastGestureAt < 1.3) return;
    if (Math.random() < 0.5) { this.gesture(strength > 0.75 && Math.random() < 0.5 ? pick(['chop', 'openPalm', 'flick', 'circle']) : pick(['nodSmall', 'headTilt'])); }
  }

  // ---- what is happening around her: typing, a picture arriving, another app opening, the battery
  signal(kind, detail) {
    const ch = this.ch, t = ch.t;
    this.sigAt = this.sigAt || {};
    if (t - (this.sigAt[kind] || -99) < (kind === 'typing' ? 1.2 : 6)) { if (kind === 'typing') this.attn = { x: 0, y: -0.42, until: t + 2.6 }; return; }
    this.sigAt[kind] = t;
    if (kind === 'typing') { this.attn = { x: 0, y: -0.42, until: t + 2.6 }; this.mind.poke({ e: 0.25, q: 0.2 }); }
    else if (kind === 'image') { this.attn = { x: 0, y: -0.3, until: t + 3.5 }; this.mind.poke({ e: 0.35, a: 0.4, q: 0.3 }); this.mind.attend(0, -0.3, t + 3.5); }
    else if (kind === 'app') { this.attn = { x: rnd(0.5, 0.8) * (Math.random() < 0.5 ? -1 : 1), y: rnd(-0.1, 0.25), until: t + 0.9 }; }
    else if (kind === 'battery_low') { this.mind.poke({ v: -0.5, a: -0.15 }); }
    else if (kind === 'charging') { this.mind.poke({ v: 0.45, a: 0.1 }); }
    else if (kind === 'wake') { this.mind.poke({ a: 0.3, v: 0.1 }); }
    else if (kind === 'notification') { this.attn = { x: 0.7, y: 0.2, until: t + 1.2 }; this.mind.poke({ a: 0.35, q: 0.3 }); }
  }

  // ---- called every frame. Returns the additive body (stance, breath) and a gaze offset.
  update(dt, t, mode, speaking) {
    const ch = this.ch, add = {}, g = this.g;
    // timeline of the words
    if (this.say && speaking) {
      this.say.clock += dt;
      while (this.say.i < this.say.events.length && this.say.events[this.say.i].at <= this.say.clock) this.fireSay(this.say.events[this.say.i++]);
      if (this.say.i >= this.say.events.length && this.say.clock > this.say.total + 4) this.say = null;
    }
    if (!speaking && this.say && ch.t - (this.sayIdleSince || (this.sayIdleSince = ch.t)) > 12) { this.say = null; }
    if (speaking) this.sayIdleSince = 0;

    // ---- relaxed arms: hanging close to the body with soft elbows (the plain rest pose held them stiffly out like a mannequin)
    const relaxedNow = !ch.active && !ch.point && (mode === 'idle' || mode === 'listening');
    this.rx = (this.rx || 0) + ((relaxedNow ? 1 : 0) - (this.rx || 0)) * (1 - Math.exp(-dt * 2.5));
    const rx = this.rx;
    if (rx > 0.01) {
      const br = Math.sin(t * 1.4) * 0.6;
      // hang slightly away from the torso so hands clear the shirt and shorts instead of sinking into them
      add.rightUpperArm = [2 * rx, 3 * rx, -2 * rx]; add.leftUpperArm = [2 * rx, -3 * rx, 2 * rx];
      add.rightLowerArm = [0, (7 + br) * rx, 0]; add.leftLowerArm = [0, -(7 + br) * rx, 0];
      add.rightShoulder = [0, 0, -2 * rx]; add.leftShoulder = [0, 0, 2 * rx];
      add.rightHand = [0, 0, -3 * rx]; add.leftHand = [0, 0, 3 * rx];
    }

    // ---- weight shift: a slow lean from one hip to the other
    this.swT += dt;
    if (this.swT > this.swNext) {
      this.swT = 0; this.swNext = speaking ? rnd(3, 6.5) : mode === 'idle' ? rnd(5, 11) : rnd(4, 8);
      let target = rnd(-1, 1); if (Math.abs(target - this.swTarget) < 0.5) target = -Math.sign(this.swTarget || 1) * rnd(0.5, 1);
      this.swTarget = target;
    }
    if (this.swTarget == null) this.swTarget = 0;
    this.sw += (this.swTarget - this.sw) * (1 - Math.exp(-dt * 1.5));
    const s = this.sw, a = Math.abs(s);
    add.hips = [0, 0, s * 4.2]; add.spine = [0, 0, -s * 2.6]; add.chest = [0, 0, -s * 1.2]; add.head = [0, 0, s * 1.4];
    // the relaxed leg bends a little, the other takes the weight
    const free = s > 0 ? 'left' : 'right', load = s > 0 ? 'right' : 'left', sg = s > 0 ? 1 : -1;
    add[free + 'UpperLeg'] = [-3.5 * a, 0, 2.2 * a * sg * -1]; add[free + 'LowerLeg'] = [7 * a, 0, 0]; add[free + 'Foot'] = [-3 * a, 0, 0];
    add[load + 'UpperLeg'] = [0, 0, 1.4 * a * sg];
    this.hipsX = s * 0.012;

    // ---- gaze: micro-saccades always, a look away now and then while talking or listening, a wander when idle
    const viewing = mode === 'speaking' || mode === 'listening';
    g.jNext -= dt;
    if (g.jNext <= 0) { g.jNext = rnd(0.35, 1.6); g.jx = rnd(-0.05, 0.05); g.jy = rnd(-0.035, 0.035); }
    g.avertNext -= dt;
    if (g.avertNext <= 0) {
      if (viewing) { const o = pick([[-0.5, 0.22], [0.5, 0.18], [0.35, -0.32], [-0.4, -0.25], [0.0, 0.4]]); g.tx = o[0]; g.ty = o[1]; g.avertUntil = t + rnd(0.5, 1.1); g.avertNext = rnd(2.6, 6); }
      else if (mode === 'idle') { g.tx = rnd(-0.7, 0.7); g.ty = rnd(-0.45, 0.35); g.avertUntil = t + rnd(1.2, 3.4); g.avertNext = rnd(2.5, 6); if (Math.random() < 0.3) ch.blinkAt = t; }
      else { g.avertNext = 2; }
    }
    if (mode === 'thinking') { g.tx = -0.45 + Math.sin(t * 0.4) * 0.12; g.ty = 0.4 + Math.sin(t * 0.3) * 0.08; g.avertUntil = t + 0.5; }
    if (this.attn && t < this.attn.until) { g.tx = this.attn.x; g.ty = this.attn.y; g.avertUntil = this.attn.until; g.avertNext = Math.max(g.avertNext, 2); }
    if (t > g.avertUntil) { g.tx = 0; g.ty = viewing ? 0.03 : 0; }
    g.ox += (g.tx + g.jx - g.ox) * (1 - Math.exp(-dt * 14)); g.oy += (g.ty + g.jy - g.oy) * (1 - Math.exp(-dt * 14));

    // ---- idle: a varied life, not a loop. Quiet while something else (a motion, a gesture, a pose) is happening.
    if (mode === 'idle' && !ch.active && !ch.point) {
      this.nextIdle -= dt;
      if (this.nextIdle <= 0) { this.nextIdle = 99; }
    } else if (this.nextIdle < 3) this.nextIdle = 3;
    const mo = this.mind.update(dt, t, mode, ch.voiceE || 0);
    for (const n in mo.add) { const c = add[n] || [0, 0, 0], d = mo.add[n]; add[n] = [c[0] + d[0], c[1] + d[1], c[2] + d[2]]; }
    this.mg = this.mg || [0, 0];
    const kg = 1 - Math.exp(-dt * 12);
    this.mg[0] += (mo.gaze[0] - this.mg[0]) * kg; this.mg[1] += (mo.gaze[1] - this.mg[1]) * kg;
    return { add, hipsX: this.hipsX, gaze: [this.mg[0], this.mg[1]] };
  }

  idleStep() {
    const ch = this.ch, t = ch.t, dp = this.daypart();
    const mood = ch.mood;
    const w = [
      ['lookAround', 1.6, 25], ['headTilt', 1.2, 14], ['smileGlance', 0.9, 30], ['leanIn', 0.7, 40], ['fidget', 1.5, 12], ['tuckHair', 0.9, 35], ['hair', 0.8, 45],
      ['sigh', mood === 'sad' ? 1.6 : 0.5, 50], ['stretch', dp === 'morning' ? 0.9 : 0.3, 120], ['shrugLight', 0.4, 60], ['sway', 1.0, 18],
      ['yawn', dp === 'night' ? 1.4 : dp === 'evening' ? 0.25 : 0.04, 150], ['hugSelf', mood === 'shy' || mood === 'sad' ? 0.9 : 0.2, 80], ['nodSmall', 0.4, 20],
    ];
    const ok = w.filter(([n, , cd]) => t - (this.cool[n] || -999) > cd);
    let sum = ok.reduce((a, b) => a + b[1], 0), r = Math.random() * sum, name = ok[0] && ok[0][0];
    for (const [n, wt] of ok) { r -= wt; if (r <= 0) { name = n; break; } }
    if (!name) return;
    this.cool[name] = t;
    if (name === 'hair' || name === 'sway') { ch.play(name, name === 'hair' ? 3.2 : 3, false); return; }
    if (name === 'smileGlance') { ch.look.tx = 0; ch.look.ty = 0.05; }
    this.gesture(name, { k: 0.9 + Math.random() * 0.2 });
  }
}
