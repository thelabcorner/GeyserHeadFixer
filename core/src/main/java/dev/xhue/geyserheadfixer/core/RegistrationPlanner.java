package dev.xhue.geyserheadfixer.core;
import java.util.*;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

/** Pure selection policy. Prev contains previously submitted hashes, not proof of client activation. */
public final class RegistrationPlanner {
    public record Selection(List<String> hashes, int deferred, String digest) {
        public Selection { hashes=List.copyOf(hashes); }
    }
    private RegistrationPlanner() {}
    public static Selection select(Catalog.Snapshot snapshot, Collection<String> previous, int cap, int maxNew) {
        if (cap<1 || maxNew<0) throw new IllegalArgumentException("invalid registration budget");
        Map<String,Catalog.Entry> eligible = new HashMap<>();
        for (var e:snapshot.entries()) if(!e.excluded()) eligible.put(e.hash(), e);
        var selected = new LinkedHashSet<String>();
        // Existing active candidates are sticky; refusing unsafe shrinking is better than silent eviction.
        Set<String> excluded = new HashSet<>(); for(var e:snapshot.entries())if(e.excluded())excluded.add(e.hash());
        previous.stream().map(SkinHash::new).map(SkinHash::value).sorted().filter(h->!excluded.contains(h)).forEach(selected::add);
        if(selected.size()>cap) throw new IllegalArgumentException("previous submitted set exceeds cap; raise cap or explicitly exclude entries");
        Comparator<Catalog.Entry> order = Comparator.<Catalog.Entry,Boolean>comparing(Catalog.Entry::pinned).reversed()
            .thenComparing(Comparator.comparingLong(Catalog.Entry::lastSeen).reversed())
            .thenComparing(Comparator.comparingLong(Catalog.Entry::observations).reversed()).thenComparing(Catalog.Entry::hash);
        int added=0;
        for(var e:eligible.values().stream().sorted(order).toList()){
            if(selected.contains(e.hash()))continue;
            if(selected.size()>=cap || added>=maxNew)break;
            selected.add(e.hash()); added++;
        }
        List<String> result = selected.stream().sorted().toList();
        int deferred=(int)eligible.keySet().stream().filter(h->!selected.contains(h)).count();
        return new Selection(result,deferred,digest(result));
    }
    public static String digest(Collection<String> hashes) {
        try {
            var md=MessageDigest.getInstance("SHA-256");
            hashes.stream().map(SkinHash::new).map(SkinHash::value).distinct().sorted().forEach(h->md.update((h+"\n").getBytes(StandardCharsets.US_ASCII)));
            return HexFormat.of().formatHex(md.digest());
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
}
