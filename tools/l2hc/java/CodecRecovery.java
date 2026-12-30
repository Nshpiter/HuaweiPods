package io.github.wxxsfxyzm.codecinjector.l2hc;

import android.bluetooth.BluetoothCodecConfig;
import android.bluetooth.BluetoothCodecStatus;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;
import io.github.libxposed.api.XposedInterface;
import io.github.wxxsfxyzm.codecinjector.core.BluetoothHost;
import java.util.HashSet;
import java.util.Set;

// 连接、能力和输出路由的回调顺序不固定。所有状态变更都在蓝牙主线程处理。
final class CodecRecovery {
    private static final String TAG = "HuaweiPods-L2HC";
    private final BluetoothHost host;
    private final SharedPreferences prefs;
    private final Set<BluetoothDevice> connected = new HashSet<>();
    private volatile BluetoothCodecConfig ownRequest;
    private long revision;
    private Pending pending;

    CodecRecovery(BluetoothHost host, SharedPreferences prefs) {
        this.host = host;
        this.prefs = prefs;
    }

    long revision() { return revision; }

    boolean preferred(BluetoothDevice device) {
        return prefs.getBoolean("restore_l2hc:" + device.getAddress(), false);
    }

    void remember(BluetoothDevice device, boolean enabled) {
        cancel(device);
        revision++;
        String key = "restore_l2hc:" + device.getAddress();
        if (enabled) prefs.edit().putBoolean(key, true).apply();
        else prefs.edit().remove(key).apply();
    }

    void manualChoice(BluetoothDevice device, String name) {
        if ("AAC".equals(name)) {
            remember(device, false);
        } else {
            cancel(device);
            revision++;
        }
    }

    void connectionChanged(BluetoothDevice device, int state) {
        if (state == BluetoothProfile.STATE_CONNECTED) {
            if (connected.add(device) && preferred(device)) start(device, false, false);
        } else if (state == BluetoothProfile.STATE_DISCONNECTING || state == BluetoothProfile.STATE_DISCONNECTED) {
            connected.remove(device);
            cancel(device);
        }
    }

    private void start(BluetoothDevice device, boolean settings, boolean negotiateFormat) {
        if (pending != null) cancel(pending.device);
        pending = new Pending(device, settings, negotiateFormat);
        pending.schedule();
    }

    private void cancel(BluetoothDevice device) {
        if (pending == null || !pending.device.equals(device)) return;
        host.handler.removeCallbacks(pending);
        pending = null;
    }

    void routeChanged(BluetoothDevice active, BluetoothCodecStatus status) {
        if (pending == null) return;
        if (pending.expired() || (pending.wasActive && !pending.device.equals(active))) {
            cancel(pending.device);
        } else if (pending.device.equals(active)) {
            pending.wasActive = true;
            if (status != null && L2hcFeature.CODEC.matches(status.getCodecConfig())) cancel(active);
            else pending.schedule();
        }
    }

    boolean idle(BluetoothDevice device) throws ReflectiveOperationException {
        AudioManager audio = host.context.getSystemService(AudioManager.class);
        if (audio == null || audio.getMode() != AudioManager.MODE_NORMAL || audio.isMusicActive()) return false;
        Object service = host.a2dpService();
        return Boolean.FALSE.equals(service.getClass().getMethod("isA2dpPlaying", BluetoothDevice.class)
                .invoke(service, device));
    }

    private final class Pending implements Runnable {
        final BluetoothDevice device;
        final boolean settings, negotiateFormat;
        final long deadline = SystemClock.elapsedRealtime() + 8000;
        boolean scheduled, wasActive;

        Pending(BluetoothDevice device, boolean settings, boolean negotiateFormat) {
            this.device = device;
            this.settings = settings;
            this.negotiateFormat = negotiateFormat;
            wasActive = settings;
        }

        boolean expired() { return SystemClock.elapsedRealtime() >= deadline; }

        void schedule() {
            if (!scheduled) scheduled = host.handler.postDelayed(this, settings ? 2400 : 850);
        }

        @Override public void run() {
            if (pending != this) return;
            scheduled = false;
            try {
                if (expired() || !device.equals(host.activeDevice())) {
                    if (expired() || wasActive) cancel(device);
                    return;
                }
                wasActive = true;
                BluetoothCodecStatus status = host.codecStatus(device);
                BluetoothCodecConfig current = status == null ? null : status.getCodecConfig();
                if (current == null) return;
                if (!"AAC".equals(SpatialControl.codecName(current)) ||
                        (!settings && current.getCodecPriority() >= BluetoothCodecConfig.CODEC_PRIORITY_HIGHEST)) {
                    cancel(device);
                    return;
                }
                // 能力未到齐时只等下一次事件，不轮询；发送前先消费本次机会。
                BluetoothCodecConfig target = SpatialControl.candidate(status, "L2HC");
                if (target == null || !SpatialControl.ready(status)) return;
                cancel(device);
                if (!idle(device) || !device.equals(host.activeDevice())) return;
                send(device, SpatialControl.preference(target, negotiateFormat));
                host.xposed.log(Log.INFO, TAG, settings ? "L2HC settings retry sent" : "L2HC reconnect request sent");
            } catch (Exception error) {
                cancel(device);
                Log.w(TAG, "Skipping delayed codec request", error);
            }
        }
    }

    void send(BluetoothDevice device, BluetoothCodecConfig config) throws ReflectiveOperationException {
        ownRequest = config;
        try {
            host.setCodecConfigPreference(device, config);
        } finally {
            ownRequest = null;
        }
    }

    // 开发者选项不经过模块的切换接口。只观察显式选择，不改写系统原请求。
    void observeSystemChoices() {
        try {
            Class<?> service = Class.forName("com.android.bluetooth.a2dp.A2dpService", false, host.classLoader);
            host.xposed.hook(service.getDeclaredMethod("setCodecConfigPreference",
                    BluetoothDevice.class, BluetoothCodecConfig.class))
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                        BluetoothCodecConfig config = (BluetoothCodecConfig) chain.getArg(1);
                        if (config == null || config == ownRequest ||
                                config.getCodecPriority() != BluetoothCodecConfig.CODEC_PRIORITY_HIGHEST) {
                            return chain.proceed();
                        }
                        Object result = chain.proceed();
                        BluetoothDevice active = host.activeDevice();
                        if (active != null && (chain.getArg(0) == null || active.equals(chain.getArg(0)))) {
                            host.handler.post(() -> {
                                String name = SpatialControl.codecName(config);
                                manualChoice(active, name);
                                if ("dali".equals(Build.DEVICE) && "L2HC".equals(name)) {
                                    start(active, true, config.getSampleRate() == BluetoothCodecConfig.SAMPLE_RATE_96000);
                                }
                            });
                        }
                        return result;
                    });
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "System codec selection observer unavailable", error);
        }
    }
}
