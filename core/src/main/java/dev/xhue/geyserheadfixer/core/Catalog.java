package dev.xhue.geyserheadfixer.core;

import java.util.*;
import static dev.xhue.geyserheadfixer.core.Observation.Source;

/** Single-writer catalog; immutable snapshots cross thread/process boundaries. */
public final class Catalog {
    public record Entry(String hash, long firstSeen, long lastSeen, long observations, Set<Source> sources, boolean pinned, boolean excluded) {
        public Entry {
            hash = new SkinHash(hash).value();
            if (firstSeen < 0 || lastSeen < firstSeen || observations < 0) throw new IllegalArgumentException("invalid entry timestamps/count");
            sources = Set.copyOf(sources);
        }
    }
    public record Snapshot(int schema, List<Entry> entries) {
        public Snapshot {
            if (schema != 1) throw new IllegalArgumentException("unsupported catalog schema");
            entries = List.copyOf(entries);
        }
        public static Snapshot empty() { return new Snapshot(1, List.of()); }
    }
    private final Map<SkinHash,Entry> entries = new HashMap<>();
    private final int limit;
    private long rejected;
    public Catalog(int limit, Snapshot initial) {
        if (limit < 1 || limit > 1_000_000) throw new IllegalArgumentException("invalid catalog cap");
        this.limit = limit;
        if (initial.entries.size() > limit) throw new IllegalArgumentException("existing catalog exceeds configured cap; increase cap");
        for (Entry e : initial.entries) if (entries.put(new SkinHash(e.hash), e) != null) throw new IllegalArgumentException("duplicate entry");
    }
    public boolean observe(Observation o) {
        Entry prior = entries.get(o.hash());
        if (prior == null) {
            if (entries.size() >= limit) { rejected++; return false; }
            entries.put(o.hash(), new Entry(o.hash().value(), o.timeMillis(), o.timeMillis(), 1, Set.of(o.source()), false, false));
            return true;
        }
        EnumSet<Source> sources = EnumSet.noneOf(Source.class);
        sources.addAll(prior.sources); sources.add(o.source());
        // Repeated scans are not counts of actual unique items. Coalesce into minute windows.
        long count = prior.observations;
        if (o.timeMillis() / 60_000 > prior.lastSeen / 60_000 && count != Long.MAX_VALUE) count++;
        Entry next = new Entry(prior.hash, Math.min(prior.firstSeen, o.timeMillis()), Math.max(prior.lastSeen, o.timeMillis()), count, sources, prior.pinned, prior.excluded);
        entries.put(o.hash(), next);
        return !next.equals(prior);
    }
    public boolean setFlags(SkinHash hash, Boolean pinned, Boolean excluded) {
        Entry e = entries.get(hash); if (e == null) return false;
        entries.put(hash, new Entry(e.hash, e.firstSeen, e.lastSeen, e.observations, e.sources,
            pinned == null ? e.pinned : pinned, excluded == null ? e.excluded : excluded));
        return true;
    }
    public Snapshot snapshot() {
        return new Snapshot(1, entries.values().stream().sorted(Comparator.comparing(Entry::hash)).toList());
    }
    public long rejected() { return rejected; }
}
