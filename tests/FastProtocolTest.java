import com.caleb.puentehid.FastProtocol;

public class FastProtocolTest {
    static int passed = 0, total = 0;
    static void check(String name, boolean ok) {
        total++;
        if (ok) passed++; else System.out.println("FALLO: " + name);
    }

    public static void main(String[] args) {
        byte[] buf = new byte[4096];

        // Cabeceras válidas e inválidas.
        check("teclado 8 ok", FastProtocol.validHeader(1, 8));
        check("mouse 4 ok", FastProtocol.validHeader(2, 4));
        check("teclado 7 no", !FastProtocol.validHeader(1, 7));
        check("tipo 9 no", !FastProtocol.validHeader(9, 4));
        check("largo enorme no", !FastProtocol.validHeader(3, 251));
        check("ping 0 ok", FastProtocol.validHeader(5, 0));

        // Coalescencia: 3 frames ya llegados -> 1 reporte sumado.
        FastProtocol.MouseCoalescer c = new FastProtocol.MouseCoalescer();
        check("add1 sin volcado", c.add(0, 5, 1, 0, buf, 0) == 0);
        check("add2 sin volcado", c.add(0, 7, -2, 0, buf, 0) == 0);
        check("add3 rueda", c.add(0, 0, 0, 1, buf, 0) == 0);
        int n = c.flush(buf, 0);
        check("flush 1 trama", n == 6 && buf[0] == 2 && buf[1] == 4);
        check("dx sumado 12", buf[3] == 12);
        check("dy sumado -1", buf[4] == -1);
        check("rueda 1", buf[5] == 1);
        check("flush vacío 0", c.flush(buf, 0) == 0);

        // Cambio de botones vuelca antes: el clic no se mueve.
        c.add(0, 10, 0, 0, buf, 0);
        int w = c.add(1, 3, 0, 0, buf, 0);
        check("cambio botón vuelca", w == 6 && buf[2] == 0 && buf[3] == 10);
        n = c.flush(buf, 0);
        check("clic con su dx", n == 6 && buf[2] == 1 && buf[3] == 3);

        // Deltas grandes se parten en -127..127 sin perder nada.
        c.add(0, 300, -260, 0, buf, 0);
        n = c.flush(buf, 0);
        int sumX = 0, sumY = 0, frames = 0;
        for (int off = 0; off < n; off += 6) {
            frames++; sumX += buf[off + 3]; sumY += buf[off + 4];
        }
        check("300 partido suma 300", sumX == 300 && frames == 3);
        check("-260 partido suma -260", sumY == -260);

        // QoS: más que el estrangulamiento de la 2.1 (800 B/s, 11250 µs).
        check("qos token de sobra", FastProtocol.QOS_TOKEN_RATE >= 10000);
        check("qos latencia corta", FastProtocol.QOS_LATENCY_US <= 6250);

        System.out.println("FastProtocolTest " + passed + "/" + total);
        if (passed != total) System.exit(1);
    }
}
