package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;
import static java.lang.Math.*;

import static cn.crownatlas.PalaceBuildings.Form.*;

/** Roof courses follow each room's own longitudinal axis. The outer faces
 * are filled back to the last course, including the sawtooth clerestories. */
final class PalaceRoof {
    static void paint(PalaceBuildings b){
        Palace p=b.p;
        int w=b.w,len=b.len,h=b.h;
        for(int d=-len-2;d<=8;d++){
            int radius=b.width(max(-len,min(6,d)))+2;
            for(int a=-radius;a<=radius;a++){
                if(!p.owns(b.x(a,d),b.z(a,d)))continue;
                int abs=abs(a),in=radius-abs;
                int end=min(d+len+2,8-d);
                int height=profile(b,a,d);
                boolean rib=end==0||in==0||floorMod(d+len,7)==2&&(b.form==LONGSHIP||b.form==PalaceBuildings.Form.BARREL);
                boolean crest=abs==0&&(b.form==GABLE||b.form==LONGSHIP||b.form==AISLES);
                Block outer=crest?p.metal:rib?p.edge:p.roof;
                int low=max(0,min(height-1,min(profile(b,a-1,d),profile(b,a+1,d))));
                low=min(low,min(profile(b,a,d-1),profile(b,a,d+1)));
                int bottom=max(0,low);
                if(end==2&&(b.form==GABLE||b.form==LONGSHIP||b.form==AISLES||b.form==PalaceBuildings.Form.BARREL||b.form==SAW)){
                    b.pole(a,d,h,h+height,abs%5==0?p.frame:p.wall);
                    if(height>=5&&abs%5>1)b.pole(a,d,h+2,h+height-2,p.window);
                }
                b.pole(a,d,h+bottom,h+height,b.form==SAW&&height-bottom>=4?p.window:outer);
                b.put(a,h+height,d,outer);
                if(rib||crest)b.put(a,h+height+1,d,crest?p.edge:outer);
                if(b.form==OCTAGON||b.form==DOME){
                    if(abs==0||d==(6-len)/2||abs==abs(d-(6-len)/2))b.put(a,h+height+1,d,p.metal);
                }
            }
        }
        switch(b.form){
            case OCTAGON,DOME -> {
                int mid=(6-len)/2,k=h+profile(b,0,mid);
                for(int a=-3;a<=3;a++)for(int d=-3;d<=3;d++)if(max(abs(a),abs(d))==3&&abs(a)+abs(d)<=5)
                    b.pole(a,mid+d,k-1,k+4,abs(a)+abs(d)==5?p.frame:p.window);
                b.box(-3,k+5,mid-3,3,k+5,mid+3,p.edge);
                b.box(-2,k+6,mid-2,2,k+7,mid+2,p.roof);
                b.pole(0,mid,k+8,k+13,p.metal);
                if(b.main)p.flag(b.x(0,mid),b.z(0,mid),k+12,5);
            }
            case LONGSHIP -> {
                for(int end:new int[]{-len-2,8}){
                    int j=end==8?1:-1;
                    int k=h+profile(b,0,end);
                    for(int s:Palace.BOTH)for(int i=0;i<=5;i++){
                        b.pole(i*s,end+j,k+i,k+i+1,i<4?p.frame:p.metal);
                    }
                }
                p.flag(b.x(0,-16),b.z(0,-16),h+profile(b,0,-16)+1,6);
            }
            case CROWN,TERRACE -> {
                if(b.main)p.flag(b.x(0,0),b.z(0,0),h+2,6);
            }
            case SAW -> {
                for(int j=-len+3;j<6;j+=11){
                    int lo=h+profile(b,-w+4,j);
                    b.box(-w+2,lo-2,j-1,-w+5,lo+7,j+1,p.frame);
                    b.box(-w+1,lo+8,j-2,-w+6,lo+8,j+2,p.stone);
                    b.box(-w+2,lo+9,j-1,-w+5,lo+9,j+1,p.edge);
                }
            }
            default -> {
                if(b.main)p.flag(b.x(0,-len/2),b.z(0,-len/2),h+profile(b,0,-len/2)+1,5);
            }
        }
    }
    private static int profile(PalaceBuildings b,int a,int d){
        int r=b.w+2,x=abs(a),in=max(0,r-x),end=max(0,min(d+b.len+2,8-d));
        return switch(b.form){
            case GABLE -> 1+in*(b.q==PalacePlan.REFUGE?3:2)/2;
            case LONGSHIP -> 1+in+max(0,in-r/2);
            case HIP -> 1+min(in,end)*3/4;
            case AISLES -> 1+in/2+(in>r/2?5+in-r/2:0);
            case SAW -> 1+min(end,min(in*2,floorMod(a+r,10)*3/4));
            case CROWN -> in<=2||end<=2?3+(floorMod(a+d,5)<3?2:0):1;
            case TERRACE -> in==1||end==1?3:1;
            case BARREL -> 1+(int)round(sqrt(max(0,r*r-x*x))*.78);
            case OCTAGON,DOME -> {
                double z=(d-(6-b.len)*.5)/(b.len*.5+5),u=(double)x/r;
                double t=b.form==DOME?sqrt(z*z+u*u):max(max(abs(u),abs(z)),(abs(u)+abs(z))*.72);
                yield 1+(int)round(r*(b.form==DOME?sqrt(max(0,1-t*t)):max(0,1-t)*1.2));
            }
        };
    }
}
