package cn.crownatlas;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import static cn.crownatlas.SurveyTint.*;
import static java.lang.Math.*;

/** One viewport texture. Keep the survey sparse at all zooms. No level or
 * generator access, no GPU texture per page, no rebuild on cursor motion. */
final class ChartPaper implements AutoCloseable {
    private final ResourceLocation ID;
    private final boolean compact;
    ChartPaper(){this("survey");}
    ChartPaper(String name){
        ID=ResourceLocation.tryParse("crownatlas:dynamic/"+name);
        compact="local_chart".equals(name);
    }
    private static final int[] BAYER={0,8,2,10,12,4,14,6,3,11,1,9,15,7,13,5};
    private static final int PAPER=ChartFrame.PAPER&0xffffff;
    private final Map<Integer,Summary> summaries=new HashMap<>();
    private int width,height,lastX,lastZ,step;
    private boolean dirty=true;
    private int[] pixels;
    private DynamicTexture texture;
    private NativeImage image;

    /** Mip levels select an actual visited sample. A narrow path through a
     * page survives zooming out; a blank page never gains any colour. */
    private static final class Summary {
        private final byte[][] levels=new byte[7][];
        private int revision=-1;
        byte[] get(SurveySheet.Page page,int level){
            if(revision!=page.revised){
                revision=page.revised;
                Arrays.fill(levels,null);
            }
            if(levels[level]!=null)return levels[level];
            int size=64>>level;
            byte[] out=levels[level]=new byte[size*size];
            if(level==0){
                for(int i=0;i<page.cells.length;i++){
                    int sample=page.cells[i],j=(i&31)*2+(i>>5)*128;
                    out[j]=(byte)sample;out[j+1]=(byte)(sample>>>8);
                    out[j+64]=(byte)(sample>>>16);out[j+65]=(byte)(sample>>>24);
                }
            }else{
                var prev=get(page,level-1);
                int w=2*size;
                for(int y=0;y<size;y++)for(int x=0;x<size;x++){
                    int i=(x+y*w)*2;
                    int a=prev[i]&255,b=prev[i+1]&255,c=prev[i+w]&255,d=prev[i+w+1]&255;
                    int value=pick(a,b,c,d);
                    out[x+y*size]=(byte)value;
                }
            }
            return out;
        }
        private static int pick(int a,int b,int c,int d){
            if(a==b&&b==c&&c==d)return a;
            if(a!=0&&type(a)==LANE||b!=0&&type(b)==LANE||c!=0&&type(c)==LANE||d!=0&&type(d)==LANE)
                return shade(LANE,0);
            if(a!=0&&(a==b||a==c||a==d))return a;
            if(b!=0&&(b==c||b==d))return b;
            return d!=0?d:c!=0?c:b!=0?b:a;
        }
    }
    private void size(int w,int h){
        if(texture!=null&&w==width&&h==height)return;
        release();
        image=new NativeImage(w,h,false);
        texture=new DynamicTexture(image);
        Minecraft.getInstance().getTextureManager().register(ID,texture);
        width=w;height=h;pixels=new int[w*h];
        dirty=true;
    }
    // A sample may affect an entire mip cell at distant zooms, including
    // a cell straddling the viewport edge. Unseen pages wait for a pan.
    static boolean affected(int x,int z,int left,int top,int width,int height,int unit){
        int span=max(4,min(128,Integer.highestOneBit(unit)));
        int sx=x&-span,sz=z&-span;
        return sx+span>left&&sz+span>top&&sx<left+width*unit&&sz<top+height*unit;
    }
    void changed(int x,int z){
        if(!dirty&&affected(x,z,lastX,lastZ,width,height,step))dirty=true;
    }
    void draw(GuiGraphics g,ChartView v,SurveySheet sheet){
        int shrink=max(1,max((v.width()+2047)/2048,(v.height()+1535)/1536));
        size((v.width()+shrink-1)/shrink,(v.height()+shrink-1)/shrink);
        int unit=v.scale()*shrink;
        int ox=(int)round(v.worldX(v.left())/unit)*unit;
        int oz=(int)round(v.worldZ(v.top())/unit)*unit;
        if(dirty||step!=unit||lastX!=ox||lastZ!=oz){
            step=unit;lastX=ox;lastZ=oz;dirty=false;
            redraw(sheet);
            texture.upload();
        }
        g.blit(ID,v.left(),v.top(),v.width(),v.height(),0,0,width,height,width,height);
    }
    private void redraw(SurveySheet sheet){
        Arrays.fill(pixels,0);
        int level=min(6,max(0,30-Integer.numberOfLeadingZeros(step)));
        int span=2<<level;
        int left=lastX>>7,top=lastZ>>7,right=(lastX+width*step)>>7,bottom=(lastZ+height*step)>>7;
        // Never scan all towns or requests for unloaded terrain. At far zoom
        // iterate the chart's actual pages instead of a rectangle of holes.
        if((long)(right-left+1)*(bottom-top+1)>sheet.pages.size()){
            for(var e:sheet.pages.entrySet()){
                int k=e.getKey(),x=SurveySheet.x(k),z=SurveySheet.z(k);
                if(x>=left&&x<=right&&z>=top&&z<=bottom)page(e.getValue(),k,level,span);
            }
        }else{
            for(int z=top;z<=bottom;z++)for(int x=left;x<=right;x++){
                int k=SurveySheet.key(x,z);
                var p=sheet.page(k);
                if(p!=null)page(p,k,level,span);
            }
        }
        for(int y=0,i=0;y<height;y++){
            int wz=lastZ+y*step;
            for(int x=0;x<width;x++,i++){
                int code=pixels[i],wx=lastX+x*step;
                int rgb=code==0?blank(wx,wz):ink(code,i,x,y,wx,wz);
                int hash=(wx*0x9e3779b9)^(wz*0x1b873593);
                int grain=((hash^hash>>>15)&3)-1;
                rgb+=grain*0x010101;
                image.setPixelRGBA(x,y,0xff000000|(rgb>>16)|(rgb&0xff00)|((rgb&255)<<16));
            }
        }
    }
    private int blank(int x,int z){
        if(!SurveySheet.inside(x,z))return 0x958366;
        return step<32?PAPER:Coast.colour(x,z);
    }
    // The broad outline is public, not a height map. Sample the same
    // shoreline function once, never consult chunks, dungeons or mobs.
    private static final class Coast {
        private static final int W=SurveySheet.HALF_X/64,H=SurveySheet.HALF_Z/64;
        private static final byte[] WATER=new byte[W*H];
        static {
            for(int j=0;j<H;j++)for(int i=0;i<W;i++){
                int x=(i-W/2)*128+64,z=(j-H/2)*128+64;
                if(Relief.coast(x,z)<0||Inland.distance(x,z)<0)WATER[j*W+i]=1;
            }
        }
        static int colour(int x,int z){
            int i=(x>>7)+W/2,j=(z>>7)+H/2,k=j*W+i;
            if(WATER[k]==0)return PAPER;
            if(i>0&&i<W-1&&j>0&&j<H-1&&(WATER[k-1]+WATER[k+1]+WATER[k-W]+WATER[k+W])<4)return 0xa89977;
            return 0xa7b5a2;
        }
    }
    private void page(SurveySheet.Page page,int k,int level,int span){
        int px=(SurveySheet.x(k)<<7)-lastX,pz=(SurveySheet.z(k)<<7)-lastZ;
        byte[] a=summaries.computeIfAbsent(k,key->new Summary()).get(page,level);
        int size=64>>level;
        int x0=max(0,floorDiv(px,step)),y0=max(0,floorDiv(pz,step));
        int x1=min(width,floorDiv(px+127,step)+1),y1=min(height,floorDiv(pz+127,step)+1);
        for(int y=y0;y<y1;y++){
            int row=min(size-1,max(0,y*step+step/2-pz)/span)*size;
            for(int x=x0;x<x1;x++){
                int code=a[row+min(size-1,max(0,x*step+step/2-px)/span)]&255;
                if(code!=0)pixels[x+y*width]=code;
            }
        }
    }
    private static boolean wet(int code){return code!=0&&(type(code)==SHORE||type(code)==SEA);}
    private static int mix(int a,int b,int n){
        return ((((a&0xff00ff)*(16-n)+(b&0xff00ff)*n)>>4)&0xff00ff)|
                ((((a&0x00ff00)*(16-n)+(b&0x00ff00)*n)>>4)&0x00ff00);
    }
    private int ink(int code,int i,int x,int y,int wx,int wz){
        int color=rgb(code);
        int l=x>0?pixels[i-1]:code,r=x+1<width?pixels[i+1]:code;
        int u=y>0?pixels[i-width]:code,d=y+1<height?pixels[i+width]:code;
        if(compact){
            if(type(code)==LANE){
                boolean verge=type(l)!=LANE||type(r)!=LANE||type(u)!=LANE||type(d)!=LANE;
                color=verge?0x6c492c:0xe6bf77;
            }else if(type(code)==WOODS)color=mix(color,0x416445,12);
            else if(type(code)==SOIL)color=mix(color,0x8c8b59,10);
        }
        if(step<=8&&wet(code)&&(l!=0&&!wet(l)||r!=0&&!wet(r)||u!=0&&!wet(u)||d!=0&&!wet(d)))
            color=mix(color,0x394c45,10);
        if(!compact&&step<=8&&type(code)==WOODS&&((wx/step*7+wz/step*3)&7)==0)color=mix(color,0x283e2d,6);
        if(step<=4){
            int fade=l*r*u*d==0?10:0;
            for(int dist=2;dist<=6&&fade==0;dist+=2){
                int j=width*dist;
                if(x>=dist&&pixels[i-dist]==0||x+dist<width&&pixels[i+dist]==0||
                        y>=dist&&pixels[i-j]==0||y+dist<height&&pixels[i+j]==0)fade=9-dist;
            }
            if(fade>0){
                int grain=BAYER[((wx/step)&3)+(((wz/step)&3)<<2)];
                color=mix(color,PAPER,grain<fade?min(15,fade+4):max(0,fade-4));
            }
        }
        return color;
    }
    private void release(){
        if(texture!=null){
            Minecraft.getInstance().getTextureManager().release(ID);
            texture.close();texture=null;image=null;
        }
    }
    @Override public void close(){
        release();pixels=null;summaries.clear();
    }
}
