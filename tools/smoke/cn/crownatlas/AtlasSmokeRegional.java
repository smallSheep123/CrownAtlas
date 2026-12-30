package cn.crownatlas;

import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;

/** QA-only walks from the original main spawn with real client controls.
 * sample and verify run on the server. drive and capture run on the client. */
interface AtlasSmokeRegional {
    List<String> frames();
    void sample(ServerPlayer player);
    boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture);
    void verify(ServerPlayer player);
}
