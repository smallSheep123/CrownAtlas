package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static net.minecraft.world.level.block.Blocks.*;

/** Passages between existing streets, and working yards at the backs of
 * houses. The routes are surveyed on the unmodified margins after trees,
 * gardens and all the existing doors have been accounted for. */
final class StreetInfill {
    private StreetInfill(){}
    static void paint(Painter p,Routes.Town t,Tradition style){
        for(var lot:LanePlan.at(t.id())){
            if(!p.intersects(lot.left(),lot.top(),lot.right(),lot.bottom()))continue;
            int seed=lot.seed(t.id());
            for(int j=lot.start();j<lot.reach();j++)for(int k=0;k<2;k++){
                int x=lot.colX(j,k),z=lot.colZ(j,k);
                if(((x-p.x0|z-p.z0)&~15)!=0)continue;
                var c=p.cell(x,z);
                Block cover=p.localState(x,c.y()+1,z).getBlock();
                if(cover==GRASS||cover==FERN)p.set(x,c.y()+1,z,AIR);
                int roll=SettlementPlan.mix(seed,x,z)%23;
                // Handcarts wear the boards in one direction. The stone
                // threshold at each end meets the original street grade.
                boolean end=j==lot.start()||j==lot.reach()-1;
                Block face=surface(style,lot.through(),end,roll,(j+seed)&3);
                SlopingStreet.lay(p,x,z,c,face,StreetPaving.half(face));
            }
            if(!lot.through()){
                var s=new RelicSite(p,lot.centreX(),lot.centreZ(),(lot.dir()+3)&3,seed);
                YardAnnex.paint(s,style,lot.ward(),lot.home(),lot.large());
            }
        }
    }
    private static Block surface(Tradition style,boolean through,boolean end,int roll,int offset){
        if(end)return StreetPaving.trim(style);
        return switch(style){
            case RIVER -> offset==0?DARK_OAK_PLANKS:roll<3?OAK_PLANKS:SPRUCE_PLANKS;
            case MAPLE -> offset==0?POLISHED_GRANITE:roll<9?PACKED_MUD:MUD_BRICKS;
            case RED -> roll<4?BRICKS:through?COBBLESTONE:STONE_BRICKS;
            case FIR -> roll<7?POLISHED_DIORITE:STONE_BRICKS;
            case IRON -> roll<6?POLISHED_ANDESITE:DEEPSLATE_BRICKS;
            case BAY -> offset==1?CUT_SANDSTONE:roll<6?POLISHED_DIORITE:SMOOTH_SANDSTONE;
            case GRAIN -> roll<4?COBBLESTONE:through?PACKED_MUD:MUD_BRICKS;
            case FROST -> through&&offset!=2?SPRUCE_PLANKS:roll<4?DEEPSLATE_BRICKS:COBBLESTONE;
            case SAND -> roll<4?CUT_SANDSTONE:SMOOTH_SANDSTONE;
        };
    }
}
