package dev.xhue.geyserheadfixer.core;

import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

/**
 * Platform-neutral generation lease protocol for the future Geyser core adapter.
 * Payloads must be deeply immutable, version-specific registry/pack bundles. This
 * class does not create or mutate Geyser registries. A validated candidate is published
 * together with the exact expected base generation; old connections retain their lease.
 */
public final class GenerationCoordinator<T> {
    public record Generation<T>(String id, Set<SkinHash> verifiedHashes, T payload) {
        public Generation {
            Objects.requireNonNull(id);Objects.requireNonNull(payload);
            if(id.isBlank())throw new IllegalArgumentException("empty generation id");
            verifiedHashes=Set.copyOf(verifiedHashes);
        }
        public ReconnectPolicy.Generation noticeView(){return new ReconnectPolicy.Generation(id,verifiedHashes);}
    }
    public enum Publish { PUBLISHED, STALE_BASE, INVALID, RETAINED_LIMIT, DUPLICATE }
    private final class Slot {
        final Generation<T> generation;
        int leases;
        Slot(Generation<T> generation){this.generation=generation;}
    }
    public final class Lease implements AutoCloseable {
        private final Slot slot;
        private final AtomicBoolean closed=new AtomicBoolean();
        private Lease(Slot slot){this.slot=slot;}
        public Generation<T> generation(){return slot.generation;}
        @Override public void close(){ if(closed.compareAndSet(false,true)) release(slot); }
    }
    private final Map<String,Slot> retained=new HashMap<>();
    private final int maxRetained;
    private Slot active;
    public GenerationCoordinator(Generation<T> first,int maxRetained){
        if(maxRetained<2)throw new IllegalArgumentException("need at least two generations");
        this.maxRetained=maxRetained;active=new Slot(first);retained.put(first.id(),active);
    }
    public synchronized Generation<T> active(){return active.generation;}
    public synchronized Lease acquire(){active.leases++;return new Lease(active);}
    public Publish publish(String expectedBase, Generation<T> candidate, Predicate<Generation<T>> verify){
        // Validate expensive staged artifacts outside the short publication lock.
        if(!verify.test(candidate))return Publish.INVALID;
        synchronized(this){
            if(!active.generation.id().equals(expectedBase))return Publish.STALE_BASE;
            if(retained.containsKey(candidate.id()))return Publish.DUPLICATE;
            // An idle current generation can be released at publication; pinned old sessions count.
            int count=retained.size()-(active.leases==0?1:0);
            if(count+1>maxRetained)return Publish.RETAINED_LIMIT;
            Slot old=active;active=new Slot(candidate);retained.put(candidate.id(),active);
            if(old.leases==0)retained.remove(old.generation.id());
            return Publish.PUBLISHED;
        }
    }
    private synchronized void release(Slot slot){
        if(--slot.leases<0)throw new IllegalStateException("negative lease count");
        if(slot!=active && slot.leases==0)retained.remove(slot.generation.id());
    }
    public synchronized Map<String,Integer> retainedCounts(){
        Map<String,Integer> copy=new TreeMap<>();retained.forEach((id,slot)->copy.put(id,slot.leases));return Map.copyOf(copy);
    }
}
