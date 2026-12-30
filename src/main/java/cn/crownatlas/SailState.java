package cn.crownatlas;

import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;

record SailState(int entity,UUID ship,long revision,ShipRecord.Stage stage,ShipRecord.Job job,
        int from,int to,int load,int delivered,long balance,int wage,int metres,float speed,float yaw,
        boolean manual,boolean pilotage,boolean anchor,int sail,boolean owner,boolean drill,
        int points,int threats,long options,String notice,boolean open,CrewWork.View help,int escortPay,
        boolean protection,boolean guardingCoast,int protectionPay,boolean danger) {
    boolean has(SailOrder action){return (options&action.bit())!=0;}
    void encode(FriendlyByteBuf b){
        b.writeVarInt(entity).writeUUID(ship).writeVarLong(revision).writeEnum(stage).writeEnum(job);
        b.writeByte(from);b.writeByte(to);b.writeByte(load);b.writeByte(delivered);
        b.writeVarLong(balance).writeVarInt(wage).writeVarInt(metres);
        b.writeFloat(speed);b.writeFloat(yaw);b.writeBoolean(manual);b.writeBoolean(pilotage);
        b.writeBoolean(anchor);b.writeByte(sail);b.writeBoolean(owner);b.writeBoolean(drill);
        b.writeByte(points);b.writeByte(threats);b.writeLong(options);b.writeUtf(notice,48);b.writeBoolean(open);help.write(b);b.writeByte(escortPay);
        b.writeBoolean(protection);b.writeBoolean(guardingCoast);b.writeByte(protectionPay);b.writeBoolean(danger);
    }
    static SailState decode(FriendlyByteBuf b){
        return new SailState(b.readVarInt(),b.readUUID(),b.readVarLong(),b.readEnum(ShipRecord.Stage.class),
                b.readEnum(ShipRecord.Job.class),b.readUnsignedByte(),b.readUnsignedByte(),b.readUnsignedByte(),
                b.readUnsignedByte(),b.readVarLong(),b.readVarInt(),b.readVarInt(),b.readFloat(),b.readFloat(),
                b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readUnsignedByte(),b.readBoolean(),b.readBoolean(),
                b.readUnsignedByte(),b.readUnsignedByte(),b.readLong(),b.readUtf(48),b.readBoolean(),CrewWork.View.read(b),b.readUnsignedByte(),
                b.readBoolean(),b.readBoolean(),b.readUnsignedByte(),b.readBoolean());
    }
}
