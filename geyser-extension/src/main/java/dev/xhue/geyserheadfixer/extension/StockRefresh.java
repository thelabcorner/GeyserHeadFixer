package dev.xhue.geyserheadfixer.extension;

import dev.xhue.geyserheadfixer.core.*;
import org.geysermc.geyser.api.GeyserApi;
import org.geysermc.geyser.api.pack.PathPackCodec;
import java.lang.reflect.*;
import java.nio.file.*;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.ZipOutputStream;
import static dev.xhue.geyserheadfixer.extension.StockReflect.*;

/**
 * Opt-in, exact-artifact stock maintenance experiment. No connected clients are migrated.
 * Only additive skull changes; other custom block/item producers are excluded. It does
 * not fire the skull, block, or pack definition events. The stock item populator still
 * re-fires the item event, hence the strict sole-extension and custom-content guards.
 */
final class StockRefresh {
    private static final String PREFIX="org.geysermc.geyser.";
    static final String ARTIFACT_SHA="a480e97a6c55611dcd39ff8325b9b589f03b64cd3c0be64eb556da28c08dbf9a";
    private static final Set<Integer> PROTOCOLS=Set.of(2168,2193,2225,2259);
    record Result(boolean published,boolean coldRestart,String message,RefreshApiBridge.View view,StartupRegistration.Plan plan){}
    private record Saved(Object registry,Object original,Object staged){}
    private final HeadFixerExtension owner;
    private final GeyserApi api;
    private final Object lifecycle=new Object();
    private volatile boolean reloading,disabled,fenced;
    private Boolean exactArtifact;
    private int serial;
    StockRefresh(HeadFixerExtension owner,GeyserApi api){this.owner=owner;this.api=api;}
    boolean fenced(){return fenced;}
    void beforeReload(){reloading=true;synchronized(lifecycle){/* Wait only for the bounded, network-free mutation phase. */}}
    void afterReload(){reloading=false;if(disabled)owner.logger().warning("Experimental stock maintenance failed earlier; ordinary reload is not recovery. Cold restart Geyser.");}
    Result refresh(StartupRegistration.Plan requested,GenerationLedger.Receipt previous,GenerationLedger ledger){
        if(disabled)return blocked("previous stock refresh failed; cold restart required",true);
        try{
            Object instance;
            try{instance=exactInstance();}
            catch(Exception|LinkageError unsupported){return blocked("experimental stock unsupported: "+reason(unsupported)+"; use cold startup",true);}
            require(!reloading&&!Boolean.TRUE.equals(call(instance,"isReloading"))&&!Boolean.TRUE.equals(call(instance,"isShuttingDown")),"Geyser lifecycle changing");
            require(api.extensionManager().extensions().stream().allMatch(e->e==owner),"other Geyser extensions loaded");
            require(!requested.fallback()&&requested.hashes().containsAll(previous.submitted()),"stock refresh is add-only; removals need cold restart");
            List<String> delta=requested.hashes().stream().filter(h->!previous.submitted().contains(h)).limit(16).toList();
            require(!delta.isEmpty(),"no additive stock refresh");
            List<String> all=new ArrayList<>(previous.submitted());all.addAll(delta);Collections.sort(all);
            require(all.size()<=512,"stock experimental generation limited to 512 skulls");
            require(all.stream().map(h->h.substring(0,32)).distinct().count()==all.size(),"stock skull pack filename-prefix collision");
            StartupRegistration.Plan plan=new StartupRegistration.Plan(all,requested.deferred()+requested.hashes().size()-all.size(),false,"bounded stock batch");
            if(((Number)call(call(instance,"getSessionManager"),"size")).intValue()!=0)return blocked("waiting for zero Bedrock sessions",false);
            Path cache=api.configDirectory().resolve("cache/player_skulls").toAbsolutePath().normalize();
            // Network waits are outside the lifecycle and admission gates.
            Map<String,byte[]> prepared=StockTextureCache.prepare(delta,cache);
            synchronized(lifecycle){
                require(!reloading&&!Boolean.TRUE.equals(call(instance,"isReloading"))&&!Boolean.TRUE.equals(call(instance,"isShuttingDown")),"Geyser lifecycle changing");
                return publish(instance,cache,prepared,plan,previous,ledger);
            }
        }catch(Exception|LinkageError e){return blocked("stock refresh deferred: "+reason(e),false);}
    }
    private Object exactInstance()throws Exception{
        Class<?> impl=type("GeyserImpl");
        Object instance=impl.getMethod("getInstance").invoke(null);
        require(instance==api,"unexpected Geyser API implementation");
        require("2dd8024".equals(String.valueOf(impl.getField("COMMIT").get(null)))||
            "2dd80243a92db52f0255fc763478f1555e2d096a".equals(String.valueOf(impl.getField("COMMIT").get(null))),"unverified stock commit");
        require("1360".equals(String.valueOf(impl.getField("BUILD_NUMBER").get(null))),"unverified stock build");
        if(exactArtifact==null){
            Path jar=Path.of(impl.getProtectionDomain().getCodeSource().getLocation().toURI());
            require(Files.isRegularFile(jar)&&!Files.isSymbolicLink(jar),"unverified Geyser code source");
            var md=MessageDigest.getInstance("SHA-256");
            try(var in=Files.newInputStream(jar)){byte[] b=new byte[65536];for(int n;(n=in.read(b))>=0;)if(n>0)md.update(b,0,n);}
            exactArtifact=ARTIFACT_SHA.equals(HexFormat.of().formatHex(md.digest()));
        }
        require(exactArtifact,"unverified stock artifact SHA-256");
        require(Boolean.TRUE.equals(call(call(call(instance,"config"),"gameplay"),"enableCustomContent")),"Geyser custom content disabled");
        return instance;
    }
    private Result publish(Object instance,Path cache,Map<String,byte[]> prepared,StartupRegistration.Plan plan,
                           GenerationLedger.Receipt previous,GenerationLedger ledger)throws Exception{
        var blocks=type("registry.BlockRegistries");var regs=type("registry.Registries");
        Path mappings=api.configDirectory().resolve("custom_mappings");
        if(Files.exists(mappings))try(var children=Files.walk(mappings)){
            require(children.noneMatch(x->Files.isRegularFile(x)&&x.getFileName().toString().endsWith(".json")),"external custom mappings present");
        }
        var pop=type("registry.populator.BlockRegistryPopulator");var packClass=type("pack.SkullResourcePackManager");
        var skullRegistry=reg(blocks,"CUSTOM_SKULLS");
        Map<Object,Object> oldSkulls=map(get(skullRegistry));
        require(oldSkulls.keySet().equals(Set.copyOf(previous.submitted())),"live skulls differ from receipt; cold restart required");
        require(((BitSet)get(reg(blocks,"NON_VANILLA_BLOCK_IDS"))).isEmpty(),"non-vanilla Java blocks");
        require(map(get(reg(blocks,"NON_VANILLA_BLOCK_STATE_OVERRIDES"))).isEmpty(),"non-vanilla block overrides present");
        // Official Geyser registers built-in vanilla overrides and blocks even without plugins.
        // Preserve the exact pre-existing definitions; the sole builtin item event listener is checked below.
        Object oldBlocks=get(reg(blocks,"CUSTOM_BLOCKS"));
        Set<Object> existingBlockData=new HashSet<>();
        for(Object skull:oldSkulls.values())existingBlockData.add(call(skull,"getCustomBlockData"));
        require(Array.getLength(oldBlocks)>=existingBlockData.size(),"missing skull custom block data");
        Set<Object> oldAllBlocks=new HashSet<>(Arrays.asList((Object[])oldBlocks));
        require(oldAllBlocks.containsAll(existingBlockData),"missing skull custom block data");
        var oldBlockMappings=map(get(reg(blocks,"BLOCKS")));
        var oldTags=map(get(reg(regs,"TAGS")));
        verifyItemSubscribers(instance);
        Map<Object,Object> oldItems=map(get(reg(regs,"ITEMS")));
        verifyItemIsolation(oldItems,existingBlockData);
        var oldOtherItems=otherItems(oldItems,existingBlockData);
        Map<Object,Object> oldSkins=new HashMap<>(map(packClass.getField("SKULL_SKINS").get(null)));
        var skinMap=map(packClass.getField("SKULL_SKINS").get(null));
        require(oldSkins.keySet().equals(oldSkulls.keySet()),"stock skin cache mismatch");
        for(var entry:oldSkins.entrySet()){
            require(entry.getValue() instanceof Path p&&p.toAbsolutePath().normalize().equals(cache.resolve(entry.getKey()+".png"))&&
                Files.isRegularFile(p)&&!Files.isSymbolicLink(p),"missing or unexpected active skull texture");
        }
        require(!Files.isSymbolicLink(cache)&&!Files.isSymbolicLink(cache.getParent()),"symlinked skull cache");
        Path pack=cache.getParent().resolve("player_skulls.mcpack");
        require(!Files.isSymbolicLink(pack),"symlinked skull pack");
        byte[] oldPack=null;
        if(Files.exists(pack)){
            require(Files.size(pack)<=32*1024*1024,"stock pack backup cap exceeded");oldPack=Files.readAllBytes(pack);
        }
        var packRegistry=reg(regs,"RESOURCE_PACKS");
        Map<Object,Object> oldPacks=map(get(packRegistry));
        Object oldHolder=null,oldKey=null;
        for(var entry:oldPacks.entrySet()){
            Object codec=call(entry.getValue(),"codec");
            if(codec instanceof PathPackCodec p&&p.path().toAbsolutePath().normalize().equals(pack)){
                require(oldHolder==null,"duplicate skull pack holders");oldHolder=entry.getValue();oldKey=entry.getKey();
            }
        }
        require(oldSkulls.isEmpty() ? oldHolder==null : oldHolder!=null&&oldPack!=null&&PackEvidence.covered(pack,previous.submitted()).containsAll(previous.submitted()),
            "existing pack not verified");
        var javaItems=type("registry.java.BuiltInJavaRegistries").getField("ITEM").get(null);
        int itemSize=((Number)call(javaItems,"size")).intValue();
        List<Saved> saved=new ArrayList<>();
        for(String name:List.of("CUSTOM_SKULLS","CUSTOM_BLOCKS","BLOCKS","JAVA_BLOCK_STATE_IDENTIFIER_TO_ID","WATERLOGGED","INTERACTIVE","INTERACTIVE_MAY_BUILD")){
            Object registry=reg(blocks,name),value=get(registry);
            saved.add(new Saved(registry,value,name.equals("CUSTOM_SKULLS")?new HashMap<>(oldSkulls):cloneValue(value)));
        }
        for(String name:List.of("ITEMS","TAGS","RESOURCE_PACKS")){
            Object registry=reg(regs,name),value=get(registry);saved.add(new Saved(registry,value,cloneValue(value)));
        }
        Field raw=fieldOf(pop,"BLOCKS_NBT"),javaSize=fieldOf(pop,"JAVA_BLOCKS_SIZE"),minimum=fieldOf(pop,"MIN_CUSTOM_RUNTIME_ID");
        Object oldRaw=raw.get(null),oldSize=javaSize.get(null),oldMinimum=minimum.get(null);
        @SuppressWarnings("unchecked") Set<Object> errored=(Set<Object>)fieldOf(pop,"ERRORED_IDS").get(null);
        Set<Object> oldErrors=new HashSet<>(errored);
        List<Path> created=new ArrayList<>();Path candidate=null;
        boolean mutated=false,packReplaced=false;
        StockIngress ingress=null;
        try{
            fenced=true;
            ingress=StockIngress.acquire(instance,api.getClass().getClassLoader());
            require(!reloading&&!Boolean.TRUE.equals(call(instance,"isReloading"))&&!Boolean.TRUE.equals(call(instance,"isShuttingDown")),"Geyser lifecycle changing");
            require(oldSkulls==get(skullRegistry)&&oldItems==get(reg(regs,"ITEMS"))&&oldPacks==get(packRegistry),"registry changed during preflight");
            owner.logger().info("Experimental stock refresh: "+ingress.count()+" transport barrier(s) held; zero connected or unauthenticated Bedrock peers.");
            Files.createDirectories(cache);
            for(var entry:prepared.entrySet()){
                Path target=cache.resolve(entry.getKey()+".png");
                if(!Files.exists(target)){
                    Path temp=Files.createTempFile(cache,"ghf-",".tmp");
                    try{Files.write(temp,entry.getValue());Files.move(temp,target,StandardCopyOption.ATOMIC_MOVE);created.add(target);}
                    finally{Files.deleteIfExists(temp);}
                }else{
                    require(!Files.isSymbolicLink(target)&&Files.size(target)<=1_048_576,"cache changed while staging");
                    StockTextureCache.verifyCache(Files.readAllBytes(target));
                }
            }
            ingress.verify(instance);
            mutated=true;
            for(Saved s:saved)set(s.registry,s.staged);
            var skulls=map(get(skullRegistry));
            var ctor=type("registry.type.CustomSkull").getConstructor(String.class);
            for(String hash:prepared.keySet()){
                require(!skulls.containsKey(hash),"unexpected duplicate skull");
                skulls.put(hash,ctor.newInstance(hash));skinMap.put(hash,cache.resolve(hash+".png"));
            }
            Object array=Array.newInstance(oldBlocks.getClass().componentType(),Array.getLength(oldBlocks)+prepared.size());
            System.arraycopy(oldBlocks,0,array,0,Array.getLength(oldBlocks));
            int at=Array.getLength(oldBlocks);for(String hash:prepared.keySet())Array.set(array,at++,call(skulls.get(hash),"getCustomBlockData"));
            set(reg(blocks,"CUSTOM_BLOCKS"),array);
            stage(pop,"INIT_JAVA");stage(pop,"INIT_BEDROCK");stage(pop,"POST_INIT");
            // Registration and subscriber-cache invalidation are serialized on this exact
            // stock bus's subscriber map. Check the concrete event's full dispatch list,
            // including ancestor subscriptions, and run only the built-in Geyser registrar.
            Object bus=call(instance,"eventBus");
            synchronized(field(bus,"subscribers")){
                verifyItemSubscribers(instance);
                callStatic("registry.populator.ItemRegistryPopulator","populate");
                verifyItemSubscribers(instance);
            }
            callStatic("registry.populator.TagRegistryPopulator","populate");
            require(((Number)call(javaItems,"size")).intValue()==itemSize,"Java item registry changed");
            verifyMappings(blocks,regs,skulls);
            Set<Object> newSkullBlocks=new HashSet<>();for(Object skull:skulls.values())newSkullBlocks.add(call(skull,"getCustomBlockData"));
            require(oldOtherItems.equals(otherItems(map(get(reg(regs,"ITEMS"))),newSkullBlocks)),"non-skull item identifiers changed");
            verifyVanilla(oldBlockMappings,oldItems,oldTags,blocks,regs);
            // The stock pack has private pure ZIP writers. Use them on a staged file rather than
            // deleting the previous archive or re-firing the global resource-pack lifecycle event.
            candidate=Files.createTempFile(pack.getParent(),"player_skulls.candidate-",".mcpack");
            try(ZipOutputStream zip=new ZipOutputStream(Files.newOutputStream(candidate))){
                for(String name:List.of("addBaseResources","addSkinTextures","addAttachables")){
                    Method writer=packClass.getDeclaredMethod(name,ZipOutputStream.class);
                    require(writer.trySetAccessible(),"pack writer unavailable");writer.invoke(null,zip);
                }
            }
            require(Files.size(candidate)<=32*1024*1024&&PackEvidence.covered(candidate,plan.hashes()).containsAll(plan.hashes()),"candidate pack omitted skull assets");
            ingress.verify(instance);
            require(!Boolean.TRUE.equals(call(instance,"isShuttingDown")),"Geyser shutting down");
            Files.move(candidate,pack,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);packReplaced=true;
            Object builder=type("registry.loader.ResourcePackLoader").getMethod("readPack",Path.class).invoke(null,pack);
            Object newPack=call(builder,"build");
            Class<?> packType=type("pack.GeyserResourcePack");
            Object holder=oldHolder==null?type("pack.ResourcePackHolder").getMethod("of",packType).invoke(null,newPack):
                invoke(oldHolder,"withPack",new Class<?>[]{packType},newPack);
            Object newKey=call(holder,"uuid");
            require(!Objects.equals(newKey,oldKey),"skull pack UUID did not change");
            var stagedPacks=map(get(packRegistry));
            if(oldKey!=null)stagedPacks.remove(oldKey);
            require(!stagedPacks.containsKey(newKey),"resource pack UUID collision");stagedPacks.put(newKey,holder);
            require(PackEvidence.covered(pack,plan.hashes()).containsAll(plan.hashes()),"published pack omitted skull assets");
            ingress.verify(instance);
            ledger.save(new GenerationLedger.Receipt(1,RegistrationPlanner.digest(plan.hashes()),plan.hashes(),System.currentTimeMillis()));
            serial++;
            var view=new RefreshApiBridge.View("experimental-stock-"+serial,Set.copyOf(plan.hashes()),Set.copyOf(plan.hashes()));
            try{ingress.close();ingress=null;fenced=false;}
            catch(Exception releaseFailure){
                // Publication and durable receipt already verified. Do not roll them back after any
                // listener may have reopened; the validated generation remains consistent for new peers.
                disabled=true;owner.logger().severe("Stock refresh published, but admission reopen incomplete; cold restart required",releaseFailure);
                return new Result(true,true,"verified generation; admission reopening uncertain; cold restart required",view,plan);
            }
            owner.logger().info("Experimental stock refresh verified "+skulls.size()+" skulls across four protocols; admission reopened; real client rendering unverified.");
            return new Result(true,false,"verified experimental stock refresh "+serial+"; new logins may receive pack",view,plan);
        }catch(Throwable e){
            boolean clean=true;
            // A changed registry is never silently exposed after a failure; best-effort restoration
            // cannot prove untracked side effects of stock ItemRegistryPopulator's callbacks.
            if(mutated){
                for(int i=saved.size()-1;i>=0;i--)try{var s=saved.get(i);set(s.registry,s.original);require(get(s.registry)==s.original,"rollback identity mismatch");}catch(Exception x){clean=false;e.addSuppressed(x);}
                try{skinMap.clear();skinMap.putAll(oldSkins);raw.set(null,oldRaw);javaSize.set(null,oldSize);minimum.set(null,oldMinimum);errored.clear();errored.addAll(oldErrors);}catch(Exception x){clean=false;e.addSuppressed(x);}
                if(packReplaced)try{
                    if(oldPack==null)Files.deleteIfExists(pack);else{
                        Path tmp=Files.createTempFile(pack.getParent(),"player_skulls.rollback-",".tmp");
                        try{Files.write(tmp,oldPack);Files.move(tmp,pack,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}finally{Files.deleteIfExists(tmp);}
                        require(Arrays.equals(oldPack,Files.readAllBytes(pack)),"rollback pack mismatch");
                    }
                }catch(Exception x){clean=false;e.addSuppressed(x);}
                try{ledger.save(previous);}catch(Exception x){clean=false;e.addSuppressed(x);}
            }
            for(Path p:created)try{Files.deleteIfExists(p);}catch(Exception x){clean=false;e.addSuppressed(x);}
            if(mutated||!clean||e instanceof StockIngress.Uncertain){
                disabled=true;if(ingress!=null)ingress.retain();
                owner.logger().severe("Experimental stock refresh failed; admission remains fenced. Cold restart required. Restoration "+(clean?"verified references/pack":"incomplete"),e);
                return blocked("stock refresh failed: "+reason(e)+"; admission fenced; cold restart required",true);
            }
            try{if(ingress!=null)ingress.close();fenced=false;}catch(Exception x){
                disabled=true;owner.logger().severe("Experimental stock ingress could not be restored; cold restart required",x);
                return blocked("stock ingress restore failed; cold restart required",true);
            }
            return blocked("stock refresh deferred: "+reason(e),false);
        }finally{if(candidate!=null)try{Files.deleteIfExists(candidate);}catch(IOException ignored){}}
    }
    private Map<Object,Set<String>> otherItems(Map<Object,Object> mappings,Set<Object> skullBlocks)throws Exception{
        Set<String> identifiers=new HashSet<>();for(Object b:skullBlocks)identifiers.add(String.valueOf(call(b,"identifier")));
        Map<Object,Set<String>> result=new HashMap<>();
        for(var entry:mappings.entrySet()){
            Set<String> other=new HashSet<>();
            for(Object id:map(call(entry.getValue(),"getCustomIdMappings")).values())if(!identifiers.contains(id))other.add(String.valueOf(id));
            result.put(entry.getKey(),other);
        }
        return result;
    }
    private void verifyItemIsolation(Map<Object,Object> items,Set<Object> skullBlocks)throws Exception{
        for(Object mapping:items.values()){
            require(((Set<?>)call(mapping,"getNonVanillaCustomItemIds")).isEmpty(),"non-vanilla Java items present");
            require(map(call(mapping,"getCustomBlockItemDefinitions")).keySet().containsAll(skullBlocks),"missing skull custom block items");
        }
    }
    private void verifyMappings(Class<?> blocks,Class<?> regs,Map<Object,Object> skulls)throws Exception{
        var blockMappings=map(get(reg(blocks,"BLOCKS")));var itemMappings=map(get(reg(regs,"ITEMS")));
        require(blockMappings.keySet().equals(PROTOCOLS)&&itemMappings.keySet().equals(PROTOCOLS),"protocol coverage mismatch");
        Set<Object> allBlocks=new HashSet<>();for(Object skull:skulls.values())allBlocks.add(call(skull,"getCustomBlockData"));
        verifyItemIsolation(itemMappings,allBlocks);
        for(Object protocol:PROTOCOLS){
            Object bm=blockMappings.get(protocol),im=itemMappings.get(protocol);
            var states=map(call(bm,"getCustomBlockStateDefinitions"));
            var itemByBlock=map(call(im,"getCustomBlockItemDefinitions"));
            var reverseItems=map(call(im,"getItemDefinitions"));
            Map<Object,Integer> stateCounts=new HashMap<>();
            for(var entry:states.entrySet()){
                Object block=call(entry.getKey(),"block");
                if(allBlocks.contains(block))stateCounts.merge(block,1,Integer::sum);
                Object value=entry.getValue();int id=((Number)call(value,"getRuntimeId")).intValue();
                require(invoke(bm,"getDefinition",new Class<?>[]{int.class},id)==value,"block reverse lookup mismatch");
            }
            for(Object block:allBlocks){
                require(stateCounts.getOrDefault(block,0)==21,"missing skull block states for protocol "+protocol);
                Object id=itemByBlock.get(block);
                require(id!=null&&"DATA_DRIVEN".equals(String.valueOf(call(id,"getVersion")))&&Boolean.TRUE.equals(call(id,"isComponentBased")),"skull item definition incomplete");
                int runtime=((Number)call(id,"getRuntimeId")).intValue();
                require(reverseItems.get(runtime)==id&&Objects.equals(call(id,"getIdentifier"),call(block,"identifier")),"item reverse lookup mismatch");
            }
        }
        owner.logger().info("Stock refresh proof: all "+(skulls.size()*21)+" skull states per protocol and skull item reverse lookups verified.");
    }
    private void verifyItemSubscribers(Object instance)throws Exception{
        Object bus=call(instance,"eventBus");
        Class<?> event=type("registry.populator.CustomItemRegistryPopulator$1");
        Method sorted=null;
        for(Class<?> c=bus.getClass();c!=null;c=c.getSuperclass())try{
            sorted=c.getDeclaredMethod("sortedSubscribers",Class.class);break;
        }catch(NoSuchMethodException ignored){}
        require(sorted!=null&&sorted.trySetAccessible(),"cannot inspect full item event dispatch list");
        List<?> subscribers=(List<?>)sorted.invoke(bus,event);
        require(subscribers.size()==1&&call(subscribers.get(0),"owner")==instance,"non-builtin item event listeners present");
    }
    private void verifyVanilla(Map<Object,Object> oldBlocks,Map<Object,Object> oldItems,Map<Object,Object> oldTags,Class<?> blocks,Class<?> regs)throws Exception{
        var newBlocks=map(get(reg(blocks,"BLOCKS")));var newItems=map(get(reg(regs,"ITEMS")));var newTags=map(get(reg(regs,"TAGS")));
        for(Object protocol:PROTOCOLS){
            Object before=oldBlocks.get(protocol),after=newBlocks.get(protocol);
            for(String accessor:List.of("getJavaToBedrockBlocks","getJavaToVanillaBedrockBlocks")){
                Object a=call(before,accessor),b=call(after,accessor);
                require(Array.getLength(a)==Array.getLength(b),"Java state count changed");
                for(int i=0;i<Array.getLength(a);i++){
                    Object first=Array.get(a,i),second=Array.get(b,i);
                    require(first==second||(first!=null&&second!=null&&Objects.equals(call(first,"getState"),call(second,"getState"))),"Java block state mapping changed at "+i);
                }
            }
            var prevStates=map(call(before,"getCustomBlockStateDefinitions"));var nextStates=map(call(after,"getCustomBlockStateDefinitions"));
            for(var entry:prevStates.entrySet()){
                Object newValue=nextStates.get(entry.getKey());
                require(newValue!=null&&Objects.equals(call(entry.getValue(),"getState"),call(newValue,"getState")),"prior custom block state changed");
            }
            Object a=call(oldItems.get(protocol),"getItems"),b=call(newItems.get(protocol),"getItems");
            require(Array.getLength(a)==Array.getLength(b),"Java item mapping count changed");
            for(int i=0;i<Array.getLength(a);i++){
                Object first=Array.get(a,i),second=Array.get(b,i);
                if(first==second)continue;
                require(first!=null&&second!=null&&Objects.equals(call(first,"getBedrockIdentifier"),call(second,"getBedrockIdentifier"))&&
                    call(first,"getJavaItem")==call(second,"getJavaItem"),"Java item mapping changed at "+i);
            }
            require(tags(oldTags.get(protocol)).equals(tags(newTags.get(protocol))),"Java item tags changed");
            require(((Collection<?>)call(oldItems.get(protocol),"getCreativeItemGroups")).size()==((Collection<?>)call(newItems.get(protocol),"getCreativeItemGroups")).size(),"creative groups changed");
            require(((Collection<?>)call(oldItems.get(protocol),"getCreativeItems")).size()<=((Collection<?>)call(newItems.get(protocol),"getCreativeItems")).size(),"creative items lost");
        }
        owner.logger().info("Stock refresh proof: all vanilla Java state and item identifiers, prior custom states, tags and creative group counts preserved.");
    }
    private Map<String,String> tags(Object value){
        Map<String,String> out=new HashMap<>();for(var entry:map(value).entrySet())out.put(Arrays.toString((int[])entry.getKey()),String.valueOf(entry.getValue()));return out;
    }
    private Result blocked(String text,boolean cold){return new Result(false,cold,text,null,null);}
    private static String reason(Throwable t){while(t instanceof InvocationTargetException&&t.getCause()!=null)t=t.getCause();return t.getClass().getSimpleName()+": "+String.valueOf(t.getMessage());}
    private Class<?> type(String name)throws ClassNotFoundException{return Class.forName(PREFIX+name,false,api.getClass().getClassLoader());}
    private Object reg(Class<?> c,String name)throws Exception{return c.getField(name).get(null);}
    private Object get(Object registry)throws Exception{return call(registry,"get");}
    private void set(Object registry,Object v)throws Exception{invoke(registry,"set",new Class<?>[]{Object.class},v);}
    private void callStatic(String type,String method)throws Exception{type(type).getMethod(method).invoke(null);}
    private void stage(Class<?> pop,String name)throws Exception{
        Class<?> stage=type("registry.populator.BlockRegistryPopulator$Stage");
        Object value=Arrays.stream(stage.getEnumConstants()).filter(x->((Enum<?>)x).name().equals(name)).findFirst().orElseThrow();
        pop.getMethod("populate",stage).invoke(null,value);
    }
}
