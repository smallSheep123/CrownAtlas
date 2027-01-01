package cn.crownatlas;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import static cn.crownatlas.AtlasSmoke.*;

/** Each leg accepts the previous leg's passenger, vessel and signed order.
 * Wait for a server-end sample before handing control to the next driver. */
final class AtlasSmokeCanvasRelay implements AtlasSmokeRegional {
    private final List<String> frames;
    private volatile AtlasSmokeRegional current;
    private volatile boolean next;

    AtlasSmokeCanvasRelay(ServerPlayer p,Path save,String scratch,long seed){
        current=new AtlasSmokeCanvasSpan(p,save,scratch,seed);
        var all=new ArrayList<>(current.frames());
        all.addAll(AtlasSmokeSouthPacket.THROUGH);
        all.addAll(AtlasSmokeSpindleRest.labels());
        all.addAll(AtlasSmokeCanvasFinish.labels());
        frames=List.copyOf(all);
    }
    @Override public List<String> frames(){return frames;}
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(next)return false;
        var part=current;
        if(!part.drive(mc,capture))return false;
        if(part instanceof AtlasSmokeCanvasFinish)return true;
        next=true;
        return false;
    }
    @Override public void sample(ServerPlayer p){
        var part=current;
        part.sample(p);
        if(!next)return;
        if(part instanceof AtlasSmokeCanvasSpan s)current=new AtlasSmokeSouthPacket(p,s.handoff(p));
        else if(part instanceof AtlasSmokeSouthPacket s)current=new AtlasSmokeSpindleRest(p,s.vineyard(p));
        else if(part instanceof AtlasSmokeSpindleRest s)current=new AtlasSmokeCanvasFinish(p,s.spindle(p));
        else throw new IllegalStateException("unknown canvas transfer "+part);
        next=false;
    }
    @Override public void verify(ServerPlayer p){
        check(!next&&current instanceof AtlasSmokeCanvasFinish,"unfinished through journey");
        current.verify(p);
    }
}
