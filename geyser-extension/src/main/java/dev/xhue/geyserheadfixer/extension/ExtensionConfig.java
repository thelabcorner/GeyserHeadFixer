package dev.xhue.geyserheadfixer.extension;
import org.yaml.snakeyaml.*;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import dev.xhue.geyserheadfixer.core.AtomicFiles;
import java.io.*;
import java.nio.file.*;
import java.util.*;
record ExtensionConfig(List<Path> catalogs,boolean enabled,int cap,int maxNew,boolean verify,
                       boolean refreshEnabled,boolean scoped,int pollSeconds,int cooldownSeconds,boolean notifyPending,boolean notifyReady,boolean experimentalStock){
    static ExtensionConfig load(Path file)throws IOException{
        if(!Files.exists(file))try(InputStream in=ExtensionConfig.class.getResourceAsStream("/config.yml")){
            if(in==null)throw new IOException("missing default extension config");
            AtomicFiles.write(file,new String(in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));
        }
        LoaderOptions options=new LoaderOptions();options.setAllowDuplicateKeys(false);options.setMaxAliasesForCollections(0);options.setCodePointLimit(65536);options.setNestingDepthLimit(12);
        Object parsed=new Yaml(new SafeConstructor(options)).load(AtomicFiles.read(file,65536));
        if(!(parsed instanceof Map<?,?> top))throw new IOException("extension config must be a mapping");
        Object paths=top.get("catalog-paths");
        if(!(paths instanceof List<?> list)||list.isEmpty()||list.size()>32)throw new IOException("catalog-paths must contain 1–32 paths");
        List<Path> catalogs=new ArrayList<>();
        for(Object value:list){if(!(value instanceof String s)||s.isBlank()||s.length()>4096)throw new IOException("invalid catalog path");catalogs.add(Path.of(s).toAbsolutePath().normalize());}
        Map<?,?> reg=top.get("registration") instanceof Map<?,?> m?m:Map.of();
        Map<?,?> refresh=top.get("refresh") instanceof Map<?,?> m?m:Map.of();
        return new ExtensionConfig(List.copyOf(catalogs),flag(reg,"enabled",true),number(reg,"max-active-heads",1000,1,100000),
            number(reg,"max-new-per-generation",100,0,100000),flag(reg,"verify-registry-presence",true),
            flag(refresh,"enabled",true),flag(refresh,"scoped-skulls",true),
            number(refresh,"poll-seconds",15,2,300),number(refresh,"cooldown-seconds",300,5,3600),
            flag(refresh,"notify-pending",true),flag(refresh,"notify-ready",true),flag(refresh,"experimental-stock",false));
    }
    private static boolean flag(Map<?,?> map,String key,boolean def)throws IOException{
        Object v=map.get(key);if(v==null)return def;if(v instanceof Boolean b)return b;throw new IOException("invalid boolean: "+key);
    }
    private static int number(Map<?,?> map,String key,int def,int min,int max)throws IOException{
        Object v=map.get(key);if(v==null)return def;if(v instanceof Integer n&&n>=min&&n<=max)return n;throw new IOException("invalid integer: "+key);
    }
}
