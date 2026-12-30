package cn.crownatlas;

enum SailOrder {
    OPEN,TO4,TO5,TO6,TO7,TO8,PASSAGE,HAND,WATCH,CAPTAIN,CAST,LOAD,UNLOAD,HELM,RELEASE,
    FULL,HALF,REEF,LEFT,RIGHT,STRAIGHT,HOLD,RESUME,LOOKOUT,REPAIR,DRILL,RETIRE,SETTLE,CANCEL,RESCUE,ABANDON,ESCORT,RECALL,UNHOOK,CEDE,PROTECT,PLAIN,REST_EVENT,REST_PORT,WAKE;
    long bit(){return 1L<<ordinal();}
    int destination(){return ordinal()>=TO4.ordinal()&&ordinal()<=TO8.ordinal()?ordinal()-TO4.ordinal()+4:0;}
}
