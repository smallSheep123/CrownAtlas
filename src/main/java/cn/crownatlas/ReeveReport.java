package cn.crownatlas;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import java.util.UUID;

/** A read-only snapshot as of the greeting. Talking cannot advance a caravan,
 * start a job, or reserve a price. The two quotes match Martin's three rations. */
record ReeveReport(Component road,int today,int tomorrow,Mail mail) {
    record Mail(UUID battle,ReedPost.View report){}
    static ReeveReport at(ServerPlayer player){
        var level=player.serverLevel();
        var book=VoyageBook.get(level);
        if(book.locked())return new ReeveReport(Waystation.msg("reeve.closed"),0,0,null);
        var trip=book.bridge.journey.trip();
        long tick=level.getGameTime();
        Component notice=trip==null?Waystation.msg("bridge.ready"):switch(trip.stage()){
            case ROAD->tick<trip.time()?Waystation.msg("bridge.ready"):Waystation.msg("reeve.pending");
            case INTERCEPTED->Waystation.msg("reeve.warning");
            case CLEAR->Waystation.msg("reeve.pending");
            case RETURNING,RETREATED->Waystation.msg("reeve.return");
            case DELIVERED->Waystation.msg(trip.stolen()==0?"reeve.arrived":"reeve.short");
            case LOST->Waystation.msg("bridge.lost");
        };
        long clock=level.getDayTime();
        var letter=book.post.held(player.getUUID());
        return new ReeveReport(notice,book.grainPrice(clock),book.tomorrowGrain(clock),
                letter==null?null:new Mail(letter.battle(),letter.view()));
    }
    static void write(FriendlyByteBuf b,ReeveReport news){
        b.writeComponent(news.road).writeByte(news.today).writeByte(news.tomorrow);
        b.writeNullable(news.mail,(buf,m)->{
            buf.writeUUID(m.battle);
            ReedPost.View.write(buf,m.report);
        });
    }
    static ReeveReport read(FriendlyByteBuf b){
        return new ReeveReport(b.readComponent(),b.readUnsignedByte(),b.readUnsignedByte(),
                b.readNullable(buf->new Mail(buf.readUUID(),ReedPost.View.read(buf))));
    }
}
