package dev.xhue.geyserheadfixer.extension;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Exact-build stock ingress barrier. Built-in NetherNet admits validated offers on the
 * server channel event loop; its null-handler branch rejects offers before a child exists.
 * RakNet request-2 does not fire ConnectionRequestEvent: gate raw datagrams before the
 * proxy pipeline instead, and inspect the transport's unauthenticated child registry.
 * No connection is forcibly closed. Acquire/release run on the owning event loops.
 */
final class StockIngress implements AutoCloseable {
    static final class Uncertain extends Exception{Uncertain(String message,Throwable cause){super(message,cause);}}
    interface Gate { void install() throws Exception; void verify() throws Exception; void release() throws Exception; }
    private final List<Gate> gates=new ArrayList<>();
    private boolean retained;
    static StockIngress acquire(Object instance,ClassLoader loader)throws Exception{
        StockIngress g=new StockIngress();
        try{
            Object nether=StockReflect.call(instance,"getNetherNetServer");
            StockReflect.require(nether!=null,"NetherNet listener unavailable");
            Object config=StockReflect.call(StockReflect.call(StockReflect.call(instance,"config"),"bedrock"),"signaling");
            StockReflect.require("BUILTIN".equals(String.valueOf(StockReflect.call(config,"mode"))),"external/hybrid signaling unsupported");
            StockReflect.require(StockReflect.call(nether,"providerChannel")==null &&
                StockReflect.call(nether,"providerClient")==null,"external signaling active");
            Object channel=StockReflect.field(nether,"inbuiltChannel");
            StockReflect.require(channel!=null && bool(channel,"isActive"),"built-in NetherNet channel not active");
            g.gates.add(new NetherGate(channel));
            Object rak=StockReflect.call(instance,"getGeyserServer");
            if(rak!=null){
                Object futures=StockReflect.field(rak,"bootstrapFutures");
                StockReflect.require(futures!=null && Array.getLength(futures)>0,"missing RakNet listeners");
                for(int i=0;i<Array.getLength(futures);i++){
                    Object future=Array.get(futures,i);
                    StockReflect.require(bool(future,"isSuccess"),"RakNet listener not bound");
                    g.gates.add(new RakGate(StockReflect.call(future,"channel"),loader));
                }
            }
            for(Gate gate:g.gates)gate.install();
            g.verify(instance);
            return g;
        }catch(Exception|LinkageError e){try{g.close();}catch(Exception cleanup){e.addSuppressed(cleanup);throw new Uncertain("ingress acquisition cleanup incomplete",e);}throw e;}
    }
    void verify(Object instance)throws Exception{
        StockReflect.require(((Number)StockReflect.call(StockReflect.call(instance,"getSessionManager"),"size")).intValue()==0,
            "active or pending Bedrock sessions");
        for(Gate gate:gates)gate.verify();
    }
    void retain(){retained=true;}
    int count(){return gates.size();}
    @Override public void close()throws Exception{
        if(retained)return;
        Exception failure=null;
        for(int i=gates.size()-1;i>=0;i--)try{gates.get(i).release();}catch(Exception e){if(failure==null)failure=e;else failure.addSuppressed(e);}
        if(failure!=null)throw failure;
    }
    private static boolean bool(Object object,String method)throws Exception{return Boolean.TRUE.equals(StockReflect.call(object,method));}
    private static void onLoop(Object channel,Checked work)throws Exception{
        Object loop=StockReflect.call(channel,"eventLoop");
        if(bool(loop,"inEventLoop")){work.run();return;}
        if(!(loop instanceof Executor executor))throw new IllegalStateException("unknown event loop");
        runOnExecutor(executor,work,10000);
    }
    static void runOnExecutor(Executor executor,Checked work,long timeoutMs)throws Exception{
        // 0 queued, 1 executing, 2 cancelled before execution, 3 completed.
        // Never label a timed-out operation cancelled if it already began.
        var state=new AtomicInteger();
        var done=new CompletableFuture<Void>();
        executor.execute(()->{
            if(!state.compareAndSet(0,1)){done.complete(null);return;}
            try{work.run();done.complete(null);}catch(Throwable e){done.completeExceptionally(e);}
            finally{state.set(3);}
        });
        try{done.get(timeoutMs,TimeUnit.MILLISECONDS);}
        catch(TimeoutException ex){
            if(state.compareAndSet(0,2))throw new IllegalStateException("ingress event loop barrier timed out before execution",ex);
            throw new Uncertain("ingress event loop operation outcome uncertain",ex);
        }
        catch(InterruptedException ex){
            if(!state.compareAndSet(0,2))throw new Uncertain("ingress event loop wait interrupted during operation",ex);
            throw ex;
        }
        catch(ExecutionException ex){Throwable cause=ex.getCause();if(cause instanceof Exception e)throw e;if(cause instanceof Error e)throw e;throw ex;}
    }
    @FunctionalInterface interface Checked{void run()throws Exception;}
    private static final class NetherGate implements Gate{
        private final Object channel,signaling;
        private Object original;
        private boolean installed;
        NetherGate(Object channel)throws Exception{
            StockReflect.require(channel.getClass().getName().equals("org.cloudburstmc.netty.channel.nethernet.NetherNetServerChannel"),"unknown NetherNet channel");
            this.channel=channel;signaling=StockReflect.field(channel,"signaling");
            StockReflect.require(signaling.getClass().getName().equals("org.cloudburstmc.netty.channel.nethernet.signaling.NetherNetHTTPServerSignaling"),"unknown signaling implementation");
            StockReflect.require(StockReflect.field(signaling,"eventLoop")==StockReflect.call(channel,"eventLoop"),"signaling loop mismatch");
        }
        private void idle()throws Exception{
            StockReflect.require(bool(channel,"isActive"),"NetherNet listener changed");
            StockReflect.require(((Set<?>)StockReflect.field(channel,"children")).isEmpty(),"NetherNet transport busy (including unauthenticated peers)");
            StockReflect.require(((Map<?,?>)StockReflect.field(signaling,"pendingAnswers")).isEmpty(),"NetherNet pending offers");
        }
        public void install()throws Exception{onLoop(channel,()->{idle();original=StockReflect.field(signaling,"newConnectionHandler");
            StockReflect.require(original!=null,"NetherNet admission already unavailable");
            StockReflect.setField(signaling,"newConnectionHandler",null);installed=true;});}
        public void verify()throws Exception{onLoop(channel,()->{idle();StockReflect.require(installed&&StockReflect.field(signaling,"newConnectionHandler")==null,"NetherNet barrier lost");});}
        public void release()throws Exception{onLoop(channel,()->{if(!installed)return;
            StockReflect.require(StockReflect.field(signaling,"newConnectionHandler")==null,"NetherNet barrier unexpectedly changed");
            StockReflect.setField(signaling,"newConnectionHandler",original);installed=false;});}
    }
    private static final class RakGate implements Gate{
        private static final String NAME="geyserheadfixer-maintenance-fence";
        private final Object channel,parent,pipeline,handler;
        private final Class<?> handlerType;
        private boolean installed;
        RakGate(Object channel,ClassLoader loader)throws Exception{
            StockReflect.require(channel.getClass().getName().equals("org.cloudburstmc.netty.channel.raknet.RakServerChannel"),"unknown RakNet channel");
            this.channel=channel;parent=StockReflect.call(channel,"parent");
            StockReflect.require(StockReflect.call(parent,"eventLoop")==StockReflect.call(channel,"eventLoop"),"RakNet loop mismatch");
            pipeline=StockReflect.call(parent,"pipeline");
            Class<?> in=Class.forName("io.netty.channel.ChannelInboundHandler",false,loader);
            handlerType=Class.forName("io.netty.channel.ChannelHandler",false,loader);
            Method release=Class.forName("io.netty.util.ReferenceCountUtil",false,loader).getMethod("release",Object.class);
            handler=Proxy.newProxyInstance(loader,new Class<?>[]{in},(proxy,m,args)->{
                String n=m.getName();
                if(n.equals("channelRead")){release.invoke(null,args[1]);return null;}
                if(n.equals("handlerAdded")||n.equals("handlerRemoved"))return null;
                if(n.equals("hashCode"))return System.identityHashCode(proxy);
                if(n.equals("equals"))return proxy==args[0];
                if(n.equals("toString"))return NAME;
                if(n.equals("channelRegistered")||n.equals("channelUnregistered")||n.equals("channelActive")||n.equals("channelInactive")||
                    n.equals("channelReadComplete")||n.equals("userEventTriggered")||n.equals("channelWritabilityChanged")||n.equals("exceptionCaught")){
                    String fire="fire"+Character.toUpperCase(n.charAt(0))+n.substring(1);
                    if(args.length==1)StockReflect.call(args[0],fire);
                    else StockReflect.invoke(args[0],fire,new Class<?>[]{m.getParameterTypes()[1]},args[1]);
                    return null;
                }
                throw new IllegalStateException("unexpected channel handler callback: "+n);
            });
        }
        private void idle()throws Exception{StockReflect.require(bool(channel,"isActive")&&
            ((Map<?,?>)StockReflect.field(channel,"childChannelMap")).isEmpty(),"RakNet transport busy (including unauthenticated peers)");}
        public void install()throws Exception{onLoop(parent,()->{idle();
            StockReflect.require(StockReflect.invoke(pipeline,"get",new Class<?>[]{String.class},NAME)==null,"RakNet fence already present");
            StockReflect.invoke(pipeline,"addFirst",new Class<?>[]{String.class,handlerType},NAME,handler);installed=true;});}
        public void verify()throws Exception{onLoop(parent,()->{idle();StockReflect.require(installed&&
            StockReflect.invoke(pipeline,"get",new Class<?>[]{String.class},NAME)==handler,"RakNet barrier lost");});}
        public void release()throws Exception{onLoop(parent,()->{if(!installed)return;
            StockReflect.require(StockReflect.invoke(pipeline,"get",new Class<?>[]{String.class},NAME)==handler,"RakNet barrier unexpectedly changed");
            StockReflect.invoke(pipeline,"remove",new Class<?>[]{String.class},NAME);installed=false;});}
    }
}
