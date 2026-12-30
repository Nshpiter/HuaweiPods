package io.github.wxxsfxyzm.codecinjector.l2hc;

import android.content.Context;
import android.util.Log;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.zip.ZipFile;

/** Use only the exact, user-installed CodecInjector 1.0.7-L2HC-1 APK. No downloaded code. */
final class HvsResources {
    private static final String PACKAGE = "io.github.wxxsfxyzm.codecinjector";
    private static final String SHA256 = "0207502271bb9086983f136e08fd9df95e0a0a8cd481e69370ba4cbf7c24084c";
    private static final String LIB = "lib/arm64-v8a/libaudio_hvs_1_5.so";
    private String library;

    synchronized boolean prepare(Context context) {
        try {
            String path = context.getPackageManager().getApplicationInfo(PACKAGE, 0).sourceDir;
            String candidate = path + "!/" + LIB;
            if (candidate.equals(library)) return true;
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream input = new FileInputStream(path)) {
                byte[] buf = new byte[65536];
                for (int n; (n = input.read(buf)) != -1;) digest.update(buf, 0, n);
            }
            StringBuilder hex = new StringBuilder();
            for (byte b : digest.digest()) hex.append(String.format(Locale.ROOT, "%02x", b & 255));
            if (!SHA256.contentEquals(hex)) return false;
            File dir = context.createDeviceProtectedStorageContext().getDir("hp_hvs_107", Context.MODE_PRIVATE);
            try (ZipFile zip = new ZipFile(path)) {
                if (zip.getEntry(LIB) == null) return false;
                for (String name : new String[]{"hrtfConfig.bin", "reverbConfig.bin", "hvs_config.xml"})
                    extract(zip, dir, name);
                for (int i = 0; i < 25; i++)
                    extract(zip, dir, String.format(Locale.ROOT, "room_%02d.bin", i));
            }
            if (!L2hcNative.nativePrepareHvs(candidate, dir.getAbsolutePath())) return false;
            library = candidate;
            return true;
        } catch (Exception error) {
            Log.w("HuaweiPods-L2HC", "HVS data unavailable: " + error.getClass().getSimpleName());
            return false;
        }
    }

    private static void extract(ZipFile zip, File dir, String name) throws java.io.IOException {
        try (InputStream input = zip.getInputStream(zip.getEntry("assets/hvs/" + name))) {
            Files.copy(input, new File(dir, name).toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
