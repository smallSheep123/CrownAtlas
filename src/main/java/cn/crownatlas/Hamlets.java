package cn.crownatlas;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Fixed local names for settlements of the original survey. Coordinates
 * belong to the key so a later reordering cannot silently move a name. */
final class Hamlets {
    private Hamlets(){}
    private record Entry(int x,int z,String label){}
    private static final Map<Integer,Entry> SITES=read();

    private static Map<Integer,Entry> read(){
        var entries=new HashMap<Integer,Entry>();
        var names=new HashSet<String>();
        try(var in=Hamlets.class.getResourceAsStream("/cn/crownatlas/hamlets.tsv")){
            if(in==null)throw new FileNotFoundException("Missing hamlets.tsv");
            var reader=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8));
            for(String line;(line=reader.readLine())!=null;){
                if(line.startsWith("#")||line.isBlank())continue;
                var fields=line.split("\\t",-1);
                if(fields.length!=4)throw new IOException("Expected four fields: "+line);
                int id=Integer.parseInt(fields[0]);
                var e=new Entry(Integer.parseInt(fields[1]),Integer.parseInt(fields[2]),fields[3]);
                if(e.label.isBlank()||!names.add(e.label)||entries.put(id,e)!=null)
                    throw new IOException("Duplicate or blank hamlet: "+line);
            }
        }catch(IOException e){throw new UncheckedIOException(e);}
        return Map.copyOf(entries);
    }

    static String name(int id,int x,int z){
        var e=SITES.get(id);
        if(e==null||e.x!=x||e.z!=z)throw new IllegalStateException("No hamlet at "+id+" ("+x+", "+z+")");
        return e.label;
    }
}
