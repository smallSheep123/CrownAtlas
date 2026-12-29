package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import static cn.crownatlas.HouseFrame.*;
import static cn.crownatlas.HouseHall.BOTH;
import static cn.crownatlas.CityPlan.Ward.*;
import static net.minecraft.world.level.block.Blocks.*;
import static java.lang.Math.*;

/**
 * Roof sections for the inhabited streets inside a city. A section can have
 * several ridges. The same surface is used for actual tiles, flues and gables.
 * Projecting rooms face down the cross slope, service lean-tos back into it.
 */
final class HouseRoofline {
    final HouseHall h;
    final HouseFrame f;
    final int a,b,e,down,drop,variant;
    final boolean poor,rich,split,axial;
    HouseRoofline(HouseHall h){
        this.h=h;f=h.f;a=h.a;b=h.b;e=h.eave;
        poor=f.ward==LOW;rich=f.ward==MANORS;
        // The door is the vertical datum. Read the *same* outside samples in
        // every chunk, never the current half of an already placed building.
        int l=f.grade(-a,-b)+f.grade(-a,b);
        int r=f.grade(a,-b)+f.grade(a,b);
        down=l==r?(f.dice(9,3,2)==0?1:-1):l>r?1:-1;
        drop=f.grade(0,-b);
        variant=f.dice(31,47,5);
        split=rich||!poor&&variant<2;
        axial=f.tradition==Tradition.FROST?b>a&&variant!=0:h.ridgeV;
    }

    // Distance into the short eave of a cross wing. Negative outside its roof.
    private int wing(int u){return (rich?4:3)-abs(u-down*(a-3));}
    private int profile(int u,int v){
        int x=a+1-abs(u),z=b+1-abs(v),d=min(x,z);
        int section=axial?x:z;
        return switch(f.tradition){
            case RED -> {
                // Adjacent merchant gables, with a smaller, lower second range.
                int t=down*u;
                if(!split)yield max(x, v>=0?min(wing(u)+1,v):0);
                int valley=1;
                yield t<valley?min(x,valley-t)+1:min(x,t-valley+1)+(rich?2:0);
            }
            case RIVER -> {
                // Shoreward loading loft interlocks with the shallow main pitch.
                int cross=(rich?4:3)-abs(u-(variant<2?0:down*2));
                yield max((min(z,x+3)+1)/2,min(cross*2,max(0,v+1)));
            }
            case FIR -> {
                // Low aisles and a steep clerestory. The outer course forms a skirt.
                int ridge=rich?4:3;
                yield max((x+1)/2,2*(ridge-abs(u))+(poor?1:4));
            }
            case IRON -> {
                // Repeated north-light ridges. The high edge is a glazed wall.
                int span=poor?6:rich?8:7,offset=down*u+a+1;
                int row=offset%span;
                yield min(d+2,1+row*(poor?3:5)/(span-1));
            }
            case FROST -> {
                int curve=section<3?section:section+(section-2)/2;
                yield max(curve,axial?0:min(v+1,4-abs(u)));
            }
            case BAY -> {
                int hip=min(x,z+variant%3);
                yield variant==0&&!rich?0:(hip+1)/2;
            }
            case SAND -> 0;
            case MAPLE -> {
                // Lift the corners, then step up through a smaller second roof.
                int tip=max(0,3-x-z);
                yield (rich||variant<2?d+max(0,d-3)/2:(d*2+1)/3)+tip;
            }
            case GRAIN -> {
                int thatch=min(z,x+(poor?1:3));
                int end=v<0?0:min(v,wing(u)+2);
                yield max(thatch,end);
            }
        };
    }
    int height(int u,int v){return e+1+profile(u,v);}
    void cover(){
        if(!f.hit(-a-2,-b-2,a+2,b+2))return;
        if(f.tradition==Tradition.SAND){
            courtyard();
            return;
        }
        // Heights are evaluated from the analytic profiles. Only paint tiles
        // inside the target chunk; the surrounding samples need no world reads.
        for(int u=-a-1;u<=a+1;u++)for(int v=-b-1;v<=b+1;v++){
            if(!f.local(u,v))continue;
            int y=height(u,v);
            boolean front=abs(v)==b,side=abs(u)==a;
            if(abs(u)<=a&&abs(v)<=b&&(front||side)){
                int at=front?u:v;
                boolean timber=at==0||abs(at)%4==0;
                Block material=timber?f.beams:poor?f.infill:f.light;
                if(y>e+1)f.fill(u,e+1,v,u,y-1,v,material);
                if(y>e+4&&!timber&&abs(at)%4==1)
                    f.fill(u,e+2,v,u,e+3,v,front?f.pane:f.sidePane);
            }
            int x0=height(max(-a-1,u-1),v),x1=height(min(a+1,u+1),v);
            int z0=height(u,max(-b-1,v-1)),z1=height(u,min(b+1,v+1));
            int low=min(min(x0,x1),min(z0,z1));
            if(y>low){
                f.fill(u,low,v,u,y-1,v,f.shingle);
                if(f.tradition==Tradition.IRON&&y-low>=3&&v%4!=0)
                    f.fill(u,low+1,v,u,y-1,v,CYAN_STAINED_GLASS);
            }
            boolean xRoof=x0<x1||x1<x0;
            boolean ridge=x0<y&&x1<y||z0<y&&z1<y;
            Direction up=xRoof&&min(x0,x1)<=min(z0,z1)?f.edge(x0<x1?1:-1):f.face(z0<z1?1:-1);
            boolean edge=abs(u)==a+1||abs(v)==b+1;
            if(edge){
                boolean along=abs(u)>a;
                f.put(u,y-1,v,along?f.along:f.across);
                if(y>e+1&&low>=y&&height(along?u-Integer.signum(u):u,along?v:v-Integer.signum(v))<y)
                    f.put(u,y-2,v,f.trim);
            }
            if(ridge){
                f.put(u,y,v,f.trim);
                f.put(u,y+1,v,f.cap);
            }else if(y-low==2&&f.tradition!=Tradition.IRON){
                // Both halves of a steep gable share one uninterrupted plane.
                f.put(u,y-1,v,RoofTile.lay(f.roof,up,RoofTile.Profile.TOE));
                f.put(u,y,v,RoofTile.lay(f.roof,up,RoofTile.Profile.TIP));
            }else if((x0==x1)!=(z0==z1)&&low<=y&&max(max(x0,x1),max(z0,z1))>=y&&
                    (f.tradition==Tradition.RIVER||f.tradition==Tradition.BAY||
                     f.tradition==Tradition.FIR||f.tradition==Tradition.MAPLE)){
                int across=xRoof?Integer.signum(x1-x0):0,deep=xRoof?0:Integer.signum(z1-z0);
                int rise=xRoof?max(x0,x1)-y:max(z0,z1)-y;
                int before=xRoof?y-min(x0,x1):y-min(z0,z1);
                int two=height(max(-a-1,min(a+1,u-2*across)),max(-b-1,min(b+1,v-2*deep)));
                if(before==0&&two==y-1)f.put(u,y,v,RoofTile.lay(f.roof,up,RoofTile.Profile.HIGH));
                else if(before==1&&rise==0)f.put(u,y,v,RoofTile.lay(f.roof,up,RoofTile.Profile.LOW));
                else if(before>0)f.put(u,y,v,RoofTile.pitch(f.roof,up));
                else f.put(u,y,v,f.shingle);
            }else if(low<y)f.put(u,y,v,RoofTile.pitch(f.roof,up));
            else f.put(u,y,v,f.shingle);
        }
        switch(f.tradition){
            case RED -> stepWalls();
            case RIVER -> hoist();
            case FIR -> spire();
            case IRON -> furnace();
            case FROST -> longhouse();
            case BAY -> lookout();
            case MAPLE -> maple();
            case GRAIN -> loft();
            case SAND -> throw new AssertionError();
        }
    }

    private void stepWalls(){
        for(int u=-a;u<=a;u++){
            int y=height(u,b);
            int high=y+1+(y-e)%2;
            f.fill(u,y,b+1,u,high,b+1,BRICKS);
            f.put(u,high+1,b+1,BRICK_SLAB);
            if(y>e+3&&(u+variant)%3==0){
                f.fill(u,e+2,b+1,u,y-1,b+1,CALCITE);
                f.put(u,e+3,b+1,CHISELED_STONE_BRICKS);
            }
        }
        if(rich||variant==2){
            int x=down*(a-1);
            f.fill(x,e,-b+2,x+down,e+9,-b+3,BRICKS);
            f.fill(x,e+9,-b+2,x+down,e+9,-b+3,STONE_BRICK_SLAB);
            f.put(x,e+10,-b+2,FLOWER_POT);
        }
    }
    private void hoist(){
        int x=variant<2?0:down*2,y=height(x,b);
        f.fill(x-1,e+1,b,x+1,e+3,b,f.wood);
        f.upright(x-1,b+1,e+1,e+3);f.upright(x+1,b+1,e+1,e+3);
        f.put(x,e+2,b+1,f.grate);
        f.railV(x,y-1,b-1,b+2);
        f.put(x,y-2,b+2,CHAIN);f.light(x,y-3,b+2);
        if(!poor&&variant!=3){
            int pole=-down*(a-1);
            f.upright(pole,0,e+1,e+5);
            f.railU(pole,e+5,0,pole+down*3);
            f.put(pole+down*3,e+4,0,CHAIN);
        }
    }
    private void spire(){
        if(poor||!rich&&variant==4)return;
        int x=down*(a-2),z=variant%2==0?b-3:2-b;
        int y=e+(rich?9:6);
        for(int i=-2;i<=2;i++)for(int j=-2;j<=2;j++){
            int d=max(abs(i),abs(j));
            if(d<=1){
                f.fill(x+i,e+1,z+j,x+i,y,z+j,SMOOTH_QUARTZ);
                if(abs(i)+abs(j)==1)f.fill(x+i,y-2,z+j,x+i,y-1,z+j,CYAN_STAINED_GLASS);
            }
            int low=y+1+(2-d)*2;
            f.fill(x+i,low-1,z+j,x+i,low+1,z+j,f.shingle);
        }
        f.put(x,y+7,z,WAXED_CUT_COPPER);f.put(x,y+8,z,LIGHTNING_ROD);
    }
    private void furnace(){
        int count=poor?1:rich||h.use==SettlementPlan.Use.FORGE?3:2;
        for(int i=0;i<count;i++){
            int x=down*(a-1),z=2-b+i*4,y=e+7+i*2+variant%3;
            f.fill(x-1,e+1,z,x,y,z+1,BRICKS);
            for(int j=e+5;j<=y;j+=4)f.fill(x-1,j,z,x,j,z+1,POLISHED_BLACKSTONE_BRICKS);
            f.fill(x-1,y,z,x,y,z+1,f.trim);
            f.fill(x-1,y+1,z,x,y+1,z+1,DEEPSLATE_BRICK_WALL);
        }
    }
    private void longhouse(){
        for(int s:BOTH){
            int u=axial?0:s*(a+1),v=axial?s*(b+1):0;
            int y=height(u,v);
            for(int t:BOTH){
                int du=axial?t:0,dv=axial?0:t;
                f.upright(u+du,v+dv,y,y+2);
                f.put(u+2*du,y+2,v+2*dv,f.trim);
                f.put(u+2*du,y+3,v+2*dv,BONE_BLOCK);
            }
            f.put(u,y+1,v,f.post);
        }
        int y=height(0,0);
        f.fill(-1,y, -1,1,y+1,1,COBBLED_DEEPSLATE);
        f.fill(-1,y+2,-1,1,y+2,1,f.grate);
        f.fill(-1,y+3,-1,1,y+3,1,f.cap);
    }
    private void lookout(){
        if(poor)return;
        if(!rich&&variant%2==1)return;
        int x=down*(a-3),z=variant==0?2-b:b-3;
        int y=height(x,z)+1;
        f.fill(x-2,e+1,z-2,x+2,y,z+2,CALCITE);
        for(int i:BOTH)for(int j:BOTH)
            f.fill(x+i*2,y+1,z+j*2,x+i*2,y+4,z+j*2,QUARTZ_PILLAR);
        f.fill(x-3,y+4,z-3,x+3,y+4,z+3,WARPED_SLAB);
        f.fill(x-2,y+5,z-2,x+2,y+5,z+2,f.shingle);
        f.fill(x-1,y+6,z-1,x+1,y+6,z+1,f.cap);
        f.put(x,y+4,z,WARPED_PLANKS);f.put(x,y+3,z,CHAIN);f.light(x,y+2,z);
    }
    private void maple(){
        for(int s:BOTH)for(int t:BOTH){
            int x=s*(a+1),z=t*(b+1),y=height(x,z);
            f.upright(x,z,e,y+1);
            f.put(x+s,y+1,z,f.trim);
            f.put(x+s,y+1,z+t,f.trim);
            f.put(x+s,y+2,z+t,f.cap);
            f.put(x+s,y,z+t,CHAIN);f.light(x+s,y-1,z+t);
        }
        if(!rich)return;
        int y=height(0,0);
        for(int i=-3;i<=3;i++)for(int j=-3;j<=3;j++){
            int d=max(abs(i),abs(j));
            if(d<=2)f.fill(i,y-3,j,i,y+2,j,abs(i)+abs(j)==3?YELLOW_STAINED_GLASS:f.trim);
            f.put(i,y+5-d,j,f.shingle);f.put(i,y+6-d,j,f.cap);
        }
    }
    private void loft(){
        int x=down*(a-3);
        f.railU(x-2,e+1,b+1,x+2);
        f.fill(x-1,e+2,b,x+1,e+3,b,f.wood);
        f.put(x,e+2,b+1,HAY_BLOCK);
        f.put(x,e+3,b+1,flap(SPRUCE_TRAPDOOR,f.front));
        f.upright(x-1,b+1,e+2,e+3);f.upright(x+1,b+1,e+2,e+3);
        f.railU(x-1,e+4,b+1,x+1);
    }
    private void courtyard(){
        f.fill(-a-1,e+1,-b-1,a+1,e+1,b+1,SMOOTH_SANDSTONE);
        for(int s:BOTH){
            f.fill(-a,e+2,b*s,a,e+2,b*s,CUT_SANDSTONE);
            f.fill(a*s,e+2,-b,a*s,e+2,b,CUT_SANDSTONE);
            for(int i=-a;i<=a;i+=3)f.put(i,e+3,b*s,CHISELED_SANDSTONE);
        }
        int x=down*(a-2),z=2-b,top=e+(rich?11:poor?6:9);
        f.fill(x-1,e+2,z-1,x+1,top,z+1,CUT_SANDSTONE);
        for(int s:BOTH){
            f.fill(x+s,top-3,z,x+s,top-1,z,f.sideGrate);
            f.fill(x,top-3,z+s,x,top-1,z+s,f.grate);
        }
        f.fill(x-2,top,z-2,x+2,top,z+2,RED_SANDSTONE_SLAB);
        if(rich||variant==0){
            HouseDetails.dome(f,-down*2,e+2,1,rich?4:3);
        }else{
            int u=-down*(a-3);
            for(int i:BOTH)for(int j:BOTH)
                f.fill(u+i*2,e+2,2+j*2,u+i*2,e+4,2+j*2,JUNGLE_FENCE);
            for(int i=-2;i<=2;i++)
                f.fill(u+i,e+5,0,u+i,e+5,4,(i&1)==0?WHITE_WOOL:ORANGE_WOOL);
        }
    }
}
