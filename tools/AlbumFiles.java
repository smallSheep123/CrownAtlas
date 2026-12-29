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
    private static void photo(Path raw,Path out)throws IOException{
        BufferedImage result=ImageIO.read(raw.toFile());
        if(result==null||result.getWidth()!=1600||result.getHeight()!=900)throw new IOException("unexpected shot: "+raw);
        if(result.getType()!=BufferedImage.TYPE_INT_RGB&&result.getType()!=BufferedImage.TYPE_3BYTE_BGR){
            var target=new BufferedImage(1600,900,BufferedImage.TYPE_INT_RGB);
            var g=target.createGraphics();
            g.drawImage(result,0,0,null);
            g.dispose();result.flush();result=target;
        }
        var writer=ImageIO.getImageWritersByFormatName("jpeg").next();
        var codec=writer.getDefaultWriteParam();
        codec.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        codec.setCompressionQuality(.94f);
        try(var stream=ImageIO.createImageOutputStream(Files.newOutputStream(out))){
            writer.setOutput(stream);
            writer.write(null,new IIOImage(result,null,null),codec);
        }finally{
            writer.dispose();result.flush();
        }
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
            Files.createDirectories(root.resolve("photos"));
            int n=0;
            for(String item:entries){
                String[] parts=item.split("\\t");
                if(!parts[0].matches("[a-z0-9_-]+"))throw new IOException("bad photo alias "+item);
                photo(Path.of(parts[1]),resolve(root,"photos/"+parts[0]+".jpg"));
                if(++n%50==0)System.out.println(n+" photos");
            }
            System.out.println("Published "+n+" photos.");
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
