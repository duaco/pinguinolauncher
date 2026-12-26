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
for n in re.findall(r"<node [^>]*>", sys.stdin.read()):
    t=re.search(r" text=\"([^\"]*)\"",n)[1]; d=re.search(r"content-desc=\"([^\"]*)\"",n)[1]
    if re.search(sys.argv[1], t+"\n"+d, re.I):
        a,b,c,e=map(int,re.search(r"bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]",n).groups()); print((a+c)//2,(b+e)//2); break' "$1")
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
# el hueco del reemplazo, varias veces: cuántas vuelve solo
V=0; adb logcat -c; for i in 1 2 3 4 5 6; do adb install -r pinguino.apk >/dev/null; sleep 5; arriba && V=$((V+1)); sh_ input keyevent KEYCODE_HOME; sleep 2; done
echo " dato  volvió solo $V de 6; otro launcher se asomó $(adb logcat -d | grep -c 'START u0.*NexusLauncher') veces"; adb logcat -d | grep -E "Background activity (launch|start) blocked" | grep $PKG | head -2 | cut -c1-500
[ $V -ge 5 ] && ok "regresa tras reemplazarse" || bad "no regresa tras reemplazarse"
# si estabas en otra app, no interrumpe
sh_ am start -a android.settings.SETTINGS >/dev/null; sleep 3; adb install -r pinguino.apk >/dev/null; sleep 5; arriba && bad "interrumpió otra app al actualizarse" || ok "no interrumpe otra app al actualizarse"
sh_ input keyevent KEYCODE_HOME; sleep 3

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

sh_ am force-stop $PKG; sleep 5; echo "arranque: $(adb logcat -d | grep -oE "Displayed $PKG.*" | tail -1)"
sh_ dumpsys meminfo $PKG | grep -E 'TOTAL PSS|TOTAL:' | head -1
adb logcat -d -b crash > $OUT/crash.txt; adb logcat -d | grep -E "AndroidRuntime|$PKG" | tail -200 > $OUT/log.txt
grep -q "$PKG" $OUT/crash.txt && { bad "se cerró"; head -40 $OUT/crash.txt; } || ok "sin cierres"
exit $FAIL
