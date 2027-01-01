package dev.xhue.geyserheadfixer.core;

import org.yaml.snakeyaml.*;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.nodes.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.util.*;
import static java.nio.file.StandardCopyOption.*;

/** Surgical, opt-in edit of one explicit boolean. No config serialization or runtime reconfiguration. */
public final class GeyserConfigRepair {
    public enum Status { CHANGED, ALREADY_ENABLED, NOT_EXPLICIT, UNSUPPORTED, BUSY, FAILED }
    public record Patch(Status status,String text){}
    public record Result(Status status,Path backup) {
        public String message(){
            return switch(status){
                case CHANGED -> "Custom content enabled on disk. Backup saved. "+GeyserPrerequisite.RESTART;
                case ALREADY_ENABLED -> "Custom content is already enabled on disk. "+GeyserPrerequisite.RESTART+" Check overrides if it stays disabled.";
                case NOT_EXPLICIT -> "No explicit custom-content setting found. Check Geyser config or overrides manually.";
                case UNSUPPORTED -> "Config layout is unsupported or invalid. Nothing changed; edit the setting manually.";
                case BUSY -> "A config repair is in progress. Try again shortly.";
                case FAILED -> "Could not safely update Geyser's config. Check the file and permissions; no restart was requested.";
            };
        }
    }
    private static final int LIMIT=1024*1024;
    private GeyserConfigRepair(){}
    private static Yaml yaml(){
        LoaderOptions o=new LoaderOptions();
        o.setAllowDuplicateKeys(false);o.setAllowRecursiveKeys(false);o.setMaxAliasesForCollections(0);
        o.setNestingDepthLimit(24);o.setCodePointLimit(LIMIT);
        return new Yaml(new SafeConstructor(o));
    }
    private static Node get(Node n,String key){
        if(!(n instanceof MappingNode map))return null;
        for(NodeTuple tuple:map.getValue())if(tuple.getKeyNode() instanceof ScalarNode k&&k.getValue().equals(key))return tuple.getValueNode();
        return null;
    }
    public static Patch patch(String text){
        if(text==null||text.length()>LIMIT)return new Patch(Status.UNSUPPORTED,text);
        try{
            Object parsed=yaml().load(text);
            if(!(parsed instanceof Map<?,?> root))return new Patch(Status.UNSUPPORTED,text);
            Object sub=root.get("gameplay");
            if(!(sub instanceof Map<?,?> gameplay))return new Patch(sub==null?Status.NOT_EXPLICIT:Status.UNSUPPORTED,text);
            if(!gameplay.containsKey("enable-custom-content"))return new Patch(Status.NOT_EXPLICIT,text);
            Object current=gameplay.get("enable-custom-content");
            if(Boolean.TRUE.equals(current))return new Patch(Status.ALREADY_ENABLED,text);
            if(!Boolean.FALSE.equals(current))return new Patch(Status.UNSUPPORTED,text);
            Node value=get(get(yaml().compose(new StringReader(text)),"gameplay"),"enable-custom-content");
            if(!(value instanceof ScalarNode scalar)||scalar.getScalarStyle()!=DumperOptions.ScalarStyle.PLAIN)return new Patch(Status.UNSUPPORTED,text);
            // SnakeYAML marks are Unicode-codepoint offsets, not UTF-16 indices.
            int start=text.offsetByCodePoints(0,scalar.getStartMark().getIndex());
            int end=text.offsetByCodePoints(0,scalar.getEndMark().getIndex());
            String token=text.substring(start,end);
            if(!token.equalsIgnoreCase("false"))return new Patch(Status.UNSUPPORTED,text);
            String next=text.substring(0,start)+"true"+text.substring(end);
            // Ensure no aliases, merges or non-target semantic values changed.
            Map<Object,Object> expected=new LinkedHashMap<>(root);
            Map<Object,Object> expectedGameplay=new LinkedHashMap<>(gameplay);
            expectedGameplay.put("enable-custom-content",true);
            expected.put("gameplay",expectedGameplay);
            if(!expected.equals(yaml().load(next)))return new Patch(Status.UNSUPPORTED,text);
            return new Patch(Status.CHANGED,next);
        }catch(RuntimeException e){return new Patch(Status.UNSUPPORTED,text);}
    }
    public static Result enable(Path configDirectory){
        if(configDirectory==null)return new Result(Status.FAILED,null);
        Path file=configDirectory.toAbsolutePath().normalize().resolve("config.yml");
        Path lockPath=file.resolveSibling(".geyserheadfixer-config.lock");
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS))return new Result(Status.FAILED,null);
        if(Files.isSymbolicLink(lockPath))return new Result(Status.FAILED,null);
        try(FileChannel channel=FileChannel.open(lockPath,StandardOpenOption.CREATE,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS)){
            try(FileLock lock=channel.tryLock()){
                if(lock==null)return new Result(Status.BUSY,null);
                byte[] original=read(file);
                String text=new String(original,StandardCharsets.UTF_8);
                if(!Arrays.equals(original,text.getBytes(StandardCharsets.UTF_8)))return new Result(Status.UNSUPPORTED,null);
                // A leading BOM is preserved; parse the body to keep source offsets reliable.
                String bom=text.startsWith("\uFEFF")?"\uFEFF":"";
                Patch patch=patch(text.substring(bom.length()));
                if(patch.status()!=Status.CHANGED)return new Result(patch.status(),null);
                Path backup=Files.createTempFile(file.getParent(),"config.yml.geyserheadfixer-",".bak");
                Path temp=null;
                boolean backed=false;
                try{
                    copyPermissions(file,backup);forceWrite(backup,original);backed=true;
                    temp=Files.createTempFile(file.getParent(),".geyserheadfixer-config-",".tmp");
                    copyPermissions(file,temp);forceWrite(temp,(bom+patch.text()).getBytes(StandardCharsets.UTF_8));
                    if(!Arrays.equals(original,read(file)))return new Result(Status.FAILED,backup);
                    // Refuse non-atomic replacement rather than clobber a live config on an unsupported filesystem.
                    Files.move(temp,file,REPLACE_EXISTING,ATOMIC_MOVE);
                    return new Result(Status.CHANGED,backup);
                }finally{if(temp!=null)Files.deleteIfExists(temp);if(!backed)Files.deleteIfExists(backup);}
            }catch(OverlappingFileLockException e){return new Result(Status.BUSY,null);}
        }catch(IOException|RuntimeException e){return new Result(Status.FAILED,null);}
    }
    private static byte[] read(Path file)throws IOException{
        try(var in=Files.newInputStream(file,LinkOption.NOFOLLOW_LINKS)){
            byte[] data=in.readNBytes(LIMIT+1);
            if(data.length>LIMIT)throw new IOException("config too large");
            return data;
        }
    }
    private static void forceWrite(Path path,byte[] bytes)throws IOException{
        try(FileChannel c=FileChannel.open(path,StandardOpenOption.WRITE,StandardOpenOption.TRUNCATE_EXISTING)){
            ByteBuffer b=ByteBuffer.wrap(bytes);while(b.hasRemaining())c.write(b);c.force(true);
        }
    }
    private static void copyPermissions(Path source,Path target)throws IOException{
        var posix=Files.getFileAttributeView(source,PosixFileAttributeView.class,LinkOption.NOFOLLOW_LINKS);
        if(posix!=null){
            var attrs=posix.readAttributes();
            var dst=Files.getFileAttributeView(target,PosixFileAttributeView.class);
            if(dst==null)throw new IOException("cannot preserve config permissions");
            dst.setPermissions(attrs.permissions());
            if(!dst.readAttributes().owner().equals(attrs.owner()))dst.setOwner(attrs.owner());
            if(!dst.readAttributes().group().equals(attrs.group()))dst.setGroup(attrs.group());
        }
        var acl=Files.getFileAttributeView(source,AclFileAttributeView.class,LinkOption.NOFOLLOW_LINKS);
        if(acl!=null){
            var dst=Files.getFileAttributeView(target,AclFileAttributeView.class);
            if(dst==null)throw new IOException("cannot preserve config ACL");
            if(!dst.getOwner().equals(acl.getOwner()))dst.setOwner(acl.getOwner());
            dst.setAcl(acl.getAcl());
        }
    }
}
