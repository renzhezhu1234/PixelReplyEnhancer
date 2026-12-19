package dev.local.wechatlite;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.regex.Pattern;

/** Play 3202 and 3204 share this adapter. Resolve every member before installing the reply action. */
final class WatchHost {
    private static final Pattern PERSON = Pattern.compile("[A-Za-z][A-Za-z0-9_-]{0,68}");
    private final Method ready, account, userToken, ownerName, queue, service;
    private final Method messages, contacts, findContact, personalPeer, submit;
    private final Field loginLock, uinHolder, uinValue, localId;
    private final Field name, flags, deleted, verified, openIm;
    private final Class<?> foundationApi, foundation;
    private final Constructor<?> scene;
    private Session cached;

    static WatchHost resolve(ClassLoader loader) throws ReflectiveOperationException {
        return new WatchHost(loader);
    }

    private WatchHost(ClassLoader l) throws ReflectiveOperationException {
        Class<?> core = Exact.type(l, "fr0.j1");
        Class<?> accountType = Exact.type(l, "fr0.f");
        Class<?> holder = Exact.type(l, "fr0.l");
        Class<?> uin = Exact.type(l, "sl.w");
        Class<?> queueType = Exact.type(l, "com.tencent.mm.modelbase.s1");
        Class<?> baseScene = Exact.type(l, "com.tencent.mm.modelbase.n1");
        Class<?> textScene = Exact.type(l, "w71.s0");
        Class<?> contactStore = Exact.type(l, "com.tencent.mm.storage.k4");
        Class<?> contact = Exact.type(l, "com.tencent.mm.storage.z3");
        Class<?> row = Exact.type(l, "ln.f2");
        foundationApi = Exact.type(l, "lq3.c4");
        foundation = Exact.type(l, "com.tencent.mm.plugin.messenger.foundation.h2");
        if (!row.isAssignableFrom(contact) || !baseScene.isAssignableFrom(textScene))
            throw new NoSuchMethodException("profile hierarchy");
        ready = Exact.method(core, true, boolean.class, "a");
        account = Exact.method(core, true, accountType, "b");
        ownerName = Exact.method(Exact.type(l, "c61.y1"), true, String.class, "u");
        loginLock = field(accountType, false, byte[].class, "c");
        uinHolder = field(accountType, true, holder, "v");
        userToken = Exact.method(holder, true, uin, "a", holder);
        uinValue = field(uin, false, long.class, "d");
        queue = Exact.method(core, true, queueType, "e");
        service = Exact.method(core, true, Exact.type(l,"kr0.a"), "v", Class.class);
        messages = Exact.method(foundation, false, Exact.type(l, "com.tencent.mm.storage.g9"), "Rj");
        contacts = Exact.method(foundation, false, contactStore, "Ij");
        findContact = Exact.method(contactStore, false, contact, "v", String.class);
        personalPeer = Exact.method(contact, true, boolean.class, "Z4", String.class);
        name = field(row, false, String.class, "field_username");
        flags = field(row, false, int.class, "field_type");
        deleted = field(row, false, int.class, "field_deleteFlag");
        verified = field(row, false, int.class, "field_verifyFlag");

        openIm = field(row, false, String.class, "field_openImAppid");
        scene = textScene.getDeclaredConstructor(String.class, String.class, int.class,
                int.class, Object.class, String.class);
        scene.setAccessible(true);
        localId = field(textScene, false, long.class, "f");
        submit = Exact.method(queueType, false, boolean.class, "g", baseScene);
    }

    private static Field field(Class<?> owner, boolean isStatic, Class<?> type, String name)
            throws ReflectiveOperationException {
        Field value = owner.getDeclaredField(name);
        if (value.getType() != type || Modifier.isStatic(value.getModifiers()) != isStatic)
            throw new NoSuchFieldException(name);
        value.setAccessible(true);
        return value;
    }

    private static boolean excluded(String code) {
        WatchDiag.note(code);
        return false;
    }

    // IDs are host-supplied canonical names. Neither pattern nor display name determines the target.
    private static boolean validNamespace(String peer) {
        return peer != null && PERSON.matcher(peer).matches() && !peer.startsWith("gh_")
                && !peer.startsWith("wxid_wi_") && !peer.startsWith("phacct_");
    }

    private boolean ordinaryContact(Object store, String peer) throws ReflectiveOperationException {
        if (!(boolean) personalPeer.invoke(null, peer)) return excluded("host_peer_not_personal");
        Object row = findContact.invoke(store, peer);
        if (row == null || !peer.equals(name.get(row))) return excluded("host_contact_missing");
        String external = (String) openIm.get(row);
        int type = flags.getInt(row);
        // Matches the host's ordinary contact-list filters (k4.t), including non-business verify bits.
        boolean member = (type & 1) != 0 && (type & (8 | 32)) == 0 && deleted.getInt(row) == 0
                && (verified.getInt(row) & 8) == 0 && (external == null || external.isEmpty());
        return member || excluded("host_contact_ineligible");
    }

    Object session(String peer) throws ReflectiveOperationException {
        if (!validNamespace(peer)) {
            WatchDiag.note("host_peer_format");
            return null;
        }
        if (!(boolean) ready.invoke(null)) return unavailable();
        Object active = account.invoke(null);
        if (active == null) return unavailable();
        synchronized (loginLock.get(active)) {
            return checked(active, peer);
        }
    }

    private Session unavailable() {
        WatchDiag.note("host_account_unavailable");
        return null;
    }

    private Session checked(Object active, String peer) throws ReflectiveOperationException {
        if (!(boolean) ready.invoke(null) || account.invoke(null) != active) return unavailable();
        Object epoch = userToken.invoke(null, uinHolder.get(null));
        if (epoch == null || uinValue.getLong(epoch) == 0) return unavailable();
        String owner = (String) ownerName.invoke(null);
        if (owner == null || owner.isEmpty()) return unavailable();
        if (peer.equals(owner)) {
            WatchDiag.note("host_peer_self");
            return null;
        }
        Object host = service.invoke(null, foundationApi);
        if (!foundation.isInstance(host)) return unavailable();
        Object store = messages.invoke(host), transport = queue.invoke(null), roster = contacts.invoke(host);
        if (store == null || transport == null || roster == null) {
            WatchDiag.note("host_roster_unavailable");
            return null;
        }
        if (!ordinaryContact(roster, peer)) return null;
        if (!(boolean) ready.invoke(null) || userToken.invoke(null, uinHolder.get(null)) != epoch) {
            WatchDiag.note("host_session_changed");
            return null;
        }
        synchronized (this) {
            if (cached == null || cached.account != active || cached.epoch != epoch || cached.store != store ||
                    cached.queue != transport || !owner.equals(cached.owner)) {
                cached = new Session(active, epoch, store, transport, owner);
            }
            return cached;
        }
    }

    /** The caller consumes the one-shot ticket before calling, even when submission fails. */
    void sendOnce(Object boundSession, String peer, String text) throws ReflectiveOperationException {
        if (!(boundSession instanceof Session) || !validNamespace(peer)
                || text == null || text.trim().isEmpty() || text.length() > 2048) return;
        Session bound = (Session) boundSession;
        // loginUin holds this host monitor while replacing the UIN and switching storage.
        synchronized (loginLock.get(bound.account)) {
            if (checked(bound.account, peer) != bound) {
                WatchDiag.note("host_session_changed");
                return;
            }
            // Construction inserts the outgoing row. No fallback, no reconstruction, no retry.
            Object pending = scene.newInstance(peer, text, 1, 0, null, "");
            if (localId.getLong(pending) <= 0 || !(boolean) ready.invoke(null)
                    || userToken.invoke(null, uinHolder.get(null)) != bound.epoch
                    || queue.invoke(null) != bound.queue) return;
            if (!Boolean.TRUE.equals(submit.invoke(bound.queue, pending)))
                throw new IllegalStateException("submission not accepted");
        }
    }

    private static final class Session {
        final Object account, epoch, store, queue;
        final String owner;
        Session(Object account, Object epoch, Object store, Object queue, String owner) {
            this.account = account;
            this.epoch = epoch;
            this.store = store;
            this.queue = queue;
            this.owner = owner;
        }
    }
}



