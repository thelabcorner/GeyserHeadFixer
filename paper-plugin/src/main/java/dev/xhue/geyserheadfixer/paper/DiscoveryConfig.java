package dev.xhue.geyserheadfixer.paper;
import org.bukkit.configuration.file.FileConfiguration;
record DiscoveryConfig(boolean enabled,boolean player,boolean open,boolean ground,boolean nested,boolean placed,
                       int slots,long nanos,int openTicks,int playerTicks,int groundTicks,int groundCap,int nestedCap) {
    static DiscoveryConfig read(FileConfiguration c){
        return new DiscoveryConfig(c.getBoolean("discovery.enabled",true),c.getBoolean("discovery.player-inventories",true),
            c.getBoolean("discovery.open-inventories",true),c.getBoolean("discovery.dropped-items",true),
            c.getBoolean("discovery.nested-storage",false),c.getBoolean("discovery.placed-skulls",false),
            clamp(c.getInt("discovery.slots-per-tick",256),1,8192),
            (long)(Math.max(.05,Math.min(10,c.getDouble("discovery.soft-tick-budget-ms",.5)))*1_000_000),
            20*clamp(c.getInt("discovery.reconcile-open-seconds",3),1,300),
            20*clamp(c.getInt("discovery.reconcile-players-seconds",20),1,600),
            20*clamp(c.getInt("discovery.reconcile-ground-seconds",10),1,600),
            clamp(c.getInt("discovery.max-tracked-ground-items",20000),100,200000),
            clamp(c.getInt("discovery.nested-max-items",128),1,1024));
    }
    static int clamp(int n,int min,int max){return Math.max(min,Math.min(max,n));}
}
