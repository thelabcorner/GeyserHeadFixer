package dev.xhue.geyserheadfixer.extension;

import javax.imageio.*;
import javax.imageio.stream.ImageInputStream;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;

/** Stage Mojang skull textures before touching any Geyser registry or network listener. */
final class StockTextureCache {
    private static final int MAX_BYTES=1_048_576;
    private static final HttpClient HTTP=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6)).followRedirects(HttpClient.Redirect.NEVER).build();
    static Map<String,byte[]> prepare(Collection<String> hashes,Path cache)throws IOException,InterruptedException{
        Map<String,byte[]> results=new LinkedHashMap<>();
        for(String hash:hashes){
            if(!hash.matches("[a-f0-9]{32,64}"))throw new IOException("invalid skull hash");
            Path path=cache.resolve(hash+".png");
            if(Files.exists(path)){
                if(Files.isSymbolicLink(path)||Files.size(path)>MAX_BYTES)throw new IOException("invalid existing skull cache file");
                byte[] data=Files.readAllBytes(path);
                verifyCache(data);results.put(hash,data);continue;
            }
            var response=HTTP.send(HttpRequest.newBuilder(URI.create("https://textures.minecraft.net/texture/"+hash))
                .timeout(Duration.ofSeconds(12)).GET().build(),HttpResponse.BodyHandlers.ofInputStream());
            try(var in=response.body()){
                if(response.statusCode()!=200)throw new IOException("Mojang texture returned HTTP "+response.statusCode());
                byte[] data=in.readNBytes(MAX_BYTES+1);if(data.length>MAX_BYTES)throw new IOException("texture exceeds size limit");
                results.put(hash,convert(data));
            }
        }
        return results;
    }
    static BufferedImage readPng(byte[] data,int width,int... heights)throws IOException{
        try(ImageInputStream in=ImageIO.createImageInputStream(new ByteArrayInputStream(data))){
            if(in==null)throw new IOException("invalid image input");
            var readers=ImageIO.getImageReaders(in);
            if(!readers.hasNext())throw new IOException("no image reader");
            var reader=readers.next();
            try{
                reader.setInput(in,true,true);
                int h=reader.getHeight(0);
                if(!"png".equalsIgnoreCase(reader.getFormatName())||reader.getWidth(0)!=width||
                    java.util.Arrays.stream(heights).noneMatch(x->x==h))throw new IOException("unsupported texture format or dimensions");
                return reader.read(0);
            }finally{reader.dispose();}
        }
    }
    static void verifyCache(byte[] data)throws IOException{readPng(data,48,16).flush();}
    static byte[] convert(byte[] data)throws IOException{
        var skin=readPng(data,64,32,64);
        var atlas=new BufferedImage(48,16,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=atlas.createGraphics();
        try{
            // Standard Minecraft skin UV layout: four sides then top/bottom; base and hat rows.
            for(int layer=0;layer<2;layer++){
                int sx=32*layer,sy=8*layer;
                g.drawImage(skin,0,sy,32,sy+8,sx,8,sx+32,16,null);
                g.drawImage(skin,32,sy,48,sy+8,sx+8,0,sx+24,8,null);
            }
        }finally{g.dispose();skin.flush();}
        try(var out=new ByteArrayOutputStream()){
            if(!ImageIO.write(atlas,"png",out))throw new IOException("PNG encoder missing");
            return out.toByteArray();
        }finally{atlas.flush();}
    }
}
