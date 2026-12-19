// Orion's 3D character: a VRM model driven by procedural, blendable motion. Everything the app can ask for goes through
// window.OrionChar.cmd({...}). Poses are bone offsets in degrees from a relaxed base pose; every frame the pose is
// eased toward its target, so any change of state, mood or motion blends instead of snapping.
import * as THREE from 'three';
import { GLTFLoader } from 'three/examples/jsm/loaders/GLTFLoader.js';
import { VRMLoaderPlugin, VRMUtils } from '@pixiv/three-vrm';

const D = Math.PI / 180;
const host = () => (window.OrionHost || { onReady() {}, onTap() {}, onError() {}, onClip() {} });
const clamp = (v, a, b) => Math.min(b, Math.max(a, v));
const smooth = (x) => x * x * (3 - 2 * x);

// ---------------------------------------------------------------- base pose (arms relaxed at the sides)
const BASE = {
  leftUpperArm: [0, 0, -68], rightUpperArm: [0, 0, 68],
  leftLowerArm: [0, -14, 0], rightLowerArm: [0, 14, 0],
  leftHand: [0, 0, -4], rightHand: [0, 0, 4],
  leftShoulder: [0, 0, -3], rightShoulder: [0, 0, 3],
};

// ---------------------------------------------------------------- small noise for non-repeating life
// Voice energy shared by the mouth and the body: she gestures on emphasis, not on a timer.
const VOICE = { e: 0, beat: 0, gR: 0, gL: 0, lastBeat: 0 };
function noise(t, seed) { return Math.sin(t * 1.3 + seed) * 0.5 + Math.sin(t * 2.1 + seed * 2.7) * 0.3 + Math.sin(t * 0.7 + seed * 5.1) * 0.2; }

// ---------------------------------------------------------------- built-in motions: (t, k) => { bones, hipsY, expr }
// k = intensity 0..1. Bone values are [x, y, z] degrees added to the base pose.
const CLIPS = {
  idle: (t) => ({
    bones: {
      chest: [Math.sin(t * 1.5) * 2.2, 0, Math.sin(t * 0.8) * 1.5], spine: [Math.sin(t * 1.5 + 0.4) * 1.6, noise(t, 1) * 3, noise(t * 0.5, 12) * 2.2],
      hips: [0, noise(t * 0.3, 9) * 5, Math.sin(t * 0.9) * 3.2], neck: [noise(t * 0.4, 5) * 2.5, noise(t * 0.35, 6) * 5, 0],
      head: [noise(t * 0.45, 7) * 3.5, noise(t * 0.3, 8) * 8, noise(t * 0.5, 2) * 3],
      leftShoulder: [0, 0, Math.sin(t * 1.5) * 1.2 + 1], rightShoulder: [0, 0, -Math.sin(t * 1.5 + 0.3) * 1.2 - 1],
      leftUpperArm: [Math.sin(t * 1.5) * 2.5, noise(t * 0.5, 3) * 4, noise(t * 0.4, 4) * 3 + 2], rightUpperArm: [Math.sin(t * 1.5 + 0.3) * 2.5, -noise(t * 0.5, 5) * 4, -noise(t * 0.4, 6) * 3 - 2],
      leftLowerArm: [0, noise(t * 0.6, 1) * 6 - 4, 0], rightLowerArm: [0, noise(t * 0.6, 2) * 6 + 4, 0],
      leftUpperLeg: [0, 0, noise(t * 0.5, 13) * 2], rightUpperLeg: [0, 0, -noise(t * 0.5, 14) * 2],
    }, hipsY: Math.sin(t * 1.9) * 0.004 + 0.001, expr: { relaxed: 0.2 },
  }),
  talk: (t) => {
    const e = VOICE.e, bt = VOICE.beat, gr = VOICE.gR, gl = VOICE.gL, g = Math.max(gr, gl);
    const s = Math.sin(t * 2.6), b = Math.sin(t * 1.3);
    return {
      bones: {
        chest: [b * 2.2 + e * 3, 0, s * 1.5], spine: [bt * 3 + b * 1.4, noise(t, 2) * 4 + s * 2.5, noise(t, 3) * 2.5],
        neck: [bt * 5 - e * 2, noise(t * 1.2, 3) * 4, 0],
        head: [bt * 8 - e * 2.5 + noise(t * 0.6, 4) * 2, noise(t * 1.6, 4) * 7 + (gr - gl) * 5, noise(t, 6) * 3.5 + (gl - gr) * 5 + s * 2],
        // Both arms carry the speech: they lift and open on each beat, then settle back to her sides.
        rightUpperArm: [-6 - gr * 30 - e * 8, 8 + gr * 20, -4 - gr * 52 - e * 6 + noise(t * 1.4, 9) * 4], rightLowerArm: [0, 32 + gr * 62 + bt * 10, 0], rightHand: [noise(t * 2, 8) * 14 + gr * 16, 0, gr * 12],
        leftUpperArm: [-5 - gl * 28 - e * 8, -6 - gl * 18, 4 + gl * 48 + e * 6 + noise(t * 1.3, 10) * 4], leftLowerArm: [0, -30 - gl * 58 - bt * 10, 0], leftHand: [noise(t * 2, 11) * 14 + gl * 16, 0, -gl * 12],
        leftUpperLeg: [0, 0, noise(t * 0.9, 21) * 2], rightUpperLeg: [0, 0, -noise(t * 0.9, 22) * 2],
      }, hipsY: bt * 0.009 + b * 0.003,
    };
  },
  listen: (t) => ({
    bones: {
      head: [Math.max(0, Math.sin(t * 1.1)) * 8 - 1, noise(t * 0.4, 4) * 5, 7 + Math.sin(t * 0.6) * 2.5], neck: [3, noise(t * 0.4, 5) * 2, 3],
      chest: [Math.sin(t * 1.5) * 2, 0, Math.sin(t * 0.7) * 1.2], spine: [3, noise(t * 0.4, 6) * 2, 0],
      leftUpperArm: [0, 0, 6 + noise(t * 0.5, 1) * 2], rightUpperArm: [0, 0, -6 - noise(t * 0.5, 2) * 2],
      leftLowerArm: [0, -12 - Math.sin(t * 1.1) * 4, 0], rightLowerArm: [0, 12 + Math.sin(t * 1.1) * 4, 0],
    }, hipsY: Math.sin(t * 1.5) * 0.002,
  }),
  think: (t) => ({
    bones: {
      head: [-5 + Math.sin(t * 0.7) * 3, 9 + Math.sin(t * 0.5) * 5, -9 + Math.sin(t * 0.9) * 3], neck: [0, 5, -4], spine: [1, 5, Math.sin(t * 0.8) * 2],
      hips: [0, 0, Math.sin(t * 0.6) * 3],
      rightUpperArm: [-34, 32, -64 + Math.sin(t * 0.8) * 3], rightLowerArm: [0, 112 + Math.sin(t * 1.3) * 6, 0], rightHand: [0, 0, 10],
      leftUpperArm: [-22, -16, 20], leftLowerArm: [0, -92, 0], leftHand: [0, 0, -8],
      chest: [Math.sin(t * 1.5) * 2, 0, 0],
    }, hipsY: Math.sin(t * 1.5) * 0.003, expr: { relaxed: 0.2 }, look: [-0.5, 0.6],
  }),
  work: (t) => {
    const k1 = Math.sin(t * 13) * 8, k2 = Math.sin(t * 11 + 1) * 8, cyc = Math.sin(t * 0.5);
    return {
      bones: {
        head: [14 + cyc * 4, noise(t, 2) * 8, 0], neck: [6, 0, 0], spine: [6 + Math.sin(t * 1.2) * 1.5, 0, 0], chest: [4, 0, 0],
        leftUpperArm: [-4, -36, 16], leftLowerArm: [-6, -78 + k1, 0], leftHand: [k1, 0, k1 * 0.5],
        rightUpperArm: [-4, 36, -16], rightLowerArm: [-6, 78 + k2, 0], rightHand: [k2, 0, -k2 * 0.5],
        leftShoulder: [0, 0, 2 + Math.sin(t * 6.5) * 1.5], rightShoulder: [0, 0, -2 - Math.sin(t * 6.5) * 1.5],
      }, hipsY: Math.sin(t * 1.5) * 0.003, look: [0, -0.45],
    };
  },
  wait: (t) => ({
    bones: {
      head: [3, 0, 7 + Math.sin(t * 0.8) * 2],
      leftUpperArm: [-30, -10, 20], leftLowerArm: [0, -70, 0], rightUpperArm: [-30, 10, -20], rightLowerArm: [0, 70, 0],
      spine: [2, 0, 0],
    }, hipsY: 0, expr: { relaxed: 0.25 },
  }),
  worry: (t) => ({
    bones: {
      head: [6, 0, -4], neck: [3, 0, 0], spine: [4, 0, 0],
      leftUpperArm: [-25, -8, 14], leftLowerArm: [0, -100, 0], rightUpperArm: [-25, 8, -14], rightLowerArm: [0, 100, 0],
      chest: [Math.sin(t * 6) * 0.8, 0, 0],
    }, hipsY: -0.01, expr: { sad: 0.5 },
  }),
  wave: (t) => {
    const w = Math.sin(t * 9) * 22; /* forearm sweep below */
    return {
      bones: {
        rightUpperArm: [-70, 18, -60], rightLowerArm: [w * 0.9, 8, 0], rightHand: [0, 0, w * 0.5], head: [0, -5, -4], spine: [0, -3, 0],
      }, hipsY: 0, expr: { happy: 0.6 }, look: [0.2, 0.1],
    };
  },
  celebrate: (t) => {
    const up = Math.abs(Math.sin(t * 5));
    return {
      bones: {
        leftUpperArm: [0, -14, 150 + Math.sin(t * 10) * 8], rightUpperArm: [0, 14, -150 - Math.sin(t * 10) * 8],
        leftLowerArm: [0, -10, 0], rightLowerArm: [0, 10, 0], head: [-8, 0, Math.sin(t * 5) * 6], spine: [-4, 0, 0],
        leftUpperLeg: [-up * 14, 0, 0], rightUpperLeg: [-up * 14, 0, 0], leftLowerLeg: [up * 22, 0, 0], rightLowerLeg: [up * 22, 0, 0],
      }, hipsY: up * 0.1, expr: { happy: 1 },
    };
  },
  dance: (t) => {
    const s = Math.sin(t * 4.2), c = Math.cos(t * 4.2), b = Math.abs(Math.sin(t * 4.2));
    return {
      bones: {
        hips: [0, s * 14, s * 8], spine: [-3, -s * 10, -s * 5], chest: [0, -s * 8, 0], head: [Math.sin(t * 8.4) * 4, s * 10, -s * 6],
        leftUpperArm: [-c * 25, 0, 40 + s * 40], rightUpperArm: [c * 25, 0, -40 + s * 40], leftLowerArm: [0, -40 - c * 30, 0], rightLowerArm: [0, 40 - c * 30, 0],
        leftUpperLeg: [-6 - b * 8, 0, 3], rightUpperLeg: [-6 - b * 8, 0, -3], leftLowerLeg: [b * 16, 0, 0], rightLowerLeg: [b * 16, 0, 0],
      }, hipsY: -b * 0.035, expr: { happy: 0.9 },
    };
  },
  dance2: (t) => {
    const s = Math.sin(t * 3.2), c = Math.cos(t * 3.2), b = Math.abs(Math.sin(t * 6.4));
    return {
      bones: {
        hips: [0, 0, s * 12], spine: [0, s * 8, -s * 4], head: [0, -s * 14, s * 5],
        leftUpperArm: [0, -14, 120 + c * 25], rightUpperArm: [0, 14, -120 + c * 25], leftLowerArm: [0, -20 - s * 25, 0], rightLowerArm: [0, 20 - s * 25, 0],
        leftUpperLeg: [-4, 0, 6 + s * 6], rightUpperLeg: [-4, 0, -6 + s * 6], leftLowerLeg: [b * 12, 0, 0], rightLowerLeg: [b * 12, 0, 0],
      }, hipsY: -b * 0.03, expr: { happy: 0.8 },
    };
  },
  hair: (t) => {
    const k = smooth(clamp(t / 0.7, 0, 1)), s = Math.sin(t * 3) * 4 * k;
    return { bones: { rightUpperArm: [-20 * k, 4 * k, -140 * k], rightLowerArm: [0, 125 * k, 0], rightHand: [s, 0, 10 * k], head: [0, 6 * k, -6 * k], neck: [0, 2 * k, 0] }, hipsY: 0, expr: { happy: 0.25 * k }, look: [0.3, 0.2] };
  },
  glance: (t) => {
    const k = Math.sin(clamp(t / 2.4, 0, 1) * Math.PI);
    return { bones: { head: [-2 * k, 16 * k, 0], neck: [0, 8 * k, 0], spine: [0, 4 * k, 0] }, hipsY: 0, look: [0.7 * k, 0.1 * k] };
  },
  sway: (t) => {
    const k = Math.sin(clamp(t / 3, 0, 1) * Math.PI), s = Math.sin(t * 2.2);
    return { bones: { hips: [0, s * 6 * k, s * 5 * k], spine: [0, -s * 4 * k, 0], head: [0, -s * 5 * k, s * 3 * k], leftUpperArm: [0, 0, s * 3 * k], rightUpperArm: [0, 0, s * 3 * k] }, hipsY: 0, expr: { relaxed: 0.2 * k } };
  },
  shy: (t) => ({
    bones: {
      head: [14, 10, 8], neck: [4, 0, 0], spine: [4, 0, 0],
      leftUpperArm: [-32, -8, 18], leftLowerArm: [0, -96, 0], rightUpperArm: [-32, 8, -18], rightLowerArm: [0, 96, 0],
      hips: [0, 0, Math.sin(t * 1.2) * 2],
    }, hipsY: 0, expr: { happy: 0.35, relaxed: 0.2 }, look: [0.4, -0.5],
  }),
  shrug: (t) => {
    const k = smooth(clamp(t / 0.3, 0, 1));
    return {
      bones: { leftShoulder: [0, 0, 14 * k], rightShoulder: [0, 0, -14 * k], leftLowerArm: [0, -60 * k, 0], rightLowerArm: [0, 60 * k, 0], head: [0, 0, 8 * k] },
      hipsY: 0, expr: { relaxed: 0.4 },
    };
  },
  nod: (t) => ({ bones: { head: [Math.sin(t * 7) * 9, 0, 0], neck: [Math.sin(t * 7) * 3, 0, 0] }, hipsY: 0, expr: { happy: 0.3 } }),
  shake: (t) => ({ bones: { head: [0, Math.sin(t * 8) * 14, 0], neck: [0, Math.sin(t * 8) * 5, 0] }, hipsY: 0, expr: { sad: 0.15 } }),
  bow: (t) => {
    const k = Math.sin(clamp(t / 2.2, 0, 1) * Math.PI);
    return { bones: { spine: [k * 18, 0, 0], chest: [k * 12, 0, 0], head: [k * 14, 0, 0], leftUpperArm: [-k * 8, 0, 0], rightUpperArm: [-k * 8, 0, 0] }, hipsY: 0, expr: { relaxed: 0.3 } };
  },
  surprised: (t) => {
    const k = smooth(clamp(t / 0.18, 0, 1));
    return {
      bones: { spine: [-6 * k, 0, 0], head: [-6 * k, 0, 0], leftUpperArm: [-20 * k, 0, 24 * k], rightUpperArm: [-20 * k, 0, -24 * k], leftLowerArm: [0, -50 * k, 0], rightLowerArm: [0, 50 * k, 0] },
      hipsY: 0, expr: { surprised: 1 },
    };
  },
  sad: (t) => ({ bones: { head: [18, 0, 3], neck: [6, 0, 0], spine: [8, 0, 0], leftShoulder: [0, 0, -5], rightShoulder: [0, 0, 5] }, hipsY: -0.008, expr: { sad: 0.8 } }),
  laugh: (t) => {
    const b = Math.sin(t * 17), e = smooth(clamp(t / 0.25, 0, 1));
    return {
      bones: { chest: [b * 3.2 * e, 0, 0], spine: [-4 * e + b * 2 * e, 0, 0], head: [-10 * e + b * 3 * e, 0, Math.sin(t * 5) * 4 * e], hips: [0, 0, Math.sin(t * 8.5) * 2.5 * e],
        rightUpperArm: [-30 * e, 20 * e, -30 * e], rightLowerArm: [0, 120 * e, 0], rightHand: [0, 0, 18 * e] },
      hipsY: Math.abs(b) * 0.006 * e, expr: { happy: 1 }, mouth: (0.45 + 0.4 * Math.abs(Math.sin(t * 8.5))) * e,
    };
  },
  cheer: (t) => {
    const k = Math.abs(Math.sin(t * 4));
    return {
      bones: { rightUpperArm: [0, 14, -140], rightLowerArm: [0, 30 + k * 12, 0], head: [-6, 0, -4], spine: [0, -4, 0], leftUpperArm: [0, -6, -66], },
      hipsY: k * 0.04, expr: { happy: 1 },
    };
  },
  stretch: (t) => {
    const k = Math.sin(clamp(t / 4, 0, 1) * Math.PI), b = Math.sin(t * 2.2);
    return {
      bones: {
        leftUpperArm: [-8 * k, -6 * k, 118 * k + b * 4 * k], rightUpperArm: [-8 * k, 6 * k, -118 * k - b * 4 * k],
        leftLowerArm: [0, -14 * k, 0], rightLowerArm: [0, 14 * k, 0],
        chest: [-7 * k, 0, b * 1.5 * k], spine: [-4 * k, 0, 0], head: [-10 * k, 0, b * 3 * k],
      }, hipsY: 0.006 * k, expr: { relaxed: 0.3 * k },
    };
  },
  yawn: (t) => {
    const k = Math.sin(clamp(t / 3.4, 0, 1) * Math.PI);
    return {
      bones: {
        rightUpperArm: [-58 * k, 24 * k, -16 * k], rightLowerArm: [0, 112 * k, 0], rightHand: [0, 0, 14 * k],
        head: [-8 * k, 0, 6 * k], chest: [-4 * k, 0, 0], spine: [-2 * k, 0, 0],
      }, hipsY: 0, expr: { relaxed: 0.45 * k, surprised: 0.2 * k }, mouth: (0.55 + 0.35 * Math.sin(t * 2.4)) * k,
    };
  },
  clap: (t) => {
    const k = smooth(clamp(t / 0.35, 0, 1)), c = Math.sin(t * 11);
    return {
      bones: {
        leftUpperArm: [-42 * k, -22 * k, 18 * k], rightUpperArm: [-42 * k, 22 * k, -18 * k],
        leftLowerArm: [-6 * k, -96 * k + c * 10 * k, 0], rightLowerArm: [-6 * k, 96 * k - c * 10 * k, 0],
        leftHand: [0, 0, -16 * k - c * 8 * k], rightHand: [0, 0, 16 * k + c * 8 * k],
        chest: [Math.sin(t * 11) * 1.6 * k, 0, 0], head: [Math.sin(t * 5.5) * 3 * k, 0, Math.sin(t * 2.7) * 3 * k],
      }, hipsY: Math.abs(c) * 0.004 * k, expr: { happy: 0.8 * k, relaxed: 0.1 },
    };
  },
  lookAround: (t) => {
    const k = Math.sin(clamp(t / 4.2, 0, 1) * Math.PI), s = Math.sin(t * 1.7);
    return { bones: { head: [Math.sin(t * 0.9) * 3 * k, s * 24 * k, 0], neck: [0, s * 10 * k, 0], spine: [0, s * 4 * k, 0], chest: [0, s * 2 * k, 0] }, hipsY: 0, look: [s * 0.9 * k, 0.12 * k], expr: { relaxed: 0.18 } };
  },
  tilt: (t) => {
    const k = Math.sin(clamp(t / 2.2, 0, 1) * Math.PI);
    return { bones: { head: [-3 * k, 8 * k, 12 * k], neck: [0, 3 * k, 4 * k], chest: [0, 0, 2 * k] }, hipsY: 0, look: [0.25 * k, 0.15 * k], expr: { relaxed: 0.2, happy: 0.2 * k } };
  },
  roll: (t) => {
    const k = Math.sin(clamp(t / 2.4, 0, 1) * Math.PI), s = Math.sin(t * 3);
    return { bones: { leftShoulder: [0, 0, 10 * k * s + 4 * k], rightShoulder: [0, 0, -10 * k * s - 4 * k], chest: [2 * k * s, 0, 0], head: [0, 0, 5 * k * s], neck: [0, 0, 2 * k * s] }, hipsY: 0, expr: { relaxed: 0.3 } };
  },
  walk: (t) => {
    const s = Math.sin(t * 4.4), c = Math.cos(t * 4.4);
    return {
      bones: {
        hips: [0, s * 7, s * 4], spine: [1, -s * 4, 0], chest: [0, -s * 3, 0], head: [0, s * 5, -s * 2],
        leftUpperArm: [s * 28, 0, 4], rightUpperArm: [-s * 28, 0, -4], leftLowerArm: [0, -22 - Math.max(0, s) * 22, 0], rightLowerArm: [0, 22 + Math.max(0, -s) * 22, 0],
        leftUpperLeg: [-s * 26, 0, 0], rightUpperLeg: [s * 26, 0, 0], leftLowerLeg: [Math.max(0, s) * 36, 0, 0], rightLowerLeg: [Math.max(0, -s) * 36, 0, 0],
      }, hipsY: Math.abs(c) * 0.014 - 0.007, rootX: Math.sin(t * 1.6) * 0.18 * smooth(clamp((4 - t) / 0.6, 0, 1)), expr: { relaxed: 0.15 },
    };
  },
  palmOut: (t) => {
    const k = smooth(clamp(Math.min(t / 0.3, (2.6 - t) / 0.45), 0, 1)), s = Math.sin(t * 3.2) * 0.5 + 0.5;
    return { bones: {
      rightUpperArm: [-18 * k, 18 * k, -34 * k], rightLowerArm: [0, 72 * k + s * 10 * k, 0], rightHand: [0, 0, -18 * k],
      leftUpperArm: [-8 * k, -12 * k, 42 * k], leftLowerArm: [0, -92 * k, 0], leftHand: [0, 0, 10 * k],
      head: [2 * k, -4 * k + Math.sin(t * 2.6) * 2 * k, 4 * k], chest: [Math.sin(t * 2.2) * 1.4 * k, 0, 2 * k], spine: [k, 0, 0],
    }, hipsY: Math.sin(t * 2.2) * 0.003 * k, expr: { happy: 0.35 * k, relaxed: 0.1 } };
  },
  handChest: (t) => {
    const k = smooth(clamp(Math.min(t / 0.35, (2.4 - t) / 0.5), 0, 1)), b = Math.sin(t * 2.0);
    return { bones: {
      rightUpperArm: [-26 * k, 16 * k, -22 * k], rightLowerArm: [0, 98 * k + b * 4 * k, 0], rightHand: [0, 0, 14 * k],
      leftUpperArm: [b * 2 * k, -4 * k, 4 * k], leftLowerArm: [0, -16 * k, 0],
      chest: [b * 1.2 * k, 0, 0], head: [3 * k, 0, 7 * k + Math.sin(t * 1.7) * 2 * k], neck: [k, 0, 2 * k],
    }, hipsY: 0, expr: { happy: 0.4 * k, relaxed: 0.15 }, look: [0.1, 0.05] };
  },
  openArms: (t) => {
    const k = smooth(clamp(Math.min(t / 0.32, (3.0 - t) / 0.5), 0, 1)), b = Math.sin(t * 2.4) * k;
    return { bones: {
      leftUpperArm: [-10 * k, -10 * k, 92 * k + b * 4], leftLowerArm: [0, -22 * k, 0], leftHand: [0, 0, -8 * k],
      rightUpperArm: [-10 * k, 10 * k, -92 * k - b * 4], rightLowerArm: [0, 22 * k, 0], rightHand: [0, 0, 8 * k],
      chest: [-2 * k, 0, 0], head: [-3 * k, Math.sin(t * 1.9) * 4 * k, 0],
    }, hipsY: Math.abs(b) * 0.006, expr: { happy: 0.55 * k, surprised: 0.1 * k } };
  },
  spin: (t) => {
    const k = clamp(t / 1.5, 0, 1), e = smooth(k), hop = Math.sin(k * Math.PI), s = Math.sin(t * 10);
    return { bones: {
      hips: [0, 360 * e, 0],
      leftUpperArm: [0, -8, 92 - 20 * hop], rightUpperArm: [0, 8, -92 + 20 * hop],
      leftLowerArm: [0, -18, 0], rightLowerArm: [0, 18, 0], head: [0, 0, s * 2 * hop],
      leftLowerLeg: [hop * 18, 0, 0], rightLowerLeg: [hop * 18, 0, 0],
    }, hipsY: hop * 0.07, expr: { happy: 0.9 } };
  },
  bounce: (t) => {
    const b = Math.abs(Math.sin(t * 6.2)), e = smooth(clamp(t / 0.3, 0, 1));
    return { bones: {
      leftUpperLeg: [-b * 16 * e, 0, 0], rightUpperLeg: [-b * 16 * e, 0, 0], leftLowerLeg: [b * 30 * e, 0, 0], rightLowerLeg: [b * 30 * e, 0, 0],
      spine: [b * 4 * e, 0, Math.sin(t * 3.1) * 4 * e], chest: [b * 2 * e, 0, 0], head: [-b * 4 * e, Math.sin(t * 3.1) * 7 * e, Math.sin(t * 3.1) * 4 * e],
      leftUpperArm: [-10 * e, -14 * e, 38 * e + b * 22 * e], rightUpperArm: [-10 * e, 14 * e, -38 * e - b * 22 * e],
      leftLowerArm: [0, -70 * e - b * 20 * e, 0], rightLowerArm: [0, 70 * e + b * 20 * e, 0],
    }, hipsY: -b * 0.025 * e, expr: { happy: 0.75 * e }, mouth: (0.15 + 0.2 * b) * e };
  },
  sass: (t) => {
    const e = smooth(clamp(Math.min(t / 0.32, (3.2 - t) / 0.5), 0, 1)), s = Math.sin(t * 3.4);
    return { bones: {
      hips: [0, s * 6 * e, s * 10 * e], spine: [0, -s * 5 * e, -s * 6 * e], chest: [0, -s * 3 * e, s * 3 * e],
      head: [Math.sin(t * 1.7) * 3 * e, -s * 8 * e, s * 5 * e],
      rightUpperArm: [-6 * e, 12 * e, 12 * e], rightLowerArm: [0, 104 * e, 0], rightHand: [0, 0, 18 * e],
      leftUpperArm: [-6 * e, -12 * e, 12 * e], leftLowerArm: [0, -104 * e, 0], leftHand: [0, 0, -18 * e],
      leftUpperLeg: [-4 * e, 0, 6 * e + s * 4 * e], rightUpperLeg: [-4 * e, 0, -6 * e + s * 4 * e],
    }, hipsY: 0, expr: { happy: 0.5 * e, relaxed: 0.15 }, look: [0.2, 0.05] };
  },
  pose: (t) => {
    const e = smooth(clamp(Math.min(t / 0.3, (2.4 - t) / 0.45), 0, 1)), s = Math.sin(t * 2.6);
    return { bones: {
      rightUpperArm: [-28 * e, 22 * e, -128 * e], rightLowerArm: [0, 126 * e, 0], rightHand: [0, 0, 12 * e],
      leftUpperArm: [0, 0, 20 * e], leftLowerArm: [0, -96 * e, 0], leftHand: [0, 0, 12 * e],
      head: [-2 * e, 8 * e + s * 3 * e, -9 * e], neck: [0, 3 * e, -3 * e], spine: [0, 4 * e, s * 3 * e], hips: [0, -20 * e + s * 3 * e, s * 5 * e],
    }, hipsY: 0, expr: { happy: 0.6 * e }, look: [0.3, 0.15] };
  },
  ponder: (t) => {
    const e = smooth(clamp(Math.min(t / 0.35, (2.8 - t) / 0.45), 0, 1)), s = Math.sin(t * 1.6);
    return { bones: {
      rightUpperArm: [-32 * e, 30 * e, -62 * e], rightLowerArm: [0, 110 * e, 0], rightHand: [0, 0, 10 * e],
      leftUpperArm: [-6 * e, -10 * e, 34 * e], leftLowerArm: [0, -96 * e, 0], leftHand: [0, 0, 12 * e],
      head: [-6 * e, 6 * e + s * 6 * e, -10 * e + s * 3 * e], neck: [0, 4 * e, -4 * e], spine: [0, 4 * e, s * 2 * e],
    }, hipsY: 0, expr: { relaxed: 0.25 }, look: [-0.2 + s * 0.4, 0.5] };
  },
  giggle: (t) => {
    const b = Math.sin(t * 14), e = smooth(clamp(t / 0.22, 0, 1));
    return {
      bones: { rightUpperArm: [-26 * e, 20 * e, -26 * e], rightLowerArm: [0, 118 * e, 0], rightHand: [0, 0, 16 * e], chest: [b * 1.8 * e, 0, 0], head: [-5 * e + b * 2 * e, 4 * e, Math.sin(t * 7) * 3 * e], leftShoulder: [0, 0, b * 2 * e] },
      hipsY: Math.abs(b) * 0.003 * e, expr: { happy: 0.9 }, mouth: (0.35 + 0.3 * Math.abs(Math.sin(t * 7))) * e,
    };
  },
  point: (t) => {
    const k = smooth(clamp(Math.min(t / 0.35, (2.4 - t) / 0.5), 0, 1));
    return { bones: { rightUpperArm: [0, 16 * k, -92 * k], rightLowerArm: [0, 6 * k, 0], head: [0, -10 * k, 0], neck: [0, -4 * k, 0], spine: [0, -3 * k, 0] }, hipsY: 0, look: [0.7 * k, 0.2 * k], expr: { happy: 0.25 * k } };
  },
};
const LOOPING = new Set(['idle', 'talk', 'listen', 'think', 'work', 'wait', 'worry', 'dance', 'dance2', 'shy', 'sad', 'celebrate', 'cheer', 'wave', 'clap', 'walk']);
const DURATION = { hair: 3.2, glance: 2.4, sway: 3, laugh: 2.6, shrug: 1.6, nod: 1.4, shake: 1.4, bow: 2.4, surprised: 1.6, wave: 3.2, celebrate: 4.5, cheer: 3.5, shy: 3.5, dance: 9, dance2: 9, stretch: 4, yawn: 3.4, clap: 3, lookAround: 4.2, tilt: 2.2, roll: 2.4, walk: 4, giggle: 2, point: 2.4,
  palmOut: 2.6, handChest: 2.4, openArms: 3.0, spin: 1.8, bounce: 3.0, sass: 3.2, pose: 2.4, ponder: 2.8 };
const SPEAK_ACCENTS = ['palmOut', 'handChest', 'openArms', 'tilt', 'nod', 'shrug', 'sway', 'pose', 'handChest', 'palmOut', 'nod', 'glance'];
const THINK_ACCENTS = ['tilt', 'ponder', 'glance', 'nod', 'handChest', 'lookAround', 'tilt'];
const LISTEN_ACCENTS = ['nod', 'tilt', 'glance'];
const LIFE_ACCENTS = ['glance', 'hair', 'sway', 'tilt', 'lookAround', 'nod', 'roll', 'handChest', 'palmOut', 'pose', 'sass', 'bounce', 'giggle', 'glance', 'tilt']; 

const MODE_CLIP = { idle: 'idle', listening: 'listen', thinking: 'think', speaking: 'talk', acting: 'work', waiting: 'wait', error: 'worry' };
const MODE_EXPR = { idle: {}, listening: { relaxed: 0.15 }, thinking: {}, speaking: { happy: 0.12 }, acting: {}, waiting: { relaxed: 0.2 }, error: { sad: 0.5 } };
const MOOD_EXPR = {
  neutral: {}, happy: { happy: 0.7 }, joyful: { happy: 1 }, sad: { sad: 0.7 }, angry: { angry: 0.5 }, surprised: { surprised: 0.8 },
  relaxed: { relaxed: 0.7 }, calm: { relaxed: 0.4 }, focused: { angry: 0.08 }, shy: { happy: 0.3, relaxed: 0.3 },
};
const EXPRS = ['happy', 'sad', 'angry', 'surprised', 'relaxed'];
const VISEMES = ['aa', 'ih', 'ou', 'ee', 'oh'];
const FRAMES = { bust: { y: 1.26, h: 0.92 }, full: { y: 0.84, h: 1.86 }, face: { y: 1.46, h: 0.36 }, wide: { y: 1.0, h: 1.4 } };

// ---------------------------------------------------------------- user-defined (Orion-authored) clips
// { duration, loop, tracks: { bone: [[t,x,y,z],...] }, hips: [[t,y],...], expr: { name: [[t,v],...] } }
function sampleTrack(keys, t, width) {
  if (!keys || !keys.length) return null;
  if (t <= keys[0][0]) return keys[0].slice(1);
  for (let i = 1; i < keys.length; i++) {
    if (t <= keys[i][0]) {
      const a = keys[i - 1], b = keys[i], k = smooth((t - a[0]) / Math.max(1e-4, b[0] - a[0]));
      const out = []; for (let j = 1; j <= width; j++) out.push(a[j] + (b[j] - a[j]) * k); return out;
    }
  }
  return keys[keys.length - 1].slice(1);
}
function customClip(def) {
  return (t) => {
    const tt = def.loop ? t % def.duration : Math.min(t, def.duration);
    const bones = {};
    for (const b in def.tracks || {}) { const v = sampleTrack(def.tracks[b], tt, 3); if (v) bones[b] = v; }
    const h = sampleTrack(def.hips, tt, 1);
    const expr = {};
    for (const e in def.expr || {}) { const v = sampleTrack(def.expr[e], tt, 1); if (v) expr[e] = v[0]; }
    return { bones, hipsY: h ? h[0] : 0, expr };
  };
}

// ---------------------------------------------------------------- the character
class Character {
  constructor(canvasHost) {
    this.el = canvasHost;
    this.renderer = new THREE.WebGLRenderer({ alpha: true, antialias: true, powerPreference: 'low-power', preserveDrawingBuffer: false });
    this.renderer.setClearColor(0x000000, 0);
    this.renderer.outputColorSpace = THREE.SRGBColorSpace;
    this.el.appendChild(this.renderer.domElement);
    this.scene = new THREE.Scene();
    this.camera = new THREE.PerspectiveCamera(26, 1, 0.05, 20);
    const sun = new THREE.DirectionalLight(0xffffff, Math.PI * 0.72); sun.position.set(0.6, 1.2, 1.4); this.scene.add(sun);
    const rim = new THREE.DirectionalLight(0x8fb8ff, Math.PI * 0.35); rim.position.set(-1.2, 1.0, -1.0); this.scene.add(rim);
    this.scene.add(new THREE.AmbientLight(0xffffff, 0.3));
    this.lookTarget = new THREE.Object3D(); this.scene.add(this.lookTarget);
    this.vrm = null; this.bones = {}; this.cur = {}; this.restY = 0;
    this.mode = 'idle'; this.mood = 'neutral'; this.frame = 'bust'; this.frameCur = { ...FRAMES.bust };
    this.clips = { ...CLIPS }; this.custom = {};
    this.active = null; // { name, t0, until, loop }
    this.accent = null; this.nextAccent = 0; this.sceneX = 0; // small automatic gestures between commands
    this.moodUntil = 0; this.poseMouth = 0; this.exprCur = {}; this.mouth = { level: 0, target: 0, vis: 0, visW: 0, queue: [], lastOnset: 0, until: 0 };
    this.look = { x: 0, y: 0, tx: 0, ty: 0 };
    this.point = null; // { x, y, until }
    this.blinkAt = 2; this.blinkT = -1; this.idleAt = 9;
    this.fps = 40; this.last = 0; this.running = false; this.t = 0; this.paused = false; this.fast = 0;
    this.size();
    addEventListener('resize', () => this.size());
    this.renderer.domElement.addEventListener('pointerdown', () => host().onTap());
  }

  size() {
    const w = Math.max(16, this.el.clientWidth || innerWidth), h = Math.max(16, this.el.clientHeight || innerHeight);
    this.renderer.setPixelRatio(Math.min(devicePixelRatio || 1, 2));
    this.renderer.setSize(w, h, false);
    this.renderer.domElement.style.width = '100%'; this.renderer.domElement.style.height = '100%';
    this.camera.aspect = w / h; this.camera.updateProjectionMatrix();
  }

  async load(url) {
    const loader = new GLTFLoader();
    loader.register((p) => new VRMLoaderPlugin(p));
    const gltf = await loader.loadAsync(url);
    const vrm = gltf.userData.vrm;
    if (!vrm) throw new Error('not a VRM file');
    VRMUtils.removeUnnecessaryVertices(gltf.scene);
    VRMUtils.combineSkeletons(gltf.scene);
    VRMUtils.rotateVRM0(vrm);
    if (this.vrm) { this.scene.remove(this.vrm.scene); VRMUtils.deepDispose(this.vrm.scene); }
    this.vrm = vrm; this.scene.add(vrm.scene);
    vrm.scene.traverse((o) => { o.frustumCulled = false; });
    this.bones = {}; this.cur = {};
    const h = vrm.humanoid;
    for (const name of Object.keys(h.humanBones || {})) { const n = h.getNormalizedBoneNode(name); if (n) this.bones[name] = n; }
    this.restY = this.bones.hips ? this.bones.hips.position.y : 0.9;
    try { const hd = vrm.humanoid.getRawBoneNode('head'); if (hd) hd.scale.setScalar(0.95); } catch (e) {}
    if (vrm.lookAt) { vrm.lookAt.target = this.lookTarget; }
    this.expr = vrm.expressionManager;
    this.applyPose(0, true);
    return vrm;
  }

  // ---- commands
  cmd(c) {
    try {
      switch (c.a) {
        case 'state': this.mode = MODE_CLIP[c.mode] ? c.mode : 'idle'; this.nextAccent = 0; if (this.mode === 'speaking') { this.mouth.until = 0; } break;
        case 'mood': this.mood = MOOD_EXPR[c.v] ? c.v : 'neutral'; this.moodUntil = c.ttl ? performance.now() + c.ttl : 0; break;
        case 'play': this.play(c.v, c.seconds, c.loop); break;
        case 'stop': this.active = null; this.accent = null; this.point = null; break;
        case 'mouth': this.mouth.target = clamp(+c.v || 0, 0, 1); this.mouth.until = performance.now() + 220; break;
        case 'speak': this.speak(c.text || '', c.ms); break;
        case 'look': this.look.tx = clamp(+c.x || 0, -1, 1); this.look.ty = clamp(+c.y || 0, -1, 1); break;
        case 'point': this.point = { x: clamp(+c.x || 0, -1, 1), y: clamp(+c.y || 0, -1, 1), until: performance.now() + (c.ms || 3500) }; break;
        case 'frame': this.frame = FRAMES[c.v] ? c.v : 'bust'; document.body.dataset.frame = this.frame; break;
        case 'fps': this.fps = clamp(+c.v || 30, 10, 60); break;
        case 'define': this.define(c.name, c.clip); break;
        case 'pause': this.paused = true; break;
        case 'resume': this.paused = false; break;
        case 'model': return this.load(c.url).then(() => host().onReady(this.info()));
        default: break;
      }
    } catch (e) { host().onError(String(e && e.message || e)); }
    return null;
  }

  define(name, def) {
    if (!name || !def || !def.duration) throw new Error('clip needs a name and a duration');
    this.custom[name] = def; this.clips[name] = customClip(def); host().onClip(JSON.stringify(Object.keys(this.custom)));
  }

  play(name, seconds, loop) {
    if (!this.clips[name]) { host().onError('unknown motion ' + name); return; }
    const isLoop = loop != null ? !!loop : (this.custom[name] ? !!this.custom[name].loop : LOOPING.has(name));
    const dur = seconds || (this.custom[name] ? this.custom[name].duration : (DURATION[name] || 4));
    this.active = { name, t0: this.t, until: this.t + dur, loop: isLoop };
    this.fast = /dance|celebrate|cheer/.test(name) ? 1 : 0;
  }

  speak(text, ms) {
    const vowels = (text.toLowerCase().match(/[aeiou]/g) || []);
    this.mouth.queue = vowels.map((v) => ({ a: 'aa', e: 'ee', i: 'ih', o: 'oh', u: 'ou' }[v]));
    this.mouth.until = performance.now() + (ms || Math.min(20000, 90 * text.length));
    this.mouth.script = true;
  }

  info() { return { bones: Object.keys(this.bones).length, expressions: this.expr ? Object.keys(this.expr.expressionMap || {}).length : 0, clips: Object.keys(this.clips) }; }

  // ---- pose
  pose(t) {
    const mix = (A, B, w) => {
      const o = {};
      for (const k of new Set([...Object.keys(A || {}), ...Object.keys(B || {})])) {
        const x = (A && A[k]) || [0, 0, 0], y = (B && B[k]) || [0, 0, 0];
        o[k] = [x[0] + (y[0] - x[0]) * w, x[1] + (y[1] - x[1]) * w, x[2] + (y[2] - x[2]) * w];
      }
      return o;
    };
    const base = (this.clips[MODE_CLIP[this.mode]] || this.clips.idle)(t);
    const out = { bones: base.bones || {}, hipsY: base.hipsY || 0, rootX: base.rootX || 0, expr: { ...(base.expr || {}) }, look: base.look || null, mouth: base.mouth || 0 };
    if (this.mode !== 'idle') for (const e in MODE_EXPR[this.mode]) out.expr[e] = Math.max(out.expr[e] || 0, MODE_EXPR[this.mode][e]);
    // Small automatic accents keep her body moving between commands: while she talks, thinks, listens or rests.
    const ac = this.accent;
    if (ac) {
      const el = t - ac.t0, left = ac.dur - el;
      if (left <= 0 || el < 0) this.accent = null;
      else {
        const w = smooth(clamp(Math.min(el / 0.32, left / 0.45), 0, 1)) * (ac.w || 1);
        const ov = this.clips[ac.name](el, 1);
        out.bones = mix(out.bones, ov.bones, w);
        out.hipsY += ((ov.hipsY || 0) - out.hipsY) * w;
        out.rootX += ((ov.rootX || 0) - (out.rootX || 0)) * w;
        for (const e in (ov.expr || {})) out.expr[e] = Math.max(out.expr[e] || 0, ov.expr[e] * w);
        if (ov.look && w > 0.5) out.look = ov.look;
        if (ov.mouth) out.mouth = Math.max(out.mouth, ov.mouth * w);
      }
    }
    const a = this.active;
    if (a) {
      const el = t - a.t0, left = a.until - t;
      if (left <= 0) this.active = null;
      else {
        // The chosen motion eases in fast and settles a little slower, so she answers at once and still lands softly.
        const w = smooth(clamp(Math.min(el / 0.24, left / 0.42), 0, 1));
        const ov = this.clips[a.name](el, 1);
        out.bones = mix(out.bones, ov.bones, w);
        out.hipsY += ((ov.hipsY || 0) - out.hipsY) * w;
        out.rootX += ((ov.rootX || 0) - (out.rootX || 0)) * w;
        for (const e in (ov.expr || {})) out.expr[e] = Math.max(out.expr[e] || 0, ov.expr[e] * w);
        if (ov.look && w > 0.5) out.look = ov.look;
        if (ov.mouth) out.mouth = Math.max(out.mouth, ov.mouth * w);
      }
    }
    this.poseMouthRaw = out.mouth;
    if (this.point && performance.now() < this.point.until) {
      // Arm toward a direction in the screen plane (x right, y up). Her right arm is on the viewer's left.
      const p = this.point, useRight = p.x <= 0.1, side = useRight ? 'right' : 'left', sgn = useRight ? 1 : -1;
      const elev = Math.atan2(p.y, Math.max(0.15, Math.abs(p.x))) / D; // degrees above horizontal, in the screen plane
      const e = clamp(elev, -70, 85);                                      // total arm angle above horizontal
      out.bones[side + 'UpperArm'] = [0, useRight ? 16 : -16, useRight ? -(e + 68) : (e + 68)];
      out.bones[side + 'LowerArm'] = [0, 0, 0];
      out.bones[side + 'Hand'] = [0, 0, 0];
      const h0 = out.bones.head || [0, 0, 0];
      out.bones.head = [h0[0] - p.y * 5, h0[1] - p.x * 10, h0[2]];
      out.look = [p.x, p.y];
      out.expr.happy = Math.max(out.expr.happy || 0, 0.25);
    }
    return out;
  }

  applyPose(dt, snap) {
    const t = this.t, p = this.pose(t), q = new THREE.Quaternion(), e = new THREE.Euler();
    this.poseMouth = p.mouth || 0;
    if (this.moodUntil && performance.now() > this.moodUntil) { this.mood = 'neutral'; this.moodUntil = 0; }
    const speed = this.fast ? 1.5 : 1;
    const rate = (n) => (/^(hips|spine|chest)$/.test(n) ? 5.5 : /Leg|Foot|Toes/.test(n) ? 8 : /Shoulder/.test(n) ? 7 : /UpperArm/.test(n) ? 8 : /LowerArm/.test(n) ? 10 : /Hand|Thumb|Index|Middle|Ring|Little/.test(n) ? 13 : n === 'neck' ? 8 : 10.5) * speed;
    const k = snap ? 1 : 1;
    for (const name in this.bones) {
      const b = BASE[name] || [0, 0, 0], o = p.bones[name] || [0, 0, 0];
      e.set((b[0] + o[0]) * D, (b[1] + o[1]) * D, (b[2] + o[2]) * D, 'XYZ'); q.setFromEuler(e);
      const cur = this.cur[name] || (this.cur[name] = q.clone());
      cur.slerp(q, snap ? 1 : 1 - Math.exp(-dt * rate(name))); this.bones[name].quaternion.copy(cur);
    }
    if (this.bones.hips) { const target = this.restY + p.hipsY; this.bones.hips.position.y += (target - this.bones.hips.position.y) * (snap ? 1 : 1 - Math.exp(-dt * 6 * speed)); }
    // A clip can step her sideways; the movement eases so she never snaps back to the center.
    if (this.vrm && this.vrm.scene) {
      const tx = p.rootX || 0;
      this.sceneX += (tx - this.sceneX) * (snap ? 1 : 1 - Math.exp(-dt * 5));
      this.vrm.scene.position.x = this.sceneX;
    }

    // look: eyes through the VRM look-at target, a little head follows
    const lk = p.look || [this.look.tx, this.look.ty];
    this.look.x += (lk[0] - this.look.x) * Math.min(1, dt * 5); this.look.y += (lk[1] - this.look.y) * Math.min(1, dt * 5);
    const drift = this.mode === 'idle' && !this.active ? [noise(t * 0.5, 1) * 0.35, noise(t * 0.4, 2) * 0.18] : [0, 0];
    this.lookTarget.position.set((this.look.x + drift[0]) * 0.6, 1.45 + (this.look.y + drift[1]) * 0.35, 1.2);
    if (this.bones.head && !snap) {
      const hq = new THREE.Quaternion().setFromEuler(new THREE.Euler(-(this.look.y + drift[1]) * 6 * D, (this.look.x + drift[0]) * 10 * D, 0));
      this.bones.head.quaternion.multiply(hq);
    }

    // expressions: blink, mood, state, motion, mouth
    if (this.expr) {
      const want = {};
      const add = (src) => { for (const n in src) want[n] = Math.max(want[n] || 0, src[n]); };
      add(MOOD_EXPR[this.mood] || {}); add(p.expr);
      const ke = snap ? 1 : 1 - Math.exp(-dt * 7);
      for (const n of EXPRS) { const c = this.exprCur[n] || 0, v = c + ((want[n] || 0) - c) * ke; this.exprCur[n] = v; this.expr.setValue(n, v); }
      // blink
      if (this.blinkT < 0 && t > this.blinkAt) { this.blinkT = 0; }
      let bl = 0;
      if (this.blinkT >= 0) { this.blinkT += dt; bl = Math.sin(clamp(this.blinkT / 0.16, 0, 1) * Math.PI); if (this.blinkT > 0.16) { this.blinkT = -1; this.blinkAt = t + 2 + Math.random() * 4; } }
      this.expr.setValue('blink', Math.max(bl, (this.exprCur.happy || 0) > 0.8 ? 0.0 : 0));
      this.updateMouth(dt, t);
    }
  }

  updateMouth(dt, t) {
    const m = this.mouth, now = performance.now();
    const talking = this.mode === 'speaking';
    let target = now < m.until ? m.target : 0;
    const pm = this.poseMouth || 0;
    let fake = false;
    if (m.script && now < m.until) { target = 0.35 + 0.65 * Math.abs(Math.sin(t * 7 * Math.PI)); fake = true; }
    else if (talking && now >= m.until) { target = 0.3 + 0.55 * Math.abs(Math.sin(t * 8.5) * Math.sin(t * 2.7 + 1)); fake = true; }
    if (now >= m.until) m.script = false;

    // Energy and emphasis from the voice (real level when there is one, a plausible rhythm when there is not).
    const V = VOICE;
    const talkingNow = talking || now < m.until;
    const rise = target - (m.prev || 0); m.prev = target;
    V.e += (target - V.e) * Math.min(1, dt * (target > V.e ? 24 : 7));
    // While she talks she keeps a steady conversational rhythm, so her body and hands move even between loud syllables.
    if (talkingNow) {
      const beatI = Math.floor(t * 2.6);
      if (beatI !== V.beatI) {
        V.beatI = beatI;
        V.beat = Math.max(V.beat, 0.35 + 0.4 * Math.min(1, target + 0.35));
        if (target > 0.2 || Math.random() < 0.7) {
          const side = Math.random(), power = 0.55 + 0.45 * Math.min(1, target + 0.25);
          if (side < 0.42) V.gR = Math.min(1, V.gR + power);
          else if (side < 0.84) V.gL = Math.min(1, V.gL + power);
          else { V.gR = Math.min(1, V.gR + power * 0.8); V.gL = Math.min(1, V.gL + power * 0.8); }
        }
      }
      V.e = Math.max(V.e, 0.22 + 0.18 * Math.sin(t * 2.6));
    }
    if (rise > (fake ? 0.12 : 0.18) && target > 0.5 && now - V.lastBeat > (fake ? 520 : 300) && (!fake || Math.random() < 0.55)) {
      V.lastBeat = now; V.beat = 1;
      if (target > 0.72 || Math.random() < 0.4) {
        const side = Math.random();
        if (side < 0.45) V.gR = Math.min(1, V.gR + 0.9); else if (side < 0.9) V.gL = Math.min(1, V.gL + 0.9); else { V.gR = Math.min(1, V.gR + 0.6); V.gL = Math.min(1, V.gL + 0.6); }
      }
    }
    V.beat *= Math.exp(-dt * 5); V.gR *= Math.exp(-dt * 1.7); V.gL *= Math.exp(-dt * 1.7);
    if (!talking && now >= m.until) V.e *= Math.exp(-dt * 6);

    // Mouth shape follows how open the voice is: wide vowels when loud, narrow when soft.
    const lvl = Math.max(target, pm);
    if (!m.vis) m.vis = 'aa';
    const bIdx = Math.floor(t * (fake ? 7 : 9));
    if (bIdx !== m.lastOnset && lvl > 0.22) {
      m.lastOnset = bIdx;
      m.vis = (m.queue.length && fake) ? m.queue.shift() : lvl > 0.72 ? (rise >= 0 ? 'aa' : 'oh') : lvl > 0.5 ? (bIdx % 2 ? 'ee' : 'ih') : (bIdx % 3 ? 'ou' : 'ih');
    }
    m.level += (lvl - m.level) * Math.min(1, dt * 20);
    for (const v of VISEMES) {
      const goal = v === m.vis ? m.level * (v === 'aa' ? 0.95 : 0.8) : 0;
      this.mouthCur = this.mouthCur || {}; const c = this.mouthCur[v] || 0; const nv = c + (goal - c) * Math.min(1, dt * 22); this.mouthCur[v] = nv; this.expr.setValue(v, nv);
    }
  }

  // ---- loop
  start() {
    if (this.running) return; this.running = true;
    const tick = (now) => {
      requestAnimationFrame(tick);
      if (this.paused || document.hidden || !this.vrm) return;
      const busy = this.fast || this.active || this.accent || this.point || this.mode !== 'idle';
      const fps = this.fast ? Math.max(this.fps, 50) : busy ? Math.max(this.fps, 45) : this.fps;
      if (now - this.last < 1000 / fps - 2) return;
      const dt = Math.min(0.1, (now - this.last) / 1000 || 0.033); this.last = now; this.t += dt;
      this.updateAccents(now);
      if (!this.active || !/dance|celebrate|cheer/.test(this.active.name)) this.fast = 0;
      this.applyPose(dt, false);
      this.vrm.update(dt);
      this.updateCamera(dt);
      this.renderer.render(this.scene, this.camera);
    };
    requestAnimationFrame(tick);
  }

  updateAccents(now) {
    if (this.accent || this.active || this.point) return;
    if (!this.nextAccent) this.nextAccent = now + 1200 + Math.random() * 1600;
    if (now < this.nextAccent) return;
    const speaking = this.mode === 'speaking', thinking = this.mode === 'thinking' || this.mode === 'acting';
    const names = speaking ? SPEAK_ACCENTS : thinking ? THINK_ACCENTS : this.mode === 'listening' ? LISTEN_ACCENTS : LIFE_ACCENTS;
    const name = names[Math.floor(Math.random() * names.length)];
    const span = speaking ? 1400 + Math.random() * 700 : thinking ? 1600 + Math.random() * 700 : 1900 + Math.random() * 900;
    this.accent = { name, t0: this.t, dur: Math.min(span / 1000, DURATION[name] || 2.8), w: speaking ? 0.9 : 1 };
    this.nextAccent = now + (speaking ? 1100 + Math.random() * 1200 : thinking ? 1500 + Math.random() * 1300 : 2200 + Math.random() * 2300);
  }

  updateCamera(dt) {
    const f = FRAMES[this.frame], k = Math.min(1, dt * 4);
    this.frameCur.y += (f.y - this.frameCur.y) * k; this.frameCur.h += (f.h - this.frameCur.h) * k;
    const fov = this.camera.fov * D, aspect = this.camera.aspect;
    // Fit the framed height; if the window is narrow, make sure the width still fits.
    const needW = { full: 1.25, bust: 0.95, wide: 1.05, face: 0.34 }[this.frame] || 0.95;
    const distH = this.frameCur.h / 2 / Math.tan(fov / 2), distW = needW / 2 / (Math.tan(fov / 2) * aspect);
    const dist = Math.max(distH, distW);
    this.camera.position.set(0, this.frameCur.y, dist); this.camera.lookAt(0, this.frameCur.y, 0);
  }
}

// ---------------------------------------------------------------- boot
const stage = document.getElementById('stage');
const ch = new Character(stage);
window.OrionChar = {
  cmd: (c) => ch.cmd(typeof c === 'string' ? JSON.parse(c) : c),
  character: ch,
  ready: false,
};
const q = new URLSearchParams(location.search);
ch.load(q.get('model') || 'model.vrm').then(() => {
  window.OrionChar.ready = true; ch.start(); host().onReady(ch.info());
}).catch((e) => host().onError('load failed: ' + (e && e.message || e)));
