package cn.crownatlas;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Validate the files as consumed by the game, including duplicate keys
 * (invisible once the language has been flattened into a Map). */
public final class JourneyLanguageCheck {
    private static Map<String,List<Integer>> parse(JsonReader reader,String locale)throws IOException{
        var rows=new TreeMap<String,List<Integer>>();
        reader.setLenient(false);
        reader.beginObject();
        while(reader.hasNext()){
            String key=reader.nextName();
            if(reader.peek()!=JsonToken.STRING||rows.containsKey(key))
                throw new IOException(locale+" duplicate or non-text key "+key);
            String label=reader.nextString();
            int implicit=0;
            List<Integer> slots=new ArrayList<>();
            for(int i=0;i<label.length();i++){
                if(label.charAt(i)!='%'||i+1>=label.length())continue;
                if(label.charAt(i+1)=='%'){i++;continue;}
                int j=i+1;
                while(j<label.length()&&Character.isDigit(label.charAt(j)))j++;
                if(j>i+1&&j+1<label.length()&&label.charAt(j)=='$'&&label.charAt(j+1)=='s'){
                    int n=Integer.parseInt(label.substring(i+1,j));
                    if(n<1)throw new IOException(locale+" invalid index "+key);
                    slots.add(n);i=j+1;
                }else if(label.charAt(i+1)=='s'){slots.add(++implicit);i++;}
            }
            Collections.sort(slots);rows.put(key,slots);
        }
        reader.endObject();
        if(reader.peek()!=JsonToken.END_DOCUMENT||rows.isEmpty())throw new IOException(locale+" trailing data or empty");
        return rows;
    }
    private static Map<String,List<Integer>> read(String locale)throws IOException{
        String path="/assets/crownatlas/lang/"+locale+".json";
        try(var in=Objects.requireNonNull(JourneyLanguageCheck.class.getResourceAsStream(path),locale);
            var reader=new JsonReader(new InputStreamReader(in,StandardCharsets.UTF_8))){
            return parse(reader,locale);
        }
    }
    public static void main(String[] args)throws IOException{
        var zh=read("zh_cn");var en=read("en_us");
        var bad=new TreeSet<>(zh.keySet());
        bad.addAll(en.keySet());
        bad.removeIf(k->Objects.equals(zh.get(k),en.get(k)));
        if(!bad.isEmpty())throw new AssertionError("translation keys or arguments differ "+bad);
        for(String s:List.of("{\"x\":\"a\" \"b\":\"c\"}","{\"x\":\"a\",\"x\":\"b\"}",
                "{\"x\":null}","{\"x\":\"a\",}","{\"x\":\"a\"}{}")){
            try(var r=new JsonReader(new StringReader(s))){
                parse(r,"fixture");throw new AssertionError("accepted "+s);
            }catch(IOException expected){}
        }
        System.out.println("JOURNEY_LANGUAGE_OK pairs="+zh.size()+" malformed=5");
    }
}
