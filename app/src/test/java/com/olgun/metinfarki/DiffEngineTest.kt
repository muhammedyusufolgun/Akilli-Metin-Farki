package com.olgun.metinfarki

import org.junit.Assert.*
import org.junit.Test

class DiffEngineTest {
    @Test fun noChange() {
        val r = DiffEngine.compare("İstanbul 😀", "İstanbul 😀", Options(Level.WORD))
        assertEquals(100, r.similarity); assertTrue(r.changes.isEmpty())
    }
    @Test fun preservesOriginals() {
        val old = "Toplantı Pazartesi.\r\nSaat 10.00 😀"
        val new = "Toplantı Salı.\nSaat 14.00 🎉\nEk"
        for (level in Level.analysisLevels) for (ignored in listOf(false,true)) {
            val r = DiffEngine.compare(old,new,Options(level,ignored,ignored,ignored))
            assertEquals(old,r.chunks.joinToString(""){it.old})
            assertEquals(new,r.chunks.joinToString(""){it.new})
            assertTrue(r.changes.isNotEmpty())
        }
    }
    @Test fun turkishCaseAndPunctuation() {
        val r = DiffEngine.compare("İSTANBUL, IŞIK!", "istanbul ışık", Options(Level.WORD,true,true,true))
        assertEquals(100,r.similarity); assertTrue(r.changes.isEmpty())
    }
    @Test fun insertDelete() {
        assertEquals(Kind.ADD,DiffEngine.compare("", "ek", Options(Level.WORD)).changes.single().kind)
        assertEquals(Kind.DELETE,DiffEngine.compare("sil", "", Options(Level.WORD)).changes.single().kind)
    }
    @Test fun replacement() {
        val r = DiffEngine.compare("Bugün Pazartesi.", "Bugün Salı.", Options(Level.WORD))
        assertEquals(1,r.count(Kind.CHANGE)); assertTrue(r.similarity in 1..99)
    }
    @Test fun movedLine() {
        val r = DiffEngine.compare("Alfa\nBeta\nGama\n", "Beta\nGama\nAlfa\n", Options(Level.LINE))
        assertEquals(2,r.count(Kind.MOVE))
    }
    @Test fun longComparisonBounded() {
        val a = "a".repeat(8000); val b = "b".repeat(8000)
        val r = DiffEngine.compare(a,b,Options(Level.CHAR))
        assertTrue(r.approximate); assertEquals(0,r.similarity)
        assertEquals(a,r.chunks.joinToString(""){it.old})
        assertEquals(b,r.chunks.joinToString(""){it.new})
    }
    @Test fun ignoredCharactersPreserved() {
        val r = DiffEngine.compare(" a, b ", "a! c", Options(Level.CHAR, false,true,true))
        assertEquals(" a, b ",r.chunks.joinToString(""){it.old})
        assertEquals("a! c",r.chunks.joinToString(""){it.new})
    }
    @Test fun allIsDefaultAndIncludesEveryLevel() {
        val old = "Toplantı Pazartesi.\nSaat 10.00."
        val new = "Toplantı Salı.\nSaat 14.00."
        assertEquals(Level.ALL, Options().level)
        val analyses = DiffEngine.compareLevels(old,new)
        assertEquals(Level.analysisLevels,analyses.map { it.level })
        for ((level,result) in analyses) {
            assertEquals(DiffEngine.compare(old,new,Options(level)),result)
            assertEquals(old,result.chunks.joinToString("") { it.old })
            assertEquals(new,result.chunks.joinToString("") { it.new })
        }
    }
    @Test fun singleLevelAndAllShareOptions() {
        val o=Options(ignoreCase=true,ignoreSpace=true,ignorePunctuation=true)
        val all=DiffEngine.compareLevels("İSTANBUL, IŞIK!", "istanbul ışık", o)
        assertTrue(all.all { it.result.similarity == 100 && it.result.changes.isEmpty() })
        val line=DiffEngine.compareLevels("a\nb", "a\nc", Options(Level.LINE))
        assertEquals(listOf(Level.LINE),line.map { it.level })
    }
    @Test fun allLevelsHandleInsertionAndDeletion() {
        for (entry in DiffEngine.compareLevels("", "Yeni metin.")) {
            assertEquals(Kind.ADD,entry.result.changes.single().kind)
        }
        for (entry in DiffEngine.compareLevels("Silinen metin.", "")) {
            assertEquals(Kind.DELETE,entry.result.changes.single().kind)
        }
    }
}
