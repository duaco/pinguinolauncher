package com.duaco.pinguino

import java.time.LocalDate
import java.time.LocalDateTime

/** Lo que dice el pingüino: a ratos datos del momento, a ratos filosofía de colonia. */
object Wisdom {
    const val DIVE = 32 // minutos: la inmersión más larga registrada de un emperador

    private val creed = listOf(
        "en la tierra, torpe. en el agua, exacto. busca tu agua.",
        "la colonia se turna el frío. nadie aguanta solo.",
        "un guijarro al día también es un nido.",
        "camina lento. llega igual.",
        "si resbalas, deslízate de panza.",
        "sal a respirar. el fondo sigue ahí.",
        "no vuela, y no le hace falta.",
        "entre miles, reconoce una voz.",
        "blanco por dentro, negro por fuera: listo.",
        "menos pantalla, más océano.",
        "guardar calor también es trabajar.",
        "mira antes de saltar. luego salta.",
    )

    private val creedEn = listOf(
        "clumsy on land. precise in water. find your water.",
        "the colony takes turns in the cold. no one bears it alone.",
        "a pebble a day also makes a nest.",
        "walk slowly. you still arrive.",
        "if you slip, slide on your belly.",
        "come up for air. the deep will still be there.",
        "it doesn't fly, and it doesn't need to.",
        "among thousands, it knows one voice.",
        "white inside, black outside: ready.",
        "less screen, more ocean.",
        "keeping warm is work too.",
        "look before you leap. then leap.",
    )

    private fun line(n: Int) = (if (spanish) creed else creedEn).let { it[n % it.size] }
    fun creedOfDay(): String = line((LocalDate.now().toEpochDay() % creed.size).toInt())

    fun say(n: Int, s: Signals): String {
        val now = LocalDateTime.now()
        val launches = App.store.launchesByHour().sum()
        val moon = Moon(System.currentTimeMillis())
        val facts = listOf(
            (if (launches == 1) "app" else "apps").let { tr("has abierto $launches $it hoy", "you opened $launches $it today") },
            "${moon.name}, ${moon.lit}% " + tr("iluminada", "lit"),
            (now.dayOfYear * 100 / now.toLocalDate().lengthOfYear()).let { tr("va el $it% de ${now.year}", "$it% of ${now.year} is gone") },
            if (s.charging) tr("comiendo pescado", "eating fish") + ": ${s.battery}%" else if (s.battery < 20) tr("tengo hambre", "I'm hungry") + ": ${s.battery}%" else tr("energía", "energy") + " ${s.battery}%",
        )
        return if (n % 2 == 0) line(n / 2 + now.dayOfYear) else facts[n / 2 % facts.size]
    }
}
