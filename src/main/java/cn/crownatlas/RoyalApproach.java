package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;
import static java.lang.Math.*;

/** The entrance, hillside and working yards share one frame with the actual
 * residence. All cuts and fills are local to this lot and this chunk. */
final class RoyalApproach {
    private final Painter p;
    private final RoyalPlan plan;
    private final int x,z,street,deck;
    private final Block wall,cap,stair,foundation,colour;
    private final boolean water;
    static void paint(Painter p,CityPlan c){
        int x=c.t.x()+72,z=c.t.z();
        if(!p.intersects(x-66,z-135,x+63,z-6))return;
        new RoyalApproach(p,c,x,z);
    }
    private RoyalApproach(Painter p,CityPlan c,int x,int z){
        this.p=p;this.x=x;this.z=z;
        plan=RoyalPlan.of(c);deck=plan.floorY(c);street=plan.datum(c);
        water=plan==RoyalPlan.RIVER||plan==RoyalPlan.MAPLE;
        colour=Civic.colour(c.style);
        wall=switch(plan){
            case RED->STONE_BRICKS;case IRON->DEEPSLATE_BRICKS;case FIR->CALCITE;
            case FROST->ANDESITE;case RIVER->SPRUCE_PLANKS;case MAPLE->DARK_OAK_PLANKS;
            case GRAIN->MUD_BRICKS;case BAY,SAND->SMOOTH_SANDSTONE;
        };
        cap=switch(plan){
            case RED->BRICKS;case IRON->POLISHED_BLACKSTONE_BRICKS;case FIR->POLISHED_DIORITE;
            case FROST->STRIPPED_SPRUCE_WOOD;case RIVER->STRIPPED_DARK_OAK_WOOD;
            case MAPLE->MANGROVE_PLANKS;case GRAIN->OAK_PLANKS;case BAY,SAND->CUT_SANDSTONE;
        };
        foundation=plan==RoyalPlan.SAND||plan==RoyalPlan.BAY?SANDSTONE:
                plan==RoyalPlan.IRON?COBBLED_DEEPSLATE:STONE_BRICKS;
        stair=switch(plan){
            case RIVER,FROST->SPRUCE_STAIRS;case MAPLE->DARK_OAK_STAIRS;
            case GRAIN->MUD_BRICK_STAIRS;case SAND,BAY->SMOOTH_SANDSTONE_STAIRS;
            case IRON->DEEPSLATE_BRICK_STAIRS;case FIR->POLISHED_DIORITE_STAIRS;
            default->STONE_BRICK_STAIRS;
        };
        for(int u=max(-66,p.x0-x);u<=min(63,p.x0+15-x);u++)
            for(int v=max(6,z-p.z0-15);v<=min(135,z-p.z0);v++)
                terrain(u,v);
        if(p.intersects(x-66,z-plan.front+1,x+63,z-6))forecourt();
        if(!p.intersects(x+plan.left,z-plan.back,x+plan.right,z-plan.front))return;
        switch(plan){
            case RED,FROST,IRON->HighSeats.paint(p,c,x,deck,z);
            case FIR,MAPLE,GRAIN->WoodSeats.paint(p,c,x,deck,z);
            case RIVER,SAND,BAY->WaterSeats.paint(p,c,x,deck,z);
        }
    }
    private void block(int u,int h,int v,Block b){p.set(x+u,h,z-v,b);}
    private void box(int a,int h,int b,int i,int k,int j,Block material){
        p.box(x+a,h,z-b,x+i,k,z-j,material);
    }
    private void level(int u,int v,int y,Block b){
        if(!p.intersects(x+u,z-v,x+u,z-v))return;
        int g=p.ground(x+u,z-v);
        if(g>y)box(u,y+1,v,u,g+1,v,AIR);
        if(g<y)box(u,g,v,u,y-1,v,foundation);
        block(u,y,v,b);
    }
    private int pool(int u,int v){
        if(!water||v<9||v>plan.front-3)return -1;
        if(plan==RoyalPlan.RIVER)return min(57-abs(u),min(v-9,50-v));
        int q=abs(v-32);
        return min(min(v-9,51-v),54-abs(u)-max(0,q-8)+
                (int)round(4*sin(.18*v)+3*sin(.26*u)));
    }
    private void terrain(int u,int v){
        if(plan.inside(u,v)){
            if(u==plan.left||u==plan.right||v==plan.front||v==plan.back)
                box(u,street-16,v,u,deck-1,v,foundation);
            block(u,deck,v,wall);
            return;
        }
        int basin=pool(u,v);
        if(basin>=0){
            int y=street-2;
            if(basin<=1)level(u,v,street,basin==0?cap:foundation);
            else{
                level(u,v,y-2,GRAVEL);
                box(u,y-1,v,u,y,v,WATER);
                if(plan==RoyalPlan.MAPLE&&floorMod(29*u+19*v,73)==0)block(u,y+1,v,LILY_PAD);
            }
        }else{
            int d=plan.bank(u,v);
            if(d>=0){
                int ground=p.ground(x+u,z-v);
                int h=deck;
                if(d<=1)h-=min((int)(max(0,deck-ground)*.55),plan==RoyalPlan.IRON?14:9);
                level(u,v,h,cap);
                if(h>ground+3){
                    box(u,ground+1,v,u,h-1,v,wall);
                    int slot=floorMod(u+v,9);
                    if(slot<2)box(u,ground,v,u,h-1,v,foundation);
                    if(slot==4&&h-ground>7){
                        box(u,h-5,v,u,h-2,v,colour);block(u,h-4,v,GOLD_BLOCK);
                    }
                }
                if(d==0&&deck>ground+6){
                    block(u,h+1,v,foundation);
                    if(floorMod(u+v,4)<2)block(u,h+2,v,wall);
                }
            }
        }
        if(v>plan.front)return;
        // Use the nearest leg at a bend. Both flights share a level landing,
        // so a corner cannot introduce a step or a railing across the path.
        int best=999,part=0,at=0;
        for(int k=0;k<plan.approach.length-1;k++){
            var a=plan.approach[k];var b=plan.approach[k+1];
            int du=signum(b.u()-a.u()),dv=signum(b.v()-a.v());
            int len=abs(b.u()-a.u())+abs(b.v()-a.v());
            int along=max(0,min(len,(u-a.u())*du+(v-a.v())*dv));
            int distance=max(abs(u-a.u()-along*du),abs(v-a.v()-along*dv));
            if(distance<best){best=distance;part=k;at=along;}
        }
        int w=plan.width();
        if(best>w+1)return;
        var a=plan.approach[part];var b=plan.approach[part+1];
        int y=street+plan.offsetY(part,at);
        int previous=max(p.ground(x+u,z-v),deck+3);
        if(previous>y)box(u,y+1,v,u,previous,v,AIR);
        if(basin>=2&&y>street-1){
            box(u,street-1,v,u,y-1,v,AIR);
            block(u,street-1,v,AIR);
            if(best==w+1||floorMod(at,8)==0)box(u,street-4,v,u,y-1,v,SPRUCE_LOG);
            else block(u,y-1,v,STRIPPED_DARK_OAK_WOOD);
        }else{
            int low=min(y,p.ground(x+u,z-v));
            box(u,low,v,u,y,v,foundation);
            if(best==w+1&&y-low>4){
                box(u,low+1,v,u,y-1,v,wall);
                if(at%7==0)box(u,low,v,u,y-1,v,cap);
            }
        }
        block(u,y,v,best==w||best==w+1?cap:wall);
        if(best==w+1){
            if(water||plan.rise>8){
                block(u,y+1,v,water?DARK_OAK_FENCE:cap);
                if(at%9==4){block(u,y+2,v,cap);block(u,y+3,v,LANTERN);}
            }else if(at%10==5){block(u,y+1,v,cap);block(u,y+2,v,LANTERN);}
        }else if(y<street+plan.offsetY(part,at+1)){
            Direction d=b.v()>a.v()?Direction.NORTH:b.u()>a.u()?Direction.EAST:Direction.WEST;
            p.set(x+u,y+1,z-v,stair.defaultBlockState().setValue(HORIZONTAL_FACING,d));
        }
    }
    private static int signum(int v){return Integer.signum(v);}
    private void forecourt(){
        switch(plan){
            case RED -> {
                gate(23,15,street+3,11,17);
                watch(-41,29,7,24);watch(45,35,6,34);
                for(int i=0;i<4;i++)standard(-33+i*11,12,13);
            }
            case FROST -> {
                for(int i=-58;i<=58;i++){
                    if(abs(i-23)<7)continue;
                    int h=p.ground(x+i,z-46);
                    box(i,h,46,i,h+8+floorMod(i,3),46,SPRUCE_LOG);
                    block(i,h+9+floorMod(i,3),46,SPRUCE_FENCE);
                }
                watch(-42,53,6,17);watch(45,53,7,20);
                gate(23,46,street+7,9,14);
                for(int i=0;i<5;i++)pine(-12+i*12,13,10+i%2*5);
            }
            case IRON -> {
                watch(-47,15,7,28);watch(44,35,9,40);
                for(int i=0;i<3;i++)kiln(10+11*i,24,17+5*i);
                gate(-8,48,street+27,10,14);
            }
            case FIR -> {
                for(int s:new int[]{-1,1})for(int i=0;i<5;i++){
                    pine(5+s*(19+(i%2)*5),12+7*i,21+3*(i%3));
                    pine(5+s*(39+(i%2)*6),10+8*i,29-i*2);
                }
                for(int i=0;i<3;i++)gate(5,13+i*12,street+2+i*8,10,19+i*3);
            }
            case RIVER -> {
                for(int i:new int[]{-46,-12,20,40}){
                    // Leave the transverse bridge open through the lock wall.
                    if(i==-46){
                        box(i,street-4,11,i+1,street+5,20,SPRUCE_LOG);
                        box(i,street-4,32,i+1,street+5,47,SPRUCE_LOG);
                    }else box(i,street-4,11,i+1,street+5,47,SPRUCE_LOG);
                    for(int v=11;v<=47;v+=9){
                        if(i==-46&&v>=21&&v<=31)continue;
                        box(i,street-4,v,i+1,street+8,v+1,STRIPPED_DARK_OAK_LOG);
                        block(i,street+9,v,LANTERN);
                    }
                }
                gate(-28,42,street+2,7,9);
                crane(11,32,street-4);
            }
            case BAY -> {
                crane(-46,22,p.ground(x-46,z-22));
                for(int i=0;i<4;i++){
                    int u=-4+i*14;
                    int y=p.ground(x+u,z-16);
                    for(int a=-4;a<=4;a++)for(int b=-4;b<=4;b++)level(u+a,16+b,y,SPRUCE_PLANKS);
                    box(u-3,y+1,14,u,y+2,17,i%2==0?BARREL:HAY_BLOCK);
                    box(u+1,y+1,15,u+2,y+1,18,STRIPPED_OAK_WOOD);
                    standard(u+3,19,8);
                }
                gate(30,43,street+7,10,15);
            }
            case SAND -> {
                for(int s:new int[]{-1,1}){
                    for(int a=13;a<=36;a++)for(int b=12;b<=36;b++){
                        boolean wet=a>=16&&a<=33&&b>14&&b<34;
                        level(s*a,b,street+(wet?-2:0),wet?PRISMARINE:cap);
                        if(wet)box(s*a,street-1,b,s*a,street,b,WATER);
                    }
                    for(int i=0;i<4;i++)awning(s*45,13+8*i,street+1);
                }
                gate(0,12,street,11,19);gate(0,37,street+5,10,14);
            }
            case MAPLE -> {
                gate(-32,35,street+4,7,10);
                for(int i=0;i<5;i++){
                    int u=-12+i*14,v=22+(i%2)*12;
                    for(int a=-6;a<=6;a++)for(int b=-5;b<=5;b++)
                        if(a*a+b*b<=25)level(u+a,v+b,street,GRASS_BLOCK);
                    pine(u,v,10+i%3*3);
                }
            }
            case GRAIN -> {
                for(int i=-54;i<=-4;i++)for(int v=11;v<=41;v++){
                    int y=street;
                    boolean edge=i==-54||i==-4||v==11||v==41;
                    level(i,v,y,edge?OAK_PLANKS:DIRT);
                    if(edge)block(i,y+1,v,OAK_FENCE);
                    else if((-i)%9==0)block(i,y,v,WATER);
                    else{
                        p.set(x+i,y,z-v,FARMLAND.defaultBlockState().setValue(MOISTURE,7));
                        p.set(x+i,y+1,z-v,WHEAT.defaultBlockState().setValue(AGE_7,7));
                    }
                }
                for(int i=0;i<3;i++)awning(38,16+i*10,street+2);
                for(int i=0;i<5;i++){
                    for(int a=32;a<=35;a++)for(int b=14+6*i;b<=17+6*i;b++)level(a,b,street,PACKED_MUD);
                    box(32,street+1,14+6*i,35,street+2+i%2,17+6*i,HAY_BLOCK);
                }
            }
        }
    }
    private void gate(int u,int v,int y,int a,int h){
        if(!p.intersects(x+u-a-3,z-v-2,x+u+a+3,z-v+2))return;
        for(int s:new int[]{-1,1}){
            int col=u+s*a;
            box(col-1,min(y,p.ground(x+col,z-v))-2,v-1,col+1,y+h+2,v+1,cap);
            box(col-2,y+h-2,v-2,col+2,y+h,v+2,wall);
            block(col,y+h+3,v,LANTERN);
            for(int i=1;i<a-2;i++)box(col-i*s,y+h-min(5,a-i)/2-1,v-1,col-i*s,y+h,v+1,wall);
            box(col,y+h-8,v-2,col,y+h-3,v-2,colour);
            block(col,y+h-6,v-2,GOLD_BLOCK);
        }
        box(u-a-2,y+h,v-2,u+a+2,y+h+1,v+2,cap);
        box(u-1,y+h-2,v-1,u+1,y+h+2,v+1,wall);block(u,y+h+3,v,LANTERN);
    }
    private void watch(int u,int v,int r,int h){
        if(!p.intersects(x+u-r-1,z-v-r-1,x+u+r+1,z-v+r+1))return;
        int top=street+h;
        for(int a=-r;a<=r;a++)for(int b=-r;b<=r;b++){
            int d=max(max(abs(a),abs(b)),abs(a)+abs(b)-r/2);
            if(d>r)continue;
            int y=p.ground(x+u+a,z-v-b);
            if(d==r)box(u+a,y-1,v+b,u+a,top,v+b,wall);
            if(d==r&&a==0)box(u+a,top-10,v+b,u+a,top-4,v+b,colour);
            if(d==r&&abs(a+b)%3!=0)block(u+a,top+1,v+b,foundation);
            block(u+a,top,v+b,cap);
            if(plan!=RoyalPlan.IRON){
                int roof=top+3+(r-d)*2;
                if(d==r)box(u+a,top+1,v+b,u+a,top+2,v+b,cap);
                box(u+a,roof-1,v+b,u+a,roof,v+b,plan==RoyalPlan.RED?RED_NETHER_BRICKS:DEEPSLATE_TILES);
            }
        }
        int peak=plan==RoyalPlan.IRON?top:top+3+2*r;
        box(u,peak+1,v,u,peak+8,v,DARK_OAK_FENCE);
        box(u+1,peak+5,v,u+5,peak+7,v,colour);
    }
    private void kiln(int u,int v,int h){
        int y=p.ground(x+u,z-v);
        for(int k=0;k<=h;k++){
            int a=k<8?4:k==h||k%6==0?3:2;
            box(u-a,y+k,v-a,u+a,y+k,v+a,k%6==0?POLISHED_BLACKSTONE_BRICKS:DEEPSLATE_TILES);
            if(k>7)block(u,y+k,v,AIR);
        }
        box(u-2,y+1,v-4,u+2,y+4,v-4,IRON_BARS);
        box(u-2,y+1,v-3,u+2,y+4,v-3,MAGMA_BLOCK);
        block(u,y+h-1,v,MAGMA_BLOCK);block(u,y+h,v,CAMPFIRE);
    }
    private void pine(int u,int v,int height){
        if(!p.intersects(x+u-5,z-v-5,x+u+5,z-v+5))return;
        int y=plan==RoyalPlan.MAPLE?street:p.ground(x+u,z-v);
        box(u,y,v,u,y+height,v,SPRUCE_LOG);
        var leaves=(plan==RoyalPlan.MAPLE?FLOWERING_AZALEA_LEAVES:SPRUCE_LEAVES)
                .defaultBlockState().setValue(PERSISTENT,true);
        for(int h=4;h<=height+1;h++){
            int r=min(plan==RoyalPlan.MAPLE?5:4,(height+2-h)/2);
            if(plan!=RoyalPlan.MAPLE&&h%4==0)r=max(1,r-1);
            for(int a=-r;a<=r;a++)for(int b=-r;b<=r;b++)
                if(abs(a)+abs(b)<=r+1&&(a!=0||b!=0||h>height))p.set(x+u+a,y+h,z-v-b,leaves);
        }
    }
    private void crane(int u,int v,int y){
        box(u-2,y-3,v-2,u+2,y+2,v+2,foundation);
        box(u-1,y,v-1,u+1,y+22,v+1,STRIPPED_SPRUCE_LOG);
        box(u-6,y+19,v-1,u+16,y+20,v+1,DARK_OAK_PLANKS);
        box(u-6,y+16,v-1,u-4,y+18,v+1,IRON_BLOCK);
        for(int i=1;i<=8;i++)box(u+i,y+10+i,v,u+i,y+12+i,v,STRIPPED_OAK_LOG);
        box(u+14,y+6,v,u+14,y+18,v,CHAIN);
        box(u+13,y+4,v-1,u+15,y+5,v+1,STRIPPED_OAK_WOOD);
    }
    private void awning(int u,int v,int y){
        for(int a=-4;a<=4;a++)for(int b=-3;b<=3;b++){
            level(u+a,v+b,y,wall);
            if(abs(a)==4&&abs(b)==3)box(u+a,y+1,v+b,u+a,y+5,v+b,STRIPPED_OAK_LOG);
            block(u+a,y+6,v+b,a%2==0?colour:WHITE_WOOL);
        }
    }
    private void standard(int u,int v,int height){
        int h=p.ground(x+u,z-v);
        box(u,h,v,u,h+height,v,DARK_OAK_FENCE);
        box(u+1,h+height-3,v,u+4,h+height-1,v,colour);
        block(u,h+height+1,v,GOLD_BLOCK);
    }
}
