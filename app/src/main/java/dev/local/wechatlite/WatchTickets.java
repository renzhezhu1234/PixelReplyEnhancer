package dev.local.wechatlite;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.function.LongSupplier;

/** Process-local authorizations for a single explicit notification reply. */
final class WatchTickets {
    static final long TTL_MILLIS = 10 * 60 * 1000L;
    static final int CAPACITY = 64;

    static final class Ticket {
        final String token;
        final String tag;
        final int id;
        final Object session;
        final String peer;
        private final long issued;
        private Object operation;

        private Ticket(String token, String tag, int id, Object session, String peer, long issued) {
            this.token = token;
            this.tag = tag;
            this.id = id;
            this.session = session;
            this.peer = peer;
            this.issued = issued;
        }
    }

    private final LinkedHashMap<String, Ticket> byToken = new LinkedHashMap<>();
    private final LongSupplier elapsedMillis;
    private final SecureRandom random = new SecureRandom();

    WatchTickets(LongSupplier elapsedMillis) {
        this.elapsedMillis = Objects.requireNonNull(elapsedMillis);
    }

    /** A repost in the same Android (tag, id) slot supersedes its previous action. */
    synchronized Ticket issue(String tag, int id, Object session, String peer) {
        invalidate(tag, id);
        if (session == null || peer == null || peer.isEmpty()) return null;

        long now = elapsedMillis.getAsLong();
        prune(now);
        if (byToken.size() == CAPACITY) {
            Iterator<Ticket> oldest = byToken.values().iterator();
            oldest.next();
            oldest.remove();
        }
        byte[] bytes = new byte[24];
        String token;
        do {
            random.nextBytes(bytes);
            token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        } while (byToken.containsKey(token));
        Ticket ticket = new Ticket(token, tag, id, session, peer, now);
        byToken.put(token, ticket);
        return ticket;
    }

    synchronized Ticket peek(String token) {
        if (token == null || token.length() != 32) return null;
        prune(elapsedMillis.getAsLong());
        return byToken.get(token);
    }

    synchronized boolean bindOperation(Ticket ticket, Object operation) {
        if (ticket == null || operation == null || peek(ticket.token) != ticket
                || ticket.operation != null) return false;
        ticket.operation = operation;
        return true;
    }

    /** PendingIntent.equals compares the underlying system operation across parcels. */
    synchronized boolean matchesOperation(Ticket ticket, Object observed) {
        return ticket != null && observed != null && peek(ticket.token) == ticket
                && observed.equals(ticket.operation);
    }

    /**
     * The caller checks that the active OS notification carries this exact action/nonce.
     * If the slot changed during that check, the old Ticket is no longer in this map.
     * Retire the action before invoking the host, even if dispatch later fails.
     */
    synchronized boolean consume(Ticket ticket, Object currentSession, boolean exactActionActive) {
        if (ticket == null || peek(ticket.token) != ticket) return false;
        byToken.remove(ticket.token);
        return exactActionActive && ticket.session == currentSession;
    }

    synchronized void invalidate(String tag, int id) {
        byToken.values().removeIf(ticket -> ticket.id == id && Objects.equals(ticket.tag, tag));
    }

    synchronized void clear() {
        byToken.clear();
    }

    private void prune(long now) {
        byToken.values().removeIf(ticket ->
                now < ticket.issued || now - ticket.issued >= TTL_MILLIS);
    }
}
