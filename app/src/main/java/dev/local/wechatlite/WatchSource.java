package dev.local.wechatlite;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Process;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Map;

/** Validates two known, synchronous 3202 paths in the authenticated main process. */
final class WatchSource {
    private static final String PREVIOUS = "dev.local.wechatlite.previous";
    private final ThreadLocal<Frame> frame = new ThreadLocal<>();
    private final WatchActions actions;
    private final ArrayList<XC_MethodHook.Unhook> hooks = new ArrayList<>();
    private volatile boolean ready;
    private final Class<?> contract, service, row;
    private final Method resolve, storage, lookup, direction, serverId, localId, peerOf, typeOf;
    private final Method username, decode;
    private final Field from, to, protoId, protoType;
    private final Field normalClickHolder, normalClick, itemNotification, itemId, itemPeer, itemServerId;

    private static final class Frame {
        final String peer;
        final long id;
        final Object session;
        final boolean light;
        // LightPush builds the Intent locally. Observe that exact object before it is finalized.
        Intent lightClick;
        boolean ambiguousClick;
        int originalSlot;
        Object item;
        Notification published;

        Frame(String peer, long id, Object session, boolean light) {
            this.peer = peer;
            this.id = id;
            this.session = session;
            this.light = light;
        }
    }

    private static Field field(Class<?> owner, String name, Class<?> type) throws ReflectiveOperationException {
        Field f = owner.getDeclaredField(name);
        if (f.getType() != type || Modifier.isStatic(f.getModifiers())) throw new NoSuchFieldException(name);
        f.setAccessible(true);
        return f;
    }

    private WatchSource(ClassLoader l, WatchActions actions) throws ReflectiveOperationException {
        this.actions = actions;
        contract = Exact.type(l, "lq3.c4");
        service = Exact.type(l, "com.tencent.mm.plugin.messenger.foundation.h2");
        Class<?> store = Exact.type(l, "com.tencent.mm.storage.g9");
        row = Exact.type(l, "com.tencent.mm.storage.f9");
        Class<?> columns = Exact.type(l, "ln.d8");
        resolve = Exact.method(Exact.type(l, "fr0.j1"), true, Exact.type(l, "kr0.a"), "v", Class.class);
        storage = Exact.method(service, false, store, "Rj");
        lookup = Exact.method(store, false, row, "k4", String.class, long.class);
        direction = Exact.method(columns, false, int.class, "D0");
        serverId = Exact.method(columns, false, long.class, "I0");
        localId = Exact.method(columns, false, long.class, "getMsgId");
        peerOf = Exact.method(columns, false, String.class, "P0");
        typeOf = Exact.method(row, false, int.class, "getType");
        Class<?> proto = Exact.type(l, "le5.k4"), wireString = Exact.type(l, "le5.t26");
        from = field(proto, "e", wireString);
        to = field(proto, "f", wireString);
        protoId = field(proto, "r", long.class);
        protoType = field(proto, "g", int.class);
        decode = Exact.method(Exact.type(l, "yb1.j1"), true, String.class, "g", wireString);
        username = Exact.method(Exact.type(l, "c61.y1"), true, String.class, "u");
        Class<?> state = Exact.type(l, "yn.z"), click = Exact.type(l, "yn.d");
        normalClickHolder = field(state, "c", click);
        normalClick = field(click, "a", Intent.class);
        Class<?> item = Exact.type(l, "com.tencent.mm.booter.notification.NotificationItem");
        itemNotification = field(item, "f", Notification.class);
        itemId = field(item, "d", int.class);
        itemPeer = field(item, "h", String.class);
        itemServerId = field(item, "i", long.class);
    }

    static void install(ClassLoader loader, WatchActions actions) throws Exception {
        WatchSource source = new WatchSource(loader, actions);
        try {
            source.installHooks(loader);
            source.ready = true;
        } catch (Exception | LinkageError failure) {
            for (XC_MethodHook.Unhook hook : source.hooks) hook.unhook();
            throw failure;
        }
    }

    private void hook(Member m, XC_MethodHook callback) {
        hooks.add(XposedBridge.hookMethod(m, callback));
    }

    private void installHooks(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> e0 = Exact.type(loader, "com.tencent.mm.booter.notification.e0");
        Method normal = Exact.method(Exact.type(loader, "com.tencent.mm.booter.notification.m0"),
                false, void.class, "a", row, long.class, boolean.class, boolean.class, String.class,
                int.class, String.class, String.class, Intent.class, boolean.class);
        Method light = Exact.method(e0, false, void.class, "f", long.class, String.class,
                String.class, String.class, String.class, Map.class, protoId.getDeclaringClass());
        Method observe = Exact.method(Exact.type(loader, "un.w"), true, void.class, "g", Intent.class, String.class);
        Method publish = Exact.method(e0, false, int.class, "a", itemNotification.getDeclaringClass(),
                normalClickHolder.getDeclaringClass());

        hook(normal, scope(false));
        hook(light, scope(true));
        hook(observe, new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                Frame f = frame.get();
                if (f == null || !f.light || !"pureIntent".equals(p.args[1])) return;
                Intent seen = (Intent) p.args[0];
                if (f.lightClick != null && f.lightClick != seen) f.ambiguousClick = true;
                f.lightClick = seen;
            }
        });
        hook(publish, new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                if (!ready) return;
                Frame f = frame.get();
                if (f == null) { WatchDiag.note("source_no_frame"); return; }
                f.published = null;
                try { bindItem(f, p.args[0], p.args[1]); }
                catch (Exception | LinkageError ignored) { WatchDiag.note("source_item_unavailable"); }
            }
            @Override protected void afterHookedMethod(MethodHookParam p) {
                Frame f = frame.get();
                if (f != null) f.published = null;
            }
        });
        hook(NotificationManager.class.getDeclaredMethod("notify", String.class, int.class, Notification.class),
                new XC_MethodHook() {
                    @Override protected void beforeHookedMethod(MethodHookParam p) {
                        if (!ready) return;
                        String tag = (String) p.args[0];
                        int slot = (int) p.args[1];
                        actions.invalidate(tag, slot);
                        Frame f = frame.get();
                        Notification n = (Notification) p.args[2];
                        if (n == null || f == null || f.published != n) {
                            WatchDiag.note("source_notify_unmatched");
                            return;
                        }
                        f.published = null;
                        try {
                            // The host can assign a slot after entering e0.a when item.d was -1.
                            if (slot == -1 || (f.originalSlot != -1 && f.originalSlot != slot) ||
                                    itemId.getInt(f.item) != slot || itemNotification.get(f.item) != n) {
                                WatchDiag.note("source_slot");
                                return;
                            }
                            Notification changed = actions.attach(n, tag, slot, f.peer, f.session);
                            if (changed != null) p.args[2] = changed;
                            WatchDiag.note(changed != null && changed != n ? "source_attached" : "source_action_skipped");
                        } catch (Exception | LinkageError ignored) {
                            actions.invalidate(tag, slot);
                            WatchDiag.note("source_attach_error");
                        }
                    }
                });
        hook(NotificationManager.class.getDeclaredMethod("cancel", String.class, int.class), new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                if (ready) actions.invalidate((String) p.args[0], (int) p.args[1]);
            }
        });
        hook(NotificationManager.class.getDeclaredMethod("cancelAll"), new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) { if (ready) actions.clear(); }
        });
    }

    private XC_MethodHook scope(boolean light) {
        return new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                p.setObjectExtra(PREVIOUS, frame.get());
                frame.remove();
                if (!ready) return;
                WatchDiag.note(light ? "source_light" : "source_normal");
                try {
                    Frame f = authenticate(p.args, light);
                    if (f != null) frame.set(f);
                } catch (Exception | LinkageError ignored) { WatchDiag.note("source_auth_error"); }
            }
            @Override protected void afterHookedMethod(MethodHookParam p) {
                Frame previous = (Frame) p.getObjectExtra(PREVIOUS);
                if (previous == null) frame.remove();
                else frame.set(previous);
            }
        };
    }

    private Frame authenticate(Object[] args, boolean light) throws Exception {
        Object entity = args[light ? 6 : 0];
        String peer = (String) args[light ? 1 : 6];
        long id = (long) args[light ? 0 : 1];
        if (peer == null || id <= 0 || entity == null) return reject("source_event");
        if (light) {
            if (protoType.getInt(entity) != 1 || protoId.getLong(entity) != id) return reject("source_event");
        } else if (!row.isInstance(entity) || !Integer.valueOf(1).equals(args[5]) || !Boolean.FALSE.equals(args[9])) {
            return reject("source_event");
        }
        Object session = actions.session(peer);
        if (session == null) return reject("source_session");
        if (light) {
            String owner = (String) username.invoke(null);
            if (owner == null || owner.isEmpty() || owner.equals(peer) ||
                    !peer.equals(decode.invoke(null, from.get(entity))) ||
                    !owner.equals(decode.invoke(null, to.get(entity)))) return reject("source_envelope");
        }
        Object foundation = resolve.invoke(null, contract);
        Object current = service.isInstance(foundation) ? lookup.invoke(storage.invoke(foundation), peer, id) : null;
        if (!row.isInstance(current) || !matches(current, peer, id)) return reject("source_row");
        if (!light && (!matches(entity, peer, id) || !localId.invoke(current).equals(localId.invoke(entity))))
            return reject("source_row");
        if (actions.session(peer) != session) return reject("source_session");
        return new Frame(peer, id, session, light);
    }

    private static Frame reject(String code) { WatchDiag.note(code); return null; }

    private boolean matches(Object message, String peer, long id) throws ReflectiveOperationException {
        return (int) typeOf.invoke(message) == 1 && Incoming.matches(peer, id, (String) peerOf.invoke(message),
                (long) serverId.invoke(message), (long) localId.invoke(message), (int) direction.invoke(message));
    }

    private void bindItem(Frame f, Object item, Object state) throws Exception {
        if (item == null || f.id != itemServerId.getLong(item) || !f.peer.equals(itemPeer.get(item))) {
            WatchDiag.note("source_item");
            return;
        }
        Intent click = f.light ? f.lightClick : (Intent) normalClick.get(normalClickHolder.get(state));
        String failure = f.ambiguousClick ? "source_click_ambiguous" : clickFailure(click, f);
        if (failure != null) { WatchDiag.note(failure); return; }
        Notification n = (Notification) itemNotification.get(item);
        PendingIntent pi = n == null ? null : n.contentIntent;
        if (pi == null || !pi.isActivity() || pi.getCreatorUid() != Process.myUid() ||
                !Target.PKG.equals(pi.getCreatorPackage()) ||
                (n.flags & (Notification.FLAG_GROUP_SUMMARY | Notification.FLAG_LOCAL_ONLY)) != 0) {
            WatchDiag.note("source_item");
            return;
        }
        f.originalSlot = itemId.getInt(item);
        f.item = item;
        f.published = n;
    }

    /** A null reason means all fields matched. Codes are fixed and never include peer or intent data. */
    private static String clickFailure(Intent click, Frame f) {
        if (click == null) return "source_click_absent";
        ComponentName component = click.getComponent();
        if (component == null || !Target.PKG.equals(component.getPackageName())) return "source_click_component";
        String target = component.getClassName();
        boolean normalChat = !f.light && ("com.tencent.mm.ui.chatting.ChattingUI".equals(target)
                || "com.tencent.mm.ui.chatting.variants.ChattingMainUI".equals(target));
        if (!"com.tencent.mm.ui.LauncherUI".equals(target) && !normalChat) return "source_click_component";
        if (!f.peer.equals(click.getStringExtra("Main_User"))) return "source_click_peer";
        if (click.getIntExtra("talkerCount", -1) != 1) return "source_click_count";
        if (click.getBooleanExtra("Intro_Is_Muti_Talker", true)) return "source_click_multi";
        if (!"new_msg_nofification".equals(click.getStringExtra("nofification_type"))) return "source_click_kind";
        if (f.light) {
            if (click.getIntExtra("MainUI_User_Last_Msg_Type", -1) != 1) return "source_click_type";
            if (click.getBooleanExtra("MainUI_FromFinderNotification", true)) return "source_click_finder";
        } else {
            if (!f.peer.equals(click.getStringExtra("Chat_User"))) return "source_click_chat";
            if (click.getLongExtra("notification_msg_id", -1) != f.id) return "source_click_id";
        }
        return null;
    }
}
