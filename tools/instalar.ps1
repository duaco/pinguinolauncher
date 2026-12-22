# Instala Pingüino Launcher en el teléfono conectado por USB y lo deja configurado.
# Requisitos: adb (platform-tools) y gh (GitHub CLI) con sesión iniciada.  Uso:  .\tools\instalar.ps1 [-Apk ruta.apk]
param([string]$Apk = "")
$ErrorActionPreference = "Stop"
$pkg = "com.duaco.pinguino"
if (-not (Get-Command adb -ErrorAction SilentlyContinue)) { throw "Falta adb. Instala 'platform-tools':  winget install Google.PlatformTools" }
if (-not $Apk) {
    $dir = Join-Path $env:TEMP "pinguino"; New-Item -ItemType Directory -Force $dir | Out-Null
    gh release download ultima --repo duaco/pinguinolauncher --pattern "pinguino.apk" --dir $dir --clobber
    if ($LASTEXITCODE) { throw "No se pudo descargar el APK" }
    $Apk = Join-Path $dir "pinguino.apk"
}
adb install -r $Apk
if ($LASTEXITCODE) { throw "adb no pudo instalar. Revisa que el telefono aparezca en 'adb devices' y que Auto Blocker de Samsung este apagado." }
adb shell cmd role add-role-holder android.app.role.HOME $pkg
adb shell cmd notification allow_listener "$pkg/$pkg.NotifService"
adb shell pm grant $pkg android.permission.READ_CALENDAR
adb shell appwidget grantbind --package $pkg --user 0
adb shell input keyevent KEYCODE_HOME
$inicio = adb shell cmd role get-role-holders android.app.role.HOME
if ("$inicio" -notmatch $pkg) { Write-Warning "Falta elegirlo como inicio: Pingüino > mantener presionado > launcher predeterminado > activar." }
Write-Host "Listo. Para volver a One UI: Ajustes > Aplicaciones > Elegir aplicaciones predeterminadas > Inicio."
