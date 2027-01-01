import com.caleb.puentehid.HidReports;

import java.util.List;

public class HidReportsTest {
    static int passed = 0, failed = 0;

    static void check(String name, boolean cond) {
        if (cond) { passed++; System.out.println("OK   " + name); }
        else { failed++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] args) {
        // Descriptor: colecciones balanceadas y report IDs presentes
        byte[] d = HidReports.comboDescriptor();
        int collections = 0, ends = 0;
        boolean id1 = false, id2 = false;
        for (int i = 0; i < d.length; i++) {
            int b = d[i] & 0xFF;
            if (b == 0xA1) collections++;
            if (b == 0xC0) ends++;
            if (b == 0x85 && i + 1 < d.length && d[i + 1] == 1) id1 = true;
            if (b == 0x85 && i + 1 < d.length && d[i + 1] == 2) id2 = true;
        }
        check("descriptor: 3 colecciones, 3 cierres", collections == 3 && ends == 3);
        check("descriptor: report IDs 1 y 2", id1 && id2);
        check("descriptor: largo razonable", d.length > 80 && d.length < 200);

        // Teclado boot: Shift+A
        HidReports.KeyboardState kb = HidReports.parseKeyboard(
                new byte[]{0x02, 0, 4, 0, 0, 0, 0, 0}, 8);
        check("teclado boot Shift+A", kb != null && kb.modifiers == 2 && kb.keys[0] == 4);
        check("teclado boot describe", kb.describe().equals("Shift+A"));
        check("teclado reporte 8 bytes", kb.toReport().length == 8 && kb.toReport()[2] == 4);

        // Teclado con Report ID inicial (9 bytes)
        HidReports.KeyboardState kb2 = HidReports.parseKeyboard(
                new byte[]{1, 0x01, 0, 40, 0, 0, 0, 0, 0}, 9);
        check("teclado con report ID Ctrl+Enter",
                kb2 != null && kb2.modifiers == 1 && kb2.keys[0] == 40);

        // NKRO bitmap: tecla A (usage 4) y Enter (40)
        byte[] nkro = new byte[1 + 1 + 16];
        nkro[0] = 0; nkro[1] = 0;
        nkro[2] = (byte) (1 << 4);          // usage 4
        nkro[2 + 5] = (byte) (1 << 0);      // usage 40
        HidReports.KeyboardState kb3 = HidReports.parseKeyboard(nkro, nkro.length);
        check("teclado NKRO A+Enter",
                kb3 != null && kb3.keys[0] == 4 && kb3.keys[1] == 40);

        // Soltar todo
        HidReports.KeyboardState empty = HidReports.parseKeyboard(new byte[8], 8);
        check("teclado vacío", empty != null && empty.isEmpty());

        // Mouse boot: clic izquierdo, dx=10, dy=-5, rueda=1
        HidReports.MouseState m = HidReports.parseMouse(
                new byte[]{1, 10, -5, 1}, 4);
        check("mouse boot", m != null && m.buttons == 1 && m.dx == 10 && m.dy == -5 && m.wheel == 1);
        List<byte[]> reps = m.toReports();
        check("mouse reporte único 4 bytes", reps.size() == 1 && reps.get(0).length == 4);

        // Mouse ejes 16 bits: dx=300, dy=-200
        HidReports.MouseState m2 = HidReports.parseMouse(
                new byte[]{2, 44, 1, 56, -1, 0}, 6);
        check("mouse 16 bits", m2 != null && m2.buttons == 2 && m2.dx == 300 && m2.dy == -200);
        List<byte[]> reps2 = m2.toReports();
        int sumX = 0, sumY = 0;
        for (byte[] r : reps2) { sumX += r[1]; sumY += r[2]; }
        check("mouse delta dividido suma igual", sumX == 300 && sumY == -200 && reps2.size() >= 3);

        // Mouse con Report ID
        HidReports.MouseState m3 = HidReports.parseMouse(
                new byte[]{2, 4, 7, 7, -1}, 5, true);
        check("mouse con report ID", m3 != null && m3.buttons == 4 && m3.dx == 7 && m3.wheel == -1);

        // Entradas inválidas
        check("teclado null", HidReports.parseKeyboard(null, 0) == null);
        check("mouse corto", HidReports.parseMouse(new byte[]{1, 2}, 2) == null);

        // 0.9: reportes de prueba y validación byte a byte
        byte[] a = HidReports.testKeyADown();
        check("prueba A: 8 bytes, usage 4", a.length == 8 && a[0] == 0 && a[1] == 0 && a[2] == 4);
        check("prueba soltar: vacío", HidReports.testKeyUp().length == 8
                && HidReports.testKeyUp()[2] == 0);
        byte[] mv = HidReports.testMouseMove(25, 0);
        check("prueba mouse: 4 bytes dx=25", mv.length == 4 && mv[0] == 0 && mv[1] == 25 && mv[2] == 0 && mv[3] == 0);
        check("validación largos descriptor", HidReports.isValidReport(1, a)
                && HidReports.isValidReport(2, mv)
                && !HidReports.isValidReport(1, mv)
                && !HidReports.isValidReport(2, a)
                && !HidReports.isValidReport(3, a));
        check("hex reporte A", HidReports.hex(a).equals("00 00 04 00 00 00 00 00"));

        System.out.println(passed + "/" + (passed + failed) + " pruebas OK");
        if (failed > 0) System.exit(1);
    }
}
