package cn.crownatlas;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Locale;
import java.util.concurrent.*;
import javax.imageio.*;
import javax.imageio.stream.FileImageOutputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import static cn.crownatlas.AtlasSmoke.check;
import static cn.crownatlas.AtlasSmoke.log;

/**
 * Opt-in capture of the disposable single-player QA world, never the
 * desktop. A bounded encoder keeps both the walk and the independent
 * water survey from accumulating uncompressed frames.
 */
final class AtlasSmokeFilm {
    private final ExecutorService encode=Executors.newSingleThreadExecutor(r->{
        var t=new Thread(r,"Atlas travel proof");t.setDaemon(true);return t;
    });
    private final Semaphore capacity=new Semaphore(2);
    private final Path dir;
    private final BufferedWriter trail;
    private volatile Throwable error;
    private BufferedImage rgb;
    private int count,missed,saved;
    private long next=-1;
    AtlasSmokeFilm(Minecraft mc)throws IOException{
        var root=mc.gameDirectory.toPath().toRealPath();
        check(root.getFileName().toString().startsWith("atlas-qa-"),"unexpected capture root");
        dir=Files.createDirectory(root.resolve("journey"));
        check(Files.getFileStore(root).getUsableSpace()>(8L<<30),"low space for film");
        trail=Files.newBufferedWriter(dir.resolve("track.tsv"),StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW);
        trail.write("frame\ttick\tday\tstage\tx\ty\tz\tyaw\tpitch\n");
    }
    void sample(Minecraft mc,String stage){
        if(mc.screen!=null||!mc.options.hideGui||mc.player==null||mc.level==null)return;
        long tick=mc.level.getGameTime();
        if(tick<next)return;
        var p=mc.player;
        // A metre of gangway includes two stair treads. Sample the climb
        // more closely without increasing the cost of the full road film.
        boolean boarding=stage.equals("TREK")&&Math.abs(p.getX()-2356.5)<1
                &&p.getZ()>=65&&p.getZ()<=75;
        next=tick+(boarding?2:4);
        check(error==null,"encoder "+error);
        if(!capacity.tryAcquire()){missed++;return;}
        int n=count++;
        String row=String.format(Locale.ROOT,"%d\t%d\t%d\t%s\t%.3f\t%.3f\t%.3f\t%.2f\t%.2f%n",n,
                tick,mc.level.getDayTime(),stage,p.getX(),p.getY(),p.getZ(),p.getYRot(),p.getXRot());
        var pixels=Screenshot.takeScreenshot(mc.getMainRenderTarget());
        encode.execute(()->{
            try(pixels){
                int w=pixels.getWidth(),h=pixels.getHeight();
                if(rgb==null)rgb=new BufferedImage(w,h,BufferedImage.TYPE_INT_BGR);
                if(w!=rgb.getWidth()||h!=rgb.getHeight())throw new IOException("capture size changed");
                // Native RGBA is little endian. TYPE_INT_BGR consumes
                // exactly its lower 24 bits and ignores the top byte.
                int[] data=((DataBufferInt)rgb.getRaster().getDataBuffer()).getData();
                System.arraycopy(pixels.getPixelsRGBA(),0,data,0,w*h);
                Path path=dir.resolve(String.format(Locale.ROOT,"%05d.jpg",n));
                var writer=ImageIO.getImageWritersByFormatName("jpeg").next();
                try(var out=new FileImageOutputStream(path.toFile())){
                    writer.setOutput(out);
                    var params=writer.getDefaultWriteParam();
                    params.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                    params.setCompressionQuality(.91f);
                    writer.write(null,new IIOImage(rgb,null,null),params);
                }finally{writer.dispose();}
                trail.write(row);
                if(++saved%125==0)trail.flush();
            }catch(Throwable e){error=e;}finally{capacity.release();}
        });
    }
    void finish(){
        encode.shutdown();
        try{
            if(!encode.awaitTermination(20,TimeUnit.SECONDS))throw new IOException("frame queue timeout");
            trail.close();
        }catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException(e);}
         catch(IOException e){throw new UncheckedIOException(e);}
        check(error==null&&count==saved&&saved>0,"travel film "+error);
        log("FILM saved="+saved+" skipped="+missed+" at="+dir);
    }
}
