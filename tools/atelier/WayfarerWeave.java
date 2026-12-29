import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/**
 * Original 2x pixel charts for WayfarerModel. No source images or game assets.
 * Run from the project root with java tools/atelier/WayfarerWeave.java.
 * All placements below use texels. The model uses half those coordinates.
 */
public final class WayfarerWeave {
    private static final Path DIR=Path.of("src/main/resources/assets/crownatlas/textures/entity/wayfarer");
    private record Dyes(String id,int skin,int hair,int eyes,int linen,int coat,int trim,int hat,int beard){}
    private static final Dyes[] JOBS={
        new Dyes("netter",0xc98661,0x603828,0x446257,0xc4ac80,0x48766e,0xc97942,0x356264,1),
        new Dyes("porter",0xac6849,0x39251e,0x77512d,0xb9966c,0x8d5134,0xd1a761,0x673629,2),
        new Dyes("traveller",0xd39a72,0x7d462c,0x536e72,0xc8b699,0x52613d,0xbc843c,0x46563b,3),
        new Dyes("pilot",0xc68a63,0x9a876c,0x354f64,0xd8c6a3,0x2d4b60,0xc59246,0x34465a,2),
        new Dyes("hand",0xc28b5f,0x4e3021,0x365b5a,0xcbbb91,0x486e81,0xe0cb99,0x925339,0),
        new Dyes("watch",0xe0ac85,0x56301c,0x5b6332,0xbaad8e,0x34485e,0x9d4429,0x57606c,3),
        new Dyes("raider",0xb87d57,0x392622,0x573e31,0xad9c77,0x573f39,0xb35239,0x803327,1),
        new Dyes("mate",0xb67950,0x55413a,0x547c72,0xd5c29e,0x642e34,0xd3a44e,0x7b343e,2)
    };
    private static final int HIDE=0x66412c,BRASS=0xdca855,IRON=0x66707a;
    private final BufferedImage img=new BufferedImage(256,256,BufferedImage.TYPE_INT_ARGB);
    private final int salt;
    private WayfarerWeave(int seed){salt=seed;}
    private static int channel(int v){return Math.min(255,Math.max(0,v));}
    private static int shift(int c,int d){
        return (channel((c>>16&255)+d)<<16)|(channel((c>>8&255)+d)<<8)|channel((c&255)+d);
    }
    private int fleck(int x,int y){
        int k=(x*32491+y*105731+salt*18833)*797003;
        k^=k>>>15;k*=138457;k^=k>>>11;
        return (k&15)-8;
    }
    private void put(int x,int y,int c){img.setRGB(x,y,0xff000000|c);}
    private void bar(int x,int y,int w,int h,int c){
        for(int i=x;i<x+w;i++)for(int j=y;j<y+h;j++)put(i,j,c);
    }
    private void weave(int x,int y,int w,int h,int color){
        for(int i=x;i<x+w;i++)for(int j=y;j<y+h;j++){
            int d=fleck(i,j)/2+fleck(i/3,j/2)+(j%3==0?2:0);
            put(i,j,shift(color,d));
        }
    }
    private void stripe(int x,int y,int w,int c){
        bar(x,y,w,1,shift(c,18));bar(x,y+1,w,1,c);bar(x,y+2,w,1,shift(c,-25));
    }
    private void stitch(int x,int y,int w,int c){
        for(int i=1;i<w;i+=3)bar(i+x,y,2,1,c);
    }
    private void face(Dyes d,int variant){
        int skin=shift(d.skin,-variant*15),hair=shift(d.hair,variant*15),iris=variant==0?d.eyes:0x67442e;
        // Top, underside, and a darker back with a stepped nape.
        weave(0,0,64,32,hair);
        weave(32,0,16,16,shift(skin,-29));
        for(int x=0;x<64;x++){
            int length=x<16?13-x/3:x<32?4:x<48?8+(x-32)/3:14;
            int k=length+Math.floorMod(fleck(x,6),2);
            bar(x,16+k,1,16-k,shift(skin,-16));
        }
        for(int x:new int[]{8,36}){
            bar(x,24,4,5,shift(skin,-23));bar(x+1,24,2,3,shift(skin,4));
            bar(x+1,25,1,2,shift(skin,-39));
        }
        int[] fringe=switch(d.id){
            case "hand" -> new int[]{7,6,4,4,3,3,4,5,4,2,2,3,4,4,4,7};
            case "watch" -> new int[]{6,4,3,3,2,2,2,2,2,2,2,2,3,3,4,6};
            case "mate" -> new int[]{7,6,3,2,2,1,1,1,1,2,2,2,3,4,5,7};
            default -> new int[]{6,5,4,4,3,3,2,2,3,2,3,3,4,4,5,7};
        };
        for(int x=0;x<16;x++){
            int f=fringe[variant==0?x:15-x];
            for(int y=f;y<16;y++){
                int light=(x==0||x==15?-15:0)+(y==f?-21:0)+(y==15?-23:0)+fleck(x,y)/3;
                put(x+16,y+16,shift(skin,light));
            }
        }
        // High cheekbones, lower eyelid shadows, warm nose bridge.
        for(int x:new int[]{18,26}){
            bar(x,26,4,1,shift(skin,-11));bar(x,27,3,1,shift(skin,-6));
        }
        bar(23,24,2,3,shift(skin,8));bar(24,25,1,2,shift(skin,-13));
        bar(23,27,2,1,shift(skin,-29));
        int beard=d.beard;
        if(beard>0){
            for(int x=0;x<16;x++){
                int row=Math.min(x,15-x);
                int edge=beard==2?8+Math.min(6,row*2):11+Math.min(4,row);
                for(int y=edge;y<16;y++)put(16+x,16+y,shift(hair,9+fleck(x,y)));
            }
            if(beard!=3){
                bar(20,28,8,1,hair);bar(19,29,3,1,hair);bar(26,29,3,1,hair);
                put(19,30,hair);put(28,30,hair);
            }
            // Carry the jawline past the corners of the face to the ears.
            for(int x=0;x<8;x++){
                int y=beard==2?25+x/2:28+x/2;
                for(int j=y;j<32;j++){
                    int tone=shift(hair,3+fleck(x,j));
                    put(15-x,j,tone);put(32+x,j,tone);
                }
            }
        }
        int lip=beard==2?0x321b18:0x734032;
        bar(22,29,4,1,lip);
        if(d.id.equals("porter")){
            bar(21,30,5,1,0x784637);
            put(21,29,0x995d48);
        }
        if(d.id.equals("hand"))put(26,28,lip);
        if(d.id.equals("netter"))bar(22,30,5,1,shift(skin,-18));
        if(d.id.equals("traveller")){
            put(21,28,0x944f37);
            for(int x:new int[]{18,20,27,29})put(x,26+x%3,0xa16045);
        }
        if(d.id.equals("raider")){
            bar(27,21,1,6,0xa6533a);put(28,20,0x874736);
        }
        if(d.id.equals("pilot")||d.id.equals("porter")){
            bar(17,27,2,1,shift(skin,-24));bar(29,27,2,1,shift(skin,-24));
        }
        if(d.id.equals("mate")){
            // Salt at the temples, a split beard and weather lines.
            for(int x:new int[]{16,31}){
                bar(x,21,1,8,0xb09a7a);bar(x,25,1,2,0x99785f);
                int i=x==16?1:-1;
                bar(x+i,27,1,3,0x837163);bar(x+2*i,29,1,2,0x9c8d76);
            }
            bar(22,20,5,1,shift(skin,-22));
            for(int x:new int[]{21,22,25,26})put(x,31,0xa09179);
        }
        // The closing lids reuse the underlying cheek and temple colours.
        for(int x=0;x<16;x++)for(int y=0;y<4;y++)put(64+x,y,img.getRGB(16+x,23+y));
        for(int i=0;i<2;i++){
            int x=i==0?18:26;
            boolean low=d.id.equals("watch")||d.id.equals("raider")||d.id.equals("mate")&&i==0;
            boolean wide=d.id.equals("hand")||d.id.equals("traveller");
            int corner=i==0?x+3:x;
            int brow=shift(hair,d.id.equals("pilot")?-39:-8);
            bar(x,21,4,1,brow);
            if(low)bar(i==0?x+2:x,22,2,1,brow);
            else put(i==0?x-1:x+4,22,brow);
            if(d.id.equals("netter")&&i==1)put(corner,20,brow);
            int top=wide?23:24;
            bar(x,top-1,4,1,shift(skin,-45));bar(x,top,4,26-top,0xf6e3be);
            int pupil=x+1;
            int eyeColor=d.id.equals("raider")&&i==1?0xaea68b:iris;
            bar(pupil,top,2,26-top,eyeColor);bar(pupil,top,2,1,0x302220);
            put(pupil,top,0xffefcf);
            bar(48+x,2,4,1,shift(hair,-9));
        }
        bar(64,6,4,2,0x45252a);bar(65,7,2,1,0x9d584a);
    }
    private void suit(Dyes d,int variant){
        int coat=shift(d.coat,variant*12),trim=shift(d.trim,-variant*18);
        int leather=shift(HIDE,variant*12),metal=d.id.equals("raider")?0x62564b:IRON;
        // Standard humanoid chart, including mirrored limbs.
        weave(0,32,32,32,0x514238);
        weave(32,32,48,32,coat);
        weave(80,32,32,32,d.linen);
        for(int i=0;i<5;i++){
            int x=43+i,j=40+i;
            bar(x,j,10-2*i,1,d.linen);
            put(x-1,j,trim);put(53-i,j,trim);
        }
        for(int y=46;y<64;y++){
            bar(47,y,2,1,shift(coat,-23));if(y%4==0)put(48,y,BRASS);
        }
        for(int x:new int[]{40,54})bar(x,42,2,20,shift(coat,-17));
        stripe(32,61,48,trim);
        boolean pack=d.id.equals("traveller")||d.id.equals("porter");
        if(pack)for(int x:new int[]{41,52}){
            bar(x,40,3,19,leather);bar(x,40,1,19,shift(leather,23));bar(x,47,3,2,BRASS);
        }
        if(d.id.equals("mate")){
            for(int y=46;y<56;y+=3){
                bar(43,y,10,1,trim);put(43,y,BRASS);put(52,y,BRASS);
            }
        }else if(!pack)for(int u=0;u<15;u++){
            bar(40+u,41+u,2,3,leather);put(40+u,41+u,shift(leather,23));
            if(u==6||u==9)bar(40+u,41+u,2,2,BRASS);
        }
        weave(80,32,32,15,coat);
        stripe(80,45,32,trim);
        if(d.id.equals("hand"))for(int y=49;y<=53;y+=3)bar(80,y,32,1,coat);
        if(d.id.equals("mate")){
            weave(80,48,32,6,coat);
            stripe(80,50,32,trim);
        }
        weave(80,54,32,10,d.skin);
        bar(88,60,8,1,shift(d.skin,-15));
        bar(88,62,8,2,shift(d.skin,-23));
        stripe(0,51,32,leather);
        // Swatches for solid hat, hair, coat, straps, metal, piping and rope.
        int[] swatches={d.hat,shift(leather,-17),d.hair,coat,d.linen,leather,
                metal,trim,BRASS,shift(metal,25),d.linen,0xa17e50};
        for(int i=0;i<swatches.length;i++){
            int col=i%3,row=i/3;
            int x=col==0?0:col==1?84:168;
            weave(x,64+40*row,col==2?88:84,40,swatches[i]);
        }
        // Mud-darkened apron, braided waist-belt, iron clasp.
        weave(0,224,28,22,0x935f3d);
        bar(2,226,1,20,0x674529);bar(13,226,1,20,0x674529);
        bar(3,226,10,1,0xe0ac77);bar(4,234,8,6,0x745035);
        bar(4,234,8,1,0xbd8a58);stitch(3,243,10,0xdec18d);
        weave(32,224,48,12,shift(leather,-13));
        bar(40,232,16,1,shift(leather,22));bar(46,232,5,4,BRASS);bar(47,233,3,2,leather);
        weave(80,224,40,26,shift(leather,25));
        // The rear of the pack spans pixels 108..119.
        for(int x:new int[]{109,117}){
            bar(x,232,2,18,leather);bar(x,239,2,2,BRASS);
        }
        bar(108,246,12,1,leather);stitch(108,244,12,0xe4b87b);
        weave(128,224,32,14,metal);
        stripe(128,235,32,shift(metal,-25));bar(136,232,8,1,shift(metal,49));
        for(int x:new int[]{136,143})put(x,235,BRASS);
        weave(168,224,32,12,leather);
        stripe(168,233,32,trim);bar(179,232,2,2,BRASS);
        weave(208,224,32,16,shift(leather,-11));
        stripe(208,232,32,leather);bar(208,238,32,2,0x332a26);
        bar(219,233,2,5,shift(leather,25));
        for(int y=233;y<237;y+=2)bar(218,y,4,1,0xc69d5d);
    }
    public static void main(String[] args)throws Exception{
        Files.createDirectories(DIR);
        for(int i=0;i<JOBS.length;i++)for(int v=0;v<2;v++){
            var chart=new WayfarerWeave(i*113+v);
            var data=JOBS[i];chart.face(data,v);chart.suit(data,v);
            if(!ImageIO.write(chart.img,"png",DIR.resolve(data.id+v+".png").toFile()))
                throw new IllegalStateException("Missing PNG writer");
        }
    }
}
