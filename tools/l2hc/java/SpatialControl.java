package io.github.wxxsfxyzm.codecinjector.l2hc;

import android.bluetooth.BluetoothCodecConfig;
import android.bluetooth.BluetoothCodecStatus;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.util.Log;
import java.util.ArrayList;
import java.util.List;
import io.github.wxxsfxyzm.codecinjector.core.BluetoothHost;
import moe.chenxy.huaweipods.pods.PhoneSpatial;
import moe.chenxy.huaweipods.pods.PhoneSpatialState;

public final class SpatialControl implements PhoneSpatial.Provider {
    private final BluetoothHost host;
    private final SharedPreferences prefs;

    private SpatialControl(BluetoothHost host) {
        this.host = host;
        prefs = host.context.createDeviceProtectedStorageContext()
                .getSharedPreferences("huaweipods_spatial", Context.MODE_PRIVATE);
    }

    public static void install(BluetoothHost host) {
        SpatialControl control = new SpatialControl(host);
        host.context.registerReceiver(new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                control.update(null, null);
            }
        }, new IntentFilter("android.bluetooth.a2dp.profile.action.ACTIVE_DEVICE_CHANGED"),
                null, host.handler, Context.RECEIVER_NOT_EXPORTED);
        host.addCodecListener((device, status) -> host.handler.post(() -> control.update(null, null)));
        host.addConnectionListener((device, state) -> host.handler.post(() -> control.update(null, null)));
        PhoneSpatial.provider = control;
        control.update(null, null);
    }

    private static String codecName(BluetoothCodecConfig config) {
        if (L2hcFeature.CODEC.matches(config)) return "L2HC";
        if (config != null && config.getCodecType() == BluetoothCodecConfig.SOURCE_CODEC_TYPE_AAC) return "AAC";
        return null;
    }

    private static BluetoothCodecConfig candidate(BluetoothCodecStatus status, String name) {
        if (status == null || !("AAC".equals(name) || "L2HC".equals(name))) return null;
        for (BluetoothCodecConfig config : status.getCodecsSelectableCapabilities()) {
            if (!name.equals(codecName(config))) continue;
            if ("L2HC".equals(name) &&
                    (config.getSampleRate() & BluetoothCodecConfig.SAMPLE_RATE_96000) == 0) continue;
            return config;
        }
        return null;
    }

    @Override public boolean selectCodec(BluetoothDevice device, String name) {
        try {
            if (!device.equals(host.activeDevice())) return false;
            BluetoothCodecStatus status = host.codecStatus(device);
            BluetoothCodecConfig config = candidate(status, name);
            if (config == null || status.getCodecsSelectableCapabilities().stream()
                    .noneMatch(BluetoothCodecConfig::isMandatoryCodec)) {
                Log.w("HuaweiPods-L2HC", "Codec request unavailable: " + name);
                return false;
            }
            BluetoothCodecConfig current = status.getCodecConfig();
            BluetoothCodecConfig request = preference(config);
            Log.i("HuaweiPods-L2HC", "Codec request " + codecName(current) + " -> " + name
                    + " priority=" + request.getCodecPriority() + " sampleRate=" + request.getSampleRate());
            host.setCodecConfigPreference(device, request);
            return true;
        } catch (Exception error) {
            Log.w("HuaweiPods-L2HC", "Codec selection failed", error);
            return false;
        }
    }

    private static BluetoothCodecConfig preference(BluetoothCodecConfig config) {
        boolean l2hc = L2hcFeature.CODEC.matches(config);
        BluetoothCodecConfig.Builder builder = new BluetoothCodecConfig.Builder()
                .setCodecPriority(BluetoothCodecConfig.CODEC_PRIORITY_HIGHEST)
                .setSampleRate(l2hc ? BluetoothCodecConfig.SAMPLE_RATE_96000 : BluetoothCodecConfig.SAMPLE_RATE_NONE)
                .setBitsPerSample(l2hc ? BluetoothCodecConfig.BITS_PER_SAMPLE_24 : BluetoothCodecConfig.BITS_PER_SAMPLE_NONE)
                .setChannelMode(l2hc ? BluetoothCodecConfig.CHANNEL_MODE_STEREO : BluetoothCodecConfig.CHANNEL_MODE_NONE);
        if (config.getExtendedCodecType() != null) builder.setExtendedCodecType(config.getExtendedCodecType());
        // The Xiaomi service reads the stack index separately from the extended codec type.
        return builder.setCodecType(l2hc ? L2hcFeature.CODEC.index : config.getCodecType()).build();
    }

    // Native entries are role/kbps pairs. Index zero always means adaptive.
    private static List<Integer> rates() {
        int[] entries = L2hcNative.nativeDisplayEntries();
        List<Integer> options = new ArrayList<>();
        for (int i = 0; entries != null && i + 1 < entries.length; i += 2) {
            options.add(i == 0 ? 0 : entries[i + 1]);
        }
        return options;
    }

    @Override public boolean selectBitrate(BluetoothDevice device, int kbps) {
        try {
            if (!device.equals(host.activeDevice())) return false;
            BluetoothCodecStatus status = host.codecStatus(device);
            if (status == null || !L2hcFeature.CODEC.matches(status.getCodecConfig())) return false;
            int mode = rates().indexOf(kbps);
            if (mode < 0) return false;
            L2hcFeature.selectMode(host.context, mode);
            return true;
        } catch (Exception error) {
            Log.w("HuaweiPods-L2HC", "Bitrate selection failed", error);
            return false;
        }
    }

    // Apply only to the actual A2DP output. A previously paired headset may still be connected.
    @Override public synchronized PhoneSpatialState update(BluetoothDevice device, Boolean change) {
        try {
            BluetoothDevice active = host.activeDevice();
            BluetoothCodecStatus status = active == null ? null : host.codecStatus(active);
            boolean available = status != null && L2hcFeature.CODEC.matches(status.getCodecConfig());
            boolean target = device != null && device.equals(active);
            boolean rejected = Boolean.TRUE.equals(change) && !(available && target);
            if (device != null && change != null && !rejected) {
                prefs.edit().putBoolean(device.getAddress(), change).apply();
            }
            boolean on = available && prefs.getBoolean(active.getAddress(), false);
            boolean processed = L2hcNative.nativeSpatial(on);
            if (device == null || rejected) return null;
            boolean playing = available && target && L2hcNative.nativeMsSinceLastFrame() < 450;
            String current = target && status != null ? codecName(status.getCodecConfig()) : null;
            List<String> codecs = new ArrayList<>();
            if (target && status != null) {
                for (String name : List.of("L2HC", "AAC")) {
                    if (name.equals(current) || candidate(status, name) != null) codecs.add(name);
                }
            }
            List<Integer> options = available && target ? rates() : List.of();
            int mode = L2hcFeature.selectedMode();
            int preferred = mode >= 0 && mode < options.size() ? options.get(mode) : 0;
            return new PhoneSpatialState(prefs.getBoolean(device.getAddress(), false),
                    available && target, playing ? L2hcNative.nativeActiveBitrateKbps() : 0,
                    playing && on && processed, codecs.contains("L2HC"), target && status != null,
                    current, codecs, options, preferred);
        } catch (Exception error) {
            L2hcNative.nativeSpatial(false);
            Log.w("HuaweiPods-L2HC", "Failed to resolve active audio route", error);
            return null;
        }
    }
}
