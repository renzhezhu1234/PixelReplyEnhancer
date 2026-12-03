"""Drive the real registered WatchSource callbacks with pinned-signature JVM host and Android fixtures."""
from pathlib import Path
from tempfile import TemporaryDirectory
import os, shutil, subprocess

fixtures = {
 "android/app/Notification": "public class Notification { public static final int FLAG_GROUP_SUMMARY=512,FLAG_LOCAL_ONLY=256; public int flags; public PendingIntent contentIntent=new PendingIntent(); }",
 "android/app/PendingIntent": """public class PendingIntent { public boolean isActivity(){return true;} public int getCreatorUid(){return 700;} public String getCreatorPackage(){return "com.tencent.mm";} }""",
 "android/app/NotificationManager": "public class NotificationManager { public void notify(String tag,int id, Notification n){} public void cancel(String tag,int id){} public void cancelAll(){} }",
 "android/content/ComponentName": """public class ComponentName { public String target="com.tencent.mm.ui.LauncherUI", pkg="com.tencent.mm"; public String getClassName(){return target;} public String getPackageName(){return pkg;} }""",
 "android/content/Intent": """public class Intent {public final java.util.Map<String,Object> values=new java.util.HashMap<>();
  public final ComponentName component=new ComponentName(); public ComponentName getComponent(){return component;}
  public String getStringExtra(String k){return (String)values.get(k);}
  public int getIntExtra(String k,int d){return (int)values.getOrDefault(k,d);}
  public long getLongExtra(String k,long d){return (long)values.getOrDefault(k,d);}
  public boolean getBooleanExtra(String k,boolean d){return (boolean)values.getOrDefault(k,d);}
 }""",
 "android/os/Process":"public class Process {public static int myUid(){return 700;}}",
 "de/robv/android/xposed/XC_MethodHook": """public class XC_MethodHook {
    public static class MethodHookParam {public Object[] args; private Object saved;
        public void setObjectExtra(String key,Object v){saved=v;} public Object getObjectExtra(String key){return saved;}}
    public static class Unhook {public void unhook(){}}
    protected void beforeHookedMethod(MethodHookParam p){} protected void afterHookedMethod(MethodHookParam p){}
    public MethodHookParam enter(Object... args) {MethodHookParam p=new MethodHookParam();p.args=args;beforeHookedMethod(p);return p;}
    public void leave(MethodHookParam p){afterHookedMethod(p);}
 }""",
 "de/robv/android/xposed/XposedBridge": """import java.lang.reflect.*;import java.util.*;
    public class XposedBridge { public static final Map<String,XC_MethodHook> installed=new HashMap<>();
        public static XC_MethodHook.Unhook hookMethod(Member m,XC_MethodHook h){installed.put(m.getDeclaringClass().getName()+"."+m.getName(),h);return new XC_MethodHook.Unhook();}}
 """,
 "dev/local/wechatlite/WatchActions": """import android.app.Notification;
    public class WatchActions {public Object account=new Object(); public int count,invalidated; public String sentPeer;
     Object session(String peer){return account;}
     void invalidate(String t,int i){invalidated++;} void clear(){}
     Notification attach(Notification n,String t,int i,String peer,Object bound){if(bound!=account)return n; count++;sentPeer=peer;return new Notification();}
    }""",
 "dev/local/wechatlite/WatchDiag": """public class WatchDiag {static void note(String code){} }""",
 "dev/local/wechatlite/Target": """public class Target { static final String PKG="com.tencent.mm"; }""",
 "fr0/j1": """public class j1 {public static kr0.a v(Class<?> c) {return new com.tencent.mm.plugin.messenger.foundation.h2();}}""",
 "kr0/a":"public interface a {}",
 "lq3/c4":"public interface c4 {}",
 "com/tencent/mm/plugin/messenger/foundation/h2": """public class h2 implements kr0.a {public com.tencent.mm.storage.g9 Rj(){return new com.tencent.mm.storage.g9();}}""",
 "ln/d8": """public class d8 {public int direction;public long id=9,local=11;public String peer="wxid_peer";
    public long I0(){return id;} public long getMsgId(){return local;} public int D0(){return direction;} public String P0(){return peer;}}""",
 "com/tencent/mm/storage/f9":"public class f9 extends ln.d8 {public int type=1;public int getType(){return type;}}",
 "com/tencent/mm/storage/g9": "public class g9 {public static f9 found;public f9 k4(String p,long id){return found;}}",
 "le5/t26":"public class t26 {public String text;public t26(String t){text=t;}}",
 "le5/k4": """public class k4 {public long r=9;public int g=1;public t26 e=new t26("wxid_peer"),f=new t26("wxid_owner");}""",
 "yb1/j1":"public class j1 {public static String g(le5.t26 t){return t.text;}}",
 "c61/y1":"""public class y1 {public static String u(){return "wxid_owner";}}""",
 "un/w":"public class w {public static void g(android.content.Intent i,String label){} }",
 "yn/d":"public class d {public android.content.Intent a;}",
 "yn/z":"public class z {public d c=new d();}",
 "com/tencent/mm/booter/notification/NotificationItem":"""public class NotificationItem {public int d=16;public android.app.Notification f=new android.app.Notification();public long i=9;public String h="wxid_peer";}""",
 "com/tencent/mm/booter/notification/m0":"public class m0 { public void a(com.tencent.mm.storage.f9 row,long id,boolean a,boolean b,String body,int type,String peer,String spare,android.content.Intent click,boolean revoke){} }",
 "com/tencent/mm/booter/notification/e0":"public class e0 { public int a(NotificationItem item,yn.z state){return 0;} public void f(long id,String peer,String other,String third,String fourth,java.util.Map m,le5.k4 proto){} }",
}
base=Path(__file__).resolve().parent
with TemporaryDirectory() as tmp:
    root=Path(tmp)
    for name,text in fixtures.items():
        p=root/(name+".java"); p.parent.mkdir(parents=True,exist_ok=True)
        p.write_text("package "+name.rsplit("/",1)[0].replace("/",".")+";\n"+text,encoding="utf-8")
    src=base.parent/"app/src/main/java/dev/local/wechatlite"
    for name in ("WatchSource", "Incoming", "Exact"):
        shutil.copy(src/(name+".java"),root/("dev/local/wechatlite/"+name+".java"))
    shutil.copy(base/"WatchSourceCheck.java", root/"dev/local/wechatlite/WatchSourceCheck.java")
    bin=Path(os.environ["JAVA_HOME"])/"bin" if os.environ.get("JAVA_HOME") else Path()
    subprocess.run([str(bin/"javac"),"-encoding","UTF-8","-d",str(root),*map(str,root.rglob("*.java"))],check=True)
    subprocess.run([str(bin/"java"),"-cp",str(root),"dev.local.wechatlite.WatchSourceCheck"],check=True)

