package cn.crownatlas;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/** The formation that is responsible for this soldier. Field authority,
 * casualties and player enlistment must never cross between encounters. */
interface LineCommand {
    boolean inCompany(int index);
    void inspect(ServerPlayer player,RoadFighter soldier);
    void report(RoadFighter soldier);
    boolean hostile(RoadFighter soldier,Entity other);
    default boolean marching(){return false;}
}
