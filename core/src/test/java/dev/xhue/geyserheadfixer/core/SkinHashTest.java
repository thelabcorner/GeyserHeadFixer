package dev.xhue.geyserheadfixer.core;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import static org.junit.jupiter.api.Assertions.*;
class SkinHashTest {
    static final String A="a".repeat(64), B="b".repeat(63), C="c".repeat(32);
    static String encoded(String json){return Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));}
    static String profile(String url){return encoded("{\"textures\":{\"SKIN\":{\"url\":\""+url+"\"}}}");}
    @Test void canonicalCaseAndLegacyLength(){assertEquals(A,SkinHash.parse(A.toUpperCase()).orElseThrow().value());assertTrue(SkinHash.parse(B).isPresent());assertTrue(SkinHash.parse(C).isPresent());}
    @Test void rejectsInvalidHashes(){for(String s:new String[]{"","z".repeat(64),"a".repeat(65),"../"+A,"a".repeat(31)})assertTrue(SkinHash.parse(s).isEmpty());}
    @Test void acceptsMojangUrls(){for(String protocol:new String[]{"http","https"})assertEquals(A,SkinHash.fromUrl(protocol+"://textures.minecraft.net/texture/"+A).orElseThrow().value());}
    @Test void rejectsHostSpoofing(){for(String host:new String[]{"textures.minecraft.net.evil.com","evil.com","textures.minecraft.net@evil.com","evil@textures.minecraft.net","textures.minecraft.net:8080"})assertTrue(SkinHash.fromUrl("https://"+host+"/texture/"+A).isEmpty(),host);}
    @Test void rejectsPathAndQueryTricks(){for(String suffix:new String[]{"/texture/"+A+"?x=1","/texture/"+A+"#x","/textures/"+A,"/texture/%61"+A.substring(1),"/texture/../"+A,"/texture/"+A+"/"})assertTrue(SkinHash.fromUrl("https://textures.minecraft.net"+suffix).isEmpty(),suffix);}
    @Test void extractsProfileWithoutIdentity(){assertEquals(A,SkinHash.fromProfile(profile("http://textures.minecraft.net/texture/"+A)).orElseThrow().value());}
    @Test void equivalentProfilesConverge(){assertEquals(SkinHash.fromProfile(profile("http://textures.minecraft.net/texture/"+A)),SkinHash.fromProfile(encoded("{\"profileName\":\"Another\",\"textures\":{\"SKIN\":{\"url\":\"https://textures.minecraft.net/texture/"+A+"\"}}}")));}
    @Test void invalidAndMissingProfiles(){for(String s:new String[]{"%%%","",encoded("{}"),encoded("[]"),encoded("{\"textures\":{\"CAPE\":{\"url\":\"https://textures.minecraft.net/texture/"+A+"\"}}}"),encoded("{\"textures\":{\"SKIN\":{\"url\":1}}}"),"A".repeat(SkinHash.MAX_PROFILE_CHARS+1)})assertTrue(SkinHash.fromProfile(s).isEmpty());}
    @Test void strictTrailingAndNesting(){assertTrue(SkinHash.fromProfile(encoded("{\"textures\":{\"SKIN\":{\"url\":\"https://textures.minecraft.net/texture/"+A+"\"}}} true")).isEmpty());assertTrue(SkinHash.fromProfile(encoded("[".repeat(30)+"0"+"]".repeat(30))).isEmpty());}
}
