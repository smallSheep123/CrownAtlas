package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;

/** Offscreen empty transfers neither mint ships nor transfer footsteps. */
public final class PacketCallCheck {
    private static int checks,reads,journeys;
    private static void require(boolean ok){
        if(!ok)throw new AssertionError("packet call "+checks);
        checks++;
    }
    private static LakeLaunch load(CompoundTag t)throws Exception{
        var out=new java.io.ByteArrayOutputStream();
        net.minecraft.nbt.NbtIo.writeCompressed(t,out);
        reads++;
        return LakeLaunch.readSouth(net.minecraft.nbt.NbtIo.readCompressed(
                new java.io.ByteArrayInputStream(out.toByteArray())));
    }
    private static CompoundTag save(LakeLaunch boat){return boat.save(new CompoundTag());}
    public static void main(String...args)throws Exception{
        var all=java.util.Arrays.stream(PacketPier.values()).filter(p->!p.span()).toList();
        var who=UUID.randomUUID();
        for(var origin:all){
            var boat=LakeLaunch.freshSouth(origin.x+.5,origin.z+.5);
            require(PacketPier.berth(boat)==origin&&boat.idlePacket());
            require(PacketPier.near(origin.x+.5,origin.z+.5,4)==origin);
            require(PacketPier.near(origin.x+5,origin.z+.5,4)==null);
            var id=boat.ship();
            for(var to:all){
                var trip=load(save(boat));
                var run=to.from(origin);
                if(origin==to){
                    require(run==null&&!trip.callEmpty(trip.pierToken(),to,run));
                    continue;
                }
                int source=origin.ordinal(),dest=to.ordinal();
                int ticks=0;
                var here=trip.pose();
                for(int i=source;i!=dest;i+=dest>source?1:-1){
                    var leg=RiverReach.values()[dest>source?i:i-1];
                    boolean up=dest<source;
                    require(here.equals(leg.at(up,0)));
                    ticks+=leg.last(up);
                    here=leg.at(up,leg.last(up));
                }
                require(run!=null&&run.ticks()==ticks&&ticks<96000&&here.equals(run.landing()));
                var token=trip.pierToken();
                var before=save(trip);
                var view=trip.previewEmpty(token,to,run);
                require(view!=null&&PacketPier.berth(view)==to&&view.ship().equals(id)&&before.equals(save(trip)));
                require(!trip.callEmpty(null,to,run)&&!trip.callEmpty(boat.pierToken(),to,run));
                require(!trip.callEmpty(token,to,new PacketPier.Run(run.last(),run.up(),ticks-1)));
                require(!trip.callEmpty(token,origin,run)&&before.equals(save(trip)));
                require(trip.callEmpty(token,to,run));
                require(save(view).equals(save(trip))&&PacketPier.berth(trip)==to);
                require(!trip.callEmpty(token,to,run)&&!trip.callEmpty(token,origin,origin.from(to)));
                var again=load(save(trip));
                require(again.idlePacket()&&again.ship().equals(id)&&again.pose().equals(here)&&!again.hasFoot());
                require(again.start(who)&&again.sailing());
                require(!again.callEmpty(again.pierToken(),origin,origin.from(to)));
                require(again.pause(who)&&!again.callEmpty(again.pierToken(),origin,origin.from(to)));
                var back=load(save(trip));
                require(back.callEmpty(back.pierToken(),origin,origin.from(to)));
                require(PacketPier.berth(back)==origin&&back.pose().equals(boat.pose()));
                if(origin==PacketPier.SPINDLE&&to==PacketPier.GRAPE)require(ticks==17085);
                var occupied=load(save(trip));
                require(occupied.remember(who,here.x(),LakeCourse.DECK_Y,here.z()));
                require(!occupied.idlePacket()&&!occupied.callEmpty(occupied.pierToken(),origin,origin.from(to)));
                var invalid=save(trip);invalid.putInt("tick",-1);
                var bad=load(invalid);
                require(bad.locked()&&!bad.idlePacket()&&PacketPier.berth(bad)==null&&save(bad).equals(invalid));
                journeys++;
            }
        }
        var other=LakeLaunch.fresh();
        require(!other.idlePacket()&&PacketPier.berth(other)==null&&journeys==20);
        System.out.printf("PACKET_CALL_OK checks=%d transfers=%d compressed=%d%n",checks,journeys,reads);
    }
}
