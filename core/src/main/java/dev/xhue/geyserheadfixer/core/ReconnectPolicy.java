package dev.xhue.geyserheadfixer.core;
import java.util.*;

/** Pure policy for a future verified session generation provider. Stock mode must not fabricate Ready. */
public final class ReconnectPolicy {
    public record Generation(String id, Set<SkinHash> verifiedHashes) {
        public Generation { Objects.requireNonNull(id); verifiedHashes=Set.copyOf(verifiedHashes); }
    }
    private ReconnectPolicy(){}
    public static boolean ready(Generation current, Generation published, Collection<SkinHash> observed,
                                String lastNotifiedGeneration, long now, long lastNotice, long cooldownMillis) {
        if(current==null || published==null || current.id.equals(published.id) || published.id.equals(lastNotifiedGeneration)) return false;
        if(lastNotice>0 && (now<lastNotice || now-lastNotice<cooldownMillis))return false;
        return observed.stream().anyMatch(h->published.verifiedHashes.contains(h)&&!current.verifiedHashes.contains(h));
    }
}
