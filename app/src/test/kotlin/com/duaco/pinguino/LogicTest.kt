package com.duaco.pinguino

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class LogicTest {
    @org.junit.Before fun spanishByDefault() = Locale.setDefault(Locale("es", "MX"))

    @Test fun ingles() {
        val d = LocalDate.of(2026, 7, 1) // miércoles
        Locale.setDefault(Locale.US)
        assertEquals(LocalDate.of(2026, 12, 5), Tools.date("12/5", d)); assertEquals(LocalDate.of(2026, 12, 25), Tools.date("25/12", d))
        assertEquals("tomorrow", Tools.until(Tools.date("tomorrow", d)!!, d)); assertEquals("in 2 days", Tools.until(Tools.date("friday", d)!!, d))
        Tools.event("dentist on friday at 10:30", d).let { assertEquals("dentist", it.title); assertEquals(LocalDate.of(2026, 7, 3), it.day); assertEquals("10:30", it.time.toString()) }
        assertEquals("6.2137 mi", Tools.convert("10 km to mi")); assertEquals("25.4 cm", Tools.convert("10 in to cm")); assertEquals("473.1765 ml", Tools.convert("2 cups in ml"))
        assertEquals(Triple("it's three", "twenty-two", "in the afternoon"), spoken(15, 22)); assertEquals(Triple("it's twelve", "oh five", "in the morning"), spoken(0, 5))
        Locale.setDefault(Locale.UK); assertEquals(LocalDate.of(2027, 5, 12), Tools.date("12/5", d))
        Locale.setDefault(Locale.FRANCE); assertEquals("today", tr("hoy", "today")); assertEquals(Locale.ENGLISH, uiLocale)
    }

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

    @Test fun sudokuConUnaSolaSalida() {
        for (level in 0..3) for (seed in 1L..4L) {
            val t = System.nanoTime(); val g = SudokuRules.make(level, seed); val ms = (System.nanoTime() - t) / 1_000_000
            assertEquals("nivel $level semilla $seed", 1, SudokuRules.solve(g.copyOf(), 2))
            assertArrayEquals("misma semilla, mismo sudoku", g, SudokuRules.make(level, seed))
            assertEquals(level < 3, SudokuRules.gentle(g))
            println("sudoku nivel $level: ${g.count { it > 0 }} pistas, $ms ms")
        }
        val g = Game(0, 5, SudokuRules.make(0, 9)); val i = g.given.indexOf(0); val p = SudokuRules.peers[i].first { g.given[it] == 0 }; val d = g.solution[i]
        assertTrue(g.mark(p, d)); assertTrue(g.put(i, d)); assertEquals("el vecino deja de anotarlo", 0, g.marks[p]); g.undo(); assertEquals(1 shl d, g.marks[p]); assertEquals(0, g.cells[i])
        assertFalse("las dadas no se tocan", g.put(g.given.indexOfFirst { it > 0 }, 1))
        val r = Game.load(g.save())!!; assertArrayEquals(g.cells, r.cells); assertArrayEquals(g.marks, r.marks); assertArrayEquals(g.solution, r.solution); assertNull(Game.load("basura"))
        while (!g.done) g.hint(-1); assertFalse(g.put(i, 0))
    }

    @Test fun hojaVaYVuelve() {
        val s = Sheet(7, "líneas"); s.strokes += Stroke(1, .006f, floatArrayOf(.1f, .2f, .5f, .3f, .4f, 1f)); s.strokes += Stroke(0, .011f, floatArrayOf(.5f, 3.25f, .2f))
        val r = Sheet.read(7, s.write() + "0 x dañado\n", 9); assertEquals("líneas", r.paper); assertEquals(2, r.strokes.size); assertEquals(s.write(), r.write())
        assertTrue(r.strokes[0].near(.2f, .3f, .01f)); assertFalse(r.strokes[0].near(.3f, .2f, .02f)); assertEquals(3.25f, r.bottom, .001f)
    }

    @org.junit.Test fun horariosDePerfil() {

        org.junit.Assert.assertEquals(540 to 1080, Profiles.hours("9-18")); org.junit.Assert.assertEquals(1350 to 420, Profiles.hours("22:30 a 7")); org.junit.Assert.assertEquals(540 to 1020, Profiles.hours("9am - 5pm")); org.junit.Assert.assertNull(Profiles.hours("9")); org.junit.Assert.assertNull(Profiles.hours("9-9")); org.junit.Assert.assertNull(Profiles.hours("hola a 7"))
        org.junit.Assert.assertEquals(setOf(1, 3, 5), Profiles.days("lun, mié y vie")); org.junit.Assert.assertNull(Profiles.days("nunca"))
        fun at(d: Int, h: Int, m: Int = 0) = java.time.LocalDateTime.of(2027, 1, 3 + d, h, m) // 4 de enero de 2027: lunes = 1
        val work = Profile("t", "trabajo", (1..5).toSet(), 540, 1080); val night = Profile("n", "noche", setOf(5), 1320, 420)
        org.junit.Assert.assertTrue(work.covers(at(1, 9))); org.junit.Assert.assertFalse(work.covers(at(1, 18))); org.junit.Assert.assertFalse(work.covers(at(6, 12)))
        org.junit.Assert.assertTrue(night.covers(at(5, 23))); org.junit.Assert.assertTrue("sigue en la madrugada", night.covers(at(6, 6, 59))); org.junit.Assert.assertFalse(night.covers(at(6, 7))); org.junit.Assert.assertFalse("la madrugada del viernes es del jueves", night.covers(at(5, 3)))
        org.junit.Assert.assertEquals("lun–vie 9–18", Profiles.text(work)); org.junit.Assert.assertFalse(Profile("x", "x").covers(at(1, 0)))
    }
    @org.junit.Test fun ordenesDeLaIa() {
        val r = "Va:\n▶ /a 7:00\n▶ `+ comprar leche`\n**listo**\n▶ borra todo"
        org.junit.Assert.assertEquals(listOf("/a 7:00", "+ comprar leche"), ChatUi.orders(r)); org.junit.Assert.assertEquals("Va:\nlisto", ChatUi.clean(r))
    }
}
