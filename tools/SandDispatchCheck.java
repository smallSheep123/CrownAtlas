package cn.crownatlas;

import java.util.UUID;
import cn.crownatlas.conflict.Conflict.Phase;
import net.minecraft.nbt.CompoundTag;
import static cn.crownatlas.SandFront.*;
import static cn.crownatlas.Waystation.*;
import static cn.crownatlas.conflict.Conflict.Phase.*;

/** Real offscreen exchanges and truce fares. No combatant entities required. */
public final class SandDispatchCheck {
    private static int checks;
    private static final long WAR=FIRST+MUSTER,END=WAR+BATTLE,NEXT=END+REST;
    private static void check(boolean condition){
        if(!condition)throw new AssertionError("Sandford dispatch #"+checks);
        checks++;
    }
    private static CompoundTag data(SandFront f){return f.save(new CompoundTag());}
    private static SandFront read(CompoundTag t){
        var f=SandFront.read(t);
        check(!f.locked()&&data(f).equals(t));return f;
    }
    private static SandFront reload(SandFront f){return read(data(f));}
    private static void report(SandFront f,long now,String key,int owner,Object... args){
        var saved=data(f);
        var r=SandDispatch.report(f,now);
        check(r!=null&&r.news().equals(msg("sand.news."+key,args)));
        check(r.west()==(owner==1?2:3)&&r.south()==(owner==2?3:4));
        check(r.fares().equals(msg("sand.news.fare",r.west(),r.south())));
        check(sandQuote(134,123,f,now)==r.west()&&sandQuote(134,135,f,now)==r.south());
        check(sandQuote(123,134,f,now)==3&&sandQuote(135,134,f,now)==4&&sandQuote(115,123,f,now)==3);
        check(saved.equals(data(f)));
    }
    private static void early(){
        var f=new SandFront();
        report(f,0,"march",0,FIRST/20);
        for(long n=0;n<FIRST;n++)check(!f.campaign(n,false,false,0));
        report(f,FIRST-1,"march",0,1L);
        check(SandDispatch.report(f,FIRST)==null&&f.phase()==PEACE);
        // First contact on the old 6,584 m seed journey still starts a fresh
        // muster. It cannot reduce an already sold southbound ticket.
        f=reload(f);
        check(f.campaign(FIRST-2,true,false,0)&&f.opened()==FIRST-2);
        check(f.join(new UUID(1,1),1));
        var id=f.batch();
        f=reload(f);
        check(!f.campaign(FIRST,false,false,0)&&f.batch().equals(id));
        check(f.campaign(WAR-2,true,true,0)&&f.alive(1)==12&&f.alive(2)==12);
        check(f.campaign(END-2,true,true,0)&&f.phase()==TRUCE);
        report(f,END-2,"draw",0);
        var late=new SandFront();
        check(late.campaign(8*NEXT,false,false,0)&&late.phase()==STANDOFF&&late.opened()==8*NEXT);
        check(late.remaining(8*NEXT)==MUSTER&&SandDispatch.report(late,8*NEXT-1)==null);
        var bad=SandFront.read(new CompoundTag());
        check(bad.locked()&&!bad.campaign(FIRST,false,false,0)&&SandDispatch.report(bad,FIRST)==null);
        check(SandDispatch.report(null,FIRST)==null&&SandDispatch.report(f,-1)==null);
    }
    private static int remote(int seed){
        var f=new SandFront();
        check(f.campaign(FIRST,false,false,0)&&f.phase()==STANDOFF&&f.opened()==FIRST);
        // Choose only the identity. Every casualty and the winner must be
        // produced by the regular initiative and simultaneous-blow rules.
        var t=data(f);var world=new UUID(1,seed);
        t.putUUID("world",world);t.putUUID("batch",battleId(world,FIRST));
        f=read(t);
        var id=f.batch();
        report(f,FIRST,"muster",0,MUSTER/20L);
        check(SandDispatch.report(f,WAR)==null);
        var sparse=reload(f);
        for(long n=FIRST+1;n<END;n++){
            f.campaign(n,false,false,2);
            if(n%311==0)f=reload(f);
            if(n==WAR+900){
                check(f.phase()==Phase.WAR&&f.alive(1)<12&&f.alive(2)<12&&f.arrows(1)<32);
                report(f,n,"battle",0,f.alive(1),f.alive(2));
                // A visitor sees the very same losses and spent arrows.
                var onsite=reload(f);
                check(!onsite.campaign(n,true,false,0)&&data(onsite).equals(data(f)));
                check(onsite.campaign(n+1,true,true,0)&&onsite.batch().equals(id));
                for(int i=0;i<LIMIT;i++){
                    check(onsite.hp(i)==f.hp(i)&&onsite.spent(i)==f.spent(i));
                    check(onsite.last(i)==null&&!onsite.scene.active()&&onsite.scene.fighter(i)==null);
                }
                check(onsite.campaign(n+100,false,false,0)&&onsite.alive(1)==f.alive(1));
            }
        }
        check(SandDispatch.report(f,END)==null&&f.campaign(END,false,false,2));
        check(sparse.campaign(END,false,false,0)&&data(f).equals(data(sparse)));
        f=reload(f);
        int owner=f.owner();
        check(f.phase()==TRUCE&&f.batch().equals(id)&&owner!=0&&f.remaining(END)==REST);
        for(long n:new long[]{END,NEXT-1})report(f,n,owner==1?"wheat":"copper",owner);
        check(SandDispatch.report(f,NEXT)==null);
        check(sandQuote(134,123,f,NEXT)==3&&sandQuote(134,135,f,NEXT)==4);
        check(!f.campaign(NEXT-1,false,false,0)&&f.campaign(NEXT,false,false,0));
        check(!f.batch().equals(id)&&f.opened()==NEXT&&f.phase()==STANDOFF&&f.alive(1)==12&&f.alive(2)==12);
        report(reload(f),NEXT,"muster",0,MUSTER/20L);
        return owner;
    }
    public static void main(String[] args){
        int desks=0;
        for(var s:CoachMotion.services()){
            boolean contact=SandDispatch.serves(s.from(),s.to());
            check(contact==(s.from()==115||s.from()==123||s.from()==134||s.from()==135));
            if(contact)desks++;
        }
        check(desks==8&&!SandDispatch.serves(115,-1)&&!SandDispatch.serves(115,134));
        early();
        int[] wins=new int[3];
        for(int i=1;i<=32;i++)wins[remote(i)]++;
        check(wins[1]>0&&wins[2]>0);
        int[] later=new int[3];var same=new UUID(1,7);
        for(int i=0;i<128;i++){
            long at=FIRST+i*1337L;
            var f=new SandFront();
            check(f.campaign(at,false,false,0)&&f.opened()==at);
            var t=data(f);
            t.putUUID("world",same);t.putUUID("batch",battleId(same,at));
            f=read(t);
            check(f.campaign(at+MUSTER+BATTLE,false,false,0)&&f.phase()==TRUCE);
            later[f.owner()]++;
        }
        check(later[1]>0&&later[2]>0);
        System.out.println("SAND_DISPATCH_OK checks="+checks+" desks="+desks+" wheat="+wins[1]+
                " copper="+wins[2]+" first="+FIRST+" rest="+REST+
                " varyingStart="+later[1]+"/"+later[2]+"/"+later[0]);
    }
}
