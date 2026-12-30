package io.github.wxxsfxyzm.codecinjector.core;

import android.app.Application;
import android.bluetooth.BluetoothCodecConfig;
import android.bluetooth.BluetoothCodecType;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import io.github.wxxsfxyzm.codecinjector.l2hc.L2hcFeature;
import io.github.wxxsfxyzm.codecinjector.l2hc.SpatialControl;
import java.util.List;
import moe.chenxy.huaweipods.config.ConfigManager;
import moe.chenxy.huaweipods.hook.Api102HookEntry;
import moe.chenxy.huaweipods.pods.PhoneSpatial;

// Based on CodecInjectorL2HC 557078f (GPLv3).
public final class PortRuntime extends Api102HookEntry {
    public static final String SETTINGS = "com.android.settings";
    private static final String BLUETOOTH = "com.android.bluetooth";
    private static final String TAG = "HuaweiPods-L2HC";
    private String host;
    private volatile L2hcFeature feature;
    private List<CodecInfo> codecs;
    private static native boolean nativeOptIn();

    @Override public void onModuleLoaded(ModuleLoadedParam param) {
        super.onModuleLoaded(param);
        String process = param.getProcessName();
        if (!BLUETOOTH.equals(process) && !SETTINGS.equals(process)) return;
        try {
            if (!PhoneSpatial.supportsL2hcPlatform()) return;
            // Check before registering codec types or loading the native Bluetooth hooks.
            if (!getRemotePreferences(ConfigManager.PREFS_NAME)
                    .getBoolean(PhoneSpatial.PREF_L2HC_ENABLED, false)) {
                log(Log.INFO, TAG, "L2HC disabled; using system codecs in " + process);
                return;
            }
            BluetoothCodecConfig.class.getDeclaredField("mEncoderFormat");
            String os = (String) Class.forName("android.os.SystemProperties")
                    .getMethod("get", String.class).invoke(null, "ro.mi.os.version.name");
            if (os == null || !os.startsWith("OS4")) {
                Log.i(TAG, "Skipping unsupported HyperOS version " + os);
                return;
            }
            L2hcFeature candidate = new L2hcFeature();
            Object existing = BluetoothCodecType.class.getDeclaredMethod("createFromType", int.class)
                    .invoke(null, candidate.codec().index);
            if (existing != null) {
                if (BLUETOOTH.equals(process)) PhoneSpatial.codecSlotOccupied = true;
                Log.w(TAG, "Codec slot already in use. Skipping L2HC.");
                return;
            }
            feature = candidate;
            codecs = List.of(feature.codec());
            CodecTypes.installCreateFromType(this, codecs);
            if (BLUETOOTH.equals(process)) CodecTypes.installStatusEncoderFormat(this, codecs);
            host = process;
        } catch (Throwable error) {
            log(Log.WARN, TAG, "L2HC unavailable", error);
        }
    }

    @Override public boolean onHotReloading(HotReloadingParam param) {
        // Native callbacks and codec hooks outlive the Java hook generation.
        if (feature == null) return super.onHotReloading(param);
        Log.i(TAG, "Restart required to replace L2HC hooks");
        return false;
    }

    @Override public void onPackageReady(PackageReadyParam param) {
        if (host == null || !param.isFirstPackage() || !host.equals(param.getPackageName())) return;
        host = null;
        ClassLoader loader = param.getClassLoader();
        try {
            if (SETTINGS.equals(param.getPackageName())) {
                SettingsCodecBridge.install(this, loader, codecs);
                feature.onSettings(this, loader);
            } else {
                System.loadLibrary("hp_l2hc");
                if (!nativeOptIn()) {
                    log(Log.WARN, TAG, "Native Bluetooth API unavailable; leaving system stack alone");
                    return;
                }
                Handler handler = new Handler(Looper.getMainLooper());
                handler.post(() -> startBluetooth(loader, handler, 0));
            }
        } catch (Throwable error) {
            log(Log.ERROR, TAG, "L2HC load failed", error);
        }
    }

    private void startBluetooth(ClassLoader loader, Handler handler, int attempt) {
        try {
            Application app = (Application) Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
            if (app == null) {
                if (attempt < 20) handler.postDelayed(() -> startBluetooth(loader, handler, attempt + 1), 250);
                return;
            }
            BluetoothHost bluetooth = new BluetoothHost(this, app, handler, loader, codecs);
            feature.onBluetooth(bluetooth);
            SpatialControl.install(bluetooth);
            log(Log.INFO, TAG, "L2HC controls ready");
        } catch (Throwable error) {
            log(Log.ERROR, TAG, "L2HC controls unavailable", error);
        }
    }
}
