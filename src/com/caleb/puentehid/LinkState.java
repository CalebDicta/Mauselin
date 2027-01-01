package com.caleb.puentehid;

/**
 * Estado honesto del enlace (código puro, probable en PC): semáforo de
 * destino Bluetooth, reclamo USB en exclusiva y conteo de reportes.
 * En la 0.2 los reportes se daban por enviados sin mirar el resultado
 * de sendReport ni si había destino conectado: escribía en el Samsung
 * y nada llegaba a la tableta, sin aviso.
 */
public final class LinkState {

    private LinkState() {}

    /** Semáforo de destino: solo verde si hay conexión HID real. */
    public static String destination(boolean bridgeRunning, boolean registered,
                                     boolean connected, String targetName) {
        String name = targetName != null && !targetName.isEmpty() ? targetName : "tableta";
        if (!bridgeRunning) return "🔴 Destino: puente detenido (nada se envía)";
        if (connected) return "🟢 Destino: " + name + " conectada";
        if (!registered) return "🟡 Destino: registrando Mauselin como teclado+mouse…";
        return "🔴 Destino: sin conectar a " + name
                + " (lo que teclees NO llega a la tableta)";
    }

    /** Línea de reclamo USB en exclusiva por dispositivo. */
    public static String claimLine(String deviceLabel, int claimed, int totalHid,
                                   boolean bridgeRunning) {
        if (!bridgeRunning) {
            return "🔴 " + deviceLabel
                    + ": USB reclamado en exclusiva: no (puente detenido;"
                    + " Android lo usa en este teléfono)";
        }
        if (totalHid <= 0) {
            return "🟡 " + deviceLabel + ": sin interfaz HID que reclamar";
        }
        if (claimed >= totalHid) {
            return "🟢 " + deviceLabel + ": USB reclamado en exclusiva: sí ("
                    + claimed + "/" + totalHid + " interfaces)";
        }
        return "🔴 " + deviceLabel + ": USB reclamado en exclusiva: NO ("
                + claimed + "/" + totalHid
                + " interfaces; Android puede seguir usándolo aquí)";
    }

    /** Resumen de reportes enviados/perdidos. */
    public static String counters(long ok, long fail, long droppedNoDestination) {
        return "Reportes a la tableta: " + ok + " ok, " + fail + " fallidos, "
                + droppedNoDestination + " sin destino (no enviados)";
    }

    /** ¿Toca avisar de reporte sin destino? Primero y cada 50, sin inundar. */
    public static boolean shouldWarnDropped(long droppedCount) {
        return droppedCount == 1 || (droppedCount > 0 && droppedCount % 50 == 0);
    }
}
