package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.SailOrder.*;
import static java.lang.Math.*;

/** Short-range prompts attached to actual deck fittings. The same local-space
 * pick is repeated on use, so a stale prompt can never activate another post. */
final class SailClientPosts {
    private SailClientPosts(){}
    private static final AABB BOW=new AABB(-.95,-.03,7.05,.95,.12,8.95);
    private static final AABB MAST=new AABB(-.34,0,4.66,.34,3.15,5.34);
    private static final AABB WHEEL=new AABB(-.76,.49,-8.23,.76,2.12,-7.76);

    record Prompt(SailOrder order,String label,String arrow){
        boolean aimed(){return arrow.isEmpty();}
    }
    private static Prompt prompt;
    private static int age;
    private static boolean used;
    static void clear(){prompt=null;age=0;used=true;}
    static SailOrder aimed(){return prompt!=null&&prompt.aimed()?prompt.order():null;}

    private static Prompt pick(Minecraft mc,Windship ship,SailState s){
        var p=mc.player;
        if(p==null||ship==null||s==null||!s.owner()||s.drill()||ship.isRemoved()
                ||p.isSpectator()||p.isUsingItem()||p.isShiftKeyDown()||mc.screen!=null||mc.getOverlay()!=null
                ||!p.getMainHandItem().isEmpty()||!p.getOffhandItem().isEmpty()
                ||mc.hitResult==null||mc.hitResult.getType()!=HitResult.Type.MISS||mc.crosshairPickEntity!=null
                ||!ship.aboard(p)||!ship.getUUID().equals(s.ship()))return null;
        var frame=ship.frame();
        Vec3 p0=p.getEyePosition(),dir=p.getLookAngle();
        var eye=new Vec3(frame.u(p0.x,p0.z),p0.y-ship.getY(),frame.v(p0.x,p0.z));
        var look=new Vec3(dir.x*frame.c()+dir.z*frame.s(),dir.y,dir.z*frame.c()-dir.x*frame.s());
        return locate(s,eye,look,p.getY()-ship.getY());
    }

    static Prompt locate(SailState s,Vec3 eye,Vec3 look,double feet){
        if(!s.owner()||s.drill())return null;
        var end=eye.add(look.scale(4.15));
        double x=eye.x,z=eye.z;
        if(s.has(LOAD)||s.has(UNLOAD)){
            // Show exactly the crate the ledger will add or remove.
            boolean load=s.has(LOAD);
            int slot=load?s.load():s.load()-1;
            if(slot<0||slot>=6||feet>.4||abs(z)>5)return null;
            double u=ShipFrame.crateX(slot),v=ShipFrame.crateZ(slot);
            if(hypot(x-u,z-v)>3.2||load&&abs(x-u)<.84&&abs(z-v)<.84)return null;
            var box=new AABB(u-.5,0,v-.5,u+.5,load?.1:1,v+.5);
            return mark(load?LOAD:UNLOAD,"holdMark",box,eye,end,look);
        }
        if((s.has(HELM)||s.has(RELEASE))&&hypot(x,z+8)<=3.6)
            return mark(s.has(HELM)?HELM:RELEASE,"sternMark",WHEEL,eye,end,look);
        Prompt bow=null,rig=null;
        if(s.has(LOOKOUT)&&hypot(x,z-8)<=2.7)bow=mark(LOOKOUT,"bowMark",BOW,eye,end,look);
        if(s.has(REPAIR)&&hypot(x,z-5)<=2.6)rig=mark(REPAIR,"mastMark",MAST,eye,end,look);
        if(bow==null||rig!=null&&(rig.aimed()||!bow.aimed()&&z<6.5))return rig;
        return bow;
    }
    private static Prompt mark(SailOrder order,String label,AABB bounds,Vec3 eye,Vec3 end,Vec3 look){
        if(bounds.clip(eye,end).isPresent())return new Prompt(order,label,"");
        var delta=bounds.getCenter().subtract(eye);
        double side=look.z*delta.x-look.x*delta.z,forward=look.x*delta.x+look.z*delta.z;
        // Compare sightline and target pitch. Most fittings lie below eye
        // level, but looking at the floor in front of one should point up.
        double rise=delta.y*look.horizontalDistance()-look.y*delta.horizontalDistance();
        String arrow=abs(side)>.52*abs(forward)||forward<0?(side>0?"←":"→"):rise<0?"↓":"↑";
        return new Prompt(order,label,arrow);
    }
    static void tick(Minecraft mc,Windship ship,SailState s){
        if(!mc.options.keyUse.isDown())used=false;
        var next=pick(mc,ship,s);
        if(next==null||prompt==null||prompt.order()!=next.order()||prompt.aimed()!=next.aimed())age=0;
        else if(age<120)age++;
        prompt=next;
    }
    static boolean use(Minecraft mc,Windship ship,SailState s){
        if(used)return false;
        used=true;
        var hit=pick(mc,ship,s);
        return hit!=null&&hit.aimed()&&SailClient.choose(s,hit.order());
    }
    static void draw(GuiGraphics g,Minecraft mc){
        if(prompt==null||mc.hitResult==null||mc.hitResult.getType()!=HitResult.Type.MISS)return;
        int remaining=(prompt.aimed()?96:38)-age;
        if(remaining<=0)return;
        var font=mc.font;
        var key=prompt.aimed()?mc.options.keyUse.getTranslatedKeyMessage():Component.literal(prompt.arrow());
        var text=SailText.get(prompt.label());
        if(prompt.aimed()&&prompt.order()!=LOOKOUT){
            var action=SailText.action(prompt.order());
            var both=text.copy().append("   ").append(action);
            text=prompt.order()!=RELEASE&&font.width(key)+font.width(both)+19<=g.guiWidth()*3/5?both:action;
        }
        int alpha=min(255,remaining*24),color=alpha<<24;
        int keyW=font.width(key)+8,w=keyW+font.width(text)+11;
        int x=(g.guiWidth()-w)/2,y=g.guiHeight()/2+18;
        g.fill(x,y,x+w,y+15,(alpha*4/5<<24)|0x191b19);
        g.fill(x,y,x+keyW,y+15,(alpha*9/10<<24)|0x374b44);
        g.fill(x,y+14,x+keyW,y+15,color|0xae8a53);
        g.drawString(font,key,x+4,y+3,color|0xf7d594,false);
        g.drawString(font,text,x+keyW+5,y+3,color|0xeee4cf,false);
    }
}
