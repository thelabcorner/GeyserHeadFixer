package dev.xhue.geyserheadfixer.core;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.*;
import static dev.xhue.geyserheadfixer.core.GeyserConfigRepair.Status.*;
class GeyserConfigRepairTest {
    @TempDir Path dir;
    private static final String BEFORE="# keep comments\r\nconfig-version: 12\r\nother: false\r\ngameplay:\r\n  enable-custom-content: false # keep this\r\n  force-resource-packs: false\r\njava:\r\n  auth-type: online\r\n";
    @Test void replacesOnlyTargetScalarAndPreservesFormatting(){
        var p=GeyserConfigRepair.patch(BEFORE);assertEquals(CHANGED,p.status());assertEquals(BEFORE.replace("enable-custom-content: false","enable-custom-content: true"),p.text());
    }
    @Test void unicodeOffsetsAreCorrect(){
        String s="# emoji \uD83D\uDE00 and accent é\ngameplay:\n  enable-custom-content: false\n";
        assertEquals(s.replace("false","true"),GeyserConfigRepair.patch(s).text());
    }
    @Test void inlineMapPreserved(){
        String s="gameplay: {enable-custom-content: false, other: false}\n";var r=GeyserConfigRepair.patch(s);
        assertEquals(CHANGED,r.status());assertEquals("gameplay: {enable-custom-content: true, other: false}\n",r.text());
    }
    @Test void alreadyEnabledAndMissing(){
        assertEquals(ALREADY_ENABLED,GeyserConfigRepair.patch("gameplay:\n  enable-custom-content: true\n").status());
        assertEquals(NOT_EXPLICIT,GeyserConfigRepair.patch("gameplay:\n  another: false\n").status());
        assertEquals(NOT_EXPLICIT,GeyserConfigRepair.patch("another: false\n").status());
    }
    @Test void malformedQuotedAndDuplicateFailClosed(){
        for(String s:new String[]{"gameplay: [","gameplay: {enable-custom-content: 'false'}","gameplay:\n  enable-custom-content: false\n  enable-custom-content: true\n","base: &x false\ngameplay:\n  enable-custom-content: *x\n","gameplay: {enable-custom-content: off}"}){
            var p=GeyserConfigRepair.patch(s);assertEquals(UNSUPPORTED,p.status(),s);assertEquals(s,p.text());
        }
    }
    @Test void filePatchBackupAndIdempotence()throws Exception{
        Path p=dir.resolve("config.yml");Files.writeString(p,BEFORE);
        var r=GeyserConfigRepair.enable(dir);assertEquals(CHANGED,r.status());assertNotNull(r.backup());assertEquals(BEFORE,Files.readString(r.backup()));assertEquals(BEFORE.replace("enable-custom-content: false","enable-custom-content: true"),Files.readString(p));
        var second=GeyserConfigRepair.enable(dir);assertEquals(ALREADY_ENABLED,second.status());assertNull(second.backup());
        try(var files=Files.list(dir)){assertEquals(1,files.filter(f->f.toString().endsWith(".bak")).count());}
    }
    @Test void bomPreserved()throws Exception{
        Path p=dir.resolve("config.yml");Files.writeString(p,"\uFEFF"+BEFORE);
        var r=GeyserConfigRepair.enable(dir);assertEquals(CHANGED,r.status());assertEquals("\uFEFF"+BEFORE.replace("enable-custom-content: false","enable-custom-content: true"),Files.readString(p));assertEquals("\uFEFF"+BEFORE,Files.readString(r.backup()));
    }
    @Test void malformedLeavesBytesUntouched()throws Exception{
        Path p=dir.resolve("config.yml");String text="gameplay: [invalid";Files.writeString(p,text);assertEquals(UNSUPPORTED,GeyserConfigRepair.enable(dir).status());assertEquals(text,Files.readString(p));
    }
    @Test void missingFileNotCreated(){assertEquals(FAILED,GeyserConfigRepair.enable(dir).status());assertFalse(Files.exists(dir.resolve("config.yml")));}
    @Test void lockRefusesConcurrentRepair()throws Exception{
        Files.writeString(dir.resolve("config.yml"),BEFORE);
        try(var c=java.nio.channels.FileChannel.open(dir.resolve(".geyserheadfixer-config.lock"),StandardOpenOption.CREATE,StandardOpenOption.WRITE);var lock=c.lock()){
            assertEquals(BUSY,GeyserConfigRepair.enable(dir).status());
        }assertEquals(BEFORE,Files.readString(dir.resolve("config.yml")));
    }
}
