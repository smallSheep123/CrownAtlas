package cn.crownatlas;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import java.io.IOException;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.HouseSite.CHEST;

/** Only the disposable display survey. The ordinary house walk owns the offer,
 * payment, entry, world marker, logout and reopen. Never issue a vault receipt. */
final class AtlasSmokeHouseDisplay {
    enum Result { WAIT, SAVE, DONE }
    private enum Visit {
        READY,FIRST,PICK,PUT,SPLIT,FILL,STORE,WALL,LOADED,SECOND,FULL,REFUSED,RETAINED,
        THIRD,FREE,MERGE,SPACE,CLAIM,TAKEN,EMPTY,BACK,FOURTH,PROOF,END
    }
    private static final String TAP="atlas_display_click";
    private static final List<String> PHOTOS=List.of("store","wall","rejoin","full","retained",
            "space","taken","empty","back","fourth");
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final Consumer<RenderLevelStageEvent> render=this::frame;
    private Visit visit=Visit.READY;
    private int age,draws;
    private volatile boolean armed;
    private volatile ItemStack expected;
    private volatile int opens,window,answered,returns;
    private volatile String fault;
    private volatile ListTag pack;
    private volatile Thread leaving;
    private int sent,stages;
    private boolean stored,taken;

    List<String> frames(List<String> home){
        return Stream.concat(home.stream().limit(4),PHOTOS.stream().map(AtlasSmokeHouseDisplay::label)).toList();
    }
    private static String label(String key){return "regional_house_display_"+key;}
    boolean pending(){return armed&&expected==null;}
    Thread leaving(){return leaving;}
    boolean returned(){return returns>0;}

    // One marked-world allocation. A split in the real chest screen fills the
    // sword's old slot. Combining two papers later frees exactly hotbar slot 0.
    void supply(ServerPlayer p){
        var bag=p.getInventory();
        var l=p.serverLevel();
        var box=(ChestBlockEntity)l.getBlockEntity(CHEST);
        check(pending()&&p.onGround()&&p.position().distanceToSqr(-19.5,83,44.5)<.25&&
                p.containerMenu==p.inventoryMenu&&p.inventoryMenu.getCarried().isEmpty()&&
                bag.isEmpty()&&bag.selected==0&&bag.items.size()==36&&HouseSite.present(l)&&
                VoyageBook.get(l).escorts.live(p.getUUID())==null&&HouseStorage.canOpen(p,CHEST)&&box!=null,
                "unsafe display supply");
        var raw=box.saveWithoutMetadata();
        check(!raw.contains("LootTable")&&!raw.contains("Lock")&&box.isEmpty(),"occupied display chest");
        var sword=new ItemStack(Items.IRON_SWORD);
        sword.setHoverName(Component.literal("QA #37"));
        sword.setDamageValue(37);
        sword.getOrCreateTag().putString("crownatlas:display_qa","iron_37");
        for(int i=0;i<36;i++)bag.setItem(i,i==9?sword:new ItemStack(Items.PAPER,i==0?2:1));
        bag.setChanged();p.inventoryMenu.broadcastChanges();
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,false,RenderLevelStageEvent.class,render);
        log("HOUSE_DISPLAY_FIXTURE localQA=true sword=1 damage=37 paper=36 owner="+p.getUUID()+" tag="+sword.getTag());
        expected=sword.copy();
    }

    private boolean sword(ItemStack item){return ItemStack.matches(expected,item);}
    private static boolean paper(ItemStack item,int n){return item.is(Items.PAPER)&&item.getCount()==n&&!item.hasTag();}
    private boolean exact(Player p,int state){
        var bag=p.getInventory();
        if(bag.selected!=0)return false;
        for(int i=0;i<36;i++){
            var item=bag.getItem(i);
            if(i==0&&state!=0){
                if(state==1?!item.isEmpty():!sword(item))return false;
            }else if(!paper(item,i==1&&state!=0?2:1))return false;
        }
        return true;
    }

    // 0: full of paper, 1: only the selected slot is empty, 2: sword in hand.
    private void contents(ServerPlayer p,int state){
        var box=(ChestBlockEntity)p.serverLevel().getBlockEntity(CHEST);
        check(box!=null&&exact(p,state)&&p.containerMenu.getCarried().isEmpty()&&
                (state==2?box.isEmpty():sword(box.getItem(0))),"wrong display inventories "+state);
    }
    void sample(ServerPlayer p){
        if(expected==null)return;
        check(fault==null,"unexpected click "+fault);
        var l=p.serverLevel();
        check(HouseStorage.canOpen(p,CHEST),"lost private chest");
        var chest=(ChestBlockEntity)l.getBlockEntity(CHEST);
        var menu=p.containerMenu;
        var hand=menu.getCarried();
        int swords=0,papers=0;
        for(var container:List.of(p.getInventory(),chest))for(int i=0;i<container.getContainerSize();i++){
            var item=container.getItem(i);
            if(item.isEmpty())continue;
            if(container==chest)check(i==0&&sword(item),"wrong chest contents");
            else check(i<36,"unexpected armour or offhand");
            if(sword(item))swords++;
            else{
                check(paper(item,1)||paper(item,2),"changed stack "+item);
                papers+=item.getCount();
            }
        }
        if(!hand.isEmpty()){
            if(sword(hand))swords++;
            else{check(paper(hand,1),"unexpected cursor");papers++;}
        }
        check(swords==1&&papers==36&&p.getInventory().selected==0&&
                l.getEntitiesOfClass(ItemEntity.class,p.getBoundingBox().inflate(5),
                        e->e.getItem().is(Items.IRON_SWORD)||e.getItem().is(Items.PAPER)).isEmpty(),
                "lost, dropped or duplicated display stack");
        if(menu instanceof ChestMenu open){
            check(open.getContainer()==chest&&open.getRowCount()==3&&open.containerId>0,"wrong private menu");
            if(window==0){
                int n=opens+1;
                check(n<=4&&returns==(n==1?0:n==4?2:1)&&hand.isEmpty(),"wrong display opening "+n);
                if(n==1)check(chest.isEmpty()&&sword(p.getInventory().getItem(9)),"wrong first opening");
                else contents(p,n==4?2:0);
                log("HOUSE_DISPLAY_OPEN n="+n+" menu="+open.containerId+" slot="+(chest.isEmpty()?0:1)+
                        " hand="+(sword(p.getMainHandItem())?1:0)+" feet="+p.position());
                window=open.containerId;opens=n;
            }
            check(open.containerId==window,"changed display menu");
            if(!stored&&opens==1&&sword(chest.getItem(0))&&exact(p,0)&&hand.isEmpty()){
                log("HOUSE_DISPLAY_STORED slot=0 count=1 full=36 cursor=0");stored=true;
            }
        }else{
            check(menu==p.inventoryMenu&&hand.isEmpty(),"unexpected display menu");
            if(window!=0)contents(p,opens<=2?0:2);
            window=0;
        }
    }

    // The vanilla failed QUICK_MOVE sends no purchase or withdrawal receipt.
    // Bracket its actual handler on the integrated server queue instead.
    private void edge(ServerPlayer p,ServerboundContainerClickPacket click,boolean before){
        try{
            int n=answered+1;
            check(n<=2&&p.containerMenu instanceof ChestMenu menu&&menu.containerId==window&&
                    click.getContainerId()==window&&click.getSlotNum()==0&&click.getButtonNum()==0&&
                    menu.getContainer()==p.serverLevel().getBlockEntity(CHEST)&&opens==n+1,"wrong click");
            int state=n==1?0:before?1:2;
            contents(p,state);
            log("HOUSE_DISPLAY_QUICK n="+n+" when="+(before?"BEFORE":"AFTER")+" menu="+window+
                    " slot="+(state==2?0:1)+" free="+(state==1?1:0)+" hand="+(state==2?1:0)+
                    " tick="+p.serverLevel().getGameTime());
            if(!before){taken=n==2;answered=n;}
        }catch(RuntimeException|AssertionError error){fault=error.toString();}
    }
    private void observe(ServerPlayer p){
        var server=p.serverLevel().getServer();
        var connection=p.connection.connection;
        var pipe=connection.channel().pipeline();
        var where=pipe.context(connection);
        check(connection.isMemoryConnection()&&where!=null&&pipe.context(TAP)==null,"display sample requires local connection");
        pipe.addBefore(where.name(),TAP,new ChannelInboundHandlerAdapter(){
            @Override public void channelRead(ChannelHandlerContext ctx,Object msg)throws Exception{
                if(msg instanceof ServerboundContainerClickPacket click&&click.getClickType()==ClickType.QUICK_MOVE){
                    server.execute(()->edge(p,click,true));
                    ctx.fireChannelRead(msg);
                    server.execute(()->edge(p,click,false));
                }else ctx.fireChannelRead(msg);
            }
        });
    }

    void depart(ServerPlayer p){
        check(window==0&&stored&&(returns==0?opens==1:opens==3&&taken&&answered==2),"premature display save");
        contents(p,returns*2);
        if(returns==1)p.connection.connection.channel().pipeline().remove(TAP);
        pack=p.getInventory().save(new ListTag());
        leaving=p.serverLevel().getServer().getRunningThread();
    }
    boolean disk(CompoundTag player){
        var list=player.getList("Inventory",Tag.TAG_COMPOUND);
        if(list.size()!=36||!list.equals(pack)||player.getInt("SelectedItemSlot")!=0)return false;
        log("HOUSE_DISPLAY_DISK n="+(returns+1)+" same=true slots=36 hand="+returns+" paper=36");
        return true;
    }
    boolean clientPack(Player p){return expected!=null&&exact(p,returns*2);}
    void back(ServerPlayer p){
        check(returns<2&&window==0&&leaving!=p.serverLevel().getServer().getRunningThread()&&
                pack.equals(p.getInventory().save(new ListTag())),"display player changed after login");
        contents(p,returns*2);
        if(returns==0)observe(p);
        log("HOUSE_DISPLAY_REJOIN n="+(returns+1)+" slot="+(1-returns)+" hand="+returns+
                " owner="+p.getUUID()+" feet="+p.position());
        returns++;
    }

    private void advance(){
        visit=Visit.values()[visit.ordinal()+1];age=draws=0;
    }
    private void frame(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES||expected==null)return;
        // Visit advances before disconnecting. Count a new world's frames only
        // once its server has verified the restored pair of inventories.
        if(visit==Visit.LOADED&&returns!=1||visit==Visit.BACK&&returns!=2){
            draws=0;
            return;
        }
        var target=switch(visit){
            case WALL,LOADED,RETAINED->expected;
            case EMPTY,BACK,END->ItemStack.EMPTY;
            default->null;
        };
        if(target==null)return;
        var mc=Minecraft.getInstance();
        draws=window==0&&mc.screen==null&&HouseDisplayClient.showing(mc,target)?draws+1:0;
    }
    Result drive(Minecraft mc,AtlasSmokeHouse home,BiPredicate<Minecraft,String> photo)throws IOException{
        var p=mc.player;
        check(++age<360&&fault==null,"display timeout "+visit+" "+fault+" "+mc.screen+" "+mc.hitResult);
        switch(visit){
            case READY->{
                if(!armed&&age>=12&&p.onGround()&&p.getDeltaMovement().horizontalDistance()<.005&&home.look(mc,CHEST)){
                    check(p.getInventory().isEmpty()&&p.getInventory().selected==0&&mc.screen==null,"wrong player kit");
                    home.displayClient(mc);armed=true;
                }
                if(expected!=null&&sword(p.getInventory().getItem(9))&&paper(p.getMainHandItem(),2))advance();
            }
            case FIRST,SECOND,THIRD,FOURTH->{
                if(age>=8&&mc.screen==null&&window==0&&home.look(mc,CHEST)){
                    log("HOUSE_DISPLAY_USE n="+(opens+1)+" feet="+p.position());
                    KeyMapping.click(mc.options.keyUse.getKey());advance();
                }
            }
            case WALL,LOADED,RETAINED,EMPTY,BACK,END->{
                var at=HouseDisplayClient.MOUNT;
                boolean empty=visit==Visit.EMPTY||visit==Visit.BACK||visit==Visit.END;
                if(mc.screen!=null||window!=0||!p.onGround()||!walk.face(mc,at.x,at.y,at.z)||
                        draws<6||!HouseDisplayClient.showing(mc,empty?ItemStack.EMPTY:expected))break;
                check(exact(p,empty?2:0),"wrong hands looking at display");
                if(visit==Visit.END)return Result.DONE;
                String name=switch(visit){
                    case WALL->"wall";case LOADED->"rejoin";case RETAINED->"retained";case EMPTY->"empty";
                    default->"back";
                };
                if(!photo.test(mc,label(name)))break;
                log("HOUSE_DISPLAY_VIEW name="+name+" rendered="+(empty?0:1)+" frames="+draws+
                        " same=true feet="+p.position());
                boolean save=visit==Visit.WALL||visit==Visit.EMPTY;
                stages++;advance();
                if(save)return Result.SAVE;
            }
            default->menu(mc,photo);
        }
        return Result.WAIT;
    }

    private void quick(Minecraft mc,ChestMenu menu){
        check(mc.gameMode!=null&&menu.containerId==window&&sword(menu.getSlot(0).getItem())&&
                menu.getCarried().isEmpty()&&sent==answered,"invalid quick transfer");
        log("HOUSE_DISPLAY_REQUEST n="+(++sent)+" menu="+window+" type=QUICK_MOVE slot=0");
        mc.gameMode.handleInventoryMouseClick(menu.containerId,0,0,ClickType.QUICK_MOVE,mc.player);
        advance();
    }
    private void menu(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(!(mc.screen instanceof ContainerScreen screen)||age<8)return;
        var m=screen.getMenu();
        int n=switch(visit){
            case PICK,PUT,SPLIT,FILL,STORE->1;
            case FULL,REFUSED->2;
            case PROOF->4;
            default->3;
        };
        if(opens!=n||m.containerId!=window)return;
        check(m.getRowCount()==3&&m.slots.size()==63&&!HouseDisplayClient.showing(mc,expected),"wrong display menu");
        var first=m.getSlot(0).getItem();
        var cursor=m.getCarried();
        var hand=m.getSlot(54).getItem();
        switch(visit){
            case PICK->{
                if(first.isEmpty()&&cursor.isEmpty()&&sword(m.getSlot(27).getItem())){
                    AtlasSmokeHouse.slot(screen,27,0);advance();
                }
            }
            case PUT->{
                if(first.isEmpty()&&sword(cursor)){AtlasSmokeHouse.slot(screen,0,0);advance();}
            }
            case SPLIT->{
                if(sword(first)&&cursor.isEmpty()&&paper(hand,2)){AtlasSmokeHouse.slot(screen,54,1);advance();}
            }
            case FILL->{
                if(paper(cursor,1)&&!m.getSlot(27).hasItem()){AtlasSmokeHouse.slot(screen,27,0);advance();}
            }
            case STORE,REFUSED->{
                boolean full=visit==Visit.REFUSED;
                if(stored&&(!full||answered==1)&&sword(first)&&cursor.isEmpty()&&exact(mc.player,0)&&
                        photo.test(mc,label(full?"full":"store"))){
                    screen.onClose();advance();
                }
            }
            case FULL->{if(exact(mc.player,0))quick(mc,m);}
            case FREE->{
                if(answered==1&&sword(first)&&cursor.isEmpty()&&exact(mc.player,0)){
                    AtlasSmokeHouse.slot(screen,54,0);advance();
                }
            }
            case MERGE->{
                if(paper(cursor,1)&&paper(m.getSlot(55).getItem(),1)){
                    AtlasSmokeHouse.slot(screen,55,0);advance();
                }
            }
            case SPACE->{
                if(sword(first)&&cursor.isEmpty()&&exact(mc.player,1)&&photo.test(mc,label("space")))advance();
            }
            case CLAIM->{if(exact(mc.player,1))quick(mc,m);}
            case TAKEN,PROOF->{
                if(answered==2&&first.isEmpty()&&cursor.isEmpty()&&exact(mc.player,2)&&
                        photo.test(mc,label(visit==Visit.TAKEN?"taken":"fourth"))){
                    screen.onClose();advance();
                }
            }
            default->throw new IllegalStateException("display menu "+visit);
        }
    }

    void verify(ServerPlayer p){
        MinecraftForge.EVENT_BUS.unregister(render);
        contents(p,2);
        check(visit==Visit.END&&stages==5&&stored&&taken&&opens==4&&window==0&&
                sent==2&&answered==2&&returns==2&&fault==null&&expected.getDamageValue()==37&&
                expected.hasCustomHoverName()&&expected.getHoverName().getString().equals("QA #37")&&
                expected.getTag().getString("crownatlas:display_qa").equals("iron_37")&&
                HouseStorage.canOpen(p,CHEST)&&p.containerMenu==p.inventoryMenu,"incomplete display");
    }
}
