import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import static java.lang.Math.*;

/** Two original sewn field signs. Run from the project root with
 * java tools/atelier/WestStandardWeave.java [optional-preview.png] */
public final class WestStandardWeave {
    private static final Path FILE=Path.of("src/main/resources/assets/crownatlas/textures/entity/west_standards.png");
    // The same ear of grain and double ridge as the old raised wool marks.
    private static final String[] EAR={
        "         +         ",
        "        +*+        ",
        "       +***=       ",
        "       +**+=       ",
        "  ++   +*++=   ++  ",
        " +**++  ++=  ++**+ ",
        " +***++  =  ++***+ ",
        " =+++++= + =+++++= ",
        "  ==+++= + =+++==  ",
        "      ===+===      ",
        " ++++    +    ++++ ",
        " +***++  +  ++***+ ",
        " =+***++ + ++***+= ",
        "  ==++++=+=++++==  ",
        "     ===+*+===     ",
        "++++     +     ++++",
        "+***++   +   ++***+",
        "=+***+++ + +++***+=",
        " ==+++++=+=+++++== ",
        "    ===+***+===    ",
        "        +*+        ",
        "        +*=        ",
        "        +*=        "
    };
    private static int edge(boolean grain,int y){
        int notch=min(y,31-y);
        return grain?55-notch:39+notch;
    }
    private static int dye(boolean grain,int x,int y){
        int end=edge(grain,y);
        if(x>end)return 0;
        int dark=grain?0x163c25:0x451f1a,gold=grain?0xffce58:0xffb24a,pale=0xfff0bd;
        int left=min(x,end-x),hem=min(left,min(y,31-y));
        if(hem==0)return dark;
        if(hem==1)return grain?0xd49c39:0x713327;
        if(hem==2||x==3)return gold;
        if(hem==3||x==4)return dark;
        if(grain){
            if(x>=12&&x<=30&&y>=4&&y<=26){
                char c=EAR[y-4].charAt(x-12);
                if(c=='*')return pale;
                if(c=='+')return gold;
                if(c=='=')return 0xe89a26;
            }
            if(abs(x-8)+abs(y-16)<=1||abs(x-34)+abs(y-16)<=1)return gold;
            return x<7||end-x==4?0x26552f:0x427a37;
        }
        int ridge=abs(x-21);
        if(ridge<=13){
            int h=y-7-ridge;
            if(h>=0&&h<=3)return dark;
            if(h==4||h==5)return pale;
            if(h>=6&&h<=9)return dark;
        }
        if(abs(x-33)+abs(y-9)<=2||abs(x-9)+abs(y-9)<=2)return gold;
        int boss=abs(x-43)+abs(y-15);
        if(boss<=5)return boss==5?dark:boss<=1?pale:gold;
        return x<7||end-x==4?0x9e3521:0xd95b26;
    }
    private static int thread(int colour,int channel,int value){
        int shade=((colour>>channel)&255)+value;
        return min(255,max(0,shade))<<channel;
    }
    private static BufferedImage stitch(){
        var flags=new BufferedImage(64,64,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<64;y++)for(int x=0;x<56;x++){
            int dye=dye(y<32,x,y%32);
            if(dye==0)continue;
            int noise=floorMod(71*x+37*y+29*x*y,11)-5+(((x^y)&1)*4-2);
            // Small changes in the weft. Large folds belong to the live mesh.
            int d=noise+(x%13==4?-5:x%13==5?4:0);
            flags.setRGB(x,y,0xff000000|thread(dye,16,d)|thread(dye,8,d)|thread(dye,0,d));
        }
        return flags;
    }
    public static void main(String[] args) throws IOException {
        var flags=stitch();ImageIO.write(flags,"png",FILE.toFile());
        if(args.length==0)return;
        var sheet=new BufferedImage(640,768,BufferedImage.TYPE_INT_RGB);
        var g=sheet.createGraphics();
        g.setColor(new java.awt.Color(0x94c6fa));g.fillRect(0,0,640,384);
        g.setColor(new java.awt.Color(0xbc7952));g.fillRect(0,384,640,384);
        for(int i=0;i<2;i++){
            int u=i*384,v=i*32;
            g.drawImage(flags,40,u+16,600,u+336,0,v,56,v+32,null);
            g.drawImage(flags,40,u+339,96,u+371,0,v,56,v+32,null);
            g.drawImage(flags,116,u+347,144,u+363,0,v,56,v+32,null);
        }
        g.dispose();ImageIO.write(sheet,"png",Path.of(args[0]).toFile());
    }
}
