package dev.xhue.geyserheadfixer.extension;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;

/** Read-only validation of the published skull atlas, texture and attachable entries. */
final class PackEvidence {
    private static final String BASE="skull_resource_pack/";
    private PackEvidence(){}
    static Set<String> covered(Path path,Collection<String> hashes){
        if(path==null||!path.getFileName().toString().contains("player_skulls"))return Set.of();
        Set<String> found=new HashSet<>();
        try(ZipFile zip=new ZipFile(path.toFile())){
            if(zip.getEntry(BASE+"manifest.json")==null)return Set.of();
            var atlas=zip.getEntry(BASE+"textures/terrain_texture.json");if(atlas==null)return Set.of();
            String json;
            try(var in=zip.getInputStream(atlas)){
                byte[] data=in.readNBytes(16*1024*1024+1);
                if(data.length>16*1024*1024)return Set.of();
                json=new String(data,StandardCharsets.UTF_8);
            }
            for(String h:hashes){
                if(!h.matches("[a-fA-F0-9]{32,64}"))continue;
                String prefix=h.substring(0,32);
                if(json.contains("\"geyser."+h+"_player_skin\"")
                    && zip.getEntry(BASE+"textures/blocks/"+prefix+".png")!=null
                    && zip.getEntry(BASE+"attachables/"+prefix+".json")!=null)found.add(h);
            }
        }catch(IOException|RuntimeException e){return Set.of();}
        return Set.copyOf(found);
    }
}
