package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;
import static cn.crownatlas.Routes.DX;
import static cn.crownatlas.Routes.DZ;
import static java.lang.Math.*;

/** Street thresholds stand on the two verges. Local x spans the road and
 * z points into town. The top of the road, including slopes, is surveyed
 * before hanging anything over it. No column touches public paving. */
record StreetSpan(int x,int z,int turn,int radius,int key) {
    static StreetSpan find(SettlementPlan plan,int direction){
        var grid=plan.streets;
        var city=grid.city;
        int seed=SettlementPlan.mix(plan.seed,direction,81);
        int first=min(75+seed%24,city.radius[direction]-26);
        int dx=DX[direction],dz=DZ[direction];
        for(int i=0;i<2*city.radius[direction];i++){
            int at=first+(i%2==0?i/2:-(i+1)/2);
            if(at<36||at>city.radius[direction]-24)continue;
            int delta=grid.offset(direction,at);
            int u=dx*at-dz*delta,v=dz*at+dx*delta;
            // A three-block-deep eave must clear even the last stall.
            if(plan.forum.tile(u,v)<=0||plan.forum.tile(u+dx,v+dz)<=0||plan.forum.tile(u-dx,v-dz)<=0)continue;
            for(int r=6;r<=8;r++){
                boolean open=true;
                for(int j=-1;j<=1&&open;j++){
                    for(int b=-r;b<=r;b++){
                        int a=u+dx*j-dz*b,c=v+dz*j+dx*b;
                        if(abs(b)<r&&grid.street(a,c)==3)continue;
                        if(!StreetFurniture.vacant(plan,a,c)){open=false;break;}
                    }
                }
                if(open)return new StreetSpan(plan.t.x()+u,plan.t.z()+v,(direction+1)&3,r,seed);
            }
        }
        return null;
    }
    boolean near(int px,int pz,int margin){
        return abs(x-px)<=((turn&1)==0?radius:1)+margin+1&&
               abs(z-pz)<=((turn&1)!=0?radius:1)+margin+1;
    }
    void paint(Painter p,Tradition style){
        int r=radius;
        if(!p.intersects(x-r,z-r,x+r,z+r))return;
        var s=new RelicSite(p,x,z,turn,key);
        if(s.x1>r||s.x2<-r||s.z1>1||s.z2<-1)return;
        int crown=0;
        for(int i=-r;i<=r;i++)crown=max(crown,s.ground(i,0));
        int h=crown+10+(key&1);
        Block post=switch(style){
            case SAND->CUT_SANDSTONE;
            case FIR->QUARTZ_PILLAR;
            case RED->BRICKS;
            case IRON->POLISHED_BLACKSTONE_BRICKS;
            case MAPLE->STRIPPED_MANGROVE_LOG;
            case FROST->SPRUCE_LOG;
            default->STRIPPED_DARK_OAK_LOG;
        };
        var beam=s.aligned(STRIPPED_SPRUCE_LOG,true);
        for(int k:Civic.SIDES){
            int u=k*r,y=s.ground(u,0);
            s.column(u,0,y+1,h,post);
            s.column(u,0,y+1,crown+2,StreetPaving.trim(style));
            s.put(u,crown+3,0,style==Tradition.IRON?CHISELED_POLISHED_BLACKSTONE:CHISELED_STONE_BRICKS);
            s.put(u,h+1,0,style==Tradition.FIR?WAXED_OXIDIZED_CUT_COPPER_SLAB:STONE_BRICK_SLAB);
            s.put(u-k,h-1,0,post);s.put(u-k,h,0,post);
            s.put(u-k,h-2,0,CHAIN);s.hang(u-k,h-3,0);
        }
        switch(style){
            case RED -> {
                s.box(-r,h,0,r,h,0,beam);
                for(int i=1-r;i<r;i++){
                    s.put(i,h+1,0,abs(i)%2==0?BRICKS:BRICK_SLAB);
                    if(abs(i)<=2){
                        for(int j=1;j<=4-abs(i)/2;j++)
                            s.put(i,h-j,0,j==2||i==0&&j==3?YELLOW_WOOL:RED_WOOL);
                    }
                }
                s.put(0,h+2,0,WAXED_CUT_COPPER_SLAB);
            }
            case MAPLE -> {
                s.box(-r,h-1,0,r,h-1,0,MANGROVE_PLANKS);
                s.box(-r,h+1,0,r,h+1,0,DARK_OAK_PLANKS);
                for(int i=-r;i<=r;i++){
                    if(i%3==0)s.put(i,h,0,STRIPPED_MANGROVE_LOG);
                    for(int k:Civic.SIDES)s.put(i,h+1,k,abs(i)>=r-1?DARK_OAK_PLANKS:DARK_OAK_SLAB);
                    if(abs(i)>=r-1)s.put(i,h+2,0,DARK_OAK_SLAB);
                    if(abs(i)<r-1&&i%3==0){
                        s.put(i,h-2,0,CHAIN);s.put(i,h-3,0,SHROOMLIGHT);s.put(i,h-4,0,MANGROVE_SLAB);
                    }
                }
            }
            case SAND -> {
                // Stitched strips of linen between two stone cleats.
                for(int i=-r;i<=r;i++){
                    int top=h-2+abs(i)*2/r;
                    for(int j=-1;j<=1;j++){
                        s.put(i,top,j,j==0?ORANGE_WOOL:abs(i)%4<2?WHITE_WOOL:YELLOW_WOOL);
                        if(abs(i)==r)s.put(i,top,j,CHISELED_SANDSTONE);
                    }
                    if(abs(i)<r-1&&abs(i)%3==1)s.put(i,top-1,1,ORANGE_WOOL);
                }
            }
            case FROST,FIR -> {
                boolean cold=style==Tradition.FROST;
                s.box(-r,h,0,r,h,0,beam);
                for(int i=-r;i<=r;i++){
                    int rise=cold?(r-abs(i))/2:r-abs(i);
                    int y=h+rise;
                    if(i%3==0)s.column(i,0,h+1,y,post);
                    s.put(i,y+1,0,cold?DEEPSLATE_TILES:WAXED_OXIDIZED_CUT_COPPER);
                    for(int k:Civic.SIDES)s.stair(i,y,k,cold?DEEPSLATE_TILE_STAIRS:WAXED_WEATHERED_CUT_COPPER_STAIRS,k<0?SOUTH:NORTH);
                }
                s.put(0,h-1,0,CHAIN);
                s.put(0,h-2,0,cold?SHROOMLIGHT:SEA_LANTERN);
                if(!cold)s.put(0,h+r+2,0,LIGHTNING_ROD);
                else for(int k:Civic.SIDES){
                    s.put(k,h-2,0,BONE_BLOCK);
                    s.put(2*k,h-2,0,BONE_BLOCK);
                    s.put(2*k,h-1,0,BONE_BLOCK);
                }
            }
            case IRON -> {
                s.box(-r,h,0,r,h,0,POLISHED_BLACKSTONE_BRICKS);
                for(int i=-r;i<=r;i++){
                    s.put(i,h+1,0,i%3==0?CHISELED_POLISHED_BLACKSTONE:DEEPSLATE_TILE_SLAB);
                    if(abs(i)==3||i==0)s.column(i,0,h-2,h-1,CHAIN);
                    if(abs(i)==3)s.put(i,h-3,0,SHROOMLIGHT);
                }
                s.box(-1,h-2,0,1,h-2,0,IRON_BLOCK);
                s.column(0,0,h-4,h-3,WAXED_CUT_COPPER);
            }
            case RIVER,BAY,GRAIN -> {
                // The chain is continuous. Slung goods and signal flags
                // hang at different heights while keeping the route open.
                s.box(1-r,h,0,r-1,h,0,s.aligned(CHAIN,true));
                for(int i=2-r;i<=r-2;i++){
                    if(style==Tradition.RIVER){
                        if(i%3==0){s.put(i,h-1,0,CHAIN);s.hang(i,h-2,0);}
                        else if(i%2==0)s.put(i,h-1,0,CYAN_WOOL);
                    }else if(style==Tradition.BAY){
                        if(floorMod(i,3)==2)continue;
                        s.put(i,h-1,0,i%2==0?BLUE_WOOL:WHITE_WOOL);
                        if(floorMod(i,3)==0)s.put(i,h-2,0,i%2==0?RED_WOOL:CYAN_WOOL);
                    }else if(i%3==0){
                        s.put(i,h-1,0,CHAIN);s.put(i,h-2,0,HAY_BLOCK);
                    }
                }
            }
        }
    }
}
