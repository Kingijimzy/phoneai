// Orion's living body. Nothing here is a clip or a list of gestures: a continuous inner state (valence, arousal,
// engagement, curiosity) is pushed around by what is said and heard, and every bone is a spring that follows from that state.
// Arms move with smooth noise whose size comes from the voice and the feeling; the head, spine and breath follow the mood.
const D = Math.PI / 180;
const clamp = (v, a, b) => Math.min(b, Math.max(a, v));
const lerp = (a, b, k) => a + (b - a) * k;
// smooth pseudo-random in [-1,1] built from incommensurate sines (never repeats in practice)
const nz = (t, s) => (Math.sin(t * 1.0 + s * 12.9) * 0.5 + Math.sin(t * 2.17 + s * 7.3) * 0.3 + Math.sin(t * 3.71 + s * 3.1) * 0.2);

const POS = /\b(love|great|good|nice|happy|thank|thanks|awesome|amazing|perfect|yes|yeah|haha|lol|fun|glad|beautiful|wow|cool|brilliant|proud|excited|congrat|welcome|sure)\b/i;
const NEG = /\b(sorry|sad|bad|hate|angry|fail|failed|error|wrong|problem|worry|worried|afraid|scared|lost|broken|tired|hurt|miss|unfortunately|cannot|can't|won't|no)\b/i;
const SURP = /\b(wow|whoa|really|suddenly|unexpected|incredible|what\?|no way|omg|surprise)\b/i;
const THINK = /\b(hmm|maybe|perhaps|think|wonder|not sure|let me|guess|probably|if)\b/i;

export function readAffect(text) {
  const s = String(text || ''), len = s.length;
  const words = Math.max(1, s.split(/\s+/).length);
  const pos = (s.match(new RegExp(POS.source, 'gi')) || []).length, neg = (s.match(new RegExp(NEG.source, 'gi')) || []).length;
  const ex = (s.match(/!/g) || []).length, q = (s.match(/\?/g) || []).length;
  const caps = (s.match(/\b[A-Z]{3,}\b/g) || []).length;
  return {
    v: clamp((pos - neg) * 0.45 + ex * 0.08, -1, 1),
    a: clamp(0.25 + ex * 0.2 + caps * 0.15 + (SURP.test(s) ? 0.35 : 0) + (len / words < 4.2 ? 0.05 : 0) - (THINK.test(s) ? 0.1 : 0) + (neg ? 0.05 : 0), 0, 1),
    e: clamp(0.45 + q * 0.2 + ex * 0.08 + Math.min(0.2, len / 400), 0, 1),
    q: clamp(q * 0.55 + (THINK.test(s) ? 0.35 : 0), 0, 1),
    surprise: SURP.test(s) ? 1 : 0
  };
}

export class Mind {
  constructor() {
    this.s = { v: 0.15, a: 0.25, e: 0.5, q: 0.1 };      // felt state
    this.b = { v: 0.15, a: 0.25, e: 0.5, q: 0.1 };      // resting temperament the state settles back to
    this.startle = 0; this.startleV = 0;                // spring: surprise
    this.nod = 0; this.nodV = 0;                        // spring: head nod
    this.kick = 0; this.kickV = 0;                      // spring: a beat of emphasis through the arms
    this.g = { R: 0, L: 0 };                            // how much each arm is "in the conversation"
    this.dom = 0;                                       // which hand leads (drifts)
    this.attn = { x: 0, y: 0, until: 0 };
    this.lastEvent = 0; this.breathPh = 0; this.ph = Math.random() * 100;
    this.expr = { happy: 0, sad: 0, angry: 0, surprised: 0, relaxed: 0 };
  }

  // something was said or heard: push the felt state toward it, it settles back on its own
  affect(role, text, t) {
    const r = readAffect(text), k = role === 'hear' ? 0.55 : 0.7;
    const s = this.s;
    s.v = lerp(s.v, r.v, k * 0.6); s.a = lerp(s.a, Math.max(r.a, s.a * 0.6), k); s.e = lerp(s.e, r.e, k); s.q = lerp(s.q, r.q, k);
    if (r.surprise) this.startleV += 5;
    if (role === 'hear') this.nodV += 3 + s.e * 4;       // she registers what she was told
    this.lastEvent = t;
    // meaning decides which captured move fits; the director plays it once and returns to her state's own motion
    const s2 = String(text || ''), cool = t - (this.lastClipAt || -99) > 25;
    let ev = null;
    if (/\b(haha+|lol|lmao|hehe|funny|joke|hilarious)\b|😂|🤣/i.test(s2)) ev = 'laugh';
    else if (/\b(hi|hello|hey|good (morning|evening|night)|bye|goodbye|see you|welcome back)\b/i.test(s2) && s2.length < 140) ev = 'wave';
    else if (/(i don'?t know|no idea|not sure|who knows|maybe|perhaps|whatever|can'?t say)/i.test(s2)) ev = 'shrug';
    else if (/^\W*(no|nope|never|absolutely not|not really)\b/i.test(s2) && s2.length < 90) ev = 'q_no';
    else if (role === 'hear' && /\b(yes|yeah|right|exactly|okay|ok|true|agree|sure)\b/i.test(s2)) ev = 'nod';
    if (ev && cool) { this.event = ev; this.lastClipAt = t; }
  }
  intent(o) { for (const k of ['v', 'a', 'e', 'q']) if (typeof o[k] === 'number') this.s[k] = clamp(o[k], k === 'v' ? -1 : 0, 1); this.lastEvent = this.t || 0; if (o.surprise) this.startleV += 5; }
  poke(o) { for (const k in o) if (k in this.s) this.s[k] = clamp(this.s[k] + o[k], k === 'v' ? -1 : 0, 1); if (o.a > 0.25) this.startleV += 3; }
  beat(strength) { this.kickV += 2.4 + strength * 3.5; if (Math.random() < 0.25 + this.s.e * 0.2) this.nodV += 1.2; }
  attend(x, y, until) { this.attn = { x, y, until }; }

  update(dt, t, mode, voice) {
    this.t = t; const s = this.s, b = this.b;
    // the day's temperament
    const h = new Date().getHours();
    b.a = h < 6 || h > 22 ? 0.12 : 0.28; b.e = mode === 'listening' ? 0.7 : 0.45;
    const settle = 1 - Math.exp(-dt * (t - this.lastEvent < 6 ? 0.12 : 0.35));
    for (const k of ['v', 'a', 'e', 'q']) s[k] = lerp(s[k], b[k], settle);
    if (mode === 'thinking') { s.q = lerp(s.q, 0.7, 1 - Math.exp(-dt * 1.2)); s.a = lerp(s.a, 0.2, 1 - Math.exp(-dt * 0.8)); }
    // springs
    const spring = (x, v, k, c, f) => { v += (-k * x - c * v + f) * dt; return [x + v * dt, v]; };
    [this.startle, this.startleV] = spring(this.startle, this.startleV, 60, 9, 0);
    [this.nod, this.nodV] = spring(this.nod, this.nodV, 90, 11, 0);
    [this.kick, this.kickV] = spring(this.kick, this.kickV, 70, 8, 0);

    const speaking = mode === 'speaking';
    const ve = speaking ? clamp(voice, 0, 1) : 0;
    // arms join the conversation in proportion to how animated and engaged she is; they come back to rest when she is quiet
    const want = speaking ? clamp((0.25 + ve * 0.9) * (0.35 + s.a * 0.9) * (0.5 + s.e * 0.7), 0, 1) : (mode === 'thinking' ? 0.0 : 0);
    this.dom += (nz(t * 0.05, 3) - this.dom) * dt * 0.5;
    const domR = clamp(0.62 + this.dom * 0.35, 0.25, 0.95);
    const ga = 1 - Math.exp(-dt * (want > this.g.R ? 4 : 1.8));
    this.g.R += (want * domR - this.g.R) * ga; this.g.L += (want * (1 - domR + 0.15) - this.g.L) * ga;

    const add = {};
    const A = s.a, E = s.e, V = s.v;
    // breath: faster and deeper with arousal
    this.breathPh += dt * (1.2 + A * 1.6) * 2 * Math.PI * 0.2;
    const br = Math.sin(this.breathPh) * (0.7 + A * 1.3);
    add.chest = [br * 0.9, 0, 0]; add.spine = [br * 0.35, 0, 0];
    // posture: engagement leans in, low mood and low energy drop the head and slump, surprise draws back and lifts the shoulders
    const lean = (E - 0.45) * 5 - this.startle * 3 + (V < -0.2 && A < 0.4 ? -2 : 0);
    const slump = clamp(-V, 0, 1) * (1 - A) * 5;
    add.spine[0] += lean + slump * 0.5; add.chest[0] += slump * 0.6;
    const nodAng = this.nod * 9;
    add.head = [slump * 1.4 - this.startle * 4 + nodAng + nz(t * 0.4, 1) * 0.8, nz(t * 0.23, 2) * (1 + A) * 1.6, nz(t * 0.31, 4) * 1.2 + s.q * 5 * Math.sin(t * 0.17 + 1.2) + (s.q - 0.15) * 3];
    add.neck = [add.head[0] * 0.35, add.head[1] * 0.4, add.head[2] * 0.5];
    const sh = this.startle * 6 + clamp(A - 0.4, 0, 1) * 2 - slump * 0.8;
    add.rightShoulder = [0, 0, sh]; add.leftShoulder = [0, 0, -sh];
    // arms: smooth noise inside a space whose size is the voice and the feeling
    const arm = (side, g, seed) => {
      const sg = side === 'R' ? 1 : -1, p = t * (0.9 + A * 0.9) + seed * 9;
      const lift = g * (10 + 16 * (0.5 + 0.5 * nz(p, seed)) + this.kick * 10);
      const fwd = g * (14 + 18 * (0.5 + 0.5 * nz(p * 0.8, seed + 1)) + this.kick * 12);
      const twist = g * 14 * nz(p * 0.7, seed + 2);
      const elbow = g * (22 + 26 * (0.5 + 0.5 * nz(p * 1.1, seed + 3)) + this.kick * 14) + (g > 0.05 ? 0 : 0);
      const wrist = g * 22 * nz(p * 1.7, seed + 4);
      const hs = Math.min(1, g * 3);
      return {
        up: [g * 8 * nz(p * 0.6, seed + 5), sg * fwd, -sg * lift + sg * twist * 0.2],
        lo: [0, sg * elbow, 0],
        hand: [wrist * 0.6, sg * twist * 0.5, -sg * wrist * 0.4 * hs]
      };
    };
    const own = 1 - (this.mocap || 0); // real captured arms replace the procedural ones
    const R = arm('R', this.g.R * own, 1), L = arm('L', this.g.L * own, 5);
    const m = (n, a) => { const c = add[n] || [0, 0, 0]; add[n] = [c[0] + a[0], c[1] + a[1], c[2] + a[2]]; };
    m('rightUpperArm', R.up); m('rightLowerArm', R.lo); m('rightHand', R.hand);
    m('leftUpperArm', L.up); m('leftLowerArm', L.lo); m('leftHand', L.hand);

    // gaze: attention target if she has one, otherwise saccades that are quicker when she is excited
    this.sacT = (this.sacT || 0) - dt;
    if (this.sacT <= 0) { this.sacT = 0.5 + Math.random() * (2.4 - A * 1.6); this.sx = (Math.random() - 0.5) * (0.07 + A * 0.14); this.sy = (Math.random() - 0.5) * 0.07; }
    let gx = this.sx || 0, gy = this.sy || 0;
    if (t < this.attn.until) { gx = this.attn.x; gy = this.attn.y; }
    else if (mode === 'thinking') { gx = -0.4; gy = 0.38; }
    else if (s.q > 0.5 && mode !== 'speaking') { gx += 0.25 * Math.sin(t * 0.3); gy += 0.2; }
    this.gaze = [gx, gy];

    // continuous micro-expression from the state
    const ke = 1 - Math.exp(-dt * 4);
    const w = { happy: clamp(V, 0, 1) * 0.55, sad: clamp(-V, 0, 1) * 0.5 * (1 - A * 0.4), angry: clamp(-V, 0, 1) * clamp(A - 0.5, 0, 1) * 0.5, surprised: clamp(this.startle * 0.25, 0, 0.6), relaxed: clamp(0.4 - A, 0, 0.4) * (V > -0.2 ? 1 : 0) };
    for (const k in w) this.expr[k] += (w[k] - this.expr[k]) * ke;
    return { add, gaze: this.gaze };
  }
}
