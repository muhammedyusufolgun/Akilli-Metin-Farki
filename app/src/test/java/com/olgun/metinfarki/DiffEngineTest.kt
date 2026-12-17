package com.olgun.metinfarki

import org.junit.Assert.*
import org.junit.Test

class DiffEngineTest {
    @Test fun noChange() {
        val r = DiffEngine.compare("İstanbul 😀", "İstanbul 😀", Options())
        assertEquals(100, r.similarity); assertTrue(r.changes.isEmpty())
    }
    @Test fun preservesOriginals() {
        val old = "Toplantı Pazartesi.\r\nSaat 10.00 😀"
        val new = "Toplantı Salı.\nSaat 14.00 🎉\nEk"
        for (level in Level.entries) for (ignored in listOf(false,true)) {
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
        assertEquals(Kind.ADD,DiffEngine.compare("", "ek", Options()).changes.single().kind)
        assertEquals(Kind.DELETE,DiffEngine.compare("sil", "", Options()).changes.single().kind)
    }
    @Test fun replacement() {
        val r = DiffEngine.compare("Bugün Pazartesi.", "Bugün Salı.", Options())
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
}
