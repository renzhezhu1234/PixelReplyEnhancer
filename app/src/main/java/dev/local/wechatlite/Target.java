package dev.local.wechatlite;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import java.io.FileInputStream;
import java.security.MessageDigest;
import java.util.zip.ZipFile;

/** Matches the publicly verified, Play-stamped sample before resolving any private member. */
final class Target {
    static final String PKG = "com.tencent.mm";
    static final long CODE = 3202;
    static final String VERSION = "8.0.80";
    static final String CERT = "0fe4ff85c215918396dadc7cd8ce6963339af33d37751a56e54c7206b63a3c7c";
    static final String BASE = "098fa3574e188a8b36bf85cef67db1fb312675a7fb94992052ebeca413ec4bcd";

    static String inspect(Context context) throws Exception {
        PackageInfo info = context.getPackageManager().getPackageInfo(PKG,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES));
        String version = info.versionName + " (" + info.getLongVersionCode() + ")";
        if (!VERSION.equals(info.versionName) || CODE != info.getLongVersionCode())
            return "版本不匹配：" + version;
        Signature[] signers = info.signingInfo == null ? null : info.signingInfo.getApkContentsSigners();
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        if (signers == null || signers.length != 1 || !CERT.equals(hex(sha.digest(signers[0].toByteArray()))))
            return "签名不匹配";
        try (FileInputStream in = new FileInputStream(info.applicationInfo.sourceDir)) {
            byte[] block = new byte[128 * 1024];
            for (int count; (count = in.read(block)) != -1;) sha.update(block, 0, count);
        }
        if (!BASE.equals(hex(sha.digest()))) return "基础包与已核验样本不同";
        String[] splits = info.applicationInfo.splitSourceDirs;
        if (splits != null) for (String split : splits) {
            try (ZipFile zip = new ZipFile(split)) {
                if (zip.stream().anyMatch(entry -> entry.getName().endsWith(".dex")))
                    return "存在未经核验的代码分包";
            }
        }
        return OK;
    }

    static final String OK = "8.0.80 (3202) · 基础包和签名匹配";
    private static String hex(byte[] digest) {
        char[] alphabet = "0123456789abcdef".toCharArray(), result = new char[2 * digest.length];
        for (int i = 0; i < digest.length; i++) {
            result[2*i] = alphabet[(digest[i] & 255) >>> 4];
            result[2*i+1] = alphabet[digest[i] & 15];
        }
        return new String(result);
    }
    private Target() {}
}
