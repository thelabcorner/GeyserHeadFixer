package dev.xhue.geyserheadfixer.core;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static dev.xhue.geyserheadfixer.core.Observation.Source.*;
class RegistrationTest {
    @TempDir Path dir;
    final SkinHash a=new SkinHash(SkinHashTest.A),b=new SkinHash(SkinHashTest.B),c=new SkinHash(SkinHashTest.C);
    Catalog catalog(){var cat=new Catalog(10,Catalog.Snapshot.empty());cat.observe(new Observation(a,PLAYER,10));cat.observe(new Observation(b,PLAYER,20));cat.observe(new Observation(c,DROPPED_ITEM,30));return cat;}
    @Test void admissionBudgetAndPinnedPriority(){var cat=catalog();cat.setFlags(a,true,false);var s=RegistrationPlanner.select(cat.snapshot(),List.of(),2,1);assertEquals(List.of(a.value()),s.hashes());assertEquals(2,s.deferred());}
    @Test void stickyEarlierRegistration(){var s=RegistrationPlanner.select(catalog().snapshot(),List.of(a.value()),2,1);assertEquals(List.of(a.value(),c.value()),s.hashes());assertEquals(1,s.deferred());}
    @Test void exclusionIsExplicitRemoval(){var cat=catalog();cat.setFlags(a,false,true);var s=RegistrationPlanner.select(cat.snapshot(),List.of(a.value()),2,2);assertEquals(List.of(b.value(),c.value()),s.hashes());}
    @Test void absentPriorHashRemainsSticky(){var empty=Catalog.Snapshot.empty();var s=RegistrationPlanner.select(empty,List.of(a.value()),2,1);assertEquals(List.of(a.value()),s.hashes());assertEquals(0,s.deferred());}
    @Test void rejectImplicitEviction(){assertThrows(IllegalArgumentException.class,()->RegistrationPlanner.select(catalog().snapshot(),List.of(a.value(),b.value()),1,2));}
    @Test void digestStableAcrossOrderAndDuplicates(){assertEquals(RegistrationPlanner.digest(List.of(a.value(),b.value())),RegistrationPlanner.digest(List.of(b.value(),a.value().toUpperCase(),a.value())));}
    @Test void ledgerRoundtripAndTamper()throws Exception{Path p=dir.resolve("submitted.json");var ledger=new GenerationLedger(p);assertTrue(ledger.load().submitted().isEmpty());var values=List.of(a.value(),b.value());var receipt=new GenerationLedger.Receipt(1,RegistrationPlanner.digest(values),values,10);ledger.save(receipt);assertEquals(receipt,ledger.load());Files.writeString(p,Files.readString(p).replace(receipt.digest(),"bad"));assertThrows(java.io.IOException.class,ledger::load);}
    @Test void noRelogBeforeVerifiedAvailability(){var old=new ReconnectPolicy.Generation("A",Set.of(a));var next=new ReconnectPolicy.Generation("B",Set.of(a,b));assertFalse(ReconnectPolicy.ready(old,null,List.of(b),null,1000,0,100));assertFalse(ReconnectPolicy.ready(old,next,List.of(c),null,1000,0,100));assertTrue(ReconnectPolicy.ready(old,next,List.of(b),null,1000,0,100));assertFalse(ReconnectPolicy.ready(old,next,List.of(b),"B",1000,0,100));assertFalse(ReconnectPolicy.ready(old,next,List.of(b),null,1000,950,100));assertFalse(ReconnectPolicy.ready(next,next,List.of(b),null,1000,0,100));}
}
