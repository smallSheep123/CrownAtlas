package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Public service geometry, independent of fog, fare ledgers and the live ship.
 * Listing a stop confers no exploration, navigation or boarding rights. */
final class PacketChart {
    private PacketChart(){}
    enum Stop {
        BAY(161,SouthCourse.BAY_X,SouthCourse.BAY_Z,"chart.crownatlas.site.161"),
        VINEYARD(167,SouthLanding.X,SouthLanding.Z,"journey.crownatlas.water.vineyard"),
        SPINDLE(107,SpindleLanding.X,SpindleLanding.Z,"journey.crownatlas.spindle_landing.pier"),
        WEST(DeltaLanding.FERRY_TOWN,DeltaLanding.FERRY_X,DeltaLanding.FERRY_Z,"journey.crownatlas.delta_landing.ferry"),
        CAPE(-1,DeltaLanding.CAPE_X,DeltaLanding.CAPE_Z,"journey.crownatlas.delta_landing.cape"),
        WHITE(158,LakeSpanLanding.WHITE_X,LakeSpanLanding.WHITE_Z,"chart.crownatlas.site.158"),
        LAKE(161,LakeSpanLanding.BAY_X,LakeSpanLanding.BAY_Z,"chart.crownatlas.site.161");

        boolean lake(){return this==WHITE||this==LAKE;}

        final int town,x,z;
        private final String name;
        Stop(int town,int x,int z,String name){this.town=town;this.x=x;this.z=z;this.name=name;}
        Component title(){return Component.translatable(name);}
        boolean named(ChartScreen.Source source){
            return source.known(x,z)||town>=0&&(source.roads().bought(town)||
                    source.roads().lists(town)&&!RoadCharts.capital(town));
        }
        // Visible planks and fittings, never a speculative chunk request.
        // In particular, a legacy world may have no landing at this site.
        boolean present(Level level){
            if(lake())return LakeSpanLanding.visible(level,this==LAKE);
            if(this==SPINDLE)return SpindleLanding.visible(level);
            if(this==WEST||this==CAPE)return DeltaLanding.visible(level,this==CAPE);
            var lip=new BlockPos(x,65,z);
            var deck=block(level,lip);
            return (deck==OAK_PLANKS||deck==SPRUCE_PLANKS)&&
                    block(level,lip.offset(1,0,-9))==LADDER&&block(level,lip.offset(0,0,-9))==SPRUCE_LOG;
        }
        private static Block block(Level level,BlockPos p){
            var c=level.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);
            return c==null?null:c.getBlockState(p).getBlock();
        }
    }
    static final List<Stop> stops=List.of(Stop.values());
    record Leg(Stop from,Stop to,int minutes,int returnMinutes,List<Routes.Point> track){
        int fromStop(Stop stop){return stop==from?minutes:returnMinutes;}
        Stop other(Stop stop){return stop==from?to:stop==to?from:null;}
    }
    // Only build the sampled outbound tracks on first use of the water layer.
    // Add another service here only once it has actual two-way sailings.
    private static final class Lines {
        static final List<Leg> active=List.of(
                sample(Stop.BAY,Stop.VINEYARD,RiverReach.BAY),
                sample(Stop.VINEYARD,Stop.SPINDLE,RiverReach.VINE),
                sample(Stop.SPINDLE,Stop.WEST,RiverReach.WEST),
                sample(Stop.WEST,Stop.CAPE,RiverReach.CAPE),
                sample(Stop.WHITE,Stop.LAKE,RiverReach.SPAN));
        private static Leg sample(Stop from,Stop to,RiverReach reach){
            int last=reach.last(false);
            var track=new ArrayList<Routes.Point>();
            for(int tick=0;;tick=min(last,tick+32)){
                var p=reach.at(false,tick);
                track.add(new Routes.Point(p.x(),p.z()));
                if(tick==last)break;
            }
            return new Leg(from,to,max(1,(last+600)/1200),max(1,(reach.last(true)+600)/1200),List.copyOf(track));
        }
    }
    static List<Leg> legs(){return Lines.active;}

    static List<Component> tip(Stop here,ChartScreen.Source source){
        var lines=new ArrayList<Component>();
        if(here.named(source))lines.add(here.title());
        lines.add(Waystation.msg("water.service",Waystation.msg(here.lake()?"span.name":"lake.packet")));
        int exits=0;
        for(var leg:legs()){
            var dest=leg.other(here);
            if(dest==null)continue;
            var line=dest.named(source)?Waystation.msg("water.toward",dest.title(),leg.fromStop(here)):
                    Waystation.msg("water.unknown",leg.fromStop(here));
            lines.add(ChartScreen.text(here.lake()?(dest.x<here.x?"west":"east"):dest.z<here.z?"north":"south").copy().append("  ").append(line));
            exits++;
        }
        if(exits>1)lines.add(Waystation.msg("water.change"));
        if(here.named(source)&&(here==Stop.LAKE||here==Stop.BAY))lines.add(Waystation.msg("span.carrier"));
        if(here==Stop.WHITE&&here.named(source))lines.add(Waystation.msg("span.toward"));
        return List.copyOf(lines);
    }
}
