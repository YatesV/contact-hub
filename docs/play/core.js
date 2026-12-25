// The rules and the link format of every game. No drawing here, so it can be tested on its own (test.mjs).
//
// A game lives entirely in the link: there is no server. Everything after # is the state after the last turn:
//   f1.<id>.<turn>.<columns played>                                four in a row
//   d1.<id>.<turn>.<left A>.<left B>.<left before>.<darts>         darts, 301
//   p1.<id>.<turn>.<cups A>.<cups B>.<shots>                       cup pong
//   w1.<id>.<turn>.<board seed>.<score>-<words>-<best>[.<same>]    word hunt
//   <letter>1.<id>.<turn>.<winner>.<before>.<moves>                the other fourteen, see more.js
// Each ends in .<check letter>, so a link that got cut off or changed on the way is noticed (and never ends in a
// dash, which some texting apps leave out of links).
// <turn> counts finished turns. A (player 0) started the game, so whoever gets the link plays as turn % 2.
// Links come from texts, so decode() trusts nothing: anything that couldn't happen in a real game is null.
(function (root) {
  'use strict'
  const More = typeof module !== 'undefined' ? require('./more.js') : root.More
  const B64 = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_'
  const enc = v => { v = Math.max(0, Math.min(4095, Math.round(v))); return B64[v >> 6] + B64[v & 63] }
  const dec = s => B64.indexOf(s[0]) * 64 + B64.indexOf(s[1])
  const int = (s, max) => /^(0|[1-9][0-9]{0,8})$/.test(s) && +s <= max ? +s : -1
  const newId = () => Array.from({ length: 5 }, () => 'abcdefghijklmnopqrstuvwxyz0123456789'[Math.floor(Math.random() * 36)]).join('')

  const sign = t => { let n = 7; for (let i = 0; i < t.length; i++) n = (n * 31 + t.charCodeAt(i)) % 1296; return t + '.' + 'abcdefghijklmnopqrstuvwxyz0123456789'[n % 36] }

  // ---- Four in a row: 7 columns, 6 rows
  const COLS = 7, ROWS = 6
  /** Cells as [col][row], row 0 at the bottom, or null when a column overflows or someone played on after a win. */
  function board(moves) {
    const b = Array.from({ length: COLS }, () => [])
    for (let i = 0; i < moves.length; i++) {
      const c = +moves[i]
      if (b[c].length >= ROWS || (i && line(b, +moves[i - 1]))) return null
      b[c].push(i % 2)
    }
    return b
  }
  /** The winning four through the top disc of [col], or null. */
  function line(b, col) {
    const r = b[col].length - 1, who = b[col][r]
    for (const [dx, dy] of [[1, 0], [0, 1], [1, 1], [1, -1]]) {
      const cells = [[col, r]]
      for (const d of [1, -1]) for (let k = 1; k < 7; k++) {
        const x = col + dx * d * k, y = r + dy * d * k
        if (y < 0 || !b[x] || b[x][y] !== who) break
        d > 0 ? cells.push([x, y]) : cells.unshift([x, y])
      }
      if (cells.length >= 4) return cells
    }
    return null
  }

  // ---- Darts: x and y are 0..4095 over a square 2.6 board radiuses wide
  const SECTORS = [20, 1, 18, 4, 13, 6, 10, 15, 2, 17, 3, 19, 7, 16, 8, 11, 14, 9, 12, 5]
  const dartPos = d => ({ x: d.x / 4095 * 2.6 - 1.3, y: d.y / 4095 * 2.6 - 1.3 })
  const dartAt = (x, y) => ({ x: Math.max(0, Math.min(4095, Math.round((x + 1.3) / 2.6 * 4095))), y: Math.max(0, Math.min(4095, Math.round((y + 1.3) / 2.6 * 4095))) })
  function dartScore(d) {
    const { x, y } = dartPos(d), r = Math.sqrt(x * x + y * y)
    if (r > 1) return { points: 0, label: 'Miss' }
    if (r < 0.05) return { points: 50, label: 'Bullseye' }
    if (r < 0.105) return { points: 25, label: '25' }
    const a = (Math.atan2(x, -y) * 180 / Math.PI + 360 + 9) % 360, n = SECTORS[Math.floor(a / 18)]
    if (r > 0.57 && r < 0.65) return { points: n * 3, label: 'Triple ' + n }
    if (r > 0.92) return { points: n * 2, label: 'Double ' + n }
    return { points: n, label: '' + n }
  }
  /** What's left after [darts]. Going below zero is a bust: you're back to [before]. */
  function dartsLeft(before, darts) {
    let left = before
    for (const d of darts) { left -= dartScore(d).points; if (left < 0) return { left: before, bust: true }; if (left === 0) break }
    return { left, bust: false }
  }

  // ---- Cup pong: x across, y up, z away from the thrower
  const CUPS = [[0, 7.4], [-0.47, 8.2], [0.47, 8.2], [-0.94, 9], [0, 9], [0.94, 9]].map(([x, z]) => ({ x, z }))
  const CUP_R = 0.46, RIM = 0.95, BALL = 0.17, START = { x: 0, y: 1.1, z: 0.2 }, LOFT = 5, G = 9.8
  const shotVel = s => ({ vx: s.a / 4095 * 6 - 3, vz: s.b / 4095 * 9 + 3 })
  const shotFrom = (vx, vz) => ({ a: Math.round(Math.max(0, Math.min(1, (vx + 3) / 6)) * 4095), b: Math.round(Math.max(0, Math.min(1, (vz - 3) / 9)) * 4095) })
  /**
   * Throws a ball at the cups in the bitmask [cups]. Only + - * / and sqrt, which give the same answer on
   * every phone, so a replay lands where the real throw did.
   */
  function throwBall(s, cups) {
    let { x, y, z } = START, { vx, vz } = shotVel(s), vy = LOFT
    const dt = 1 / 120, path = [[x, y, z]], bounces = []
    for (let i = 0; i < 420; i++) {
      const py = y
      vy -= G * dt; x += vx * dt; y += vy * dt; z += vz * dt
      for (let k = 0; k < 6; k++) {
        if (!(cups >> k & 1)) continue
        const dx = x - CUPS[k].x, dz = z - CUPS[k].z, d = Math.sqrt(dx * dx + dz * dz)
        if (d > CUP_R + BALL) continue
        const nx = d > 0.001 ? dx / d : 0, nz = d > 0.001 ? dz / d : -1
        if (py >= RIM && y < RIM && vy < 0) {
          if (d < CUP_R * 0.88) {
            for (let j = 1; j <= 10; j++) path.push([x + (CUPS[k].x - x) * j / 10, RIM - 0.55 * j / 10, z + (CUPS[k].z - z) * j / 10])
            return { path, hit: k, bounces }
          }
          y = RIM; vy = 2.1; vx = vx * 0.3 + nx * 1.3; vz = vz * 0.3 + nz * 1.3; bounces.push(path.length)
        } else if (y < RIM) {
          const into = vx * nx + vz * nz
          if (into < 0) { vx -= 1.5 * into * nx; vz -= 1.5 * into * nz; x = CUPS[k].x + nx * (CUP_R + BALL); z = CUPS[k].z + nz * (CUP_R + BALL); bounces.push(path.length) }
        }
      }
      if (y < BALL && py >= BALL && z > 0 && z < 10 && x > -2.1 && x < 2.1) { y = BALL; vy = -vy * 0.58; vx *= 0.8; vz *= 0.8; bounces.push(path.length) }
      path.push([x, y, z])
      if (y < -3 || (vy < 0.4 && vy > -0.4 && y < BALL + 0.03 && y > 0)) break
    }
    return { path, hit: -1, bounces }
  }
  const count = m => { let n = 0; for (; m; m &= m - 1) n++; return n }

  // ---- Word hunt
  const LETTERS = 'eeeeeeeeeeeeaaaaaaaaaiiiiiiiioooooooonnnnnnrrrrrrttttttllllssssuuuuddddgggbbccmmppffhhvvwwyykjxqz'
  const POINTS = [0, 0, 0, 100, 400, 800, 1400, 1800, 2200]
  const wordPoints = w => POINTS[Math.min(8, w.length)]
  function letters(seed) {
    let a = seed >>> 0
    const rnd = () => { a = (a + 0x6D2B79F5) >>> 0; let t = a; t = Math.imul(t ^ (t >>> 15), t | 1); t ^= t + Math.imul(t ^ (t >>> 7), t | 61); return ((t ^ (t >>> 14)) >>> 0) / 4294967296 }
    return Array.from({ length: 16 }, () => LETTERS[Math.floor(rnd() * LETTERS.length)])
  }
  const near = (a, b) => a !== b && Math.abs((a >> 2) - (b >> 2)) <= 1 && Math.abs((a & 3) - (b & 3)) <= 1
  /** Every word on a board. [words] = sorted list; prefixes are found by binary search. */
  function solve(cells, words) {
    const found = new Set()
    const from = (p, lo) => { let hi = words.length; while (lo < hi) { const m = (lo + hi) >> 1; words[m] < p ? lo = m + 1 : hi = m } return lo }
    const walk = (i, used, p, lo) => {
      p += cells[i]; used |= 1 << i
      const at = from(p, lo)
      if (at >= words.length || !words[at].startsWith(p)) return
      if (words[at] === p) found.add(p)
      if (p.length < 8) for (let j = 0; j < 16; j++) if (!(used >> j & 1) && near(i, j)) walk(j, used, p, at)
    }
    for (let i = 0; i < 16; i++) walk(i, 0, '', 0)
    return found
  }

  // ---- Links
  function create(g, seed) {
    const s = { g, id: newId(), turn: 0 }
    if (More.R[g]) return { ...s, ...More.create(g, seed) }
    if (g === 'f') s.moves = ''
    if (g === 'd') { s.left = [301, 301]; s.before = 301; s.darts = [] }
    if (g === 'p') { s.cups = [63, 63]; s.shots = [] }
    if (g === 'w') { s.seed = seed === undefined ? Math.floor(Math.random() * 1e9) : seed; s.results = [] }
    return s
  }
  const encode = s => sign(body(s))
  /**
   * A link can carry two more things after the code: ~k and the key of a live game (turns go straight between the two
   * phones), and ~n and the number to text a turn back to. The number has two check letters, so a link that got cut
   * off never texts a stranger.
   */
  function split(hash) {
    const [code, ...tails] = String(hash).split('~'), out = { code, to: null, key: null }, abc = 'abcdefghijklmnopqrstuvwxyz0123456789'
    for (const t of tails) {
      if (/^k[a-z0-9]{12}$/.test(t)) out.key = t.slice(1)
      const m = /^n([a-z0-9]{5,10})([a-z0-9]{2})$/.exec(t); if (!m) continue
      const all = code + '~' + m[1], digits = String(parseInt(m[1], 36))
      let n = 7; for (let i = 0; i < all.length; i++) n = (n * 31 + all.charCodeAt(i)) % 1296
      if (abc[Math.floor(n / 36)] + abc[n % 36] === m[2] && /^[1-9][0-9]{7,14}$/.test(digits)) out.to = '+' + digits
    }
    return out
  }
  /** Whether [b] is the same game as [a], further along. */
  const later = (a, b) => !!a && !!b && a.g === b.g && a.id === b.id && b.turn > a.turn && (a.g !== 'f' || b.moves.startsWith(a.moves)) && (!More.R[a.g] || b.turn > a.turn + 1 || More.R[a.g].pack(a.st) === More.R[a.g].pack(b.before)) && (a.g !== 'w' || a.seed === b.seed)
  function body(s) {
    const head = `${s.g}1.${s.id}.${s.turn}.`
    if (More.R[s.g]) return head + More.body(s)
    if (s.g === 'f') return head + s.moves
    if (s.g === 'd') return head + `${s.left[0]}.${s.left[1]}.${s.before}.` + s.darts.map(d => enc(d.x) + enc(d.y)).join('')
    if (s.g === 'p') return head + `${s.cups[0]}.${s.cups[1]}.` + s.shots.map(t => enc(t.a) + enc(t.b) + (t.hit < 0 ? '-' : t.hit)).join('')
    return head + s.seed + s.results.map(r => `.${r.score}-${r.words}-${r.best}`).join('')
  }
  function decode(text) {
    if (typeof text !== 'string' || text.length > 220) return null
    const cut = text.lastIndexOf('.')
    if (cut < 0 || sign(text.slice(0, cut)) !== text) return null
    const p = text.slice(0, cut).split('.'), g = (p[0] || '')[0]
    if (!/^[a-z]1$/.test(p[0] || '') || !NAMES[g] || !/^[a-z0-9]{5}$/.test(p[1] || '')) return null
    const turn = int(p[2] || '', More.R[g] ? 999 : 200)
    if (turn < 1) return null
    if (More.R[g]) return More.read({ g, id: p[1], turn }, p.slice(3))
    const s = { g, id: p[1], turn }, last = (turn - 1) % 2
    if (g === 'f') {
      if (p.length !== 4 || !/^[0-6]{1,42}$/.test(p[3]) || p[3].length !== turn || !board(p[3])) return null
      s.moves = p[3]
    } else if (g === 'd') {
      if (p.length !== 7 || !/^([A-Za-z0-9_-]{4}){1,3}$/.test(p[6])) return null
      s.left = [int(p[3], 301), int(p[4], 301)]; s.before = int(p[5], 301)
      s.darts = p[6].match(/.{4}/g).map(d => ({ x: dec(d), y: dec(d.slice(2)) }))
      if (s.before < 1 || s.left[1 - last] < 1 || s.left[last] !== dartsLeft(s.before, s.darts).left) return null
    } else if (g === 'p') {
      if (p.length !== 6 || !/^([A-Za-z0-9_-]{4}[0-5-]){1,12}$/.test(p[5])) return null
      s.cups = [int(p[3], 63), int(p[4], 63)]
      s.shots = p[5].match(/.{5}/g).map(t => ({ a: dec(t), b: dec(t.slice(2)), hit: t[4] === '-' ? -1 : +t[4] }))
      // The cups shot at are the other player's; the ones hit this turn must be gone, and not hit twice
      const hits = s.shots.filter(t => t.hit >= 0).map(t => 1 << t.hit)
      if (s.cups[0] < 0 || s.cups[1] < 0 || s.cups[last] < 1 || new Set(hits).size !== hits.length || hits.some(h => s.cups[1 - last] & h)) return null
    } else {
      if (turn > 2 || p.length !== 4 + turn) return null
      s.seed = int(p[3], 999999999)
      s.results = p.slice(4).map(r => { const m = /^(\d{1,6})-(\d{1,3})-([a-z]{3,16})?$/.exec(r); return m && { score: +m[1], words: +m[2], best: m[3] || '' } })
      if (s.seed < 0 || s.results.some(r => !r)) return null
    }
    return s
  }

  // ---- Turns. Each returns the state to send.
  const play = {
    f: (s, col) => { const n = { ...s, moves: s.moves + col, turn: s.turn + 1 }; return board(n.moves) && !status(s).over ? n : null },
    d: (s, darts) => { const me = s.turn % 2, left = [...s.left], before = left[me]; left[me] = dartsLeft(before, darts).left; return { ...s, turn: s.turn + 1, left, before, darts } },
    p: (s, shots) => { const me = s.turn % 2, cups = [...s.cups]; shots.forEach(t => { if (t.hit >= 0) cups[1 - me] &= ~(1 << t.hit) }); return { ...s, turn: s.turn + 1, cups, shots } },
    w: (s, r) => ({ ...s, turn: s.turn + 1, results: [...s.results, r] }),
  }
  Object.keys(More.R).forEach(g => { play[g] = More.play })
  /** Two shots a turn, and two more each time both of a pair go in. */
  function moreShots(shots) {
    if (shots.length % 2) return true
    if (!shots.length) return true
    return shots.length < 12 && shots[shots.length - 1].hit >= 0 && shots[shots.length - 2].hit >= 0
  }
  /** winner: 0, 1, -1 for a draw. */
  function status(s) {
    if (!s.turn) return { over: false }
    if (More.R[s.g]) return More.status(s)
    const last = (s.turn - 1) % 2
    if (s.g === 'f') { const l = line(board(s.moves), +s.moves[s.moves.length - 1]); return l ? { over: true, winner: last, line: l } : { over: s.moves.length === 42, winner: -1 } }
    if (s.g === 'd') return { over: s.left[last] === 0, winner: last }
    if (s.g === 'p') return { over: s.cups[1 - last] === 0, winner: last }
    if (s.turn < 2) return { over: false }
    const d = s.results[0].score - s.results[1].score
    return { over: true, winner: d === 0 ? -1 : d > 0 ? 0 : 1 }
  }

  const { b, g: golf, h, ...rest } = More.NAMES
  const NAMES = { b, p: ['Cup pong', '🏓'], g: golf, h, d: ['Darts', '🎯'], f: ['Four in a row', '🔴'], w: ['Word hunt', '🔤'], ...rest }
  const api = { split, later, COLS, ROWS, SECTORS, CUPS, CUP_R, RIM, BALL, START, NAMES, board, line, dartPos, dartAt, dartScore, dartsLeft, shotVel, shotFrom, throwBall, count, moreShots, letters, near, solve, wordPoints, create, sign, encode, decode, play, status }
  if (typeof module !== 'undefined') module.exports = api
  else root.Core = api
})(typeof window === 'undefined' ? globalThis : window)
