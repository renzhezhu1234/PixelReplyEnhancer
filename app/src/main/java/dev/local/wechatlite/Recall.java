package dev.local.wechatlite;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import java.lang.reflect.Method;

final class Recall {
    static void install(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> consumer = Exact.type(loader, "c61.t");
        Class<?> envelope = Exact.type(loader, "com.tencent.mm.modelbase.p0");
        Class<?> contract = Exact.type(loader, "lq3.c4");
        Class<?> service = Exact.type(loader, "com.tencent.mm.plugin.messenger.foundation.h2");
        Class<?> store = Exact.type(loader, "com.tencent.mm.storage.g9");
        Class<?> row = Exact.type(loader, "com.tencent.mm.storage.f9");
        Class<?> fields = Exact.type(loader, "ln.d8");
        Method receive = Exact.method(consumer, false, void.class, "c",
                String.class, long.class, envelope, String.class, String.class, String.class);
        Method resolve = Exact.method(Exact.type(loader, "fr0.j1"), true,
                Exact.type(loader, "kr0.a"), "v", Class.class);
        Method getStore = Exact.method(service, false, store, "Rj");
        Method lookup = Exact.method(store, false, row, "k4", String.class, long.class);
        Method direction = Exact.method(fields, false, int.class, "D0");
        Method serverId = Exact.method(fields, false, long.class, "I0");
        Method localId = Exact.method(fields, false, long.class, "getMsgId");
        Method talker = Exact.method(fields, false, String.class, "P0");
        XposedBridge.hookMethod(receive, new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam call) {
                try {
                    String peer = (String) call.args[0];
                    long id = (long) call.args[1];
                    if (peer == null || peer.isEmpty() || id <= 0 || call.args[2] == null) return;
                    Object host = resolve.invoke(null, contract);
                    if (!service.isInstance(host)) return;
                    Object original = lookup.invoke(getStore.invoke(host), peer, id);
                    if (row.isInstance(original) && Incoming.matches(peer, id,
                            (String) talker.invoke(original), (long) serverId.invoke(original),
                            (long) localId.invoke(original), (int) direction.invoke(original))) {
                        call.setResult(null);
                    }
                } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                    // Keep the host's original behavior if the row or account service is unavailable.
                }
            }
        });
    }
    private Recall() {}
}
