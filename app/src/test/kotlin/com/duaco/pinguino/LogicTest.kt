package com.duaco.pinguino

import org.junit.Assert.*
import org.junit.Test

class LogicTest {
    @Test fun calc() {
        assertEquals("14", Calc.eval("2+3*4"))
        assertEquals("20", Calc.eval("(2+3)x4"))
        assertEquals("0.3", Calc.eval("0,1+0,2"))
        assertEquals("30", Calc.eval("200*15%"))
        assertEquals("-4", Calc.eval("-2^2"))
        assertEquals("5", Calc.eval("raiz(16)+1"))
        assertEquals("7", Calc.eval("=7"))
        assertNull(Calc.eval("7"))          // un número solo no es una cuenta
        assertNull(Calc.eval("1/0"))
        assertNull(Calc.eval("whatsapp"))
        assertNull(Calc.eval("2+"))
        assertNull(Calc.eval("x-plore"))
    }

    @Test fun search() {
        assertEquals("camara", normalize("Cámara"))
        assertEquals(1, matchScore("whatsapp", "wha"))
        assertEquals(2, matchScore("google maps", "map"))
        assertEquals(3, matchScore("google maps", "gm"))
        assertEquals(5, matchScore("spotify", "sty"))
        assertNull(matchScore("spotify", "xyz"))
        assertEquals('N', sectionOf(normalize("Ñandú")))
        assertEquals('#', sectionOf("9gag"))
    }

    @Test fun direccionDeCasa() {
        assertEquals("http://192.168.1.10:8123", Casa.address("192.168.1.10"))
        assertEquals("http://homeassistant.local:8123", Casa.address(" homeassistant.local:8123/ "))
        assertEquals("https://abc.ui.nabu.casa", Casa.address("abc.ui.nabu.casa"))
        assertEquals("https://casa.ejemplo.com:444", Casa.address("https://casa.ejemplo.com:444/lovelace"))
        assertEquals("http://100.101.1.2:8123", Casa.address("100.101.1.2")) // Tailscale
        assertNull(Casa.address("http://casa.ejemplo.com")) // el token viajaría sin cifrar
        assertNull(Casa.address("http://8.8.8.8:8123")); assertNull(Casa.address("http://192.168.1.10.malo.com"))
        assertNull(Casa.address("http://192.168.1.10@malo.com")); assertNull(Casa.address("")); assertNull(Casa.address("ftp://192.168.1.1"))
    }

    @Test fun horaHablada() {
        assertEquals(Triple("es la una", "en punto", "de la tarde"), spoken(13, 0))
        assertEquals(Triple("son las doce", "y cuarto", "de la madrugada"), spoken(0, 15))
        assertEquals("y treinta y uno", spoken(9, 31).second); assertEquals("y cuarenta", spoken(9, 40).second); assertEquals("y uno", spoken(9, 1).second); assertEquals("y media", spoken(9, 30).second)
    }

    @Test fun moon() {
        // 2024-01-25 17:54 UTC fue luna llena; 2024-01-11 11:57 UTC, nueva
        assertEquals("luna llena", Moon(1706205240000).name)
        assertTrue(Moon(1706205240000).lit > 97)
        assertEquals("luna nueva", Moon(1704974220000).name)
    }

    @Test fun misc() {
        assertEquals("19 min", duration(19 * 60_000L))
        assertEquals("7 h 19 min", duration((7 * 60 + 19) * 60_000L))
        assertEquals("2 d", duration(48 * 3_600_000L))
        assertEquals(3, streak(setOf(7, 8, 9), 10))
        assertEquals(4, streak(setOf(7, 8, 9, 10), 10))
        assertEquals(0, streak(setOf(7), 10))
        val l = Life(5, 5); l.seed(1); repeat(3) { l.step() }
        assertEquals(25, l.cells.size)
    }
}
