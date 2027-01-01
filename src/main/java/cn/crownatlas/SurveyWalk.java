package cn.crownatlas;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;

/** Bounded sampling on the server thread. Revisiting the same square while
 * standing still costs neither terrain reads nor network traffic. */
final class SurveyWalk {
    static final int BUDGET=96;
    private static final int[] EMPTY=new int[0];
    private static final Map<ServerPlayer,SurveyWalk> active=new IdentityHashMap<>();
    private static final int MAX=112;
    record Offset(int x,int z,int distance2){}
    private static final Offset[] SPIRAL=spiral();
    private static Offset[] spiral(){
        ArrayList<Offset> offsets=new ArrayList<>();
        for(int x=-MAX;x<=MAX;x+=4)for(int z=-MAX;z<=MAX;z+=4)if(x*x+z*z<=MAX*MAX)
            offsets.add(new Offset(x,z,x*x+z*z));
        offsets.sort(Comparator.comparingInt(Offset::distance2));
        return offsets.toArray(Offset[]::new);
    }
    static void register(){
        SurveyChannel.register();
        MinecraftForge.EVENT_BUS.addListener(SurveyWalk::tick);
        MinecraftForge.EVENT_BUS.addListener(SurveyWalk::left);
        MinecraftForge.EVENT_BUS.addListener(SurveyWalk::changed);
        MinecraftForge.EVENT_BUS.addListener(SurveyWalk::unload);
        MinecraftForge.EVENT_BUS.addListener(SurveyWalk::stop);
    }
    private static void stop(ServerStoppedEvent event){active.clear();}
    private static void left(PlayerEvent.PlayerLoggedOutEvent e){active.remove(e.getEntity());}
    private static void changed(PlayerEvent.PlayerChangedDimensionEvent e){active.remove(e.getEntity());}
    private static void unload(LevelEvent.Unload event){
        if(event.getLevel() instanceof ServerLevel world)active.values().removeIf(s->s.world==world);
    }
    private static void tick(TickEvent.LevelTickEvent e){
        if(e.phase!=TickEvent.Phase.END||!(e.level instanceof ServerLevel l)||
                !(l.getChunkSource().getGenerator() instanceof MapGenerator))return;
        long tick=l.getGameTime();
        if((tick&31)==0)active.keySet().removeIf(p->p.isRemoved()||p.hasDisconnected());
        // At most one additional historical page for this whole dimension.
        boolean spare=l.getServer().getAverageTickTime()<40;
        for(ServerPlayer p:l.players()){
            if(p.isRemoved()||p.hasDisconnected()||!p.isAlive())continue;
            var s=active.get(p);
            if(s==null||s.world!=l){
                s=new SurveyWalk(p);
                active.put(p,s);
            }
            if(!s.map.locked()&&s.update(p,tick,spare))spare=false;
        }
    }
    static void edit(ServerPlayer p,SurveyChannel.Mark m){
        var s=active.get(p);
        if(s==null||p.serverLevel()!=s.world||!s.token.equals(m.token())||s.map.locked()||
                !p.isAlive()||p.isSpectator()||p.hasDisconnected())return;
        // Collapse rapid drag/key repeats. Echo only authoritative state.
        if(s.map.mark(m.point(),VoyageBook.get(s.world).charts(p.getUUID())))s.dirtyPin=true;
    }
    static void updateSheets(ServerPlayer p){
        var s=active.get(p);
        if(s!=null&&!s.start&&s.world==p.serverLevel())
            SurveyChannel.sheets(p,s.token,VoyageBook.get(s.world).charts(p.getUUID()));
    }
    static void learn(ServerPlayer p,SandIntel report){
        if(!SurveyMap.available(p)||report.heard()!=p.serverLevel().getGameTime()||!SurveyMap.get(p).learn(report))return;
        var s=active.get(p);
        if(s!=null&&!s.start&&s.world==p.serverLevel())SurveyChannel.note(p,s.token,report);
    }
    // Same ceiling as ChartClient.detects. A scope put away or a storm
    // arriving between survey ticks can narrow sight immediately. Neither
    // an old chart nor bought road directions grant a live observation.
    static int actorRadius(int surveyed,int current){
        return Math.max(0,Math.min(64,Math.min(surveyed,current)));
    }
    static int actorRadius(ServerPlayer p){
        var s=active.get(p);
        if(s==null||s.world!=p.serverLevel()||s.start||s.map.locked()||!p.isAlive()||
                p.isRemoved()||p.isSpectator()||p.hasDisconnected())return 0;
        return actorRadius(s.range,s.sight(p));
    }
    static boolean surveyed(ServerPlayer p,Vec3 feet,int radius){
        if(radius<=0||p.position().distanceToSqr(feet)>radius*radius)return false;
        var at=BlockPos.containing(feet);
        if(!SurveyMap.known(p,at.getX(),at.getZ()))return false;
        var source=p.serverLevel().getChunkSource();
        return ChartSight.loaded((x,z)->source.getChunkNow(x,z)!=null,p.getX(),p.getZ(),feet.x,feet.z);
    }

    private final SurveyMap map;
    private final TrailLore.Watch observation=new TrailLore.Watch();
    private final ScopeSurvey scope=new ScopeSurvey();
    private final ServerLevel world;
    private final UUID token=UUID.randomUUID();
    private final ArrayDeque<Integer> oldPages=new ArrayDeque<>();
    private final List<SurveySites.Site> newSites=new ArrayList<>();
    private final BlockPos.MutableBlockPos sample=new BlockPos.MutableBlockPos();
    private final int[] changes=new int[BUDGET*2];
    private int bx,bz,range=-1,pointer;
    private boolean dirtyPin,start=true;
    private long retryAt;
    private SurveyWalk(ServerPlayer p){
        world=p.serverLevel();map=SurveyMap.get(p);
        var book=VoyageBook.get(world);
        if(!book.locked())map.reconcile(book.charts(p.getUUID()));
        int x=p.getBlockX()>>7,z=p.getBlockZ()>>7;
        // Stream the local chart first, including the pin, then distant pages
        // one at a time. A quiet tick can send one extra after login.
        var sorted=new ArrayList<>(map.sheet.pages.keySet());
        sorted.sort(Comparator.comparingInt(k->Math.abs(SurveySheet.x(k)-x)+Math.abs(SurveySheet.z(k)-z)));
        if(map.pin()!=null){
            var pin=Integer.valueOf(SurveySheet.pageOf(map.pin().getX(),map.pin().getZ()));
            if(sorted.remove(pin))sorted.add(0,pin);
        }
        oldPages.addAll(sorted);
        map.knownSites(newSites::add);
    }
    private int sight(ServerPlayer p){
        if(p.isSpectator()||!SurveySheet.inside(p.getBlockX(),p.getBlockZ()))return 0;
        int range=TrailLore.BASE;
        if(p.isUsingItem()&&p.getUseItem().is(Items.SPYGLASS))range=MAX;
        else if(map.lore()!=null&&map.lore().trained()&&TrailLore.outdoors(p))range=TrailLore.TRAINED;
        if(world.isNight())range-=20;
        if(world.isRaining())range-=16;
        if(world.isThundering())range-=12;
        var c=world.getChunkSource().getChunkNow(p.getBlockX()>>4,p.getBlockZ()>>4);
        if(c==null)return 0;
        if(c.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,p.getBlockX()&15,p.getBlockZ()&15)
                >p.getY()+16&&!world.canSeeSky(p.blockPosition()))return 12;
        return Math.max(24,range);
    }
    static boolean extraPage(boolean spare,boolean first,boolean changed,int cells,int wake){
        return spare&&!first&&!changed&&cells==0&&wake==0;
    }
    private boolean update(ServerPlayer p,long tick,boolean spare){
        var exit=observation.study(p,map,tick);
        if(exit!=null&&map.study(exit)){
            if(!start)SurveyChannel.lore(p,token,map.lore());
            var town=TrailLore.place(exit.town());
            p.displayClientMessage(map.lore().trained()?
                    TrailLore.text("earned",town,TrailLore.BASE,TrailLore.TRAINED):TrailLore.text("first",town),true);
        }
        int x=p.getBlockX()&~3,z=p.getBlockZ()&~3;
        boolean sampleNow=start||tick%3==0;
        boolean moved=x!=bx||z!=bz;
        int r=sampleNow?sight(p):range;
        boolean changed=range!=r;
        int n=0;
        if(sampleNow){
            if(moved||changed||tick>=retryAt){
                bx=x;bz=z;range=r;pointer=0;retryAt=tick+60;
            }
            if(range>0&&pointer<SPIRAL.length){
                n=survey();
                if(n!=0)map.setDirty();
                if(n!=0||moved||changed)discover(tick);
            }
        }
        if(scope.observe(p,map,tick,actorRadius(range,r)))dirtyPin=true;
        int[] wake=EMPTY;
        if(sampleNow&&range>0&&map.sheet.known(x,z)){
            var contract=VoyageBook.get(world).contract(p.getUUID());
            if(contract!=null&&contract.onDuty()&&world.getEntity(contract.id) instanceof Windship hull&&
                    hull.aboard(p)&&map.wake.note(p.getBlockX(),p.getBlockZ())){
                map.setDirty();
                wake=new int[]{SurveySheet.key(p.getBlockX(),p.getBlockZ())};
            }
        }
        if(start)wake=map.wake.snapshot();
        Integer k=oldPages.poll();
        if(!start&&!changed&&!dirtyPin&&n==0&&newSites.isEmpty()&&k==null&&wake.length==0)return false;
        SurveyChannel.send(p,new SurveyChannel.Frame(token,p.getUUID(),world.dimension().location(),start,range,
                map.pin(),n==0?EMPTY:Arrays.copyOf(changes,n),k==null?0:k,
                k==null?EMPTY:map.sheet.pages.get(k).cells.clone(),wake,List.copyOf(newSites)));
        boolean extra=!oldPages.isEmpty()&&extraPage(spare,start,changed||dirtyPin||!newSites.isEmpty(),n,wake.length);
        if(start){
            var owned=VoyageBook.get(world).charts(p.getUUID());
            if(owned.any())SurveyChannel.sheets(p,token,owned);
            SurveyChannel.note(p,token,map.intel());
            SurveyChannel.lore(p,token,map.lore());
        }
        start=false;dirtyPin=false;newSites.clear();
        if(extra){
            int next=oldPages.remove();
            SurveyChannel.send(p,new SurveyChannel.Frame(token,p.getUUID(),world.dimension().location(),false,range,
                    map.pin(),EMPTY,next,map.sheet.pages.get(next).cells.clone(),EMPTY,List.of()));
        }
        return extra;
    }
    private int survey(){
        int n=0,tries=0;
        int cx=Integer.MAX_VALUE,cz=0;
        LevelChunk chunk=null;
        while(pointer<SPIRAL.length&&tries<BUDGET){
            var d=SPIRAL[pointer++];
            if(d.distance2>range*range){pointer=SPIRAL.length;break;}
            int x=bx+d.x,z=bz+d.z;
            if(!SurveySheet.inside(x,z)||map.sheet.known(x,z))continue;
            tries++;
            if(cx!=(x>>4)||cz!=(z>>4)){
                cx=x>>4;cz=z>>4;
                chunk=world.getChunkSource().getChunkNow(cx,cz);
            }
            if(chunk==null)continue;
            int shades=SurveyGround.sample(chunk,x,z,sample);
            if(!map.sheet.record(x,z,shades))continue;
            changes[n++]=SurveySheet.key(x>>2,z>>2);changes[n++]=shades;
        }
        return n;
    }
    private void discover(long tick){
        for(var site:SurveySites.ALL.values()){
            int dx=site.x()-bx,dz=site.z()-bz;
            int proximity=site.type()==5?36:site.type()==4?72:64;
            if(Math.abs(dx)>proximity||Math.abs(dz)>proximity||dx*dx+dz*dz>proximity*proximity)continue;
            if(map.visit(site,tick))newSites.add(site);
        }
    }
}
