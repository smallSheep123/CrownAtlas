package cn.crownatlas;

import java.util.*;
import net.minecraft.core.BlockPos;
import static cn.crownatlas.ReedVault.*;
import static cn.crownatlas.ReedVault.Part.*;
import static java.lang.Math.*;

/** Survey the very same writes as worldgen, with no level or block registry. */
public final class ReedVaultCheck {
    private static int checks;
    private static Map<BlockPos,Part> blocks;
    private static void check(boolean ok,String reason){
        checks++;
        if(!ok)throw new AssertionError(reason);
    }
    private static Part block(int x,int y,int z){return blocks.get(new BlockPos(x,y,z));}
    private static Map<BlockPos,Part> build(boolean reverse){
        var result=new HashMap<BlockPos,Part>();
        for(int i=0;i<14;i++){
            int slot=reverse?13-i:i,x0=720+(slot%2)*16,z0=32+(slot/2)*16;
            draw(x0,z0,(x,y,z,part)->{
                check((x&~15)==x0&&(z&~15)==z0,"neighbouring chunk write");
                result.put(new BlockPos(x,y,z),part);
            });
        }
        return result;
    }
    private static void surface(){
        var plots=SettlementPlan.get(3).plots;
        for(var p:blocks.keySet()){
            int x=p.getX(),y=p.getY(),z=p.getZ();
            if(y<66)continue;
            var c=Atlas.at(x,z);
            check(!c.road()&&!c.water()&&!c.spur()&&!c.span()&&!c.quay(),"cut a route at "+p);
            for(var lot:plots){
                int reach=max(lot.a(),lot.b())+2;
                check(abs(x-lot.x())>reach||abs(z-lot.z())>reach,"roof overlap "+p);
            }
        }
        for(int x=739;x<=746;x++)check(Atlas.at(x,42).y()==69,"west lane not level");
        for(int z=42;z<=104;z++)check(Atlas.at(739,z).y()==(z<48?69:70),"approach grade "+z);
        for(int x=736;x<=750;x++)for(int z=116;z<=130;z++)
            check(Atlas.at(x,z).y()>=69,"exposed vault roof");
        for(int[] mark:new int[][]{{737,47},{741,63},{737,88}}){
            check(Atlas.at(mark[0],mark[1]).y()==70&&block(mark[0],72,mark[1])==FRAME,"unsupported waymark");
        }
    }
    // Max over the actual .60-wide sole. The high half of a north-facing
    // stair is on the north, including where the player's heel still rests.
    private static double tread(int x,double z){
        int row=(int)floor(z);
        if(row==48){
            check(block(x,70,row)==STEP_UP,"no field riser");
            return z-row<.5?70.5:71;
        }
        if(row<105)return Atlas.at(x,row).y()+1;
        if(row>115)return 60;
        int h=175-row;
        check(block(x,h,row)==STEP_IN,"missing tread");
        return h+(z-row<.5?1:.5);
    }
    private static void steps(int x,boolean reverse){
        double end=x==739?42.5:102.5;
        double prev=reverse?60:x==739?70:71;
        for(int i=0;i<=(116.5-end)*16;i++){
            double z=reverse?116.5-i/16.:end+i/16.;
            double feet=max(tread(x,z-.3),max(tread(x,z),tread(x,z+.3)));
            check(abs(feet-prev)<=.5,"bad riser at "+x+" "+z);
            for(int row=(int)floor(z-.3);row<=floor(z+.3);row++)
                for(int y=(int)ceil(feet);y<feet+1.8;y++){
                    var part=block(x,y,row);
                    check(part==VOID||part==null&&y>Atlas.at(x,row).y(),"head collision "+x+" "+y+" "+row+" "+part);
                }
            prev=feet;
        }
        check(prev==(reverse?(x==739?70:71):60),"wrong landing");
    }
    private static void sealed(int x,int y,int z){
        var p=new BlockPos(x,y,z);
        var part=blocks.get(p);
        check(protectedBlock(p)&&part!=null&&part!=VOID&&part!=FLUID,"breakable shell "+p);
    }
    private static void structure(){
        for(int y=60;y<=65;y++){
            for(int x=736;x<=750;x++){
                sealed(x,y,130);
                if(x<738||x>740)sealed(x,y,115);
                if(x<=745)sealed(x,y,124);
            }
            for(int z=116;z<=129;z++){
                sealed(736,y,z);
                sealed(750,y,z);
                if(z<=124)sealed(745,y,z);
            }
        }
        for(int x=736;x<=750;x++)for(int z=116;z<=129;z++){
            sealed(x,65,z);sealed(x,58,z);
        }
        check(blocks.get(WEST)==HANDLE_E&&blocks.get(EAST)==HANDLE_W&&blocks.get(RETURN)==HANDLE_E,"wrong handles");
        check(blocks.get(WEST.west())==KEYSTONE&&blocks.get(EAST.east())==KEYSTONE&&
                blocks.get(RETURN.west())==KEYSTONE,"unsupported lever");
        check(blocks.get(RELIC)==PLINTH&&blocks.get(SIGNATURE)==SEAL,"missing plinth or seal");
        for(var p:WATER){
            check(blocks.get(p)==FLUID,"not a source");
            for(var q:List.of(p.below(),p.north(),p.south(),p.west(),p.east()))
                check(blocks.get(q)!=null&&blocks.get(q)!=VOID,"leaking pool");
        }
        var controls=new HashSet<>(List.of(WEST,EAST,RETURN,RELIC,SIGNATURE));
        controls.addAll(WATER);
        for(var panel:List.of(GATE,SHORTCUT))for(var p:panel)
            check(controls.add(p)&&blocks.get(p)==SHUT,"missing gate segment");
        check(controls.size()==17,"overlapping controls");
        for(var p:controls)check(protectedBlock(p)&&p.getX()>>4==46&&p.getZ()>>4==7,"control outside chamber");
        check(!protectedBlock(new BlockPos(746,70,42))&&!protectedBlock(new BlockPos(739,71,122)),"protected street");
    }
    private static BlockPos stand(int x,int z){return new BlockPos(x,60,z);}
    private static boolean clear(BlockPos p){
        return blocks.get(p)==VOID&&blocks.get(p.above())==VOID&&blocks.get(p.below())!=null&&
                blocks.get(p.below())!=VOID&&blocks.get(p.below())!=FLUID;
    }
    private static Map<BlockPos,Integer> reach(BlockPos start){
        var queue=new ArrayDeque<BlockPos>();
        var distance=new HashMap<BlockPos,Integer>();
        check(clear(start),"bad standing position");
        distance.put(start,0);queue.add(start);
        while(!queue.isEmpty()){
            var p=queue.removeFirst();
            for(var next:List.of(p.east(),p.west(),p.north(),p.south()))
                if(clear(next)&&distance.putIfAbsent(next,distance.get(p)+1)==null)queue.addLast(next);
        }
        return distance;
    }
    public static void main(String[] args){
        blocks=build(false);
        check(blocks.equals(build(true)),"order of chunk generation");
        surface();structure();
        for(int x=738;x<=740;x++)for(boolean reverse:new boolean[]{false,true})steps(x,reverse);
        var entrance=stand(739,116);var prize=stand(746,126);
        var flooded=reach(entrance);
        check(flooded.containsKey(stand(739,118))&&flooded.containsKey(stand(741,122)),"stranded handle");
        check(!flooded.containsKey(prize)&&!flooded.containsKey(stand(747,120)),"walked around shut door");
        WATER.forEach(p->blocks.put(p,MOSS));
        GATE.forEach(p->blocks.put(p,VOID));
        var open=reach(prize);
        check(open.containsKey(entrance)&&open.containsKey(stand(747,120)),"no route back");
        check(!open.containsKey(stand(745,118)),"shortcut already open");
        int oldReturn=reach(stand(747,120)).get(entrance);
        SHORTCUT.forEach(p->blocks.put(p,VOID));
        var shortcut=reach(stand(747,120));
        check(shortcut.get(entrance)<oldReturn,"return gate detour");
        WATER.forEach(p->blocks.put(p,FLUID));
        GATE.forEach(p->blocks.put(p,SHUT));
        check(reach(prize).containsKey(entrance),"shortcut fails when flooded");
        System.out.println("REED_VAULT_OK checks="+checks+" blocks="+blocks.size()+" dryTiles="+flooded.size()+
                " gateReturn="+oldReturn+" shortcutReturn="+shortcut.get(entrance));
    }
}
