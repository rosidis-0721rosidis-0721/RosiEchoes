package cn.rosidis.echoes;

import java.util.*;
import java.util.random.RandomGenerator;

/**
 * At most one activity per player and one trial per cleared site, including across region threads.
 */
final class Sessions {
    record Ticket(UUID user, String site, UUID session) {}

    private final Map<UUID, Ticket> users = new HashMap<>();
    private final Map<String, Ticket> sites = new HashMap<>();

    synchronized Ticket begin(UUID user, String site) {
        if (users.containsKey(user) || (site != null && sites.containsKey(site))) return null;
        var ticket = new Ticket(user, site, UUID.randomUUID());
        if (site != null) sites.put(site, ticket);
        users.put(user, ticket);
        return ticket;
    }

    synchronized Ticket active(UUID user) {
        return users.get(user);
    }

    synchronized boolean finish(Ticket ticket) {
        if (ticket == null || !users.remove(ticket.user, ticket)) return false;
        if (ticket.site != null) sites.remove(ticket.site, ticket);
        return true;
    }

    synchronized void clear() {
        users.clear();
        sites.clear();
    }

    record Site(String id, int x, int y, int z, int radius) {
        static Site parse(Map<String, String> data, UUID world) {
            if (!"CLEARED".equals(data.get("phase")) || !world.toString().equals(data.get("world")))
                return null;
            try {
                var xyz = data.getOrDefault("center", "").split(" ");
                String id = data.get("site");
                if (xyz.length != 3
                        || id == null
                        || !id.matches("[0-9a-zA-Z_:-]{1,144}")
                        || Long.parseLong(data.getOrDefault("wins", "0")) < 1) return null;
                int radius = Integer.parseInt(data.get("radius"));
                if (radius < 3 || radius > 512) return null;
                return new Site(
                        id,
                        Integer.parseInt(xyz[0]),
                        Integer.parseInt(xyz[1]),
                        Integer.parseInt(xyz[2]),
                        radius);
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
    }

    // Crossing, reverse order and paired decoys are distinct variations of the same route.
    static int[] route(int variant, RandomGenerator rng) {
        int[] points = {0, 1, 2, 3};
        for (int i = 3; i > 0; i--) {
            int j = rng.nextInt(i + 1);
            int hold = points[j];
            points[j] = points[i];
            points[i] = hold;
        }
        return switch (variant) {
            case 0 -> new int[] {points[0], points[1], points[2], points[3]};
            case 1 ->
                    new int[] {
                        points[0], points[1], points[2], points[3], points[2], points[1], points[0]
                    };
            case 2 -> new int[] {points[0], points[2], points[1], points[3], points[0], points[1]};
            default -> throw new IllegalArgumentException("Unknown route");
        };
    }
}
