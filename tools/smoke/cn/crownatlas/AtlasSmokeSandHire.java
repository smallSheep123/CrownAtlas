package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import static cn.crownatlas.AtlasSmoke.*;

/** The two visits around the shared volunteer route. All purchases and pay
 * claims go through the actual crosshair, main hand and crouch controls. */
final class AtlasSmokeSandHire {
    static final String PREFIX="regional_sand_hire_";
    private enum Step { FORGE,BUY,STOW,OFFER,COLLECT,REPEAT,RETURN }
    private final Path save;
    private final String scratch;
    private final long seed;
    private volatile Step step=Step.FORGE;
    private volatile AtlasSmokeFreeMarchSave reload;
    private volatile boolean bought,paid,restored;
    private volatile long click=-1;
    private long switchAt=-20;
    private int wear,clicks,age;
    private boolean writing;
    private String reply;

    AtlasSmokeSandHire(Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
    }
    List<String> frames(){
        return List.of("forge","sword","offer","rank","flank","strike","result","wage","paid","return")
                .stream().map(key->PREFIX+key).toList();
    }
    private static int amount(int winner){return winner==1?5:2;}
    boolean loading(){return reload!=null&&!reload.done();}
    boolean loaded(){return reload!=null&&reload.done();}
    void rejoin(Minecraft mc){reload.rejoin(mc);}
    void message(String key){
        if(click<0)return;
        switch(key){
            case "journey.crownatlas.sand.forge","journey.crownatlas.sand.bought",
                 "journey.crownatlas.sand.wage","journey.crownatlas.sand.paid",
                 "journey.crownatlas.sand.repeat"->reply=key;
        }
    }
    void inventory(ServerPlayer p,VoyageBook b){
        var bag=p.getInventory();
        var blade=bag.getItem(0);
        long silver=b.coins(p.getUUID());
        if(blade.isEmpty()){
            check(!bought&&bag.isEmpty()&&silver==6,"unexpected kit or starting cash");
            return;
        }
        if(!bought){
            check(step==Step.BUY&&click>=0&&silver==2&&blade.getDamageValue()==0&&
                    bag.selected==0&&p.isShiftKeyDown(),"sword issued without purchase");
            bought=true;
        }
        check(blade.is(Items.IRON_SWORD)&&blade.getCount()==1&&!blade.isEnchanted()&&
                blade.getDamageValue()>=wear,"replacement or repaired weapon");
        wear=blade.getDamageValue();
        for(int i=1;i<bag.getContainerSize();i++)check(bag.getItem(i).isEmpty(),"unexpected supply "+i);
    }
    // The post-damage ledger must agree with the shared direct-hit probe in
    // the same server tick. A friendly swing or a blocked blow earns nothing.
    void ledger(ServerPlayer p,VoyageBook b,SandFront f,int hits,long now){
        var who=p.getUUID();var batch=f.batch();
        boolean earned=b.wages.earned(who,batch,1);
        boolean settled=b.wages.paid(who,batch);
        check(earned==(hits>0)&&!b.wages.earned(who,batch,2)&&(!paid||settled),"wrong volunteer credit");
        if(settled&&!paid){
            check(step==Step.COLLECT&&click>=0&&f.phase()==Phase.TRUCE&&p.isShiftKeyDown()&&
                    p.getMainHandItem().isEmpty()&&p.distanceToSqr(SandField.watch())<1,"unrequested commission");
            paid=true;
        }
        check(b.coins(who)==(paid?2+amount(f.owner()):bought?2:6),"unexpected volunteer purse");
        if(f.phase()!=Phase.TRUCE)return;
        var quote=b.wages.quote(b,f,who,1,now);
        check(b.wages.quote(b,f,who,2,now)==null&&(paid?quote==null:quote!=null&&quote.who().equals(who)&&
                quote.batch().equals(batch)&&quote.side()==1&&quote.winner()==f.owner()&&quote.fits()&&
                quote.amount()==amount(f.owner())&&quote.silver()==2),"wrong or repeated wage quote");
        if(loaded())restored=true;
    }
    static void receipt(VoyageBook b,SandFront f,UUID who,long now){
        check(!b.locked()&&!f.locked()&&!f.scene.active()&&f.phase()==Phase.TRUCE&&f.allegiance(who)==0&&
                b.coins(who)==2+amount(f.owner())&&b.wages.earned(who,f.batch(),1)&&
                b.wages.paid(who,f.batch())&&!b.wages.earned(who,f.batch(),2)&&
                b.wages.quote(b,f,who,1,now)==null&&b.wages.quote(b,f,who,2,now)==null,
                "missing or reopened volunteer receipt");
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,String frame,boolean ready){
        if(!ready&&!writing)return false;
        writing=!shot.test(mc,PREFIX+frame);
        return !writing;
    }
    private void next(Step to){
        step=to;click=-1;reply=null;age=0;
    }
    boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot,AtlasSmokeTrailWalk walk,long now,
                  boolean crouch,boolean armed,UUID batch,int winner){
        var p=mc.player;
        if(++age%100==0)log("HIRE_WAIT step="+step+" reply="+reply+" at="+now+
                " slot="+p.getInventory().selected+" feet="+p.position()+" hit="+mc.hitResult);
        check(age<450,"stalled merchant or wage claim "+step+" "+reply);
        if(step==Step.STOW||step==Step.OFFER){
            if(p.getInventory().selected!=1){
                if(now-switchAt>=10){
                    KeyMapping.click(mc.options.keyHotbarSlots[1].getKey());
                    switchAt=now;
                }
                return false;
            }
            if(armed||!p.getMainHandItem().isEmpty())return false;
            if(step==Step.STOW){next(Step.OFFER);return true;}
        }
        boolean shop=step==Step.FORGE||step==Step.BUY;
        boolean shift=step==Step.BUY||step==Step.COLLECT;
        var pos=shop?SandArms.FORGE:SandField.flag(1).above();
        boolean face=walk.face(mc,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5);
        mc.options.keyShift.setDown(shift);
        if(step==Step.RETURN)return photo(mc,shot,"return",loaded()&&restored&&age>18&&face);
        if(click<0){
            if(!face||p.isShiftKeyDown()!=shift||crouch!=shift||armed||!p.getMainHandItem().isEmpty()||
                    !(mc.hitResult instanceof BlockHitResult hit)||!pos.equals(hit.getBlockPos()))return false;
            click=now;clicks++;
            mc.gameMode.useItemOn(p,InteractionHand.MAIN_HAND,hit);
            return false;
        }
        if(now-click<8||reply==null)return false;
        int wage=amount(winner);
        switch(step){
            case FORGE->{
                if(!photo(mc,shot,"forge",face&&!bought&&reply.endsWith(".forge")))break;
                log("HIRE_FORGE silver=6 price=4 sword=0");
                next(Step.BUY);
            }
            case BUY->{
                if(!photo(mc,shot,"sword",face&&bought&&armed&&p.getMainHandItem().is(Items.IRON_SWORD)&&
                        p.getMainHandItem().getDamageValue()==0&&reply.endsWith(".bought")))break;
                log("HIRE_BUY silver=2 price=4 slot=0 wear=0");
                next(Step.STOW);
            }
            case OFFER->{
                if(!photo(mc,shot,"wage",face&&!paid&&reply.endsWith(".wage")))break;
                log("HIRE_OFFER batch="+batch+" side=1 owner="+winner+" amount="+wage+" silver=2");
                next(Step.COLLECT);
            }
            case COLLECT->{
                if(!photo(mc,shot,"paid",face&&paid&&reply.endsWith(".paid")))break;
                log("HIRE_PAID batch="+batch+" amount="+wage+" silver="+(2+wage));
                next(Step.REPEAT);
            }
            case REPEAT->{
                if(!paid||!reply.endsWith(".repeat"))break;
                log("HIRE_REPEAT batch="+batch+" silver="+(2+wage));
                next(Step.RETURN);
                reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,AtlasSmokeFreeMarchSave.Stop.HIRE);
            }
            default->throw new AssertionError(step);
        }
        return false;
    }
    void verify(ServerPlayer p,SandFront f,int hits,int used,double walked){
        long now=p.serverLevel().getGameTime();
        var b=VoyageBook.get(p.serverLevel());
        receipt(b,f,p.getUUID(),now);
        check(step==Step.RETURN&&bought&&paid&&clicks==5&&restored&&loaded()&&used==wear&&
                p.getMainHandItem().isEmpty(),"missing volunteer evidence");
        log("REGIONAL_SAND_HIRE_OK batch="+f.batch()+" side=1 hits="+hits+" wear="+used+" friendlyDamage=0"+
                " wheat="+f.alive(1)+" copper="+f.alive(2)+" owner="+f.owner()+" fare123="+
                Waystation.sandQuote(134,123,f,now)+" fare135="+Waystation.sandQuote(134,135,f,now)+
                " silver="+b.coins(p.getUUID())+" wage="+amount(f.owner())+
                " civilian=true saved=true natural=true walked="+walked);
    }
}
