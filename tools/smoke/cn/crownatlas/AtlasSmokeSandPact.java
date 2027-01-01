package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_M;

/** A civilian between the flags. No forged letters, fixed combat clock,
 * allegiance, change to AI, player teleport or injected casualties. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeSandPact implements AtlasSmokeRegional {
    private static volatile AtlasSmokeSandPact active;
    private static final String KEY="journey.crownatlas.sand.pact.";
    private static final Vec3 LOOK=SandField.center().add(0,1.45,0);
    private enum Step { WALK, FIGHT, FIRST, ACK, SECOND, RESULT, EXIT, MAP, READ, CLOSE, SAVE, DONE }
    private record Window(UUID batch,long now,boolean talkable,boolean crouched,int wheat,int copper){}
    private final Path save;
    private final String scratch;
    private final long seed;
    private final ServerLevel first;
    private final UUID who;
    private final AtlasSmokeSandField field;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private volatile Window window;
    private volatile Step step=Step.WALK;
    private volatile AtlasSmokeFreeMarchSave reload;
    private volatile SandIntel pact;
    private volatile boolean returned;
    private Vec3 feet;
    private int age,side,taps,requests,carries,done,pages;
    private long firstTap,lastTap;
    private String reply;
    private boolean unfolded,carryShot,fighting;

    AtlasSmokeSandPact(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        first=p.serverLevel();who=p.getUUID();
        check(SurveyMap.get(p).intel()==null&&SurveyMap.pin(p)==null,"expected a new chart");
        field=AtlasSmokeSandField.neutral(p,save,scratch,seed);active=this;
    }
    @Override public List<String> frames(){
        return List.of("regional_sand_ranks","regional_pact_battle","regional_pact_carry",
                "regional_pact_done","regional_pact_retreat","regional_pact_report","regional_pact_again");
    }
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var test=active;
        if(test==null||!(e.getMessage().getContents() instanceof TranslatableContents text)||
                !text.getKey().startsWith(KEY))return;
        switch(text.getKey().substring(KEY.length())){
            case "carry"->{test.carries++;test.reply="carry";}
            case "done"->{test.done++;test.reply="done";}
            case "retry","even"->test.reply=text.getKey().substring(KEY.length());
            case "denied"->test.reply="denied";
        }
    }
    private static boolean even(int wheat,int copper){
        return wheat>0&&copper>0&&wheat<12&&copper<12&&Math.abs(wheat-copper)<=2;
    }
    static void validate(SandFront f,SurveyMap chart,UUID who,long now,SandIntel note){
        check(!f.locked()&&f.agreed()&&f.phase()==Phase.TRUCE&&f.owner()==0&&f.allegiance(who)==0&&
                !f.scene.active()&&even(f.alive(1),f.alive(2)),"not a mutual stand-down");
        check(note!=null&&!chart.locked()&&note.equals(chart.intel())&&chart.pin()==null&&
                note.source()==SandIntel.Source.FLAG&&note.news()==SandIntel.News.PACT&&
                note.heard()<=now&&note.west()==0&&note.south()==0,"missing dated flag note");
        var r=SandDispatch.report(f,now);
        check(r!=null&&r.west()==2&&r.south()==3&&r.west()==Waystation.fare(134,123)-1&&
                r.south()==Waystation.fare(134,135)-1&&
                r.news().getContents() instanceof TranslatableContents msg&&msg.getKey().equals(KEY+"news")&&
                Waystation.sandQuote(134,123,f,now)==2&&Waystation.sandQuote(134,135,f,now)==3&&
                Waystation.sandQuote(123,134,f,now)==Waystation.fare(123,134)&&
                Waystation.sandQuote(135,134,f,now)==Waystation.fare(135,134),"wrong news or coach fare");
    }
    @Override public void sample(ServerPlayer p){
        var l=p.serverLevel();
        if(step==Step.SAVE||reload!=null&&(!reload.done()||p.isRemoved()))return;
        if(reload!=null){
            if(returned)return;
            var b=VoyageBook.get(l);
            var f=SandFront.get(l);
            check(first!=l&&p.getUUID().equals(who)&&p.position().distanceToSqr(feet)<.04&&
                    p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.getHealth()==20&&
                    p.getInventory().isEmpty()&&!b.locked()&&b.coins(who)==6&&window.batch.equals(f.batch())&&
                    l.getDayTime()==l.getGameTime()&&l.getEntitiesOfClass(RoadFighter.class,new AABB(LOOK,LOOK).inflate(60),
                    a->a.isAlive()&&a.sandIndex()>=0).isEmpty(),"changed world, civilian or fighters on return");
            validate(f,SurveyMap.get(p),who,l.getGameTime(),pact);
            returned=true;return;
        }
        field.sample(p);
        feet=p.position();
        long now=l.getGameTime();var f=SandFront.get(l);
        check(f.allegiance(who)==0,"visitor accidentally signed on");
        if(f.phase()==Phase.PEACE||f.phase()==Phase.STANDOFF)return;
        int w=f.alive(1),c=f.alive(2);
        var map=SurveyMap.get(p);
        if(f.phase()==Phase.WAR){
            boolean can=f.talkable(who,now);
            check(!f.agreed()&&(!can||even(w,c))&&(map.intel()==null||map.intel().news()!=SandIntel.News.PACT),
                    "premature agreement or casualties");
            window=new Window(f.batch(),now,can,p.isShiftKeyDown(),w,c);
        }else if(pact==null){
            check(step==Step.RESULT&&window!=null&&window.batch.equals(f.batch())&&p.isShiftKeyDown()&&
                    ReedGateDesk.clear(p,p.getEyePosition(),SandField.flag(3-side))&&
                    now-firstTap<=302&&now>=lastTap,"battle ended without personal confirmation");
            var heard=map.intel();
            validate(f,map,who,now,heard);
            var terms=SandPact.read(f.save(new CompoundTag()).getCompound("pact"));
            check(terms.broker().equals(who)&&terms.batch().equals(window.batch)&&terms.first()==side&&
                    terms.offered()>=firstTap&&heard.heard()>terms.offered()&&heard.heard()-terms.offered()<=300&&
                    heard.heard()>=lastTap&&now-heard.heard()<=2,"wrong signatory or time on the chart");
            log("PACT_AGREED batch="+f.batch()+" at="+now+" heard="+heard.heard()+" wheat="+w+" copper="+c+
                    " source=FLAG owner=0 west=2 south=3 neutral=true");
            pact=heard;
        }else{
            check(f.agreed()&&pact.equals(map.intel()),"second settlement replaced the original");
        }
    }
    private void move(Step next){age=0;step=next;}
    private boolean aim(Minecraft mc){return walk.face(mc,LOOK.x,LOOK.y,LOOK.z);}
    private void faceStone(Minecraft mc,boolean finish){
        int target=finish?3-side:side;
        var pos=SandField.flag(target);
        boolean facing=walk.face(mc,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5);
        Window w=window;
        // A kill between the two clicks can invalidate an earlier balance.
        // Wait for a real opportunity again, or start a fresh approach.
        if(finish&&w.now-firstTap>272){
            side=target;move(Step.FIRST);return;
        }
        if(!facing||!w.talkable||w.now-lastTap<7||w.crouched!=finish||mc.player.isShiftKeyDown()!=finish||
                !(mc.hitResult instanceof BlockHitResult hit)||!hit.getBlockPos().equals(pos))return;
        check(even(w.wheat,w.copper)&&mc.player.getMainHandItem().isEmpty()&&mc.player.onGround()&&
                mc.level.getBlockState(pos).is(target==1?Blocks.MOSSY_STONE_BRICKS:Blocks.CUT_RED_SANDSTONE),
                "missed the actual flagstone");
        if(!finish){firstTap=w.now;requests++;}
        lastTap=w.now;reply=null;taps++;
        log("PACT_TAP batch="+w.batch+" n="+taps+" at="+w.now+" side="+target+" sneak="+finish+
                " wheat="+w.wheat+" copper="+w.copper);
        move(finish?Step.RESULT:Step.ACK);
        mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,hit);
    }
    private void paper(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(!(mc.screen instanceof ChartScreen u)||u.view()==null||age<8||!pact.equals(u.source.intel()))return;
        check(u.source.pin()==null&&u.noteX()>=u.view().left()&&u.noteX()<u.view().right(),"flag report hidden");
        var v=u.view();
        if(!unfolded){
            check(u.notes().isEmpty()&&u.mouseClicked(u.noteX(),v.top()-17,0)&&v.equals(u.view()),"report moved M");
            u.mouseReleased(u.noteX(),v.top()-17,0);
            unfolded=true;age=0;return;
        }
        check(u.notes().equals(pact.lines(mc.level.getGameTime()))&&u.notes().size()==2&&
                u.notes().get(1).getContents() instanceof TranslatableContents txt&&
                txt.getKey().equals("journey.crownatlas.sand.intel.pact"),"wrong report on M");
        if(!shot.test(mc,pages==0?"regional_pact_report":"regional_pact_again"))return;
        log("PACT_MAP n="+(++pages)+" batch="+window.batch+" heard="+pact.heard()+" source=FLAG news=PACT");
        check(u.mouseClicked(u.view().right()-10,u.view().top()-17,0)&&u.notes().isEmpty(),"note did not fold");
        u.mouseReleased(u.view().right()-10,u.view().top()-17,0);
        AtlasSmokeMap.key(mc,GLFW_KEY_M);move(Step.CLOSE);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.WALK){
            field.drive(mc,shot);
            if(field.betweenFlags())move(Step.FIGHT);
            return false;
        }
        if(step==Step.SAVE){
            if(reload.rejoin(mc))move(Step.MAP);
            return false;
        }
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        mc.options.keyShift.setDown(step==Step.SECOND||step==Step.RESULT);
        if(++age%400==0)log("PACT_WAIT step="+step+" reply="+reply+" window="+window+" at="+mc.player.position());
        check(age<2150&&done<=1&&!"denied".equals(reply),"mediation timed out or denied "+step);
        switch(step){
            case FIGHT->{
                boolean aim=aim(mc);
                if(!fighting&&aim&&field.exchanged()){
                    if(!shot.test(mc,"regional_pact_battle"))return false;
                    fighting=true;
                }
                if(fighting&&window!=null&&window.talkable){
                    side=mc.player.getZ()<=SandField.watch().z?1:2;
                    move(Step.FIRST);
                }
            }
            case FIRST->faceStone(mc,false);
            case ACK->{
                if("carry".equals(reply)){
                    if(!carryShot&&!(carryShot=shot.test(mc,"regional_pact_carry")))return false;
                    move(Step.SECOND);
                }else if(reply!=null)move(Step.FIRST);
            }
            case SECOND->faceStone(mc,true);
            case RESULT->{
                if(done==1&&pact!=null){
                    if(shot.test(mc,"regional_pact_done"))move(Step.EXIT);
                }else if(reply!=null&&!"done".equals(reply)){
                    side=3-side;move(Step.FIRST);
                }
            }
            case EXIT->{
                if(aim(mc)&&field.retreatBoth()&&shot.test(mc,"regional_pact_retreat")){
                    log("PACT_LEAVE batch="+window.batch+" wheat=true copper=true retained=true");
                    move(Step.MAP);
                }
            }
            case MAP->{
                if((pages==0||returned)&&mc.screen==null&&age>=12){
                    unfolded=false;AtlasSmokeMap.key(mc,GLFW_KEY_M);move(Step.READ);
                }
            }
            case READ->paper(mc,shot);
            case CLOSE->{
                if(mc.screen==null&&age>=12){
                    if(pages==2)move(Step.DONE);
                    else{
                        // Login may repeat the local truce bulletin. Verify
                        // the actual agreement and the chart across sessions.
                        active=null;
                        field.endObservation();
                        reload=AtlasSmokeFreeMarchSave.pact(mc,save,scratch,seed,pact);
                        move(Step.SAVE);
                    }
                }
            }
            case DONE->{return mc.screen==null&&age>=8;}
            default->throw new AssertionError(step);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active=null;
        var l=p.serverLevel();var f=SandFront.get(l);
        validate(f,SurveyMap.get(p),who,l.getGameTime(),pact);
        check(step==Step.DONE&&returned&&reload.done()&&requests>0&&carries>0&&done==1&&pages==2&&
                f.batch().equals(window.batch)&&p.getInventory().isEmpty()&&p.getHealth()==20&&
                VoyageBook.get(l).coins(who)==6&&p.position().distanceToSqr(feet)<.04,"incomplete mediation");
        log("REGIONAL_SAND_PACT_OK batch="+f.batch()+" taps="+taps+" offers="+carries+
                " done=1 retreat=both map=2 silver=6 hp=20 neutral=true natural=true saved=true");
    }
}
