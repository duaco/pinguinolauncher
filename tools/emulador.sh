#!/usr/bin/env bash
# Recorre el launcher en un Android real (emulador o teléfono conectado) y falla si se cierra.
set -u
PKG=com.duaco.pinguino; OUT=emu; mkdir -p $OUT; FAIL=0
sh_() { adb shell "$@"; }
shot() { sleep "${2:-1}"; adb exec-out screencap -p > "$OUT/$1.png"; }
ok() { echo "ok    $1"; }; bad() { echo "FALLO $1"; FAIL=1; }
dump() { sh_ uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb exec-out cat /sdcard/u.xml; }
tap() { # toca el primer nodo cuyo texto o descripción coincide
  local c; c=$(dump | python3 -c '
import re,sys
from xml.etree import ElementTree as T
for n in T.fromstring(sys.stdin.read().strip()).iter("node"):
    if re.search(sys.argv[1], n.get("text","")+"\n"+n.get("content-desc",""), re.I):
        a,b,c,e=map(int,re.findall(r"\d+",n.get("bounds"))); print((a+c)//2,(b+e)//2); break' "$1")
  if [ -n "$c" ]; then sh_ input tap $c; sleep 1; else bad "no encuentro '$1'"; fi; }

# 1080×2340 a 480 dpi = Galaxy S23
sh_ wm size 1080x2340; sh_ wm density 480; sleep 3
adb install -r viejo.apk; adb logcat -c
# recién arrancado, el emulador va lento y el cambio de rol puede agotar su tiempo: se reintenta
for i in 1 2 3 4 5; do
  sh_ cmd role add-role-holder android.app.role.HOME $PKG
  sh_ cmd role get-role-holders android.app.role.HOME | grep -q $PKG && break; sleep 8
done
sh_ cmd notification allow_listener $PKG/$PKG.NotifService
sh_ pm grant $PKG android.permission.READ_CALENDAR
sh_ appwidget grantbind --package $PKG --user 0
sh_ input keyevent KEYCODE_HOME; sleep 6
sh_ cmd notification post -t Prueba tag "hola" >/dev/null
shot 1-inicio
sh_ dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity' | grep -q $PKG && ok "es el inicio" || bad "no es el inicio"

# se actualiza sola: de la versión 1 a la recién compilada, desde un servidor local
arriba() { sh_ dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity' | grep -q $PKG; }
version() { sh_ dumpsys package $PKG | grep -m1 -oE 'versionCode=[0-9]+' | cut -d= -f2; }
NEW=$(python3 -c 'import json; print(json.load(open("version.json"))["code"])')
python3 -m http.server 8099 >/dev/null 2>&1 & WEB=$!
sh_ appops set $PKG REQUEST_INSTALL_PACKAGES allow; sleep 2; sh_ input keyevent KEYCODE_HOME; sleep 4
sh_ input swipe 540 1800 540 1000 200; sleep 2; tap 'for commands'; sh_ input text "/update"; sleep 1; sh_ input keyevent KEYCODE_ENTER; sleep 3
shot 1b-ofrece 0; tap '^install$'; sleep 6; shot 1c-confirma 0
# Android puede pedir confirmación o no, según quién instaló la versión anterior
[ "$(version)" = "$NEW" ] || tap '^(update|install)$'
for i in 1 2 3 4 5 6 7 8 9 10; do [ "$(version)" = "$NEW" ] && break; sleep 2; done
[ "$(version)" = "$NEW" ] && ok "se actualizó sola a la $NEW" || { bad "no se actualizó: sigue en $(version)"; adb install -r pinguino.apk; }
kill $WEB; sleep 6; shot 1d-actualizada 0
sh_ dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity' | grep -q $PKG && ok "vuelve al inicio tras actualizarse" || echo " aviso Android dejó otro launcher tras actualizar"
sh_ input keyevent KEYCODE_HOME; sleep 3; arriba && ok "sigue siendo el predeterminado" || bad "dejó de ser el predeterminado"
dump | grep -q "text=\"what's new" || dump | grep -qi "what's new" && ok "cuenta las novedades" || bad "no muestra las novedades"; shot 1e-novedades 0
tap '^got it$'; sh_ input keyevent KEYCODE_HOME; sleep 2; dump | grep -qi "got it" && bad "las novedades vuelven a salir" || ok "las novedades salen una vez"

# el dial, en un solo gesto: bajar → sintonizar → subir → soltar
B=$(dump | grep -o 'content-desc="App dial[^>]*' | grep -o 'bounds="[^"]*"' | grep -oE '[0-9]+' | tr '\n' ' '); echo "dial: $B"
[ -n "$B" ] || { bad "no se ve el dial"; adb logcat -d | grep -E "AndroidRuntime|$PKG" | tail -60 | tee $OUT/log.txt; exit 1; }
set -- $B
Y=$(( ($2 + $4) / 2 )); X=$(( $1 + ($3 - $1) * 147 / 1000 )) # C: la primera letra en la imagen del emulador
U=$(( $2 - 699 ))                      # cuarta app hacia arriba: Clock
sh_ "input motionevent DOWN $X $Y; input motionevent MOVE $X $(( $2 - 200 )); input motionevent MOVE $((X+40)) $(( $2 - 400 )); input motionevent MOVE $((X+90)) $U"
shot 2-dial 0
sh_ input motionevent UP $((X+90)) $U; sleep 6; shot 3-abierta
sh_ dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity' | tee /dev/stderr | grep -q deskclock && ok "el dial abrió una app" || bad "el dial no abrió nada"

sh_ input keyevent KEYCODE_HOME; sleep 4
sh_ input swipe 540 1700 540 1500 200; sleep 1; dump | grep -qi "close ×" && bad "un jalón corto abrió la consola" || ok "un jalón corto rebota"
sh_ "input motionevent DOWN 540 1500; input motionevent MOVE 540 1400; input motionevent MOVE 540 1300; input motionevent MOVE 540 1100; input motionevent MOVE 540 940"; shot 4-jalar 0; sh_ input motionevent UP 540 940; sleep 1
dump | grep -qi "close ×" && bad "a 186 dp ya abrió" || ok "a 186 dp aún no abre"
sh_ "input motionevent DOWN 540 1150; sleep 0.3"; shot 4b-presionada 0; sleep 1; shot 4c-menu 0; sh_ input motionevent UP 540 1150
dump | grep -qiE "uninstall" && ok "mantener despliega el menú" || bad "mantener no abre el menú"; sh_ input keyevent KEYCODE_BACK; sleep 1
sh_ input swipe 540 1800 540 1130 200; shot 4-consola 2
dump | grep -qi "close ×" && ok "deslizar arriba abre la consola" || bad "deslizar arriba no abre la consola"
T=$(dump | grep -o 'class="android.widget.EditText"[^>]*' | grep -o 'bounds="[^"]*"' | head -1 | grep -oE '[0-9]+' | xargs)
set -- $T; sh_ input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 )); sleep 2
sh_ input text "se"; shot 5-busqueda 2
sh_ input keyevent KEYCODE_DEL KEYCODE_DEL; sh_ input text "/"; shot 5b-comandos 2; dump | grep -q 'text="/tel"\|text="/t"' && ok "la barra muestra los comandos" || bad "la barra no muestra comandos"
sh_ input keyevent KEYCODE_DEL; sh_ input text "/dice"; sleep 1; sh_ input keyevent KEYCODE_ENTER; sleep 1; shot 5c-dado 0; sleep 3; shot 5d-dado 0; dump | grep -q 'tap to throw again' && ok "el dado cae y da un resultado" || bad "el dado no terminó"
sh_ input keyevent KEYCODE_HOME; sleep 2
# una mano: cambia con un comando y vuelve al diseño original
hand() { sh_ input swipe 540 1500 540 700 300; sleep 2; dump | grep -q EditText || bad "no abrió la consola"; tap 'for commands'; sh_ input text "/hand%s$1"; sleep 1; sh_ input keyevent KEYCODE_ENTER; sleep 2; }
hand righty; shot 5e-diestro 0; hand normal; shot 5f-normal 0; dump | grep -q 'search, calculate, ask' && ok "una mano: ida y vuelta" || bad "una mano no volvió al inicio"
sh_ input keyevent KEYCODE_HOME; sleep 2
sh_ input swipe 900 1200 150 1200 150; shot 6-panel
tap '^\+ add'; shot 7-agregar 0; tap '^widget$'; shot 8-apps 0
tap '^google$'; shot 9-widgets 0; tap '^[0-9]+×[0-9]+$'; shot 10-panel-con-widget 4
# uno con pantalla de configuración: debe abrirse (Android 14+ la bloquea si no se autoriza)
tap '^\+ add'; tap '^widget$'; tap '^clock$'; tap '^digital$'; shot 10b-configuracion 4
adb logcat -d | grep -q 'Background activity launch blocked.*callingPackage: android;' && bad "el sistema bloqueó la configuración" || ok "configuración de widget permitida"
sh_ input keyevent KEYCODE_BACK; sleep 1
sh_ dumpsys appwidget | grep -A4 "hostId.*$PKG" | head -5
N=$(sh_ dumpsys appwidget | sed -n '/^Widgets:/,/^Hosts:/p' | grep -c "$PKG"); [ "$N" -gt 0 ] && ok "widget de Android alojado" || bad "no quedó ningún widget"
sh_ input keyevent KEYCODE_HOME; sleep 1; sh_ input swipe 540 1000 540 1700 150; shot 11-notificaciones 2; sh_ dumpsys window | grep mCurrentFocus | grep -q NotificationShade && ok "deslizar abajo abre las notificaciones" || bad "deslizar abajo no abre las notificaciones"; sh_ cmd statusbar collapse; sleep 1
sh_ cmd uimode night yes; shot 12-noche 8
# 1440×3088 a 600 dpi = Galaxy S23 Ultra
sh_ wm size 1440x3088; sh_ wm density 600; sleep 4; sh_ input keyevent KEYCODE_HOME; shot 13-ultra 3

# el mismo launcher en español, solo cambiando el idioma de la app
dump | grep -q 'search, calculate, ask' && ok "en inglés con el teléfono en inglés" || bad "no está en inglés"
sh_ cmd locale set-app-locales $PKG --user 0 --locales es-MX; sleep 4; shot 14-espanol 1
dump | grep -q 'buscar, calcular, preguntar' && ok "en español al cambiar el idioma" || bad "no cambió a español"
sh_ cmd locale set-app-locales $PKG --user 0 --locales ''

# modo auto: el Bluetooth del auto se simula como lo avisa el sistema (hace falta root, que el emulador tiene)
sh_ wm size 1080x2340; sh_ wm density 480; adb root >/dev/null; adb wait-for-device; sleep 3
X=/data/data/$PKG/shared_prefs/pinguino.xml
# prefs clave=valor…: cambia ajustes de la app. Se editan aquí: el sed del emulador a veces truena
prefs() { adb exec-out cat $X > p.xml; python3 - "$@" <<'PY'
import sys
from xml.etree import ElementTree as T
t = T.parse("p.xml"); r = t.getroot()
for a in sys.argv[1:]:
    k, v = a.split("=", 1)
    for e in r.findall("string"):
        if e.get("name") == k: r.remove(e)
    T.SubElement(r, "string", name=k).text = v
t.write("p.xml", encoding="utf-8", xml_declaration=True)
PY
  adb push p.xml /data/local/tmp/p.xml >/dev/null; sh_ "cat /data/local/tmp/p.xml > $X"; }
matar() { sh_ "kill -9 \$(pidof $PKG)"; }
sh_ "sed 's#</map>#<string name=\"carDevices\">{\&quot;AA\&quot;:\&quot;SYNC\&quot;}</string><string name=\"carPlaces\">[[\&quot;casa\&quot;,\&quot;Golden Gate Bridge\&quot;]]</string></map>#' $X > /data/local/tmp/p.xml; cat /data/local/tmp/p.xml > $X; kill -9 \$(pidof $PKG)"
sh_ input keyevent KEYCODE_HOME; sleep 5
bt() { sh_ am broadcast -a android.bluetooth.device.action.ACL_$1 -n $PKG/.CarReceiver --es prueba AA >/dev/null; sleep "${2:-5}"; }
top() { sh_ dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity'; }
auto() { top | grep -q CarActivity; }
bt CONNECTED; auto && ok "auto: se abre desde el inicio" || bad "auto: no se abrió desde el inicio: $(top)"; shot 15-auto 0
bt DISCONNECTED; auto && bad "auto: no se cerró al desconectar" || ok "auto: se cierra al desconectar"
sh_ am start -a android.settings.SETTINGS >/dev/null; sleep 4; adb logcat -c; bt CONNECTED
if auto; then ok "auto: se abre sobre otra app sin permiso extra"; else echo " dato  auto: sin permiso extra Android no lo deja: $(adb logcat -d | grep -E 'Background activity (launch|start) blocked' | grep -c $PKG)"
  sh_ input keyevent KEYCODE_HOME; sleep 3; auto && ok "auto: aparece al tocar inicio" || bad "auto: no aparece al tocar inicio"
  bt DISCONNECTED; sh_ appops set $PKG SYSTEM_ALERT_WINDOW allow; sh_ am start -a android.settings.SETTINGS >/dev/null; sleep 4; bt CONNECTED; auto && ok "auto: con el permiso se abre sobre otra app" || bad "auto: ni con el permiso se abre"; fi
adb emu rotate >/dev/null; sleep 4; shot 16-auto-horizontal 0; adb emu rotate; adb emu rotate; adb emu rotate; sleep 4
tap '^map$'; sleep 12; shot 17-auto-mapa 0; sh_ dumpsys activity activities | grep -E 'mWindowingMode=multi-window|windowingMode=multi-window|mode=multi-window' | grep -c . | sed 's/^/ dato  auto: tareas en pantalla dividida: /'
sh_ dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' | head -3
sh_ input keyevent KEYCODE_HOME; sleep 4; auto && ok "auto: inicio regresa a la pantalla del auto" || bad "auto: inicio no regresa: $(top)"; shot 18-auto-regreso 0
bt DISCONNECTED 3; sh_ input keyevent KEYCODE_SLEEP; sleep 3; bt CONNECTED; sh_ dumpsys power | grep -q 'mWakefulness=Awake' && ok "auto: enciende la pantalla" || bad "auto: no encendió la pantalla"; shot 19-auto-dormido 0
sh_ input keyevent KEYCODE_WAKEUP; sh_ wm dismiss-keyguard; tap '^exit ×'; sleep 3; auto && bad "auto: salir no sale" || ok "auto: salir vuelve al inicio"
bt DISCONNECTED 2

# con el giro del teléfono bloqueado en vertical y el modo auto en horizontal
giro() { sh_ dumpsys display | grep -m1 -oE 'mCurrentOrientation=[0-9]' | cut -d= -f2; }
ajuste() { echo "$(sh_ settings get system accelerometer_rotation),$(sh_ settings get system user_rotation)"; }
MAPS=com.google.android.apps.maps; sh_ am force-stop $MAPS
for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION POST_NOTIFICATIONS; do sh_ pm grant $MAPS android.permission.$p; done
sh_ cmd location set-location-enabled true; adb emu geo fix -122.4783 37.7955 >/dev/null
sh_ settings put system accelerometer_rotation 0; sh_ settings put system user_rotation 0
sh_ "sed 's#</map>#<string name=\"carTurn\">horizontal</string><string name=\"carLeft\">0</string></map>#; s#<string name=\"carLeft\">[1-9][0-9]*</string>##' $X > /data/local/tmp/p.xml; cat /data/local/tmp/p.xml > $X; kill -9 \$(pidof $PKG)"
sh_ input keyevent KEYCODE_HOME; sleep 5; sh_ appops set $PKG WRITE_SETTINGS deny
bt CONNECTED; tap '^map$'; sleep 10; echo " dato  sin permiso, al abrir el mapa el giro queda en $(giro) (0 = vertical)"; shot 20-giro-sin 0
tap '^skip$'; bt DISCONNECTED; sh_ appops set $PKG WRITE_SETTINGS allow; sh_ input keyevent KEYCODE_HOME; sleep 3
bt CONNECTED; tap '^map$'; sleep 10; G=$(giro); case "$G" in 1|3) ok "auto: el mapa se queda en horizontal";; *) bad "auto: el mapa giró a $G";; esac; shot 21-giro-con 0
[ "$(ajuste)" = "0,0" ] && bad "auto: no cambió el ajuste de giro" || ok "auto: ajuste de giro durante el viaje: $(ajuste)"
sh_ input tap 250 300; sleep 1; tap '^home$' # uiautomator solo ve la mitad que tiene el foco: primero, la nuestra
textos() { dump | grep -oE ' (text|content-desc)="[^"]+"' | cut -d'"' -f2 | sort -u | head -25 | tr '\n' '|' | cut -c1-400; }
sleep 14; shot 22-navega-1 0; echo " dato  Maps muestra: $(textos)"
# el aviso de la primera vez que se navega
for t in '^(got it|ok|accept|start)$'; do dump | grep -qiE 'text="(got it|ok|accept|start)"' && tap "$t"; done; sleep 8; shot 22-navega-2 0; echo " dato  Maps muestra: $(textos)"
sh_ am start -a android.intent.action.VIEW -d "'google.navigation:q=37.8199,-122.4783&mode=d'" $MAPS >/dev/null; sleep 12; shot 22-navega-3 0; echo " dato  con el punto exacto: $(textos)"
sh_ dumpsys activity services $MAPS | grep -E 'ServiceRecord|isForeground=true' | grep -i -B1 'isForeground=true' | cut -c1-160 | sed 's/^/ dato  /'
bt DISCONNECTED 4; [ "$(ajuste)" = "0,0" ] && ok "auto: el giro queda como estaba" || bad "auto: el giro quedó en $(ajuste)"; sh_ am force-stop $MAPS

# ventas: con un punto de venta de mentira y la conexión ya hecha
python3 tools/pos_falso.py 8098 & POS=$!
V=/data/data/$PKG/shared_prefs/ventas.xml
echo '<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><string name="url">http://10.0.2.2:8098</string><string name="who">Demo</string><string name="refresh">r</string><string name="pass">viejo</string><int name="uid" value="7" /></map>' > v.xml; adb push v.xml /data/local/tmp/v.xml >/dev/null
prefs extra.ventas=sí 'panel=[{"t":"m","id":"ventas"}]'; sh_ "cat /data/local/tmp/v.xml > $V; chown \$(stat -c %u:%g $X) $V; restorecon $V"; matar
sh_ input keyevent KEYCODE_HOME; sleep 5; sh_ input swipe 900 900 150 900 150; sleep 6
dump | grep -oE 'Sales: \$[0-9,]+, [0-9]+ tickets' | head -1 | grep . && ok "ventas: el widget trae los datos" || bad "ventas: el widget no trae datos: $(dump | grep -oE 'Sales: [^"]*' | head -1)"; shot 23-ventas 0
tap 'Sales: '; sleep 4; dump | grep -q 'average ticket' && ok "ventas: abre el detalle" || bad "ventas: no abre el detalle"; shot 24-ventas-detalle 0; kill $POS

# lápiz: sudoku y notas
prefs extra.sudoku=sí extra.notas=sí 'panel=[{"t":"m","id":"notas"},{"t":"m","id":"sudoku"}]'; matar
sh_ input keyevent KEYCODE_HOME; sleep 5; sh_ input swipe 900 1500 150 1500 150; sleep 3
sh_ input stylus swipe 200 650 800 650 300; sh_ input stylus swipe 200 720 600 860 300; sleep 2; shot 25-notas 0
N=$(sh_ "cat /data/data/$PKG/files/notas/*.txt" 2>/dev/null | grep -cE '^0 60 '); [ "$N" = 2 ] && ok "notas: el lápiz escribe en el widget" || bad "notas: esperaba 2 trazos y hay '$N'"
tap "Today's sudoku"; sleep 4
box() { dump | python3 -c '
import re,sys
from xml.etree import ElementTree as T
for n in T.fromstring(sys.stdin.read().strip()).iter("node"):
    m=re.match(r"Sudoku .*?(\d+)/81",n.get("content-desc",""))
    if m: print(m[1],*re.findall(r"\d+",n.get("bounds"))); break'; }
read -r A L T R B <<< "$(box)"; C=$(( (R-L)/9 )); Y=$(( B-(R-L)+C/5 ))
for i in 0 1 2 3 4 5 6 7 8; do x=$(( L+C*i+C/2 )); sh_ input stylus swipe $x $Y $x $(( Y+C*3/5 )) 150; done; sleep 2; shot 26-sudoku 0
read -r D _ <<< "$(box)"; [ "${D:-0}" -gt "${A:-99}" ] && ok "sudoku: lee lo que escribe el lápiz ($A → $D)" || bad "sudoku: no leyó el lápiz ($A → $D)"

# en reposo no debe trabajar: tiempo de CPU en 10 s, en centésimas
cpu() { sh_ "cat /proc/\$(pidof $PKG)/stat" | awk '{print $14+$15}'; }
sh_ input keyevent KEYCODE_HOME; sleep 8; C0=$(cpu); sleep 10; C1=$(cpu); [ $((C1-C0)) -lt 100 ] && ok "en reposo casi no trabaja ($((C1-C0)) de 1000)" || bad "trabaja en reposo: $((C1-C0)) de 1000"

# gestos y atajos
prefs gClock=rapidos 'mine=[{"id":1,"n":"Mi atajo","a":"cmd:/theme lcd"}]'; matar
sh_ input keyevent KEYCODE_HOME; sleep 5
sh_ dumpsys shortcut | grep -q 'Mi atajo' && ok "atajos: publicados para el resto del teléfono" || bad "atajos: no se publicaron"
sh_ am start -n $PKG/.DoActivity --es act sudoku >/dev/null; sleep 4; dump | grep -q 'Sudoku' && ok "atajos: uno abierto desde fuera hace lo suyo" || bad "atajos: no abrió el sudoku"; sh_ input keyevent KEYCODE_HOME; sleep 2
sh_ input tap 540 420; sleep 3; shot 27-rapidos 0; sh_ dumpsys window | grep mCurrentFocus | grep -q NotificationShade && ok "gestos: tocar el reloj abre los ajustes rápidos" || bad "gestos: no abrió los ajustes rápidos"; sh_ cmd statusbar collapse; sleep 2
sh_ am start -a com.twofortyfouram.locale.intent.action.EDIT_SETTING -n $PKG/.PluginEdit >/dev/null; sleep 3; shot 28-plugin 0; dump | grep -q 'show a message' && ok "tasker: se configura" || bad "tasker: no abrió su pantalla"; sh_ input keyevent KEYCODE_HOME; sleep 2

# ia en la consola, perfiles y deshacer
prefs ai=claude extra.perfiles=sí 'profiles=[{"id":"1","n":"home","d":[],"f":0,"t":0,"x":{}},{"id":"2","n":"work","d":[],"f":0,"t":0,"x":{"themeDay":"lcd","themeNight":"lcd"}}]' profNow=1 profDue=; matar
sh_ input keyevent KEYCODE_HOME; sleep 5; sh_ am start -n $PKG/.DoActivity --es act perfil >/dev/null; sleep 4; tap '^work'; sleep 5; dump | grep -q 'WORK' && ok "perfiles: cambia y lo muestra en la fecha" || bad "perfiles: no cambió"; shot 29-perfil 0
sh_ am start -n $PKG/.DoActivity --es act perfil >/dev/null; sleep 4; tap '^adjust'; sleep 3; tap '^work'; sleep 2; tap '^delete'; sleep 2; shot 30-deshacer 0; tap '^undo'; sleep 2
dump | grep -q 'text="work"' && ok "deshacer: el perfil eliminado vuelve" || bad "deshacer: no volvió"; sh_ input keyevent KEYCODE_HOME; sleep 2
# la IA de verdad, con una clave que no sirve: prueba la conexión y que el error se entienda
I=/data/data/$PKG/shared_prefs/ia.xml
echo '<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><string name="key.claude">sk-no-sirve</string></map>' > ia.xml; adb push ia.xml /data/local/tmp/ia.xml >/dev/null
sh_ "cat /data/local/tmp/ia.xml > $I; chown \$(stat -c %u:%g $X) $I; restorecon $I"; matar; sh_ input keyevent KEYCODE_HOME; sleep 5
sh_ am start -n $PKG/.DoActivity --es act ia >/dev/null; sleep 4; sh_ input text hola; sleep 1; sh_ input keyevent KEYCODE_ENTER; sleep 8; shot 31-ia 0
dump | grep -q "key isn" && ok "ia: habla con Anthropic y explica la clave mala" || bad "ia: $(textos)"; sh_ input keyevent KEYCODE_HOME; sleep 2

sh_ am force-stop $PKG; sleep 5; echo "arranque: $(adb logcat -d | grep -oE "Displayed $PKG.*" | tail -1)"
sh_ dumpsys meminfo $PKG | grep -E 'TOTAL PSS|TOTAL:' | head -1
adb logcat -d -b crash > $OUT/crash.txt; adb logcat -d | grep -E "AndroidRuntime|$PKG" | tail -200 > $OUT/log.txt
grep -q "$PKG" $OUT/crash.txt && { bad "se cerró"; head -40 $OUT/crash.txt; } || ok "sin cierres"
exit $FAIL
