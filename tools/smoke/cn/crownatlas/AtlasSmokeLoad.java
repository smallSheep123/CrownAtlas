package cn.crownatlas;

import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.LevelResource;
import static cn.crownatlas.AtlasSmoke.log;
import static cn.crownatlas.EscortLedger.Act;
import static java.lang.Math.abs;

/** Three real walks over the same eight blocks. Only this disposable QA
 * world gets fixtures. Movement, attribute sync and K are production code. */
final class AtlasSmokeLoad implements AtlasSmokeRegional {
    private static final int[] GRAMS={26100,58100,0},SLOW={0,24,0};
    private static final List<String> SHOTS=List.of("regional_load_light","regional_load_heavy","regional_load_clear");
    private final UUID traveller;
    private final ItemStack[] temporary;
    private final double base;
    private volatile int requested,ready=-1;
    private int applied=-1,changed,samples;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final double[] stride=new double[3];
    private final int[] frames=new int[3];
    private int leg,age,settled,view;
    private double previous=Double.NaN;
    private boolean arrived;

    private static void require(boolean ok,String message){AtlasSmoke.check(ok,message);}
    /** Isolated MC slot/registry proof. It never equips or edits the player. */
    static void check(ServerPlayer p){
        var bag=new Inventory(p);
        bag.items.set(0,new ItemStack(Items.IRON_SWORD));
        bag.offhand.set(0,new ItemStack(Items.SHIELD));
        for(var item:RoadKit.pieces(Act.MAIL))bag.armor.set(
                ((net.minecraft.world.item.ArmorItem)item.getItem()).getEquipmentSlot().getIndex(),item);
        bag.items.set(1,new ItemStack(Items.COBBLESTONE,64));
        bag.items.set(2,new ItemStack(Items.OAK_PLANKS,64));
        require(RoadLoad.weigh(bag,ItemStack.EMPTY,0).grams()==GRAMS[0],"slot duplicated or building materials counted");
        bag.items.set(3,new ItemStack(Items.ARROW,12));
        bag.items.set(4,new ItemStack(Items.BREAD,2));
        bag.items.set(5,new ItemStack(Items.IRON_PICKAXE));
        var bow=new ItemStack(Items.BOW);
        bow.setDamageValue(bow.getMaxDamage()-1);
        require(RoadLoad.weigh(bag,bow,11_000).grams()==42_300,"worn trophy, cursor, food or freight");
        require(RoadLoadItems.stack(new ItemStack(Items.IRON_INGOT,9))==
                RoadLoadItems.stack(new ItemStack(Items.IRON_BLOCK)),"metal compression");
        var speed=new AttributeInstance(Attributes.MOVEMENT_SPEED,a->{});
        RoadLoad.adjust(speed,24);
        require(speed.getModifier(RoadLoad.ID)!=null&&!speed.save().contains("Modifiers"),"permanent load");
        RoadLoad.adjust(speed,0);
        require(speed.getModifier(RoadLoad.ID)==null,"sticky load");
        log("LOAD_ITEMS_OK kit=26100 mixed=42300 transient=true");
    }
    private static boolean scratch(ServerPlayer p){
        var level=p.serverLevel();
        var host=level.getServer();
        var world=host.getWorldData().getLevelName();
        return Boolean.getBoolean("atlas.smoke")&&host.isSameThread()&&host.getPlayerCount()==1&&
                host.isSingleplayer()&&!host.isPublished()&&host.overworld()==level&&
                world.matches("AtlasQA-[a-f0-9-]{36}")&&
                host.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().endsWith(world);
    }
    AtlasSmokeLoad(ServerPlayer p){
        require(scratch(p)&&p.getInventory().isEmpty()&&p.inventoryMenu.getCarried().isEmpty()&&
                RoadLoad.read(p,VoyageBook.get(p.serverLevel())).grams()==0,"not a fresh load world");
        check(p);
        traveller=p.getUUID();
        temporary=new ItemStack[p.getInventory().getContainerSize()];
        base=p.getAttributeValue(Attributes.MOVEMENT_SPEED);
        require(base>0&&!p.isSprinting(),"bad initial walk");
    }
    @Override public List<String> frames(){return SHOTS;}
    private void equip(ServerPlayer p,int phase){
        require(scratch(p)&&p.containerMenu==p.inventoryMenu&&p.inventoryMenu.getCarried().isEmpty(),
                "load fixture outside scratch");
        var bag=p.getInventory();
        if(phase==0){
            require(bag.isEmpty(),"unexpected starter gear");
            for(var act:List.of(Act.WEAPON,Act.MAIL,Act.SHIELD)){
                var kit=RoadKit.assemble(p,act);
                require(kit!=null,"missing sample kit");
                kit.handOver(p);
            }
            for(int i=0;i<temporary.length;i++)if(!bag.getItem(i).isEmpty())temporary[i]=bag.getItem(i);
        }else if(phase==1){
            require(bag.getItem(9).isEmpty(),"occupied test pocket");
            temporary[9]=new ItemStack(Items.IRON_INGOT,32);
            bag.setItem(9,temporary[9]);
        }else{
            for(int i=0;i<temporary.length;i++)if(temporary[i]!=null){
                require(bag.getItem(i)==temporary[i],"not a test item at "+i);
                bag.setItem(i,ItemStack.EMPTY);
            }
        }
        bag.setChanged();p.inventoryMenu.broadcastChanges();
        changed=p.tickCount;
        applied=phase;
    }
    @Override public void sample(ServerPlayer p){
        require(traveller.equals(p.getUUID())&&p.isAlive()&&!p.isPassenger()&&!p.getAbilities().flying&&
                !p.isFallFlying()&&!p.isInWaterOrBubble()&&!p.isSprinting(),"not walking");
        if(requested!=applied)equip(p,requested);
        var b=VoyageBook.get(p.serverLevel());
        var load=RoadLoad.read(p,b);
        require(!b.locked()&&b.coins(traveller)==6&&load.grams()==GRAMS[applied]&&
                load.slowPercent()==SLOW[applied],"wrong server load "+load);
        if(p.tickCount-changed<=RoadLoad.INTERVAL)return;
        var speed=p.getAttribute(Attributes.MOVEMENT_SPEED);
        require(speed!=null&&(speed.getModifier(RoadLoad.ID)!=null)==(applied==1)&&
                abs(speed.getValue()-base*(1-SLOW[applied]/100.0))<1e-7,"wrong walking attribute at "+applied);
        if(ready!=applied)log("LOAD_SERVER phase="+applied+" grams="+load.grams()+" speed="+speed.getValue());
        samples++;
        ready=applied;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);
        if(leg==3)return true;
        if(++age>440)throw new IllegalStateException("load timeout leg="+leg+" ready="+ready+" at="+mc.player.position());
        if(ready!=leg)return false;
        var p=mc.player;
        if(!arrived){
            double z=p.getZ();
            if(z>58&&z<63&&Double.isFinite(previous)){
                stride[leg]+=abs(z-previous);
                frames[leg]++;
            }
            previous=z;
            arrived=walk.go(mc,.5,leg==1?64.5:56.5,.34);
            return false;
        }
        if(++settled<=15)return false;
        if(mc.screen==null&&settled%15==1)KeyMapping.click(EscortClient.PARTY.getKey());
        if(!(mc.screen instanceof EscortClient.Panel panel))return false;
        var weight=panel.offer.load();
        require(panel.actor==null&&weight.grams()==GRAMS[leg]&&weight.limitGrams()==35000&&
                weight.slowPercent()==SLOW[leg],"K mismatch "+weight);
        require(abs(p.getAttributeValue(Attributes.MOVEMENT_SPEED)-base*(1-SLOW[leg]/100.0))<1e-6,
                "client attribute mismatch");
        if(++view<10||!photo.test(mc,SHOTS.get(leg)))return false;
        require(frames[leg]>=16,"insufficient steady steps");
        stride[leg]/=frames[leg];
        log("LOAD_MENU phase="+leg+" grams="+weight.grams()+" slow="+weight.slowPercent()+
                " stride="+stride[leg]+" ticks="+frames[leg]);
        panel.onClose();
        previous=Double.NaN;arrived=false;settled=view=age=0;
        if(++leg<3)requested=leg;
        return leg==3;
    }
    @Override public void verify(ServerPlayer p){
        require(leg==3&&ready==2&&samples>60&&p.getInventory().isEmpty()&&
                p.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(RoadLoad.ID)==null&&
                abs(p.getAttributeValue(Attributes.MOVEMENT_SPEED)-base)<1e-7,"not restored");
        require(stride[0]>.17&&stride[0]<.25&&abs(stride[1]/stride[0]-.76)<.09&&
                abs(stride[2]/stride[0]-1)<.09,"not actual walking speeds "+java.util.Arrays.toString(stride));
        log("REGIONAL_LOAD_OK light=26100 heavy=58100 slow=24 restored=true samples="+samples+
                " metresPerTick="+java.util.Arrays.toString(stride));
    }
}
