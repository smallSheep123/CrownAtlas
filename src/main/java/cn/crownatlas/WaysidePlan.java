package cn.crownatlas;

/**
 * Stable, headless road survey. The roads own the clearing, elevation and
 * access spur. This layer only decides how a repeated clearing is used.
 */
final class WaysidePlan {
    private WaysidePlan(){}
    enum Kind {
        ORIGINAL("旧地标"), CRYPT("地下墓穴"), CAMP("商队营地"), RUINS("断拱遗址"), TOLL("路税关舍"),
        POST("换马驿舍"), CHAPEL("药园礼拜堂"), SAWMILL("山林锯坊"),
        ARCADE("高架断渠"), ABBEY("残窗修院"), FORT("废弃边塞"),
        WELL("阶井地宫"), FLOOD("沉水墓室"), CAIRN("天光石冢");
        final String label;
        Kind(String label){this.label=label;}
    }
    private static final Kind[] EXTENSIONS={Kind.POST,Kind.CHAPEL,Kind.SAWMILL,
            Kind.ARCADE,Kind.ABBEY,Kind.FORT,Kind.WELL,Kind.FLOOD,Kind.CAIRN};
    private static final String[] OLD={"瞭望烽塔","环形堡垒","列石阵","林间庄园","路边客栈","猎人小屋","烧炭窑",
            "旧水渠","修院","风磨坊","谷仓","驿塔","烽台","观星台"};
    static String label(Routes.Place s){
        var k=kind(s);
        return k==Kind.ORIGINAL?OLD[s.kind()]:k.label;
    }
    static int entrance(Routes.Place s){
        if(kind(s)!=Kind.ORIGINAL)return 0;
        return switch(s.kind()){case 1,8->2;case 3->-4;case 5->-2;case 9->-3;default->0;};
    }
    static boolean burial(Kind kind){
        return kind==Kind.CRYPT||kind==Kind.WELL||kind==Kind.CAIRN||kind==Kind.FLOOD;
    }
    static Kind symbol(Kind kind){
        if(burial(kind))return Kind.CRYPT;
        return switch(kind){
            case ARCADE,ABBEY,FORT -> Kind.RUINS;
            case POST,CHAPEL,SAWMILL -> Kind.CAMP;
            default -> kind;
        };
    }
    static Kind kind(Routes.Place place){
        return kind(place.x(),place.z(),place.kind(),place.variant());
    }
    static Kind kind(int x,int z,int old,int seed){
        if(old>=14)return EXTENSIONS[old-14];
        if(old>=10)return Kind.ORIGINAL;
        // Retain the ten introductory stops on the named routes and all
        // offshore ruins. Assign four distinct stops to the return roads.
        if(Math.abs(x)<1200&&Math.abs(z)<1800){
            if(x==-712&&z==487)return Kind.CRYPT;
            if(x==-116&&z==279)return Kind.CAMP;
            if(x==431&&z==758)return Kind.RUINS;
            if(x==1109&&z==80)return Kind.TOLL;
            if(x==81&&z==641)return Kind.POST;
            if(x==-866&&z==194)return Kind.CHAPEL;
            if(x==-123&&z==934)return Kind.SAWMILL;
            if(x==-1141&&z==-150)return Kind.ARCADE;
            if(x==73&&z==1148)return Kind.ABBEY;
            if(x==-579&&z==-1447)return Kind.FORT;
            if(x==24&&z==1535)return Kind.WELL;
            if(x==937&&z==559)return Kind.FLOOD;
            if(x==-839&&z==-632)return Kind.CAIRN;
            return Kind.ORIGINAL;
        }
        for(var island:Inland.isles)if(island.x()==x&&island.z()==z)return Kind.ORIGINAL;
        int h=(x*17393)^(z*39217)^seed;
        h=(h^(h>>>13))*0x45d9f3b;
        int dice=((h^(h>>>16))&0x7fffffff)%100;
        if(old==1||old==2||old==7||old==8){
            if(dice<18){
                if(dice<5)return Kind.CRYPT;
                return switch(Tradition.region(x,z)){
                    case SAND,GRAIN -> Kind.WELL;
                    case RIVER,BAY -> Kind.FLOOD;
                    case RED,IRON,FROST -> Kind.CAIRN;
                    case MAPLE,FIR -> dice<12?Kind.CAIRN:Kind.CRYPT;
                };
            }
            if(dice<30)return Kind.RUINS;
            if(dice<43)return Kind.ARCADE;
            if(dice<54)return Kind.ABBEY;
            if(dice<66)return Kind.FORT;
        }else{
            if(dice<14)return Kind.CAMP;
            if(dice<26)return Kind.TOLL;
            if(dice<38)return Kind.POST;
            if(dice<47)return Kind.CHAPEL;
            if(dice<56)return Kind.SAWMILL;
        }
        return Kind.ORIGINAL;
    }
    // Local +Z faces the road. Stand here to descend the tomb stair.
    static int approachX(Routes.Place s){return s.x()-Routes.DZ[s.turn()]*14+Routes.DX[s.turn()]*entrance(s);}
    static int approachZ(Routes.Place s){return s.z()+Routes.DX[s.turn()]*14+Routes.DZ[s.turn()]*entrance(s);}
    static int inwardYaw(Routes.Place s){return switch(s.turn()){case 1->-90;case 2->0;case 3->90;default->180;};}
}
