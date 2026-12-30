package com.duaco.pinguino

/** go: a dónde lleva su botón, "auto" o "funciones". Lo que se cuenta al actualizar. Para anunciar algo: una entrada arriba, con el número de compilación en que sale. */
class News(val since: Int, val title: String, val lines: List<String>, val go: String? = null) {
    companion object {
        /** Función y no valor: el idioma puede cambiar. */
        fun all() = listOf(
            News(34, tr("Tasker con tu IA", "Tasker with your AI"), listOf(
                tr("Elige qué tareas de Tasker puede ofrecerte tu IA: \"pon jazz para trabajar\" sale como botón, y corre cuando lo tocas.", "Choose which Tasker tasks your AI may offer: \"play some jazz to work\" shows as a button, and runs when you tap it."),
                tr("Con datos: /tarea música: jazz. Y las tareas pueden contestar en la plática o en el inicio.", "With data: /task music: jazz. And tasks can answer back in the chat or on your home screen.")), "tareas"),
            News(32, tr("IA en la consola, perfiles y deshacer", "AI in the console, profiles and undo"), listOf(
                tr("Con una clave tuya, Claude, Gemini o ChatGPT contestan aquí mismo y ofrecen botones: \"alarma a las 7 y anota comprar leche\".", "With your own key, Claude, Gemini or ChatGPT answer right here and offer buttons: \"alarm at 7 and note to buy milk\"."),
                tr("Perfiles: casa, trabajo y noche, cada uno con sus favoritos, su panel y su tema. A mano o por horario. Enciéndelos en funciones.", "Profiles: home, work and night, each with its own favorites, panel and theme. By hand or on a schedule. Turn them on in features."),
                tr("Quitaste algo sin querer: ahora hay \"deshacer\", y también /deshacer.", "Removed something by mistake? There's \"undo\" now, and /undo too.")), "ia"),
            News(29, tr("Gestos, atajos y Tasker", "Gestures, shortcuts and Tasker"), listOf(
                tr("Elige qué hace cada gesto del inicio: doble toque, dos dedos, deslizar a la derecha, tocar el reloj…", "Choose what each home gesture does: double tap, two fingers, swipe right, tapping the clock…"),
                tr("Crea atajos con tu nombre: una app, una orden de la consola o algo de otra app. Van al cajón y al inicio.", "Make shortcuts with your own name: an app, a console command or something from another app. They go in the drawer and on your home screen."),
                tr("Tasker: corre sus tareas con un gesto, y deja que cambie el tema o te ponga un mensaje en el inicio.", "Tasker: run its tasks with a gesture, and let it change the theme or leave a message on your home screen.")), "gestos"),
            News(28, tr("Sudoku y notas a mano", "Sudoku and handwritten notes"), listOf(
                tr("Un sudoku nuevo cada día, el mismo para todos. Con el S Pen escribes el número en la casilla y aprende tu letra.", "A new sudoku every day, the same for everyone. With the S Pen you write the digit in the cell, and it learns your handwriting."),
                tr("Notas a mano: escribe directo en el panel, y pásalas a texto con tu IA.", "Handwritten notes: write right on the panel, and turn them into text with your AI."),
                tr("Las dos vienen apagadas: enciéndelas en funciones. También sirven con el dedo.", "Both start off: turn them on in features. They work with a finger too.")), "funciones"),
            News(26, tr("Ventas en vivo", "Live sales"), listOf(
                tr("Un widget con lo que llevas hoy, comparado con la semana pasada a la misma hora. Tócalo para ver pagos, productos y gastos.", "A widget with today's sales against last week at the same time. Tap it for payments, products and expenses."),
                tr("Pregúntale a tu tienda desde la consola: /ventas ¿qué se vendió más ayer?", "Ask your store from the console: /sales what sold the most yesterday?"),
                tr("Nueva página \"funciones\": enciende solo lo que uses. Ventas viene apagado.", "New \"features\" page: turn on only what you use. Sales starts off.")), "funciones"),
            News(23, tr("Modo auto, segunda vuelta", "Car mode, second lap"), listOf(
                tr("El mapa ya puede quedarse en horizontal aunque el teléfono tenga bloqueado el giro: activa \"girar también el mapa\".", "The map can now stay in landscape even if your phone's rotation is locked: turn on \"rotate the map too\"."),
                tr("Tus destinos arrancan la navegación mejor si eliges su dirección exacta: tócalos una vez en ajustes.", "Your places start navigating more reliably with an exact address: tap each one once in settings."),
                tr("Con la pantalla dividida en horizontal ya caben \"¿a dónde?\" y tus destinos.", "\"Where to?\" and your places now fit in landscape split screen."),
                tr("Este cuadro: cada actualización te cuenta qué cambió.", "This box: each update tells you what changed.")), "auto"),
            News(22, tr("Modo auto", "Car mode"), listOf(
                tr("Al conectarte al Bluetooth de tu auto aparece una pantalla enorme con mapa y música.", "When you connect to your car's Bluetooth, a big screen with map and music shows up.")), "auto"),
            News(21, tr("Una mano", "One hand"), listOf(tr("Acomoda el dial, las listas y los botones al alcance de tu pulgar.", "Put the dial, lists and buttons within reach of your thumb."))),
        )
        fun after(version: Int) = all().filter { it.since > version }
    }
}
