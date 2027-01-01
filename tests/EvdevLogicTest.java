import com.caleb.puentehid.EvdevLogic;
import com.caleb.puentehid.HidReports;
import com.caleb.puentehid.KeyMap;

public class EvdevLogicTest {
    static int passed = 0, total = 0;
    static void check(boolean cond, String name) {
        total++;
        if (cond) passed++; else System.out.println("FALLO: " + name);
    }
    static byte[] ev(int type, int code, int value) {
        byte[] b = new byte[24];
        b[16] = (byte) type; b[17] = (byte) (type >> 8);
        b[18] = (byte) code; b[19] = (byte) (code >> 8);
        b[20] = (byte) value; b[21] = (byte) (value >> 8);
        b[22] = (byte) (value >> 16); b[23] = (byte) (value >> 24);
        return b;
    }
    public static void main(String[] args) {
        EvdevLogic.Event e = EvdevLogic.parse(ev(2, 0, -5), 0);
        check(e != null && e.type == 2 && e.code == 0 && e.value == -5, "parse REL_X -5");
        check(EvdevLogic.parse(new byte[10], 0) == null, "parse corto null");
        check(EvdevLogic.hidButtonBit(EvdevLogic.BTN_LEFT) == 1, "btn izq");
        check(EvdevLogic.hidButtonBit(EvdevLogic.BTN_RIGHT) == 2, "btn der");
        check(EvdevLogic.hidButtonBit(EvdevLogic.BTN_SIDE) == 0, "btn lateral sin bit");
        check(EvdevLogic.androidKeyCode(30) == 29, "KEY_A -> KEYCODE_A");
        check(EvdevLogic.androidKeyCode(21) == 53, "KEY_Y -> KEYCODE_Y");
        check(EvdevLogic.androidKeyCode(22) == 49, "KEY_U -> KEYCODE_U");
        check(EvdevLogic.androidKeyCode(28) == 66, "KEY_ENTER");
        check(EvdevLogic.androidKeyCode(42) == 59, "KEY_LEFTSHIFT");
        check(EvdevLogic.androidKeyCode(999) == 0, "sin mapa 0");
        // Tecla cruda -> HID por la ruta que ya funciona
        KeyMap.Tracker t = new KeyMap.Tracker();
        HidReports.KeyboardState ks = t.onKey(EvdevLogic.androidKeyCode(30), true, 0);
        check(ks != null && ks.keys[0] == 4, "A cruda -> usage HID 4");
        // Mouse: REL + botón + SYN = un frame
        EvdevLogic.MouseAccumulator m = new EvdevLogic.MouseAccumulator();
        check(m.onEvent(EvdevLogic.parse(ev(2, 0, 10), 0)) == null, "REL_X acumula");
        check(m.onEvent(EvdevLogic.parse(ev(2, 1, -3), 0)) == null, "REL_Y acumula");
        check(m.onEvent(EvdevLogic.parse(ev(1, 0x110, 1), 0)) == null, "BTN acumula");
        HidReports.MouseState ms = m.onEvent(EvdevLogic.parse(ev(0, 0, 0), 0));
        check(ms != null && ms.dx == 10 && ms.dy == -3 && ms.buttons == 1, "frame mouse");
        m.onEvent(EvdevLogic.parse(ev(2, 8, 1), 0));
        HidReports.MouseState ms2 = m.onEvent(EvdevLogic.parse(ev(0, 0, 0), 0));
        check(ms2 != null && ms2.wheel == 1 && ms2.buttons == 1, "rueda mantiene botón");
        check(m.onEvent(EvdevLogic.parse(ev(0, 0, 0), 0)) == null, "SYN vacío null");
        check(EvdevLogic.looksLikeReceiver("2.4G Mouse", true, true, true), "receptor 2.4G");
        check(!EvdevLogic.looksLikeReceiver("sec_touchpad", true, false, false), "interno no");
        check(!EvdevLogic.looksLikeReceiver("qpnp_pon", false, true, false), "qpnp no");
        System.out.println("EvdevLogic " + passed + "/" + total);
        if (passed != total) System.exit(1);
    }
}
