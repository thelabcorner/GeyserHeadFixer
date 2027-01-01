package dev.xhue.geyserheadfixer.extension;

import dev.xhue.geyserheadfixer.core.*;
import org.geysermc.geyser.api.GeyserApi;
import org.geysermc.geyser.api.connection.GeyserConnection;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/** One coalesced, throttled refresh at a time. All filesystem and API initiation off the game thread. */
final class RefreshController implements AutoCloseable {
    record Status(String mode, boolean inFlight,String lastOutcome) {}
    private final HeadFixerExtension owner;
    private final Supplier<ExtensionConfig> config;
    private final GenerationLedger ledger;
    private final GeyserApi api;
    private final StockRefresh stock;
    private final ScheduledExecutorService worker;
    private final AtomicBoolean closed=new AtomicBoolean();
    private final AtomicBoolean busy=new AtomicBoolean();
    private volatile StartupRegistration.Plan stagedPlan;
    private volatile String mode="stock-startup",outcome="waiting";
    private String lastPendingDigest="",lastPendingNoticeDigest="",lastStockOutcome="";
    private long nextAttempt, nextPendingNotice;
    private int failures;
    RefreshController(HeadFixerExtension owner,Supplier<ExtensionConfig> cfg,Path receipt,GeyserApi api){
        this.owner=owner;config=cfg;ledger=new GenerationLedger(receipt);this.api=api;stock=new StockRefresh(owner,api);
        worker=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"GeyserHeadFixer-refresh");t.setDaemon(true);return t;});
    }
    void start(){
        ExtensionConfig c=config.get();int seconds=c==null?15:c.pollSeconds();
        worker.scheduleWithFixedDelay(this::checkSafely,seconds,seconds,TimeUnit.SECONDS);
    }
    StartupRegistration.Plan stagedPlan(){return stagedPlan;}
    Status status(){return new Status(mode,busy.get(),outcome);}
    boolean stockFenced(){return stock.fenced();}
    void beforeReload(){stock.beforeReload();}
    void afterReload(){stock.afterReload();}
    void wake(){if(!closed.get())try{worker.execute(this::checkSafely);}catch(RejectedExecutionException ignored){}}
    private void checkSafely(){
        if(closed.get()||busy.get())return;
        try{check();}catch(Exception|LinkageError e){outcome="check failed: "+e.getClass().getSimpleName();owner.logger().warning("GeyserHeadFixer refresh check failed; will retry after cooldown");nextAttempt=System.nanoTime()+TimeUnit.MINUTES.toNanos(5);}
    }
    private void check()throws IOException{
        var cfg=config.get();if(cfg==null||!cfg.enabled()||!cfg.refreshEnabled())return;
        if(!owner.hasDefinitionEvent()){outcome="No skull definition event observed; check Geyser custom-content settings";return;}
        var capability=RefreshApiBridge.detect(api,cfg.scoped());mode=capability.map(RefreshApiBridge::mode).orElse(cfg.experimentalStock()?"experimental-stock":"stock-startup");
        if(nextAttempt!=0&&System.nanoTime()-nextAttempt<0)return;
        var previous=ledger.load();
        var plan=StartupRegistration.prepare(cfg.catalogs(),previous,cfg.cap(),cfg.maxNew());
        if(plan.fallback()){outcome="catalog unavailable; preserving last receipt";return;}
        if(plan.hashes().equals(previous.submitted())){if(!outcome.startsWith("verified experimental stock refresh"))outcome="no new admitted hashes";return;}
        if(capability.isEmpty()){
            if(cfg.experimentalStock()&&busy.compareAndSet(false,true)){
                mode="experimental-stock";
                try{
                    outcome="checking experimental idle stock refresh";
                    var result=stock.refresh(plan,previous,ledger);
                    outcome=result.message();
                    if(result.published()){owner.published(result.view(),result.plan());failures=0;}
                    if(result.coldRestart()){
                        failures++;
                        // Never send an optimistic rejoin message from this path. A failed stock
                        // attempt requires a full cold restart even when the persisted receipt is intact.
                        if(cfg.notifyPending()&&!stock.fenced()&&!outcome.equals(lastStockOutcome))notifyPending();
                    }
                    if(result.published()||!outcome.equals(lastStockOutcome))owner.logger().info("GeyserHeadFixer experimental stock: "+outcome);
                    lastStockOutcome=outcome;
                }finally{
                    busy.set(false);
                    nextAttempt=System.nanoTime()+TimeUnit.SECONDS.toNanos(Math.min(3600L,(long)cfg.cooldownSeconds()*(1L<<Math.min(failures,6))));
                }
                return;
            }
            mode="stock-startup";outcome="pending cold restart";
            String digest=RegistrationPlanner.digest(plan.hashes());
            if(!digest.equals(lastPendingDigest)){
                lastPendingDigest=digest;owner.logger().info("New heads queued for next cold Geyser startup; stock Geyser has no runtime refresh API.");
            }
            if(cfg.notifyPending()&&!digest.equals(lastPendingNoticeDigest)&&(nextPendingNotice==0||System.nanoTime()-nextPendingNotice>=0)){
                boolean notified=notifyPending();if(notified){lastPendingNoticeDigest=digest;nextPendingNotice=System.nanoTime()+TimeUnit.SECONDS.toNanos(cfg.cooldownSeconds());}
            }
            return;
        }
        var bridge=capability.get(); mode=bridge.mode();
        Optional<RefreshApiBridge.View> before=bridge.published();
        if(before.isPresent()&&plan.hashes().containsAll(previous.submitted())&&before.get().readyHashes().containsAll(plan.hashes())){
            // A different extension already published this set. Commit the observed set without rebuilding.
            ledger.save(new GenerationLedger.Receipt(1,RegistrationPlanner.digest(plan.hashes()),plan.hashes(),System.currentTimeMillis()));
            outcome="already present in published generation";return;
        }
        if(!busy.compareAndSet(false,true))return;
        stagedPlan=plan;outcome="building "+mode+" generation";
        owner.logger().info("Refreshing Geyser custom content ("+mode+"), admitted="+plan.hashes().size()+"; no clients will be disconnected by this extension.");
        // The fork serializes refreshes; do not retry a failed/ambiguous call with another overload.
        bridge.refresh().whenComplete((unused,error)->{
            if(closed.get())return;
            try{worker.execute(()->complete(cfg,bridge,before,plan,error));}catch(RejectedExecutionException ignored){}
        });
    }
    private void complete(ExtensionConfig cfg,RefreshApiBridge bridge,Optional<RefreshApiBridge.View> before,StartupRegistration.Plan plan,Throwable error){
        try{
            if(closed.get())return;
            if(error!=null){failures++;outcome="refresh failed; receipt unchanged";owner.logger().warning("GeyserHeadFixer runtime refresh failed ("+error.getClass().getSimpleName()+"); not notifying players.");return;}
            Optional<RefreshApiBridge.View> current=bridge.published();
            if(current.isEmpty()){failures++;outcome="refresh completed; exact hash activation unverified";owner.logger().warning("Refresh completed but exact published skulls could not be verified. No relog-ready notices sent.");return;}
            var view=current.get();
            if(!view.readyHashes().containsAll(plan.hashes())){
                failures++;outcome="published generation omitted "+plan.hashes().stream().filter(h->!view.readyHashes().contains(h)).count()+" admitted hashes; retry deferred";
                owner.logger().warning("Runtime generation omitted one or more admitted hashes (possibly a failed texture download). Receipt retained; no ready notices.");return;
            }
            if(before.isPresent()&&before.get().generation().equals(view.generation())){
                failures++;outcome="no new verified generation";return;
            }
            ledger.save(new GenerationLedger.Receipt(1,RegistrationPlanner.digest(plan.hashes()),plan.hashes(),System.currentTimeMillis()));
            owner.published(view,plan);
            failures=0;outcome="verified generation "+view.generation()+"; client pack delivery pending reconnect";
            owner.logger().info("Published/verified generation "+view.generation()+": "+plan.hashes().size()+" learned skulls. New sessions can receive the pack.");
            boolean added=before.isEmpty()||plan.hashes().stream().anyMatch(h->!before.get().readyHashes().contains(h));
            if(added&&cfg.notifyReady())notifyReady(bridge);
        }catch(IOException|RuntimeException|LinkageError e){failures++;outcome="refresh bookkeeping/verification failed; no ready claim";owner.logger().warning("GeyserHeadFixer could not finalize refresh receipt.");}
        finally{
            stagedPlan=null;busy.set(false);
            long cooldown=Math.min(3600L,(long)cfg.cooldownSeconds()*(1L<<Math.min(failures,6)));
            nextAttempt=System.nanoTime()+TimeUnit.SECONDS.toNanos(cooldown);
        }
    }
    private boolean notifyPending(){
        boolean sent=false;
        for(GeyserConnection connection:api.onlineConnections())try{
            connection.sendMessage("GeyserHeadFixer: new head textures are queued. They become available after Geyser's next cold restart; relogging now is not enough.");sent=true;
        }catch(RuntimeException|LinkageError ignored){}
        return sent;
    }
    private void notifyReady(RefreshApiBridge bridge){
        for(GeyserConnection connection:api.onlineConnections())try{
            if(bridge.stale(connection))connection.sendMessage("GeyserHeadFixer: new head textures are ready. Rejoin to see them.");
        }catch(RuntimeException|LinkageError ignored){}
    }
    @Override public void close(){if(closed.compareAndSet(false,true)){worker.shutdownNow();stagedPlan=null;}}
}
