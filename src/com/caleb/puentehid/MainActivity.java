package com.caleb.puentehid;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.usb.UsbManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.RemoteException;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import rikka.shizuku.Shizuku;

/**
 * Mauselin 2.2 limpia y rápida: conectar el OTG, iniciar la conexión y ya.
 * Captura por lector Shizuku/shell (/dev/input, pantalla apagada
 * y teléfono bloqueado) y puente HID Bluetooth a la tableta.
 */
public class MainActivity extends Activity {

    private static final String SHIZUKU_PACKAGE = "moe.shizuku.privileged.api";

    private TextView shizukuView;
    private Button shizukuButton;
    private IReaderService readerService;
    private boolean readerBinding = false;
    private String readerStatus = "";
    private final Shizuku.OnBinderReceivedListener binderReceived =
            () -> runOnUiThread(() -> { ensureReader(false); refresh(); });
    private final Shizuku.OnBinderDeadListener binderDead =
            () -> runOnUiThread(() -> {
                readerService = null;
                readerBinding = false;
                refresh();
            });
    private final Shizuku.OnRequestPermissionResultListener permResult =
            (requestCode, grantResult) -> runOnUiThread(() -> {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    ensureReader(false);
                }
                refresh();
            });
    private final ServiceConnection readerConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            readerBinding = false;
            readerService = IReaderService.Stub.asInterface(service);
            try {
                if (readerService != null) readerService.startReader();
            } catch (RemoteException ignored) {}
            runOnUiThread(MainActivity.this::refresh);
        }
        @Override
        public void onServiceDisconnected(ComponentName name) {
            readerBinding = false;
            readerService = null;
            runOnUiThread(MainActivity.this::refresh);
        }
    };
    private TextView otgView;
    private TextView destinoView;
    private TextView contadorView;
    private Button toggleButton;
    private Spinner deviceSpinner;
    private final List<BluetoothDevice> bonded = new ArrayList<>();
    private SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean refreshQueued = false;

    /** Refresco agrupado (2.2): máximo uno cada 250 ms, nunca uno
     *  por reporte del mouse compitiendo con el puente. */
    private void refreshSoon() {
        runOnUiThread(() -> {
            if (refreshQueued) return;
            refreshQueued = true;
            handler.postDelayed(() -> {
                refreshQueued = false;
                refresh();
            }, 250);
        });
    }
    private final Runnable refresco = new Runnable() {
        @Override public void run() {
            refresh();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("puentehid", MODE_PRIVATE);
        requestNeededPermissions();
        setContentView(buildUi());
        BridgeService.setListener(new BridgeService.Listener() {
            @Override public void onStateChanged() { refreshSoon(); }
            @Override public void onLog(String line) { refreshSoon(); }
        });
        Shizuku.addBinderReceivedListenerSticky(binderReceived);
        Shizuku.addBinderDeadListener(binderDead);
        Shizuku.addRequestPermissionResultListener(permResult);
        refresh();
    }

    @Override
    protected void onDestroy() {
        Shizuku.removeBinderReceivedListener(binderReceived);
        Shizuku.removeBinderDeadListener(binderDead);
        Shizuku.removeRequestPermissionResultListener(permResult);
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadBondedDevices();
        ensureReader(false);
        handler.removeCallbacks(refresco);
        handler.post(refresco);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(refresco);
        super.onPause();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView texto(String t, float sp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private LinearLayout tarjeta(String titulo, TextView cuerpo) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(14), dp(18), dp(14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(20));
        card.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        card.setLayoutParams(lp);
        card.addView(texto(titulo, 13, Color.rgb(0x6B, 0x72, 0x80), true));
        cuerpo.setPadding(0, dp(4), 0, 0);
        card.addView(cuerpo);
        return card;
    }

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.rgb(0xF2, 0xF2, 0xF7));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(28), dp(20), dp(28));
        scroll.addView(root);

        root.addView(texto("Mauselin", 36, Color.BLACK, true));
        TextView sub = texto("Teclado y mouse a tu tableta", 16,
                Color.rgb(0x6B, 0x72, 0x80), false);
        sub.setPadding(0, dp(2), 0, dp(20));
        root.addView(sub);

        shizukuView = texto("", 16, Color.BLACK, false);
        LinearLayout shizukuCard = tarjeta("SHIZUKU / LECTOR", shizukuView);
        shizukuButton = new Button(this);
        shizukuButton.setTextSize(17);
        shizukuButton.setAllCaps(false);
        shizukuButton.setTextColor(Color.WHITE);
        GradientDrawable sbBg = new GradientDrawable();
        sbBg.setColor(Color.rgb(0x0B, 0x5F, 0xFF));
        sbBg.setCornerRadius(dp(14));
        shizukuButton.setBackground(sbBg);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52));
        slp.topMargin = dp(12);
        shizukuButton.setLayoutParams(slp);
        shizukuButton.setOnClickListener(v -> ensureReader(true));
        shizukuCard.addView(shizukuButton);
        root.addView(shizukuCard);

        otgView = texto("", 17, Color.BLACK, false);
        root.addView(tarjeta("OTG", otgView));

        destinoView = texto("", 17, Color.BLACK, false);
        LinearLayout destinoCard = tarjeta("DESTINO · TABLETA", destinoView);
        deviceSpinner = new Spinner(this);
        destinoCard.addView(deviceSpinner);
        root.addView(destinoCard);

        toggleButton = new Button(this);
        toggleButton.setTextSize(19);
        toggleButton.setAllCaps(false);
        toggleButton.setTextColor(Color.WHITE);
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(Color.rgb(0x0B, 0x5F, 0xFF));
        btnBg.setCornerRadius(dp(16));
        toggleButton.setBackground(btnBg);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(60));
        blp.topMargin = dp(4);
        blp.bottomMargin = dp(16);
        toggleButton.setLayoutParams(blp);
        toggleButton.setOnClickListener(v -> toggleConexion());
        root.addView(toggleButton);

        contadorView = texto("", 15, Color.rgb(0x6B, 0x72, 0x80), false);
        contadorView.setGravity(Gravity.CENTER);
        root.addView(contadorView);

        TextView nota = texto(
                "Conecta el receptor por OTG, elige tu tableta e inicia "
                + "la conexión. Con Shizuku corriendo y Mauselin "
                + "autorizado, el lector arranca solo y agarra el "
                + "receptor en exclusiva: puedes apagar y bloquear "
                + "el teléfono.",
                13, Color.rgb(0x6B, 0x72, 0x80), false);
        nota.setPadding(dp(4), dp(16), dp(4), 0);
        root.addView(nota);
        return scroll;
    }

    private boolean shizukuInstalado() {
        try {
            getPackageManager().getPackageInfo(SHIZUKU_PACKAGE, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean shizukuCorriendo() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable e) {
            return false;
        }
    }

    private boolean shizukuAutorizado() {
        try {
            return shizukuCorriendo()
                    && Shizuku.checkSelfPermission()
                            == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable e) {
            return false;
        }
    }

    private ShizukuState.Snapshot snapshot() {
        ShizukuState.Snapshot snap = new ShizukuState.Snapshot();
        snap.instalado = shizukuInstalado();
        snap.corriendo = snap.instalado && shizukuCorriendo();
        snap.autorizado = snap.corriendo && shizukuAutorizado();
        snap.lectorAtado = readerService != null;
        snap.lectorConectado = RawCaptureServer.readerConnected;
        snap.agarrados = RawCaptureServer.grabbedCount;
        if (readerService != null) {
            try { readerStatus = readerService.status(); }
            catch (Throwable ignored) {}
        }
        snap.detalleLector = readerStatus == null ? "" : readerStatus;
        return snap;
    }

    /**
     * La cadena completa, de verdad: si falta autorización la pide
     * (diálogo de Shizuku) y si ya está, arranca el lector
     * UserService. pedirPermiso=false en automático para no
     * lanzar diálogos sin que el usuario toque nada.
     */
    private void ensureReader(boolean pedirPermiso) {
        if (!shizukuInstalado() || !shizukuCorriendo()) {
            refresh();
            return;
        }
        if (!shizukuAutorizado()) {
            if (pedirPermiso) {
                try { Shizuku.requestPermission(1001); }
                catch (Throwable ignored) {}
            }
            refresh();
            return;
        }
        if (readerService != null) {
            try { readerService.startReader(); }
            catch (Throwable ignored) {}
            refresh();
            return;
        }
        if (readerBinding) return;
        readerBinding = true;
        try {
            Shizuku.UserServiceArgs args = new Shizuku.UserServiceArgs(
                    new ComponentName(getPackageName(),
                            ReaderService.class.getName()))
                    .daemon(false)
                    .processNameSuffix("lector")
                    .debuggable(false)
                    .version(21);
            Shizuku.bindUserService(args, readerConnection);
        } catch (Throwable e) {
            readerBinding = false;
        }
        refresh();
    }

    private String estadoOtg() {
        BridgeService.refreshReceiverPresence(this);
        UsbManager um = getSystemService(UsbManager.class);
        int usb = 0;
        if (um != null) {
            try { usb = um.getDeviceList().size(); } catch (Exception ignored) {}
        }
        if (BridgeService.receiverPresent > 0) {
            return "🟢 Receptor conectado"
                    + (BridgeService.receiverNames.isEmpty() ? ""
                            : ": " + BridgeService.receiverNames);
        }
        if (usb > 0) return "🟡 Algo por OTG, sin receptor reconocido todavía";
        return "🔴 Conecta el receptor por OTG";
    }

    private void refresh() {
        if (shizukuView == null) return;
        ShizukuState.Snapshot snap = snapshot();
        StringBuilder sb = new StringBuilder();
        for (String linea : ShizukuState.lineas(snap)) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(linea);
        }
        if (snap.agarrados > 0 && !RawCaptureServer.grabbedNames.isEmpty()) {
            sb.append("\n   ").append(RawCaptureServer.grabbedNames);
        }
        shizukuView.setText(sb.toString());
        boolean accion = ShizukuState.necesitaAccion(snap);
        shizukuButton.setVisibility(accion ? View.VISIBLE : View.GONE);
        if (accion) shizukuButton.setText(ShizukuState.textoBoton(snap));
        otgView.setText(estadoOtg());
        if (BridgeService.running && BridgeService.btConnected) {
            destinoView.setText("🟢 Conectado a "
                    + (BridgeService.btTargetName.isEmpty()
                            ? "la tableta" : BridgeService.btTargetName));
        } else if (BridgeService.running) {
            destinoView.setText("🟡 " + BridgeService.btState);
        } else {
            destinoView.setText("Elige tu tableta:");
        }
        toggleButton.setText(BridgeService.running
                ? "Detener" : "Iniciar conexión");
        contadorView.setText("Reportes enviados: " + BridgeService.sendOk
                + "  ·  del lector: " + RawCaptureServer.rawReports);
    }

    private String nameOf(BluetoothDevice d) {
        try {
            String n = d.getName();
            return n == null ? "" : n;
        } catch (SecurityException e) { return ""; }
    }

    private int majorOf(BluetoothDevice d) {
        try {
            BluetoothClass c = d.getBluetoothClass();
            return c == null ? 0 : c.getMajorDeviceClass();
        } catch (SecurityException e) { return 0; }
    }

    private int classOf(BluetoothDevice d) {
        try {
            BluetoothClass c = d.getBluetoothClass();
            return c == null ? 0 : c.getDeviceClass();
        } catch (SecurityException e) { return 0; }
    }

    private void loadBondedDevices() {
        bonded.clear();
        BluetoothManager bm = getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = bm != null ? bm.getAdapter() : null;
        if (adapter != null && adapter.isEnabled()) {
            try {
                Set<BluetoothDevice> set = adapter.getBondedDevices();
                if (set != null) bonded.addAll(set);
            } catch (SecurityException ignored) {}
        }
        bonded.sort((a, b) -> Integer.compare(
                BtDiag.sortRank(nameOf(a), majorOf(a), classOf(a)),
                BtDiag.sortRank(nameOf(b), majorOf(b), classOf(b))));
        List<String> names = new ArrayList<>();
        for (BluetoothDevice d : bonded) {
            names.add(BtDiag.spinnerLabel(nameOf(d), majorOf(d), classOf(d)));
        }
        if (names.isEmpty()) names.add("Sin dispositivos emparejados");
        deviceSpinner.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, names));
        int select = -1;
        String saved = prefs.getString("bt_address", null);
        for (int i = 0; i < bonded.size(); i++) {
            BluetoothDevice d = bonded.get(i);
            if (saved != null && saved.equals(d.getAddress())
                    && BtDiag.kind(nameOf(d), majorOf(d), classOf(d))
                            == BtDiag.KIND_DESTINO) {
                select = i;
                break;
            }
        }
        if (select < 0) {
            for (int i = 0; i < bonded.size(); i++) {
                BluetoothDevice d = bonded.get(i);
                if (BtDiag.kind(nameOf(d), majorOf(d), classOf(d))
                        == BtDiag.KIND_DESTINO) { select = i; break; }
            }
        }
        if (select >= 0) deviceSpinner.setSelection(select);
        deviceSpinner.setOnItemSelectedListener(
                new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view,
                                       int pos, long id) {
                if (pos < bonded.size()) {
                    prefs.edit().putString("bt_address",
                            bonded.get(pos).getAddress()).apply();
                }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        refresh();
    }

    private void toggleConexion() {
        if (BridgeService.running) {
            startService(new Intent(this, BridgeService.class)
                    .setAction(BridgeService.ACTION_STOP));
        } else {
            requestNeededPermissions();
            pedirBateriaSinRestricciones();
            ensureReader(true);
            Intent start = new Intent(this, BridgeService.class)
                    .setAction(BridgeService.ACTION_START);
            int pos = deviceSpinner.getSelectedItemPosition();
            if (pos >= 0 && pos < bonded.size()) {
                BluetoothDevice target = bonded.get(pos);
                start.putExtra(BridgeService.EXTRA_BT_ADDRESS,
                                target.getAddress())
                        .putExtra(BridgeService.EXTRA_BT_PERIPHERAL,
                                BtDiag.isPeripheral(nameOf(target),
                                        majorOf(target), classOf(target)));
            }
            if (Build.VERSION.SDK_INT >= 26) {
                startForegroundService(start);
            } else {
                startService(start);
            }
        }
        handler.postDelayed(this::refresh, 400);
    }

    /** Que Android no duerma Mauselin con la pantalla apagada. */
    private void pedirBateriaSinRestricciones() {
        try {
            android.os.PowerManager pm =
                    getSystemService(android.os.PowerManager.class);
            if (pm != null && !pm.isIgnoringBatteryOptimizations(
                    getPackageName())) {
                Intent i = new Intent(
                        android.provider.Settings
                                .ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        android.net.Uri.parse("package:" + getPackageName()));
                startActivity(i);
            }
        } catch (Exception ignored) {}
    }

    private void requestNeededPermissions() {
        List<String> need = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31) {
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                    != PackageManager.PERMISSION_GRANTED) {
                need.add(Manifest.permission.BLUETOOTH_CONNECT);
            }
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE)
                    != PackageManager.PERMISSION_GRANTED) {
                need.add(Manifest.permission.BLUETOOTH_ADVERTISE);
            }
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            need.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!need.isEmpty()) {
            requestPermissions(need.toArray(new String[0]), 1);
        }
    }
}
