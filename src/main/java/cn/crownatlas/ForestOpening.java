package cn.crownatlas;

import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS;
import static cn.crownatlas.Coppice.*;
import static cn.crownatlas.Relief.*;
import static cn.crownatlas.Routes.*;
import static java.lang.Math.*;

/** Active woodlots alternate with unmanaged glades. The edge is perceptible
 * from the road, but neither the shoulder nor the travel lane is decorated. */
final class ForestOpening {
    private static final int[] BOTH={-1,1};
    private ForestOpening(){}
    static boolean leaveOpen(List<Coppice> sites,int x,int z){
        for(int i=0;i<sites.size();i++)if(sites.get(i).release(x,z))return true;
        return false;
    }
    static void paint(Painter p,List<Coppice> sites){
        for(int k=0;k<sites.size();k++){
            var g=sites.get(k);
            if(!p.intersects(g.x()-32,g.z()-32,g.x()+32,g.z()+32))continue;
            if(g.oak()&&p.intersects(g.oakX()-6,g.oakZ()-6,g.oakX()+6,g.oakZ()+6))
                RoadOak.paint(p,g.oakX(),p.ground(g.oakX(),g.oakZ()),g.oakZ(),g.axis(),g.seed());
            for(int i=0;i<256;i++){
                int x=p.x0+(i&15),z=p.z0+(i>>4);
                var c=p.cells[i];
                if(c.reserved()||c.span()||c.spur()||c.quay()||c.water()||c.route()<0||
                        c.dist()<WIDTH[c.route()]+2.5||c.y()<70)continue;
                double u=g.u(x,z),v=g.v(x,z);
                if(u<4||u>27||abs(v)>g.radius()+2)continue;
                double inside=g.inside(u,v);
                if(inside<-.23)continue;
                fringe(p,g,x,c.y(),z,u,v,inside);
            }
            if(g.kind()==LOGS){
                stump(p,g,10,-10,false);
                stump(p,g,16,9,true);
                if(g.radius()>17)stump(p,g,19,-7,false);
            }
            if(!p.intersects(g.px()-3,g.pz()-3,g.px()+3,g.pz()+3))continue;
            switch(g.kind()){
                case LOGS -> logs(p,g);
                case RIDGE -> ridge(p,g);
                case SNAG -> snag(p,g);
                case MEADOW -> shrub(p,g,g.px(),g.pz());
            }
        }
    }
    private static boolean light(Block b){
        return b==AIR||b==GRASS||b==FERN||b==RED_MUSHROOM||b==POPPY||b==LILY_OF_THE_VALLEY||
                b==CORNFLOWER||b==OXEYE_DAISY;
    }
    private static void fringe(Painter p,Coppice g,int x,int y,int z,double u,double v,double inside){
        if(!light(p.localState(x,y+1,z).getBlock()))return;
        Block below=p.localState(x,y,z).getBlock();
        if(below!=GRASS_BLOCK&&below!=PODZOL&&below!=DIRT&&below!=COARSE_DIRT)return;
        int k=hash(g.seed(),x,z)%100;
        double bloom=noise(177,x,z,4),scatter=noise(331,x,z,6);
        // A fan of compressed earth from the road to a single wood stack.
        if(g.kind()==LOGS&&u<20){
            double rut=abs(v-g.v(g.px(),g.pz())*.075*u-2*scatter)+.52*abs(u-11);
            if(rut<5.5+bloom*2){
                Block wear=rut<2&&k<11?GRAVEL:bloom<-.23?ROOTED_DIRT:COARSE_DIRT;
                p.set(x,y,z,wear);p.set(x,y+1,z,AIR);return;
            }
        }
        if(inside<.33&&scatter>.15&&k<70&&u>8&&max(abs(g.px()-x),abs(g.pz()-z))>=4){
            // A ragged fringe of hazel and low juniper. Each column reaches
            // the ground, including at the lip of a steep-sided clearing.
            BlockState brush=Woodland.leaves(g.kind()==RIDGE?SPRUCE_LEAVES:OAK_LEAVES);
            int cap=scatter+bloom*.51>.59?2:1;
            p.box(x,y+1,z,x,y+cap,z,brush);return;
        }
        if(inside<.13||below!=GRASS_BLOCK&&below!=PODZOL)return;
        if(g.kind()==MEADOW&&bloom>.2&&k<36){
            p.set(x,y+1,z,k<14?OXEYE_DAISY:k<21?CORNFLOWER:GRASS);
        }else if(g.kind()==RIDGE&&scatter>.35&&k<12){
            p.set(x,y+1,z,k<4?COBBLESTONE_SLAB:FERN);
        }else if(bloom<-.11&&k<42)p.set(x,y+1,z,FERN);
    }
    private static void stump(Painter p,Coppice g,int u,int v,boolean tall){
        int x=g.east(u,v),z=g.south(u,v);
        if(!p.intersects(x,z,x,z))return;
        var c=p.cell(x,z);
        if(c.water()||c.spur()||c.quay()||c.span()||c.reserved()||c.route()<0||c.dist()<=WIDTH[c.route()]+3)return;
        int y=c.y();
        p.box(x,y,z,x,y+(tall?2:1),z,tall?OAK_LOG:SPRUCE_LOG);
    }
    private static int x(Coppice g,int i,int j){return g.px()+DX[g.axis()]*i-DZ[g.axis()]*j;}
    private static int z(Coppice g,int i,int j){return g.pz()+DZ[g.axis()]*i+DX[g.axis()]*j;}
    private static BlockState timber(Coppice g,Block log){
        return log.defaultBlockState().setValue(AXIS,DX[g.axis()]==0?Direction.Axis.X:Direction.Axis.Z);
    }
    private static void logs(Painter p,Coppice g){
        int top=0;
        for(int i=-1;i<=1;i++)for(int j=-2;j<=2;j++)top=max(top,p.ground(x(g,i,j),z(g,i,j)));
        for(int i=-1;i<=1;i++)for(int j=-2;j<=2;j++){
            int a=x(g,i,j),b=z(g,i,j);
            if(!p.intersects(a,b,a,b))continue;
            int y=p.ground(a,b);
            p.box(a,y,b,a,top,b,COARSE_DIRT);
            boolean peeled=(g.seed()&1)==0?i<0:i!=0;
            p.set(a,top+1,b,timber(g,peeled?STRIPPED_OAK_LOG:SPRUCE_LOG));
            if(i==0||i==1&&abs(j)<2)p.set(a,top+2,b,timber(g,peeled?SPRUCE_LOG:STRIPPED_SPRUCE_LOG));
        }
        for(int i:BOTH)for(int j:BOTH){
            int a=x(g,2*i,j),b=z(g,2*i,j);
            if(p.intersects(a,b,a,b)&&p.ground(a,b)<=top)p.box(a,p.ground(a,b),b,a,top+1,b,DARK_OAK_LOG);
        }
    }
    private static void ridge(Painter p,Coppice g){
        for(int i=-2;i<=2;i++)for(int j=-3;j<=3;j++){
            int a=x(g,i,j),b=z(g,i,j);
            if(!p.intersects(a,b,a,b))continue;
            int rock=hash(299,a,b)%19;
            double r=hypot(i-.27*j,j*.60);
            if(r>2.25||(r>1.85&&rock<6))continue;
            int y=p.ground(a,b),h=(int)floor(3.7-r*1.6+rock*.034);
            p.box(a,y,b,a,y+h,b,rock<6?TUFF:ANDESITE);
            if(rock<9)p.set(a,y+h+1,b,rock<4?MOSSY_COBBLESTONE_SLAB:ANDESITE_SLAB);
        }
    }
    private static void snag(Painter p,Coppice g){
        // A windthrow rests on stone and soil. Anchor the trunk before
        // placing its short stripped section and the upturned root.
        int top=0;
        for(int j=-2;j<=2;j++)top=max(top,p.ground(x(g,0,j),z(g,0,j)));
        for(int j=-2;j<=2;j++){
            int a=x(g,0,j),b=z(g,0,j);
            if(!p.intersects(a,b,a,b))continue;
            int y=p.ground(a,b);
            p.box(a,y,b,a,top,b,j==-2?ROOTED_DIRT:MOSS_BLOCK);
            p.set(a,top+1,b,timber(g,j==1?STRIPPED_BIRCH_LOG:BIRCH_LOG));
            if(j==-2)p.set(a,top+2,b,MANGROVE_ROOTS);
            if(j==0)p.set(a,top+2,b,MOSS_CARPET);
        }
        int a=x(g,1,-2),b=z(g,1,-2);
        if(p.intersects(a,b,a,b)){
            p.box(a,p.ground(a,b),b,a,top+1,b,ROOTED_DIRT);
            p.set(a,top+2,b,MANGROVE_ROOTS);
        }
    }
    private static void shrub(Painter p,Coppice g,int x,int z){
        int y=p.ground(x,z);
        p.box(x,y,z,x,y+2,z,OAK_LOG);
        var leaf=Woodland.leaves(AZALEA_LEAVES);
        for(int a=-2;a<=2;a++)for(int b=-2;b<=2;b++){
            if(a*a+b*b>5||!p.intersects(x+a,z+b,x+a,z+b))continue;
            int floor=p.ground(x+a,z+b),r=a*a+b*b;
            for(int h=max(y+2,floor+1);h<=y+(r<=1?4:3);h++){
                if(a==0&&b==0&&h==y+2)continue;
                p.set(x+a,h,z+b,leaf);
            }
        }
    }
}
