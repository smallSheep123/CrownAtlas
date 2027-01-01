package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import static cn.crownatlas.SandFront.*;
import static cn.crownatlas.SandIntel.*;
import static cn.crownatlas.conflict.Conflict.Phase.*;

/** The note is a receipt of an observation, never a campaign observer. */
public final class SandIntelCheck {
    private static final UUID WHO=new UUID(7,19);
    private static final String WORLD="minecraft:overworld";
    private static final BlockPos PIN=new BlockPos(7746,0,8782);
    private static final long WAR_AT=FIRST+MUSTER,END=WAR_AT+SandFront.BATTLE;
    private static int checks;
    private static void check(boolean ok){
        if(!ok)throw new AssertionError("intel #"+checks);
        checks++;
    }
    private static CompoundTag save(SurveyMap m){return m.save(new CompoundTag());}
    private static SurveyMap read(CompoundTag t){
        var m=SurveyMap.read(t,WHO,WORLD);
        check(!m.locked()&&PIN.equals(m.pin())&&m.sheet.known(7746,8782)&&!m.sheet.known(11765,8209));
        check(save(m).equals(t));
        return m;
    }
    private static SurveyMap clean(){
        var m=new SurveyMap(WHO,WORLD);
        check(m.sheet.record(7746,8782,0x01010101)&&m.mark(PIN));
        check(!save(m).contains("sandNote"));
        return read(save(m));
    }
    private static void damaged(){
        var base=save(clean());
        var old=glass(WAR,80);
        for(int i=0;i<10;i++){
            var broken=base.copy();
            var n=old.save();
            switch(i){
                case 0->n.putInt("v",2);
                case 1->n.putString("source","stranger");
                case 2->n.putString("news","DRAW");
                case 3->n.putLong("heard",-2);
                case 4->n.putInt("west",2);
                case 5->n.putString("west","0");
                case 6->n.putLong("detail",200);
                case 7->n.remove("v");
                case 8->n.putInt("heard",0);
            }
            broken.put("sandNote",i==9?StringTag.valueOf("other"):n);
            var m=read(broken);
            check(m.intel()==null&&!m.learn(old)&&!m.isDirty());
            check(m.mark(null)&&save(m).get("sandNote").equals(broken.get("sandNote")));
        }
        check(SurveyMap.read(base,new UUID(7,18),WORLD).locked()&&SurveyMap.read(base,WHO,"other").locked());
        var blank=SurveyMap.read(new CompoundTag(),WHO,WORLD);
        check(blank.locked()&&!blank.learn(old)&&save(blank).isEmpty());
    }
    private static SandIntel ask(SandFront f,long now){
        var report=SandDispatch.report(f,now);
        check(report!=null);
        return coach(f.phase(),f.owner(),now,report.west(),report.south());
    }
    public static void main(String[] args)throws Exception{
        damaged();
        var m=clean();var f=new SandFront();var fresh=save(m);
        check(f.campaign(FIRST,false,false,0)&&m.intel()==null);
        var first=ask(f,FIRST+1);
        check(first.news()==News.MUSTER&&first.source()==Source.COACH&&first.west()==0);
        check(m.learn(first)&&!m.learn(first)&&!m.learn(glass(STANDOFF,FIRST)));
        check(f.campaign(WAR_AT,false,false,0)&&f.phase()==WAR&&m.intel().equals(first));
        var seen=glass(WAR,WAR_AT);
        check(seen.source()==Source.GLASS&&seen.news()==News.BATTLE&&m.learn(seen));
        check(m.intel().minutes(WAR_AT+1199)==0&&m.intel().minutes(WAR_AT+1200)==1);
        check(f.campaign(END,false,false,0)&&f.phase()==TRUCE&&m.intel().equals(seen));
        var post=flag(TRUCE,f.owner(),END);
        check(post.source()==Source.FLAG&&m.learn(post)&&post.west()==0&&post.south()==0);
        var quote=ask(f,END+3);
        check(quote.news()==post.news()&&m.learn(quote)&&quote.lines(END+4).size()==2);
        check(quote.west()==(f.owner()==1?2:3)&&quote.south()==(f.owner()==2?3:4));
        var sealed=save(m);
        var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(sealed,bytes);
        var restored=read(NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray())));
        check(restored.intel().equals(quote));
        check(f.campaign(END+REST+1,false,false,0)&&restored.intel().equals(quote));
        check(post.heard()<quote.heard()&&quote.minutes(END+REST+3)==40);
        sealed.remove("sandNote");check(sealed.equals(fresh));
        for(int i=0;i<=2;i++){
            for(int west=1;west<=9;west++)for(int south=1;south<=9;south++){
                var n=coach(TRUCE,i,END,west,south);
                check(n.equals(SandIntel.read(n.save()))&&n.west()==west&&n.south()==south);
            }
        }
        check(coach(PEACE,0,1,3,4).news()==News.MARCH);
        System.out.println("SAND_INTEL_OK checks="+checks+" clock=true opaque=10 fog=true pin=true compressed=true");
    }
}
