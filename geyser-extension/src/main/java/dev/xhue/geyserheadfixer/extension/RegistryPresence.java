package dev.xhue.geyserheadfixer.extension;
import java.util.*;
/** Optional read-only probe. Registry hash presence is NOT proof of pack delivery or icon rendering. */
final class RegistryPresence {
    private RegistryPresence(){}
    static OptionalInt count(Collection<String> submitted,ClassLoader loader){
        try{
            Class<?> type=Class.forName("org.geysermc.geyser.registry.BlockRegistries",false,loader);
            Object registry=type.getField("CUSTOM_SKULLS").get(null);
            Object value=registry.getClass().getMethod("get").invoke(registry);
            if(!(value instanceof Map<?,?> map))return OptionalInt.empty();
            int count=0;for(String hash:submitted)if(map.containsKey(hash))count++;
            return OptionalInt.of(count);
        }catch(ReflectiveOperationException|LinkageError|RuntimeException e){return OptionalInt.empty();}
    }
}
