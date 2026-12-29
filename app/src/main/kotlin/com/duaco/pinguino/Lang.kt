package com.duaco.pinguino

import java.util.Locale

/** Lo elegido en ajustes: "español", "english" o "auto". */
@Volatile var language = "auto"
/** En auto: español si el teléfono (o esta app, en los ajustes de Android) está en español; inglés en cualquier otro caso. */
val spanish: Boolean get() = when (language) { "español" -> true; "english" -> false; else -> Locale.getDefault().language == "es" }
fun tr(es: String, en: String) = if (spanish) es else en
/** Para nombres de meses y días: respeta la región, pero no mezcla un tercer idioma. */
val uiLocale: Locale get() = Locale.getDefault().let { val l = if (spanish) "es" else "en"; if (it.language == l) it else Locale(l) }

/** Nombre visible de un identificador guardado (tema, reloj, módulo, opción). Lo guardado no cambia con el idioma. */
fun shown(id: String) = if (spanish) id else ENGLISH[id] ?: id
private val ENGLISH = mapOf(
    "aquí" to "here", "su app" to "its app", "favoritos" to "favorites", "aspecto" to "look", "apps ocultas" to "hidden apps", "gestos" to "gestures", "una mano" to "one hand", "perfiles" to "profiles",
    "sí" to "yes", "luz" to "light", "foco" to "focus", "ia" to "ai",
    "papel" to "paper", "hielo" to "ice", "humo" to "smoke", "emperador" to "emperor", "fosforo" to "phosphor", "ambar" to "amber",
    "matriz" to "matrix", "agujas" to "hands", "cinta" to "tape", "palabras" to "words", "binario" to "binary",
    "normal" to "normal", "diestro" to "righty", "zurdo" to "lefty", "izquierda" to "left", "derecha" to "right", "arriba" to "top", "abajo" to "bottom",
    "alto" to "tall", "compacta" to "compact", "amplia" to "roomy", "corto" to "short", "largo" to "long",
    "trabajo" to "work", "cargando" to "charging", "siempre" to "always", "completa" to "full", "dividida" to "split", "vertical" to "portrait", "horizontal" to "landscape",
    "calendario" to "calendar", "casa" to "home", "ventas" to "sales", "notas" to "notes", "nota" to "note", "puntos" to "dots", "líneas" to "lines", "cuadros" to "grid", "liso" to "plain", "nido" to "nest", "luna" to "moon", "sistema" to "system", "bitacora" to "log", "colonia" to "colony", "credo" to "creed")
