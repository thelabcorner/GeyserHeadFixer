package dev.xhue.geyserheadfixer.core;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import static java.nio.file.StandardCopyOption.*;
public final class AtomicFiles {
    private AtomicFiles() {}
    public static void write(Path target, String data) throws IOException {
        Path absolute = target.toAbsolutePath();
        Files.createDirectories(absolute.getParent());
        Path temp = Files.createTempFile(absolute.getParent(), absolute.getFileName().toString(), ".tmp");
        try {
            byte[] bytes = data.getBytes(StandardCharsets.UTF_8);
            try (FileChannel f = FileChannel.open(temp, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
                ByteBuffer b = ByteBuffer.wrap(bytes); while(b.hasRemaining()) f.write(b); f.force(true);
            }
            try { Files.move(temp, absolute, REPLACE_EXISTING, ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException e) { Files.move(temp, absolute, REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temp); }
    }
    public static String read(Path p, long maximum) throws IOException {
        // Read at most limit+1 bytes, even if concurrently replaced/grown.
        if (maximum < 0 || maximum >= Integer.MAX_VALUE) throw new IllegalArgumentException("invalid file limit");
        try (var in = Files.newInputStream(p)) {
            byte[] bytes = in.readNBytes((int)maximum+1);
            if (bytes.length > maximum) throw new IOException("file exceeds size limit: "+p.getFileName());
            return new String(bytes, StandardCharsets.UTF_8);
        }
    }
}
