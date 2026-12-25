// The frame around a game: who's playing, whose turn it is, sending the turn. Runs in Orbit (window.Orbit
// is there) and in any browser, where the turn goes back as a text to whoever sent the link.
'use strict'
const $ = id => document.getElementById(id)
const app = window.Orbit || null
const info = app ? JSON.parse(app.info()) : {}
const cv = $('cv'), c2 = cv.getContext('2d')
const LINK = 'https://yatesv.github.io/contact-hub/play/#'
const phone = /iPhone|iPad|iPod|Macintosh/.test(navigator.userAgent) ? 'apple' : /Android/.test(navigator.userAgent) ? 'android' : ''
let replyTo = null
const calm = window.matchMedia && matchMedia('(prefers-reduced-motion:reduce)').matches

if (app) { document.documentElement.style.setProperty('--top', (info.top || 0) + 'px'); document.documentElement.style.setProperty('--bottom', (info.bottom || 0) + 'px') }

const disk = {
  get(k) { try { return JSON.parse(localStorage.getItem(k)) } catch (e) { return null } },
  set(k, v) { try { localStorage.setItem(k, JSON.stringify(v)) } catch (e) { } },
}

const ui = {
  s: null, me: 0, them: info.them || 'They', w: 0, h: 0, dpr: 1, area: { x: 0, y: 0, w: 0, h: 0 }, game: null, bits: [],
  hint(t) { $('hint').textContent = t },
  buttons(list) {
    const box = $('btns'); box.textContent = ''
    list.forEach(b => { const e = document.createElement('button'); e.textContent = b.text; if (b.main) e.className = 'main'; e.onclick = () => { ui.buzz('light'); b.run(e) }; box.appendChild(e) })
  },
  scores() {
    const n = ui.game.names()
    ;[0, 1].forEach(i => { const e = $('p' + i); e.querySelector('span').textContent = i === ui.me ? 'You' : info.them || 'Them'; e.querySelector('b').textContent = typeof n[i] === 'number' ? n[i].toLocaleString() : n[i] })
  },
  active(i) { [0, 1].forEach(k => $('p' + k).classList.toggle('on', k === i)) },
  /** Your throws so far this turn, so closing the page doesn't give you a second try. */
  save(v) { disk.set('t.' + ui.s.id + '.' + ui.s.turn, v) },
  buzz(kind) { if (app) app.buzz(kind); else if (navigator.vibrate && (!navigator.userActivation || navigator.userActivation.hasBeenActive)) try { navigator.vibrate({ tick: 4, light: 8, thud: 18, good: 14, win: [20, 40, 30] }[kind] || 8) } catch (e) { } },
  burst(x, y, n) { if (!calm) for (let i = 0; i < n; i++) { const a = Math.random() * TAU, v = 80 + Math.random() * 320; ui.bits.push({ x, y, vx: Math.cos(a) * v, vy: Math.sin(a) * v - 160, r: Math.random() * TAU, s: 4 + Math.random() * 6, t: 0, c: ['#ff5d6c', '#ffc93c', '#4f8dff', '#3ddc7a', '#c77dff'][i % 5] }) } },
  big(text, small) { const e = $('big'); e.textContent = text; if (small) { const s = document.createElement('small'); s.textContent = small; e.appendChild(s) } e.classList.toggle('on', !!text) },
  /** The turn is done: [n] is what to send. [undo] = it can still be taken back. */
  ready(n, undo) {
    ui.active(-1)
    const st = Core.status(n)
    if (st.over) result(n, st)
    const list = [{ text: app ? 'Send to ' + (info.them || 'them') : replyTo && phone ? 'Text it back' : 'Send your turn', main: true, run: b => send(n, b) }]
    if (undo && !st.over) list.unshift({ text: 'Undo', run: () => { ui.buttons([]); undo(); ui.active(ui.me) } })
    ui.buttons(list)
  },
}

function result(s, st) {
  const won = st.winner === ui.me, draw = st.winner < 0
  const small = s.g === 'w' ? `${s.results[ui.me].score.toLocaleString()} to ${s.results[1 - ui.me].score.toLocaleString()}` + (s.results[1 - ui.me].best ? `. Their best word: ${s.results[1 - ui.me].best.toUpperCase()}` : '') : ''
  ui.big(draw ? "It's a tie" : won ? 'You win!' : `${ui.them} ${info.them ? 'wins' : 'win'}`, small)
  if (won) { ui.buzz('win'); for (let i = 0; i < 4; i++) setTimeout(() => ui.burst(ui.w * (0.2 + 0.2 * i), ui.h * 0.3, 40), i * 160) }
}

async function send(s, button, other) {
  const code = Core.encode(s)
  disk.set('sent.' + code, 1)
  if (app) { app.send(code); return }
  const [name, emoji] = Core.NAMES[s.g], over = Core.status(s).over
  const text = `${emoji} ${name}: ${over ? 'game over' : 'your turn'}\n${LINK}${code}`
  // Straight into the chat with them, already typed out: all that's left is the send button
  if (replyTo && phone && !other) {
    location.href = `sms:${replyTo}${phone === 'apple' ? '&' : '?'}body=${encodeURIComponent(text)}`
    ui.hint('Just hit send in your texts. When they play, you get a new link')
    ui.buttons([{ text: 'Another way', run: b => send(s, b, true) }, { text: 'Open it again', main: true, run: b => send(s, b) }])
    return
  }
  if (navigator.share) { try { await navigator.share({ text }); done() } catch (e) { if (e && e.name !== 'AbortError') copy() } } else copy()
  function done() { ui.hint('Sent. When they play, they text you a new link'); ui.buttons([{ text: 'Send again', run: b => send(s, b, other) }]) }
  async function copy() { try { await navigator.clipboard.writeText(text); button && (button.textContent = 'Copied. Paste it in your chat') } catch (e) { ui.hint(text) } }
}

function begin(s, waiting) {
  ui.s = s; ui.bits = []; ui.big(''); ui.buttons([]); ui.hint('')
  ui.me = s.turn ? (waiting ? (s.turn - 1) % 2 : s.turn % 2) : 0
  document.title = Core.NAMES[s.g][0]
  ;[0, 1].forEach(i => $('p' + i).style.setProperty('--c', COLORS[i]))
  $('menu').style.display = 'none'
  ui.game = GAMES[s.g](ui); ui.scores(); ui.active(-1)
  run(s, waiting)
}
async function run(s, waiting) {
  const game = ui.game, st = Core.status(s), again = { text: 'Play again', main: true, run: () => begin(Core.create(s.g)) }
  if (waiting) {
    if (game.still) game.still(); ui.scores()
    if (st.over) { result(s, st); ui.buttons([again]) } else { ui.active(1 - ui.me); ui.hint(`Waiting for ${info.them || 'them'} to play`) }
    return
  }
  if (s.turn) {
    ui.active(1 - ui.me)
    if (s.g !== 'w') ui.hint(info.them ? `${info.them}'s turn` : 'Their turn')
    await game.replay()
    if (ui.game !== game) return
    ui.scores()
    if (st.over) { ui.active(-1); ui.hint(''); result(s, st); ui.buttons([again]); return }
  }
  ui.active(ui.me)
  await game.turn(disk.get('t.' + s.id + '.' + s.turn))
}

function menu() {
  const m = $('menu'); m.textContent = ''; m.style.display = 'flex'
  const h = document.createElement('h1'); h.textContent = 'Pick a game'; m.appendChild(h)
  Object.keys(Core.NAMES).forEach(g => { const b = document.createElement('button'), e = document.createElement('em'); e.textContent = Core.NAMES[g][1]; b.append(e, Core.NAMES[g][0]); b.onclick = () => begin(Core.create(g)); m.appendChild(b) })
}

function fit() {
  ui.w = innerWidth; ui.h = innerHeight; ui.dpr = Math.min(3, devicePixelRatio || 1)
  cv.width = ui.w * ui.dpr; cv.height = ui.h * ui.dpr
  const top = $('top').offsetHeight, low = 110 + parseFloat(getComputedStyle($('low')).paddingBottom)
  ui.area = { x: 0, y: top, w: ui.w, h: Math.max(200, ui.h - top - low) }
}
let last = 0
function frame(now) {
  const dt = Math.min(0.034, (now - last) / 1000 || 0.016); last = now
  c2.setTransform(ui.dpr, 0, 0, ui.dpr, 0, 0)
  const g = c2.createRadialGradient(ui.w / 2, -ui.h * 0.1, 0, ui.w / 2, ui.h * 0.2, ui.h * 0.95); g.addColorStop(0, '#2b3478'); g.addColorStop(0.55, '#141838'); g.addColorStop(1, '#0b0d17')
  c2.fillStyle = g; c2.fillRect(0, 0, ui.w, ui.h)
  if (ui.game) ui.game.draw(c2, now, dt)
  ui.bits = ui.bits.filter(b => (b.t += dt) < 1.8)
  ui.bits.forEach(b => { b.vy += 620 * dt; b.vx *= 0.985; b.x += b.vx * dt; b.y += b.vy * dt; b.r += dt * 7; c2.save(); c2.globalAlpha = Math.min(1, (1.8 - b.t) * 2); c2.translate(b.x, b.y); c2.rotate(b.r); c2.fillStyle = b.c; c2.fillRect(-b.s / 2, -b.s / 3, b.s, b.s * 0.66); c2.restore() })
  requestAnimationFrame(frame)
}

let finger = null
cv.addEventListener('pointerdown', e => { if (finger !== null || !ui.game) return; finger = e.pointerId; try { cv.setPointerCapture(finger) } catch (x) { } ui.game.down(e.clientX, e.clientY) })
cv.addEventListener('pointermove', e => { if (e.pointerId === finger && ui.game) ui.game.move(e.clientX, e.clientY) })
;['pointerup', 'pointercancel'].forEach(n => cv.addEventListener(n, e => { if (e.pointerId !== finger) return; finger = null; if (ui.game) ui.game.up(e.clientX, e.clientY) }))
addEventListener('resize', fit)
$('x').onclick = () => { if (app) app.close(); else { ui.game = null; ui.big(''); ui.hint(''); ui.buttons([]); menu() } }

/** #f1.… = a game someone sent, #new-f = start one, nothing = pick one. */
function start() {
  let h = ''; try { h = decodeURIComponent(location.hash.slice(1)) } catch (e) { h = '?' }
  const l = Core.split(h); h = l.code; replyTo = app ? null : l.to
  const fresh = /^new-([fdpw])$/.exec(h)
  if (fresh) return begin(Core.create(fresh[1]))
  const s = Core.decode(h)
  if (s) return begin(s, app ? !!info.waiting : !!disk.get('sent.' + h))
  menu()
  if (h) ui.hint("That link isn't a game")
}
addEventListener('hashchange', () => { if (!app) start() })
fit(); start(); requestAnimationFrame(frame)
