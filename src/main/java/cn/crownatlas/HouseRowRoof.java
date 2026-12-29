package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static cn.crownatlas.HouseFrame.*;
import static cn.crownatlas.HouseHall.BOTH;
import static net.minecraft.world.level.block.Blocks.*;
import static java.lang.Math.*;

/** A continuous roof along the street, interrupted by individual projecting
 * gables, cooling towers, loading lofts and flues. All dimensions are local.
 * No fascia, awning or lantern may project beyond the second porch file. */
final class HouseRowRoof {
    private HouseRowRoof(){}
    static boolean balcony(HouseRow r){
        return r.top>=10&&switch(r.f.tradition){
            case RIVER,BAY,MAPLE->true;
            case RED,FIR,SAND->r.variant%2==0;
            default->false;
        };
    }
    private static int lift(HouseRow r,int i){
        return switch(r.f.tradition){
            case FIR->i+max(0,i-2);
            case IRON->(2*i+1)/3;
            case BAY,RIVER->(i+1)/2;
            case SAND->0;
            case MAPLE->i<=3?(i+1)/2:i-1;
            case FROST->i+i/3;
            case RED,GRAIN->i;
        };
    }
    private static int height(HouseRow r,int v){
        return r.attic+1+lift(r,min(r.b+1-v,v-r.back+1));
    }
    static void paint(HouseRow r){
        HouseFrame f=r.f;
        int b=r.b,lo=-r.half,hi=r.half-(r.last?0:1);
        int ridge=floorDiv(b+r.back,2);
        boolean flat=f.tradition==Tradition.SAND;
        for(int v=r.back-1;v<=b+1;v++){
            int y=height(r,v);
            int x=min(b+1-v,v-r.back+1);
            int dy=lift(r,x)-lift(r,max(0,x-1));
            if(dy>1)f.fill(lo,y-dy,v,hi,y-1,v,r.roof.full());
            if(x==0)f.railU(lo,y-1,v,hi);
            else if(!flat)f.fill(lo,y-1,v,hi,y-1,v,r.roof.full());
            if(flat||x==0)f.fill(lo,y,v,hi,y,v,r.roof.full());
            else{
                var up=f.face(v>ridge?-1:1);
                int prior=lift(r,max(0,x-1))-lift(r,max(0,x-2));
                int next=lift(r,x+1)-lift(r,x);
                if(dy==2)f.fill(lo,y-1,v,hi,y-1,v,RoofTile.lay(r.roof.stairs(),up,RoofTile.Profile.TOE));
                var form=dy==2?RoofTile.Profile.TIP:dy==0&&prior==1?RoofTile.Profile.HIGH:
                        dy==1&&next==0?RoofTile.Profile.LOW:RoofTile.Profile.PITCH;
                f.fill(lo,y,v,hi,y,v,dy==0&&prior!=1?r.roof.full().defaultBlockState():RoofTile.lay(r.roof.stairs(),up,form));
            }
            if(!flat&&v==ridge){
                f.fill(lo,y,v,hi,y,v,f.trim);
                f.fill(lo,y+1,v,hi,y+1,v,r.roof.slab());
            }
            // Party wall continues to the underside of the tiles and caps
            // the gable of the end house. The next plot owns its other side.
            if(y>r.attic+1&&v>=r.back&&v<=b){
                f.fill(lo,r.attic+1,v,lo,y-1,v,r.first?r.wall:r.base);
                if(r.last)f.fill(hi,r.attic+1,v,hi,y-1,v,r.wall);
            }
        }
        switch(f.tradition){
            case RED->crossGable(r,r.variant==0?3:4,true);
            case FIR->{
                if(r.first||r.last||r.variant%2==0)crossGable(r,3,false);
                if(!r.poor&&r.variant%3==0)spire(r,ridge);
            }
            case RIVER->{
                if(r.variant!=3||r.shop)crossGable(r,3,false);
                if(r.shop||r.variant<2)crane(r);
            }
            case FROST->{
                for(int s:BOTH)if(s<0?r.first:r.last){
                    int u=s*r.half,y=height(r,ridge);
                    f.upright(u,ridge,y,y+2);
                    for(int t:BOTH){
                        f.put(u,y+2,ridge+t,f.along);f.put(u,y+2,ridge+2*t,f.post);
                        f.put(u,y+3,ridge+2*t,BONE_BLOCK);
                    }
                }
            }
            case SAND->roofCourt(r);
            case BAY->{if(r.first||r.variant%3==1)loggia(r,ridge);}
            case IRON->{if(r.shop||r.variant%3==0)crossGable(r,3,false);}
            case MAPLE->{
                if(r.first||r.last)crossGable(r,3,false);
                for(int y=5;y<=r.top;y+=5){
                    f.fill(lo,y,b+1,hi,y,b+1,r.roof.full());
                    f.fill(lo,y-1,b+1,hi,y-1,b+1,f.trim);
                    f.fill(lo,y-1,b+2,hi,y-1,b+2,stair(r.roof.stairs(),f.face(-1),false));
                    for(int k:BOTH)if(k<0?r.first:r.last){
                        int x=k*r.half;f.put(x,y,b+2,f.trim);f.put(x,y+1,b+2,r.roof.slab());
                    }
                }
            }
            case GRAIN->{if(r.shop||r.variant%2==0)crossGable(r,4,false);}
        }
        if(!flat&&(f.tradition==Tradition.IRON||f.tradition==Tradition.FROST||
            r.shop||r.variant%2==0))flue(r);
        front(r);
    }
    private static void crossGable(HouseRow r,int w,boolean stepped){
        HouseFrame f=r.f;
        int b=r.b;
        boolean tall=f.tradition==Tradition.FIR;
        for(int u=-w;u<=w;u++){
            int pitch=w-abs(u);
            int y=r.attic+2+pitch+(tall?pitch:0);
            for(int v=b+1;v>=b-3;v--){
                int deck=height(r,v);
                if(deck>=y)break;
                if(v==b)f.fill(u,deck,v,u,y-1,v,abs(u)==w||u==0?f.beams:r.wall);
                else f.fill(u,deck,v,u,y-1,v,v>b?f.trim:r.roof.full());
                if(tall&&u!=0&&pitch>0&&y-deck>=2){
                    f.put(u,y-1,v,RoofTile.lay(r.roof.stairs(),f.edge(-u),RoofTile.Profile.TOE));
                    f.put(u,y,v,RoofTile.lay(r.roof.stairs(),f.edge(-u),RoofTile.Profile.TIP));
                }else f.put(u,y,v,u==0?f.trim.defaultBlockState():RoofTile.pitch(r.roof.stairs(),f.edge(-u)));
            }
            if(abs(u)==1)f.put(u,r.attic+3,b+1,f.pane);
            if(stepped){
                int cap=y+1+(pitch&1);
                f.fill(u,y,b+1,u,cap,b+1,BRICKS);
                f.put(u,cap+1,b+1,BRICK_SLAB);
                if(abs(u)==2)f.put(u,r.attic+2,b+1,CALCITE);
            }
        }
        if(tall)f.put(0,r.attic+9,b+1,LIGHTNING_ROD);
        if(f.tradition==Tradition.GRAIN){
            f.railU(-1,r.attic+1,b+2,1);
            f.put(0,r.attic+2,b+2,HAY_BLOCK);
        }
    }
    private static void crane(HouseRow r){
        var f=r.f;
        int y=r.attic+4;
        f.railV(0,y,r.b-1,r.b+2);
        f.put(0,y-1,r.b+2,CHAIN);
        f.light(0,y-2,r.b+2);
    }
    private static void flue(HouseRow r){
        HouseFrame f=r.f;
        int x=2-r.half,v=r.back+2;
        boolean iron=f.tradition==Tradition.IRON;
        int y=height(r,v)+(iron?6+r.variant:3);
        f.fill(x,r.attic+1,v,x+(iron?1:0),y,v,iron?POLISHED_BLACKSTONE_BRICKS:BRICKS);
        f.fill(x,y-1,v,x+(iron?1:0),y-1,v,r.base);
        f.put(x,y+1,v,BRICK_WALL);
        if(iron)f.put(x+1,y+1,v,BRICK_WALL);
    }
    private static void spire(HouseRow r,int v){
        var f=r.f;
        int y=height(r,v);
        f.fill(-1,y-2,v-1,1,y+2,v+1,SMOOTH_QUARTZ);
        for(int s:BOTH)f.put(0,y+1,v+s,CYAN_STAINED_GLASS);
        f.fill(-1,y+3,v-1,1,y+3,v+1,r.roof.full());
        f.fill(0,y+4,v,0,y+5,v,r.roof.full());f.put(0,y+6,v,LIGHTNING_ROD);
    }
    private static void loggia(HouseRow r,int v){
        var f=r.f;
        int y=height(r,v)+1;
        f.fill(-2,y-2,v-2,2,y,v+2,CALCITE);
        for(int s:BOTH)for(int t:BOTH)f.fill(2*s,y+1,v+t*2,2*s,y+3,v+t*2,QUARTZ_PILLAR);
        f.fill(-3,y+4,v-3,3,y+4,v+3,WARPED_PLANKS);
        f.fill(-2,y+5,v-2,2,y+5,v+2,r.roof.full());
        f.fill(-1,y+6,v-1,1,y+6,v+1,r.roof.slab());
        f.light(0,y+3,v);
    }
    private static void roofCourt(HouseRow r){
        HouseFrame f=r.f;
        int y=r.attic+2;
        for(int v:new int[]{r.back,r.b}){
            f.fill(-r.half,y,v,r.last?r.half:r.half-1,y,v,CUT_SANDSTONE);
            for(int u=-3;u<=3;u+=3)f.put(u,y+1,v,CHISELED_SANDSTONE);
        }
        f.fill(-r.half,y,r.back,-r.half,y,r.b,CUT_SANDSTONE);
        if(r.last)f.fill(r.half,y,r.back,r.half,y,r.b,CUT_SANDSTONE);
        if(r.first||r.variant%3==0){
            int x=1,v=r.back+2,h=y+4+r.variant%3;
            f.fill(x-1,y,v-1,x+1,h,v+1,CUT_SANDSTONE);
            for(int s:BOTH){
                f.fill(x+s,h-2,v,x+s,h-1,v,f.sideGrate);
                f.fill(x,h-2,v+s,x,h-1,v+s,f.grate);
            }
            f.fill(x-2,h+1,v-2,x+2,h+1,v+2,SMOOTH_RED_SANDSTONE_SLAB);
        }else{
            for(int s:BOTH)for(int t:BOTH)f.fill(2*s,y,2*t,2*s,y+2,2*t,JUNGLE_FENCE);
            for(int u=-2;u<=2;u++)f.fill(u,y+3,-2,u,y+3,2,u%2==0?ORANGE_WOOL:WHITE_WOOL);
            f.put(-1,y,1,BARREL);f.put(-1,y+1,1,FLOWER_POT);
        }
    }

    private static void front(HouseRow r){
        HouseFrame f=r.f;
        int x=r.half-1,b=r.b;
        boolean balcony=balcony(r);
        boolean shades=r.shop||f.tradition==Tradition.SAND||r.variant==0;
        boolean regional=f.tradition==Tradition.BAY||f.tradition==Tradition.FIR;
        boolean columns=!regional&&(balcony||shades||f.tradition==Tradition.RED);
        for(int s:BOTH){
            int u=x*s;
            if(columns){
                f.fill(u,1,b+2,u,4,b+2,r.post);
                f.railV(u,4,b,b+2);
                f.put(u-s,3,b+2,stair(f.stairs,f.edge(s),true));
            }
            // Small outdoor display and a separate resting place. The middle
            // three files remain free for players, even under lowered blinds.
            if(s<0&&r.shop){
                ShopBoard.stall(r,x,b+1);
            }else{
                f.put(u-s,1,b+1,stair(f.stairs,f.face(-1),false));
                f.put(u,1,b+1,r.base);
                f.put(u,2,b+1,s<0?POTTED_FERN:r.variant<3?POTTED_POPPY:FLOWER_POT);
            }
            if(!regional&&(r.top==15||r.top==10&&!balcony)){
                int y=r.top-3;
                f.fill(u,y,b+1,u,y+1,b+1,flap(HouseDetails.shutter(f),f.front));
                f.fill(u-s*2,y-1,b+1,u-s,y-1,b+1,top(f.slab));
            }
        }
        if(columns)f.railU(-x,4,b+2,x);
        f.railU(-2,4,b+1,2);
        if(regional)HouseRowPorch.paint(r,balcony);
        else if(balcony){
            f.fill(-x,5,b+1,x,5,b+2,f.wood);
            f.fill(1-x,6,b+2,x-1,6,b+2,rail(SPRUCE_FENCE,f.side));
            for(int s:BOTH){
                f.put(s*x,6,b+1,rail(SPRUCE_FENCE,f.front));
                f.put(s*x,6,b+2,f.branch(SPRUCE_FENCE,-s,-1));
            }
            if(r.variant%2==0){
                f.put(-x,6,b+1,f.trim);f.put(-x,7,b+1,POTTED_RED_TULIP);
            }
        }else if(shades){
            for(int u=-x;u<=x;u++){
                Block colour=floorMod(u+r.variant,3)==1?WHITE_WOOL:Civic.colour(f.tradition);
                f.put(u,4,b+1,colour);f.put(u,4,b+2,colour);
                // The three central files need headroom for visitors
                // crossing from a higher street onto the lower landing.
                if(u!=0&&u%2==0&&abs(u)<x)f.put(u,3,b+2,colour);
            }
        }else if(!columns){
            f.fill(-2,4,b+2,2,4,b+2,stair(r.roof.stairs(),f.face(-1),false));
            for(int s:BOTH)f.put(2*s,3,b+1,stair(f.stairs,f.edge(s),true));
        }
        // At an uphill door a player still stands on the half-step as
        // their head enters the porch. Hang the lamp on the next bracket.
        f.light(f.grade(-1,b+3)>0?-2:-1,3,b+1);
        if(r.shop)ShopBoard.hang(f,r.plot.use(),2,b+2);
    }
}
