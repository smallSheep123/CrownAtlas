package cn.crownatlas;

import net.minecraft.network.chat.Component;

final class SailText {
    private SailText(){}
    static Component get(String key){return Component.translatable("journey.crownatlas."+key);}
    static Component port(int id){return get("port"+id);}
    static Component action(SailOrder action){
        if(action.destination()!=0)return port(action.destination());
        return get(switch(action){
            case PASSAGE->"passage";case HAND->"crew";case WATCH->"guard";case CAPTAIN->"captain";
            case CAST->"cast";case LOAD->"load";case UNLOAD->"unload";case HELM->"helm";case RELEASE->"release";
            case FULL->"full";case HALF->"half";case REEF->"reef";case LEFT->"turnL";case RIGHT->"turnR";
            case STRAIGHT->"straight";case HOLD->"hold";case RESUME->"resume";case LOOKOUT->"lookout";
            case REPAIR->"repair";case DRILL->"training";case RETIRE->"retire";case SETTLE->"pay";
            case CEDE->"pursuit.escape";
            case REST_EVENT->"berth.next";case REST_PORT->"berth.port";case WAKE->"berth.wake";
            case PROTECT->"watchCoast.take";case PLAIN->"watchCoast.drop";
            case ESCORT->"escort.begin";case RECALL->"escort.end";case UNHOOK->"escort.grab";
            case CANCEL->"cancel";case RESCUE->"rescue";case ABANDON->"abandon";default->"openChart";
        });
    }
}
