import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import static java.lang.Math.*;

/**
 * The two swifts above a tide star identify this merchant fleet. All motifs,
 * hems and timber courses are drawn in atlas pixels without font or art input.
 * Run from the project root with java tools/atelier/WindshipLivery.java.
 */
public final class WindshipLivery {
    private static final BufferedImage ART=new BufferedImage(512,512,BufferedImage.TYPE_INT_ARGB);
    private static final int CREAM=0xead5ab,SEA=0x285160,RED=0x983e2a,
            GOLD=0xca8530,BRASS=0xe0ab53,INK=0x34221d;
    private static int clamp(int v){return max(0,min(255,v));}
    private static void paint(int x,int y,int color,int tone){
        ART.setRGB(x,y,0xff000000|clamp((color>>16&255)+tone)<<16|
                clamp((color>>8&255)+tone)<<8|clamp((color&255)+tone));
    }
    private static int grain(int x,int y){
        int v=x*15485867+y*32452843+1618033;
        v^=v>>>13;v*=0x5bd1e995;v^=v>>>15;
        return (v&31)-16;
    }
    private static void cloth(int start,boolean main){
        for(int y=0;y<168;y++)for(int x=0;x<256;x++){
            int u=min(x,255-x),v=min(y,167-y);
            int value=CREAM;
            if(main){
                // Woven orphreys; two narrow borders, no writing or decals.
                if(u<20)value=SEA;
                if(u>=21&&u<24||u==9||v==6)value=GOLD;
                if(v<4)value=SEA;
                int a=abs(x-128),b=y-76;
                if(a*a+b*b<42*42)value=GOLD;
                if(a*a+b*b<38*38)value=CREAM;
                if(a<=8&&abs(b)+a*4<52||a<28&&abs(b)*3+a<28)value=RED;
                int wing=90-a/3-(int)round(12*sin(a*.042));
                if(a<78&&a>8&&y>=wing&&y<=wing+(78-a)/4+5)value=SEA;
                if(a>17&&a<63&&y>107-(a-17)/4&&y<122-(a-17)/2)value=SEA;
                if(a<32&&y>=126+abs(a-17)/3&&y<131+abs(a-17)/3)value=SEA;
            }else{
                if(u<22||u>=43&&u<64)value=SEA;
                if(u<4||u==25||u==40||v<4)value=GOLD;
                if(v>=9&&v<12)value=RED;
                int a=abs(x-128),b=abs(y-84);
                if(a+2*b<48||2*a+b<53)value=GOLD;
                if(a+b<17)value=SEA;
            }
            int shade=grain(x,y)/4+grain(x/8,y/7)/6+grain(x/17,0)/3;
            if(x%16==0)shade-=13;
            if(x%16==1)shade+=10;
            if(y%36==22)shade-=7;
            if(v<2||u<2)shade-=29;
            if(y<7||y>160)shade-=8;
            paint(start+x,y,value,shade);
        }
    }
    private static void flag(int x0,boolean rival){
        for(int x=0;x<120;x++)for(int y=0;y<48;y++){
            if(x>92+abs(y-24))continue;
            int value=rival?RED:SEA;
            int a=abs(x-39),b=abs(y-24);
            if(a+3*b<23||a*3+b<19)value=rival?CREAM:BRASS;
            if(min(y,47-y)<3||x<4||abs(x-80)-abs(y-24)<2&&x>73)value=BRASS;
            paint(x0+x,168+y,value,grain(x,y)/3);
        }
    }
    private static void panel(int x0,int y0,int w,int h,int color,int course){
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int shade=grain(x,y)/3+grain(x/6,y)/2+grain(x/19,y/3)/3;
            if(course>0){
                int r=y%course,n=y/course;
                shade+=grain(x/72,n)/3;
                if(r==0)shade-=27;
                if(r==1)shade+=14;
                int saw=floorMod(x+grain(12,n)*6,69);
                if(saw==0)shade-=18;
                if(saw==3&&r==course/2)shade-=34;
            }
            paint(x0+x,y0+y,color,shade);
        }
    }
    private static void fittings(){
        for(int y=0;y<48;y++)for(int x=0;x<48;x++){
            int a=abs(x-24),b=abs(y-24),r=(int)hypot(a,b);
            int rose=r>=23?0x69422a:r>=21?BRASS:r>18?INK:SEA;
            if(a+b<11)rose=CREAM;
            if(a+3*b<22||a*3+b<22)rose=y<24?BRASS:CREAM;
            if(r<4)rose=RED;
            paint(x+240,y+168,rose,grain(x,y)/3);
            int wood=x%12==0?0x5b3321:0x996238;
            if(abs(a-b)<3||a>19||b>19)wood=0xbb854a;
            if(abs(a-b)==3||a==19||b==19)wood=0x653b26;
            if(a==15||a==14)wood=0x50433a;
            if(a==14&&b>17)wood=BRASS;
            paint(x+288,y+168,wood,grain(x/2,y)/2);
            paint(x+336,y+168,a>=20||b>=20?0x835636:x%8<3||y%8<3?0x675340:0x251e1c,grain(x,y)/2);
            if(x>=32)continue;
            int shade=abs(x-16);
            int glass=shade>=13||b>=20?0x604122:abs(shade*3-b*2)<4?0xb47229:0xffd188;
            if(shade+b<11)glass=0xfff3ce;
            paint(x+384,y+168,glass,grain(x,y)/5);
        }
        panel(416,168,96,48,CREAM,0);
    }
    public static void main(String[] args)throws Exception{
        cloth(0,true);cloth(256,false);
        flag(0,false);flag(120,true);fittings();
        // Fore-and-aft deck grain. World UVs are continuous between rows.
        for(int y=0;y<192;y++)for(int x=0;x<160;x++){
            int n=x/6,a=floorMod(y+grain(n,0)*5,67);
            int shade=grain(x,y)/3+grain(x,y/8)/2+grain(n,2)/2;
            if(x%6==0)shade-=27;
            if(x%6==1)shade+=9;
            if(a==0)shade-=33;
            if((a==2||a==65)&&x%6==3)shade-=41;
            paint(x,224+y,0x996b43,shade);
        }
        panel(160,224,352,96,0x8c5232,12);
        panel(160,320,352,64,0x45302a,10);
        panel(160,384,352,32,0xcb944e,32);
        panel(160,416,352,32,SEA,16);
        panel(160,448,352,32,0x4d4d50,16);
        panel(160,480,352,32,0x51301e,16);
        for(int x=0;x<352;x++)for(int y=0;y<32;y++){
            int u=x%24;
            if(y<3||y>28||abs(u-12)*2+abs(y-16)<10)paint(160+x,416+y,BRASS,grain(x,y)/3);
        }
        int[] swatches={0x855437,BRASS,0xd1aa72,0x533523,0x694328,0x4e4a45,SEA,0xb57843};
        for(int i=0;i<swatches.length;i++)panel((i%5)*32,416+(i/5)*32,32,32,swatches[i],0);
        Path dir=Path.of("src/main/resources/assets/crownatlas/textures/entity/windship");
        Files.createDirectories(dir);
        if(!ImageIO.write(ART,"png",dir.resolve("trader.png").toFile()))throw new IllegalStateException("No PNG writer");
    }
}
