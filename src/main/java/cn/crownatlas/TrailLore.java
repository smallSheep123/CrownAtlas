package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.Routes.*;

/** Learning two outbound bearings takes two actual settlements. Public road
 * sheets and ordinary site visits never count. Unknown records stay opaque. */
record TrailLore(List<Bearing> bearings) {
    static final int BASE=80,TRAINED=104,STUDY=40;
    static final TrailLore EMPTY=new TrailLore(List.of());
    TrailLore {
        bearings=List.copyOf(bearings);
        if(bearings.size()>2||bearings.size()==2&&bearings.get(0).town==bearings.get(1).town)
            throw new IllegalArgumentException("Repeated or excess road observations");
    }
    boolean trained(){return bearings.size()==2;}
    int range(){return trained()?TRAINED:BASE;}
    boolean needs(int town){
        return !trained()&&(bearings.isEmpty()||bearings.get(0).town!=town);
    }
    TrailLore add(Bearing b){
        if(b==null||!needs(b.town))return this;
        return bearings.isEmpty()?new TrailLore(List.of(b)):new TrailLore(List.of(bearings.get(0),b));
    }
    static Component text(String key,Object... args){return Component.translatable("chart.crownatlas.lore."+key,args);}
    static Component place(int id){return Component.translatable("chart.crownatlas.site."+id);}
    record Bearing(int town,int dir,int to,int x,int z){
        Component line(){
            return text("record",place(town),Component.translatable("journey.crownatlas.roads."+
                    RegionalRoads.direction(dir)),place(to));
        }
        boolean valid(){
            if(!SurveySheet.inside(x,z)||RegionalRoads.at(town,dir)==null)return false;
            return equals(at(RoadGuide.near(x,Atlas.at(x,z).y()+1,z,dir),x,z));
        }
    }
    static Bearing at(RoadGuide.View v,int x,int z){
        if(v==null||!v.gate()||v.exit()==null)return null;
        var gate=Atlas.graph.towns.get(v.town()).entrance(v.dir());
        // On the open side of the threshold, not a central street or quay.
        double outward=(x-gate.x())*DX[v.dir()]+(z-gate.z())*DZ[v.dir()];
        return outward>=0&&outward<=16?new Bearing(v.town(),v.dir(),v.exit().to(),x,z):null;
    }
    CompoundTag write(){
        int[] a=new int[5*bearings.size()];int i=0;
        for(var b:bearings){
            a[i++]=b.town;a[i++]=b.dir;a[i++]=b.to;a[i++]=b.x;a[i++]=b.z;
        }
        var tag=new CompoundTag();tag.putInt("v",1);tag.putIntArray("exits",a);return tag;
    }
    static TrailLore read(Tag raw){
        if(!(raw instanceof CompoundTag t)||!t.contains("v",Tag.TAG_INT)||t.getInt("v")!=1||t.size()!=2||
                !t.contains("exits",Tag.TAG_INT_ARRAY))return null;
        var a=t.getIntArray("exits");
        if(a.length!=5&&a.length!=10)return null;
        var note=EMPTY;
        for(int i=0;i<a.length;i+=5){
            var b=new Bearing(a[i],a[i+1],a[i+2],a[i+3],a[i+4]);
            if(!note.needs(b.town)||!b.valid())return null;
            note=note.add(b);
        }
        return note;
    }
    boolean supported(SurveySheet sheet){
        for(var b:bearings)if(!sheet.known(b.x,b.z))return false;
        return true;
    }
    List<Component> lines(){
        var out=new ArrayList<Component>();
        out.add(text("progress",bearings.size()).copy().append("    ").append(text("range",range())));
        for(var b:bearings)out.add(b.line());
        if(!trained()){
            if(bearings.isEmpty())out.add(text("help"));
            out.add(text("hint"));
        }
        out.add(text("limit"));
        return List.copyOf(out);
    }
    static boolean fair(long day,boolean rain,boolean thunder){
        return Math.floorMod(day,24_000)<12_000&&!rain&&!thunder;
    }
    static boolean outdoors(Player p){
        var l=p.level();
        return fair(l.getDayTime(),l.isRaining(),l.isThundering())&&p.onGround()&&!p.isPassenger()&&
                !p.isSpectator()&&!p.getAbilities().flying&&!p.isFallFlying()&&!p.isSleeping()&&
                !p.hasEffect(MobEffects.BLINDNESS)&&!p.hasEffect(MobEffects.DARKNESS)&&
                !p.isInWaterOrBubble()&&!p.isInLava()&&l.getChunkSource().hasChunk(p.getBlockX()>>4,p.getBlockZ()>>4)&&
                l.canSeeSky(BlockPos.containing(p.getEyePosition()));
    }
    static boolean clear(Player p){
        if(!outdoors(p)||p.getAbilities().mayfly||p.isUsingItem()||p.swinging||p.hurtTime!=0||
                p.isSprinting()||Math.abs(p.getXRot())>24)return false;
        var l=p.level();var from=p.getEyePosition();var gaze=p.getLookAngle();
        var to=from.add(gaze.x*5,.35,gaze.z*5);
        return ChartSight.loaded((x,z)->l.getChunkSource().hasChunk(x,z),from.x,from.z,to.x,to.z)&&
                l.clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.ANY,p))
                        .getType()==HitResult.Type.MISS;
    }
    static final class Watch {
        private long begin,last;
        private Vec3 origin;
        private Bearing target;
        boolean waitAt(Bearing b,Vec3 feet,long tick){
            if(b==null){target=null;return false;}
            if(!b.equals(target)||tick!=last+1||feet.distanceToSqr(origin)>.01){
                target=b;origin=feet;begin=tick;
            }
            last=tick;
            if(tick-begin<STUDY)return false;
            target=null;return true;
        }
        Bearing study(Player p,SurveyMap map,long tick){
            var book=map.lore();
            if(book==null||book.trained()||!p.isShiftKeyDown()||p.isCreative()||p.containerMenu!=p.inventoryMenu){
                target=null;return null;
            }
            // Nothing outside this deliberate gesture performs street or
            // visibility queries. Reuse a fixed road while the player watches.
            int x=p.getBlockX(),z=p.getBlockZ(),dir=RoadGuide.facing(p.getYRot());
            var b=target;
            if(b==null||b.x!=x||b.z!=z||b.dir!=dir){
                if(tick%4!=0||dir<0||!map.sheet.known(x,z)){target=null;return null;}
                b=at(RoadGuide.near(x,p.getBlockY(),z,dir),x,z);
            }
            if(b==null||!book.needs(b.town)||!clear(p)){target=null;return null;}
            return waitAt(b,p.position(),tick)?b:null;
        }
    }
}
