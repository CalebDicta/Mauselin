package com.caleb.puentehid;

/**
 * Identidad Bluetooth que Mauselin presenta a la tableta (0.7).
 * Sin dependencias de Android: se prueba en PC.
 *
 * Idea original: que parezca un receptor de mouse/teclado Bluetooth,
 * no el teléfono conectándose a la tableta. Lo que la API permite:
 *  - Servicio SDP HID con nombre propio y subclase combo teclado+mouse.
 *  - Descriptor de reporte combo teclado+mouse (HidReports).
 *  - Nombre del adaptador cambiado temporalmente a «Mauselin» mientras
 *    el puente está activo, restaurado al detener.
 * Lo que NO permite sin privilegios de sistema: cambiar la clase de
 * dispositivo (CoD) del teléfono ni apagar los demás perfiles del
 * sistema (audio, etc.). Eso se dice en la app sin fingir.
 */
public final class HidIdentity {

    /** Nombre SDP y nombre temporal del adaptador. */
    public static final String SDP_NAME = "Mauselin";
    public static final String SDP_DESCRIPTION =
            "Receptor teclado y mouse Bluetooth (Mauselin)";
    public static final String SDP_PROVIDER = "Caleb";

    /**
     * Subclase HID combo. Valor de BluetoothHidDevice.SUBCLASS1_COMBO
     * (0xC0): periférico teclado+mouse. Se duplica aquí para probar en
     * PC sin Android; BridgeService usa la constante de la API y un
     * test verifica que coinciden en valor documentado.
     */
    public static final int SUBCLASS_COMBO = 0xC0;

    private HidIdentity() {}

    /** ¿Hay que renombrar el adaptador para presentarse como Mauselin? */
    public static boolean shouldRename(String currentAdapterName) {
        return currentAdapterName == null
                || !SDP_NAME.equals(currentAdapterName.trim());
    }

    /**
     * Nombre original a restaurar al detener. Si ya había uno guardado
     * (p. ej. la app murió con el nombre cambiado), ese manda; si no,
     * el actual, salvo que ya sea «Mauselin» (entonces no hay original
     * conocido y no se inventa ninguno).
     */
    public static String originalToSave(String savedOriginal,
                                        String currentAdapterName) {
        if (savedOriginal != null && !savedOriginal.trim().isEmpty()
                && !SDP_NAME.equals(savedOriginal.trim())) {
            return savedOriginal;
        }
        if (currentAdapterName != null
                && !currentAdapterName.trim().isEmpty()
                && !SDP_NAME.equals(currentAdapterName.trim())) {
            return currentAdapterName;
        }
        return null;
    }

    /** ¿Se puede restaurar un nombre original al detener? */
    public static boolean shouldRestore(String savedOriginal,
                                        String currentAdapterName) {
        return savedOriginal != null && !savedOriginal.trim().isEmpty()
                && SDP_NAME.equals(currentAdapterName == null
                        ? "" : currentAdapterName.trim());
    }

    // BluetoothAdapter.getScanMode(): NONE=0, CONNECTABLE=21,
    // CONNECTABLE_DISCOVERABLE=23. Solo el último es visible al buscar
    // por Bluetooth clásico (el HID no es BLE: advertising no sirve).
    public static final int SCAN_NONE = 0;
    public static final int SCAN_CONNECTABLE = 21;
    public static final int SCAN_DISCOVERABLE = 23;

    public static String scanModeLabel(int scanMode) {
        if (scanMode == SCAN_DISCOVERABLE) return "visible al buscar (descubrible)";
        if (scanMode == SCAN_CONNECTABLE) return "conectable pero NO visible al buscar";
        return "ni visible ni conectable";
    }

    public static boolean isDiscoverable(int scanMode) {
        return scanMode == SCAN_DISCOVERABLE;
    }

    /** Verificación real tras setName: solo vale lo que getName dice. */
    public static String renameVerdict(boolean setNameReturned, String nameAfter) {
        if (nameAfter != null && SDP_NAME.equals(nameAfter.trim())) {
            return "nombre verificado: «Mauselin»";
        }
        return "🔴 el nombre real sigue siendo «"
                + (nameAfter == null ? "?" : nameAfter) + "»"
                + (setNameReturned ? " aunque setName dijo sí (One UI lo bloqueó o tarda)"
                                   : " (setName devolvió no)")
                + ": la tableta NO verá «Mauselin». Alternativa manual:"
                + " Ajustes → Bluetooth → nombre de este teléfono →"
                + " cámbialo a Mauselin, y vuelve a buscar desde la Tab.";
    }

    /** Línea de identidad con el nombre REAL y el scan mode REAL. */
    public static String adapterLine(String adapterName, int scanMode) {
        String name = adapterName == null ? "?" : adapterName;
        StringBuilder sb = new StringBuilder();
        sb.append(isDiscoverable(scanMode) ? "🟢" : "🔴")
          .append(" Nombre Bluetooth real ahora: «").append(name)
          .append("» · ").append(scanModeLabel(scanMode));
        if (!SDP_NAME.equals(name.trim())) {
            sb.append("\n🔴 Así la tableta verá «").append(name)
              .append("», no «Mauselin». Inicia el puente (o toca"
                      + " «Hacerme visible») para renombrar; si One UI lo"
                      + " bloquea, cámbialo a mano: Ajustes → Bluetooth →"
                      + " nombre de este teléfono → Mauselin.");
        }
        if (!isDiscoverable(scanMode)) {
            sb.append("\n🔴 No estás visible: toca «Hacerme visible como"
                    + " Mauselin» y acepta el aviso de Samsung; sin eso la"
                    + " Tab no te encuentra al buscar.");
        }
        return sb.toString();
    }

    /** Captura honesta: sin destino conectado, la tecla se queda aquí. */
    public static String captureLine(boolean a11yConnected, boolean running,
                                     boolean btConnected) {
        if (!a11yConnected) return "🔴 Sin accesibilidad activa, el teclado"
                + " actúa en este teléfono.";
        if (!running) return "🟡 Accesibilidad activa, puente detenido:"
                + " el teclado actúa en este teléfono.";
        if (!btConnected) return "🔴 Puente activo pero SIN destino conectado:"
                + " por diseño no consumo las teclas, seguirán actuando en"
                + " este teléfono hasta que el semáforo esté verde."
                + " Empareja/conecta desde la Tab buscando «Mauselin».";
        return "🟢 Accesibilidad + destino conectado: las teclas se"
                + " consumen aquí y salen solo en la tableta.";
    }

    /** Emparejamiento desde cero, paso a paso. */
    public static String pairingSteps() {
        return "Emparejar desde cero:\n"
            + "1. En la Tab: Ajustes → Bluetooth, desempareja este teléfono"
            + " si aparece con su nombre de teléfono.\n"
            + "2. Aquí toca «Iniciar puente» (vale aunque la Tab aún no"
            + " aparezca en la lista: modo emparejamiento).\n"
            + "3. Toca «Hacerme visible como Mauselin (2 min)» y acepta el"
            + " aviso de Samsung. Comprueba arriba: nombre real «Mauselin»"
            + " y visible al buscar.\n"
            + "4. En la Tab busca dispositivos: debe salir «Mauselin»;"
            + " tócalo y acepta el emparejamiento en ambos.\n"
            + "5. Espera el semáforo 🟢 Destino conectado. Solo entonces"
            + " las teclas salen en la tableta; antes, actúan aquí.";
    }

    /** Texto honesto de qué ve la tableta, para UI e informe. */
    public static String whatTabletSees() {
        return "La tableta ve un servicio HID «" + SDP_NAME + "» de "
                + "teclado+mouse (subclase combo), con descriptor de "
                + "teclado y mouse. Mientras el puente está activo, el "
                + "nombre Bluetooth del teléfono se cambia temporalmente "
                + "a «" + SDP_NAME + "» y se restaura al detener, para "
                + "que al buscar/emparejar parezca un receptor y no el "
                + "teléfono. Límite honesto: Android no deja a una app "
                + "cambiar la clase de dispositivo del teléfono ni apagar "
                + "sus otros perfiles del sistema; si la tableta ya "
                + "emparejó antes como teléfono, puede seguir mostrando "
                + "el nombre/clase viejos hasta desemparejar y volver a "
                + "emparejar.";
    }
}
