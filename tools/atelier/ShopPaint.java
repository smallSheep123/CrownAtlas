import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.io.*;
import java.nio.file.*;
import javax.imageio.ImageIO;

/** Original trade emblems. A worn pine board, a narrow gilt line, two
 * pigment passes and opaque ink. No text, fonts or external asset files. */
final class ShopPaint {
    static final String[] N={"lodge","bake","forge","weave","barn","stable","hall","bell","store","fish","academy","armoury"};
    static final int[] BACK={0x763929,0x803b27,0x3d4d58,0x235e64,0x51602b,0x225054,0x81352e,0x264858,0x245547,0x264d63,0x324f45,0x602d34};
    static final int GOLD=0xebb858,CREAM=0xffe8ad,GLOW=0xfff5da,BRASS=0xb87638,RUST=0xaa4827,INK=0x321e19,SLATE=0x799e9f,
            STEEL=0xaec6c1,MINT=0x5b978c,DEEP=0x274242,WOOD=0xb47a4c;
    final BufferedImage pic=new BufferedImage(64,64,BufferedImage.TYPE_INT_RGB);
    final Graphics2D g=pic.createGraphics();
    static Color tint(int base,int amount){
        return new Color(clamp((base>>16)+amount),clamp(((base>>8)&255)+amount),clamp((base&255)+amount));
    }
    static int clamp(int x){return Math.min(255,Math.max(0,x));}
    void box(int c,int x,int y,int w,int h){g.setColor(new Color(c));g.fillRect(x,y,w,h);}
    void disk(int c,int x,int y,int w,int h){g.setColor(new Color(c));g.fillOval(x,y,w,h);}
    void path(int c,int w,int... v){
        var p=new Path2D.Float();p.moveTo(v[0],v[1]);
        for(int i=2;i<v.length;i+=2)p.lineTo(v[i],v[i+1]);
        g.setColor(new Color(c));g.setStroke(new BasicStroke(w,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));g.draw(p);
    }
    void plate(int c,int... v){
        var p=new Polygon();
        for(int i=0;i<v.length;i+=2)p.addPoint(v[i],v[i+1]);
        g.setColor(new Color(c));g.fillPolygon(p);
        g.setStroke(new BasicStroke(2,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));g.setColor(new Color(INK));g.drawPolygon(p);
    }
    void rivet(int x,int y){
        disk(INK,x-3,y-3,7,7);disk(BRASS,x-2,y-2,5,5);box(GLOW,x-1,y-1,2,2);
    }
    void paint(int i)throws Exception{
        var random=new Random(547831+i);
        for(int y=0;y<64;y++)for(int x=0;x<64;x++){
            int r=Math.min(Math.min(x,63-x),Math.min(y,63-y));
            int tone=r==0?0x301e15:r==1?0x825136:r==2||r==5?0x462d1c:r==6?0xd7a457:r<6?WOOD:BACK[i];
            int n=random.nextInt(11)-5+(int)(5*Math.sin(x*.08+y*4.5))+3-y/7;
            pic.setRGB(x,y,tint(tone,n).getRGB());
        }
        for(int x:new int[]{6,57})for(int y:new int[]{6,57})rivet(x,y);
        switch(i){
        case 0 -> { // a foaming pewter tankard
            path(INK,9,39,25,50,25,50,36,40,42);
            path(GOLD,5,39,25,50,25,50,36,40,42);
            plate(BRASS,16,20,41,20,42,50,17,50);
            path(GOLD,5,23,23,23,46);path(RUST,3,33,23,33,46);
            box(STEEL,16,29,26,4);box(CREAM,16,30,22,1);
            box(STEEL,16,44,26,4);box(CREAM,16,44,24,2);
            for(int[] a:new int[][]{{19,19,6},{26,16,7},{35,17,6},{40,21,5}}){
                disk(CREAM,a[0]-a[2],a[1]-a[2],2*a[2],2*a[2]);
            }
            path(GLOW,3,16,19,24,14,29,15);path(CREAM,4,22,21,22,27);
        }
        case 1 -> { // scored boule
            plate(GOLD,10,37,13,28,20,21,27,18,39,18,47,23,53,33,51,42,46,46,19,46,13,43);
            path(BRASS,4,15,39,19,42,45,42,49,37);
            path(GLOW,3,15,32,20,25,28,21,38,21,44,24);
            for(int x:new int[]{21,31,41}){
                path(BRASS,4,x,25,x+3,29,x+3,34);path(CREAM,2,x+2,24,x+5,29,x+5,34);
            }
            box(CREAM,24,38,3,1);box(CREAM,41,37,2,1);
        }
        case 2 -> { // blacksmith
            plate(STEEL,10,27,19,27,19,24,52,24,51,33,42,34,38,39,46,45,46,49,19,49,19,45,26,39,23,34,15,32);
            box(GLOW,20,26,30,3);path(SLATE,3,27,34,36,34,34,41,41,46,24,46);
            for(int x:new int[]{21,33,43})path(GOLD,3,x,18,x+(x<30?-4:3),13);
        }
        case 3 -> { // a wine-red skein and golden spindle
            path(INK,6,15,49,47,15);path(CREAM,3,15,49,47,15);
            plate(GOLD,18,23,38,14,49,40,28,49);
            for(int t=0;t<5;t++){
                int x=22+2*t,y=27+4*t;
                path(t%2==0?CREAM:BRASS,3,x,y,x+16,y-7);
            }
            path(GLOW,2,20,23,38,15);path(BRASS,2,28,48,48,40);
            path(CREAM,2,46,39,52,44,49,50,40,51);
        }
        case 4 -> { // sheaf
            for(int a=-1;a<=1;a++){
                int x=32+a*12,y=14+Math.abs(a)*6;
                path(BRASS,4,x,y+9,32,49);
                for(int j=0;j<3;j++)for(int s:new int[]{-1,1})
                    path(j%2==1?GOLD:CREAM,4,x+s*4,y+j*5+3,x,y+j*5+7);
                disk(CREAM,x-2,y-4,5,8);
            }
            box(INK,24,39,17,6);box(GOLD,24,40,17,3);box(GLOW,30,40,3,3);
        }
        case 5 -> { // nailed shoe
            path(INK,14,18,16,16,31,19,41,25,46,35,47,43,43,47,33,46,16);
            path(GOLD,10,18,16,16,31,19,41,25,46,35,47,43,43,47,33,46,16);
            path(CREAM,2,14,16,13,31,16,42,25,49,35,50,44,45);
            for(int[] pos:new int[][]{{17,20},{16,30},{20,40},{31,47},{43,41},{47,31},{46,20}})
                disk(INK,pos[0]-2,pos[1]-2,4,4);
        }
        case 6 -> { // council keep
            plate(CREAM,12,21,18,21,18,25,23,25,23,16,28,16,28,21,35,21,35,16,41,16,41,25,46,25,46,21,52,21,48,48,15,48);
            box(BRASS,16,30,31,3);disk(INK,26,34,12,12);box(INK,26,40,12,9);
            box(RUST,20,36,3,7);box(RUST,42,36,3,7);
        }
        case 7 -> { // swung brass bell
            disk(GOLD,26,41,13,12);disk(BRASS,28,42,9,8);disk(GOLD,28,10,9,10);
            plate(GOLD,12,44,19,36,21,23,26,17,37,17,43,23,45,36,52,44);
            path(CREAM,3,24,34,26,23,31,20);box(BRASS,20,37,25,4);box(GLOW,16,42,32,2);
            path(CREAM,2,16,17,12,24);path(GOLD,2,48,17,52,24);
        }
        case 8 -> { // merchants' scales
            path(GOLD,4,32,15,32,47);path(GOLD,4,23,48,41,48);
            for(int x:new int[]{19,45}){
                path(CREAM,2,x-8,35,x,19,x+8,35);
                plate(GOLD,x-9,34,x+9,34,x+5,41,x-5,41);
                box(CREAM,x-7,35,14,2);
            }
            path(GOLD,3,16,20,32,17,48,20);
            disk(CREAM,28,12,9,9);disk(BRASS,30,14,5,5);
        }
        case 9 -> { // river fish
            plate(STEEL,10,21,22,27,31,22,40,22,49,27,54,33,46,39,37,42,29,41,22,37,11,43,14,32);
            path(CREAM,3,25,33,30,37,41,38,47,34);
            path(SLATE,3,31,24,30,28,24,29,27,33);path(DEEP,2,39,25,36,30,37,37);
            disk(INK,42,28,5,5);box(GLOW,43,28,2,2);
            path(GOLD,2,13,47,23,45,34,47,48,45);
        }
        case 10 -> { // open volume
            plate(BRASS,11,21,25,18,32,22,40,18,53,21,53,47,41,45,32,49,24,45,11,47);
            for(int s:new int[]{-1,1}){
                plate(CREAM,32,21,32+s*9,16,32+s*18,17,32+s*18,41,32+s*9,40,32,45);
                for(int y=24;y<38;y+=6)path(BRASS,2,32+s*4,y+1,32+s*9,y-1,32+s*14,y);
            }
            path(RUST,2,39,36,39,47);
        }
        case 11 -> { // split shield and sword
            plate(STEEL,15,18,32,11,49,18,47,36,41,45,32,52,21,43,17,36);
            plate(DEEP,19,21,32,16,45,21,43,35,38,42,32,47,25,41,21,35);
            path(CREAM,4,32,20,32,39);path(GOLD,4,24,33,40,33);path(GLOW,2,32,20,32,30);
            disk(GOLD,29,39,7,5);
        }
        }
        for(int y=0;y<64;y++)for(int x=0;x<64;x++){
            int c=pic.getRGB(x,y)&0xffffff;
            int grain=random.nextInt(9)-4;
            if(y==20||y==43)grain-=14;
            if(y==21||y==44)grain+=5;
            pic.setRGB(x,y,tint(c,grain).getRGB());
        }
        g.dispose();
        var out=Path.of("src/main/resources/assets/crownatlas/textures/block/sign");
        Files.createDirectories(out);
        ImageIO.write(pic,"png",out.resolve(N[i]+".png").toFile());
    }
    public static void main(String... args)throws Exception{
        var sheet=new BufferedImage(4*144,3*144,BufferedImage.TYPE_INT_RGB);
        var g=sheet.createGraphics();g.setColor(new Color(0x202525));g.fillRect(0,0,576,432);
        for(int i=0;i<N.length;i++){
            var a=new ShopPaint();a.paint(i);
            g.drawImage(a.pic,8+i%4*144,8+i/4*144,128,128,null);
        }
        g.dispose();
        ImageIO.write(sheet,"png",Path.of(".localbuild","emblems.png").toFile());
    }
}
