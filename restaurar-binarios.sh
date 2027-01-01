#!/bin/sh
# Restaura los binarios de Mauselin (APK, icono, librerías Shizuku)
# desde su copia en texto base64 (*.b64) incluida en el repositorio.
# Uso: sh restaurar-binarios.sh
set -eu
cd "$(dirname "$0")"
find . -path ./.git -prune -o -name '*.b64' -print | while read -r f; do
  base64 -d "$f" > "${f%.b64}"
  echo "restaurado: ${f%.b64}"
done
cd release && sha256sum -c SHA256SUMS.txt
echo "Listo: instala release/Mauselin-2.2.apk en el teléfono."
