package cn.crownatlas;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.BooleanSupplier;

/** Keep the atlas sky reflection off water already shaded by an active
 * shader pack. A client with the loader installed can switch packs while
 * in a world. Resolve the optional public API once and poll only on tick. */
final class WaterShaders {
    private WaterShaders(){}
    private static final BooleanSupplier OFF=()->false;
    private static final BooleanSupplier PACK=probe("net.irisshaders.iris.api.v0.IrisApi");

    static boolean active(){return PACK.getAsBoolean();}

    static BooleanSupplier probe(String apiName){
        try{
            var api=Class.forName(apiName,false,WaterShaders.class.getClassLoader());
            var lookup=MethodHandles.publicLookup();
            var get=lookup.findStatic(api,"getInstance",MethodType.methodType(api));
            var test=lookup.findVirtual(api,"isShaderPackInUse",MethodType.methodType(boolean.class));
            return new State(MethodHandles.filterReturnValue(get,test));
        }catch(ClassNotFoundException absent){
            return OFF;
        }catch(ReflectiveOperationException|LinkageError|RuntimeException unsupported){
            return OFF;
        }
    }

    private static final class State implements BooleanSupplier {
        private MethodHandle query;
        State(MethodHandle query){this.query=query;}
        @Override public boolean getAsBoolean(){
            if(query==null)return false;
            try{
                return (boolean)query.invokeExact();
            }catch(Error fatal){
                if(!(fatal instanceof LinkageError))throw fatal;
            }catch(Throwable badApi){
                // A missing or incompatible optional client must not stop play.
            }
            query=null;
            return false;
        }
    }
}
