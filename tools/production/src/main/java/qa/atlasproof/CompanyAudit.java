package qa.atlasproof;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

/** Installed-jar verification. Observe public entities and serialized data on
 * the level thread. No mod classes, actor controls or writes to the save. */
final class CompanyAudit {
    private static final String JOB="journey.crownatlas.roadJob.";
    private final int hires;
    private final UUID[] free;
    private final int[] body;
    private final float[] hp;
    private final Vec3[] last;
    private UUID owner,run;
    private LivingEntity mule;
    private final LivingEntity[] escort;
    private volatile int near,group;
    private volatile boolean contact,convoy,clear;
    private boolean joined,injured,hit,north,arrived;
    private int samples,steps,lost,replaced,silver;
    private long previousTick=-1;
    private double startZ,peak,metres;
    private Vec3 previous;

    CompanyAudit(int hires){
        if(hires!=1&&hires!=3)throw new IllegalArgumentException("expected one or three volunteers");
        this.hires=hires;
        free=new UUID[hires];body=new int[hires];hp=new float[hires];
        last=new Vec3[hires];escort=new LivingEntity[hires];
        Arrays.fill(hp,20);Arrays.fill(body,-1);
    }
    int near(){return near;}
    int group(){return group;}
    boolean contact(){return contact;}
    boolean clear(){return clear;}
    boolean convoy(){return convoy;}
    synchronized String summary(){
        return "hires="+hires+" group="+group+" near="+near+" contact="+contact+
                " injured="+injured+" counter="+hit+" hp="+Arrays.toString(hp)+" clear="+clear+
                " convoy="+convoy+" silver="+silver+" metres="+metres+" northTicks="+steps+
                " northPeak="+peak+" gaps="+lost+" replaced="+replaced+" ticks="+samples;
    }
    private void check(boolean ok,String why){
        if(!ok)throw new IllegalStateException("company: "+why+" "+summary());
    }
    private void log(String what){System.out.println("ATLAS_PROOF COMPANY "+what+" "+summary());}
    private static UUID key(String text){return UUID.nameUUIDFromBytes(text.getBytes(StandardCharsets.UTF_8));}
    private static UUID id(ServerLevel l,UUID run,int slot){
        return key("crownatlas/company/"+l.dimension().location()+"/"+run+"/"+slot);
    }
    private static boolean named(Entity e,String name){
        return e!=null&&e.getCustomName()!=null&&e.getCustomName().getContents() instanceof TranslatableContents t&&
                t.getKey().equals(JOB+name);
    }
    private int slot(UUID id){
        for(int i=0;i<hires;i++)if(free[i].equals(id))return i;
        return -1;
    }
    private void initialize(ServerPlayer p){
        owner=p.getUUID();
        var l=p.serverLevel();var s=l.getServer();
        check(s.isSingleplayerOwner(p.getGameProfile())&&s.getPlayerCount()==1&&l==s.overworld()&&
                l.getDifficulty()==Difficulty.NORMAL&&l.getSeed()==143748L&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().mayfly,
                "not an ordinary private survival game");
        for(int i=0;i<hires;i++)free[i]=id(l,key("crownatlas/free/"+owner+"/"+i+"/1"),i);
    }
    // The ledger can be large. Inspect at formation, wounds, release and handoff.
    private CompoundTag roster(ServerPlayer p,boolean road){
        var l=p.serverLevel();
        SavedData data=l.getDataStorage().get(tag->{throw new IllegalStateException("unloaded ledger");},
                "crownatlas_voyages_v1");
        check(data!=null,"missing ledger");
        var root=data.save(new CompoundTag());
        var accounts=root.getList("purses",Tag.TAG_COMPOUND);
        var members=root.getCompound("ryeEscort").getList("records",Tag.TAG_COMPOUND);
        check(accounts.size()==1&&members.size()==1,"extra purse or party");
        var money=accounts.getCompound(0);var c=members.getCompound(0);
        check(owner.equals(money.getUUID("player"))&&owner.equals(c.getUUID("owner"))&&
                money.getLong("silver")==(!road&&hires==3?3:1)&&
                c.getString("stage").equals(road?"ROAD":"HOME")&&c.hasUUID("run")==road&&
                c.getString("result").equals("NONE")&&c.getInt("success")==0&&c.getInt("failed")==0&&
                c.getInt("dead")==0&&c.getInt("kit")==0&&!c.contains("spoilsFor")&&
                c.getFloat("hp6")==(road?20:0)&&c.getInt("food")==(road&&hires==3&&!c.getBoolean("ate")?3:0)&&
                p.getInventory().countItem(Items.IRON_SWORD)==(hires==1?1:0),"unexpected order, kit or payment");
        silver=money.getInt("silver");
        int[] roll=c.getIntArray("roll");
        check(roll.length==3,"roster length");
        for(int i=0;i<3;i++)check(roll[i]==(i<hires?1:0)&&c.contains("hp"+i,Tag.TAG_FLOAT)&&
                c.getFloat("hp"+i)==(i<hires?hp[i]:0),"replaced, lost or healed guard "+i);
        return c;
    }
    private void handoff(ServerPlayer p){
        var c=roster(p,true);var l=p.serverLevel();
        if(run==null)run=c.getUUID("run");
        check(run.equals(c.getUUID("run")),"second escort order");
        metres=c.getDouble("metres");
        for(int i=0;i<hires;i++){
            var f=escort[i];
            check(l.getEntity(free[i])==null&&f!=null&&f.getHealth()==hp[i]&&!f.isInWall()&&
                    l.getEntity(id(l,run,i))==f,"bad escort transfer "+i);
        }
        check(mule!=null&&mule.getHealth()==20&&l.getEntity(id(l,run,-1))==mule,"wrong pack animal");
        if(!convoy&&metres>=15){convoy=true;log("HANDOFF run="+run);}
    }
    synchronized void sample(ServerPlayer p){
        if(owner==null)initialize(p);
        var l=p.serverLevel();
        check(l.getServer().isSameThread()&&p.getUUID().equals(owner)&&p.isAlive()&&!p.isPassenger()&&
                !p.getAbilities().mayfly&&!p.isInWall(),"invalid live player");
        samples++;
        boolean measuring=hires==3&&!arrived&&(north||p.getZ()<=31);
        if(measuring){
            if(!north){north=true;startZ=p.getZ();check(startZ>=30&&near==3,"unassembled at street entrance");}
            check(previous!=null&&previousTick+1==l.getGameTime()&&!p.isSprinting()&&
                    p.position().subtract(previous).horizontalDistance()<.72,"interrupted north walk");
            steps++;
        }
        previous=p.position();previousTick=l.getGameTime();
        int seen=0,close=0,escorts=0;boolean changed=false;
        mule=null;Arrays.fill(escort,null);
        // Include the full loaded world, so a stray actor behind the player
        // cannot be hidden by a tight radius around the camera.
        for(var entity:l.getAllEntities()){
            if(!(entity instanceof LivingEntity f)||f.isRemoved())continue;
            var type=ForgeRegistries.ENTITY_TYPES.getKey(f.getType());
            if(type==null||!type.getNamespace().equals("crownatlas"))continue;
            if(type.getPath().equals("road_mule")){
                check(clear&&mule==null&&f.isAlive()&&named(f,"mule"),"unexpected mule");
                mule=f;continue;
            }
            if(!type.getPath().equals("road_fighter"))continue;
            var attacker=f.getLastHurtByMob();
            if(named(f,"bandit")){
                if(!clear&&attacker!=null&&slot(attacker.getUUID())>=0&&f.getHealth()<20)hit=true;
                continue;
            }
            check(f.isAlive()&&l.getEntity(f.getUUID())==f&&l.getEntity(f.getId())==f,"dead or orphaned guard");
            int i=slot(f.getUUID());
            if(i<0){
                check(clear,"unexpected free guard "+f.getUUID());
                int j=0;while(j<hires&&!named(f,"name"+j))j++;
                check(j<hires&&escort[j]==null,"duplicate or unknown escort");
                escort[j]=f;escorts++;continue;
            }
            check(!clear&&named(f,"name"+i)&&(seen&(1<<i))==0&&!f.isInWall(),"duplicate or stale volunteer "+i);
            seen|=1<<i;
            if(body[i]!=-1&&body[i]!=f.getId()){
                replaced++;check(!measuring,"body replaced on north walk "+i);
            }
            if(measuring&&last[i]!=null){
                var d=f.position().subtract(last[i]);
                check(d.horizontalDistance()<.72&&Math.abs(d.y)<1.15,"guard jumped "+i+" "+d);
            }
            body[i]=f.getId();last[i]=f.position();
            double gap=p.distanceTo(f);
            if(measuring)peak=Math.max(peak,gap);
            if(gap<=10)close++;
            check(f.getHealth()>0&&f.getHealth()<=hp[i],"recovered or dead volunteer "+i);
            if(f.getHealth()<hp[i]){
                hp[i]=f.getHealth();changed=true;
                if(named(attacker,"bandit"))injured=true;
            }
        }
        near=close;group=Integer.bitCount(seen);
        if(measuring){
            check(group==hires,"missing volunteer on the northern road");
            if(p.getZ()<=-117){
                check(near==hires&&startZ-p.getZ()>146,"not together on arrival");
                arrived=true;log("NORTH ids="+Arrays.toString(body));
            }
        }
        if(!joined&&group==hires){
            roster(p,false);joined=true;log("FORMED ids="+Arrays.toString(body));
        }else if(changed)roster(p,false);
        if(injured&&hit&&!contact){contact=true;log("CONTACT");}
        if(joined&&!clear&&group<hires){
            if(group==0&&contact){
                roster(p,false);clear=true;log("STOOD_DOWN");
            }else lost++;
        }
        if(clear&&escorts==hires&&mule!=null&&(!convoy||samples%10==0))handoff(p);
    }
    synchronized void verify(ServerPlayer p){
        check(owner.equals(p.getUUID())&&p.isAlive()&&joined&&contact&&clear&&convoy&&group==0&&
                (hires==1||arrived),"missing evidence");
        handoff(p);
        check(metres>=15,"escort did not depart");
        log("VERIFIED dead=0");
    }
}
