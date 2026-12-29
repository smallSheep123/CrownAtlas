package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;
import static java.lang.Math.*;

/** Staircases and boardwalks use the same piecewise grades as the atlas.
 * Intermediate natural ground remains exposed between occupied terraces. */
final class PalaceApproach {
    static void paint(Palace p){
        var q=p.plan;
        for(int u=p.x1;u<=p.x2;u++)for(int v=p.v1;v<=p.v2;v++){
            if(q.inside(u,v)){
                boolean edge=u==q.left||u==q.right||v==q.front||v==q.back;
                Block paving=switch(q){
                    case SALT,AMBER -> (u+v)%17==0?ANDESITE:POLISHED_ANDESITE;
                    case SHIP,CLOTH -> floorMod(u,9)==0?p.frame:p.wood;
                    case STARS,CARAVAN,EXCHANGE,SIGNAL -> (abs(u)+abs(v))%13==0?p.stone:p.light;
                    case ASSAY,GARRISON -> floorMod(u,13)==0?p.light:POLISHED_DEEPSLATE;
                    case APIARY,SHEAF,REFUGE -> walks(q,u,v)?PACKED_MUD:GRASS_BLOCK;
                    default -> (u%10==0||v%10==0)?POLISHED_ANDESITE:POLISHED_DIORITE;
                };
                if(edge)p.post(u,v,-q.rise-19,-1,p.stone);
                p.set(u,0,v,edge?p.frame:paving);
                continue;
            }
            if(v<q.front&&access(p,u,v))continue;
            int dx=max(0,max(q.left-u,u-q.right)),dv=max(0,max(q.front-v,v-q.back));
            int reach=switch(q){
                case GARRISON,ASSAY -> 4+max(0,7-min(abs(q.left-u),abs(q.right-u))-abs(v-q.front));
                case STARS,LIBRARY -> 4+max(0,8-abs(u+11)/3);
                case ABBEY,REFUGE -> 3+max(0,8-abs(v-92)/3);
                case CLOTH,SHIP -> 2;
                default -> 3;
            };
            int band=min(min(u+66,63-u),min(135-v,reach-dx-dv));
            if(band<0)continue;
            int ground=p.ground(u,v);
            int h=band<2&&ground<-6?max(-13,ground/2):0;
            p.grade(u,v,h,band==0?p.frame:p.stone);
            if(h-ground>5){
                if(floorMod(u+v,8)<2)p.post(u,v,ground+1,h-1,p.wall);
                if(band==0&&q.rise>10){
                    p.set(u,h+1,v,p.stone);
                    if(floorMod(u+v,4)<2)p.set(u,h+2,v,p.light);
                }
            }
        }
    }
    private static boolean walks(PalacePlan q,int u,int v){
        var a=q.door;
        for(var b:q.audience){
            if(near(u,v,a,b))return true;
            a=b;
        }
        a=q.side[0];
        for(var b:q.side){
            if(near(u,v,a,b))return true;
            a=b;
        }
        return false;
    }
    private static boolean near(int u,int v,RoyalPlan.Stop a,RoyalPlan.Stop b){
        return u>=min(a.u(),b.u())-3&&u<=max(a.u(),b.u())+3&&v>=min(a.v(),b.v())-3&&v<=max(a.v(),b.v())+3;
    }
    private static boolean access(Palace p,int u,int v){
        var q=p.plan;
        int best=99,leg=0,pos=0;
        for(int k=0;k<q.approach.length-1;k++){
            var a=q.approach[k];var b=q.approach[k+1];
            int du=Integer.signum(b.u()-a.u()),dv=Integer.signum(b.v()-a.v());
            int length=abs(a.u()-b.u())+abs(a.v()-b.v());
            int t=min(length,max(0,du*(u-a.u())+dv*(v-a.v())));
            int delta=max(abs(u-a.u()-t*du),abs(v-a.v()-t*dv));
            if(delta<best){best=delta;leg=k;pos=t;}
        }
        int w=q.width();
        if(best>w+1)return false;
        var a=q.approach[leg];var b=q.approach[leg+1];
        int h=q.offsetY(leg,pos)-q.rise;
        boolean timber=q==PalacePlan.SHIP||q==PalacePlan.CLOTH;
        boolean sand=q==PalacePlan.CARAVAN||q==PalacePlan.STARS||q==PalacePlan.EXCHANGE||q==PalacePlan.SIGNAL;
        Block deck=timber?p.wood:sand?p.light:q==PalacePlan.SHEAF?PACKED_MUD:p.stone;
        int ground=p.ground(u,v);
        if(timber&&ground<h-2&&best<=w&&pos%6!=0){
            p.set(u,h-1,v,p.frame);p.set(u,h,v,deck);
        }else p.grade(u,v,h,best==w?p.frame:best==w+1?p.stone:deck);
        if(best==w+1){
            if(h-ground>=3||timber||q.rise>=12)p.set(u,h+1,v,timber?SPRUCE_FENCE:p.stone);
            if(pos%11==5){
                p.post(u,v,h+1,h+3,p.frame);
                p.set(u,h+4,v,p.light);p.set(u,h+5,v,LANTERN);
            }
        }else if(q.offsetY(leg,pos+1)>q.offsetY(leg,pos)){
            Direction face=b.v()>a.v()?Direction.NORTH:b.u()>a.u()?Direction.EAST:Direction.WEST;
            p.set(u,h+1,v,p.stair.defaultBlockState().setValue(HORIZONTAL_FACING,face));
        }
        return true;
    }
}
