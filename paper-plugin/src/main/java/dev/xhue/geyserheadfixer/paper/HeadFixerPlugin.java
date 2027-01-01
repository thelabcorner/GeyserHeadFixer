package dev.xhue.geyserheadfixer.paper;

import dev.xhue.geyserheadfixer.core.*;
import org.bukkit.Bukkit;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.geysermc.geyser.api.GeyserApi;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

public final class HeadFixerPlugin extends JavaPlugin implements TabExecutor {
    private CatalogEngine engine;
    private DiscoveryScanner scanner;
    private PaperPrerequisiteMonitor prerequisite;
    private final Map<UUID,Long> lastNotice=new HashMap<>();
    private boolean pendingNotice;
    private long cooldown;
    @Override public void onEnable(){
        saveDefaultConfig();
        try {
            engine=new CatalogEngine(getDataFolder().toPath().resolve("catalog.json"),
                DiscoveryConfig.clamp(getConfig().getInt("catalog.max-entries",10000),1,100000),
                DiscoveryConfig.clamp(getConfig().getInt("catalog.queue-capacity",8192),16,65536),
                DiscoveryConfig.clamp(getConfig().getInt("catalog.flush-seconds",5),1,300),
                message->getLogger().warning("Catalog: "+message));
            pendingNotice=getConfig().getBoolean("notifications.pending",false);
            cooldown=DiscoveryConfig.clamp(getConfig().getInt("notifications.cooldown-seconds",120),10,3600)*1000L;
            if(getConfig().getBoolean("discovery.resolve-dynamic-profiles",false))getLogger().warning("Dynamic profile resolution is not implemented; unresolved profiles are skipped.");
            scanner=new DiscoveryScanner(this,engine,DiscoveryConfig.read(getConfig()),this::maybeNotify);
            scanner.start();
            prerequisite=new PaperPrerequisiteMonitor(this);prerequisite.start();
            Objects.requireNonNull(getCommand("geyserheadfixer")).setExecutor(this);
            Objects.requireNonNull(getCommand("geyserheadfixer")).setTabCompleter(this);
            getLogger().info("Learning head textures. Install the companion Geyser extension to register the catalog on cold startup.");
        }catch(IOException | RuntimeException e){
            getLogger().severe("Cannot safely open head catalog: "+e.getMessage());Bukkit.getPluginManager().disablePlugin(this);
        }
    }
    private void maybeNotify(Player p,SkinHash h){
        if(!pendingNotice)return;
        long now=System.currentTimeMillis();
        if(lastNotice.getOrDefault(p.getUniqueId(),0L)+cooldown>now)return;
        // No dependency on Floodgate usernames or reflection; optional Geyser linkage isolated to this path.
        boolean bedrock;
        try{bedrock=GeyserApi.api().connectionByUuid(p.getUniqueId())!=null;}catch(LinkageError|RuntimeException e){return;}
        if(!bedrock)return;
        if(engine.snapshot().entries().stream().anyMatch(e->e.hash().equals(h.value())))return;
        lastNotice.put(p.getUniqueId(),now);
        lastNotice.entrySet().removeIf(e->now-e.getValue()>cooldown);
        p.sendMessage("GeyserHeadFixer: head discovered. New textures may require the next Geyser cold start; relogging alone may not help.");
    }
    private void reply(CommandSender sender,CompletableFuture<?> f,Function<Object,String> success){
        f.whenComplete((value,error)->{if(!isEnabled())return;try{
            Bukkit.getScheduler().runTask(this,()->sender.sendMessage(error==null?success.apply(value):"Operation failed; see server log."));
        }catch(IllegalStateException ignored){}});
    }
    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){
        if(engine==null)return true;
        String verb=args.length==0?"status":args[0].toLowerCase(Locale.ROOT);
        if(verb.equals("status")){
            var status=engine.status();
            sender.sendMessage("GeyserHeadFixer: discovered="+status.detected()+" queued="+status.queued()+" overflow="+status.overflow()+" capacity-rejected="+status.excludedByCapacity());
            sender.sendMessage(scanner.stats());
            sender.sendMessage("Stock registration: cold Geyser startup; client activation not inferred from discovery.");
            if(prerequisite!=null)sender.sendMessage(prerequisite.status());
            if(!status.lastError().isEmpty())sender.sendMessage("Catalog writer reports an error; see server log.");
            return true;
        }
        if(verb.equals("enable-custom-content")){if(prerequisite!=null)prerequisite.repair(sender);return true;}
        if(!sender.hasPermission("geyserheadfixer.admin")){sender.sendMessage("Permission denied.");return true;}
        switch(verb){
            case "scan" -> {scanner.requestScan();sender.sendMessage("Budgeted scan queued.");}
            case "export" -> reply(sender,engine.export(getDataFolder().toPath().resolve("custom_skulls.json")),v->"Exported "+v+" hashes to custom_skulls.json (not automatically installed).");
            case "import" -> {
                Path input=Path.of(getConfig().getString("headdb-import","plugins/HeadDB/register-geyser.txt"));
                reply(sender,engine.importHeadDb(input,DiscoveryConfig.clamp(getConfig().getInt("catalog.max-entries",10000),1,100000)),v->"Imported/updated "+v+" heads.");
            }
            case "pin","unpin","exclude","include" -> {
                if(args.length!=2){sender.sendMessage("Provide one texture hash.");return true;}
                var hash=SkinHash.parse(args[1]);if(hash.isEmpty()){sender.sendMessage("Invalid texture hash.");return true;}
                Boolean pin=verb.equals("pin")?Boolean.TRUE:verb.equals("unpin")?Boolean.FALSE:null;
                Boolean exclude=verb.equals("exclude")?Boolean.TRUE:verb.equals("include")?Boolean.FALSE:null;
                reply(sender,engine.flags(hash.get(),pin,exclude),v->Boolean.TRUE.equals(v)?"Updated catalog entry.":"Hash not discovered.");
            }
            default -> {return false;}
        }
        return true;
    }
    @Override public List<String> onTabComplete(CommandSender sender,Command command,String alias,String[] args){
        if(args.length!=1)return List.of();
        var choices=new ArrayList<>(sender.hasPermission("geyserheadfixer.admin")?List.of("status","scan","export","import","pin","unpin","exclude","include"):List.of("status"));
        if(PaperPrerequisiteMonitor.canFix(sender))choices.add("enable-custom-content");
        return choices.stream().filter(s->s.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
    }
    @Override public void onDisable(){
        if(prerequisite!=null)prerequisite.close();
        if(scanner!=null)scanner.close();
        if(engine!=null)try{engine.close();}catch(IOException e){getLogger().severe("Catalog close failed: "+e.getMessage());}
        lastNotice.clear();
    }
}
