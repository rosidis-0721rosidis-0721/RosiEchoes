package cn.rosidis.echoes;

import java.util.*;

/** Stored as one bounded player record. No inventory item carries points or identity. */
record Ledger(int balance, long day, int earned, int events, Set<String> sites) {
    static final int MAXIMUM = 1_000_000;

    Ledger {
        sites = Set.copyOf(sites);
        if (balance < 0
                || balance > MAXIMUM
                || day < 0
                || earned < 0
                || earned > 1000
                || events < 0
                || events > 2
                || sites.size() > 8
                || sites.stream().anyMatch(s -> !s.matches("[0-9A-Za-z_:-]{1,144}")))
            throw new IllegalArgumentException("Invalid ledger");
    }

    static Ledger read(String value, long current) {
        if (value == null) return new Ledger(0, current, 0, 0, Set.of());
        String[] fields = value.split("/", -1);
        if (fields.length != 6 || !fields[0].equals("1"))
            throw new IllegalArgumentException("Unknown ledger version");
        var old =
                new Ledger(
                        Integer.parseInt(fields[1]),
                        Long.parseLong(fields[2]),
                        Integer.parseInt(fields[3]),
                        Integer.parseInt(fields[4]),
                        fields[5].isEmpty() ? Set.of() : Set.of(fields[5].split(",")));
        return old.day < current ? new Ledger(old.balance, current, 0, 0, Set.of()) : old;
    }

    String encode() {
        return "1/"
                + balance
                + "/"
                + day
                + "/"
                + earned
                + "/"
                + events
                + "/"
                + String.join(",", new TreeSet<>(sites));
    }

    Ledger award(String site, int value, int cap) {
        if (value <= 0 || cap <= earned || balance >= MAXIMUM) return this;
        int gain = Math.min(Math.min(value, cap - earned), MAXIMUM - balance);
        if (site == null) {
            if (events >= 2) return this;
            return new Ledger(balance + gain, day, earned + gain, events + 1, sites);
        }
        if (sites.size() >= 8 || sites.contains(site)) return this;
        var next = new HashSet<>(sites);
        next.add(site);
        return new Ledger(balance + gain, day, earned + gain, events, next);
    }

    Ledger pay(int amount) {
        if (amount < 1 || amount > balance)
            throw new IllegalArgumentException("Insufficient points");
        return new Ledger(balance - amount, day, earned, events, sites);
    }
}
