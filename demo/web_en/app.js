// Deterministic 32s timeline. window.__seek(t) draws the frame for time t (seconds).
// No CSS transitions/animations: every property is a pure function of t, so frames
// rendered out of order (or twice) are identical.
(function () {
  const DURATION = 32.0;
  const clamp = (x, a, b) => Math.min(b, Math.max(a, x));
  const ramp = (t, a, b) => (b <= a ? (t >= b ? 1 : 0) : clamp((t - a) / (b - a), 0, 1));
  const eo = (x) => 1 - Math.pow(1 - x, 3);            // ease-out cubic
  const eio = (x) => (x < 0.5 ? 4 * x * x * x : 1 - Math.pow(-2 * x + 2, 3) / 2);
  const el = (id) => document.getElementById(id);

  // scene root: visible inside [a,b], fade in/out
  function scene(id, t, a, b, fin, fout) {
    const e = el(id);
    if (!e) return 0;
    const p = fin === 0 ? (t >= a ? 1 : 0) : eo(ramp(t, a, a + (fin || 0.32)));
    const q = 1 - ramp(t, b - (fout || 0.30), b);
    const o = clamp(p * q, 0, 1);
    e.style.display = o > 0.0005 ? 'block' : 'none';
    e.style.opacity = o;
    e.style.transform = 'scale(' + (1 + 0.025 * (1 - q)) + ')';
    return o;
  }

  // element reveal: fade + translate; returns progress 0..1
  function rise(id, t, at, dur, dx, dy, sc0) {
    const e = el(id);
    if (!e) return 0;
    const p = eo(ramp(t, at, at + (dur || 0.45)));
    const s = sc0 == null ? 1 : sc0 + (1 - sc0) * p;
    e.style.opacity = p;
    e.style.transform = 'translate(' + ((dx || 0) * (1 - p)) + 'px,' + ((dy || 0) * (1 - p)) + 'px) scale(' + s + ')';
    return p;
  }
  // float: small vertical sine added on top of the current transform
  function floatY(e, t, amp, w, phase) {
    return amp * Math.sin((t - (phase || 0)) * w);
  }

  window.__seek = function (t) {
    t = clamp(t, 0, DURATION);

    // ---------- 0. open 0 - 3 ----------
    scene('s1', t, -1, 3.0, 0, 0.32);
    rise('s1mark', t, 0.15, 0.85, 0, 0, 1.16);
    rise('s1sub', t, 0.70, 0.60, 0, 30, 1);

    // ---------- 1. daily 3 - 8 ----------
    scene('s2', t, 3.0, 8.0, 0.30, 0.30);
    rise('s2lab', t, 3.15, 0.35, -20, 0, 1);
    rise('s2h1a', t, 3.25, 0.45, 0, 26, 1);
    rise('s2h1b', t, 3.40, 0.45, 0, 26, 1);
    rise('s2sub', t, 3.60, 0.45, 0, 20, 1);
    rise('s2chip', t, 3.95, 0.35, 0, 0, 0.8);
    const p2 = rise('s2phone', t, 3.55, 0.55, 0, 180, 1);
    el('s2phone').style.transform += ' translateY(' + (p2 >= 1 ? floatY(null, t, 8, 1.5) : 0) + 'px)';

    // ---------- 2. ideas 8 - 13 ----------
    scene('s3', t, 8.0, 13.0, 0.30, 0.30);
    rise('s3lab', t, 8.15, 0.35, -20, 0, 1);
    rise('s3h1a', t, 8.25, 0.45, 0, 26, 1);
    rise('s3h1b', t, 8.40, 0.45, 0, 26, 1);
    rise('s3sub', t, 8.55, 0.45, 0, 20, 1);
    const p3a = rise('s3p1', t, 8.5, 0.5, -70, 0, 1);
    el('s3p1').style.transform += ' translateY(' + (p3a >= 1 ? floatY(null, t, 7, 1.4) : 0) + 'px)';
    const p3b = rise('s3p2', t, 9.2, 0.5, 70, 0, 1);
    el('s3p2').style.transform += ' translateY(' + (p3b >= 1 ? floatY(null, t, 7, 1.4, 1.1) : 0) + 'px)';
    rise('s3t1', t, 9.9, 0.32, -18, 0, 1);
    rise('s3t2', t, 10.25, 0.32, -18, 0, 1);
    rise('s3t3', t, 10.60, 0.32, -18, 0, 1);

    // ---------- 3. places 13 - 18.5 ----------
    scene('s4', t, 13.0, 18.5, 0.30, 0.30);
    rise('s4lab', t, 13.15, 0.35, -20, 0, 1);
    rise('s4h1a', t, 13.25, 0.45, 0, 26, 1);
    rise('s4h1b', t, 13.40, 0.45, 0, 26, 1);
    rise('s4sub', t, 13.55, 0.45, 0, 20, 1);
    const p4 = rise('s4phone', t, 13.50, 0.55, 0, 180, 1);
    el('s4phone').style.transform += ' translateY(' + (p4 >= 1 ? floatY(null, t, 8, 1.5) : 0) + 'px)';
    rise('s4b1', t, 14.25, 0.35, 0, 0, 0.82);
    rise('s4b2', t, 14.85, 0.35, 0, 0, 0.82);
    rise('s4b3', t, 15.45, 0.35, 0, 0, 0.82);

    // ---------- 4. general + todo 18.5 - 23 ----------
    scene('s5', t, 18.5, 23.0, 0.30, 0.30);
    rise('s5lab', t, 18.65, 0.35, -20, 0, 1);
    rise('s5h1a', t, 18.75, 0.42, 0, 26, 1);
    rise('s5h1b', t, 18.90, 0.42, 0, 26, 1);
    rise('s5sub', t, 19.05, 0.42, 0, 20, 1);
    const p5a = rise('s5p1', t, 19.0, 0.5, -70, 0, 1);
    el('s5p1').style.transform += ' translateY(' + (p5a >= 1 ? floatY(null, t, 7, 1.4) : 0) + 'px)';
    const p5b = rise('s5p2', t, 19.7, 0.5, 70, 0, 1);
    el('s5p2').style.transform += ' translateY(' + (p5b >= 1 ? floatY(null, t, 7, 1.4, 1.1) : 0) + 'px)';
    rise('s5b1', t, 20.35, 0.32, 0, 0, 0.82);
    rise('s5b2', t, 20.65, 0.32, 0, 0, 0.82);
    rise('s5b3', t, 20.95, 0.32, 0, 0, 0.82);

    // ---------- 5. process + privacy 23 - 27.5 ----------
    scene('s6', t, 23.0, 27.5, 0.30, 0.30);
    rise('s6lab', t, 23.15, 0.35, -20, 0, 1);
    rise('s6h1', t, 23.25, 0.45, 0, 26, 1);
    const acts = ['s6a1', 's6a2', 's6a3', 's6a4', 's6a5'];
    acts.forEach(function (id, i) {
      const at = 23.75 + i * 0.28;
      rise(id, t, at, 0.3, 0, 0, 0.85);
      const hot = t > 25.3 && t < 27.05 && Math.floor((t - 25.3) / 0.35) % 5 === i;
      const e = el(id);
      e.style.borderColor = hot ? 'var(--accent)' : 'var(--border)';
      e.style.background = hot ? 'rgba(122,162,247,.22)' : 'var(--panel)';
      e.style.color = hot ? '#ffffff' : 'var(--text)';
      e.style.boxShadow = hot ? '0 0 34px rgba(122,162,247,.45)' : 'none';
    });
    rise('s6priv', t, 25.55, 0.45, 0, 24, 1);
    rise('s6phone', t, 25.85, 0.5, 90, 0, 1);

    // ---------- 6. close 27.5 - 32 ----------
    scene('s7', t, 27.5, 32.0, 0.05, 0.55);
    rise('s7mark', t, 27.65, 0.75, 0, 0, 1.12);
    rise('s7sub', t, 28.2, 0.6, 0, 28, 1);
    rise('s7small', t, 28.75, 0.6, 0, 18, 1);
  };

  // Resolves once every image has loaded; draws frame 0.
  window.__ready = function () {
    const imgs = Array.prototype.slice.call(document.images);
    return Promise.all(imgs.map(function (im) {
      if (im.complete) return Promise.resolve();
      return new Promise(function (r) { im.onload = im.onerror = r; });
    })).then(function () { window.__seek(0); return true; });
  };

  window.__duration = DURATION;

  if (location.search.indexOf('play=1') >= 0) {
    const t0 = performance.now();
    (function loop() {
      window.__seek(((performance.now() - t0) / 1000) % DURATION);
      requestAnimationFrame(loop);
    })();
  } else {
    window.__seek(0);
  }
})();
