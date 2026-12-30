package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SwordItem;
import static java.lang.Math.*;

/** Short warnings above the centre of the scene. The wheel, inventory,
 * action bar and mouse remain under the player's control. */
final class RaidClient {
    private RaidClient(){}
    // Forge repeats use events while the key is down. The tick fallback,
    // repeated events and one physical tap are the same request.
    static final class GuardTap {
        private long next,raised=-100;
        private boolean held;
        boolean press(long now){
            if(held)return false;
            held=true;
            if(now<next){raised=-100;return false;}
            next=now+4;raised=now;
            return true;
        }
        void release(){held=false;}
        void reset(boolean down){held=down;next=0;raised=-100;}
        boolean expired(long now){return held&&now-raised>RaidFight.GUARD_TICKS;}
    }
    private static final GuardTap tap=new GuardTap();
    // Cosmetic only. A tap predicts a brief guard motion, not a successful
    // block. A real attack or item use always takes precedence.
    private static int bareAt=-100;
    static float lift(float age){
        float x=max(0,min(1,min(age/2.25f,(RaidFight.GUARD_TICKS+1-age)/3)));
        return x*x*(3-2*x);
    }
    static float bareGuard(net.minecraft.client.player.LocalPlayer p,float partial){
        return bareAt<0||p==null||p.swinging?0:lift((p.tickCount-bareAt)+partial);
    }
    private static int shown;
    private static boolean active(Minecraft mc,Windship ship,SailState s){
        return ship!=null&&s!=null&&s.owner()&&SailClient.current(s)&&mc.player!=null&&
                abs(ship.alert())==RaidRun.FIGHT&&s.has(SailOrder.CEDE);
    }
    static boolean use(Minecraft mc,Windship ship,SailState s){
        if(!active(mc,ship,s))return false;
        var item=mc.player.getMainHandItem();
        if(!item.isEmpty()&&!(item.getItem() instanceof SwordItem)&&!(item.getItem() instanceof AxeItem))return false;
        if(mc.player.getOffhandItem().getItem() instanceof ShieldItem)return false;
        var boat=ship.rival();
        if(boat==null)return false;
        if(tap.press(mc.player.tickCount)){
            RaidFight.request(ship,boat);
            if(item.isEmpty()&&mc.player.getOffhandItem().isEmpty()&&mc.options.getCameraType().isFirstPerson())
                bareAt=mc.player.tickCount;
            else mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        }
        return true;
    }
    static void tick(Minecraft mc,Windship ship,SailState s){
        if(ship!=null&&abs(ship.alert())==RaidRun.REJOIN&&mc.player!=null&&mc.screen==null&&
                mc.getOverlay()==null&&s!=null&&s.owner()&&SailClient.current(s)&&ship.rival()!=null){
            if(++shown==3)RaidFight.ready(ship,ship.rival());
        }else shown=0;
        boolean down=mc.options.keyUse.isDown();
        if(!active(mc,ship,s)){tap.reset(down);bareAt=-100;return;}
        if(bareAt>=0&&(mc.player.tickCount-bareAt>RaidFight.GUARD_TICKS||mc.player.swinging||
                !mc.player.getMainHandItem().isEmpty()||!mc.player.getOffhandItem().isEmpty()||
                mc.player.isUsingItem()||mc.screen!=null))bareAt=-100;
        if(!down)tap.release();
        else if(mc.screen==null&&!mc.isPaused())use(mc,ship,s);
    }
    static String prompt(boolean armed,boolean open,boolean blocking,boolean shield,boolean empty){
        if(open&&armed)return "counter";
        if(blocking)return "ward";
        if(shield)return "shield";
        if(!armed)return "tangle";
        return empty?"guardTap":"raised";
    }
    private static Component phrase(String key,Object... vals){
        return Component.translatable("journey.crownatlas.pursuit."+key,vals);
    }
    static void hud(GuiGraphics g,Minecraft mc,Windship ship,SailState s){
        if(ship==null||s==null||!s.owner()||!SailClient.current(s)||ship.alert()==0||mc.player==null)return;
        var b=ship.rival();
        if(b==null)return;
        boolean port=ship.alert()>0;
        int step=abs(ship.alert());
        if(step==RaidRun.LEAVING)return;
        var side=phrase(port?"signPort":"signStar");
        boolean open=step==RaidRun.FIGHT&&ship.alert()!=0&&ship.ladder()==24&&
                (mc.crosshairPickEntity instanceof Wayfarer w)&&w.activity()==Wayfarer.Activity.OPENING&&w.identity().startsWith("deck/raid/");
        double astern=-ship.frame().v(b.getX(),b.getZ());
        var range=round(b.distanceTo(mc.player));
        Component first=switch(step){
            case RaidRun.REJOIN -> phrase("still");
            case RaidRun.FIGHT -> phrase("fend");
            case RaidRun.CLIMB -> phrase("carry");
            case RaidRun.CAST -> phrase("hook");
            default -> astern>18?phrase("sight",phrase(port?"port":"starboard"),range):phrase("contact",side,range);
        };
        var board=SailClient.Keys.cap(SailClient.Keys.BOARD);
        var hand=mc.player.getMainHandItem();
        boolean cut=hand.isEmpty()||hand.getItem() instanceof SwordItem;
        boolean timed=step==RaidRun.CAST&&ship.lineTime()>0&&ship.hook()!=0&&s.has(SailOrder.UNHOOK);
        boolean aimed=timed&&cut&&EscortWork.aim(mc.player,ship,Integer.signum(ship.hook()),HookCast.target(ship.hook()));
        boolean armed=cut||hand.getItem() instanceof AxeItem;
        boolean shield=hand.getItem() instanceof ShieldItem||mc.player.getOffhandItem().getItem() instanceof ShieldItem;
        boolean stale=step==RaidRun.FIGHT&&!open&&armed&&!shield&&tap.expired(mc.player.tickCount);
        var use=SailClient.Keys.cap(mc.options.keyUse);
        Component line=switch(step){
            case RaidRun.REJOIN -> null;
            case RaidRun.FIGHT -> {
                var key=prompt(armed,open,mc.player.isBlocking(),shield,hand.isEmpty());
                yield switch(key){
                    case "counter" -> phrase(key,SailClient.Keys.cap(mc.options.keyAttack));
                    case "ward","tangle" -> phrase(key);
                    default -> phrase(key,use);
                };
            }
            case RaidRun.CLIMB -> phrase("blade");
            case RaidRun.CAST -> !cut?phrase("emptyRail"):!timed?phrase("readyRail",side):
                    aimed?phrase("cutTimed",SailClient.Keys.cap(MooringClient.CAST)):phrase("align",side);
            default -> s.has(SailOrder.HELM)?phrase("take",board):s.manual()&&s.has(SailOrder.RIGHT)?
                    phrase("turn",SailClient.Keys.cap(port?SailClient.Keys.STARBOARD:SailClient.Keys.PORT)):
                    astern>36?phrase("pay",board):phrase("crew",side);
        };
        var font=mc.font;
        int maxWidth=max(64,min(284,g.guiWidth()-30));
        var lines=new java.util.ArrayList<net.minecraft.util.FormattedCharSequence>(font.split(first,maxWidth));
        int heading=lines.size();
        if(line!=null)lines.addAll(font.split(line,maxWidth));
        int w=0;
        for(var l:lines)w=max(w,font.width(l));
        w+=14;
        int x=(g.guiWidth()-w)/2,y=x>112?6:s.manual()?42:27;
        int bottom=y+6+lines.size()*11;
        if(bottom>g.guiHeight()/2-12)y=26;
        g.fill(x,y,x+w,y+6+lines.size()*11,0xd11a1c1b);
        g.fill(x,y,x+w,y+1,0xffcd9951);
        if(timed){
            int base=y+5+lines.size()*11;
            g.fill(x,base,x+w,base+2,0xff41382d);
            int remain=(w*ship.lineTime()*3+OffingCourse.CUT-1)/OffingCourse.CUT;
            g.fill(x,base,x+min(w,remain),base+2,aimed?0xff99d8b0:ship.lineTime()<=6?0xffe48c62:0xffe9c176);
        }
        for(int i=0;i<lines.size();i++){
            var l=lines.get(i);
            g.drawString(font,l,(g.guiWidth()-font.width(l))/2,y+4+11*i,
                    i<heading?0xffffdaa2:open&&armed?0xffbcebbd:stale?0xfff49b80:0xfff6f1d7,false);
        }
    }
}
