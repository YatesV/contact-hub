// The rules of the other fourteen games. Each one is a small set of functions; core.js does the links and whose turn it
// is. A link holds the game before the last turn and the moves made in it, so the other side can watch them happen.
// A turn can have several moves (a pot, a jump, a hit): [more] says the same player goes on.
//   init(rnd) = a new game, move(state, move, player) = { st, more, over } or null when it's not allowed
//   (over: 0 or 1 = who won, -1 = tie), pack/unpack = the state as text, mp/mu = the moves as text
// Anything that rolls or slides uses only + - * / and sqrt, which give the same answer on every phone.
'use strict'
;(function (root) {
  const A = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_'
  const c1 = n => A[n], n1 = c => A.indexOf(c), c2 = n => A[n >> 6] + A[n & 63], n2 = t => n1(t[0]) * 64 + n1(t[1])
  const cut = (t, n) => { const o = []; for (let i = 0; i < t.length; i += n) o.push(t.slice(i, i + n)); return o }
  /** Lists of small numbers, several to a letter. */
  const pk = (l, base, per) => { let o = ''; for (let i = 0; i < l.length; i += per) { let n = 0; for (let k = per - 1; k >= 0; k--) n = n * base + (l[i + k] || 0); o += c1(n) } return o }
  const up = (t, base, per, len) => { const o = []; for (const c of t) { let n = n1(c); for (let k = 0; k < per; k++) { o.push(n % base); n = Math.floor(n / base) } } return o.slice(0, len) }
  const fixed = (n, f) => ({ mp: l => l.map(f.p).join(''), mu: t => t.length % n ? null : cut(t, n).map(f.u) })
  const one = fixed(1, { p: c1, u: n1 }), two = fixed(2, { p: c2, u: n2 })
  const rng = seed => { let a = seed >>> 0; return () => { a = (a + 0x6D2B79F5) >>> 0; let t = a; t = Math.imul(t ^ (t >>> 15), t | 1); t ^= t + Math.imul(t ^ (t >>> 7), t | 61); return ((t ^ (t >>> 14)) >>> 0) / 4294967296 } }
  const most = (a, b) => a === b ? -1 : a > b ? 0 : 1
  /** A shot: which way (two numbers 0-4000 around 2000) and how hard (0-4000). */
  const Q = 4000, okQ = n => Number.isInteger(n) && n >= 0 && n <= Q
  const way = m => { const x = (m.a - 2000) / 2000, y = (m.b - 2000) / 2000, d = Math.sqrt(x * x + y * y); return d < 0.05 ? null : [x / d, y / d] }
  const shot = (x, y, p) => { const d = Math.sqrt(x * x + y * y) || 1; return { a: Math.round(x / d * 2000) + 2000, b: Math.round(y / d * 2000) + 2000, p: Math.round(Math.max(0, Math.min(1, p)) * Q) } }
  const shots = fixed(6, { p: m => c2(m.a) + c2(m.b) + c2(m.p), u: t => ({ a: n2(t), b: n2(t.slice(2)), p: n2(t.slice(4)) }) })
  const okShot = m => okQ(m.a) && okQ(m.b) && okQ(m.p) && way(m)

  // ------------------------------------------------ Chess. Squares 0-63 from White's left corner; capitals are White, who starts
  const white = p => p !== '.' && p < 'a', whose = p => p === '.' ? -1 : white(p) ? 0 : 1
  const KN = [[1, 2], [2, 1], [2, -1], [1, -2], [-1, -2], [-2, -1], [-2, 1], [-1, 2]], ST = [[1, 0], [0, 1], [-1, 0], [0, -1]], DG = [[1, 1], [-1, 1], [-1, -1], [1, -1]]
  const hit = (b, sq, by) => {
    const f = sq & 7, r = sq >> 3, at = (x, y) => x < 0 || y < 0 || x > 7 || y > 7 ? '' : b[y * 8 + x], is = (p, k) => p && whose(p) === by && k.includes(p.toLowerCase()), d = by ? 1 : -1
    if (is(at(f - 1, r + d), 'p') || is(at(f + 1, r + d), 'p') || KN.some(([x, y]) => is(at(f + x, r + y), 'n')) || ST.concat(DG).some(([x, y]) => is(at(f + x, r + y), 'k'))) return true
    const ray = (l, k) => l.some(([x, y]) => { for (let i = 1; ; i++) { const p = at(f + x * i, r + y * i); if (!p) return false; if (p !== '.') return is(p, k) } })
    return ray(ST, 'rq') || ray(DG, 'bq')
  }
  const inCheck = (b, me) => hit(b, b.indexOf(me ? 'k' : 'K'), 1 - me)
  function push(st, from, to) {
    const b = [...st.b], p = b[from], k = p.toLowerCase(), me = whose(p); let ep = 8, cas = st.cas
    const took = b[to] !== '.' || (k === 'p' && (from & 7) !== (to & 7))
    if (k === 'p' && (from & 7) !== (to & 7) && b[to] === '.') b[(from >> 3) * 8 + (to & 7)] = '.'
    if (k === 'p' && Math.abs(to - from) === 16) ep = from & 7
    if (k === 'k' && Math.abs(to - from) === 2) { const row = from & 56, short = to > from; b[row + (short ? 5 : 3)] = b[row + (short ? 7 : 0)]; b[row + (short ? 7 : 0)] = '.' }
    b[to] = k === 'p' && (to >> 3 === 0 || to >> 3 === 7) ? (me ? 'q' : 'Q') : p; b[from] = '.'
    for (const s of [from, to]) cas &= ~({ 4: 3, 7: 1, 0: 2, 60: 12, 63: 4, 56: 8 }[s] || 0)
    return { b, cas, ep, quiet: took || k === 'p' ? 0 : st.quiet + 1 }
  }
  function chessMoves(st, from, me) {
    const b = st.b, f = from & 7, r = from >> 3, k = b[from].toLowerCase(), o = [], d = me ? -1 : 1
    const go = (x, y) => { if (x < 0 || y < 0 || x > 7 || y > 7 || whose(b[y * 8 + x]) === me) return false; o.push(y * 8 + x); return b[y * 8 + x] === '.' }
    if (whose(b[from]) !== me) return []
    if (k === 'p') {
      if (b[from + 8 * d] === '.') { o.push(from + 8 * d); if (r === (me ? 6 : 1) && b[from + 16 * d] === '.') o.push(from + 16 * d) }
      for (const x of [f - 1, f + 1]) if (x >= 0 && x < 8) { const t = (r + d) * 8 + x; if (whose(b[t]) === 1 - me || (b[t] === '.' && st.ep === x && r === (me ? 3 : 4))) o.push(t) }
    } else if (k === 'n') KN.forEach(([x, y]) => go(f + x, r + y))
    else if (k === 'k') {
      ST.concat(DG).forEach(([x, y]) => go(f + x, r + y))
      const row = me ? 56 : 0, right = st.cas >> (me ? 2 : 0) & 3, free = (...s) => s.every(x => b[row + x] === '.'), safe = (...s) => s.every(x => !hit(b, row + x, 1 - me))
      if (from === row + 4 && right & 1 && free(5, 6) && safe(4, 5, 6)) o.push(row + 6)
      if (from === row + 4 && right & 2 && free(1, 2, 3) && safe(4, 3, 2)) o.push(row + 2)
    } else (k === 'r' ? ST : k === 'b' ? DG : ST.concat(DG)).forEach(([x, y]) => { for (let i = 1; go(f + x * i, r + y * i); i++); })
    return o.filter(t => !inCheck(push(st, from, t).b, me))
  }
  const chess = {
    ...fixed(2, { p: m => c1(m.from) + c1(m.to), u: t => ({ from: n1(t[0]), to: n1(t[1]) }) }),
    init: () => ({ b: [...'RNBQKBNRPPPPPPPP' + '.'.repeat(32) + 'pppppppprnbqkbnr'], cas: 15, ep: 8, quiet: 0 }), moves: chessMoves, inCheck,
    pack: s => c1(s.cas) + c1(s.ep) + c1(s.quiet >> 1) + c1(s.quiet & 1) + s.b.join('').replace(/\.+/g, m => '9'.repeat(Math.floor(m.length / 9)) + (m.length % 9 || '')),
    unpack: t => { const b = [...t.slice(4).replace(/[1-9]/g, n => '.'.repeat(+n))], count = p => b.filter(x => x === p).length; return b.length === 64 && b.every(p => '.PNBRQKpnbrqk'.includes(p)) && count('K') === 1 && count('k') === 1 ? { b, cas: n1(t[0]), ep: n1(t[1]), quiet: n1(t[2]) * 2 + n1(t[3]) } : null },
    move(s, m, me) {
      if (!chessMoves(s, m.from, me).includes(m.to)) return null
      const st = push(s, m.from, m.to), left = st.b.some((p, i) => whose(p) === 1 - me && chessMoves(st, i, 1 - me).length), rest = st.b.filter(p => p !== '.' && !'kK'.includes(p))
      return { st, over: !left ? (inCheck(st.b, 1 - me) ? me : -1) : st.quiet >= 100 || !rest.length || (rest.length === 1 && 'nNbB'.includes(rest[0])) ? -1 : undefined }
    },
  }

  // ------------------------------------------------ Checkers. 0 empty, 1 and 2 = player 0's man and king, 3 and 4 = player 1's
  const own = (v, me) => v > 0 && (v > 2 ? 1 : 0) === me
  function hops(b, from, me, jumps) {
    const f = from & 7, r = from >> 3, v = b[from], o = []
    if (!own(v, me)) return o
    for (const [x, y] of DG) {
      if (v % 2 && y !== (me ? -1 : 1)) continue
      const n = jumps ? 2 : 1, tx = f + x * n, ty = r + y * n
      if (tx < 0 || ty < 0 || tx > 7 || ty > 7 || b[ty * 8 + tx]) continue
      if (!jumps || own(b[(r + y) * 8 + f + x], 1 - me)) o.push(ty * 8 + tx)
    }
    return o
  }
  function checkerMoves(st, from, me) {
    if (st.on !== undefined && st.on !== from) return []
    const j = hops(st.b, from, me, true)
    return j.length || st.b.some((v, i) => hops(st.b, i, me, true).length) ? j : hops(st.b, from, me, false)
  }
  const checkers = {
    ...chess, moves: checkerMoves, inCheck: undefined,
    init: () => ({ b: Array.from({ length: 64 }, (_, i) => ((i & 7) + (i >> 3)) % 2 ? 0 : i < 24 ? 1 : i > 39 ? 3 : 0), quiet: 0 }),
    pack: s => c1(s.quiet) + pk(s.b.filter((_, i) => ((i & 7) + (i >> 3)) % 2 === 0), 5, 2),
    unpack: t => { const l = up(t.slice(1), 5, 2, 32); if (t.length !== 17 || l.length !== 32) return null; let k = 0; return { b: Array.from({ length: 64 }, (_, i) => ((i & 7) + (i >> 3)) % 2 ? 0 : l[k++]), quiet: n1(t[0]) } },
    move(s, m, me) {
      if (!checkerMoves(s, m.from, me).includes(m.to)) return null
      const b = [...s.b], jump = Math.abs((m.to >> 3) - (m.from >> 3)) === 2, crowned = b[m.from] % 2 && m.to >> 3 === (me ? 0 : 7), man = b[m.from] % 2
      b[m.to] = b[m.from] + (crowned ? 1 : 0); b[m.from] = 0; if (jump) b[(m.from + m.to) / 2] = 0
      const st = { b, quiet: jump || man ? 0 : s.quiet + 1 }
      if (jump && !crowned && hops(b, m.to, me, true).length) return { st: { ...st, on: m.to }, more: true }
      return { st, over: !b.some((_, i) => checkerMoves(st, i, 1 - me).length) ? me : st.quiet >= 50 ? -1 : undefined }
    },
  }

  // ------------------------------------------------ Reversi and five in a row. 0 empty, 1 = player 0, 2 = player 1
  const WAYS = ST.concat(DG)
  function flips(b, sq, me) {
    if (b[sq]) return []
    const o = []
    for (const [x, y] of WAYS) {
      const l = []; let f = (sq & 7) + x, r = (sq >> 3) + y
      for (; f >= 0 && r >= 0 && f < 8 && r < 8 && b[r * 8 + f] === 2 - me; f += x, r += y) l.push(r * 8 + f)
      if (l.length && f >= 0 && r >= 0 && f < 8 && r < 8 && b[r * 8 + f] === me + 1) o.push(...l)
    }
    return o
  }
  const canPlay = (b, me) => b.some((_, i) => flips(b, i, me).length > 0)
  const reversi = {
    ...one, flips, init: () => { const b = Array(64).fill(0); b[27] = b[36] = 2; b[28] = b[35] = 1; return { b } },
    pack: s => pk(s.b, 3, 3), unpack: t => t.length === 22 ? { b: up(t, 3, 3, 64) } : null, score: s => [1, 2].map(p => s.b.filter(v => v === p).length),
    move(s, sq, me) {
      const l = s.b[sq] === undefined ? [] : flips(s.b, sq, me); if (!l.length) return null
      const b = [...s.b]; [sq, ...l].forEach(i => { b[i] = me + 1 }); const st = { b }
      // Someone who can't move is skipped
      if (canPlay(b, 1 - me)) return { st }
      return canPlay(b, me) ? { st, more: true } : { st, over: most(...reversi.score(st)) }
    },
  }
  const SIDE = 13
  function five(b, sq) {
    const f = sq % SIDE, r = Math.floor(sq / SIDE), v = b[sq], run = (x, y) => { const l = []; for (let i = 1; i < 5; i++) { const a = f + x * i, c = r + y * i; if (a < 0 || c < 0 || a >= SIDE || c >= SIDE || b[c * SIDE + a] !== v) break; l.push(c * SIDE + a) } return l }
    for (const [x, y] of [[1, 0], [0, 1], [1, 1], [1, -1]]) { const l = [sq, ...run(x, y), ...run(-x, -y)]; if (l.length >= 5) return l }
    return null
  }
  const gomoku = {
    ...two, SIDE, five, init: () => ({ b: Array(SIDE * SIDE).fill(0) }), pack: s => pk(s.b, 3, 3), unpack: t => t.length === 57 ? { b: up(t, 3, 3, SIDE * SIDE) } : null,
    move(s, sq, me) { if (s.b[sq] !== 0) return null; const b = [...s.b]; b[sq] = me + 1; return { st: { b }, over: five(b, sq) ? me : b.every(v => v) ? -1 : undefined } },
  }

  // ------------------------------------------------ Mancala. 0-5 = player 0's cups, 6 their store, 7-12 player 1's, 13 theirs
  const mancala = {
    ...one, init: () => ({ p: Array.from({ length: 14 }, (_, i) => i % 7 === 6 ? 0 : 4) }), pack: s => s.p.map(c1).join(''), unpack: t => t.length === 14 && [...t].reduce((n, c) => n + n1(c), 0) === 48 ? { p: [...t].map(n1) } : null, score: s => [s.p[6], s.p[13]],
    /** Where each stone lands, in order. */
    path(s, pit, me) { const o = []; let i = pit; for (let n = s.p[pit]; n > 0; n--) { i = (i + 1) % 14; if (i === (me ? 6 : 13)) i = (i + 1) % 14; o.push(i) } return o },
    move(s, pit, me) {
      if (!(pit >= me * 7 && pit < me * 7 + 6) || !s.p[pit]) return null
      const p = [...s.p], l = mancala.path(s, pit, me), end = l[l.length - 1], store = me * 7 + 6; p[pit] = 0; l.forEach(i => { p[i]++ })
      // The last stone in your own empty cup takes what's across from it
      const took = end !== store && end >= me * 7 && end < store && p[end] === 1 && p[12 - end] > 0
      if (took) { p[store] += p[12 - end] + 1; p[end] = p[12 - end] = 0 }
      const side = k => p.slice(k * 7, k * 7 + 6).reduce((a, b) => a + b, 0)
      if (!side(0) || !side(1)) { for (const k of [0, 1]) { p[k * 7 + 6] += side(k); for (let i = 0; i < 6; i++) p[k * 7 + i] = 0 } return { st: { p }, over: most(p[6], p[13]), took } }
      return { st: { p }, more: end === store, took }
    },
  }

  // ------------------------------------------------ Dots and boxes: 5 x 5. Lines 0-29 go across, 30-59 up
  const N5 = 5, lineOf = (x, y, upright) => upright ? 30 + y * 6 + x : y * 5 + x
  const around = i => { const x = i % 5, y = Math.floor(i / 5); return [lineOf(x, y), lineOf(x, y + 1), lineOf(x, y, 1), lineOf(x + 1, y, 1)] }
  const dots = {
    ...one, N: N5, lineOf, around, init: () => ({ l: Array(60).fill(0), o: Array(25).fill(0) }), pack: s => pk(s.l, 2, 6) + pk(s.o, 3, 3), score: s => [1, 2].map(p => s.o.filter(v => v === p).length),
    unpack: t => { if (t.length !== 19) return null; const s = { l: up(t.slice(0, 10), 2, 6, 60), o: up(t.slice(10), 3, 3, 25) }; return s.o.every((v, i) => !!v === around(i).every(k => s.l[k])) ? s : null },
    move(s, k, me) {
      if (s.l[k] !== 0) return null
      const l = [...s.l], o = [...s.o]; l[k] = 1; let got = 0; for (let i = 0; i < 25; i++) if (!o[i] && around(i).every(j => l[j])) { o[i] = me + 1; got++ }
      const st = { l, o }; return o.every(v => v) ? { st, over: most(...dots.score(st)) } : { st, more: got > 0 }
    },
  }

  // ------------------------------------------------ Filler: 7 x 8, six colors. Player 0 starts bottom left, player 1 top right
  const FW = 7, FH = 8, home = me => me ? FW * FH - 1 : 0
  const beside = i => { const x = i % FW, o = []; if (x) o.push(i - 1); if (x < FW - 1) o.push(i + 1); if (i >= FW) o.push(i - FW); if (i < FW * (FH - 1)) o.push(i + FW); return o }
  function land(b, me) { const got = new Set([home(me)]), q = [home(me)]; while (q.length) for (const j of beside(q.pop())) if (!got.has(j) && b[j] === b[home(me)]) { got.add(j); q.push(j) } return got }
  const filler = {
    ...one, W: FW, H: FH, land, home, beside, score: s => [0, 1].map(p => land(s.b, p).size),
    init(rnd) { const b = []; for (let i = 0; i < FW * FH; i++) { let c; do c = Math.floor(rnd() * 6); while ((i % FW && b[i - 1] === c) || b[i - FW] === c || (i === FW * FH - 1 && b[0] === c)); b.push(c) } return { b } },
    pack: s => pk(s.b, 6, 2), unpack: t => { const b = up(t, 6, 2, 56); return t.length === 28 && b[0] !== b[55] ? { b } : null },
    move(s, c, me) {
      if (!(c >= 0 && c < 6) || c === s.b[home(0)] || c === s.b[home(1)]) return null
      const b = [...s.b]; land(b, me).forEach(i => { b[i] = c }); const st = { b }, n = filler.score(st); return { st, over: n[0] + n[1] === 56 ? most(...n) : undefined }
    },
  }

  // ------------------------------------------------ Sea battle: 10 x 10. The first turn only hides ships; a hit shoots again
  const FLEET = [4, 3, 3, 2, 2, 2], spots = (i, v) => Array.from({ length: FLEET[i] }, (_, k) => (v >> 1) + (v & 1 ? 10 * k : k))
  const fits = l => { const used = new Set(); return Array.isArray(l) && l.length === 6 && l.every((v, i) => { const p = v >> 1; if (!(v >= 0 && v < 200) || (v & 1 ? Math.floor(p / 10) : p % 10) + FLEET[i] > 10) return false; return spots(i, v).every(s => !used.has(s) && used.add(s)) }) }
  const pf = l => l ? l.map(c2).join('') : '_'.repeat(12), uf = t => t === '_'.repeat(12) ? null : cut(t, 2).map(n2)
  const sea = {
    FLEET, spots, fits, score: s => [1, 0].map(k => s.f[k] ? FLEET.filter((_, i) => spots(i, s.f[k][i]).every(p => s.h[1 - k][p])).length : 0),
    random(rnd) { for (; ;) { const l = FLEET.map(() => Math.floor(rnd() * 200)); if (fits(l)) return l } },
    /** f = both fleets, h[p] = where player p has shot */
    init: () => ({ f: [null, null], h: [Array(100).fill(0), Array(100).fill(0)] }), pack: s => pf(s.f[0]) + pf(s.f[1]) + pk(s.h[0], 2, 6) + pk(s.h[1], 2, 6),
    unpack: t => { if (t.length !== 58) return null; const f = [uf(t.slice(0, 12)), uf(t.slice(12, 24))]; return f.every(l => !l || fits(l)) ? { f, h: [up(t.slice(24, 41), 2, 6, 100), up(t.slice(41), 2, 6, 100)] } : null },
    mp: l => l.map(m => m.f ? 'P' + pf(m.f) : c2(m.at)).join(''), mu: t => { const o = []; if (t[0] === 'P') { o.push({ f: uf(t.slice(1, 13)) }); t = t.slice(13) } if (t.length % 2) return null; cut(t, 2).forEach(x => o.push({ at: n2(x) })); return o },
    move(s, m, me) {
      if (m.f) { if (s.f[me] || !fits(m.f)) return null; const f = [...s.f]; f[me] = m.f; return { st: { f, h: s.h }, more: !!f[1 - me] } }
      if (!s.f[me] || !s.f[1 - me] || s.h[me][m.at] !== 0) return null
      const h = s.h.map(x => [...x]); h[me][m.at] = 1; const st = { f: s.f, h }, ship = FLEET.findIndex((_, i) => spots(i, s.f[1 - me][i]).includes(m.at))
      const sunk = ship >= 0 && spots(ship, s.f[1 - me][ship]).every(p => h[me][p])
      return sea.score(st)[me] === 6 ? { st, over: me, hit: true, sunk } : { st, more: ship >= 0, hit: ship >= 0, sunk }
    },
  }

  // ------------------------------------------------ Pool. The table is 1 wide and 2 long; ball 0 = white, 1-7 solids, 8, 9-15 stripes
  const BR = 0.031, PR = 0.064, POCKETS = [[0, 0], [1, 0], [-0.012, 1], [1.012, 1], [0, 2], [1, 2]], T = 1 / 240
  const near2 = (ax, ay, bx, by) => (ax - bx) * (ax - bx) + (ay - by) * (ay - by)
  const real = p => p && { x: p[0] / Q, y: p[1] / Q * 2, vx: 0, vy: 0 }, quant = b => b && [Math.round(Math.max(0, Math.min(1, b.x)) * Q), Math.round(Math.max(0, Math.min(1, b.y / 2)) * Q)]
  /** Bounces two round things of the same weight off each other. True if they really hit. */
  function knock(a, b, size, bounce) {
    const dx = b.x - a.x, dy = b.y - a.y, d2 = dx * dx + dy * dy
    if (d2 >= size * size || d2 === 0) return false
    const d = Math.sqrt(d2), nx = dx / d, ny = dy / d, gap = (size - d) / 2; a.x -= nx * gap; a.y -= ny * gap; b.x += nx * gap; b.y += ny * gap
    const v = (a.vx - b.vx) * nx + (a.vy - b.vy) * ny; if (v <= 0) return false
    const j = v * (1 + bounce) / 2; a.vx -= j * nx; a.vy -= j * ny; b.vx += j * nx; b.vy += j * ny
    return v
  }
  const slow = (b, drop, drag) => { const v = Math.sqrt(b.vx * b.vx + b.vy * b.vy), n = v - drop * T - v * drag * T; if (n <= 0) b.vx = b.vy = 0; else { b.vx *= n / v; b.vy *= n / v } }
  /** Plays a shot out. [see](balls, events) is called 60 times a second of table time. */
  function roll(st, m, see) {
    const b = st.b.map(real), [dx, dy] = way(m), v = 0.25 + m.p / Q * 4.1, pots = []; let first = 0, ev = []
    if (m.c) b[0] = real(m.c)
    b[0].vx = dx * v; b[0].vy = dy * v
    for (let i = 0; i < 4800; i++) {
      let any = false
      for (let k = 0; k < 16; k++) {
        const a = b[k]; if (!a || (a.vx === 0 && a.vy === 0)) continue
        any = true; a.x += a.vx * T; a.y += a.vy * T; slow(a, 0.3, 0.32)
        if (POCKETS.some(p => near2(a.x, a.y, p[0], p[1]) < PR * PR)) { pots.push(k); ev.push(['pot', k, a.x, a.y, Math.sqrt(a.vx * a.vx + a.vy * a.vy)]); b[k] = null; continue }
        if (a.x < BR && a.vx < 0) { a.x = BR; a.vx *= -0.78; ev.push(['rail', k]) } else if (a.x > 1 - BR && a.vx > 0) { a.x = 1 - BR; a.vx *= -0.78; ev.push(['rail', k]) }
        if (a.y < BR && a.vy < 0) { a.y = BR; a.vy *= -0.78; ev.push(['rail', k]) } else if (a.y > 2 - BR && a.vy > 0) { a.y = 2 - BR; a.vy *= -0.78; ev.push(['rail', k]) }
      }
      if (!any) break
      for (let k = 0; k < 16; k++) if (b[k]) for (let j = k + 1; j < 16; j++) if (b[j]) { const h = knock(b[k], b[j], BR * 2, 0.94); if (h) { if (k === 0 && !first) first = j; ev.push(['hit', h]) } }
      if (see && i % 4 === 0) { see(b, ev); ev = [] }
    }
    if (see) see(b, ev)
    return { b: b.map(quant), pots, first }
  }
  const SPOT = [0.5, 0.52], kind = i => i === 0 || i === 8 ? 0 : i < 8 ? 1 : 2
  const clear = (b, x, y, but) => x >= BR && x <= 1 - BR && y >= BR && y <= 2 - BR && b.every((p, i) => !p || i === but || near2(p[0] / Q, p[1] / Q * 2, x, y) >= BR * BR * 3.98)
  const pool = {
    BR, PR, POCKETS, Q, roll, kind, way, shot, clear: (st, x, y) => clear(st.b, x, y, 0),
    init(rnd) {
      const order = [1, 9, 2, 10, 8, 3, 11, 4, 12, 5, 13, 6, 14, 7, 15]
      for (let i = 14; i > 0; i--) { const j = Math.floor(rnd() * (i + 1)); if (i !== 4 && j !== 4) [order[i], order[j]] = [order[j], order[i]] }
      const b = Array(16).fill(null); b[0] = quant({ x: 0.5, y: 1.5 }); let n = 0
      for (let r = 0; r < 5; r++) for (let k = 0; k <= r; k++) b[order[n++]] = quant({ x: 0.5 + (k - r / 2) * BR * 2.02, y: SPOT[1] - r * BR * 1.76 })
      return { b, g: 0, hand: 0 }
    },
    /** g = which balls player 0 has (0 = not decided, 1 solids, 2 stripes); hand = the white ball can be put anywhere */
    pack: s => s.b.map(p => p ? c2(p[0]) + c2(p[1]) : '____').join('') + c1(s.g + 3 * s.hand),
    unpack: t => { if (t.length !== 65) return null; const f = n1(t[64]), b = cut(t.slice(0, 64), 4).map(x => x === '____' ? null : [n2(x), n2(x.slice(2))]); return f < 6 && b[8] && b.every(p => !p || (okQ(p[0]) && okQ(p[1]))) && (b[0] || f > 2) ? { b, g: f % 3, hand: f > 2 ? 1 : 0 } : null },
    ...fixed(10, { p: m => c2(m.a) + c2(m.b) + c2(m.p) + (m.c ? c2(m.c[0]) + c2(m.c[1]) : '____'), u: t => ({ a: n2(t), b: n2(t.slice(2)), p: n2(t.slice(4)), c: t.slice(6) === '____' ? null : [n2(t.slice(6)), n2(t.slice(8))] }) }),
    group: (s, me) => s.g ? (me ? 3 - s.g : s.g) : 0,
    left: (s, me) => { const g = pool.group(s, me); return s.b.filter((p, i) => p && kind(i) === g).length },
    move(s, m, me) {
      if (!okShot(m) || (!m.c && !s.b[0]) || (m.c && (!s.hand || !okQ(m.c[0]) || !okQ(m.c[1]) || !clear(s.b, m.c[0] / Q, m.c[1] / Q * 2, 0)))) return null
      const g = pool.group(s, me), last = g > 0 && pool.left(s, me) === 0, r = roll(s, m), b = r.b, scratch = r.pots.includes(0), eight = r.pots.includes(8)
      const wrong = !r.first ? 'No ball hit' : g ? (last ? r.first !== 8 : kind(r.first) !== g) && 'Wrong ball first' : r.first === 8 && 'Wrong ball first'
      const foul = scratch ? 'White ball went in' : wrong || '', balls = r.pots.filter(i => i && i !== 8)
      if (eight && g) return { st: { b, g: s.g, hand: 0 }, over: last && !foul ? me : 1 - me, foul, pots: r.pots }
      if (eight) { let y = SPOT[1]; while (!clear(b, SPOT[0], y, 8) && y < 1.9) y += 0.01; b[8] = quant({ x: SPOT[0], y }) }
      let ng = s.g; if (!g && balls.length && !foul) ng = me ? 3 - kind(balls[0]) : kind(balls[0])
      const st = { b, g: ng, hand: foul ? 1 : 0 }, mine = pool.group(st, me)
      return { st, more: !foul && balls.some(i => kind(i) === mine), foul, pots: r.pots, took: ng !== s.g }
    },
  }

  // ------------------------------------------------ Mini golf: three holes each, fewest strokes wins
  const box = (x0, y0, x1, y1) => [[x0, y0], [x1, y0], [x1, y1], [x0, y1]]
  const HOLES = [
    { w: [box(-1.5, 0, 1.5, 9), box(-0.5, 4.2, 0.5, 4.8)], s: [0, 1], c: [0, 7.9] },
    { w: [[[-2.5, 0], [0, 0], [0, 5.4], [2.5, 5.4], [2.5, 8.2], [-1.7, 8.2], [-2.5, 7.4]]], s: [-1.25, 1], c: [1.6, 6.8] },
    { w: [box(-2, 0, 2, 9), box(-2, 2.9, 0.6, 3.4), box(-0.6, 5.7, 2, 6.2)], s: [-1, 1], c: [1.1, 7.8] },
    { w: [[[-1.2, 0], [1.2, 0], [1.2, 3], [2.4, 4.4], [2.4, 6.6], [1.2, 8], [1.2, 9.4], [-1.2, 9.4], [-1.2, 8], [-2.4, 6.6], [-2.4, 4.4], [-1.2, 3]], [[0, 4.4], [1.1, 5.5], [0, 6.6], [-1.1, 5.5]]], s: [0, 1], c: [0, 8.5] },
    { w: [box(-2, 0, 2, 9), box(-1.1, 3, -0.5, 3.6), box(0.5, 3, 1.1, 3.6), box(-0.3, 4.6, 0.3, 5.2), box(-1.3, 5.9, -0.7, 6.5), box(0.7, 5.9, 1.3, 6.5)], s: [0, 1], c: [0, 7.8] },
    { w: [[[-2.4, 0], [-0.4, 0], [-0.4, 6], [0.4, 6], [0.4, 0], [2.4, 0], [2.4, 7], [1.4, 8.2], [-1.4, 8.2], [-2.4, 7]]], s: [-1.4, 1], c: [1.4, 1.2] },
    { w: [box(-1.8, 0, 1.8, 9.2), box(-1.8, 4.3, -0.45, 4.8), box(0.45, 4.3, 1.8, 4.8)], sand: [-1.8, 5.8, 1.8, 6.9], s: [0.9, 1], c: [-0.8, 8.2] },
    { w: [[[-2.2, 0], [2.2, 0], [2.2, 9], [-2.2, 9]], [[-2.2, 3.4], [0.9, 4.6], [0.9, 5.1], [-2.2, 3.9]]], sand: [-2.2, 5.4, -0.4, 7], s: [-1.2, 1], c: [-1.2, 8] },
  ]
  const GR = 0.15, CUP = 0.25, LIMIT = 8, WALLS = HOLES.map(h => h.w.flatMap(l => l.map((p, i) => [p, l[(i + 1) % l.length]])))
  function putt(h, from, m, see) {
    const [dx, dy] = way(m), v = 0.5 + m.p / Q * 13, b = { x: from[0], y: from[1], vx: dx * v, vy: dy * v }, [cx, cy] = HOLES[h].c, sand = HOLES[h].sand
    for (let i = 0; i < 2400; i++) {
      b.x += b.vx * T; b.y += b.vy * T; let bump = false
      slow(b, sand && b.x > sand[0] && b.x < sand[2] && b.y > sand[1] && b.y < sand[3] ? 14 : 2.1, 0.35)
      for (const [p, q] of WALLS[h]) {
        const ex = q[0] - p[0], ey = q[1] - p[1]; let t = ((b.x - p[0]) * ex + (b.y - p[1]) * ey) / (ex * ex + ey * ey); t = t < 0 ? 0 : t > 1 ? 1 : t
        const nx = b.x - p[0] - ex * t, ny = b.y - p[1] - ey * t, d2 = nx * nx + ny * ny; if (d2 >= GR * GR || d2 === 0) continue
        const d = Math.sqrt(d2), ux = nx / d, uy = ny / d, into = b.vx * ux + b.vy * uy; b.x = p[0] + ex * t + ux * GR; b.y = p[1] + ey * t + uy * GR
        if (into < 0) { b.vx -= 1.72 * into * ux; b.vy -= 1.72 * into * uy; bump = true }
      }
      const d2 = near2(b.x, b.y, cx, cy), v2 = b.vx * b.vx + b.vy * b.vy
      if (d2 < CUP * CUP) { if (v2 < 30) { if (see) see(cx, cy, bump, true); return { at: [cx, cy], in: true } } }
      // Close by, the ground leans a little toward the cup
      else if (d2 < 0.3 && v2 < 9) { const d = Math.sqrt(d2); b.vx += (cx - b.x) / d * 3 * T; b.vy += (cy - b.y) / d * 3 * T }
      if (see && (i % 4 === 0 || bump)) see(b.x, b.y, bump, false)
      if (b.vx === 0 && b.vy === 0) break
    }
    return { at: [b.x, b.y], in: false }
  }
  const golf = {
    ...shots, HOLES, GR, CUP, LIMIT, putt, shot, way,
    /** h = the three holes, t = strokes so far, k = turns done; at and n = this turn's ball and strokes */
    init(rnd) { const l = HOLES.map((_, i) => i); for (let i = 7; i > 0; i--) { const j = Math.floor(rnd() * (i + 1));[l[i], l[j]] = [l[j], l[i]] } return { h: l.slice(0, 3), t: [0, 0], k: 0 } },
    pack: s => s.h.map(c1).join('') + s.t.map(c1).join('') + c1(s.k), unpack: t => { const l = [...t].map(n1); return l.length === 6 && l.slice(0, 3).every(n => n < 8) && l[5] < 6 ? { h: l.slice(0, 3), t: l.slice(3, 5), k: l[5] } : null },
    hole: s => s.h[Math.min(2, s.k >> 1)], ball: s => s.at || HOLES[golf.hole(s)].s, score: s => s.t,
    move(s, m, me) {
      if (!okShot(m)) return null
      const r = putt(golf.hole(s), golf.ball(s), m), n = (s.n || 0) + 1
      if (!r.in && n < LIMIT) return { st: { ...s, at: r.at, n }, more: true }
      const t = [...s.t]; t[me] += r.in ? n : LIMIT + 1; const st = { h: s.h, t, k: s.k + 1 }
      return { st, in: r.in, n, over: st.k === 6 ? most(-t[0], -t[1]) : undefined }
    },
  }

  // ------------------------------------------------ Knockout: four penguins each on a sheet of ice that melts
  const KR = 0.1, ice = k => Math.max(0.5, 1 - 0.05 * Math.floor(k / 4))
  const kq = b => b && [Math.round((Math.max(-1, Math.min(1, b.x)) + 1) * 2000), Math.round((Math.max(-1, Math.min(1, b.y)) + 1) * 2000)], kr = p => p && { x: p[0] / 2000 - 1, y: p[1] / 2000 - 1, vx: 0, vy: 0 }
  function slide(st, m, see) {
    const b = st.b.map(kr), [dx, dy] = way(m), v = 0.2 + m.p / Q * 2.5, r = ice(st.k); let ev = []; const fell = []
    b[m.i].vx = dx * v; b[m.i].vy = dy * v
    for (let i = 0; i < 2400; i++) {
      let any = false
      b.forEach((a, k) => { if (!a) return; if (a.vx || a.vy) { any = true; a.x += a.vx * T; a.y += a.vy * T; slow(a, 0.5, 0.25) } if (a.x * a.x + a.y * a.y > r * r) { ev.push(['fall', k, a.x, a.y, a.vx, a.vy]); fell.push(k); b[k] = null } })
      if (!any) break
      for (let k = 0; k < 8; k++) if (b[k]) for (let j = k + 1; j < 8; j++) if (b[j]) { const h = knock(b[k], b[j], KR * 2, 0.92); if (h) ev.push(['hit', h]) }
      if (see && i % 4 === 0) { see(b, ev); ev = [] }
    }
    if (see) see(b, ev)
    return { b: b.map(kq), fell }
  }
  const knockout = {
    KR, ice, slide, shot, way, at: kr, score: s => [0, 1].map(p => s.b.filter((v, i) => v && i >> 2 === p).length),
    init: () => ({ b: [-0.54, -0.18, 0.18, 0.54].map(x => kq({ x, y: -0.5 })).concat([0.54, 0.18, -0.18, -0.54].map(x => kq({ x, y: 0.5 }))), k: 0 }),
    pack: s => s.b.map(p => p ? c2(p[0]) + c2(p[1]) : '____').join('') + c2(s.k), unpack: t => { if (t.length !== 34) return null; const b = cut(t.slice(0, 32), 4).map(x => x === '____' ? null : [n2(x), n2(x.slice(2))]); return b.every(p => !p || (okQ(p[0]) && okQ(p[1]))) ? { b, k: n2(t.slice(32)) } : null },
    ...fixed(7, { p: m => c1(m.i) + c2(m.a) + c2(m.b) + c2(m.p), u: t => ({ i: n1(t[0]), a: n2(t.slice(1)), b: n2(t.slice(3)), p: n2(t.slice(5)) }) }),
    move(s, m, me) {
      if (!okShot(m) || !(m.i >= 0 && m.i < 8) || m.i >> 2 !== me || !s.b[m.i]) return null
      const r = slide(s, m), k = s.k + 1, R = ice(k); const b = r.b.map(p => { const a = kr(p); return a && a.x * a.x + a.y * a.y <= R * R ? p : null }), st = { b, k }, n = knockout.score(st)
      return { st, fell: r.fell, over: !n[0] && !n[1] ? -1 : !n[0] ? 1 : !n[1] ? 0 : undefined }
    },
  }

  // ------------------------------------------------ Archery: three rounds of three arrows, the same wind for both
  const archery = {
    ...fixed(4, { p: m => c2(m.x) + c2(m.y), u: t => ({ x: n2(t), y: n2(t.slice(2)) }) }), Q,
    init: rnd => ({ seed: Math.floor(rnd() * 4000), t: [0, 0], k: 0 }), pack: s => c2(s.seed) + s.t.map(c2).join('') + c1(s.k), unpack: t => { const s = t.length === 7 && { seed: n2(t), t: [n2(t.slice(2)), n2(t.slice(4))], k: n1(t[6]) }; return s && s.k < 6 && s.t.every(n => n <= 90) ? s : null }, score: s => s.t,
    wind(s) { const r = rng(s.seed * 7 + (s.k >> 1)); r(); const n = Math.round((0.25 + r() * 0.75) * (4 + 2 * (s.k >> 1))); return r() < 0.5 ? -n : n },
    pos: m => ({ x: (m.x / Q - 0.5) * 3, y: (m.y / Q - 0.5) * 3 }), aim: (x, y) => { const f = v => Math.round((Math.max(-1.5, Math.min(1.5, v)) / 3 + 0.5) * Q); return { x: f(x), y: f(y) } },
    points(m) { const p = archery.pos(m), d = Math.sqrt(p.x * p.x + p.y * p.y); return d >= 1 ? 0 : 10 - Math.floor(d * 10) },
    move(s, m, me) {
      if (!okQ(m.x) || !okQ(m.y)) return null
      const t = [...s.t]; t[me] += archery.points(m); const n = (s.n || 0) + 1
      return n < 3 ? { st: { ...s, t, n }, more: true } : { st: { seed: s.seed, t, k: s.k + 1 }, over: s.k === 5 ? most(...t) : undefined }
    },
  }

  // ------------------------------------------------ One go each, most points wins: basketball and anagrams
  const solo = {
    ...two, pack: s => (s.l || '') + (s.r.length ? c2(s.r[0]) : ''), score: s => s.r,
    move(s, n, me) { if (!(n >= 0 && n < 4096) || s.r.length !== me) return null; const st = { ...s, r: [...s.r, n] }; return { st, over: me ? most(...st.r) : undefined } },
  }
  const hoops = { ...solo, init: () => ({ r: [] }), unpack: t => t === '' ? { r: [] } : t.length === 2 ? { r: [n2(t)] } : null }
  const SIX = 'planet stream garden silver friend castle orange master listen danger winter temple bridge insert parent desert camera flower monster'.split(' ').filter(w => w.length === 6).concat('singer rescue nature ranges trades stored lasted mental claims detail coasts retail sister cheats rather tables spread hinges pirate throne basket magnet carpet racing lounge rental season stable tender reason'.split(' '))
  const anagrams = {
    ...solo, points: w => [0, 0, 0, 1, 4, 12, 20][w.length] || 0, SIX,
    init(rnd) { const w = SIX[Math.floor(rnd() * SIX.length)]; let l; do { l = [...w]; for (let i = 5; i > 0; i--) { const j = Math.floor(rnd() * (i + 1));[l[i], l[j]] = [l[j], l[i]] } } while (l.join('') === w); return { l: l.join(''), r: [] } },
    unpack: t => /^[a-z]{6}$/.test(t.slice(0, 6)) && (t.length === 6 || t.length === 8) ? { l: t.slice(0, 6), r: t.length === 8 ? [n2(t.slice(6))] : [] } : null,
    fits: (l, w) => { const h = [...l]; return [...w].every(c => { const i = h.indexOf(c); if (i < 0) return false; h.splice(i, 1); return true }) },
  }

  const R = { b: pool, g: golf, h: hoops, a: archery, s: sea, k: knockout, c: chess, x: checkers, r: reversi, m: mancala, o: dots, i: gomoku, l: filler, n: anagrams }
  const NAMES = { b: ['Pool', '🎱'], g: ['Mini golf', '⛳'], h: ['Basketball', '🏀'], a: ['Archery', '🏹'], s: ['Sea battle', '🚢'], k: ['Knockout', '🐧'], c: ['Chess', '♟️'], x: ['Checkers', '🏁'], r: ['Reversi', '⚫'], m: ['Mancala', '🫘'], o: ['Dots and boxes', '🟦'], i: ['Five in a row', '⚪'], l: ['Filler', '🎨'], n: ['Anagrams', '🔠'] }

  /** Plays [moves] from [st]. Null when one isn't allowed, or the turn goes on after it ended, or stops too early. */
  function run(g, st, moves, me) {
    let r = null
    for (const m of moves) { if (r && (!r.more || r.over !== undefined)) return null; r = R[g].move(r ? r.st : st, m, me); if (!r) return null }
    return r && (r.over !== undefined || !r.more) ? r : null
  }
  const W = { '-1': 't', 0: 'a', 1: 'b' }
  const api = {
    R, NAMES, run, rng,
    create: (g, seed) => ({ st: R[g].init(rng(seed === undefined ? Math.floor(Math.random() * 1e9) : seed)) }),
    play(s, moves) { if (s.w && s.w !== '-') return null; const r = run(s.g, s.st, moves, s.turn % 2); return r && { g: s.g, id: s.id, turn: s.turn + 1, before: s.st, moves, st: r.st, w: r.over === undefined ? '-' : W[r.over] } },
    body: s => `${s.w}.${R[s.g].pack(s.before)}.${R[s.g].mp(s.moves)}`,
    read(s, p) {
      if (p.length !== 3 || !/^[-abt]$/.test(p[0]) || !/^[A-Za-z0-9_-]{0,90}$/.test(p[1]) || !/^[A-Za-z0-9_-]{1,200}$/.test(p[2])) return null
      const before = R[s.g].unpack(p[1]), moves = before && R[s.g].mu(p[2]); if (!moves || !moves.length) return null
      const n = api.play({ g: s.g, id: s.id, turn: s.turn - 1, st: before }, moves)
      // It has to say the same when written out again, so there's only one way to write a turn
      return n && api.body(n) === p.join('.') ? n : null
    },
    status: s => s.turn && s.w !== '-' ? { over: true, winner: s.w === 't' ? -1 : s.w === 'a' ? 0 : 1 } : { over: false },
  }
  if (typeof module !== 'undefined') module.exports = api
  else root.More = api
})(typeof window === 'undefined' ? globalThis : window)
