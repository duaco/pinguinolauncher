package com.duaco.pinguino

/** Una función que se enciende o se apaga entera: su módulo del panel, sus comandos y sus ajustes van juntos. */
class Extra(val id: String, val name: String, val about: String, val std: Boolean, val module: Boolean)

/** Para agregar otra: una línea en [all], y su id en su módulo o su comando. Lo que no todos necesitan viene apagado. */
object Extras {
    val all get() = listOf(
        Extra("ventas", tr("ventas", "sales"), tr("las de tu punto de venta, en vivo, y preguntas sobre ellas", "live numbers from your point of sale, and questions about them"), false, true),
        Extra("casa", shown("casa"), tr("tus dispositivos de home assistant", "your home assistant devices"), true, true),
        Extra("auto", tr("modo auto", "car mode"), tr("mapa y música al conectar tu auto", "map and music when your car connects"), true, false),
    )
    fun on(id: String) = all.firstOrNull { it.id == id }?.let { App.store.extra(id, it.std) } ?: true

    /** Al encender, su módulo llega al panel; al apagar, se va. Tu conexión no se borra. */
    fun set(id: String, on: Boolean) {
        val e = all.first { it.id == id }
        App.store.setExtra(id, on)
        if (e.module) App.store.panel = App.store.panel.filterNot { it.type == "m" && it.id == id }.let { if (on) listOf(Store.Item("m", id)) + it else it }
        if (id == "auto" && !on) Car.leave()
    }
}
