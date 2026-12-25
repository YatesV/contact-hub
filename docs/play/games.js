// What each game looks like and how you touch it. A game gets [ui] (see ui.js) and gives back:
//   draw(c, now, dt), down/move/up(x, y), replay() -> promise, turn(), and the numbers next to each name.
'use strict'
const TAU = Math.PI * 2
const lerp = (a, b, t) => a + (b - a) * t
const clamp = (v, a, b) => Math.max(a, Math.min(b, v))
const ease = t => 1 - Math.pow(1 - clamp(t, 0, 1), 3)
const wait = ms => new Promise(r => setTimeout(r, ms))
const COLORS = ['#ff5d6c', '#ffc93c']

function rr(c, x, y, w, h, r) { c.beginPath(); c.moveTo(x + r, y); c.arcTo(x + w, y, x + w, y + h, r); c.arcTo(x + w, y + h, x, y + h, r); c.arcTo(x, y + h, x, y, r); c.arcTo(x, y, x + w, y, r); c.closePath() }
function layer(w, h, dpr, paint) { const v = document.createElement('canvas'); v.width = Math.ceil(w * dpr); v.height = Math.ceil(h * dpr); const c = v.getContext('2d'); c.scale(dpr, dpr); paint(c); return v }

// ------------------------------------------------------------------ Four in a row
function FourGame(ui) {
  let drop = null, hover = -1, pending = null, mine = false, cell = 0, ox = 0, oy = 0, front = null, frontFor = ''
  const moves = () => (pending || ui.s).moves
  const size = () => {
    const a = ui.area; cell = Math.min((a.w - 24) / 7.3, a.h / 7.5)
    ox = a.x + (a.w - cell * 7) / 2; oy = a.y + (a.h - cell * 6) / 2 + cell * 0.5
    const k = cell + '|' + ui.dpr
    if (k !== frontFor) {
      frontFor = k
      const pad = cell * 0.18, w = cell * 7 + pad * 2, h = cell * 6 + pad * 2
      front = layer(w, h, ui.dpr, c => {
        const g = c.createLinearGradient(0, 0, w * 0.4, h); g.addColorStop(0, '#5b7cff'); g.addColorStop(0.5, '#3a4fe0'); g.addColorStop(1, '#2733a8')
        c.fillStyle = g; rr(c, 0, 0, w, h, cell * 0.4); c.fill()
        c.strokeStyle = '#ffffff55'; c.lineWidth = 1.5; rr(c, 1, 1, w - 2, h - 2, cell * 0.39); c.stroke()
        for (let x = 0; x < 7; x++) for (let y = 0; y < 6; y++) {
          const cx = pad + (x + 0.5) * cell, cy = pad + (y + 0.5) * cell
          c.globalCompositeOperation = 'destination-out'; c.beginPath(); c.arc(cx, cy, cell * 0.41, 0, TAU); c.fill()
          c.globalCompositeOperation = 'source-over'
          c.lineWidth = cell * 0.05
          c.strokeStyle = '#1a237ecc'; c.beginPath(); c.arc(cx, cy, cell * 0.41, Math.PI * 1.05, Math.PI * 1.95); c.stroke()
          c.strokeStyle = '#a9b8ff88'; c.beginPath(); c.arc(cx, cy, cell * 0.41, Math.PI * 0.1, Math.PI * 0.9); c.stroke()
        }
      })
    }
  }
  const at = (col, row) => [ox + (col + 0.5) * cell, oy + (5.5 - row) * cell]
  function disc(c, x, y, who, glow, alpha) {
    const r = cell * 0.43
    c.save(); c.globalAlpha = alpha === undefined ? 1 : alpha
    if (glow) { c.shadowColor = COLORS[who]; c.shadowBlur = cell * glow }
    const g = c.createRadialGradient(x - r * 0.35, y - r * 0.4, r * 0.1, x, y, r)
    g.addColorStop(0, who ? '#fff0a8' : '#ffb0b8'); g.addColorStop(0.45, COLORS[who]); g.addColorStop(1, who ? '#d98e04' : '#c4213a')
    c.fillStyle = g; c.beginPath(); c.arc(x, y, r, 0, TAU); c.fill()
    c.shadowBlur = 0; c.strokeStyle = who ? '#ffe9a0aa' : '#ffc0c8aa'; c.lineWidth = cell * 0.035; c.beginPath(); c.arc(x, y, r * 0.68, 0, TAU); c.stroke()
    c.restore()
  }
  /** Lets the last disc of [list] fall into place. */
  const fall = list => new Promise(done => {
    const col = +list[list.length - 1], row = [...list].filter(m => +m === col).length - 1
    drop = { col, row, y: 6.4, v: 0, hits: 0, done }
  })
  return {
    names: () => ['', ''],
    draw(c, now, dt) {
      size()
      const list = moves(), b = Core.board(list), st = Core.status(pending || ui.s), won = st.over && st.line && !drop
      const px = ox - cell * 0.18, py = oy - cell * 0.18
      c.fillStyle = '#0a0f2c'; rr(c, px + 3, py + 3, cell * 7.36 - 6, cell * 6.36 - 6, cell * 0.38); c.fill()
      for (let x = 0; x < 7; x++) b[x].forEach((who, y) => {
        if (drop && x === drop.col && y === drop.row) return
        const lit = won && st.line.some(q => q[0] === x && q[1] === y)
        disc(c, ...at(x, y), who, lit ? 0.5 + 0.35 * Math.sin(now / 160) : 0, won && !lit ? 0.35 : 1)
      })
      if (drop) {
        drop.v -= 46 * dt; drop.y += drop.v * dt
        if (drop.y <= drop.row) {
          drop.y = drop.row; ui.buzz(drop.hits ? 'light' : 'thud')
          if (++drop.hits > 3 || drop.v > -3) { const d = drop; drop = null; d.done() } else drop.v *= -0.32
        }
        if (drop) disc(c, ...at(drop.col, drop.y), (list.length - 1) % 2)
        else disc(c, ...at(+list[list.length - 1], [...list].filter(m => m === list[list.length - 1]).length - 1), (list.length - 1) % 2)
      }
      if (mine && hover >= 0 && !pending) {
        const full = b[hover].length >= 6
        if (!full) { c.save(); c.globalAlpha = 0.22; disc(c, ...at(hover, b[hover].length), ui.me, 0, 0.25); c.restore() }
        disc(c, at(hover, 0)[0], oy - cell * 0.72, ui.me, 0.4, full ? 0.3 : 1)
      } else if (mine && !pending) disc(c, ui.area.x + ui.area.w / 2 + Math.sin(now / 700) * cell * 2.4, oy - cell * 0.72, ui.me, 0.3, 0.8)
      c.drawImage(front, px, py, front.width / ui.dpr, front.height / ui.dpr)
    },
    down(x) { this.move(x) },
    move(x) { if (!mine || pending) return; const h = clamp(Math.floor((x - ox) / cell), 0, 6); if (h !== hover) { hover = h; ui.buzz('tick') } },
    async up() {
      if (!mine || pending || hover < 0) return
      const n = Core.play.f(ui.s, hover); hover = -1
      if (!n) { ui.hint('That column is full'); return }
      pending = n; ui.hint('')
      await fall(n.moves)
      if (pending === n) ui.ready(n, () => { pending = null; ui.hint('Tap a column') })
    },
    replay: () => fall(ui.s.moves),
    turn() { mine = true; ui.hint('Tap a column') },
  }
}

// ------------------------------------------------------------------ Darts
function DartsGame(ui) {
  let R = 0, cx = 0, cy = 0, face = null, faceFor = '', stuck = [], fly = null, aim = null, mine = false, who = 0, shake = 0, tag = null, rem = null
  const size = () => {
    const a = ui.area; R = Math.min(a.w * 0.385, a.h * 0.33); cx = a.x + a.w / 2; cy = a.y + a.h * 0.46
    const k = R + '|' + ui.dpr
    if (k === faceFor) return
    faceFor = k
    face = layer(R * 2.6, R * 2.6, ui.dpr, c => {
      c.translate(R * 1.3, R * 1.3)
      let g = c.createRadialGradient(0, 0, R * 0.9, 0, 0, R * 1.26); g.addColorStop(0, '#16181f'); g.addColorStop(0.92, '#0c0d12'); g.addColorStop(1, '#2c3040')
      c.fillStyle = g; c.beginPath(); c.arc(0, 0, R * 1.24, 0, TAU); c.fill()
      const wedge = (i, r0, r1, col) => { const s = (i - 0.5) * TAU / 20 - Math.PI / 2; c.fillStyle = col; c.beginPath(); c.arc(0, 0, r1, s, s + TAU / 20); c.arc(0, 0, r0, s + TAU / 20, s, true); c.closePath(); c.fill() }
      for (let i = 0; i < 20; i++) {
        const d = i % 2 === 0
        wedge(i, 0, R, d ? '#1b1d26' : '#f3e6c8')
        wedge(i, R * 0.57, R * 0.65, d ? '#e63950' : '#12a36b'); wedge(i, R * 0.92, R, d ? '#e63950' : '#12a36b')
      }
      c.strokeStyle = '#cfd6e688'; c.lineWidth = Math.max(1, R * 0.007)
      for (let i = 0; i < 20; i++) { const s = (i - 0.5) * TAU / 20; c.beginPath(); c.moveTo(Math.cos(s) * R * 0.105, Math.sin(s) * R * 0.105); c.lineTo(Math.cos(s) * R, Math.sin(s) * R); c.stroke() }
      for (const r of [0.57, 0.65, 0.92, 1]) { c.beginPath(); c.arc(0, 0, R * r, 0, TAU); c.stroke() }
      c.fillStyle = '#12a36b'; c.beginPath(); c.arc(0, 0, R * 0.105, 0, TAU); c.fill(); c.stroke()
      c.fillStyle = '#e63950'; c.beginPath(); c.arc(0, 0, R * 0.05, 0, TAU); c.fill(); c.stroke()
      c.fillStyle = '#fff'; c.font = `700 ${R * 0.13}px system-ui,sans-serif`; c.textAlign = 'center'; c.textBaseline = 'middle'
      Core.SECTORS.forEach((n, i) => { const s = i * TAU / 20 - Math.PI / 2; c.fillText(n, Math.cos(s) * R * 1.12, Math.sin(s) * R * 1.12) })
      g = c.createLinearGradient(-R, -R, R, R); g.addColorStop(0, '#ffffff22'); g.addColorStop(0.5, '#ffffff00'); g.addColorStop(1, '#00000044')
      c.fillStyle = g; c.beginPath(); c.arc(0, 0, R, 0, TAU); c.fill()
    })
  }
  function dart(c, x, y, scale, color, tilt) {
    c.save(); c.translate(x, y); c.rotate(tilt); c.scale(scale, scale)
    const u = R * 0.012
    c.shadowColor = '#000a'; c.shadowBlur = 8; c.shadowOffsetX = 5; c.shadowOffsetY = 7
    c.fillStyle = '#d7dce8'; c.beginPath(); c.moveTo(0, 0); c.lineTo(u, 8 * u); c.lineTo(-u, 8 * u); c.fill()
    c.fillStyle = '#8b93a7'; rr(c, -1.8 * u, 7 * u, 3.6 * u, 10 * u, 1.4 * u); c.fill()
    c.fillStyle = color; c.beginPath(); c.moveTo(0, 16 * u); c.lineTo(5.5 * u, 23 * u); c.lineTo(5.5 * u, 30 * u); c.lineTo(0, 27 * u); c.lineTo(-5.5 * u, 30 * u); c.lineTo(-5.5 * u, 23 * u); c.fill()
    c.shadowColor = 'transparent'; c.fillStyle = '#ffffff66'; c.fillRect(-0.5 * u, 16 * u, u, 11 * u)
    c.restore()
  }
  const px = d => { const p = Core.dartPos(d); return [cx + p.x * R, cy + p.y * R] }
  const throwTo = d => new Promise(done => { fly = { d, t: 0, done } })
  async function land(d, before) {
    await throwTo(d)
    stuck.push(d); shake = 1; ui.buzz('thud')
    const s = Core.dartScore(d), [x, y] = px(d), after = Core.dartsLeft(before, stuck)
    tag = { text: after.bust ? 'Bust!' : s.label, x, y, t: 0 }
    rem = after.left; ui.scores()
    return after
  }
  const reticle = now => {
    const held = (now - aim.t0) / 1000, amp = 0.045 + 0.035 * Math.min(4, Math.max(0, held - 0.6))
    return { x: (aim.x - cx) / R + Math.sin(now / 310 + aim.p) * amp, y: (aim.y - cy) / R + Math.sin(now / 233 + aim.p * 2) * amp }
  }
  return {
    names: () => { const l = [...ui.s.left]; if (rem !== null) l[who] = rem; return l },
    draw(c, now, dt) {
      size()
      shake = Math.max(0, shake - dt * 5)
      c.save(); c.translate(Math.sin(now / 18) * shake * 3, shake * 2)
      c.save(); c.shadowColor = '#000c'; c.shadowBlur = 40; c.shadowOffsetY = 18; c.drawImage(face, cx - R * 1.3, cy - R * 1.3, R * 2.6, R * 2.6); c.restore()
      stuck.forEach((d, i) => dart(c, ...px(d), 1, COLORS[who], 0.25 + i * 0.12))
      c.restore()
      if (fly) {
        fly.t += dt / 0.3
        const t = clamp(fly.t, 0, 1), [x, y] = px(fly.d)
        dart(c, lerp(cx, x, t), lerp(ui.area.y + ui.area.h + 60, y, t) - Math.sin(t * Math.PI) * R * 0.25, lerp(3.4, 1, ease(t)), COLORS[who], 0.25 * t)
        if (t >= 1) { const f = fly; fly = null; f.done() }
      }
      if (aim && mine) {
        const r = reticle(now), x = cx + r.x * R, y = cy + r.y * R
        c.save(); c.strokeStyle = '#fff'; c.lineWidth = 2.5; c.shadowColor = COLORS[who]; c.shadowBlur = 16
        c.beginPath(); c.arc(x, y, 17, 0, TAU); c.stroke()
        for (let i = 0; i < 4; i++) { const a = i * TAU / 4; c.beginPath(); c.moveTo(x + Math.cos(a) * 11, y + Math.sin(a) * 11); c.lineTo(x + Math.cos(a) * 25, y + Math.sin(a) * 25); c.stroke() }
        c.fillStyle = COLORS[who]; c.beginPath(); c.arc(x, y, 3, 0, TAU); c.fill(); c.restore()
      }
      if (mine) for (let i = stuck.length + (fly ? 1 : 0); i < 3; i++) dart(c, cx + (i - 1) * 44, Math.min(ui.area.y + ui.area.h - R * 0.36, cy + R * 1.42), 1, COLORS[who], 0)
      if (tag) {
        tag.t += dt
        const a = clamp(3 - tag.t * 2, 0, 1), k = ease(tag.t * 5)
        if (a <= 0) tag = null
        else { c.save(); c.globalAlpha = a; c.font = `800 ${28 * (0.6 + 0.4 * k)}px system-ui,sans-serif`; c.textAlign = 'center'; c.fillStyle = '#fff'; c.shadowColor = '#000'; c.shadowBlur = 14; c.fillText(tag.text, clamp(tag.x, 80, ui.w - 80), tag.y - 34 - tag.t * 26); c.restore() }
      }
    },
    down(x, y) { if (mine && !fly && stuck.length < 3) { aim = { x, y: y - 80, t0: performance.now(), p: Math.random() * TAU }; ui.hint('Let go to throw') } },
    move(x, y) { if (aim) { aim.x = x; aim.y = y - 80 } },
    async up() {
      if (!aim || !mine) return
      const r = reticle(performance.now()); aim = null
      const g = () => (Math.random() + Math.random() + Math.random() - 1.5) * 0.03
      const d = Core.dartAt(r.x + g(), r.y + g()), before = ui.s.left[ui.me]
      ui.save([...stuck, d]); ui.hint('')
      await this.after(await land(d, before))
    },
    async after(res) {
      const before = ui.s.left[ui.me]
      if (!res.bust && res.left > 0 && stuck.length < 3) { ui.hint(`${3 - stuck.length} left. Hold, aim, let go`); return }
      mine = false
      ui.hint(res.bust ? `Too many. Back to ${before}` : `${before - res.left} points this turn`)
      await wait(500); ui.ready(Core.play.d(ui.s, [...stuck]))
    },
    async replay() {
      who = 1 - ui.me; rem = ui.s.before; ui.scores()
      for (const d of ui.s.darts) { await land(d, ui.s.before); await wait(420) }
      await wait(500)
    },
    async turn(saved) {
      who = ui.me; rem = null; stuck = []; ui.scores()
      for (const d of saved || []) stuck.push(d)
      mine = true
      const now = Core.dartsLeft(ui.s.left[ui.me], stuck)
      if (stuck.length) { rem = now.left; ui.scores(); await this.after(now) } else ui.hint('Hold to aim, let go to throw. Reach exactly 0')
    },
    still() { who = ui.me; stuck = [...ui.s.darts]; rem = null },
  }
}

// ------------------------------------------------------------------ Cup pong
function PongGame(ui) {
  let cups = 63, view = 0, ball = null, mine = false, shots = [], touch = null, sunk = [], ripples = [], F = 0, X = 0, Y = 0
  // Camera behind the thrower, looking down the table
  const CAM = { y: 4.1, z: -3.6 }, P = 0.42, cp = Math.cos(P), sp = Math.sin(P)
  const size = () => { const a = ui.area; F = Math.min(a.w * 1.62, a.h * 1.15); X = a.x + a.w / 2; Y = a.y + a.h * 0.44 }
  function pt(x, y, z) { const dy = y - CAM.y, dz = z - CAM.z, d = dz * cp - dy * sp, u = dy * cp + dz * sp; const k = F / d; return [X + x * k, Y - u * k, k] }
  function cup(c, i, fade, sink) {
    const q = Core.CUPS[i], [x, y, k] = pt(q.x, Core.RIM + (sink || 0), q.z), [bx, by, bk] = pt(q.x, sink || 0, q.z)
    const r = Core.CUP_R * k, br = Core.CUP_R * 0.74 * bk, flat = 0.44, col = view === 0 ? ['#ff8b96', '#f2384f', '#8f0f24'] : ['#ffe08a', '#f5b010', '#8f5d00']
    c.save(); c.globalAlpha = fade
    c.fillStyle = '#0006'; c.beginPath(); c.ellipse(bx + br * 0.3, by + br * 0.1, br * 1.25, br * flat * 1.2, 0, 0, TAU); c.fill()
    const g = c.createLinearGradient(x - r, 0, x + r, 0); g.addColorStop(0, col[2]); g.addColorStop(0.28, col[0]); g.addColorStop(0.5, col[1]); g.addColorStop(1, col[2])
    c.fillStyle = g; c.beginPath(); c.moveTo(x - r, y); c.lineTo(bx - br, by); c.ellipse(bx, by, br, br * flat, 0, Math.PI, 0, true); c.lineTo(x + r, y); c.closePath(); c.fill()
    c.strokeStyle = '#0002'; c.lineWidth = 1.5
    for (const t of [0.35, 0.62]) { c.beginPath(); c.ellipse(lerp(x, bx, t), lerp(y, by, t), lerp(r, br, t), lerp(r, br, t) * flat, 0, 0, Math.PI); c.stroke() }
    c.fillStyle = '#fff'; c.beginPath(); c.ellipse(x, y, r, r * flat, 0, 0, TAU); c.fill()
    const w = c.createRadialGradient(x, y + r * 0.1, 0, x, y, r); w.addColorStop(0, '#6fd3ff'); w.addColorStop(1, '#1b5fc4')
    c.fillStyle = w; c.beginPath(); c.ellipse(x, y + r * 0.03, r * 0.87, r * flat * 0.85, 0, 0, TAU); c.fill()
    c.fillStyle = '#ffffff55'; c.beginPath(); c.ellipse(x - r * 0.3, y - r * 0.06, r * 0.25, r * 0.07, -0.2, 0, TAU); c.fill()
    c.restore()
  }
  function drawBall(c, x, y, z) {
    if (z > 0 && z < 10 && Math.abs(x) < 2.1 && y > 0) { const [sx, sy, sk] = pt(x, 0, z); c.fillStyle = `rgba(0,0,0,${clamp(0.45 - y * 0.1, 0.08, 0.45)})`; c.beginPath(); c.ellipse(sx, sy, Core.BALL * sk * 1.1, Core.BALL * sk * 0.5, 0, 0, TAU); c.fill() }
    const [px, py, k] = pt(x, y, z), r = Core.BALL * k, g = c.createRadialGradient(px - r * 0.35, py - r * 0.4, r * 0.1, px, py, r)
    g.addColorStop(0, '#fff'); g.addColorStop(0.6, '#eef1f8'); g.addColorStop(1, '#aab2c6'); c.fillStyle = g; c.beginPath(); c.arc(px, py, r, 0, TAU); c.fill()
  }
  function fire(s) {
    const r = Core.throwBall(s, cups)
    return new Promise(done => { ball = { path: r.path, bounces: r.bounces, i: 0, hit: s.hit === undefined ? r.hit : s.hit, trail: [], done } })
  }
  async function shoot(s) {
    const hit = await fire(s)
    if (hit >= 0) { cups &= ~(1 << hit); sunk.push({ i: hit, t: 0 }); const q = Core.CUPS[hit]; ripples.push({ q, t: 0 }); ui.buzz('win'); const [x, y] = pt(q.x, 1, q.z); ui.burst(x, y, 26) }
    ui.scores()
    await wait(hit >= 0 ? 450 : 250)
    return hit
  }
  const left = m => Core.count(m)
  return {
    // Next to each name: how many of the other person's cups they still have to hit
    names: () => { const n = [left(ui.s.cups[1]), left(ui.s.cups[0])]; n[view] = left(cups); return n.map(v => v + ' left') },
    draw(c, now, dt) {
      size()
      const q = (x, z) => pt(x, 0, z).slice(0, 2), quad = (a, b, z0, z1) => { c.beginPath(); c.moveTo(...q(a, z0)); c.lineTo(...q(b, z0)); c.lineTo(...q(b, z1)); c.lineTo(...q(a, z1)); c.closePath() }
      const g = c.createLinearGradient(0, pt(0, 0, 10)[1], 0, pt(0, 0, 0)[1]); g.addColorStop(0, '#1d7a5f'); g.addColorStop(1, '#0d4a3c')
      c.save(); c.shadowColor = '#22e0a066'; c.shadowBlur = 50; c.fillStyle = g; quad(-2.1, 2.1, -0.6, 10); c.fill(); c.restore()
      c.fillStyle = '#ffffffcc'; quad(-2.1, -2.0, -0.6, 10); c.fill(); quad(2.0, 2.1, -0.6, 10); c.fill(); quad(-2.1, 2.1, 9.9, 10); c.fill()
      c.fillStyle = '#ffffff44'; quad(-0.02, 0.02, -0.6, 10); c.fill()
      sunk = sunk.filter(s => (s.t += dt * 2.6) < 1)
      const order = [3, 4, 5, 1, 2, 0]
      const front = ball && ball.path[Math.min(ball.path.length - 1, Math.floor(ball.i))]
      let drawn = !front
      for (const i of order) {
        if (!drawn && front[2] > Core.CUPS[i].z) { drawBall(c, ...front); drawn = true }
        const s = sunk.find(v => v.i === i)
        if (cups >> i & 1) cup(c, i, 1, 0); else if (s) cup(c, i, 1 - s.t, s.t * 1.4)
      }
      if (ball) {
        ball.trail.push(front); if (ball.trail.length > 12) ball.trail.shift()
        ball.trail.forEach((p, i) => { const [x, y, k] = pt(...p); c.fillStyle = `rgba(255,255,255,${i / 12 * 0.18})`; c.beginPath(); c.arc(x, y, Core.BALL * k * (0.4 + i / 24), 0, TAU); c.fill() })
        if (!drawn) drawBall(c, ...front)
        const was = ball.i; ball.i += dt * 120
        if (ball.bounces.some(b => b > was && b <= ball.i)) ui.buzz('light')
        if (ball.i >= ball.path.length - 1) { const b = ball; ball = null; b.done(b.hit) }
      }
      if (mine && !ball) {
        const lift = touch ? clamp((touch.y - touch.sy) / 400, -0.25, 0.1) : Math.sin(now / 420) * 0.03
        drawBall(c, 0, Core.START.y - lift, Core.START.z)
        if (!touch) { const [x, y, k] = pt(0, Core.START.y, Core.START.z), t = now / 900 % 1; c.save(); c.globalAlpha = Math.sin(t * Math.PI) * 0.7; c.strokeStyle = '#fff'; c.lineWidth = 4; c.lineCap = 'round'; c.lineJoin = 'round'; const yy = y - k * 0.35 - t * 40; c.beginPath(); c.moveTo(x - 12, yy); c.lineTo(x, yy - 12); c.lineTo(x + 12, yy); c.stroke(); c.restore() }
      }
    },
    down(x, y) { if (mine && !ball) touch = { sx: x, sy: y, x, y, pts: [[x, y, performance.now()]] } },
    move(x, y) { if (touch) { touch.x = x; touch.y = y; touch.pts.push([x, y, performance.now()]) } },
    async up() {
      if (!touch || !mine || ball) return
      const now = performance.now(), end = touch.pts[touch.pts.length - 1], from = touch.pts.find(p => now - p[2] < 130) || touch.pts[0]; touch = null
      const dx = end[0] - from[0], dy = from[1] - end[1], ms = Math.max(16, end[2] - from[2])
      if (dy < 18) { ui.hint('Flick the ball up at the cups'); return }
      // How hard: screen heights per second. Aim: the ball goes where the flick points on screen.
      let vz = clamp(4.9 + dy / ms * 1000 / ui.h * 1.05, 4.2, 11)
      const b = pt(0, Core.START.y, Core.START.z), t1 = pt(1, Core.RIM, 8.2), perX = (t1[0] - b[0]) / (b[1] - t1[1])
      let x82 = dx / dy / perX, vx = clamp(x82 * vz / 8, -3, 3)
      // A small nudge toward a cup it was already close to
      const T = 1.05, lx = vx * T, lz = Core.START.z + vz * T; let best = null
      Core.CUPS.forEach((q, i) => { if (cups >> i & 1) { const d = Math.hypot(lx - q.x, lz - q.z); if (!best || d < best.d) best = { d, q } } })
      if (best && best.d < 0.95) { vx = lerp(vx, best.q.x / T, 0.4); vz = lerp(vz, (best.q.z - Core.START.z) / T, 0.4) }
      const s = Core.shotFrom(vx, vz); s.hit = Core.throwBall(s, cups).hit
      shots.push(s); ui.save(shots); mine = false; ui.hint('')
      await shoot(s); this.next()
    },
    next() {
      if (!cups || !Core.moreShots(shots)) { const n = shots.filter(s => s.hit >= 0).length; ui.hint(n ? `${n} in` : 'Nothing this time'); ui.ready(Core.play.p(ui.s, shots)); return }
      mine = true
      ui.hint(shots.length && shots.length % 2 === 0 ? 'Both in! Balls back' : shots.length % 2 ? 'One more shot' : 'Flick the ball up at the cups')
    },
    async replay() {
      view = 1 - ui.me; cups = ui.s.cups[ui.me]
      ui.s.shots.forEach(t => { if (t.hit >= 0) cups |= 1 << t.hit })
      ui.scores(); await wait(400)
      for (const t of ui.s.shots) await shoot(t)
      await wait(300)
    },
    turn(saved) {
      view = ui.me; cups = ui.s.cups[1 - ui.me]; shots = saved || []
      shots.forEach(t => { if (t.hit >= 0) cups &= ~(1 << t.hit) })
      ui.scores(); this.next()
    },
    still() { view = ui.me; cups = ui.s.cups[1 - ui.me] },
  }
}

// ------------------------------------------------------------------ Word hunt
function WordsGame(ui) {
  const SECONDS = 75
  let cells = Core.letters(ui.s.seed), words = null, path = [], on = false, ends = 0, found = [], score = 0, cell = 0, ox = 0, oy = 0, note = null, dragging = false, pt = null, lastTick = 0
  const load = () => words ? Promise.resolve() : fetch('words.txt').then(r => r.text()).then(t => { const l = t.split('\n').map(w => w.trim()).filter(Boolean); words = { list: l, set: new Set(l) } })
  const size = () => { const a = ui.area; cell = Math.min((a.w - 24) / 4, (a.h - 120) / 4); ox = a.x + (a.w - cell * 4) / 2; oy = a.y + 104 + Math.max(0, (a.h - 120 - cell * 4) / 2) }
  const mid = i => [ox + ((i & 3) + 0.5) * cell, oy + ((i >> 2) + 0.5) * cell]
  const word = () => path.map(i => cells[i]).join('')
  function finish() {
    if (!on) return
    on = false; path = []
    const best = found.reduce((a, w) => w.length > a.length ? w : a, '')
    ui.buzz('win'); ui.hint(`${score.toLocaleString()} points, ${found.length} ${found.length === 1 ? 'word' : 'words'}`)
    ui.ready(Core.play.w(ui.s, { score, words: found.length, best }))
  }
  const save = () => ui.save({ ends, found })
  return {
    names: () => { const over = ui.s.results.length === 2, n = [0, 1].map(i => over ? ui.s.results[i].score : i !== ui.me && ui.s.results[i] ? 'Done' : ''); if (!over && ui.me >= 0 && (on || score)) n[ui.me] = score; return n },
    draw(c, now, dt) {
      size()
      const left = Math.max(0, (ends - Date.now()) / 1000)
      if (on && left <= 0) finish()
      if (on && left < 6 && Math.ceil(left) !== lastTick) { lastTick = Math.ceil(left); ui.buzz('tick') }
      const w = word(), good = w.length > 2 && words && words.set.has(w), had = good && found.includes(w)
      c.save()
      rr(c, ox - 6, oy - 6, cell * 4 + 12, cell * 4 + 12, 26); c.fillStyle = '#0f3b36'; c.shadowColor = '#000a'; c.shadowBlur = 40; c.fill(); c.shadowBlur = 0
      const show = on || ui.s.results.length === 2 || (!on && score > 0)
      for (let i = 0; i < 16; i++) {
        const [x, y] = mid(i), lit = path.includes(i), k = cell * (lit ? 0.47 : 0.44)
        const g = c.createLinearGradient(0, y - k, 0, y + k)
        if (lit) { g.addColorStop(0, had ? '#ffe58a' : good ? '#8dffb0' : '#fff'); g.addColorStop(1, had ? '#ffc93c' : good ? '#3ddc7a' : '#dfe6f5') } else { g.addColorStop(0, '#f8e7c4'); g.addColorStop(1, '#dcb97f') }
        c.fillStyle = '#0005'; rr(c, x - k, y - k + 4, k * 2, k * 2, cell * 0.2); c.fill()
        c.fillStyle = g; rr(c, x - k, y - k, k * 2, k * 2, cell * 0.2); c.fill()
        c.fillStyle = '#3a2813'; c.font = `800 ${cell * 0.5}px system-ui,sans-serif`; c.textAlign = 'center'; c.textBaseline = 'middle'
        c.fillText(show ? cells[i].toUpperCase() : '?', x, y + cell * 0.03)
      }
      if (path.length) {
        c.strokeStyle = had ? '#ffb300aa' : good ? '#18c964bb' : '#ffffffaa'; c.lineWidth = cell * 0.13; c.lineCap = 'round'; c.lineJoin = 'round'; c.beginPath()
        path.forEach((i, n) => n ? c.lineTo(...mid(i)) : c.moveTo(...mid(i))); if (dragging && pt) c.lineTo(...pt); c.stroke()
      }
      const x = ui.area.x + ui.area.w / 2, y = ui.area.y + 28
      if (on) {
        rr(c, ox, y - 18, cell * 4, 8, 4); c.fillStyle = '#ffffff1f'; c.fill()
        rr(c, ox, y - 18, Math.max(8, cell * 4 * left / SECONDS), 8, 4); c.fillStyle = left < 10 ? '#ff5d6c' : '#4f8dff'; c.fill()
        c.font = '600 14px system-ui,sans-serif'; c.fillStyle = '#fffb'; c.textAlign = 'right'; c.fillText(Math.ceil(left) + 's', ox + cell * 4, y + 6)
        c.textAlign = 'left'; c.fillText(found.length + (found.length === 1 ? ' word' : ' words'), ox, y + 6)
      }
      if (note) { note.t += dt; if (note.t > 0.9) note = null }
      const text = w ? w.toUpperCase() + (good && !had ? ` +${Core.wordPoints(w)}` : '') : note ? note.text : ''
      if (text) { c.globalAlpha = w ? 1 : 1 - note.t; c.textAlign = 'center'; c.textBaseline = 'middle'; c.font = '800 26px system-ui,sans-serif'; c.fillStyle = w ? (had ? '#ffd86b' : good ? '#7dffa6' : '#fff') : note.color; c.fillText(text, x, y + 44) }
      c.restore()
    },
    pick(x, y, first) {
      for (let i = 0; i < 16; i++) {
        const [a, b] = mid(i)
        if (Math.hypot(x - a, y - b) > cell * (first ? 0.5 : 0.4)) continue
        if (path.length > 1 && path[path.length - 2] === i) { path.pop(); ui.buzz('tick'); return }
        if (!path.includes(i) && (!path.length || Core.near(path[path.length - 1], i))) { path.push(i); ui.buzz('tick') }
        return
      }
    },
    down(x, y) { if (!on) return; dragging = true; path = []; pt = [x, y]; this.pick(x, y, true) },
    move(x, y) { if (!on || !dragging) return; pt = [x, y]; this.pick(x, y) },
    up() {
      if (!dragging) return
      dragging = false
      const w = word(); path = []
      if (!on || w.length < 3) return
      if (found.includes(w)) note = { text: 'Already got it', color: '#ffd86b', t: 0 }
      else if (words.set.has(w)) { found.push(w); score += Core.wordPoints(w); note = { text: `+${Core.wordPoints(w)}`, color: '#7dffa6', t: 0 }; ui.buzz('good'); ui.scores(); save() }
      else note = { text: 'Not a word', color: '#ff8b96', t: 0 }
    },
    replay: () => Promise.resolve(),
    async turn(saved) {
      ui.hint('Loading words…'); await load()
      if (!ui.s.turn) while (Core.solve(cells, words.list).size < 60) { ui.s.seed = (ui.s.seed + 1) % 1e9; cells = Core.letters(ui.s.seed) }
      const go = () => { on = true; ui.hint('Drag across letters to spell words'); ui.scores() }
      if (saved) { ends = saved.ends; found = saved.found; score = found.reduce((a, w) => a + Core.wordPoints(w), 0); go(); return }
      ui.hint(ui.s.turn ? `${ui.them} already played. You get the same letters and ${SECONDS} seconds` : `You both get the same letters and ${SECONDS} seconds`)
      ui.buttons([{ text: 'Start', main: true, run: () => { ends = Date.now() + SECONDS * 1000; save(); ui.buttons([]); go() } }])
    },
  }
}
const GAMES = { f: FourGame, d: DartsGame, p: PongGame, w: WordsGame }
