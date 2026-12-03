"""Compile the unmodified production WatchActions/WatchTickets against narrow JVM doubles.

Models RemoteInput results separately from Intent extras. Drives the real dynamic receiver
directly to test duplicate delivery even if the OS one-shot PendingIntent is spent.
This does not emulate Binder, OS sender authorization, a Wear bridge, or the target app.
Run: python checks/check_watch_actions.py (JDK 17).
"""
from pathlib import Path
from tempfile import TemporaryDirectory
import os
import subprocess

CHECKS = Path(__file__).resolve().parent
PROD = CHECKS.parent / "app/src/main/java/dev/local/wechatlite"
JAVA_BIN = Path(os.environ["JAVA_HOME"])/"bin" if os.environ.get("JAVA_HOME") else Path()

DOUBLES = {
    "android/R": """
        public final class R { public static class drawable { public static int ic_menu_send = 17; } }
    """,
    "android/graphics/drawable/Icon": """
        public class Icon { public static Icon createWithResource(String p, int i) {return new Icon();} }
    """,
    "android/os/Process": """
        public class Process {
            public static final Object USER = new Object();
            public static Object myUserHandle(){return USER;}
            public static int myUid(){return 10001;}
        }
    """,
    "android/os/SystemClock": """
        public class SystemClock { public static long elapsedRealtime() {return 2000;} }
    """,
    "android/os/Bundle": """
        import java.util.*;
        public class Bundle {
            private final Map<String,Object> entries = new HashMap<>();
            public Bundle() {}
            public Bundle(Bundle o){entries.putAll(o.entries);}
            public String getString(String k){return (String)entries.get(k);}
            public void putString(String k,String v){entries.put(k,v);}
            public void putCharSequence(String k,CharSequence v){entries.put(k,v);}
            public CharSequence getCharSequence(String k){return (CharSequence)entries.get(k);}
            public Bundle getBundle(String k){return (Bundle)entries.get(k);}
            public void putBundle(String k,Bundle b){entries.put(k,b);}
            public <T> void putParcelableArrayList(String k,ArrayList<T> v){entries.put(k,v);}
            @SuppressWarnings("unchecked") public <T> ArrayList<T> getParcelableArrayList(String k){
                return (ArrayList<T>)entries.get(k);
            }
        }
    """,
    "android/net/Uri": """
        import java.util.*;
        public class Uri {
            private String scheme, authority;
            private final List<String> path = new ArrayList<>();
            public String getScheme(){return scheme;}
            public String getAuthority(){return authority;}
            public List<String> getPathSegments(){return List.copyOf(path);}
            public String getLastPathSegment(){return path.get(path.size()-1);}
            public static class Builder {
                private final Uri u = new Uri();
                public Builder scheme(String s){u.scheme=s; return this;}
                public Builder authority(String a){u.authority=a; return this;}
                public Builder appendPath(String p){u.path.add(p); return this;}
                public Uri build() {return u;}
            }
        }
    """,
    "android/content/Intent": """
        import android.net.Uri; import android.os.Bundle;
        public class Intent {
            public static final int FLAG_RECEIVER_REGISTERED_ONLY=0x40000000;
            private String action, pkg;
            private Uri data;
            public int flags;
            public final Bundle extras=new Bundle();
            public Bundle simulatedRemoteResults;
            public int simulatedResultsSource;
            public Intent(String a,Uri d){action=a; data=d;}
            public Intent(Intent original){
                action=original.action; data=original.data; pkg=original.pkg; flags=original.flags;
            }
            public Intent setPackage(String s){pkg=s;return this;}
            public String getPackage(){return pkg;}
            public Intent addFlags(int n){flags|=n;return this;}
            public String getAction(){return action;}
            public Uri getData(){return data;}
            public Intent putExtra(String k,String value){extras.putString(k,value);return this;}
        }
    """,
    "android/content/IntentFilter": """
        public class IntentFilter {
            public final String action; public String scheme;
            public IntentFilter(String s){action=s;}
            public void addDataScheme(String s){scheme=s;}
        }
    """,
    "android/content/BroadcastReceiver": """
        public abstract class BroadcastReceiver {public abstract void onReceive(Context c,Intent i);}
    """,
    "android/content/Context": """
        import android.app.NotificationManager;
        public class Context {
            public static final int RECEIVER_NOT_EXPORTED=4;
            public final NotificationManager manager=new NotificationManager();
            public BroadcastReceiver registered; public int registeredFlags; public IntentFilter filter;
            public String getPackageName(){return "com.tencent.mm";}
            public <T> T getSystemService(Class<T> type){return type.cast(manager);}
            public Intent registerReceiver(BroadcastReceiver b,IntentFilter f,int flags){
                registered=b;filter=f;registeredFlags=flags;return null;
            }
            public void unregisterReceiver(BroadcastReceiver b){
                if(registered != b)throw new AssertionError(); registered=null;
            }
        }
    """,
    "android/app/PendingIntent": """
        import android.content.*;
        public class PendingIntent {
            public static final int FLAG_ONE_SHOT=0x40000000, FLAG_MUTABLE=0x02000000;
            public final Intent base; public final int flags;
            private PendingIntent(Intent i,int f){base=i;flags=f;}
            public static PendingIntent getBroadcast(Context c,int id,Intent i,int f){return new PendingIntent(i,f);}
            public int getCreatorUid(){return android.os.Process.myUid();}
        }
    """,
    "android/app/RemoteInput": """
        import android.content.Intent; import android.os.Bundle;
        public class RemoteInput {
            public static final int SOURCE_FREE_FORM_INPUT=0, SOURCE_CHOICE=1;
            private final String key; public final boolean allowFreeForm;
            private RemoteInput(String k,boolean allow){key=k;allowFreeForm=allow;}
            public String getResultKey(){return key;}
            public static class Builder {
                private final String key; private boolean allow;
                public Builder(String k){key=k;}
                public Builder setLabel(CharSequence l){return this;}
                public Builder setAllowFreeFormInput(boolean a){allow=a;return this;}
                public RemoteInput build(){return new RemoteInput(key,allow);}
            }
            public static Bundle getResultsFromIntent(Intent i){return i.simulatedRemoteResults;}
            public static int getResultsSource(Intent i){return i.simulatedResultsSource;}
            public static void setResultsSource(Intent i,int s){i.simulatedResultsSource=s;}
            public static void addResultsToIntent(RemoteInput[] inputs,Intent i,Bundle b){
                i.simulatedRemoteResults=new Bundle();
                for(RemoteInput input:inputs)
                    i.simulatedRemoteResults.putCharSequence(input.key,b.getCharSequence(input.key));
            }
        }
    """,
    "android/app/Notification": """
        import java.util.*; import android.os.Bundle; import android.graphics.drawable.Icon;
        public class Notification implements Cloneable {
            public static final int FLAG_GROUP_SUMMARY=512,FLAG_LOCAL_ONLY=256,FLAG_FOREGROUND_SERVICE=64;
            public Action[] actions; public int flags; public Bundle extras=new Bundle();
            public Object layout;
            @Override public Notification clone(){
                try{Notification n=(Notification)super.clone();
                    n.actions=actions==null?null:actions.clone(); n.extras=new Bundle(extras); return n;
                }catch(CloneNotSupportedException impossible){throw new AssertionError(impossible);}
            }
            public static class Action {
                public static final int SEMANTIC_ACTION_REPLY=1;
                private int semantic; private Bundle extras=new Bundle(); private final List<RemoteInput> inputs=new ArrayList<>();
                public PendingIntent actionIntent; public boolean generated=true;
                public int getSemanticAction(){return semantic;}
                public Bundle getExtras(){return extras;}
                public RemoteInput[] getRemoteInputs(){return inputs.isEmpty()?null:inputs.toArray(RemoteInput[]::new);}
                public static class Builder {
                    private final Action a=new Action();
                    public Builder(Icon icon,CharSequence title,PendingIntent pi){a.actionIntent=pi;}
                    public Builder addExtras(Bundle extra){a.extras=new Bundle(extra);return this;}
                    public Builder addRemoteInput(RemoteInput i){a.inputs.add(i);return this;}
                    public Builder setSemanticAction(int s){a.semantic=s;return this;}
                    public Builder setAllowGeneratedReplies(boolean g){a.generated=g;return this;}
                    public Action build(){return a;}
                }
            }
            public static class WearableExtender {
                private final List<Action> actions;
                public WearableExtender(Notification n){
                    Bundle b=n.extras.getBundle("android.wearable.EXTENSIONS");
                    List<Action> list=b==null?null:b.getParcelableArrayList("actions");
                    actions=list==null?List.of():list;
                }
                public List<Action> getActions(){return actions;}
            }
        }
    """,
    "android/app/NotificationManager": """
        import android.service.notification.StatusBarNotification;
        public class NotificationManager {
            public StatusBarNotification[] active={};
            public StatusBarNotification[] getActiveNotifications(){return active;}
        }
    """,
    "android/service/notification/StatusBarNotification": """
        import android.app.Notification;
        public record StatusBarNotification(String getPackageName, Object getUser, int getId,
                                             String getTag, Notification getNotification) {}
    """,
    "dev/local/wechatlite/WatchHost": """
        final class WatchHost {
            Object account=new Object(); int calls; String peer, text; boolean failAfterAccept;
            Object session(String p){return account;}
            void sendOnce(Object account,String peer,String text){
                if(this.account!=account)throw new AssertionError("account mismatch");
                calls++;this.peer=peer;this.text=text;
                if(failAfterAccept)throw new IllegalStateException("synthetic uncertain completion");
            }
        }
    """
}

with TemporaryDirectory() as directory:
    root=Path(directory)
    for name, body in DOUBLES.items():
        out=root/(name+".java")
        out.parent.mkdir(parents=True,exist_ok=True)
        package=name.rsplit("/",1)[0].replace("/",".")
        out.write_text("package "+package+";\n"+body,encoding="utf-8")
    sources=[*root.rglob("*.java"),PROD/"WatchActions.java",PROD/"WatchTickets.java",PROD/"WatchDiag.java",CHECKS/"WatchActionsCheck.java"]
    subprocess.run([str(JAVA_BIN/"javac"),"-encoding","UTF-8","-d",str(root),*map(str,sources)],check=True)
    subprocess.run([str(JAVA_BIN/"java"),"-cp",str(root),"dev.local.wechatlite.WatchActionsCheck"],check=True)
