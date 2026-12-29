package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;
import static java.lang.Math.*;

/** Build an independent hall and a place of work. Doors, seats and the
 * scale of a house are specified along its own axis, independent of city yaw. */
final class PalaceBuildings {
    enum Form { GABLE, LONGSHIP, HIP, CROWN, DOME, OCTAGON, TERRACE, SAW, BARREL, AISLES }
    final Palace p;
    final PalacePlan q;
    final int u,v,du,dv,w,len,h;
    final Form form;
    final boolean main;
    static void paint(Palace p){
        switch(p.plan){
            case SALT -> {
                hall(p,16,30,23,Form.AISLES);annex(p,9,18,11,Form.HIP);
            }
            case SHIP -> {
                hall(p,16,51,17,Form.LONGSHIP);annex(p,10,19,13,Form.SAW);
            }
            case AMBER -> {
                hall(p,11,25,16,Form.BARREL);annex(p,8,15,10,Form.GABLE);
            }
            case REFUGE -> {
                hall(p,11,29,18,Form.GABLE);annex(p,10,20,10,Form.AISLES);
            }
            case ASSAY -> {
                hall(p,15,33,22,Form.SAW);annex(p,11,29,16,Form.CROWN);
            }
            case ABBEY -> {
                hall(p,15,47,29,Form.AISLES);annex(p,12,18,20,Form.BARREL);
            }
            case CLOTH -> {
                hall(p,13,37,17,Form.HIP);annex(p,10,18,12,Form.SAW);
            }
            case SHEAF -> {
                hall(p,12,24,13,Form.GABLE);annex(p,10,16,10,Form.BARREL);
            }
            case LIBRARY -> {
                hall(p,18,40,20,Form.OCTAGON);annex(p,10,15,12,Form.GABLE);
            }
            case GARRISON -> {
                hall(p,11,27,23,Form.CROWN);annex(p,9,15,13,Form.HIP);
            }
            case CARAVAN -> {
                hall(p,10,21,13,Form.TERRACE);annex(p,9,22,10,Form.DOME);
            }
            case APIARY -> {
                hall(p,11,31,13,Form.HIP);annex(p,9,18,8,Form.GABLE);
            }
            case EXCHANGE -> {
                hall(p,14,38,22,Form.BARREL);annex(p,10,17,16,Form.TERRACE);
            }
            case STARS -> {
                hall(p,16,29,23,Form.DOME);annex(p,10,23,13,Form.TERRACE);
            }
            case SIGNAL -> {
                hall(p,10,25,15,Form.HIP);annex(p,10,25,16,Form.CROWN);
            }
        }
    }
    private static void hall(Palace p,int w,int len,int h,Form shape){
        new PalaceBuildings(p,true,w,len,h,shape);
    }
    private static void annex(Palace p,int w,int len,int h,Form shape){
        new PalaceBuildings(p,false,w,len,h,shape);
    }
    private PalaceBuildings(Palace p,boolean main,int w,int len,int h,Form form){
        this.p=p;this.q=p.plan;this.main=main;this.w=w;this.len=len;this.h=h;this.form=form;
        var points=main?q.audience:q.side;
        var stop=points[points.length-1];var from=points[points.length-2];
        u=stop.u();v=stop.v();
        du=Integer.signum(u-from.u());dv=Integer.signum(v-from.v());
        int u0=x(-w-3,-len-4),v0=z(-w-3,-len-4),u1=x(w+3,9),v1=z(w+3,9);
        if(!p.hit(min(u0,u1),min(v0,v1),max(u0,u1),max(v0,v1)))return;
        shell();
        PalaceRoof.paint(this);
        if(main)PalaceHall.paint(this);else PalaceWing.paint(this);
    }
    int x(int a,int d){return u+dv*a+du*d;}
    int z(int a,int d){return v-du*a+dv*d;}
    void put(int a,int k,int d,Block b){p.set(x(a,d),k,z(a,d),b);}
    void put(int a,int k,int d,BlockState b){p.set(x(a,d),k,z(a,d),b);}
    void pole(int a,int d,int i,int j,Block b){p.post(x(a,d),z(a,d),i,j,b);}
    void box(int a,int k,int b,int c,int j,int d,Block block){
        p.box(x(a,b),k,z(a,b),x(c,d),j,z(c,d),block);
    }
    Direction heading(int side,int along){
        int i=dv*side+du*along,j=-du*side+dv*along;
        return i<0?Direction.WEST:i>0?Direction.EAST:j>0?Direction.NORTH:Direction.SOUTH;
    }
    void lamp(int a,int d,int height){p.lantern(x(a,d),z(a,d),height,h-1);}
    int width(int d){
        int cut=switch(form){
            case OCTAGON -> w/2+1;
            case DOME -> w/2;
            case LONGSHIP -> w/3;
            default -> 0;
        };
        return w-max(0,cut-min(len+d,6-d));
    }
    private void shell(){
        int port=main?3:2;
        int height=main?min(12,h-2):min(7,h-2);
        boolean arcade=form==Form.TERRACE||q==PalacePlan.EXCHANGE;
        for(int d=-len;d<=6;d++){
            int width=width(d);
            for(int a=-width;a<=width;a++){
                int i=x(a,d),j=z(a,d);
                // Buttresses project one cell beyond the wall. Their owning
                // chunk can differ from that of the corresponding pier.
                if(!p.owns(i,j)&&abs(a)!=w)continue;
                int b=abs(a);
                boolean side=b==width,end=d==-len||d==6;
                boolean pier=side&&(end||floorMod(d+len,6)==0||width<w)||end&&(b==width||b%6==4);
                Block material=b<=2&&main?(b==2?p.edge:q==PalacePlan.ASSAY?p.light:p.wood):
                        b==width-1?p.frame:b==width?p.stone:p.wood;
                put(a,0,d,material);
                put(a,h,d,p.wood);
                if(!end&&!side)continue;
                boolean aisle=q==PalacePlan.ABBEY&&main&&side&&a<0&&abs(d+25)<3;
                boolean door=d==-len&&b<=port||aisle;
                if(door){
                    int high=height-max(0,b-port+2);
                    if(aisle)high=9;
                    pole(a,d,high,h-1,p.wall);
                    put(a,high,d,p.metal);
                }else{
                    pole(a,d,1,h-1,pier?p.frame:p.wall);
                    pole(a,d,1,2,p.stone);
                    if(!pier){
                        if(arcade&&side&&d+len>1&&d<4)pole(a,d,1,min(h-3,8),AIR);
                        else if((side||b>port+2)&&width==w){
                            int cell=side?floorMod(d+len,6):floorMod(b+2,6);
                            if(cell>=2&&cell<=4){
                                int top=h-3-abs(cell-3);
                                pole(a,d,4,top,p.window);
                                if(top>11)put(a,9,d,p.frame);
                                if(top>=18)put(a,16,d,p.frame);
                            }
                        }
                    }
                    if(pier){
                        put(a,h-2,d,p.light);put(a,3,d,p.metal);
                        if(side&&width==w){
                            int outer=a+Integer.signum(a);
                            pole(outer,d,0,2,p.stone);pole(outer,d,3,h-2,p.frame);
                            put(outer,h-1,d,p.light);
                        }
                    }
                }
                put(a,h,d,p.frame);
            }
        }
        for(int side:Palace.BOTH){
            int a=side*(port+1);
            pole(a,-len-1,1,height+1,p.frame);put(a,2,-len-1,p.light);
            pole(a,-len-2,1,3,p.stone);put(a,4,-len-2,LANTERN);
        }
        box(-port-2,height+1,-len-2,port+2,height+1,-len-1,p.edge);
        if(main&&height<h-3){
            for(int a=-2;a<=2;a++)pole(a,-len-1,height+2+abs(a)/2,min(h-1,height+6),a==0?p.metal:p.flag);
        }
        // Hanging lanterns stay well above eye level in every room.
        for(int d=-len+4;d<=2;d+=7){
            for(int s:Palace.BOTH)lamp(s*min(width(d)-2,w/2),d,min(h-2,main?7:5));
            if(main&&h>=15)box(-width(d),h-1,d,width(d),h-1,d,p.frame);
        }
    }
}
