package dev.xhue.geyserheadfixer.extension;
import org.junit.jupiter.api.Test;
import java.awt.image.BufferedImage;
import java.io.*;
import javax.imageio.ImageIO;
import static org.junit.jupiter.api.Assertions.*;

class StockTextureCacheTest{
    static byte[] png(int w,int h)throws IOException{
        var im=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<h;y++)for(int x=0;x<w;x++)im.setRGB(x,y,0xff000000|(x<<16)|(y<<8)|37);
        var out=new ByteArrayOutputStream();ImageIO.write(im,"png",out);return out.toByteArray();
    }
    @Test void transformsBothLegacyAndModernSkinUv()throws Exception{
        for(int h:new int[]{32,64}){
            var output=StockTextureCache.readPng(StockTextureCache.convert(png(64,h)),48,16);
            for(int layer=0;layer<2;layer++)for(int y=0;y<8;y++)for(int x=0;x<48;x++){
                int sx=x<32?32*layer+x:32*layer+8+x-32,sy=x<32?y+8:y;
                assertEquals(0xff000000|(sx<<16)|(sy<<8)|37,output.getRGB(x,y+8*layer));
            }
        }
    }
    @Test void invalidShapeAndTypeFailClosed()throws Exception{
        assertThrows(IOException.class,()->StockTextureCache.convert(png(128,128)));
        assertThrows(IOException.class,()->StockTextureCache.convert(new byte[]{1,2,3}));
        assertThrows(IOException.class,()->StockTextureCache.verifyCache(png(64,64)));
        StockTextureCache.verifyCache(png(48,16));
    }
}
