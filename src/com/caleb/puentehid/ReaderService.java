package com.caleb.puentehid;

import android.content.Context;
import android.os.Process;

import java.io.FileInputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Lector real: corre como uid shell dentro de Shizuku
 * (UserService arrancado por Mauselin con bindUserService).
 *
 * Qué hace, en orden:
 *  1. Se conecta por socket local a Mauselin (solo cuando el
 *     puente está iniciado; si no, espera sin agarrar nada).
 *  2. Enumera /dev/input y elige TODOS los nodos del receptor
 *     2.4G (teclado y mouse pueden ser nodos distintos).
 *  3. EVIOCGRAB en cada uno: Android deja de verlos, el cursor
 *     no sale en el Samsung y las teclas no caen en el teléfono.
 *  4. Lee eventos crudos y manda reportes HID por el socket.
 * Al detenerse el puente, el socket se cierra y el agarre se
 * suelta: el receptor vuelve al teléfono solo.
 */
public class ReaderService extends IReaderService.Stub {

    private final Context context;
    private volatile boolean running = false;
    private volatile String status = "sin arrancar";
    private Thread thread;
    private volatile Socket socket;
    private final List<Integer> openFds = new ArrayList<>();
    private final List<FileInputStream> openStreams = new ArrayList<>();

    public ReaderService() {
        this.context = null;
    }

    public ReaderService(Context context) {
        this.context = context;
    }

    @Override
    public synchronized void startReader() {
        if (thread != null && thread.isAlive()) {
            running = true;
            return;
        }
        running = true;
        status = "arrancando (uid " + Process.myUid() + ")";
        thread = new Thread(this::loop, "mauselin-lector");
        thread.setDaemon(true);
        thread.setPriority(Thread.MAX_PRIORITY);
        thread.start();
    }

    @Override
    public void stopReader() {
        running = false;
        status = "detenido";
        closeAll();
    }

    @Override
    public String status() {
        return status;
    }

    @Override
    public void destroy() {
        stopReader();
        System.exit(0);
    }

    private void closeAll() {
        try { if (socket != null) socket.close(); } catch (Exception ignored) {}
        socket = null;
        synchronized (openFds) {
            for (int fd : openFds) {
                try { NativeGrab.nativeGrab(fd, 0); } catch (Throwable ignored) {}
                try { NativeGrab.nativeClose(fd); } catch (Throwable ignored) {}
            }
            openFds.clear();
        }
        synchronized (openStreams) {
            for (FileInputStream in : openStreams) {
                try { in.close(); } catch (Exception ignored) {}
            }
            openStreams.clear();
        }
    }

    private void loop() {
        boolean nativeOk = NativeGrab.ensureLoaded(context);
        while (running) {
            try {
                runSession(nativeOk);
            } catch (Exception e) {
                status = "reintentando: " + e.getMessage();
            }
            closeAll();
            sleep(500);
        }
    }

    private void runSession(boolean nativeOk) throws Exception {
        Socket s;
        try {
            s = new Socket("127.0.0.1", RawCaptureServer.RAW_PORT);
        } catch (Exception e) {
            status = "esperando «Iniciar conexión» en Mauselin";
            sleep(500);
            return;
        }
        // 2.2: sin Nagle. Con Nagle cada reportico esperaba el ACK
        // del anterior: decenas de ms de lentitud "fantasma".
        try {
            s.setTcpNoDelay(true);
            s.setSendBufferSize(16384);
            s.setPerformancePreferences(0, 1, 0); // latencia primero
        } catch (Exception ignored) {}
        socket = s;
        final OutputStream out = s.getOutputStream();
        send(out, "L lector Shizuku conectado (uid " + Process.myUid()
                + ", grab nativo " + (nativeOk ? "sí" : "NO")
                + " · " + NativeGrab.loadDetail + ")");
        if (!nativeOk) {
            send(out, "L ⚠️ sin librería de agarre: leo igual, pero el"
                    + " cursor seguirá saliendo en el Samsung");
        }

        // Esperar el receptor sin soltar el socket.
        List<ShizukuShellReader.Node> nodes;
        while (true) {
            if (!running) return;
            nodes = receiverNodes();
            if (!nodes.isEmpty()) break;
            status = "conectado, esperando el receptor OTG";
            send(out, "G 0 ");
            sleep(500);
            // Si Mauselin se detuvo, este envío falla y salimos.
            send(out, "P");
        }

        Sink sink = new Sink(out);
        List<Thread> readers = new ArrayList<>();
        int grabbed = 0;
        StringBuilder names = new StringBuilder();
        for (ShizukuShellReader.Node n : nodes) {
            if (names.length() > 0) names.append(" + ");
            names.append(n.name);
            Thread t = startNodeReader(n, nativeOk, sink, out);
            if (t != null) readers.add(t);
        }
        // El conteo real de agarrados lo publica cada hilo al abrir;
        // aquí solo esperamos a que alguno muera (OTG retirado o
        // puente detenido) para rehacer la sesión limpia.
        status = "leyendo " + names;
        int tick = 0;
        while (running && !s.isClosed()) {
            boolean anyAlive = false;
            for (Thread t : readers) if (t.isAlive()) anyAlive = true;
            if (!anyAlive) break;
            sleep(500);
            // Latido cada 2 s: si el puente se detuvo, falla y
            // soltamos todo. Sin despertar la CPU a cada rato.
            if (++tick % 4 == 0) send(out, "P");
        }
        send(out, "G 0 ");
    }

    private List<ShizukuShellReader.Node> receiverNodes() {
        List<ShizukuShellReader.Node> out = new ArrayList<>();
        for (ShizukuShellReader.Node n : ShizukuShellReader.enumerate()) {
            if (EvdevLogic.looksLikeReceiver(n.name, n.hasRelXY,
                    n.hasKeys, n.hasMouseButtons)) {
                out.add(n);
            }
        }
        return out;
    }

    private Thread startNodeReader(ShizukuShellReader.Node node,
                                   boolean nativeOk, Sink sink,
                                   OutputStream out) {
        Thread t = new Thread(() -> {
            if (nativeOk) {
                int fd = NativeGrab.nativeOpen(node.path);
                if (fd < 0) {
                    quietSend(out, "L 🔴 no pude abrir " + node.path
                            + " «" + node.name + "» (error " + (-fd) + ")");
                    return;
                }
                synchronized (openFds) { openFds.add(fd); }
                int g = NativeGrab.nativeGrab(fd, 1);
                if (g == 0) {
                    sink.onGrabbed(node.name);
                    quietSend(out, "L 🟢 agarrado en exclusiva "
                            + node.path + " «" + node.name + "»");
                } else {
                    quietSend(out, "L ⚠️ sin agarre en " + node.path
                            + " «" + node.name + "» (error " + (-g)
                            + "): leo igual, puede verse en el Samsung");
                }
                readNative(fd, node, sink);
                synchronized (openFds) { openFds.remove((Integer) fd); }
                try { NativeGrab.nativeClose(fd); } catch (Throwable ignored) {}
                sink.onUngrabbed(node.name);
            } else {
                try (FileInputStream in = new FileInputStream(node.path)) {
                    synchronized (openStreams) { openStreams.add(in); }
                    quietSend(out, "L leyendo sin agarre " + node.path
                            + " «" + node.name + "»");
                    readStream(in, node, sink);
                } catch (Exception e) {
                    quietSend(out, "L 🔴 " + node.path + ": " + e.getMessage());
                }
            }
        }, "mauselin-nodo-" + node.path);
        t.setDaemon(true);
        t.setPriority(Thread.MAX_PRIORITY);
        t.start();
        return t;
    }

    private void readNative(int fd, ShizukuShellReader.Node node, Sink sink) {
        // Prioridad alta del hilo lector: que el planificador no lo
        // deje detrás de cualquier cosa con la pantalla apagada.
        try { Process.setThreadPriority(-8); } catch (Throwable ignored) {}
        byte[] buf = new byte[EvdevLogic.EVENT_SIZE * 64];
        ByteBuffer direct = ByteBuffer.allocateDirect(buf.length);
        boolean useDirect = true;
        int filled = 0;
        while (running) {
            int r;
            if (useDirect) {
                try {
                    r = NativeGrab.nativeReadDirect(fd, direct, filled,
                            buf.length - filled);
                    if (r > 0) {
                        direct.position(filled);
                        direct.get(buf, filled, r);
                    }
                } catch (Throwable e) {
                    useDirect = false; // .so viejo: camino clásico
                    continue;
                }
            } else {
                r = NativeGrab.nativeRead(fd, buf, filled,
                        buf.length - filled);
            }
            if (r <= 0) return; // OTG retirado o fd cerrado
            filled += r;
            filled = drain(buf, filled, node, sink);
        }
    }

    private void readStream(FileInputStream in,
                            ShizukuShellReader.Node node, Sink sink)
            throws Exception {
        byte[] buf = new byte[EvdevLogic.EVENT_SIZE * 64];
        int filled = 0;
        while (running) {
            int r = in.read(buf, filled, buf.length - filled);
            if (r < 0) return;
            filled += r;
            filled = drain(buf, filled, node, sink);
        }
    }

    private int drain(byte[] buf, int filled,
                      ShizukuShellReader.Node node, Sink sink) {
        int off = 0;
        // Todo el lote ya leído se convierte y sale en UN write:
        // coalescencia sin espera, cero colas.
        synchronized (sink) {
            while (filled - off >= EvdevLogic.EVENT_SIZE) {
                EvdevLogic.Event e = EvdevLogic.parse(buf, off);
                off += EvdevLogic.EVENT_SIZE;
                if (e != null) sink.onEvent(e);
            }
            sink.endBatch();
        }
        int rest = filled - off;
        if (rest > 0) System.arraycopy(buf, off, buf, 0, rest);
        return rest;
    }

    /** Convierte eventos de todos los nodos a reportes HID binarios. */
    private final class Sink {
        private final OutputStream out;
        private final KeyMap.Tracker keys = new KeyMap.Tracker();
        private final EvdevLogic.MouseAccumulator mouse =
                new EvdevLogic.MouseAccumulator();
        private final FastProtocol.MouseCoalescer coalescer =
                new FastProtocol.MouseCoalescer();
        private byte[] batch = new byte[8192];
        private int batchLen = 0;
        private int grabbedCount = 0;
        private final List<String> grabbedNames = new ArrayList<>();

        Sink(OutputStream out) { this.out = out; }

        synchronized void onGrabbed(String name) {
            grabbedCount++;
            grabbedNames.add(name);
            publishGrab();
        }

        synchronized void onUngrabbed(String name) {
            if (grabbedCount > 0) grabbedCount--;
            grabbedNames.remove(name);
            publishGrab();
        }

        private void publishGrab() {
            StringBuilder sb = new StringBuilder();
            for (String n : grabbedNames) {
                if (sb.length() > 0) sb.append(" + ");
                sb.append(n);
            }
            quietSend(out, "G " + grabbedCount + " " + sb);
            status = grabbedCount > 0
                    ? "agarrado en exclusiva: " + sb
                    : "sin agarre";
        }

        private void ensure(int extra) {
            if (batchLen + extra > batch.length) {
                byte[] bigger = new byte[Math.max(batch.length * 2,
                        batchLen + extra)];
                System.arraycopy(batch, 0, bigger, 0, batchLen);
                batch = bigger;
            }
        }

        private void flushMouse() {
            ensure(64);
            batchLen += coalescer.flush(batch, batchLen);
        }

        /** Llamado con el lote completo ya convertido: un write. */
        synchronized void endBatch() {
            flushMouse();
            if (batchLen == 0) return;
            try {
                synchronized (out) {
                    out.write(batch, 0, batchLen);
                    out.flush();
                }
            } catch (Exception ignored) {}
            batchLen = 0;
        }

        synchronized void onEvent(EvdevLogic.Event e) {
            HidReports.MouseState ms = mouse.onEvent(e);
            if (ms != null) {
                ensure(64);
                batchLen += coalescer.add(ms.buttons, ms.dx, ms.dy,
                        ms.wheel, batch, batchLen);
            }
            if (e.type == EvdevLogic.EV_KEY
                    && !EvdevLogic.isMouseButton(e.code)) {
                int android = EvdevLogic.androidKeyCode(e.code);
                if (android != 0) {
                    HidReports.KeyboardState ks = keys.onKey(
                            android, e.value != 0, e.value == 2 ? 1 : 0);
                    if (ks != null) {
                        flushMouse(); // orden: mouse antes que tecla
                        ensure(16);
                        batchLen += FastProtocol.writeHeader(batch,
                                batchLen, FastProtocol.TYPE_KEYBOARD, 8);
                        System.arraycopy(ks.toReport(), 0, batch,
                                batchLen, 8);
                        batchLen += 8;
                    }
                }
            }
        }
    }

    /** Tramas de control (log/agarre/latido), fuera del camino caliente. */
    private static void send(OutputStream out, String line) throws Exception {
        int type;
        String payload;
        if (line.startsWith("L ")) {
            type = FastProtocol.TYPE_LOG; payload = line.substring(2);
        } else if (line.startsWith("G ")) {
            type = FastProtocol.TYPE_GRAB; payload = line.substring(2);
        } else {
            type = FastProtocol.TYPE_PING; payload = "";
        }
        byte[] data = payload.getBytes(StandardCharsets.UTF_8);
        if (data.length > FastProtocol.MAX_PAYLOAD) {
            byte[] cut = new byte[FastProtocol.MAX_PAYLOAD];
            System.arraycopy(data, 0, cut, 0, cut.length);
            data = cut;
        }
        synchronized (out) {
            out.write(type);
            out.write(data.length);
            if (data.length > 0) out.write(data);
            out.flush();
        }
    }

    private static void quietSend(OutputStream out, String line) {
        try { send(out, line); } catch (Exception ignored) {}
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) {}
    }
}
