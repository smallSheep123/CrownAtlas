package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;

import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HANGING;

/** Fixed-width monuments. The datum is the top paved block. All offsets
 * below are local to the plinth; the four approach lanes remain clear. */
final class ForumLandmark {
    private static final int[] SIDES={-1,1};
    private final Painter p;
    private final int x,y,z,tier;

    static void paint(Painter p,CityPlan city,int x,int y,int z){
        if(!p.intersects(x-2,z-2,x+2,z+2))return;
        new ForumLandmark(p,city,x,y,z);
    }

    private ForumLandmark(Painter p,CityPlan city,int x,int y,int z){
        this.p=p;this.x=x;this.y=y;this.z=z;
        tier=switch(city.rank){case KEEP->0;case CITY->1;case CAPITAL->2;};
        switch(city.style){
            case RED -> clock();
            case RIVER -> windlass();
            case FIR -> shrine();
            case IRON -> hammer();
            case FROST -> brazier();
            case BAY -> seaMark();
            case SAND -> spring();
            case MAPLE -> lanternHouse();
            case GRAIN -> scales();
        }
    }

    private void set(int u,int h,int v,Block b){p.set(x+u,y+h,z+v,b);}
    private void post(int u,int v,int bottom,int top,Block b){
        if(bottom<=top)p.box(x+u,y+bottom,z+v,x+u,y+top,z+v,b);
    }
    private void plate(int h,int r,Block b){p.box(x-r,y+h,z-r,x+r,y+h,z+r,b);}
    private void chamfer(int h,Block b){
        p.box(x-1,y+h,z-2,x+1,y+h,z+2,b);
        p.box(x-2,y+h,z-1,x+2,y+h,z+1,b);
    }
    private void lamp(int u,int h,int v){
        p.set(x+u,y+h,z+v,LANTERN.defaultBlockState().setValue(HANGING,true));
    }
    private void column(int from,int to,Block b){post(0,0,from,to,b);}
    private void hub(int h,Block b){
        for(int s:SIDES){
            set(s,h,0,b);set(0,h,s,b);
        }
        set(0,h,0,b);
    }

    private void clock(){
        int face=9+3*tier;
        chamfer(1,STONE_BRICKS);plate(2,1,ANDESITE);
        for(int i=3;i<face-2;i++){
            plate(i,1,i%4==0?STRIPPED_DARK_OAK_WOOD:CALCITE);
            for(int a:SIDES)for(int b:SIDES)set(a,i,b,STRIPPED_SPRUCE_LOG);
            if(i%4==1)chamfer(i,BRICKS);
        }
        plate(face-2,2,RED_NETHER_BRICKS);
        for(int h=-1;h<=1;h++)plate(face+h,2,h==0?GLOWSTONE:STRIPPED_DARK_OAK_WOOD);
        for(int s:SIDES){
            for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++){
                Block dial=i==0&&j==0?GOLD_BLOCK:i==0&&j>0||i==s&&j==0?BLACKSTONE:OCHRE_FROGLIGHT;
                set(i,face+j,2*s,dial);set(2*s,face+j,-i,dial);
            }
            for(int t:SIDES)post(2*s,2*t,face-1,face+1,DARK_OAK_LOG);
        }
        plate(face+2,2,BRICKS);
        for(int a:SIDES)for(int b:SIDES)post(a,b,face+3,face+6,STRIPPED_DARK_OAK_LOG);
        column(face+4,face+5,GOLD_BLOCK);column(face+6,face+6,CHAIN);
        column(face+3,face+3,POLISHED_BLACKSTONE);
        plate(face+7,2,RED_NETHER_BRICKS);plate(face+8,1,BRICKS);hub(face+9,BRICKS);
        column(face+10,face+12,DARK_OAK_FENCE);set(0,face+13,0,GOLD_BLOCK);
        if(tier==2){set(1,face+12,0,RED_WOOL);set(2,face+12,0,WHITE_WOOL);}
    }

    private void windlass(){
        int axle=6+tier,beam=axle+3;
        chamfer(1,COBBLESTONE);chamfer(2,MOSSY_STONE_BRICKS);plate(2,1,WATER);
        for(int a:SIDES){
            post(2*a,0,2,beam,DARK_OAK_LOG);
            post(2*a,1,2,4,STRIPPED_SPRUCE_LOG);
            set(2*a,axle,1,WAXED_COPPER_BLOCK);
            set(2*a,axle+1,1,DARK_OAK_PLANKS);
            set(2*a,axle+1,0,DARK_OAK_PLANKS);
        }
        for(int i=-2;i<=2;i++){
            p.set(x+i,y+axle,z,STRIPPED_OAK_LOG.defaultBlockState().setValue(AXIS,Direction.Axis.X));
            p.set(x+i,y+beam,z,DARK_OAK_LOG.defaultBlockState().setValue(AXIS,Direction.Axis.X));
        }
        column(4,axle-1,CHAIN);set(0,3,0,STRIPPED_SPRUCE_LOG);
        for(int i=-2;i<=2;i++){
            int h=beam+2-Math.abs(i);
            p.box(x-2,y+h,z+i,x+2,y+h,z+i,h==beam?DARK_OAK_WOOD:DARK_PRISMARINE);
            if(h>beam)p.box(x-2,y+h-1,z+i,x+2,y+h-1,z+i,SPRUCE_PLANKS);
        }
        for(int a:SIDES)lamp(a,beam-1,-2);
        if(tier==2){
            post(0,0,beam+3,beam+6,SPRUCE_FENCE);
            set(1,beam+6,0,CYAN_WOOL);set(2,beam+6,0,WHITE_WOOL);
        }
    }

    private void shrine(){
        int eave=8+tier*2;
        chamfer(1,SMOOTH_QUARTZ);
        for(int a:SIDES)for(int b:SIDES){
            post(a,b,2,eave,QUARTZ_PILLAR);
            set(a,3,b,PRISMARINE_BRICKS);
            set(a,eave-1,b,WAXED_WEATHERED_CUT_COPPER);
            if(tier==2){
                set(2*a,eave,b,GOLD_BLOCK);
                post(2*a,b,eave+1,eave+3,WAXED_OXIDIZED_CUT_COPPER);
            }
        }
        hub(2,PRISMARINE_BRICKS);column(3,4,CHISELED_QUARTZ_BLOCK);
        set(0,5,0,SEA_LANTERN);set(0,6,0,CYAN_STAINED_GLASS);
        column(7,eave-1,CHAIN);chamfer(eave,WAXED_WEATHERED_CUT_COPPER);
        for(int s:SIDES){lamp(0,eave-1,s*2);lamp(s*2,eave-1,0);}
        for(int i=1;i<=4;i++)plate(eave+i,1,i==1?PRISMARINE_BRICKS:WAXED_OXIDIZED_CUT_COPPER);
        for(int i=5;i<=8;i++)hub(eave+i,WAXED_WEATHERED_CUT_COPPER);
        column(eave+9,eave+12,WAXED_OXIDIZED_CUT_COPPER);
        set(0,eave+13,0,GOLD_BLOCK);
    }

    private void hammer(){
        int h=8+2*tier;
        chamfer(1,POLISHED_BLACKSTONE_BRICKS);
        plate(2,1,BRICKS);
        for(int i=3;i<h;i++){
            hub(i,i%4==2?WAXED_CUT_COPPER:DEEPSLATE_TILES);
            for(int a:SIDES)for(int b:SIDES)set(a,i,b,i%3==0?SHROOMLIGHT:BRICKS);
        }
        // Monumental anvil, then a raised hammer on an oblique haft.
        plate(h,1,POLISHED_DEEPSLATE);column(h+1,h+2,IRON_BLOCK);
        p.box(x-2,y+h+3,z-1,x+1,y+h+4,z+1,POLISHED_BLACKSTONE);
        set(2,h+4,0,POLISHED_BLACKSTONE);
        for(int i=0;i<=4;i++)post(i/2-1,0,h+5+i,h+6+i,STRIPPED_DARK_OAK_LOG);
        p.box(x-1,y+h+10,z-1,x+2,y+h+11,z+1,IRON_BLOCK);
        p.box(x,y+h+10,z-1,x,y+h+11,z+1,WAXED_CUT_COPPER);
        if(tier==2)for(int i:SIDES){
            post(2*i,0,2,h-1,DEEPSLATE_BRICKS);
            set(2*i,h,0,SHROOMLIGHT);
        }
    }

    private void brazier(){
        int h=5+2*tier;
        chamfer(1,COBBLED_DEEPSLATE);
        for(int i=2;i<=h;i++)hub(i,i%3==0?CHISELED_STONE_BRICKS:STRIPPED_SPRUCE_LOG);
        for(int a:SIDES)for(int b:SIDES){
            post(a,b,2,h-1,SPRUCE_LOG);set(a,h,b,IRON_BLOCK);
            post(2*a,b,h+2,h+4,DEEPSLATE_BRICKS);
            set(2*a,h+5,b,SOUL_LANTERN);
        }
        plate(h+1,1,BLACKSTONE);chamfer(h+2,POLISHED_DEEPSLATE);
        plate(h+3,1,SHROOMLIGHT);hub(h+4,OCHRE_FROGLIGHT);
        column(h+5,h+7,ORANGE_STAINED_GLASS);
        set(0,h+5,1,SHROOMLIGHT);set(-1,h+5,0,ORANGE_STAINED_GLASS);
        set(1,h+6,0,YELLOW_STAINED_GLASS);
        if(tier==2)column(h+8,h+9,YELLOW_STAINED_GLASS);
    }

    private void seaMark(){
        int h=10+tier*3;
        chamfer(1,SMOOTH_SANDSTONE);plate(2,1,CUT_SANDSTONE);
        for(int i=3;i<6;i++)hub(i,i==4?WARPED_PLANKS:CALCITE);
        column(6,h+3,STRIPPED_BIRCH_LOG);
        p.box(x-2,y+h,z,x+2,y+h,z,DARK_OAK_PLANKS);
        // Two unequal sails leave the mast and its lantern visible at dusk.
        for(int a:SIDES){
            for(int i=1;i<=2;i++){
                int low=(a<0?6:8)+i-1;
                post(i*a,0,low,h-1,i==2?BLUE_WOOL:WHITE_WOOL);
            }
            lamp(2*a,a<0?6:8,0);
        }
        plate(h+2,1,BRICKS);
        column(h+3,h+5,SEA_LANTERN);
        for(int a:SIDES)for(int b:SIDES)post(a,b,h+3,h+5,WARPED_FENCE);
        plate(h+6,1,BRICKS);set(0,h+7,0,GOLD_BLOCK);
    }

    private void spring(){
        int basins=2+tier;
        plate(1,2,CUT_SANDSTONE);
        for(int i=0;i<basins;i++){
            int h=2+i*4;
            if(i>0)plate(h-1,1,RED_SANDSTONE);
            chamfer(h,SMOOTH_SANDSTONE);
            // Water is contained on all four sides, including at chunk edges.
            plate(h,1,WATER);
            post(0,0,h,h+3,CHISELED_SANDSTONE);
            for(int a:SIDES){set(0,h,2*a,WAXED_CUT_COPPER);set(2*a,h,0,WAXED_CUT_COPPER);}
        }
        int h=2+basins*4;
        hub(h,WAXED_OXIDIZED_CUT_COPPER);
        set(0,h+1,0,SEA_LANTERN);set(0,h+2,0,GOLD_BLOCK);
    }

    private void scales(){
        int beam=8+2*tier;
        chamfer(1,MUD_BRICKS);plate(2,1,STRIPPED_OAK_WOOD);
        column(3,beam+3,DARK_OAK_LOG);
        p.box(x-2,y+beam,z,x+2,y+beam,z,WAXED_CUT_COPPER);
        set(0,beam,0,GOLD_BLOCK);set(0,beam+4,0,LANTERN);
        for(int a:SIDES){
            int h=4+(a==1?0:2);
            post(2*a,0,h+1,beam-1,CHAIN);
            p.box(x+2*a,y+h,z-1,x+2*a,y+h,z+1,STRIPPED_OAK_WOOD);
            for(int b:SIDES)set(2*a,h+1,b,a>0?HAY_BLOCK:WAXED_CUT_COPPER);
        }
        if(tier==2){
            p.box(x,y+beam+2,z-2,x,y+beam+2,z+2,DARK_OAK_PLANKS);
            for(int b:SIDES){post(0,2*b,beam,beam+1,YELLOW_WOOL);lamp(0,beam-1,2*b);}
        }
    }

    private void lanternHouse(){
        chamfer(1,STONE_BRICKS);
        for(int i=0;i<=tier+1;i++){
            int y0=2+i*5;
            for(int a:SIDES)for(int b:SIDES){
                post(a,b,y0,y0+3,STRIPPED_MANGROVE_LOG);
                set(2*a,y0+5,2*b,MANGROVE_PLANKS);
            }
            column(y0,y0+3,SHROOMLIGHT);
            plate(y0+4,2,DARK_OAK_PLANKS);plate(y0+5,1,MANGROVE_PLANKS);
            for(int s:SIDES){lamp(s*2,y0+3,0);lamp(0,y0+3,s*2);}
        }
        int roof=2+(tier+2)*5;
        column(roof,roof+3,DARK_OAK_FENCE);set(0,roof+4,0,GOLD_BLOCK);
    }
}
