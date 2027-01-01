package dev.xhue.geyserheadfixer.extension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static org.junit.jupiter.api.Assertions.*;
class PackEvidenceTest {
    @TempDir Path dir;
    @Test void exactAtlasAndBothAssetsRequired()throws Exception{
        String a="a".repeat(64), b="b".repeat(64), c="a".repeat(32)+"c".repeat(32);
        Path p=dir.resolve("0-player_skulls-2.mcpack");
        try(var out=new ZipOutputStream(Files.newOutputStream(p))){
            Map<String,String> entries=Map.of("manifest.json","{}","textures/terrain_texture.json","{\"geyser."+a+"_player_skin\":{},\"geyser."+b+"_player_skin\":{}}",
                "textures/blocks/"+a.substring(0,32)+".png","png","attachables/"+a.substring(0,32)+".json","{}",
                "textures/blocks/"+b.substring(0,32)+".png","png");
            for(var e:entries.entrySet()){out.putNextEntry(new ZipEntry("skull_resource_pack/"+e.getKey()));out.write(e.getValue().getBytes());out.closeEntry();}
        }
        assertEquals(Set.of(a),PackEvidence.covered(p,List.of(a,b,c)));
    }
    @Test void missingOrUnrelatedPackFailsClosed(){assertTrue(PackEvidence.covered(dir.resolve("player_skulls.mcpack"),List.of("a".repeat(64))).isEmpty());assertTrue(PackEvidence.covered(dir.resolve("other.zip"),List.of()).isEmpty());}
}
