package cn.crownatlas;

import java.util.*;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import static cn.crownatlas.WestCampaign.*;
import static cn.crownatlas.WestRoute.Plan;

/** Orders survive a reload and a remote advance without waking any chunk. */
public final class WestCampaignCheck {
    private static int tests;
    private static final UUID WORLD=new UUID(5,901),SCOUT=new UUID(91,45),OTHER=new UUID(77,22);
    private static void require(boolean ok){
        tests++;if(!ok)throw new AssertionError("WestCampaign "+tests);
    }
    private static CompoundTag disk(WestCampaign c){return c.save(new CompoundTag());}
    private static WestCampaign reload(WestCampaign c){
        var n=disk(c);
        var r=read(n);
        require(!r.locked()&&n.equals(disk(r))&&Objects.equals(c.batch(),r.batch()));
        return r;
    }
    private static void damaged(WestCampaign c,Consumer<CompoundTag> edit){
        var n=disk(c);edit.accept(n);
        var r=read(n);
        require(r.locked()&&n.equals(disk(r)));
        r.step(FIRST+13*PERIOD,new SandFront());
        require(!r.meet(SCOUT)&&n.equals(disk(r)));
    }
    static void journey(Plan plan,long t){
        var f=new SandFront();
        var c=reload(new WestCampaign(WORLD));
        require(!c.meet(SCOUT));
        c.step(t,f);
        var batch=c.batch();
        require(batch!=null&&c.started()==t&&c.plan()==plan&&c.phase()==Phase.MARCH);
        var copy=new WestCampaign(WORLD);
        copy.step(t,f);
        require(disk(copy).equals(disk(c)));
        var foreign=new WestCampaign(SCOUT);
        foreign.step(t,f);
        require(!foreign.batch().equals(c.batch()));
        require(!c.meet(null)&&!c.meet(new UUID(0,0)));
        require(c.meet(SCOUT)&&c.meet(SCOUT)&&!c.meet(OTHER));
        damaged(c,n->n.putLong("started",t+1));
        damaged(c,n->n.remove("started"));
        damaged(c,n->n.putUUID("batch",SCOUT));
        damaged(c,n->n.putUUID("met",new UUID(0,0)));
        damaged(c,n->n.putInt("v",7));
        damaged(c,n->n.putString("phase","MISSING"));
        damaged(c,n->n.putString("order","LOST"));
        damaged(c,n->n.putString("order","BATTLE"));
        require(f.step(t+1,true,0));
        require(orders(f,t+1)==Plan.DETOUR);
        int rest=WestRoute.duration(plan)+80;
        for(int age=0;age<=rest+CAMP+50;age++){
            c.step(t+age,f);
            if(age%13==0||age==rest||age==rest+CAMP)c=reload(c);
            require(c.phase()==(age<rest?Phase.MARCH:age<rest+CAMP?Phase.REST:Phase.IDLE));
            require(c.met(SCOUT)&&batch.equals(c.batch())&&c.plan()==plan);
            require(c.meet(SCOUT)==(age<rest+CAMP));
            if(age%9==0){
                var n=disk(c);
                c.step(t+age,f);
                require(n.equals(disk(c)));
            }
        }
        long previous=c.started();
        c.step(previous-1,f);
        require(c.started()==previous&&c.phase()==Phase.IDLE);
        c.step(t+PERIOD,f);
        require(!c.met(SCOUT)&&!batch.equals(c.batch())&&c.started()==t+PERIOD);
    }
    public static void main(String[] args){
        var f=new SandFront();
        var c=new WestCampaign(WORLD);
        for(int t=-2;t<FIRST;t++){
            c.step(t,f);require(c.started()==-1&&!c.locked()&&c.batch()==null&&c.phase()==Phase.IDLE);
        }
        var n=disk(c);
        c.step(FIRST,null);c.step(Long.MAX_VALUE,f);c.step(FIRST,SandFront.read(new CompoundTag()));
        require(n.equals(disk(c)));
        journey(Plan.PASS,FIRST);
        journey(Plan.DETOUR,FIRST+PERIOD);
        c.step(1_000_000_000L*PERIOD+FIRST+8000,f);
        require(c.phase()==Phase.IDLE&&c.plan()==Plan.PASS&&c.started()==1_000_000_000L*PERIOD+FIRST);
        int leaders=0,banners=0;
        for(int i=0;i<COUNT;i++){
            if(WestColumn.captain(i))leaders++;
            if(WestColumn.standard(i))banners++;
        }
        require(leaders==2&&banners==2);
        for(int nearby=0;nearby<=80;nearby++)for(int local=0;local<=Math.min(nearby,COUNT);local++){
            int room=WestColumn.room(nearby,local);
            require(room>=0&&room+local<=COUNT&&room+nearby<=Math.max(nearby,WestColumn.ROAD_BUDGET));
        }
        require(WestColumn.LEAVE>WestColumn.ENTER&&WestColumn.ADD_LIMIT<=4);
        System.out.println("WEST_CAMPAIGN_OK checks="+tests+" orders=2 men=24 near=66 far=81 limit=32");
    }
}
