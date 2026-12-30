import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.*;

/**
 * JDK 17: java dev/CheckArtifact.java path/to/crownatlas.jar
 * Inspect a finished artifact without loading game classes or extracting files.
 * v1 content SHA-256: sort regular entries by unsigned UTF-8 filename bytes.
 * Concatenate [u32be name length][name][u64be uncompressed size][raw content].
 * No header, separators, directory entries, ZIP timestamps or compression data.
 * Includes manifests and zero-byte files. Metadata is a declaration of identity,
 * not an authenticated signature. Compare hashes with a trusted second build.
 */
public final class CheckArtifact {
    private static final Set<String> REQUIRED=Set.of(
            "META-INF/MANIFEST.MF","META-INF/mods.toml","pack.mcmeta",
            "cn/crownatlas/CrownAtlas.class","cn/crownatlas/MapGenerator.class",
            "cn/crownatlas/VoyageBook.class","cn/crownatlas/EscortLedger.class",
            "cn/crownatlas/roadbanks.dat","cn/crownatlas/infill.tsv",
            "data/crownatlas/dimension_type/highlands.json",
            "data/crownatlas/worldgen/world_preset/main.json",
            "data/minecraft/tags/worldgen/world_preset/normal.json",
            "assets/crownatlas/lang/en_us.json","assets/crownatlas/lang/zh_cn.json",
            "resourcepacks/wayfarer/pack.mcmeta","resourcepacks/wayfarer/pack.png");
    private static final Pattern NON_RELEASE=Pattern.compile(
            "(?i)(?:^|/)(?:qa|tests?|testing|smoke|verification|tools|dev|atlasproof)/"
            + "|(?:^|[/_$])(?:QA|Test|Smoke|AtlasSmoke|AtlasProof|CheckArtifact)|/Survey[$.]"
            + "|(?:Check|Tests?|TestCase|Smoke|Proof|Probe|Benchmark)(?:[$.]|$)");
    private static final Pattern SIGNATURE=Pattern.compile("(?i)META-INF/(?:SIG-[^/]+|[^/]+\\.(?:SF|RSA|DSA|EC))");
    private record Part(ZipEntry entry,byte[] name){}
    private static void require(boolean ok,String reason)throws IOException{
        if(!ok)throw new IOException(reason);
    }
    private static String fileHash(Path file)throws Exception{
        var hash=MessageDigest.getInstance("SHA-256");
        try(var in=Files.newInputStream(file)){
            in.transferTo(new DigestOutputStream(OutputStream.nullOutputStream(),hash));
        }
        return HexFormat.of().formatHex(hash.digest());
    }
    // Only the project's single, literal [[mods]] declaration. In particular,
    // dependency modId values below that section cannot supply the mod identity.
    private static Map<String,String> identity(String toml)throws IOException{
        var fields=new HashMap<String,String>();
        boolean section=false,found=false;
        var field=Pattern.compile("(modId|version|displayName|authors)\\s*=\\s*\"([^\"\\p{Cntrl}]+)\"\\s*(?:#.*)?");
        for(String row:toml.lines().toList()){
            String line=row.strip();
            if(line.startsWith("[")){
                section=line.equals("[[mods]]");
                if(section){require(!found,"duplicate [[mods]]");found=true;}
            }else if(section){
                var match=field.matcher(line);
                if(match.matches())require(fields.put(match.group(1),match.group(2))==null,"duplicate "+match.group(1));
            }
        }
        require("crownatlas".equals(fields.get("modId")),"wrong or missing modId");
        require(fields.getOrDefault("version","").matches("[0-9]+(?:[.][0-9]+){2}(?:[.+-][A-Za-z0-9]+)*"),
                "missing or unresolved version");
        require(fields.getOrDefault("displayName","").startsWith("Crown Atlas"),"missing Crown Atlas name");
        return fields;
    }
    private static void inspect(Path file)throws Exception{
        require(Files.isRegularFile(file),"expected a local JAR file");
        String raw=fileHash(file);
        var hash=MessageDigest.getInstance("SHA-256");
        var seen=new HashSet<String>();
        var missing=new TreeSet<>(REQUIRED);
        var files=new ArrayList<Part>();
        var meta=new ByteArrayOutputStream();
        long total=0;
        int signatures=0;
        try(var zip=new ZipFile(file.toFile(),StandardCharsets.UTF_8);
            var out=new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(),hash))){
            for(var it=zip.entries();it.hasMoreElements();){
                var entry=it.nextElement();
                String name=entry.getName();
                require(seen.add(name),"duplicate entry "+name);
                require(!name.isEmpty()&&!name.startsWith("/")&&!name.contains("\\")&&!name.contains("//")
                        &&!Arrays.asList(name.split("/")).contains("..")&&!Arrays.asList(name.split("/")).contains("."),
                        "noncanonical entry "+name);
                if(entry.isDirectory()){
                    require(entry.getSize()==0,"nonempty directory entry "+name);
                    continue;
                }
                require(entry.getSize()>=0,"missing size "+name);
                if(name.endsWith(".class"))require(name.startsWith("cn/crownatlas/")&&
                        !NON_RELEASE.matcher(name).find(),"unexpected QA/test or foreign class "+name);
                if(SIGNATURE.matcher(name).matches())signatures++;
                if(entry.getSize()>0)missing.remove(name);
                files.add(new Part(entry,name.getBytes(StandardCharsets.UTF_8)));
            }
            require(missing.isEmpty(),"missing or empty "+missing);
            files.sort((a,b)->Arrays.compareUnsigned(a.name,b.name));
            byte[] buf=new byte[32768];
            var crc=new CRC32();
            for(Part item:files){
                ZipEntry entry=item.entry;
                boolean mods=entry.getName().equals("META-INF/mods.toml");
                if(mods)require(entry.getSize()<=65536,"unusually large mods.toml");
                out.writeInt(item.name.length);out.write(item.name);out.writeLong(entry.getSize());
                long size=0;crc.reset();
                try(var in=zip.getInputStream(entry)){
                    for(int n;(n=in.read(buf))!=-1;){
                        size+=n;
                        require(size<=entry.getSize(),"size exceeded "+entry.getName());
                        out.write(buf,0,n);crc.update(buf,0,n);
                        if(mods)meta.write(buf,0,n);
                    }
                }
                require(size==entry.getSize()&&crc.getValue()==entry.getCrc(),"size/CRC mismatch "+entry.getName());
                total+=size;
            }
        }
        var info=identity(meta.toString(StandardCharsets.UTF_8));
        System.out.println("modId="+info.get("modId")+" version="+info.get("version")+" displayName="+info.get("displayName"));
        System.out.println("authors="+info.getOrDefault("authors","undeclared")+" signatureEntries="+signatures+" signerVerified=false");
        System.out.println("entries="+files.size()+" uncompressedBytes="+total);
        System.out.println("fileSHA256="+raw);
        System.out.println("contentSHA256v1="+HexFormat.of().formatHex(hash.digest()));
    }
    public static void main(String[] args){
        if(args.length!=1){System.err.println("Usage: java dev/CheckArtifact.java <crownatlas.jar>");System.exit(2);}
        try{inspect(Path.of(args[0]));}
        catch(Exception e){System.err.println("Artifact rejected: "+e.getMessage());System.exit(1);}
    }
}
