package com.caleb.puentehid;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Carga la librería nativa de EVIOCGRAB dentro del proceso shell
 * de Shizuku. Varios caminos, en orden, porque el classloader del
 * UserService no siempre trae la ruta nativa de la app.
 */
public final class NativeGrab {

    private NativeGrab() {}

    public static volatile boolean loaded = false;
    public static volatile String loadDetail = "sin intentar";

    public static synchronized boolean ensureLoaded(Context ctx) {
        if (loaded) return true;
        StringBuilder tried = new StringBuilder();
        try {
            System.loadLibrary("mauselingrab");
            loaded = true;
            loadDetail = "loadLibrary";
            return true;
        } catch (Throwable e) {
            tried.append("loadLibrary: ").append(shortMsg(e));
        }
        ApplicationInfo ai = ctx != null ? ctx.getApplicationInfo() : null;
        if (ai != null && ai.nativeLibraryDir != null) {
            File f = new File(ai.nativeLibraryDir, "libmauselingrab.so");
            if (f.exists()) {
                try {
                    System.load(f.getAbsolutePath());
                    loaded = true;
                    loadDetail = "nativeLibraryDir";
                    return true;
                } catch (Throwable e) {
                    tried.append(" · dir: ").append(shortMsg(e));
                }
            }
        }
        // Último camino: sacar el .so del APK a /data/local/tmp,
        // donde el uid shell sí puede escribir.
        if (ai != null && ai.sourceDir != null) {
            for (String abi : Build.SUPPORTED_ABIS) {
                try {
                    File out = extract(ai.sourceDir, abi);
                    if (out == null) continue;
                    System.load(out.getAbsolutePath());
                    loaded = true;
                    loadDetail = "extraída del APK (" + abi + ")";
                    return true;
                } catch (Throwable e) {
                    tried.append(" · apk/").append(abi).append(": ")
                            .append(shortMsg(e));
                }
            }
        }
        loadDetail = tried.toString();
        return false;
    }

    private static File extract(String apk, String abi) throws Exception {
        String entry = "lib/" + abi + "/libmauselingrab.so";
        try (ZipFile zip = new ZipFile(apk)) {
            ZipEntry ze = zip.getEntry(entry);
            if (ze == null) return null;
            File out = new File("/data/local/tmp/libmauselingrab.so");
            try (InputStream in = zip.getInputStream(ze);
                 FileOutputStream fos = new FileOutputStream(out)) {
                byte[] buf = new byte[8192];
                int r;
                while ((r = in.read(buf)) > 0) fos.write(buf, 0, r);
            }
            //noinspection ResultOfMethodCallIgnored
            out.setExecutable(true, false);
            return out;
        }
    }

    private static String shortMsg(Throwable e) {
        String m = e.getMessage();
        if (m == null) m = e.getClass().getSimpleName();
        return m.length() > 90 ? m.substring(0, 90) : m;
    }

    public static native int nativeOpen(String path);
    public static native int nativeGrab(int fd, int grab);
    public static native int nativeRead(int fd, byte[] buf, int off, int len);
    /** Lee directo a un ByteBuffer directo: sin copia GetByteArrayElements. */
    public static native int nativeReadDirect(int fd, java.nio.ByteBuffer buf,
                                              int off, int len);
    public static native int nativeClose(int fd);
}
