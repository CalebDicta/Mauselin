package com.caleb.puentehid;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppQosSettings;
import android.bluetooth.BluetoothHidDeviceAppSdpSettings;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;
import android.hardware.usb.UsbInterface;
import android.hardware.input.InputManager;
import android.hardware.usb.UsbManager;
import android.os.Build;
import android.os.IBinder;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.InputDevice;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;

/**
 * Servicio puente: lee teclado/mouse USB en crudo (OTG) y reenvía por
 * Bluetooth HID. Corre en primer plano con wake lock parcial para seguir
 * con la pantalla apagada.
 */
public class BridgeService extends Service {

    public static final String ACTION_START = "com.caleb.puentehid.START";
    public static final String ACTION_STOP = "com.caleb.puentehid.STOP";
    public static final String EXTRA_BT_ADDRESS = "bt_address";
    public static final String EXTRA_BT_PERIPHERAL = "bt_peripheral";
    public static final String ACTION_USB_SCAN = "com.caleb.puentehid.USB_SCAN";
    private static final String ACTION_USB_PERMISSION = "com.caleb.puentehid.USB_PERMISSION";
    private static final String CHANNEL = "mauselin";
    private static final int NOTIF_ID = 41;

    public interface Listener {
        void onStateChanged();
        void onLog(String line);
    }

    // Estado visible para la UI
    public static volatile boolean running = false;
    public static volatile String btState = "Sin conectar";
    public static volatile String btTargetName = "";
    public static volatile boolean wakeLockHeld = false;
    public static volatile boolean btRegistered = false;
    public static volatile String identityState = "sin aplicar";
    public static volatile String adapterNameReal = "?";
    public static volatile int adapterScanMode = -1;
    public static volatile boolean btConnected = false;
    public static volatile long sendOk = 0;
    public static volatile long sendFail = 0;
    public static volatile long droppedNoDestination = 0;
    public static volatile int usbCount = -1;
    public static volatile int claimedInterfaceCount = 0; // -1 sin escanear, 0 nada por OTG
    public static volatile String lastSendResult = "sin reportes todavía";
    public static volatile String lastReportHex = "—";
    public static volatile String btConnectionDetail = "sin comprobar";
    public static volatile String hostNegotiation = "la tableta aún no pidió protocolo ni reportes";
    public static final List<String> usbClaimLines = new ArrayList<>();
    public static final List<String> usbDevices = new ArrayList<>();
    public static final List<String> recentLog = new ArrayList<>();
    private static Listener listener;
    private static volatile BridgeService instance;

    /** Receptor: -1 sin comprobar, 0 no presente, 1 presente. */
    public static volatile int receiverPresent = -1;
    public static volatile String receiverNames = "";

    /**
     * Presencia del receptor vía InputManager (1.0): si el teclado y
     * el mouse se apagaron o el OTG se soltó, se dice claro en vez de
     * fingir captura. Registra solo transiciones.
     */
    /** Receptor físico OTG, excluyendo entradas internas Samsung. */
    private static boolean isReceiverCandidate(InputDevice d) {
        if (d.isVirtual()) return false;
        int sources = d.getSources();
        boolean kb = (sources & 0x101) == 0x101 || d.getKeyboardType() == 2;
        boolean ms = (sources & 0x2002) == 0x2002
                || (sources & 0x20004) == 0x20004
                || (sources & 0x100008) == 0x100008;
        if (!kb && !ms) return false;
        String n = d.getName() == null ? ""
                : d.getName().toLowerCase(java.util.Locale.ROOT);
        return !(n.startsWith("sec_") || n.contains("samsung")
                || n.contains("touchpad") || n.contains("virtual")
                || n.contains("fingerprint") || n.contains("gpio"));
    }

    public static void refreshReceiverPresence(Context ctx) {
        if (ctx == null) return;
        List<String> names = new ArrayList<>();
        try {
            for (int id : InputDevice.getDeviceIds()) {
                InputDevice d = InputDevice.getDevice(id);
                if (d == null) continue;
                if (isReceiverCandidate(d)) {
                    if (!names.contains(d.getName())) names.add(d.getName());
                }
            }
        } catch (Exception ignored) {}
        int present = names.isEmpty() ? 0 : 1;
        String joined = String.join(", ", names);
        if (present != receiverPresent) {
            if (present == 1 && receiverPresent == 0) {
                log("🟢 Receptor reconectado: " + joined);
            } else if (present == 0 && receiverPresent == 1) {
                log("🔴 Receptor no presente: revisa OTG/batería del"
                        + " teclado y mouse");
            }
            receiverPresent = present;
            receiverNames = joined;
            stateChanged();
        } else if (!joined.equals(receiverNames)) {
            receiverNames = joined;
            stateChanged();
        }
    }

    private InputManager inputManager;
    private InputManager.InputDeviceListener inputListener;

    private void registerInputListener() {
        inputManager = getSystemService(InputManager.class);
        if (inputManager == null) return;
        inputListener = new InputManager.InputDeviceListener() {
            @Override public void onInputDeviceAdded(int deviceId) {
                refreshReceiverPresence(BridgeService.this);
            }
            @Override public void onInputDeviceChanged(int deviceId) {
                refreshReceiverPresence(BridgeService.this);
            }
            @Override public void onInputDeviceRemoved(int deviceId) {
                refreshReceiverPresence(BridgeService.this);
            }
        };
        inputManager.registerInputDeviceListener(inputListener, handler);
        refreshReceiverPresence(this);
    }

    private void unregisterInputListener() {
        if (inputManager != null && inputListener != null) {
            try { inputManager.unregisterInputDeviceListener(inputListener); }
            catch (Exception ignored) {}
        }
        inputListener = null;
    }

    /** Envío desde el lector shell. Devuelve si salió. */
    public static boolean sendKeyboardExternal(HidReports.KeyboardState st) {
        return sendReportFast(HidReports.REPORT_ID_KEYBOARD, st.toReport());
    }

    public static boolean sendMouseExternal(HidReports.MouseState st) {
        boolean ok = true;
        for (byte[] r : st.toReports()) {
            ok = sendReportFast(HidReports.REPORT_ID_MOUSE, r) && ok;
        }
        return ok;
    }

    /**
     * Camino caliente (2.2): directo a sendReport. Sin hex, sin log
     * por tecla, sin refrescar la UI por movimiento y sin revalidar
     * el perfil en cada reporte (los callbacks avisan desconexión).
     * Antes cada reporte formateaba texto, creaba un SimpleDateFormat
     * en el log y posteaba un refresh completo a la UI: eso frenaba.
     */
    public static boolean sendReportFast(int reportId, byte[] report) {
        BridgeService b = instance;
        if (b == null || !running) return false;
        return b.sendReportChecked(reportId, report);
    }

    /** Modo de captura activo. */
    public static String activeMode() {
        if (!running) return "detenido";
        if (RawCaptureServer.readerConnected) return "lector Shizuku/shell";
        if (claimedInterfaceCount > 0) return "USB en crudo (OTG)";
        return "esperando lector";
    }

    public static void setListener(Listener l) { listener = l; }

    private UsbManager usbManager;
    private BluetoothHidDevice hidDevice;
    private BluetoothDevice btTarget;
    private PowerManager.WakeLock wakeLock;
    private volatile boolean active = false;
    private final Map<String, Session> sessions = new LinkedHashMap<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int reconnectAttempt = 0;
    private long lastRefreshMs = 0;
    private long lastConnectAttemptMs = 0;
    private final Runnable reconnectRunnable = new Runnable() {
        @Override public void run() {
            if (!active || btConnected) return;
            if (btRegistered && btTarget != null) connectBt();
            if (!btConnected) scheduleReconnect();
        }
    };

    /** Reintento con backoff 6→12→24→48→60 s y registro resumido:
     *  en la captura el bucle cada 6 s inundaba el registro. */
    private void scheduleReconnect() {
        handler.removeCallbacks(reconnectRunnable);
        reconnectAttempt++;
        long delay = BtDiag.reconnectDelayMs(reconnectAttempt);
        if (BtDiag.shouldLogReconnect(reconnectAttempt)) {
            log("Reintento " + reconnectAttempt + " de conexión a "
                    + btTargetName + " en " + (delay / 1000) + " s"
                    + (reconnectAttempt > 3 ? " (registro resumido)" : ""));
        }
        handler.postDelayed(reconnectRunnable, delay);
    }
    private BroadcastReceiver usbReceiver;

    private static final java.text.SimpleDateFormat LOG_FMT =
            new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US);

    static void log(String line) {
        String stamped;
        synchronized (LOG_FMT) {
            stamped = LOG_FMT.format(new java.util.Date()) + "  " + line;
        }
        synchronized (recentLog) {
            recentLog.add(0, stamped);
            while (recentLog.size() > 40) recentLog.remove(recentLog.size() - 1);
        }
        if (listener != null) listener.onLog(stamped);
    }

    static void stateChanged() {
        if (listener != null) listener.onStateChanged();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            shutdown();
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null && ACTION_USB_SCAN.equals(intent.getAction())) {
            if (active) { scanUsb(); return START_STICKY; }
            stopSelf(); return START_NOT_STICKY;
        }
        if (active) {
            String addr = intent != null ? intent.getStringExtra(EXTRA_BT_ADDRESS) : null;
            if (addr != null && (btTarget == null || !addr.equals(btTarget.getAddress()))) {
                BluetoothManager bm = getSystemService(BluetoothManager.class);
                BluetoothAdapter ad = bm != null ? bm.getAdapter() : null;
                if (ad != null) {
                    btTarget = ad.getRemoteDevice(addr);
                    btTargetName = safeName(btTarget);
                    btConnected = false;
                    reconnectAttempt = 0; lastConnectAttemptMs = 0;
                    log("Nuevo destino: " + btTargetName);
                    connectBt();
                }
            }
            scanUsb();
            return START_STICKY;
        }
        active = true;
        instance = this;
        reconnectAttempt = 0; lastConnectAttemptMs = 0;
        sendOk = 0; sendFail = 0; droppedNoDestination = 0;
        btRegistered = false; btConnected = false;
        lastSendResult = "sin reportes todavía";
        running = true;
        RawCaptureServer.start();

        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(
                CHANNEL, "Puente HID", NotificationManager.IMPORTANCE_LOW));
        Notification notif = buildNotification("Puente activo: OTG → Bluetooth");
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        } else {
            startForeground(NOTIF_ID, notif);
        }

        PowerManager pm = getSystemService(PowerManager.class);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Mauselin:puente");
        wakeLock.setReferenceCounted(false);
        wakeLock.acquire();
        wakeLockHeld = true;

        usbManager = getSystemService(UsbManager.class);
        String address = intent != null ? intent.getStringExtra(EXTRA_BT_ADDRESS) : null;
        if (intent != null && intent.getBooleanExtra(EXTRA_BT_PERIPHERAL, false)) {
            log("⚠️ El destino elegido parece un teclado/mouse, no la tableta: "
                    + "elige tu Tab S9 FE como destino");
        }
        setupBluetooth(address);
        registerInputListener();
        registerUsbReceiver();
        scanUsb();
        log("Puente iniciado (pantalla puede apagarse)");
        stateChanged();
        return START_STICKY;
    }

    private Notification buildNotification(String text) {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent openPi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_IMMUTABLE);
        Intent stop = new Intent(this, BridgeService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL)
                .setContentTitle("Mauselin")
                .setContentText(text)
                .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                .setContentIntent(openPi)
                .addAction(new Notification.Action.Builder(null, "Detener", stopPi).build())
                .setOngoing(true)
                .build();
    }

    // ---------- Bluetooth HID ----------

    private void setupBluetooth(final String address) {
        BluetoothManager bm = getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = bm != null ? bm.getAdapter() : null;
        if (adapter == null || !adapter.isEnabled()) {
            btState = "Bluetooth apagado";
            log("Bluetooth apagado: actívalo y vuelve a iniciar");
            stateChanged();
            return;
        }
        if (address != null) {
            try {
                btTarget = adapter.getRemoteDevice(address);
                btTargetName = safeName(btTarget);
            } catch (Exception e) {
                log("Dirección Bluetooth no válida");
            }
        }
        btState = "Registrando como teclado+mouse…";
        if (address == null) {
            log("🟡 Modo emparejamiento: sin destino previo. Registrando"
                    + " HID «Mauselin»; toca «Hacerme visible» y empareja"
                    + " desde la Tab. Hasta conectar, nada se envía.");
        }
        // Orden: renombrar ANTES de registrar el SDP HID, para que al
        // buscar desde la Tab ya salga «Mauselin».
        applyBluetoothIdentity(adapter);
        try {
            adapterNameReal = adapter.getName();
            adapterScanMode = adapter.getScanMode();
        } catch (SecurityException ignored) {}
        adapter.getProfileProxy(this, new BluetoothProfile.ServiceListener() {
            @Override
            public void onServiceConnected(int profile, BluetoothProfile proxy) {
                if (profile != BluetoothProfile.HID_DEVICE) return;
                hidDevice = (BluetoothHidDevice) proxy;
                BluetoothHidDeviceAppSdpSettings sdp = new BluetoothHidDeviceAppSdpSettings(
                        HidIdentity.SDP_NAME, HidIdentity.SDP_DESCRIPTION,
                        HidIdentity.SDP_PROVIDER,
                        BluetoothHidDevice.SUBCLASS1_COMBO, HidReports.comboDescriptor());
                // QoS 2.2: antes 800 B/s + latencia 11250 µs (ejemplo
                // AOSP) estrangulaba un mouse a ~125 reportes/s y
                // dejaba dormir el enlace en sniff. Ahora token de
                // sobra y latencia corta: señal despierta. La versión
                // Bluetooth la manda el hardware (S22 5.2, Tab 5.3);
                // por software no se puede subir, sí usarla sin freno.
                BluetoothHidDeviceAppQosSettings qos = new BluetoothHidDeviceAppQosSettings(
                        BluetoothHidDeviceAppQosSettings.SERVICE_BEST_EFFORT,
                        FastProtocol.QOS_TOKEN_RATE,
                        FastProtocol.QOS_TOKEN_BUCKET,
                        FastProtocol.QOS_PEAK_BANDWIDTH,
                        FastProtocol.QOS_LATENCY_US,
                        BluetoothHidDeviceAppQosSettings.MAX);
                boolean ok = hidDevice.registerApp(sdp, qos, qos,
                        Executors.newSingleThreadExecutor(),
                        new BluetoothHidDevice.Callback() {
                            @Override
                            public void onAppStatusChanged(BluetoothDevice pluggedDevice, boolean registered) {
                                btRegistered = registered;
                                log(registered ? "Registrado como dispositivo HID"
                                        : "Registro HID retirado");
                                if (registered && pluggedDevice != null) {
                                    // La tableta ya estaba enchufada al HID:
                                    // ese es el destino real, no uno supuesto.
                                    btTarget = pluggedDevice;
                                    btTargetName = safeName(pluggedDevice);
                                    log("Dispositivo HID enchufado: " + btTargetName);
                                }
                                if (registered) {
                                    refreshBtConnection();
                                    if (!btConnected && btTarget != null) {
                                        connectBt();
                                        if (!btConnected) scheduleReconnect();
                                    }
                                }
                                stateChanged();
                            }

                            @Override
                            public void onConnectionStateChanged(BluetoothDevice device, int state) {
                                String name = safeName(device);
                                btConnectionDetail = "onConnectionStateChanged estado="
                                        + state + " (" + name + ")";
                                if (state == BluetoothProfile.STATE_CONNECTED) {
                                    btTarget = device;
                                    btTargetName = name;
                                    btConnected = true;
                                    reconnectAttempt = 0;
                                    btState = "Conectado a " + name;
                                    log("🟢 Bluetooth HID conectado a " + name
                                            + ": ya puede recibir teclado/mouse");
                                    handler.removeCallbacks(reconnectRunnable);
                                } else if (state == BluetoothProfile.STATE_CONNECTING) {
                                    btState = "Conectando a " + name + "…";
                                } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                                    boolean wasConnected = btConnected;
                                    btConnected = false;
                                    btState = "Desconectado de " + name;
                                    // Resumido: solo el primer aviso y cada
                                    // 5 intentos; el resto no inunda.
                                    if (wasConnected || reconnectAttempt <= 1
                                            || BtDiag.shouldLogReconnect(reconnectAttempt)) {
                                        log("🔴 Bluetooth HID desconectado de " + name
                                                + ": lo que teclees NO llega");
                                    }
                                    scheduleReconnect();
                                }
                                stateChanged();
                            }

                            @Override
                            public void onGetReport(BluetoothDevice device, byte type, byte id,
                                                    int bufferSize) {
                                hostNegotiation = "la tableta pidió un reporte (tipo "
                                        + type + ", ID " + id + "): perfil HID negociado";
                                log("🟢 " + hostNegotiation);
                                // Responder con reporte vacío del tipo pedido.
                                if (hidDevice != null) {
                                    byte[] empty = id == HidReports.REPORT_ID_MOUSE
                                            ? new byte[4] : new byte[8];
                                    hidDevice.replyReport(device, type, id, empty);
                                }
                            }

                            @Override
                            public void onSetReport(BluetoothDevice device, byte type, byte id,
                                                    byte[] data) {
                                // LEDs del teclado: se ignoran en el prototipo.
                            }

                            @Override
                            public void onSetProtocol(BluetoothDevice device, byte protocol) {
                                hostNegotiation = "la tableta pidió protocolo "
                                        + (protocol == 0 ? "boot" : "report")
                                        + ": perfil HID negociado";
                                log("🟢 " + hostNegotiation);
                            }
                        });
                if (!ok) {
                    btState = "No se pudo registrar el HID";
                    log("registerApp devolvió false");
                    stateChanged();
                }
            }

            @Override
            public void onServiceDisconnected(int profile) {
                hidDevice = null;
                btRegistered = false;
                btConnected = false;
                btState = "Perfil HID no disponible";
                stateChanged();
            }
        }, BluetoothProfile.HID_DEVICE);
    }

    /**
     * Identidad de receptor (0.7): nombre del adaptador temporalmente
     * «Mauselin» mientras el puente vive, para que la tableta lo vea
     * como receptor teclado/mouse y no como el teléfono. El original
     * se guarda en preferencias y se restaura al detener, incluso si
     * la app murió con el nombre cambiado.
     */
    private void applyBluetoothIdentity(BluetoothAdapter adapter) {
        try {
            android.content.SharedPreferences prefs =
                    getSharedPreferences("mauselin", MODE_PRIVATE);
            String saved = prefs.getString("bt_original_name", null);
            String current = adapter.getName();
            String original = HidIdentity.originalToSave(saved, current);
            if (original != null) {
                prefs.edit().putString("bt_original_name", original).apply();
            }
            if (HidIdentity.shouldRename(current)) {
                boolean ok = adapter.setName(HidIdentity.SDP_NAME);
                // No fiarse del retorno: verificar con getName real,
                // ahora y otra vez a los 2 s (One UI puede tardar o
                // bloquear en silencio; el usuario no vio «Mauselin»).
                String after = null;
                try { after = adapter.getName(); } catch (SecurityException ignored) {}
                identityState = HidIdentity.renameVerdict(ok, after);
                log("Identidad Bluetooth: " + identityState);
                handler.postDelayed(() -> {
                    try {
                        String later = adapter.getName();
                        adapterNameReal = later == null ? "?" : later;
                        adapterScanMode = adapter.getScanMode();
                        identityState = HidIdentity.renameVerdict(ok, later);
                        log("Identidad verificada (2 s): nombre real «"
                                + adapterNameReal + "» · "
                                + HidIdentity.scanModeLabel(adapterScanMode));
                    } catch (SecurityException ignored) {}
                    stateChanged();
                }, 2000);
            } else {
                identityState = "nombre Bluetooth «Mauselin» + SDP HID combo";
                log("Identidad Bluetooth: «Mauselin» (receptor teclado+mouse)");
            }
        } catch (SecurityException e) {
            identityState = "SDP «Mauselin» combo; sin permiso para renombrar";
            log("Identidad Bluetooth: SDP «Mauselin»; falta permiso para renombrar");
        }
    }

    private void restoreBluetoothIdentity() {
        try {
            BluetoothManager bm = getSystemService(BluetoothManager.class);
            BluetoothAdapter adapter = bm != null ? bm.getAdapter() : null;
            if (adapter == null) return;
            android.content.SharedPreferences prefs =
                    getSharedPreferences("mauselin", MODE_PRIVATE);
            String saved = prefs.getString("bt_original_name", null);
            if (HidIdentity.shouldRestore(saved, adapter.getName())) {
                if (adapter.setName(saved)) {
                    log("Nombre Bluetooth restaurado: " + saved);
                    prefs.edit().remove("bt_original_name").apply();
                }
            }
            identityState = "sin aplicar";
        } catch (SecurityException ignored) {}
    }

    private String safeName(BluetoothDevice d) {
        try {
            String n = d.getName();
            return n != null ? n : d.getAddress();
        } catch (SecurityException e) {
            return d.getAddress();
        }
    }

    /** Comprueba la conexión real según el perfil, no según suposiciones. */
    private void refreshBtConnection() {
        if (hidDevice == null) {
            btConnected = false;
            btConnectionDetail = "sin perfil HID (hidDevice null)";
            return;
        }
        try {
            List<BluetoothDevice> connected = hidDevice.getConnectedDevices();
            int state = btTarget != null
                    ? hidDevice.getConnectionState(btTarget) : -1;
            StringBuilder names = new StringBuilder();
            if (connected != null) {
                for (BluetoothDevice d : connected) {
                    if (names.length() > 0) names.append(", ");
                    names.append(safeName(d));
                }
            }
            btConnectionDetail = "getConnectedDevices=[" + names
                    + "] · getConnectionState(destino)=" + state
                    + (state == BluetoothProfile.STATE_CONNECTED
                       ? " (CONNECTED)" : " (NO conectado)");
            if (connected != null && !connected.isEmpty()) {
                // El destino real es el que el perfil dice conectado,
                // no el elegido en la lista si difieren.
                btTarget = connected.get(0);
                btTargetName = safeName(btTarget);
                btConnected = true;
                btState = "Conectado a " + btTargetName;
                return;
            }
            if (state == BluetoothProfile.STATE_CONNECTED) {
                btConnected = true;
                btState = "Conectado a " + btTargetName;
                return;
            }
        } catch (SecurityException e) {
            btConnectionDetail = "sin permiso para comprobar conexión HID";
        }
        // Conectado como Bluetooth genérico no basta: si el perfil HID
        // no dice CONNECTED, la Tab no aceptó el HID y los reportes
        // no llegarían. Se dice, no se finge.
        btConnected = false;
    }

    private void connectBt() {
        if (hidDevice == null || btTarget == null) {
            log("🔴 Sin destino Bluetooth elegido: nada se enviará a la tableta");
            return;
        }
        refreshBtConnection();
        if (btConnected) { stateChanged(); return; }
        if (!btRegistered) {
            log("Esperando registro HID antes de conectar a " + btTargetName);
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastConnectAttemptMs < 1500) return; // sin duplicados
        lastConnectAttemptMs = now;
        btState = "Conectando a " + btTargetName + "…";
        stateChanged();
        boolean ok = false;
        try {
            ok = hidDevice.connect(btTarget);
        } catch (SecurityException e) {
            log("Sin permiso Bluetooth para conectar");
        }
        if (reconnectAttempt <= 1 || BtDiag.shouldLogReconnect(reconnectAttempt)) {
            log(ok ? "Pidiendo conexión HID a " + btTargetName
                    + " (acepta en la tableta si lo pide)"
                    : "🔴 La conexión HID no arrancó; en la tableta, Bluetooth → "
                    + "busca «Mauselin» y conéctalo como teclado");
        }
    }

    private boolean sendReportChecked(int reportId, byte[] report) {
        if (!HidReports.isValidReport(reportId, report)) {
            sendFail++;
            lastSendResult = "reporte inválido para ID " + reportId;
            return false;
        }
        if (hidDevice == null || btTarget == null || !btConnected) {
            // Solo aquí se revalida el perfil: si consta conectado,
            // el callback de desconexión es la fuente de verdad.
            long nowMs = System.currentTimeMillis();
            if (nowMs - lastRefreshMs > 1000) {
                lastRefreshMs = nowMs;
                refreshBtConnection();
            }
            if (hidDevice == null || btTarget == null || !btConnected) {
                droppedNoDestination++;
                lastSendResult = "sin destino HID conectado (no enviado)";
                if (LinkState.shouldWarnDropped(droppedNoDestination)) {
                    log("🔴 Reporte NO enviado: destino sin conectar ("
                            + droppedNoDestination + " perdidos).");
                    stateChanged();
                }
                return false;
            }
        }
        boolean ok = false;
        try {
            ok = hidDevice.sendReport(btTarget, reportId, report);
        } catch (SecurityException e) {
            log("Sin permiso Bluetooth al enviar reporte");
        }
        if (ok) {
            sendOk++;
        } else {
            sendFail++;
            lastSendResult = "sendReport=false → " + btTargetName;
            if (sendFail == 1 || sendFail % 50 == 0) {
                log("🔴 sendReport falló (" + sendFail
                        + "): la tableta no está recibiendo; reconectando…");
                stateChanged();
            }
            refreshBtConnection();
            if (!btConnected) scheduleReconnect();
        }
        return ok;
    }

    private void sendKeyboard(HidReports.KeyboardState st) {
        sendReportChecked(HidReports.REPORT_ID_KEYBOARD, st.toReport());
    }

    private void sendMouse(HidReports.MouseState st) {
        for (byte[] r : st.toReports()) {
            sendReportChecked(HidReports.REPORT_ID_MOUSE, r);
        }
    }

    // ---------- USB ----------

    private void registerUsbReceiver() {
        usbReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String action = intent.getAction();
                if (ACTION_USB_PERMISSION.equals(action)) {
                    UsbDevice device = intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
                    boolean granted = intent.getBooleanExtra(
                            UsbManager.EXTRA_PERMISSION_GRANTED, false);
                    if (device != null && granted) {
                        openDevice(device);
                    } else if (device != null) {
                        log("Permiso USB denegado para " + device.getDeviceName());
                    }
                } else if (UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(action)) {
                    UsbDevice device = intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
                    log("USB conectado: " + describe(device));
                    scanUsb();
                } else if (UsbManager.ACTION_USB_DEVICE_DETACHED.equals(action)) {
                    UsbDevice device = intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
                    log("USB desconectado: " + describe(device));
                    stopReadersFor(device);
                    scanUsb();
                }
            }
        };
        IntentFilter filter = new IntentFilter();
        filter.addAction(ACTION_USB_PERMISSION);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        // EXPORTED a propósito: ACTION_USB_DEVICE_ATTACHED/DETACHED son
        // avisos del sistema; con NOT_EXPORTED (API 33+) Android puede
        // no entregarlos y el hot-plug OTG quedaba mudo. El permiso USB
        // llega por PendingIntent propio y se valida por acción.
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(usbReceiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(usbReceiver, filter);
        }
    }

    private String describe(UsbDevice d) {
        if (d == null) return "?";
        String name = d.getProductName();
        return (name != null ? name : d.getDeviceName())
                + " (VID " + String.format("%04X", d.getVendorId())
                + " PID " + String.format("%04X", d.getProductId()) + ")";
    }

    static String describeFull(UsbManager um, UsbDevice d) {
        int n = d.getInterfaceCount();
        int[] classes = new int[n];
        int[] protocols = new int[n];
        for (int i = 0; i < n; i++) {
            classes[i] = d.getInterface(i).getInterfaceClass();
            protocols[i] = d.getInterface(i).getInterfaceProtocol();
        }
        boolean perm = false;
        try { perm = um != null && um.hasPermission(d); } catch (Exception ignored) {}
        return UsbDiag.describe(d.getProductName(), d.getDeviceName(),
                d.getVendorId(), d.getProductId(), d.getDeviceClass(),
                classes, protocols, perm);
    }

    /** Pide permiso USB con PendingIntent único por dispositivo.
     *  FLAG_MUTABLE es obligatorio desde API 31 para que el sistema
     *  rellene EXTRA_DEVICE/EXTRA_PERMISSION_GRANTED en el resultado. */
    static void requestUsbPermission(Context ctx, UsbManager um, UsbDevice device,
                                     String action) {
        int requestCode = device.getDeviceName().hashCode() & 0x3FFFFFFF;
        Intent intent = new Intent(action).setPackage(ctx.getPackageName());
        PendingIntent pi = PendingIntent.getBroadcast(ctx, requestCode, intent,
                PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        um.requestPermission(device, pi);
    }

    private final java.util.Set<String> lastUsbNames = new java.util.HashSet<>();

    private void scanUsb() {
        if (usbManager == null) usbManager = getSystemService(UsbManager.class);
        java.util.Collection<UsbDevice> all = usbManager.getDeviceList().values();
        // Transiciones enumerado→desaparecido: en un Galaxy S22 el
        // receptor se vio al principio y desapareció al iniciar el
        // puente. Si desaparece pero tenemos sesión abierta, NO se
        // cierra: la sesión reclamada puede seguir leyendo.
        java.util.Set<String> now = new java.util.HashSet<>();
        for (UsbDevice d : all) now.add(d.getDeviceName());
        for (String gone : lastUsbNames) {
            if (!now.contains(gone)) {
                log("🟠 USB desapareció de la enumeración: " + gone
                        + (sessions.containsKey(gone)
                           ? " (sesión abierta: se mantiene, puede seguir leyendo)"
                           : " (sin sesión; puede que el reclamo haya desconectado"
                             + " el driver y no reenumere hasta reconectar el OTG)"));
            }
        }
        for (String appeared : now) {
            if (!lastUsbNames.contains(appeared)) {
                log("USB enumerado: " + appeared);
            }
        }
        lastUsbNames.clear();
        lastUsbNames.addAll(now);
        usbCount = all.size();
        synchronized (usbDevices) {
            usbDevices.clear();
            if (all.isEmpty()) {
                usbDevices.add(UsbDiag.emptyHint());
            } else {
                for (UsbDevice device : all) usbDevices.add(describeFull(usbManager, device));
            }
        }
        log("Escaneo OTG: " + all.size() + " dispositivo(s) USB");
        if (all.isEmpty()) log(BtDiag.noOtgMessage());
        updateClaimLines();
        if (RawCaptureServer.readerConnected) {
            // Lector Shizuku activo: es la única fuente. Reclamar por
            // USB además duplicaría reportes e interferiría.
            if (!sessions.isEmpty()) {
                for (String name : new ArrayList<>(sessions.keySet())) {
                    closeSession(name);
                }
                log("Camino USB cerrado: manda solo el lector Shizuku");
            }
            updateClaimLines();
            stateChanged();
            return;
        }
        for (UsbDevice device : all) {
            if (!hasHidInterface(device)) {
                log("USB no HID (solo diagnóstico): " + describe(device));
                continue;
            }
            if (usbManager.hasPermission(device)) {
                openDevice(device);
            } else {
                requestUsbPermission(this, usbManager, device, ACTION_USB_PERMISSION);
                log("Pidiendo permiso USB para " + describe(device));
            }
        }
        stateChanged();
    }

    private boolean hasHidInterface(UsbDevice device) {
        for (int i = 0; i < device.getInterfaceCount(); i++) {
            if (device.getInterface(i).getInterfaceClass() == UsbConstants.USB_CLASS_HID) {
                return true;
            }
        }
        return false;
    }

    /** Una sesión por dispositivo: conexión + interfaces reclamadas +
     *  lectores. El claim se mantiene mientras el puente está activo;
     *  al detener se libera y Android vuelve a usar el HID aquí. */
    private static class Session {
        final UsbDevice device;
        final UsbDeviceConnection conn;
        final List<UsbInterface> claimed = new ArrayList<>();
        final List<UsbReader> readers = new ArrayList<>();
        int totalHid = 0;
        Session(UsbDevice d, UsbDeviceConnection c) { device = d; conn = c; }
        boolean hasClaimed(int ifaceId) {
            for (UsbInterface i : claimed) if (i.getId() == ifaceId) return true;
            return false;
        }
        boolean hasReader(int ifaceId) {
            for (UsbReader r : readers) if (r.ifaceId == ifaceId) return true;
            return false;
        }
    }

    private void updateClaimLines() {
        int n = 0;
        for (Session ses : sessions.values()) n += ses.claimed.size();
        claimedInterfaceCount = n;
        synchronized (usbClaimLines) {
            usbClaimLines.clear();
            if (sessions.isEmpty()) {
                usbClaimLines.add(running
                        ? "🔴 USB reclamado en exclusiva: no (ningún HID abierto todavía;"
                          + " Android lo sigue usando en este teléfono)"
                        : LinkState.claimLine("OTG", 0, 1, false));
            } else {
                for (Session ses : sessions.values()) {
                    usbClaimLines.add(LinkState.claimLine(
                            describe(ses.device), ses.claimed.size(), ses.totalHid, running));
                }
            }
        }
    }

    /**
     * Abre (o completa) el dispositivo reclamando SIN forzar las
     * sus interfaces HID SIN forzar el reclamo, también las
     * que no tienen endpoint de lectura: si una interfaz HID queda sin
     * reclamar, el driver del sistema la sigue consumiendo y el
     * teclado/mouse actúa en el Samsung en vez de ir a la tableta.
     * Orden: openDevice → claim de cada interfaz → SET_PROTOCOL/IDLE
     * → lectura. Si un claim falla se dice en el registro y en el
     * semáforo, y el siguiente escaneo lo reintenta.
     */
    private synchronized void openDevice(UsbDevice device) {
        Session ses = sessions.get(device.getDeviceName());
        if (ses == null) {
            UsbDeviceConnection conn = usbManager.openDevice(device);
            if (conn == null) {
                log("🔴 No se pudo abrir " + describe(device)
                        + " (¿permiso USB concedido?)");
                updateClaimLines();
                stateChanged();
                return;
            }
            ses = new Session(device, conn);
            sessions.put(device.getDeviceName(), ses);
        }
        ses.totalHid = 0;
        for (int i = 0; i < device.getInterfaceCount(); i++) {
            UsbInterface iface = device.getInterface(i);
            if (iface.getInterfaceClass() != UsbConstants.USB_CLASS_HID) continue;
            ses.totalHid++;
            if (!ses.hasClaimed(iface.getId())) {
                // NUNCA claimInterface(force=true): forzar desconecta
                // el driver y el receptor desaparece/se apaga en One UI.
                // Sin forzar: si el driver lo tiene, no se toca y la
                // captura va por el lector shell (/dev/input).
                boolean claimed = ses.conn.claimInterface(iface, false);
                if (!claimed) {
                    log("🟡 Interfaz HID " + i + " de " + describe(device)
                            + " en manos del driver de Android: no se fuerza"
                            + " el reclamo (mataría el receptor); captura por"
                            + " el lector shell");
                    continue;
                }
                ses.claimed.add(iface);
                log("🟢 Interfaz HID " + i + " de " + describe(device)
                        + " reclamada en exclusiva");
                if (iface.getInterfaceSubclass() == 1) {
                    ses.conn.controlTransfer(0x21, 0x0B, 0, iface.getId(), null, 0, 1000);
                }
                ses.conn.controlTransfer(0x21, 0x0A, 0, iface.getId(), null, 0, 1000);
            }
            if (ses.hasReader(iface.getId())) continue;
            UsbEndpoint epIn = null;
            for (int e = 0; e < iface.getEndpointCount(); e++) {
                UsbEndpoint ep = iface.getEndpoint(e);
                if (ep.getDirection() == UsbConstants.USB_DIR_IN
                        && ep.getType() == UsbConstants.USB_ENDPOINT_XFER_INT) {
                    epIn = ep;
                    break;
                }
            }
            if (epIn == null) {
                log("Interfaz HID " + i + " de " + describe(device)
                        + " reclamada sin endpoint de lectura (solo bloqueo)");
                continue;
            }
            int protocol = iface.getInterfaceProtocol();
            UsbReader reader = new UsbReader(device.getDeviceName(), ses.conn,
                    iface, epIn, protocol);
            ses.readers.add(reader);
            reader.start();
            log("Leyendo " + describe(device) + " interfaz " + i
                    + (protocol == 1 ? " (teclado)" : protocol == 2 ? " (mouse)" : " (HID)"));
        }
        if (ses.totalHid == 0) {
            closeSession(device.getDeviceName());
            log("Sin interfaz HID útil en " + describe(device));
        }
        updateClaimLines();
        stateChanged();
    }

    private synchronized void closeSession(String deviceName) {
        Session ses = sessions.remove(deviceName);
        if (ses == null) return;
        for (UsbReader r : ses.readers) r.stopReader();
        for (UsbInterface iface : ses.claimed) {
            try { ses.conn.releaseInterface(iface); } catch (Exception ignored) {}
        }
        try { ses.conn.close(); } catch (Exception ignored) {}
        updateClaimLines();
    }

    private synchronized void stopReadersFor(UsbDevice device) {
        if (device == null) return;
        closeSession(device.getDeviceName());
    }

    private class UsbReader extends Thread {
        final String deviceName;
        final int ifaceId;
        private final UsbDeviceConnection conn;
        private final UsbInterface iface;
        private final UsbEndpoint ep;
        private final int protocol;
        private volatile boolean alive = true;
        private boolean mouseReportId; // detectado si el primer byte es Report ID

        UsbReader(String deviceName, UsbDeviceConnection conn, UsbInterface iface,
                  UsbEndpoint ep, int protocol) {
            super("usb-hid-" + deviceName);
            this.deviceName = deviceName;
            this.ifaceId = iface.getId();
            this.conn = conn;
            this.iface = iface;
            this.ep = ep;
            this.protocol = protocol;
        }

        void stopReader() {
            // Solo para el hilo: la conexión y el claim los libera la
            // sesión al cerrarse, una sola vez y en orden.
            alive = false;
            interrupt();
        }

        @Override
        public void run() {
            byte[] buffer = new byte[Math.max(64, ep.getMaxPacketSize())];
            while (alive && active) {
                int len = conn.bulkTransfer(ep, buffer, buffer.length, 1000);
                if (len <= 0) continue;
                byte[] data = new byte[len];
                System.arraycopy(buffer, 0, data, 0, len);
                handle(data, len);
            }
        }

        private void handle(byte[] data, int len) {
            if (protocol == 1) {
                HidReports.KeyboardState st = HidReports.parseKeyboard(data, len);
                if (st != null) sendKeyboard(st);
            } else if (protocol == 2) {
                // Mouse con Report ID: largos 5-7 y primer byte 1..4 constante
                if (!mouseReportId && len >= 5 && len <= 7
                        && data[0] >= 1 && data[0] <= 4 && (data[1] & 0xF8) == 0) {
                    mouseReportId = true;
                    log("Mouse con Report ID detectado; ajustando parseo");
                }
                HidReports.MouseState st = HidReports.parseMouse(data, len, mouseReportId);
                if (st != null) sendMouse(st);
            } else {
                // Interfaz HID genérica: heurística por largo.
                if (len >= 8) {
                    HidReports.KeyboardState st = HidReports.parseKeyboard(data, len);
                    if (st != null) sendKeyboard(st);
                } else {
                    HidReports.MouseState st = HidReports.parseMouse(data, len);
                    if (st != null) sendMouse(st);
                }
            }
        }
    }

    private void shutdown() {
        active = false;
        running = false;
        RawCaptureServer.stop();
        if (instance == this) instance = null;
        handler.removeCallbacks(reconnectRunnable);
        synchronized (this) {
            for (String name : new ArrayList<>(sessions.keySet())) closeSession(name);
        }
        btConnected = false;
        btRegistered = false;
        unregisterInputListener();
        if (usbReceiver != null) {
            try { unregisterReceiver(usbReceiver); } catch (Exception ignored) {}
            usbReceiver = null;
        }
        if (hidDevice != null) {
            try {
                if (btTarget != null) hidDevice.disconnect(btTarget);
                hidDevice.unregisterApp();
            } catch (SecurityException ignored) {}
            hidDevice = null;
        }
        restoreBluetoothIdentity();
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        wakeLockHeld = false;
        btState = "Sin conectar";
        log("Puente detenido");
        stateChanged();
    }

    @Override
    public void onDestroy() {
        if (active) shutdown();
        super.onDestroy();
    }
}
