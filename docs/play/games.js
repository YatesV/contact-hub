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

// ------------------------------------------------------------------ Depth
/** A camera looking at a point. x right, y up, z toward you. yaw turns the thing, pitch tips it: more pitch = seen from higher up. */
function Cam() {
  let X = 0, Y = 0, zoom = 1, dist = 10, cy = 1, sy = 0, cp = 1, sp = 0
  const at = (x, y, z) => { const x1 = x * cy + z * sy, z1 = z * cy - x * sy, k = zoom * dist / (dist - z1 * cp - y * sp); return [X + x1 * k, Y - (y * cp - z1 * sp) * k, k] }
  return {
    at,
    set(o) { X = o.x; Y = o.y; zoom = o.zoom; dist = o.dist; cy = Math.cos(o.yaw); sy = Math.sin(o.yaw); cp = Math.cos(o.pitch); sp = Math.sin(o.pitch) },
    /** Draw in the flat surface through (x, y, z) that faces along z; y points up. */
    plane(c, x, y, z) { const h = 0.01, o = at(x, y, z), a = at(x + h, y, z), b = at(x, y + h, z); c.transform((a[0] - o[0]) / h, (a[1] - o[1]) / h, (b[0] - o[0]) / h, (b[1] - o[1]) / h, o[0], o[1]) },
    /** The same for a surface lying flat, like a floor: x stays x, and up is away from you. */
    floor(c, x, y, z) { const h = 0.01, o = at(x, y, z), a = at(x + h, y, z), b = at(x, y, z - h); c.transform((a[0] - o[0]) / h, (a[1] - o[1]) / h, (b[0] - o[0]) / h, (b[1] - o[1]) / h, o[0], o[1]) },
  }
}
/** The corners of a rounded rectangle around 0,0. */
function outline(w, h, r) { const p = []; [[1, 1, 0], [-1, 1, 1], [-1, -1, 2], [1, -1, 3]].forEach(([sx, sy, q]) => { for (let i = 0; i <= 5; i++) { const a = (q + i / 5) * Math.PI / 2; p.push([sx * (w / 2 - r) + Math.cos(a) * r, sy * (h / 2 - r) + Math.sin(a) * r]) } }); return p }
function poly(c, pts) { pts.forEach((p, i) => i ? c.lineTo(p[0], p[1]) : c.moveTo(p[0], p[1])); c.closePath() }
/** The outline around a set of points: what a solid shape covers on screen. */
function hull(pts) {
  const p = [...pts].sort((a, b) => a[0] - b[0] || a[1] - b[1]), half = l => { const o = []; for (const q of l) { while (o.length > 1 && (o[o.length - 1][0] - o[o.length - 2][0]) * (q[1] - o[o.length - 2][1]) - (o[o.length - 1][1] - o[o.length - 2][1]) * (q[0] - o[o.length - 2][0]) <= 0) o.pop(); o.push(q) } o.pop(); return o }
  return half(p).concat(half(p.reverse()))
}
/** A block standing out from z0 to z1. [side] and [face] = colors; face can be left out. */
function block(c, cam, pts, x, y, z0, z1, side, face) {
  const back = pts.map(p => cam.at(x + p[0], y + p[1], z0)), front = pts.map(p => cam.at(x + p[0], y + p[1], z1))
  c.fillStyle = side; c.beginPath(); poly(c, hull(back.concat(front))); c.fill()
  if (face) { c.fillStyle = face; c.beginPath(); poly(c, front); c.fill() }
  return front
}
/** A soft round shadow or light on the floor. */
function pool(c, cam, x, y, z, rx, rz, color) { c.save(); cam.floor(c, x, y, z); c.scale(rx, rz); const g = c.createRadialGradient(0, 0, 0, 0, 0, 1); g.addColorStop(0, color); g.addColorStop(1, color.slice(0, 7) + '00'); c.fillStyle = g; c.fillRect(-1, -1, 2, 2); c.restore() }

// ------------------------------------------------------------------ Four in a row
function FourGame(ui) {
  const cam = Cam(), W = 7.5, H = 6.5, T = 0.36, HOLE = 0.41, edge = outline(W, H, 0.42), foot = outline(0.42, 0.5, 0.12)
  let drop = null, hover = -1, pending = null, mine = false, pop = 0
  const moves = () => (pending || ui.s).moves
  const size = now => {
    const a = ui.area
    cam.set({ x: a.x + a.w / 2, y: a.y + a.h * 0.55, zoom: Math.min(a.w * 0.93 / 8, a.h / 8.7), dist: 17, yaw: -0.3 + ui.look.x * 0.3, pitch: 0.2 + ui.look.y * 0.16 })
  }
  const X = col => col - 3, Y = row => row - 2.5
  function disc(c, x, y, z, who, glow, alpha) {
    const r = 0.44, h = 0.17, dark = who ? '#b87400' : '#a3142c', face = who ? ['#fff3b8', '#ffc93c', '#e09a08'] : ['#ffc0c6', '#ff5d6c', '#d32942']
    c.save(); c.globalAlpha = alpha === undefined ? 1 : alpha
    if (glow) { c.shadowColor = COLORS[who]; c.shadowBlur = glow * 40 }
    for (let i = 0; i <= 4; i++) { c.save(); cam.plane(c, x, y, z + lerp(-h, h, i / 4)); c.fillStyle = dark; c.beginPath(); c.arc(0, 0, r, 0, TAU); c.fill(); c.restore(); c.shadowBlur = 0 }
    cam.plane(c, x, y, z + h)
    let g = c.createLinearGradient(-r * 0.6, r, r * 0.5, -r); g.addColorStop(0, face[0]); g.addColorStop(0.45, face[1]); g.addColorStop(1, face[2])
    c.fillStyle = g; c.beginPath(); c.arc(0, 0, r, 0, TAU); c.fill()
    // A dished middle: lit from the top left, so its shade is there and its light is opposite
    g = c.createLinearGradient(-r * 0.5, r * 0.6, r * 0.5, -r * 0.6); g.addColorStop(0, face[2]); g.addColorStop(0.55, face[1]); g.addColorStop(1, face[0])
    c.fillStyle = g; c.beginPath(); c.arc(0, 0, r * 0.7, 0, TAU); c.fill()
    c.lineWidth = 0.022; c.strokeStyle = dark + '88'; c.beginPath(); c.arc(0, 0, r * 0.7, Math.PI * 0.25, Math.PI * 1.25); c.stroke()
    c.strokeStyle = '#ffffffaa'; c.beginPath(); c.arc(0, 0, r * 0.7, Math.PI * 1.3, Math.PI * 0.2); c.stroke()
    c.strokeStyle = '#ffffff99'; c.beginPath(); c.arc(0, 0, r * 0.96, Math.PI * 0.35, Math.PI * 0.9); c.stroke()
    c.restore()
  }
  /** Lets the last disc of [list] fall into place. */
  const fall = list => new Promise(done => {
    const col = +list[list.length - 1], row = [...list].filter(m => +m === col).length - 1
    drop = { col, row, y: 6.7, v: 0, hits: 0, done }
  })
  function holes(z, r, draw) { return c => { for (let x = 0; x < 7; x++) for (let y = 0; y < 6; y++) { c.save(); cam.plane(c, X(x), Y(y), z); draw(c, r); c.restore() } } }
  const walls = holes(T, HOLE + 0.02, (c, r) => { const g = c.createLinearGradient(0, r, 0, -r); g.addColorStop(0, '#101750'); g.addColorStop(1, '#5a74f5'); c.fillStyle = g; c.beginPath(); c.arc(0, 0, r, 0, TAU); c.fill() })
  const back = holes(-T, HOLE, (c, r) => { c.fillStyle = '#070a20'; c.beginPath(); c.arc(0, 0, r, 0, TAU); c.fill() })
  const cut = holes(T, HOLE, (c, r) => { c.moveTo(r, 0); c.arc(0, 0, r, 0, TAU) })
  const rims = holes(T, HOLE + 0.012, (c, r) => { c.lineWidth = 0.035; c.strokeStyle = '#1a2590'; c.beginPath(); c.arc(0, 0, r, Math.PI * 0.1, Math.PI * 0.9); c.stroke(); c.strokeStyle = '#b9c6ffcc'; c.beginPath(); c.arc(0, 0, r, Math.PI * 1.12, Math.PI * 1.88); c.stroke() })
  return {
    names: () => ['', ''],
    draw(c, now, dt) {
      size(now)
      const list = moves(), b = Core.board(list), st = Core.status(pending || ui.s), won = st.over && st.line && !drop
      pop = won ? Math.min(1, pop + dt * 1.6) : 0
      const ground = -H / 2 - 0.42
      pool(c, cam, 0, ground, 0.6, 7.5, 4.2, '#5b7cff44'); pool(c, cam, 0.5, ground, 0.3, 4.9, 1.5, '#000000cc')
      if (drop) {
        drop.v -= 46 * dt; drop.y += drop.v * dt
        if (drop.y <= drop.row) {
          drop.y = drop.row; ui.buzz(drop.hits ? 'light' : 'thud')
          if (++drop.hits > 3 || drop.v > -3) { const d = drop; drop = null; d.done() } else drop.v *= -0.32
        }
      }
      // From the back to the front: feet, body, the see-through holes, discs, then the front with its holes cut out
      for (const x of [-W / 2 + 0.1, W / 2 - 0.1]) block(c, cam, foot, x, ground + 0.24, -1.15, 1.15, '#1a2372', '#4257d8')
      const [, top] = cam.at(0, H / 2, 0), [, low] = cam.at(0, -H / 2, 0), [lx] = cam.at(-W / 2, 0, 0), [rx] = cam.at(W / 2, 0, 0)
      let g = c.createLinearGradient(lx, 0, rx, 0); g.addColorStop(0, '#1b2478'); g.addColorStop(0.5, '#3346bd'); g.addColorStop(1, '#141b5c')
      block(c, cam, edge, 0, 0, -T, T, g)
      for (let x = 0; x < 7; x++) { c.fillStyle = '#060920'; c.beginPath(); poly(c, [[-0.43, -0.2], [0.43, -0.2], [0.43, 0.2], [-0.43, 0.2]].map(([dx, dz]) => cam.at(X(x) + dx, H / 2, dz))); c.fill() }
      walls(c); back(c)
      const lifted = []
      for (let x = 0; x < 7; x++) b[x].forEach((who, y) => {
        if (drop && x === drop.col && y === drop.row) return
        if (won && st.line.some(q => q[0] === x && q[1] === y)) { lifted.push([x, y, who]); return }
        disc(c, X(x), Y(y), 0, who, 0, won ? 0.45 : 1)
      })
      if (drop) disc(c, X(drop.col), Y(drop.y), 0, (list.length - 1) % 2)
      if (mine && !pending) {
        const col = hover >= 0 ? hover : null, full = col !== null && b[col].length >= 6
        if (col !== null && !full) disc(c, X(col), Y(b[col].length), 0, ui.me, 0, 0.25)
        disc(c, col !== null ? X(col) : Math.sin(now / 700) * 2.4, H / 2 + 0.75 + Math.sin(now / 300) * 0.05, 0, ui.me, 0.5, full ? 0.3 : 1)
      }
      g = c.createLinearGradient(lx, top, lerp(lx, rx, 0.7), low); g.addColorStop(0, '#7d97ff'); g.addColorStop(0.35, '#4a62ee'); g.addColorStop(1, '#2c3ab8')
      const front = edge.map(p => cam.at(p[0], p[1], T))
      c.beginPath(); poly(c, front); cut(c); c.fillStyle = g; c.fill('evenodd')
      rims(c)
      c.strokeStyle = '#c9d4ff99'; c.lineWidth = 1.6; c.beginPath(); poly(c, front); c.stroke()
      // The winning four come out to meet you
      const out = ease(pop)
      lifted.forEach(([x, y, who], i) => disc(c, X(x), Y(y), out * (0.75 + 0.16 * Math.sin(now / 260 + i * 0.7)), who, 0.5 + 0.3 * Math.sin(now / 200)))
    },
    down(x) { this.move(x) },
    move(x) {
      if (!mine || pending) return
      let h = 0; for (let i = 1; i < 7; i++) if (Math.abs(cam.at(X(i), 0, T)[0] - x) < Math.abs(cam.at(X(h), 0, T)[0] - x)) h = i
      if (h !== hover) { hover = h; ui.buzz('tick') }
    },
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
  // The board as you see it: turned a little, with z coming toward you. On its face (z = 0) this is exact, so a dart shows where it scored.
  let cw = 1, sw = 0, ch = 1, sh = 0
  const turnTo = () => { const w = 0.2 + ui.look.x * 0.34, h = 0.1 + ui.look.y * 0.24; cw = Math.cos(w); sw = Math.sin(w); ch = Math.cos(h); sh = Math.sin(h) }
  const at = (x, y, z) => { const k = 1 + z * 0.5; return [cx + (x * cw + z * sw * 0.8) * R * k, cy + (y * ch + x * sw * sh - z * sh * 0.8) * R * k, R * k] }
  const back = (sx, sy) => { const x = (sx - cx) / R / cw; return { x, y: ((sy - cy) / R - x * sw * sh) / ch } }
  /** A dart whose point is at (x, y, z), its tail toward you. */
  function dart(c, x, y, z, color, lean, roll) {
    const L = 0.95, ax = t => x + lean * t, ay = t => y + 0.13 * t, p = t => at(ax(t), ay(t), z + L * t)
    const part = (t0, t1, r0, r1, colors) => {
      const a = p(t0), b = p(t1), n = Math.hypot(b[0] - a[0], b[1] - a[1]) || 1, nx = -(b[1] - a[1]) / n, ny = (b[0] - a[0]) / n, ra = r0 * a[2], rb = r1 * b[2]
      const g = c.createLinearGradient(a[0] + nx * rb, a[1] + ny * rb, a[0] - nx * rb, a[1] - ny * rb); colors.forEach((q, i) => g.addColorStop(i / (colors.length - 1), q))
      c.fillStyle = g; c.beginPath(); poly(c, hull([[a[0] + nx * ra, a[1] + ny * ra], [a[0] - nx * ra, a[1] - ny * ra], [b[0] + nx * rb, b[1] + ny * rb], [b[0] - nx * rb, b[1] - ny * rb]])); c.fill()
      c.beginPath(); c.arc(b[0], b[1], rb, 0, TAU); c.fill()
    }
    part(0, 0.24, 0.004, 0.009, ['#f5f7fc', '#8b93a7']); part(0.22, 0.62, 0.022, 0.028, ['#f5f7fc', '#aab2c6', '#4c5367'])
    for (const t of [0.32, 0.4, 0.48]) { const q = p(t); c.strokeStyle = '#2c3142aa'; c.lineWidth = q[2] * 0.008; c.beginPath(); c.arc(q[0], q[1], q[2] * 0.026, 0, TAU); c.stroke() }
    part(0.62, 0.96, 0.012, 0.012, ['#3a3f52', '#14161f'])
    for (let i = 0; i < 4; i++) {
      const a = roll + i * TAU / 4, v = (t, r) => at(ax(t) + Math.cos(a) * r, ay(t) + Math.sin(a) * r, z + L * t)
      c.fillStyle = color; c.beginPath(); poly(c, [v(0.66, 0), v(0.76, 0.1), v(0.96, 0.115), v(1, 0)]); c.fill()
      c.fillStyle = i % 2 ? '#0000003a' : '#ffffff38'; c.fill()
      c.strokeStyle = '#ffffff70'; c.lineWidth = 1; c.stroke()
    }
  }
  /** One waiting in your hand, seen from the side. */
  function spare(c, x, y, color) {
    const u = R * 0.012
    c.save(); c.translate(x, y); c.rotate(0.12)
    let g = c.createLinearGradient(-2 * u, 0, 2 * u, 0); g.addColorStop(0, '#f5f7fc'); g.addColorStop(0.5, '#aab2c6'); g.addColorStop(1, '#4c5367')
    c.shadowColor = '#000a'; c.shadowBlur = 10; c.shadowOffsetX = 5; c.shadowOffsetY = 8
    c.fillStyle = g; c.beginPath(); c.moveTo(0, 0); c.lineTo(u, 8 * u); c.lineTo(-u, 8 * u); c.fill(); rr(c, -2 * u, 7 * u, 4 * u, 11 * u, 1.4 * u); c.fill()
    g = c.createLinearGradient(-6 * u, 0, 6 * u, 0); g.addColorStop(0, color); g.addColorStop(0.49, '#ffffffcc'); g.addColorStop(0.51, '#00000055'); g.addColorStop(1, color)
    const wing = () => { c.beginPath(); c.moveTo(0, 17 * u); c.lineTo(6 * u, 23 * u); c.lineTo(6 * u, 31 * u); c.lineTo(0, 28 * u); c.lineTo(-6 * u, 31 * u); c.lineTo(-6 * u, 23 * u); c.fill() }
    c.fillStyle = color; wing(); c.shadowColor = 'transparent'; c.globalAlpha = 0.5; c.fillStyle = g; wing(); c.restore()
  }
  let wall = null, wallFor = ''
  function room(c) {
    const k = ui.w + '|' + ui.h + '|' + ui.dpr
    if (k !== wallFor) {
      wallFor = k
      wall = layer(ui.w + 40, ui.h, Math.min(2, ui.dpr), c => {
        const n = 7, w = (ui.w + 40) / n
        for (let i = 0; i < n; i++) {
          const g = c.createLinearGradient(i * w, 0, (i + 1) * w, 0), v = [0, 5, 2, 7, 3, 6, 1][i]
          g.addColorStop(0, '#120b0a'); g.addColorStop(0.04, `rgb(${74 + v * 3},${46 + v * 2},${34 + v})`); g.addColorStop(0.9, `rgb(${60 + v * 3},${36 + v * 2},${27 + v})`); g.addColorStop(1, '#1a100c')
          c.fillStyle = g; c.fillRect(i * w, 0, w + 1, ui.h)
          c.strokeStyle = '#00000022'; c.lineWidth = 1.5
          for (let q = 0; q < 5; q++) { const x = i * w + w * (0.16 + q * 0.17); c.beginPath(); c.moveTo(x, 0); c.bezierCurveTo(x + 7 * Math.sin(i * 3 + q), ui.h * 0.3, x - 9 * Math.sin(i + q * 2), ui.h * 0.6, x + 4, ui.h); c.stroke() }
        }
        const g = c.createRadialGradient(ui.w / 2 + 20, cy - R * 0.5, R * 0.3, ui.w / 2 + 20, cy, R * 2.7); g.addColorStop(0, '#ffd9964a'); g.addColorStop(0.4, '#1008064d'); g.addColorStop(1, '#070406f5')
        c.fillStyle = g; c.fillRect(0, 0, ui.w + 40, ui.h)
      })
    }
    c.drawImage(wall, -20 - ui.look.x * 14, 0, ui.w + 40, ui.h)
  }
  const px = d => { const p = Core.dartPos(d); return at(p.x, p.y, 0) }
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
    const q = back(aim.x, aim.y); return { x: q.x + Math.sin(now / 310 + aim.p) * amp, y: q.y + Math.sin(now / 233 + aim.p * 2) * amp }
  }
  return {
    names: () => { const l = [...ui.s.left]; if (rem !== null) l[who] = rem; return l },
    draw(c, now, dt) {
      size(); turnTo()
      shake = Math.max(0, shake - dt * 5)
      room(c)
      c.save(); c.translate(Math.sin(now / 18) * shake * 3, shake * 2)
      // Its shadow on the wall, the thick edge, then the face
      const DEEP = -0.6, e = z => { const q = at(0, 0, z); c.beginPath(); c.ellipse(q[0], q[1], 1.24 * q[2] * cw, 1.24 * q[2] * ch, 0, 0, TAU) }
      c.save(); c.shadowColor = '#000'; c.shadowBlur = R * 0.3; c.shadowOffsetX = R * 0.16 * ui.dpr; c.shadowOffsetY = R * 0.24 * ui.dpr; c.fillStyle = '#000'; e(DEEP); c.fill(); c.restore()
      for (let i = 0; i <= 8; i++) { const v = 14 + i * 5; c.fillStyle = `rgb(${v},${v + 2},${v + 9})`; e(lerp(DEEP, 0, i / 8)); c.fill() }
      c.save(); c.transform(cw, sw * sh, 0, ch, cx, cy); c.drawImage(face, -R * 1.3, -R * 1.3, R * 2.6, R * 2.6); c.restore()
      c.strokeStyle = '#ffffff30'; c.lineWidth = 2; e(0); c.stroke()
      const shade = (x, y, z) => { const q = at(x + 0.05 + z * 0.12, y + 0.08 + z * 0.2, 0); c.fillStyle = `rgba(0,0,0,${0.42 / (1 + z)})`; c.beginPath(); c.ellipse(q[0], q[1], R * (0.07 + z * 0.03), R * (0.1 + z * 0.03), 0.5, 0, TAU); c.fill() }
      stuck.forEach(d => { const p = Core.dartPos(d); shade(p.x, p.y, 0) })
      stuck.forEach((d, i) => { const p = Core.dartPos(d); dart(c, p.x, p.y, 0, COLORS[who], 0.05 - i * 0.05, 0.6 + i * 0.4) })
      c.restore()
      if (fly) {
        fly.t += dt / 0.36
        const t = clamp(fly.t, 0, 1), p = Core.dartPos(fly.d), z = (1 - t) * 3.4, u = ease(t)
        if (t > 0.35) shade(p.x, p.y, z)
        dart(c, lerp(0.1, p.x, u), lerp(1.2, p.y, u) - Math.sin(t * Math.PI) * 0.22, z, COLORS[who], 0.05, 0.6 + (1 - t) * 5)
        if (t >= 1) { const f = fly; fly = null; f.done() }
      }
      if (aim && mine) {
        const r = reticle(now), [x, y] = at(r.x, r.y, 0)
        c.save(); c.strokeStyle = '#fff'; c.lineWidth = 2.5; c.shadowColor = COLORS[who]; c.shadowBlur = 16
        c.beginPath(); c.arc(x, y, 17, 0, TAU); c.stroke()
        for (let i = 0; i < 4; i++) { const a = i * TAU / 4; c.beginPath(); c.moveTo(x + Math.cos(a) * 11, y + Math.sin(a) * 11); c.lineTo(x + Math.cos(a) * 25, y + Math.sin(a) * 25); c.stroke() }
        c.fillStyle = COLORS[who]; c.beginPath(); c.arc(x, y, 3, 0, TAU); c.fill(); c.restore()
      }
      if (mine) for (let i = stuck.length + (fly ? 1 : 0); i < 3; i++) spare(c, cx + (i - 1) * 46, Math.min(ui.area.y + ui.area.h - R * 0.36, cy + R * 1.46), COLORS[who])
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
  const CAM = { x: 0, y: 4.1, z: -3.6 }, P = 0.42, cp = Math.cos(P), sp = Math.sin(P)
  const size = () => { const a = ui.area; F = Math.min(a.w * 1.62, a.h * 1.15); X = a.x + a.w / 2; Y = a.y + a.h * 0.44 }
  function pt(x, y, z) { const dy = y - CAM.y, dz = z - CAM.z, d = dz * cp - dy * sp, u = dy * cp + dz * sp; const k = F / d; return [X + (x - CAM.x) * k, Y - u * k, k] }
  let drops = []
  function cup(c, i, fade, sink) {
    const q = Core.CUPS[i], [x, y, k] = pt(q.x, Core.RIM + (sink || 0), q.z), [bx, by, bk] = pt(q.x, sink || 0, q.z)
    const r = Core.CUP_R * k, br = Core.CUP_R * 0.74 * bk, flat = 0.44, col = view === 0 ? ['#ff8b96', '#f2384f', '#8f0f24'] : ['#ffe08a', '#f5b010', '#8f5d00']
    c.save(); c.globalAlpha = fade
    // Shadow falling to the right, and a faint reflection in the shiny table
    c.fillStyle = '#0005'; c.beginPath(); c.ellipse(bx + br * 0.75, by + br * 0.06, br * 1.75, br * flat * 1.15, 0.06, 0, TAU); c.fill()
    let m = c.createLinearGradient(0, by, 0, by + (by - y) * 0.55); m.addColorStop(0, col[1] + '55'); m.addColorStop(1, col[1] + '00')
    c.fillStyle = m; c.beginPath(); c.moveTo(bx - br, by); c.lineTo(bx + br, by); c.lineTo(bx + br * 1.12, by + (by - y) * 0.55); c.lineTo(bx - br * 1.12, by + (by - y) * 0.55); c.closePath(); c.fill()
    const g = c.createLinearGradient(x - r, 0, x + r, 0); g.addColorStop(0, col[2]); g.addColorStop(0.28, col[0]); g.addColorStop(0.5, col[1]); g.addColorStop(1, col[2])
    c.fillStyle = g; c.beginPath(); c.moveTo(x - r, y); c.lineTo(bx - br, by); c.ellipse(bx, by, br, br * flat, 0, Math.PI, 0, true); c.lineTo(x + r, y); c.closePath(); c.fill()
    c.strokeStyle = '#0002'; c.lineWidth = 1.5
    for (const t of [0.35, 0.62]) { c.beginPath(); c.ellipse(lerp(x, bx, t), lerp(y, by, t), lerp(r, br, t), lerp(r, br, t) * flat, 0, 0, Math.PI); c.stroke() }
    // Light down one side
    c.fillStyle = '#ffffff40'; c.beginPath(); c.moveTo(x - r * 0.62, y + r * flat * 0.7); c.lineTo(x - r * 0.36, y + r * flat * 0.9); c.lineTo(bx - br * 0.34, by + br * flat * 0.86); c.lineTo(bx - br * 0.6, by + br * flat * 0.7); c.closePath(); c.fill()
    // The rolled rim, the inside wall, and what's in it lower down
    c.fillStyle = col[2]; c.beginPath(); c.ellipse(x, y + r * 0.07, r * 1.04, r * flat * 1.04, 0, 0, TAU); c.fill()
    m = c.createLinearGradient(0, y - r * flat, 0, y + r * flat); m.addColorStop(0, '#fff'); m.addColorStop(1, '#cfd6e6'); c.fillStyle = m; c.beginPath(); c.ellipse(x, y, r * 1.03, r * flat * 1.03, 0, 0, TAU); c.fill()
    c.save(); c.beginPath(); c.ellipse(x, y + r * 0.02, r * 0.9, r * flat * 0.9, 0, 0, TAU); c.clip()
    m = c.createLinearGradient(0, y - r * flat, 0, y + r * flat * 0.4); m.addColorStop(0, '#8d97b0'); m.addColorStop(1, '#e6eaf4'); c.fillStyle = m; c.fillRect(x - r, y - r, r * 2, r * 2)
    const w = c.createRadialGradient(x, y + r * 0.1, 0, x, y, r); w.addColorStop(0, '#6fd3ff'); w.addColorStop(1, '#1b5fc4')
    c.fillStyle = w; c.beginPath(); c.ellipse(x, y + r * 0.2, r * 0.86, r * flat * 0.84, 0, 0, TAU); c.fill()
    c.fillStyle = '#ffffff77'; c.beginPath(); c.ellipse(x - r * 0.28, y + r * 0.08, r * 0.26, r * 0.06, -0.15, 0, TAU); c.fill(); c.restore()
    c.restore()
  }
  function drawBall(c, x, y, z) {
    if (z > 0 && z < 10 && Math.abs(x) < 2.1 && y > 0) { const [sx, sy, sk] = pt(x, 0, z); c.fillStyle = `rgba(0,0,0,${clamp(0.45 - y * 0.1, 0.08, 0.45)})`; c.beginPath(); c.ellipse(sx, sy, Core.BALL * sk * 1.1, Core.BALL * sk * 0.5, 0, 0, TAU); c.fill() }
    const [px, py, k] = pt(x, y, z), r = Core.BALL * k, g = c.createRadialGradient(px - r * 0.35, py - r * 0.4, r * 0.1, px, py, r)
    g.addColorStop(0, '#fff'); g.addColorStop(0.6, '#eef1f8'); g.addColorStop(1, '#aab2c6'); c.fillStyle = g; c.beginPath(); c.arc(px, py, r, 0, TAU); c.fill()
    // The seam rolls as it flies
    c.save(); c.translate(px, py); c.rotate(z * 0.9); c.strokeStyle = '#8f98b055'; c.lineWidth = Math.max(1, r * 0.06); c.beginPath(); c.ellipse(0, 0, r * 0.94, r * 0.3 * Math.abs(Math.cos(z * 1.7)) + 0.5, 0, 0, Math.PI); c.stroke(); c.restore()
  }
  function fire(s) {
    const r = Core.throwBall(s, cups)
    return new Promise(done => { ball = { path: r.path, bounces: r.bounces, i: 0, hit: s.hit === undefined ? r.hit : s.hit, trail: [], done } })
  }
  async function shoot(s) {
    const hit = await fire(s)
    if (hit >= 0) { cups &= ~(1 << hit); sunk.push({ i: hit, t: 0 }); const q = Core.CUPS[hit]; ripples.push({ q, t: 0 }); ui.buzz('win'); const [x, y] = pt(q.x, 1, q.z); ui.burst(x, y, 18); for (let n = 0; n < 16; n++) { const a = n * TAU / 16; drops.push({ x: q.x, y: 1, z: q.z, vx: Math.cos(a) * (0.5 + Math.random()), vy: 2.6 + Math.random() * 2, vz: Math.sin(a) * (0.5 + Math.random()) }) } }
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
      // The camera leans in after the ball, and shifts when you tilt the phone
      const chase = ball ? clamp(ball.path[Math.min(ball.path.length - 1, Math.floor(ball.i))][2] / 9, 0, 1) : 0, k = 1 - Math.pow(0.02, dt)
      CAM.z += (-3.6 + chase * 1.5 - CAM.z) * k; CAM.y += (4.1 - chase * 0.25 - CAM.y) * k; CAM.x += (ui.look.x * 0.9 - CAM.x) * k
      const q = (x, z, y) => pt(x, y || 0, z).slice(0, 2), quad = (a, b, z0, z1, y) => { c.beginPath(); c.moveTo(...q(a, z0, y)); c.lineTo(...q(b, z0, y)); c.lineTo(...q(b, z1, y)); c.lineTo(...q(a, z1, y)); c.closePath() }
      const near = -0.6, FLOOR = -4.4, far = pt(0, FLOOR, 24)[1]
      // The room: back wall with a light strip, then a floor that catches it
      let g = c.createLinearGradient(0, 0, 0, far); g.addColorStop(0, '#0d0f26'); g.addColorStop(1, '#2a2160'); c.fillStyle = g; c.fillRect(0, 0, ui.w, far)
      g = c.createLinearGradient(0, far, 0, ui.h); g.addColorStop(0, '#3b2a78'); g.addColorStop(0.25, '#191537'); g.addColorStop(1, '#07070f'); c.fillStyle = g; c.fillRect(0, far, ui.w, ui.h - far)
      c.save(); c.globalAlpha = 0.5; c.strokeStyle = '#8f7bff44'; c.lineWidth = 1; for (let x = -14; x <= 14; x += 2) { c.beginPath(); c.moveTo(...q(x, 24, FLOOR)); c.lineTo(...q(x, 2, FLOOR)); c.stroke() } for (let z = 4; z < 24; z += 3) { c.beginPath(); c.moveTo(...q(-16, z, FLOOR)); c.lineTo(...q(16, z, FLOOR)); c.stroke() } c.restore()
      for (const [x, col] of [[-6.6, '#ff5d6c'], [6.6, '#4f8dff']]) { const a = q(x, 23, 1.6), b = q(x, 23, -2.8); c.save(); c.strokeStyle = col; c.shadowColor = col; c.shadowBlur = 34; c.lineWidth = 5; c.lineCap = 'round'; c.beginPath(); c.moveTo(...a); c.lineTo(...b); c.stroke(); c.restore() }
      c.save(); c.fillStyle = '#000b'; c.shadowColor = '#000'; c.shadowBlur = 40; quad(-2.3, 2.8, near, 10.4, FLOOR); c.fill(); c.restore()
      for (const [x, z] of [[-1.8, 9.4], [1.8, 9.4]]) { c.strokeStyle = '#0a0b14'; c.lineWidth = pt(x, 0, z)[2] * 0.2; c.beginPath(); c.moveTo(...q(x, z, -0.2)); c.lineTo(...q(x, z, FLOOR)); c.stroke() }
      // The table top is a slab: its edges show under the surface
      c.fillStyle = '#072a22'; c.beginPath(); poly(c, hull([[-2.1, near], [2.1, near], [2.1, 10], [-2.1, 10]].flatMap(([x, z]) => [pt(x, 0, z), pt(x, -0.26, z)]))); c.fill()
      g = c.createLinearGradient(0, pt(0, 0, 10)[1], 0, pt(0, 0, 0)[1]); g.addColorStop(0, '#2ba57f'); g.addColorStop(0.5, '#157058'); g.addColorStop(1, '#0c4a3b')
      c.fillStyle = g; quad(-2.1, 2.1, near, 10); c.fill()
      g = c.createRadialGradient(...q(-0.6, 7.4), 0, ...q(-0.6, 7.4), pt(0, 0, 7.4)[2] * 2.6); g.addColorStop(0, '#d8fff040'); g.addColorStop(1, '#d8fff000'); c.fillStyle = g; quad(-2.1, 2.1, near, 10); c.fill()
      c.fillStyle = '#ffffffd9'; quad(-2.1, -2.0, near, 10); c.fill(); quad(2.0, 2.1, near, 10); c.fill(); quad(-2.1, 2.1, 9.9, 10); c.fill()
      c.fillStyle = '#ffffff55'; quad(-0.02, 0.02, near, 10); c.fill()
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
      drops = drops.filter(p => p.y > 0)
      drops.forEach(p => { p.vy -= 9.8 * dt; p.x += p.vx * dt; p.y += p.vy * dt; p.z += p.vz * dt; const [x, y, k] = pt(p.x, p.y, p.z); c.fillStyle = '#8fdcff'; c.beginPath(); c.arc(x, y, Math.max(1.2, k * 0.045), 0, TAU); c.fill() })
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
let allWords = null
const loadWords = async () => { if (!allWords) { const l = (await (await fetch('words.txt')).text()).split('\n').map(w => w.trim()).filter(Boolean); allWords = { list: l, set: new Set(l) } } return allWords }
function WordsGame(ui) {
  const SECONDS = 75
  let cells = Core.letters(ui.s.seed), words = null, path = [], on = false, ends = 0, found = [], score = 0, cell = 0, ox = 0, oy = 0, note = null, dragging = false, pt = null, lastTick = 0
  const cam = Cam(), tile = outline(0.9, 0.9, 0.19), tray = outline(4.42, 4.42, 0.4), LOW = 0.32, lift = Array(16).fill(0), flip = Array(16).fill(0)
  const load = () => loadWords().then(w => { words = w })
  const size = () => {
    const a = ui.area; cell = Math.min((a.w - 20) / 4.95, (a.h - 104) / 4.35); ox = a.x + (a.w - cell * 4.2) / 2
    // Lying on a table, seen from your side of it
    cam.set({ x: a.x + a.w / 2, y: a.y + 96 + (a.h - 96) / 2, zoom: cell, dist: 11, yaw: ui.look.x * 0.22, pitch: -0.5 + ui.look.y * 0.14 })
  }
  const X = i => (i & 3) - 1.5, Y = i => 1.5 - (i >> 2)
  const mid = i => cam.at(X(i), Y(i), LOW + lift[i] * 0.34)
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
      const show = on || ui.s.results.length === 2 || (!on && score > 0)
      c.save(); c.shadowColor = '#000'; c.shadowBlur = 46; c.shadowOffsetY = 26 * ui.dpr
      block(c, cam, tray, 0, 0, -0.42, 0, '#3a2012'); c.restore()
      const [, ty] = cam.at(0, 2.2, 0), [, by] = cam.at(0, -2.2, 0)
      let g = c.createLinearGradient(0, ty, 0, by); g.addColorStop(0, '#6b4024'); g.addColorStop(1, '#a5683c')
      block(c, cam, tray, 0, 0, -0.42, 0.12, '#4a2a17', g)
      g = c.createLinearGradient(0, ty, 0, by); g.addColorStop(0, '#0a2a26'); g.addColorStop(1, '#17564d')
      c.fillStyle = g; c.beginPath(); poly(c, tray.map(p => cam.at(p[0] * 0.94, p[1] * 0.94, 0.12))); c.fill()
      // Far rows first, so nearer tiles stand in front
      for (let i = 0; i < 16; i++) {
        const lit = path.includes(i), x = X(i), y = Y(i)
        lift[i] += ((lit ? 1 : 0) - lift[i]) * (1 - Math.pow(0.0004, dt * 2)); flip[i] = clamp(flip[i] + (show ? dt * 3.2 : 0) - (show && flip[i] === 0 ? i * 0.02 * dt : 0), 0, 1)
        const top = LOW + lift[i] * 0.34, turn = show && flip[i] < 1 ? Math.abs(Math.cos(flip[i] * Math.PI)) : 1, [, y0] = cam.at(x, y + 0.45, top), [, y1] = cam.at(x, y - 0.45, top)
        const col = lit ? (had ? ['#fff0b0', '#ffc93c', '#a87300'] : good ? ['#b4ffcb', '#3ddc7a', '#11813d'] : ['#ffffff', '#dfe6f5', '#7f8aa6']) : ['#fff3d6', '#e6c48c', '#94683a']
        c.fillStyle = `rgba(0,0,0,${0.4 - lift[i] * 0.12})`; c.beginPath(); poly(c, tile.map(p => cam.at(x + p[0] * 1.04 + 0.05 + lift[i] * 0.1, y + p[1] * 1.04 - 0.07 - lift[i] * 0.12, 0.125))); c.fill()
        g = c.createLinearGradient(0, y0, 0, y1); g.addColorStop(0, col[0]); g.addColorStop(1, col[1])
        const face = block(c, cam, turn < 1 ? tile.map(p => [p[0], p[1] * Math.max(0.08, turn)]) : tile, x, y, 0.12 + lift[i] * 0.34, top, col[2], g)
        c.strokeStyle = '#ffffff99'; c.lineWidth = 1.2; c.beginPath(); poly(c, face); c.stroke()
        c.save(); cam.plane(c, x, y, top); c.scale(1, -Math.max(0.08, turn)); c.scale(0.01, 0.01)
        c.font = '800 54px system-ui,sans-serif'; c.textAlign = 'center'; c.textBaseline = 'middle'
        const ch = show && flip[i] > 0.5 ? cells[i].toUpperCase() : '?'
        c.fillStyle = '#ffffffb0'; c.fillText(ch, 1.6, 5.6); c.fillStyle = '#3a2813'; c.fillText(ch, 0, 4); c.restore()
      }
      if (path.length) {
        c.strokeStyle = had ? '#ff9d0080' : good ? '#0f9d4a80' : '#4f8dff80'; c.lineWidth = cell * 0.09; c.lineCap = 'round'; c.lineJoin = 'round'; c.beginPath()
        path.forEach((i, n) => n ? c.lineTo(...mid(i)) : c.moveTo(...mid(i))); if (dragging && pt) c.lineTo(...pt); c.stroke()
      }
      const x = ui.area.x + ui.area.w / 2, y = ui.area.y + 28
      if (on) {
        rr(c, ox, y - 18, cell * 4.2, 8, 4); c.fillStyle = '#ffffff1f'; c.fill()
        rr(c, ox, y - 18, Math.max(8, cell * 4.2 * left / SECONDS), 8, 4); c.fillStyle = left < 10 ? '#ff5d6c' : '#4f8dff'; c.fill()
        c.font = '600 14px system-ui,sans-serif'; c.fillStyle = '#fffb'; c.textAlign = 'right'; c.fillText(Math.ceil(left) + 's', ox + cell * 4.2, y + 6)
        c.textAlign = 'left'; c.fillText(found.length + (found.length === 1 ? ' word' : ' words'), ox, y + 6)
      }
      if (note) { note.t += dt; if (note.t > 0.9) note = null }
      const text = w ? w.toUpperCase() + (good && !had ? ` +${Core.wordPoints(w)}` : '') : note ? note.text : ''
      if (text) { c.globalAlpha = w ? 1 : 1 - note.t; c.textAlign = 'center'; c.textBaseline = 'middle'; c.font = '800 26px system-ui,sans-serif'; c.fillStyle = w ? (had ? '#ffd86b' : good ? '#7dffa6' : '#fff') : note.color; c.fillText(text, x, y + 44) }
      c.restore()
    },
    pick(x, y, first) {
      for (let i = 0; i < 16; i++) {
        const [a, b, k] = mid(i)
        // Rows lean away, so they're closer together than columns
        if (Math.hypot(x - a, (y - b) * 1.12) > k * (first ? 0.5 : 0.41)) continue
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
