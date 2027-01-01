package com.caleb.puentehid;

/**
 * Protocolo binario lector shell -> Mauselin (2.2, rendimiento).
 *
 * Antes (<=2.1): líneas de texto "M 01ff02.." con hex formateado con
 * String.format por byte, BufferedReader.readLine y parseInt por byte,
 * sobre un socket TCP SIN TCP_NODELAY: Nagle podía retener cada
 * reportico esperando ACK (decenas de ms) y el texto costaba CPU en
 * cada movimiento del mouse. Ahora: tramas binarias [tipo][largo]
 * [carga], un solo write por lote ya leído, TCP_NODELAY en los dos
 * extremos. Sin colas ni esperas: lo que ya llegó se manda ya.
 *
 * Tipos: 1 teclado (8 B), 2 mouse (4 B), 3 log (texto UTF-8),
 * 4 agarre (texto "n nombres"), 5 latido (sin datos).
 * Código puro, sin Android: se prueba en PC.
 */
public final class FastProtocol {

    public static final int TYPE_KEYBOARD = 1;
    public static final int TYPE_MOUSE = 2;
    public static final int TYPE_LOG = 3;
    public static final int TYPE_GRAB = 4;
    public static final int TYPE_PING = 5;
    public static final int HEADER = 2;
    public static final int MAX_PAYLOAD = 250;

    private FastProtocol() {}

    /** Escribe la cabecera en buf[off..off+1]; devuelve HEADER. */
    public static int writeHeader(byte[] buf, int off, int type, int len) {
        buf[off] = (byte) type;
        buf[off + 1] = (byte) len;
        return HEADER;
    }

    public static boolean validHeader(int type, int len) {
        if (len < 0 || len > MAX_PAYLOAD) return false;
        switch (type) {
            case TYPE_KEYBOARD: return len == 8;
            case TYPE_MOUSE: return len == 4;
            case TYPE_LOG:
            case TYPE_GRAB: return true;
            case TYPE_PING: return len == 0;
            default: return false;
        }
    }

    /**
     * Coalescencia de mouse SIN espera: junta solo los frames que ya
     * llegaron en el mismo lote de lectura (nunca espera a que llegue
     * otro). Si cambian los botones, el acumulado anterior se vuelca
     * antes, para que el clic caiga donde cayó. La rueda se suma.
     */
    public static final class MouseCoalescer {
        private boolean pending;
        private int buttons, dx, dy, wheel;

        public boolean hasPending() { return pending; }

        /**
         * Añade un frame. Si hay que volcar el anterior por cambio de
         * botones, lo escribe en out[off..] y devuelve bytes escritos;
         * si no, devuelve 0.
         */
        public int add(int btn, int ddx, int ddy, int ww,
                       byte[] out, int off) {
            int written = 0;
            if (pending && (btn & 0x07) != buttons) {
                written = flush(out, off);
            }
            if (!pending) {
                pending = true;
                buttons = btn & 0x07;
                dx = dy = wheel = 0;
            }
            dx += ddx; dy += ddy; wheel += ww;
            return written;
        }

        /** Vuelca lo acumulado como tramas mouse; bytes escritos. */
        public int flush(byte[] out, int off) {
            if (!pending) return 0;
            int n = 0;
            int x = dx, y = dy, w = wheel;
            do {
                int cx = clamp127(x), cy = clamp127(y), cw = clamp127(w);
                n += writeHeader(out, off + n, TYPE_MOUSE, 4);
                out[off + n] = (byte) buttons;
                out[off + n + 1] = (byte) cx;
                out[off + n + 2] = (byte) cy;
                out[off + n + 3] = (byte) cw;
                n += 4;
                x -= cx; y -= cy; w -= cw;
            } while (x != 0 || y != 0 || w != 0);
            pending = false;
            dx = dy = wheel = 0;
            return n;
        }

        public void reset() { pending = false; dx = dy = wheel = 0; }
    }

    private static int clamp127(int v) {
        return Math.max(-127, Math.min(127, v));
    }

    /**
     * QoS HID (2.2): la 2.1 pedía tokenRate 800 B/s y latencia
     * 11250 µs (el ejemplo de AOSP). Un mouse a ~125 reportes/s con
     * la sobrecarga L2CAP pasa de 800 B/s: el token bucket estrangulaba
     * el flujo y la latencia pedida dejaba dormir el enlace en sniff.
     * Ahora se pide de sobra para teclado+mouse y latencia corta para
     * que el enlace no se duerma entre reportes.
     * Orden del constructor Android: serviceType, tokenRate,
     * tokenBucketSize, peakBandwidth, latency, delayVariation.
     */
    public static final int QOS_TOKEN_RATE = 20000;   // B/s, de sobra
    public static final int QOS_TOKEN_BUCKET = 128;   // B de ráfaga
    public static final int QOS_PEAK_BANDWIDTH = 0;   // 0 = sin tope
    public static final int QOS_LATENCY_US = 5000;    // enlace despierto
}
