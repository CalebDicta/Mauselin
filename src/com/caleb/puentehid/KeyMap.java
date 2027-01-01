package com.caleb.puentehid;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Conversión KeyEvent de Android → reporte HID de teclado.
 * Sin dependencias de Android (usa los valores numéricos de
 * KeyEvent.KEYCODE_*): se prueba en PC.
 *
 * Ojo: el usage HID es posición física de tecla; el idioma/distribución
 * lo decide la tableta, igual que con un teclado Bluetooth normal.
 */
public final class KeyMap {

    private KeyMap() {}

    // KeyEvent.KEYCODE_* (valores de la API de Android)
    static final int KEYCODE_HOME = 3;
    static final int KEYCODE_BACK = 4;
    static final int KEYCODE_VOLUME_UP = 24;
    static final int KEYCODE_VOLUME_DOWN = 25;
    static final int KEYCODE_POWER = 26;
    static final int KEYCODE_APP_SWITCH = 187;

    /** Teclas del sistema que Mauselin nunca intercepta. */
    public static boolean isSystemKey(int keyCode) {
        return keyCode == KEYCODE_HOME || keyCode == KEYCODE_BACK
                || keyCode == KEYCODE_POWER || keyCode == KEYCODE_APP_SWITCH
                || keyCode == KEYCODE_VOLUME_UP || keyCode == KEYCODE_VOLUME_DOWN;
    }

    /** Bit de modificador HID para una tecla modificadora, o 0. */
    public static int modifierBit(int keyCode) {
        switch (keyCode) {
            case 113: return 0x01; // CTRL_LEFT
            case 59:  return 0x02; // SHIFT_LEFT
            case 57:  return 0x04; // ALT_LEFT
            case 117: return 0x08; // META_LEFT
            case 114: return 0x10; // CTRL_RIGHT
            case 60:  return 0x20; // SHIFT_RIGHT
            case 58:  return 0x40; // ALT_RIGHT
            case 118: return 0x80; // META_RIGHT
            default: return 0;
        }
    }

    /** Usage HID (página Keyboard/Keypad) o 0 si no se mapea. */
    public static int usageFor(int keyCode) {
        if (keyCode >= 29 && keyCode <= 54) return keyCode - 25;   // A..Z → 4..29
        if (keyCode >= 8 && keyCode <= 16) return keyCode + 22;    // 1..9 → 30..38
        if (keyCode == 7) return 39;                               // 0
        if (keyCode >= 131 && keyCode <= 142) return keyCode - 73; // F1..F12 → 58..69
        switch (keyCode) {
            case 66: return 40;  // ENTER
            case 111: return 41; // ESCAPE
            case 67: return 42;  // DEL (retroceso)
            case 61: return 43;  // TAB
            case 62: return 44;  // SPACE
            case 69: return 45;  // MINUS
            case 70: return 46;  // EQUALS
            case 71: return 47;  // LEFT_BRACKET
            case 72: return 48;  // RIGHT_BRACKET
            case 73: return 49;  // BACKSLASH
            case 74: return 51;  // SEMICOLON
            case 75: return 52;  // APOSTROPHE
            case 68: return 53;  // GRAVE
            case 55: return 54;  // COMMA
            case 56: return 55;  // PERIOD
            case 76: return 56;  // SLASH
            case 115: return 57; // CAPS_LOCK
            case 116: return 70; // SCROLL_LOCK
            case 121: return 72; // BREAK / PAUSE
            case 124: return 73; // INSERT
            case 122: return 74; // MOVE_HOME
            case 92: return 75;  // PAGE_UP
            case 112: return 76; // FORWARD_DEL
            case 123: return 77; // MOVE_END
            case 93: return 78;  // PAGE_DOWN
            case 22: return 79;  // DPAD_RIGHT
            case 21: return 80;  // DPAD_LEFT
            case 20: return 81;  // DPAD_DOWN
            case 19: return 82;  // DPAD_UP
            case 143: return 83; // NUM_LOCK
            case 160: return 84; // NUMPAD_DIVIDE
            case 155: return 85; // NUMPAD_MULTIPLY
            case 156: return 86; // NUMPAD_SUBTRACT
            case 157: return 87; // NUMPAD_ADD
            case 158: return 88; // NUMPAD_ENTER
            case 144: return 89; // NUMPAD_1
            case 145: return 90;
            case 146: return 91;
            case 147: return 92;
            case 148: return 93;
            case 149: return 94;
            case 150: return 95;
            case 151: return 96;
            case 152: return 97;
            case 153: return 98; // NUMPAD_0
            case 159: return 99; // NUMPAD_DOT
            case 23: return 40;  // DPAD_CENTER → Enter
            case 84: return 0;   // SEARCH: sin usage en el descriptor
            default: return 0;
        }
    }

    /**
     * Mantiene el estado de teclas presionadas y produce el reporte
     * HID completo en cada cambio, como hace un teclado real.
     * La repetición (repeat &gt; 0) se ignora: el host HID repite solo.
     */
    public static final class Tracker {
        private int modifiers = 0;
        private final Set<Integer> pressed = new LinkedHashSet<>();

        public void reset() { modifiers = 0; pressed.clear(); }

        public boolean isEmpty() { return modifiers == 0 && pressed.isEmpty(); }

        /**
         * @return estado a enviar, o null si el evento no cambia nada
         *         (repetición, tecla sin mapa o soltar algo no presionado)
         */
        public HidReports.KeyboardState onKey(int keyCode, boolean down, int repeat) {
            int mod = modifierBit(keyCode);
            if (mod != 0) {
                int before = modifiers;
                if (down) modifiers |= mod; else modifiers &= ~mod;
                return modifiers != before ? snapshot() : null;
            }
            int usage = usageFor(keyCode);
            if (usage == 0) return null;
            if (down) {
                if (repeat > 0) return null;
                if (!pressed.add(usage)) return null;
            } else {
                if (!pressed.remove(usage)) return null;
            }
            return snapshot();
        }

        private HidReports.KeyboardState snapshot() {
            HidReports.KeyboardState st = new HidReports.KeyboardState();
            st.modifiers = modifiers;
            int i = 0;
            for (int u : pressed) {
                if (i >= 6) break; // boot protocol: máximo 6 teclas
                st.keys[i++] = u;
            }
            return st;
        }
    }

    /** Acumula deltas fraccionarios del puntero capturado → MouseState. */
    public static final class MouseTracker {
        private double accX, accY, accWheel;
        private int buttons = 0;

        public void reset() { accX = accY = accWheel = 0; buttons = 0; }

        /** Botones Android: PRIMARY=1, SECONDARY=2, TERTIARY=4 (igual que HID). */
        public HidReports.MouseState onMotion(double dx, double dy, double wheel,
                                              int buttonState) {
            accX += dx; accY += dy; accWheel += wheel;
            int ix = (int) accX, iy = (int) accY, iw = (int) accWheel;
            int newButtons = buttonState & 0x07;
            if (ix == 0 && iy == 0 && iw == 0 && newButtons == buttons) return null;
            accX -= ix; accY -= iy; accWheel -= iw;
            buttons = newButtons;
            HidReports.MouseState st = new HidReports.MouseState();
            st.buttons = buttons;
            st.dx = ix; st.dy = iy; st.wheel = iw;
            return st;
        }
    }
}
