package com.caleb.puentehid;

import java.io.InputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * Servidor local en el S22: recibe del lector shell (Shizuku)
 * reportes HID binarios (FastProtocol) y los envía por el puente
 * Bluetooth sin reconstruir objetos ni formatear texto en caliente.
 * Vive mientras la conexión está activa.
 */
public final class RawCaptureServer {

    /** Puerto local lector shell -> Mauselin (mismo teléfono). */
    public static final int RAW_PORT = 27183;

    private RawCaptureServer() {}

    private static volatile boolean running = false;
    private static ServerSocket server;
    public static volatile boolean readerConnected = false;
    public static volatile long rawReports = 0;
    /** Nodos del receptor agarrados con EVIOCGRAB por el lector. */
    public static volatile int grabbedCount = 0;
    public static volatile String grabbedNames = "";

    public static synchronized void start() {
        if (running) return;
        running = true;
        Thread t = new Thread(() -> {
            try {
                server = new ServerSocket(RAW_PORT, 2,
                        java.net.InetAddress.getByName("127.0.0.1"));
                BridgeService.log("Lector crudo: esperando en puerto local "
                        + RAW_PORT);
                while (running) {
                    Socket s = server.accept();
                    // 2.2: sin Nagle también en este extremo.
                    try {
                        s.setTcpNoDelay(true);
                        s.setReceiveBufferSize(16384);
                        s.setPerformancePreferences(0, 1, 0);
                    } catch (Exception ignored) {}
                    readerConnected = true;
                    BridgeService.log("🟢 Lector shell conectado: captura"
                            + " cruda activa (pantalla apagada vale)");
                    handle(s);
                    readerConnected = false;
                    grabbedCount = 0;
                    grabbedNames = "";
                    BridgeService.log("🟠 Lector shell desconectado");
                    BridgeService.stateChanged();
                }
            } catch (Exception e) {
                if (running) BridgeService.log("🔴 Servidor lector: " + e);
            }
        }, "mauselin-raw-server");
        t.setDaemon(true);
        t.setPriority(Thread.MAX_PRIORITY);
        t.start();
    }

    public static synchronized void stop() {
        running = false;
        readerConnected = false;
        grabbedCount = 0;
        grabbedNames = "";
        try { if (server != null) server.close(); } catch (Exception ignored) {}
        server = null;
    }

    private static void handle(Socket s) {
        byte[] buf = new byte[8192];
        byte[] kb = new byte[8];
        byte[] mouse = new byte[4];
        int filled = 0;
        try {
            InputStream in = s.getInputStream();
            while (running) {
                int r = in.read(buf, filled, buf.length - filled);
                if (r < 0) return;
                filled += r;
                int off = 0;
                while (filled - off >= FastProtocol.HEADER) {
                    int type = buf[off] & 0xFF;
                    int len = buf[off + 1] & 0xFF;
                    if (!FastProtocol.validHeader(type, len)) {
                        return; // trama corrupta: sesión nueva limpia
                    }
                    if (filled - off < FastProtocol.HEADER + len) break;
                    int p = off + FastProtocol.HEADER;
                    if (type == FastProtocol.TYPE_KEYBOARD) {
                        System.arraycopy(buf, p, kb, 0, 8);
                        rawReports++;
                        BridgeService.sendReportFast(
                                HidReports.REPORT_ID_KEYBOARD, kb);
                    } else if (type == FastProtocol.TYPE_MOUSE) {
                        System.arraycopy(buf, p, mouse, 0, 4);
                        rawReports++;
                        BridgeService.sendReportFast(
                                HidReports.REPORT_ID_MOUSE, mouse);
                    } else if (type == FastProtocol.TYPE_GRAB) {
                        String rest = new String(buf, p, len,
                                StandardCharsets.UTF_8).trim();
                        int sp = rest.indexOf(' ');
                        try {
                            grabbedCount = Integer.parseInt(
                                    sp < 0 ? rest : rest.substring(0, sp));
                        } catch (Exception ignored) { grabbedCount = 0; }
                        grabbedNames = sp < 0 ? "" : rest.substring(sp + 1);
                        BridgeService.stateChanged();
                    } else if (type == FastProtocol.TYPE_LOG) {
                        BridgeService.log("Lector: " + new String(buf, p,
                                len, StandardCharsets.UTF_8));
                    }
                    // TYPE_PING: latido, se ignora.
                    off += FastProtocol.HEADER + len;
                }
                int rest = filled - off;
                if (rest > 0) System.arraycopy(buf, off, buf, 0, rest);
                filled = rest;
            }
        } catch (Exception ignored) {
        } finally {
            try { s.close(); } catch (Exception ignored) {}
        }
    }
}
