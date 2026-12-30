package cn.crownatlas;

import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Items;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.EscortLedger.*;

/** Server-side loadout observations plus a read-only screenshot of the
 * actual party panel. The QA cursor never moves the desktop pointer. */
public final class AtlasSmokeVeterans {
    private final int[] bodies=new int[GUARDS];
    private int rookies,verified;
    private volatile boolean ready;
    private EscortClient.Panel panel;
    private boolean rendering;
    private int renders;

    void rookie(RoadFighter f,Company c){
        if(f.tickCount<4)return;
        int i=f.slot();
        check(c.trips[i]==0&&c.serviceBonus(i)==0&&f.serviceBonus()==0&&
                f.getMainHandItem().is(Items.STONE_SWORD)&&f.getAttributeValue(Attributes.ATTACK_DAMAGE)==5,
                "unexpected recruit attack "+i);
        rookies|=1<<i;
    }
    static void record(Company c){
        check(c.delivered==1&&c.failed==0&&!c.active()&&c.run==null&&c.dead==0,"bad veteran roster");
        for(int i=0;i<GUARDS;i++)check(c.trips[i]==1&&c.serviceBonus(i)==1&&c.issue[i]==1,
                "wrong post-delivery credit "+i);
    }
    void sample(ServerPlayer p,Company c,UUID[] originals,UUID job){
        record(c);
        var l=p.serverLevel();var b=VoyageBook.get(l);
        check(rookies==7&&b.coins(p.getUUID())==7&&AtlasSmokeCamp.released(l,p.getUUID(),job),
                "extra deduction or surviving escort");
        int mask=0;
        for(var entity:l.getAllEntities()){
            if(!(entity instanceof RoadFighter f)||!f.isAlive()||f.raider())continue;
            int i=f.slot();
            check(i>=0&&i<GUARDS&&(mask&(1<<i))==0&&f.freelance()&&f.getUUID().equals(originals[i])&&
                    p.getUUID().equals(f.owner())&&l.getEntity(originals[i])==f&&f.getHealth()==c.hp[i]&&
                    !f.isInWall(),"wrong veteran body "+i);
            check(bodies[i]==0||bodies[i]==f.getId(),"replaced veteran "+i);
            bodies[i]=f.getId();
            if(f.tickCount<4)continue;
            double damage=f.getAttributeValue(Attributes.ATTACK_DAMAGE);
            check(f.getMainHandItem().is(Items.STONE_SWORD)&&f.serviceBonus()==1&&damage==6,
                    "wrong veteran attack "+i+" damage="+damage+" bonus="+f.serviceBonus());
            mask|=1<<i;
        }
        if(mask==7&&b.march.free.gathered(p)==3){
            if(++verified==6){
                log("FREE_MARCH_SERVICE trips=1 bonus=1 damage=6 gathered=3 silver=7 initial=5");
                ready=true;
            }
        }else verified=0;
    }
    boolean ready(){return ready;}
    boolean hovered(EscortClient.Panel ui){
        if(panel==null){
            panel=ui;
            MinecraftForge.EVENT_BUS.register(this);
        }
        check(panel==ui,"roster changed during hover");
        return renders>=3;
    }
    @SubscribeEvent public void before(ScreenEvent.Render.Pre event){
        if(panel==null||event.getScreen()!=panel||rendering)return;
        int x=panel.rowX(),y=panel.rowY(0);
        check(x>0&&x<panel.width&&y>0&&y<panel.height,"roster hover off screen");
        event.setCanceled(true);
        rendering=true;
        try{
            panel.renderWithTooltip(event.getGuiGraphics(),x,y,event.getPartialTick());
            if(++renders==1)log("FREE_MARCH_HOVER row=0 input=Screen.renderWithTooltip x="+x+" y="+y);
        }finally{rendering=false;}
    }
    void close(){
        MinecraftForge.EVENT_BUS.unregister(this);
        panel=null;
    }
    void verify(ServerPlayer p,UUID[] originals){
        var l=p.serverLevel();
        check(ready&&renders>=3&&panel==null&&!VoyageBook.get(l).march.free.travelling(p.getUUID()),
                "incomplete veteran check");
        for(var id:originals)check(l.getEntity(id)==null,"veteran remained after dismissal");
    }
}
