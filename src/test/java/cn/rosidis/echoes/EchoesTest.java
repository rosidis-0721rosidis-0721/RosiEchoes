package cn.rosidis.echoes;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.concurrent.*;

class EchoesTest {
    @Test
    void spendingDoesNotResetDailyLimit() {
        var first = Ledger.read(null, 1).award("site_a", 8, 16);
        assertSame(first, first.award("site_a", 8, 16));
        var after = first.pay(4).award("site_b", 16, 16);
        assertEquals(12, after.balance());
        assertEquals(16, after.earned());
        assertSame(after, after.award(null, 4, 16));
        assertEquals(after, Ledger.read(after.encode(), 1));
    }

    @Test
    void dailyRollAndClockRollback() {
        var old = Ledger.read(null, 40).award("abc", 8, 16);
        assertEquals(old, Ledger.read(old.encode(), 39));
        var fresh = Ledger.read(old.encode(), 41);
        assertEquals(8, fresh.balance());
        assertTrue(fresh.sites().isEmpty());
        assertEquals(16, fresh.award("abc", 8, 16).balance());
    }

    @Test
    void eventCapAndInvalidBalances() {
        var old = Ledger.read(null, 40).award(null, 4, 16).award(null, 4, 16);
        assertSame(old, old.award(null, 4, 16));
        assertThrows(IllegalArgumentException.class, () -> old.pay(9));
        assertThrows(IllegalArgumentException.class, () -> old.pay(-8));
        assertThrows(IllegalArgumentException.class, () -> Ledger.read("1/-1/5/0/0/", 41));
        assertThrows(IllegalArgumentException.class, () -> Ledger.read("2/5/5/0/0/", 41));
    }

    @Test
    void reservationRaceAndStaleCleanup() throws Exception {
        var state = new Sessions();
        var result = new ConcurrentLinkedQueue<Sessions.Ticket>();
        try (var pool = Executors.newFixedThreadPool(6)) {
            for (int i = 0; i < 200; i++)
                pool.submit(
                        () -> {
                            var t = state.begin(UUID.randomUUID(), "one");
                            if (t != null) result.add(t);
                        });
        }
        assertEquals(1, result.size());
        var winner = result.element();
        assertNull(state.begin(winner.user(), null));
        assertTrue(state.finish(winner));
        var again = state.begin(winner.user(), winner.site());
        assertNotNull(again);
        assertFalse(state.finish(winner));
        assertSame(again, state.active(winner.user()));
        assertNull(state.begin(UUID.randomUUID(), winner.site()));
        state.clear();
        assertNull(state.active(winner.user()));
    }

    @Test
    void siteRequiresCorrectWorldAndCompletion() {
        var world = UUID.randomUUID();
        var fields =
                new HashMap<>(
                        Map.of(
                                "site",
                                world + "_0_50_0",
                                "center",
                                "0 50 0",
                                "world",
                                world.toString(),
                                "phase",
                                "CLEARED",
                                "radius",
                                "20",
                                "wins",
                                "1"));
        assertNotNull(Sessions.Site.parse(fields, world));
        assertNull(Sessions.Site.parse(fields, UUID.randomUUID()));
        fields.put("phase", "ACTIVE");
        assertNull(Sessions.Site.parse(fields, world));
        fields.put("phase", "CLEARED");
        fields.put("wins", "0");
        assertNull(Sessions.Site.parse(fields, world));
    }

    @Test
    void distinctStepTargets() {
        for (int variant = 0; variant < 3; variant++)
            for (int n = 0; n < 100; n++) {
                int[] route = Sessions.route(variant, new Random(n));
                assertEquals(4, Arrays.stream(route).distinct().count());
                for (int i = 1; i < route.length; i++) assertNotEquals(route[i - 1], route[i]);
            }
    }
}
