package cn.crownatlas;

/** The Slackwater is one persistent hull, with two choices at each intermediate
 * landing. Use named legs on disk. Never derive a saved identity from ordinals. */
enum RiverReach {
    BAY("bay","southbay","vineyard"),
    VINE("spindle","vineyard","spindle"),
    WEST("west","spindle","west"),
    CAPE("cape","west","cape"),
    SPAN("span","white","southbay");

    final String leg,near,far;
    RiverReach(String leg,String near,String far){
        this.leg=leg;this.near=near;this.far=far;
    }
    boolean delta(){return this==WEST||this==CAPE;}
    String origin(boolean fromFar){return fromFar?far:near;}
    int version(){
        return switch(this){
            case BAY -> SouthCourse.VERSION;
            case VINE -> SpindleCourse.VERSION;
            case WEST,CAPE -> DeltaCourse.VERSION;
            case SPAN -> LakeSpanCourse.VERSION;
        };
    }
    LakeCourse.Pose at(boolean up,int n){
        return switch(this){
            case BAY -> SouthCourse.at(up,n);
            case VINE -> SpindleCourse.at(up,n);
            case WEST,CAPE -> DeltaCourse.at(this==CAPE,up,n);
            case SPAN -> LakeSpanCourse.at(up,n);
        };
    }
    int last(boolean up){
        return switch(this){
            case BAY -> SouthCourse.last(up);
            case VINE -> SpindleCourse.last(up);
            case WEST,CAPE -> DeltaCourse.last(this==CAPE,up);
            case SPAN -> LakeSpanCourse.last(up);
        };
    }
    int count(){return this==SPAN?LakeSpanCourse.MARKS:this==VINE?2:1;}
    int mark(boolean up,int i){
        if(i<0||i>=count())throw new IndexOutOfBoundsException(i);
        return switch(this){
            case BAY -> SouthCourse.bridge(up);
            case VINE -> SpindleCourse.bridge(up,i);
            case WEST -> DeltaCourse.bridge(up);
            case CAPE -> DeltaCourse.sea(up);
            case SPAN -> LakeSpanCourse.mark(up,i);
        };
    }
}
