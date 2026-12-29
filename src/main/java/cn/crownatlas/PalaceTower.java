package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;
import static java.lang.Math.*;

/** Working towers have an open ground entrance at local -v, and a ladder
 * on the inside rear wall. Set both ladder wall and platforms before lights. */
final class PalaceTower {
    enum Top { SPIRE, LIGHT, BATTERY, MILL, DIAL, FLUE }
    static void at(Palace p,int a,int b,int r,int h,Top type){
        int range=type==Top.MILL?18:r+2;
        if(!p.hit(a-range,b-range,a+range,b+range))return;
        boolean parapet=type==Top.BATTERY, chimney=type==Top.FLUE;
        int pitch=switch(type){
            case MILL -> 9;case LIGHT,DIAL -> 7;
            case SPIRE -> r*3+4;default -> 0;
        };
        for(int u=max(a-r-1,p.x1);u<=min(a+r+1,p.x2);u++)
            for(int v=max(b-r-1,p.v1);v<=min(b+r+1,p.v2);v++){
                int x=abs(u-a),z=abs(v-b),d=max(max(x,z),x+z-r/2);
                if(d>r+1)continue;
                if(d<=r){
                    p.grade(u,v,0,p.stone);
                    if(d==r){
                        Block block=chimney?BRICKS:x+z==r+r/2?p.frame:p.wall;
                        p.post(u,v,1,h-1,block);
                        p.post(u,v,1,3,p.stone);
                        if(!chimney){
                            for(int y=3;y<h-5;y+=8){
                                if(min(x,z)==1)p.post(u,v,y+1,y+4,p.window);
                                p.set(u,y+5,v,p.frame);
                            }
                            if(v==b-r&&x<=1)p.post(u,v,1,5,AIR);
                            if(type==Top.LIGHT){
                                p.post(u,v,h-6,h-2,min(x,z)<r/2?p.window:p.frame);
                            }
                        }
                    }
                    if(!chimney){
                        for(int y=8;y<=h-5;y+=8)p.set(u,y,v,p.wood);
                        p.set(u,h,v,p.stone);
                    }
                }
                if(d>=r){
                    p.post(u,v,h-2,h,p.frame);
                    if(parapet||chimney){
                        p.post(u,v,h+1,h+(chimney?2:floorMod(u+v,4)<2?3:1),p.stone);
                    }
                }
                if(pitch>0){
                    int k=(r+1-d)*pitch/(r+1),end=min(pitch,(r+2-d)*pitch/(r+1));
                    p.post(u,v,h+4+k,h+4+end,d==r+1?p.edge:min(x,z)==0?p.frame:p.roof);
                }
            }
        if(chimney)return;
        for(int y=1;y<=(parapet?h:h-1);y++){
            p.set(a,y,b+r,p.frame);
            p.set(a,y,b+r-1,LADDER.defaultBlockState().setValue(HORIZONTAL_FACING,Direction.SOUTH));
        }
        for(int y=0;y<h-4;y+=8){
            p.set(a-r+2,y+1,b,p.wood);p.set(a-r+2,y+2,b,LANTERN);
        }
        if(pitch>0){
            for(int s:Palace.BOTH)for(int t:Palace.BOTH)p.post(a+s*r,b+t*(r/2),h+1,h+4+pitch/(r+1),p.frame);
            p.flag(a,b,h+pitch+4,5);
        }else p.flag(a,b,h+1,5);
        if(type==Top.LIGHT){
            p.post(a,b,h-6,h-1,SHROOMLIGHT);
            for(int s:Palace.BOTH)p.post(a+s,b,h-6,h-2,GLOWSTONE);
        }
        if(type==Top.DIAL){
            for(int x=-4;x<=4;x++)for(int d=-4;d<=4;d++)if(x*x+d*d<=16){
                Block face=x*x+d*d>=10?p.frame:(x==0&&d>=0||d==0&&x>0)?p.metal:p.light;
                p.set(a+x,h-7+d,b-r-1,face);
            }
        }
        if(type==Top.MILL){
            int v=b-r-2,k=h-5;
            p.box(a-1,k-1,v-1,a+1,k+1,b-r,p.frame);
            for(int s:Palace.BOTH){
                for(int j=1;j<=13;j++){
                    p.set(a+j*s,k,v,p.frame);p.set(a,k+j*s,v,p.frame);
                    if(j>=4)for(int w=1;w<=3;w++){
                        p.set(a+j*s,k+w*s,v,WHITE_WOOL);p.set(a-w*s,k+j*s,v,WHITE_WOOL);
                    }
                }
            }
        }
    }
}
