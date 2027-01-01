package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.WestRelay.*;

/** Motion, expiry and owner checks without a client. Real visibility,
 * player input and the station's conversation are checked in west_relay. */
public final class WestRelayCheck {
    private static final UUID HERO=new UUID(179,1),WORLD=new UUID(179,2),OTHER=new UUID(179,3);
    private static int checks;
    private static void check(boolean ok,String why){
        checks++;
        if(!ok)throw new AssertionError("west relay "+why);
    }
    private static CompoundTag disk(CompoundTag tag)throws IOException{
        var out=new ByteArrayOutputStream();NbtIo.writeCompressed(tag,out);
        return NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
    }
    private static WestCampaign order(UUID world,boolean river){
        var c=new WestCampaign(world);
        var f=new SandFront();
        if(river)f.step(16000,true,0);
        c.step(river?16400:14400,f);
        check(c.plan()==(river?WestRoute.Plan.BATTLE:WestRoute.Plan.DETOUR),"fixture order");
        return c;
    }
    private static void watch(){
        var w=new WestRelay();
        var at=new Vec3(11442,80,7992.5);
        var eye=at.add(0,1.6,6);
        check(shelf(at)&&!shelf(at.add(0,0,6))&&!shelf(at.add(-20,0,0))&&!shelf(at.add(0,8,0)),"wrong way");
        check(facing(eye,new Vec3(0,0,-1),at,false)&&!facing(eye,new Vec3(0,0,1),at,false)
                &&!facing(eye,new Vec3(0,0,-1),at,true),"view");
        for(int j=0;j<8;j++)check(!w.crossing(HERO,WORLD,4,j*4,at),"stationary flag");
        for(int j=0;j<8;j++)check(!w.crossing(HERO,WORLD,4,32+j*4,at.add(-.6*j,0,0)),"westbound");
        for(int j=0;j<3;j++)check(!w.crossing(HERO,WORLD,4,64+j*4,at.add(.6*j,0,0)),"brief sight");
        check(!w.crossing(HERO,WORLD,4,80,at.add(1.8,0,0)),"occlusion");
        check(!w.crossing(HERO,WORLD,5,84,at.add(2.4,0,0)),"new actor");
        check(!w.crossing(HERO,OTHER,5,88,at.add(3,0,0)),"new order");
        check(!w.crossing(OTHER,OTHER,5,92,at.add(3.6,0,0)),"new observer");
        check(!w.crossing(OTHER,OTHER,5,96,at.add(6,0,0)),"teleport");
        for(int j=1;j<=3;j++)check(w.crossing(OTHER,OTHER,5,96+4*j,at.add(6+.6*j,0,0))==(j==3),"eastbound");
    }
    private static void letter(boolean river)throws IOException{
        var c=order(WORLD,river);
        var root=new CompoundTag();var data=new CompoundTag();
        data.putString("example","kept");root.put(Player.PERSISTED_NBT_TAG,data);
        long seen=c.started()+(river?1420:640);
        check(ask(root,HERO,c,134,123,seen)==null,"secondhand only");
        var n=new Note(HERO,c.batch(),river,seen,143,false);
        check(n.save(root)&&n.equals(note(root,HERO,c,seen)),"missing evidence");
        var untouched=root.copy();
        check(ask(root,HERO,c,134,135,seen+200)==null&&ask(root,HERO,c,123,134,seen+400)==null,"foreign desk");
        check(ask(root,HERO,c,134,123,seen-1)==null&&ask(root,OTHER,c,134,123,seen+2)==null,"clock or observer");
        check(ask(root,HERO,order(OTHER,river),134,123,seen+5)==null,"another world");
        check(ask(root,HERO,order(WORLD,!river),134,123,seen+10)==null,"changed order");
        check(ask(root,HERO,c,134,123,seen+LIFE)==null&&untouched.equals(root),"stale letter");
        var orders=c.save(new CompoundTag());
        c=WestCampaign.read(disk(orders));
        root=disk(root);
        check(n.equals(ask(root,HERO,c,134,123,seen+711)),"failed to pass word");
        var filed=new Note(HERO,c.batch(),river,seen,143,true);
        var saved=disk(root);
        for(int t:new int[]{712,900,LIFE-1})
            check(filed.equals(ask(root,HERO,c,134,123,seen+t)),"lost earlier timestamp");
        check(ask(root,HERO,c,134,123,seen+LIFE)==null&&saved.equals(root)&&
                root.getCompound(Player.PERSISTED_NBT_TAG).getString("example").equals("kept"),"renewed or touched unrelated data");
        check(c.save(new CompoundTag()).equals(orders),"changed battle");
        check(new Note(HERO,c.batch(),!river,seen,143,true).save(root)&&note(root,HERO,c,seen)==null,"wrong flag");
        check(new Note(HERO,c.batch(),river,seen,12,true).save(root)&&note(root,HERO,c,seen)==null,"bad location");
        root.putInt(Player.PERSISTED_NBT_TAG,19);
        check(!n.save(root)&&root.getInt(Player.PERSISTED_NBT_TAG)==19,"damaged player tag");
    }
    public static void main(String[] args)throws IOException{
        watch();letter(false);letter(true);
        System.out.println("WEST_RELAY_OK checks="+checks+" ttl="+LIFE+" sources=2");
    }
}
