package cn.crownatlas;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.conflict.Conflict.Phase.*;
import static cn.crownatlas.SandLens.*;

/** Independent of world creation, clients and network timing. */
public final class SandLensCheck {
    private static int checks;
    private static void need(boolean ok){
        if(!ok)throw new AssertionError("sand glass check "+checks);
        checks++;
    }
    private static AABB body(double x,double z){
        return new AABB(x-.3,-1,z-.3,x+.3,.8,z+.3);
    }
    private static void rays(){
        var eye=Vec3.ZERO;
        var end=new Vec3(0,0,64);
        var target=aim(eye,end,body(0,20));
        var edge=aim(eye,end,body(.5,19));
        need(target.exact()&&target.before(null)&&!edge.exact()&&target.before(edge));
        need(aim(eye,end,body(0,15)).before(target)&&!edge.before(target));
        need(!obstructs(eye,target,body(0,24))&&obstructs(eye,target,body(0,13)));
        need(obstructs(eye,edge,body(.4,14))&&obstructs(eye,edge,body(-.25,13)));
        need(!obstructs(eye,target,body(.4,13)));
        need(aim(eye,end,body(.5,8))==null&&aim(eye,end,body(.76,60))==null);
        for(int i=-50;i<81;i++){
            var box=body(0,i);
            need((aim(eye,end,box)!=null)==(i>=1&&i<=64));
            need(ScopeSurvey.inRange(eye,box.getCenter(),64)==(Math.abs(i)>=8&&Math.abs(i)<64));
        }
        for(int r=0;r<=64;r++){
            need(visibility(r,false,false,false)==r);
            need(visibility(r,true,false,false)==Math.min(44,r));
            need(visibility(r,false,true,false)==Math.min(48,r));
            need(visibility(r,true,true,true)==Math.min(16,r));
        }
    }
    private static void reports(){
        String[] troops={"wheatFoot","wheatFoot","wheatBow","copperFoot","copperBow","copperFoot"};
        for(int i=0;i<SandFront.LIMIT;i++){
            var line=SandField.post(i);
            var arrival=SandMarch.point(i,15);
            need(unit(i).equals(troops[i%6]));
            need(action(STANDOFF,arrival,line,false,false,false,false).equals("marching"));
            need(action(STANDOFF,line,line,false,false,false,false).equals("line"));
            need(action(WAR,line,arrival,false,false,false,false).equals("advance"));
            need(action(WAR,line,line,true,false,false,false).equals("aim"));
            need(action(WAR,line,line,false,true,false,true).equals("sword"));
            need(action(WAR,line,line,false,false,true,false).equals("guard"));
            need(action(WAR,line,line,false,false,false,true).equals("engaged"));
        }
        need(!wounded(0,20)&&wounded(10,20)&&!wounded(10.1f,20)&&wounded(4,10));
    }
    private static AABB silhouette(Vec3 p){
        return new AABB(p.x-.3,p.y,p.z-.3,p.x+.3,p.y+1.83,p.z+.3);
    }
    private static Vec3 aimAt(Vec3 eye,Vec3 body){
        return eye.add(body.add(0,1.15,0).subtract(eye).normalize().scale(64));
    }
    private static void column(){
        var eye=SandField.watch().add(0,1.62,0);
        var post=new AABB(SandField.flag(1).above());
        var behind=new Vec3(11740.8,71.62,8210.5);
        var front=SandMarch.point(0,SandMarch.OUT);
        need(obstructs(behind,aim(behind,aimAt(behind,front),silhouette(front)),post));
        for(int d=SandMarch.OUT;d>=SandMarch.HALT;d--){
            var man=SandMarch.point(0,d);
            var ray=aim(eye,aimAt(eye,man),silhouette(man));
            need(ray.exact()&&!obstructs(eye,ray,post));
            for(int i=1;i<SandFront.LIMIT;i++)need(!obstructs(eye,ray,silhouette(SandMarch.point(i,d))));
        }
        var low=SandField.watch().add(0,1.27,0);
        var bow=SandField.post(4);
        var ray=aim(low,aimAt(low,bow),silhouette(bow));
        need(ray.exact()&&!obstructs(low,ray,new AABB(SandField.flag(2).above())));
        for(int i=0;i<SandFront.LIMIT;i++)if(i!=4)need(!obstructs(low,ray,silhouette(SandField.post(i))));
    }
    private static void hold(){
        var id=new UUID(23,48);
        var face=new Face(id,4);
        for(var changed:new Object[]{null,new Face(id,3),new Face(new UUID(23,49),4),ScopeSurvey.FLAG}){
            for(int offset=0;offset<4;offset++){
                var scope=new ScopeSurvey();
                need(!scope.waiting(0));
                for(int n=0;n<=40;n+=4){
                    need(scope.waiting(1+n+offset));
                    // At +16 the sight is lost or moves to a different object.
                    need(scope.steady(n==16?changed:new Face(id,4),128+n)==(n==40));
                }
                need(!scope.waiting(85)&&!scope.steady(face,220));
                need(scope.waiting(1)&&!scope.steady(face,230));
                need(!scope.waiting(0)&&!scope.steady(face,270));
            }
        }
    }
    public static void main(String[] args){
        var rack=new BlockPos(11740,71,8204);
        need(SandArms.RACK.equals(rack)&&SandArms.shelter(rack));
        need(SandArms.product(rack).price==2&&SandArms.product(rack.above())==null);
        need(SandArms.product(SandArms.FORGE).price==4&&SandArms.product(SandArms.ARROWS).price==1);
        need(SandArms.product(SandArms.SHIELD).price==2&&SandArms.product(SandArms.WOOL)==null);
        rays();reports();column();hold();
        System.out.println("SAND_LENS_OK checks="+checks+" troops=24 hold=20 price=2 nearest=true");
    }
}
