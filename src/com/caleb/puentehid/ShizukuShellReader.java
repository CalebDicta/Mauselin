package com.caleb.puentehid;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Lector evdev pensado para correr como proceso de usuario shell
 * de Shizuku (uid shell, grupo input): enumera /dev/input/event*,
 * identifica el receptor 2.4G por nombre/capacidades y lee eventos
 * crudos con la pantalla apagada y el teléfono bloqueado.
 * En 1.2 este código compila y su lógica se prueba en PC vía
 * EvdevLogic; lanzarlo de verdad exige la librería Shizuku API
 * (UserService), pendiente de aprobación de descarga.
 * Grab (EVIOCGRAB): ioctl no está expuesto en Java puro; queda
 * como paso nativo/JNI o vía el proceso shell cuando se integre
 * la librería. Sin grab, los eventos también llegan al teléfono.
 */
public final class ShizukuShellReader {

    private ShizukuShellReader() {}

    public static final class Node {
        public String path = "";
        public String name = "";
        public boolean hasRelXY, hasKeys, hasMouseButtons;
        public int score;
    }

    public interface Sink {
        void onKeyboard(HidReports.KeyboardState st, String nodeName);
        void onMouse(HidReports.MouseState st, String nodeName);
        void onLog(String line);
    }

    /** Nombre del nodo desde /sys/class/input/eventX/device/name. */
    static String readSysName(String eventName) {
        try {
            byte[] b = Files.readAllBytes(new File(
                    "/sys/class/input/" + eventName + "/device/name").toPath());
            return new String(b, StandardCharsets.UTF_8).trim();
        } catch (Exception e) {
            return "";
        }
    }

    /** Enumera nodos /dev/input/event* con nombre y puntuación. */
    public static List<Node> enumerate() {
        List<Node> out = new ArrayList<>();
        File dir = new File("/dev/input");
        File[] files = dir.listFiles();
        if (files == null) return out;
        for (File f : files) {
            String fn = f.getName();
            if (!fn.startsWith("event")) continue;
            Node n = new Node();
            n.path = f.getAbsolutePath();
            n.name = readSysName(fn);
            // Capacidades reales vía EVIOCGBIT exigen ioctl; en 1.2
            // se infieren del nombre y se confirman al leer eventos.
            String low = n.name.toLowerCase(java.util.Locale.US);
            n.hasRelXY = low.contains("mouse");
            n.hasMouseButtons = low.contains("mouse");
            n.hasKeys = low.contains("keyboard") || low.contains("2.4g");
            n.score = EvdevLogic.receiverScore(n.name, n.hasRelXY,
                    n.hasKeys, n.hasMouseButtons);
            out.add(n);
        }
        out.sort((a, b) -> Integer.compare(b.score, a.score));
        return out;
    }

    public static Node bestReceiver(List<Node> nodes) {
        for (Node n : nodes) {
            if (EvdevLogic.looksLikeReceiver(n.name, n.hasRelXY,
                    n.hasKeys, n.hasMouseButtons)) return n;
        }
        return null;
    }

    /**
     * Bucle de lectura cruda de un nodo. Bloquea el hilo llamante;
     * parar con interrupt/cierre. Convierte con EvdevLogic+KeyMap,
     * la misma ruta HID que ya funciona por accesibilidad.
     */
    public static void readLoop(Node node, Sink sink) throws IOException {
        KeyMap.Tracker keys = new KeyMap.Tracker();
        EvdevLogic.MouseAccumulator mouse = new EvdevLogic.MouseAccumulator();
        byte[] buf = new byte[EvdevLogic.EVENT_SIZE * 64];
        int filled = 0;
        try (FileInputStream in = new FileInputStream(node.path)) {
            sink.onLog("Leyendo en crudo " + node.path + " (" + node.name + ")");
            while (!Thread.currentThread().isInterrupted()) {
                int r = in.read(buf, filled, buf.length - filled);
                if (r < 0) break;
                filled += r;
                int off = 0;
                while (filled - off >= EvdevLogic.EVENT_SIZE) {
                    EvdevLogic.Event e = EvdevLogic.parse(buf, off);
                    off += EvdevLogic.EVENT_SIZE;
                    if (e == null) continue;
                    HidReports.MouseState ms = mouse.onEvent(e);
                    if (ms != null) sink.onMouse(ms, node.name);
                    if (e.type == EvdevLogic.EV_KEY
                            && !EvdevLogic.isMouseButton(e.code)) {
                        int android = EvdevLogic.androidKeyCode(e.code);
                        if (android != 0) {
                            boolean down = e.value != 0;
                            int repeat = e.value == 2 ? 1 : 0;
                            HidReports.KeyboardState ks =
                                    keys.onKey(android, down, repeat);
                            if (ks != null) sink.onKeyboard(ks, node.name);
                        }
                    }
                }
                int rest = filled - off;
                if (rest > 0) System.arraycopy(buf, off, buf, 0, rest);
                filled = rest;
            }
        }
    }
}
