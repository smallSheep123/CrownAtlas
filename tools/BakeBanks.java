package cn.crownatlas;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.DeflaterOutputStream;

/** Build-time survey. Rebuild only if the height field or layout changes.
 * No game bootstrap, player data, seed or generated regions are involved. */
public final class BakeBanks {
    private static byte[] run(Routes.Place p) {
        var values=new Gully(p).compute();
        if(values.length==0)return new byte[0];
        var buffer=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(new BufferedOutputStream(new DeflaterOutputStream(buffer)))){
            for(short v:values)out.writeShort(v);
        }catch(IOException ex){throw new UncheckedIOException(ex);}
        byte[] packed=buffer.toByteArray();
        if(!Arrays.equals(values,Gully.unpack(p,packed)))
            throw new IllegalArgumentException("Bad profile at "+p);
        return packed;
    }
    public static void main(String... args)throws Exception{
        var bank=Atlas.graph.places;
        boolean verify=args.length==1&&args[0].equals("--verify");
        if(!verify&&args.length>1)throw new IllegalArgumentException("[--verify|path]");
        Path path=Path.of(!verify&&args.length==1?args[0]:"src/main/resources"+Gully.RESOURCE);
        Files.createDirectories(path.toAbsolutePath().getParent());
        var pool=Executors.newFixedThreadPool(Math.min(4,Runtime.getRuntime().availableProcessors()));
        var result=new ArrayList<Future<byte[]>>();
        var buffer=new ByteArrayOutputStream();
        int edits=0;
        try(var out=new DataOutputStream(buffer)){
            for(var p:bank)result.add(pool.submit(()->run(p)));
            out.writeInt(Gully.MAGIC);out.writeInt(Gully.R);out.writeInt(bank.size());
            for(int i=0;i<bank.size();i++){
                var p=bank.get(i);
                byte[] payload=result.get(i).get();
                if(payload.length>0)edits++;
                out.writeInt(p.x());out.writeInt(p.z());out.writeInt(p.y());
                out.writeInt(payload.length);out.write(payload);
                if(i%300==299)System.out.println("Checked "+(i+1)+", adjusted "+edits);
            }
        }finally{pool.shutdownNow();}
        System.out.println("Surveyed "+bank.size()+" sites, saved "+edits+" bank profiles, "+buffer.size()+" bytes.");
        if(verify){
            if(!Arrays.equals(Files.readAllBytes(path),buffer.toByteArray()))throw new IOException("Rebuild "+path);
        }else{
            var tmp=Files.createTempFile(path.toAbsolutePath().getParent(),"bank-",".tmp");
            Files.write(tmp,buffer.toByteArray());Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
