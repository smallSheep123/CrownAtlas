package cn.crownatlas;

import cn.crownatlas.SettlementPlan.Use;
import net.minecraft.world.level.block.Block;
import static cn.crownatlas.HouseFrame.*;
import static cn.crownatlas.HouseHall.BOTH;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static java.lang.Math.*;

/** Street fronts of the silver court and the harbour towns. Work within
 * the two-block stoop. Keep the central walk, glazing and sign tie clear. */
final class HouseRowPorch {
    private HouseRowPorch(){}

    static void paint(HouseRow r,boolean balcony){
        if(r.f.tradition==Tradition.FIR)fir(r,balcony);
        else bay(r,balcony);
        if(r.plot.use()==Use.WEAVE)clothier(r);
    }

    // One loom, a low counter with hinged fronts and a short cloth shade.
    // Retain the barrel at the far end of the original shop display.
    private static void clothier(HouseRow r){
        HouseFrame f=r.f;
        int start=2-r.half,v=r.b+2;
        boolean bay=f.tradition==Tradition.BAY;
        f.fill(start,1,v,-2,1,v,flap(SPRUCE_TRAPDOOR,f.front));
        f.put(-3,2,v-1,LOOM.defaultBlockState().setValue(HORIZONTAL_FACING,f.front));
        f.put(-3,3,v-1,WHITE_CARPET);
        f.put(-2,2,v-1,bay?CYAN_CARPET:GREEN_CARPET);
        f.fill(start,4,v,-3,4,v,bay?CYAN_WOOL:GREEN_WOOL);
        f.put(-2,4,v,WHITE_WOOL);
    }

    // A raised stone lintel between the two display windows. The copper
    // coping follows the silhouette of the entrance or the tall buttress.
    private static void fir(HouseRow r,boolean balcony){
        HouseFrame f=r.f;
        int end=r.half-1,v=r.b+2;
        Block stone=r.poor?ANDESITE:SMOOTH_QUARTZ;
        Block pillar=r.poor?STRIPPED_SPRUCE_LOG:QUARTZ_PILLAR;
        Block cap=r.poor?SPRUCE_STAIRS:WAXED_WEATHERED_CUT_COPPER_STAIRS;
        Block lintel=r.poor?SPRUCE_PLANKS:WAXED_OXIDIZED_CUT_COPPER;
        Use trade=r.plot.use();
        boolean hood=r.shop?trade!=Use.STORE:r.variant==1||r.variant==5;
        boolean recessed=!r.shop&&!balcony&&!hood;
        boolean buttress=!r.poor&&(balcony&&(r.shop||r.variant==2)||r.top>=10&&trade==Use.STORE);
        for(int side:BOTH){
            int x=side*end;
            // On the modest houses the porch recedes as far as the
            // existing bench. The roof springs from a stone corbel.
            int pier=recessed?v-1:v;
            f.put(x,1,pier,POLISHED_DIORITE);
            f.fill(x,2,pier,x,3,pier,pillar);
            if(recessed)f.put(x,3,v,stair(QUARTZ_STAIRS,f.face(-1),true));
            f.fill(x,4,v-1,x,4,v,stone);
            for(int i=2;i<end;i++){
                f.put(i*side,4,v,stone);
                f.put(i*side,4,v-1,stone);
            }
            if(buttress){
                f.fill(x,5,v,x,8,v,pillar);
                f.fill(x,9,v-1,x,9,v,stone);
                f.put(x-side,9,v,stair(cap,f.edge(side),false));
                f.put(x,10,v,stair(cap,f.face(-1),false));
            }else if(balcony)f.put(x,5,v,stone);
            else f.put(x,5,v,stair(cap,f.edge(-side),false));
            if(!balcony){
                for(int i=3;i<end;i++)f.put(i*side,5,v,stair(cap,f.face(-1),false));
            }
        }
        // A raised lintel spans the door and both jambs. The shop sign
        // keeps its full stone anchor just outside this span.
        f.fill(-1,4,v,1,4,v,top(r.poor?SPRUCE_SLAB:SMOOTH_QUARTZ_SLAB));
        if(balcony){
            // Carry the lower piers straight up through the railing.
            f.fill(-end,5,v-1,end,5,v-1,stone);
            f.fill(1-end,5,v,end-1,5,v,stone);
            f.fill(1-end,6,v,end-1,6,v,rail(IRON_BARS,f.side));
            for(int side:BOTH){
                int x=side*end;
                f.put(x,6,v-1,r.poor?ANDESITE:CHISELED_QUARTZ_BLOCK);
                if(!buttress){
                    f.put(x,6,v,pillar);
                    f.put(x,7,v,r.poor?SPRUCE_SLAB:WAXED_WEATHERED_CUT_COPPER_SLAB);
                }
            }
            // A stone newel below the upper entrance. The open door and
            // clear landing at v-1 are one block behind this rail.
            if(!r.poor)f.put(0,6,v,CHISELED_QUARTZ_BLOCK);
        }else{
            for(int u=-2;u<=2;u++){
                int peak=hood?7-abs(u):5;
                if(peak>5)f.fill(u,5,v,u,peak-1,v,stone);
                if(u==0)f.put(0,peak,v,hood&&!r.poor?WAXED_OXIDIZED_CUT_COPPER_SLAB:lintel);
                else f.put(u,peak,v,stair(cap,f.edge(-u),false));
            }
            if(hood&&!r.poor)f.put(0,6,v,CHISELED_QUARTZ_BLOCK);
        }
        for(int y=5;y<r.top;y+=5){
            boolean landing=balcony&&y==5;
            for(int side:BOTH){
                int x=side*end;
                // Set the side lights back between the deep stone jambs.
                // Keep the full width of each original pane in the wall.
                f.fill(x,y+2,v-1,x,y+4,v-1,pillar);
                if(!landing){
                    f.fill(side,y+2,v-1,side,y+4,v-1,stone);
                    f.fill(side,y+1,v-1,x,y+1,v-1,top(r.poor?SPRUCE_SLAB:POLISHED_DIORITE_SLAB));
                }
                f.fill(side*2,y+4,v-1,x-side,y+4,v-1,top(r.poor?SPRUCE_SLAB:SMOOTH_QUARTZ_SLAB));
                if(y+5<r.attic)f.put(x,y+5,v-1,stone);
            }
        }
        if(r.shop){
            switch(trade){
                case BAKE -> {
                    // A brick warming counter and its stack on the
                    // outside pier leave the serving window in use.
                    f.put(end-1,1,v-1,BRICKS);
                    f.put(end-1,2,v-1,CAKE);
                    int shoulder=min(8,r.top);
                    f.fill(end,1,v,end,shoulder,v,BRICKS);
                    f.put(end,shoulder+1,v,BRICK_WALL);
                    f.put(end,shoulder+2,v,BRICK_SLAB);
                }
                case STORE -> {
                    f.put(end-1,1,v-1,SPRUCE_PLANKS);
                    f.put(end-1,2,v-1,POTTED_SPRUCE_SAPLING);
                }
            }
        }
    }

    /** The harbour houses carry a continuous loading gallery. The dark
     * timber horses bear a shallow deck, with shutters and retractable
     * shades set between them on the sunny side of the building. */
    private static void bay(HouseRow r,boolean balcony){
        HouseFrame f=r.f;
        int end=r.half-1,v=r.b+2;
        Use trade=r.plot.use();
        boolean crane=trade==Use.STORE&&balcony;
        boolean sail=trade==Use.BAKE||trade==Use.HOME&&r.variant==0;
        boolean covered=trade==Use.WEAVE||trade==Use.HOME&&r.variant>=4;
        Block wood=r.poor?SPRUCE_LOG:STRIPPED_SPRUCE_LOG;
        Block cloth=trade==Use.BAKE?YELLOW_WOOL:BLUE_WOOL;
        for(int side:BOTH){
            int x=side*end;
            f.put(x,1,v,CUT_SANDSTONE);
            f.fill(x,2,v,x,4,v,wood);
            f.put(x-side,4,v,stair(DARK_OAK_STAIRS,f.edge(side),true));
            f.fill(x,4,v-1,x,4,v,axis(STRIPPED_DARK_OAK_LOG,f.front));
        }
        // Recess the joists behind the deck edge. Only the sign needs
        // a projecting beam. The lamp hangs from the inner row.
        for(int side:BOTH)f.put(side*2,4,v-1,axis(STRIPPED_DARK_OAK_LOG,f.front));
        if(r.shop)f.put(2,4,v,axis(STRIPPED_DARK_OAK_LOG,f.front));
        if(sail){
            // Cloth tacked up on the ends. The striped folds stop above
            // the sign hook and the three open files at the threshold.
            for(int u=1-end;u<end;u++){
                Block b=floorMod(u+r.variant,4)<2?cloth:WHITE_WOOL;
                if(u!=2||!r.shop)f.put(u,4,v,b);
            }
        }
        if(balcony){
            Block fence=r.poor?SPRUCE_FENCE:WARPED_FENCE;
            f.fill(-end,5,v-1,end,5,v,SPRUCE_PLANKS);
            f.fill(1-end,6,v,end-1,6,v,rail(fence,f.side));
            for(int side:BOTH){
                int x=side*end;
                f.put(x,6,v-1,rail(fence,f.front));
                f.put(x,6,v,wood);
                if(covered){
                    // The drying rack rests on slender uprights over the newels.
                    f.fill(x,7,v,x,8,v,SPRUCE_FENCE);
                    f.put(x-side,8,v,stair(DARK_OAK_STAIRS,f.edge(side),true));
                }else f.put(x,7,v,SPRUCE_SLAB);
                if(!sail&&trade==Use.HOME&&r.variant%2==(side<0?0:1))
                    f.put(x-side,6,v,CHISELED_SANDSTONE);
            }
        }else{
            for(int u=-end;u<=end;u++)
                f.put(u,5,v,stair(r.roof.stairs(),f.face(-1),false));
        }
        // Two broad shuttered openings below a level sunshade. The upper
        // tie can project a loading jib without altering the roof profile.
        if(covered&&balcony)f.fill(1-end,9,v,end-1,9,v,DARK_OAK_SLAB);
        for(int y=5;y<r.top;y+=5)for(int side:BOTH){
            int x=side*end;
            boolean landing=balcony&&y==5;
            f.fill(x,y+2,v-1,x,y+3,v-1,flap(WARPED_TRAPDOOR,f.front));
            if(!landing){
                f.fill(side,y+2,v-1,side,y+3,v-1,flap(WARPED_TRAPDOOR,f.front));
                f.fill(side*2,y+1,v-1,x-side,y+1,v-1,top(SMOOTH_SANDSTONE_SLAB));
            }
            f.fill(side,y+4,v-1,landing&&covered?x-side:x,y+4,v-1,top(ACACIA_SLAB));
            if(landing&&covered){
                f.fill(x,9,v-1,x,9,v,axis(wood,f.front));
            }else if(landing&&trade==Use.HOME&&(r.variant==0||r.variant==3)){
                for(int i=1;i<=end;i++){
                    int u=side*i;
                    if(i==1||i==end)f.put(u,y+4,v,axis(wood,f.front));
                    else f.put(u,y+4,v,(i&1)==0?WHITE_WOOL:cloth);
                }
            }
        }
        if(crane){
            int u=1-end;
            f.fill(u,9,v-1,u,9,v,axis(STRIPPED_DARK_OAK_LOG,f.front));
            f.put(u,8,v,CHAIN);
            f.put(u,7,v,STRIPPED_OAK_LOG);
            f.put(u,6,v,STRIPPED_DARK_OAK_LOG);
            f.put(end-1,1,v-1,DRIED_KELP_BLOCK);
            f.put(end-1,2,v-1,SPRUCE_SLAB);
        }else if(trade==Use.BAKE){
            f.put(end-1,1,v-1,BRICKS);
            f.put(end-1,2,v-1,CAKE);
        }
    }
}
