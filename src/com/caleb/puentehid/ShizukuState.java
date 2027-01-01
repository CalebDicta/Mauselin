package com.caleb.puentehid;

/**
 * Estados honestos y separados de la cadena Shizuku, sin Android:
 * se prueba en PC. La 2.0 mezclaba todo en «Shizuku instalado» y
 * el usuario no podía saber qué eslabón faltaba.
 */
public final class ShizukuState {

    private ShizukuState() {}

    public static final class Snapshot {
        public boolean instalado;
        public boolean corriendo;      // binder Shizuku vivo (ping)
        public boolean autorizado;     // Mauselin autorizado en Shizuku
        public boolean lectorAtado;    // UserService conectado
        public boolean lectorConectado;// socket lector -> Mauselin
        public int agarrados;          // nodos con EVIOCGRAB
        public String detalleLector = "";
    }

    /** ¿Hace falta el botón de autorizar/arrancar? */
    public static boolean necesitaAccion(Snapshot s) {
        return s.instalado && s.corriendo
                && (!s.autorizado || !s.lectorAtado);
    }

    public static String textoBoton(Snapshot s) {
        if (!s.autorizado) return "Autorizar Mauselin en Shizuku";
        return "Arrancar el lector";
    }

    /** Cuatro líneas, una por eslabón, sin mezclar. */
    public static String[] lineas(Snapshot s) {
        String shizuku;
        if (!s.instalado) shizuku = "🔴 Shizuku no instalado";
        else if (!s.corriendo) shizuku = "🔴 Shizuku instalado pero no corriendo: ábrelo y arráncalo";
        else shizuku = "🟢 Shizuku corriendo";

        String permiso;
        if (!s.corriendo) permiso = "⚪ Mauselin en Shizuku: sin comprobar";
        else if (s.autorizado) permiso = "🟢 Mauselin autorizado en Shizuku";
        else permiso = "🔴 Mauselin NO autorizado en Shizuku";

        String lector;
        if (s.lectorConectado) lector = "🟢 Lector conectado a Mauselin";
        else if (s.lectorAtado) {
            lector = "🟡 Lector arrancado"
                    + (s.detalleLector.isEmpty() ? ""
                            : ": " + s.detalleLector);
        } else if (s.autorizado && s.corriendo) {
            lector = "🟡 Lector sin arrancar";
        } else {
            lector = "⚪ Lector sin arrancar";
        }

        String agarre;
        if (s.agarrados > 0) {
            agarre = "🟢 Receptor agarrado en exclusiva ("
                    + s.agarrados + " nodo"
                    + (s.agarrados == 1 ? "" : "s")
                    + "): el cursor no sale en el Samsung";
        } else if (s.lectorConectado) {
            agarre = "🟡 Receptor sin agarrar todavía: conecta el OTG";
        } else {
            agarre = "⚪ Receptor sin agarrar";
        }
        return new String[]{shizuku, permiso, lector, agarre};
    }
}
