package cn.crownatlas;

import java.io.*;
import java.nio.file.*;
import java.util.Arrays;
import java.util.zip.*;

/** Offline, deterministic in village/direction order. Never samples another
 * cached bank: VillageBank.banks uses Atlas.uncut, even during --verify. */
public final class BakeVillageBanks {
    static byte[] pack(short[] values)throws IOException{
        if(values.length==0)return new byte[0];
        var buffer=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(new BufferedOutputStream(new DeflaterOutputStream(buffer)))){
            for(short v:values)out.writeShort(v);
        }
        byte[] packed=buffer.toByteArray();
        if(!Arrays.equals(values,VillageBank.unpack(packed)))throw new IOException("Village bank round trip");
        return packed;
    }
    static void write(Path path,byte[][] data)throws IOException{
        try(var checked=new CheckedOutputStream(new BufferedOutputStream(Files.newOutputStream(path)),new CRC32());
            var out=new DataOutputStream(checked)){
            out.write(VillageBank.header());
            for(var t:Atlas.graph.towns)if(t.kind()!=4)for(int d=0;d<4;d++){
                byte[] packed=data[t.id()*4+d];
                out.writeShort(packed.length);
                out.write(packed);
            }
            out.writeInt((int)checked.getChecksum().getValue());
        }
    }
    static byte[][] read(Path path)throws IOException{
        try(var in=Files.newInputStream(path)){return VillageBank.read(in);}
    }
    public static void main(String... args)throws IOException{
        boolean verify=args.length>0&&args[0].equals("--verify");
        int first=verify?1:0;
        if(args.length>first+1)throw new IllegalArgumentException("[--verify] [path]");
        Path path=Path.of(args.length>first?args[first]:"src/main/resources"+VillageBank.RESOURCE).toAbsolutePath();
        var towns=Atlas.graph.towns;
        byte[][] data=verify?read(path):new byte[4*towns.size()][];
        int total=0,active=0,edits=0;
        for(var t:towns)if(t.kind()!=4)for(int d=0;d<4;d++){
            int k=t.id()*4+d;
            var raw=VillageBank.banks(t,d);
            if(verify){
                // Compare deltas rather than zlib output, which can vary across JDKs.
                if(!Arrays.equals(raw,VillageBank.unpack(data[k])))
                    throw new IOException("Stale village bank town="+t.id()+" dir="+d);
            }else data[k]=pack(raw);
            if(raw.length>0)active++;
            for(short s:raw)if(s!=0)edits++;
            if(++total%128==0)System.out.println("Surveyed "+total+" strips");
        }
        if(!verify){
            Files.createDirectories(path.getParent());
            var tmp=Files.createTempFile(path.getParent(),"village-bank-",".tmp");
            try{
                write(tmp,data);
                // Read with the runtime parser before replacing a working file.
                if(!Arrays.deepEquals(read(tmp),data))throw new IOException("Village bank index round trip");
                Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING);
            }finally{Files.deleteIfExists(tmp);}
        }
        System.out.printf("%s %d strips, %d nonempty, %d deltas, %d bytes%n",
            verify?"Verified":"Baked",total,active,edits,Files.size(path));
    }
}
