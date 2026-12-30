package cn.crownatlas;

import net.minecraft.client.gui.screens.Screen;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SailOrder.CEDE;

/** First double-click a real manifest. Then exercise both server checks via
 * the normal client channel, even when the UI debounces the second click. */
final class AtlasSmokeCrate {
    private long offered,settled;
    private int wait,attempts,rejections,last;
    private SailState sent;
    private boolean doubled;
    void offer(){
        var s=AtlasSmokeHooks.received();
        check(s!=null&&s.owner()&&SailClient.current(s)&&s.has(CEDE)&&s.load()==1&&s.balance()==4,
                "wrong crate offer");
        offered=s.revision();
    }
    void doubleClick(Screen panel,int x,int y){
        check(panel.mouseClicked(x,y,0),"second click missed");
        panel.mouseReleased(x,y,0);
        doubled=true;
        log("CRATE_DOUBLE revision="+offered);
    }
    boolean confirmed(){return doubled&&rejections==2;}
    boolean rejected(Windship ship,int result){
        if(confirmed())return true;
        check(++wait<65,"missing refusal "+rejections);
        var s=AtlasSmokeHooks.received();
        if(result!=4||ship.cargo()!=0||s==null||!SailClient.current(s)||s.load()!=0)return false;
        if(settled==0)settled=s.revision();
        check(doubled&&s.owner()&&s.ship().equals(ship.getUUID())&&s.revision()==settled&&settled>offered&&
                !s.has(CEDE)&&s.balance()==4&&s.delivered()==0&&ship.parcelMask()==1,"repeated levy "+s);
        if(sent!=null&&s!=sent&&s.notice().equals("inUse")){
            log("CRATE_REFUSED revision="+(rejections==0?offered:settled)+" balance="+s.balance());
            rejections++;sent=null;
            if(confirmed())return true;
        }
        // The HUD also sends a blank manifest every ten server ticks.
        // A retry at that exact cadence collides with it forever. Keep both
        // rejections explicit and shift the retry to a new server phase.
        if(sent==null||wait-last>=7){
            check(++attempts<=8,"crate repeat ignored "+rejections+" "+s.notice());
            last=wait;sent=s;
            log("CRATE_PROBE attempt="+attempts+" phase="+(ship.level().getGameTime()%10)+" stale="+(rejections==0));
            Voyages.request(ship,CEDE,rejections==0?offered:settled);
        }
        return false;
    }
}
