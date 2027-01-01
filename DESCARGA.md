# Descargar Mauselin

## APK lista para instalar

La forma directa es la Release v2.2:
<https://github.com/CalebDicta/Mauselin/releases/download/v2.2/Mauselin-2.2.apk>

## Si la Release aún no está creada

Todo el proyecto, incluida la APK, está en este repositorio. Los
binarios viajan como texto base64 (`*.b64`) porque la herramienta de
publicación solo acepta texto; se restauran en un paso:

1. Descarga el repositorio (botón **Code → Download ZIP**) y
   descomprímelo.
2. Ejecuta `sh restaurar-binarios.sh` (Linux, macOS o Termux en
   Android). En Windows, con Git Bash o WSL, el mismo comando.
3. Instala `release/Mauselin-2.2.apk` en el teléfono. Su SHA-256 se
   verifica solo contra `release/SHA256SUMS.txt`.

Solo la APK, sin bajar todo: descarga
`release/Mauselin-2.2.apk.b64` y decodifícalo:

```sh
base64 -d Mauselin-2.2.apk.b64 > Mauselin-2.2.apk
```

## Para el mantenedor: crear la Release

En GitHub: **Releases → Create a new release**, etiqueta `v2.2`,
título «Mauselin 2.2», adjunta `Mauselin-2.2.apk` y publica. Con eso
el enlace directo de arriba queda activo para todo el mundo.
