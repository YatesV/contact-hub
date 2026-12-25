// The games with something that rolls, flies or slides (pool, mini golf, basketball, archery, knockout), and anagrams.
// Shots everyone has to see the same way are worked out in more.js; this plays them back.
'use strict'

/** Plays back a list of moments, 60 a second, one [each](moment) at a time. Resolves when it's over. */
function Film() {
  let on = null
  return {
    get now() { return on && on.list[Math.min(on.list.length - 1, Math.floor(on.i))] },
    get next() { return on && on.list[Math.min(on.list.length - 1, Math.floor(on.i) + 1)] },
    get part() { return on ? on.i % 1 : 0 },
    run: (list, speed, each) => new Promise(done => { on = { list, speed, each, i: 0, seen: -1, done } }),
    tick(dt) { if (!on) return; on.i += dt * 60 * on.speed; while (on.seen < Math.min(on.list.length - 1, Math.floor(on.i))) on.each(on.list[++on.seen]); if (on.i >= on.list.length - 1) { const o = on; on = null; o.done() } },
  }
}
/** An arrow lying on the ground from (x, y) along (dx, dy). */
function arrowOn(c, cam, x, y, dx, dy, len, w, color, z) { const nx = -dy, ny = dx, p = (a, b) => [x + dx * a + nx * b, y + dy * a + ny * b], h = Math.min(len * 0.45, w * 3.2); flat(c, cam, [p(0, w * 0.5), p(len - h, w * 0.7), p(len - h, w * 1.9), p(len, 0), p(len - h, -w * 1.9), p(len - h, -w * 0.7), p(0, -w * 0.5)], z, color) }
const heat = p => `hsl(${lerp(140, 0, p)},90%,60%)`

// ------------------------------------------------------------------ Pool
const BALLS = ['#f7f3e8', '#ffc21f', '#2563eb', '#ef3340', '#7b3fc4', '#ff7a1a', '#118a4b', '#8c1d2f', '#16181f']
function PoolGame(ui) {
  const P = More.R.b, S = 6, cam = Cam(), clock = Clock(), film = Film(), BR = P.BR * S
  let dir = [0, -1], put = null, drag = null, power = 0, pull = null, sunk = [], strike = 0, spin = null, bar = null, hold = false
  const X = x => (x - 0.5) * S, Y = y => (1 - y) * S, back = (sx, sy) => { const p = under(cam, sx, sy, BR); return [p[0] / S + 0.5, 1 - p[1] / S] }
  const pos = i => { const b = i === 0 && put ? put : t.st.b[i]; return b && { x: b[0] / P.Q, y: b[1] / P.Q * 2 } }
  // Each ball's number and the line its stripe goes around, so they turn as they roll
  const fresh = () => { spin = Array.from({ length: 16 }, (_, i) => { const r = More.rng(i * 31 + 7), a = r() * TAU, d = 0.25 + r() * 0.3; const u = [Math.cos(a) * d, Math.sin(a) * d, Math.sqrt(1 - d * d)], w = [-Math.sin(a), Math.cos(a), 0]; return [u, w] }) }
  fresh()
  const turnBy = (i, dx, dy) => { const d = Math.sqrt(dx * dx + dy * dy); if (d < 1e-6) return; const kx = -dy / d, ky = dx / d, a = d / BR, co = Math.cos(a), si = Math.sin(a); spin[i] = spin[i].map(([x, y, z]) => { const q = (kx * x + ky * y) * (1 - co); return [x * co + ky * z * si + kx * q, y * co - kx * z * si + ky * q, z * co + (kx * y - ky * x) * si] }) }
  const spare = () => { for (let y = 1.5; y < 1.95; y += 0.02) for (const x of [0.5, 0.4, 0.6, 0.3, 0.7]) if (P.clear(t.st, x, y)) return [Math.round(x * P.Q), Math.round(y / 2 * P.Q)]; return [2000, 3000] }
  /** The nearest ball you're allowed to hit first. */
  const aimAtOne = () => { const q = pos(0), g = P.group(t.st, ui.me), left = g ? P.left(t.st, ui.me) : 1; let best = null; for (let i = 1; i < 16; i++) { const b = pos(i); if (!b || (g ? (left ? P.kind(i) !== g : i !== 8) : i === 8)) continue; const d = Math.hypot(b.x - q.x, b.y - q.y); if (!best || d < best.d) best = { d, b } } if (best) dir = [(best.b.x - q.x) / best.d, (best.b.y - q.y) / best.d] }
  const t = Turn(ui, 'b', {
    names: () => t.st.g ? [0, 1].map(p => { const n = P.left(t.st, p); return n ? `${n} left` : '8 ball' }) : ['', ''],
    fresh() { put = null; sunk = [] }, watch() { put = null },
    ask(r) {
      put = t.st.hand || !t.st.b[0] ? spare() : null; aimAtOne(); power = 0
      const g = P.group(t.st, ui.me), what = g ? (P.left(t.st, ui.me) ? `You're ${g === 1 ? 'solids' : 'stripes'}` : 'Sink the 8 to win') : ui.s.turn ? 'Sink any ball but the 8' : 'Your break'
      ui.hint(t.st.hand ? `${what}. Drag the white ball where you want it` : `${what}. Drag to aim, pull the stick on the left to shoot`)
    },
    async show(m, r) {
      if (m.c) put = m.c
      dir = P.way(m); hold = true; if (t.who !== ui.me) { power = 0; await clock.run(0.5, k => { power = smooth(k) * m.p / P.Q }); await wait(120) }
      const p0 = power || m.p / P.Q; await clock.run(0.09, k => { power = p0 * (1 - k) }); strike = 1; ui.buzz('thud')
      const list = []; P.roll(t.st, m, (b, ev) => list.push({ b: b.map(p => p && [p.x, p.y]), ev })); let before = null; hold = false
      await film.run(list, 1.2, f => {
        if (before) f.b.forEach((p, i) => { const q = before[i]; if (p && q) turnBy(i, X(p[0]) - X(q[0]), Y(p[1]) - Y(q[1])) }); before = f.b; let loud = 0
        f.ev.forEach(e => { if (e[0] === 'pot') { sunk.push({ i: e[1], x: e[2], y: e[3], t: 0, to: P.POCKETS.reduce((a, q) => Math.hypot(q[0] - e[2], q[1] - e[3]) < Math.hypot(a[0] - e[2], a[1] - e[3]) ? q : a) }); ui.buzz('good') } else if (e[0] === 'hit') loud = Math.max(loud, e[1]) })
        if (loud > 1.2) ui.buzz('light'); else if (loud > 0.3) ui.buzz('tick')
      })
      put = null; const mine = t.who === ui.me
      if (r.foul) t.say(r.foul, '#ff8b96'); else if (r.took) { const g = P.group(r.st, ui.me); t.say(`You're ${g === 1 ? 'solids' : 'stripes'}`, '#ffd86b') } else if (r.more && mine) t.say('Go again', '#7dffa6')
      await wait(r.foul ? 700 : 250)
    },
    done: r => r.foul ? `${r.foul}. ${ui.them} can put the white ball anywhere` : '',
  })
  function ball(c, i, x, y, z, k0) {
    const [sx, sy, k] = cam.at(x, y, z + BR), r = BR * k * (k0 || 1), [u, w] = spin[i], cp = Math.cos(0.42), sp = Math.sin(0.42), see = v => [v[0] * r, -(v[1] * cp + v[2] * sp) * r, v[2] * cp - v[1] * sp], col = BALLS[i > 8 ? i - 8 : i]
    c.save(); c.beginPath(); c.arc(sx, sy, r, 0, TAU); c.clip(); c.translate(sx, sy); c.fillStyle = i > 8 ? '#f7f3e8' : col; c.fillRect(-r, -r, r * 2, r * 2)
    if (i > 8) { const e2 = [u[1] * w[2] - u[2] * w[1], u[2] * w[0] - u[0] * w[2], u[0] * w[1] - u[1] * w[0]]; c.strokeStyle = col; c.lineWidth = r * 1.05; c.beginPath(); let pen = false; for (let n = 0; n <= 20; n++) { const a = n / 20 * TAU, q = see([0, 1, 2].map(j => u[j] * Math.cos(a) + e2[j] * Math.sin(a))); if (q[2] < -0.05) { pen = false; continue } pen ? c.lineTo(q[0], q[1]) : c.moveTo(q[0], q[1]); pen = true } c.stroke() }
    if (i) for (const s of [1, -1]) { const q = see(u.map(v => v * s)); if (q[2] < 0.1) continue; c.save(); c.translate(q[0], q[1]); c.fillStyle = '#fbf9f2'; c.beginPath(); c.ellipse(0, 0, r * 0.46, r * 0.46 * (0.4 + 0.6 * q[2]), Math.atan2(q[1], q[0]) + Math.PI / 2, 0, TAU); c.fill(); if (r > 6) { c.fillStyle = '#14161d'; c.font = `800 ${r * 0.66}px system-ui,sans-serif`; c.textAlign = 'center'; c.textBaseline = 'middle'; c.fillText(i, 0, r * 0.04) } c.restore() }
    const g = c.createRadialGradient(-r * 0.35, -r * 0.45, r * 0.05, 0, 0, r * 1.05); g.addColorStop(0, '#ffffffd0'); g.addColorStop(0.22, '#ffffff30'); g.addColorStop(0.6, '#00000000'); g.addColorStop(1, '#00000090'); c.fillStyle = g; c.fillRect(-r, -r, r * 2, r * 2); c.restore()
  }
  /** Where the white ball would first touch something. */
  function sight() {
    const q = pos(0), [dx, dy] = P.way(P.shot(dir[0], dir[1], 1)); let far = 1e9, hit = 0
    if (dx > 0) far = Math.min(far, (1 - P.BR - q.x) / dx); if (dx < 0) far = Math.min(far, (P.BR - q.x) / dx); if (dy > 0) far = Math.min(far, (2 - P.BR - q.y) / dy); if (dy < 0) far = Math.min(far, (P.BR - q.y) / dy)
    for (let i = 1; i < 16; i++) { const b = pos(i); if (!b) continue; const ex = b.x - q.x, ey = b.y - q.y, along = ex * dx + ey * dy, off = ex * ex + ey * ey - along * along, r2 = 4 * P.BR * P.BR; if (along > 0 && off < r2) { const d = along - Math.sqrt(r2 - off); if (d < far) { far = Math.max(0, d); hit = i } } }
    return { q, dx, dy, x: q.x + dx * far, y: q.y + dy * far, hit }
  }
  const line = (c, a, b, color, w, dash) => { const p = cam.at(X(a[0]), Y(a[1]), BR), q = cam.at(X(b[0]), Y(b[1]), BR); c.strokeStyle = color; c.lineWidth = w; c.setLineDash(dash || []); c.beginPath(); c.moveTo(p[0], p[1]); c.lineTo(q[0], q[1]); c.stroke(); c.setLineDash([]) }
  return t.frame({
    draw(c, now, dt) {
      const a = ui.area; table({ area: { x: a.x + 40, y: a.y, w: a.w - 40, h: a.h }, look: ui.look, crown: ui.crown }, cam, S + 1.4, S * 2 + 1.4, 0.42, 0.5); clock.tick(dt); film.tick(dt)
      const lamp = cam.at(0, 0, 0), glow = c.createRadialGradient(lamp[0], lamp[1], 0, lamp[0], lamp[1], a.h * 0.75); glow.addColorStop(0, '#ffdf9a22'); glow.addColorStop(1, '#ffdf9a00'); c.fillStyle = glow; c.fillRect(0, 0, ui.w, ui.h)
      slab(c, cam, S + 1.3, S * 2 + 1.3, ['#8a4f2b', '#5c3118', '#2c1508'], 0.55)
      flat(c, cam, around4(0, 0, S + 0.5, S * 2 + 0.5), 0.004, '#0c4a35')
      flat(c, cam, around4(0, 0, S, S * 2), 0.006, shine(c, cam, -S, S, 0, ['#1fa574', '#127652']))
      const L = cam.at(0, 1, 0), spotLight = c.createRadialGradient(L[0], L[1], 0, L[0], L[1], L[2] * 6); spotLight.addColorStop(0, '#d9ffe830'); spotLight.addColorStop(1, '#00000038'); flat(c, cam, around4(0, 0, S, S * 2), 0.007, spotLight)
      line(c, [0, 1.5], [1, 1.5], '#ffffff2a', 1); for (const y of [0.52, 1.5]) flat(c, cam, ringOf(0, Y(y), 0.05, 10), 0.008, '#ffffff66')
      // Pockets, then the cushions between them
      P.POCKETS.forEach(p => { flat(c, cam, ringOf(X(p[0]), Y(p[1]), P.PR * S * 1.16), 0.01, '#c9a24a'); flat(c, cam, ringOf(X(p[0]), Y(p[1]), P.PR * S * 0.98), 0.012, '#050608') })
      const g = P.PR * S * 0.98, H = S / 2, cush = (pts, col) => block(c, cam, pts, 0, 0, 0, 0.17, '#0a3a29', col)
      cush([[-H + g, S + 0.24], [H - g, S + 0.24], [H - g * 1.3, S], [-H + g * 1.3, S]], '#27b581')
      for (const s of [-1, 1]) for (const [y0, y1] of [[g, S - g], [-S + g, -g]]) cush([[s * (H + 0.24), y0], [s * (H + 0.24), y1], [s * H, y1 - g * 0.3], [s * H, y0 + g * 0.3]], '#1b9a6b')
      const shown = film.now ? film.now.b.map((p, i) => { const n = film.next.b[i] || p, k = film.part; return p && { x: lerp(p[0], n[0], k), y: lerp(p[1], n[1], k) } }) : Array.from({ length: 16 }, (_, i) => pos(i))
      if (film.now && film.now.b[0] === null) shown[0] = null
      const aiming = t.mine && !t.busy, w = shown[0]
      if (aiming && w && !(drag && drag.white)) {
        const s = sight(); line(c, [s.q.x, s.q.y], [s.x, s.y], '#ffffffb0', 2, [7, 6]); const e = cam.at(X(s.x), Y(s.y), BR); c.strokeStyle = '#fff'; c.lineWidth = 1.6; c.beginPath(); c.arc(e[0], e[1], BR * e[2], 0, TAU); c.stroke()
        if (s.hit) { const b = pos(s.hit), nx = (b.x - s.x) / (2 * P.BR), ny = (b.y - s.y) / (2 * P.BR), n = s.dx * nx + s.dy * ny, gm = P.group(t.st, ui.me), bad = gm ? P.kind(s.hit) !== gm && !(s.hit === 8 && !P.left(t.st, ui.me)) : s.hit === 8; line(c, [b.x, b.y], [b.x + nx * 0.28 * n, b.y + ny * 0.28 * n], bad ? '#ff5d6c' : '#ffe08a', 2.5); line(c, [s.x, s.y], [s.x + (s.dx - nx * n) * 0.16, s.y + (s.dy - ny * n) * 0.16], '#ffffff80', 2) }
      }
      shown.forEach(p => { if (p) flat(c, cam, ringOf(X(p.x) + 0.06, Y(p.y) - 0.07, BR, 14), 0.012, '#00000059') })
      sunk = sunk.filter(q => (q.t += dt * 3.2) < 1); sunk.forEach(q => { const k = ease(q.t * 1.6); ball(c, q.i, X(lerp(q.x, q.to[0], k)), Y(lerp(q.y, q.to[1], k)), -q.t * 0.5, 1 - q.t * 0.6) })
      shown.map((p, i) => [p, i]).filter(q => q[0]).sort((p, q) => p[0].y - q[0].y).forEach(([p, i]) => ball(c, i, X(p.x), Y(p.y), i === 0 && drag && drag.white ? 0.25 : 0))
      if (aiming && put && w && !(drag && drag.white)) { const q = cam.at(X(w.x), Y(w.y), BR), r = BR * q[2] * (1.7 + 0.15 * Math.sin(now / 220)); c.strokeStyle = '#ffffffb0'; c.lineWidth = 2; c.beginPath(); c.arc(q[0], q[1], r, 0, TAU); c.stroke() }
      for (const [y0, y1] of [[-S - 0.24, -S]]) cush([[-H + g * 1.3, y1], [H - g * 1.3, y1], [H - g, y0], [-H + g, y0]], '#1b9a6b')
      // The stick, behind the white ball
      if ((aiming || hold) && w && !(drag && drag.white)) {
        const d = P.way(P.shot(dir[0], dir[1], 1)), bx = X(w.x), by = Y(w.y), at = (l, z) => cam.at(bx - d[0] * l, by + d[1] * l, z), gap = BR * 1.6 + power * 1.5, tip = at(gap, 0.2), end = at(gap + 6.2, 1.25), n = Math.hypot(end[0] - tip[0], end[1] - tip[1]) || 1, nx = -(end[1] - tip[1]) / n, ny = (end[0] - tip[0]) / n, part = (k0, k1, cols) => { const p = [lerp(tip[0], end[0], k0), lerp(tip[1], end[1], k0)], q = [lerp(tip[0], end[0], k1), lerp(tip[1], end[1], k1)], r = k => lerp(2.2, 5.6, k), gr = c.createLinearGradient(q[0] + nx * 6, q[1] + ny * 6, q[0] - nx * 6, q[1] - ny * 6); cols.forEach((v, i) => gr.addColorStop(i / (cols.length - 1), v)); c.fillStyle = gr; c.beginPath(); poly(c, [[p[0] + nx * r(k0), p[1] + ny * r(k0)], [q[0] + nx * r(k1), q[1] + ny * r(k1)], [q[0] - nx * r(k1), q[1] - ny * r(k1)], [p[0] - nx * r(k0), p[1] - ny * r(k0)]]); c.fill() }
        c.save(); c.shadowColor = '#0009'; c.shadowBlur = 8; c.shadowOffsetX = 10; c.shadowOffsetY = 12; part(0, 0.02, ['#5aa9e6', '#2a6ca3']); part(0.02, 0.05, ['#fff', '#cfc6b0']); part(0.05, 0.62, ['#f4d9a6', '#d6a864', '#8d6230']); part(0.62, 0.66, ['#fff6da', '#c6a451']); part(0.66, 1, ['#7a2d3a', '#42121d', '#1a0509']); c.restore()
      }
      // How hard: pull down, let go
      if (aiming) {
        const h = Math.min(300, a.h * 0.62), y = a.y + (a.h - h) / 2, x = 12; bar = { x, y, h }
        rr(c, x, y, 26, h, 13); c.fillStyle = '#ffffff17'; c.fill(); c.strokeStyle = '#ffffff33'; c.lineWidth = 1; c.stroke()
        if (power > 0) { c.save(); rr(c, x, y, 26, h, 13); c.clip(); const f = c.createLinearGradient(0, y, 0, y + h); f.addColorStop(0, '#3ddc7a'); f.addColorStop(0.5, '#ffc93c'); f.addColorStop(1, '#ff4d60'); c.fillStyle = f; c.fillRect(x, y, 26, h * power); c.restore() }
        const ky = y + 16 + (h - 32) * power; c.save(); c.shadowColor = '#000a'; c.shadowBlur = 8; rr(c, x - 4, ky - 13, 34, 26, 10); c.fillStyle = '#fff'; c.fill(); c.restore(); c.strokeStyle = '#8f98b0'; c.lineWidth = 2; for (const q of [-4, 0, 4]) { c.beginPath(); c.moveTo(x + 6, ky + q); c.lineTo(x + 20, ky + q); c.stroke() }
      }
    },
    down(x, y) {
      if (!t.mine || t.busy) return
      if (bar && x < bar.x + 44) { pull = { y: y - power * (bar.h - 32) }; return }
      const q = pos(0), p = cam.at(X(q.x), Y(q.y), BR)
      drag = { white: !!put && Math.hypot(x - p[0], y - p[1]) < 38, x, y, moved: false }; if (drag.white) ui.buzz('tick')
    },
    move(x, y) {
      if (pull) { const p = clamp((y - pull.y) / (bar.h - 32), 0, 1); if (Math.floor(p * 12) !== Math.floor(power * 12)) ui.buzz('tick'); power = p; return }
      if (!drag) return
      if (drag.white) { const [bx, by] = back(x, y - 34), cx = clamp(bx, P.BR, 1 - P.BR), cy = clamp(by, P.BR, 2 - P.BR), n = [Math.round(cx * P.Q), Math.round(cy / 2 * P.Q)]; if (P.clear(t.st, n[0] / P.Q, n[1] / P.Q * 2)) put = n; return }
      if (Math.hypot(x - drag.x, y - drag.y) < 3 && !drag.moved) return
      const q = pos(0), a = back(drag.x, drag.y), b = back(x, y), w = Math.atan2(b[1] - q.y, b[0] - q.x) - Math.atan2(a[1] - q.y, a[0] - q.x), co = Math.cos(w), si = Math.sin(w)
      dir = [dir[0] * co - dir[1] * si, dir[0] * si + dir[1] * co]; drag.moved = true; drag.x = x; drag.y = y
    },
    up(x, y) {
      if (pull) { pull = null; if (power < 0.03) { power = 0; return } t.go({ ...P.shot(dir[0], dir[1], power), c: put || null }); return }
      const d = drag; drag = null; if (!d) return
      if (d.white) { aimAtOne(); return }
      if (!d.moved) { const q = pos(0), p = back(x, y), n = Math.hypot(p[0] - q.x, p[1] - q.y); if (n > P.BR) dir = [(p[0] - q.x) / n, (p[1] - q.y) / n] }
    },
  })
}

// ------------------------------------------------------------------ Mini golf
function GolfGame(ui) {
  const G = More.R.g, cam = Cam(), clock = Clock(), film = Film(), MID = 4.6; let hole = 0, ball = [0, 0], sink = 0, pull = null, back = []
  const Y = y => y - MID, set = () => { hole = G.hole(t.st); ball = G.ball(t.st); sink = 0; back = [] }
  const t = Turn(ui, 'g', {
    names: () => { const n = [...t.st.t]; n[t.who] += t.st.n || 0; return n }, fresh: set, watch: set,
    ask() { ui.hint(`Hole ${(t.st.k >> 1) + 1} of 3, shot ${(t.st.n || 0) + 1}. Pull back and let go`) },
    async show(m, r) {
      const list = []; G.putt(hole, ball, m, (x, y, bump, inn) => list.push([x, y, bump, inn])); ui.buzz('light'); back = []
      if (list.length) await film.run(list, 1.15, f => { ball = [f[0], f[1]]; back.push(ball); if (back.length > 26) back.shift(); if (f[2]) ui.buzz('tick') })
      if (r.in) { ui.buzz('win'); const q = cam.at(ball[0], Y(ball[1]), 0); ui.burst(q[0], q[1], 26); t.say(r.n === 1 ? 'Hole in one!' : `In ${r.n} shots`, '#7dffa6'); await clock.run(0.35, k => { sink = k }); await wait(500) } else { ball = r.st.at || ball; if (!r.more) t.say('Out of shots', '#ff8b96'); await wait(200) }
      back = []
    },
    done: r => r.in ? (r.n === 1 ? 'Hole in one!' : `In the hole in ${r.n}`) : 'Out of shots, so that hole counts as 9',
  })
  const shotOf = () => { const a = under(cam, pull.x, pull.y, 0), b = under(cam, pull.sx, pull.sy, 0), dx = b[0] - a[0], dy = b[1] - a[1], d = Math.sqrt(dx * dx + dy * dy); return { dx: dx / (d || 1), dy: dy / (d || 1), p: clamp(d / 3.4, 0, 1) } }
  return t.frame({
    draw(c, now, dt) {
      table(ui, cam, 5.7, 10.2, 0.62, 0.8); clock.tick(dt); film.tick(dt)
      const h = G.HOLES[hole], outer = h.w[0], area = outer.reduce((s, p, i) => { const q = outer[(i + 1) % outer.length]; return s + p[0] * q[1] - q[0] * p[1] }, 0), turn = area > 0 ? 1 : -1
      for (const [x, y, s] of [[-3.1, 4.4, 0.5], [3, 3.2, 0.42], [-3.2, -1.2, 0.38], [3.2, -2.6, 0.5]]) { const q = cam.at(x, y, 0); c.globalAlpha = 0.5; ball3(c, q[0], q[1], s * q[2], ['#3f8d5c', '#1c5135', '#0a2417']); c.globalAlpha = 1 }
      // Ground, then the green with its mown stripes
      c.save(); c.shadowColor = '#000'; c.shadowBlur = 40; c.shadowOffsetY = 24 * ui.dpr; flat(c, cam, outer.map(p => [p[0] * 1.06, Y(p[1]) * 1.03]), -0.3, '#0a1d14'); c.restore()
      const green = outer.map(p => [p[0], Y(p[1])]); flat(c, cam, green, 0, shine(c, cam, -MID, MID, 0, ['#58c26b', '#2f8a4c']))
      c.save(); c.beginPath(); poly(c, green.map(p => cam.at(p[0], p[1], 0))); c.clip(); for (let i = -5; i < 5; i += 2) flat(c, cam, around4(0, i, 6, 1), 0.002, '#ffffff12')
      if (h.sand) { const [x0, y0, x1, y1] = h.sand; flat(c, cam, around4((x0 + x1) / 2, Y((y0 + y1) / 2), x1 - x0, y1 - y0), 0.004, '#e8cf96'); for (let i = 0; i < 40; i++) { const r = More.rng(i + 3); r(); flat(c, cam, ringOf(lerp(x0, x1, r()), Y(lerp(y0, y1, r())), 0.03, 6), 0.005, '#b8965a90') } }
      c.restore()
      flat(c, cam, around4(h.s[0], Y(h.s[1]), 0.9, 0.5), 0.004, '#00000022')
      flat(c, cam, ringOf(h.c[0], Y(h.c[1]), G.CUP * 1.16), 0.006, '#ffffffc0'); flat(c, cam, ringOf(h.c[0], Y(h.c[1]), G.CUP), 0.008, '#07130c')
      back.forEach((p, i) => flat(c, cam, ringOf(p[0], Y(p[1]), 0.05 + i * 0.002, 8), 0.01, `rgba(255,255,255,${i / back.length * 0.35})`))
      const T = 0.17, Z = 0.36, parts = []
      outer.forEach((p, i) => { const q = outer[(i + 1) % outer.length], dx = q[0] - p[0], dy = q[1] - p[1], d = Math.hypot(dx, dy), nx = dy / d * turn * T, ny = -dx / d * turn * T; parts.push([Math.max(p[1], q[1]), () => block(c, cam, [[p[0], Y(p[1])], [q[0], Y(q[1])], [q[0] + nx, Y(q[1]) + ny], [p[0] + nx, Y(p[1]) + ny]], 0, 0, -0.3, Z, '#8a5230', '#d99a63')]); parts.push([p[1] - 0.001, () => block(c, cam, ringOf(p[0], Y(p[1]), T, 12), 0, 0, -0.3, Z, '#8a5230', '#e2a872')]) })
      h.w.slice(1).forEach(l => parts.push([l.reduce((s, p) => s + p[1], 0) / l.length, () => { flat(c, cam, l.map(p => [p[0] + 0.12, Y(p[1]) - 0.15]), 0.005, '#0004'); block(c, cam, l.map(p => [p[0], Y(p[1])]), 0, 0, 0, Z, '#7d2233', '#e2566c') }]))
      const roll = () => { const [x, y] = [ball[0], Y(ball[1])]; if (sink >= 1) return; flat(c, cam, ringOf(x + 0.05, y - 0.07, G.GR, 14), 0.009, '#0005'); const q = cam.at(x, y, G.GR - sink * 0.4); c.globalAlpha = 1 - sink; ball3(c, q[0], q[1], G.GR * q[2] * (1 - sink * 0.3), ['#fff', '#f0f2f7', '#9aa3b8']); c.globalAlpha = 1 }
      parts.push([ball[1], roll])
      parts.push([h.c[1] - 0.01, () => {
        const near = Math.hypot(ball[0] - h.c[0], ball[1] - h.c[1]) < 1 ? 0.35 : 1, a = cam.at(h.c[0], Y(h.c[1]), 0), top = cam.at(h.c[0], Y(h.c[1]), 1.9); c.globalAlpha = near; c.strokeStyle = '#f4f6fb'; c.lineWidth = a[2] * 0.07; c.lineCap = 'round'; c.beginPath(); c.moveTo(a[0], a[1]); c.lineTo(top[0], top[1]); c.stroke()
        const u = a[2]; c.fillStyle = COLORS[t.who]; c.beginPath(); c.moveTo(top[0], top[1]); for (let i = 0; i <= 6; i++) c.lineTo(top[0] + i / 6 * u * 0.85, top[1] + Math.sin(now / 160 + i) * u * 0.05 * i / 6 + u * 0.03 * i / 6); for (let i = 6; i >= 0; i--) c.lineTo(top[0] + i / 6 * u * 0.85, top[1] + u * (0.5 - 0.03 * i / 6) + Math.sin(now / 160 + i) * u * 0.05 * i / 6); c.fill(); c.globalAlpha = 1
      }])
      parts.sort((a, b) => b[0] - a[0]).forEach(p => p[1]())
      if (t.mine && !t.busy && pull && pull.on) { const s = shotOf(); if (s.p > 0.03) { const x = ball[0], y = Y(ball[1]); arrowOn(c, cam, x + s.dx * 0.25, y + s.dy * 0.25, s.dx, s.dy, 0.5 + s.p * 2.6, 0.09, heat(s.p), 0.05) } }
      else if (t.mine && !t.busy) { const q = cam.at(ball[0], Y(ball[1]), 0.1); c.strokeStyle = '#ffffff' + Math.round(110 + 70 * Math.sin(now / 240)).toString(16).padStart(2, '0'); c.lineWidth = 2; c.beginPath(); c.ellipse(q[0], q[1], q[2] * 0.34, q[2] * 0.28, 0, 0, TAU); c.stroke() }
    },
    down(x, y) { if (t.mine && !t.busy) pull = { sx: x, sy: y, x, y, on: false } },
    move(x, y) { if (pull) { pull.x = x; pull.y = y; if (Math.hypot(x - pull.sx, y - pull.sy) > 8) pull.on = true } },
    up() { const s = pull && pull.on && shotOf(); pull = null; if (s && s.p > 0.04) t.go(G.shot(s.dx, s.dy, s.p)) },
  })
}

// ------------------------------------------------------------------ Knockout
function KnockGame(ui) {
  const K = More.R.k, S = 4, cam = Cam(), film = Film(), clock = Clock(), flip = ui.me ? -1 : 1; let pull = null, fell = [], rad = null
  const t = Turn(ui, 'k', {
    fresh() { fell = [] }, ask() { ui.hint('Pull one of your penguins back and let go') },
    async show(m, r) {
      const list = []; K.slide(t.st, m, (b, ev) => list.push({ b: b.map(p => p && [p.x, p.y]), ev })); ui.buzz('thud')
      await film.run(list, 1.1, f => f.ev.forEach(e => { if (e[0] === 'hit') { if (e[1] > 0.15) ui.buzz(e[1] > 1 ? 'thud' : 'light') } else { fell.push({ i: e[1], x: e[2] * flip * S, y: e[3] * flip * S, vx: e[4] * flip * S, vy: e[5] * flip * S, t: 0 }); ui.buzz('good') } }))
      const n = r.fell.filter(i => i >> 2 !== t.who).length; if (n) t.say(n > 1 ? `${n} in the water!` : 'Splash!', '#8fe3ff')
      await wait(300)
    },
  })
  const bird = (c, x, y, z, who, alpha, tilt) => {
    c.save(); if (alpha !== undefined) c.globalAlpha = alpha; if (z >= 0) flat(c, cam, ringOf(x + 0.08, y - 0.1, 0.4, 18), 0.012, '#0a2a4a44')
    if (tilt) { const q = cam.at(x, y, z); c.translate(q[0], q[1]); c.rotate(tilt); c.translate(-q[0], -q[1]) }
    stamp(c, cam, 'bird' + who, x, y, z, 0.65, 1.25, (q, m) => {
      const dark = ['#6d7898', '#2a3150', '#0c1020'], P = (px, pz) => m.at(px, -0.42, pz), at = (px, pz) => { const v = P(px, pz); return [v[0], v[1]] }, u = m.at(0, 0, 0)[2]
      for (const s of [-1, 1]) { const [a, b] = m.at(s * 0.19, -0.36, 0.02); q.fillStyle = '#ff9d2e'; q.beginPath(); q.ellipse(a, b, u * 0.15, u * 0.08, 0, 0, TAU); q.fill() }
      lathe(q, m, 0, 0, [[0, 0.28], [0.08, 0.39], [0.3, 0.42], [0.55, 0.36], [0.72, 0.29], [0.9, 0.3], [1.08, 0.26], [1.2, 0.16], [1.26, 0.04]], dark)
      for (const s of [-1, 1]) { const [a, b] = m.at(s * 0.42, -0.05, 0.42); q.fillStyle = s < 0 ? '#4a5474' : '#0c1020'; q.beginPath(); q.ellipse(a, b, u * 0.08, u * 0.24, s * -0.35, 0, TAU); q.fill() }
      let [a, b] = at(0, 0.32), g = q.createLinearGradient(a - u * 0.28, 0, a + u * 0.28, 0); g.addColorStop(0, '#fff'); g.addColorStop(1, '#c3cbdc'); q.fillStyle = g; q.beginPath(); q.ellipse(a, b, u * 0.27, u * 0.27, 0, 0, TAU); q.fill();[a, b] = m.at(0, -0.27, 0.96); q.beginPath(); q.ellipse(a, b, u * 0.2, u * 0.14, 0, 0, TAU); q.fill()
      q.fillStyle = '#10131f'; for (const s of [-1, 1]) { q.beginPath(); q.arc(a + s * u * 0.09, b - u * 0.03, u * 0.035, 0, TAU); q.fill() } q.fillStyle = '#ff9d2e'; q.beginPath(); q.moveTo(a - u * 0.06, b + u * 0.02); q.lineTo(a + u * 0.06, b + u * 0.02); q.lineTo(a, b + u * 0.12); q.fill()
      // A scarf says whose it is
      const [sx, sy] = m.at(0, 0, 0.68); q.strokeStyle = COLORS[who]; q.lineWidth = u * 0.12; q.lineCap = 'round'; q.beginPath(); q.ellipse(sx, sy, u * 0.31, u * 0.19, 0, 0.05, Math.PI - 0.05); q.stroke(); q.beginPath(); q.moveTo(sx + u * 0.16, sy + u * 0.17); q.lineTo(sx + u * 0.21, sy + u * 0.36); q.stroke()
    }); c.restore()
  }
  const shotOf = () => { const a = under(cam, pull.x, pull.y, 0), b = under(cam, pull.sx, pull.sy, 0), dx = b[0] - a[0], dy = b[1] - a[1], d = Math.sqrt(dx * dx + dy * dy); return { dx: dx / (d || 1), dy: dy / (d || 1), p: clamp(d / 3, 0, 1) } }
  const here = (i, b) => b && [b[0] * flip * S, b[1] * flip * S], still = i => { const a = K.at(t.st.b[i]); return a && [a.x * flip * S, a.y * flip * S] }
  return t.frame({
    draw(c, now, dt) {
      table(ui, cam, 8.9, 8.9, 0.68, 1.6); clock.tick(dt); film.tick(dt)
      let g = c.createLinearGradient(0, 0, 0, ui.h); g.addColorStop(0, '#0c2f5e'); g.addColorStop(0.5, '#12609c'); g.addColorStop(1, '#0a2c57'); c.fillStyle = g; c.fillRect(0, 0, ui.w, ui.h)
      c.strokeStyle = '#a9e4ff30'; c.lineWidth = 2; for (let i = 0; i < 26; i++) { const r = More.rng(i * 7 + 1), x = r() * ui.w, y = r() * ui.h, w = 14 + r() * 26, d = Math.sin(now / 900 + i) * 6; c.beginPath(); c.moveTo(x + d, y); c.quadraticCurveTo(x + w / 2 + d, y - 5, x + w + d, y); c.stroke() }
      const want = K.ice(t.st.k) * S, was = rad === null ? want : rad; rad = was + (want - was) * (1 - Math.pow(0.05, dt)); const edge = r => Array.from({ length: 40 }, (_, i) => { const a = i / 40 * TAU, d = r + 0.12 + 0.09 * Math.sin(i * 2.7) + 0.06 * Math.sin(i * 5.1); return [Math.cos(a) * d, Math.sin(a) * d] })
      flat(c, cam, edge(rad + 0.25), -0.62, '#7fd6ff40'); fell = fell.filter(f => (f.t += dt) < 1.4)
      const splash = f => { const x = f.x + f.vx * Math.min(f.t, 0.35) * 0.8, y = f.y + f.vy * Math.min(f.t, 0.35) * 0.8; if (f.t < 0.45) bird(c, x, y, 0.1 - f.t * f.t * 5, f.i >> 2, 1 - f.t * 1.2, f.t * 3 * (f.vx > 0 ? 1 : -1)); if (f.t > 0.3) { const k = (f.t - 0.3) / 1.1; for (let i = 0; i < 3; i++) { c.globalAlpha = (1 - k) * 0.8; const q = cam.at(x, y, -0.6), r = q[2] * (0.3 + k * 1.2 + i * 0.2); c.strokeStyle = '#d9f5ff'; c.lineWidth = 2; c.beginPath(); c.ellipse(q[0], q[1], r, r * 0.75, 0, 0, TAU); c.stroke() } for (let i = 0; i < 10; i++) { const a = i * 2.4, v = 0.6 + (i % 3) * 0.3, z = -0.6 + k * 4 * v - k * k * 6, q = cam.at(x + Math.cos(a) * k * v, y + Math.sin(a) * k * v, Math.max(-0.6, z)); c.fillStyle = '#e9faff'; c.beginPath(); c.arc(q[0], q[1], q[2] * 0.06, 0, TAU); c.fill() } c.globalAlpha = 1 } }
      fell.filter(f => f.y > 0).forEach(splash)
      block(c, cam, edge(rad), 0, 0, -0.6, 0, '#6fb9de', shine(c, cam, -4, 4, 0, ['#f4fcff', '#c4e6f7'])); c.strokeStyle = '#fff'; c.lineWidth = 2; c.beginPath(); poly(c, edge(rad).map(p => cam.at(p[0], p[1], 0))); c.stroke()
      c.strokeStyle = '#8cc9e660'; c.lineWidth = 1.5; for (const l of [[-1.6, 1.9, 0.3, 0.8, 0.9, 1.2], [1.2, -1.8, 0.2, -1.1, -0.8, -1.5], [-2.2, -0.6, -1.4, -0.2, -1.6, 0.4]]) { c.beginPath(); for (let i = 0; i < 6; i += 2) { const q = cam.at(l[i] * rad / 4, l[i + 1] * rad / 4, 0.005); i ? c.lineTo(q[0], q[1]) : c.moveTo(q[0], q[1]) } c.stroke() }
      // What's about to melt
      if (K.ice(t.st.k + 1) < K.ice(t.st.k)) { c.strokeStyle = '#ff5d6caa'; c.lineWidth = 2; c.setLineDash([8, 7]); c.beginPath(); poly(c, ringOf(0, 0, K.ice(t.st.k + 1) * S, 50).map(p => cam.at(p[0], p[1], 0.01))); c.stroke(); c.setLineDash([]) }
      const f = film.now, l = []
      for (let i = 0; i < 8; i++) { let p = f ? here(i, f.b[i]) : still(i); if (!p) continue; if (f && film.next.b[i]) { const n = here(i, film.next.b[i]); p = [lerp(p[0], n[0], film.part), lerp(p[1], n[1], film.part)] } l.push([p[1], () => { const own = t.mine && !t.busy && i >> 2 === ui.me; if (own) flat(c, cam, ringOf(p[0], p[1], 0.5 + 0.03 * Math.sin(now / 230)), 0.01, pull && pull.i === i ? '#ffffffc0' : COLORS[ui.me] + '66'); bird(c, p[0], p[1], 0, i >> 2) }]) }
      if (pull && pull.on) { const s = shotOf(), p = still(pull.i); if (s.p > 0.03) arrowOn(c, cam, p[0] + s.dx * 0.5, p[1] + s.dy * 0.5, s.dx, s.dy, 0.5 + s.p * 2.4, 0.13, heat(s.p), 0.02) }
      l.sort((a, b) => b[0] - a[0]).forEach(q => q[1]()); fell.filter(f => f.y <= 0).forEach(splash)
    },
    down(x, y) { if (!t.mine || t.busy) return; let best = -1, far = 58; for (let i = ui.me * 4; i < ui.me * 4 + 4; i++) { const p = still(i); if (!p) continue; const q = cam.at(p[0], p[1], 0.35), d = Math.hypot(q[0] - x, q[1] - y); if (d < far) { far = d; best = i } } if (best >= 0) { pull = { i: best, sx: x, sy: y, x, y, on: false }; ui.buzz('tick') } },
    move(x, y) { if (pull) { pull.x = x; pull.y = y; if (Math.hypot(x - pull.sx, y - pull.sy) > 8) pull.on = true } },
    up() { const s = pull && pull.on && shotOf(), i = pull && pull.i; pull = null; if (s && s.p > 0.04) t.go({ i, ...K.shot(s.dx * flip, s.dy * flip, s.p) }) },
  })
}

// ------------------------------------------------------------------ Archery
function ArcheryGame(ui) {
  const A = More.R.a, clock = Clock(); let shots = [], aim = null, fly = null, tag = null, round = 0, wind = 0, shake = 0
  const set = () => { shots = t.moves.map(A.pos); round = Math.min(2, t.st.k >> 1); wind = A.wind({ ...t.st, k: Math.min(5, t.st.k) }) }
  const t = Turn(ui, 'a', {
    fresh: set, watch() { set(); shots = [] },
    ask() { ui.hint(`Round ${round + 1} of 3. ${3 - shots.length} ${shots.length === 2 ? 'arrow' : 'arrows'} left. Hold to aim, let go to shoot`) },
    async show(m) { const p = A.pos(m), n = A.points(m); fly = { p, k: 0 }; ui.buzz('light'); await clock.run(0.5, k => { fly.k = k }); fly = null; shots.push(p); shake = 1; ui.buzz(n ? 'thud' : 'tick'); tag = { p, text: n === 10 ? 'Bullseye! 10' : n ? '+' + n : 'Miss', t: 0 }; await wait(550) },
    done: () => `${t.moves.reduce((s, m) => s + A.points(m), 0)} points this round`,
  })
  let R = 0, cx = 0, cy = 0
  const px = p => [cx + p.x * R, cy + p.y * R]
  const sway = now => { const h = (now - aim.t0) / 1000, s = 0.05 + 0.05 * Math.min(4, Math.max(0, h - 1)); return { x: (aim.x - cx) / R + Math.sin(now / 370 + aim.p) * s, y: (aim.y - cy) / R + Math.sin(now / 290 + aim.p * 2) * s } }
  function arrow(c, x, y, len, lean, color, k) { // seen from behind, going into the target
    const ex = x + lean * len, ey = y + len * 0.55; c.strokeStyle = '#0005'; c.lineWidth = 3 * k; c.beginPath(); c.moveTo(x + 3, y + 4); c.lineTo(ex + 8, ey + 9); c.stroke(); c.strokeStyle = '#e6c79a'; c.lineWidth = 3.2 * k; c.lineCap = 'round'; c.beginPath(); c.moveTo(x, y); c.lineTo(ex, ey); c.stroke()
    for (const s of [-1, 0, 1]) { c.fillStyle = s ? color : '#fff'; c.beginPath(); c.moveTo(lerp(x, ex, 0.62), lerp(y, ey, 0.62)); c.lineTo(lerp(x, ex, 0.72) + s * 7 * k, lerp(y, ey, 0.72) - (s ? 0 : 6 * k)); c.lineTo(ex + s * 7 * k, ey + (s ? 1 : -5 * k)); c.lineTo(ex, ey); c.fill() }
  }
  return t.frame({
    draw(c, now, dt) {
      clock.tick(dt); shake = Math.max(0, shake - dt * 5); const a = ui.area, L = ui.look
      R = Math.min(a.w * 0.36, a.h * 0.27) * [1, 0.86, 0.74][round]; cx = ui.w / 2 - L.x * 8; cy = a.y + a.h * 0.4 - L.y * 5
      // Sky, hills, trees and a field, each a little further back
      const hz = cy + R * 0.75; let g = c.createLinearGradient(0, 0, 0, hz); g.addColorStop(0, '#1d3a78'); g.addColorStop(0.6, '#5d7fc0'); g.addColorStop(1, '#f2b98a'); c.fillStyle = g; c.fillRect(0, 0, ui.w, hz + 2)
      c.fillStyle = '#fff3d255'; c.beginPath(); c.arc(ui.w * 0.78 - L.x * 3, hz - R * 1.1, 34, 0, TAU); c.fill(); c.fillStyle = '#fff3d2'; c.beginPath(); c.arc(ui.w * 0.78 - L.x * 3, hz - R * 1.1, 22, 0, TAU); c.fill()
      for (const [col, h, sp, d] of [['#6f7fae', 46, 0.011, 3], ['#4a6488', 30, 0.019, 6]]) { c.fillStyle = col; c.beginPath(); c.moveTo(0, hz + 2); for (let x = 0; x <= ui.w + 12; x += 12) c.lineTo(x, hz - h * (0.6 + 0.4 * Math.sin((x + L.x * d) * sp + h)) - 6); c.lineTo(ui.w, hz + 2); c.fill() }
      for (let i = 0; i < 9; i++) { const r = More.rng(i + 40); r(); const x = r() * ui.w - L.x * 10, s = 26 + r() * 26, y = hz + 4; c.fillStyle = '#1f4a3a'; c.beginPath(); c.moveTo(x, y - s * 1.7); c.lineTo(x + s * 0.42, y); c.lineTo(x - s * 0.42, y); c.fill(); c.fillStyle = '#2f6a4c'; c.beginPath(); c.moveTo(x, y - s * 1.7); c.lineTo(x - s * 0.42, y); c.lineTo(x - s * 0.05, y); c.fill() }
      g = c.createLinearGradient(0, hz, 0, ui.h); g.addColorStop(0, '#6fa657'); g.addColorStop(0.35, '#3f7d43'); g.addColorStop(1, '#12301f'); c.fillStyle = g; c.fillRect(0, hz, ui.w, ui.h - hz)
      c.fillStyle = '#ffffff0d'; for (let i = 0; i < 5; i++) { const w0 = 16, w1 = 130, o = (i - 2) * 2; c.beginPath(); c.moveTo(ui.w / 2 + o * w0 - w0 / 2 - L.x * 9, hz); c.lineTo(ui.w / 2 + o * w0 + w0 / 2 - L.x * 9, hz); c.lineTo(ui.w / 2 + o * w1 + w1 / 2, ui.h); c.lineTo(ui.w / 2 + o * w1 - w1 / 2, ui.h); c.fill() }
      // The target: legs, a thick straw round, the rings
      const legs = cy + R * 1.62; g = c.createRadialGradient(cx, legs, 0, cx, legs, R * 1.3); g.addColorStop(0, '#0008'); g.addColorStop(1, '#0000'); c.save(); c.translate(0, legs * 0.78); c.scale(1, 0.22); c.fillStyle = g; c.fillRect(cx - R * 1.4, legs - R * 1.4, R * 2.8, R * 2.8); c.restore()
      c.lineCap = 'round'; for (const [x0, x1, col] of [[0.1, 0.05, '#4a2c17'], [-0.55, -0.85, '#8d5a34'], [0.55, 0.85, '#6d4224']]) { c.strokeStyle = col; c.lineWidth = R * 0.1; c.beginPath(); c.moveTo(cx + x0 * R, cy + R * 0.2); c.lineTo(cx + x1 * R, legs - (x0 === 0.1 ? R * 0.25 : 0)); c.stroke() }
      c.save(); c.translate(Math.sin(now / 16) * shake * 2.5, 0)
      const ox = R * (0.1 + L.x * 0.06), oy = R * 0.07; for (let i = 8; i >= 0; i--) { c.fillStyle = `rgb(${150 + (8 - i) * 6},${108 + (8 - i) * 5},${58 + (8 - i) * 3})`; c.beginPath(); c.arc(cx + ox * i / 8, cy + oy * i / 8, R * 1.09, 0, TAU); c.fill() }
      ;['#f6f3ea', '#f6f3ea', '#262a38', '#262a38', '#3b9be8', '#3b9be8', '#f04a55', '#f04a55', '#ffd23f', '#ffd23f'].forEach((col, i) => { c.fillStyle = col; c.beginPath(); c.arc(cx, cy, R * (1 - i / 10), 0, TAU); c.fill(); c.strokeStyle = i === 2 || i === 3 ? '#ffffff55' : '#00000038'; c.lineWidth = 1; c.stroke() })
      c.beginPath(); c.arc(cx, cy, 2, 0, TAU); c.fillStyle = '#0008'; c.fill(); g = c.createLinearGradient(cx - R, cy - R, cx + R, cy + R); g.addColorStop(0, '#ffffff2e'); g.addColorStop(0.5, '#ffffff00'); g.addColorStop(1, '#00000040'); c.fillStyle = g; c.beginPath(); c.arc(cx, cy, R, 0, TAU); c.fill()
      shots.forEach((p, i) => { const [x, y] = px(p); arrow(c, x, y, R * 0.42, 0.1 + i * 0.12 + L.x * 0.1, COLORS[t.who], 1) }); c.restore()
      if (fly) { const k = fly.k, [x, y] = px(fly.p), x0 = ui.w / 2, y0 = ui.h * 0.86, e = 1 - Math.pow(1 - k, 1.6), s = lerp(3.4, 1, e); arrow(c, lerp(x0, x, e) - Math.sin(k * Math.PI) * wind * R * 0.02, lerp(y0, y, e) - Math.sin(k * Math.PI) * R * 0.5, R * 0.42 * s, 0.12, COLORS[t.who], s * 0.8) }
      const ready = t.mine && !t.busy
      if (ready) { // The bow in your hands
        const pull = aim ? clamp((now - aim.t0) / 350, 0, 1) : 0, q = aim ? px(sway(now)) : [cx, cy], bx = lerp(ui.w / 2, q[0], 0.25), by = ui.area.y + ui.area.h + 4, w = Math.min(190, ui.w * 0.44)
        c.lineCap = 'round'; c.strokeStyle = '#3a1f0f'; c.lineWidth = 13; const bow = () => { c.beginPath(); c.moveTo(bx - w, by + 12 + pull * 12); c.quadraticCurveTo(bx - w * 0.5, by - 46, bx, by - 40); c.quadraticCurveTo(bx + w * 0.5, by - 46, bx + w, by + 12 + pull * 12); c.stroke() }; bow(); c.strokeStyle = '#a8662f'; c.lineWidth = 8; bow(); c.strokeStyle = '#ffffff30'; c.lineWidth = 2; bow()
        const sx = bx, sy = by + 14 + pull * 62; c.strokeStyle = '#f4f6fbcc'; c.lineWidth = 1.6; c.beginPath(); c.moveTo(bx - w, by + 12 + pull * 12); c.lineTo(sx, sy); c.lineTo(bx + w, by + 12 + pull * 12); c.stroke()
        c.strokeStyle = '#e6c79a'; c.lineWidth = 5; c.beginPath(); c.moveTo(sx, sy); const tx = lerp(sx, q[0], 0.42), ty = lerp(sy, q[1], 0.42); c.lineTo(tx, ty); c.stroke(); c.fillStyle = '#dfe5f0'; const an = Math.atan2(ty - sy, tx - sx); c.beginPath(); c.moveTo(tx + Math.cos(an) * 16, ty + Math.sin(an) * 16); c.lineTo(tx + Math.cos(an + 1.6) * 7, ty + Math.sin(an + 1.6) * 7); c.lineTo(tx + Math.cos(an - 1.6) * 7, ty + Math.sin(an - 1.6) * 7); c.fill()
      }
      if (aim && ready) { const [x, y] = px(sway(now)); c.save(); c.strokeStyle = '#fff'; c.lineWidth = 2.5; c.shadowColor = '#000'; c.shadowBlur = 6; c.beginPath(); c.arc(x, y, 15, 0, TAU); c.stroke(); for (let i = 0; i < 4; i++) { const w = i * TAU / 4; c.beginPath(); c.moveTo(x + Math.cos(w) * 10, y + Math.sin(w) * 10); c.lineTo(x + Math.cos(w) * 22, y + Math.sin(w) * 22); c.stroke() } c.fillStyle = COLORS[ui.me]; c.beginPath(); c.arc(x, y, 3, 0, TAU); c.fill(); c.restore() }
      // The wind: which way, how much
      if (ui.crown < 0.05) { const wx = ui.w / 2, wy = a.y + 20, way = wind > 0 ? 1 : -1; rr(c, wx - 62, wy - 16, 124, 32, 16); c.fillStyle = '#0b0d17a0'; c.fill(); c.fillStyle = '#fff'; c.font = '700 15px system-ui,sans-serif'; c.textAlign = 'center'; c.textBaseline = 'middle'; c.fillText('Wind ' + Math.abs(wind), wx - way * 12, wy + 1); c.strokeStyle = Math.abs(wind) > 5 ? '#ff8b96' : '#8fe3ff'; c.lineWidth = 3; c.lineJoin = 'round'; const ax = wx + way * 42 + Math.sin(now / 200) * 2; c.beginPath(); c.moveTo(ax - way * 10, wy); c.lineTo(ax + way * 8, wy); c.moveTo(ax + way * 2, wy - 6); c.lineTo(ax + way * 8, wy); c.lineTo(ax + way * 2, wy + 6); c.stroke() }
      if (tag) { tag.t += dt; const al = clamp(3 - tag.t * 2.4, 0, 1); if (al <= 0) tag = null; else { const [x, y] = px(tag.p); c.save(); c.globalAlpha = al; c.font = '800 27px system-ui,sans-serif'; c.textAlign = 'center'; c.fillStyle = '#fff'; c.shadowColor = '#000'; c.shadowBlur = 12; c.fillText(tag.text, clamp(x, 90, ui.w - 90), y - 28 - tag.t * 24); c.restore() } }
    },
    down(x, y) { if (t.mine && !t.busy) { aim = { x, y: y - 80, t0: performance.now(), p: Math.random() * TAU }; ui.hint(wind ? `The wind pushes it ${wind > 0 ? 'right' : 'left'}, so aim ${wind > 0 ? 'left' : 'right'}` : 'Let go to shoot') } },
    move(x, y) { if (aim) { aim.x = x; aim.y = y - 80 } },
    up() { if (!aim) return; const s = sway(performance.now()), j = () => (Math.random() + Math.random() - 1) * 0.04; aim = null; t.go(A.aim(s.x + wind * 0.055 + j(), s.y + j())) },
  })
}

// ------------------------------------------------------------------ One go each against the clock: basketball and anagrams
function Solo(ui, g, seconds, o) {
  const s = { on: false, ends: 0, score: 0, left: () => Math.max(0, (s.ends - Date.now()) / 1000), done: false }; let ticked = 0
  s.names = () => { const r = ui.s.st.r, n = r.length === 2 ? [...r] : [0, 1].map(i => i !== ui.me && r[i] !== undefined ? 'Done' : ''); if (r.length < 2 && (s.on || s.done)) n[ui.me] = s.score; return n }
  s.save = () => ui.save({ ends: s.ends, score: s.score, more: o.keep ? o.keep() : null })
  s.finish = () => { if (s.done) return; s.on = false; s.done = true; ui.buzz('win'); ui.hint(o.end()); ui.scores(); ui.ready(Core.play[g](ui.s, [Math.min(4000, s.score)])) }
  s.clock = (c, x, y, w) => {
    const l = s.left(); if (s.on && l < 6 && Math.ceil(l) !== ticked) { ticked = Math.ceil(l); ui.buzz('tick') }
    rr(c, x, y, w, 8, 4); c.fillStyle = '#ffffff1f'; c.fill(); rr(c, x, y, Math.max(8, w * l / seconds), 8, 4); c.fillStyle = l < 10 ? '#ff5d6c' : '#4f8dff'; c.fill(); c.font = '600 14px system-ui,sans-serif'; c.textBaseline = 'alphabetic'; c.fillStyle = '#fffb'; c.textAlign = 'right'; c.fillText(Math.ceil(l) + 's', x + w, y + 25)
  }
  s.turn = async saved => {
    if (o.load) { ui.hint('Loading…'); await o.load() }
    const go = () => { s.on = true; ui.hint(o.hint); ui.scores(); if (o.go) o.go() }
    if (saved && saved.ends) { s.ends = saved.ends; s.score = saved.score || 0; if (o.back) o.back(saved.more); go(); return }
    ui.hint(ui.s.turn ? `${ui.them} already played. You get ${seconds} seconds too` : o.rules)
    ui.buttons([{ text: 'Start', main: true, run: () => { s.ends = Date.now() + seconds * 1000; ui.buttons([]); s.save(); go() } }])
  }
  return s
}
function HoopsGame(ui) {
  const SEC = 40, G = 9.8, B = 0.17, RR = 0.33, H = { y: 3, z: 3.7 }, ST = { x: 0, y: 1.12, z: 0.7 }
  let balls = [], touch = null, next = 0, net = 0, tag = null, F = 0, X = 0, YY = 0, run = 0, made = 0, tries = 0
  const s = Solo(ui, 'h', SEC, { rules: `Flick the ball at the hoop. You both get ${SEC} seconds. 2 points, or 3 if it doesn't touch the rim`, hint: 'Flick up to shoot', end: () => `${s.score} points, ${made} of ${tries} shots`, keep: () => [made, tries], back: m => { [made, tries] = m || [0, 0] } })
  const CAM = { x: 0, y: 1.95, z: -1.5 }, pt = (x, y, z) => { const k = F / (z - CAM.z); return [X + (x - CAM.x) * k, YY - (y - CAM.y) * k, k] }
  /** After 15 seconds the hoop starts to move, and it's faster near the end. */
  const hoop = at => { const e = SEC - (s.ends - at) / 1000; if (!s.on && !balls.length) return 0; if (e < 15) return 0; const u = e - 15; return Math.sin(u * 0.9 + Math.max(0, u - 12) * 0.5) * Math.min(1, u / 2) * 0.75 }
  function step(b, dt, hx) {
    const py = b.y; b.vy -= G * dt; b.x += b.vx * dt; b.y += b.vy * dt; b.z += b.vz * dt; b.r += dt * 7
    const back = H.z + RR + 0.1
    if (b.z + B > back && b.z - B < back + 0.1 && b.vz > 0 && Math.abs(b.x - hx) < 0.78 && b.y > 2.85 && b.y < 4.05) { b.z = back - B; b.vz *= -0.55; b.vx *= 0.9; b.hit = true; ui.buzz('light') }
    const dx = b.x - hx, dz = b.z - H.z, d = Math.hypot(dx, dz) || 1e-6, nx = b.x - (hx + dx / d * RR), ny = b.y - H.y, nz = b.z - (H.z + dz / d * RR), n = Math.hypot(nx, ny, nz)
    if (n < B + 0.015 && !b.in) { const ux = nx / n, uy = ny / n, uz = nz / n, v = b.vx * ux + b.vy * uy + b.vz * uz, o = B + 0.015 - n; b.x += ux * o; b.y += uy * o; b.z += uz * o; if (v < 0) { b.vx -= 1.5 * v * ux; b.vy -= 1.5 * v * uy; b.vz -= 1.5 * v * uz; b.hit = true; if (v < -0.8) ui.buzz('light') } }
    if (!b.in && py >= H.y && b.y < H.y && d < RR - 0.03) { b.in = true; made++; run++; const p = b.hit ? 2 : 3; s.score += p; net = 1; ui.scores(); ui.buzz('win'); tag = { text: b.hit ? '+2' : 'Swish! +3', t: 0, x: hx }; s.save() }
    if (b.in && b.y > H.y - 0.55) { b.vx *= 0.9; b.vz *= 0.9; b.vy *= 0.985 }
    if (b.y < B) { b.y = B; b.vy = Math.abs(b.vy) * 0.55; if (!b.in && !b.out) { b.out = true; run = 0 } }
    b.t += dt
  }
  function ball(c, b) {
    const [x, y, k] = pt(b.x, b.y, b.z), r = B * k; ball3(c, x, y, r, ['#ffc08a', '#ee7a28', '#7a2c08']); c.save(); c.beginPath(); c.arc(x, y, r, 0, TAU); c.clip(); c.translate(x, y); c.rotate(0.25); c.strokeStyle = '#3a1405c0'; c.lineWidth = Math.max(1, r * 0.055)
    const v = Math.sin(b.r || 0); c.beginPath(); c.ellipse(0, 0, r, Math.abs(v) * r, 0, 0, Math.PI, v < 0); c.moveTo(0, -r); c.lineTo(0, r); c.stroke(); for (const q of [-1, 1]) { c.beginPath(); c.arc(q * r * 1.35, 0, r * 0.95, 0, TAU); c.stroke() } c.restore()
  }
  return {
    names: s.names,
    draw(c, now, dt) {
      const a = ui.area, L = ui.look; F = Math.min(a.w * 1.5, a.h * 1.12); X = a.x + a.w / 2; YY = a.y + a.h * 0.56; CAM.x = L.x * 0.25; CAM.y = 1.95 + L.y * 0.12
      const left = s.left(), hx = hoop(Date.now()), quad = (p, col) => { c.fillStyle = col; c.beginPath(); poly(c, p.map(v => pt(...v))); c.fill() }
      if (s.on && left <= 0 && !balls.some(b => !b.in && b.t < 1.7)) s.finish()
      const wall = 7.5, fl = pt(0, 0, wall)[1]; let g = c.createLinearGradient(0, 0, 0, fl); g.addColorStop(0, '#120f2b'); g.addColorStop(1, '#33285f'); c.fillStyle = g; c.fillRect(0, 0, ui.w, fl)
      for (const x of [-2.6, 0, 2.6]) { const [lx, ly, lk] = pt(x, 6.4, wall); g = c.createRadialGradient(lx, ly, 0, lx, ly, lk * 2); g.addColorStop(0, '#fff2c955'); g.addColorStop(1, '#fff2c900'); c.fillStyle = g; c.fillRect(lx - lk * 2, ly - lk * 2, lk * 4, lk * 4) }
      for (let i = 0; i < 46; i++) { const r = More.rng(i * 3 + 11); r(); const p = pt((r() - 0.5) * 11, 0.9 + r() * 1.6, wall); c.fillStyle = ['#ffffff14', '#ff5d6c22', '#4f8dff22', '#ffc93c1c'][i % 4]; c.beginPath(); c.arc(p[0], p[1] + Math.sin(now / 200 + i) * (net > 0 ? 3 : 0.6), p[2] * 0.16, 0, TAU); c.fill() }
      quad([[-7, 0.75, wall], [7, 0.75, wall], [7, 0, wall], [-7, 0, wall]], '#1b1638')
      g = c.createLinearGradient(0, fl, 0, ui.h); g.addColorStop(0, '#8d5a30'); g.addColorStop(0.3, '#c08447'); g.addColorStop(1, '#4e2c12'); c.fillStyle = g; c.fillRect(0, fl, ui.w, ui.h - fl)
      c.strokeStyle = '#3a1c0833'; c.lineWidth = 1; for (let x = -7; x <= 7; x += 0.5) { const p = pt(x, 0, wall), q = pt(x, 0, -0.6); c.beginPath(); c.moveTo(p[0], p[1]); c.lineTo(q[0], q[1]); c.stroke() }
      quad([[-1.2, 0.001, 5], [1.2, 0.001, 5], [1.2, 0.001, 0.4], [-1.2, 0.001, 0.4]], '#b3243a66'); c.strokeStyle = '#ffffffb0'; c.lineWidth = 2; c.beginPath(); poly(c, [[-1.2, 0, 5], [1.2, 0, 5], [1.2, 0, 0.4], [-1.2, 0, 0.4]].map(v => pt(...v))); c.stroke()
      // Post, glass board, then the back of the rim, whatever is inside, the net and the front of the rim
      const bz = H.z + RR + 0.1, box = (x0, x1, y0, y1, z) => [[x0, y0, z], [x1, y0, z], [x1, y1, z], [x0, y1, z]]; quad(box(hx - 0.09, hx + 0.09, 0, 3.1, bz + 0.8), '#232a44'); quad(box(hx - 0.09, hx - 0.03, 0, 3.1, bz + 0.8), '#4b567c')
      quad(box(hx - 0.78, hx + 0.78, 2.85, 4.05, bz + 0.09), '#5f6f9c'); g = c.createLinearGradient(0, pt(0, 4.05, bz)[1], 0, pt(0, 2.85, bz)[1]); g.addColorStop(0, '#f2f7ffd9'); g.addColorStop(1, '#b9c9ebc0'); quad(box(hx - 0.78, hx + 0.78, 2.85, 4.05, bz), g)
      c.strokeStyle = '#fff'; c.lineWidth = 4; c.beginPath(); poly(c, box(hx - 0.76, hx + 0.76, 2.87, 4.03, bz).map(v => pt(...v))); c.stroke(); c.strokeStyle = '#ff4d3a'; c.lineWidth = 3; c.beginPath(); poly(c, box(hx - 0.27, hx + 0.27, 3.08, 3.5, bz).map(v => pt(...v))); c.stroke()
      const rim = (a0, a1, w) => { c.beginPath(); for (let i = 0; i <= 16; i++) { const v = lerp(a0, a1, i / 16), p = pt(hx + Math.cos(v) * RR, H.y, H.z + Math.sin(v) * RR); i ? c.lineTo(p[0], p[1]) : c.moveTo(p[0], p[1]) } c.lineWidth = w; c.lineCap = 'round'; c.stroke() }, rk = pt(hx, H.y, H.z)[2]
      quad(box(hx - 0.08, hx + 0.08, 2.93, 3.05, bz - 0.02), '#c23a1c'); c.strokeStyle = '#b5341a'; rim(0, Math.PI, rk * 0.05)
      const inside = b => b.z > H.z - RR * 1.4 && b.y < H.y + 0.05; balls.filter(inside).sort((p, q) => q.z - p.z).forEach(b => ball(c, b))
      net = Math.max(0, net - dt * 2); c.strokeStyle = '#ffffffb8'; c.lineWidth = 1.5; const nr = (v, k) => { const w = RR * lerp(1, 0.6, k) * (1 + Math.sin(net * 14) * net * 0.25 * k); return pt(hx + Math.cos(v) * w, H.y - k * (0.42 + net * 0.12 * Math.sin(net * 9)), H.z + Math.sin(v) * w) }
      for (let i = 0; i < 12; i++) for (const d of [1, -1]) { c.beginPath(); for (let k = 0; k <= 4; k++) { const p = nr(i / 12 * TAU + d * k * 0.26, k / 4); k ? c.lineTo(p[0], p[1]) : c.moveTo(p[0], p[1]) } c.stroke() }
      c.strokeStyle = '#ff5a34'; rim(Math.PI, TAU, rk * 0.06)
      balls.forEach(b => { const [x, y, k] = pt(b.x, 0, b.z); c.fillStyle = `rgba(0,0,0,${clamp(0.4 - b.y * 0.09, 0.06, 0.4)})`; c.beginPath(); c.ellipse(x, y, B * k, B * k * 0.3, 0, 0, TAU); c.fill() }); balls.filter(b => !inside(b)).sort((p, q) => q.z - p.z).forEach(b => ball(c, b))
      for (const b of balls) for (let i = 0, n = Math.max(1, Math.ceil(dt * 240)); i < n; i++) step(b, dt / n, hx)
      balls = balls.filter(b => b.t < 2.6)
      next -= dt; if (s.on && left > 0 && next <= 0) { const y = touch ? clamp((touch.sy - touch.y) / 500, -0.05, 0.25) : Math.sin(now / 380) * 0.02; ball(c, { ...ST, y: ST.y + y, r: 0.4 }) }
      if (tag) { tag.t += dt; const al = clamp(2.6 - tag.t * 2.4, 0, 1); if (al <= 0) tag = null; else { const p = pt(tag.x, 3.4, H.z); c.save(); c.globalAlpha = al; c.font = '800 30px system-ui,sans-serif'; c.textAlign = 'center'; c.fillStyle = '#ffd86b'; c.shadowColor = '#000'; c.shadowBlur = 12; c.fillText(tag.text + (run > 2 ? `  ${run} in a row` : ''), clamp(p[0], 110, ui.w - 110), p[1] - 70 - tag.t * 26); c.restore() } }
      if (s.on) s.clock(c, 20, a.y + 8, a.w - 40)
    },
    down(x, y) { if (s.on && s.left() > 0 && next <= 0) touch = { sy: y, y, pts: [[x, y, performance.now()]] } },
    move(x, y) { if (touch) { touch.y = y; touch.pts.push([x, y, performance.now()]) } },
    up() {
      if (!touch) return
      const now = performance.now(), l = touch.pts, end = l[l.length - 1], from = l.find(p => now - p[2] < 140) || l[0]; touch = null
      const dx = end[0] - from[0], dy = from[1] - end[1], ms = Math.max(16, end[2] - from[2]); if (dy < 16 || !s.on) return
      // Any decent flick is about right; how hard still matters, and so does where it points
      const v = dy / ms * 1000 / ui.h, T = 1.02, q = 1 + (clamp(0.88 + v * 0.075, 0.86, 1.16) - 1) * 0.75, p = pt(ST.x, ST.y, ST.z), h = pt(0, H.y, H.z), hx = hoop(Date.now() + T * 1000), to = dx / dy * (p[1] - h[1]) / h[2], x = Math.abs(to - hx) < 0.75 ? lerp(to, hx, 0.45) : to
      balls.push({ ...ST, vx: x / T, vy: (H.y - ST.y + G / 2 * T * T) / T * q, vz: (H.z - ST.z) / T * q, r: 0, t: 0 }); tries++; next = 0.45; ui.buzz('light'); s.save()
    },
    replay: () => Promise.resolve(), turn: s.turn,
  }
}
function AnagramGame(ui) {
  const SEC = 60, A = More.R.n, cam = Cam(), tile = outline(0.9, 0.9, 0.19), L = [...ui.s.st.l]; let words = null, order = [0, 1, 2, 3, 4, 5], pick = [], found = [], note = null
  const at = L.map((_, i) => ({ x: i - 2.5, y: -1.15, z: 0 }))
  const s = Solo(ui, 'n', SEC, { load: async () => { words = await loadWords() }, rules: `Make words from six letters. You both get the same ones and ${SEC} seconds`, hint: 'Tap letters, then Enter', end: () => `${s.score} points, ${found.length} ${found.length === 1 ? 'word' : 'words'}`, keep: () => found, back: f => { found = f || [] }, go() { ui.buttons([{ text: 'Shuffle', run: () => { for (let i = 5; i > 0; i--) { const j = Math.floor(Math.random() * (i + 1));[order[i], order[j]] = [order[j], order[i]] } } }, { text: 'Enter', main: true, run: enter }]) } })
  const word = () => pick.map(i => L[i]).join('')
  function enter() {
    const w = word(); if (!s.on || !w) return; pick = []
    if (w.length < 3) note = { text: 'Too short', color: '#ff8b96', t: 0 }
    else if (found.includes(w)) note = { text: 'Already got it', color: '#ffd86b', t: 0 }
    else if (words.set.has(w)) { found.push(w); s.score += A.points(w); note = { text: `${w.toUpperCase()} +${A.points(w)}`, color: '#7dffa6', t: 0 }; ui.buzz('good'); ui.scores(); s.save() } else note = { text: 'Not a word', color: '#ff8b96', t: 0 }
  }
  return {
    names: s.names,
    draw(c, now, dt) {
      const a = ui.area; cam.set({ x: a.x + a.w / 2, y: a.y + a.h * 0.62, zoom: Math.min((a.w - 24) / 6.9, a.h / 6), dist: 12, yaw: ui.look.x * 0.2, pitch: -0.55 + ui.look.y * 0.12 })
      if (s.on && s.left() <= 0) s.finish()
      const show = s.on || s.done || ui.s.st.r.length === 2, w = word(), good = words && w.length > 2 && words.set.has(w), had = good && found.includes(w), k = 1 - Math.pow(0.0006, dt)
      slab(c, cam, 6.6, 4.5, OAK, 0.45); flat(c, cam, outline(6.3, 1.35, 0.3).map(p => [p[0], p[1] + 1.15]), 0.01, '#1c4a42'); flat(c, cam, outline(6.3, 1.35, 0.3).map(p => [p[0], p[1] - 1.15]), 0.01, '#2a1408b0')
      for (let i = 0; i < 6; i++) flat(c, cam, tile.map(p => [p[0] + i - 2.5, p[1] + 1.15]), 0.02, '#0d2b26')
      L.forEach((_, i) => { const n = pick.indexOf(i), to = n < 0 ? [order.indexOf(i) - 2.5, -1.15] : [n - 2.5, 1.15], q = at[i], d = Math.hypot(to[0] - q.x, to[1] - q.y); q.x += (to[0] - q.x) * k; q.y += (to[1] - q.y) * k; q.z = Math.min(0.7, d * 0.4) })
      at.map((q, i) => [q, i]).sort((p, q) => q[0].y - p[0].y || q[0].z - p[0].z).forEach(([q, i]) => {
        const lit = pick.includes(i), z = 0.32 + q.z, col = lit ? (had ? ['#fff0b0', '#ffc93c', '#a87300'] : good ? ['#b4ffcb', '#3ddc7a', '#11813d'] : ['#ffffff', '#dfe6f5', '#7f8aa6']) : ['#fff3d6', '#e6c48c', '#94683a']
        flat(c, cam, tile.map(p => [q.x + p[0] + 0.05 + q.z * 0.1, q.y + p[1] - 0.07 - q.z * 0.15]), 0.025, '#0006'); const f = block(c, cam, tile, q.x, q.y, 0.02 + q.z, z, col[2], shine(c, cam, q.y - 0.45, q.y + 0.45, z, [col[1], col[0]])); c.strokeStyle = '#ffffff99'; c.lineWidth = 1.2; c.beginPath(); poly(c, f); c.stroke()
        c.save(); cam.plane(c, q.x, q.y, z); c.scale(0.01, -0.01); c.font = '800 56px system-ui,sans-serif'; c.textAlign = 'center'; c.textBaseline = 'middle'; const ch = show ? L[i].toUpperCase() : '?'; c.fillStyle = '#ffffffb0'; c.fillText(ch, 1.6, 5.6); c.fillStyle = '#3a2813'; c.fillText(ch, 0, 4); c.restore()
      })
      if (s.on) { s.clock(c, 20, a.y + 8, a.w - 40); c.textAlign = 'left'; c.fillText(found.length + (found.length === 1 ? ' word' : ' words'), 20, a.y + 33) }
      if (note && (note.t += dt) > 1.1) note = null
      const text = w ? (good && !had ? `+${A.points(w)}` : '') : note ? note.text : ''; if (text) { c.textAlign = 'center'; c.textBaseline = 'middle'; c.font = '800 26px system-ui,sans-serif'; c.fillStyle = w ? '#7dffa6' : note.color; c.globalAlpha = w ? 1 : clamp(2.2 - note.t * 2, 0, 1); c.fillText(text, a.x + a.w / 2, a.y + 62); c.globalAlpha = 1 }
      // The latest words you found
      c.font = '600 14px system-ui,sans-serif'; c.textAlign = 'center'; c.fillStyle = '#ffffff99'; c.textBaseline = 'middle'; const l = found.slice(-12).map(v => v.toUpperCase()); for (let r = 0; r * 6 < l.length; r++) c.fillText(l.slice(r * 6, r * 6 + 6).join('  '), a.x + a.w / 2, a.y + 92 + r * 20)
    },
    down(x, y) { if (!s.on) return; let best = -1, far = 1e9; at.forEach((q, i) => { const p = cam.at(q.x, q.y, 0.3), d = Math.hypot(p[0] - x, p[1] - y); if (d < far) { far = d; best = i } }); if (far > cam.at(0, 0, 0)[2] * 0.62) return; const n = pick.indexOf(best); ui.buzz('tick'); if (n >= 0) pick.splice(n, 1); else pick.push(best) },
    move() { }, up() { }, replay: () => Promise.resolve(), turn: s.turn,
  }
}
Object.assign(GAMES, { b: PoolGame, g: GolfGame, k: KnockGame, a: ArcheryGame, h: HoopsGame, n: AnagramGame })
