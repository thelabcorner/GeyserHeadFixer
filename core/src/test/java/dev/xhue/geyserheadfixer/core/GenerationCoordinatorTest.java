package dev.xhue.geyserheadfixer.core;
import org.junit.jupiter.api.Test;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
class GenerationCoordinatorTest {
    static GenerationCoordinator.Generation<String> gen(String id){return new GenerationCoordinator.Generation<>(id,Set.of(),id+" payload");}
    @Test void oldSessionsRemainPinnedAndNewLoginHasNewGeneration(){
        var manager=new GenerationCoordinator<>(gen("A"),2);
        try(var old=manager.acquire()){
            assertEquals(GenerationCoordinator.Publish.PUBLISHED,manager.publish("A",gen("B"),g->true));
            try(var newer=manager.acquire()){
                assertEquals("A",old.generation().id());assertEquals("B",newer.generation().id());
                assertEquals(GenerationCoordinator.Publish.RETAINED_LIMIT,manager.publish("B",gen("C"),g->true));
            }
        }
        assertEquals(Map.of("B",0),manager.retainedCounts());
        assertEquals(GenerationCoordinator.Publish.PUBLISHED,manager.publish("B",gen("C"),g->true));
    }
    @Test void invalidOrStaleDoesNotReplaceLastGood(){var m=new GenerationCoordinator<>(gen("A"),2);assertEquals(GenerationCoordinator.Publish.INVALID,m.publish("A",gen("B"),g->false));assertEquals(GenerationCoordinator.Publish.STALE_BASE,m.publish("Z",gen("C"),g->true));assertEquals("A",m.active().id());}
    @Test void duplicateGenerationCannotRepublish(){var m=new GenerationCoordinator<>(gen("A"),2);assertEquals(GenerationCoordinator.Publish.DUPLICATE,m.publish("A",gen("A"),g->true));}
    @Test void leaseCloseIsIdempotent(){var m=new GenerationCoordinator<>(gen("A"),2);var l=m.acquire();l.close();l.close();assertEquals(Map.of("A",0),m.retainedCounts());}
    @Test void concurrentAdmissionNeverMixesGeneration()throws Exception{
        var m=new GenerationCoordinator<>(gen("A"),3);
        try(var executor=Executors.newFixedThreadPool(4)){
            List<Future<String>> jobs=new ArrayList<>();
            for(int i=0;i<100;i++)jobs.add(executor.submit(()->{try(var l=m.acquire()){var g=l.generation();assertEquals(g.id()+" payload",g.payload());return g.id();}}));
            assertEquals(GenerationCoordinator.Publish.PUBLISHED,m.publish("A",gen("B"),g->true));
            for(var job:jobs)assertTrue(Set.of("A","B").contains(job.get()));
        }
        assertEquals(Map.of("B",0),m.retainedCounts());
    }
}
