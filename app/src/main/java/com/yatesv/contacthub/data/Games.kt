package com.yatesv.contacthub.data

/**
 * Turn-based games played inside a chat. A whole game lives in the link of its last turn, so there's no
 * server and someone without Orbit plays the same link in their browser. The rules and the link format are
 * in docs/play/core.js (the page in the browser and the one inside Orbit); this only reads links, to draw
 * the cards. Links arrive in texts, so anything odd is simply not a game.
 */
object Games {
    const val PAGE = "https://yatesv.github.io/contact-hub/play/"

    enum class Kind(val id: Char, val title: String, val emoji: String, val how: String) {
        POOL('b', "Pool", "🎱", "Sink your balls, then the 8"),
        PONG('p', "Cup pong", "🏓", "Flick the ball into every cup"),
        GOLF('g', "Mini golf", "⛳", "Three holes, fewest shots wins"),
        HOOPS('h', "Basketball", "🏀", "40 seconds each, most points wins"),
        DARTS('d', "Darts", "🎯", "From 301 down to exactly 0"),
        FOUR('f', "Four in a row", "🔴", "Line up four before they do"),
        WORDS('w', "Word hunt", "🔤", "Same letters, 75 seconds each"),
        ARCHERY('a', "Archery", "🏹", "Aim against the wind"),
        SEA('s', "Sea battle", "🚢", "Find and sink their ships"),
        KNOCK('k', "Knockout", "🐧", "Slide them off the ice"),
        CHESS('c', "Chess", "♟️", "Checkmate the king"),
        CHECKERS('x', "Checkers", "🏁", "Jump all of their pieces"),
        REVERSI('r', "Reversi", "⚫", "Trap their pieces to flip them"),
        MANCALA('m', "Mancala", "🫘", "Fill your store with stones"),
        DOTS('o', "Dots and boxes", "🟦", "Close the most boxes"),
        FIVE('i', "Five in a row", "⚪", "Line up five before they do"),
        FILLER('l', "Filler", "🎨", "Take over the board by color"),
        ANAGRAMS('n', "Anagrams", "🔠", "Six letters, 60 seconds each");

        /** Drawn from the link here (the first four). The others have a picture, and the page checks every move (docs/play/more.js). */
        val drawn get() = this in setOf(FOUR, PONG, DARTS, WORDS)
    }

    /** The game after [turn] finished turns. [winner]: null = still going, -1 = tie, 0 = whoever started it, 1 = the other one. */
    data class State(
        val code: String, val kind: Kind, val id: String, val turn: Int, val winner: Int?,
        val moves: String = "",
        /** Cups still standing (bitmask) / points left / score, for player 0 and 1 */
        val cups: List<Int> = emptyList(), val left: List<Int> = emptyList(), val scores: List<Int> = emptyList(),
    ) {
        /** Who made the last turn. */
        val last get() = (turn - 1) % 2
    }

    /** What a message's game looks like to you. [latest] = the newest turn of this game, the one worth opening. */
    data class View(val state: State, val role: Role, val latest: State, val msgKey: String, val me: Int = -1)

    /**
     * A game whose turns go straight between the two phones (see engine/LiveGames.kt). [key] = the secret in its links,
     * [me] = which player you are, [live] = the newest turn came that way, so there's no text of it.
     */
    data class Live(val chat: String, val key: String, val code: String, val me: Int, val at: Long, val live: Boolean = false, val seen: Boolean = false) {
        val state by lazy { decode(code) }
        val myTurn get() = state?.let { it.winner == null && it.last != me } == true
    }

    /** What a game is called everywhere: its kind and id. */
    val State.name get() = "${kind.id}$id"

    /** Whether [b] is the same game as [a], further along. */
    fun later(a: State, b: State): Boolean = a.name == b.name && b.turn > a.turn && b.moves.startsWith(a.moves) &&
        (a.kind != Kind.WORDS || a.code.split('.')[3] == b.code.split('.')[3])
    enum class Role { PLAY, WAITING, WATCH, WON, LOST, TIE, OLD }

    /** The message for a turn. With [replyTo] ("+13375550101"), someone playing in a browser can text theirs back in one tap. */
    fun text(code: String, replyTo: String? = null, live: String? = null): String = decode(code).let { s ->
        if (s == null) PAGE + "#" + code else "${s.kind.emoji} ${s.kind.title}: ${if (s.winner != null) "game over" else "your turn"}\n$PAGE#$code${if (live != null) "~k$live" else ""}${tail(code, replyTo)}"
    }

    /** "~n", the number in base 36, and two check letters: read by split() in docs/play/core.js. */
    private fun tail(code: String, number: String?): String {
        val digits = number?.removePrefix("+")?.takeIf { Regex("[1-9][0-9]{7,14}").matches(it) } ?: return ""
        val t = "$code~${digits.toLong().toString(36)}"; val n = hash(t); val abc = "abcdefghijklmnopqrstuvwxyz0123456789"
        return "~n" + t.removePrefix("$code~") + abc[n / 36] + abc[n % 36]
    }

    /** [number] the way it can be texted from anywhere: "+13375550101". Null when the country isn't clear, because a wrong guess would text a stranger. */
    fun full(number: String, country: String): String? {
        val n = Phone.norm(number)
        return if (n.startsWith("+")) n.takeIf { Regex("\\+[1-9][0-9]{7,14}").matches(it) }
        else if (Regex("[2-9][0-9]{9}").matches(n) && (country.lowercase() in setOf("us", "ca", "pr") || number.trim().startsWith("+1"))) "+1$n" else null
    }

    private val link = Regex(Regex.escape(PAGE) + "#([A-Za-z0-9._-]{8,220})(?:~[a-z0-9]{1,16}){0,3}")
    private val liveKey = Regex(Regex.escape(PAGE) + "#[A-Za-z0-9._-]{8,220}~k([a-z0-9]{12})(?![a-z0-9])")
    /** The key of the live game a message's link belongs to. */
    fun keyIn(body: String): String? = if (PAGE !in body) null else liveKey.find(Quote.split(body).second)?.groupValues?.get(1)
    private val header = Regex("^(?:${Kind.entries.joinToString("|") { Regex.escape("${it.emoji} ${it.title}") }}): (?:your turn|game over)$")

    fun find(body: String): State? = if (PAGE !in body) null else link.find(Quote.split(body).second)?.let { decode(it.groupValues[1]) }

    /** Anything they typed along with the game. */
    fun extra(body: String): String = Quote.split(body).second.lines()
        .mapNotNull { l -> if (link.containsMatchIn(l)) l.replace(link, "").trim().ifBlank { null } else l.takeUnless { header.matches(it.trim()) } }.joinToString("\n").trim()

    /** A message as one line for the chat list and notifications: "🏓 Cup pong" instead of a long link. */
    fun label(body: String, mine: Boolean = false): String {
        if (PAGE !in body || Quote.split(body).first != null) return body
        val line = body.lines().firstOrNull { header.matches(it.trim()) }?.trim() ?: return body
        return if (mine) line.removeSuffix(": your turn") else line
    }

    /** The check letter at the end of a code, so one that got cut off or changed on the way is noticed. */
    fun sign(t: String): String = "$t.${"abcdefghijklmnopqrstuvwxyz0123456789"[hash(t) % 36]}"
    private fun hash(t: String): Int { var n = 7; for (c in t) n = (n * 31 + c.code) % 1296; return n }

    private val num = Regex("0|[1-9][0-9]{0,8}")
    private fun int(s: String, max: Int): Int = if (num.matches(s)) s.toInt().let { if (it <= max) it else -1 } else -1

    fun decode(code: String): State? {
        if (code.length > 220) return null
        val cut = code.lastIndexOf('.')
        if (cut < 0 || sign(code.substring(0, cut)) != code) return null
        val p = code.substring(0, cut).split('.')
        val kind = Kind.entries.firstOrNull { p[0] == "${it.id}1" } ?: return null
        if (p.size < 4 || !Regex("[a-z0-9]{5}").matches(p[1])) return null
        val turn = int(p[2], if (kind.drawn) 200 else 999); if (turn < 1) return null
        val last = (turn - 1) % 2
        fun state(winner: Int?) = State(code, kind, p[1], turn, winner)
        return when (kind) {
            Kind.FOUR -> {
                if (p.size != 4 || p[3].length != turn || !Regex("[0-6]{1,42}").matches(p[3])) return null
                val b = board(p[3]) ?: return null
                state(if (four(b, p[3].last() - '0')) last else if (turn == 42) -1 else null).copy(moves = p[3])
            }
            Kind.DARTS -> {
                if (p.size != 7 || !Regex("([A-Za-z0-9_-]{4}){1,3}").matches(p[6])) return null
                val left = listOf(int(p[3], 301), int(p[4], 301))
                if (int(p[5], 301) < 1 || left[1 - last] < 1 || left[last] != dartsLeft(int(p[5], 301), p[6])) return null
                state(if (left[last] == 0) last else null).copy(left = left)
            }
            Kind.PONG -> {
                if (p.size != 6 || !Regex("([A-Za-z0-9_-]{4}[0-5-]){1,12}").matches(p[5])) return null
                val cups = listOf(int(p[3], 63), int(p[4], 63))
                val hits = p[5].chunked(5).map { it[4] }.filter { it != '-' }.map { 1 shl (it - '0') }
                if (cups.any { it < 0 } || cups[last] < 1 || hits.toSet().size != hits.size || hits.any { cups[1 - last] and it != 0 }) return null
                state(if (cups[1 - last] == 0) last else null).copy(cups = cups)
            }
            Kind.WORDS -> {
                if (turn > 2 || p.size != 4 + turn || int(p[3], 999_999_999) < 0) return null
                val scores = p.drop(4).map { r -> Regex("([0-9]{1,6})-[0-9]{1,3}-([a-z]{3,16})?").matchEntire(r)?.groupValues?.get(1)?.toInt() ?: return null }
                state(if (turn < 2) null else if (scores[0] == scores[1]) -1 else if (scores[0] > scores[1]) 0 else 1).copy(scores = scores)
            }
            else -> {
                if (p.size != 6 || !Regex("[A-Za-z0-9_-]{0,90}").matches(p[4]) || !Regex("[A-Za-z0-9_-]{1,200}").matches(p[5])) return null
                state(when (p[3]) { "-" -> null; "a" -> 0; "b" -> 1; "t" -> -1; else -> return null })
            }
        }
    }

    private const val B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    private val sectors = listOf(20, 1, 18, 4, 13, 6, 10, 15, 2, 17, 3, 19, 7, 16, 8, 11, 14, 9, 12, 5)

    /** Points left after these darts (4 letters each); going below zero puts you back where you were. */
    private fun dartsLeft(before: Int, darts: String): Int {
        var left = before
        for (d in darts.chunked(4)) {
            fun at(i: Int) = (B64.indexOf(d[i]) * 64 + B64.indexOf(d[i + 1])) / 4095.0 * 2.6 - 1.3
            val x = at(0); val y = at(2); val r = Math.sqrt(x * x + y * y)
            val n = sectors[(((Math.atan2(x, -y) * 180 / Math.PI + 360 + 9) % 360) / 18).toInt()]
            left -= if (r > 1) 0 else if (r < 0.05) 50 else if (r < 0.105) 25 else if (r > 0.57 && r < 0.65) n * 3 else if (r > 0.92) n * 2 else n
            if (left < 0) return before
            if (left == 0) break
        }
        return left
    }

    /** Four in a row as [column][row from the bottom] = player; null if a column overflows or play went on after a win. */
    fun board(moves: String): List<List<Int>>? {
        val b = List(7) { ArrayList<Int>(6) }
        moves.forEachIndexed { i, m ->
            val c = m - '0'
            if (b[c].size >= 6 || (i > 0 && four(b, moves[i - 1] - '0'))) return null
            b[c] += i % 2
        }
        return b
    }

    private fun four(b: List<List<Int>>, col: Int): Boolean {
        val r = b[col].size - 1; val who = b[col][r]
        return listOf(1 to 0, 0 to 1, 1 to 1, 1 to -1).any { (dx, dy) ->
            1 + listOf(1, -1).sumOf { d -> (1..6).takeWhile { k -> b.getOrNull(col + dx * d * k)?.getOrNull(r + dy * d * k) == who }.size } >= 4
        }
    }

    fun role(s: State, me: Int): Role = when {
        s.winner == -1 && me >= 0 -> Role.TIE
        s.winner != null -> if (me < 0) Role.WATCH else if (s.winner == me) Role.WON else Role.LOST
        me < 0 -> Role.WATCH
        s.last == me -> Role.WAITING
        else -> Role.PLAY
    }

    /** Every game message in a chat (oldest first) and what it means for you, by message key. */
    fun views(msgs: List<Msg>, isGroup: Boolean, live: Collection<Live> = emptyList()): Map<String, View> {
        class Turn(val m: Msg, val s: State)
        val turns = msgs.mapNotNull { m -> find(m.body)?.let { Turn(m, it) } }
        if (turns.isEmpty()) return emptyMap()
        val out = HashMap<String, View>()
        for (game in turns.groupBy { it.s.kind to it.s.id }.values) {
            // The same turn can be there twice (sent again, or repeated in someone's "Liked …" text): the first one counts
            val now = game.maxOf { it.s.turn }.let { n -> game.first { it.s.turn == n } }
            // Which player you are: from a turn you made. If there's none, you're whoever they sent it to
            val me = game.firstOrNull { it.m.outgoing }?.s?.last ?: if (!isGroup || now.s.turn == 1) 1 - now.s.last else -1
            // Turns played live never became a text, so the last text shows where the game really is
            val best = live.firstOrNull { it.me == me && it.state?.let { s -> later(now.s, s) } == true }?.state ?: now.s
            game.forEach { t -> out[t.m.key] = if (t === now) View(best, role(best, me), best, now.m.key, me) else View(t.s, Role.OLD, best, now.m.key, me) }
        }
        return out
    }
}
