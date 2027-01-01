package cn.crownatlas;

public final class WaterShadersCheck {
    private static int checks,calls;
    private static void check(boolean value){
        if(!value)throw new AssertionError("water shader check "+checks);
        checks++;
    }
    public interface Loader {
        static Loader getInstance(){return Sample.current;}
        boolean isShaderPackInUse();
    }
    private static final class Sample {
        static Loader current;
    }
    public static final class WrongVersion {
        public static WrongVersion getInstance(){return new WrongVersion();}
        public int isShaderPackInUse(){return 1;}
    }
    public static void main(String[] args){
        check(!WaterShaders.probe("missing.water.Provider").getAsBoolean());
        check(!WaterShaders.probe(WrongVersion.class.getName()).getAsBoolean());
        var selected=WaterShaders.probe(Loader.class.getName());
        for(int i=0;i<600;i++){
            final boolean on=(i/30)%2!=0;
            Sample.current=()->on;
            check(selected.getAsBoolean()==on);
        }
        Sample.current=()->{calls++;throw new IllegalStateException("provider failed");};
        for(int i=0;i<100;i++)check(!selected.getAsBoolean());
        check(calls==1);
        Sample.current=()->{throw new NoClassDefFoundError("older client");};
        check(!WaterShaders.probe(Loader.class.getName()).getAsBoolean());
        System.out.println("WATER_SHADERS_OK checks="+checks+" noClientDependency=true toggles=19");
    }
}
