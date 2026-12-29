package com.opsdesk.notifications.ws;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class SessionRegistryTest {

    private static final UUID ANN = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final UUID BEN = UUID.fromString("00000000-0000-4000-8000-000000000002");

    @Test
    void connectionsAreTrackedPerUser() {
        SessionRegistry<String> registry = new SessionRegistry<>(3);
        assertTrue(registry.add(ANN, "a1", "conn-a1"));
        assertTrue(registry.add(ANN, "a2", "conn-a2"));
        assertTrue(registry.add(BEN, "b1", "conn-b1"));

        assertEquals(2, registry.connectedUsers());
        assertEquals(3, registry.connectedSessions());
        assertEquals(2, registry.sessionsOf(ANN).size());
        assertEquals(List.of("conn-b1"), registry.sessionsOf(BEN));
        assertEquals(List.of(), registry.sessionsOf(UUID.randomUUID()));
    }

    @Test
    void aUserCannotHoldMoreThanTheLimit() {
        SessionRegistry<String> registry = new SessionRegistry<>(2);
        assertTrue(registry.add(ANN, "1", "c1"));
        assertTrue(registry.add(ANN, "2", "c2"));
        assertFalse(registry.add(ANN, "3", "c3"));
        assertEquals(2, registry.sessionsOf(ANN).size());
        assertTrue(registry.add(BEN, "1", "other user is not affected"));

        registry.remove(ANN, "1");
        assertTrue(registry.add(ANN, "3", "c3"), "a freed place can be used again");
    }

    @Test
    void addingTheSameSessionAgainReplacesItAndDoesNotUseUpAPlace() {
        SessionRegistry<String> registry = new SessionRegistry<>(1);
        assertTrue(registry.add(ANN, "1", "first"));
        assertTrue(registry.add(ANN, "1", "second"));
        assertEquals(List.of("second"), registry.sessionsOf(ANN));
    }

    @Test
    void removingReturnsTheConnectionAndForgetsUsersWithoutConnections() {
        SessionRegistry<String> registry = new SessionRegistry<>(3);
        registry.add(ANN, "1", "c1");
        assertEquals("c1", registry.remove(ANN, "1").orElseThrow());
        assertTrue(registry.remove(ANN, "1").isEmpty(), "removing twice is harmless");
        assertTrue(registry.remove(BEN, "x").isEmpty());
        assertEquals(0, registry.connectedUsers());
        assertEquals(0, registry.connectedSessions());
    }

    @Test
    void aSnapshotIsACopy() {
        SessionRegistry<String> registry = new SessionRegistry<>(3);
        registry.add(ANN, "1", "c1");
        Map<UUID, Map<String, String>> snapshot = registry.snapshot();
        registry.add(ANN, "2", "c2");
        registry.remove(ANN, "1");
        assertEquals(Map.of(ANN, Map.of("1", "c1")), snapshot);
        assertEquals(1, registry.sessionsOf(ANN).size());
    }

    @Test
    void theLimitHoldsWhenManyThreadsConnectAtOnce() throws Exception {
        SessionRegistry<String> registry = new SessionRegistry<>(10);
        int threads = 60;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger accepted = new AtomicInteger();
        List<Thread> all = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            String id = "s" + i;
            Thread thread = new Thread(() -> {
                ready.countDown();
                try {
                    go.await();
                } catch (InterruptedException e) {
                    return;
                }
                if (registry.add(ANN, id, id)) {
                    accepted.incrementAndGet();
                }
            });
            all.add(thread);
            thread.start();
        }
        ready.await();
        go.countDown();
        for (Thread thread : all) {
            thread.join();
        }
        assertEquals(10, accepted.get());
        assertEquals(10, registry.sessionsOf(ANN).size());
    }

    @Test
    void theLimitMustBePositive() {
        assertThrows(IllegalArgumentException.class, () -> new SessionRegistry<String>(0));
    }
}
