package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static cn.crownatlas.Port.QUAY;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/**
 * Local construction trades. The two-block shoulders around the survey
 * line stay level, including the inside of every bend. The exposed crest,
 * the intertidal zone and the foundation vary independently.
 */
final class MoleWorks {
    private MoleWorks(){}
    static void arm(Port b,int side){
        for(int v=max(b.z1,MoleSection.FOOT);v<=b.z2;v++){
            var s=MoleSection.at(b.plan,side,v);
            if(v>s.end()+s.plinth()+5)break;
            for(int u=b.x1;u<=b.x2;u++){
                int x=u*side;
                if(x<22)continue;
                int edge=s.edge(x);
                if(edge>0){
                    if(s.batter(x,edge))strand(b,s,u,x,edge);
                    continue;
                }
                int d=min(s.leg(x),s.cross(x)),cap=s.cap(x);
                if(s.piles())trestle(b,s,u,x,d,cap,edge);
                else pave(b,s,u,x,d,cap,edge);
            }
        }
        if(b.variant==6&&side<0)MoleYard.saltWorks(b);
        if(b.variant==7)MoleYard.windlass(b,side);
        if(b.variant==8)MoleYard.redan(b,side);
    }
    private static void strand(Port b,MoleSection s,int u,int x,int e){
        int v=s.v(),id=b.variant,q=b.roll(u,13,v,19);
        boolean pale=id==0||id==2||id==6;
        int h=QUAY-e+(q<4?1:0);
        if(id==2){
            // The three wide treads slip into the water. No loose blocks.
            h=QUAY-(e+1)/2;
        }else if(id==6)h=QUAY-(e+1)/2-(q<3?1:0);
        else if(id==5&&s.side()<0&&x>s.spine())h+=max(0,3-e);
        else if(id==1&&s.side()<0)h++;
        if(h<=62&&q<8||x==76&&h<65&&q<7)return;
        b.pierStone(u,v,h);
        Block outer=id==2?(e%2==0?CUT_SANDSTONE:SMOOTH_SANDSTONE):
                pale?(q<5?DIORITE:q<9?CALCITE:POLISHED_DIORITE):
                (id==1||id==5)?(q<6?TUFF:q<12?COBBLED_DEEPSLATE:ANDESITE):
                q<4?MOSSY_COBBLESTONE:q<11?COBBLESTONE:TUFF;
        b.set(u,h,v,outer);
        if(id==2&&e%2==1&&h>63)b.set(u,h+1,v,SMOOTH_SANDSTONE_SLAB);
        if(!pale&&h>63&&q==10)b.set(u,h+1,v,COBBLESTONE_SLAB);
    }
    private static void trestle(Port b,MoleSection s,int u,int x,int d,int cap,int edge){
        int v=s.v();
        boolean twin=b.variant==7,head=cap<=s.plinth(),cross=s.cross(x)<s.leg(x);
        boolean pile=head?cap==s.plinth()&&((v-s.end())%3==0||(x-s.light())%3==0):
                (cross?x%4==0:v%5==0)&&(edge==0||d==0);
        Block log=twin?DARK_OAK_LOG:MANGROVE_LOG;
        if(pile){
            b.post(u,v,b.ground(u,v),QUAY,log);
            if(edge==0&&d>=2&&cap>s.plinth()){
                b.set(u,QUAY+1,v,log);
                b.set(u,QUAY+2,v,v%3==1?LANTERN:SPRUCE_SLAB);
            }
        }else{
            if(edge==0||d==0||head||(cross?x%4==0:v%5==0))
                b.set(u,QUAY-1,v,b.axis(log,cross));
            b.set(u,QUAY,v,edge==0?DARK_OAK_PLANKS:twin?SPRUCE_PLANKS:OAK_PLANKS);
        }
    }
    private static void pave(Port b,MoleSection s,int u,int x,int d,int cap,int edge){
        int v=s.v(),id=b.variant,q=b.roll(u,11,v,24);
        // Arched openings are made above the actual water surface. No
        // replacing the lake with air and no artificial blue walls.
        if(s.hole()<=3){
            if(s.hole()==3){
                b.set(u,65,v,id==0?SMOOTH_SANDSTONE:MUD_BRICKS);
                int centre=s.keystone();
                b.bracket(u,64,v,id==0?SMOOTH_SANDSTONE_STAIRS:MUD_BRICK_STAIRS,v<centre?b.in:b.out);
            }else if(s.hole()==2)b.bracket(u,65,v,id==0?SMOOTH_SANDSTONE_STAIRS:MUD_BRICK_STAIRS,
                    v<s.keystone()?b.in:b.out);
        }else{
            b.pierStone(u,v,QUAY);
            wall(b,s,u,x,q);
        }
        Block floor=switch(id){
            case 0 -> edge==0?POLISHED_DIORITE:q<4?CALCITE:SMOOTH_STONE;
            case 1 -> edge==0?POLISHED_DEEPSLATE:q<7?ANDESITE:STONE_BRICKS;
            case 2 -> edge==0||v%13==0?CUT_RED_SANDSTONE:q<3?SANDSTONE:SMOOTH_SANDSTONE;
            case 3 -> d<2?SPRUCE_PLANKS:PACKED_MUD;
            case 4 -> v%6==0||edge==0?STRIPPED_SPRUCE_LOG:q<6?TUFF:COBBLESTONE;
            case 5 -> edge==0?COBBLED_DEEPSLATE:q<6?ANDESITE:STONE;
            case 6 -> edge==0||q<4?CALCITE:POLISHED_DIORITE;
            case 7 -> edge==0||v%7==0?STRIPPED_DARK_OAK_LOG:q<5?COBBLESTONE:ANDESITE;
            case 8 -> d==2||edge==0?CUT_SANDSTONE:q<8?GRANITE:BRICKS;
            default -> throw new IllegalArgumentException();
        };
        b.set(u,QUAY,v,b.axis(floor,edge!=0));
        if(d<=2||cap<s.plinth()||v<=153)return;
        crest(b,s,u,x,d,cap,edge,q);
    }
    private static void wall(Port b,MoleSection s,int u,int x,int q){
        int v=s.v(),id=b.variant;
        switch(id){
            case 0,2,6 -> {
                b.set(u,64,v,id==6?DIORITE:id==0?POLISHED_DIORITE:CUT_SANDSTONE);
                b.set(u,65,v,id==2?SMOOTH_SANDSTONE:q<4?DIORITE:CALCITE);
            }
            case 1,5 -> b.post(u,v,64,65,q<6?TUFF:q<9?ANDESITE:COBBLED_DEEPSLATE);
            case 3 -> b.post(u,v,64,65,MUD_BRICKS);
            case 4 -> {
                int along=s.cross(x)<s.leg(x)?x:v;
                if(along%6==0)b.post(u,v,b.ground(u,v),65,SPRUCE_LOG);
                else{
                    b.set(u,63,v,b.axis(DARK_OAK_LOG,v>=s.end()-3));
                    b.set(u,65,v,b.axis(SPRUCE_LOG,v>=s.end()-3));
                }
            }
            case 8 -> {
                b.set(u,64,v,q<6?POLISHED_GRANITE:BRICKS);
                b.set(u,65,v,CUT_SANDSTONE);
            }
        }
    }
    private static void crest(Port b,MoleSection s,int u,int x,int d,int cap,int e,int q){
        int v=s.v();
        boolean outer=x>s.spine()||v>s.end()+1,head=cap<=s.plinth()+1;
        switch(b.variant){
            case 0 -> {
                if(e==0&&!head){
                    b.set(u,67,v,outer?SMOOTH_SANDSTONE:POLISHED_DIORITE_SLAB);
                    if(v<s.end()-9&&s.hole()==5&&outer){
                        b.set(u,68,v,CHISELED_SANDSTONE);
                        b.set(u,69,v,LANTERN);
                    }
                }
            }
            case 1,5 -> {
                if(s.side()>0){
                    if(e==0&&q<6&&!head)b.set(u,67,v,COBBLED_DEEPSLATE_SLAB);
                    return;
                }
                // High upwind edge. Keep the lee side open towards the
                // ships and the foot of the lighthouse clear all around.
                if(head||!outer&&e<0||b.variant==1&&abs(v-230)<=7&&abs(x-49)<=4)return;
                if(!outer){
                    b.set(u,67,v,q<7?POLISHED_ANDESITE_SLAB:TUFF);
                    return;
                }
                int swell=b.variant==1?2+max(0,2-abs(188-v)/8):
                        min(6,1+max(0,v-163)/13);
                int relief=b.variant==1?(q<3?1:0):b.roll(x/2,0,v/4,3)-1;
                int h=66+clamp(swell+relief-abs(e+1),0,d-1);
                b.post(u,v,67,h-1,q<10?COBBLED_DEEPSLATE:DEEPSLATE);
                if(h>66)b.set(u,h,v,q<5?ANDESITE:q<18?TUFF:COBBLED_DEEPSLATE);
                if(q<7)b.set(u,h+1,v,COBBLED_DEEPSLATE_SLAB);
            }
            case 2 -> {
                if(!outer||head||e!=0||v%12!=1||v>=s.end()-5)return;
                b.set(u,67,v,CUT_RED_SANDSTONE);
                b.set(u,68,v,LANTERN);
            }
            case 3 -> {
                if(e==0&&x<63&&!head&&v%17==10){
                    b.post(u,v,67,68,MANGROVE_LOG);
                    b.set(u,69,v,LANTERN);
                }
            }
            case 4 -> {
                if(e!=0||head)return;
                boolean along=s.cross(x)<s.leg(x);
                if((along?x:v)%6==0){
                    int h=q<5?70:q<13?69:68;
                    b.post(u,v,66,h-1,SPRUCE_LOG);
                    b.set(u,h,v,q<5?LANTERN:DARK_OAK_SLAB);
                }else b.set(u,67,v,b.axis(STRIPPED_SPRUCE_LOG,along));
            }
            case 6 -> {
                if(outer&&e==0&&!head){
                    b.set(u,67,v,QUARTZ_SLAB);
                    if(v%15==10&&v>s.end()-18)b.set(u,67,v,LANTERN);
                }
            }
            case 7 -> {
                if(!head&&e==0&&v>=181&&q<8)b.set(u,67,v,DARK_OAK_SLAB);
            }
            case 8 -> {
                if(e!=0||head)return;
                boolean pier=v%14<=2&&outer&&v<s.end()-8;
                b.post(u,v,67,pier?69:67,BRICKS);
                b.set(u,pier?70:68,v,pier?CUT_SANDSTONE:SMOOTH_SANDSTONE_SLAB);
                if(pier&&v%14==1)b.set(u,71,v,LANTERN);
            }
        }
    }
    private static int clamp(int value,int lo,int hi){return max(lo,min(hi,value));}
}
