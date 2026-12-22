# Pingüino Launcher

Launcher para Android 12+ (hecho para el Galaxy S23 y S23 Ultra). Texto en vez de iconos, reloj LCD, acento naranja y un pingüino que camina sobre la hora actual. Kotlin puro, sin dependencias.

## Usarlo

| Gesto | Qué hace |
|---|---|
| **Dial: deslizar → subir → soltar** | sintoniza una letra, elige una app y la abre, sin levantar el dedo |
| Tocar el dial | abre el cajón en esa letra (★ = desde el principio) |
| Arriba / abajo | consola con teclado / notificaciones |
| Izquierda | panel de módulos y widgets |
| Mantener | ajustes; sobre una app, su menú; sobre el reloj, inmersión (foco) |
| Doble toque | linterna (configurable) |

La consola busca apps y además: `15*4+2`, `?pregunta` (Claude), `+nota`, `t 10`, `a 7:30`, `foco 32`, `g`, `m`, `yt`, `tel`, `tema`, `luz`, `wifi`, `bt`, `ocultas`, `config`, `ayuda`.

**Widgets de Claude:** en la app de Claude, "Agregar a la pantalla de inicio"; o en el panel, `+ agregar` → *widget de una app* → Claude.

**Pasarlo a otro teléfono:** ajustes → exportar, y en el nuevo, importar. Los widgets de Android se vuelven a agregar a mano.

## Compilar

Cada push compila en GitHub Actions y publica `pinguino.apk` en la release [`ultima`](../../releases/tag/ultima). Con el teléfono por USB en Windows:

```powershell
.\tools\instalar.ps1
```

El APK se firma con la llave de desarrollo `app/debug.keystore` para que cada versión actualice a la anterior. Si algún día haces público el repo o publicas la app, usa una llave propia (`KEYSTORE_FILE`, `KEYSTORE_PASS`, `KEY_ALIAS`).

## Extenderlo

| Quiero… | Archivo | Cómo |
|---|---|---|
| un tema | `Theme.kt` | una línea en `Theme.all` |
| un comando | `Console.kt` | una línea en `commands` |
| un módulo | `Modules.kt` | hereda de `Module`, regístralo en `Modules.all` |
| una frase | `Wisdom.kt` | agrégala a `creed` |

`Logic.kt` es lógica pura con pruebas. `ScreenTest` recorre la app en ambos tamaños y deja capturas en `shots/`.

Fuentes: Departure Mono e IBM Plex Mono (SIL OFL, ver `licenses/`).
