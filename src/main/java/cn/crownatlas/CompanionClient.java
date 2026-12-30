package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.CompanionPact.Choice.*;
import static cn.crownatlas.CompanionWire.msg;

/** A single face-to-face choice. The server owns the decision and the relationship. */
final class CompanionClient extends Screen {
    private static final int GOLD=0xfff2d299, INK=0xff493422, GREEN=0xff255447;
    private static final int LIFETIME=840;
    final CompanionWire.Offer offer;
    Button confirm,cancel;
    private final Wayfarer actor;
    private final LocalPlayer visitor;
    private final Vec3 start,meeting;
    private final long opened;
    private final Component status,prompt,detail,conditions;
    private int left,top,w,h,age,scroll,overflow;
    private boolean finished;

    static void open(CompanionWire.Offer offer){
        var mc=Minecraft.getInstance();
        if(mc.player==null||mc.level==null||!(mc.level.getEntity(offer.actor()) instanceof Wayfarer actor)
                ||!actor.getUUID().equals(offer.npc()))return;
        if(mc.screen instanceof CompanionClient current&&current.actor==actor&&current.offer.session()==offer.session())return;
        if(mc.screen!=null||!Companion.ID.equals(actor.identity())||!actor.isAlive()||
                !mc.player.isAlive()||mc.player.distanceToSqr(actor)>25){
            if(mc.getConnection()!=null)Travellers.close(actor,offer.session());
            return;
        }
        mc.setScreen(new CompanionClient(offer,actor,mc.player));
    }

    private CompanionClient(CompanionWire.Offer offer,Wayfarer actor,LocalPlayer visitor){
        super(msg("name"));
        this.offer=offer;this.actor=actor;this.visitor=visitor;
        start=visitor.position();meeting=actor.position();opened=visitor.level().getGameTime();
        status=msg(offer.choice()==INVITE?"walk":offer.choice()==PART?"together":"unavailable");
        prompt=msg(switch(offer.choice()){
            case INVITE -> "ask";
            case PART -> "farewell";
            case NIGHT -> "night";
            case DANGER -> "danger";
            case BUSY -> "busy";
        });
        detail=msg(offer.choice()==INVITE?"terms":offer.choice()==PART?"reunion":"conditions");
        conditions=offer.choice()==INVITE?msg("conditions").copy().append(" ")
                .append(msg("help",EscortClient.PARTY.getTranslatedKeyMessage())):null;
    }

    private boolean valid(){
        return minecraft.player==visitor&&minecraft.level==actor.level()&&visitor.level()==actor.level()&&
                minecraft.getConnection()!=null&&Companion.ID.equals(actor.identity())&&
                minecraft.level.getEntity(offer.actor())==actor&&offer.npc().equals(actor.getUUID())&&
                visitor.isAlive()&&!visitor.isRemoved()&&!visitor.isSpectator()&&actor.isAlive()&&!actor.isRemoved()&&
                visitor.hurtTime==0&&actor.hurtTime==0&&visitor.distanceToSqr(actor)<=25&&
                visitor.distanceToSqr(start)<=.25&&actor.distanceToSqr(meeting)<=.25&&
                (age<=8||actor.activity()==Wayfarer.Activity.TALK)&&visitor.hasLineOfSight(actor);
    }

    private boolean expired(){
        long now=visitor.level().getGameTime();
        return age>=LIFETIME||now<opened||now-opened>=LIFETIME;
    }

    private void finish(boolean accept){
        if(finished||minecraft.screen!=this)return;
        if(valid()){
            if(expired())visitor.displayClientMessage(msg("expired"),true);
            else if(accept&&confirm!=null){
                finished=true;
                CompanionWire.accept(offer);
            }
        }
        onClose();
    }

    @Override public void tick(){
        age++;
        if(!valid()||expired())finish(false);
    }

    @Override public void removed(){
        if(!finished&&minecraft.getConnection()!=null&&minecraft.player==visitor)
            Travellers.close(actor,offer.session());
        finished=true;
    }

    @Override public boolean isPauseScreen(){return false;}

    @Override protected void init(){
        w=Math.min(320,width-12);
        int room=w-28;
        int content=font.wordWrapHeight(prompt,room)+font.wordWrapHeight(detail,room)+13;
        if(conditions!=null)content+=font.wordWrapHeight(conditions,room)+7;
        h=Math.min(height-12,content+74);
        left=(width-w)/2;top=(height-h)/2;
        overflow=Math.max(0,content-(h-74));
        scroll=Math.min(scroll,overflow);
        int y=top+h-23,unit=(w-20)/2;
        if(offer.choice().actionable()){
            confirm=addRenderableWidget(new TravellerClient.Reply(left+8,y,unit,
                    msg(offer.choice()==INVITE?"invite":"part"),b->finish(true)));
        }
        int x=confirm==null?left+(w-unit)/2:left+w-8-unit;
        cancel=addRenderableWidget(new TravellerClient.Reply(x,y,unit,
                msg(confirm==null?"close":"cancel"),b->onClose()));
    }

    @Override public boolean mouseScrolled(double x,double y,double delta){
        if(overflow==0)return super.mouseScrolled(x,y,delta);
        scroll=Math.max(0,Math.min(overflow,scroll-(int)Math.round(delta*font.lineHeight*2)));
        return true;
    }

    @Override public void render(GuiGraphics g,int mx,int my,float dt){
        renderBackground(g);
        int right=left+w,bottom=top+h;
        g.fill(left-1,top-1,right+1,bottom+1,0xff22180f);
        g.fill(left,top,right,bottom,0xffbd995f);
        g.fill(left+2,top+2,right-2,bottom-2,0xff342519);
        g.fill(left+4,top+22,right-4,bottom-28,0xffead5a7);
        g.drawString(font,ChartFrame.shorten(font,getTitle(),w-22),left+11,top+8,GOLD,false);
        if(font.width(getTitle())+font.width(status)+34<w)
            g.drawString(font,status,right-11-font.width(status),top+8,0xffd1d9be,false);
        int x=left+14,y=top+34,room=w-28;
        g.enableScissor(x,y-1,x+room,bottom-39);
        int at=y-scroll;
        g.drawWordWrap(font,prompt,x,at,room,confirm==null?0xff843d24:GREEN);
        at+=font.wordWrapHeight(prompt,room)+6;
        g.fill(x,at,x+room,at+1,0x624f3519);
        at+=7;
        g.drawWordWrap(font,detail,x,at,room,INK);
        if(conditions!=null)
            g.drawWordWrap(font,conditions,x,at+font.wordWrapHeight(detail,room)+7,room,GREEN);
        g.disableScissor();
        if(overflow>0){
            int track=h-74,handle=Math.max(3,track*track/(track+overflow));
            int position=y+scroll*(track-handle)/overflow;
            g.fill(right-10,y,right-9,y+track,0x624f3519);
            g.fill(right-11,position,right-8,position+handle,GREEN);
        }
        super.render(g,mx,my,dt);
    }
}
