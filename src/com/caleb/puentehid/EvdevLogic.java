package com.caleb.puentehid;

/**
 * Motor evdev puro para el modo Shizuku (1.2): parsea eventos
 * crudos de /dev/input/event* (struct input_event de 64 bits:
 * timeval 16 B + type u16 + code u16 + value s32, little-endian)
 * y los convierte a los mismos reportes HID que ya funcionan por
 * accesibilidad. El proceso shell de Shizuku (uid shell, grupo
 * input) puede leer esos nodos con la pantalla apagada y el
 * teléfono bloqueado; una app normal no.
 * Sin dependencias de Android: se prueba en PC con bytes reales.
 */
public final class EvdevLogic {

    private EvdevLogic() {}

    public static final int EVENT_SIZE = 24;
    public static final int EV_SYN = 0;
    public static final int EV_KEY = 1;
    public static final int EV_REL = 2;
    public static final int SYN_REPORT = 0;
    public static final int REL_X = 0;
    public static final int REL_Y = 1;
    public static final int REL_HWHEEL = 6;
    public static final int REL_WHEEL = 8;
    public static final int BTN_LEFT = 0x110;
    public static final int BTN_RIGHT = 0x111;
    public static final int BTN_MIDDLE = 0x112;
    public static final int BTN_SIDE = 0x113;
    public static final int BTN_EXTRA = 0x114;

    public static final class Event {
        public int type, code, value;
    }

    /** Parsea un input_event en offset; null si no caben 24 bytes. */
    public static Event parse(byte[] buf, int off) {
        if (buf == null || off < 0 || buf.length - off < EVENT_SIZE) return null;
        Event e = new Event();
        e.type = u16(buf, off + 16);
        e.code = u16(buf, off + 18);
        e.value = s32(buf, off + 20);
        return e;
    }

    private static int u16(byte[] b, int o) {
        return (b[o] & 0xFF) | ((b[o + 1] & 0xFF) << 8);
    }

    private static int s32(byte[] b, int o) {
        return (b[o] & 0xFF) | ((b[o + 1] & 0xFF) << 8)
                | ((b[o + 2] & 0xFF) << 16) | (b[o + 3] << 24);
    }

    /** Botón evdev → bit HID (izq=1, der=2, centro=4); 0 si no cabe. */
    public static int hidButtonBit(int code) {
        switch (code) {
            case BTN_LEFT: return 1;
            case BTN_RIGHT: return 2;
            case BTN_MIDDLE: return 4;
            default: return 0;
        }
    }

    public static boolean isMouseButton(int code) {
        return code >= BTN_LEFT && code <= BTN_EXTRA;
    }

    /**
     * Código KEY_* de Linux → KeyEvent.KEYCODE_* de Android, para
     * reutilizar KeyMap (la ruta de teclado que ya funciona).
     * 0 = sin mapa (se registra, no se envía).
     */
    public static int androidKeyCode(int c) {
        // Letras (Linux QWERTY → Android A=29..Z=54)
        switch (c) {
            case 16: return 45; // Q
            case 17: return 51; // W
            case 18: return 33; // E
            case 19: return 46; // R
            case 20: return 48; // T
            case 21: return 53; // Y
            case 22: return 49; // U
            case 23: return 37; // I
            case 24: return 43; // O
            case 25: return 44; // P
            case 30: return 29; // A
            case 31: return 47; // S
            case 32: return 32; // D
            case 33: return 34; // F
            case 34: return 35; // G
            case 35: return 36; // H
            case 36: return 38; // J
            case 37: return 39; // K
            case 38: return 40; // L
            case 44: return 54; // Z
            case 45: return 52; // X
            case 46: return 31; // C
            case 47: return 50; // V
            case 48: return 30; // B
            case 49: return 42; // N
            case 50: return 41; // M
            case 2: return 8;   // 1
            case 3: return 9;
            case 4: return 10;
            case 5: return 11;
            case 6: return 12;
            case 7: return 13;
            case 8: return 14;
            case 9: return 15;
            case 10: return 16; // 9
            case 11: return 7;  // 0
            case 1: return 111;   // ESC
            case 14: return 67;   // BACKSPACE
            case 15: return 61;   // TAB
            case 28: return 66;   // ENTER
            case 57: return 62;   // SPACE
            case 12: return 69;   // MINUS
            case 13: return 70;   // EQUAL
            case 26: return 71;   // LEFTBRACE
            case 27: return 72;   // RIGHTBRACE
            case 43: return 73;   // BACKSLASH
            case 39: return 74;   // SEMICOLON
            case 40: return 75;   // APOSTROPHE
            case 41: return 68;   // GRAVE
            case 51: return 55;   // COMMA
            case 52: return 56;   // DOT
            case 53: return 76;   // SLASH
            case 58: return 115;  // CAPSLOCK
            case 59: return 131;  // F1
            case 60: return 132;
            case 61: return 133;
            case 62: return 134;
            case 63: return 135;
            case 64: return 136;
            case 65: return 137;
            case 66: return 138;
            case 67: return 139;
            case 68: return 140;
            case 87: return 141;  // F11
            case 88: return 142;  // F12
            case 29: return 113;  // LEFTCTRL
            case 42: return 59;   // LEFTSHIFT
            case 56: return 57;   // LEFTALT
            case 125: return 117; // LEFTMETA
            case 97: return 114;  // RIGHTCTRL
            case 54: return 60;   // RIGHTSHIFT
            case 100: return 58;  // RIGHTALT
            case 126: return 118; // RIGHTMETA
            case 103: return 19;  // UP
            case 108: return 20;  // DOWN
            case 105: return 21;  // LEFT
            case 106: return 22;  // RIGHT
            case 102: return 122; // HOME
            case 107: return 123; // END
            case 104: return 92;  // PAGEUP
            case 109: return 93;  // PAGEDOWN
            case 110: return 124; // INSERT
            case 111: return 112; // DELETE
            case 69: return 143;  // NUMLOCK
            case 98: return 160;  // KP SLASH
            case 55: return 155;  // KP ASTERISK
            case 74: return 156;  // KP MINUS
            case 78: return 157;  // KP PLUS
            case 96: return 158;  // KP ENTER
            case 79: return 144;  // KP1
            case 80: return 145;
            case 81: return 146;
            case 75: return 147;
            case 76: return 148;
            case 77: return 149;
            case 71: return 150;
            case 72: return 151;
            case 73: return 152;
            case 82: return 153;  // KP0
            case 83: return 159;  // KP DOT
            default: return 0;
        }
    }

    /**
     * ¿Este nodo /dev/input parece un receptor 2.4G?
     * Puntuación simple y explicable; el shell enumera nombres y
     * capacidades, Mauselin elige el mejor y lo dice en pantalla.
     */
    public static int receiverScore(String name, boolean hasRelXY,
                                    boolean hasKeys, boolean hasMouseButtons) {
        int score = 0;
        String n = name == null ? "" : name.toLowerCase(java.util.Locale.US);
        if (n.contains("2.4g")) score += 40;
        if (n.contains("mouse")) score += 20;
        if (n.contains("keyboard")) score += 20;
        if (n.contains("receiver") || n.contains("wireless")) score += 10;
        if (hasRelXY) score += 20;
        if (hasMouseButtons) score += 15;
        if (hasKeys) score += 15;
        // Internos del teléfono: nunca son el receptor.
        if (n.contains("sec_") || n.contains("touchscreen")
                || n.contains("touchpad") || n.contains("gpio")
                || n.contains("qpnp") || n.contains("fingerprint")) {
            score -= 100;
        }
        return score;
    }

    public static boolean looksLikeReceiver(String name, boolean hasRelXY,
                                            boolean hasKeys,
                                            boolean hasMouseButtons) {
        return receiverScore(name, hasRelXY, hasKeys, hasMouseButtons) >= 40;
    }

    /**
     * Acumula REL/botones hasta SYN_REPORT y emite un MouseState,
     * igual que un mouse real agrupa por frame. Teclas van aparte
     * por KeyMap.Tracker con androidKeyCode().
     */
    public static final class MouseAccumulator {
        private int dx, dy, wheel, buttons;
        private boolean dirty;

        public void reset() { dx = dy = wheel = buttons = 0; dirty = false; }
        public int buttons() { return buttons; }

        /** @return MouseState al cerrar frame (SYN_REPORT), o null. */
        public HidReports.MouseState onEvent(Event e) {
            if (e == null) return null;
            if (e.type == EV_REL) {
                if (e.code == REL_X) { dx += e.value; dirty = true; }
                else if (e.code == REL_Y) { dy += e.value; dirty = true; }
                else if (e.code == REL_WHEEL) { wheel += e.value; dirty = true; }
                return null;
            }
            if (e.type == EV_KEY && isMouseButton(e.code)) {
                int bit = hidButtonBit(e.code);
                if (bit != 0) {
                    if (e.value != 0) buttons |= bit; else buttons &= ~bit;
                    dirty = true;
                }
                return null;
            }
            if (e.type == EV_SYN && e.code == SYN_REPORT && dirty) {
                HidReports.MouseState st = new HidReports.MouseState();
                st.buttons = buttons;
                st.dx = dx; st.dy = dy; st.wheel = wheel;
                dx = dy = wheel = 0;
                dirty = false;
                return st;
            }
            return null;
        }
    }
}
