package cn.crownatlas;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SandFront.*;
import static cn.crownatlas.SandIntel.News;
import static cn.crownatlas.conflict.Conflict.Phase;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_M;

/** Repeat the entire distant coachman route (one disclosed fresh-world clock
 * fixture). Only real desk answers can change the note. Open M after each
 * unseen advance, then read the same last price after an actual disk reload. */
final class AtlasSmokeSandIntel implements AtlasSmokeRegional {
    private static final long END=FIRST+MUSTER+BATTLE;
    private static final String PREFIX="regional_intel_";
    private enum Step {OPEN, PAPER, DRIVER, VERIFY, SAVE, DONE}
    private enum Page {EMPTY, MARCH, BATTLE, FARES, AGAIN}
    private final String scratch;
    private final Path save;
    private final long seed;
    private final UUID owner;
    private final List<String> frames;
    private volatile AtlasSmokeSandNews driver;
    private AtlasSmokeFreeMarchSave reload;
    private volatile Step step=Step.OPEN;
    private volatile Page page=Page.EMPTY;
    private volatile long now;
    private volatile SandIntel heard;
    private volatile BlockPos pin;
    private volatile boolean ready,signed;
    private int age,opened,answers;
    private boolean unfolded;

    AtlasSmokeSandIntel(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        owner=p.getUUID();
        check(SurveyMap.get(p).intel()==null&&SurveyMap.pin(p)==null,"not a blank notebook");
        driver=new AtlasSmokeSandNews(p,save,scratch,seed);
        var shots=new ArrayList<String>();
        shots.add(PREFIX+"empty");
        for(String alarm:driver.frames()){
            shots.add(alarm);
            if(alarm.equals("regional_alarm_march"))shots.add(PREFIX+"march");
            if(alarm.equals("regional_alarm_battle"))shots.add(PREFIX+"battle");
        }
        shots.add(PREFIX+"fares");shots.add(PREFIX+"again");
        frames=List.copyOf(shots);
    }
    @Override public List<String> frames(){return frames;}

    static CompoundTag receipt(SurveyMap map){
        var note=map.intel();var at=map.pin();
        check(!map.locked()&&note!=null&&note.heard()>=END&&note.source()==SandIntel.Source.COACH&&
                (note.news()==News.WHEAT||note.news()==News.COPPER)&&note.west()==(note.news()==News.WHEAT?2:3)&&
                note.south()==(note.news()==News.WHEAT?4:3)&&at!=null&&map.sheet.known(at.getX(),at.getZ())&&
                !map.sheet.known(11765,8209),"missing or misplaced fare note");
        var out=note.save();out.putLong("pin",at.asLong());
        return out;
    }
    private static boolean matches(SandIntel note,SandFront f){
        if(note.source()!=SandIntel.Source.COACH)return false;
        return switch(f.phase()){
            case PEACE->note.news()==News.MARCH;
            case STANDOFF->note.news()==News.MUSTER;
            case WAR->note.news()==News.BATTLE;
            case TRUCE->note.news()==(f.owner()==1?News.WHEAT:News.COPPER);
        };
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();var f=SandFront.get(l);
        if(driver!=null)driver.sample(p);
        var chart=SurveyMap.get(p);
        check(p.getUUID().equals(owner)&&p.getInventory().isEmpty()&&p.isAlive()&&!p.isPassenger()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&VoyageBook.get(l).coins(owner)==6&&
                !chart.locked()&&!chart.sheet.known(11765,8209)&&!f.scene.active()&&f.allegiance(owner)==0,
                "map consultation changed the world");
        if(pin!=null&&pin.equals(chart.pin()))signed=true;
        if(signed)check(pin.equals(chart.pin()),"pin changed");
        var note=chart.intel();
        if(note!=heard){
            if(!java.util.Objects.equals(note,heard)){
                check(note!=null&&driver!=null&&step==Step.DRIVER&&matches(note,f)&&
                        note.heard()<=l.getGameTime()&&l.getGameTime()-note.heard()<=1,"unsolicited field report");
                answers++;
                check(answers<=4&&(answers==1?note.news()==News.MARCH:answers==2?note.news()==News.MUSTER:
                        answers==3?note.news()==News.BATTLE:note.west()>0),"repeated or unasked report");
                log("INTEL_HEARD n="+answers+" news="+note.news()+" tick="+note.heard()+" west="+note.west()+" south="+note.south());
                heard=note;
            }
        }
        if(step==Step.VERIFY&&driver!=null){
            driver.verify(p);driver=null;
            check(answers==4&&f.phase()==Phase.TRUCE&&matches(heard,f),"incomplete remote exchange");
            receipt(chart);ready=true;
        }
        if(driver==null)check(f.phase()==Phase.TRUCE&&matches(heard,f),"wrong reopened front");
        now=l.getGameTime();
    }
    private void next(Step to){step=to;age=0;}
    private void open(Page show){page=show;unfolded=false;next(Step.OPEN);}
    private static BlockPos place(ChartScreen u){
        var v=u.view();
        for(int dx:new int[]{20,-20,32,-32})for(int dz:new int[]{15,-15,26,-26}){
            int x=7746+dx,z=8782+dz;
            double sx=v.screenX(x+.5),sy=v.screenY(z+.5);
            if(v.contains(sx,sy)&&u.source.known(x,z)&&u.destination(sx,sy)==null)return new BlockPos(x,0,z);
        }
        return null;
    }
    private void paper(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(!(mc.screen instanceof ChartScreen u)||u.view()==null||age<10)return;
        check(!u.source.known(11765,8209)&&!u.source.canPin(11765,8209)&&!ChartClient.known(11765,8209),"distant fog opened");
        var note=u.source.intel();
        if(page==Page.EMPTY){
            check(note==null&&heard==null&&u.noteX()<0&&u.notes().isEmpty(),"a report before asking");
            if(pin==null){
                var target=place(u);
                if(target!=null){pin=target;AtlasSmokeMap.click(u,pin,0);}
                return;
            }
            if(!signed||!pin.equals(u.source.pin()))return;
        }else{
            if(note==null||!note.equals(heard)||!pin.equals(u.source.pin()))return;
            check(u.noteX()>=u.view().left()&&u.noteX()<u.view().right(),"hidden report tab");
            if(page==Page.MARCH)check(note.news()==News.MARCH&&now>=FIRST&&note.heard()<FIRST,"live muster leaked");
            else if(page==Page.BATTLE)check(note.news()==News.BATTLE&&now>=END&&note.heard()<END,"live result leaked");
            else check(note.west()>0&&note.south()>0,"no quote");
            if(!unfolded){
                var v=u.view();
                check(u.notes().isEmpty()&&u.mouseClicked(u.noteX(),v.top()-17,0)&&v.equals(u.view()),"opening moved the map");
                u.mouseReleased(u.noteX(),v.top()-17,0);
                unfolded=true;age=0;return;
            }
            check(u.notes().equals(note.lines(mc.level.getGameTime()))&&u.notes().size()==2&&
                    pin.equals(ChartClient.pin()),"wrong date, note or pin");
        }
        if(!shot.test(mc,PREFIX+page.name().toLowerCase(java.util.Locale.ROOT)))return;
        log("INTEL_PAGE page="+page+" news="+(note==null?"NONE":note.news())+" at="+now+
                " heard="+(note==null?-1:note.heard())+" pin="+pin.asLong()+" hidden=true");
        if(unfolded){
            check(u.mouseClicked(u.view().right()-10,u.view().top()-17,0)&&u.notes().isEmpty(),"cannot fold report");
            u.mouseReleased(u.view().right()-10,u.view().top()-17,0);
        }
        opened++;AtlasSmokeMap.key(mc,GLFW_KEY_M);
        if(page==Page.FARES){
            reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,AtlasSmokeFreeMarchSave.Stop.INTEL);
            next(Step.SAVE);
        }else if(page==Page.AGAIN)next(Step.DONE);
        else next(Step.DRIVER);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.SAVE){
            if(reload.rejoin(mc))open(Page.AGAIN);
            return false;
        }
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        check(++age<4800,"stalled field note "+step+" "+page+" at "+now);
        switch(step){
            case OPEN->{
                if(mc.screen!=null||!ChartClient.known(7746,8782))return false;
                if(page==Page.MARCH&&now<FIRST+4||page==Page.BATTLE&&now<END+4)return false;
                AtlasSmokeMap.key(mc,GLFW_KEY_M);next(Step.PAPER);
            }
            case PAPER->paper(mc,shot);
            case DRIVER->{
                if(driver.drive(mc,(client,key)->{
                    if(!shot.test(client,key))return false;
                    if(key.equals("regional_alarm_march"))open(Page.MARCH);
                    else if(key.equals("regional_alarm_battle"))open(Page.BATTLE);
                    return true;
                }))next(Step.VERIFY);
            }
            case VERIFY->{if(ready)open(Page.FARES);}
            case DONE->{return true;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var map=SurveyMap.get(p);
        check(step==Step.DONE&&opened==5&&answers==4&&reload.done()&&signed&&pin.equals(map.pin())&&
                heard.equals(map.intel())&&p.getUUID().equals(owner)&&VoyageBook.get(p.serverLevel()).coins(owner)==6,
                "lost travel note at login");
        receipt(map);
        log("REGIONAL_SAND_INTEL_OK asks=4 maps=5 winner="+heard.news()+" west="+heard.west()+" south="+heard.south()+
                " heard="+heard.heard()+" pin="+pin.asLong()+" loaded=0 silver=6");
    }
}
