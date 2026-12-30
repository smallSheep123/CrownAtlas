package cn.crownatlas;

import net.minecraft.core.Direction;
import static cn.crownatlas.HarbourPlan.*;
import static cn.crownatlas.Port.PIER;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** The fork points to the merchant berth. The lamp marks the pier,
 * with the harbour name on the seaward side of the landing. */
final class DockNotices {
    static final int POST=SLIP+3;
    static final String GO="商船泊位",BOARD="登船跳板",STATUS="暂不开航";
    static String sea(int id){return id<4?"镜潮内海":id<6?"北岸":"南岸";}
    private DockNotices(){}

    private static void panel(Port b,int u,int v,Direction face,String line1,String line2){
        if(!b.owns(u,v))return;
        var state=SPRUCE_WALL_SIGN.defaultBlockState().setValue(HORIZONTAL_FACING,face);
        b.p.roadSign(b.plan.x(u,v),PIER+2,b.plan.z(u,v),state,RoadBoard.panel(line1,line2,""));
    }
    static void paint(Port b){
        if(!b.near(-10,171,9,10))return;
        // The boards must not depend on whether the neighbouring support
        // chunk has already been generated. Local +U is mirrored at odd piers.
        if(b.owns(-4,164)){
            b.set(-4,PIER+2,164,STRIPPED_DARK_OAK_LOG);
            b.set(-4,PIER+3,164,DARK_OAK_SLAB);
        }
        String toWater=b.left==b.out.getClockWise()?GO+" →":"← "+GO;
        panel(b,-4,163,b.in,b.plan.town,toWater);
        if(b.owns(POST,172)){
            b.set(POST,PIER+1,172,STRIPPED_SPRUCE_LOG);
            b.set(POST,PIER+2,172,STRIPPED_SPRUCE_LOG);
            b.set(POST,PIER+3,172,LANTERN);
        }
        panel(b,POST,171,b.in,BOARD,STATUS);
        panel(b,SLIP-2,LIP+1,b.out,b.plan.town,sea(b.variant));
    }
}
