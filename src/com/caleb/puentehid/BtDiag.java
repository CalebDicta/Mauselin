package com.caleb.puentehid;

import java.util.Locale;

/**
 * Diagnóstico Bluetooth en código puro (probable en PC): qué tipo de
 * dispositivo es cada emparejado, para no elegir un teclado/mouse como
 * destino. En la captura de Caleb el destino era «MO-09 Bluetooth»
 * (su periférico) y Mauselin intentaba conectarse como HID a un mouse,
 * en bucle, mientras el escaneo OTG daba 0 dispositivos.
 *
 * Valores de BluetoothClass.Device.Major / Device (Android):
 * COMPUTER=0x0100, PHONE=0x0200, AUDIO_VIDEO=0x0400, PERIPHERAL=0x0500.
 */
public final class BtDiag {

    public static final int MAJOR_COMPUTER = 0x0100;
    public static final int MAJOR_PHONE = 0x0200;
    public static final int MAJOR_AUDIO_VIDEO = 0x0400;
    public static final int MAJOR_PERIPHERAL = 0x0500;
    public static final int MAJOR_WEARABLE = 0x0700;

    public static final int KIND_DESTINO = 0;   // tableta/teléfono/computadora
    public static final int KIND_OTRO = 1;
    public static final int KIND_PERIFERICO = 2; // teclado/mouse/mando

    private BtDiag() {}

    /** ¿El nombre suena a periférico aunque la clase venga desconocida? */
    static boolean nameLooksPeripheral(String name) {
        if (name == null) return false;
        String n = name.toLowerCase(Locale.ROOT);
        return n.contains("mouse") || n.contains("raton") || n.contains("ratón")
                || n.contains("keyboard") || n.contains("teclado")
                || n.contains("gamepad") || n.contains("joystick")
                || n.startsWith("mo-") || n.startsWith("mo ");
    }

    public static int kind(String name, int majorClass, int deviceClass) {
        if (majorClass == MAJOR_PERIPHERAL) return KIND_PERIFERICO;
        if (majorClass == MAJOR_COMPUTER || majorClass == MAJOR_PHONE) {
            return KIND_DESTINO;
        }
        if (nameLooksPeripheral(name)) return KIND_PERIFERICO;
        return KIND_OTRO;
    }

    public static boolean isPeripheral(String name, int majorClass, int deviceClass) {
        return kind(name, majorClass, deviceClass) == KIND_PERIFERICO;
    }

    /** Tipo legible para el selector. */
    public static String typeLabel(String name, int majorClass, int deviceClass) {
        if (majorClass == MAJOR_PERIPHERAL || nameLooksPeripheral(name)) {
            // Bits 0x40=teclado, 0x80=apuntador dentro de PERIPHERAL.
            boolean kb = (deviceClass & 0x40) != 0;
            boolean ptr = (deviceClass & 0x80) != 0;
            if (kb && ptr) return "teclado+mouse (periférico)";
            if (kb) return "teclado (periférico)";
            if (ptr) return "mouse (periférico)";
            return "teclado/mouse (periférico)";
        }
        if (majorClass == MAJOR_COMPUTER) return "tableta/computadora ✓ destino";
        if (majorClass == MAJOR_PHONE) return "teléfono ✓ destino";
        if (majorClass == MAJOR_AUDIO_VIDEO) return "audio/video (no es destino)";
        if (majorClass == MAJOR_WEARABLE) return "reloj/wearable (no es destino)";
        return "tipo desconocido";
    }

    /** Etiqueta completa del selector: nombre · tipo. */
    public static String spinnerLabel(String name, int majorClass, int deviceClass) {
        String n = name != null && !name.isEmpty() ? name : "Dispositivo";
        String label = n + " · " + typeLabel(name, majorClass, deviceClass);
        if (isPeripheral(name, majorClass, deviceClass)) label += " ⚠️";
        return label;
    }

    /** Aviso si el destino elegido parece periférico; "" si está bien. */
    public static String targetWarning(String name, int majorClass, int deviceClass) {
        if (!isPeripheral(name, majorClass, deviceClass)) return "";
        String n = name != null && !name.isEmpty() ? name : "Ese dispositivo";
        return "⚠️ «" + n + "» parece un teclado/mouse, no una tableta: "
                + "Mauselin no puede enviarle el puente. Elige tu Tab S9 FE "
                + "como destino (tipo tableta/computadora).";
    }

    /** Orden del selector: destinos primero, periféricos al final. */
    public static int sortRank(String name, int majorClass, int deviceClass) {
        return kind(name, majorClass, deviceClass);
    }

    /** Mensaje directo cuando no hay nada por cable OTG. */
    public static String noOtgMessage() {
        return "🔴 No hay nada por cable OTG. Si tu teclado/mouse es "
                + "Bluetooth conectado al Samsung, Mauselin no lo puede leer "
                + "por OTG; conéctalo por cable/hub OTG o dime y hacemos "
                + "modo Bluetooth.";
    }

    /**
     * Línea de diagnóstico de un HID Bluetooth conectado al teléfono.
     * Solo diagnóstico: Android no deja a una app leer ese teclado/mouse
     * Bluetooth como entrada cruda; no se promete leerlo.
     */
    public static String btHidDiagLine(String name, int majorClass, int deviceClass) {
        String n = name != null && !name.isEmpty() ? name : "Dispositivo";
        return "• " + n + " · " + typeLabel(name, majorClass, deviceClass)
                + " — conectado por Bluetooth a este teléfono "
                + "(solo diagnóstico; Mauselin no lo puede leer)";
    }

    // ---------- Reconexión con backoff (sin bucle ruidoso) ----------

    /** Espera antes del intento n (1-based): 1, 2, 4, 8, 15, 15… s.
     *  2.2: antes 6→60 s; si la tableta parpadeaba, Mauselin dormía
     *  un minuto antes de volver. Ahora reintenta rápido sin bucle. */
    public static long reconnectDelayMs(int attempt) {
        if (attempt <= 1) return 1000L;
        long delay = 1000L << Math.min(attempt - 1, 4); // 2,4,8,16
        return Math.min(delay, 15000L);
    }

    /** Registrar intento: los 3 primeros y luego cada 5, resumido. */
    public static boolean shouldLogReconnect(int attempt) {
        return attempt <= 3 || attempt % 5 == 0;
    }
}
