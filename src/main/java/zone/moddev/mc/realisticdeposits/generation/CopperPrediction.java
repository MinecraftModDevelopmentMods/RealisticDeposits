package zone.moddev.mc.realisticdeposits.generation;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.util.ResourceLocation;
import zone.moddev.mc.orespawn.api.GeologySampler;
import zone.moddev.mc.orespawn.api.GeologyColumn;

/** Optional public 4.1.8 sampler. Resolve once so worlds using 4.1.7 keep the exact legacy path. */
final class CopperPrediction {
    private static final String API="zone.moddev.mc.orespawn.api.NaturalTerrainSampler";
    private final MethodHandle column,geome;
    private final MethodHandle acceleratedColumn;
    private CopperPrediction(MethodHandle c,MethodHandle g,MethodHandle acceleratedColumn){
        column=c;geome=g;this.acceleratedColumn=acceleratedColumn;
    }
    static CopperPrediction forSampler(GeologySampler s){
        try {
            Class<?> api=Class.forName(API,false,GeologySampler.class.getClassLoader());
            if(!api.isInstance(s))return null;
            MethodHandles.Lookup l=MethodHandles.publicLookup();
            MethodHandle accelerated=null;
            try {
                accelerated=l.findVirtual(api,"naturalColumn",
                        MethodType.methodType(GeologyColumn.class,int.class,int.class,boolean.class)).bindTo(s);
            } catch(NoSuchMethodException older) {
                // Older candidates retain the same whole-primer query.
            }
            return new CopperPrediction(l.findVirtual(api,"naturalColumn",MethodType.methodType(GeologyColumn.class,int.class,int.class)).bindTo(s),
                l.findVirtual(api,"geomeAt",MethodType.methodType(ResourceLocation.class,int.class,int.class,int.class)).bindTo(s),accelerated);
        }catch(ClassNotFoundException older){return null;}
        catch(ReflectiveOperationException invalid){throw new IllegalStateException("Incompatible public OreSpawn natural terrain API",invalid);}
    }
    GeologyColumn column(int x,int z){try{return (GeologyColumn)column.invokeExact(x,z);}catch(Throwable t){throw propagate(t);}}
    GeologyColumn column(int x,int z,boolean accelerated){
        if(!accelerated||acceleratedColumn==null)return column(x,z);
        try{return (GeologyColumn)acceleratedColumn.invokeExact(x,z,true);}catch(Throwable t){throw propagate(t);}
    }
    ResourceLocation geome(int x,int z,int y){try{return (ResourceLocation)geome.invokeExact(x,z,y);}catch(Throwable t){throw propagate(t);}}
    private static RuntimeException propagate(Throwable t){if(t instanceof Error)throw (Error)t;
        return t instanceof RuntimeException?(RuntimeException)t:new IllegalStateException(t);}
}
