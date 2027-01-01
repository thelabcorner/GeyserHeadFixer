package dev.xhue.geyserheadfixer.core;
import java.util.*;
/** Duplicate observations across backend snapshots converge by hash, never by player identity. */
public final class CatalogMerge {
    private CatalogMerge(){}
    public static Catalog.Snapshot merge(List<Catalog.Snapshot> inputs,int cap){
        Map<String,Catalog.Entry> values=new HashMap<>();
        for(var snapshot:inputs)for(var e:snapshot.entries()){
            if(!values.containsKey(e.hash())&&values.size()>=cap)throw new IllegalArgumentException("merged catalog exceeds limit");
            values.merge(e.hash(),e,(a,b)->{
                EnumSet<Observation.Source> s=EnumSet.noneOf(Observation.Source.class);s.addAll(a.sources());s.addAll(b.sources());
                long count=Long.MAX_VALUE-a.observations()<b.observations()?Long.MAX_VALUE:a.observations()+b.observations();
                return new Catalog.Entry(a.hash(),Math.min(a.firstSeen(),b.firstSeen()),Math.max(a.lastSeen(),b.lastSeen()),count,s,a.pinned()||b.pinned(),a.excluded()||b.excluded());
            });
        }
        return new Catalog.Snapshot(1,values.values().stream().sorted(Comparator.comparing(Catalog.Entry::hash)).toList());
    }
}
