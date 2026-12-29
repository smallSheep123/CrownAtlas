package cn.crownatlas;

import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.core.BlockPos;
import static net.minecraft.world.level.block.Blocks.*;
import static cn.crownatlas.AtlasSmoke.*;

/** Inspect live, promoted chunks on the integrated server. Avoid filling
 * inventories or leaving a menu open while the camera is being moved. */
final class AtlasSmokeFacilities {
    static void visit(ServerLevel level,String name){
        if(!name.equals("taproom")&&!name.equals("library"))return;
        var plan=SettlementPlan.get(name.equals("taproom")?0:2);
        int menus=0,beds=0,entities=0;
        var seen=EnumSet.noneOf(SettlementPlan.Use.class);
        for(var lot:plan.plots){
            if(Math.abs(lot.x()-plan.t.x())>80||Math.abs(lot.z()-plan.t.z())>80||!seen.add(lot.use()))continue;
            int y=Atlas.at(lot.doorX(),lot.doorZ()).y();
            int a=(lot.face()&1)==0?lot.b():lot.a(),b=lot.a()+lot.b()-a;
            Set<Block> found=new HashSet<>();
            int sleep=0;
            for(var pt:BlockPos.betweenClosed(lot.x()-a+1,y+1,lot.z()-b+1,lot.x()+a-1,y+lot.floors()*5,lot.z()+b-1)){
                var state=level.getBlockState(pt);
                var block=state.getBlock();
                found.add(block);
                if(state.hasBlockEntity()){
                    check(level.getBlockEntity(pt)!=null,"no block entity "+pt+" "+block);
                    entities++;
                }
                if(block instanceof BedBlock && state.getValue(BedBlock.PART)==BedPart.FOOT){
                    var head=pt.relative(state.getValue(BedBlock.FACING));
                    var other=level.getBlockState(head);
                    check(other.is(block)&&other.getValue(BedBlock.PART)==BedPart.HEAD,"split bed "+pt);
                    beds++;sleep++;
                }
                if(block==BARREL||block==SMOKER||block==FURNACE||block==BLAST_FURNACE||
                        block==BREWING_STAND||block==LOOM||block==ENCHANTING_TABLE||
                        block==CRAFTING_TABLE||block==SMITHING_TABLE||block==CARTOGRAPHY_TABLE){
                    check(state.getMenuProvider(level,pt.immutable())!=null,"no menu "+pt+" "+block);
                    menus++;
                }
            }
            boolean valid=switch(lot.use()){
                case HOME->sleep>=1&&found.contains(CRAFTING_TABLE)&&found.contains(FURNACE);
                case LODGE->sleep>=2&&found.containsAll(List.of(BARREL,BREWING_STAND,SMOKER));
                case ACADEMY->found.containsAll(List.of(ENCHANTING_TABLE,CARTOGRAPHY_TABLE,BOOKSHELF));
                case ARMOURY->found.containsAll(List.of(BLAST_FURNACE,SMITHING_TABLE,ANVIL));
                case WEAVE->found.contains(LOOM);
                case BAKE->found.contains(SMOKER);
                default->true;
            };
            log("ROOM "+lot.use()+" beds="+sleep+" "+lot.x()+","+lot.z()+" valid="+valid);
            check(valid,"missing facility "+lot+" "+found);
        }
        log("FACILITIES settlement="+plan.t.id()+" blocksWithEntity="+entities+" beds="+beds+" menuProviders="+menus+" uses="+seen);
    }
}
