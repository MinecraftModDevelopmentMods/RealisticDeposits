package zone.moddev.mc.realisticdeposits.generation;

import com.google.gson.*;
import java.util.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.world.WorldServer;
import zone.moddev.mc.orespawn.api.*;
import zone.moddev.mc.realisticdeposits.command.MineLocator;
import zone.moddev.mc.realisticdeposits.config.DepositCatalogLoader;
import zone.moddev.mc.realisticdeposits.config.RealisticDepositsRuntime;
import zone.moddev.mc.realisticdeposits.geometry.*;
import zone.moddev.mc.realisticdeposits.model.*;

/** Command-only adapter. Calls existing pure planners; never invokes a renderer or offers workings. */
public final class MineLocatorPredictions {
    private final WorldServer world;
    private final JsonObject profile;
    private final Optional<GeologySampler> sampler;
    private final Map<String,CopperGeology> copperSites=new HashMap<>();
    private final Map<String,Map<Long,List<CopperDistrict>>> copperRegions=new HashMap<>();
    public MineLocatorPredictions(WorldServer world, JsonObject profile) {
        this.world = world; this.profile = profile; sampler = OreSpawnApi.createSampler(world);
    }

    public static List<DepositDefinition> definitions(JsonObject root) {
        List<DepositDefinition> result = new ArrayList<>();
        JsonObject ores = root.getAsJsonObject("ores");
        if (ores == null) return result;
        for (Map.Entry<String, JsonElement> entry : ores.entrySet()) {
            JsonObject rule = entry.getValue().getAsJsonObject();
            if (disabled(rule)) continue;
            JsonObject dimensions = rule.getAsJsonObject("dimensions");
            if (dimensions == null || !dimensions.has("minecraft:overworld")) continue;
            JsonObject dim = dimensions.getAsJsonObject("minecraft:overworld");
            if (disabled(dim) || (dim.has("frequency") && dim.get("frequency").getAsDouble() <= 0)) continue;
            if (!dim.has("pattern") || !dim.get("pattern").isJsonObject()) continue;
            JsonObject pattern = dim.getAsJsonObject("pattern");
            if (!pattern.has("type") || !Arrays.asList("realisticdeposits:stratiform_seam", "realisticdeposits:coal_measures",
                    "realisticdeposits:diamond_pipe", "realisticdeposits:gold_lode", "realisticdeposits:lapis_lens",
                    "realisticdeposits:emerald_pockets", "realisticdeposits:copper_stockwork",
                    "realisticdeposits:copper_stratabound").contains(pattern.get("type").getAsString())) continue;
            JsonObject settings = pattern.getAsJsonObject("settings");
            if (settings == null || !settings.has("definition")) continue;
            JsonObject captured = new JsonParser().parse(settings.get("definition").toString()).getAsJsonObject();
            String shape = captured.getAsJsonObject("shape").get("type").getAsString();
            // Iron/coal callbacks honour live geometry only with the same captured structural contract.
            DepositDefinition definition = DepositCatalogLoader.loadDefinition(captured, "mine locator world profile");
            if ("stratiform_seam".equals(shape) || "coal_measures".equals(shape)) {
                DepositDefinition live = RealisticDepositsRuntime.state().definition(definition.id());
                if (live != null && definition.structuralFingerprint().equals(live.structuralFingerprint())) definition = live;
                if (!definition.enabled()) continue;
            } else {
                // For these callbacks the enclosing world rule's enabled switch is authoritative.
                captured.addProperty("enabled", true);
                definition = DepositCatalogLoader.loadDefinition(captured, "enabled mine locator world profile");
            }
            if (definition.isDiamondPlacer() || definition.isGoldPlacer()
                    || !definition.dimensions().contains("minecraft:overworld")) continue;
            result.add(definition);
        }
        return result;
    }
    private static boolean disabled(JsonObject object) { return object.has("enabled") && !object.get("enabled").getAsBoolean(); }

    public List<MineLocator.Location> locate(MineLocator.Cell cell) {
        DepositDefinition d = cell.definition;
        if (d.isDiamondPipe()) {
            MineTerrainSampler terrain = terrain();
            Optional<DiamondDistrict> district = DiamondDistrict.plan(d, world.getSeed(), "minecraft:overworld", cell.x, cell.z,
                    new DiamondDistrict.Site() {
                        @Override public int surfaceY(int x, int z) { return terrain.naturalSurfaceY(x,z); }
                        @Override public String geome(int x,int z,int surface) { return geomeAt(x,z,surface); }
                    });
            List<MineLocator.Location> found = new ArrayList<>();
            if (district.isPresent()) for (int i=0;i<district.get().pipes().size();i++)
                found.add(location(d,new DiamondPipeWorkingsBody(district.get(),i,d.pipe().rimWorkings())));
            return found;
        }
        Optional<? extends MineableDepositBody> body;
        if (d.isCopper()) {
            if(!sampler.isPresent()||!net.minecraftforge.fml.common.registry.ForgeRegistries.BLOCKS.containsKey(new net.minecraft.util.ResourceLocation(d.resource())))return Collections.emptyList();
            CopperGeology site=copperSites.computeIfAbsent(d.id(),ignored->CopperPattern.site(world,d,sampler.get()));
            if(d.copper().limited(site.candidateSites(d.copper()))){
                Map<Long,List<CopperDistrict>> regions=copperRegions.computeIfAbsent(d.id(),ignored->new LinkedHashMap<Long,List<CopperDistrict>>(){
                    protected boolean removeEldestEntry(Map.Entry<Long,List<CopperDistrict>> e){return size()>256;}
                });
                List<CopperDistrict> fitted=regions.computeIfAbsent(MinePoint.chunkKey(cell.x,cell.z),ignored->CopperDistrict.region(d,world.getSeed(),"minecraft:overworld",cell.x,cell.z,site));
                body=fitted.stream().filter(b->b.identity().candidateIndex()==cell.candidateIndex).findFirst();
            }else body = CopperDistrict.plan(d,world.getSeed(),"minecraft:overworld",cell.x,cell.z,site,cell.candidateIndex);
        } else if (d.isGoldLode()) {
            MineTerrainSampler terrain = terrain();
            body = GoldDistrict.plan(d,world.getSeed(),"minecraft:overworld",cell.x,cell.z,new GoldDistrict.Site() {
                @Override public int surfaceY(int x,int z){return terrain.naturalSurfaceY(x,z);}
                @Override public String geome(int x,int z,int surface){return geomeAt(x,z,surface);}
            });
        } else if (d.isEmerald()) {
            if (!sampler.isPresent()) return Collections.emptyList();
            boolean physical = LapisGeology.physicalStrata(profile);
            Set<IBlockState> hosts = EmeraldPattern.exactHosts(d,profile,physical);
            body = hosts.isEmpty() ? Optional.empty() : EmeraldDistrict.plan(d,world.getSeed(),"minecraft:overworld",cell.x,cell.z,
                    EmeraldPattern.site(d,terrain(),sampler.get(),hosts,physical));
        } else if (d.isLapis()) {
            MineTerrainSampler terrain=terrain();boolean physical=LapisGeology.physicalStrata(profile);
            Set<IBlockState> hosts=LapisGeology.hosts(d,profile,physical);
            body=LapisDistrict.plan(d,world.getSeed(),"minecraft:overworld",cell.x,cell.z,new LapisDistrict.Site(){
                @Override public boolean hasPhysicalStrata(){return physical;}
                @Override public int surfaceY(int x,int z){return terrain.naturalSurfaceY(x,z);}
                @Override public String geome(int x,int z,int surface){return geomeAt(x,z,surface);}
                @Override public double fitHeight(int x,int z,double target,int thickness){
                    int surface=surfaceY(x,z);if(surface<0)return Double.NaN;
                    if(!physical)return target;
                    if(!sampler.isPresent()||hosts.isEmpty())return Double.NaN;
                    int maximum=Math.min(d.maximumY(),surface-d.lapis().surfaceCover().maximum());
                    return LapisGeology.fitHeight(sampler.get().sampleColumn(x,z,surface),target,thickness,d.minimumY(),maximum,hosts);
                }
            });
        } else if (d.isCoal()) {
            Optional<CoalMeasuresBody> coal=CoalMeasuresBody.plan(d,world.getSeed(),"minecraft:overworld",cell.x,cell.z);
            if (!sampler.isPresent() && d.alignment()!=AlignmentMode.MASSIVE_RARE) return Collections.emptyList();
            if(coal.isPresent()&&sampler.isPresent()){
                if(!CoalGeology.acceptsGeome(d,coal.get(),sampler.get()))return Collections.emptyList();
                coal=CoalGeology.align(coal.get(),d,sampler.get(),CoalGeology.hosts(d),CoalGeology.Snapshot.fromJson(profile));
            }
            body=coal;
        } else {
            body=RegionDepositPlanner.plan(d,world.getSeed(),"minecraft:overworld",cell.x,cell.z);
            if(d.alignment()!=AlignmentMode.MASSIVE_RARE){
                if(!sampler.isPresent())return Collections.emptyList();
                if(body.isPresent()&&!d.geomes().contains(geomeAt(body.get().centerX(),body.get().centerZ(),body.get().centerY())))
                    return Collections.emptyList();
            }
        }
        return body.isPresent()?Collections.singletonList(location(d,body.get())):Collections.emptyList();
    }
    private MineTerrainSampler terrain(){return new MineTerrainSampler(world,world.getChunkProvider().chunkGenerator);}
    private String geomeAt(int x,int z,int surface){return sampler.isPresent()?sampler.get().sampleColumn(x,z,surface).geome().toString():null;}
    private static MineLocator.Location location(DepositDefinition definition,MineableDepositBody body){
        return new MineLocator.Location(definition.id(),MineLocator.type(definition),body.identity().toString(),
                new MinePoint(body.centerX(),body.centerY(),body.centerZ()),null,false);
    }
}
