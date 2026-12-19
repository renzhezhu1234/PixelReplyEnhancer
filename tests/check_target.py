"""JVM compatibility checks using synthetic APKs; no real account or signing keys needed."""
from pathlib import Path
from tempfile import TemporaryDirectory
import hashlib
import os
import subprocess
import zipfile

root = Path(__file__).resolve().parents[1]
bin_dir = Path(os.environ["JAVA_HOME"]) / "bin" if "JAVA_HOME" in os.environ else Path()
inputs = {
    "android/content/Context": """public class Context {
        public final android.content.pm.PackageManager pm = new android.content.pm.PackageManager();
        public android.content.pm.PackageManager getPackageManager() {return pm;}
    }""",
    "android/content/pm/PackageManager": """public class PackageManager {
        public static final int GET_SIGNING_CERTIFICATES = 1;
        public static final class PackageInfoFlags {
            public static PackageInfoFlags of(long v) {return new PackageInfoFlags();}
        }
        public final PackageInfo info = new PackageInfo();
        public PackageInfo getPackageInfo(String pkg, PackageInfoFlags flags) {
            if (!pkg.equals("com.tencent.mm")) throw new AssertionError();
            return info;
        }
    }""",
    "android/content/pm/PackageInfo": """public class PackageInfo {
        public String versionName = "8.0.80";
        public long code = 3202L;
        public long getLongVersionCode() {return code;}
        public SigningInfo signingInfo = new SigningInfo();
        public App applicationInfo = new App();
        public static class App {public String sourceDir; public String[] splitSourceDirs;}
    }""",
    "android/content/pm/Signature": """public class Signature {
        public byte[] toByteArray(){return new byte[]{42};}
    }""",
    "android/content/pm/SigningInfo": """public class SigningInfo {
        public Signature[] certs = {new Signature()};
        public Signature[] getApkContentsSigners() {return certs;}
    }""",
    "dev/local/wechatlite/TargetCheck": """import android.content.pm.*;
    import android.content.Context;
    public class TargetCheck {
        static int checks;
        static final Context ctx = new Context();
        static final PackageInfo p = ctx.pm.info;
        static void check(boolean want) throws Exception {
            Target.Result r = Target.inspect(ctx);
            if (r.matched != want || (want && !r.message.contains("("+p.code+")")))
                throw new AssertionError("Failed case "+(checks+1));
            checks++;
        }
        public static void main(String[] args) throws Exception {
            p.applicationInfo.sourceDir = args[0]; check(true);
            p.code = 3204; check(false);
            p.applicationInfo.sourceDir = args[1]; check(true);
            p.code = 3202; check(false);
            p.code = 3203; check(false);
            p.code = 3204L + (1L << 32); check(false);
            p.code = 3204; p.versionName = "8.0.81"; check(false);
            p.versionName = null; check(false);
            p.versionName = "8.0.80";
            p.applicationInfo.splitSourceDirs = new String[]{args[2]}; check(true);
            p.applicationInfo.splitSourceDirs = new String[]{args[2],args[3]}; check(false);
            p.applicationInfo.splitSourceDirs = null;
            p.signingInfo.certs = new Signature[]{new Signature(),new Signature()}; check(false);
            p.signingInfo.certs = new Signature[]{}; check(false);
            p.signingInfo.certs = new Signature[]{new Signature(){
                public byte[] toByteArray(){return new byte[]{43};}
            }}; check(false);
            p.signingInfo = null; check(false);
            System.out.println("PASS: " + checks + " target compatibility checks");
        }
    }""",
}

with TemporaryDirectory() as folder:
    tmp = Path(folder)
    target = (root / "app/src/main/java/dev/local/wechatlite/Target.java").read_text("utf-8")
    # Substitute only the three byte digests in a temporary source copy.
    fixtures = {
        "0fe4ff85c215918396dadc7cd8ce6963339af33d37751a56e54c7206b63a3c7c": bytes([42]),
        "098fa3574e188a8b36bf85cef67db1fb312675a7fb94992052ebeca413ec4bcd": b"3202",
        "0139420a0a3157ba0ee12aebafe14171b3b86d9bb8b291615196db060e28a719": b"3204",
    }
    for original, payload in fixtures.items():
        assert target.count(original) == 1
        target = target.replace(original, hashlib.sha256(payload).hexdigest())
    (tmp / "Target.java").write_text(target, encoding="utf-8")
    for path, src in inputs.items():
        dest = tmp / (path + ".java")
        dest.parent.mkdir(parents=True, exist_ok=True)
        pkg = path.rsplit("/", 1)[0].replace("/", ".")
        dest.write_text("package " + pkg + ";\n" + src, encoding="utf-8")
    for code in ["3202", "3204"]:
        (tmp / code).write_bytes(code.encode("ascii"))
    for path, entry in [("resource.zip", "assets/resource"), ("code.zip", "classes2.dex")]:
        with zipfile.ZipFile(tmp / path, "w") as z:
            z.writestr(entry, b"fixture")
    subprocess.run([str(bin_dir / "javac"), "-encoding", "UTF-8", "-d", folder,
                    *map(str, tmp.rglob("*.java"))], check=True)
    subprocess.run([str(bin_dir / "java"), "-cp", folder, "dev.local.wechatlite.TargetCheck",
                    "3202", "3204", "resource.zip", "code.zip"], cwd=folder, check=True)
