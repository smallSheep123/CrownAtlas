package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

/** Deliberately no fabricated hit event. Exercise the server's actual target
 * window and both stored reserves independently of the client survey. */
public final class RoadSentryCheck {
    private static final UUID WHO=new UUID(174,1),OTHER=new UUID(174,2),RUN=new UUID(174,3);
    private static int checks;
    private static void need(boolean ok,String why){if(!ok)throw new AssertionError(why);checks++;}
    private static void contact(){
        var post=new RoadSentry(9,RUN);
        need(post.resolve(20,9,RUN,4,false,false)==null,"unseen order");
        post.observe(20,false);
        need(post.resolve(20,9,RUN,4,false,false)==null,"bystander");
        var shot=post.resolve(20,9,RUN,42*42,false,true);
        need(shot!=null&&!shot.escort()&&shot.member(0,-1,RUN)&&!shot.member(1,-1,RUN)&&
                !shot.member(0,3,RUN)&&!shot.member(0,-1,OTHER),"foreign sentry or file");
        need(!shot.matches(RoadEngagement.picket(RUN).shot(false))&&
                !new RoadEngagement(RoadEngagement.Site.ESCORT,RUN).matches(shot.shot(true))&&
                !new RoadEngagement(RoadEngagement.Site.SENTRY,OTHER).matches(shot.shot(true)),
                "mixed encounter origins");
        need(post.resolve(20,9,RUN,12,false,false)==null,"opening shot alone created a fight");
        need(post.resolve(20,10,RUN,2,true,false)==null&&post.resolve(20,9,OTHER,2,true,false)==null&&
                post.resolve(20,9,RUN,97*97,true,false)==null&&post.resolve(20,9,RUN,Double.NaN,true,false)==null&&
                post.resolve(20,9,RUN,2,false,false)==null,"wrong or distant body provoked contact");
        // First personal cut against a sentry already fencing a squad member.
        need(shot.equals(post.resolve(21,9,RUN,8,true,false)),"first blow before order");
        for(long t=21;t<=41;t++){
            post.observe(t,false);
            need(shot.equals(post.resolve(t,9,RUN,8,false,false)),"lost personal involvement "+t);
        }
        post.observe(42,false);
        need(post.resolve(42,9,RUN,8,false,false)==null,"permanent alarm after disengagement");
        post.observe(43,true);
        need(shot.equals(post.resolve(43,9,RUN,4,false,false))&&shot.equals(post.resolve(44,9,RUN,4,false,false)),
                "order after HUD update");
        need(post.resolve(44,9,RUN,25*25,false,false)==null&&post.resolve(45,9,RUN,4,false,false)==null,
                "distant or stale order");
        post.observe(50,true);
        need(shot.equals(post.resolve(50,9,RUN,1,true,false)),"new hit");
        post.observe(55,false);
        need(post.resolve(55,9,RUN,1,false,false)==null&&post.resolve(54,9,RUN,1,true,false)==null,
                "gap or clock reversal resumed pressure");
    }
    private static void savings()throws Exception{
        var raw=new CompoundTag();
        var profile=RoadEffort.profile(raw,WHO,true);
        var old=new RoadEffort(WHO,OTHER,profile,100);
        need(old.swing(),"old campaign");
        var receipt=profile.getCompound("fight").copy();
        var bar=RoadEffort.field(WHO,profile,200);
        var guard=new RoadReserve(RUN,3);
        guard.advance(200,true);
        boolean paid=bar.swing();
        need(paid&&bar.swing()&&bar.hit(5,paid,0)==5&&bar.points()==80&&guard.commit(false)&&guard.points()==80,
                "asymmetric swing cost");
        need(guard.shield(200,WHO,10)==10&&guard.shield(200,WHO,10)==10&&bar.shield(RUN,10)==10&&
                bar.shield(RUN,10)==10&&guard.points()==72&&bar.points()==72,"duplicate or free block");
        bar.advance(201,true);
        need(bar.volley()&&bar.volley()&&bar.points()==52,"volley");
        bar.advance(202,true);need(bar.swing(),"second cut");
        bar.advance(203,true);need(bar.swing()&&bar.points()==12,"third cut");
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(raw,out);
        var copy=NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
        profile=RoadEffort.profile(copy,WHO,false);
        bar=RoadEffort.field(WHO,profile,5000);
        need(bar.tired()&&bar.points()==12&&!bar.swing()&&bar.hit(10,false,0)==4.5f,"offline refill");
        need(receipt.equals(profile.getCompound("fight"))&&RoadEffort.rank(profile)==0&&
                RoadEffort.award(profile,RUN,false)==0,"wrote delivery or promotion");
        for(long t=5001;t<=5010;t++)bar.advance(t,false);
        need(bar.points()>=20&&bar.swing(),"no recovery after real rest");
    }
    public static void main(String[] args)throws Exception{
        contact();savings();
        System.out.println("ROAD_SENTRY_OK checks="+checks+" orderGrace=1 sameReserve=true offlineRefill=false");
    }
}
