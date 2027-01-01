package io.github.igorcv88.spotenhance.compat;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.os.Build;

import java.io.File;
import java.io.FileInputStream;
import java.security.MessageDigest;
import java.util.Objects;

/** Immutable identity of the host Spotify APK and runtime process. */
public final class ApkIdentity {
    public final String packageName;
    public final String versionName;
    public final long versionCode;
    public final String processName;
    public final String primaryAbi;
    public final String baseSha256Prefix;
    public final int splitCount;

    public ApkIdentity(
            String packageName,
            String versionName,
            long versionCode,
            String processName,
            String primaryAbi,
            String baseSha256Prefix,
            int splitCount) {
        this.packageName = packageName == null ? "" : packageName;
        this.versionName = versionName == null ? "" : versionName;
        this.versionCode = versionCode;
        this.processName = processName == null ? "" : processName;
        this.primaryAbi = primaryAbi == null ? "unknown" : primaryAbi;
        this.baseSha256Prefix = baseSha256Prefix == null ? "unhashed" : baseSha256Prefix;
        this.splitCount = Math.max(0, splitCount);
    }

    /** Fast startup inspection without full-file SHA-256 I/O on the UI thread. */
    public static ApkIdentity fromContextFast(Context context, String packageName, String processName)
            throws Exception {
        PackageInfo info = context.getPackageManager().getPackageInfo(packageName, 0);
        ApplicationInfo app = info.applicationInfo;
        long code = info.getLongVersionCode();
        String abi = Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0
                ? Build.SUPPORTED_ABIS[0] : "unknown";
        int splits = app != null && app.splitSourceDirs != null ? app.splitSourceDirs.length : 0;
        return new ApkIdentity(packageName, info.versionName, code, processName, abi, "deferred", splits);
    }

    /** Optional on-demand digest computation for diagnostics off the frame path. */
    public static String sha256Prefix(File file) {
        if (file == null || !file.isFile()) return "unavailable";
        try (FileInputStream in = new FileInputStream(file)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                md.update(buf, 0, n);
            }
            byte[] digest = md.digest();
            StringBuilder sb = new StringBuilder(12);
            for (int i = 0; i < 6 && i < digest.length; i++) {
                sb.append(String.format("%02x", digest[i] & 0xFF));
            }
            return sb.toString();
        } catch (Exception e) {
            return "error";
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ApkIdentity that)) return false;
        return versionCode == that.versionCode
                && splitCount == that.splitCount
                && Objects.equals(packageName, that.packageName)
                && Objects.equals(versionName, that.versionName)
                && Objects.equals(processName, that.processName)
                && Objects.equals(primaryAbi, that.primaryAbi)
                && Objects.equals(baseSha256Prefix, that.baseSha256Prefix);
    }

    @Override
    public int hashCode() {
        return Objects.hash(packageName, versionName, versionCode, processName, primaryAbi, baseSha256Prefix, splitCount);
    }
}
