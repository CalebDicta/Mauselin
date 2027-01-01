import com.caleb.puentehid.HidReports;
import com.caleb.puentehid.KeyMap;

/** Conversión KeyEvent→HID y puntero→mouse, en PC. */
public class KeyMapTest {
    static int passed = 0, total = 0;
    static void check(String name, boolean ok) {
        total++;
        if (ok) passed++; else System.out.println("FALLO: " + name);
    }

    public static void main(String[] args) {
        // Letras y dígitos (KEYCODE_A=29, KEYCODE_1=8, KEYCODE_0=7)
        check("A→4", KeyMap.usageFor(29) == 4);
        check("Z→29", KeyMap.usageFor(54) == 29);
        check("1→30", KeyMap.usageFor(8) == 30);
        check("0→39", KeyMap.usageFor(7) == 39);
        check("Enter→40", KeyMap.usageFor(66) == 40);
        check("F1→58", KeyMap.usageFor(131) == 58);
        check("F12→69", KeyMap.usageFor(142) == 69);
        check("sin mapa→0", KeyMap.usageFor(84) == 0);
        check("sistema no se intercepta", KeyMap.isSystemKey(4) && KeyMap.isSystemKey(26));
        check("modificadores", KeyMap.modifierBit(59) == 0x02
                && KeyMap.modifierBit(113) == 0x01 && KeyMap.modifierBit(58) == 0x40);

        KeyMap.Tracker t = new KeyMap.Tracker();
        HidReports.KeyboardState st = t.onKey(59, true, 0); // Shift izq
        check("shift en reporte", st != null && st.modifiers == 0x02 && st.isEmpty() == false);
        st = t.onKey(29, true, 0); // A
        check("Shift+A", st != null && st.modifiers == 0x02 && st.keys[0] == 4);
        check("repetición ignorada", t.onKey(29, true, 3) == null);
        st = t.onKey(29, false, 0);
        check("soltar A queda shift", st != null && st.keys[0] == 0 && st.modifiers == 0x02);
        st = t.onKey(59, false, 0);
        check("soltar todo vacío", st != null && st.isEmpty());
        check("soltar no presionada null", t.onKey(30, false, 0) == null);
        // Dos teclas a la vez
        t.onKey(29, true, 0);
        st = t.onKey(30, true, 0);
        check("A+B en un reporte", st != null && st.keys[0] == 4 && st.keys[1] == 5);
        t.reset();
        check("reset vacío", t.isEmpty());

        KeyMap.MouseTracker m = new KeyMap.MouseTracker();
        check("fracción sin reporte", m.onMotion(0.4, 0.2, 0, 0) == null);
        HidReports.MouseState ms = m.onMotion(0.8, 2.5, 0, 0);
        check("acumula fracción", ms != null && ms.dx == 1 && ms.dy == 2);
        ms = m.onMotion(0, 0, -1, 1);
        check("clic+rueda", ms != null && ms.buttons == 1 && ms.wheel == -1);
        check("sin cambio null", m.onMotion(0, 0, 0, 1) == null);

        System.out.println("KeyMapTest: " + passed + "/" + total);
        if (passed != total) System.exit(1);
    }
}
