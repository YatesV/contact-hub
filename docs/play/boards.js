// The board games: chess, checkers, reversi, five in a row, mancala, dots and boxes, filler and sea battle. Boards lie on
// a table in front of you: x right, y away from you, z up. The rules are in more.js.
'use strict'
const TINT = { c: ['#f6efdc', '#4a5274'], x: ['#ff5d6c', '#4a5274'], r: ['#4a5274', '#f6f2e6'], i: ['#4a5274', '#f6f2e6'] }

// ------------------------------------------------------------------ Tools
/** Where on the flat surface at height [z] the screen point is. */
function under(cam, sx, sy, z) {
  let x = 0, y = 0
  for (let i = 0; i < 8; i++) {
    const h = 0.01, o = cam.at(x, y, z), a = cam.at(x + h, y, z), b = cam.at(x, y + h, z), ax = (a[0] - o[0]) / h, ay = (a[1] - o[1]) / h, bx = (b[0] - o[0]) / h, by = (b[1] - o[1]) / h, d = ax * by - ay * bx || 1
    const ex = sx - o[0], ey = sy - o[1]; x += (ex * by - ey * bx) / d; y += (ey * ax - ex * ay) / d
  }
  return [x, y]
}
const around4 = (x, y, w, h) => [[x - w / 2, y - h / 2], [x + w / 2, y - h / 2], [x + w / 2, y + h / 2], [x - w / 2, y + h / 2]]
const ringOf = (x, y, r, n) => Array.from({ length: n || 28 }, (_, i) => [x + Math.cos(i / (n || 28) * TAU) * r, y + Math.sin(i / (n || 28) * TAU) * r])
function flat(c, cam, pts, z, color) { c.fillStyle = color; c.beginPath(); poly(c, pts.map(p => cam.at(p[0], p[1], z))); c.fill() }
/** Light from the far left: top to bottom on screen between two heights of the board. */
function shine(c, cam, y0, y1, z, cols) { const a = cam.at(0, y0, z)[1], b = cam.at(0, y1, z)[1], g = c.createLinearGradient(0, b, 0, a); cols.forEach((q, i) => g.addColorStop(i / (cols.length - 1), q)); return g }
/** A round piece lying on the board. cols = [light, color, dark] */
function puck(c, cam, x, y, z, r, h, cols, shade) {
  if (shade !== 0) flat(c, cam, ringOf(x + 0.08 + z * 0.15, y - 0.1 - z * 0.2, r * 1.03), 0.005, `rgba(0,0,0,${shade || 0.35})`)
  const low = ringOf(x, y, r).map(p => cam.at(p[0], p[1], z)), top = ringOf(x, y, r).map(p => cam.at(p[0], p[1], z + h)), [sx, sy, k] = cam.at(x, y, z + h)
  let g = c.createLinearGradient(sx - r * k, 0, sx + r * k, 0); g.addColorStop(0, cols[1]); g.addColorStop(0.3, cols[0]); g.addColorStop(1, cols[2])
  c.fillStyle = g; c.beginPath(); poly(c, hull(low.concat(top))); c.fill()
  g = c.createLinearGradient(sx - r * k * 0.6, sy - r * k * 0.6, sx + r * k * 0.6, sy + r * k * 0.6); g.addColorStop(0, cols[0]); g.addColorStop(1, cols[1])
  c.fillStyle = g; c.beginPath(); poly(c, top); c.fill(); c.strokeStyle = '#ffffff55'; c.lineWidth = 1; c.stroke()
}
function ball3(c, x, y, r, cols) { const g = c.createRadialGradient(x - r * 0.35, y - r * 0.4, r * 0.08, x, y, r); g.addColorStop(0, cols[0]); g.addColorStop(0.55, cols[1]); g.addColorStop(1, cols[2]); c.fillStyle = g; c.beginPath(); c.arc(x, y, r, 0, TAU); c.fill() }
/** Something turned on a lathe, standing at (x, y): [height, radius] from the bottom up. */
function lathe(c, cam, x, y, prof, cols) {
  for (let i = 1; i < prof.length; i++) {
    const [z0, r0] = prof[i - 1], [z1, r1] = prof[i], a = ringOf(x, y, r0).map(p => cam.at(p[0], p[1], z0)), b = ringOf(x, y, r1).map(p => cam.at(p[0], p[1], z1)), [sx, , k] = cam.at(x, y, z1), r = Math.max(r0, r1) * k
    const g = c.createLinearGradient(sx - r, 0, sx + r, 0); g.addColorStop(0, cols[1]); g.addColorStop(0.28, cols[0]); g.addColorStop(0.55, cols[1]); g.addColorStop(1, cols[2])
    c.fillStyle = g; c.beginPath(); poly(c, hull(a.concat(b))); c.fill()
  }
}
/** Things that always look the same are painted once and then only copied. [up] and [half] = how far it reaches, in board units. */
const painted = new Map()
function stamp(c, cam, name, x, y, z, half, up, paint, tip) {
  const [sx, sy, k] = cam.at(x, y, z), zoom = Math.max(8, Math.ceil(k / 6) * 6), dpr = c.canvas.width / (window.innerWidth || 1), key = name + zoom + '|' + dpr
  let l = painted.get(key)
  if (!l) { if (painted.size > 90) painted.clear(); l = layer(half * 2 * zoom, (up + half) * zoom, dpr, q => { const m = Cam(); m.set({ x: half * zoom, y: up * zoom, zoom, dist: 40, yaw: 0, pitch: tip || -0.65 }); paint(q, m) }); painted.set(key, l) }
  c.drawImage(l, sx - half * k, sy - up * k, half * 2 * k, (up + half) * k)
}
/** The slab a board is on, with its shadow. */
function slab(c, cam, w, h, wood, round) {
  const pts = outline(w, h, round || 0.3), T = 0.5
  c.save(); c.shadowColor = '#000'; c.shadowBlur = 50; c.shadowOffsetY = 26 * (c.canvas.width / window.innerWidth); block(c, cam, pts, 0, 0, -T, 0, wood[2]); c.restore()
  const [lx] = cam.at(-w / 2, 0, 0), [rx] = cam.at(w / 2, 0, 0), g = c.createLinearGradient(lx, 0, rx, 0); g.addColorStop(0, wood[2]); g.addColorStop(0.4, wood[1]); g.addColorStop(1, wood[2])
  const front = block(c, cam, pts, 0, 0, -T, 0, g, shine(c, cam, -h / 2, h / 2, 0, [wood[1], wood[0]]))
  c.strokeStyle = '#ffffff40'; c.lineWidth = 1.2; c.beginPath(); poly(c, front); c.stroke()
}
const OAK = ['#c98a52', '#8f5630', '#4a2815'], DARKWOOD = ['#7d4c2c', '#553019', '#2c170b'], NAVY = ['#3d4a9c', '#28316f', '#141a42']
/** Fits a board of w x h (seen at an angle) into the space there is. */
function table(ui, cam, w, h, pitch, tall, top) {
  const a = ui.area, cp = Math.cos(pitch), sp = Math.abs(Math.sin(pitch)), t = (top || 0) + (ui.crown || 0) * 62
  const zoom = Math.min((a.w - 14) / w / (1 + h * sp / 60), (a.h - t - 16) / (h * cp + (tall || 0.5) * sp + 0.5))
  cam.set({ x: a.x + a.w / 2, y: a.y + t + (a.h - t) / 2 + (tall || 0) * sp * zoom * 0.3, zoom, dist: 30, yaw: ui.look.x * 0.1, pitch: -pitch + ui.look.y * 0.09 })
  return zoom
}

/**
 * What every game here shares: the moves so far this turn, showing theirs, undo, and finishing the turn.
 * o.show(move, result) plays one move on screen, o.ask() says what to do, o.undo = moves can be taken back.
 */
function Turn(ui, g, o) {
  const R = More.R[g], t = { R, st: ui.s.turn ? ui.s.before : ui.s.st, moves: [], mine: false, busy: false, who: ui.me, last: null, note: null }
  let game = null
  t.say = (text, color) => { t.note = { text, color: color || '#fff', t: 0 } }
  t.step = async m => {
    const r = R.move(t.st, m, t.who); if (!r) return null
    t.busy = true; ui.hint(''); await o.show(m, r); t.st = r.st; t.last = m; t.busy = false; if (o.after) o.after(m, r)
    if (ui.game === game) ui.scores()
    return r
  }
  const undo = () => { t.moves = []; t.st = ui.s.st; t.last = null; if (o.fresh) o.fresh(); ui.big(''); next(null) }
  const next = r => {
    if (r && (r.over !== undefined || !r.more)) { t.mine = false; const n = Core.play[g](ui.s, t.moves); ui.hint(o.done ? o.done(r) || '' : ''); ui.ready(n, o.undo ? undo : null); return }
    t.mine = true; ui.scores(); ui.buttons(o.undo && t.moves.length ? [{ text: 'Undo', run: undo }] : []); o.ask(r)
  }
  /** Your move. False when it isn't allowed. */
  t.go = async m => {
    if (!t.mine || t.busy || !R.move(t.st, m, t.who)) return false
    t.mine = false; ui.buttons([]); t.moves.push(m); if (!o.undo) ui.save(t.moves)
    const r = await t.step(m); if (ui.game === game) next(r)
    return true
  }
  t.frame = f => game = {
    names: () => o.names ? o.names() : R.score ? R.score(t.st) : ['', ''],
    async replay() { t.who = 1 - ui.me; t.st = ui.s.before; if (o.watch) o.watch(); await wait(350); for (const m of ui.s.moves) { if (ui.game !== game) return; await t.step(m); await wait(260) } t.st = ui.s.st },
    turn(saved) {
      t.who = ui.me; t.st = ui.s.st; let r = null
      for (const m of Array.isArray(saved) && !o.undo ? saved : []) { const n = (!r || (r.more && r.over === undefined)) && R.move(t.st, m, t.who); if (!n) break; r = n; t.st = r.st; t.moves.push(m); t.last = m }
      if (o.fresh) o.fresh(); next(r)
    },
    still() { t.who = 1 - ui.me; t.st = ui.s.st; t.last = ui.s.moves[ui.s.moves.length - 1]; if (o.fresh) o.fresh() },
    down() { }, move() { }, up() { }, ...f,
    draw(c, now, dt) {
      f.draw(c, now, dt)
      if (t.note) { const n = t.note, a = clamp(4 - n.t * 2.6, 0, 1), k = ease(n.t * 5); n.t += dt; if (a <= 0) t.note = null; else { c.save(); c.globalAlpha = a; c.font = `800 ${30 * (0.7 + 0.3 * k)}px system-ui,sans-serif`; c.textAlign = 'center'; c.fillStyle = n.color; c.lineJoin = 'round'; c.lineWidth = 7; c.strokeStyle = 'rgba(9,12,32,0.75)'; const y = ui.area.y + ui.area.h * 0.2 - n.t * 14; c.strokeText(n.text, ui.w / 2, y); c.fillText(n.text, ui.w / 2, y); c.restore() } }
    },
  }
  return t
}
/** Runs [each](0 to 1) from the drawing loop for [sec] seconds. */
function Clock() { const l = []; return { run: (sec, each) => new Promise(done => l.push({ t: 0, sec, each, done })), tick(dt) { for (const a of [...l]) { a.t = Math.min(1, a.t + dt / a.sec); a.each(a.t); if (a.t >= 1) { l.splice(l.indexOf(a), 1); a.done() } } } } }
const smooth = t => t * t * (3 - 2 * t)

// ------------------------------------------------------------------ Chess and checkers
const IVORY = ['#fffef8', '#eadfc6', '#9c875f'], EBONY = ['#8d97bf', '#3d4569', '#12162b']
const PIECES = {
  p: [[0, 0.3], [0.08, 0.3], [0.13, 0.21], [0.2, 0.15], [0.46, 0.09], [0.5, 0.17], [0.55, 0.09]],
  r: [[0, 0.33], [0.1, 0.33], [0.16, 0.25], [0.24, 0.2], [0.62, 0.17], [0.68, 0.25], [0.86, 0.25]],
  n: [[0, 0.33], [0.1, 0.33], [0.16, 0.25], [0.26, 0.21]],
  b: [[0, 0.33], [0.1, 0.33], [0.16, 0.24], [0.25, 0.17], [0.66, 0.1], [0.71, 0.2], [0.77, 0.11], [0.88, 0.17], [1, 0.13], [1.12, 0.03]],
  q: [[0, 0.35], [0.1, 0.35], [0.17, 0.26], [0.26, 0.18], [0.82, 0.11], [0.87, 0.21], [0.93, 0.13], [1.14, 0.24], [1.18, 0.18]],
  k: [[0, 0.35], [0.1, 0.35], [0.17, 0.26], [0.26, 0.19], [0.88, 0.13], [0.94, 0.23], [1, 0.14], [1.2, 0.22], [1.27, 0.12]],
}
function chessman(c, cam, k, cols) {
  lathe(c, cam, 0, 0, PIECES[k], cols)
  const orb = (z, r) => { const [x, y, q] = cam.at(0, 0, z); ball3(c, x, y, r * q, cols) }
  if (k === 'p') orb(0.68, 0.17)
  if (k === 'b') { orb(1.15, 0.05); const a = cam.at(0.02, -0.15, 0.93), b = cam.at(0.14, -0.1, 1.05); c.strokeStyle = cols[2]; c.lineWidth = a[2] * 0.03; c.beginPath(); c.moveTo(a[0], a[1]); c.lineTo(b[0], b[1]); c.stroke() }
  if (k === 'r') for (let i = 0; i < 6; i++) { const a = i / 6 * TAU + 0.5, b = [0.86, 0.98].map(z => ringOf(Math.cos(a) * 0.19, Math.sin(a) * 0.19, 0.065, 8).map(p => cam.at(p[0], p[1], z))); c.fillStyle = Math.cos(a) < 0 ? cols[0] : cols[1]; c.beginPath(); poly(c, hull(b[0].concat(b[1]))); c.fill() }
  if (k === 'q') { for (let i = 0; i < 8; i++) { const a = i / 8 * TAU, [x, y, q] = cam.at(Math.cos(a) * 0.2, Math.sin(a) * 0.2, 1.2); ball3(c, x, y, 0.05 * q, cols) } orb(1.26, 0.075) }
  if (k === 'k') { const bar = (x0, x1, z0, z1) => { c.fillStyle = cols[1]; c.beginPath(); poly(c, [[x0, z0], [x1, z0], [x1, z1], [x0, z1]].map(p => cam.at(p[0], 0, p[1]))); c.fill(); c.strokeStyle = cols[2]; c.lineWidth = 0.8; c.stroke() }; bar(-0.035, 0.035, 1.24, 1.56); bar(-0.11, 0.11, 1.36, 1.44) }
  if (k === 'n') {
    const head = [[-0.2, 0.26], [0.2, 0.26], [0.23, 0.55], [0.17, 0.85], [0.03, 1.02], [0, 1.12], [-0.06, 1.02], [-0.17, 0.92], [-0.33, 0.72], [-0.31, 0.6], [-0.21, 0.6], [-0.09, 0.66], [-0.15, 0.48]]
    for (let i = 0; i <= 6; i++) { const y = 0.1 - i * 0.033, s = head.map(p => cam.at(p[0], y, p[1])); if (i < 6) c.fillStyle = cols[2]; else { const [x0] = cam.at(-0.3, y, 0.6), [x1] = cam.at(0.25, y, 0.6), g = c.createLinearGradient(x0, 0, x1, 0); g.addColorStop(0, cols[0]); g.addColorStop(0.5, cols[1]); g.addColorStop(1, cols[2]); c.fillStyle = g } c.beginPath(); poly(c, s); c.fill() }
    const [x, y, q] = cam.at(-0.09, -0.1, 0.86); c.fillStyle = cols[2]; c.beginPath(); c.arc(x, y, q * 0.028, 0, TAU); c.fill()
    c.strokeStyle = cols[2] + '99'; c.lineWidth = q * 0.02; for (let i = 0; i < 4; i++) { const a = cam.at(0.19 - i * 0.012, -0.1, 0.5 + i * 0.11), b = cam.at(0.08, -0.1, 0.54 + i * 0.1); c.beginPath(); c.moveTo(a[0], a[1]); c.lineTo(b[0], b[1]); c.stroke() }
  }
}
function SquaresGame(ui, g) {
  const cam = Cam(), chess = g === 'c', clock = Clock(), flip = ui.me ? -1 : 1
  let sel = -1, spots = [], drag = null, going = [], gone = null
  const X = s => ((s & 7) - 3.5) * flip, Y = s => ((s >> 3) - 3.5) * flip
  const mineAt = s => chess ? t.st.b[s] !== '.' && (t.st.b[s] < 'a' ? 0 : 1) === ui.me : t.st.b[s] > 0 && (t.st.b[s] > 2 ? 1 : 0) === ui.me
  const t = Turn(ui, g, {
    undo: true,
    names: () => chess ? ['', ''] : [0, 1].map(p => t.st.b.filter(v => v && (v > 2 ? 1 : 0) === p).length),
    fresh() { sel = -1; spots = []; drag = null },
    ask() {
      if (t.st.on !== undefined) { choose(t.st.on); ui.hint('Jump again'); return }
      const check = chess && t.R.inCheck(t.st.b, ui.me); ui.hint(check ? "You're in check" : chess ? `You're ${ui.me ? 'black' : 'white'}. Tap a piece, then a square` : t.st.b.some((_, i) => t.R.moves(t.st, i, ui.me).some(m => Math.abs((m >> 3) - (i >> 3)) === 2)) ? 'You have a jump, so you have to take it' : 'Tap a piece, then a square')
    },
    async show(m, r) {
      const a = t.st.b, b = r.st.b, from = drag && drag.s === m.from ? [drag.x, drag.y] : [X(m.from), Y(m.from)], jump = !chess && Math.abs((m.to >> 3) - (m.from >> 3)) === 2, height = jump || (chess && a[m.from].toLowerCase() === 'n') ? 0.9 : drag ? 0 : 0.25
      const took = chess ? (a[m.to] !== '.' ? m.to : a[m.from].toLowerCase() === 'p' && (m.from & 7) !== (m.to & 7) ? (m.from & 56) + (m.to & 7) : -1) : jump ? (m.from + m.to) / 2 : -1
      going = [{ p: a[m.from], s: m.from, from, to: [X(m.to), Y(m.to)], h: height }]
      if (chess && a[m.from].toLowerCase() === 'k' && Math.abs(m.to - m.from) === 2) { const row = m.from & 56, s = row + (m.to > m.from ? 7 : 0), e = row + (m.to > m.from ? 5 : 3); going.push({ p: a[s], s, from: [X(s), Y(s)], to: [X(e), Y(e)], h: 0 }) }
      sel = -1; spots = []; drag = null; gone = took < 0 ? null : { s: took, k: 0 }
      await clock.run(jump ? 0.34 : 0.3, k => { going.forEach(q => { q.k = k }); if (gone) gone.k = clamp(k * 1.6 - 0.6, 0, 1) })
      going = []; gone = null; ui.buzz(took < 0 ? 'light' : 'thud')
      if (took >= 0) { const q = cam.at(X(took), Y(took), 0.3); ui.burst(q[0], q[1], 8) }
      if (chess && r.over === undefined && t.R.inCheck(b, 1 - t.who)) t.say('Check!', '#ff8b96')
      if (chess && r.over >= 0) t.say('Checkmate')
      if (chess && a[m.from].toLowerCase() === 'p' && b[m.to].toLowerCase() === 'q') t.say('New queen!', '#ffd86b')
    },
  })
  const choose = s => { sel = s; spots = t.R.moves(t.st, s, ui.me) }
  function piece(c, p, x, y, z, alpha) {
    c.save(); if (alpha !== undefined) c.globalAlpha = alpha
    if (!chess) {
      const cols = p > 2 ? ['#7a84ad', '#3b4367', '#14182c'] : ['#ff9aa3', '#ef3b52', '#8a1024'], n = p % 2 ? 1 : 2
      flat(c, cam, ringOf(x + 0.08 + z * 0.2, y - 0.1 - z * 0.25, 0.4), 0.005, '#0006')
      for (let i = 0; i < n; i++) stamp(c, cam, 'man' + (p > 2), x, y, z + i * 0.17, 0.5, 0.7, (q, m) => { puck(q, m, 0, 0, 0, 0.39, 0.17, cols, 0); q.strokeStyle = cols[2] + 'aa'; q.lineWidth = m.at(0, 0, 0)[2] * 0.035; for (const r of [0.29, 0.2]) { q.beginPath(); poly(q, ringOf(0, 0, r).map(v => m.at(v[0], v[1], 0.17))); q.stroke() } })
      if (n === 2) { c.save(); cam.plane(c, x, y, z + 0.35); c.fillStyle = '#ffd86b'; c.strokeStyle = '#7a4d00'; c.lineWidth = 0.02; c.beginPath(); c.moveTo(-0.17, -0.11); c.lineTo(-0.2, 0.12); c.lineTo(-0.09, 0.02); c.lineTo(0, 0.17); c.lineTo(0.09, 0.02); c.lineTo(0.2, 0.12); c.lineTo(0.17, -0.11); c.closePath(); c.fill(); c.stroke(); c.restore() }
    } else {
      flat(c, cam, ringOf(x + 0.13 + z * 0.2, y - 0.03 - z * 0.25, 0.32), 0.005, '#0005')
      stamp(c, cam, 'chess' + p, x, y, z, 0.5, 1.35, (q, m) => chessman(q, m, p.toLowerCase(), p < 'a' ? IVORY : EBONY), -0.72)
    }
    c.restore()
  }
  return t.frame({
    draw(c, now, dt) {
      table(ui, cam, 9, 9, 0.72, 1.2); clock.tick(dt)
      slab(c, cam, 8.9, 8.9, DARKWOOD)
      const light = shine(c, cam, -4, 4, 0.01, chess ? ['#f3e3c2', '#d9bf92'] : ['#f0dcc0', '#d3b48c']), dark = shine(c, cam, -4, 4, 0.01, chess ? ['#8a6a4e', '#654732'] : ['#3f7d5d', '#285740'])
      flat(c, cam, around4(0, 0, 8.12, 8.12), 0.005, '#2a160a')
      for (let s = 0; s < 64; s++) flat(c, cam, around4(X(s), Y(s), 1.003, 1.003), 0.01, ((s & 7) + (s >> 3)) % 2 ? light : dark)
      if (t.last && !t.busy) for (const s of [t.last.from, t.last.to]) flat(c, cam, around4(X(s), Y(s), 1, 1), 0.012, '#ffd45a59')
      if (chess && !t.busy) for (const p of [0, 1]) if (t.R.inCheck(t.st.b, p)) { const s = t.st.b.indexOf(p ? 'k' : 'K'); flat(c, cam, around4(X(s), Y(s), 1, 1), 0.012, '#ff3b52a0') }
      if (sel >= 0) flat(c, cam, around4(X(sel), Y(sel), 1, 1), 0.013, '#4f8dff90')
      const pulse = 0.5 + 0.5 * Math.sin(now / 260)
      spots.forEach(s => { const full = chess ? t.st.b[s] !== '.' : false; if (full) { flat(c, cam, ringOf(X(s), Y(s), 0.48), 0.013, '#ff5d6c99') } else flat(c, cam, ringOf(X(s), Y(s), 0.15 + pulse * 0.03), 0.013, '#2f6bffb0') })
      // Far rows first, so nearer pieces stand in front
      const l = []
      for (let s = 0; s < 64; s++) { const p = t.st.b[s]; if (!p || p === '.' || going.some(q => q.s === s) || (drag && drag.s === s && drag.on)) continue; l.push([Y(s), () => gone && gone.s === s ? piece(c, p, X(s), Y(s), -gone.k * 0.2, 1 - gone.k) : piece(c, p, X(s), Y(s), sel === s ? 0.12 + pulse * 0.05 : 0)]) }
      going.forEach(q => { const k = smooth(q.k || 0), x = lerp(q.from[0], q.to[0], k), y = lerp(q.from[1], q.to[1], k); l.push([y - 0.01, () => piece(c, q.p, x, y, Math.sin(k * Math.PI) * q.h)]) })
      if (drag && drag.on) l.push([drag.y, () => piece(c, t.st.b[drag.s], drag.x, drag.y, 0.35)])
      l.sort((a, b) => b[0] - a[0]).forEach(q => q[1]())
    },
    at(x, y) { const p = under(cam, x, y, 0), f = Math.floor(p[0] * flip + 4), r = Math.floor(p[1] * flip + 4); return f < 0 || r < 0 || f > 7 || r > 7 ? -1 : r * 8 + f },
    down(x, y) {
      if (!t.mine || t.busy) return
      let s = this.at(x, y)
      if (spots.includes(s)) { drag = null; t.go({ from: sel, to: s }); return }
      // A finger on the top of a tall piece is really over the square behind it
      if (s < 0 || !mineAt(s)) { const b = this.at(x, y + cam.at(0, 0, 0)[2] * 0.45); if (b >= 0 && mineAt(b)) s = b }
      if (s >= 0 && mineAt(s) && t.st.on === undefined) { choose(s); ui.buzz('tick'); if (!spots.length) ui.hint(chess ? "That one can't move" : t.st.b.some((_, i) => t.R.moves(t.st, i, ui.me).length) ? "That one can't go right now" : '') }
      else if (t.st.on === undefined) { sel = -1; spots = [] }
      if (sel >= 0 && s === sel) drag = { s: sel, sx: x, sy: y, x: X(sel), y: Y(sel), on: false }
    },
    move(x, y) { if (!drag) return; if (Math.hypot(x - drag.sx, y - drag.sy) > 9) drag.on = true; if (drag.on) { const p = under(cam, x, y - cam.at(0, 0, 0)[2] * 0.25, 0); drag.x = clamp(p[0], -4.2, 4.2); drag.y = clamp(p[1], -4.2, 4.2) } },
    up() { if (!drag) return; const d = drag; if (!d.on) { drag = null; return } const s = Math.floor(d.x * flip + 4) + 8 * Math.floor(d.y * flip + 4); if (spots.includes(s)) t.go({ from: d.s, to: s }); else drag = null },
  })
}

// ------------------------------------------------------------------ Reversi
const BLACK = ['#6b7496', '#262b40', '#0a0c16'], WHITE = ['#ffffff', '#ece7d8', '#a59f8c']
function ReversiGame(ui) {
  const cam = Cam(), clock = Clock(); let hover = -1, drop = null, turning = null
  const flip = ui.me ? -1 : 1, X = s => ((s & 7) - 3.5) * flip, Y = s => ((s >> 3) - 3.5) * flip
  const t = Turn(ui, 'r', {
    undo: true, fresh() { hover = -1 },
    ask(r) { ui.hint(r ? `${ui.them} can't move, so you go again` : `You're ${ui.me ? 'white' : 'black'}. Trap their pieces between yours`) },
    async show(sq) {
      const l = t.R.flips(t.st.b, sq, t.who), far = s => Math.max(Math.abs((s & 7) - (sq & 7)), Math.abs((s >> 3) - (sq >> 3)))
      drop = { sq, k: 0 }; await clock.run(0.2, k => { drop.k = k }); ui.buzz('thud')
      turning = new Map(l.map(s => [s, 0])); const last = Math.max(...l.map(far))
      let ticks = 0; await clock.run(0.32 + last * 0.09, k => { const s = k * (0.32 + last * 0.09); l.forEach(i => turning.set(i, clamp((s - (far(i) - 1) * 0.09) / 0.32, 0, 1))); if (Math.floor(s / 0.09) > ticks && ticks < last) { ticks++; ui.buzz('tick') } })
      drop = turning = null
    },
  })
  const two = (c, x, y, z, who) => stamp(c, cam, 'rev' + who, x, y, z, 0.5, 0.6, (q, m) => { puck(q, m, 0, 0, 0, 0.4, 0.08, who ? BLACK : WHITE, 0); puck(q, m, 0, 0, 0.08, 0.4, 0.08, who ? WHITE : BLACK, 0) })
  return t.frame({
    draw(c, now, dt) {
      table(ui, cam, 9, 9, 0.62, 0.4); clock.tick(dt); slab(c, cam, 8.9, 8.9, DARKWOOD)
      flat(c, cam, around4(0, 0, 8.1, 8.1), 0.005, '#0d2c1c'); flat(c, cam, around4(0, 0, 8, 8), 0.01, shine(c, cam, -4, 4, 0.01, ['#37a568', '#1c6b41']))
      c.strokeStyle = '#0b3a20'; c.lineWidth = 1.5; for (let i = -3; i < 4; i++) for (const l of [[[i, -4], [i, 4]], [[-4, i], [4, i]]]) { const a = cam.at(l[0][0], l[0][1], 0.012), b = cam.at(l[1][0], l[1][1], 0.012); c.beginPath(); c.moveTo(a[0], a[1]); c.lineTo(b[0], b[1]); c.stroke() }
      if (t.last !== null && !t.busy) flat(c, cam, around4(X(t.last), Y(t.last), 0.96, 0.96), 0.013, '#ffd45a55')
      const order = [...Array(64).keys()].sort((a, b) => Y(b) - Y(a))
      for (const s of order) {
        const v = t.st.b[s], x = X(s), y = Y(s), k = turning && turning.get(s)
        if (drop && drop.sq === s) { flat(c, cam, ringOf(x + 0.1, y - 0.12, 0.4), 0.013, '#0005'); two(c, x, y, (1 - drop.k) * 2.2, t.who); continue }
        if (!v) { if (t.mine && !t.busy && t.R.flips(t.st.b, s, ui.me).length) flat(c, cam, ringOf(x, y, s === hover ? 0.38 : 0.13 + 0.02 * Math.sin(now / 280)), 0.013, ui.me ? '#ffffff70' : '#00000066'); continue }
        flat(c, cam, ringOf(x + 0.08, y - 0.1, 0.4), 0.013, '#0005')
        if (k === undefined || k === null || k === 0) two(c, x, y, 0.01, v - 1)
        else { // Tips over on its side and lands the other way up
          const a = k * Math.PI, up = Math.sin(a) * 0.5, sq = Math.max(0.12, Math.abs(Math.cos(a))), who = k < 0.5 ? v - 1 : 2 - v, pts = ringOf(0, 0, 0.4).map(p => cam.at(x + p[0] * sq, y + p[1], up + p[0] * Math.sin(a) + 0.08)), [sx, sy, q] = cam.at(x, y, up)
          c.fillStyle = (who ? BLACK : WHITE)[1]; c.beginPath(); poly(c, pts.map(p => [p[0] + q * 0.05, p[1] + q * 0.06])); c.fill()
          const cols = who ? WHITE : BLACK, g = c.createLinearGradient(sx - q * 0.3, sy - q * 0.3, sx + q * 0.3, sy + q * 0.3); g.addColorStop(0, cols[0]); g.addColorStop(1, cols[1]); c.fillStyle = g; c.beginPath(); poly(c, pts); c.fill()
        }
      }
    },
    down(x, y) { this.move(x, y) },
    move(x, y) { if (!t.mine || t.busy) return; const p = under(cam, x, y, 0), f = Math.floor(p[0] * flip + 4), r = Math.floor(p[1] * flip + 4), s = f < 0 || r < 0 || f > 7 || r > 7 ? -1 : r * 8 + f; if (s !== hover) { hover = s; if (s >= 0 && t.R.flips(t.st.b, s, ui.me).length) ui.buzz('tick') } },
    up() { const s = hover; hover = -1; if (t.mine && s >= 0 && !t.st.b[s]) { if (!t.R.flips(t.st.b, s, ui.me).length) ui.hint('You have to trap at least one of theirs'); else t.go(s) } },
  })
}

// ------------------------------------------------------------------ Five in a row
function GomokuGame(ui) {
  const cam = Cam(), clock = Clock(), N = More.R.i.SIDE, H = (N - 1) / 2; let hover = -1, drop = null
  const X = s => s % N - H, Y = s => Math.floor(s / N) - H
  const t = Turn(ui, 'i', { undo: true, fresh() { hover = -1 }, ask() { ui.hint("Get five in a row. Slide to line it up, let go to place") }, async show(sq) { drop = { sq, k: 0 }; await clock.run(0.2, k => { drop.k = k }); drop = null; ui.buzz('thud') } })
  const stone = (c, x, y, z, who, alpha) => { c.save(); if (alpha) c.globalAlpha = alpha; flat(c, cam, ringOf(x + 0.09 + z * 0.1, y - 0.12 - z * 0.1, 0.42, 18), 0.012, '#0006'); stamp(c, cam, 'go' + who, x, y, z, 0.5, 0.6, (q, m) => { lathe(q, m, 0, 0, [[0, 0.34], [0.06, 0.43], [0.14, 0.4], [0.2, 0.3], [0.23, 0.14]], who ? WHITE : BLACK); const [a, b, k] = m.at(-0.12, 0.12, 0.22); q.fillStyle = who ? '#fff' : '#ffffff55'; q.beginPath(); q.ellipse(a, b, k * 0.12, k * 0.06, -0.4, 0, TAU); q.fill() }); c.restore() }
  return t.frame({
    draw(c, now, dt) {
      table(ui, cam, N + 0.8, N + 0.8, 0.5, 0.4); clock.tick(dt); slab(c, cam, N + 0.6, N + 0.6, ['#f0c27e', '#cf934a', '#7d4c1c'], 0.5)
      c.strokeStyle = '#5b3510b0'; c.lineWidth = 1.1; for (let i = -H; i <= H; i++) for (const l of [[i, -H, i, H], [-H, i, H, i]]) { const a = cam.at(l[0], l[1], 0.01), b = cam.at(l[2], l[3], 0.01); c.beginPath(); c.moveTo(a[0], a[1]); c.lineTo(b[0], b[1]); c.stroke() }
      for (const [x, y] of [[0, 0], [3, 3], [-3, 3], [3, -3], [-3, -3]]) flat(c, cam, ringOf(x, y, 0.12, 10), 0.012, '#5b3510')
      const win = !t.busy && t.last !== null && t.st.b[t.last] ? t.R.five(t.st.b, t.last) : null
      if (hover >= 0) { c.strokeStyle = '#2f6bff'; c.lineWidth = 2; for (const l of [[X(hover), -H, X(hover), H], [-H, Y(hover), H, Y(hover)]]) { const a = cam.at(l[0], l[1], 0.012), b = cam.at(l[2], l[3], 0.012); c.beginPath(); c.moveTo(a[0], a[1]); c.lineTo(b[0], b[1]); c.stroke() } }
      for (let r = N - 1; r >= 0; r--) for (let f = 0; f < N; f++) {
        const s = r * N + f, v = t.st.b[s], x = f - H, y = r - H
        if (drop && drop.sq === s) stone(c, x, y, (1 - drop.k * drop.k) * 3, t.who)
        else if (v) stone(c, x, y, win && win.includes(s) ? 0.25 + 0.2 * Math.sin(now / 180 + f + r) : 0, v - 1)
        else if (s === hover) stone(c, x, y, 0, ui.me, 0.6)
      }
      if (t.last !== null && !win && !t.busy && t.st.b[t.last]) flat(c, cam, ringOf(X(t.last), Y(t.last), 0.11, 12), 0.25, '#ff5d6c')
    },
    down(x, y) { this.move(x, y) },
    move(x, y) { if (!t.mine || t.busy) return; const p = under(cam, x, y - 26, 0), f = Math.round(p[0] + H), r = Math.round(p[1] + H), s = f < 0 || r < 0 || f >= N || r >= N || t.st.b[r * N + f] ? -1 : r * N + f; if (s !== hover) { hover = s; if (s >= 0) ui.buzz('tick') } },
    up() { const s = hover; hover = -1; if (s >= 0) t.go(s) },
  })
}

// ------------------------------------------------------------------ Mancala. Your cups run up the right side, theirs down the left
const GEMS = [['#ffd0d5', '#ff5d6c', '#8f1428'], ['#ffeebb', '#ffc93c', '#946200'], ['#c9f7d9', '#3ddc7a', '#0c6b35'], ['#cfe0ff', '#4f8dff', '#133b94'], ['#ead3ff', '#c77dff', '#5b1f92'], ['#c8fbff', '#36cfe0', '#0a6571']]
function MancalaGame(ui) {
  const cam = Cam(), clock = Clock(); let n = null, fly = [], hot = -1
  const place = i => { const mine = (i < 7 ? 0 : 1) === ui.me, k = i % 7; return k === 6 ? [0, mine ? 4.05 : -4.05] : mine ? [0.86, k * 1.1 - 2.75] : [-0.86, 2.75 - k * 1.1] }
  const spot = (i, j) => { const r = More.rng(i * 97 + j * 13 + 5), a = r() * TAU, d = Math.sqrt(r()), s = i % 7 === 6; return [Math.cos(a) * d * (s ? 1.1 : 0.27), Math.sin(a) * d * (s ? 0.3 : 0.27), Math.floor(j / (s ? 14 : 6)) * 0.16] }
  const t = Turn(ui, 'm', {
    undo: true, fresh() { n = null; fly = [] }, ask(r) { ui.hint(r ? 'Ended in your store, so go again' : 'Tap one of the cups on the right') },
    async show(pit, r) {
      const st = t.st, path = t.R.path(st, pit, t.who), from = place(pit); n = [...st.p]; n[pit] = 0
      for (const i of path) { await hop(from, i, 0.13); n[i]++; ui.buzz('tick') }
      if (r.took) { const end = path[path.length - 1], store = t.who * 7 + 6, got = n[12 - end] + 1; t.say(`Took ${got}!`, '#ffd86b'); n[end] = n[12 - end] = 0; await Promise.all([hop(place(end), store, 0.35), hop(place(12 - end), store, 0.35)]); n[store] += got; ui.buzz('good') }
      if (r.over !== undefined && n.some((v, i) => v !== r.st.p[i])) { await wait(250); const s = n; n = [...r.st.p]; await Promise.all(s.map((v, i) => i % 7 < 6 && v ? hop(place(i), i < 7 ? 6 : 13, 0.4) : null)) }
      n = null
    },
  })
  const hop = (from, i, sec) => { const f = { from, to: place(i), k: 0, c: Math.floor(Math.random() * 6) }; fly.push(f); return clock.run(sec, k => { f.k = k }).then(() => { fly.splice(fly.indexOf(f), 1) }) }
  const gem = (c, x, y, z, k) => { const [sx, sy, q] = cam.at(x, y, z + 0.12); c.fillStyle = '#0005'; c.beginPath(); c.ellipse(sx + q * 0.05, sy + q * 0.07, q * 0.16, q * 0.12, 0, 0, TAU); c.fill(); stamp(c, cam, 'gem' + k, x, y, z + 0.12, 0.2, 0.2, (g, m) => { const [a, b, u] = m.at(0, 0, 0); ball3(g, a, b, u * 0.165, GEMS[k]); g.fillStyle = '#ffffffb0'; g.beginPath(); g.ellipse(a - u * 0.05, b - u * 0.08, u * 0.045, u * 0.025, -0.6, 0, TAU); g.fill() }) }
  return t.frame({
    draw(c, now, dt) {
      table(ui, cam, 5.2, 9.9, 0.42, 0.3); clock.tick(dt); slab(c, cam, 4.2, 9.7, OAK, 0.9)
      const p = n || t.st.p
      for (const i of [6, 13, 12, 11, 10, 9, 8, 7, 0, 1, 2, 3, 4, 5].sort((a, b) => place(b)[1] - place(a)[1])) {
        const [x, y] = place(i), store = i % 7 === 6, own = (i < 7 ? 0 : 1) === ui.me, can = t.mine && !t.busy && own && !store && p[i] > 0, pts = store ? outline(3.3, 1.02, 0.5).map(q => [q[0] + x, q[1] + y]) : ringOf(x, y, 0.5)
        if (can) flat(c, cam, ringOf(x, y, 0.56 + 0.025 * Math.sin(now / 240)), 0.006, i === hot ? '#ffe08a' : '#ffd86b99')
        flat(c, cam, pts.map(q => [q[0], q[1] - 0.035]), 0.008, '#ffd9a866')
        flat(c, cam, pts, 0.01, shine(c, cam, y - 0.5, y + 0.5, 0, ['#7c4a28', '#241005']))
        for (let j = 0; j < Math.min(p[i], 40); j++) { const [dx, dy, z] = spot(i, j); gem(c, x + dx, y + dy, z - 0.05, (i * 5 + j * 7) % 6) }
        const [sx, sy, k] = store ? cam.at(x, y + (own ? 0.72 : -0.72), 0.02) : cam.at(x + (own ? 0.86 : -0.86), y, 0.02)
        c.font = `800 ${k * (store ? 0.4 : 0.34)}px system-ui,sans-serif`; c.textAlign = 'center'; c.textBaseline = 'middle'
        if (!store) { c.fillStyle = '#2b1206'; c.fillText(p[i], sx, sy + 1); c.fillStyle = '#ffeed6'; c.fillText(p[i], sx, sy) }
      }
      fly.forEach(f => { const k = smooth(f.k); gem(c, lerp(f.from[0], f.to[0], k), lerp(f.from[1], f.to[1], k), Math.sin(f.k * Math.PI) * 1.1, f.c) })
    },
    names: () => { const p = n || t.st.p; return [p[6], p[13]] },
    down(x, y) { this.move(x, y) },
    move(x, y) { if (!t.mine || t.busy) { hot = -1; return } hot = -1; for (let i = ui.me * 7; i < ui.me * 7 + 6; i++) { const q = place(i), [a, b, k] = cam.at(q[0], q[1], 0); if (Math.hypot(x - a, y - b) < k * 0.62 && t.st.p[i]) hot = i } },
    up() { const i = hot; hot = -1; if (i >= 0) t.go(i) },
  })
}

// ------------------------------------------------------------------ Dots and boxes
function DotsGame(ui) {
  const cam = Cam(), clock = Clock(), N = More.R.o.N, H = N / 2; let hover = -1, grow = null, pop = new Map()
  const ends = k => k < 30 ? [k % 5 - H, Math.floor(k / 5) - H, k % 5 + 1 - H, Math.floor(k / 5) - H] : [(k - 30) % 6 - H, Math.floor((k - 30) / 6) - H, (k - 30) % 6 - H, Math.floor((k - 30) / 6) + 1 - H]
  const t = Turn(ui, 'o', {
    undo: true, fresh() { hover = -1; pop = new Map() }, ask(r) { ui.hint(r ? 'You closed a box, so go again' : 'Draw a line. Close a box to go again') },
    async show(k, r) { grow = { k, t: 0 }; await clock.run(0.16, v => { grow.t = v }); ui.buzz('light'); const got = r.st.o.map((v, i) => v && !t.st.o[i] ? i : -1).filter(i => i >= 0); t.st = { l: r.st.l, o: r.st.o }; grow = null; if (got.length) { ui.buzz('good'); got.forEach(i => pop.set(i, 0)); await clock.run(0.3, v => got.forEach(i => pop.set(i, v))); got.forEach(i => pop.delete(i)) } },
  })
  function bar(c, k, col, len, h) { let [x0, y0, x1, y1] = ends(k); x1 = lerp(x0, x1, len); y1 = lerp(y0, y1, len); const w = 0.07, pts = [[x0 - w, y0 - w], [x1 + w, y0 - w], [x1 + w, y1 + w], [x0 - w, y1 + w]]; block(c, cam, pts, 0, 0, 0.02, h, col[1], col[0]) }
  const TOP = [['#ffb0b7', '#c22a3f'], ['#ffe39a', '#b98200']], FREE = ['#e9eeff', '#8590c9']
  return t.frame({
    draw(c, now, dt) {
      table(ui, cam, 6.2, 6.2, 0.6, 0.5); clock.tick(dt); slab(c, cam, 6, 6, NAVY, 0.4)
      flat(c, cam, around4(0, 0, 5, 5), 0.01, '#0a0e2c80')
      for (let y = 4; y >= 0; y--) for (let x = 0; x < 5; x++) {
        const i = y * 5 + x, who = t.st.o[i]; if (!who) continue
        const k = pop.has(i) ? pop.get(i) : 1, s = 0.42 * ease(k), z = 0.14 + Math.sin(k * Math.PI) * 0.5, px = x + 0.5 - H, py = y + 0.5 - H
        const g = shine(c, cam, py - 0.4, py + 0.4, z, [COLORS[who - 1], TOP[who - 1][0]]); block(c, cam, outline(s * 2, s * 2, 0.1 * ease(k) + 0.001), px, py, 0.02, z, TOP[who - 1][1], g)
      }
      const last = !t.busy && t.last, open = k => t.st.l[k]
      for (const k of [...Array(60).keys()].sort((a, b) => ends(b)[1] + ends(b)[3] - ends(a)[1] - ends(a)[3])) {
        if (open(k)) bar(c, k, k === last ? ['#7dffa6', '#169a49'] : FREE, 1, 0.2)
        else if (grow && grow.k === k) bar(c, k, TOP[t.who], grow.t, 0.24)
        else if (k === hover) bar(c, k, TOP[ui.me], 1, 0.16)
      }
      for (let y = N; y >= 0; y--) for (let x = 0; x <= N; x++) stamp(c, cam, 'dot', x - H, y - H, 0, 0.2, 0.4, (q, m) => puck(q, m, 0, 0, 0, 0.12, 0.24, ['#fff', '#d5dcf5', '#7681b8'], 0))
    },
    down(x, y) { this.move(x, y) },
    move(x, y) {
      if (!t.mine || t.busy) return
      let best = -1, far = 1e9; for (let k = 0; k < 60; k++) { if (t.st.l[k]) continue; const e = ends(k), [a, b] = cam.at((e[0] + e[2]) / 2, (e[1] + e[3]) / 2, 0.1), d = Math.hypot(a - x, b - y); if (d < far) { far = d; best = k } }
      if (far > cam.at(0, 0, 0)[2] * 0.75) best = -1
      if (best !== hover) { hover = best; if (best >= 0) ui.buzz('tick') }
    },
    up() { const k = hover; hover = -1; if (k >= 0) t.go(k) },
  })
}

// ------------------------------------------------------------------ Filler
const PAINT = [['#ff9aa3', '#ff4d60', '#a81a2e'], ['#ffe69a', '#ffc021', '#a87300'], ['#a4f3c0', '#2fcf6c', '#0c7a38'], ['#a9c8ff', '#3f80ff', '#1546a8'], ['#e3bfff', '#b35cff', '#6a1fae'], ['#8d95b5', '#454c6e', '#1d2138']]
function FillerGame(ui) {
  const cam = Cam(), clock = Clock(), F = More.R.l, flip = ui.me ? -1 : 1; let wave = null, keys = [], press = -1; const height = Array(56).fill(0.12)
  const X = i => (i % F.W - 3) * flip, Y = i => (Math.floor(i / F.W) - 3.5) * flip
  const t = Turn(ui, 'l', {
    undo: true, ask() { ui.hint('Pick a color to grow from your corner') },
    async show(col) {
      const land = F.land(t.st.b, t.who), far = new Map([[F.home(t.who), 0]]), q = [F.home(t.who)]; while (q.length) { const i = q.shift(); for (const j of F.beside(i)) if (land.has(j) && !far.has(j)) { far.set(j, far.get(i) + 1); q.push(j) } }
      const n = Math.max(...far.values()), was = land.size; wave = { far, col, r: -1 }; await clock.run(0.16 + n * 0.035, k => { const r = Math.floor(k * (n + 1)); if (r > wave.r && r % 2) ui.buzz('tick'); wave.r = r }); wave = null
      const b = [...t.st.b]; land.forEach(i => { b[i] = col }); const got = F.land(b, t.who).size - was; if (got > 3) t.say('+' + got, PAINT[col][0]); ui.buzz('good')
    },
  })
  return t.frame({
    draw(c, now, dt) {
      const a = ui.area; table({ area: { x: a.x, y: a.y, w: a.w, h: a.h - 62 }, look: ui.look, crown: ui.crown }, cam, 7.4, 8.4, 0.5, 0.7); clock.tick(dt); slab(c, cam, 7.4, 8.4, NAVY, 0.3)
      const mine = [F.land(t.st.b, 0), F.land(t.st.b, 1)], k = 1 - Math.pow(0.002, dt)
      for (const i of [...Array(56).keys()].sort((p, q) => Y(q) - Y(p) || X(p) - X(q))) {
        const own = mine[0].has(i) ? 0 : mine[1].has(i) ? 1 : -1, on = wave && wave.far.has(i), hit = on && wave.far.get(i) <= wave.r, col = PAINT[hit ? wave.col : t.st.b[i]]
        height[i] += ((own < 0 ? 0.12 : 0.55 + (on && wave.far.get(i) === wave.r ? 0.45 : 0)) - height[i]) * k
        const x = X(i), y = Y(i), z = height[i], f = block(c, cam, around4(0, 0, 1, 1), x, y, 0, z, col[2], shine(c, cam, y - 0.5, y + 0.5, z, [col[1], col[0]]))
        c.strokeStyle = '#ffffff30'; c.lineWidth = 1; c.beginPath(); poly(c, f); c.stroke()
        if (i === F.home(0) || i === F.home(1)) { const w = i === F.home(ui.me); flat(c, cam, ringOf(x, y, 0.2 + (w && t.mine ? 0.04 * Math.sin(now / 220) : 0)), z + 0.01, w ? '#fff' : '#0008') }
      }
      // The six colors to pick from; the two in play are taken
      const s = Math.min(46, (a.w - 60) / 6), gap = (a.w - 32 - s * 6) / 5, y = a.y + a.h - 50; keys = []
      for (let i = 0; i < 6; i++) {
        const x = 16 + i * (s + gap), off = i === t.st.b[F.home(0)] || i === t.st.b[F.home(1)], d = press === i ? 4 : 0; keys.push([x, y, s, off])
        c.save(); c.globalAlpha = off ? 0.22 : t.mine ? 1 : 0.55; rr(c, x, y + 5, s, s, 13); c.fillStyle = PAINT[i][2]; c.fill(); const g = c.createLinearGradient(0, y, 0, y + s); g.addColorStop(0, PAINT[i][0]); g.addColorStop(1, PAINT[i][1]); rr(c, x, y + d, s, s, 13); c.fillStyle = g; c.fill(); c.restore()
      }
    },
    down(x, y) { press = t.mine ? keys.findIndex(k => x > k[0] - 6 && x < k[0] + k[2] + 6 && y > k[1] - 10 && y < k[1] + k[2] + 14 && !k[3]) : -1; if (press >= 0) ui.buzz('tick') },
    move(x, y) { if (press >= 0) { const k = keys[press]; if (x < k[0] - 14 || x > k[0] + k[2] + 14 || y < k[1] - 24) press = -1 } },
    up() { const i = press; press = -1; if (i >= 0) t.go(i) },
  })
}

// ------------------------------------------------------------------ Sea battle
function SeaGame(ui) {
  const cam = Cam(), clock = Clock(), S = More.R.s
  // Which sea you're looking at: whose ships are in it
  let sea = 1 - ui.me, fleet = null, held = null, hover = -1, shell = null, bits = [], placing = false, slide = 0
  const X = s => s % 10 - 4.5, Y = s => Math.floor(s / 10) - 4.5
  const t = Turn(ui, 's', {
    names: () => { const n = S.score(t.st); return t.st.f[0] && t.st.f[1] ? n.map(v => v + '/6') : ['', ''] },
    watch() { sea = ui.me },
    fresh() { sea = t.st.f[ui.me] || t.who !== ui.me ? 1 - ui.me : ui.me; hover = -1 },
    ask(r) {
      placing = !t.st.f[ui.me]
      if (placing) { sea = ui.me; fleet = S.random(Math.random); ui.hint('Drag ships to move them, tap one to turn it'); ui.buttons([{ text: 'Shuffle', run: () => { fleet = S.random(Math.random); ui.buzz('light') } }, { text: 'Ready', main: true, run: () => { placing = false; const f = fleet; fleet = null; t.go({ f }) } }]); return }
      sea = 1 - ui.me; ui.hint(r && r.hit ? (r.sunk ? 'You sank it! Shoot again' : 'Hit! Shoot again') : 'Tap where you want to shoot')
    },
    async show(m, r) {
      if (m.f) return
      const s = m.at; sea = 1 - t.who; if (t.who !== ui.me) await wait(150)
      shell = { s, k: 0 }; await clock.run(0.55, k => { shell.k = k }); shell = null
      const x = X(s), y = Y(s); ui.buzz(r.hit ? 'win' : 'light')
      for (let i = 0; i < (r.hit ? 26 : 16); i++) { const a = Math.random() * TAU, v = Math.random() * (r.hit ? 3 : 1.4); bits.push({ x, y, z: 0.2, vx: Math.cos(a) * v, vy: Math.sin(a) * v, vz: 2 + Math.random() * 4, t: 0, c: r.hit ? ['#fff3b0', '#ffb02e', '#ff5d2e', '#5b5f70'][i % 4] : ['#fff', '#bfe6ff'][i % 2] }) }
      if (r.sunk) t.say(t.who === ui.me ? 'You sank a ship!' : 'They sank your ship', t.who === ui.me ? '#7dffa6' : '#ff8b96')
      const h = t.st.h.map(l => [...l]); h[t.who][s] = 1; t.st = { f: t.st.f, h }
      await wait(r.sunk ? 800 : 420)
    },
    done: r => r.over === undefined && t.moves.length ? (t.moves[t.moves.length - 1].f ? 'Your ships are hidden' : 'Missed') : '',
  })
  function ship(c, m, i, v, z, burnt) {
    const n = S.FLEET[i], p = v >> 1, up = v & 1, x = p % 10 - 4.5 + (up ? 0 : (n - 1) / 2), y = Math.floor(p / 10) - 4.5 + (up ? (n - 1) / 2 : 0), L = n / 2 - 0.1, W = 0.31
    const at = l => l.map(([a, b]) => up ? [x + b, y + a] : [x + a, y + b]), cols = burnt ? ['#5a4a48', '#352a2b', '#171213'] : ['#dfe5f0', '#9aa5bd', '#4d5770']
    const hullPts = at([[-L, -W * 0.8], [-L + 0.15, -W], [L - 0.4, -W], [L, 0], [L - 0.4, W], [-L + 0.15, W], [-L, W * 0.8]]), box = (a0, a1, w, z0, z1, k) => block(c, m, at([[a0, -w], [a1, -w], [a1, w], [a0, w]]), 0, 0, z + z0, z + z1, cols[2], cols[k])
    flat(c, m, hullPts.map(q => [q[0] + 0.1, q[1] - 0.12]), 0.01, '#00143a66')
    block(c, m, hullPts, 0, 0, z, z + 0.22, cols[2], cols[1]); c.strokeStyle = '#ffffff50'; c.lineWidth = 1; c.beginPath(); poly(c, hullPts.map(q => m.at(q[0], q[1], z + 0.22))); c.stroke()
    box(-L * 0.35, L * 0.3, 0.17, 0.22, 0.42, 0); if (n > 2) box(-L * 0.2, L * 0.1, 0.1, 0.42, 0.62, 0)
    for (const a of n > 2 ? [-L * 0.68, L * 0.55] : [L * 0.5]) { const [q] = at([[a, 0]]), [b] = at([[a + 0.26, 0]]); puck(c, m, q[0], q[1], z + 0.22, 0.11, 0.1, cols, 0); const s = m.at(q[0], q[1], z + 0.3), e = m.at(b[0], b[1], z + 0.34); c.strokeStyle = cols[2]; c.lineWidth = s[2] * 0.06; c.lineCap = 'round'; c.beginPath(); c.moveTo(s[0], s[1]); c.lineTo(e[0], e[1]); c.stroke() }
  }
  /** One sea: whose = whose ships, and the other player's shots at them. */
  function draw(c, m, whose, now, big) {
    const f = placing || fleet ? fleet : t.st.f[whose], shots = t.st.h[1 - whose], open = whose === ui.me || (Core.status(ui.s).over && !t.mine)
    flat(c, m, around4(0, 0, 10, 10), 0, shine(c, m, -5, 5, 0, ['#1f7fd1', '#0b3f86']))
    if (big) { c.strokeStyle = '#8fd0ff26'; c.lineWidth = 2; for (let i = 0; i < 14; i++) { const y = i * 0.72 - 4.7, d = Math.sin(now / 900 + i * 1.7) * 0.35; c.beginPath(); for (let k = 0; k <= 8; k++) { const q = m.at(clamp(-5 + k * 1.25 + d, -5, 5), y + Math.sin(now / 700 + k * 1.3 + i) * 0.07, 0.01); k ? c.lineTo(q[0], q[1]) : c.moveTo(q[0], q[1]) } c.stroke() } }
    c.strokeStyle = big ? '#cbe7ff3d' : '#cbe7ff22'; c.lineWidth = 1; c.beginPath(); for (let i = -5; i <= 5; i++) for (const l of [[i, -5, i, 5], [-5, i, 5, i]]) { const a = m.at(l[0], l[1], 0.012), b = m.at(l[2], l[3], 0.012); c.moveTo(a[0], a[1]); c.lineTo(b[0], b[1]) } c.stroke()
    if (big && hover >= 0) { flat(c, m, around4(X(hover), Y(hover), 1, 1), 0.013, '#ffffff66'); flat(c, m, around4(X(hover), 0, 1, 10), 0.013, '#ffffff14'); flat(c, m, around4(0, Y(hover), 10, 1), 0.013, '#ffffff14') }
    if (f) f.map((v, i) => [i, v]).sort((a, b) => (b[1] >> 1) - (a[1] >> 1)).forEach(([i, v]) => {
      const sunk = S.spots(i, v).every(s => shots[s]); if (!open && !sunk) return
      if (held && held.i === i) return
      ship(c, m, i, v, big ? Math.sin(now / 800 + i) * 0.03 + 0.03 : 0, sunk)
    })
    if (held && fleet) { ship(c, m, held.i, held.v, 0.5, false); if (!held.ok) S.spots(held.i, held.v).forEach(s => flat(c, m, around4(X(s), Y(s), 0.9, 0.9), 0.02, '#ff3b5299')) }
    for (let s = 99; s >= 0; s--) if (shots[s]) {
      const hit = f && S.FLEET.some((_, i) => S.spots(i, f[i]).includes(s)), x = X(s), y = Y(s)
      if (!hit) { flat(c, m, ringOf(x, y, 0.2, 12), 0.02, '#ffffffc0'); if (big) flat(c, m, ringOf(x, y, 0.11, 10), 0.022, '#2a7fcb'); continue }
      if (!big) { flat(c, m, ringOf(x, y, 0.34, 10), 0.3, '#ff5d2e'); continue }
      flat(c, m, ringOf(x, y, 0.4, 16), 0.02, '#1a0a08b0')
      for (let i = 0; i < 3; i++) { const u = (now / 700 + i / 3 + s * 0.13) % 1, q = m.at(x + Math.sin(now / 300 + s + i) * 0.08, y, 0.3 + u * 0.9), r = q[2] * 0.3 * (1 - u * 0.7); c.globalAlpha = 1 - u; c.fillStyle = u < 0.35 ? '#ffe08a' : u < 0.65 ? '#ff8a2e' : '#7a3b2e'; c.beginPath(); c.arc(q[0], q[1], r, 0, TAU); c.fill() } c.globalAlpha = 1
    }
  }
  return t.frame({
    draw(c, now, dt) {
      clock.tick(dt); const a = ui.area, small = t.st.f[ui.me] && !placing, mini = small ? Math.min(118, a.h * 0.27) : 0
      table({ area: { x: a.x, y: a.y, w: a.w, h: a.h - mini }, look: ui.look, crown: ui.crown }, cam, 10.7, 10.7, 0.55, 0.7); slab(c, cam, 10.6, 10.6, ['#5b6890', '#39446b', '#1a2140'], 0.35)
      draw(c, cam, sea, now, true)
      if (shell) { const k = shell.k, x = X(shell.s), y = Y(shell.s), q = cam.at(x - (1 - k) * 2, y - (1 - k) * 1, (1 - k) * 11 + 0.2), r = cam.at(x, y, 0)[2]; flat(c, cam, ringOf(x, y, 0.5 - k * 0.3), 0.02, `rgba(0,0,0,${k * 0.5})`); c.strokeStyle = '#ffffff66'; c.lineWidth = r * 0.14; c.lineCap = 'round'; const b = cam.at(x - (1 - k) * 2 - 0.4, y - (1 - k) - 0.2, (1 - k) * 11 + 2.2); c.beginPath(); c.moveTo(b[0], b[1]); c.lineTo(q[0], q[1]); c.stroke(); ball3(c, q[0], q[1], r * 0.24, ['#fff', '#5b6278', '#14161f']) }
      bits = bits.filter(b => (b.t += dt) < 1 && b.z > -0.1); bits.forEach(b => { b.vz -= 9 * dt; b.x += b.vx * dt; b.y += b.vy * dt; b.z += b.vz * dt; const q = cam.at(b.x, b.y, b.z); c.globalAlpha = 1 - b.t; c.fillStyle = b.c; c.beginPath(); c.arc(q[0], q[1], q[2] * 0.1, 0, TAU); c.fill() }); c.globalAlpha = 1
      if (small) {
        const m = Cam(), other = 1 - sea, z = (mini - 26) / 8.8; m.set({ x: a.x + a.w / 2, y: a.y + a.h - mini / 2 + 6, zoom: z, dist: 60, yaw: 0, pitch: -0.45 })
        flat(c, m, around4(0, 0, 10.6, 10.6), -0.1, '#39446b'); draw(c, m, other, now, false)
        c.font = '600 13px system-ui,sans-serif'; c.fillStyle = '#fffb'; c.textAlign = 'right'; c.textBaseline = 'middle'; c.fillText(other === ui.me ? 'Your ships' : 'Your shots', a.x + a.w / 2 - z * 6, a.y + a.h - mini / 2 + 6)
      }
    },
    spot(x, y) { const p = under(cam, x, y, 0), f = Math.floor(p[0] + 5), r = Math.floor(p[1] + 5); return f < 0 || r < 0 || f > 9 || r > 9 ? -1 : r * 10 + f },
    down(x, y) {
      const s = this.spot(x, y)
      if (placing) { const i = S.FLEET.findIndex((_, k) => S.spots(k, fleet[k]).includes(s)); if (i >= 0) { held = { i, v: fleet[i], ok: true, off: S.spots(i, fleet[i]).indexOf(s), moved: false, s }; ui.buzz('tick') } return }
      if (t.mine && !t.busy) this.move(x, y)
    },
    move(x, y) {
      const s = this.spot(x, y)
      if (held) {
        if (s < 0 || (s === held.s && !held.moved)) return
        held.moved = true; const n = S.FLEET[held.i], up = held.v & 1, f = clamp(s % 10 - (up ? 0 : held.off), 0, up ? 9 : 10 - n), r = clamp(Math.floor(s / 10) - (up ? held.off : 0), 0, up ? 10 - n : 9), v = (r * 10 + f) * 2 + up
        if (v !== held.v) { held.v = v; ui.buzz('tick') } held.ok = S.fits(fleet.map((q, i) => i === held.i ? v : q)); return
      }
      if (t.mine && !t.busy && !placing) { const h = s >= 0 && !t.st.h[ui.me][s] ? s : -1; if (h !== hover) { hover = h; if (h >= 0) ui.buzz('tick') } }
    },
    up() {
      if (held) {
        const h = held; held = null
        if (h.moved) { if (h.ok) { fleet[h.i] = h.v; ui.buzz('light') } return }
        // Turned around where it is, or as close as it fits
        const n = S.FLEET[h.i], p = h.v >> 1, up = 1 - (h.v & 1); let best = -1, far = 1e9
        for (let q = 0; q < 100; q++) { const v = q * 2 + up, d = Math.hypot(q % 10 - p % 10, Math.floor(q / 10) - Math.floor(p / 10)); if (d < far && S.fits(fleet.map((o, i) => i === h.i ? v : o))) { far = d; best = v } }
        if (best >= 0 && far <= n) { fleet[h.i] = best; ui.buzz('light') }
        return
      }
      const s = hover; hover = -1; if (s >= 0) t.go({ at: s })
    },
  })
}
Object.assign(GAMES, { c: ui => SquaresGame(ui, 'c'), x: ui => SquaresGame(ui, 'x'), r: ReversiGame, i: GomokuGame, m: MancalaGame, o: DotsGame, l: FillerGame, s: SeaGame })
