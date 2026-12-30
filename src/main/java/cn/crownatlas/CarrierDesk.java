package cn.crownatlas;

import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import static cn.crownatlas.Consignment.Stage;
import static cn.crownatlas.Freight.*;

/** A private snapshot of this player's bill. Only the clerk can accept cargo.
 * K reads a copy, never a handle that can sign, collect or issue payments. */
final class CarrierDesk {
    private CarrierDesk(){}
    enum Action { TRADE, SIGN, CANCEL, TAKE, REFRESH }
    enum Reply { NONE, SIGNED, CHANGED, SAVED, ABORTED, TAKEN, CLEAR, BLOCKED }
    record Slip(long number,Good good,Cord cord,Stage stage,boolean cancelled,
                int price,int fee,int loss,int payout,int untilCast,int untilBack){
        static Slip of(Consignment.Entry item,long now){
            return item==null?null:new Slip(item.number(),item.bale().good(),item.bale().cord(),item.stage(),
                    item.cancelled(),item.price(),item.fee(),item.loss(),item.payout(),
                    (int)Math.max(0,item.depart()-now),(int)Math.max(0,item.back()-now));
        }
        void write(FriendlyByteBuf b){
            b.writeVarLong(number).writeEnum(good).writeEnum(cord).writeEnum(stage).writeBoolean(cancelled)
                    .writeByte(price).writeByte(fee).writeByte(loss).writeByte(payout);
            b.writeVarInt(untilCast).writeVarInt(untilBack);
        }
        static Slip read(FriendlyByteBuf b){
            return new Slip(b.readVarLong(),b.readEnum(Good.class),b.readEnum(Cord.class),b.readEnum(Stage.class),
                    b.readBoolean(),b.readUnsignedByte(),b.readUnsignedByte(),b.readUnsignedByte(),
                    b.readUnsignedByte(),b.readVarInt(),b.readVarInt());
        }
        Component summary(int age){
            int mins=Math.max(1,(untilBack-age+1199)/1200);
            return switch(stage){
                case OUT -> untilCast>age?msg("queued",(untilCast-age+19)/20):msg("out",mins);
                case BACK -> msg("backing",mins);
                case READY -> msg(cancelled?"ready":"waiting",SailText.port(good.home));
                case PAID -> msg("paid",label(good),payout);
                case DUE -> msg("due");
                case TAKEN -> msg("taken",label(good));
            };
        }
        Component heading(){return msg("from",msg("cord",label(cord)),label(good),SailText.port(good.home));}
        Component costs(){return msg("breakdown",price,fee,loss);}
        Component receipt(long cash){
            int net=payout-good.cost;
            return msg("net",payout,good.cost,net>0?"+"+net:Integer.toString(net),cash);
        }
    }
    record Page(Slip active,Slip report,Reply reply){
        static Page of(VoyageBook b,UUID who,long now,Reply choice){
            var accounts=b.consignment;
            if(!accounts.used()&&choice==Reply.NONE)return EMPTY;
            return new Page(Slip.of(accounts.active(who),now),Slip.of(accounts.report(who),now),choice);
        }
        boolean present(){return active!=null||report!=null;}
        void write(FriendlyByteBuf b){
            b.writeNullable(active,(buf,row)->row.write(buf));
            b.writeNullable(report,(buf,row)->row.write(buf));
            b.writeEnum(reply);
        }
        static Page read(FriendlyByteBuf b){
            return new Page(b.readNullable(Slip::read),b.readNullable(Slip::read),b.readEnum(Reply.class));
        }
    }
    static final Page EMPTY=new Page(null,null,Reply.NONE);
    static Component label(Enum<?> item){
        return Component.translatable("journey.crownatlas.freight."+item.name().toLowerCase(java.util.Locale.ROOT));
    }
    static Component msg(String suffix,Object...args){
        return Component.translatable("journey.crownatlas.carrier."+suffix,args);
    }
    static void notify(ServerLevel level,Consignment.Entry entry){
        var player=level.getServer().getPlayerList().getPlayer(entry.owner());
        if(player==null)return;
        var s=Slip.of(entry,entry.back());
        player.displayClientMessage(s.summary(0).copy().append("  ").append(msg("reportKey",EscortWire.key())),false);
    }
    static Reply issue(VoyageBook b,UUID who,FreightWire.View view,long revision,Action op,int row,long real){
        long item;
        if(op==Action.SIGN){
            if(row<0||row>=view.rows().size())return Reply.CHANGED;
            var line=view.rows().get(row);
            if(line.buying()||line.good().home!=view.port()||view.page().active()!=null)return Reply.BLOCKED;
            item=line.serial();
        }else{
            var live=view.page().active();
            if(live==null||live.good().home!=view.port())return Reply.CHANGED;
            item=live.number();
        }
        if(!b.consign(who,view.port(),op,item,revision,b.travelTime(real)))
            return op==Action.TAKE?Reply.CLEAR:Reply.CHANGED;
        var active=b.consignment.active(who);
        return switch(op){
            case SIGN -> Reply.SIGNED;
            case CANCEL -> active==null?Reply.ABORTED:Reply.SAVED;
            case TAKE -> Reply.TAKEN;
            default -> Reply.CHANGED;
        };
    }
}
