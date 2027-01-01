package com.caleb.puentehid;

import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Lector crudo que corre como uid shell en el S22 (vía Shizuku /
 * depuración, app_process con el APK de Mauselin en el CLASSPATH).
 * Lee el receptor 2.4G de /dev/input con la pantalla
 * apagada y el teléfono bloqueado, y pasa reportes HID a Mauselin
 * por socket local TCP. Protocolo de líneas:
 *   K <hex8>   reporte teclado
 *   M <hex4>   reporte mouse
 *   L <texto>  registro
 */
public final class ShellMain {

    private ShellMain() {}

    public static void main(String[] args) {
        while (true) {
            try {
                runOnce();
            } catch (Exception e) {
                System.out.println("ShellMain: " + e);
            }
            try { Thread.sleep(2000); } catch (InterruptedException ignored) {}
        }
    }

    private static void runOnce() throws Exception {
        Socket socket = new Socket("127.0.0.1", RawCaptureServer.RAW_PORT);
        final OutputStream out = socket.getOutputStream();
        send(out, "L lector shell conectado (uid "
                + android.os.Process.myUid() + ")");
        List<ShizukuShellReader.Node> nodes = ShizukuShellReader.enumerate();
        for (ShizukuShellReader.Node n : nodes) {
            send(out, "L nodo " + n.path + " «" + n.name + "» score=" + n.score);
        }
        ShizukuShellReader.Node best = ShizukuShellReader.bestReceiver(nodes);
        if (best == null) {
            send(out, "L 🔴 sin receptor en /dev/input todavía;"
                    + " conecta el OTG y reintento en 2 s");
            socket.close();
            Thread.sleep(2000);
            return;
        }
        send(out, "L 🟢 leyendo en crudo " + best.path + " «" + best.name + "»");
        ShizukuShellReader.readLoop(best, new ShizukuShellReader.Sink() {
            @Override public void onKeyboard(HidReports.KeyboardState st, String node) {
                quietSend(out, "K " + hex(st.toReport()));
            }
            @Override public void onMouse(HidReports.MouseState st, String node) {
                for (byte[] r : st.toReports()) quietSend(out, "M " + hex(r));
            }
            @Override public void onLog(String line) {
                quietSend(out, "L " + line);
            }
        });
        socket.close();
    }

    private static String hex(byte[] r) {
        StringBuilder sb = new StringBuilder();
        for (byte b : r) sb.append(String.format("%02x", b & 0xFF));
        return sb.toString();
    }

    private static void send(OutputStream out, String line) throws Exception {
        synchronized (out) {
            out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
        }
    }

    private static void quietSend(OutputStream out, String line) {
        try { send(out, line); } catch (Exception ignored) {}
    }
}
