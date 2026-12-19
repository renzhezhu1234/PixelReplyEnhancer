package dev.local.wechatlite;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import java.io.FileInputStream;
import java.security.MessageDigest;
import java.util.zip.ZipFile;

/** Matches an audited Google Play build before resolving any private member. */
final class Target {
    static final String PKG = "com.tencent.mm";
    static final String VERSION = "8.0.80";
    static final String CERT = "0fe4ff85c215918396dadc7cd8ce6963339af33d37751a56e54c7206b63a3c7c";
    private static final String BASE_3202 = "098fa3574e188a8b36bf85cef67db1fb312675a7fb94992052ebeca413ec4bcd";
    private static final String BASE_3204 = "0139420a0a3157ba0ee12aebafe14171b3b86d9bb8b291615196db060e28a719";

    // Play may ship multiple builds with the same visible version name.
    static String expectedBase(String version, long code) {
        if (!VERSION.equals(version)) return null;
        if (code == 3202L) return BASE_3202;
        if (code == 3204L) return BASE_3204;
        return null;
    }

    static final class Result {
        final boolean matched;
        final String message;
        private Result(boolean matched, String message) {
            this.matched = matched;
            this.message = message;
        }
    }

    static Result inspect(Context context) throws Exception {
        PackageInfo info = context.getPackageManager().getPackageInfo(PKG,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES));
        String version = info.versionName + " (" + info.getLongVersionCode() + ")";
        String expected = expectedBase(info.versionName, info.getLongVersionCode());
        if (expected == null) return new Result(false, "暂不支持此微信版本：" + version);
        Signature[] signers = info.signingInfo == null ? null : info.signingInfo.getApkContentsSigners();
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        if (signers == null || signers.length != 1 || !CERT.equals(hex(sha.digest(signers[0].toByteArray()))))
            return new Result(false, "签名不匹配");
        try (FileInputStream in = new FileInputStream(info.applicationInfo.sourceDir)) {
            byte[] block = new byte[128 * 1024];
            for (int count; (count = in.read(block)) != -1;) sha.update(block, 0, count);
        }
        if (!expected.equals(hex(sha.digest()))) return new Result(false, "基础包与已核验样本不同");
        String[] splits = info.applicationInfo.splitSourceDirs;
        if (splits != null) for (String split : splits) {
            try (ZipFile zip = new ZipFile(split)) {
                if (zip.stream().anyMatch(entry -> entry.getName().endsWith(".dex")))
                    return new Result(false, "存在未经核验的代码分包");
            }
        }
        return new Result(true, version + " · 基础包和签名匹配");
    }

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
