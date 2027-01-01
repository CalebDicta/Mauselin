import com.caleb.puentehid.BtDiag;

public class BtDiagTest {
    static int passed = 0, total = 0;
    static void check(String name, boolean cond) {
        total++;
        if (cond) passed++; else System.out.println("FALLO: " + name);
    }
    public static void main(String[] args) {
        // Caso real: MO-09 Bluetooth elegido como destino.
        check("MO-09 periférico por nombre",
            BtDiag.isPeripheral("MO-09 Bluetooth", 0x1F00, 0x1F00));
        check("MO-09 etiqueta con aviso",
            BtDiag.spinnerLabel("MO-09 Bluetooth", 0x1F00, 0x1F00).contains("⚠️"));
        check("aviso recomienda Tab S9 FE",
            BtDiag.targetWarning("MO-09 Bluetooth", 0x0500, 0x0580)
                .contains("Tab S9 FE"));
        check("mouse por clase 0x0580",
            BtDiag.typeLabel("X", 0x0500, 0x0580).contains("mouse"));
        check("teclado por clase 0x0540",
            BtDiag.typeLabel("X", 0x0500, 0x0540).contains("teclado"));
        check("combo 0x05C0",
            BtDiag.typeLabel("X", 0x0500, 0x05C0).contains("teclado+mouse"));
        check("tableta destino sin aviso",
            BtDiag.kind("Galaxy Tab S9 FE", 0x0100, 0x0110) == BtDiag.KIND_DESTINO
            && BtDiag.targetWarning("Galaxy Tab S9 FE", 0x0100, 0x0110).isEmpty());
        check("teléfono destino",
            BtDiag.kind("Galaxy S22", 0x0200, 0x020C) == BtDiag.KIND_DESTINO);
        check("auriculares no destino ni periférico",
            BtDiag.kind("Buds", 0x0400, 0x0418) == BtDiag.KIND_OTRO);
        check("orden destino < otro < periférico",
            BtDiag.sortRank("Tab", 0x0100, 0x0100)
                < BtDiag.sortRank("Buds", 0x0400, 0x0418)
            && BtDiag.sortRank("Buds", 0x0400, 0x0418)
                < BtDiag.sortRank("MO-09", 0x0500, 0x0580));
        check("mensaje OTG cero directo",
            BtDiag.noOtgMessage().contains("No hay nada por cable OTG")
            && BtDiag.noOtgMessage().contains("modo Bluetooth"));
        check("diag BT HID no promete leer",
            BtDiag.btHidDiagLine("MO-09 Bluetooth", 0x0500, 0x0580)
                .contains("no lo puede leer"));
        check("backoff 6-12-24-48-60-60",
            BtDiag.reconnectDelayMs(1) == 1000
            && BtDiag.reconnectDelayMs(2) == 2000
            && BtDiag.reconnectDelayMs(3) == 4000
            && BtDiag.reconnectDelayMs(4) == 8000
            && BtDiag.reconnectDelayMs(5) == 15000
            && BtDiag.reconnectDelayMs(20) == 15000);
        check("log resumido",
            BtDiag.shouldLogReconnect(1) && BtDiag.shouldLogReconnect(3)
            && !BtDiag.shouldLogReconnect(4) && BtDiag.shouldLogReconnect(5)
            && !BtDiag.shouldLogReconnect(7));
        System.out.println("BtDiag: " + passed + "/" + total);
        if (passed != total) System.exit(1);
    }
}
