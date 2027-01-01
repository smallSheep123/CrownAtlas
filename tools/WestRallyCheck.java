package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.SandFront.side;

public final class WestRallyCheck {
    private static final long START=16400,OPEN=START+WestClash.MUSTER;
    private static final UUID ID=new UUID(8,17);
    private static int checks,reloads,rejected;
    private static void check(boolean ok,String reason){
        checks++;
        if(!ok)throw new AssertionError(checks+" "+reason);
    }
    private static WestClash reload(WestClash w)throws IOException{
        var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(w.save(),bytes);
        var copy=WestClash.read(ID,START,NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray())));
        check(w.save().equals(copy.save()),"round trip");
        reloads++;
        return copy;
    }
    private static void refuse(WestClash w,Consumer<CompoundTag> tamper){
        var bad=w.save();tamper.accept(bad);
        try{WestClash.read(ID,START,bad);}
        catch(IllegalArgumentException ok){rejected++;return;}
        throw new AssertionError("accepted contradictory result "+bad);
    }
    private static WestClash loss(int faction,int count,int other,boolean captain,boolean colors){
        var w=new WestClash(ID,START);
        int remain=count-(captain?1:0)-(colors?1:0);
        int foe=other;
        for(int i=0;i<24;i++){
            boolean keep=side(i)!=faction?foe-- > 0:WestColumn.captain(i)?captain:
                    WestColumn.standard(i)?colors:remain-- > 0;
            if(!keep)check(w.updated(i,0,0,null,null),"clear soldier");
        }
        check(w.alive(faction)==count&&w.alive(3-faction)==other,"fixture");
        return w;
    }
    private static void line(int faction,int count,int other,boolean commander,boolean flag,boolean rout)
            throws IOException{
        var w=loss(faction,count,other,commander,flag);
        check(!w.returned(0,WestRoute.CENTER,null),"still at war");
        w.advance(OPEN+305,true,false);
        w=reload(w);
        if(!rout){
            check(w.ended()==0&&w.withdrawing()==0,"line must stand");
            return;
        }
        check(w.ended()==OPEN+305&&w.withdrawing()==faction&&w.winner()==3-faction,"order");
        check(!w.advance(OPEN+500,false,true)&&!w.pact(),"no late agreement");
        check(!w.join(ID,faction,OPEN+306)&&!w.updated(10,0,0,null,null),"no late attack");
        check(!w.returned(23,Vec3.ZERO,null),"outside");
        var posts=new Vec3[24];
        for(int i=0;i<24;i++){
            var bar=RoadReserve.gate(SandFront.group(ID,i),i%6);
            if(w.hp(i)==0){
                check(!w.returned(i,WestMelee.post(i),bar),"no dead man marching");
                continue;
            }
            var post=posts[i]=WestRally.post(w,i);
            check(WestMelee.inside(post),"clearing");
            double dx=post.x-WestRoute.CENTER.x;
            check(side(i)==1?dx<0:dx>0,"home bank");
            check(side(i)==faction?Math.abs(dx)==20:post.equals(WestMelee.post(i)),"depth");
            for(int j=0;j<i;j++)if(posts[j]!=null)
                check(post.distanceToSqr(posts[j])>=4,"separate posts");
            check(w.returned(i,post,bar)&&!w.returned(i,post,bar),"record once");
        }
        var held=reload(w);
        for(int i=0;i<24;i++){
            check(held.hp(i)==w.hp(i)&&held.spent(i)==w.spent(i),"preserve gear and life");
            check(posts[i]==null?held.feet(i)==null:posts[i].equals(held.feet(i))&&
                    posts[i].equals(WestRally.post(held,i)),"same feet");
        }
        refuse(held,t->t.putInt("fall",3-faction));
        refuse(held,t->t.putInt("fall",0));
        refuse(held,t->t.remove("fall"));
        refuse(held,t->t.putBoolean("pact",true));
        refuse(held,t->t.putLong("settled",0));
        refuse(held,t->t.putString("fall","east"));
    }
    public static void main(String[] args)throws Exception{
        for(int faction=1;faction<=2;faction++){
            line(faction,5,8,false,false,true);
            line(faction,5,8,true,false,false);
            line(faction,5,8,false,true,false);
            line(faction,5,7,false,false,false);
            line(faction,6,12,false,false,false);
            line(faction,3,5,false,true,true);
            line(faction,3,5,true,false,false);
            line(faction,2,3,true,true,true);
            line(faction,2,2,true,true,false);
            line(faction,1,2,false,false,true);
            var peace=loss(faction,2,8,true,true);
            peace.advance(OPEN+300,false,true);
            check(peace.pact()&&peace.withdrawing()==0&&peace.winner()==0,"peace first");
            var legacy=loss(faction,2,8,true,true).save();
            legacy.putLong("settled",OPEN+WestClash.LIMIT);
            legacy.putInt("period",WestClash.LIMIT/WestClash.INTERVAL);
            legacy.putBoolean("seen",false);
            var old=WestClash.read(ID,START,legacy);
            check(old.withdrawing()==0&&old.save().equals(legacy),"old settled field");
        }
        int routes=0;
        for(int j=0;j<512;j++){
            var id=new UUID(100+j,1530L*j);
            var one=new WestClash(id,START);
            var many=new WestClash(id,START);
            one.advance(OPEN+WestClash.LIMIT,false,false);
            for(int r=1;r<=WestClash.LIMIT/WestClash.INTERVAL;r++){
                many.advance(OPEN+(long)r*WestClash.INTERVAL,false,false);
                many=WestClash.read(id,START,many.save());
            }
            check(one.save().equals(many.save()),"unseen fight timeline");
            if(one.withdrawing()!=0){
                routes++;
                check(one.winner()==3-one.withdrawing()&&one.alive(one.withdrawing())>0,"survivors");
            }
        }
        check(routes>0,"observed withdrawal");
        System.out.println("WEST_RALLY_OK checks="+checks+" reloads="+reloads+" rejected="+rejected+
                " distant=512 retreats="+routes);
    }
}
