package cn.crownatlas;

/** Physical parts of the helm, in metres relative to the deck frame. The
 * oak post stands forward of the rotating wheel and has a narrower base. */
record HelmShape(double v,double halfWidth,double halfDepth,double height){
    static final HelmShape WHEEL=new HelmShape(-8.08,.40,.075,1.65);
    static final HelmShape POST=new HelmShape(-7.74,.176,.19,1.38);
}
