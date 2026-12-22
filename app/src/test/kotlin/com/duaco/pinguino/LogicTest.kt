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

    @Test fun herramientas() {
        val hoy = java.time.LocalDate.of(2026, 12, 22) // martes
        assertEquals("6.2137 mi", Tools.convert("10 km a mi")); assertEquals("86 f", Tools.convert("30 °C a °F")); assertEquals("154.3236 lb", Tools.convert("70 kg lb"))
        assertNull(Tools.convert("10 km a kg")); assertNull(Tools.convert("3 de mayo"))
        assertEquals("en 3 días", Tools.until(Tools.date("25/12", hoy)!!, hoy)); assertEquals(2027, Tools.date("1/3", hoy)!!.year); assertEquals(2028, Tools.date("29/2", hoy)!!.year)
        assertEquals(hoy.plusDays(3), Tools.date("viernes", hoy)); assertEquals(hoy.plusDays(7), Tools.date("martes", hoy)); assertNull(Tools.date("45/13", hoy))
        Tools.event("cena con ana el viernes a las 8pm", hoy).let { assertEquals("cena con ana", it.title); assertEquals(hoy.plusDays(3), it.day); assertEquals(20, it.time!!.hour) }
        Tools.event("comprar 3 focos", hoy).let { assertEquals("comprar 3 focos", it.title); assertNull(it.day) }
        val z = java.time.ZonedDateTime.of(2026, 12, 22, 20, 0, 0, 0, java.time.ZoneId.of("America/Mexico_City"))
        assertEquals("11:00 de mañana · Tokyo", Tools.clock("tokio", z)); assertEquals("03:00 de mañana · Madrid", Tools.clock("Madrid", z)); assertNull(Tools.clock("zzz", z))
        assertEquals("0xFF", Tools.hex("255")); assertEquals("255", Tools.hex("0xff")); assertEquals("aG9sYSBtdW5kbw==", Tools.base64("hola mundo")); assertEquals("hola mundo", Tools.base64("aG9sYSBtdW5kbw=="))
        assertEquals(20, Tools.password(20).length)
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
