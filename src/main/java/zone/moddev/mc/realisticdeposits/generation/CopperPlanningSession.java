package zone.moddev.mc.realisticdeposits.generation;

import java.util.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import zone.moddev.mc.orespawn.api.GeologyColumn;
import zone.moddev.mc.orespawn.api.GeologySampler;
import zone.moddev.mc.realisticdeposits.geometry.MinePoint;

/** Server-thread-only prediction shared by Copper styles and their workings. */
final class CopperPlanningSession {
    private static final Map<World,CopperPlanningSession> SESSIONS=new WeakHashMap<>();
    final MineTerrainSampler terrain;
    final CopperPrediction prediction;
    private final GeologySampler sampler;
    private final String profile;
    private final Map<Long,Column> columns=boundedColumns();
    private Map<Long,Column> acceleratedColumns;
    private static Map<Long,Column> boundedColumns(){
        return new LinkedHashMap<Long,Column>(1024,.75f,true){
            protected boolean removeEldestEntry(Map.Entry<Long,Column> e){return size()>32768;}
        };
    }
    private CopperPlanningSession(WorldServer world,GeologySampler sampler,String profile){
        terrain=new MineTerrainSampler(world,world.getChunkProvider().chunkGenerator,128);
        this.sampler=sampler;this.profile=profile;prediction=CopperPrediction.forSampler(sampler);
    }
    static CopperPlanningSession get(WorldServer world,GeologySampler sampler,String profile){
        CopperPlanningSession session=SESSIONS.get(world);
        if(session==null||!session.profile.equals(profile)){
            session=new CopperPlanningSession(world,sampler,profile);SESSIONS.put(world,session);
        }
        return session;
    }
    static MineTerrainSampler terrain(WorldServer world){
        CopperPlanningSession session=SESSIONS.get(world);
        return session==null?new MineTerrainSampler(world,world.getChunkProvider().chunkGenerator,128):session.terrain;
    }
    static void clear(){SESSIONS.clear();}
    static void unload(World world){SESSIONS.remove(world);}
    Column column(int x,int z,boolean accelerated){
        if(accelerated&&acceleratedColumns==null)acceleratedColumns=boundedColumns();
        Map<Long,Column> cache=accelerated?acceleratedColumns:columns;
        long key=key(x,z);Column column=cache.get(key);
        if(column==null){
            GeologyColumn natural=prediction==null?null:prediction.column(x,z,accelerated);
            if(natural==null){int surface=terrain.naturalSurfaceY(x,z);if(surface<0)return null;
                natural=sampler.sampleColumn(x,z,surface);}
            column=new Column(natural);cache.put(key,column);
        }
        return column;
    }
    static long key(int x,int z){
        long value=MinePoint.chunkKey(x,z);value^=value>>>30;value*=0xBF58476D1CE4E5B9L;
        value^=value>>>27;value*=0x94D049BB133111EBL;return value^(value>>>31);
    }
    static final class Column {
        final GeologyColumn geology;
        private IBlockState[] states;
        Column(GeologyColumn geology){this.geology=geology;}
        IBlockState physicalState(int y){
            if(y<0||y>255)return Blocks.BEDROCK.getDefaultState();
            if(states==null)states=new IBlockState[256];
            IBlockState state=states[y];if(state==null)states[y]=state=geology.rockAt(y);
            return state;
        }
    }
}
