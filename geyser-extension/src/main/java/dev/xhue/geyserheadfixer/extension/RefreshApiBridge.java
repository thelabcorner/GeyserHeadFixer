package dev.xhue.geyserheadfixer.extension;

import org.geysermc.geyser.api.GeyserApi;
import org.geysermc.geyser.api.connection.GeyserConnection;
import org.geysermc.geyser.api.pack.PathPackCodec;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;

/** Reflects only an explicitly exposed, public refresh/stale API. Never invokes stock internals. */
final class RefreshApiBridge {
    record View(String generation,Set<String> registered,Set<String> readyHashes) {
        View {registered=Set.copyOf(registered);readyHashes=Set.copyOf(readyHashes);}
    }
    private final Object api;
    private final Method refresh;
    private final Object[] arguments;
    private final Method stale;
    private final String mode;
    private RefreshApiBridge(Object api,Method refresh,Object[] args,Method stale,String mode){
        this.api=api;this.refresh=refresh;this.arguments=args;this.stale=stale;this.mode=mode;
    }
    static Optional<RefreshApiBridge> detect(GeyserApi api,boolean scoped){
        Class<?> scope=null;
        try{scope=Class.forName("org.geysermc.geyser.api.util.CustomContentScope",false,GeyserApi.class.getClassLoader());}
        catch(ClassNotFoundException|LinkageError ignored){}
        return detect(api,GeyserApi.class,scope,GeyserConnection.class,scoped);
    }
    static Optional<RefreshApiBridge> detect(Object api,Class<?> contract,Class<?> scope,Class<?> connection,boolean scoped){
        try{
            Method method=null;Object[] args=new Object[0];String mode="full";
            if(scoped&&scope!=null&&scope.isEnum()){
                Object skulls=Arrays.stream(scope.getEnumConstants()).filter(v->((Enum<?>)v).name().equals("SKULLS")).findFirst().orElse(null);
                if(skulls!=null)try{
                    Method candidate=contract.getMethod("refreshCustomContent",Set.class);
                    if(CompletionStage.class.isAssignableFrom(candidate.getReturnType())){
                        method=candidate;args=new Object[]{Set.of(skulls)};mode="skulls";
                    }
                }catch(NoSuchMethodException ignored){}
            }
            if(method==null)method=contract.getMethod("refreshCustomContent");
            if(!CompletionStage.class.isAssignableFrom(method.getReturnType()))return Optional.empty();
            Method stale=null;
            try{Method m=contract.getMethod("customContentStale",connection);if(m.getReturnType()==boolean.class||m.getReturnType()==Boolean.class)stale=m;}
            catch(NoSuchMethodException ignored){}
            return Optional.of(new RefreshApiBridge(api,method,args,stale,mode));
        }catch(ReflectiveOperationException|LinkageError|RuntimeException e){return Optional.empty();}
    }
    String mode(){return mode;}
    CompletionStage<?> refresh(){
        try{
            Object result=refresh.invoke(api,arguments);
            if(result instanceof CompletionStage<?> stage)return stage;
            return CompletableFuture.failedFuture(new IllegalStateException("refresh returned no completion future"));
        }catch(InvocationTargetException e){return CompletableFuture.failedFuture(e.getCause());}
        catch(ReflectiveOperationException|LinkageError|RuntimeException e){return CompletableFuture.failedFuture(e);}
    }
    boolean stale(Object connection){
        if(stale==null)return false;
        try{return Boolean.TRUE.equals(stale.invoke(api,connection));}
        catch(ReflectiveOperationException|LinkageError|RuntimeException e){return false;}
    }
    /**
     * Version-gated optional read-only proof from the fork's published generation.
     * No private access, no mutation, and no fallback to stale global registries.
     */
    Optional<View> published(){
        try{
            Object manager=api.getClass().getMethod("getCustomContentManager").invoke(api);
            Object generation=manager.getClass().getMethod("current").invoke(manager);
            Object id=generation.getClass().getMethod("id").invoke(generation);
            Object raw=generation.getClass().getMethod("customSkulls").invoke(generation);
            Object packs=generation.getClass().getMethod("resourcePacks").invoke(generation);
            if(!(raw instanceof Map<?,?> map)||!(packs instanceof Map<?,?> packMap)||id==null)return Optional.empty();
            if(!map.isEmpty()&&packMap.isEmpty())return Optional.empty();
            Set<String> values=new HashSet<>();
            for(Object key:map.keySet())if(key instanceof String hash)values.add(hash);
            Set<String> ready=new HashSet<>();
            for(Object holder:packMap.values()){
                try{
                    Object codec=holder.getClass().getMethod("codec").invoke(holder);
                    if(codec instanceof PathPackCodec pathCodec)ready.addAll(PackEvidence.covered(pathCodec.path(),values));
                }catch(ReflectiveOperationException|LinkageError|RuntimeException ignored){}
            }
            return Optional.of(new View(id.toString(),values,ready));
        }catch(ReflectiveOperationException|LinkageError|RuntimeException e){return Optional.empty();}
    }
}
