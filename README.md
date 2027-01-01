# Mauselin

![Icono de Mauselin](docs/icon.png)

**Convierte tu teléfono Android en un puente para tu teclado y tu mouse.**
Mauselin toma el teclado y el mouse conectados por OTG (USB) a tu teléfono y
los reenvía por **Bluetooth HID** a una tableta u otro dispositivo, como si
estuvieran conectados directamente a él. El teléfono puede quedarse con la
pantalla apagada y bloqueado mientras escribes en la tableta.

*[English version](README.en.md)*

## El problema que resuelve

Tienes un teclado y un mouse con un solo receptor USB 2.4G, una tableta donde
quieres escribir y un teléfono. Conectar el receptor a la tableta ocupa su
puerto (que quizá necesitas para cargar) o simplemente no es práctico.
Mauselin deja el receptor en el teléfono y presenta el teléfono ante la
tableta como un dispositivo de entrada Bluetooth (teclado + mouse), con
identidad propia «Mauselin».

No existía una app que hiciera exactamente esto: capturar un HID físico por
OTG en el teléfono —sin que Android se apropie de él y sin que el cursor
aparezca en la pantalla del teléfono— y reenviarlo por Bluetooth HID con la
pantalla apagada. Mauselin nació para eso.

## Cómo funciona

```
Teclado + mouse ── receptor 2.4G ── OTG ──► Teléfono (Mauselin)
                                              │  lector Shizuku (uid shell)
                                              │  lee /dev/input y agarra el
                                              │  receptor en exclusiva
                                              │  (EVIOCGRAB): Android deja
                                              │  de verlo, sin cursor local
                                              ▼
                                        Bluetooth HID ──► Tableta
```

1. **Captura**: un lector que corre con privilegios de shell mediante
   [Shizuku](https://shizuku.rikka.app/) lee los eventos crudos de
   `/dev/input` y agarra los nodos del receptor en exclusiva
   (`EVIOCGRAB`). Por eso el mouse no aparece en la pantalla del teléfono
   y las teclas no actúan en él.
2. **Camino rápido**: los eventos viajan al puente por un socket local
   binario con `TCP_NODELAY`, sin colas ni esperas; los movimientos del
   mouse que ya llegaron se suman en un solo reporte sin añadir latencia.
3. **Bluetooth HID**: el teléfono se anuncia como dispositivo de entrada
   «Mauselin» (perfil HID clásico) con QoS ajustado para que el enlace no
   se duerma entre reportes. La tableta lo ve como «dispositivo de
   entrada» y recibe teclado y mouse como si fueran suyos.
4. **Pantalla apagada**: servicio en primer plano + wake lock parcial y
   batería sin restricciones; el puente sigue vivo con el teléfono
   bloqueado.

## Requisitos

- Teléfono Android 9 (API 28) o superior con **USB OTG (host)** y Bluetooth.
- [Shizuku](https://shizuku.rikka.app/) instalado y corriendo en el teléfono
  (se arranca por depuración inalámbrica o por cable USB; sin root).
- Teclado y/o mouse USB, o un receptor 2.4G que atienda a ambos.
- Un destino Bluetooth que acepte dispositivos de entrada HID (tableta,
  otro teléfono, computadora…).
- Permisos Bluetooth y de notificaciones; batería sin restricciones para
  Mauselin si quieres usarlo con la pantalla apagada.

## Instalación

1. Descarga [Mauselin-2.2.apk](https://github.com/CalebDicta/Mauselin/releases/download/v2.2/Mauselin-2.2.apk)
   desde la Release v2.2 (si aún no está creada, ver [DESCARGA.md](DESCARGA.md);
o compílalo, ver abajo) e instálalo en el teléfono.
2. Instala Shizuku y arráncalo (depuración inalámbrica o cable USB).
3. Abre Mauselin y toca **«Autorizar Mauselin en Shizuku»** si te lo pide;
   acepta en el diálogo de Shizuku.

## Uso

1. Conecta el receptor del teclado/mouse al teléfono por OTG.
2. En Mauselin elige la tableta como destino (empareja antes por Bluetooth
   si hace falta; la tableta debe ver a «Mauselin» como dispositivo de
   entrada).
3. Toca **«Iniciar conexión»**. La tarjeta de Shizuku debe mostrar:
   corriendo · autorizado · lector conectado · receptor agarrado en
   exclusiva. El cursor deja de salir en el teléfono.
4. Apaga y bloquea el teléfono. Escribe y mueve el mouse en la tableta.
5. Para terminar, toca **«Detener»**: el receptor se suelta y vuelve al
   teléfono.

## Límites honestos

- **Necesita Shizuku**: sin el lector con privilegios de shell, Android se
  apropia del teclado/mouse y no hay captura con pantalla apagada. Si el
  teléfono se reinicia, hay que volver a arrancar Shizuku.
- La **versión de Bluetooth la manda el hardware** de cada equipo; por
  software no se puede subir. Mauselin ajusta el QoS del enlace HID para
  que no se duerma, pero la latencia física receptor → OTG → Bluetooth →
  destino siempre existe. La meta es que no se perciba.
- Android no permite cambiar la clase de dispositivo Bluetooth (CoD): en
  algunos destinos puede salir un icono de teléfono aunque funcione como
  teclado/mouse. Es cosmético.
- Probado de verdad en un Galaxy S22 (teléfono) con una Galaxy Tab S9 FE
  (destino). Otros equipos pueden comportarse distinto según su capa de
  Android; si algo falla, la pantalla de Mauselin dice qué eslabón es
  (Shizuku, autorización, lector o agarre).
- Mauselin solo lee los eventos de tu teclado y tu mouse. No lee tu
  pantalla ni envía nada a internet; el único socket es local
  (127.0.0.1) entre el lector y la app.

## Compilar desde el código

Sin Gradle: `aapt2 + javac + d8 + zipalign + apksigner`, con pruebas en PC
incluidas en el propio script.

```bash
export JAVA_HOME=/ruta/a/jdk17
export ANDROID_SDK_ROOT=/ruta/a/android-sdk   # build-tools 34.0.0, platform 34
export MAUSELIN_KS_PASS='clave-de-tu-keystore'
./build.sh
```

Necesitas además `clang` (para el nativo de `EVIOCGRAB`, arm64 y x86_64) y
`zip`/`unzip`. La librería oficial de Shizuku 13.1.5 va en `libs/` (AAR de
Maven Central). Si no existe `mauselin.keystore`, el script crea uno nuevo
con tu clave; **tu keystore nunca debe subirse al repositorio** (ya está en
`.gitignore`).

## Estructura

- `src/` — código Java (puente HID, lector Shizuku, protocolo rápido).
- `jni/` — nativo mínimo para `EVIOCGRAB` y lectura directa.
- `res/` — recursos e icono (mouse unido por cable a un receptor Bluetooth).
- `tests/` — pruebas de lógica que corren en PC dentro de `build.sh`.
- `libs/` — Shizuku API 13.1.5 (oficial).
- `release/` — APK firmado de la versión 2.2.

## Licencia

[MIT](LICENSE). Úsalo, mejóralo y compártelo.

---

Hecho por **Caleb** — porque no existía y hacía falta.
