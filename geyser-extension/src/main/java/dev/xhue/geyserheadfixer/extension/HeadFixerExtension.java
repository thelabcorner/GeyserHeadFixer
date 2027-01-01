package dev.xhue.geyserheadfixer.extension;

import dev.xhue.geyserheadfixer.core.*;
import org.geysermc.event.subscribe.Subscribe;
import org.geysermc.geyser.api.command.Command;
import org.geysermc.geyser.api.command.CommandSource;
import org.geysermc.geyser.api.event.lifecycle.*;
import org.geysermc.geyser.api.event.bedrock.SessionJoinEvent;
import org.geysermc.geyser.api.event.bedrock.SessionDisconnectEvent;
import org.geysermc.geyser.api.event.bedrock.SessionLoginEvent;
import org.geysermc.geyser.api.event.connection.ConnectionRequestEvent;
import org.geysermc.geyser.api.util.TriState;
import org.geysermc.geyser.api.event.lifecycle.GeyserDefineCustomSkullsEvent.SkullTextureType;
import org.geysermc.geyser.api.extension.Extension;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Only a real Geyser skull-definition lifecycle event is allowed to submit new hashes. */
public final class HeadFixerExtension implements Extension {
    private volatile ExtensionConfig config;
    private volatile List<String> submitted=List.of();
    private volatile String digest="";
    private volatile int deferred;
    private volatile int registryPresent=-1;
    private volatile boolean defined;
    private volatile RefreshController controller;
    private volatile ExtensionPrerequisiteMonitor prerequisite;
    private volatile String health="Waiting for skull registration event";
    @Subscribe public void preInitialize(GeyserPreInitializeEvent event){loadConfig();}
    private synchronized void loadConfig(){
        try{config=ExtensionConfig.load(dataFolder().resolve("config.yml"));}
        catch(Exception e){config=null;health="Config unavailable; no new registration";logger().warning("GeyserHeadFixer config invalid: "+e.getMessage());}
    }
    @Subscribe public synchronized void defineSkulls(GeyserDefineCustomSkullsEvent event){
        var cfg=config;
        if(cfg==null || !cfg.enabled())return;
        Path receiptFile=dataFolder().resolve("submitted.json");
        GenerationLedger ledger=new GenerationLedger(receiptFile);
        try{
            GenerationLedger.Receipt previous=ledger.load();
            var ctrl=controller;
            var override=ctrl==null?null:ctrl.stagedPlan();
            var plan=override!=null?override:StartupRegistration.prepare(cfg.catalogs(),previous,cfg.cap(),cfg.maxNew());
            if(defined){
                // Fork runtime callbacks stage only; never persist a candidate before a verified publication.
                var staged=StartupRegistration.stage(plan,hash->event.register(hash,SkullTextureType.SKIN_HASH));
                logger().info("Staged "+staged.submitted().size()+" learned skulls for a candidate generation; receipt unchanged.");
                return;
            }
            deferred=plan.deferred();
            if(plan.fallback())logger().warning(plan.reason());
            var result=StartupRegistration.submit(plan,hash->event.register(hash,SkullTextureType.SKIN_HASH),ledger,System.currentTimeMillis());
            submitted=result.submitted();digest=result.digest();defined=true;
            registryPresent=-1;
            if(result.receiptSaved())health="Submitted to Geyser; awaiting registry presence check";
            else if(result.failures()>0)health="Partial submission ("+result.failures()+" failed); prior receipt retained";
            else {health="Submitted, but receipt not saved";logger().warning(result.receiptError());}
            logger().info("Submitted "+submitted.size()+" learned skull hashes, deferred="+deferred+". Submission is not proof of Bedrock activation.");
        }catch(IOException|RuntimeException e){health="Registration skipped; prior receipt retained";logger().warning("GeyserHeadFixer: "+e.getMessage());}
    }
    @Subscribe public synchronized void postInitialize(GeyserPostInitializeEvent event){
        if(prerequisite==null)prerequisite=new ExtensionPrerequisiteMonitor(this,geyserApi());
        checkPrerequisite();
        if(controller==null){controller=new RefreshController(this,()->config,dataFolder().resolve("submitted.json"),geyserApi());controller.start();}
    }
    @Subscribe public synchronized void shutdown(GeyserShutdownEvent event){if(controller!=null){controller.close();controller=null;}}
    boolean hasDefinitionEvent(){return defined&&(prerequisite==null||prerequisite.state()!=GeyserPrerequisite.State.DISABLED);}
    private void checkPrerequisite(){
        if(prerequisite!=null){prerequisite.check();if(prerequisite.state()==GeyserPrerequisite.State.DISABLED){health=GeyserPrerequisite.ERROR+" "+GeyserPrerequisite.RESTART;return;}}
        if(!defined){health="No skull definition event observed; cold restart Geyser after enabling custom content.";return;}
        inspectRegistry();
    }
    @Subscribe public void playerJoin(SessionJoinEvent event){var monitor=prerequisite;if(monitor!=null)monitor.join(event.connection());}
    @Subscribe public void playerLeave(SessionDisconnectEvent event){var monitor=prerequisite;if(monitor!=null)monitor.leave(event.connection());}
    @Subscribe public void permissions(GeyserRegisterPermissionsEvent event){event.register(GeyserPrerequisite.NOTIFY_PERMISSION,TriState.NOT_SET);}
    void published(RefreshApiBridge.View current,StartupRegistration.Plan plan){
        submitted=List.copyOf(plan.hashes());digest=RegistrationPlanner.digest(submitted);deferred=plan.deferred();
        registryPresent=(int)submitted.stream().filter(current.registered()::contains).count();
        health="Published generation "+current.generation()+", exact registry presence "+registryPresent+"/"+submitted.size()+"; per-client pack delivery unverified";
    }
    @Subscribe public void connection(ConnectionRequestEvent event){var c=controller;if(c!=null&&c.stockFenced())event.setCancelled(true);}
    @Subscribe public void login(SessionLoginEvent event){var c=controller;if(c!=null&&c.stockFenced())event.setCancelled(true,"GeyserHeadFixer experimental maintenance; try again after a cold restart if it fails.");}
    @Subscribe public void beforeReload(GeyserPreReloadEvent event){var c=controller;if(c!=null)c.beforeReload();}
    @Subscribe public void postReload(GeyserPostReloadEvent event){
        loadConfig();
        var c=controller;if(c!=null)c.afterReload();
        // Stock Geyser reload may not fire the skull-definition event; no fake event or readiness claim.
        checkPrerequisite();
        logger().info("GeyserHeadFixer config reloaded. New hashes wait for the next genuine skull-definition event.");
    }
    private void inspectRegistry(){
        var cfg=config;
        if(!defined || cfg==null || !cfg.verify())return;
        var fork=RefreshApiBridge.detect(geyserApi(),cfg.scoped()).flatMap(RefreshApiBridge::published);
        if(fork.isPresent()){
            registryPresent=(int)submitted.stream().filter(fork.get().registered()::contains).count();
            health="Published generation "+fork.get().generation()+", registry presence "+registryPresent+"/"+submitted.size()+"; per-client pack delivery unverified";
            logger().info(health);return;
        }
        var count=RegistryPresence.count(submitted,getClass().getClassLoader());
        registryPresent=count.orElse(-1);
        if(count.isPresent()){
            health="Registry presence: "+registryPresent+"/"+submitted.size()+"; per-client pack delivery unverified";
            logger().info(health);
        }else health="Submitted; registry inspection unsupported on this Geyser build";
    }
    @Subscribe public void commands(GeyserDefineCommandsEvent event){
        event.register(Command.builder(this).source(CommandSource.class).name("status")
            .description("Show learned skull registration status").permission("geyserheadfixer.status")
            .executor((source,command,args)->{
                source.sendMessage("GeyserHeadFixer: submitted="+submitted.size()+" deferred="+deferred+" registry-present="+(registryPresent<0?"unknown":registryPresent));
                source.sendMessage(health+". Relog only after a new generation is available.");
                var ctrl=controller;if(ctrl!=null){var status=ctrl.status();source.sendMessage("Refresh mode="+status.mode()+" in-flight="+status.inFlight()+" outcome="+status.lastOutcome());}
                if(!digest.isEmpty())source.sendMessage("Submission digest: "+digest.substring(0,12));
            }).build());
        event.register(Command.builder(this).source(CommandSource.class).name("enable-custom-content")
            .description("Enable Geyser custom content on disk; cold restart required").permission(GeyserPrerequisite.FIX_PERMISSION,TriState.NOT_SET)
            .executor((source,command,args)->{var monitor=prerequisite;if(monitor==null){source.sendMessage("Geyser config monitor is not ready.");return;}monitor.repair(source);}).build());
        event.register(Command.builder(this).source(CommandSource.class).name("refresh")
            .description("Check for pending learned skulls (respects refresh cooldown)").permission("geyserheadfixer.refresh")
            .executor((source,command,args)->{var ctrl=controller;if(ctrl==null){source.sendMessage("Refresh controller not ready.");return;}ctrl.wake();source.sendMessage("Refresh check queued. See status; no clients are forcibly disconnected.");}).build());
    }
}
