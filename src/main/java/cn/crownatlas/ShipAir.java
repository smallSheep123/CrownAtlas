package cn.crownatlas;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

/** Presentation at the actual hull. Nothing here alters course, player aim
 * or collision. Velocity and helm come from the authoritative ship state. */
final class ShipAir {
    private float oldSheet,sheet,oldWheel,wheel;
    private boolean ready,nearPier,anchored;
    private float signedSpeed,wind;
    private int nextRig,nextWash;

    float sheet(float t){return Mth.lerp(t,oldSheet,sheet);}
    float wheel(float t){return Mth.lerp(t,oldWheel,wheel);}
    float wind(){return wind;}

    void tick(Windship ship,float speed,float rudder,boolean anchor){
        var level=ship.level();
        var f=ship.frame();
        var random=level.getRandom();
        int now=ship.tickCount;
        if(!ready){
            sheet=ship.sail();nearPier=ship.mooring();anchored=anchor;
            nextRig=now+110+random.nextInt(160);
            nextWash=now+20+random.nextInt(45);
            ready=true;
        }
        oldSheet=sheet;oldWheel=wheel;
        // It takes a few pulls on the sheet before the yards are clear.
        sheet=Mth.approach(sheet,ship.sail(),.032f);
        float turn=Mth.wrapDegrees(ship.getYRot()-ship.yRotO);
        float helm=Math.abs(rudder)>.015f?rudder:Mth.clamp(turn*.96f,-1,1);
        wheel=Mth.approach(wheel,-helm*84,7.5f);
        signedSpeed=Mth.approach(signedSpeed,speed,.035f);
        float drive=Math.min(1,Math.abs(signedSpeed)*2);
        wind=.32f+drive*.59f+level.getRainLevel(1)*.45f+level.getThunderLevel(1)*.32f;
        if(!level.hasNearbyAlivePlayer(f.x(),67,f.z(),44)){
            nearPier=ship.mooring();anchored=anchor;
            return;
        }
        double direction=signedSpeed<0?-1:1;
        if(drive>.08f&&now%2==0){
            // Work at water height, not on the elevated deck. Only short
            // wakes near the viewer, with a little irregular lateral spray.
            for(int side=-1;side<=1;side+=2){
                double u=side*(3.78+random.nextDouble()*.35),v=direction*(9.05+random.nextDouble()*.18);
                double dx=f.c()*side*.056+f.s()*direction*.12;
                double dz=f.s()*side*.056-f.c()*direction*.12;
                level.addParticle(ParticleTypes.SPLASH,f.wx(u,v),64.025,f.wz(u,v),
                        dx*drive,.065+random.nextDouble()*.048*drive,dz*drive);
                if(drive>.45&&now%4==0){
                    u=side*(1.85+random.nextDouble()*.7);
                    v=-direction*(11.2+random.nextDouble()*1.1);
                    level.addParticle(ParticleTypes.FISHING,f.wx(u,v),64.0,f.wz(u,v),
                            dx*.67,0,dz*.67);
                }
            }
        }
        if(now>6&&(nearPier!=ship.mooring()||anchor!=anchored)){
            level.playLocalSound(f.wx(-2,-7),67.2,f.wz(-2,-7),SoundEvents.CHAIN_PLACE,
                    SoundSource.BLOCKS,.42f,anchor?.66f:.91f,false);
        }
        nearPier=ship.mooring();anchored=anchor;
        if(now>=nextWash){
            double u=random.nextBoolean()?4.58:-4.58;
            double v=(random.nextDouble()-.5)*15;
            level.playLocalSound(f.wx(u,v),64.18,f.wz(u,v),drive>.6f&&random.nextInt(4)==0
                    ?SoundEvents.BOAT_PADDLE_WATER:SoundEvents.WATER_AMBIENT,
                    SoundSource.AMBIENT,.16f+.18f*drive,.76f+random.nextFloat()*.32f,false);
            nextWash=now+58+random.nextInt(67)-(int)(drive*24);
        }
        if(now>=nextRig){
            double v=random.nextBoolean()?5:-5;
            level.playLocalSound(f.wx(0,v),70.3,f.wz(0,v),
                    sheet>.1f&&random.nextBoolean()?SoundEvents.WOOL_STEP:SoundEvents.WOODEN_TRAPDOOR_OPEN,
                    SoundSource.AMBIENT,.12f+.045f*wind,.55f+random.nextFloat()*.23f,false);
            nextRig=now+183+random.nextInt(196)-(int)(wind*53);
        }
    }
}
