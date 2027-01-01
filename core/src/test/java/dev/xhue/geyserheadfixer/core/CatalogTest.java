package dev.xhue.geyserheadfixer.core;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static dev.xhue.geyserheadfixer.core.Observation.Source.*;
class CatalogTest {
    @TempDir Path dir;
    final SkinHash a=new SkinHash(SkinHashTest.A),b=new SkinHash(SkinHashTest.B),c=new SkinHash(SkinHashTest.C);
    @Test void deduplicatesAndCoalesces(){Catalog cat=new Catalog(10,Catalog.Snapshot.empty());cat.observe(new Observation(a,PLAYER,10));cat.observe(new Observation(a,DROPPED_ITEM,20));cat.observe(new Observation(a,OPEN_INVENTORY,60001));var e=cat.snapshot().entries().getFirst();assertEquals(2,e.observations());assertEquals(Set.of(PLAYER,DROPPED_ITEM,OPEN_INVENTORY),e.sources());assertEquals(10,e.firstSeen());assertEquals(60001,e.lastSeen());}
    @Test void outOfOrderDoesNotRegress(){var cat=new Catalog(2,Catalog.Snapshot.empty());cat.observe(new Observation(a,PLAYER,100000));cat.observe(new Observation(a,PLAYER,100));var e=cat.snapshot().entries().getFirst();assertEquals(100,e.firstSeen());assertEquals(100000,e.lastSeen());assertEquals(1,e.observations());}
    @Test void capacityRejectsOnlyNew(){var cat=new Catalog(1,Catalog.Snapshot.empty());assertTrue(cat.observe(new Observation(a,PLAYER,10)));assertFalse(cat.observe(new Observation(b,PLAYER,11)));assertTrue(cat.observe(new Observation(a,DROPPED_ITEM,12)));assertEquals(1,cat.rejected());}
    @Test void flagsPreservedOnObservation(){var cat=new Catalog(1,Catalog.Snapshot.empty());cat.observe(new Observation(a,PLAYER,0));assertTrue(cat.setFlags(a,true,true));cat.observe(new Observation(a,PLAYER,1000));var e=cat.snapshot().entries().getFirst();assertTrue(e.pinned());assertTrue(e.excluded());assertFalse(cat.setFlags(b,true,false));}
    @Test void immutableSnapshot(){var cat=new Catalog(2,Catalog.Snapshot.empty());cat.observe(new Observation(a,PLAYER,0));var old=cat.snapshot();cat.observe(new Observation(b,PLAYER,0));assertEquals(1,old.entries().size());assertThrows(UnsupportedOperationException.class,()->old.entries().clear());}
    @Test void durableRoundtrip()throws Exception{var store=new CatalogStore(dir.resolve("catalog.json"));assertEquals(Catalog.Snapshot.empty(),store.load());var cat=new Catalog(2,store.load());cat.observe(new Observation(a,PLAYER,123));cat.setFlags(a,true,false);store.save(cat.snapshot());assertEquals(cat.snapshot(),store.load());}
    @Test void lastKnownGoodAndExternalChangeProtected()throws Exception{
        var p=dir.resolve("catalog.json");var store=new CatalogStore(p);var cat=new Catalog(3,store.load());cat.observe(new Observation(a,PLAYER,1));store.save(cat.snapshot());String good=Files.readString(p);cat.observe(new Observation(b,PLAYER,2));store.save(cat.snapshot());assertEquals(good,Files.readString(dir.resolve("catalog.json.bak")));Files.writeString(p,"externally edited");cat.observe(new Observation(c,PLAYER,3));assertThrows(java.io.IOException.class,()->store.save(cat.snapshot()));assertEquals("externally edited",Files.readString(p));
    }
    @Test void malformedCatalogPreserved()throws Exception{var p=dir.resolve("catalog.json");Files.writeString(p,"{nope");assertThrows(java.io.IOException.class,()->new CatalogStore(p).load());assertEquals("{nope",Files.readString(p));}
    @Test void capsAndDuplicateStateFailClosed(){var e=new Catalog.Entry(a.value(),1,1,1,Set.of(PLAYER),false,false);assertThrows(IllegalArgumentException.class,()->new Catalog(3,new Catalog.Snapshot(1,List.of(e,e))));assertThrows(IllegalArgumentException.class,()->new Catalog.Snapshot(2,List.of()));}
    @Test void importsUniqueTrimmedOnly()throws Exception{var p=dir.resolve("register-geyser.txt");Files.writeString(p,"  - "+a.value()+"\n - "+a.value().toUpperCase()+"\ninvalid\n - "+b.value()+"\n");assertEquals(List.of(a,b),CatalogStore.importHeadDb(p,10));assertEquals(List.of(a),CatalogStore.importHeadDb(p,1));}
    @Test void jsonExportSortedUnique()throws Exception{var p=dir.resolve("out.json");CatalogStore.exportHashes(p,List.of(b.value(),a.value(),b.value()));String s=Files.readString(p);assertTrue(s.contains("\"format_version\": 1"));assertTrue(s.indexOf(a.value())<s.indexOf(b.value()));assertEquals(s.indexOf(b.value()),s.lastIndexOf(b.value()));}
    @Test void mergeBackendSourcesAndExclusions(){var x=new Catalog(2,Catalog.Snapshot.empty());var y=new Catalog(2,Catalog.Snapshot.empty());x.observe(new Observation(a,PLAYER,5));y.observe(new Observation(a,DROPPED_ITEM,8));y.setFlags(a,false,true);var e=CatalogMerge.merge(List.of(x.snapshot(),y.snapshot()),4).entries().getFirst();assertEquals(2,e.observations());assertEquals(Set.of(PLAYER,DROPPED_ITEM),e.sources());assertTrue(e.excluded());}
    @Test void boundedRead()throws Exception{var p=dir.resolve("oversize");Files.writeString(p,"123456");assertThrows(java.io.IOException.class,()->AtomicFiles.read(p,5));assertEquals("123456",AtomicFiles.read(p,6));}
}
