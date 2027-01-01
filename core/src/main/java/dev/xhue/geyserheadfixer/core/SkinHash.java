package dev.xhue.geyserheadfixer.core;

import com.google.gson.*;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import com.google.gson.Strictness;
import java.io.StringReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/** Immutable canonical texture identity. Never makes a network request. */
public record SkinHash(String value) implements Comparable<SkinHash> {
    private static final Pattern HEX = Pattern.compile("[0-9a-fA-F]{32,64}");
    public static final int MAX_PROFILE_CHARS = 16_384;
    public SkinHash {
        if (value == null || !HEX.matcher(value).matches()) throw new IllegalArgumentException("Invalid texture hash");
        value = value.toLowerCase(Locale.ROOT);
    }
    public static Optional<SkinHash> parse(String value) {
        if (value == null || !HEX.matcher(value).matches()) return Optional.empty();
        return Optional.of(new SkinHash(value));
    }
    public static Optional<SkinHash> fromUrl(String raw) {
        if (raw == null || raw.length() > 256) return Optional.empty();
        try {
            URI uri = URI.create(raw);
            String scheme = uri.getScheme();
            if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))
                || !"textures.minecraft.net".equalsIgnoreCase(uri.getHost())
                || uri.getRawUserInfo() != null || uri.getPort() != -1
                || uri.getRawQuery() != null || uri.getRawFragment() != null) return Optional.empty();
            String path = uri.getRawPath();
            if (path == null || !path.startsWith("/texture/")) return Optional.empty();
            return parse(path.substring(9));
        } catch (IllegalArgumentException ex) { return Optional.empty(); }
    }
    public static Optional<SkinHash> fromProfile(String base64) {
        if (base64 == null || base64.length() > MAX_PROFILE_CHARS) return Optional.empty();
        try {
            byte[] decoded = Base64.getDecoder().decode(base64);
            // Bounded input, strict parser, explicitly shallow traversal of only expected keys.
            String json = new String(decoded, StandardCharsets.UTF_8);
            JsonReader reader = new JsonReader(new StringReader(json));
            reader.setStrictness(Strictness.STRICT);
            reader.setNestingLimit(16);
            JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
            if (reader.peek() != JsonToken.END_DOCUMENT) return Optional.empty();
            JsonObject skin = root.getAsJsonObject("textures").getAsJsonObject("SKIN");
            JsonElement url = skin.get("url");
            return url != null && url.isJsonPrimitive() && url.getAsJsonPrimitive().isString()
                ? fromUrl(url.getAsString()) : Optional.empty();
        } catch (RuntimeException | IOException ex) { return Optional.empty(); }
    }
    @Override public int compareTo(SkinHash other) { return value.compareTo(other.value); }
}
