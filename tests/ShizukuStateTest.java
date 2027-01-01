import com.caleb.puentehid.ShizukuState;

public class ShizukuStateTest {
    static int ok = 0, total = 0;
    static void check(boolean cond, String name) {
        total++;
        if (cond) ok++;
        else System.out.println("FALLO: " + name);
    }
    public static void main(String[] args) {
        // Caso Caleb 2.0: Shizuku conectado pero Mauselin sin
        // autorizar y lector sin arrancar.
        ShizukuState.Snapshot s = new ShizukuState.Snapshot();
        s.instalado = true; s.corriendo = true;
        String[] l = ShizukuState.lineas(s);
        check(l.length == 4, "cuatro lineas");
        check(l[0].contains("corriendo"), "shizuku corriendo");
        check(l[1].contains("NO autorizado"), "no autorizado visible");
        check(ShizukuState.necesitaAccion(s), "boton visible");
        check(ShizukuState.textoBoton(s).contains("Autorizar"),
                "boton autorizar");

        s.autorizado = true;
        check(ShizukuState.textoBoton(s).contains("Arrancar"),
                "boton arrancar tras autorizar");
        check(ShizukuState.necesitaAccion(s), "aun falta lector");

        s.lectorAtado = true;
        s.detalleLector = "esperando «Iniciar conexión» en Mauselin";
        check(!ShizukuState.necesitaAccion(s), "sin boton con lector");
        check(ShizukuState.lineas(s)[2].contains("esperando"),
                "detalle lector");

        s.lectorConectado = true;
        check(ShizukuState.lineas(s)[3].contains("sin agarrar"),
                "conectado sin agarre aun");
        s.agarrados = 2;
        check(ShizukuState.lineas(s)[3].contains("exclusiva")
                && ShizukuState.lineas(s)[3].contains("2 nodos"),
                "agarrado exclusiva 2 nodos");
        s.agarrados = 1;
        check(ShizukuState.lineas(s)[3].contains("1 nodo)"),
                "singular nodo");

        ShizukuState.Snapshot sin = new ShizukuState.Snapshot();
        check(ShizukuState.lineas(sin)[0].contains("no instalado"),
                "sin shizuku");
        check(!ShizukuState.necesitaAccion(sin), "sin boton sin shizuku");

        ShizukuState.Snapshot parado = new ShizukuState.Snapshot();
        parado.instalado = true;
        check(ShizukuState.lineas(parado)[0].contains("no corriendo"),
                "instalado no corriendo");
        check(!ShizukuState.necesitaAccion(parado),
                "sin boton si no corre");

        System.out.println("ShizukuStateTest " + ok + "/" + total);
        if (ok != total) System.exit(1);
    }
}
