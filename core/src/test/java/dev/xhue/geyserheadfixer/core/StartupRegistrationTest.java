package dev.xhue.geyserheadfixer.core;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class StartupRegistrationTest {
    @TempDir Path dir;
    final String a=SkinHashTest.A,b=SkinHashTest.B;
    GenerationLedger.Receipt previous(){return new GenerationLedger.Receipt(1,RegistrationPlanner.digest(List.of(a)),List.of(a),1);}
    @Test void emptyFirstBootIsNotFakeRegistration()throws Exception{
        var p=StartupRegistration.prepare(List.of(dir.resolve("missing.json")),GenerationLedger.Receipt.empty(),100,100);
        assertTrue(p.hashes().isEmpty());assertFalse(p.fallback());
    }
    @Test void missingSourceRetainsPrevious()throws Exception{
        var p=StartupRegistration.prepare(List.of(dir.resolve("missing.json")),previous(),100,100);
        assertEquals(List.of(a),p.hashes());assertTrue(p.fallback());
    }
    @Test void corruptSourceRetainsPreviousAndNoOverwrite()throws Exception{
        var file=dir.resolve("bad.json");Files.writeString(file,"bad");
        var p=StartupRegistration.prepare(List.of(file),previous(),100,100);assertTrue(p.fallback());assertEquals(List.of(a),p.hashes());assertEquals("bad",Files.readString(file));
        assertThrows(java.io.IOException.class,()->StartupRegistration.prepare(List.of(file),GenerationLedger.Receipt.empty(),100,100));
    }
    @Test void successfulSubmissionPersistsReceipt()throws Exception{
        var ledger=new GenerationLedger(dir.resolve("receipt.json"));
        var actual=new ArrayList<String>();var plan=new StartupRegistration.Plan(List.of(a,b),0,false,"test");
        var r=StartupRegistration.submit(plan,actual::add,ledger,10);assertEquals(List.of(a,b),actual);assertTrue(r.receiptSaved());assertEquals(List.of(a,b),ledger.load().submitted());
    }
    @Test void receiptFailureDoesNotMisreportSubmission()throws Exception{
        Path target=dir.resolve("receipt.json");Files.createDirectory(target);Files.writeString(target.resolve("keep"),"x");
        var actual=new ArrayList<String>();var plan=new StartupRegistration.Plan(List.of(a),0,false,"test");
        var result=StartupRegistration.submit(plan,actual::add,new GenerationLedger(target),10);assertEquals(List.of(a),result.submitted());assertFalse(result.receiptSaved());assertEquals(0,result.failures());assertFalse(result.receiptError().isEmpty());
    }
    @Test void partialSubmissionKeepsPriorReceipt()throws Exception{
        var ledger=new GenerationLedger(dir.resolve("receipt.json"));ledger.save(previous());
        var plan=new StartupRegistration.Plan(List.of(a,b),0,false,"test");
        var r=StartupRegistration.submit(plan,h->{if(h.equals(b))throw new IllegalArgumentException();},ledger,10);
        assertEquals(1,r.failures());assertFalse(r.receiptSaved());assertEquals(previous(),ledger.load());
    }
}
