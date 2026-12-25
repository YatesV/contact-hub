// node docs/play/test.mjs — rules and link format. Also writes the samples the Android tests read.
import assert from 'node:assert/strict'
import { createRequire } from 'node:module'
import { readFileSync, writeFileSync } from 'node:fs'
const C = createRequire(import.meta.url)('./core.js')
const here = new URL('.', import.meta.url)
const samples = []
const sample = s => { const code = C.encode(s), st = C.status(s); assert.deepEqual(C.decode(code), s, code); samples.push([code, st.over ? st.winner : 'open'].join(' ')); return s }

// Four in a row, played at random to the end
for (let n = 0; n < 200; n++) {
  let s = C.create('f')
  while (!C.status(s).over) { const next = C.play.f(s, Math.floor(Math.random() * 7)); if (next) s = next; if (n < 3) s.turn && sample(s) }
  assert.deepEqual(C.decode(C.encode(s)), s)
  assert.equal(C.play.f(s, 0), null, 'no playing on after the end')
}
assert.equal(C.status({ g: 'f', turn: 7, moves: '0101010' }).winner, 0)
// Darts
const at = (x, y) => C.dartScore(C.dartAt(x, y)).points
assert.equal(at(0, 0), 50); assert.equal(at(0.08, 0), 25); assert.equal(at(0, -0.61), 60); assert.equal(at(0, -0.96), 40)
assert.equal(at(0, 0.8), 3); assert.equal(at(0.8, 0), 6); assert.equal(at(-0.8, 0), 11); assert.equal(at(1.2, 1.2), 0)
assert.deepEqual(C.dartsLeft(20, [C.dartAt(0, -0.61)]), { left: 20, bust: true })
for (let n = 0; n < 60; n++) {
  let s = C.create('d'), i = 0
  while (!C.status(s).over && i++ < 190) { const darts = []; for (let k = 0; k < 3; k++) { darts.push(C.dartAt(Math.random() * 1.6 - 0.8, Math.random() * 1.6 - 0.8)); const l = C.dartsLeft(s.left[s.turn % 2], darts); if (l.bust || !l.left) break } s = C.play.d(s, darts); n < 2 ? sample(s) : assert.deepEqual(C.decode(C.encode(s)), s) }
}
// Cup pong: a throw always lands the same, straight shots go in, and turns end
const perfect = i => C.shotFrom(C.CUPS[i].x / 1.05, (C.CUPS[i].z - 0.2) / 1.05)
for (let i = 0; i < 6; i++) { const s = perfect(i); assert.equal(C.throwBall(s, 63).hit, i, 'cup ' + i); assert.deepEqual(C.throwBall(s, 63), C.throwBall(s, 63)); assert.notEqual(C.throwBall(s, 63 & ~(1 << i)).hit, i) }
let sink = 0
for (let n = 0; n < 60; n++) {
  let s = C.create('p'), i = 0
  while (!C.status(s).over && i++ < 150) {
    const shots = []; let cups = s.cups[1 - s.turn % 2]
    while (cups && C.moreShots(shots)) { const t = C.shotFrom(Math.random() * 2 - 1, 6.5 + Math.random() * 2.2); t.hit = C.throwBall(t, cups).hit; if (t.hit >= 0) { cups &= ~(1 << t.hit); sink++ } shots.push(t) }
    s = C.play.p(s, shots); n < 2 ? sample(s) : assert.deepEqual(C.decode(C.encode(s)), s)
  }
}
assert.ok(sink > 100)
// Word hunt
const words = readFileSync(new URL('words.txt', here), 'utf8').trim().split('\n')
assert.deepEqual([...words].sort(), words)
let boards = 0
for (let seed = 1; seed < 40; seed++) { const cells = C.letters(seed); assert.equal(cells.length, 16); const f = C.solve(cells, words); if (f.size >= 60) boards++; for (const w of f) assert.ok(w.length >= 3 && words.includes(w)) }
assert.ok(boards > 8, 'enough good boards: ' + boards)
let w = C.play.w(C.create('w', 12), { score: 1200, words: 5, best: 'stone' }); sample(w)
sample(C.play.w(w, { score: 900, words: 4, best: 'tone' })); sample(C.play.w(w, { score: 1200, words: 0, best: '' }))
// The other fourteen: chess against the known number of positions, then every game played at random to the end
const M = createRequire(import.meta.url)('./more.js'), names = Object.keys(M.R)
{ const c = M.R.c, count = (s, me, d) => { if (!d) return 1; let n = 0; for (let i = 0; i < 64; i++) for (const to of c.moves(s, i, me)) n += count(c.move(s, { from: i, to }, me).st, 1 - me, d - 1); return n }; assert.deepEqual([1, 2, 3].map(d => count(c.init(), 0, d)), [20, 400, 8902])
  // Castling, taking in passing and a new queen
  const at = (fen, cas, ep) => ({ b: [...fen.split('/').reverse().join('').replace(/[1-8]/g, n => '.'.repeat(+n))], cas, ep, quiet: 0 })
  assert.equal([1, 2].reduce((n, d) => n + count(at('r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R', 15, 8), 0, d), 0), 48 + 2039)
  assert.equal(count(at('8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8', 0, 8), 0, 3), 2812) }
const rnd = M.rng(11), ri = n => Math.floor(rnd() * n), dir = () => { const a = rnd() * 6.283; return [Math.cos(a), Math.sin(a), 0.3 + rnd() * 0.7] }
const spot = (s, me, g) => { const l = []; for (let i = 0; i < 64; i++) M.R[g].moves(s, i, me).forEach(to => l.push({ from: i, to })); return l[ri(l.length)] }
const pick = { c: spot, x: spot, g: () => M.R.g.shot(...dir()), h: () => ri(60), n: () => ri(99), a: () => ({ x: 1300 + ri(1400), y: 1300 + ri(1400) }), s: (s, me) => s.f[me] ? { at: ri(100) } : { f: M.R.s.random(rnd) }, k: (s, me) => ({ i: me * 4 + ri(4), ...M.R.k.shot(...dir()) }), r: () => ri(64), m: (s, me) => me * 7 + ri(6), o: () => ri(60), i: () => ri(169), l: () => ri(6),
  b(s) { const m = M.R.b.shot(...dir()); m.c = null; while (s.hand && !m.c) { const x = ri(4001), y = ri(4001); if (M.R.b.clear(s, x / 4000, y / 2000)) m.c = [x, y] } return m } }
for (const g of names) for (let n = 0; n < (g === 'b' ? 3 : 8); n++) {
  let s = C.create(g, n * 31 + 2)
  while (!C.status(s).over && s.turn < 420) {
    const me = s.turn % 2, l = []; let st = s.st, r = null
    while (!r || (r.more && r.over === undefined)) { const m = pick[g](st, me, g), x = M.R[g].move(st, m, me); if (x) { r = x; st = x.st; l.push(m) } }
    if (l.length > 1) assert.equal(C.play[g](s, l.slice(0, -1)), null, g + ': stopping early')
    const was = s; s = C.play[g](s, l); assert.ok(C.later(was, C.decode(C.encode(s))) || !was.turn, g)
    if (n === 0 && s.turn < 5) sample(s); else assert.deepEqual(C.decode(C.encode(s)), s, g)
  }
  if (C.status(s).over) { assert.equal(C.play[g](s, s.moves), null, g + ': no playing on after the end'); if (n < 2) samples.push(C.encode(s) + ' ' + C.status(s).winner) } else assert.ok('bc'.includes(g), g + ' ends')
}
// Shots land the same every time, and nothing leaves the table
{ const p = M.R.b, s = p.init(M.rng(3)); const a = p.roll(s, p.shot(0.02, -1, 1)); assert.deepEqual(a, p.roll(s, p.shot(0.02, -1, 1))); assert.ok(a.first > 0); assert.equal(a.b.filter(Boolean).length + a.pots.length, 16) }
{ const g = M.R.g, best = g.HOLES.map((h, i) => { let n = 99; for (let k = 0; k < 6000 && n > 1; k++) { let at = h.s; for (let j = 1; j < Math.min(n, 5); j++) { const q = g.putt(i, at, g.shot(...dir())); if (q.in) { n = j; break } at = q.at } } return n }); assert.ok(best.every(n => n < 5), 'every hole can be done: ' + best) }
for (const w of M.R.n.SIX) assert.ok(w.length === 6 && words.includes(w), w)
// Moves that aren't allowed, or a winner that's wrong
{ const open = C.play.c(C.create('c', 1), [{ from: 12, to: 28 }]), code = C.encode(open).replace(/\.[^.]$/, ''); assert.ok(C.decode(C.sign(code))); for (const x of [code.replace('.-.', '.a.'), code.slice(0, -2) + 'MZ', code + 'Mc', code.replace('.1.-', '.2.-')]) assert.equal(C.decode(C.sign(x)), null, x) }
// Nonsense and cheating
const bad = ['', 'x', 'f1', 'f1.abcde.1', 'f1.abcde.2.3', 'f1.abcde.7.0000000', 'f1.abcde.8.01010102', 'f1.ABCDE.1.3', 'f1.abcde.1.9', 'f2.abcde.1.3', 'f1.abcde.1.3.4', 'd1.abcde.1.0.301.301.AAAA', 'd1.abcde.1.301.0.301.AAAA', 'd1.abcde.1.301.301.301.AAA',
  'p1.abcde.1.63.63.AAAA0', 'p1.abcde.1.0.62.AAAA0', 'p1.abcde.1.63.62.AAAA0AAAA0', 'p1.abcde.1.64.63.AAAA-', 'w1.abcde.1.5', 'w1.abcde.3.5.1-1-abc.1-1-abc.1-1-abc', 'w1.abcde.1.5.1-1-<b>', 'w1.abcde.1.5.1-1-ABC', 'f1.abcde.1.3' + '0'.repeat(300), 'c1.abcde.1.-', 'b1.abcde.1.x.AAAA.AAAA', 'o1.abcde.1.-.A.', 'z1.abcde.1.-.AAAA.AA', 'r1.abcde.1.-.AA<A.A', 'g1.abcde.0.-.ABCAAA.gggggg', 's1.abcde.1.-.AA.AA.AA', 'k1.abcde.1000.-.AA.AA', 'constructor', '__proto__.a.1', 'f1.abcde.01.3']
bad.forEach(t => assert.equal(C.decode(C.sign(t)), null, t))
assert.ok(C.decode(C.sign('f1.abcde.1.3'))); assert.equal(C.decode('f1.abcde.1.3'), null)
samples.forEach(l => { const t = l.split(' ')[0]; assert.match(t, /[a-z0-9]$/); assert.equal(C.decode(t.slice(0, -1)), null); assert.equal(C.decode(t.slice(0, -3)), null) })
assert.equal(C.decode(null), null)
// Who to text back, and the key of a live game. The same link is checked in GamesTest.kt
const base = 'f1.abcde.1.3.1', linkWithBoth = base + '~kabc123def456~n657ggid5l'
{ const r = C.split(linkWithBoth); assert.deepEqual(r, { code: base, to: '+13375550101', key: 'abc123def456' }); assert.ok(C.decode(r.code)) }
assert.deepEqual(C.split(base), { code: base, to: null, key: null }); assert.equal(C.split(base + '~n657ggid5l').to, '+13375550101')
for (let i = 1; i < 10; i++) assert.equal(C.split(linkWithBoth.slice(0, -i)).to, null, 'cut off by ' + i)
for (const x of ['~', '~zz', '~javascript', '~n1&body=x', '~~', '~nzzzzzzzzzzaa', '~kABC123DEF456', '~kabc', '~kabc123def4567']) { const r = C.split(base + x); assert.equal(r.to, null, x); assert.equal(r.key, null, x) }
{ const at = m => C.decode(C.sign('f1.abcde.' + m.length + '.' + m)); assert.ok(C.later(at('33'), at('334'))); assert.ok(!C.later(at('334'), at('33'))); assert.ok(!C.later(at('33'), at('434'))); assert.ok(!C.later(at('33'), null)) }
for (let i = 0; i < 20000; i++) { const t = samples[i % samples.length].split(' ')[0].split(''); t[Math.floor(Math.random() * (t.length - 2))] = 'aZ0.9-_<%'[i % 9]; const s = C.decode(C.sign(t.join('').slice(0, -2))); if (s) assert.deepEqual(C.decode(C.encode(s)), s) }
const longest = Math.max(...samples.map(s => s.split(' ')[0].length)); assert.ok(longest < 200, 'links stay short: ' + longest)
if (process.argv[2]) writeFileSync(process.argv[2], samples.concat(bad.filter(b => b && !b.includes(' ')).map(b => C.sign(b) + ' bad')).join('\n') + '\n')
console.log(`ok: ${samples.length} samples, longest code ${longest}, ${boards}/39 boards with 60+ words`)

// Live turns: signing (the official BIP-340 test), and a message only the key opens. The same ones are in LiveGamesTest.kt
const W = createRequire(import.meta.url)('./live.js')
assert.equal(await W.sign(new Uint8Array(32), 3n, new Uint8Array(32)), 'e907831f80848d1069a5371b402410364bdf1c5f8307b0084c55f1ce2dca821525f66a4a85ea8b71e482a74f382d2ce5ebeee8fdb2172f477df4900d310536c0')
const kk = await W.lock('abc123def456'), sealed = await W.seal(kk, '{"c":["x"],"g":""}')
assert.equal(await W.unseal(kk, sealed), '{"c":["x"],"g":""}'); await assert.rejects(W.unseal(await W.lock('abc123def457'), sealed))
assert.equal(await W.unseal(kk, 'uKd3ihpeiTveVz6DG3sYBSgImQBQ/e3FENZqSQHiiOBptiz3sqttrQRZk8xzEg=='), '{"c":["x"],"g":""}')
assert.deepEqual([(await W.side('abc123def456', 'a')).pub, (await W.side('abc123def456', 'b')).pub], ['02aff80feadd7840c171f56cf0728f058e894146ec4e5057d98a63ca6ad77f66', 'c352477127d8e1646c2ba8c3044055376c1d9600b5525c62d8bfe82b6571da51'])
console.log('live ok')
