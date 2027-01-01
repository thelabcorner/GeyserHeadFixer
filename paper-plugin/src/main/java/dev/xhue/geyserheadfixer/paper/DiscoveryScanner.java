package dev.xhue.geyserheadfixer.paper;

import dev.xhue.geyserheadfixer.core.*;
import org.bukkit.*;
import org.bukkit.block.Skull;
import org.bukkit.block.Container;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.BundleMeta;
import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import org.bukkit.scheduler.BukkitTask;
import java.util.*;
import java.util.function.BiConsumer;
import static dev.xhue.geyserheadfixer.core.Observation.Source;

/** Paper main-thread observer. All work is read-only; unloaded worlds/chunks are never acquired. */
final class DiscoveryScanner implements Listener, AutoCloseable {
    private static final int MAX_PLAYER_WORK=20_000, MAX_CHUNK_WORK=50_000;
    private record ChunkRef(UUID world,int x,int z){}
    private record Ground(UUID id,long due){}
    private static final class PlayerWork {
        final UUID id; boolean player,open; int playerSlot,viewSlot;
        PlayerWork(UUID id,boolean player,boolean open){this.id=id;this.player=player;this.open=open;}
    }
    private final HeadFixerPlugin plugin;
    private final CatalogEngine engine;
    private final DiscoveryConfig cfg;
    private final BiConsumer<Player,SkinHash> notice;
    private final LinkedHashMap<UUID,PlayerWork> work=new LinkedHashMap<>();
    private final ArrayDeque<ChunkRef> chunks=new ArrayDeque<>();
    private final HashSet<UUID> groundIds=new HashSet<>();
    private final PriorityQueue<Ground> groundWork=new PriorityQueue<>(Comparator.comparingLong(Ground::due).thenComparing(Ground::id));
    private final IdentityHashMap<Inventory,BitSet> sharedViews=new IdentityHashMap<>();
    private BukkitTask ticker;
    private long tick, droppedWork, scanned, observed;
    private int stage;

    DiscoveryScanner(HeadFixerPlugin plugin,CatalogEngine engine,DiscoveryConfig cfg,BiConsumer<Player,SkinHash> notice){
        this.plugin=plugin;this.engine=engine;this.cfg=cfg;this.notice=notice;
    }
    void start(){
        if(!cfg.enabled())return;
        Bukkit.getPluginManager().registerEvents(this,plugin);
        for(Player p:Bukkit.getOnlinePlayers())enqueue(p,true,true);
        if(cfg.ground())queueLoadedChunks();
        ticker=Bukkit.getScheduler().runTaskTimer(plugin,this::tick,1L,1L);
    }
    private void queueLoadedChunks(){
        for(World w:Bukkit.getWorlds())for(Chunk c:w.getLoadedChunks()){
            if(chunks.size()>=MAX_CHUNK_WORK){droppedWork++;return;}
            chunks.add(new ChunkRef(w.getUID(),c.getX(),c.getZ()));
        }
    }
    private void enqueue(Player p,boolean player,boolean open){
        if(p==null)return; player &= cfg.player(); open &= cfg.open(); if(!player&&!open)return;
        var existing=work.get(p.getUniqueId());
        if(existing!=null){existing.player|=player; existing.open|=open;return;}
        if(work.size()>=MAX_PLAYER_WORK){droppedWork++;return;}
        work.put(p.getUniqueId(),new PlayerWork(p.getUniqueId(),player,open));
    }
    void requestScan(){for(Player p:Bukkit.getOnlinePlayers())enqueue(p,true,true);}
    private void track(Item item){
        if(!cfg.ground()||item==null)return;
        UUID id=item.getUniqueId();if(groundIds.contains(id))return;
        if(groundIds.size()>=cfg.groundCap()){droppedWork++;return;}
        groundIds.add(id);groundWork.add(new Ground(id,tick));
    }
    private void observe(ItemStack stack,Source source,Player player,long deadline,boolean nested){
        scanned++;
        var hash=HeadExtractor.extract(stack);
        if(hash.isPresent()){
            observed++;
            engine.observe(new Observation(hash.get(),source,System.currentTimeMillis()));
            if(player!=null)notice.accept(player,hash.get());
        }
        if(stack==null||!cfg.nested()||!nested||System.nanoTime()>=deadline)return;
        Material type=stack.getType();
        // Only inspect actual container/bundle items. One nesting level and bounded slot count.
        if(type==Material.SHULKER_BOX || type.name().endsWith("_SHULKER_BOX") || type.name().endsWith("BUNDLE")){
            try{
                List<ItemStack> nestedItems;
                var meta=stack.getItemMeta();
                if(meta instanceof BundleMeta b)nestedItems=b.getItems();
                else if(meta instanceof BlockStateMeta b && b.getBlockState() instanceof Container c)nestedItems=Arrays.asList(c.getInventory().getContents());
                else return;
                int i=0;
                for(ItemStack item:nestedItems){
                    if(i++>=cfg.nestedCap()||System.nanoTime()>=deadline)break;
                    observe(item,Source.NESTED,player,deadline,false);
                }
            }catch(RuntimeException ignored){}
        }
    }
    private void tick(){
        tick++;
        // One cheap traversal of online players at each configured cadence, not every tick.
        if(tick%cfg.openTicks()==0)for(Player p:Bukkit.getOnlinePlayers())enqueue(p,false,true);
        if(tick%cfg.playerTicks()==0)for(Player p:Bukkit.getOnlinePlayers())enqueue(p,true,false);
        if(cfg.ground() && tick%1200==0 && chunks.isEmpty())queueLoadedChunks();
        sharedViews.clear();
        long deadline=System.nanoTime()+cfg.nanos();
        int remaining=cfg.slots();
        // Always make at least one bounded step despite timer granularity; alternate sources for fairness.
        while(remaining>0 && (remaining==cfg.slots() || System.nanoTime()<deadline)){
            boolean did=false;
            for(int i=0;i<3;i++){
                int s=stage++%3;if(stage<0)stage=0;
                if(s==0)did=playerStep(deadline);
                else if(s==1)did=groundStep(deadline);
                else did=chunkStep();
                if(did)break;
            }
            if(!did)break;
            remaining--;
        }
    }
    private boolean playerStep(long deadline){
        if(work.isEmpty())return false;
        var it=work.entrySet().iterator();var w=it.next().getValue();it.remove();
        Player p=Bukkit.getPlayer(w.id);
        if(p==null||!p.isOnline())return true;
        if(w.player){
            PlayerInventory inv=p.getInventory();
            if(w.playerSlot<inv.getSize()){
                observe(inv.getItem(w.playerSlot++),Source.PLAYER,p,deadline,true);
                work.put(w.id,w);return true;
            }
            w.player=false;
        }
        if(w.open){
            InventoryView view=p.getOpenInventory();
            Inventory top=view.getTopInventory();
            // Open/close events reset cursors. Do not depend on wrapper identity being stable across ticks.
            if(w.viewSlot<top.getSize()){
                BitSet visited=sharedViews.computeIfAbsent(top,key->new BitSet());
                // Same exact view object may be inspected for two players in this tick.
                // Still observe on the next sweep, so separately rendered virtual views are not lost.
                if(!visited.get(w.viewSlot)){observe(top.getItem(w.viewSlot),Source.OPEN_INVENTORY,p,deadline,true);visited.set(w.viewSlot);}
                w.viewSlot++;work.put(w.id,w);return true;
            }
            observe(view.getCursor(),Source.OPEN_INVENTORY,p,deadline,true);
        }
        return true;
    }
    private boolean groundStep(long deadline){
        if(groundWork.isEmpty()||groundWork.peek().due()>tick)return false;
        Ground g=groundWork.remove();
        Entity entity=Bukkit.getEntity(g.id());
        if(!(entity instanceof Item item)||!item.isValid()||item.isDead()){groundIds.remove(g.id());return true;}
        observe(item.getItemStack(),Source.DROPPED_ITEM,null,deadline,true);
        groundWork.add(new Ground(g.id(),tick+cfg.groundTicks()));return true;
    }
    private boolean chunkStep(){
        if(chunks.isEmpty())return false;
        ChunkRef c=chunks.remove();World w=Bukkit.getWorld(c.world());
        if(w==null||!w.isChunkLoaded(c.x(),c.z()))return true;
        Chunk chunk=w.getChunkAt(c.x(),c.z());
        if(!chunk.isEntitiesLoaded())return true;
        for(Entity entity:chunk.getEntities())if(entity instanceof Item item)track(item);
        return true;
    }
    String stats(){return "slots="+scanned+", heads="+observed+", player work="+work.size()+", tracked drops="+groundIds.size()+", dropped work="+droppedWork;}
    @EventHandler(priority=EventPriority.MONITOR) public void join(PlayerJoinEvent e){enqueue(e.getPlayer(),true,true);}
    @EventHandler(priority=EventPriority.MONITOR) public void quit(PlayerQuitEvent e){UUID id=e.getPlayer().getUniqueId();work.remove(id);}
    @EventHandler(priority=EventPriority.MONITOR) public void respawn(PlayerRespawnEvent e){enqueue(e.getPlayer(),true,true);}
    @EventHandler(priority=EventPriority.MONITOR) public void slot(PlayerInventorySlotChangeEvent e){
        if(!cfg.player())return;
        // Value is the new stack. Process in a coalesced scan to keep plugin event handlers cheap.
        enqueue(e.getPlayer(),true,false);
        if(e.getNewItemStack()!=null&&e.getNewItemStack().getType()==Material.PLAYER_HEAD) {
            // Capture transient mutations even if replaced before the next reconciliation.
            observe(e.getNewItemStack(),Source.PLAYER,e.getPlayer(),System.nanoTime(),false);
        }
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void open(InventoryOpenEvent e){if(e.getPlayer() instanceof Player p){enqueue(p,true,true);var w=work.get(p.getUniqueId());if(w!=null)w.viewSlot=0;}}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void click(InventoryClickEvent e){if(e.getWhoClicked() instanceof Player p)enqueue(p,true,true);}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void drag(InventoryDragEvent e){if(e.getWhoClicked() instanceof Player p)enqueue(p,true,true);}
    @EventHandler(priority=EventPriority.MONITOR) public void close(InventoryCloseEvent e){if(e.getPlayer() instanceof Player p){var w=work.get(p.getUniqueId());if(w!=null){w.open=false;w.viewSlot=0;}enqueue(p,true,false);}}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void spawn(ItemSpawnEvent e){track(e.getEntity()); if(cfg.ground())observe(e.getEntity().getItemStack(),Source.DROPPED_ITEM,null,System.nanoTime(),false);}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void merge(ItemMergeEvent e){track(e.getTarget());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void pickup(EntityPickupItemEvent e){if(e.getEntity() instanceof Player p)enqueue(p,true,false);}
    @EventHandler(priority=EventPriority.MONITOR) public void entities(EntitiesLoadEvent e){if(cfg.ground())for(Entity entity:e.getEntities())if(entity instanceof Item item)track(item);}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void place(BlockPlaceEvent e){
        if(!cfg.placed()||!(e.getBlockPlaced().getState() instanceof Skull skull)||skull.getPlayerProfile()==null)return;
        HeadExtractor.fromProperties(skull.getPlayerProfile().getProperties()).ifPresent(h->engine.observe(new Observation(h,Source.PLACED,System.currentTimeMillis())));
    }
    @Override public void close(){if(ticker!=null)ticker.cancel();HandlerList.unregisterAll(this);work.clear();groundIds.clear();groundWork.clear();chunks.clear();sharedViews.clear();}
}
