"""Exercise production WatchHost with a fake host. No Android device or network."""
import os
from pathlib import Path
import shutil
import subprocess
from tempfile import TemporaryDirectory

classes = {
 "fr0/j1": """public class j1 {
   public static boolean active=true;
   public static f core=new f();
   public static com.tencent.mm.modelbase.s1 queue=new com.tencent.mm.modelbase.s1();
   public static com.tencent.mm.plugin.messenger.foundation.h2 foundation=new com.tencent.mm.plugin.messenger.foundation.h2();
   public static boolean a(){return active;} public static f b(){return core;}
   public static com.tencent.mm.modelbase.s1 e(){return queue;}
   public static kr0.a v(Class<?> type){return type==lq3.c4.class?foundation:null;}
 }""",
 "fr0/f": "public class f {public final byte[] c=new byte[0]; public static final l v=new l();}",
 "fr0/l": "public class l {public sl.w token=new sl.w(); public static sl.w a(l src){return src.token;}}",
 "sl/w": "public class w {public final long d=23;}",
 "c61/y1": "public class y1 { public static String self=\"wxid_me\"; public static String u(){return self;}}",
 "lq3/c4": "public interface c4 {}",
 "kr0/a": "public interface a {}",
 "com/tencent/mm/plugin/messenger/foundation/h2": """public class h2 implements lq3.c4,kr0.a {
   public com.tencent.mm.storage.g9 store=new com.tencent.mm.storage.g9();
   public com.tencent.mm.storage.g9 Rj(){ return store; }
   public com.tencent.mm.storage.k4 Ij(){ return new com.tencent.mm.storage.k4(); }
 }""",
 "com/tencent/mm/storage/g9": "public class g9 {}",
 "com/tencent/mm/storage/k4": """public class k4 {
   public static z3 row = new z3(); public z3 v(String peer){return row;}
 }""",
 "com/tencent/mm/storage/z3": 'public class z3 extends ln.f2 {public static boolean Z4(String peer){return !peer.equals("filehelper") && !peer.equals("officialaccounts");}}',
 "ln/f2": """public class f2 {
   public String field_username=\"wxid_one\",field_openImAppid;
   public int field_type=1,field_deleteFlag,field_verifyFlag;
 }""",
 "com/tencent/mm/modelbase/n1": "public class n1 {}",
 "com/tencent/mm/modelbase/s1": """public class s1 {
   public int count; public boolean fail;
   public boolean g(n1 scene) {
     if (!Thread.holdsLock(fr0.j1.core.c)) throw new AssertionError("missing login guard");
     count++; if(fail) throw new IllegalStateException("after admission"); return true;
   }
 }""",
 "w71/s0": """public class s0 extends com.tencent.mm.modelbase.n1 {
    public long f; public static int inserts; public static boolean insertOk=true;
    public s0(String peer,String text,int type,int flags,Object extra,String source) {
       if(!Thread.holdsLock(fr0.j1.core.c) || !peer.equals("wxid_one") || !text.equals("example")
              || type!=1 || flags!=0 || extra!=null || !source.isEmpty()) throw new AssertionError();
       inserts++; f=insertOk?10:-1;
    }
 }""",
 "dev/local/wechatlite/WatchHostCheck": """public class WatchHostCheck {
   static int cases;
   static void assertThat(boolean b) { if(!b)throw new AssertionError("case "+(cases+1)); cases++; }
   public static void main(String[] args) throws Exception {
     WatchHost host=WatchHost.resolve(WatchHostCheck.class.getClassLoader());
     String peer="wxid_one"; Object ticket=host.session(peer);
     assertThat(ticket!=null && ticket==host.session(peer));
     assertThat(host.session("x@chatroom")==null); assertThat(host.session("wxid_me")==null);
     assertThat(host.session("wxid_absent")==null);
     com.tencent.mm.storage.z3 row=com.tencent.mm.storage.k4.row;
     row.field_verifyFlag=8; assertThat(host.session(peer)==null); row.field_verifyFlag=0;
     row.field_deleteFlag=1; assertThat(host.session(peer)==null); row.field_deleteFlag=0;
     row.field_openImAppid="org"; assertThat(host.session(peer)==null); row.field_openImAppid=null;
     row.field_type=0; assertThat(host.session(peer)==null); row.field_type=1;
     row.field_type=33; assertThat(host.session(peer)==null); row.field_type=1;
     row.field_username="Old-name_2006"; row.field_verifyFlag=2;
     assertThat(host.session("Old-name_2006")==ticket);
     row.field_type=9; assertThat(host.session("Old-name_2006")==null); row.field_type=1;
     row.field_username="another"; assertThat(host.session("Old-name_2006")==null);
     row.field_username="filehelper"; assertThat(host.session("filehelper")==null);
     assertThat(host.session("officialaccounts")==null);
     row.field_username="gh_test"; assertThat(host.session("gh_test")==null);
     row.field_username="wxid_wi_test"; assertThat(host.session("wxid_wi_test")==null);
     row.field_username="phacct_test"; assertThat(host.session("phacct_test")==null);
     row.field_username=peer; row.field_verifyFlag=0;
     // A previously eligible notification must not authorize a reply after the roster changes.
     row.field_username="wxid_two"; host.sendOnce(ticket,peer,"example");
     assertThat(w71.s0.inserts==0 && fr0.j1.queue.count==0); row.field_username=peer;
     row.field_deleteFlag=1; host.sendOnce(ticket,peer,"example");
     assertThat(w71.s0.inserts==0 && fr0.j1.queue.count==0); row.field_deleteFlag=0;
     com.tencent.mm.storage.k4.row=null; host.sendOnce(ticket,peer,"example");
     assertThat(w71.s0.inserts==0 && fr0.j1.queue.count==0); com.tencent.mm.storage.k4.row=row;
     host.sendOnce(ticket,peer,"example"); assertThat(w71.s0.inserts==1 && fr0.j1.queue.count==1);
     fr0.f.v.token=new sl.w(); // same UIN, different account lifetime
     host.sendOnce(ticket,peer,"example"); assertThat(w71.s0.inserts==1);
     ticket=host.session(peer); fr0.j1.foundation.store=new com.tencent.mm.storage.g9();
     host.sendOnce(ticket,peer,"example"); assertThat(w71.s0.inserts==1);
     ticket=host.session(peer); fr0.j1.queue=new com.tencent.mm.modelbase.s1();
     host.sendOnce(ticket,peer,"example"); assertThat(w71.s0.inserts==1);
     ticket=host.session(peer); fr0.j1.active=false;
     host.sendOnce(ticket,peer,"example"); assertThat(w71.s0.inserts==1); fr0.j1.active=true;
     ticket=host.session(peer); w71.s0.insertOk=false;
     host.sendOnce(ticket,peer,"example"); assertThat(w71.s0.inserts==2 && fr0.j1.queue.count==0);
     w71.s0.insertOk=true; fr0.j1.queue.fail=true;
     try {host.sendOnce(ticket,peer,"example"); throw new AssertionError();}
     catch (java.lang.reflect.InvocationTargetException expected) {}
     assertThat(w71.s0.inserts==3 && fr0.j1.queue.count==1);
     System.out.println("PASS: "+cases+" host adapter cases; fake host only.");
   }
 }"""
}
project = Path(__file__).resolve().parents[1]
def tool(name):
    return str(Path(os.environ["JAVA_HOME"])/"bin"/name) if os.getenv("JAVA_HOME") else name
with TemporaryDirectory() as tmp:
    root = Path(tmp)
    for name, body in classes.items():
        dest = root/(name+".java")
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_text("package "+name.rsplit("/",1)[0].replace("/",".")+";\n"+body,encoding="utf8")
    for name in ("WatchHost","Exact","WatchDiag"):
        dest = Path("dev/local/wechatlite")/(name+".java")
        shutil.copy(project/"app/src/main/java"/dest,root/dest)
    subprocess.run([tool("javac"),"-encoding","UTF-8","-d",str(root),*map(str,root.rglob("*.java"))],check=True)
    subprocess.run([tool("java"),"-cp",str(root),"dev.local.wechatlite.WatchHostCheck"],check=True)
