package cn.crownatlas;

import net.minecraft.world.level.block.Block;

import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** The road-facing public works of the provincial seats. A town has a
 * single main gate, so this is keyed to the same permanent local industry
 * as the seat, not to a cosmetic variant selected independently per chunk. */
final class FortCityGate extends FortGateWorks {
    static void paint(Fortifications f){
        if(f.left>31||f.right< -31){
            for(int u=f.left;u<=f.right;u++){
                int deck=f.deck(u);
                for(int z=f.lo;z<=f.hi;z++)FortRampart.curtain(f,u,z,deck);
            }
            return;
        }
        new FortCityGate(f).build();
    }
    private FortCityGate(Fortifications f){super(f);}
    private void build(){
        switch(place){
            case SALT -> salt();
            case SHIP -> ship();
            case AMBER -> amber();
            case REFUGE -> refuge();
            case ASSAY -> assay();
            case ABBEY -> abbey();
            case CLOTH -> cloth();
            case SHEAF -> sheaf();
            case LIBRARY -> library();
            case GARRISON -> garrison();
            case CARAVAN -> caravan();
            case APIARY -> apiary();
            case EXCHANGE -> exchange();
            case STARS -> stars();
            case SIGNAL -> signal();
        }
    }

    /** A high salt loft over two bonded floors. Its loading doors and
     * counterweighted jib face the road. The low side is a customs arcade. */
    private void salt(){
        foundation(-25,26,9,-7);
        hall(16,7,-7,11,0,10,CALCITE,m.post,IRON_BARS);
        hall(16,7,-7,11,10,20,m.trim,m.post,GLASS);
        box(8,10,-8,24,10,12,m.boards);
        box(8,20,-8,24,20,12,m.boards);
        for(int y:new int[]{0,10}){
            for(int x:new int[]{10,22})post(x,12,y+1,y+9,m.post);
            box(14,y+1,11,18,y+8,11,m.boards);
            for(int i=-2;i<=2;i++){
                b(16+i,y+5+i,12,m.post);b(16+i,y+5-i,12,m.post);
            }
        }
        int peak=gable(16,7,-7,11,20,10,m.tile);
        flag(16,1,peak,1);
        // Headstock, diagonal braces, paired chains and white salt sacks.
        for(int x:new int[]{15,17}){
            timber(x,24,10,15);
            for(int i=0;i<4;i++)post(x,12+i,20+i,21+i,m.post);
            post(x,14,7,23,CHAIN);
        }
        box(14,4,13,18,4,15,m.boards);
        box(15,5,13,17,6,15,WHITE_WOOL);
        box(16,5,13,16,6,15,GRAY_WOOL);
        // The inspection balcony is cantilevered directly below the hoist.
        box(10,-6,11,23,-5,15,m.boards);
        for(int x=10;x<=23;x++){
            if(x%4!=0)post(x,15,-4,-3,SPRUCE_FENCE);
            if(x%4==2){
                for(int i=0;i<4;i++)post(x,12+i,-10+i,-9+i,m.post);
                post(x,15,-4,-2,m.post);
                b(x,-1,15,LANTERN);
            }
        }
        for(int x:new int[]{11,15,19,23}){
            post(x,11,-16,-7,m.post);
            b(x,-16,12,m.trim);
            post(x+1,11,-14,-9,IRON_BARS);
        }
        for(int z:new int[]{-6,5})arcade(-23,z,0,4,8,9,m.post);
        box(-23,9,-6,9,9,5,m.boards);
        for(int z=-7;z<=6;z++){
            int y=10+min(z+7,6-z)/2;
            box(-24,y-1,z,9,y,z,z==-7||z==6?YELLOW_TERRACOTTA:m.tile);
        }
        for(int x=-23;x<=9;x+=8){
            post(x,5,1,9,m.post);timber(x,8,-6,7);
            if(x<1)light(x,7,4,7);
        }
        for(int x=-21;x<=-13;x++){
            post(x,6,1,4,m.boards);
            if(x%3==0)post(x,6,5,8,m.post);
        }
        arms(-16,6,0);
    }

    /** The shipyard's inverted keel runs across the wall. A tall mainmast
     * and a shorter foremast carry a yard, shrouds and a reefed sail. */
    private void ship(){
        foundation(-25,25,8,-8);
        for(int x=-20;x<=20;x+=5){
            for(int z:new int[]{-6,6}){
                post(x,z,1,11,m.post);
                for(int i=1;i<=2;i++)for(int s:SIDES)post(x+i*s,z,6+i,7+i,m.post);
            }
            timber(x,9,-8,8);
        }
        for(int z=-8;z<=8;z++){
            int d=abs(z),y=11+(8-d)*3/4;
            box(-21,y-2,z,21,y,z,d==8?m.post:m.tile);
            if(d==0)beam(-22,y+1,z,22);
            for(int s:SIDES)post(s*20,z,abs(z)<=3?6:1,y-1,d%3==0?m.post:m.boards);
        }
        for(int s:SIDES){
            int x=21*s;
            for(int i=0;i<5;i++)post(x+i*s,0,16+i,18+i,m.post);
            int mast=s>0?14:-14,high=s>0?33:24;
            post(mast,9,1,high,m.post);
            beam(mast-6,high-4,9,mast+6);
            for(int i=-5;i<=5;i++){
                int hem=high-10+abs(i)/2;
                post(mast+i,10,hem,high-5,i==0||abs(i)==5?m.cloth:WHITE_WOOL);
                b(mast+i,hem-1,10,m.cloth);
            }
            for(int k:SIDES)for(int i=1;i<=7;i++){
                int y=high-5-(high-6)*i/7,old=high-5-(high-6)*(i-1)/7;
                post(mast+i*k,9,y,old,k==s?m.post:DARK_OAK_FENCE);
            }
            post(mast,9,high+1,high+3,m.post);
            box(mast+1,high+2,9,mast+4,high+3,9,m.cloth);
            // The ribs of the two projected cutwaters follow the hull.
            for(int i=-5;i<=5;i++){
                int u=mast+i,z=13-abs(i);
                post(u,z,-14+abs(i),-12+abs(i),m.post);
                b(u,-11+abs(i),z,m.trim);
                if(i%2==0)post(u,z-1,-18,-13+abs(i),m.boards);
            }
            arms(mast,13,0);
        }
        beam(-14,10,7,14);
        for(int x:new int[]{-4,0,4})light(x,7,5,9);
    }

    /** A translucent toll lantern straddles a pair of masonry arches. */
    private void amber(){
        foundation(-21,21,8,-6);
        for(int z:new int[]{-5,7})for(int s:SIDES){
            post(9*s,z,1,20,m.post);
            post(8*s,z,1,20,m.post);
            for(int i=0;i<=6;i++){
                int x=(9-i)*s;
                post(x,z,13+i,14+i,m.post);
                post(x,z,20,21,m.post);
                if(i<5)post((10+i)*s,z,12-2*i,14-2*i,m.trim);
            }
            beam(-8,20,z,8);
            for(int y:new int[]{3,11,18})b(9*s,y,z+Integer.signum(z),m.carving);
        }
        // Hang a faceted amber cage in the open frame. Sky is visible
        // around all four sides from either approach.
        box(-9,21,-5,9,21,7,m.boards);
        post(0,1,17,20,CHAIN);
        lantern(0,1,4,8,16,m.post,ORANGE_STAINED_GLASS);
        for(int z=-1;z<=3;z++)for(int x=-2;x<=2;x++){
            int d=abs(x)+abs(z-1);
            if(d<=2)post(x,z,9,15,d==2?HONEYCOMB_BLOCK:SHROOMLIGHT);
        }
        for(int z:new int[]{-4,6}){
            for(int i=-2;i<=2;i++){
                b(i,12-abs(i),z,YELLOW_STAINED_GLASS);
                b(i,12+abs(i),z,YELLOW_STAINED_GLASS);
            }
            beam(-2,8,z,2);beam(-2,16,z,2);
        }
        box(-1,7,0,1,7,2,m.post);
        b(0,6,1,m.carving);
        int peak=spire(0,1,10,21,7,m.tile);
        post(0,1,peak+1,peak+3,m.post);
        b(0,peak+4,1,SHROOMLIGHT);
        for(int s:SIDES){
            for(int i=11;i<=20;i++){
                int x=i*s;
                post(x,5,1,4,m.field);
                b(x,4,5,m.trim);
                if(i%4==3)post(x,5,5,7,m.post);
            }
            beam(11*s,7,5,20*s);
            arms(15*s,6,0);
        }
    }

    /** A covered footbridge rises from the hospice to one slender copper
     * tower. The large lamp hangs in daylight under the bridge arch. */
    private void refuge(){
        foundation(-23,24,7,-6);
        hall(17,6,-5,10,0,12,m.stone,m.trim,LIGHT_BLUE_STAINED_GLASS);
        lantern(17,2,5,12,20,m.trim,IRON_BARS);
        int high=spire(17,2,6,20,13,m.tile);
        post(17,2,high+1,high+4,m.trim);
        b(17,high+5,2,GOLD_BLOCK);
        hall(-17,5,-5,6,0,11,m.field,m.post,GLASS);
        gable(-17,5,-5,6,11,6,m.tile);
        for(int z:new int[]{-5,6}){
            for(int x=-12;x<=11;x++){
                int a=abs(x),arch=14-(a*a+4)/11;
                post(x,z,max(1,arch),15,m.stone);
                b(x,max(1,arch),z,m.trim);
                if(x%4==0)post(x,z,16,20,m.trim);
                b(x,20,z,m.field);
            }
        }
        box(-12,15,-5,12,15,6,m.boards);
        for(int v=-6;v<=7;v++){
            int y=21+min(v+6,7-v)/2;
            box(-13,y-1,v,13,y,v,m.tile);
        }
        post(0,6,10,13,CHAIN);
        box(-2,9,4,2,9,8,WAXED_OXIDIZED_CUT_COPPER);
        box(-1,5,5,1,8,7,YELLOW_STAINED_GLASS);
        post(0,6,5,8,SHROOMLIGHT);
        for(int i:SIDES)for(int j:SIDES)post(i,6+j,5,8,IRON_BARS);
        box(-1,4,5,1,4,7,m.tile);
        b(0,3,6,m.carving);
        arms(17,13,0);
    }

    /** A copper die on the gable of the assay hall, a single square flue
     * and a bank of recessed annealing furnaces under heavy lintels. */
    private void assay(){
        foundation(-25,25,8,-8);
        hall(0,10,-7,10,0,18,m.stone,m.tile,IRON_BARS);
        for(int x=-11;x<=11;x++){
            int height=18+(12-abs(x))/3*2;
            box(x,17,-7,x,height,10,m.stone);
            box(x,height, -8,x,height+1,11,m.tile);
            if(x%4==0)post(x,11,1,height,m.trim);
        }
        for(int x=-8;x<=8;x++)for(int dy=-8;dy<=8;dy++){
            int r=x*x+dy*dy,y=12+dy;
            if(r>66)continue;
            b(x,y,11,WAXED_EXPOSED_CUT_COPPER);
            b(x,y,12,r>=48?POLISHED_BLACKSTONE_BRICKS:WAXED_CUT_COPPER);
            // The raised device on the seal is a smith's hammer.
            if(abs(x)<=1&&dy>=-5&&dy<=2||abs(x)<=4&&dy>=2&&dy<=4)
                b(x,y,13,CHISELED_DEEPSLATE);
        }
        hall(17,4,-5,7,0,12,m.tile,BRICKS,IRON_BARS);
        for(int x=14;x<=20;x++)for(int z=-2;z<=4;z++){
            int d=max(abs(x-17),abs(z-1));
            if(d==3)post(x,z,12,30,BRICKS);
            if(d>1){
                b(x,20,z,m.tile);b(x,27,z,WAXED_CUT_COPPER);
            }
        }
        for(int x=13;x<=21;x++)for(int z=-3;z<=5;z++)
            if(max(abs(x-17),abs(z-1))>=2)post(x,z,30,31,m.tile);
        for(int x=-23;x<=-12;x++){
            post(x,7,1,9,m.tile);
            if(floorMod(x,4)<2){
                post(x,7,3,6,SHROOMLIGHT);
                post(x,8,3,6,IRON_BARS);
            }else post(x,8,1,8,m.trim);
            post(x,8,8,9,m.stone);
        }
        box(-24,9,-5,-11,10,9,m.tile);
        for(int i=-23;i<=-11;i+=4)post(i,-5,1,8,BRICKS);
        merlons(-23,-11,8,10);
    }

    /** One belfry instead of a matched pair. Flying buttresses land on
     * independent pier heads and frame the open lower colonnade. */
    private void abbey(){
        foundation(-26,26,7,-8);
        hall(0,8,-7,11,0,18,m.stone,m.trim,LIGHT_BLUE_STAINED_GLASS);
        for(int x=-7;x<=7;x++)for(int y=-7;y<=7;y++){
            int radius=x*x+y*y;
            if(radius>51)continue;
            int at=10+y;
            boolean mullion=abs(x)==abs(y)||x*y==0;
            Block glass=radius<6?YELLOW_STAINED_GLASS:x*y<0?BLUE_STAINED_GLASS:LIGHT_BLUE_STAINED_GLASS;
            b(x,at,11,radius>=37?m.field:glass);
            if(radius>=37||mullion)b(x,at,12,radius==0?m.carving:radius>=37?m.trim:m.tile);
        }
        for(int v:new int[]{-5,9})arcade(-6,v,18,2,6,28,m.trim);
        for(int s:SIDES){
            for(int z=-4;z<=8;z++){
                if(z==2)post(6*s,z,19,28,m.trim);
                else post(6*s,z,26,28,m.stone);
            }
            for(int x=9;x<=24;x++){
                int at=s*x;
                int underside=x<=17?19-(x-9)*(x-9)/6:10-(x-17)*(x-17)/7;
                for(int z:new int[]{-5,5}){
                    post(at,z,x==17||x==24?1:underside,underside+2,m.trim);
                    b(at,underside+3,z,m.tile);
                }
            }
            for(int x:new int[]{17,24}){
                int at=s*x,high=x==17?14:9;
                box(at-1,1,4,at+1,high,6,m.stone);
                spire(at,5,2,high,5,m.tile);
            }
            post(8*s,10,1,28,m.trim);
            post(8*s,10,29,33,m.tile);
            b(8*s,34,10,m.carving);
            arms(16*s,6,0);
        }
        box(-7,28,-5,7,28,9,m.trim);
        post(0,5,24,27,m.post);
        box(-1,22,4,1,24,6,WAXED_CUT_COPPER);
        box(-2,21,3,2,21,7,WAXED_WEATHERED_CUT_COPPER);
        b(0,20,5,IRON_BARS);
        int top=spire(0,2,8,28,13,m.tile);
        post(0,2,top+1,top+4,m.trim);
        b(0,top+5,2,GOLD_BLOCK);
    }

    /** The river weavers dry dyed cloth on an open rack, beside the great
     * wheel on the high bank. North-facing roof lights span the loom floor. */
    private void cloth(){
        foundation(-25,26,9,-7);
        hall(16,7,-6,10,0,16,CALCITE,m.post,GLASS);
        gable(16,7,-6,10,16,8,m.tile);
        for(int z:new int[]{-6,5})arcade(-23,z,0,4,8,10,m.post);
        box(-23,10,-6,9,11,5,m.boards);
        for(int i=0;i<4;i++)for(int x=0;x<8;x++){
            int at=-23+i*8+x,top=12+x/2;
            box(at,top-1,-7,at,top,6,m.tile);
            if(x==7)box(at,11,-6,at,top-1,5,LIGHT_BLUE_STAINED_GLASS);
            if(x>1)for(int z:new int[]{-6,5})post(at,z,12,top-1,m.post);
        }
        for(int x=-22;x<=-10;x++){
            timber(x,8,5,9);
            if(x%4==0)continue;
            Block cloth=switch(floorMod(x,12)/4){
                case 0 -> BLUE_WOOL;
                case 1 -> CYAN_WOOL;
                default -> WHITE_WOOL;
            };
            post(x,9,1+floorMod(x,4),7,cloth);
        }
        beam(-23,8,9,-9);
        // Paddle, spokes and axle all meet at a bearing in the outer wall.
        box(15,7,8,17,9,13,m.post);
        for(int i=-8;i<=8;i++)for(int j=-8;j<=8;j++){
            int r=i*i+j*j;
            if(r>69)continue;
            boolean spoke=i==0||j==0||abs(i)==abs(j);
            if(r>=50||spoke){
                for(int z=11;z<=13;z++)b(16+i,8+j,z,r>=50?m.post:STRIPPED_OAK_LOG);
                if(r>=50&&spoke)box(15+i,7+j,10,17+i,9+j,14,WAXED_WEATHERED_CUT_COPPER);
            }
            if(r<5)b(16+i,8+j,14,WAXED_WEATHERED_CUT_COPPER);
        }
        for(int x=-7;x<=7;x+=7){
            timber(x,9,5,6);
            light(x,6,5,8);
        }
    }

    /** Three lofts on staggered sill lines. Each gable projects over a
     * separate loading hatch. The central hay doors overlook the road. */
    private void sheaf(){
        foundation(-22,22,8,-7);
        for(int i=-1;i<=1;i++){
            int x=13*i,front=i==0?10:8,floor=i==0?13:i<0?8:10;
            int radius=i==0?6:5;
            hall(x,radius,-6,front,0,floor,m.trim,m.post,GLASS);
            int peak=gable(x,radius,-6,front,floor,radius+2,i==0?m.tile:YELLOW_TERRACOTTA);
            beam(x-radius,floor,front+1,x+radius);
            box(x-2,2,front,x+2,6,front,m.boards);
            for(int j=-2;j<=2;j++){
                b(x+j,4+j,front+1,m.post);
                b(x+j,4-j,front+1,m.post);
            }
            for(int n:SIDES){
                post(x+3*n,front+1,1,floor,m.post);
                b(x+3*n,1,front+2,m.trim);
            }
            box(x-3,2,front+2,x+3,2,front+3,m.boards);
            for(int n:SIDES)for(int k=0;k<3;k++){
                post(x+n*3,front+1+k,k-2,k-1,m.post);
                post(x+n*(4-k),front+1,-5+k,-4+k,m.post);
            }
            if(i==0){
                for(int j=-2;j<=2;j++){
                    post(j,front+1,8+abs(j),12-abs(j),YELLOW_WOOL);
                    b(j,10,front+1,BROWN_WOOL);
                }
                flag(0,2,peak,1);
            }else{
                box(x-2,3,front+2,x+2,4,front+3,HAY_BLOCK);
                for(int k=-1;k<=1;k+=2)post(x+k,front+3,3,4,m.post);
                arms(x,front+1,0);
            }
        }
        for(int x:new int[]{-7,7})for(int z:new int[]{-6,8})post(x,z,1,9,m.post);
    }

    /** Superposed cloisters. The upper walk backs on to a glazed reading
     * room. A pair of carved stone pages opens across the middle spandrel. */
    private void library(){
        foundation(-26,26,8,-8);
        for(int z:new int[]{-7,7}){
            arcade(-21,z,0,7,6,9,m.trim);
            arcade(-21,z,9,14,3,17,m.field);
            beam(-21,10,z,21);
        }
        box(-22,9,-7,22,9,7,m.trim);
        box(-22,17,-7,22,17,7,m.trim);
        for(int z:new int[]{-4,4})for(int x=-20;x<=20;x++){
            post(x,z,10,16,x%4==0?m.post:LIGHT_BLUE_STAINED_GLASS);
            if(x%4!=0)post(x,z,10,12,BOOKSHELF);
        }
        // One long ridge slopes towards both end galleries.
        for(int x=-23;x<=23;x++)for(int z=-9;z<=9;z++){
            int run=min(23-abs(x),9-abs(z));
            int top=19+run*2/3;
            post(x,z,top-1,top,run==0?m.trim:m.tile);
        }
        for(int i=-7;i<=7;i++){
            int a=abs(i),y=22+(a<3?a:3);
            post(i,8,16,y+1,m.stone);
            post(i,9,y-1,y,m.trim);
            post(i,10,y-7,y-2,a==0||a==7?m.post:CALCITE);
            if(a>1&&a<6)for(int j=0;j<3;j++)b(i,y-3-j*2,11,m.field);
            b(i,y-8,10,m.post);
        }
        for(int s:SIDES){
            int x=s*22;
            lantern(x,1,4,0,13,m.trim,m.stone);
            spire(x,1,5,13,8,m.tile);
            arms(x,12,0);
            post(s*20,-5,2,11,m.trim);
            post(s*20,5,2,11,m.trim);
            // Hood-moulds over the short blind arches below the colonnade.
            for(int k=0;k<=9;k++){
                int u=s*(9+k),v=k>4?10:8,t=k%3;
                if(t==0)post(u,v,-16,-4,m.trim);
                else{
                    post(u,v,-6,-4,m.field);
                    post(u,v-1,-14,-7,LIGHT_BLUE_STAINED_GLASS);
                }
                b(u,-3,v,m.tile);
                b(u,-15,v,m.trim);
            }
        }
    }

    /** A low forward bow deck under the protection of a tall chamfered
     * keep. The bowstring is pulled across a wide laminated stock. */
    private void garrison(){
        foundation(-24,26,7,-8);
        lantern(16,2,9,0,20,m.tile,m.stone);
        for(int z:new int[]{-7,11})for(int x=12;x<=20;x++){
            if(x%3==0)for(int y:new int[]{4,13})post(x,z,y,y+3,IRON_BARS);
            b(x,10,z+Integer.signum(z),WAXED_CUT_COPPER);
        }
        lantern(16,2,7,20,26,BRICKS,IRON_BARS);
        for(int z:new int[]{-5,9})merlons(12,20,z,26);
        for(int x:new int[]{9,23})for(int z=-1;z<=5;z++)post(x,z,27,z%3==0?27:29,m.stone);
        flag(16,2,26,1);
        for(int x=-22;x<=7;x++){
            int front=8-max(0,-18-x);
            post(x,front,1,7,m.stone);
            if(floorMod(x,4)==0)post(x,front,3,5,IRON_BARS);
            post(x,-6,1,7,m.field);
            box(x,8,-6,x,8,front,m.trim);
            if(abs(x+10)>5)post(x,front,9,x%3==0?9:11,m.tile);
        }
        merlons(-22,7,-6,8);
        box(-13,9,1,-7,10,7,m.post);
        box(-11,11,0,-9,12,9,m.boards);
        box(-10,13,-1,-10,13,13,m.post);
        box(-10,14,2,-10,14,13,STRIPPED_BIRCH_LOG);
        b(-10,14,14,POLISHED_DEEPSLATE);
        for(int i=-9;i<=9;i++){
            int d=abs(i),v=9-d/3;
            box(-10+i,12,v,-10+i,13,v+1,m.post);
            if(d%3==0)b(-10+i,13,v,WAXED_CUT_COPPER);
            box(-10+i,13,2+d/2,-10+i,13,3+d/2,IRON_BARS);
        }
        arms(16,14,0);
    }

    /** The caravan yard opens below a striped tensile canopy. The tower's
     * four open flues are divided by a cross-shaped baffle at roof level. */
    private void caravan(){
        foundation(-23,23,9,-7);
        hall(16,5,-4,10,0,14,m.stone,m.trim,IRON_BARS);
        hall(16,4,-2,8,14,25,m.trim,m.field,AIR);
        box(11,14,-5,21,15,11,m.trim);
        box(11,25,-3,21,26,9,m.trim);
        box(12,16,3,20,29,3,m.stone);
        box(16,16,-2,16,29,8,m.stone);
        for(int x:new int[]{12,16,20})for(int z:new int[]{-2,3,8}){
            post(x,z,15,28,m.trim);
            b(x,29,z,WAXED_OXIDIZED_CUT_COPPER);
        }
        for(int v:new int[]{-6,7})arcade(-22,v,0,4,8,9,m.trim);
        for(int x=-22;x<=10;x++){
            int t=floorMod(x+22,16);
            int rise=abs(t-8);
            for(int v=-7;v<=8;v++){
                int h=11+rise/2+abs(v)/5;
                post(x,v,h-1,h,floorMod(x,6)<3?ORANGE_WOOL:WHITE_WOOL);
                if((v==-7||v==8)&&rise==8)post(x,v,1,h+1,m.post);
                if(rise==0&&v%4==0)b(x,h-2,v,m.thread);
            }
        }
        for(int x:new int[]{-12,-6,0,6}){
            timber(x,9,7,10);
            post(x,10,7,8,CHAIN);
            b(x,6,10,WAXED_CUT_COPPER);
            box(x-1,5,9,x+1,5,11,WAXED_WEATHERED_CUT_COPPER);
            b(x,4,10,IRON_BARS);
        }
        arms(16,12,0);
    }

    /** Leaded honeycomb windows and three low faceted roofs. The centre
     * chamber is set forward, casting a deep shadow over the archivolt. */
    private void apiary(){
        foundation(-21,21,8,-7);
        for(int i=-1;i<=1;i++){
            int x=i*14,r=i==0?7:5,at=i==0?3:-1,top=i==0?17:i<0?8:11;
            lantern(x,at,r,0,top,m.trim,YELLOW_STAINED_GLASS);
            for(int z=at-r+1;z<=at+r-1;z++){
                if(z==at&&i==0)continue;
                if(abs(z)>3&&abs(z-at)<=r-2)post(x,z,1,top-2,HONEYCOMB_BLOCK);
            }
            for(int d=-2;d<=2;d++){
                post(x+d,at+r,1,2,m.field);
                if(i!=0)b(x+d,top-1,at+r+1,m.tile);
            }
            int cap=spire(x,at,r+1,top,i==0?8:5,m.tile);
            post(x,at,cap+1,cap+2,m.trim);
            b(x,cap+3,at,SHROOMLIGHT);
            if(i!=0)arms(x,12,0);
        }
        // Each little light is edged individually rather than a flat pane.
        for(int i=-1;i<=1;i++)for(int j=0;j<3;j++){
            int x=i*4,y=5+4*j+abs(i)*2;
            for(int a=-2;a<=2;a++)for(int b=-2;b<=2;b++){
                int d=max(abs(a),abs(b));
                if(abs(a)+abs(b)>3)continue;
                Block glass=i==0&&j==1?SHROOMLIGHT:(i+j)%2==0?ORANGE_STAINED_GLASS:YELLOW_STAINED_GLASS;
                b(x+a,y+b,10,d==2?m.trim:glass);
            }
        }
    }

    /** The exchange faces both lanes. Merchants have a second, smaller
     * arch under the western counting room. One roof covers both entrances. */
    private void exchange(){
        foundation(-26,25,9,-8);
        hall(-17,6,-7,8,0,12,m.stone,m.trim,LIGHT_BLUE_STAINED_GLASS);
        hall(17,6,-7,8,0,12,m.stone,m.trim,LIGHT_BLUE_STAINED_GLASS);
        for(int z:new int[]{-7,8})arcade(-12,z,0,4,6,12,m.trim);
        for(int z:new int[]{-8,9}){
            beam(-24,12,z,24);
            for(int x=-21;x<=21;x+=6){
                post(x,z,1,11,m.trim);
                post(x,z+Integer.signum(z),1,2,m.carving);
                post(x,z+Integer.signum(z),10,11,m.carving);
            }
        }
        box(-23,12,-7,23,12,8,m.trim);
        for(int z=-9;z<=10;z++){
            int slope=min(z+9,10-z);
            for(int x=-25;x<=25;x++){
                int y=14+min(slope,25-abs(x))/2;
                post(x,z,y-1,y,slope==0?m.trim:BRICKS);
            }
        }
        // Raised pediment and gilt anchor in front of the traders' loggia.
        for(int x=-10;x<=10;x++){
            int y=16+(10-abs(x))*2/3;
            post(x,9,12,y,m.stone);
            post(x,10,y-1,y,m.trim);
            post(x,11,y,y+1,BRICKS);
        }
        for(int x=-5;x<=5;x++){
            int a=abs(x);
            post(x,10,5+a/2,13,a==5?m.trim:CYAN_TERRACOTTA);
            post(x,11,6+a/2,7+a/2,GOLD_BLOCK);
            if(a<4)b(x,12,11,GOLD_BLOCK);
            if(a==5)b(x,10,11,GOLD_BLOCK);
        }
        post(0,11,7,14,GOLD_BLOCK);
        for(int x:SIDES)post(x,11,14,17,GOLD_BLOCK);
        b(0,17,11,GOLD_BLOCK);
        // Stone half-arches frame the pedestrian opening. No central pier
        // encroaches on the cart road or the smaller lane.
        for(int x:new int[]{-21,-13,14,21}){
            if(!f.hit(sign*x,10,sign*x,10))continue;
            int g=f.ground(sign*x,10)-f.h;
            post(x,10,g,3,m.trim);
            b(x,-6,10,m.carving);
        }
        flag(17,1,17,1);
    }

    /** The meridian circle is an open instrument, not an opaque disk.
     * A smaller observatory dome sits off the main sight line. */
    private void stars(){
        foundation(-24,25,8,-8);
        lantern(-16,2,7,0,12,m.trim,m.stone);
        for(int x=-23;x<=-9;x++)for(int z=-5;z<=9;z++){
            int a=x+16,d=z-2,r=a*a+d*d;
            if(r>49)continue;
            int cap=14+(int)sqrt(49-r);
            post(x,z,13,cap,a==0||d==0?m.tile:WAXED_WEATHERED_CUT_COPPER);
            if(a==0&&d>2)post(x,z,15,cap,IRON_BARS);
        }
        for(int z:new int[]{-6,7}){
            arcade(-9,z,0,5,6,8,m.trim);
            for(int x=-9;x<=21;x++)if(x%3!=0)b(x,9,z,m.stone);
        }
        box(-9,8,-6,21,8,7,m.field);
        box(-6,9,-5,16,10,6,m.trim);
        box(-3,11,-4,13,12,5,m.stone);
        box(2,13,-1,8,15,3,m.trim);
        for(int a=-10;a<=10;a++)for(int b=-10;b<=10;b++){
            int r=a*a+b*b;
            if(r>=79&&r<=106){
                b(5+a,24+b,1,WAXED_CUT_COPPER);
                b(5,24+b,1+a,WAXED_WEATHERED_CUT_COPPER);
                b(5+a,24,1+b,m.trim);
            }
        }
        for(int i=-7;i<=7;i++){
            post(5+i,1,23+i,24+i,m.post);
            b(5+i,24,1,m.trim);
        }
        post(5,1,14,35,m.trim);
        box(4,23,0,6,25,2,GOLD_BLOCK);
        b(5,36,1,SHROOMLIGHT);
        for(int x:new int[]{-6,12,18})light(x,7,4,7);
        arms(-16,13,0);
    }

    /** A narrow beacon basket behind a projecting spur. A hinged pair of
     * arms on the opposite parapet relays the watch signal down the bay. */
    private void signal(){
        foundation(-22,24,8,-7);
        for(int i=0;i<=2;i++){
            int half=7-2*i,y=i*7;
            hall(16,half,-half+2,half+3,y,y+7,i==1?m.field:m.stone,m.trim,IRON_BARS);
            box(15-half,y+7,1-half,17+half,y+7,4+half,m.trim);
        }
        for(int x=-4;x<=4;x++)for(int z=-4;z<=4;z++){
            int r=x*x+z*z;
            if(r>19)continue;
            int i=16+x,j=2+z;
            if(r<=12)b(i,22,j,POLISHED_BLACKSTONE_BRICKS);
            if(r>=11){
                b(i,23,j,WAXED_CUT_COPPER);
                if((x+z)%2==0)post(i,j,24,27,IRON_BARS);
                b(i,27,j,WAXED_CUT_COPPER);
            }else{
                int flame=26+(r<3?5:r<7?3:0)+(x*3+z*2+9)%3;
                post(i,j,23,flame,r<5?SHROOMLIGHT:ORANGE_STAINED_GLASS);
            }
        }
        for(int z:new int[]{-5,5}){
            arcade(-19,z,0,4,7,8,m.trim);
            for(int x=-19;x<=9;x++)if(x%4!=0)post(x,z,9,10,m.stone);
        }
        box(-19,8,-5,9,8,5,m.stone);
        post(-11,1,9,26,m.post);
        post(-12,1,9,19,m.post);
        post(-10,1,9,19,m.post);
        for(int s:SIDES){
            int hinge=s<0?15:20;
            for(int i=0;i<=7;i++){
                int y=hinge+i/2;
                post(-11+s*i,2,y-1,y,i>=4?i==5?WHITE_WOOL:m.cloth:m.boards);
            }
            b(-11,hinge,3,WAXED_CUT_COPPER);
        }
        flag(-11,1,26,-1);
        arms(16,13,0);
    }
}
