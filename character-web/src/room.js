// Her room: a lived-in corner built from primitives and canvas textures (no downloads). A window shows the real hour outside,
// lamps and string lights light the room, dust drifts in the light, and the rim light takes her mood's colour.
import * as THREE from 'three';

const clamp = (v, a, b) => Math.min(b, Math.max(a, v));
const rnd = (a, b) => a + Math.random() * (b - a);

function tex(w, h, draw) {
  const c = document.createElement('canvas'); c.width = w; c.height = h;
  draw(c.getContext('2d'), w, h);
  const t = new THREE.CanvasTexture(c); t.colorSpace = THREE.SRGBColorSpace; t.anisotropy = 2; return t;
}
const grad = (g, h, stops) => { const gr = g.createLinearGradient(0, 0, 0, h); stops.forEach(([p, c]) => gr.addColorStop(p, c)); return gr; };

export function daypart(h = new Date().getHours()) { return h < 5 ? 'night' : h < 8 ? 'dawn' : h < 17 ? 'day' : h < 20 ? 'dusk' : 'night'; }

const SKY = {
  night: [[0, '#070b24'], [0.6, '#16163f'], [1, '#2b2358']],
  dawn: [[0, '#4d5a9c'], [0.5, '#f2a58a'], [1, '#ffd9a8']],
  day: [[0, '#5aa9ff'], [0.7, '#a9d4ff'], [1, '#e6f3ff']],
  dusk: [[0, '#2b2a6e'], [0.45, '#d4607a'], [1, '#ffb070']],
};
const MOOD_COL = {
  happy: 0xffb27a, joyful: 0xffa060, sad: 0x5c7cfa, angry: 0xff5c5c, surprised: 0xffe08a, shy: 0xff9ec4,
  relaxed: 0x63d6b8, calm: 0x63d6b8, focused: 0x4fd1e8, neutral: 0x8aa4ff,
};

export class Room {
  constructor(scene, lights) {
    this.scene = scene; this.lights = lights; this.group = new THREE.Group(); this.group.visible = false;
    this.part = daypart(); this.mood = 'neutral'; this.rim = new THREE.Color(MOOD_COL.neutral);
    this.sway = []; this.twinkle = []; this.t = 0; this.built = false;
  }

  build() {
    if (this.built) return; this.built = true;
    const g = this.group, M = (o) => new THREE.MeshStandardMaterial({ roughness: 0.9, metalness: 0, ...o });
    const day = this.part === 'day' || this.part === 'dawn';

    // wall: soft wallpaper with a dado rail
    const wallTex = tex(512, 512, (c, w, h) => {
      c.fillStyle = grad(c, h, [[0, day ? '#3a3350' : '#1c1733'], [1, day ? '#241e38' : '#0e0b1c']]); c.fillRect(0, 0, w, h);
      c.fillStyle = 'rgba(255,255,255,0.035)'; for (let x = 0; x < w; x += 32) c.fillRect(x, 0, 12, h);
      c.fillStyle = 'rgba(0,0,0,0.25)'; c.fillRect(0, h * 0.78, w, 5); c.fillStyle = 'rgba(255,255,255,0.06)'; c.fillRect(0, h * 0.78 + 5, w, 3);
    });
    const wall = new THREE.Mesh(new THREE.PlaneGeometry(10, 8), new THREE.MeshBasicMaterial({ map: wallTex }));
    wall.position.set(0, 2.4, -2.6); g.add(wall);

    // floor: planks fading into the dark far end
    const floorTex = tex(512, 512, (c, w, h) => {
      c.fillStyle = '#2a1d1a'; c.fillRect(0, 0, w, h);
      for (let i = 0; i < 12; i++) { c.fillStyle = `rgba(${40 + (i % 3) * 8},${28 + (i % 4) * 4},${22},0.9)`; c.fillRect(i * (w / 12), 0, w / 12 - 3, h); }
      for (let i = 0; i < 40; i++) { c.fillStyle = 'rgba(0,0,0,0.18)'; c.fillRect(Math.random() * w, Math.random() * h, rnd(20, 90), 2); }
      c.fillStyle = grad(c, h, [[0, 'rgba(0,0,0,0.75)'], [0.55, 'rgba(0,0,0,0.05)'], [1, 'rgba(0,0,0,0)']]); c.fillRect(0, 0, w, h);
    });
    floorTex.wrapS = floorTex.wrapT = THREE.RepeatWrapping; floorTex.repeat.set(2, 1);
    const floor = new THREE.Mesh(new THREE.PlaneGeometry(10, 8), new THREE.MeshStandardMaterial({ map: floorTex, roughness: 0.55, metalness: 0.05 }));
    floor.rotation.x = -Math.PI / 2; floor.position.set(0, 0, 1.4); g.add(floor);
    const base = new THREE.Mesh(new THREE.BoxGeometry(10, 0.16, 0.05), M({ color: 0x15111f })); base.position.set(0, 0.08, -2.57); g.add(base);

    // rug under her feet
    const rugTex = tex(256, 256, (c, w, h) => {
      const gr = c.createRadialGradient(w / 2, h / 2, 10, w / 2, h / 2, w / 2);
      gr.addColorStop(0, '#6c3d78'); gr.addColorStop(0.7, '#4a2a5c'); gr.addColorStop(0.86, '#d9b27a'); gr.addColorStop(0.9, '#2a1838'); gr.addColorStop(1, 'rgba(0,0,0,0)');
      c.fillStyle = gr; c.fillRect(0, 0, w, h);
    });
    const rug = new THREE.Mesh(new THREE.PlaneGeometry(2.6, 2.0), new THREE.MeshBasicMaterial({ map: rugTex, transparent: true, depthWrite: false }));
    rug.rotation.x = -Math.PI / 2; rug.position.set(0, 0.004, 0.1); g.add(rug);
    // soft contact shadow under her
    const shTex = tex(128, 128, (c, w, h) => { const gr = c.createRadialGradient(w / 2, h / 2, 2, w / 2, h / 2, w / 2); gr.addColorStop(0, 'rgba(0,0,0,0.6)'); gr.addColorStop(1, 'rgba(0,0,0,0)'); c.fillStyle = gr; c.fillRect(0, 0, w, h); });
    const shadow = new THREE.Mesh(new THREE.PlaneGeometry(0.9, 0.6), new THREE.MeshBasicMaterial({ map: shTex, transparent: true, depthWrite: false }));
    shadow.rotation.x = -Math.PI / 2; shadow.position.set(0, 0.008, 0.02); g.add(shadow);

    // window onto the real hour
    this.skyMat = new THREE.MeshBasicMaterial({ map: this.skyTexture() });
    const win = new THREE.Mesh(new THREE.PlaneGeometry(1.05, 1.5), this.skyMat); win.position.set(0.3, 1.95, -2.56); g.add(win);
    const fm = M({ color: 0x0f0c18, roughness: 0.6 });
    const bar = (w, h, x, y) => { const b = new THREE.Mesh(new THREE.BoxGeometry(w, h, 0.06), fm); b.position.set(x, y, -2.53); g.add(b); };
    bar(1.17, 0.06, 0.3, 2.73); bar(1.17, 0.06, 0.3, 1.17); bar(0.06, 1.62, -0.28, 1.95); bar(0.06, 1.62, 0.88, 1.95); bar(0.03, 1.5, 0.3, 1.95); bar(1.05, 0.03, 0.3, 1.95);
    const sill = new THREE.Mesh(new THREE.BoxGeometry(1.3, 0.05, 0.16), M({ color: 0x241c30 })); sill.position.set(0.3, 1.14, -2.5); g.add(sill);
    // curtains: gently swaying
    const curtain = (x) => {
      const geo = new THREE.PlaneGeometry(0.42, 1.9, 10, 1); const m = new THREE.Mesh(geo, M({ color: 0x5a3b66, side: THREE.DoubleSide }));
      m.position.set(x, 1.95, -2.46); g.add(m); this.sway.push({ kind: 'curtain', m, base: geo.attributes.position.array.slice(), ph: x * 3 });
    };
    curtain(-0.5); curtain(1.1);

    // plant, floor lamp, shelf
    const pot = new THREE.Mesh(new THREE.CylinderGeometry(0.13, 0.1, 0.22, 16), M({ color: 0xb98462 })); pot.position.set(0.72, 0.11, -1.3); g.add(pot);
    const leafMat = M({ color: 0x2f8f5b, roughness: 0.7, side: THREE.DoubleSide });
    for (let i = 0; i < 11; i++) {
      const lf = new THREE.Mesh(new THREE.SphereGeometry(0.1, 10, 8), leafMat); lf.scale.set(0.5, 1.5, 0.15);
      const a = i * 2.4, r = rnd(0.02, 0.1); lf.position.set(0.72 + Math.cos(a) * r, 0.34 + (i % 4) * 0.08, -1.3 + Math.sin(a) * r);
      lf.rotation.set(rnd(-0.5, 0.5), a, Math.cos(a) * 0.9); g.add(lf); this.sway.push({ kind: 'leaf', m: lf, rz: lf.rotation.z, ph: i });
    }
    const pole = new THREE.Mesh(new THREE.CylinderGeometry(0.012, 0.012, 1.55, 8), M({ color: 0x1a1624, metalness: 0.6, roughness: 0.4 })); pole.position.set(-0.7, 0.78, -1.5); g.add(pole);
    const lbase = new THREE.Mesh(new THREE.CylinderGeometry(0.13, 0.15, 0.03, 20), M({ color: 0x1a1624 })); lbase.position.set(-0.7, 0.015, -1.5); g.add(lbase);
    this.shade = new THREE.Mesh(new THREE.CylinderGeometry(0.1, 0.19, 0.26, 24, 1, true), new THREE.MeshBasicMaterial({ color: 0xffd9a0, side: THREE.DoubleSide, transparent: true, opacity: 0.92 })); this.shade.position.set(-0.7, 1.66, -1.5); g.add(this.shade);
    this.lampLight = new THREE.PointLight(0xffc27a, 0.9, 4.5, 1.6); this.lampLight.position.set(-0.7, 1.55, -1.2); g.add(this.lampLight);
    const shelf = new THREE.Mesh(new THREE.BoxGeometry(0.62, 0.04, 0.2), M({ color: 0x2a2036 })); shelf.position.set(-0.45, 1.5, -2.45); g.add(shelf);
    for (let i = 0; i < 7; i++) { const bh = rnd(0.15, 0.26); const bk = new THREE.Mesh(new THREE.BoxGeometry(0.045, bh, 0.14), M({ color: new THREE.Color().setHSL(rnd(0.55, 1.05) % 1, 0.45, 0.4) })); bk.position.set(-0.7 + i * 0.055, 1.52 + bh / 2, -2.45); g.add(bk); }
    const candle = new THREE.Mesh(new THREE.CylinderGeometry(0.025, 0.025, 0.09, 10), M({ color: 0xf1e3c8 })); candle.position.set(-0.28, 1.57, -2.45); g.add(candle);
    this.flame = new THREE.Mesh(new THREE.SphereGeometry(0.014, 8, 8), new THREE.MeshBasicMaterial({ color: 0xffd27a })); this.flame.scale.set(0.8, 1.6, 0.8); this.flame.position.set(-0.28, 1.65, -2.45); g.add(this.flame);

    // string lights across the top
    for (let i = 0; i < 16; i++) {
      const x = -1.1 + i * (2.2 / 15), y = 3.25 - Math.sin((i / 15) * Math.PI) * 0.28;
      const b = new THREE.Mesh(new THREE.SphereGeometry(0.028, 8, 8), new THREE.MeshBasicMaterial({ color: i % 3 === 0 ? 0xffb27a : i % 3 === 1 ? 0xffe9b0 : 0xff8fb8 }));
      b.position.set(x, y, -2.4); g.add(b); this.twinkle.push({ m: b, ph: i * 1.7 });
    }

    // dust drifting in the light
    const N = 70, pos = new Float32Array(N * 3); this.motes = { pos, vel: new Float32Array(N) };
    for (let i = 0; i < N; i++) { pos[i * 3] = rnd(-1.2, 1.2); pos[i * 3 + 1] = rnd(0.2, 3.2); pos[i * 3 + 2] = rnd(-2.2, 1.0); this.motes.vel[i] = rnd(0.01, 0.04); }
    const geo = new THREE.BufferGeometry(); geo.setAttribute('position', new THREE.BufferAttribute(pos, 3));
    const dot = tex(32, 32, (c, w, h) => { const gr = c.createRadialGradient(16, 16, 0, 16, 16, 16); gr.addColorStop(0, 'rgba(255,255,255,0.9)'); gr.addColorStop(1, 'rgba(255,255,255,0)'); c.fillStyle = gr; c.fillRect(0, 0, 32, 32); });
    this.moteMat = new THREE.PointsMaterial({ size: 0.035, map: dot, transparent: true, opacity: 0.5, depthWrite: false, blending: THREE.AdditiveBlending, color: 0xffd9a0 });
    this.points = new THREE.Points(geo, this.moteMat); g.add(this.points);
    this.scene.add(g);
  }

  skyTexture() {
    const p = this.part;
    return tex(256, 360, (c, w, h) => {
      c.fillStyle = grad(c, h, SKY[p]); c.fillRect(0, 0, w, h);
      if (p === 'night') {
        for (let i = 0; i < 90; i++) { c.fillStyle = `rgba(255,255,255,${rnd(0.3, 0.95)})`; c.fillRect(Math.random() * w, Math.random() * h * 0.7, rnd(1, 2.2), rnd(1, 2.2)); }
        const gr = c.createRadialGradient(w * 0.72, h * 0.2, 2, w * 0.72, h * 0.2, 46); gr.addColorStop(0, 'rgba(255,248,220,1)'); gr.addColorStop(0.25, 'rgba(255,248,220,0.9)'); gr.addColorStop(1, 'rgba(255,248,220,0)'); c.fillStyle = gr; c.fillRect(0, 0, w, h);
      } else if (p === 'day') {
        c.fillStyle = 'rgba(255,255,255,0.8)'; [[60, 80, 40], [150, 60, 30], [200, 120, 36]].forEach(([x, y, r]) => { for (let k = 0; k < 4; k++) { c.beginPath(); c.arc(x + k * r * 0.6, y + (k % 2) * 6, r * 0.6, 0, 7); c.fill(); } });
      }
      // skyline
      let x = 0; const lit = p === 'night' || p === 'dusk';
      while (x < w) {
        const bw = rnd(18, 42), bh = rnd(50, 150); c.fillStyle = p === 'day' ? '#51607e' : p === 'dawn' ? '#3a3560' : '#0a0a1a'; c.fillRect(x, h - bh, bw, bh);
        if (lit) for (let yy = h - bh + 6; yy < h - 6; yy += 10) for (let xx = x + 4; xx < x + bw - 4; xx += 8) if (Math.random() < 0.38) { c.fillStyle = Math.random() < 0.7 ? 'rgba(255,214,120,0.9)' : 'rgba(150,200,255,0.8)'; c.fillRect(xx, yy, 3, 4); }
        x += bw + rnd(0, 4);
      }
    });
  }

  show(on) { this.build(); this.group.visible = !!on; this.on = !!on; if (on) this.atmosphere(); }

  setMood(m) { this.mood = m; this.rim.setHex(MOOD_COL[m] || MOOD_COL.neutral); }

  // sun, ambient and rim for the hour outside
  atmosphere() {
    const L = this.lights, p = this.part;
    const set = { night: [0x6f82ff, 0.5, 0.18], dawn: [0xffc9a0, 0.9, 0.35], day: [0xfff3e0, 1.1, 0.5], dusk: [0xffa670, 0.8, 0.28] }[p];
    L.sun.color.setHex(set[0]); L.sun.intensity = Math.PI * set[1]; L.ambient.intensity = set[2] + 0.1;
    this.lampLight.intensity = p === 'day' ? 0.35 : 1.0;
  }

  update(dt, t) {
    if (!this.on) return;
    this.t = t;
    for (const s of this.sway) {
      if (s.kind === 'curtain') { const a = s.m.geometry.attributes.position.array; for (let i = 0; i < a.length; i += 3) a[i + 2] = s.base[i + 2] + Math.sin(t * 0.6 + s.ph + a[i] * 6) * 0.03 * (1 - (s.base[i + 1] + 0.95) / 1.9); s.m.geometry.attributes.position.needsUpdate = true; }
      else s.m.rotation.z = s.rz + Math.sin(t * 0.9 + s.ph) * 0.05;
    }
    for (const b of this.twinkle) b.m.scale.setScalar(0.8 + 0.35 * (0.5 + 0.5 * Math.sin(t * 2.2 + b.ph)));
    this.flame.scale.y = 1.5 + Math.sin(t * 11) * 0.25; this.flame.position.x = -0.28 + Math.sin(t * 7) * 0.003;
    this.lampLight.intensity = (this.part === 'day' ? 0.35 : 1.0) * (0.96 + Math.sin(t * 3.1) * 0.03);
    // rim light eases toward the mood colour
    const rl = this.lights.rim; rl.color.lerp(this.rim, Math.min(1, dt * 2)); this.moteMat.color.lerp(this.rim.clone().lerp(new THREE.Color(0xffd9a0), 0.55), Math.min(1, dt * 1.5));
    const p = this.motes.pos; for (let i = 0; i < p.length / 3; i++) { p[i * 3 + 1] += this.motes.vel[i] * dt; p[i * 3] += Math.sin(t * 0.3 + i) * 0.0006; if (p[i * 3 + 1] > 3.4) p[i * 3 + 1] = 0.1; }
    this.points.geometry.attributes.position.needsUpdate = true;
  }
}
