package dev.xhue.geyserheadfixer.core;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static dev.xhue.geyserheadfixer.core.Observation.Source.*;
class CatalogEngineTest {
    @TempDir Path dir;
    final SkinHash a=new SkinHash(SkinHashTest.A),b=new SkinHash(SkinHashTest.B);
    @Test void flushOnCloseAndReopen()throws Exception{Path p=dir.resolve("catalog.json");try(var engine=new CatalogEngine(p,100,100,100,x->{})){engine.observe(new Observation(a,PLAYER,1));engine.observe(new Observation(b,OPEN_INVENTORY,2));}try(var engine=new CatalogEngine(p,100,100,100,x->{})){assertEquals(2,engine.status().detected());}}
    @Test void exclusiveWriter()throws Exception{Path p=dir.resolve("catalog.json");try(var engine=new CatalogEngine(p,100,100,100,x->{})){assertThrows(Exception.class,()->new CatalogEngine(p,100,100,100,x->{}));}}
    @Test void flagsAndExportDrainPriorObservations()throws Exception{Path p=dir.resolve("catalog.json");try(var engine=new CatalogEngine(p,100,100,100,x->{})){engine.observe(new Observation(a,PLAYER,1));engine.observe(new Observation(b,PLAYER,2));assertTrue(engine.flags(a,true,true).get(3,TimeUnit.SECONDS));assertEquals(1,engine.export(dir.resolve("out.json")).get(3,TimeUnit.SECONDS));assertFalse(Files.readString(dir.resolve("out.json")).contains(a.value()));}}
    @Test void ingressCoalescesAndKeepsBounded()throws Exception{Path p=dir.resolve("catalog.json");try(var engine=new CatalogEngine(p,100,1,100,x->{})){for(int i=0;i<10000;i++)assertTrue(engine.observe(new Observation(a,PLAYER,1)));for(int i=0;i<1000;i++)engine.observe(new Observation(new SkinHash(String.format("%064x",i+1000)),PLAYER,2));assertTrue(engine.status().queued()<=1);assertTrue(engine.status().overflow()>0);engine.export(dir.resolve("out.json")).get(3,TimeUnit.SECONDS);assertTrue(engine.status().detected()<=100);}}
}
