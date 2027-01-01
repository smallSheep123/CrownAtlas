package cn.crownatlas;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.util.StringRepresentable;

/** New-world starting points share terrain, route data and the entire simulation. */
enum FirstStop implements StringRepresentable {
    MAIN("main",180), SALT("salt",-90), REDRIDGE("redridge",180),
    FROST("frost",90), REED("reed",110),
    WHEAT("wheat",90), COPPER("copper",180), SOUTHBAY("southbay",180),
    SANDFORD("sandford",0),
    VINEYARD("vineyard",-90), SPINDLE("spindle",-90),
    WESTFERRY("westferry",90), CAPE("cape",-90), WHITEPORT("whiteport",180),
    AMBERFORD("amberford",90);

    static final Codec<FirstStop> CODEC=StringRepresentable.fromEnum(FirstStop::values);
    final String id;
    final float yaw;
    FirstStop(String id,float yaw){this.id=id;this.yaw=yaw;}
    @Override public String getSerializedName(){return id;}
    boolean quay(){return this==SALT||this==FROST;}
    String seen(){return "crownatlas:"+(this==SALT?"quay":id)+"_seen";}
    BlockPos feet(){
        return switch(this){
            case MAIN -> new BlockPos(0,Atlas.at(0,64).y()+1,64);
            case SALT -> SeaBerth.start();
            case REDRIDGE -> new BlockPos(-71,152,-1336);
            case FROST -> new BlockPos(-8846,66,-14275);
            case REED -> new BlockPos(746,70,42);
            case WHEAT -> new BlockPos(7746,107,8782); // level road west towards the eastern gate
            case COPPER -> new BlockPos(12047,82,10956); // north towards the southern gate
            case SOUTHBAY -> new BlockPos(6553,66,2329); // west loading pier, facing the packet berth
            case SANDFORD -> new BlockPos(11721,71,8124); // due south, towards the two standards
            case VINEYARD -> new BlockPos(5687,66,2754);
            case SPINDLE -> new BlockPos(5370,66,8528);
            case WESTFERRY -> new BlockPos(5500,66,10596);
            case CAPE -> new BlockPos(5569,66,15514);
            case WHITEPORT -> new BlockPos(2339,66,38);
            case AMBERFORD -> new BlockPos(9362,66,-470);
        };
    }
}
