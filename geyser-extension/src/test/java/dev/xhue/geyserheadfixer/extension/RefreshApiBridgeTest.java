package dev.xhue.geyserheadfixer.extension;
import org.junit.jupiter.api.Test;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
class RefreshApiBridgeTest {
    public enum Scope { SKULLS, ALL }
    public interface Stock {}
    public interface Full { CompletionStage<Void> refreshCustomContent(); }
    public interface Scoped extends Full {
        CompletionStage<Void> refreshCustomContent(Set<Scope> scopes);
        boolean customContentStale(String connection);
    }
    public static final class Fork implements Scoped {
        int full, scoped;Set<Scope> seen;CompletableFuture<Void> future=new CompletableFuture<>();
        public CompletionStage<Void> refreshCustomContent(){full++;return future;}
        public CompletionStage<Void> refreshCustomContent(Set<Scope> scopes){scoped++;seen=scopes;return future;}
        public boolean customContentStale(String connection){return connection.equals("old");}
        public Manager getCustomContentManager(){return new Manager();}
    }
    public static final class Manager {public Generation current(){return new Generation();}}
    public static final class Generation {
        public long id(){return 2;}
        public Map<String,String> customSkulls(){return Map.of("a".repeat(64),"skull");}
        public Map<String,String> resourcePacks(){return Map.of("pack","content");}
    }
    @Test void stockHasNoCapability(){assertTrue(RefreshApiBridge.detect(new Object(),Stock.class,null,String.class,true).isEmpty());}
    @Test void scopedRequiresActualCompletion()throws Exception{
        var fork=new Fork();var b=RefreshApiBridge.detect(fork,Scoped.class,Scope.class,String.class,true).orElseThrow();var f=b.refresh().toCompletableFuture();
        assertEquals("skulls",b.mode());assertEquals(1,fork.scoped);assertEquals(Set.of(Scope.SKULLS),fork.seen);assertEquals(0,fork.full);assertFalse(f.isDone());
        fork.future.complete(null);assertNull(f.get(1,TimeUnit.SECONDS));assertTrue(b.stale("old"));assertFalse(b.stale("new"));assertEquals("2",b.published().orElseThrow().generation());
    }
    @Test void absentScopeFallsBackToPublicFullMethod(){var fork=new Fork();var b=RefreshApiBridge.detect(fork,Full.class,null,String.class,true).orElseThrow();b.refresh();assertEquals(1,fork.full);assertEquals("full",b.mode());}
    @Test void requestedFullDoesNotUseScope(){var fork=new Fork();var b=RefreshApiBridge.detect(fork,Scoped.class,Scope.class,String.class,false).orElseThrow();b.refresh();assertEquals(1,fork.full);assertEquals(0,fork.scoped);}
    @Test void failureNeverRetriesOtherOverload(){var fork=new Fork();var b=RefreshApiBridge.detect(fork,Scoped.class,Scope.class,String.class,true).orElseThrow();var f=b.refresh().toCompletableFuture();fork.future.completeExceptionally(new IllegalStateException());assertThrows(CompletionException.class,f::join);assertEquals(0,fork.full);assertEquals(1,fork.scoped);}
    public interface Wrong { String refreshCustomContent(); }
    @Test void rejectsUnverifiedReturnContract(){assertTrue(RefreshApiBridge.detect(new Object(),Wrong.class,null,String.class,true).isEmpty());}
    @Test void fallbackDoesNotPretendStale(){var fork=new Fork();var bridge=RefreshApiBridge.detect(fork,Full.class,null,String.class,true).orElseThrow();assertFalse(bridge.stale("old"));}
}
