package dev.xhue.geyserheadfixer.core;
import com.google.gson.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
public final class CatalogStore {
    private static final Gson JSON = new GsonBuilder().setStrictness(Strictness.STRICT).setPrettyPrinting().disableHtmlEscaping().create();
    public static final long MAX_FILE = 32L*1024*1024;
    private final Path file;
    private String lastPersisted;
    private boolean loaded;
    public CatalogStore(Path file) { this.file=file; }
    public Catalog.Snapshot load() throws IOException {
        if (!Files.exists(file)) {lastPersisted=null;loaded=true;return Catalog.Snapshot.empty();}
        try {
            String raw=AtomicFiles.read(file,MAX_FILE);
            Catalog.Snapshot s = JSON.fromJson(raw, Catalog.Snapshot.class);
            if (s == null) throw new IllegalArgumentException("empty catalog");
            // Validate duplicate keys independently of configured cap before publishing.
            new Catalog(Math.max(1,s.entries().size()),s);
            lastPersisted=raw;loaded=true;
            return s;
        } catch (RuntimeException e) { throw new IOException("Invalid catalog; retained unchanged: "+file.getFileName(),e); }
    }
    public void save(Catalog.Snapshot snapshot) throws IOException {
        if(!loaded)load();
        String current=Files.exists(file)?AtomicFiles.read(file,MAX_FILE):null;
        if(!Objects.equals(current,lastPersisted))throw new IOException("catalog changed outside its writer; refusing overwrite");
        String next=JSON.toJson(snapshot)+"\n";
        if(Objects.equals(current,next))return;
        if(lastPersisted!=null)AtomicFiles.write(file.resolveSibling(file.getFileName()+".bak"),lastPersisted);
        AtomicFiles.write(file,next);
        lastPersisted=next;
    }
    public static void exportHashes(Path out, Collection<String> hashes) throws IOException {
        var sorted = new TreeSet<String>();
        for (String h:hashes) sorted.add(new SkinHash(h).value());
        AtomicFiles.write(out, JSON.toJson(Map.of("format_version",1,"skulls",Map.of("skin_hash",sorted)))+"\n");
    }
    public static List<SkinHash> importHeadDb(Path in, int cap) throws IOException {
        if (cap<1) throw new IllegalArgumentException("invalid cap");
        LinkedHashSet<SkinHash> result = new LinkedHashSet<>();
        for (String line:AtomicFiles.read(in,MAX_FILE).split("\\R")) {
            String v=line.strip(); if (v.startsWith("- ")) v=v.substring(2).strip();
            SkinHash.parse(v).ifPresent(h->{ if(result.size()<cap) result.add(h); });
        }
        return List.copyOf(result);
    }
}
