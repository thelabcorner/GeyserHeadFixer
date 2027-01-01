package dev.xhue.geyserheadfixer.extension;
import org.junit.jupiter.api.Test;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;

class StockIngressTest{
    @Test void queuedTimeoutCancelsBeforeLateExecutorRuns()throws Exception{
        var pending=new AtomicReference<Runnable>();var calls=new AtomicInteger();
        assertThrows(IllegalStateException.class,()->StockIngress.runOnExecutor(pending::set,()->calls.incrementAndGet(),5));
        assertNotNull(pending.get());pending.get().run();assertEquals(0,calls.get());
    }
    @Test void executingTimeoutIsUncertainNotCancelled()throws Exception{
        var entered=new CountDownLatch(1);var release=new CountDownLatch(1);var exited=new CountDownLatch(1);
        Executor executor=r->{Thread t=new Thread(r);t.setDaemon(true);t.start();try{assertTrue(entered.await(2,TimeUnit.SECONDS));}catch(InterruptedException ex){throw new AssertionError(ex);}};
        try{assertThrows(StockIngress.Uncertain.class,()->StockIngress.runOnExecutor(executor,()->{entered.countDown();try{release.await();}finally{exited.countDown();}},5));}
        finally{release.countDown();}
        assertTrue(exited.await(2,TimeUnit.SECONDS));
    }
    @Test void completedOperationHasDefiniteResult()throws Exception{
        var calls=new AtomicInteger();
        StockIngress.runOnExecutor(Runnable::run,()->calls.incrementAndGet(),20);
        assertEquals(1,calls.get());
        assertThrows(java.io.IOException.class,()->StockIngress.runOnExecutor(Runnable::run,()->{throw new java.io.IOException("failure");},20));
    }
}
