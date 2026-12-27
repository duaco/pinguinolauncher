package com.duaco.pinguino

/** Lo que se cuenta al actualizar. Para anunciar algo: una entrada arriba, con el número de compilación en que sale. */
class News(val since: Int, val title: String, val lines: List<String>, val car: Boolean = false) {
    companion object {
        /** Función y no valor: el idioma puede cambiar. */
        fun all() = listOf(
            News(23, tr("Modo auto, segunda vuelta", "Car mode, second lap"), listOf(
                tr("El mapa ya puede quedarse en horizontal aunque el teléfono tenga bloqueado el giro: activa \"girar también el mapa\".", "The map can now stay in landscape even if your phone's rotation is locked: turn on \"rotate the map too\"."),
                tr("Tus destinos arrancan la navegación mejor si eliges su dirección exacta: tócalos una vez en ajustes.", "Your places start navigating more reliably with an exact address: tap each one once in settings."),
                tr("Con la pantalla dividida en horizontal ya caben \"¿a dónde?\" y tus destinos.", "\"Where to?\" and your places now fit in landscape split screen."),
                tr("Este cuadro: cada actualización te cuenta qué cambió.", "This box: each update tells you what changed.")), true),
            News(22, tr("Modo auto", "Car mode"), listOf(
                tr("Al conectarte al Bluetooth de tu auto aparece una pantalla enorme con mapa y música.", "When you connect to your car's Bluetooth, a big screen with map and music shows up.")), true),
            News(21, tr("Una mano", "One hand"), listOf(tr("Acomoda el dial, las listas y los botones al alcance de tu pulgar.", "Put the dial, lists and buttons within reach of your thumb."))),
        )
        fun after(version: Int) = all().filter { it.since > version }
    }
}
