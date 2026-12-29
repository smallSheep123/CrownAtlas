import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import javax.imageio.ImageIO;

/**
 * Build two seamless particle masks for the optional Wayfarer resource pack.
 * One weather quad is one block wide and repeats vertically every four blocks.
 * Run with java tools/atelier/WeatherWeave.java from the repository root.
 * No source image, game file or third-party texture is used.
 */
public final class WeatherWeave {
    private static final Path DIR=Path.of("src/main/resources/resourcepacks/wayfarer",
            "assets/minecraft/textures/environment");
    private static final int W=32,H=4*W;
    private final BufferedImage field=new BufferedImage(W,H,BufferedImage.TYPE_INT_ARGB);
    private final Random noise=new Random(13507263);
    private void mark(int x,int y,int opacity,int rgb){
        x=Math.floorMod(x,W);
        y=Math.floorMod(y,H);
        if((field.getRGB(x,y)>>>24)<opacity)field.setRGB(x,y,(opacity<<24)|rgb);
    }
    private void rain(){
        // A silver core and a dimmer tail. Unequal spacing avoids a curtain
        // of perfectly parallel stripes around a light source.
        for(int n=0;n<21;n++){
            int x=noise.nextInt(W),top=noise.nextInt(H);
            int length=4+noise.nextInt(7),strength=42+noise.nextInt(44);
            int light=noise.nextBoolean()?0xb5c6d0:0xa4b6c6;
            for(int j=0;j<length;j++){
                float fall=(j+1f)/length;
                mark(x,top+j,Math.round(strength*(.37f+.63f*fall)),light);
            }
        }
    }
    private void snow(){
        for(int n=0;n<134;n++){
            int x=noise.nextInt(W),y=noise.nextInt(H);
            int strength=100+noise.nextInt(131);
            mark(x,y,strength,0xeff5fb);
            if(n%5==0){
                mark(x+1,y,strength*2/3,0xd2e3ef);
                mark(x,y+1,strength/2,0xd2e3ef);
                if(n%3==0)mark(x+1,y+1,strength/3,0xd2e3ef);
            }else if(n%7==0)mark(x-1,y+1,strength/2,0xe1edf3);
        }
    }
    public static void main(String[] args)throws Exception{
        Files.createDirectories(DIR);
        for(String name:new String[]{"rain","snow"}){
            var weave=new WeatherWeave();
            if(name.equals("rain"))weave.rain();else weave.snow();
            if(!ImageIO.write(weave.field,"png",DIR.resolve(name+".png").toFile()))
                throw new IllegalStateException("PNG encoder unavailable");
        }
    }
}
