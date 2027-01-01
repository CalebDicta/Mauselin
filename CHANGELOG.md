# Cambios

## 2.2
- Rendimiento: protocolo binario con TCP_NODELAY (fuera Nagle y el hex),
  camino caliente sin logs ni refrescos de UI por reporte, QoS HID para que
  el enlace no se duerma, reconexión rápida y una sola fuente de captura.

## 2.1
- Shizuku de verdad: librería oficial 13.1.5, autorización dentro de
  Shizuku, lector UserService y agarre exclusivo del receptor (EVIOCGRAB),
  para que el cursor no salga en el teléfono.

## 2.0
- Interfaz limpia: solo Shizuku, OTG, destino y un botón de conexión.

## 1.0
- Primera versión funcional: teclado y mouse por OTG reenviados por
  Bluetooth HID a la tableta.
