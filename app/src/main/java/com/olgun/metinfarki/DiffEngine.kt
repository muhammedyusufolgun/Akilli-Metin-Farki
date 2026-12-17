package com.olgun.metinfarki

import java.text.BreakIterator
import java.util.Locale
import kotlin.math.roundToInt

enum class Level(val label: String) {
    ALL("Tamamı"), WORD("Kelime"), CHAR("Karakter"), SENTENCE("Cümle"), LINE("Satır");
    companion object {
        val analysisLevels: List<Level> = listOf(WORD, CHAR, SENTENCE, LINE)
    }
}
data class Options(val level: Level = Level.ALL, val ignoreCase: Boolean = false,
                   val ignoreSpace: Boolean = false, val ignorePunctuation: Boolean = false)
enum class Kind(val label: String) {
    SAME("Değişmedi"), ADD("Eklendi"), DELETE("Silindi"), CHANGE("Değiştirildi"), MOVE("Yeri değişti")
}
data class Chunk(val kind: Kind, val old: String, val new: String)
data class Result(val chunks: List<Chunk>, val similarity: Int, val approximate: Boolean) {
    val changes get() = chunks.filter { it.kind != Kind.SAME }
    fun count(kind: Kind) = chunks.count { it.kind == kind }
}

data class LevelResult(val level: Level, val result: Result)

object DiffEngine {
    const val MAX_TEXT = 250_000
    private const val MAX_CELLS = 4_000_000L
    private val locale = Locale.forLanguageTag("tr-TR")
    private val wordPattern = Regex("[\\p{L}\\p{M}\\p{N}_]+|\\s+|[^\\p{L}\\p{M}\\p{N}_\\s]")
    private val linePattern = Regex("[^\\r\\n]*(?:\\r\\n|\\r|\\n|$)")
    private val whitespace = Regex("[\\s\\p{Z}]+")
    private val punctuation = Regex("\\p{P}+")
    private data class Token(val raw: String, val key: String)

    fun normalize(s: String, o: Options): String {
        var k = s
        if (o.ignoreCase) k = k.lowercase(locale)
        if (o.ignoreSpace) k = k.replace(whitespace, "")
        if (o.ignorePunctuation) k = k.replace(punctuation, "")
        return k
    }
    private fun tokens(s: String, o: Options): List<Token> {
        val parts: Sequence<String> = when(o.level) {
            Level.ALL -> error("Tamamı modu için compareLevels kullanın.")
            Level.WORD -> wordPattern.findAll(s).map { it.value }
            Level.LINE -> linePattern.findAll(s).map { it.value }.filter { it.isNotEmpty() }
            Level.CHAR -> sequence {
                var i = 0
                while (i < s.length) {
                    val n = Character.charCount(s.codePointAt(i))
                    yield(s.substring(i, i + n))
                    i += n
                }
            }
            Level.SENTENCE -> sequence {
                val iterator = BreakIterator.getSentenceInstance(locale)
                iterator.setText(s)
                var start = iterator.first()
                var end = iterator.next()
                while (end != BreakIterator.DONE) {
                    yield(s.substring(start, end))
                    start = end
                    end = iterator.next()
                }
            }
        }
        val result = ArrayList<Token>()
        val pending = StringBuilder()
        for (part in parts) {
            val key = normalize(part, o)
            if (key.isEmpty()) pending.append(part)
            else {
                result.add(Token(pending.toString() + part, key))
                pending.setLength(0)
            }
        }
        if (pending.isNotEmpty()) {
            if (result.isEmpty()) result.add(Token(pending.toString(), ""))
            else { val last = result.removeAt(result.lastIndex); result.add(last.copy(raw = last.raw + pending)) }
        }
        if (result.isEmpty()) result.add(Token("", ""))
        return result
    }

    fun compareLevels(old: String, new: String, o: Options = Options()): List<LevelResult> {
        val levels = if (o.level == Level.ALL) Level.analysisLevels else listOf(o.level)
        return levels.map { level ->
            if (Thread.currentThread().isInterrupted) throw InterruptedException()
            LevelResult(level, compare(old, new, o.copy(level = level)))
        }
    }

    fun compare(old: String, new: String, o: Options): Result {
        require(o.level != Level.ALL) { "Tamamı modu için compareLevels kullanın." }
        require(old.length <= MAX_TEXT && new.length <= MAX_TEXT) { "Her metin en fazla 250.000 karakter olabilir." }
        if (normalize(old, o) == normalize(new, o)) return Result(listOf(Chunk(Kind.SAME, old, new)), 100, false)
        val a = tokens(old, o)
        val b = tokens(new, o)
        val edits = mutableListOf<Chunk>()
        val sameA = StringBuilder()
        val sameB = StringBuilder()
        val changedA = StringBuilder()
        val changedB = StringBuilder()
        var matched = 0L
        var approximate = false
        var isSame = false
        fun flush() {
            if (isSame && (sameA.isNotEmpty() || sameB.isNotEmpty())) {
                edits.add(Chunk(Kind.SAME, sameA.toString(), sameB.toString()))
                sameA.setLength(0); sameB.setLength(0)
            } else if (!isSame && (changedA.isNotEmpty() || changedB.isNotEmpty())) {
                val x = changedA.toString(); val y = changedB.toString()
                val k = when { x.isEmpty() -> Kind.ADD; y.isEmpty() -> Kind.DELETE; else -> Kind.CHANGE }
                edits.add(Chunk(k, x, y))
                changedA.setLength(0); changedB.setLength(0)
            }
        }
        fun equal(i: Int, j: Int) {
            if (Thread.currentThread().isInterrupted) throw InterruptedException()
            if (!isSame) flush()
            isSame = true
            sameA.append(a[i].raw); sameB.append(b[j].raw)
            matched += a[i].key.length
        }
        fun different(i: Int?, j: Int?) {
            if (Thread.currentThread().isInterrupted) throw InterruptedException()
            if (isSame) flush()
            isSame = false
            i?.let { changedA.append(a[it].raw) }
            j?.let { changedB.append(b[it].raw) }
        }
        var remaining = MAX_CELLS
        fun solve(a0: Int, a1: Int, b0: Int, b1: Int, depth: Int) {
            var i = a0; var j = b0
            while (i < a1 && j < b1 && a[i].key == b[j].key) { equal(i, j); i++; j++ }
            var x = a1; var y = b1
            while (x > i && y > j && a[x-1].key == b[y-1].key) { x--; y-- }
            val n = x - i; val m = y - j
            if (n == 0 || m == 0) {
                for (k in i until x) different(k, null)
                for (k in j until y) different(null, k)
            } else if ((n + 1L) * (m + 1L) <= remaining) {
                val width = m + 1
                val dp = IntArray((n + 1) * width)
                remaining -= (n + 1L) * (m + 1L)
                for (u in n - 1 downTo 0) for (v in m - 1 downTo 0) {
                    if (v == m - 1 && Thread.currentThread().isInterrupted) throw InterruptedException()
                    dp[u*width + v] = if (a[i+u].key == b[j+v].key) 1 + dp[(u+1)*width+v+1]
                        else maxOf(dp[(u+1)*width+v], dp[u*width+v+1])
                }
                var u = 0; var v = 0
                while (u < n || v < m) {
                    if (u < n && v < m && a[i+u].key == b[j+v].key) { equal(i+u,j+v); u++; v++ }
                    else if (u < n && (v == m || dp[(u+1)*width+v] >= dp[u*width+v+1])) { different(i+u,null); u++ }
                    else { different(null,j+v); v++ }
                }
            } else {
                approximate = true
                // Unique ordered anchors retain common passages without an unbounded matrix.
                val left = HashMap<String, Int>()
                val right = HashMap<String, Int>()
                for (k in i until x) left[a[k].key] = if (left.containsKey(a[k].key)) -1 else k
                for (k in j until y) right[b[k].key] = if (right.containsKey(b[k].key)) -1 else k
                val anchors = ArrayList<Pair<Int,Int>>()
                var last = j - 1
                if (depth < 8) for (k in i until x) {
                    val q = right[a[k].key] ?: -1
                    if (left[a[k].key] == k && q > last) { anchors.add(k to q); last = q }
                }
                if (anchors.isEmpty()) {
                    for (k in i until x) different(k,null)
                    for (k in j until y) different(null,k)
                } else {
                    var aa = i; var bb = j
                    for ((p,q) in anchors) { solve(aa,p,bb,q,depth+1); equal(p,q); aa=p+1; bb=q+1 }
                    solve(aa,x,bb,y,depth+1)
                }
            }
            for (k in 0 until (a1-x)) equal(x+k,y+k)
        }
        solve(0, a.size, 0, b.size, 0)
        flush()
        // Conservatively recognize unique whole blocks moved to a different location.
        fun moveKey(s: String) = normalize(s.trim(), o)
        val deleted = edits.indices.filter { edits[it].kind == Kind.DELETE }.groupBy { moveKey(edits[it].old) }
        val added = edits.indices.filter { edits[it].kind == Kind.ADD }.groupBy { moveKey(edits[it].new) }
        for ((key, ids) in deleted) {
            val targets = added[key]
            if (key.length >= 2 && ids.size == 1 && targets?.size == 1) {
                for (id in listOf(ids[0], targets[0])) edits[id] = edits[id].copy(kind = Kind.MOVE)
            }
        }
        val denominator = a.sumOf { it.key.length.toLong() } + b.sumOf { it.key.length.toLong() }
        val similarity = if (denominator == 0L) 100 else (200.0 * matched / denominator).roundToInt().coerceIn(0,100)
        return Result(edits, similarity, approximate)
    }
}
