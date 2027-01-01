import com.caleb.puentehid.LinkState;

public class LinkStateTest {
    static int passed = 0, total = 0;
    static void check(String name, boolean cond) {
        total++;
        if (cond) passed++; else System.out.println("FALLO: " + name);
    }
    public static void main(String[] args) {
        check("verde solo conectado",
            LinkState.destination(true, true, true, "Tab").startsWith("🟢"));
        check("rojo sin conectar aunque registrado",
            LinkState.destination(true, true, false, "Tab").startsWith("🔴"));
        check("rojo puente detenido",
            LinkState.destination(false, true, true, "Tab").startsWith("🔴"));
        check("amarillo registrando",
            LinkState.destination(true, false, false, "Tab").startsWith("🟡"));
        check("avisa que no llega",
            LinkState.destination(true, true, false, "Tab").contains("NO llega"));
        check("claim completo verde",
            LinkState.claimLine("Teclado", 2, 2, true).startsWith("🟢"));
        check("claim parcial rojo",
            LinkState.claimLine("Teclado", 1, 2, true).startsWith("🔴"));
        check("claim detenido rojo",
            LinkState.claimLine("Teclado", 2, 2, false).contains("no (puente detenido"));
        check("contadores", LinkState.counters(10, 2, 3).contains("10 ok")
            && LinkState.counters(10, 2, 3).contains("3 sin destino"));
        check("aviso dropped 1 y 50, no 2",
            LinkState.shouldWarnDropped(1) && LinkState.shouldWarnDropped(50)
            && !LinkState.shouldWarnDropped(2));
        System.out.println("LinkState: " + passed + "/" + total);
        if (passed != total) System.exit(1);
    }
}
