package dev.xhue.geyserheadfixer.core;

import java.io.IOException;
import java.nio.channels.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;

/** Bounded observation ingress and single durable writer. Server-thread callers never do IO. */
public final class CatalogEngine implements AutoCloseable {
    public record Status(int detected, int queued, long overflow, long excludedByCapacity, String lastError) {}
    private record Key(SkinHash hash, Observation.Source source) {}
    private final CatalogStore store;
    private final Catalog catalog;
    private final FileChannel lockChannel;
    private final FileLock lock;
    private final ScheduledExecutorService worker;
    private final ArrayBlockingQueue<Observation> queue;
    private final Set<Key> pending = ConcurrentHashMap.newKeySet();
    private final AtomicReference<Catalog.Snapshot> snapshot = new AtomicReference<>();
    private final AtomicLong overflow = new AtomicLong();
    private final AtomicBoolean accepting = new AtomicBoolean(true);
    private final Consumer<String> diagnostic;
    private volatile String lastError = "";
    private volatile long capacityRejected;
    private boolean dirty;
    private volatile boolean closed;
    private final long flushNanos;
    private long nextFlush;

    public CatalogEngine(Path file, int maxEntries, int queueCapacity, int flushSeconds, Consumer<String> diagnostic) throws IOException {
        if(queueCapacity<1 || flushSeconds<1) throw new IllegalArgumentException("invalid queue or flush");
        this.diagnostic=Objects.requireNonNull(diagnostic);
        store=new CatalogStore(file);
        Path lockFile=file.resolveSibling(file.getFileName()+".lock");
        Files.createDirectories(lockFile.toAbsolutePath().getParent());
        FileChannel channel=FileChannel.open(lockFile, StandardOpenOption.CREATE,StandardOpenOption.WRITE);
        FileLock acquired=null;
        try {
            acquired=channel.tryLock();
            if(acquired==null) throw new IOException("catalog already has a writer");
            catalog=new Catalog(maxEntries,store.load());
        } catch(IOException|RuntimeException failure) {
            if(acquired!=null) acquired.release(); channel.close(); throw failure;
        }
        lockChannel=channel; lock=acquired;
        queue=new ArrayBlockingQueue<>(queueCapacity);
        snapshot.set(catalog.snapshot());
        flushNanos=TimeUnit.SECONDS.toNanos(flushSeconds);
        nextFlush=System.nanoTime()+flushNanos;
        worker=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"GeyserHeadFixer-catalog"); t.setDaemon(true);return t;});
        worker.scheduleWithFixedDelay(this::cycle,100,100,TimeUnit.MILLISECONDS);
    }
    public boolean observe(Observation o) {
        if(!accepting.get()) return false;
        Key k=new Key(o.hash(),o.source());
        if(!pending.add(k)) return true;
        if(queue.offer(o)) return true;
        pending.remove(k); overflow.incrementAndGet(); return false;
    }
    private void cycle() {
        try {
            drain(2048);
            if(System.nanoTime()-nextFlush>=0) flush();
        } catch(Exception e) { fail(e); }
    }
    private void drain(int count) {
        boolean changed=false;
        while(count-->0) {
            Observation o=queue.poll(); if(o==null)break;
            pending.remove(new Key(o.hash(),o.source()));
            changed |= catalog.observe(o);
        }
        if(changed){ dirty=true; snapshot.set(catalog.snapshot()); }
        capacityRejected=catalog.rejected();
    }
    private void flush() throws IOException {
        if(dirty) { store.save(catalog.snapshot()); dirty=false; lastError=""; }
        nextFlush=System.nanoTime()+flushNanos;
    }
    private void fail(Exception e) {
        String err=e.getClass().getSimpleName()+": "+e.getMessage();
        if(!err.equals(lastError)) diagnostic.accept(err);
        lastError=err; nextFlush=System.nanoTime()+flushNanos;
    }
    public Catalog.Snapshot snapshot() {return snapshot.get();}
    public Status status() { return new Status(snapshot.get().entries().size(),queue.size(),overflow.get(),capacityRejected,lastError); }
    public CompletableFuture<Boolean> flags(SkinHash hash, Boolean pin, Boolean exclude) {
        return submit(()->{drain(Integer.MAX_VALUE); boolean result=catalog.setFlags(hash,pin,exclude); if(result){ dirty=true;snapshot.set(catalog.snapshot());flush(); }return result;});
    }
    public CompletableFuture<Integer> export(Path output) {
        return submit(()->{drain(Integer.MAX_VALUE);flush(); var values=catalog.snapshot().entries().stream().filter(e->!e.excluded()).map(Catalog.Entry::hash).toList();CatalogStore.exportHashes(output,values);return values.size();});
    }
    public CompletableFuture<Integer> importHeadDb(Path input,int cap) {
        return submit(()->{int n=0;long now=System.currentTimeMillis(); for(var h:CatalogStore.importHeadDb(input,cap)) if(catalog.observe(new Observation(h,Observation.Source.IMPORT,now)))n++; dirty=true;snapshot.set(catalog.snapshot());flush();return n;});
    }
    private <T> CompletableFuture<T> submit(Callable<T> operation) {
        var f=new CompletableFuture<T>();
        if(!accepting.get()){f.completeExceptionally(new IllegalStateException("catalog closing"));return f;}
        try{worker.execute(()->{try{f.complete(operation.call());}catch(Exception e){fail(e);f.completeExceptionally(e);}});}
        catch(RejectedExecutionException e){ f.completeExceptionally(e); }
        return f;
    }
    @Override public synchronized void close() throws IOException {
        if(closed)return;
        accepting.set(false);
        var drained=new CompletableFuture<Void>();
        worker.execute(()->{try{drain(Integer.MAX_VALUE);flush();drained.complete(null);}catch(Exception e){fail(e);drained.completeExceptionally(e);}});
        worker.shutdown();
        try{
            if(!worker.awaitTermination(5,TimeUnit.SECONDS)) throw new IOException("catalog writer did not stop; lock retained until process exits");
            drained.join();
        }catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException("interrupted closing catalog",e);}
        catch(CompletionException e){throw new IOException("catalog flush failed",e.getCause());}
        finally{if(worker.isTerminated()){closed=true;lock.release();lockChannel.close();}}
    }
}
