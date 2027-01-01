package dev.xhue.geyserheadfixer.core;
import com.google.gson.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Submission receipt only. A pack/registry generation must be independently verified to be ready. */
public final class GenerationLedger {
    private static final Gson JSON=new GsonBuilder().setPrettyPrinting().setStrictness(Strictness.STRICT).create();
    public record Receipt(int schema, String digest, List<String> submitted, long submittedAt) {
        public Receipt {
            if(schema!=1 || submittedAt<0)throw new IllegalArgumentException("invalid receipt");
            submitted=submitted.stream().map(SkinHash::new).map(SkinHash::value).distinct().sorted().toList();
            if(!RegistrationPlanner.digest(submitted).equals(digest))throw new IllegalArgumentException("receipt digest mismatch");
        }
        public static Receipt empty(){return new Receipt(1,RegistrationPlanner.digest(List.of()),List.of(),0);}
    }
    private final Path file;
    public GenerationLedger(Path file){this.file=file;}
    public Receipt load() throws IOException{
        if(!Files.exists(file))return Receipt.empty();
        try{Receipt receipt=JSON.fromJson(AtomicFiles.read(file,CatalogStore.MAX_FILE),Receipt.class);if(receipt==null)throw new IllegalArgumentException("empty receipt");return receipt;}
        catch(RuntimeException e){throw new IOException("invalid registration receipt; retained unchanged",e);}
    }
    public void save(Receipt receipt)throws IOException{AtomicFiles.write(file,JSON.toJson(receipt)+"\n");}
}
