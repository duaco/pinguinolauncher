# Pingüino Launcher

Launcher para Android 12+ (hecho para el Galaxy S23 y S23 Ultra). Texto en vez de iconos, reloj LCD, acento naranja y un pingüino que camina sobre la hora actual. Kotlin puro, sin dependencias.

## Usarlo

| Gesto | Qué hace |
|---|---|
| **Dial: deslizar → subir → soltar** | sintoniza una letra, elige una app y la abre, sin levantar el dedo |
| Tocar el dial | abre el cajón en esa letra (★ = desde el principio) |
| Jalar hacia arriba | la pantalla se estira como una liga; al llegar al punto truena y se abre la consola, donde siguen tus favoritos (08, 09…) y luego A–Z. Si sueltas antes, rebota |
| Jalar hacia abajo | notificaciones |
| Tocar o mantener una app | onda de píxeles desde el dedo; al mantener, la fila se carga de tinta y de ella se despliega su menú |
| Izquierda | panel de módulos y widgets |
| Mantener | ajustes; sobre una app, su menú; sobre el reloj, inmersión (foco) y cambiar reloj |
| Doble toque | linterna (configurable) |

### Consola

Busca apps, calcula (`15*4+2`) y convierte (`10 km a mi`). Como en el chat de un modelo, un símbolo abre su menú:

| Símbolo | Menú |
|---|---|
| `/` | comandos: `t` `a` `foco` `evento` `fecha` `hora` `habito` `conv` `clave` `dado` `moneda` `tel` `ir` `luz` `foto` `vol` `pausa` `sig` `casa` `ventas` `sudoku` `notas` `tarea` `perfil` `deshacer` `tema` `reloj` `ia` `idioma` `mano` `auto` `ocultas` `actualizar` `config` `ayuda` (también sin la barra) |
| `@` | manda texto a un servicio o a cualquier app: `@maps tacos`, `@whatsapp ya voy` |
| `#` | ajustes del teléfono: `#wifi`, `#bateria` |
| `?` | tu IA, con ideas para empezar; con tu clave, contesta aquí mismo |
| `+` | memo; solo, muestra lo pendiente y al tocarlo se marca |

**Relojes:** lcd, flip, matriz, nixie, agujas, cinta, palabras y binario. Ajustes → reloj, o `reloj nixie` en la consola. Para crear otro: una clase `Face` y una línea en `Clocks.all` (`Faces.kt`).

**Idioma:** español o inglés, según el teléfono (en cualquier otro idioma, inglés). Para fijarlo a mano: ajustes → idioma, o `/idioma english`. En inglés los comandos también cambian (`/theme`, `/light`, `/help`), y con la barra sirven los nombres de ambos idiomas. Los textos van en pares: `tr("hola", "hello")`.

**Una mano:** ajustes → una mano, o `/mano diestro`. Tres puntos de partida (`normal` es el diseño original, `diestro`, `zurdo`) y cada pieza por separado: ancho, lado, altura y grosor del dial; lado del texto; cuántos favoritos y desde dónde se cuentan; largo del jalón; alto de las filas; qué tan abajo empiezan las listas y dónde va "cerrar". Todo está en `Hand.kt`.

**Funciones:** ajustes → funciones. Ventas, sudoku, notas a mano, perfiles, casa y modo auto se encienden o se apagan enteros, con su módulo, sus comandos y sus ajustes. Para agregar otra: una línea en `Extras.kt`.

**Ventas:** apagado de fábrica. Se conecta a un punto de venta propio sobre Odoo con tu usuario; la contraseña se usa una vez y no se guarda. Muestra lo de hoy contra la semana pasada a la misma hora y, al tocarlo, periodos, pagos, productos, gastos y la revisión del sistema. `/ventas ¿qué se vendió más ayer?` le pregunta al asistente del punto de venta. Solo lee, y solo consulta mientras miras el panel. Para probar sin servidor: `python3 tools/pos_falso.py`. Está en `Ventas.kt`.

**Sudoku:** uno nuevo cada día (el mismo en todos los teléfonos: sale de la fecha) y libres en cuatro niveles, siempre con una sola solución. Con S Pen escribes el número en la casilla; chiquito es una anotación y un garabato borra. El lector (`Pen.kt`) es una red de 1 KB entrenada con [Pen-Based Recognition of Handwritten Digits](https://archive.ics.uci.edu/dataset/81/pen+based+recognition+of+handwritten+digits) (Alpaydin y Alimoglu, CC BY 4.0) que además aprende tu letra cuando la corriges. Todo ocurre en el teléfono.

**Notas a mano:** hojas sin fondo con presión, tres tintas y borrador en el botón del S Pen. En el panel escribes directo sobre el widget. Se guardan como texto en el teléfono; solo salen si las compartes o las mandas a tu IA. Sin lápiz, dibujas con el dedo y mueves la hoja con dos.

**Gestos y atajos:** ajustes → gestos y atajos. Cada gesto del inicio hace lo que elijas: algo de Pingüino, una app, un atajo de otra app, una orden de la consola o una tarea de Tasker. Lo mismo puedes guardarlo como atajo con tu nombre; sale en el cajón y la búsqueda como una app más. Para agregar una acción: una línea y su caso en `Acts.kt`.

**Tasker:** con su permiso y "permitir acceso externo", Pingüino corre tus tareas. Al revés, la acción *plugin → Pingüino* (también en apps compatibles con plugins de Locale) cambia el tema, deja un mensaje en el inicio, empieza una inmersión, cambia de perfil, abre el modo auto o ajusta la mano, o contesta lo que encontró una tarea. Cada acción lleva una llave que solo se entrega al configurarla. Está en `Tasker.kt`.

**Tareas con tu IA:** ajustes → gestos y atajos → *tareas para la consola y tu ia*. Agrega las tareas de Tasker que quieras, qué hace cada una y qué dato pide. Se lanzan con `/tarea música: jazz`, y tu IA puede ofrecerlas como botón: solo conoce las de la lista y nada corre hasta que lo tocas. El dato llega a la tarea en `%par1`. Para que conteste, termina la tarea con *plugin → Pingüino → contestar*: sale en la plática, y tu IA la recibe con tu siguiente pregunta. Está en `Tareas.kt`.

**Modo auto:** ajustes → modo auto, o `/auto`. Elige el Bluetooth de tu auto y, al conectarse, aparece una pantalla con pocas cosas y enormes: reloj, "¿a dónde?" por voz, tus destinos, y la música como una carretera que recorre el pingüino. Funciona en vertical, en horizontal y en media pantalla junto a Google Maps o Waze. Mientras está activo, el botón de inicio regresa a ella; al desconectarse, se cierra. No necesita Android Auto. Solo lee qué dispositivo se conectó. Con el permiso *girar también el mapa*, mantiene horizontal la pantalla dividida aunque el giro del teléfono esté bloqueado, y al salir deja tu ajuste como estaba. Está en `Car.kt`.

**IA principal:** Claude, Gemini o ChatGPT. Ajustes → inteligencia artificial, o `/ia gemini`. Cambia `?`, la respuesta sugerida al buscar, mantener presionado el buscador y el doble toque. Las otras siguen en `@`. Gemini no tiene una forma documentada de recibir la pregunta: se le comparte y además queda copiada (igual en ChatGPT). Para agregar otra: una línea en `Ai.all`.

**IA en la consola:** ajustes → inteligencia artificial → en la consola. Con una clave de API tuya, `?` contesta dentro del launcher y puede ofrecer acciones ("alarma a las 7 y anota comprar leche") como botones: nada se hace hasta que los tocas. Sin clave, `?` abre su app, como siempre. La clave se paga aparte de los planes Claude Pro o ChatGPT Plus; Gemini tiene un nivel gratis en [Google AI Studio](https://aistudio.google.com/apikey), donde Google puede usar lo que escribas para mejorar sus productos. La IA solo recibe tu pregunta, la plática y la hora; la agenda, el memo, la alarma y los nombres de tus dispositivos, solo si lo permites. Las claves se quedan en el teléfono: no van en *exportar* ni en el respaldo de Google. Las tres se llaman por HTTP directo (`Mind.kt`) para que la app siga sin dependencias; la pantalla está en `Chat.kt`.

**Perfiles:** ajustes → funciones → perfiles. Casa, trabajo, noche o los que quieras; cada uno recuerda sus favoritos, su panel y su aspecto (y, si lo eliges, apps ocultas, gestos y una mano). Cambias algo y se queda en el que esté activo. Se cambia con `/perfil trabajo`, tocando la fecha del inicio, con un gesto, desde Tasker o por horario. El horario solo actúa al empezar y al terminar: si cambias a mano, se respeta. Para que un ajuste entre en los perfiles: su clave en `Profiles.groups` (`Perfiles.kt`).

**Deshacer:** al quitar un favorito, un widget, un atajo, un perfil o una nota aparece *deshacer* unos segundos. Después sigue sirviendo `/deshacer`, hasta que quites otra cosa.

**Widgets de Claude:** en la app de Claude, "Agregar a la pantalla de inicio"; o en el panel, `+ agregar` → *widget de una app* → Claude.

**Pasarlo a otro teléfono:** ajustes → exportar, y en el nuevo, importar. Los widgets de Android se vuelven a agregar a mano.

## Home Assistant

Módulo **casa** del panel (`+ agregar` → casa si no lo ves).

1. Toca *conectar* y escribe la dirección: `192.168.1.10` en tu red, o la `https://…` de Nabu Casa o tu dominio. Sin https solo se aceptan direcciones locales o de Tailscale, para no mandar el token sin cifrar.
2. Crea un token en Home Assistant: tu perfil → *Seguridad* → *Tokens de acceso de larga duración*. Pégalo.
3. Elige hasta 12 dispositivos.

Tocar el nombre acciona; tocar el valor con `›` abre brillo, temperatura, volumen o modo. Abrir cerraduras y garajes pide confirmación. En la consola: `casa sala`.
Consulta cada 15 s y solo con el panel a la vista. El token se guarda en el almacenamiento privado de la app; no va en *exportar* ni en el respaldo de Google.

La prueba contra un servidor real usa la integración `demo`: `HA_URL=… HA_TOKEN=… ./gradlew testDebugUnitTest --tests '*casaDeVerdad'`.

## Compilar

Cada push compila en GitHub Actions. Si pasa las pruebas, publica `pinguino.apk` y `version.json` en la release [`ultima`](../../releases/tag/ultima), de donde **la app se actualiza sola**: revisa una vez al día, avisa en el inicio y tú aceptas (o cuando quieras: `/actualizar` o ajustes → verificar versión, donde también puedes descargar el APK a mano). Las capturas del emulador van a la release `pruebas`. Con el teléfono por USB en Windows:

```powershell
.\tools\instalar.ps1
```

**Firma.** Lo que se publica va firmado con una llave privada guardada en el secreto `FIRMA` de GitHub (`contraseña:keystore en base64`); sin él no se publica nada. `app/firma.lineage` avala el cambio desde la llave anterior, para actualizar sin desinstalar. `app/debug.keystore` es pública: solo sirve para compilar en local, y un APK firmado con ella no puede reemplazar a la app publicada. **Guarda una copia de la llave:** si se pierde, habrá que desinstalar para poder actualizar.

## Extenderlo

| Quiero… | Archivo | Cómo |
|---|---|---|
| un tema | `Theme.kt` | una línea en `Theme.all` |
| un comando | `Console.kt` | una línea en `commands` |
| un módulo | `Modules.kt` | hereda de `Module`, regístralo en `Modules.all` |
| una frase | `Wisdom.kt` | agrégala a `creed` |

`Logic.kt` es lógica pura con pruebas. `ScreenTest` recorre la app en ambos tamaños y deja capturas en `shots/`.

Fuentes: Departure Mono e IBM Plex Mono (SIL OFL, ver `licenses/`).
