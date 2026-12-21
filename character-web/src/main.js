// Orion's 3D character: a VRM model driven by procedural, blendable motion. Everything the app can ask for goes through
// window.OrionChar.cmd({...}). Poses are bone offsets in degrees from a relaxed base pose; every frame the pose is
// eased toward its target, so any change of state, mood or motion blends instead of snapping.
import * as THREE from 'three';
import { GLTFLoader } from 'three/examples/jsm/loaders/GLTFLoader.js';
import { VRMLoaderPlugin, VRMUtils } from '@pixiv/three-vrm';
import { VRMAnimationLoaderPlugin, createVRMAnimationClip } from '@pixiv/three-vrm-animation';
import { Room } from './room.js';
import { MotionDirector } from './motion.js';
import { Layers, Life, GESTURES, GESTURE_NAMES, sampleSpline } from './behavior.js';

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
      chest: [Math.sin(t * 1.5) * 1.2, 0, 0], spine: [Math.sin(t * 1.5 + 0.4) * 0.8, noise(t, 1) * 1.5, 0],
      hips: [0, noise(t * 0.3, 9) * 2.2, Math.sin(t * 0.5) * 1.8], neck: [noise(t * 0.4, 5) * 1.5, noise(t * 0.35, 6) * 3, 0],
      head: [noise(t * 0.45, 7) * 2, noise(t * 0.3, 8) * 4, noise(t * 0.5, 2) * 1.5],
      leftShoulder: [0, 0, Math.sin(t * 1.5) * 0.8], rightShoulder: [0, 0, -Math.sin(t * 1.5 + 0.3) * 0.8],
      leftUpperArm: [Math.sin(t * 1.5) * 1.2, noise(t * 0.5, 3) * 2, noise(t * 0.4, 4) * 1.5], rightUpperArm: [Math.sin(t * 1.5 + 0.3) * 1.2, -noise(t * 0.5, 5) * 2, -noise(t * 0.4, 6) * 1.5],
      leftLowerArm: [0, noise(t * 0.6, 1) * 3, 0], rightLowerArm: [0, noise(t * 0.6, 2) * 3, 0],
    }, hipsY: Math.sin(t * 1.5) * 0.002, expr: { relaxed: 0.16 },
  }),
  talk: (t) => {
    const e = VOICE.e, bt = VOICE.beat, gr = VOICE.gR, gl = VOICE.gL;
    return {
      bones: {
        chest: [Math.sin(t * 1.5) * 1.2 + e * 1.6, 0, 0], spine: [bt * 1.6, noise(t, 2) * 2.2, 0],
        neck: [bt * 3.2 - e * 1, noise(t * 1.2, 3) * 2.5, 0],
        head: [bt * 5 - e * 1.5, noise(t * 1.6, 4) * 3.5 + (gr - gl) * 2, noise(t, 6) * 1.8 + (gl - gr) * 2],
        // Hands wait low and lift only on an emphasis, the elbow opening forward, then settle back.
        rightUpperArm: [-4 - gr * 16, 6 + gr * 14, -4 - gr * 26 + noise(t * 1.4, 9) * 2.5], rightLowerArm: [0, 28 + gr * 46 + bt * 6, 0], rightHand: [noise(t * 2, 8) * 8 + gr * 10, 0, gr * 8],
        leftUpperArm: [-3 - gl * 14, -5 - gl * 12, 4 + gl * 24 + noise(t * 1.3, 10) * 2.5], leftLowerArm: [0, -26 - gl * 44 - bt * 6, 0], leftHand: [noise(t * 2, 11) * 8 + gl * 10, 0, -gl * 8],
      }, hipsY: bt * 0.004,
    };
  },
  listen: (t) => ({
    bones: {
      head: [Math.max(0, Math.sin(t * 1.1)) * 5, 0, 5 + Math.sin(t * 0.6) * 1.5], neck: [2, 0, 2],
      chest: [Math.sin(t * 1.5) * 1.2, 0, 0], spine: [2, 0, 0],
    }, hipsY: 0,
  }),
  think: (t) => ({
    bones: {
      head: [-4, 9 + Math.sin(t * 0.5) * 3, -7], neck: [0, 5, -3], spine: [0, 3, 0],
      rightUpperArm: [-30, 30, -62], rightLowerArm: [0, 104, 0], rightHand: [0, 0, 10],
      leftUpperArm: [-15, -10, 14], leftLowerArm: [0, -58, 0],
      chest: [Math.sin(t * 1.5) * 1, 0, 0],
    }, hipsY: 0, expr: { relaxed: 0.2 }, look: [-0.5, 0.6],
  }),
  work: (t) => {
    const k1 = Math.sin(t * 13) * 5, k2 = Math.sin(t * 11 + 1) * 5;
    return {
      bones: {
        head: [14, noise(t, 2) * 5, 0], neck: [6, 0, 0], spine: [6, 0, 0], chest: [4, 0, 0],
        leftUpperArm: [0, -34, 12], leftLowerArm: [0, -72 + k1, 0], leftHand: [k1, 0, 0],
        rightUpperArm: [0, 34, -12], rightLowerArm: [0, 72 + k2, 0], rightHand: [k2, 0, 0],
      }, hipsY: 0, look: [0, -0.45],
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
};
const LOOPING = new Set(['idle', 'talk', 'listen', 'think', 'work', 'wait', 'worry', 'dance', 'dance2', 'shy', 'sad', 'celebrate', 'cheer', 'wave']);
const DURATION = { hair: 3.2, glance: 2.4, sway: 3, laugh: 2.6, shrug: 1.6, nod: 1.4, shake: 1.4, bow: 2.4, surprised: 1.6, wave: 3.2, celebrate: 4.5, cheer: 3.5, shy: 3.5, dance: 9, dance2: 9 };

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
    for (const b in def.tracks || {}) { const v = sampleSpline(def.tracks[b], tt, 3); if (v) bones[b] = v; }
    const h = sampleSpline(def.hips || [], tt, 1);
    const expr = {};
    for (const e in def.expr || {}) { const v = sampleSpline(def.expr[e], tt, 1); if (v) expr[e] = v[0]; }
    return { bones, hipsY: h ? h[0] : 0, expr };
  };
}

// An Orion-authored motion with a "layer" plays on top of what she is doing: hands and arms take over, the rest is added.
function customToGesture(def) {
  const arm = {}, add = {};
  for (const b in def.tracks || {}) (/Arm|Hand|Shoulder|Thumb|Index|Middle|Ring|Little/.test(b) ? arm : add)[b] = def.tracks[b];
  const g = { dur: def.duration, arm, add, both: def.layer === 'both', hips: def.hips, expr: def.expr, mouth: def.mouth, look: def.look };
  return g;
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
    const amb = new THREE.AmbientLight(0xffffff, 0.3); this.scene.add(amb);
    this.room = new Room(this.scene, { sun, rim, ambient: amb }); this.sceneOn = false; this.push = { cur: 1, target: 1, until: 0 };
    this.lookTarget = new THREE.Object3D(); this.scene.add(this.lookTarget);
    this.vrm = null; this.bones = {}; this.cur = {}; this.restY = 0;
    this.mode = 'idle'; this.mood = 'neutral'; this.frame = 'bust'; this.frameCur = { ...FRAMES.bust };
    this.clips = { ...CLIPS }; this.custom = {};
    this.active = null; // { name, t0, until, loop }
    this.moodUntil = 0; this.poseMouth = 0; this.exprCur = {}; this.mouth = { level: 0, target: 0, vis: 0, visW: 0, queue: [], lastOnset: 0, until: 0 };
    this.look = { x: 0, y: 0, tx: 0, ty: 0 };
    this.point = null; // { x, y, until }
    this.blinkAt = 2; this.blinkT = -1; this.idleAt = 9;
    this.layers = new Layers(); this.lifeOut = null; this.hipsX = 0;
    this.fps = 30; this.last = 0; this.running = false; this.t = 0; this.paused = false; this.fast = 0;
    this.life = new Life(this);
    this.motion = new MotionDirector();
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

  // ---- .vrma mocap clips (VRM Animation). Plays over the procedural body; ends with a fade back to it.
  async playVrma(url, loop, speed) {
    if (!this.vrm || !url) return;
    try {
      const loader = new GLTFLoader();
      loader.register((p) => new VRMAnimationLoaderPlugin(p));
      const gltf = await loader.loadAsync(url);
      const anim = gltf.userData.vrmAnimations && gltf.userData.vrmAnimations[0];
      if (!anim) throw new Error('no vrm animation in file');
      this.stopVrma();
      const clip = createVRMAnimationClip(anim, this.vrm);
      this.mixer = this.mixer || new THREE.AnimationMixer(this.vrm.scene);
      const a = this.mixer.clipAction(clip);
      a.setLoop(loop ? THREE.LoopRepeat : THREE.LoopOnce, loop ? Infinity : 1);
      a.clampWhenFinished = false;
      a.timeScale = clamp(+speed || 1, 0.25, 2.5);
      a.reset().fadeIn(0.35).play();
      this.vrmaAction = a;
      this.vrmaDone = () => { try { a.fadeOut(0.5); } catch (e) {} setTimeout(() => { if (this.vrmaAction === a) this.stopVrma(); }, 600); };
      if (!loop) { const dur = clip.duration / a.timeScale; this.vrmaTimer = setTimeout(() => this.vrmaDone && this.vrmaDone(), Math.max(0, (dur - 0.5) * 1000)); }
      this.fast = 1;
      if (window.OrionHost && OrionHost.onEvent) OrionHost.onEvent('vrma_started');
    } catch (e) {
      if (window.OrionHost && OrionHost.onEvent) OrionHost.onEvent('vrma_failed:' + String(e && e.message || e).slice(0, 80));
    }
  }
  stopVrma() {
    clearTimeout(this.vrmaTimer);
    if (this.vrmaAction && this.mixer) { try { this.vrmaAction.stop(); this.mixer.uncacheAction(this.vrmaAction.getClip()); } catch (e) {} }
    this.vrmaAction = null; this.vrmaDone = null;
  }

  // ---- outfit: tint clothing materials by name. {top, bottom, shoes, hair} as '#rrggbb'; {reset:1} restores.
  outfit(c) {
    if (!this.vrm) return;
    const parts = { top: /^Tops/i, bottom: /^Bottoms/i, shoes: /^Shoes/i, hair: /^(Hair|HairBack)_/i };
    this.vrm.scene.traverse((o) => {
      if (!o.isMesh) return;
      const mats = Array.isArray(o.material) ? o.material : [o.material];
      for (const m of mats) {
        if (!m || !m.color) continue;
        if (!m.userData.baseColor) m.userData.baseColor = m.color.clone();
        for (const k of Object.keys(parts)) {
          if (!parts[k].test(m.name || '')) continue;
          if (c.reset) m.color.copy(m.userData.baseColor);
          else if (c[k]) { try { m.color.set(c[k]); m.color.multiply(new THREE.Color(1.0, 1.0, 1.0)); } catch (e) {} }
          m.needsUpdate = true;
        }
      }
    });
  }

  // ---- commands
  cmd(c) {
    try {
      switch (c.a) {
        case 'state': this.mode = MODE_CLIP[c.mode] ? c.mode : 'idle'; if (this.mode === 'speaking') { this.mouth.until = 0; } break;
        case 'mood': this.mood = MOOD_EXPR[c.v] ? c.v : 'neutral'; this.moodUntil = c.ttl ? performance.now() + c.ttl : 0; break;
        case 'play': this.play(c.v, c.seconds, c.loop); break;
        case 'stop': this.stopVrma(); this.active = null; this.point = null; this.layers.clear(this.t); this.life.stopSaying(); break;
        case 'scene': this.sceneOn = c.v === 'room'; this.room.show(this.sceneOn); break;
        case 'push': this.pushIn(c.k || 1.1, c.seconds || 1.6); break;
        case 'gesture': this.gesture(c.name || c.v, c); break;
        case 'vrma': this.playVrma(c.url, c.loop, c.speed); break;
        case 'outfit': this.outfit(c); break;
        case 'signal': this.life.signal(c.kind, c.detail); break;
        case 'say': this.life.sayText(c.text, c.ms); this.life.mind.affect('say', c.text, this.t); this.motionEvent(); break;
        case 'affect': this.life.mind.affect(c.role === 'hear' ? 'hear' : 'say', c.text || '', this.t); this.motionEvent(); break;
        case 'clip': if (this.motion) this.motion.play(c.name, c.speed); break;
        case 'intent': this.life.mind.intent({ v: c.v, a: c.ar, e: c.e, q: c.q, surprise: c.surprise }); break;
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

  gesture(name, o) {
    if (GESTURES[name]) { this.life.gesture(name, { side: o && o.side === 'L' ? 'L' : o && o.side === 'R' ? 'R' : undefined, k: o && o.k, seconds: o && o.seconds }); return; }
    const d = this.custom[name];
    if (d && d.layer) { this.layers.start(customToGesture(d), this.t, { side: 'R', k: (o && o.k) || 1, seconds: o && o.seconds }); return; }
    host().onError('unknown gesture ' + name);
  }

  play(name, seconds, loop) {
    if (GESTURES[name] || (this.custom[name] && this.custom[name].layer)) { this.gesture(name, { seconds }); return; }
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

  info() { return { bones: Object.keys(this.bones).length, expressions: this.expr ? Object.keys(this.expr.expressionMap || {}).length : 0, clips: Object.keys(this.clips).concat(GESTURE_NAMES) }; }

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
    const out = { bones: base.bones || {}, hipsY: base.hipsY || 0, expr: { ...(base.expr || {}) }, look: base.look || null, mouth: base.mouth || 0 };
    if (this.mode !== 'idle') for (const e in MODE_EXPR[this.mode]) out.expr[e] = Math.max(out.expr[e] || 0, MODE_EXPR[this.mode][e]);
    const a = this.active;
    if (a) {
      const el = t - a.t0, left = a.until - t;
      if (left <= 0) this.active = null;
      else {
        // The chosen motion eases in over 0.4 s and out over 0.6 s, so it grows out of what she was doing and settles back.
        const w = smooth(clamp(Math.min(el / 0.4, left / 0.6), 0, 1));
        const ov = this.clips[a.name](el, 1);
        out.bones = mix(out.bones, ov.bones, w);
        out.hipsY += ((ov.hipsY || 0) - out.hipsY) * w;
        for (const e in (ov.expr || {})) out.expr[e] = Math.max(out.expr[e] || 0, ov.expr[e] * w);
        if (ov.look && w > 0.5) out.look = ov.look;
        if (ov.mouth) out.mouth = Math.max(out.mouth, ov.mouth * w);
      }
    }
    const lo = this.lifeOut;
    if (lo) for (const b in lo.add) { const c = out.bones[b] || [0, 0, 0], v = lo.add[b]; out.bones[b] = [c[0] + v[0], c[1] + v[1], c[2] + v[2]]; }
    this.layers.apply(out, t);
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

  motionEvent() { const m = this.life.mind; if (m.event && this.motion) { this.motion.play(m.event); m.event = null; } }
  applyPose(dt, snap) {
    const t = this.t;
    if (!snap && dt > 0) this.lifeOut = this.life.update(dt, t, this.mode, this.mode === 'speaking');
    const p = this.pose(t), q = new THREE.Quaternion(), e = new THREE.Euler();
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
    if (this.bones.hips && this.lifeOut) this.bones.hips.position.x += (this.lifeOut.hipsX - this.bones.hips.position.x) * (snap ? 1 : 1 - Math.exp(-dt * 2));
    if (this.bones.hips) { const target = this.restY + p.hipsY; this.bones.hips.position.y += (target - this.bones.hips.position.y) * (snap ? 1 : 1 - Math.exp(-dt * 6 * speed)); }

    // real motion capture over the procedural body: the director picks segments by her state; gaze, mouth and face stay live on top
    if (this.motion) { this.motion.update(snap ? 0 : dt, this.mode, this.life.mind); this.life.mind.mocap = this.motion.weight; this.motion.apply(this.bones, this.bones.hips, this.restY || 1); }

    // look: eyes through the VRM look-at target, a little head follows
    const lk0 = p.look || [this.look.tx, this.look.ty], gz = this.lifeOut ? this.lifeOut.gaze : [0, 0];
    const lk = [lk0[0] + gz[0], lk0[1] + gz[1]];
    this.look.x += (lk[0] - this.look.x) * Math.min(1, dt * 12); this.look.y += (lk[1] - this.look.y) * Math.min(1, dt * 12);
    const drift = [noise(t * 0.5, 1) * 0.04, noise(t * 0.4, 2) * 0.03];
    this.lookTarget.position.set((this.look.x + drift[0]) * 0.6, 1.45 + (this.look.y + drift[1]) * 0.35, 1.2);
    if (this.bones.head && !snap) {
      const hq = new THREE.Quaternion().setFromEuler(new THREE.Euler(-(this.look.y + drift[1]) * 6 * D, (this.look.x + drift[0]) * 10 * D, 0));
      this.bones.head.quaternion.multiply(hq);
    }

    // expressions: blink, mood, state, motion, mouth
    if (this.expr) {
      const want = {};
      const add = (src) => { for (const n in src) want[n] = Math.max(want[n] || 0, src[n]); };
      add(MOOD_EXPR[this.mood] || {}); add(p.expr); add(this.life.mind.expr);
      const ke = snap ? 1 : 1 - Math.exp(-dt * 7);
      for (const n of EXPRS) { const c = this.exprCur[n] || 0, v = c + ((want[n] || 0) - c) * ke; this.exprCur[n] = v; this.expr.setValue(n, v); }
      // blink
      if (this.blinkT < 0 && t > this.blinkAt) { this.blinkT = 0; }
      let bl = 0;
      if (this.blinkT >= 0) { this.blinkT += dt; bl = Math.sin(clamp(this.blinkT / 0.16, 0, 1) * Math.PI); if (this.blinkT > 0.16) { this.blinkT = -1; this.blinkAt = Math.random() < 0.16 ? t + 0.28 : t + 1.8 + Math.random() * 4.6; } }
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
    const rise = target - (m.prev || 0); m.prev = target;
    this.voiceE = V.e;
    V.e += (target - V.e) * Math.min(1, dt * (target > V.e ? 24 : 7));
    if (rise > (fake ? 0.12 : 0.18) && target > 0.5 && now - V.lastBeat > (fake ? 520 : 300) && (!fake || Math.random() < 0.55)) {
      V.lastBeat = now; V.beat = 1;
      if (talking) this.life.onBeat(target);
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
      const busy = this.fast || this.vrmaAction || this.active || this.point || this.mode !== 'idle' || this.layers.items.length > 0;
      const fps = this.fast ? Math.max(this.fps, 50) : busy ? Math.max(this.fps, 45) : this.fps;
      if (now - this.last < 1000 / fps - 2) return;
      const dt = Math.min(0.1, (now - this.last) / 1000 || 0.033); this.last = now; this.t += dt;
      if (!this.active || !/dance|celebrate|cheer/.test(this.active.name)) this.fast = 0;
      this.applyPose(dt, false);
      if (this.mixer && this.vrmaAction) this.mixer.update(dt);
      this.vrm.update(dt);
      if (this.room.on) { if (this.room.mood !== this.mood) this.room.setMood(this.mood); this.room.update(dt, this.t); }
      this.updateCamera(dt);
      this.renderer.render(this.scene, this.camera);
    };
    requestAnimationFrame(tick);
  }

  pushIn(k, seconds) { if (!this.sceneOn) return; this.push.target = clamp(k, 1, 1.35); this.push.until = this.t + seconds; }

  updateCamera(dt) {
    const f = FRAMES[this.frame], k = Math.min(1, dt * 4);
    this.frameCur.y += (f.y - this.frameCur.y) * k; this.frameCur.h += (f.h - this.frameCur.h) * k;
    const fov = this.camera.fov * D, aspect = this.camera.aspect;
    // Fit the framed height; if the window is narrow, make sure the width still fits.
    const needW = { full: this.sceneOn ? 1.02 : 1.25, bust: 0.95, wide: 1.05, face: 0.34 }[this.frame] || 0.95;
    const distH = this.frameCur.h / 2 / Math.tan(fov / 2), distW = needW / 2 / (Math.tan(fov / 2) * aspect);
    let dist = Math.max(distH, distW), cy = this.frameCur.y, cx = 0;
    if (this.sceneOn) {
      // a slow handheld drift, and a push-in toward her face when something lands
      if (this.t > this.push.until) this.push.target = 1;
      this.push.cur += (this.push.target - this.push.cur) * Math.min(1, dt * 2.2);
      dist /= this.push.cur; cy += (this.push.cur - 1) * 0.75; cx = Math.sin(this.t * 0.17) * 0.03; cy += Math.sin(this.t * 0.23) * 0.015;
    }
    this.camera.position.set(cx, cy, dist); this.camera.lookAt(cx * 0.4, cy, 0);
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
