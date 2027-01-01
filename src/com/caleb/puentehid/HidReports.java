package com.caleb.puentehid;

import java.util.ArrayList;
import java.util.List;

/**
 * Descriptor HID combo (teclado + mouse) y parseo de reportes USB HID.
 * Sin dependencias de Android: se prueba en PC.
 *
 * Report ID 1: teclado, 8 bytes (modificadores, reservado, 6 teclas).
 * Report ID 2: mouse, 4 bytes (botones, dx, dy, rueda), ejes -127..127.
 */
public final class HidReports {

    public static final int REPORT_ID_KEYBOARD = 1;
    public static final int REPORT_ID_MOUSE = 2;

    private HidReports() {}

    /** Largo exacto que el descriptor declara para cada reporte. */
    public static int expectedLength(int reportId) {
        if (reportId == REPORT_ID_KEYBOARD) return 8;
        if (reportId == REPORT_ID_MOUSE) return 4;
        return -1;
    }

    /** El reporte enviado NO lleva el ID dentro: sendReport lo pasa aparte. */
    public static boolean isValidReport(int reportId, byte[] r) {
        return r != null && r.length == expectedLength(reportId);
    }

    public static String hex(byte[] r) {
        if (r == null) return "(null)";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < r.length; i++) {
            if (i > 0) sb.append(' ');
            sb.append(String.format("%02X", r[i] & 0xFF));
        }
        return sb.toString();
    }

    /** Reporte de prueba: tecla A (usage 4) pulsada, sin modificadores. */
    public static byte[] testKeyADown() {
        KeyboardState st = new KeyboardState();
        st.keys[0] = 4;
        return st.toReport();
    }

    public static byte[] testKeyUp() {
        return new KeyboardState().toReport();
    }

    /** Reporte de prueba: mouse se mueve dx,dy sin botones ni rueda. */
    public static byte[] testMouseMove(int dx, int dy) {
        MouseState st = new MouseState();
        st.dx = dx; st.dy = dy;
        return st.toReports().get(0);
    }

    /** Descriptor de reporte HID combo teclado + mouse. */
    public static byte[] comboDescriptor() {
        return new byte[]{
            // ---- Teclado ----
            0x05, 0x01,        // Usage Page (Generic Desktop)
            0x09, 0x06,        // Usage (Keyboard)
            (byte) 0xA1, 0x01, // Collection (Application)
            (byte) 0x85, REPORT_ID_KEYBOARD, // Report ID (1)
            0x05, 0x07,        //   Usage Page (Keyboard/Keypad)
            0x19, (byte) 0xE0, //   Usage Minimum (224)
            0x29, (byte) 0xE7, //   Usage Maximum (231)
            0x15, 0x00,        //   Logical Minimum (0)
            0x25, 0x01,        //   Logical Maximum (1)
            0x75, 0x01,        //   Report Size (1)
            (byte) 0x95, 0x08, //   Report Count (8)
            (byte) 0x81, 0x02, //   Input (Data,Var,Abs) modificadores
            (byte) 0x95, 0x01, //   Report Count (1)
            0x75, 0x08,        //   Report Size (8)
            (byte) 0x81, 0x01, //   Input (Const) reservado
            (byte) 0x95, 0x05, //   Report Count (5)
            0x75, 0x01,        //   Report Size (1)
            0x05, 0x08,        //   Usage Page (LEDs)
            0x19, 0x01,        //   Usage Minimum (1)
            0x29, 0x05,        //   Usage Maximum (5)
            (byte) 0x91, 0x02, //   Output (Data,Var,Abs) LEDs
            (byte) 0x95, 0x01, //   Report Count (1)
            0x75, 0x03,        //   Report Size (3)
            (byte) 0x91, 0x01, //   Output (Const) relleno
            (byte) 0x95, 0x06, //   Report Count (6)
            0x75, 0x08,        //   Report Size (8)
            0x15, 0x00,        //   Logical Minimum (0)
            0x25, 0x65,        //   Logical Maximum (101)
            0x05, 0x07,        //   Usage Page (Keyboard/Keypad)
            0x19, 0x00,        //   Usage Minimum (0)
            0x29, 0x65,        //   Usage Maximum (101)
            (byte) 0x81, 0x00, //   Input (Data,Array) teclas
            (byte) 0xC0,       // End Collection
            // ---- Mouse ----
            0x05, 0x01,        // Usage Page (Generic Desktop)
            0x09, 0x02,        // Usage (Mouse)
            (byte) 0xA1, 0x01, // Collection (Application)
            (byte) 0x85, REPORT_ID_MOUSE, // Report ID (2)
            0x09, 0x01,        //   Usage (Pointer)
            (byte) 0xA1, 0x00, //   Collection (Physical)
            0x05, 0x09,        //     Usage Page (Button)
            0x19, 0x01,        //     Usage Minimum (1)
            0x29, 0x03,        //     Usage Maximum (3)
            0x15, 0x00,        //     Logical Minimum (0)
            0x25, 0x01,        //     Logical Maximum (1)
            (byte) 0x95, 0x03, //     Report Count (3)
            0x75, 0x01,        //     Report Size (1)
            (byte) 0x81, 0x02, //     Input (Data,Var,Abs) botones
            (byte) 0x95, 0x01, //     Report Count (1)
            0x75, 0x05,        //     Report Size (5)
            (byte) 0x81, 0x01, //     Input (Const) relleno
            0x05, 0x01,        //     Usage Page (Generic Desktop)
            0x09, 0x30,        //     Usage (X)
            0x09, 0x31,        //     Usage (Y)
            0x09, 0x38,        //     Usage (Wheel)
            0x15, (byte) 0x81, //     Logical Minimum (-127)
            0x25, 0x7F,        //     Logical Maximum (127)
            0x75, 0x08,        //     Report Size (8)
            (byte) 0x95, 0x03, //     Report Count (3)
            (byte) 0x81, 0x06, //     Input (Data,Var,Rel) X, Y, rueda
            (byte) 0xC0,       //   End Collection
            (byte) 0xC0        // End Collection
        };
    }

    public static final class KeyboardState {
        public int modifiers;
        public final int[] keys = new int[6];

        public byte[] toReport() {
            byte[] r = new byte[8];
            r[0] = (byte) modifiers;
            r[1] = 0;
            for (int i = 0; i < 6; i++) r[2 + i] = (byte) keys[i];
            return r;
        }

        public boolean isEmpty() {
            if (modifiers != 0) return false;
            for (int k : keys) if (k != 0) return false;
            return true;
        }

        public String describe() {
            StringBuilder sb = new StringBuilder();
            String[] mods = {"Ctrl", "Shift", "Alt", "Win", "CtrlD", "ShiftD", "AltGr", "WinD"};
            for (int i = 0; i < 8; i++) {
                if ((modifiers & (1 << i)) != 0) sb.append(mods[i]).append('+');
            }
            boolean any = false;
            for (int k : keys) {
                if (k != 0) {
                    if (any) sb.append(' ');
                    sb.append(keyName(k));
                    any = true;
                }
            }
            if (!any && sb.length() == 0) return "(soltó todo)";
            if (!any) sb.setLength(sb.length() - 1);
            return sb.toString();
        }
    }

    public static final class MouseState {
        public int buttons;
        public int dx;
        public int dy;
        public int wheel;

        /** Divide deltas grandes en reportes de -127..127. */
        public List<byte[]> toReports() {
            List<byte[]> out = new ArrayList<>();
            int x = dx, y = dy, w = wheel;
            do {
                int cx = clamp127(x), cy = clamp127(y), cw = clamp127(w);
                out.add(new byte[]{(byte) (buttons & 0x07), (byte) cx, (byte) cy, (byte) cw});
                x -= cx; y -= cy; w -= cw;
            } while (x != 0 || y != 0 || w != 0);
            return out;
        }

        public String describe() {
            StringBuilder sb = new StringBuilder("Mouse");
            if ((buttons & 1) != 0) sb.append(" izq");
            if ((buttons & 2) != 0) sb.append(" der");
            if ((buttons & 4) != 0) sb.append(" centro");
            if (dx != 0 || dy != 0) sb.append(" Δ").append(dx).append(',').append(dy);
            if (wheel != 0) sb.append(" rueda ").append(wheel);
            return sb.toString();
        }
    }

    private static int clamp127(int v) {
        return Math.max(-127, Math.min(127, v));
    }

    /**
     * Parsea un reporte de teclado USB.
     * - Boot protocol: 8 bytes [mod, reservado, 6 teclas].
     * - Con Report ID inicial (report protocol): se descarta el primer byte
     *   si el largo lo sugiere.
     * - NKRO bitmap: modificadores + mapa de bits de teclas; se toman
     *   hasta 6 teclas activas.
     * Devuelve null si no se reconoce.
     */
    public static KeyboardState parseKeyboard(byte[] data, int len) {
        if (data == null || len < 2) return null;
        int off = 0;
        // Report ID inicial: largo 9 con segundo byte plausible como modificadores
        // y el boot exacto sería 8; solo se asume si len==9.
        if (len == 9) off = 1;
        KeyboardState st = new KeyboardState();
        st.modifiers = data[off] & 0xFF;
        int rest = len - off;
        if (rest == 8) {
            for (int i = 0; i < 6; i++) st.keys[i] = data[off + 2 + i] & 0xFF;
            return st;
        }
        if (rest > 8) {
            // NKRO: [mod, (reservado?), bitmap...]. Si el segundo byte es 0 y
            // hay bitmap largo, se salta el reservado.
            int bmpOff = off + 1;
            if (data[bmpOff] == 0 && rest > 9) bmpOff++;
            int n = 0;
            for (int i = bmpOff; i < len && n < 6; i++) {
                int b = data[i] & 0xFF;
                for (int bit = 0; bit < 8 && n < 6; bit++) {
                    if ((b & (1 << bit)) != 0) {
                        int usage = (i - bmpOff) * 8 + bit;
                        if (usage >= 4 && usage <= 0x65) st.keys[n++] = usage;
                    }
                }
            }
            return st;
        }
        if (rest >= 3) { // reporte corto: mod + teclas
            for (int i = 0; i < 6 && off + 1 + i < len; i++) {
                st.keys[i] = data[off + 1 + i] & 0xFF;
            }
            return st;
        }
        return null;
    }

    /**
     * Parsea un reporte de mouse USB.
     * - Boot protocol: [botones, dx, dy] o [botones, dx, dy, rueda].
     * - Con Report ID inicial: largos 5/6 con primer byte pequeño.
     * - Ejes de 16 bits: [botones, dxLo, dxHi, dyLo, dyHi, (rueda)].
     */
    public static MouseState parseMouse(byte[] data, int len) {
        if (data == null || len < 3) return null;
        int off = 0;
        if ((len == 5 || len == 6 || len == 7) && (data[0] & 0xF8) == 0 && (data[1] & 0xF8) != 0) {
            // ambiguo; solo se asume Report ID si el segundo byte parece botones
            // con bits altos en cero y el primero es 1..7 sin ser botones típicos.
            // Para no romper el boot estándar, no se descarta en len 5/6 salvo
            // que el llamador lo indique con stripReportId.
        }
        return parseMouseAt(data, len, off);
    }

    public static MouseState parseMouse(byte[] data, int len, boolean stripReportId) {
        if (data == null || len < 3) return null;
        return parseMouseAt(data, len, stripReportId ? 1 : 0);
    }

    private static MouseState parseMouseAt(byte[] data, int len, int off) {
        int rest = len - off;
        if (rest < 3) return null;
        MouseState st = new MouseState();
        st.buttons = data[off] & 0x07;
        if (rest >= 6) {
            // Ejes de 16 bits little-endian (mouse gaming / report protocol)
            st.dx = (short) ((data[off + 1] & 0xFF) | (data[off + 2] << 8));
            st.dy = (short) ((data[off + 3] & 0xFF) | (data[off + 4] << 8));
            st.wheel = rest >= 7 ? data[off + 6] : (rest == 6 ? data[off + 5] : 0);
            // Si los valores 16-bit son absurdos y el boot encaja, preferir boot:
            if (Math.abs(st.dx) > 2000 || Math.abs(st.dy) > 2000) {
                st.dx = data[off + 1];
                st.dy = data[off + 2];
                st.wheel = rest >= 4 ? data[off + 3] : 0;
            }
            return st;
        }
        st.dx = data[off + 1];
        st.dy = data[off + 2];
        st.wheel = rest >= 4 ? data[off + 3] : 0;
        return st;
    }

    public static String keyName(int usage) {
        if (usage >= 4 && usage <= 29) return String.valueOf((char) ('A' + usage - 4));
        if (usage >= 30 && usage <= 38) return String.valueOf(usage - 29);
        switch (usage) {
            case 39: return "0";
            case 40: return "Enter";
            case 41: return "Esc";
            case 42: return "Borrar";
            case 43: return "Tab";
            case 44: return "Espacio";
            case 45: return "-";
            case 46: return "=";
            case 47: return "[";
            case 48: return "]";
            case 49: return "\\";
            case 51: return ";";
            case 52: return "'";
            case 53: return "`";
            case 54: return ",";
            case 55: return ".";
            case 56: return "/";
            case 57: return "BloqMayús";
            case 79: return "→";
            case 80: return "←";
            case 81: return "↓";
            case 82: return "↑";
            default:
                if (usage >= 58 && usage <= 69) return "F" + (usage - 57);
                return "tecla " + usage;
        }
    }
}
