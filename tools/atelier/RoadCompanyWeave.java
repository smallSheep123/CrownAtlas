import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.awt.Color;
import java.awt.RenderingHints;
import javax.imageio.ImageIO;

/** Original classic-arm skins. No image or game input. From the project root:
 * java tools/atelier/RoadCompanyWeave.java [optional-contact-sheet.png] */
public final class RoadCompanyWeave {
    static final Path OUT=Path.of("src/main/resources/assets/crownatlas/textures/entity");
    record Dyes(int skin,int hair,int iris,int linen,int coat,int border,int wrap,int trousers,int hide){}
    static final Dyes[] PEOPLE={
        new Dyes(0xd49a6b,0x804124,0x486a71,0xd2b98c,0x375b71,0xb7883c,0x834829,0x5b5140,0x754227),
        new Dyes(0x9f5e3e,0x34231e,0x654525,0xd3b786,0x4e6a52,0xd3a75e,0x95412c,0x4a3931,0x633425),
        new Dyes(0xe1a781,0xc3ad88,0x415263,0xc2b9a2,0x893e34,0xc69758,0x365a63,0x494749,0x553728),
        new Dyes(0xc48864,0x4d2f24,0x797b49,0xb6a17a,0x614431,0x997644,0x4f5d39,0x473e36,0x472b20),
        new Dyes(0xb87950,0x4b2e21,0x465658,0xbaa17c,0x48484a,0xb2854a,0x923d2e,0x63513f,0x583522),
        new Dyes(0x94583c,0x30211d,0x846037,0xc5b291,0x794534,0xb77643,0x47525a,0x493628,0x472923)
    };
    // h = hair, s = skin, i = iris. Capitals lift a tone. Each head keeps
    // a complete face under the separately fitted forelock, hood or scarf.
    static final String[][] FACES={
        {"hhHHhhhh","xHhhHHhx","hhhtsShh","hxxssxxh","tWitSiWt","hstNnssh","hhxmmxhh","xhHHhHhx"},
        {"HxHhhHxh","hHhHxxHh","xhtssSth","Hhhtthhx","tWistWit","sssnNSst","tssmmsst","xtsssssh"},
        {"hhhHHHhx","hHHhhHHh","hssSSSth","thhtshht","sWiSsiWs","StsnNtsS","thHMMHht","xhhHHhhx"},
        {"hhxhhHhx","xhhHHhxh","htssSshh","thhtshht","tWiStiWt","tssnNsts","hhtmmshh","xhhshhhx"},
        {"hHhhhHhx","Xhxhhxhh","httSSssh","thxtthht","sWiSsiWt","htsNnssh","hxhmmhhh","xxhhHHhx"},
        {"xxhhxhhx","hxxhhhxh","hstsSttx","thhsshht","tiWstWit","stsnNsst","thMmmtht","hxhhhhxh"}
    };
    static final String[][] CROWNS={
        {"Hhh.Hhh.","hh.HH..h","h.h....h","........","........","........","h......h","..h..h.."},
        {".hHh.hH.","h.hx.H.h","hh....h.",".h......","........","........","........","........"},
        {"h.HhhHHh","HH....hh","h.....h.",".......h","........",".......h","..H..H..","..hhHh.."},
        {"uUUuuvuu","Uuuvvvuu","uv....vu","v......v","v......v","u..ll..u","vLLllllv","vllldllv"},
        {"uuUuUuuu","vuuuuUUu","vv.....l","......l.","....ddl.",".....d.l","........","...h...."},
        {"uUuuvUuu","UuvvvvuU","v......u","u......v","v......u","vu....uv","uuvvvvuu","vuuUUuuv"}
    };
    // Fitted upper garments. The coat under these pieces has separate
    // shadows, padding and plain backs. No printed armour on the cloth.
    static final String[][] CLOTH={
        {"aa.uu.aa",".AaAAa.l","..aa..lL","..A..lL.",".aAAgl..","..a.l...","..lL....",".lL.....",
         "lLlggllL","dLLgGddd",".Ll.....","a..aa..a"},
        {"uuuUUUuu",".uuuUUUg","..vvuuuv","...uvu..","....v...","A......a","a......A",".....l..",
         "llgGglll","ddlgdllL","....ulLl","....v.ll"},
        {"LL.Ii.LL",".lliiLlg","..lLLl..","...gG...","..u..u..","..u..u..","..U..u..","..u..u..",
         "LlLgglLL","dllddllL",".l.....L","aa.aa.aa"},
        {"uUvuuUUu","Uuuvuuuv","vuUuvvg.",".vuv.lL.","..v.lL..","...lL..u","..lL....",".lL..u..",
         "lLlllgll","dllldLld",".lld..L.","u..u...."},
        {"lL.uuvll",".lLuvll.","..lLgI..",".lLlLa..","lL..lL..","G....lL.",".....glL","......lL",
         "uuUuuuvu","vvuUvvvu",".uul....","..vl...."},
        {"uUUuUuuu","uguUuuUu",".gvuuUUu","..Llvuuu","..lL..vu","...ll..v","...gL...","....lL..",
         "lllgGlLl","Llllgddl","lLd...ll",".l...v.."}
    };
    record Box(int u,int v,int w,int d,int h){
        int x(int side){return u+switch(side){case 0->0;case 1,4->d;case 2,5->d+w;case 3->d+d+w;default->throw new AssertionError();};}
        int y(int side){return v+(side<4?d:0);}
        int width(int side){return side==0||side==2?d:w;}
        int height(int side){return side<4?h:d;}
    }
    static final Box[] BASE={new Box(0,0,8,8,8),new Box(16,16,8,4,12),new Box(40,16,4,4,12),
            new Box(32,48,4,4,12),new Box(0,16,4,4,12),new Box(16,48,4,4,12)};
    static final Box[] OUTER={new Box(32,0,8,8,8),new Box(16,32,8,4,12),new Box(40,32,4,4,12),
            new Box(48,48,4,4,12),new Box(0,32,4,4,12),new Box(0,48,4,4,12)};
    static int tint(int rgb,int d){
        int out=0;
        for(int n=0;n<=16;n+=8)out|=Math.min(255,Math.max(0,((rgb>>n)&255)+d))<<n;
        return out;
    }
    final int k;
    final Dyes p;
    final BufferedImage skin=new BufferedImage(64,64,BufferedImage.TYPE_INT_ARGB);
    RoadCompanyWeave(int person){k=person;p=PEOPLE[k];}
    int dye(char c){
        return switch(c){
            case 's'->p.skin;case 'S'->tint(p.skin,12);case 't'->tint(p.skin,-19);
            case 'N'->tint(p.skin,-9);case 'n'->tint(p.skin,-34);
            case 'h'->p.hair;case 'H'->tint(p.hair,21);case 'x','X'->tint(p.hair,-22);
            case 'W'->0xede0c6;case 'i'->tint(p.iris,-12);case 'm'->0x663324;case 'M'->0x43261c;
            case 'a'->p.border;case 'A'->tint(p.border,19);
            case 'u'->p.wrap;case 'U'->tint(p.wrap,18);case 'v'->tint(p.wrap,-24);
            case 'l'->p.hide;case 'L'->tint(p.hide,26);case 'd'->tint(p.hide,-18);
            case 'I'->p.linen;case 'g'->0xb28543;case 'G'->0xe1b660;
            default->throw new IllegalArgumentException("dye "+c);
        };
    }
    void dot(Box b,int side,int x,int y,int ink){
        if(x<0||x>=b.width(side)||y<0||y>=b.height(side))throw new AssertionError("UV");
        skin.setRGB(b.x(side)+x,b.y(side)+y,0xff000000|ink);
    }
    void chart(int part,String[] map,boolean outer){
        var b=(outer?OUTER:BASE)[part];
        if(map.length!=b.h)throw new AssertionError("height");
        for(int y=0;y<b.h;y++){
            if(map[y].length()!=b.w)throw new AssertionError("width "+map[y]);
            for(int x=0;x<b.w;x++){
                char ch=map[y].charAt(x);
                if(ch!='.')dot(b,1,x,y,dye(ch));
            }
        }
    }
    void head(int side,int x,int y,int shade){
        int along=side==0?7-x:x;
        int colour=p.hair;
        boolean ears=side==0||side==2;
        boolean hood=k==3||k==5;
        if(ears){
            int temple=switch(k){case 0->3;case 1->5;case 2->2;case 4->4;default->3;};
            if(y>=temple&&along<=2)colour=p.skin;
            if(y==5&&along==2)colour=tint(p.skin,-31);
            if(y==5&&along==1)colour=tint(p.skin,5);
            if(y==4&&along==2)colour=tint(p.skin,-12);
            if(y>=6&&along<=2&&k!=1)colour=p.hair;
        }
        if(side==3&&y>=(k==2?5:7)&&x>=2&&x<6)colour=tint(p.skin,-14);
        if(side==5)colour=y>1&&y<7&&x>1&&x<6?p.skin:p.hair;
        int lock=((x*3+y/3+k+side)%5==0?12:0)-(y>=6?14:0);
        dot(BASE[0],side,x,y,tint(colour,shade+lock));
        if(side==1)return;
        if(hood&&side!=5){
            int edge=ears&&along==0?-14:side==3&&x==3?-12:y==6?9:y==7?-25:0;
            dot(OUTER[0],side,x,y,tint(p.wrap,edge+shade));
        }else if(k==4&&side<4&&y<2){
            dot(OUTER[0],side,x,y,tint(p.wrap,shade+(y==0?11:-11)));
        }else if(k==4&&side==3&&x==6&&y<6)dot(OUTER[0],side,x,y,tint(p.wrap,15-y*4));
        else if(ears&&k==4&&side==0&&y==5&&along==2)dot(OUTER[0],side,x,y,dye('G'));
        else if(k==2&&side==3&&y>=4&&x>=3&&x<=4)dot(OUTER[0],side,x,y,y==5?p.wrap:tint(p.hair,shade));
        else if(!hood&&side!=5&&y<5&&(x+y*2+k)%5<2&&colour==p.hair)
            dot(OUTER[0],side,x,y,tint(p.hair,shade+10));
    }
    void body(int side,int x,int y,int shade){
        int cloth=p.coat;
        if(side<4){
            if(y==0&&side==1&&x>1&&x<6)cloth=p.skin;
            else if(y>=8&&y<=9)cloth=p.hide;
            else if(y==11||side==1&&k==2&&x>=3&&x<=4)cloth=p.border;
            else if(side==1&&x==3&&y<7)cloth=tint(cloth,-15);
            int seam=switch(k){
                case 0 -> x==1||x==6?-12:4;
                case 1 -> (x+y)%4==0||(x-y)%4==0?-12:4;
                case 2 -> x%3==0?-13:2;
                case 3 -> y%3==1?-15:1;
                case 4 -> x%2==0?-9:6;
                default -> y>4&&x==5?-18:2;
            };
            shade+=seam;
            if(side==3){
                // Along the back the bandolier returns to the same shoulder.
                int q=k==0||k==3?y*3/4:6-y*3/4;
                if(y<8&&(k==0||k==3||k==4||k==5)&&(x==q||x==q+1))
                    dot(OUTER[1],side,x,y,tint(p.hide,shade+13));
                if((k==1||k==3||k==5)&&y<(k==1?2:5)-Math.abs(x-3))
                    dot(OUTER[1],side,x,y,tint(p.wrap,shade-y*4));
                if(k==2&&x==4&&y<4)dot(OUTER[1],side,x,y,y==3?p.hide:tint(p.hair,shade));
                if((k==1||k==4)&&x>=1&&x<=3&&y>=8&&y<=10)
                    dot(OUTER[1],side,x,y,tint(p.hide,y==8?23:y==9?-13:4));
            }else if(side==0||side==2){
                if(y==8||y==9)dot(OUTER[1],side,x,y,tint(p.hide,shade));
            }
        }else if(side==4){
            if((k==0||k==3)&&x>=6||(k==4||k==5)&&x<=1)
                dot(OUTER[1],side,x,y,tint(p.hide,shade));
        }
        dot(BASE[1],side,x,y,tint(cloth,shade));
    }
    void sleeve(int part,int side,int x,int y,int shade){
        int colour=p.linen;
        if(side!=4&&side!=5){
            int cut=k==4?3:k==3?5:4;
            colour=y<cut?p.coat:y<7?p.linen:y<10?p.hide:p.skin;
            if(y==cut-1)colour=p.border;
            if(y==6)shade-=17;
            if(y==11||y==10&&x==1)shade-=11;
            if(k==4&&part==2&&y>=cut&&y<7)colour=p.skin;
            if(y<3&&(k==0||k==2||part==(k==1||k==5?2:3))){
                int panel=k<2?p.coat:k==5?p.wrap:p.hide;
                if(y==2)panel=p.border;
                if(y==1&&x==1&&side==1)panel=dye('g');
                dot(OUTER[part],side,x,y,tint(panel,shade+(y==0?6:0)));
            }
            if(y>=7&&y<=9){
                int cuff=k==5?p.linen:p.hide;
                int stripe=(y==8?-11:9)+(x==0?-13:0);
                if(side==1&&x==2&&y==8)cuff=p.border;
                dot(OUTER[part],side,x,y,tint(cuff,stripe+shade));
            }
        }else colour=side==4?p.coat:p.skin;
        dot(BASE[part],side,x,y,tint(colour,shade));
    }
    void trouser(int part,int side,int x,int y,int shade){
        int fabric=p.trousers;
        if(side==5)fabric=tint(p.hide,-30);
        else if(side<4){
            if(y<2)fabric=p.coat;
            if(y==2||y==4)shade-=12;
            if(y>=5&&y<9&&k<3){
                fabric=tint(p.linen,-22);
                int u=(part==4?x:3-x);
                if((u+y)%4==0||(u-y+1)%4==0)
                    dot(OUTER[part],side,x,y,tint(k==1?p.wrap:p.hide,shade+18));
                if(y==5)shade+=12;
            }else if(y>=5&&y<9){
                fabric=k==5?tint(p.linen,-48):tint(p.trousers,7);
                if(y==6||y==8&&part==4)dot(OUTER[part],side,x,y,tint(p.hide,shade+12));
            }
            if(y>=9){
                fabric=p.hide;
                if(y==11)shade-=25;
                if(y==9)dot(OUTER[part],side,x,y,tint(fabric,shade+12));
                if(y==10&&side==1)shade+=14;
            }
            if(y==0||y==1&&part==(k%2==0?4:5)){
                int hem=k<3&&y==1?p.border:p.coat;
                dot(OUTER[part],side,x,y,tint(hem,shade));
            }
        }
        dot(BASE[part],side,x,y,tint(fabric,shade));
    }
    BufferedImage paint(){
        for(int j=0;j<6;j++)for(int side=0;side<6;side++){
            var b=BASE[j];
            for(int y=0;y<b.height(side);y++)for(int x=0;x<b.width(side);x++){
                int shade=switch(side){case 4->13;case 0,2->-8;case 5->-21;default->0;};
                shade+=Math.floorMod(23*x+37*y+19*side+k+3*j+x*y,11)-5;
                if(x==0||x==b.width(side)-1)shade-=7;
                switch(j){
                    case 0 -> head(side,x,y,shade);
                    case 1 -> body(side,x,y,shade);
                    case 2,3 -> sleeve(j,side,x,y,shade);
                    default -> trouser(j,side,x,y,shade);
                }
            }
        }
        chart(0,FACES[k],false);chart(0,CROWNS[k],true);chart(1,CLOTH[k],true);
        return skin;
    }
    static void verify(BufferedImage image){
        boolean[] covered=new boolean[4096];
        if(image.getWidth()!=64||image.getHeight()!=64)throw new AssertionError("classic size");
        int solid=0;
        for(int layer=0;layer<2;layer++)for(var b:layer==0?BASE:OUTER){
            int visible=0;
            for(int side=0;side<6;side++)for(int y=0;y<b.height(side);y++)for(int x=0;x<b.width(side);x++){
                int xx=b.x(side)+x,yy=b.y(side)+y,i=xx+64*yy;
                if(covered[i])throw new AssertionError("overlap");
                covered[i]=true;
                int a=image.getRGB(xx,yy)>>>24;
                if(layer==0&&a!=255||a!=0&&a!=255)throw new AssertionError("bad opacity");
                if(a>0)visible++;
            }
            if(visible==0)throw new AssertionError("unused part");
            if(layer==0)solid+=visible;
        }
        if(solid!=1632)throw new AssertionError("base texels "+solid);
        for(int i=0;i<4096;i++)if(!covered[i]&&image.getRGB(i%64,i/64)!=0)throw new AssertionError("stray pixel");
    }
    static void preview(BufferedImage[] skins,Path output)throws IOException{
        int scale=10,cell=20*scale,row=36*scale;
        var sheet=new BufferedImage(6*cell,2*row,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=sheet.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        int[] px={4,4,0,12,4,8},py={0,8,8,8,20,20};
        for(int side:new int[]{1,3})for(int k=0;k<skins.length;k++){
            int x=k*cell,y=side==1?0:row;
            g.setColor(new Color(k%2==0?0xb69e79:0xc8b896));g.fillRect(x,y,cell,row);
            g.setColor(new Color(0x7a674b));g.fillOval(x+scale*4,y+scale*33,scale*12,scale*2);
            for(int layer=0;layer<2;layer++)for(int j=5;j>=0;j--){
                var b=(layer==0?BASE:OUTER)[j];
                int pad=layer==0?0:j==0?5:2;
                int ax=x+scale*(2+(side==1?px[j]:16-px[j]-b.w)),ay=y+scale*(2+py[j]);
                g.drawImage(skins[k],ax-pad,ay-pad,ax+scale*b.w+pad,ay+scale*b.h+pad,
                        b.x(side),b.y(side),b.x(side)+b.w,b.y(side)+b.h,null);
            }
        }
        g.dispose();ImageIO.write(sheet,"png",output.toFile());
    }
    public static void main(String... args)throws IOException{
        Files.createDirectories(OUT);
        BufferedImage[] skins=new BufferedImage[6];
        for(int i=0;i<6;i++){
            String file="road_"+(i<3?"militia":"raider")+i%3+".png";
            var image=new RoadCompanyWeave(i).paint();
            verify(image);
            var target=OUT.resolve(file).toFile();
            ImageIO.write(image,"png",target);
            verify(skins[i]=ImageIO.read(target));
        }
        if(args.length>0)preview(skins,Path.of(args[0]));
        System.out.println("ROAD_COMPANY_WEAVE_OK skins=6 faces=432 basePixels=9792");
    }
}
