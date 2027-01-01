import com.caleb.puentehid.UsbDiag;

public class UsbDiagTest {
    static int passed = 0, failed = 0;
    static void check(String name, boolean cond) {
        if (cond) { passed++; System.out.println("OK   " + name); }
        else { failed++; System.out.println("FAIL " + name); }
    }
    public static void main(String[] args) {
        // Teclado típico: deviceClass 0, interfaz HID protocolo 1
        check("HID por interfaz detectado", UsbDiag.hasHidInterface(new int[]{3}));
        check("no HID", !UsbDiag.hasHidInterface(new int[]{8, 2}));
        check("hub por clase dispositivo", UsbDiag.isHub(9, new int[]{9}));
        check("hub por interfaz", UsbDiag.isHub(0, new int[]{9}));
        String kb = UsbDiag.describe("Teclado", "/dev/bus/usb/001/002",
                0x046D, 0xC31C, 0, new int[]{3, 3}, new int[]{1, 0}, false);
        check("describe VID/PID", kb.contains("VID 046D PID C31C"));
        check("describe teclado", kb.contains("HID/teclado"));
        check("describe sin permiso", kb.contains("sin permiso"));
        String hub = UsbDiag.describe(null, "/dev/bus/usb/001/003",
                0x1A40, 0x0101, 9, new int[]{9}, new int[]{0}, false);
        check("describe hub", hub.contains("hub OTG"));
        String disk = UsbDiag.describe("Pendrive", "/dev/bus/usb/001/004",
                0x0781, 0x5567, 0, new int[]{8}, new int[]{0}, true);
        check("describe no HID", disk.contains("no es HID"));
        check("hint vacío menciona OTG datos y hub alimentado",
                UsbDiag.emptyHint().contains("solo de carga")
                && UsbDiag.emptyHint().contains("alimentación externa"));
        System.out.println(passed + "/" + (passed + failed) + " pruebas UsbDiag OK");
        if (failed > 0) System.exit(1);
    }
}
