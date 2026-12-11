package zone.moddev.mc.realisticdeposits.generation;

import java.util.*;
import com.google.gson.*;
import com.mojang.serialization.Codec;
import net.minecraft.block.state.IBlockState;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import zone.moddev.mc.orespawn.api.*;
import zone.moddev.mc.realisticdeposits.config.DepositCatalogLoader;
import zone.moddev.mc.realisticdeposits.config.RealisticDepositsRuntime;
import zone.moddev.mc.realisticdeposits.geometry.*;
import zone.moddev.mc.realisticdeposits.model.DepositDefinition;

/** Copper-only renderer. Captured revision/geometry survives reload; only the current fresh chunk is written. */
public final class CopperPattern {
    private static int epoch;
    private CopperPattern(){}
    public static void newServerSession(){epoch++;CopperPlanningSession.clear();}
    public static OrePatternType type(){return OrePatternType.create(Codec.of(input->{
        if(input==null||!input.isJsonObject()||!input.getAsJsonObject().has("definition"))throw new IllegalArgumentException("Copper requires a captured definition");
        JsonObject json=input.getAsJsonObject().getAsJsonObject("definition");
        DepositDefinition d=DepositCatalogLoader.loadDefinition(json,"captured copper");if(!d.isCopper())throw new IllegalArgumentException("Copper pattern mismatch");
        json=d.toJson();json.addProperty("enabled",true);return DepositCatalogLoader.loadDefinition(json,"enabled copper rule");
    }),d->{Renderer r=new Renderer(d);return base->base instanceof OreGenerationContext&&r.place((OreGenerationContext)base);});}
    static CopperGeology site(WorldServer world,DepositDefinition d,GeologySampler sampler){
        return new CopperGeology(d,world,sampler,
                OreSpawnApi.getActiveProfile(world.getMinecraftServer()).get().toJson());
    }
    public static Optional<CopperDistrict> plan(WorldServer world,DepositDefinition d,int x,int z){
        return planCandidate(world,d,x,z,0);
    }
    public static Optional<CopperDistrict> planCandidate(WorldServer world,DepositDefinition d,int x,int z,int index){
        if(!ForgeRegistries.BLOCKS.containsKey(new ResourceLocation(d.resource())))return Optional.empty();
        Optional<GeologySampler> sampler=OreSpawnApi.createSampler(world);if(!sampler.isPresent())return Optional.empty();
        try{return CopperDistrict.plan(d,world.getSeed(),"minecraft:overworld",x,z,site(world,d,sampler.get()),index);}
        catch(IllegalArgumentException unsupported){return Optional.empty();}
    }
    public static List<CopperDistrict> planRegion(WorldServer world,DepositDefinition d,int x,int z){
        if(!ForgeRegistries.BLOCKS.containsKey(new ResourceLocation(d.resource())))return Collections.emptyList();
        Optional<GeologySampler> sampler=OreSpawnApi.createSampler(world);if(!sampler.isPresent())return Collections.emptyList();
        try{return CopperDistrict.region(d,world.getSeed(),"minecraft:overworld",x,z,site(world,d,sampler.get()));}
        catch(IllegalArgumentException unsupported){return Collections.emptyList();}
    }
    public static String preview(WorldServer world,DepositDefinition d,int x,int z){
        DepositDefinition captured=null;
        Optional<GeologyProfileView> active=OreSpawnApi.getActiveProfile(world.getMinecraftServer());
        if(active.isPresent()){
            JsonObject ores=active.get().toJson().getAsJsonObject("ores");
            if(ores!=null)for(Map.Entry<String,JsonElement> entry:ores.entrySet()){
                if(!entry.getKey().equals("realisticdeposits:deposit/"+d.id().replace(':','/')))continue;
                JsonObject rule=entry.getValue().getAsJsonObject();if(rule.has("enabled")&&!rule.get("enabled").getAsBoolean())continue;
                JsonObject dim=rule.getAsJsonObject("dimensions").getAsJsonObject("minecraft:overworld");
                if(dim==null||dim.has("enabled")&&!dim.get("enabled").getAsBoolean())continue;
                JsonObject saved=dim.getAsJsonObject("pattern").getAsJsonObject("settings").getAsJsonObject("definition");
                saved=new JsonParser().parse(saved.toString()).getAsJsonObject();saved.addProperty("enabled",true);
                captured=DepositCatalogLoader.loadDefinition(saved,"copper world preview");
            }
        }
        if(captured==null)return "Copper deposits are not enabled in this world's saved profile. Existing worlds are not automatically migrated.";
        for(CopperDistrict b:planRegion(world,captured,x,z)){
                return "Predicted "+d.id()+" at "+b.centerX()+","+b.centerY()+","+b.centerZ()+"; tier="+(b.large()?"large":"small")
                    +"; site="+b.identity().candidateIndex()+" of "+captured.copper().candidateSites()+"; planned copper ore="+b.ore().size()
                    +". First fitted candidate, not a region total. Unverified terrain/workings; preview does not load chunks or change blocks.";
        }
        return "No host-fitted copper candidate in this region. Preview does not change blocks.";
    }
    private static final class Renderer {
        final DepositDefinition d;int observed=-1;
        CopperGeology geology;
        final Map<Long,Optional<CopperDistrict>> plans=new LinkedHashMap<Long,Optional<CopperDistrict>>(){
            protected boolean removeEldestEntry(Map.Entry<Long,Optional<CopperDistrict>> e){return size()>2048;}
        };
        final Map<Long,CopperDistrict.RegionIndex> regions=new LinkedHashMap<Long,CopperDistrict.RegionIndex>(128,.75f,true){
            protected boolean removeEldestEntry(Map.Entry<Long,CopperDistrict.RegionIndex> e){return size()>128;}
        };
        Renderer(DepositDefinition d){this.d=d;}
        final Map<Long,CopperLocalField.Region> localRegions=new LinkedHashMap<Long,CopperLocalField.Region>(128,.75f,true){
            protected boolean removeEldestEntry(Map.Entry<Long,CopperLocalField.Region> e){return size()>128;}
        };
        boolean place(OreGenerationContext context){
            if(!"minecraft:overworld".equals(context.dimension().toString())||!context.geologySampler().isPresent())return false;
            MinecraftServer server=FMLCommonHandler.instance().getMinecraftServerInstance();WorldServer world=server==null?null:server.worldServerForDimension(0);
            if(world==null)return false;Chunk chunk=world.getChunkProvider().getLoadedChunk(context.chunkX(),context.chunkZ());if(chunk==null)return false;
            if(observed!=epoch){
                plans.clear();regions.clear();localRegions.clear();
                // A placement context lends its sampler only for this call.
                Optional<GeologySampler> owned=OreSpawnApi.createSampler(world);if(!owned.isPresent())return false;
                try{geology=site(world,d,owned.get());}catch(IllegalArgumentException unsupported){return false;}observed=epoch;
            }
            int span=d.regionSpacingChunks()*16,radius=d.copper().radius(),minX=context.chunkX()<<4,minZ=context.chunkZ()<<4,placed=0;
            BlockPos.MutableBlockPos cursor=new BlockPos.MutableBlockPos();List<int[]> structures=null;
            for(int x=Math.floorDiv(minX-radius,span);x<=Math.floorDiv(minX+15+radius,span);x++)for(int z=Math.floorDiv(minZ-radius,span);z<=Math.floorDiv(minZ+15+radius,span);z++){
              List<CopperDistrict> bodies;
              if(d.copper().revision()==3){
                long key=CopperPlanningSession.key(x,z);CopperLocalField.Region region=localRegions.get(key);
                if(region==null){region=new CopperLocalField.Region(d,context.worldSeed(),context.dimension().toString(),x,z,geology);localRegions.put(key,region);}
                bodies=region.inChunk(context.chunkX(),context.chunkZ());
              }else if(d.copper().limited(geology.candidateSites(d.copper()))){
                long regionKey=CopperPlanningSession.key(x,z);CopperDistrict.RegionIndex region=regions.get(regionKey);
                if(region==null){region=new CopperDistrict.RegionIndex(d,context.worldSeed(),context.dimension().toString(),x,z,geology);
                    regions.put(regionKey,region);}
                bodies=d.copper().compactWorkings()?region.oreInChunk(context.chunkX(),context.chunkZ()):region.inChunk(context.chunkX(),context.chunkZ());
              }else{
              bodies=new ArrayList<>();
              for(int index=0;index<geology.candidateSites(d.copper());index++){
                CopperDistrict.Candidate candidate=CopperDistrict.candidate(d,context.worldSeed(),context.dimension().toString(),x,z,index,geology.candidateSites(d.copper()));
                if(candidate==null||!candidate.intersectsChunk(context.chunkX(),context.chunkZ()))continue;
                long key=candidate.identity.seed();Optional<CopperDistrict> planned=plans.get(key);
                if(planned==null){planned=CopperDistrict.fitCandidate(d,candidate,geology);plans.put(key,planned);}
                if(planned.isPresent())bodies.add(planned.get());
              }
              }
              for(CopperDistrict body:bodies){
                if(!body.bounds().intersectsChunk(context.chunkX(),context.chunkZ()))continue;
                if(structures==null)structures=CoalStructureProtection.inChunk(context.chunkX(),context.chunkZ());
                for(MinePoint p:body.oreInChunk(context.chunkX(),context.chunkZ())){
                    if(!context.inside(p.x(),p.y(),p.z())||p.y()>chunk.getHeightValue(p.x()&15,p.z()&15)-body.cover()
                            ||CoalStructureProtection.contains(structures,p.x(),p.y(),p.z())||!world.getWorldBorder().contains(cursor.setPos(p.x(),p.y(),p.z())))continue;
                    IBlockState actual=chunk.getBlockState(cursor);if(actual.getBlock().hasTileEntity(actual)||!geology.actualAllowed(actual,p.x(),p.y(),p.z()))continue;
                    if(context.tryPlace(p.x(),p.y(),p.z()))placed++;
                }
                MineWorkingsGenerator.offer(context,d,body);
              }
            }
            if(placed>0)RealisticDepositsRuntime.reportFirstGeneration(d.id(),context.dimension().toString(),context.chunkX(),context.chunkZ(),placed);
            return placed>0;
        }
    }
}
