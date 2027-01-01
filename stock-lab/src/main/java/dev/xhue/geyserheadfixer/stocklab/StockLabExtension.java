package dev.xhue.geyserheadfixer.stocklab;

import org.geysermc.event.subscribe.Subscribe;
import org.geysermc.geyser.api.GeyserApi;
import org.geysermc.geyser.api.command.Command;
import org.geysermc.geyser.api.command.CommandSource;
import org.geysermc.geyser.api.event.bedrock.SessionLoginEvent;
import org.geysermc.geyser.api.event.connection.ConnectionRequestEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserDefineCommandsEvent;
import org.geysermc.geyser.api.extension.Extension;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipFile;

/**
 * Deliberately experimental, separate artifact. Exact stock commit, loopback only, zero sessions,
 * no non-vanilla Java IDs and no other Geyser extensions. Never intended for a production server.
 * A failed rebuild fences further connections until a cold restart, even if reference rollback succeeds.
 */
public final class StockLabExtension implements Extension {
    private static final String PREFIX="org.geysermc.geyser.";
    private final AtomicBoolean fenced=new AtomicBoolean();
    private final AtomicBoolean used=new AtomicBoolean();
    private volatile String result="Not run";
    @Subscribe public void connection(ConnectionRequestEvent e){if(fenced.get())e.setCancelled(true);}
    @Subscribe public void login(SessionLoginEvent e){if(fenced.get())e.setCancelled(true,"Experimental stock registry test in progress");}
    @Subscribe public void commands(GeyserDefineCommandsEvent event){
        event.register(Command.builder(this).source(CommandSource.class).name("status").description("Stock lab status")
            .permission("geyserheadfixer.stocklab").executor((source,command,args)->source.sendMessage(result+"; admission fenced="+fenced.get())).build());
        event.register(Command.builder(this).source(CommandSource.class).name("rebuild").description("Disposable loopback-only stock skull rebuild")
            .permission("geyserheadfixer.stocklab").executor((source,command,args)->{
                if(!source.isConsole()){source.sendMessage("Console only.");return;}
                if(args.length!=1||!args[0].matches("[a-fA-F0-9]{32,64}")){source.sendMessage("Usage: /geyserheadfixerstocklab rebuild <expected-new-hash>");return;}
                if(!Boolean.getBoolean("geyserheadfixer.stockLab")){source.sendMessage("Disabled: requires explicit stockLab JVM flag on a disposable loopback fixture.");return;}
                if(!used.compareAndSet(false,true)){source.sendMessage("One experiment per cold boot.");return;}
                fenced.set(true);
                String hash=args[0].toLowerCase(Locale.ROOT);
                CompletableFuture.runAsync(()->run(hash)).exceptionally(error->{result="FAILED; cold restart required";logger().error("Stock lab aborted; login fence remains closed",error);return null;});
                source.sendMessage("Lab probe queued. No player connections permitted during experiment.");
            }).build());
    }
    private void run(String expected){
        List<Saved> saved=new ArrayList<>();
        Map<Object,Object> oldSkins=null, skinMap=null;
        Path pack=null;byte[] oldPack=null;
        boolean changed=false;
        try{
            GeyserApi api=geyserApi();
            require("127.0.0.1".equals(api.bedrockListener().address()),"loopback only");
            require(api.extensionManager().extensions().stream().allMatch(e->Set.of("GeyserHeadFixer","GeyserHeadFixerStockLab").contains(e.name())),"unexpected extension present");
            Class<?> impl=type("GeyserImpl");String commit=String.valueOf(impl.getField("COMMIT").get(null));
            require(commit.startsWith("2dd8024"),"not the pinned stock commit: "+commit);
            Object instance=impl.getMethod("getInstance").invoke(null);
            require(sessions(instance)==0,"active or pending Bedrock sessions");
            Class<?> blocks=type("registry.BlockRegistries"), regs=type("registry.Registries");
            require(((BitSet)get(reg(blocks,"NON_VANILLA_BLOCK_IDS"))).isEmpty(),"non-vanilla Java blocks present");
            Map<?,?> oldItems=asMap(get(reg(regs,"ITEMS")));
            for(Object mappings:oldItems.values())require(((Set<?>)invoke(mappings,"getNonVanillaCustomItemIds")).isEmpty(),"non-vanilla Java items present");
            Map<?,?> priorSkulls=asMap(get(reg(blocks,"CUSTOM_SKULLS")));
            require(!priorSkulls.containsKey(expected),"expected hash already registered");
            Set<?> oldHashes=Set.copyOf(priorSkulls.keySet());
            Object oldBlocks=get(reg(blocks,"CUSTOM_BLOCKS"));
            Set<String> oldSkullIds=new HashSet<>();
            for(Object skull:priorSkulls.values())oldSkullIds.add(String.valueOf(invoke(invoke(skull,"getCustomBlockData"),"identifier")));
            Class<?> javaRegistries=type("registry.java.BuiltInJavaRegistries");
            Object javaItems=javaRegistries.getField("ITEM").get(null);
            int itemSize=((Number)invoke(javaItems,"size")).intValue();
            // Resolve clone/set contracts and snapshot before first mutation.
            for(String field:List.of("CUSTOM_SKULLS","CUSTOM_BLOCKS","BLOCKS","JAVA_BLOCK_STATE_IDENTIFIER_TO_ID","WATERLOGGED","INTERACTIVE","INTERACTIVE_MAY_BUILD")){
                Object registry=reg(blocks,field);Object value=get(registry);saved.add(new Saved(registry,value,cloneValue(value)));
            }
            for(String field:List.of("ITEMS","TAGS","RESOURCE_PACKS")){
                Object registry=reg(regs,field);Object value=get(registry);saved.add(new Saved(registry,value,cloneValue(value)));
            }
            skinMap=(Map<Object,Object>)type("pack.SkullResourcePackManager").getField("SKULL_SKINS").get(null);
            oldSkins=new HashMap<>(skinMap);
            pack=api.configDirectory().resolve("cache/player_skulls.mcpack");
            if(Files.exists(pack)){require(Files.size(pack)<32*1024*1024,"pack exceeds lab backup cap");oldPack=Files.readAllBytes(pack);}
            require(sessions(instance)==0,"session entered during preflight");
            changed=true;
            for(Saved s:saved)set(s.registry,s.staged);
            // Reuse stock event collection and skin loader, but preserve all non-skull custom block definitions.
            callStatic("registry.populator.CustomSkullRegistryPopulator","populate");
            Map<?,?> newSkulls=asMap(get(reg(blocks,"CUSTOM_SKULLS")));
            require(newSkulls.containsKey(expected),"new hash missing after skull populate");
            require(newSkulls.keySet().containsAll(oldHashes),"an existing skull disappeared");
            List<Object> newBlocks=new ArrayList<>();
            for(int i=0;i<Array.getLength(oldBlocks);i++){
                Object block=Array.get(oldBlocks,i);
                if(!oldSkullIds.contains(String.valueOf(invoke(block,"identifier"))))newBlocks.add(block);
            }
            for(Object skull:newSkulls.values())newBlocks.add(invoke(skull,"getCustomBlockData"));
            Object array=Array.newInstance(oldBlocks.getClass().componentType(),newBlocks.size());
            for(int i=0;i<newBlocks.size();i++)Array.set(array,i,newBlocks.get(i));
            set(reg(blocks,"CUSTOM_BLOCKS"),array);
            stage("INIT_JAVA");stage("INIT_BEDROCK");stage("POST_INIT");
            // No custom block event rerun, and no Java bootstrap/freeze bypass. Item events DO rerun.
            callStatic("registry.populator.ItemRegistryPopulator","populate");
            callStatic("registry.populator.TagRegistryPopulator","populate");
            require(((Number)invoke(javaItems,"size")).intValue()==itemSize,"Java item registry size changed");
            require(sessions(instance)==0,"session entered during rebuild");
            Map<?,?> blockMappings=asMap(get(reg(blocks,"BLOCKS"))),itemMappings=asMap(get(reg(regs,"ITEMS")));
            require(blockMappings.keySet().equals(itemMappings.keySet()),"protocol mapping set mismatch");
            Object block=invoke(newSkulls.get(expected),"getCustomBlockData");
            Object state=invoke(block,"defaultBlockState");
            for(Object protocol:blockMappings.keySet()){
                Object bm=blockMappings.get(protocol),im=itemMappings.get(protocol);
                Object bd=asMap(invoke(bm,"getCustomBlockStateDefinitions")).get(state);
                Object id=asMap(invoke(im,"getCustomBlockItemDefinitions")).get(block);
                require(bd!=null&&id!=null,"missing new skull mapping for protocol "+protocol);
                int runtime=((Number)invoke(id,"getRuntimeId")).intValue();
                require(asMap(invoke(im,"getItemDefinitions")).get(runtime)==id,"item reverse lookup mismatch");
                int bruntime=((Number)invoke(bd,"getRuntimeId")).intValue();
                Object lookup=bm.getClass().getMethod("getDefinition",int.class).invoke(bm,bruntime);
                require(lookup==bd,"block reverse lookup mismatch");
                logger().info("Stock lab: protocol "+protocol+" verified skull block/runtime "+bruntime+" and item/runtime "+runtime);
            }
            Object packRegistry=reg(regs,"RESOURCE_PACKS");invoke(packRegistry,"load");
            require(Files.exists(pack),"skull pack not generated");
            try(ZipFile zip=new ZipFile(pack.toFile())){
                require(zip.getEntry("skull_resource_pack/textures/blocks/"+expected.substring(0,32)+".png")!=null,"missing skull texture");
                require(zip.getEntry("skull_resource_pack/attachables/"+expected.substring(0,32)+".json")!=null,"missing skull attachable");
            }
            require(sessions(instance)==0,"session entered before publication");
            result="LAB PASS: "+newSkulls.size()+" skulls across "+blockMappings.size()+" protocols plus regenerated pack; no player rendering tested; cold restart recommended";
            logger().info(result);
            // Keep admission fenced: this is a lab proof, not a production service.
        }catch(Throwable failure){
            if(changed){
                for(int i=saved.size()-1;i>=0;i--)try{Saved s=saved.get(i);set(s.registry,s.original);}catch(Exception ignored){}
                if(skinMap!=null&&oldSkins!=null)try{skinMap.clear();skinMap.putAll(oldSkins);}catch(Exception ignored){}
                if(pack!=null&&oldPack!=null)try{Files.write(pack,oldPack);}catch(Exception ignored){}
            }
            result="LAB FAILED: "+root(failure).getClass().getSimpleName()+": "+root(failure).getMessage()+"; keep login fence closed and cold restart";
            logger().error(result,root(failure));
        }
    }
    private record Saved(Object registry,Object original,Object staged){}
    private static Throwable root(Throwable t){while(t instanceof InvocationTargetException&&t.getCause()!=null)t=t.getCause();return t;}
    private static void require(boolean condition,String message){if(!condition)throw new IllegalStateException(message);}
    private Class<?> type(String name)throws ClassNotFoundException{return Class.forName(PREFIX+name,false,getClass().getClassLoader());}
    private Object reg(Class<?> type,String name)throws Exception{return type.getField(name).get(null);}
    private static Object invoke(Object o,String method)throws Exception{Method m=o.getClass().getMethod(method);if(!m.canAccess(o)&&!m.trySetAccessible())throw new IllegalAccessException(method);return m.invoke(o);}
    private static Object get(Object registry)throws Exception{return invoke(registry,"get");}
    private static void set(Object registry,Object value)throws Exception{Method m=registry.getClass().getMethod("set",Object.class);if(!m.canAccess(registry)&&!m.trySetAccessible())throw new IllegalAccessException("set");m.invoke(registry,value);}
    private static Map<?,?> asMap(Object value){if(!(value instanceof Map<?,?> m))throw new IllegalStateException("expected map");return m;}
    private static Object cloneValue(Object v)throws Exception{
        if(v.getClass().isArray()){int n=Array.getLength(v);Object a=Array.newInstance(v.getClass().componentType(),n);System.arraycopy(v,0,a,0,n);return a;}
        if(v instanceof BitSet b)return b.clone();
        if(v instanceof Map<?,?>){try{return v.getClass().getMethod("clone").invoke(v);}catch(NoSuchMethodException e){if(v instanceof HashMap<?,?> m)return m.clone();throw e;}}
        throw new IllegalStateException("unsupported registry snapshot type "+v.getClass().getName());
    }
    private int sessions(Object instance)throws Exception{return ((Number)invoke(invoke(instance,"getSessionManager"),"size")).intValue();}
    private void callStatic(String path,String method)throws Exception{type(path).getMethod(method).invoke(null);}
    private void stage(String name)throws Exception{
        Class<?> pop=type("registry.populator.BlockRegistryPopulator"),stage=type("registry.populator.BlockRegistryPopulator$Stage");
        Object value=Arrays.stream(stage.getEnumConstants()).filter(x->((Enum<?>)x).name().equals(name)).findFirst().orElseThrow();
        pop.getMethod("populate",stage).invoke(null,value);
    }
}
