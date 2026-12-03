package dev.local.wechatlite;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public final class WatchTicketsCheck {
    private static int checks;

    public static void main(String[] args) throws Exception {
        AtomicLong clock = new AtomicLong(200);
        WatchTickets store = new WatchTickets(clock::get);
        Object account = new String("test-session");
        WatchTickets.Ticket first = store.issue(null, 5, account, "A");
        check(first.token.matches("[A-Za-z0-9_-]{32}"));
        check(store.peek(first.token) == first);
        String op = new String("mock-operation");
        check(store.bindOperation(first,op));
        check(!store.bindOperation(first,new Object()));
        check(store.matchesOperation(first,new String("mock-operation")));
        check(!store.matchesOperation(first,"different-operation"));
        WatchTickets.Ticket second = store.issue(null, 5, account, "B");
        check(!second.token.equals(first.token));
        check(!store.consume(first, account, true)); // Update between OS snapshot and consumption.
        check(!store.matchesOperation(first,op));
        check(store.peek(second.token) == second);
        check(!store.consume(second, new String("test-session"), true)); // Equal label, distinct login.
        check(!store.consume(second, account, true));

        WatchTickets.Ticket nullTag = store.issue(null, 5, account, "A");
        WatchTickets.Ticket emptyTag = store.issue("", 5, account, "B");
        WatchTickets.Ticket collisionA = store.issue("Aa", 5, account, "C");
        WatchTickets.Ticket collisionB = store.issue("BB", 5, account, "D");
        store.invalidate("Aa", 5);
        check(store.peek(nullTag.token) == nullTag && store.peek(emptyTag.token) == emptyTag);
        check(store.peek(collisionA.token) == null && store.peek(collisionB.token) == collisionB);
        check(!store.consume(emptyTag, account, false)); // Canceled action, even if session is current.
        check(!store.consume(emptyTag, account, true));
        check(store.issue(null, 5, null, "A") == null && store.peek(nullTag.token) == null);
        check(store.issue(null, 99, account, "") == null);
        check(store.peek(null) == null && store.peek("not-a-token") == null);

        WatchTickets.Ticket timed = store.issue(null, 1, account, "A");
        clock.addAndGet(WatchTickets.TTL_MILLIS - 1);
        check(store.peek(timed.token) == timed);
        clock.incrementAndGet();
        check(!store.consume(timed, account, true));
        WatchTickets.Ticket rollback = store.issue(null, 1, account, "A");
        clock.decrementAndGet();
        check(!store.consume(rollback, account, true));
        store.clear();
        WatchTickets.Ticket eldest = store.issue(null, -1, account, "A");
        for (int i = 0; i < WatchTickets.CAPACITY; i++) store.issue(null, i, account, "B");
        check(store.peek(eldest.token) == null);
        WatchTickets.Ticket restart = store.issue(null, 1, account, "C");
        check(new WatchTickets(clock::get).peek(restart.token) == null);
        store.clear();
        check(store.peek(restart.token) == null);

        WatchTickets.Ticket concurrent = store.issue(null, 1, account, "same");
        int count = 16;
        CountDownLatch ready = new CountDownLatch(count), start = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger();
        Thread[] workers = new Thread[count];
        for (int i = 0; i < count; i++) {
            workers[i] = new Thread(() -> {
                ready.countDown();
                try { start.await(); } catch (InterruptedException e) { throw new AssertionError(e); }
                if (store.consume(concurrent, account, true)) successes.incrementAndGet();
            });
            workers[i].start();
        }
        ready.await(); start.countDown();
        for (Thread worker : workers) worker.join();
        check(successes.get() == 1);
        check(store.peek(concurrent.token) == null);
        System.out.println("PASS: " + checks + " watch ticket checks");
    }

    private static void check(boolean value) {
        if (!value) throw new AssertionError("check " + (checks + 1));
        checks++;
    }
}
