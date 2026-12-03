"""Exercise the actual Recall/Exact/Incoming callback on Java 17, without Android or an account."""
from pathlib import Path
from tempfile import TemporaryDirectory
import os
import shutil
import subprocess

SOURCES = {
    "de/robv/android/xposed/XC_MethodHook": """
        public class XC_MethodHook {
            public static class MethodHookParam {
                public Object[] args; public boolean skipped;
                public void setResult(Object value) { skipped = true; }
            }
            protected void beforeHookedMethod(MethodHookParam p) {}
            public boolean test(Object... args) {
                MethodHookParam p = new MethodHookParam(); p.args=args;
                beforeHookedMethod(p); return p.skipped;
            }
        }""",
    "de/robv/android/xposed/XposedBridge": """
        public class XposedBridge {
            public static XC_MethodHook installed;
            public static void hookMethod(java.lang.reflect.Method m, XC_MethodHook hook) {
                if(!m.getName().equals("c")) throw new AssertionError();
                installed = hook;
            }
        }""",
    "c61/t": """public class t {
        public void c(String peer,long id,com.tencent.mm.modelbase.p0 e,String x,String y,String z) {}
        public void c(String x) { throw new AssertionError(); }
    }""",
    "com/tencent/mm/modelbase/p0": "public class p0 {}",
    "lq3/c4": "public interface c4 {}",
    "kr0/a": "public interface a {}",
    "fr0/j1": """public class j1 {
        public static kr0.a service;
        public static kr0.a v(Class<?> c) { return c == lq3.c4.class ? service : null; }
    }""",
    "com/tencent/mm/plugin/messenger/foundation/h2": """public class h2 implements kr0.a, lq3.c4 {
        public com.tencent.mm.storage.g9 Rj() { return new com.tencent.mm.storage.g9(); }
    }""",
    "com/tencent/mm/storage/g9": """public class g9 {
        public static f9 row;
        public static boolean unavailable;
        public f9 k4(String p,long id) {
            if (unavailable) throw new IllegalStateException(); return row;
        }
    }""",
    "com/tencent/mm/storage/f9": "public class f9 extends ln.d8 {}",
    "ln/d8": """public class d8 {
        public int direction; public long id, local; public String peer;
        public int D0(){return direction;} public long I0(){return id;}
        public long getMsgId(){return local;} public String P0(){return peer;}
    }""",
    "dev/local/wechatlite/RecallCheck": """
        import com.tencent.mm.storage.*;
        import de.robv.android.xposed.XposedBridge;
        public class RecallCheck {
            static final Object envelope = new com.tencent.mm.modelbase.p0();
            static int count;
            static void check(boolean expected, String peer, long id, Object event) {
                boolean got = XposedBridge.installed.test(peer,id,event,"","","");
                if (got != expected) throw new AssertionError("case "+(count+1));
                count++;
            }
            public static void main(String[] ignored) throws Exception {
                Recall.install(RecallCheck.class.getClassLoader());
                check(false,"a",10,envelope); // Account service unavailable
                fr0.j1.service=new com.tencent.mm.plugin.messenger.foundation.h2();
                check(false,"a",10,envelope); // No local row
                f9 row=new f9(); row.id=10; row.local=31; row.peer="a"; g9.row=row;
                check(true,"a",10,envelope);
                check(false,"b",10,envelope); check(false,"a",11,envelope);
                check(false,null,10,envelope); check(false,"",10,envelope);
                check(false,"a",10,null); check(false,"a",0,envelope);
                row.direction=1; check(false,"a",10,envelope);
                row.direction=2; check(false,"a",10,envelope);
                row.direction=0; row.local=0; check(false,"a",10,envelope);
                row.local=31; g9.unavailable=true; check(false,"a",10,envelope);
                System.out.println("PASS: "+count+" recall callback cases");
            }
        }""",
}
project = Path(__file__).resolve().parents[1]
java_home = os.environ.get("JAVA_HOME")
def tool(name):
    return str(Path(java_home)/"bin"/name) if java_home else name

with TemporaryDirectory() as tmp:
    root = Path(tmp)
    for name, body in SOURCES.items():
        path = root/(name+".java")
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text("package "+name.rsplit("/",1)[0].replace("/",".")+";\n"+body,encoding="utf-8")
    for name in ("Recall","Incoming","Exact"):
        dest = Path("dev/local/wechatlite")/(name+".java")
        shutil.copy(project/"app/src/main/java"/dest, root/dest)
    subprocess.run([tool("javac"),"-encoding","UTF-8","-d",str(root),*map(str,root.rglob("*.java"))],check=True)
    subprocess.run([tool("java"),"-cp",str(root),"dev.local.wechatlite.RecallCheck"],check=True)
