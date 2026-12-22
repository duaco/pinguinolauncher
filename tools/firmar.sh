#!/usr/bin/env bash
# firmar.sh <entrada.apk> <salida.apk>: firma con la llave privada, avalada por la anterior (app/firma.lineage) para que se pueda actualizar sin desinstalar.
# FIRMA = "contraseña:keystore en base64"; vive solo en los secretos de GitHub.
set -eu
: "${FIRMA:?Falta el secreto FIRMA}"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"; SIGN=$(ls "$SDK"/build-tools/*/apksigner | sort -V | tail -1)
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT; umask 077
export NUEVA="${FIRMA%%:*}" VIEJA=android
printf %s "${FIRMA#*:}" | tr -d '[:space:]' | base64 -d > "$T/k.p12"
"$SIGN" sign --lineage app/firma.lineage --rotation-min-sdk-version 28 --out "$2" \
  --ks app/debug.keystore --ks-key-alias androiddebugkey --ks-pass env:VIEJA \
  --next-signer --ks "$T/k.p12" --ks-key-alias pinguino --ks-pass env:NUEVA "$1"
"$SIGN" verify --min-sdk-version 31 --print-certs "$2" | grep -i 'SHA-256 digest'
# debe quedar a nombre de la llave nueva, no de la pública
"$SIGN" verify --min-sdk-version 31 --print-certs "$2" | grep -q 'CN=Pinguino Launcher'
