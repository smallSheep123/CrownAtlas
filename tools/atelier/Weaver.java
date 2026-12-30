import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import javax.imageio.ImageIO;

import static java.lang.Math.*;

/**
 * Reproducible 32px building pack for the original Atlas world.
 * The workshop imports only our old landscape pixels and models. No game
 * jar, third party pack, actor art, UI, sounds or other mods as inputs.
 * Run at the project root with Java 17, tools/atelier/Weaver.java
 */
public class Weaver {
    static final String A="assets/minecraft/", P=A+"textures/block/";
    final Map<String,byte[]> files=new TreeMap<>();
    static final Path ROOT=Path.of("src/main/resources/resourcepacks/wayfarer");
    static final Path ZIP=Path.of("release/0.6.3/Atlas-Stone-and-Flax-1.1.zip");
    static final Path SOURCE=Path.of("../BlockCrown/release/BlockCrown-TwilightFlax-1.1.zip");
    public static void main(String[] args)throws Exception{
        new Weaver().press();
    }
    void press()throws Exception{
        try(var z=new ZipInputStream(new BufferedInputStream(Files.newInputStream(SOURCE)))){
            for(ZipEntry e;(e=z.getNextEntry())!=null;){
                String path=e.getName();
                if(e.isDirectory()||path.contains(".."))continue;
                if(!path.startsWith(P)&&!path.startsWith(A+"blockstates/")&&!path.startsWith(A+"models/block/")
                       &&!path.startsWith("assets/blockcrown/models/block/verge/")
                       &&!path.startsWith("assets/blockcrown/textures/block/verge/"))continue;
                byte[] b=z.readAllBytes();
                if(path.endsWith(".json"))b=new String(b,StandardCharsets.UTF_8)
                       .replace("blockcrown:","crownatlas:").replace("blockcrown_art/","oldwork/").getBytes(StandardCharsets.UTF_8);
                files.put(path.replace("/blockcrown/","/crownatlas/").replace("/blockcrown_art/","/oldwork/"),b);
            }
        }
        json("pack.mcmeta","{\"pack\":{\"pack_format\":15,\"description\":\"石灰与亚麻  32×  •  九地建筑、道路与荒野\\n山河行记  1.20.1\"}}");
        sign();
        earth();
        quarry();
        stoneEdges();
        String still=P+"water_still.png.mcmeta";
        json(still,"{\"forge\":{\"loader\":\"crownatlas:still_water\"}}");
        rafters();
        detail();
        lamps();
        roofing();
        Files.createDirectories(ZIP.getParent());
        try(var zip=new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(ZIP)))){
            for(var entry:files.entrySet()){
                String path=entry.getKey();
                Path out=ROOT.resolve(path).normalize();
                if(!out.startsWith(ROOT))throw new IOException(path);
                Files.createDirectories(out.getParent());
                byte[] b=entry.getValue();
                if(!Files.exists(out)||!Arrays.equals(b,Files.readAllBytes(out)))Files.write(out,b);
                // The standalone texture-only zip has no Forge sprite loader.
                if(path.equals(still))continue;
                ZipEntry e=new ZipEntry(path);e.setTime(1610000000000L);zip.putNextEntry(e);
                zip.write(b);zip.closeEntry();
            }
        }
        try(var paths=Files.walk(ROOT)){
            for(var p:paths.filter(Files::isRegularFile).toList())
                if(!files.containsKey(ROOT.relativize(p).toString().replace('\\','/')))throw new IOException("Stale "+p);
        }
        System.out.println("Pack "+files.size()+" entries, "+files.keySet().stream().filter(s->s.endsWith(".png")).count()+" png");
    }
    void json(String path,String body){files.put(path,(body+"\n").getBytes(StandardCharsets.UTF_8));}
    interface Ink{int at(int x,int y);}
    void png(String path,int size,Ink ink)throws IOException{
        BufferedImage pic=new BufferedImage(size,size,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<size;y++)for(int x=0;x<size;x++)pic.setRGB(x,y,0xff000000|ink.at(x,y));
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        ImageIO.write(pic,"png",out);
        files.put(path,out.toByteArray());
    }
    void paint(String name,Ink ink)throws IOException{png(P+name+".png",32,ink);}
    static int key(int x,int y,int seed){
        int k=seed*512821+x*102316937+y*73859213;
        k=(k^(k>>>15))*0x7feb352d;k=(k^(k>>>13))*0x846ca68b;
        return (k^(k>>>16))&0x7fffffff;
    }
    static int pigment(int x,int y,int seed,int w){return key(x,y,seed)%(2*w+1)-w;}
    static int channel(int i){return min(255,max(0,i));}
    static int light(int rgb,int d){
        return channel((rgb>>16&255)+d)*65536+channel((rgb>>8&255)+d)*256+channel((rgb&255)+d);
    }
    static int grain(int x,int y,int seed){
        return pigment(x,y,seed,5)+pigment(x/2,y/2,seed+34,4)+pigment(x/4,y/4,seed+12,3);
    }
    void sign()throws IOException{
        // Brass travelling badge with a sun, snow notch, causeway and two towers.
        png("pack.png",128,(xx,yy)->{
            int x=xx/2,y=yy/2,d=min(min(x,63-x),min(y,63-y)),m=key(x,y,6)%7-3;
            if(d<=3)return light(new int[]{0x1a1716,0xcba467,0x735333,0x2b2a25}[d],m);
            int a=abs(x-31),tone=0x344446;
            if((x-32)*(x-32)+(y-21)*(y-21)<120)tone=0xf7d78e;
            if(y>=21+a/2||y>=23+abs(x-48))tone=0x869b91;
            if(y>=29+abs(x-16)/2||y>=29+abs(x-45)/2)tone=0x42635c;
            if(y>40)tone=0x182f32;
            if(a>=8&&a<17&&y>=16+abs(a-12)*2&&y<=44){
                tone=y<25?0xa54932:a<14?0xd9bf8c:0x957248;
                if(a==11&&y>=28&&y<=32)tone=0x493723;
            }
            if(a<9&&y>=32&&y<=44&&a*a+(44-y)*(44-y)>46)tone=y<34?0xecc978:0xb48852;
            if(y>42&&a<=(y-39)/2)tone=0xc09961;
            if(d==6&&min(a,abs(y-32))>=22)tone=0xb29358;
            return light(tone,m);
        });
    }
    // Keep grout-free calcite walls and the andesite slab's upper surface
    // inside their own sprite when viewed obliquely. The mesh, culling,
    // actor support height and selection of variant tiles stay unchanged.
    void stoneEdges(){
        json(A+"models/block/andesite_slab.json","""
            {
              "parent": "minecraft:block/block",
              "textures": {
                "stone": "minecraft:block/andesite",
                "particle": "#stone"
              },
              "elements": [{
                "from": [0, 0, 0],
                "to": [16, 8, 16],
                "faces": {
                  "up":    {"texture": "#stone", "uv": [0.25, 0.25, 15.75, 15.75]},
                  "down":  {"texture": "#stone", "cullface": "down"},
                  "north": {"texture": "#stone", "cullface": "north"},
                  "south": {"texture": "#stone", "cullface": "south"},
                  "west":  {"texture": "#stone", "cullface": "west"},
                  "east":  {"texture": "#stone", "cullface": "east"}
                }
              }]
            }
            """.stripTrailing());
        json(A+"models/block/atlas/calcite_wall.json","""
            {
              "parent": "minecraft:block/block",
              "textures": {"particle": "#all"},
              "elements": [{
                "from": [0, 0, 0],
                "to": [16, 16, 16],
                "faces": {
                  "up": {"texture": "#all", "cullface": "up"},
                  "down": {"texture": "#all", "cullface": "down"},
                  "north": {"texture": "#all", "cullface": "north", "uv": [0.5, 0.5, 15.5, 15.5]},
                  "south": {"texture": "#all", "cullface": "south", "uv": [0.5, 0.5, 15.5, 15.5]},
                  "east": {"texture": "#all", "cullface": "east", "uv": [0.5, 0.5, 15.5, 15.5]},
                  "west": {"texture": "#all", "cullface": "west", "uv": [0.5, 0.5, 15.5, 15.5]}
                }
              }]
            }
            """.stripTrailing());
    }
    // A variant atlas for non-directional full cubes only. Neighbouring
    // pieces share coursing and mortar height; staggered joints cross seams.
    void series(String name,int count,java.util.function.IntFunction<Ink> paints)throws IOException{
        StringJoiner list=new StringJoiner(",","{\"variants\":{\"\":[","]}}");
        for(int i=0;i<count;i++){
            String tile=i==0?name:"atlas/"+name+"_"+i;
            paint(tile,paints.apply(i));
            boolean lime=name.equals("calcite");
            if(i>0||lime){
                String parent=lime?"atlas/calcite_wall":"cube_all";
                json(A+"models/block/"+tile+".json","{\"parent\":\"minecraft:block/"+parent+"\",\"textures\":{\"all\":\"minecraft:block/"+tile+"\"}}");
            }
            list.add("{\"model\":\"minecraft:block/"+tile+"\"}");
        }
        json(A+"blockstates/"+name+".json",list.toString());
    }
    static Ink bond(int seed,int base,int cement,int height,int width,int wear){
        return (x,y)->{
            int row=y/height,join=(x+(row%2)*width/2+2*(seed%3))&31;
            int u=join%width,v=y%height,brick=join/width;
            int h=key(brick,row,seed);
            int scratch=grain(x,y,seed);
            if(u==0||v==height-1||((u==1||u==width-1)&&(v==0||v==height-2)&&h%7==1))
                return light(cement,scratch/2);
            int patch=key(x/2,y/2,seed+917)%37;
            int shade= (v==0?11:v==height-2?-7:0)+(u==1?5:u==width-1?-6:0);
            int chips=patch<2?-wear:patch==3?wear/2:0;
            int colour=light(base,(h%23-11)+shade+chips+scratch*3/5);
            return (h>>3)%5==1?colour+0x000304:colour;
        };
    }
    void clayStairs(String stair,String top,String side){
        for(String k:new String[]{"","_inner","_outer"}){
            String form=k.isEmpty()?"stairs":k.substring(1)+"_stairs";
            json(A+"models/block/"+stair+"_stairs"+k+".json","{\"parent\":\"minecraft:block/"+form+"\",\"textures\":{"+
                    "\"bottom\":\"minecraft:block/"+side+"\",\"side\":\"minecraft:block/"+side+"\",\"top\":\"minecraft:block/"+top+"\"}}");
        }
    }
    static Ink tile(int base,int seed){
        return (x,y)->{
            int r=y/8,q=y%8,j=(x+4*(r&1))&31,u=j%8;
            int end=7-(abs(u-4)>=3?1:0);
            int edge=q>=end?-19:q==end-1?9:0;
            return light(base,grain(x,y,seed)/2+pigment(j/8,r,seed,9)+edge+
                    (u==0?-15:u==1?7:u==7?-5:0)-(q<2?6:0));
        };
    }
    void earth()throws IOException{
        series("bricks",6,i->bond(810+i,0xa65339,0x975f48,4,8,7));
        series("polished_blackstone_bricks",5,i->bond(946+i,0x4e464c,0x38333a,8,16,6));
        paint("cracked_polished_blackstone_bricks",bond(911,0x484146,0x352f32,8,16,15));
        series("calcite",5,i->(x,y)->{
            int speck=grain(x,y,714+i);
            int t=(int)(3*sin((x+y)*.39+i)+2*sin((x-2*y)*.19));
            return light(0xe0d4be,speck/2+t+2-i);
        });
        paint("atlas/red_pan",tile(0x994e39,201));
        paint("atlas/sienna_pan",tile(0xb16240,391));
        paint("atlas/iron_slate",tile(0x4f4849,462));
        clayStairs("brick","atlas/red_pan","bricks");
        clayStairs("smooth_red_sandstone","atlas/sienna_pan","red_sandstone_top");
        clayStairs("polished_blackstone_brick","atlas/iron_slate","polished_blackstone_bricks");
        paint("bamboo_mosaic",(x,y)->{
            int u=(x+y/10)%32;
            int noise=pigment(u,y/12,33,21);
            int comb=abs((x+3)%9-4);
            int line=(y+key(x,0,181)%4)%16;
            return light(0xb08b47,noise+grain(x,y,77)/2+comb+(line==0?-27:line==1?10:0));
        });
        paint("moss_block",(x,y)->{
            int h=key(x,y,361);
            return light(h%4==0?0x73814b:0x667b4b,grain(x,y,412)+pigment(x/3,y/3,114,10));
        });
        paint("bone_block_side",(x,y)->light(0xd5c7a8,grain(x,y,719)/2+pigment(x/2,y/12,34,5)));
        paint("bone_block_top",(x,y)->{
            double r=hypot(x-15.5,y-15.5);
            return light(r<9?0xb59c7c:0xd9c9ad,grain(x,y,317)+(int)(3*cos(r*2)));
        });
    }
    // Torus sampling: natural breaks can cross the edge of a block. The
    // same pigments carry over from cubes onto road and crag geometry.
    static double veining(double x,double y,int step,int seed){
        double u=x/step,v=y/step;
        int i=(int)floor(u),j=(int)floor(v),m=32/step-1;
        u-=i;v-=j;u=u*u*(3-2*u);v=v*v*(3-2*v);
        double a=pigment(i&m,j&m,seed,100)*(1-u)+pigment((i+1)&m,j&m,seed,100)*u;
        double b=pigment(i&m,(j+1)&m,seed,100)*(1-u)+pigment((i+1)&m,(j+1)&m,seed,100)*u;
        return (a+(b-a)*v)*.01;
    }
    static Ink mineral(int base,int seed,boolean bedded){
        return (x,y)->{
            double curl=veining(x,y,8,seed+55)*3;
            double lode=veining(x+curl,y-x+curl,16,seed)
                       +.62*veining(x-curl,y,8,seed+1)
                       +.32*veining(x,y,4,seed+2);
            double fleck=veining(x+curl,y-curl,4,seed+17);
            int quartz=abs(lode)<.055&&fleck>.23?8:0;
            int grit=key(x,y,seed+21)%98;
            double seam=bedded?veining(x,y*2+curl,8,seed+68):veining(x+y,y,4,seed+75);
            int speck=grit==1?-12:grit==2?11:0;
            double shade=(bedded?9:13)*lode+(bedded?7:5)*seam+fleck*6;
            int patina=light(base,(int)round(shade)+grain(x,y,seed+511)*2/3+quartz+speck);
            return lode<-.21?(patina-0x030100):lode>.38?patina+0x030100:patina;
        };
    }
    // Fractured slate replaces regular wall-like courses in dark natural
    // seams. Irregular faces share values at opposing edges of the tile.
    static Ink slate(int seed){
        return (x,y)->{
            double a=x+veining(x,y,8,seed+23)*1.9,b=y+veining(x,y,8,seed+24)*1.55;
            int i=(int)floor(a/8),j=(int)floor(b/8),tone=0;
            double best=1e6,next=1e6,light=0;
            for(int u=i-1;u<=i+1;u++)for(int v=j-1;v<=j+1;v++){
                int k=key(u&3,v&3,seed);
                double dx=a-8*u-1.6-k%49*.1,dy=b-8*v-1.6-(k/53)%49*.1;
                double dist=dx*dx+dy*dy;
                if(dist<best){
                    next=best;best=dist;
                    tone=(k/113)%23-11;light=-dy-.37*dx;
                }else next=min(next,dist);
            }
            double gap=sqrt(next)-sqrt(best);
            double rim=gap<.52?-13:gap<1.31?light*1.95:0;
            return light(0x56585b,tone+(int)(light*1.2+rim)+grain(x,y,seed+2));
        };
    }
    // Keep the mean of a tile stable across the 4-5 variants. In the
    // distance Minecraft samples the last mip level of each block.
    static Ink balance(int green,Ink ink){
        int sum=0;
        for(int x=0;x<32;x++)for(int y=0;y<32;y++)sum+=(ink.at(x,y)>>8)&255;
        int correction=green-(int)round(sum/1024.);
        return (x,y)->light(ink.at(x,y),correction);
    }
    void quarry()throws IOException{
        series("stone",5,i->balance(132,mineral(0x89857e,5108+i*47,false)));
        series("andesite",4,i->balance(144,mineral(0x9a9388,6189+i*41,false)));
        series("tuff",4,i->balance(113,mineral(0x70736d,5293+i*43,false)));
        series("cobbled_deepslate",5,i->balance(88,slate(6017+i*46)));
        paint("red_sandstone_top",mineral(0xc17a4d,6437,true));
        series("terracotta",4,i->balance(104,mineral(0x9e6753,6301+i*37,true)));
        series("orange_terracotta",4,i->balance(102,mineral(0xb56637,6139+i*43,true)));
    }
    static Ink plank(int base,int seed,boolean beams){
        return (x,y)->{
            int u=beams?y:x,v=beams?x:y,row=v/8;
            int v0=(v+32+(int)round(sin((u+seed%19)*PI/16)*.8))%32;
            int grain=pigment(u/9,v0,seed,8)+pigment(u/18,v0/2,seed,7)+pigment(u,v,seed,3);
            int band=beams?0:v%8==7?-20:v%8==0?7:0;
            int nail=!beams&&(u==4||u==26)&&(v%8==2&&key(66,row,seed)%4==0)?-34:0;
            double d=hypot((u-8-seed%14)*.63,(v-11-seed%9));
            int knot=d<1?-21:d<4?(int)(sin(d*4)*10):0;
            return light(base,grain+band+nail+knot+(beams?0:pigment(row,1,seed,8)));
        };
    }
    static Ink end(int base,int seed){
        return (x,y)->{
            double r=hypot(x-13.2,y-16.7)+.5*sin(.45*x+y*.1);
            return light(r>15?light(base,-15):base,grain(x,y,seed)/3+(int)(cos(r*1.73)*7));
        };
    }
    static Ink door(int base,int seed,int top,boolean hatch){
        Ink board=plank(base,seed,true);
        return (x,y)->{
            int z=y+(1-top)*32,u=abs(x*2-31),w=hatch?y*2:z;
            int tone=board.at(x,y);
            int g=grain(x,y,101)/2;
            int p=abs(x-15);
            if(u>22||w<5||w>58)return light(base,g-17+(u==25?23:0));
            if(u==21||w==5||w==58)return light(base,g-38);
            if(w<=8||w>=54||w>=32&&w<=35){
                boolean bolt=(x==8||x==22)&&(w%2==0);
                return light(bolt?0xc3a05d:0x443932,g+(w==8?8:0));
            }
            if(!hatch&&top==1&&w>=12&&w<=27&&p<=7){
                int slope=abs(x-15);
                if(w>=12+slope/2){
                    if(w==27||p==7||w==12+slope/2)return light(0x9c7e4e,g);
                    return light((x+y)%6==0||(x+32-y)%6==0?0x806a4e:0x302d29,g);
                }
            }
            if(!hatch&&hypot(x-23,z-40)<2.7)return light(0xcc9f58,g-(x-22)*5);
            return light(tone,x%5==0?-13:x%5==1?4:0);
        };
    }
    private void roofing()throws IOException{
        paint("atlas/timber",tile(0x78553e,697));
        paint("atlas/bogwood",tile(0x543a2d,571));
        paint("atlas/deep",tile(0x434957,241));
        for(int i=0;i<2;i++){
            int base=i==0?0x548978:0x5f8a77;
            int m=i;
            paint(i==0?"atlas/patina":"atlas/weather",(x,y)->{
                int split=(x+3)%16;
                return light(base,grain(x,y,388+m)/2+pigment(x/5,y/7,98+m,5)+
                        (split==0?-14:split==1?19:split==2?8:0)+(y==0?-7:y==1?6:0));
            });
        }
        var root=Path.of("assets/crownatlas/models/block");
        var cover=Map.of("brick","red_pan","sienna","sienna_pan","black","iron_slate",
                "slate","deep","spruce","timber","oak","bogwood","verdigris","patina","copper","weather");
        for(var mat:cover.entrySet())for(var shape:new String[]{"pitch","toe","tip","low","high"}){
            var model=root.resolve("roof_"+mat.getKey()+"_"+shape+".json");
            var ref=Files.readString(Path.of("src/main/resources").resolve(model));
            var lines=ref.lines().map(s->s.contains("\"cover\"")?
                    "    \"cover\": \"minecraft:block/atlas/"+mat.getValue()+"\",":s).toList();
            json(model.toString().replace('\\','/'),String.join("\n",lines));
        }
    }
    void rafters()throws IOException{
        String[] names={"mangrove","warped","jungle","acacia","cherry","bamboo","crimson"};
        int[] tone={0x8e4433,0x3e7871,0xa36f4d,0xae5933,0xce9183,0xb99a5a,0x7a3f4c};
        for(int i=0;i<names.length;i++){
            String n=names[i];
            int base=tone[i],seed=734+211*i;
            if(i<2||i>=5)paint(n+"_planks",plank(base,seed,false));
            if(i==0||i==1||i==6){
                String part=i==0?"_log":"_stem";
                paint(n+part,plank(i==0?0x51362e:light(base,-36),seed+52,true));
                paint(n+part+"_top",end(light(base,10),seed));
                paint("stripped_"+n+part,plank(light(base,5),seed,true));
                paint("stripped_"+n+part+"_top",end(light(base,16),seed+1));
            }
            paint(n+"_door_top",door(base,seed,1,false));
            paint(n+"_door_bottom",door(base,seed,0,false));
            paint(n+"_trapdoor",door(base,seed,1,true));
        }
        // Books by shelf, stitched linen spines, gilt rules and oak edges.
        paint("bookshelf",(x,y)->{
            int v=y&15,g=grain(x,y,71)/2;
            if(v<2||v==15)return light(0x835a39,g+(v==1?12:0));
            int[] edge={0,3,8,12,15,21,25,29,32};
            int j=0;while(x>=edge[j+1])j++;
            int k=key(j,y/16,156),high=2+k%4;
            if(v<high)return light(0x322721,g);
            if(x==edge[j])return light(0x372a20,g);
            if((v==high+2||v==13)&&j%4!=1)return light(0xb49252,g);
            int[] inks={0x805042,0x4e6761,0x625339,0x884736,0x39434a,0x82653e,0x9b7c50};
            return light(inks[k%inks.length],g+(x==edge[j]+1?12:0));
        });
    }
    void detail()throws IOException{
        // Slim lead cames follow the glass. Opaque mullions are a few pixels
        // wide; all other pixels stay transparent, including at sheet seams.
        for(int i=0;i<6;i++){
            String n=new String[]{"glass","light_blue_stained_glass","yellow_stained_glass","orange_stained_glass","cyan_stained_glass","gray_stained_glass"}[i];
            int tint=new int[]{0xc4d3ce,0x71aac6,0xcba153,0xda8e48,0x5b9b98,0x787e82}[i];
            BufferedImage b=new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB);
            for(int y=0;y<32;y++)for(int x=0;x<32;x++){
                boolean lead=x==0||y==0||(x+y)%32==16||(x-y+32)%32==16;
                int rgba=lead?(0xff000000|light(0x584c40,grain(x,y,i))):
                        i==0?0:((52+key(x/8,y/8,i)%18)<<24)|light(tint,grain(x,y,i)/2);
                b.setRGB(x,y,rgba);
            }
            var os=new ByteArrayOutputStream();ImageIO.write(b,"png",os);files.put(P+n+".png",os.toByteArray());
        }
    }
    String cuboid(int w,int y,int z,String material){
        return box(8-w,y,8-w,8+w,z,8+w,material);
    }
    String box(int a,int b,int c,int x,int y,int z,String material){
        var faces=new StringJoiner(",");
        for(String d:new String[]{"north","south","east","west","up","down"})
            faces.add("\""+d+"\":{\"uv\":[0,0,16,16],\"texture\":\"#"+material+"\"}");
        return "{\"from\":["+a+","+b+","+c+"],\"to\":["+x+","+y+","+z+"],\"faces\":{"+faces+"}}";
    }
    void lamps()throws IOException{
        paint("atlas/wrought",(x,y)->light(0x544335,grain(x,y,211)+pigment(x/8,y/8,532,6)
                +(y<4||y>27?19:0)+(abs(x-17)<4?7:0)));
        for(String kind:new String[]{"lantern","soul_lantern"}){
            boolean cool=kind.startsWith("soul");
            paint("atlas/"+kind,(x,y)->{
                int border=min(min(x,31-x),min(y,31-y)),g=grain(x,y,211)/2;
                if(border<=3||((abs(x-16)+abs(y-16))==12))return light(0x654936,g+(border==3?32:0));
                if(border==4)return light(0xc18b47,g);
                return light(cool?0x87e1e9:0xffce74,g+(int)(34-hypot(x-15.5,y-15.5)*2.7));
            });
            for(boolean hanging:new boolean[]{false,true}){
                int b=hanging?1:0;
                StringJoiner list=new StringJoiner(",");
                list.add(cuboid(3,b,b+1,"iron")).add(cuboid(3,b+1,b+6,"lamp"))
                        .add(cuboid(4,b+6,b+7,"iron")).add(cuboid(2,b+7,b+8,"iron"));
                list.add(box(6,b+8,7,7,b+10,9,"iron")).add(box(9,b+8,7,10,b+10,9,"iron"))
                        .add(box(6,b+10,7,10,b+11,9,"iron"));
                if(hanging)list.add(box(7,10,6,9,16,7,"iron")).add(box(7,10,9,9,16,10,"iron"))
                        .add(box(7,10,7,9,11,9,"iron"));
                json(A+"models/block/"+kind+(hanging?"_hanging":"")+".json",
                     "{\"parent\":\"minecraft:block/block\",\"ambientocclusion\":false,\"textures\":{"+
                     "\"particle\":\"minecraft:block/atlas/wrought\",\"iron\":\"minecraft:block/atlas/wrought\","+
                     "\"lamp\":\"minecraft:block/atlas/"+kind+"\"},\"elements\":["+list+"]}");
            }
        }
    }
}
