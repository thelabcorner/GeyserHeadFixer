package dev.xhue.geyserheadfixer.core;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;

/** Stock registration lifecycle: preparation and submission are independent of platform events. */
public final class StartupRegistration {
    public record Plan(List<String> hashes,int deferred,boolean fallback,String reason) {
        public Plan {hashes=List.copyOf(hashes);}
    }
    public record Result(List<String> submitted,int failures,String digest,boolean receiptSaved,String receiptError) {
        public Result {submitted=List.copyOf(submitted);}
    }
    private StartupRegistration(){}
    public static Plan prepare(List<Path> catalogs,GenerationLedger.Receipt previous,int cap,int maxNew)throws IOException{
        List<Catalog.Snapshot> snapshots=new ArrayList<>();
        int missing=0,invalid=0;
        for(Path path:catalogs){
            if(!Files.exists(path)){missing++;continue;}
            try{snapshots.add(new CatalogStore(path).load());}catch(IOException e){invalid++;}
        }
        if((missing+invalid)>0&&!previous.submitted().isEmpty()){
            if(previous.submitted().size()>cap)throw new IOException("previous submitted snapshot exceeds new cap; restore inputs or raise cap");
            return new Plan(previous.submitted(),-1,true,"One or more catalog sources missing/invalid; preserving previous submitted set");
        }
        if(invalid>0)throw new IOException("invalid catalog with no previous receipt; no registrations");
        var selection=RegistrationPlanner.select(CatalogMerge.merge(snapshots,100000),previous.submitted(),cap,maxNew);
        return new Plan(selection.hashes(),selection.deferred(),false,missing>0?"Waiting for missing catalog source(s)":"Current catalog snapshot");
    }
    public static Result stage(Plan plan, Consumer<String> registration){
        List<String> submitted=new ArrayList<>();
        int fail=0;
        for(String hash:plan.hashes()){
            try{registration.accept(hash);submitted.add(hash);}catch(RuntimeException e){fail++;}
        }
        String digest=RegistrationPlanner.digest(submitted);
        return new Result(submitted,fail,digest,false,"");
    }
    public static Result submit(Plan plan, Consumer<String> registration,GenerationLedger ledger,long now)throws IOException{
        var staged=stage(plan,registration);
        String error="";boolean saved=false;
        if(staged.failures()==0){try{ledger.save(new GenerationLedger.Receipt(1,staged.digest(),staged.submitted(),now));saved=true;}catch(IOException e){error="Submission receipt could not be saved";}}
        return new Result(staged.submitted(),staged.failures(),staged.digest(),saved,error);
    }
}
