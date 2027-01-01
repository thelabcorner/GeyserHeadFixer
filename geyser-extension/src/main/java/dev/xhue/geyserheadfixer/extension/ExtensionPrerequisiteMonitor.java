package dev.xhue.geyserheadfixer.extension;
import dev.xhue.geyserheadfixer.core.*;
import org.geysermc.geyser.api.GeyserApi;
import org.geysermc.geyser.api.command.CommandSource;
import org.geysermc.geyser.api.connection.GeyserConnection;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Geyser-host errors and commands; embedded Paper handles Java/Bedrock player chat when present. */
final class ExtensionPrerequisiteMonitor {
    private final HeadFixerExtension owner;
    private final GeyserApi api;
    private final Set<UUID> notified=ConcurrentHashMap.newKeySet();
    private final AtomicBoolean fixing=new AtomicBoolean();
    private volatile GeyserPrerequisite.State state=GeyserPrerequisite.State.UNKNOWN;
    ExtensionPrerequisiteMonitor(HeadFixerExtension owner,GeyserApi api){this.owner=owner;this.api=api;}
    GeyserPrerequisite.State state(){return state;}
    synchronized void check(){
        var next=GeyserPrerequisite.probe(api);
        if(next!=state){
            state=next;notified.clear();
            if(next==GeyserPrerequisite.State.DISABLED)
                owner.logger().severe(GeyserPrerequisite.ERROR+" Set "+GeyserPrerequisite.KEY+": true using /geyserheadfixer enable-custom-content. "+GeyserPrerequisite.RESTART);
        }
        if(state==GeyserPrerequisite.State.DISABLED&&!paperHandles())
            for(var connection:api.onlineConnections())notifyPlayer(connection);
    }
    private boolean paperHandles(){
        try{
            Class<?> bukkit=Class.forName("org.bukkit.Bukkit",false,owner.getClass().getClassLoader());
            var method=bukkit.getMethod("getPluginManager");
            var manager=method.invoke(null);
            return Boolean.TRUE.equals(method.getReturnType().getMethod("isPluginEnabled",String.class).invoke(manager,"GeyserHeadFixer"));
        }catch(ReflectiveOperationException|RuntimeException|LinkageError ignored){return false;}
    }
    void join(GeyserConnection connection){if(!paperHandles())notifyPlayer(connection);}
    void leave(GeyserConnection connection){if(connection.playerUuid()!=null)notified.remove(connection.playerUuid());}
    private void notifyPlayer(GeyserConnection connection){
        if(state!=GeyserPrerequisite.State.DISABLED||!connection.hasPermission(GeyserPrerequisite.NOTIFY_PERMISSION))return;
        UUID id=connection.playerUuid();if(id!=null&&!notified.add(id))return;
        // Text packet surface is distinct from Paper MiniMessage; visible command remains readable on Bedrock.
        connection.sendMessage("\u00a7bHeadFixer \u00a77> \u00a7c! \u00a77Geyser custom content disabled.");
        if(connection.hasPermission(GeyserPrerequisite.FIX_PERMISSION)){
            connection.sendMessage("\u00a77Run \u00a7f/geyserheadfixer enable-custom-content");
            connection.sendMessage("\u00a77Cold restart Geyser afterward.");
        }else connection.sendMessage("\u00a77Ask an operator to enable custom content.");
    }
    void repair(CommandSource source){
        if(!source.isConsole()&&!source.hasPermission(GeyserPrerequisite.FIX_PERMISSION)){
            source.sendMessage("Permission denied: "+GeyserPrerequisite.FIX_PERMISSION);return;
        }
        if(!fixing.compareAndSet(false,true)){source.sendMessage("Config repair is already in progress.");return;}
        final java.nio.file.Path path;
        try{path=api.configDirectory();}catch(RuntimeException|LinkageError e){fixing.set(false);source.sendMessage("Geyser config directory unavailable.");return;}
        CompletableFuture.supplyAsync(()->GeyserConfigRepair.enable(path)).whenComplete((result,error)->{
            try{
                if(error!=null){source.sendMessage("Could not safely repair Geyser config.");return;}
                if(result.status()==GeyserConfigRepair.Status.CHANGED){
                    owner.logger().info("Operator enabled "+GeyserPrerequisite.KEY+" on disk. Backup: "+result.backup().getFileName()+". "+GeyserPrerequisite.RESTART);
                    source.sendMessage("\u00a7bHeadFixer \u00a77> \u00a7aCustom content enabled. Backup saved.");
                    source.sendMessage("\u00a77Cold restart Geyser; reload is not enough.");
                }else if(result.status()==GeyserConfigRepair.Status.ALREADY_ENABLED){
                    source.sendMessage("\u00a7bHeadFixer \u00a77> \u00a7eSetting is already enabled on disk.");
                    source.sendMessage("\u00a77Cold restart Geyser or check config overrides.");
                }else switch(result.status()){
                    case NOT_EXPLICIT,UNSUPPORTED -> {
                        source.sendMessage("§bHeadFixer §7> §c! §7Cannot safely locate a disabled setting.");
                        source.sendMessage("§7Set gameplay.enable-custom-content: true manually.");
                    }
                    case BUSY -> source.sendMessage("§bHeadFixer §7> §e! §7Config repair in progress. Try again.");
                    default -> {
                        source.sendMessage("§bHeadFixer §7> §c! §7Could not safely repair Geyser config.");
                        source.sendMessage("§7Check file permissions or edit manually.");
                    }
                }
            }finally{fixing.set(false);}
        });
    }
}
