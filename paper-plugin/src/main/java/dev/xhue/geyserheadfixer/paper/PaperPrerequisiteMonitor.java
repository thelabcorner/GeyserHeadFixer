package dev.xhue.geyserheadfixer.paper;

import dev.xhue.geyserheadfixer.core.*;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.scheduler.BukkitTask;
import org.geysermc.geyser.api.GeyserApi;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Checks local Geyser only; a backend scanner without Geyser remains useful. */
final class PaperPrerequisiteMonitor implements Listener,AutoCloseable{
    private final HeadFixerPlugin plugin;
    private final Set<UUID> warned=new HashSet<>();
    private final AtomicBoolean repairBusy=new AtomicBoolean();
    private GeyserPrerequisite.State state=GeyserPrerequisite.State.UNKNOWN;
    private BukkitTask check;
    PaperPrerequisiteMonitor(HeadFixerPlugin plugin){this.plugin=plugin;}
    void start(){
        Bukkit.getPluginManager().registerEvents(this,plugin);
        check=Bukkit.getScheduler().runTaskTimer(plugin,this::check,20L,600L);
    }
    private Object api(){
        if(!Bukkit.getPluginManager().isPluginEnabled("Geyser-Spigot"))return null;
        try{return GeyserApi.api();}catch(RuntimeException|LinkageError ex){return null;}
    }
    private boolean extensionLogs(Object api){
        if(api==null)return false;
        try{var ext=((GeyserApi)api).extensionManager().extension("geyserheadfixer");return ext!=null&&ext.isEnabled();}
        catch(RuntimeException|LinkageError ex){return false;}
    }
    void check(){
        Object api=api();
        var next=GeyserPrerequisite.probe(api);
        if(next!=state){
            state=next;warned.clear();
            if(next==GeyserPrerequisite.State.DISABLED&&!extensionLogs(api)){
                plugin.getLogger().severe(GeyserPrerequisite.ERROR+" Set "+GeyserPrerequisite.KEY+": true using /ghf enable-custom-content. "+GeyserPrerequisite.RESTART);
            }
        }
        if(state==GeyserPrerequisite.State.DISABLED)for(Player p:Bukkit.getOnlinePlayers())notifyPlayer(p);
    }
    private void notifyPlayer(Player player){
        if(GeyserPrerequisite.shouldNotify(state,player.isOp(),player.hasPermission(GeyserPrerequisite.NOTIFY_PERMISSION))
            &&warned.add(player.getUniqueId()))
            PrerequisiteMessages.warning(player,canFix(player));
    }
    static boolean canFix(CommandSender sender){return sender.isOp()||sender.hasPermission(GeyserPrerequisite.FIX_PERMISSION);}
    @EventHandler(priority=EventPriority.MONITOR) public void join(PlayerJoinEvent e){notifyPlayer(e.getPlayer());}
    @EventHandler(priority=EventPriority.MONITOR) public void quit(PlayerQuitEvent e){warned.remove(e.getPlayer().getUniqueId());}
    String status(){return "Geyser custom content: "+state.name().toLowerCase(Locale.ROOT);}
    void repair(CommandSender sender){
        if(!canFix(sender)){sender.sendMessage("Permission denied: "+GeyserPrerequisite.FIX_PERMISSION);return;}
        Object api=api();
        if(api==null){PrerequisiteMessages.unavailable(sender);return;}
        Path directory;
        try{directory=((GeyserApi)api).configDirectory();}catch(RuntimeException|LinkageError ex){PrerequisiteMessages.unavailable(sender);return;}
        if(!repairBusy.compareAndSet(false,true)){
            PrerequisiteMessages.result(sender,new GeyserConfigRepair.Result(GeyserConfigRepair.Status.BUSY,null));return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin,()->{
            try{
                var result=GeyserConfigRepair.enable(directory);
                if(result.status()==GeyserConfigRepair.Status.CHANGED)plugin.getLogger().info("Operator enabled "+GeyserPrerequisite.KEY+" on disk. Backup: "+result.backup().getFileName()+". "+GeyserPrerequisite.RESTART);
                if(plugin.isEnabled())Bukkit.getScheduler().runTask(plugin,()->PrerequisiteMessages.result(sender,result));
            }finally{repairBusy.set(false);}
        });
    }
    @Override public void close(){if(check!=null)check.cancel();HandlerList.unregisterAll(this);warned.clear();}
}
