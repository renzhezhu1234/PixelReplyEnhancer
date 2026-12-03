package dev.local.wechatlite;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Bundle;
import android.os.Process;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/** Android direct reply. Routing state stays in the originating target process. */
final class WatchActions {
    private static final String ACTION = "dev.local.wechatlite.MANUAL_TEXT_REPLY";
    private static final String SCHEME = "wechatlite-reply";
    private static final String INPUT = "dev.local.wechatlite.input";
    private static final String STAMP = "dev.local.wechatlite.ticket";
    private static final String WEAR = "android.wearable.EXTENSIONS";
    private final Context app;
    private final WatchHost host;
    private final WatchTickets tickets = new WatchTickets(SystemClock::elapsedRealtime);
    private final NotificationManager manager;
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent received) {
            try { handle(received); }
            catch (Exception | LinkageError ignored) { WatchDiag.note("reply_dispatch_error"); }
        }
    };

    WatchActions(Context app, WatchHost host) {
        this.app = app;
        this.host = host;
        this.manager = app.getSystemService(NotificationManager.class);
    }

    void start() {
        IntentFilter filter = new IntentFilter(ACTION);
        filter.addDataScheme(SCHEME);
        app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
    }

    void stop() {
        tickets.clear();
        app.unregisterReceiver(receiver);
    }

    Object session(String peer) throws Exception { return host.session(peer); }
    void invalidate(String tag, int id) { tickets.invalidate(tag, id); }
    void clear() { tickets.clear(); }

    Notification attach(Notification n, String tag, int id, String peer, Object boundSession) throws Exception {
        if (n == null || boundSession == null || (n.flags & (Notification.FLAG_GROUP_SUMMARY
                | Notification.FLAG_LOCAL_ONLY | Notification.FLAG_FOREGROUND_SERVICE)) != 0) return n;
        if (hasReply(n.actions == null ? List.of() : Arrays.asList(n.actions))) {
            WatchDiag.note("action_preexisting");
            return n;
        }
        List<Notification.Action> wearActions = new Notification.WearableExtender(n).getActions();
        if (hasReply(wearActions) || session(peer) != boundSession) {
            WatchDiag.note("action_wear_or_session_changed");
            return n;
        }

        WatchTickets.Ticket ticket = tickets.issue(tag, id, boundSession, peer);
        if (ticket == null) return n;
        Intent target = new Intent(ACTION, new Uri.Builder().scheme(SCHEME)
                .authority("manual").appendPath(ticket.token).build())
                .setPackage(app.getPackageName()).addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY);
        // RemoteInput requires mutability. The already populated package/action/URI fix
        // the destination and one-time ticket. No recipient or account comes from extras.
        PendingIntent pi = PendingIntent.getBroadcast(app, 0, target,
                PendingIntent.FLAG_ONE_SHOT | PendingIntent.FLAG_MUTABLE);
        if (!tickets.bindOperation(ticket, pi)) return n;
        Bundle marker = new Bundle();
        marker.putString(STAMP, ticket.token);
        Notification.Action action = new Notification.Action.Builder(
                android.graphics.drawable.Icon.createWithResource("android", android.R.drawable.ic_menu_send),
                "回复", pi).setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY)
                .setAllowGeneratedReplies(false)
                .addRemoteInput(new RemoteInput.Builder(INPUT).setLabel("输入回复")
                        .setAllowFreeFormInput(true).build()).addExtras(marker).build();

        Notification copy = n.clone();
        int count = copy.actions == null ? 0 : copy.actions.length;
        copy.actions = copy.actions == null ? new Notification.Action[1]
                : Arrays.copyOf(copy.actions, count + 1);
        copy.actions[count] = action;
        if (!wearActions.isEmpty()) {
            // Wear uses its own list when present. Preserve all prior actions and hints.
            Bundle old = n.extras.getBundle(WEAR);
            Bundle wear = new Bundle(Objects.requireNonNull(old));
            ArrayList<Notification.Action> updated = new ArrayList<>(wearActions);
            updated.add(action);
            wear.putParcelableArrayList("actions", updated);
            copy.extras.putBundle(WEAR, wear);
        }
        WatchDiag.note("action_added");
        return copy;
    }

    private static boolean hasReply(List<Notification.Action> actions) {
        for (Notification.Action a : actions) {
            if (a == null || a.getSemanticAction() == Notification.Action.SEMANTIC_ACTION_REPLY
                    || (a.getRemoteInputs() != null && a.getRemoteInputs().length != 0)) return true;
        }
        return false;
    }

    private void handle(Intent received) throws Exception {
        if (!ACTION.equals(received.getAction()) || !app.getPackageName().equals(received.getPackage())) return;
        Uri uri = received.getData();
        if (uri == null || !SCHEME.equals(uri.getScheme()) || !"manual".equals(uri.getAuthority())
                || uri.getPathSegments().size() != 1) return;
        WatchTickets.Ticket ticket = tickets.peek(uri.getLastPathSegment());
        if (ticket == null) return;

        Bundle result = RemoteInput.getResultsFromIntent(received);
        if (result == null || RemoteInput.getResultsSource(received) != RemoteInput.SOURCE_FREE_FORM_INPUT) return;
        CharSequence submitted = result.getCharSequence(INPUT);
        if (submitted == null || submitted.length() > 2048) return;
        String text = submitted.toString();
        if (text.trim().isEmpty()) return;

        Object current = session(ticket.peer);
        if (tickets.consume(ticket, current, active(ticket))) {
            // Even if the host throws after accepting the scene, the ticket is spent.
            host.sendOnce(current, ticket.peer, text);
        }
    }

    private boolean active(WatchTickets.Ticket t) {
        for (StatusBarNotification posted : manager.getActiveNotifications()) {
            if (!app.getPackageName().equals(posted.getPackageName())
                    || !Process.myUserHandle().equals(posted.getUser())
                    || posted.getId() != t.id || !Objects.equals(t.tag, posted.getTag())) continue;
            Notification.Action[] actions = posted.getNotification().actions;
            if (actions == null) return false;
            int matches = 0;
            for (Notification.Action a : actions) {
                if (a != null && a.actionIntent != null && a.actionIntent.getCreatorUid() == Process.myUid()
                        && tickets.matchesOperation(t, a.actionIntent)
                        && a.getSemanticAction() == Notification.Action.SEMANTIC_ACTION_REPLY
                        && t.token.equals(a.getExtras().getString(STAMP))) matches++;
            }
            return matches == 1;
        }
        return false;
    }
}


