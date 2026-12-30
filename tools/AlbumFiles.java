package cn.crownatlas;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import javax.imageio.*;

/** Keep the 1600x900 field of view and pixels. Only the distribution
 * uses lossy file compression. Source screenshots stay in test profiles. */
final class AlbumFiles {
    // A 5x5 area average uses every original pixel exactly once. Decode the
    // source once, before JPEG compression, and keep only five source rows.
    private static BufferedImage thumbnail(BufferedImage source){
        var small=new BufferedImage(320,180,BufferedImage.TYPE_INT_RGB);
        var band=new int[1600*5];
        for(int y=0;y<180;y++){
            source.getRGB(0,y*5,1600,5,band,0,1600);
            for(int x=0;x<320;x++){
                int red=0,green=0,blue=0;
                for(int i=x*5;i<band.length;i+=1600)for(int k=i;k<i+5;k++){
                    int rgb=band[k];
                    red+=rgb>>16&255;
                    green+=rgb>>8&255;
                    blue+=rgb&255;
                }
                small.setRGB(x,y,((red+12)/25<<16)|((green+12)/25<<8)|(blue+12)/25);
            }
        }
        return small;
    }

    private static void jpeg(BufferedImage image,Path out,float quality)throws IOException{
        var writer=ImageIO.getImageWritersByFormatName("jpeg").next();
        var codec=writer.getDefaultWriteParam();
        codec.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        codec.setCompressionQuality(quality);
        try(var sink=Files.newOutputStream(out);
            var stream=new javax.imageio.stream.MemoryCacheImageOutputStream(sink)){
            writer.setOutput(stream);
            writer.write(null,new IIOImage(image,null,null),codec);
        }finally{
            writer.dispose();image.flush();
        }
    }

    private static void photo(Path raw,Path out,Path thumb)throws IOException{
        BufferedImage result=ImageIO.read(raw.toFile());
        if(result==null||result.getWidth()!=1600||result.getHeight()!=900)throw new IOException("unexpected shot: "+raw);
        if(result.getType()!=BufferedImage.TYPE_INT_RGB&&result.getType()!=BufferedImage.TYPE_3BYTE_BGR){
            var target=new BufferedImage(1600,900,BufferedImage.TYPE_INT_RGB);
            var g=target.createGraphics();
            g.drawImage(result,0,0,null);
            g.dispose();result.flush();result=target;
        }
        if(thumb!=null)jpeg(thumbnail(result),thumb,.87f);
        jpeg(result,out,.94f);
    }
    private static Path resolve(Path base,String name)throws IOException{
        Path p=base.resolve(name).normalize();
        if(!p.startsWith(base)||Files.isSymbolicLink(p))throw new IOException("unexpected path "+p);
        return p;
    }
    public static void main(String[] args)throws IOException{
        var root=Path.of(args[1]).toAbsolutePath().normalize();
        var entries=Files.readAllLines(Path.of(args[2]),StandardCharsets.UTF_8);
        if(args[0].equals("shots")){
            // Optional fourth argument: one alias per line for the guide's strip.
            var wanted=new HashSet<String>();
            if(args.length>3){
                for(String key:Files.readAllLines(Path.of(args[3]),StandardCharsets.UTF_8)){
                    if(!key.matches("[a-z0-9_-]+")||!wanted.add(key))throw new IOException("bad or duplicate thumbnail "+key);
                }
            }
            Files.createDirectories(resolve(root,"photos"));
            if(!wanted.isEmpty())Files.createDirectories(resolve(root,"thumb"));
            int n=0,count=wanted.size();
            for(String item:entries){
                String[] parts=item.split("\\t");
                if(parts.length!=2||!parts[0].matches("[a-z0-9_-]+"))throw new IOException("bad photo alias "+item);
                String file=parts[0]+".jpg";
                var thumb=wanted.remove(parts[0])?resolve(root,"thumb/"+file):null;
                photo(Path.of(parts[1]),resolve(root,"photos/"+file),thumb);
                if(++n%50==0)System.out.println(n+" photos");
            }
            if(!wanted.isEmpty())throw new IOException("missing thumbnail sources "+wanted);
            System.out.println("Published "+n+" photos, "+count+" thumbnails.");
            return;
        }
        if(!args[0].equals("zip"))throw new IOException("specify shots or zip");
        var target=resolve(root,args[3]);
        var tmp=Files.createTempFile(root,"atlas-bundle-",".tmp");
        try{
            try(var z=new ZipOutputStream(new java.io.BufferedOutputStream(Files.newOutputStream(tmp)))){
                z.setLevel(Deflater.BEST_SPEED);
                for(String key:entries){
                    var path=resolve(root,key);
                    if(!Files.isRegularFile(path)||Files.size(path)==0)throw new IOException("missing "+key);
                    z.putNextEntry(new ZipEntry(key));
                    Files.copy(path,z);
                    z.closeEntry();
                }
            }
            try(var z=new ZipFile(tmp.toFile())){
                if(z.size()!=entries.size())throw new IOException("incomplete archive");
                for(String key:entries){
                    var entry=z.getEntry(key);
                    var crc=new CRC32();
                    try(var in=new CheckedInputStream(z.getInputStream(entry),crc)){
                        in.transferTo(java.io.OutputStream.nullOutputStream());
                    }
                    if(crc.getValue()!=entry.getCrc())throw new IOException("invalid CRC "+key);
                }
            }
            Files.move(tmp,target,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
            System.out.printf(Locale.ROOT,"Verified %d entries, %.2f MiB%n",entries.size(),Files.size(target)/1048576.);
        }finally{Files.deleteIfExists(tmp);}
    }
}
