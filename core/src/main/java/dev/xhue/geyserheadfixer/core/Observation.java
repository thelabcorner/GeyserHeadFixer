package dev.xhue.geyserheadfixer.core;
import java.util.Objects;
public record Observation(SkinHash hash, Source source, long timeMillis) {
    public enum Source { PLAYER, OPEN_INVENTORY, DROPPED_ITEM, NESTED, IMPORT, PLACED }
    public Observation { Objects.requireNonNull(hash); Objects.requireNonNull(source); if (timeMillis < 0) throw new IllegalArgumentException("negative time"); }
}
