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

    fun creedOfDay(): String = creed[(LocalDate.now().toEpochDay() % creed.size).toInt()]

    fun say(n: Int, s: Signals): String {
        val now = LocalDateTime.now()
        val launches = App.store.launchesByHour().sum()
        val moon = Moon(System.currentTimeMillis())
        val facts = listOf(
            "has abierto $launches ${if (launches == 1) "app" else "apps"} hoy",
            "${moon.name}, ${moon.lit}% iluminada",
            "va el ${now.dayOfYear * 100 / now.toLocalDate().lengthOfYear()}% de ${now.year}",
            if (s.charging) "comiendo pescado: ${s.battery}%" else if (s.battery < 20) "tengo hambre: ${s.battery}%" else "energía ${s.battery}%",
        )
        return if (n % 2 == 0) creed[(n / 2 + now.dayOfYear) % creed.size] else facts[n / 2 % facts.size]
    }
}
