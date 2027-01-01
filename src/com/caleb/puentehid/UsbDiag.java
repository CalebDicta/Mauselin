package com.caleb.puentehid;

/**
 * Descripción diagnóstica USB en código puro (probable en PC).
 * Clases USB: 3=HID, 9=hub. Ojo: muchos teclados/mouse declaran
 * deviceClass=0 y la clase HID va por interfaz; por eso un filtro
 * device_filter solo con class="3" no los detecta al conectar.
 */
public final class UsbDiag {
    public static final int CLASS_HID = 3;
    public static final int CLASS_HUB = 9;

    private UsbDiag() {}

    public static boolean hasHidInterface(int[] interfaceClasses) {
        if (interfaceClasses == null) return false;
        for (int c : interfaceClasses) if (c == CLASS_HID) return true;
        return false;
    }

    public static boolean isHub(int deviceClass, int[] interfaceClasses) {
        if (deviceClass == CLASS_HUB) return true;
        if (interfaceClasses != null) {
            for (int c : interfaceClasses) if (c == CLASS_HUB) return true;
        }
        return false;
    }

    public static String className(int c) {
        switch (c) {
            case 0: return "por interfaz";
            case 1: return "audio";
            case 2: return "comunicaciones";
            case 3: return "HID";
            case 7: return "impresora";
            case 8: return "almacenamiento";
            case 9: return "hub";
            case 10: return "datos";
            case 14: return "video";
            case 239: return "misceláneo";
            case 255: return "fabricante";
            default: return "clase " + c;
        }
    }

    /** Una línea por dispositivo, sea HID o no, para captura útil. */
    public static String describe(String productName, String deviceName,
                                  int vendorId, int productId, int deviceClass,
                                  int[] interfaceClasses, int[] interfaceProtocols,
                                  boolean hasPermission) {
        StringBuilder sb = new StringBuilder();
        sb.append(productName != null && !productName.isEmpty() ? productName : deviceName);
        sb.append(String.format(" (VID %04X PID %04X)", vendorId, productId));
        sb.append("\n  clase dispositivo: ").append(deviceClass)
          .append(" (").append(className(deviceClass)).append(")");
        if (interfaceClasses != null && interfaceClasses.length > 0) {
            sb.append("\n  interfaces: ");
            for (int i = 0; i < interfaceClasses.length; i++) {
                if (i > 0) sb.append(", ");
                sb.append(i).append(":").append(className(interfaceClasses[i]));
                int p = interfaceProtocols != null && i < interfaceProtocols.length
                        ? interfaceProtocols[i] : 0;
                if (interfaceClasses[i] == CLASS_HID && p == 1) sb.append("/teclado");
                else if (interfaceClasses[i] == CLASS_HID && p == 2) sb.append("/mouse");
                else if (p != 0) sb.append("/prot.").append(p);
            }
        }
        if (isHub(deviceClass, interfaceClasses)) {
            sb.append("\n  → hub OTG: teclado y mouse deben aparecer aparte en esta lista");
        } else if (hasHidInterface(interfaceClasses)) {
            sb.append(hasPermission
                    ? "\n  → HID con permiso concedido"
                    : "\n  → HID sin permiso todavía (debe pedirlo)");
        } else {
            sb.append("\n  → no es HID: Mauselin no lo puede usar como teclado/mouse");
        }
        return sb.toString();
    }

    public static String emptyHint() {
        return "No se detectó nada por OTG.\n"
                + "Revisa:\n"
                + "• Adaptador OTG de datos (no solo de carga) bien conectado.\n"
                + "• Cable de datos, no de solo carga.\n"
                + "• Si usas hub, que sea hub USB de datos; si teclado+mouse "
                + "no aparecen, prueba un hub con alimentación externa.\n"
                + "• Conecta primero el OTG al teléfono y luego el teclado/mouse, "
                + "y toca «Buscar dispositivos OTG».";
    }
}
