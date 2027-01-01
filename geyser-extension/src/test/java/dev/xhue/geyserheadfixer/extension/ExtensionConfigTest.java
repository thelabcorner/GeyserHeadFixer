package dev.xhue.geyserheadfixer.extension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;
class ExtensionConfigTest {
    @TempDir Path dir;
    @Test void defaultFileCreated()throws Exception{var p=dir.resolve("config.yml");var c=ExtensionConfig.load(p);assertTrue(Files.exists(p));assertEquals(1000,c.cap());assertEquals(1,c.catalogs().size());assertFalse(c.experimentalStock());}
    @Test void stockRequiresExplicitBooleanOptIn()throws Exception{var p=dir.resolve("config.yml");Files.writeString(p,"catalog-paths: [catalog.json]\nrefresh: {experimental-stock: true}\n");assertTrue(ExtensionConfig.load(p).experimentalStock());Files.writeString(p,"catalog-paths: [catalog.json]\nrefresh: {experimental-stock: maybe}\n");assertThrows(java.io.IOException.class,()->ExtensionConfig.load(p));}
    @Test void badShapeDoesNotResetExistingFile()throws Exception{var p=dir.resolve("config.yml");Files.writeString(p,"catalog-paths: invalid");assertThrows(java.io.IOException.class,()->ExtensionConfig.load(p));assertEquals("catalog-paths: invalid",Files.readString(p));}
    @Test void invalidCapsRejected()throws Exception{var p=dir.resolve("config.yml");Files.writeString(p,"catalog-paths: [catalog.json]\nregistration: {max-active-heads: 0}\n");assertThrows(java.io.IOException.class,()->ExtensionConfig.load(p));}
    @Test void multipleSources()throws Exception{var p=dir.resolve("config.yml");Files.writeString(p,"catalog-paths: [a.json, b.json]\nregistration: {enabled: false, max-active-heads: 20, max-new-per-generation: 10}\n");var c=ExtensionConfig.load(p);assertEquals(2,c.catalogs().size());assertFalse(c.enabled());assertEquals(20,c.cap());}
}
