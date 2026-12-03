package dev.local.wechatlite;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** Whitelisted stage names only. No recipient, text, token, exception or notification dump. */
final class WatchDiag {
    private static final Set<String> KNOWN = Set.of(
            "action_added", "action_preexisting", "action_wear_or_session_changed",
            "host_account_unavailable", "host_contact_ineligible", "host_contact_missing",
            "host_peer_format", "host_peer_not_personal", "host_peer_self",
            "host_roster_unavailable", "host_session_changed", "reply_dispatch_error",
            "source_action_skipped", "source_attach_error", "source_attached",
            "source_auth_error", "source_click_absent", "source_click_ambiguous",
            "source_click_chat", "source_click_component", "source_click_count",
            "source_click_finder", "source_click_id", "source_click_kind",
            "source_click_multi", "source_click_peer", "source_click_type",
            "source_envelope", "source_event", "source_item",
            "source_item_unavailable", "source_light", "source_no_frame",
            "source_normal", "source_notify_unmatched", "source_row",
            "source_session", "source_slot");
    private static final Map<String, Long> lastSeen = new HashMap<>();
    private static Consumer<String> sink;

    static synchronized void start(Consumer<String> logger) { sink = logger; }

    static void note(String code) {
        Consumer<String> logger;
        synchronized (WatchDiag.class) {
            if (sink == null || !KNOWN.contains(code)) return;
            long now = System.nanoTime();
            Long last = lastSeen.get(code);
            if (last != null && now - last < 5_000_000_000L) return;
            lastSeen.put(code, now);
            logger = sink;
        }
        try { logger.accept("PixelReply: watch/" + code); }
        catch (RuntimeException | LinkageError ignored) { /* Diagnostics are optional. */ }
    }

    private WatchDiag() {}
}
