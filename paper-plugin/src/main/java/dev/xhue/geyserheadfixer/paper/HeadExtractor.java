package dev.xhue.geyserheadfixer.paper;

import com.destroystokyo.paper.profile.ProfileProperty;
import dev.xhue.geyserheadfixer.core.SkinHash;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import java.util.Collection;
import java.util.Optional;
import java.util.LinkedHashMap;
import java.util.Map;

/** Reads static texture data only. No profile lookup/network on the game thread. */
final class HeadExtractor {
    private HeadExtractor(){}
    // Paper main-thread only, bounded even for malformed or repeated profile payloads.
    private static final Map<String,Optional<SkinHash>> CACHE = new LinkedHashMap<>(128,.75f,true){
        @Override protected boolean removeEldestEntry(Map.Entry<String,Optional<SkinHash>> eldest){return size()>2048;}
    };
    static Optional<SkinHash> extract(ItemStack item) {
        if(item==null || item.getType()!=Material.PLAYER_HEAD)return Optional.empty();
        try {
            ResolvableProfile p=item.getData(DataComponentTypes.PROFILE);
            if(p!=null) {
                var hash=fromProperties(p.properties());
                if(hash.isPresent())return hash;
                // Dynamic profiles with no texture are deliberately not resolved by this adapter.
                if(p.dynamic())return Optional.empty();
            }
            // Fallback for items exposing their profile through stable SkullMeta.
            if(item.getItemMeta() instanceof SkullMeta m && m.getPlayerProfile()!=null)
                return fromProperties(m.getPlayerProfile().getProperties());
        }catch(RuntimeException e){/* isolated malformed item; caller continues */}
        return Optional.empty();
    }
    static Optional<SkinHash> fromProperties(Collection<ProfileProperty> properties) {
        if(properties==null)return Optional.empty();
        for(ProfileProperty prop:properties) {
            if(!"textures".equals(prop.getName()))continue;
            String encoded=prop.getValue();
            if(encoded==null||encoded.length()>SkinHash.MAX_PROFILE_CHARS)continue;
            var hash=encoded.length()<=4096?CACHE.computeIfAbsent(encoded,SkinHash::fromProfile):SkinHash.fromProfile(encoded);
            if(hash.isPresent())return hash;
        }
        return Optional.empty();
    }
}
