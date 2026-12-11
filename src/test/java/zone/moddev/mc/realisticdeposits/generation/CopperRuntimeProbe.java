package zone.moddev.mc.realisticdeposits.generation;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.gen.ChunkProviderServer;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;
import zone.moddev.mc.orespawn.api.*;
import zone.moddev.mc.realisticdeposits.config.DepositCatalogLoader;
import zone.moddev.mc.realisticdeposits.geometry.*;
import zone.moddev.mc.realisticdeposits.model.DepositDefinition;

/** Local-only packaged qualification helper; never included in product archives or ordinary runs. */
@Mod(modid="copperprobe",name="Local Copper Qualification",version="1",dependencies="required-after:realisticdeposits;after:basemetals")
public final class CopperRuntimeProbe {
    private WorldServer world; private JsonObject profile;
    private Map<String,CopperDistrict> targetBodies;
    private JsonArray reachedFaces=new JsonArray();
    private final JsonObject report=new JsonObject();
    private String injectedHash;
    private String injectedOre;
    // Optional read-only probe at the actual Forge ore event, separate from
    // the later inspection. No world loads, writes, random draws or generation hooks.
    private final Map<Long,List<MinePoint>> observedCells=new HashMap<>();
    private final Map<MinePoint,String[]> observedStates=new HashMap<>();
    private void observe(net.minecraftforge.event.terraingen.OreGenEvent event,int phase) {
        if(event.getWorld()!=world||world==null)return;
        int x=event.getPos().getX()>>4,z=event.getPos().getZ()>>4;
        List<MinePoint> cells=observedCells.get(CopperPlanningSession.key(x,z));if(cells==null)return;
        Chunk chunk=world.getChunkProvider().getLoadedChunk(x,z);if(chunk==null)return;
        for(MinePoint point:cells){
            IBlockState state=chunk.getBlockState(point.x()&15,point.y(),point.z()&15);
            observedStates.computeIfAbsent(point,k->new String[3])[phase]=
                    state.getBlock().getRegistryName()+"@"+state.getBlock().getMetaFromState(state);
        }
    }
    @net.minecraftforge.fml.common.eventhandler.SubscribeEvent(priority=net.minecraftforge.fml.common.eventhandler.EventPriority.HIGHEST)
    public void beforeManaged(net.minecraftforge.event.terraingen.OreGenEvent.Pre e){observe(e,0);}
    @net.minecraftforge.fml.common.eventhandler.SubscribeEvent(priority=net.minecraftforge.fml.common.eventhandler.EventPriority.LOWEST)
    public void afterManaged(net.minecraftforge.event.terraingen.OreGenEvent.Pre e){observe(e,1);}
    @net.minecraftforge.fml.common.eventhandler.SubscribeEvent(priority=net.minecraftforge.fml.common.eventhandler.EventPriority.LOWEST)
    public void afterNative(net.minecraftforge.event.terraingen.OreGenEvent.Post e){observe(e,2);}
    private long startupWall,startupCpu;
    @Mod.EventHandler public void aboutToStart(net.minecraftforge.fml.common.event.FMLServerAboutToStartEvent event){
        if(!Boolean.getBoolean("rd.copper.audit"))return;
        java.lang.management.ThreadMXBean clock=java.lang.management.ManagementFactory.getThreadMXBean();
        if(clock.isCurrentThreadCpuTimeSupported()){
            if(!clock.isThreadCpuTimeEnabled())clock.setThreadCpuTimeEnabled(true);
            startupCpu=clock.getCurrentThreadCpuTime();
        }
        startupWall=System.nanoTime();
    }
    @Mod.EventHandler public void init(net.minecraftforge.fml.common.event.FMLInitializationEvent event) {
        if(Boolean.getBoolean("rd.copper.audit")&&Boolean.getBoolean("rd.copper.traceOrder"))
            net.minecraftforge.common.MinecraftForge.ORE_GEN_BUS.register(this);
        if(!Boolean.getBoolean("rd.copper.audit")||!System.getProperty("rd.copper.mode","").equals("obstruct"))return;
        net.minecraftforge.fml.common.registry.GameRegistry.registerWorldGenerator((random,cx,cz,base,generator,provider)->{
            if(cx!=Integer.getInteger("rd.copper.blockade.cx",-39)||cz!=Integer.getInteger("rd.copper.blockade.cz",-20)||base.provider.getDimension()!=0)return;
            try {
                WorldServer w=(WorldServer)base;Chunk chunk=w.getChunkProvider().getLoadedChunk(cx,cz);
                String type=System.getProperty("rd.copper.obstruction","water");
                injectedOre=chunkHash(chunk,true);
                if(type.equals("structure")){
                    net.minecraft.world.gen.structure.MapGenStructureData structure=new net.minecraft.world.gen.structure.MapGenStructureData("Temple");
                    net.minecraft.nbt.NBTTagCompound entry=new net.minecraft.nbt.NBTTagCompound();entry.setIntArray("BB",new int[]{cx<<4,0,cz<<4,(cx<<4)+15,255,(cz<<4)+15});
                    structure.getTagCompound().setTag("copper-test",entry);w.getMapStorage().setData("Temple",structure);
                }else if(!type.equals("none")){
                    IBlockState block=type.equals("water")?net.minecraft.init.Blocks.WATER.getDefaultState():net.minecraft.init.Blocks.MONSTER_EGG.getDefaultState();
                    for(int x=0;x<16;x++)for(int z=0;z<16;z++)for(int y=1;y<128;y++){
                        IBlockState old=chunk.getBlockState(x,y,z);String id=String.valueOf(old.getBlock().getRegistryName());
                        net.minecraft.block.material.Material material=old.getMaterial();
                        if(!id.endsWith("_ore")&&!old.getBlock().hasTileEntity(old)
                            &&(material==net.minecraft.block.material.Material.ROCK||material==net.minecraft.block.material.Material.GROUND||material==net.minecraft.block.material.Material.SAND))
                            chunk.setBlockState(new BlockPos((cx<<4)+x,y,(cz<<4)+z),block);
                    }
                }
                injectedHash=chunkHash(chunk,false);
            }catch(Exception error){throw new RuntimeException(error);}
        },Integer.MAX_VALUE-1);
    }
    @Mod.EventHandler public void started(FMLServerStartedEvent event) throws Exception {
        if(!Boolean.getBoolean("rd.copper.audit"))return;
        MinecraftServer server=FMLCommonHandler.instance().getMinecraftServerInstance();
        try {
            if(!Files.isRegularFile(Paths.get("COPPER-DISPOSABLE")))throw new AssertionError("Not an isolated local copper runtime");
            world=server.worldServerForDimension(0);profile=OreSpawnApi.getActiveProfile(server).get().toJson();
            world.getGameRules().setOrCreateGameRule("randomTickSpeed","0");
            world.getGameRules().setOrCreateGameRule("doMobSpawning","false");
            report.addProperty("seed",world.getSeed());report.add("profile",profile);
            if(startupWall!=0){
                report.addProperty("world_startup_wall_ms",(System.nanoTime()-startupWall)/1e6);
                report.addProperty("world_startup_generation_cpu_ms",(java.lang.management.ManagementFactory.getThreadMXBean().getCurrentThreadCpuTime()-startupCpu)/1e6);
            }
            resolvedBackground();
            String mode=System.getProperty("rd.copper.mode","targets");
            if(mode.equals("commands"))return; // Separate tick-driven command helper owns shutdown.
            report.addProperty("loaded_chunks_at_start",world.getChunkProvider().getLoadedChunkCount());
            if(mode.equals("targets"))targets();
            else if(mode.equals("walkthrough")){targets();walkthrough();}
            else if(mode.equals("inspect"))inspect();
            else if(mode.equals("survey")||mode.equals("attribution"))survey();
            else if(mode.equals("traverse"))traverse();
            else if(mode.equals("fit-equivalence"))fitEquivalence();
            else if(mode.equals("reference-signature"))referenceSignature();
            else if(mode.equals("terrain-coverage"))terrainCoverage();
            else if(mode.equals("native-height-parity"))nativeHeightParity();
            else if(mode.equals("capacity"))capacity();
            else if(mode.equals("obstruct"))obstruct();
            else if(mode.equals("contracts"))contracts();
            else if(mode.equals("calibrate"))calibrate();
            else if(mode.equals("absent")){
                for(Map.Entry<String,JsonElement> entry:profile.getAsJsonObject("ores").entrySet())check(!entry.getKey().contains("overworld_copper_"),"Absent copper left a controller");
                String captured=profile.toString();
                patch(-1500,-1500,1700,1700);
                check(captured.equals(OreSpawnApi.getActiveProfile(server).get().toJson().toString()),"Later chunks injected new copper rules");
                report.addProperty("later_chunks_without_copper_injection",true);
            }
            report.addProperty("passed",true);write();System.out.println("COPPER_PROBE_PASS "+mode);
        }catch(Throwable error){report.addProperty("passed",false);report.addProperty("error",error.toString());write();throw error;}
        finally{if(!System.getProperty("rd.copper.mode","").equals("commands"))server.initiateShutdown();}
    }
    private void write()throws Exception{try(Writer out=new OutputStreamWriter(new FileOutputStream("copper-result.json"),StandardCharsets.UTF_8)){new GsonBuilder().setPrettyPrinting().create().toJson(report,out);}}
    private void resolvedBackground()throws Exception{
        ResourceLocation copper=new ResourceLocation("basemetals:copper_ore");if(!Block.REGISTRY.containsKey(copper))return;
        // Qualification-only inspection of the exact engine's baked execution map;
        // product integration remains exclusively on OreSpawn's supported API.
        Class<?> engine=Class.forName("zone.moddev.mc.orespawn.worldgen.OreSpawnOreGeneration");
        java.lang.reflect.Method scale=engine.getDeclaredMethod("backgroundScale",ResourceLocation.class,Block.class);scale.setAccessible(true);
        JsonObject scales=new JsonObject();
        for(String dimension:new String[]{"minecraft:overworld","minecraft:the_nether","minecraft:the_end"}){
            double value=(Double)scale.invoke(null,new ResourceLocation(dimension),Block.REGISTRY.getObject(copper));scales.addProperty(dimension,value);
            if(!dimension.equals("minecraft:overworld"))check(value==1,"Copper background leaked into "+dimension);
        }
        report.add("baked_background_scale",scales);
    }
    private List<DepositDefinition> definitions(){
        List<DepositDefinition> result=new ArrayList<>();
        for(Map.Entry<String,JsonElement> entry:profile.getAsJsonObject("ores").entrySet()){
            if(!entry.getKey().contains("overworld_copper_"))continue;
            JsonObject rule=entry.getValue().getAsJsonObject();if(rule.has("enabled")&&!rule.get("enabled").getAsBoolean())continue;
            JsonObject dim=rule.getAsJsonObject("dimensions").getAsJsonObject("minecraft:overworld");
            result.add(DepositCatalogLoader.loadDefinition(dim.getAsJsonObject("pattern").getAsJsonObject("settings").getAsJsonObject("definition"),"packaged copper"));
            check(dim.get("background_generation_scale").getAsDouble()==.25,"Copper policy is not one quarter");
        }return result;
    }
    private void targets()throws Exception{
        List<DepositDefinition> definitions=definitions();check(definitions.size()==2,"Missing copper styles");
        Map<String,CopperDistrict> found=new LinkedHashMap<>();targetBodies=found;int loaded=world.getChunkProvider().getLoadedChunkCount();
        GeologySampler planningSampler=OreSpawnApi.createSampler(world).get();Map<String,CopperGeology> planningSites=new HashMap<>();
        for(DepositDefinition d:definitions)planningSites.put(d.id(),CopperPattern.site(world,d,planningSampler));
        for(int r=0;r<=24&&found.size()<4;r++){
            for(int x=-r;x<=r&&found.size()<4;x++)for(int z=-r;z<=r&&found.size()<4;z++){
                if(Math.abs(x)!=r&&Math.abs(z)!=r)continue;
                for(DepositDefinition d:definitions){
                  for(CopperDistrict b:CopperDistrict.region(d,world.getSeed(),"minecraft:overworld",x,z,planningSites.get(d.id()))){
                        String key=d.shape().type()+"/"+(b.large()?"large":"small");
                        if(!found.containsKey(key)){found.put(key,b);System.out.println("COPPER_FOUND "+key+" "+x+","+z+" ore="+b.ore().size());}
                  }
                }
            }
            System.out.println("COPPER_SEARCH radius="+r+" found="+found.keySet());
        }
        check(world.getChunkProvider().getLoadedChunkCount()==loaded,"Copper planning loaded chunks");
        JsonObject rows=new JsonObject();report.add("targets",rows);write();
        check(found.size()==4,"Could not fit all four copper variants");
        if(Boolean.getBoolean("rd.copper.traceOrder"))for(CopperDistrict body:found.values())for(MinePoint point:body.ore())
            observedCells.computeIfAbsent(CopperPlanningSession.key(point.x()>>4,point.z()>>4),k->new ArrayList<>()).add(point);
        for(Map.Entry<String,CopperDistrict> entry:found.entrySet()){
            CopperDistrict b=entry.getValue();BlockBounds bounds=b.bounds();
            patch(bounds.minimumX()>>4,bounds.maximumX()>>4,bounds.minimumZ()>>4,bounds.maximumZ()>>4);
            int actual=0;Map<String,Integer> hosts=new TreeMap<>(),blocked=new TreeMap<>();JsonObject missing=new JsonObject();
            GeologySampler sampler=OreSpawnApi.createSampler(world).get();BlockPos.MutableBlockPos cursor=new BlockPos.MutableBlockPos();
            CopperGeology geology=CopperPattern.site(world,definitions.stream().filter(d->d.id().equals(b.identity().definition())).findFirst().get(),sampler);
            MessageDigest digest=MessageDigest.getInstance("SHA-256"),geometry=MessageDigest.getInstance("SHA-256");
            for(List<MinePoint> zone:b.zones()){
                geometry.update((byte)'[');
                for(MinePoint point:zone)geometry.update((point.toString()+";").getBytes(StandardCharsets.UTF_8));
                geometry.update((byte)']');
            }
            Map<String,Integer> missingReasons=new TreeMap<>();
            Map<Long,List<int[]>> structureBoxes=new HashMap<>();
            JsonObject exposedHosts=new JsonObject();
            for(MinePoint p:b.ore()){
                IBlockState state=world.getBlockState(cursor.setPos(p.x(),p.y(),p.z()));
                if(String.valueOf(state.getBlock().getRegistryName()).equals("basemetals:copper_ore")){
                    actual++;digest.update(p.toString().getBytes(StandardCharsets.UTF_8));
                    IBlockState expected=geology.expected(p.x(),p.y(),p.z());
                    String host=expected.getBlock().getRegistryName()+"@"+expected.getBlock().getMetaFromState(expected);
                    hosts.put(host,hosts.getOrDefault(host,0)+1);
                }else{
                    String obstruction=state.getBlock().getRegistryName()+"@"+state.getBlock().getMetaFromState(state);
                    blocked.put(obstruction,blocked.getOrDefault(obstruction,0)+1);missing.addProperty(p.toString(),obstruction);
                    int cx=p.x()>>4,cz=p.z()>>4;
                    List<int[]> boxes=structureBoxes.computeIfAbsent(CopperPlanningSession.key(cx,cz),k->CoalStructureProtection.inChunk(cx,cz));
                    Chunk chunk=world.getChunkProvider().getLoadedChunk(cx,cz);
                    String reason=!geology.actualAllowed(state,p.x(),p.y(),p.z())?"not_exact_natural_host"
                            :CoalStructureProtection.contains(boxes,p.x(),p.y(),p.z())?"protected_structure"
                            :chunk==null?"not_loaded"
                            :p.y()>chunk.getHeightValue(p.x()&15,p.z()&15)-b.cover()?"insufficient_cover"
                            :"exact_host_after_population";
                    missingReasons.put(reason,missingReasons.getOrDefault(reason,0)+1);
                    if("exact_host_after_population".equals(reason)){
                        JsonObject details=new JsonObject();details.addProperty("final",obstruction);
                        details.add("before_managed_after_managed_after_vanilla",new Gson().toJsonTree(observedStates.get(p)));
                        exposedHosts.add(p.toString(),details);
                    }
                }
            }
            JsonObject row=new JsonObject();row.addProperty("region_x",b.identity().regionX());row.addProperty("region_z",b.identity().regionZ());
            row.addProperty("candidate_index",b.identity().candidateIndex());
            row.addProperty("x",b.centerX());row.addProperty("y",b.centerY());row.addProperty("z",b.centerZ());
            row.addProperty("planned",b.ore().size());row.addProperty("actual",actual);row.addProperty("positions_sha256",hex(digest.digest()));
            row.add("predicted_hosts",new Gson().toJsonTree(hosts));
            row.add("blocked_by",new Gson().toJsonTree(blocked));row.add("missing_positions",missing);
            row.addProperty("planned_zones_sha256",hex(geometry.digest()));
            row.add("missing_reasons_after_population",new Gson().toJsonTree(missingReasons));
            row.add("exact_hosts_after_population",exposedHosts);
            JsonArray mines=new JsonArray();MineWorldData data=MineWorldData.get(world);
            for(Map.Entry<String,AbandonedMinePlan> mine:data.plans().entrySet())if(mine.getKey().equals(b.identity().toString())){
                JsonObject m=new JsonObject();m.addProperty("entrance",mine.getValue().entrance().toString());m.addProperty("landing",mine.getValue().landing().toString());m.addProperty("cells",mine.getValue().blocks().size());mines.add(m);
            }
            row.add("workings",mines);rows.add(entry.getKey(),row);write();
            check(actual>0,"Planned copper did not generate: "+entry.getKey());
            System.out.println("COPPER_GENERATED "+entry.getKey()+" "+actual+"/"+b.ore().size()+" mines="+mines.size());
        }
    }
    private void walkthrough()throws Exception{
        JsonArray trials=new JsonArray();report.add("walkthrough_trials",trials);
        for(CopperDistrict body:targetBodies.values())if(working(body,trials))return;
        List<DepositDefinition> ds=definitions();GeologySampler sampler=OreSpawnApi.createSampler(world).get();
        Map<String,CopperGeology> sites=new HashMap<>();for(DepositDefinition d:ds)sites.put(d.id(),CopperPattern.site(world,d,sampler));
        MineTerrainSampler terrain=new MineTerrainSampler(world,world.getChunkProvider().chunkGenerator,128);int tested=0;
        for(int radius=0;radius<=24;radius++)for(int rx=-radius;rx<=radius;rx++)for(int rz=-radius;rz<=radius;rz++){
            if(Math.abs(rx)!=radius&&Math.abs(rz)!=radius)continue;
            for(DepositDefinition d:ds)for(CopperDistrict body:CopperDistrict.region(d,world.getSeed(),"minecraft:overworld",rx,rz,sites.get(d.id()))){
                if(Boolean.getBoolean("rd.copper.largeworking")&&!body.large())continue;
                if(MineWorldData.get(world).decided(body.identity().toString())){
                    if(MineWorldData.get(world).plans().containsKey(body.identity().toString())&&working(body,trials))return;
                    continue;
                }
                Optional<AbandonedMinePlan> proposed=d.copper().compactWorkings()
                    ?CopperCompactMinePlanner.preferred(body,d.abandonedMine(),terrain::naturalSurfaceY,route->MineWorkingsGenerator.safeCopperTerrain(route,terrain,d,world))
                    :CopperMinePlanner.plan(body,d.abandonedMine(),terrain::naturalSurfaceY);
                if(!proposed.isPresent())continue;AbandonedMinePlan plan=proposed.get();
                if(!MineWorkingsGenerator.safeCopperTerrain(plan,terrain,d,world))continue;
                boolean old=false;for(AbandonedMinePlan.Cell cell:plan.cellsInChunk(plan.entrance().x()>>4,plan.entrance().z()>>4)){
                    if(world.getChunkProvider().getLoadedChunk(cell.point().x()>>4,cell.point().z()>>4)!=null){old=true;break;}}
                if(old)continue;
                patch(body.bounds().minimumX()>>4,body.bounds().maximumX()>>4,body.bounds().minimumZ()>>4,body.bounds().maximumZ()>>4);
                tested++;if(working(body,trials))return;
                if(tested>=32)throw new AssertionError("No accessible copper working after 32 shallow fresh trials");
            }
            System.out.println("COPPER_WALKTHROUGH_SEARCH radius="+radius+" region="+rx+","+rz+" tested="+tested);
        }
        throw new AssertionError("No safe copper walkthrough within bounded search");
    }
    private boolean working(CopperDistrict body,JsonArray trials)throws Exception{
        if(Boolean.getBoolean("rd.copper.largeworking")&&!body.large())return false;
        JsonObject trial=new JsonObject();trial.addProperty("key",body.identity().toString());trial.addProperty("large",body.large());trials.add(trial);
        AbandonedMinePlan plan=MineWorldData.get(world).plans().get(body.identity().toString());
        if(plan==null){trial.addProperty("result","No accepted mine plan");write();return false;}
        patch(body.bounds().minimumX()>>4,body.bounds().maximumX()>>4,body.bounds().minimumZ()>>4,body.bounds().maximumZ()>>4);
        patch(plan.bounds().minimumX()>>4,plan.bounds().maximumX()>>4,plan.bounds().minimumZ()>>4,plan.bounds().maximumZ()>>4);
        int zones=reachableZones(body,plan);trial.addProperty("reachable_zones",zones);
        if(zones<(body.large()?2:1)){trial.addProperty("result","Actual route blocked or lacks ore faces");write();return false;}
        int actual=0;MessageDigest positions=MessageDigest.getInstance("SHA-256");for(MinePoint point:body.ore())if(copper(point.x(),point.y(),point.z())){actual++;positions.update(point.toString().getBytes(StandardCharsets.UTF_8));}
        JsonObject result=new JsonObject();result.addProperty("seed",world.getSeed());result.addProperty("definition",body.identity().definition());
        result.addProperty("key",body.identity().toString());
        result.addProperty("large",body.large());result.addProperty("entrance",plan.entrance().toString());result.addProperty("landing",plan.landing().toString());
        result.addProperty("ore_target",new MinePoint(body.centerX(),body.centerY(),body.centerZ()).toString());
        result.addProperty("planned",body.ore().size());result.addProperty("actual",actual);result.addProperty("reachable_zones",zones);
        result.addProperty("positions_sha256",hex(positions.digest()));result.add("ore_faces",reachedFaces);
        MessageDigest layout=MessageDigest.getInstance("SHA-256");for(Map.Entry<Long,MineBlock> cell:new TreeMap<>(plan.blocks()).entrySet())layout.update((cell.getKey()+":"+cell.getValue().name()).getBytes(StandardCharsets.UTF_8));
        result.addProperty("layout_sha256",hex(layout.digest()));result.addProperty("working_cells",plan.blocks().size());
        report.add("walkthrough",result);world.setSpawnPoint(new BlockPos(plan.entrance().x(),plan.entrance().y(),plan.entrance().z()));world.getGameRules().setOrCreateGameRule("spawnRadius","0");
        trial.addProperty("result","Accessible working with actual copper faces");write();System.out.println("COPPER_WALKTHROUGH_READY "+result);return true;
    }
    private boolean copper(int x,int y,int z){return String.valueOf(world.getBlockState(new BlockPos(x,y,z)).getBlock().getRegistryName()).equals("basemetals:copper_ore");}
    private int reachableZones(CopperDistrict body,AbandonedMinePlan plan){
        reachedFaces=new JsonArray();
        Set<Long> walkable=new HashSet<>();
        for(Map.Entry<Long,MineBlock> entry:plan.blocks().entrySet())if(entry.getValue()==MineBlock.AIR){
            MinePoint p=MinePoint.unpack(entry.getKey());IBlockState floor=world.getBlockState(new BlockPos(p.x(),p.y()-1,p.z()));
            if(world.isAirBlock(new BlockPos(p.x(),p.y(),p.z()))&&world.isAirBlock(new BlockPos(p.x(),p.y()+1,p.z()))
                &&floor.getMaterial().isSolid()&&!floor.getMaterial().isLiquid())walkable.add(p.packed());
        }
        Deque<MinePoint> queue=new ArrayDeque<>();Set<Long> reached=new HashSet<>();
        for(int dy=-1;dy<=2;dy++){MinePoint p=new MinePoint(plan.entrance().x(),plan.entrance().y()+dy,plan.entrance().z());if(walkable.contains(p.packed())){queue.add(p);reached.add(p.packed());}}
        int[][] steps={{1,0},{-1,0},{0,1},{0,-1}};
        while(!queue.isEmpty()){MinePoint p=queue.remove();for(int[] step:steps)for(int dy=-1;dy<=1;dy++){
            MinePoint next=new MinePoint(p.x()+step[0],p.y()+dy,p.z()+step[1]);if(walkable.contains(next.packed())&&reached.add(next.packed()))queue.add(next);
        }}
        int zones=0;for(List<MinePoint> zone:body.zones()){
            boolean face=false;MinePoint foundOre=null,stand=null;for(MinePoint p:zone){if(!copper(p.x(),p.y(),p.z()))continue;
                for(int[] step:steps)for(int dy=-1;dy<=0;dy++){MinePoint at=new MinePoint(p.x()+step[0],p.y()+dy,p.z()+step[1]);if(!face&&reached.contains(at.packed())){face=true;foundOre=p;stand=at;}}
                if(face)break;
            }if(face){zones++;JsonObject pair=new JsonObject();pair.addProperty("ore",foundOre.toString());pair.addProperty("stand",stand.toString());reachedFaces.add(pair);}
        }return zones;
    }
    private void inspect()throws Exception{
        JsonObject request;try(Reader in=new FileReader("inspection-request.json")){request=new JsonParser().parse(in).getAsJsonObject();}
        String key=request.get("key").getAsString();java.util.regex.Matcher parts=java.util.regex.Pattern.compile("(.+)@minecraft:overworld/(-?\\d+),(-?\\d+)(?:/site(\\d+))?").matcher(key);
        check(parts.matches(),"Invalid inspection identity");DepositDefinition d=definitions().stream().filter(v->v.id().equals(parts.group(1))).findFirst().get();
        CopperGeology site=CopperPattern.site(world,d,OreSpawnApi.createSampler(world).get());
        CopperDistrict body=CopperDistrict.plan(d,world.getSeed(),"minecraft:overworld",Integer.parseInt(parts.group(2)),Integer.parseInt(parts.group(3)),site,parts.group(4)==null?0:Integer.parseInt(parts.group(4))).get();
        JsonArray trials=new JsonArray();report.add("walkthrough_trials",trials);check(working(body,trials),"Saved working is not accessible");
    }
    private void patch(int minX,int maxX,int minZ,int maxZ){
        ChunkProviderServer chunks=world.getChunkProvider();List<int[]> order=new ArrayList<>();
        for(int x=minX-1;x<=maxX+1;x++)for(int z=minZ-1;z<=maxZ+1;z++)order.add(new int[]{x,z});
        if(Boolean.getBoolean("rd.copper.reverse"))Collections.reverse(order);
        for(int[] p:order)chunks.provideChunk(p[0],p[1]);
        for(int[] p:order)if(p[0]>=minX&&p[0]<=maxX&&p[1]>=minZ&&p[1]<=maxZ)chunks.getLoadedChunk(p[0],p[1]).populateChunk(chunks,chunks.chunkGenerator);
    }
    private void survey()throws Exception{
        Map<String,Long> ores=new TreeMap<>();List<Long> timing=new ArrayList<>();int chunks=Integer.getInteger("rd.copper.chunks",96);
        boolean attribute=System.getProperty("rd.copper.mode","").equals("attribution");
        Map<String,Long> copperHosts=new TreeMap<>();GeologySampler sampler=attribute?OreSpawnApi.createSampler(world).get():null;
        MineTerrainSampler terrain=attribute?new MineTerrainSampler(world,world.getChunkProvider().chunkGenerator):null;
        Map<Long,GeologyColumn> columns=new HashMap<>();
        Random random=new Random(world.getSeed()^0x75698431L);BlockPos.MutableBlockPos cursor=new BlockPos.MutableBlockPos();
        for(int i=0;i<chunks;i++){
            int cx=random.nextInt(512)-256,cz=random.nextInt(512)-256;long start=System.nanoTime();patch(cx,cx,cz,cz);timing.add(System.nanoTime()-start);
            Chunk chunk=world.getChunkProvider().getLoadedChunk(cx,cz);
            for(int x=0;x<16;x++)for(int z=0;z<16;z++)for(int y=1;y<128;y++){
                Block block=chunk.getBlockState(cursor.setPos((cx<<4)+x,y,(cz<<4)+z)).getBlock();String id=String.valueOf(block.getRegistryName());
                if(id.endsWith("_ore")||id.equals("minecraft:lit_redstone_ore"))ores.put(id,ores.getOrDefault(id,0L)+1);
                if(attribute&&id.equals("basemetals:copper_ore")){
                    int px=(cx<<4)+x,pz=(cz<<4)+z;long key=MinePoint.chunkKey(px,pz);
                    GeologyColumn column=columns.get(key);if(column==null){column=sampler.sampleColumn(px,pz,terrain.naturalSurfaceY(px,pz));columns.put(key,column);}
                    IBlockState host=column.rockAt(y);String name=String.valueOf(host.getBlock().getRegistryName());int meta=host.getBlock().getMetaFromState(host);
                    String group=CopperGeology.permitted(name,meta,true)?"clastic":CopperGeology.permitted(name,meta,false)?"intrusive":"other";
                    copperHosts.put(group,copperHosts.getOrDefault(group,0L)+1);
                }
            }
            if(i%16==0)System.out.println("COPPER_SURVEY "+i+"/"+chunks+" copper="+ores.get("basemetals:copper_ore"));
        }
        report.addProperty("sample_chunks",chunks);report.add("ores",new Gson().toJsonTree(ores));
        if(attribute)report.add("copper_predicted_host_groups",new Gson().toJsonTree(copperHosts));
        Collections.sort(timing);report.addProperty("patch_median_ms",timing.get(timing.size()/2)/1e6);
        report.addProperty("patch_p95_ms",timing.get(Math.min(timing.size()-1,(int)(timing.size()*.95)))/1e6);
    }
    private void terrainCoverage()throws Exception{
        int quota=Integer.getInteger("rd.copper.coverage_count",11),loaded=world.getChunkProvider().getLoadedChunkCount();
        Map<String,Integer> counts=new TreeMap<>(),oldCounts=new TreeMap<>(),newCounts=new TreeMap<>();JsonArray rows=new JsonArray();
        List<DepositDefinition> definitions=definitions();Map<String,CopperGeology> sites=new HashMap<>();
        for(DepositDefinition d:definitions)sites.put(d.id(),CopperPattern.site(world,d,OreSpawnApi.createSampler(world).get()));
        MineTerrainSampler terrain=CopperPlanningSession.terrain(world);
        zone.moddev.mc.realisticdeposits.model.AbandonedMineSettings enabled=new zone.moddev.mc.realisticdeposits.model.AbandonedMineSettings(true,1);
        for(int radius=0;radius<=24&&counts.values().stream().mapToInt(Integer::intValue).sum()<4*quota;radius++){
            for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++){
                if(Math.abs(x)!=radius&&Math.abs(z)!=radius)continue;
                for(DepositDefinition d:definitions){
                    for(CopperDistrict body:CopperDistrict.region(d,world.getSeed(),"minecraft:overworld",x,z,sites.get(d.id()))){
                        String group=d.shape().type()+"/"+(body.large()?"large":"small");int count=counts.getOrDefault(group,0);if(count>=quota)continue;
                        java.util.function.Predicate<AbandonedMinePlan> safe=route->MineWorkingsGenerator.safeCopperTerrain(route,terrain,d,world);
                        Optional<AbandonedMinePlan> old=CopperCompactMinePlanner.preferred(body,enabled,terrain::naturalSurfaceY,safe);
                        Optional<AbandonedMinePlan> current=CopperStarterPlanner.preferred(body,enabled,terrain::naturalSurfaceY,safe,
                            entrance->MineWorkingsGenerator.safeCopperEntrance(entrance,terrain,d,world));
                        counts.put(group,count+1);if(old.isPresent())oldCounts.put(group,oldCounts.getOrDefault(group,0)+1);
                        if(current.isPresent()){
                            check(CopperCompactMinePlanner.exposedZones(body,current.get(),p->true)>=(body.large()?2:1),"Terrain starter does not reach the required zones");
                            newCounts.put(group,newCounts.getOrDefault(group,0)+1);
                        }
                        JsonObject row=new JsonObject();row.addProperty("group",group);row.addProperty("key",body.identity().toString());row.addProperty("old_safe_terrain",old.isPresent());row.addProperty("new_safe_terrain",current.isPresent());
                        CopperDistrict.Candidate header=CopperDistrict.candidate(d,world.getSeed(),"minecraft:overworld",x,z,body.identity().candidateIndex(),sites.get(d.id()).candidateSites(d.copper()));
                        check(header!=null&&body.ore().size()<=header.budget,"Invalid host-fitted ore budget");
                        row.addProperty("target_ore",header.budget);row.addProperty("host_fitted_ore",body.ore().size());rows.add(row);
                    }
                }
            }
            System.out.println("COPPER_TERRAIN_COVERAGE radius="+radius+" counts="+counts);
        }
        check(counts.size()==4&&counts.values().stream().allMatch(n->n==quota),"Did not locate all terrain coverage groups");
        check(loaded==world.getChunkProvider().getLoadedChunkCount(),"Terrain coverage planning loaded chunks");
        report.add("coverage_counts",new Gson().toJsonTree(counts));report.add("old_terrain_starters",new Gson().toJsonTree(oldCounts));
        report.add("new_terrain_starters",new Gson().toJsonTree(newCounts));report.add("coverage_rows",rows);
        // Compare the complete six-seed population in the driver, not a
        // favourable subset of seeds or only successful new starters.
    }
    private void fitEquivalence()throws Exception{
        int loaded=world.getChunkProvider().getLoadedChunkCount(),checked=0;JsonArray rows=new JsonArray();
        for(DepositDefinition d:definitions()){
            CopperGeology geology=CopperPattern.site(world,d,OreSpawnApi.createSampler(world).get());
            CopperDistrictReference.Site reference=new CopperDistrictReference.Site(){
                public boolean acceptsGeome(int x,int z){return geology.acceptsGeome(x,z);}
                public boolean eligible(int x,int y,int z,int cover){return geology.eligible(x,y,z,cover);}
                public int anchorY(int x,int z,int target,int min,int max,int cover){return geology.anchorY(x,z,target,min,max,cover);}
                public int horizon(int x,int z,int target,int cover){return geology.horizon(x,z,target,cover);}
                public int candidateSites(zone.moddev.mc.realisticdeposits.model.CopperSettings settings){return geology.candidateSites(settings);}
            };
            for(int[] region:new int[][]{{-5,-3},{-2,-3},{2,3}}){
                List<CopperDistrictReference> old=CopperDistrictReference.region(d,world.getSeed(),"minecraft:overworld",region[0],region[1],reference);
                List<CopperDistrict> current=CopperDistrict.region(d,world.getSeed(),"minecraft:overworld",region[0],region[1],geology);
                check(old.size()==current.size(),"Fitted regional count changed");
                for(int i=0;i<old.size();i++){
                    check(old.get(i).identity().toString().equals(current.get(i).identity().toString()),"Accepted prefix changed");
                    check(old.get(i).ore().equals(current.get(i).ore()),"Copper ore positions/order changed");
                    check(old.get(i).zones().equals(current.get(i).zones()),"Copper zone assignments changed");checked++;
                    CopperDistrict.Candidate header=CopperDistrict.candidate(d,world.getSeed(),"minecraft:overworld",region[0],region[1],current.get(i).identity().candidateIndex(),geology.candidateSites(d.copper()));
                    for(MinePoint point:current.get(i).ore())check(header.intersectsChunk(point.x()>>4,point.z()>>4),"Tight header excluded an ore chunk");
                }
                JsonObject row=new JsonObject();row.addProperty("style",d.id());row.addProperty("rx",region[0]);row.addProperty("rz",region[1]);row.addProperty("fitted",current.size());rows.add(row);
            }
        }
        check(loaded==world.getChunkProvider().getLoadedChunkCount(),"Pure fitting loaded chunks");
        report.add("equivalence_regions",rows);report.addProperty("equivalent_bodies",checked);
    }
    /** Independent runs can compare the actual old and new jar pairs, not only
     * two algorithms sharing the same candidate's host or terrain sampler. */
    private void referenceSignature()throws Exception{
        JsonObject signatures=new JsonObject();int count=0,blocks=0;
        int loaded=world.getChunkProvider().getLoadedChunkCount();
        for(DepositDefinition d:definitions())for(int[] region:new int[][]{{-5,-3},{-2,-3},{2,3},{-62,-41},{-34,-4}}){
            MessageDigest md=MessageDigest.getInstance("SHA-256");
            for(CopperDistrict b:CopperPattern.planRegion(world,d,region[0],region[1])){
                count++;blocks+=b.ore().size();
                md.update((b.identity()+"|"+b.centerX()+","+b.centerY()+","+b.centerZ()+"\n").getBytes(StandardCharsets.UTF_8));
                for(MinePoint p:b.ore())md.update((p.toString()+";").getBytes(StandardCharsets.UTF_8));
                for(List<MinePoint> zone:b.zones()){md.update((byte)'#');for(MinePoint p:zone)md.update((p.toString()+";").getBytes(StandardCharsets.UTF_8));}
            }
            signatures.addProperty(d.id()+"/"+region[0]+","+region[1],hex(md.digest()));
        }
        check(count>0&&blocks>0,"Empty copper equivalence sample");
        check(loaded==world.getChunkProvider().getLoadedChunkCount(),"Signature planning loaded chunks");
        report.add("region_signatures",signatures);report.addProperty("signed_bodies",count);report.addProperty("signed_ore",blocks);
    }
    static long processCpuTime(javax.management.MBeanServer cpu,javax.management.ObjectName name)throws javax.management.JMException{
        long value=(Long)cpu.getAttribute(name,"ProcessCpuTime");
        check(value>=0,"Process CPU clock unavailable");
        return value;
    }
    private void traverse()throws Exception{
        int count=Integer.getInteger("rd.copper.chunks",128);List<Long> samples=new ArrayList<>(),threadSamples=new ArrayList<>(),begins=new ArrayList<>(),ends=new ArrayList<>();
        java.lang.management.ThreadMXBean generation=java.lang.management.ManagementFactory.getThreadMXBean();
        check(generation.isCurrentThreadCpuTimeSupported(),"Generation-thread CPU clock unavailable");
        if(!generation.isThreadCpuTimeEnabled())generation.setThreadCpuTimeEnabled(true);
        // Do not hide first-use planning behind the world's spawn warmup.
        // This qualification-only reset clears pure prediction/stencil caches,
        // not saved layouts, world profiles, terrain or actual generated chunks.
        CopperPattern.newServerSession();
        // Qualification code only: clear the engine's pure height predictions
        // as well, for BOTH arms. Never reset world/profile data or loaded chunks.
        java.lang.reflect.Field natural=Class.forName("zone.moddev.mc.orespawn.worldgen.NaturalFormations").getDeclaredField("SURFACES");
        natural.setAccessible(true);
        Map<?,?> surfaces=(Map<?,?>)natural.get(null);synchronized(surfaces){surfaces.remove(world);}
        report.addProperty("cold_engine_surface_epoch",true);
        for(String name:new String[]{"HEADERS","DECLINES"}){
            java.lang.reflect.Field cache=CopperStarterPlanner.class.getDeclaredField(name);cache.setAccessible(true);
            ((Map<?,?>)cache.get(null)).clear();
        }
        report.addProperty("cold_planning_epoch",true);
        // Read the same nanosecond counter through public JMX APIs so Eclipse
        // does not need access to JDK-vendor implementation types.
        javax.management.MBeanServer cpu=java.lang.management.ManagementFactory.getPlatformMBeanServer();
        javax.management.ObjectName cpuName=new javax.management.ObjectName(java.lang.management.ManagementFactory.OPERATING_SYSTEM_MXBEAN_NAME);
        long start=System.nanoTime(),cpuStart=processCpuTime(cpu,cpuName),threadStart=generation.getCurrentThreadCpuTime();
        for(int i=0;i<count;i++){
            int row=i/16,col=i%16,cx=-112+(row%2==0?col:15-col),cz=-72+row;
            if(Boolean.getBoolean("rd.copper.disjoint")){cx=-1000+i*73;cz=-1000+i*97;}
            begins.add(System.currentTimeMillis());long at=System.nanoTime(),threadAt=generation.getCurrentThreadCpuTime();patch(cx,cx,cz,cz);
            threadSamples.add(generation.getCurrentThreadCpuTime()-threadAt);samples.add(System.nanoTime()-at);
            ends.add(System.currentTimeMillis());if(i%16==0)System.out.println("COPPER_TRAVERSE "+i+"/"+count);
        }
        report.addProperty("traversal_wall_ms",(System.nanoTime()-start)/1e6);
        report.addProperty("traversal_cpu_ms",(processCpuTime(cpu,cpuName)-cpuStart)/1e6);
        report.addProperty("traversal_generation_thread_cpu_ms",(generation.getCurrentThreadCpuTime()-threadStart)/1e6);
        report.add("patch_epoch_start_ms",new Gson().toJsonTree(begins));
        report.add("patch_epoch_end_ms",new Gson().toJsonTree(ends));
        report.add("traversal_patch_generation_cpu_ms",new Gson().toJsonTree(threadSamples.stream().map(v->v/1e6).toArray()));
        report.add("traversal_patch_ms",new Gson().toJsonTree(samples.stream().map(v->v/1e6).toArray()));
        Collections.sort(samples);report.addProperty("patch_median_ms",samples.get(samples.size()/2)/1e6);
        report.addProperty("patch_p95_ms",samples.get(Math.min(samples.size()-1,(int)(samples.size()*.95)))/1e6);
        report.addProperty("patch_max_ms",samples.get(samples.size()-1)/1e6);report.addProperty("sample_chunks",count);
    }
    private void obstruct()throws Exception{
        String id=System.getProperty("rd.copper.blockade.definition","realisticdeposits:overworld_copper_stratabound");
        DepositDefinition d=definitions().stream().filter(v->v.isCopper()&&v.id().equals(id)).findFirst().get();
        CopperDistrict body=CopperDistrict.plan(d,world.getSeed(),"minecraft:overworld",Integer.getInteger("rd.copper.blockade.rx",-5),Integer.getInteger("rd.copper.blockade.rz",-3),
                CopperPattern.site(world,d,OreSpawnApi.createSampler(world).get()),Integer.getInteger("rd.copper.blockade.site",16)).get();
        patch(body.bounds().minimumX()>>4,body.bounds().maximumX()>>4,body.bounds().minimumZ()>>4,body.bounds().maximumZ()>>4);
        check(injectedHash!=null,"Obstruction injector did not run before the mine pass");
        Chunk chunk=world.getChunkProvider().getLoadedChunk(Integer.getInteger("rd.copper.blockade.cx",-39),Integer.getInteger("rd.copper.blockade.cz",-20));
        report.addProperty("tested_mine_key",body.identity().toString());
        if("none".equals(System.getProperty("rd.copper.obstruction"))){
            AbandonedMinePlan plan=MineWorldData.get(world).plans().get(body.identity().toString());
            check(plan!=null&&plan.entrance().x()>>4==chunk.xPosition&&plan.entrance().z()>>4==chunk.zPosition,"Unobstructed control did not build this mine");
            int zones=reachableZones(body,plan);check(zones>=(body.large()?2:1),"Unobstructed control had no accessible ore");
            report.addProperty("control_route_zones",zones);return;
        }
        check(injectedHash.equals(chunkHash(chunk,false)),"Rejected starter changed blocks or left a partial route");
        check(injectedOre.equals(chunkHash(chunk,true)),"Obstruction or mine pass changed protected ore");
        check(!MineWorldData.get(world).plans().containsKey(body.identity().toString()),"Unsafe starter was accepted");
        int ore=0;for(MinePoint p:body.ore())if(copper(p.x(),p.y(),p.z()))ore++;
        check(ore>0,"Rejecting unsafe workings cancelled the deposit");
        report.addProperty("obstruction",System.getProperty("rd.copper.obstruction","water"));report.addProperty("ore_remaining",ore);
        report.addProperty("unchanged_chunk_sha256",injectedHash);report.addProperty("unchanged_ore_sha256",injectedOre);
    }
    private static String chunkHash(Chunk chunk,boolean oreOnly)throws Exception{
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        for(int x=0;x<16;x++)for(int z=0;z<16;z++)for(int y=0;y<256;y++){
            IBlockState state=chunk.getBlockState(x,y,z);String id=String.valueOf(state.getBlock().getRegistryName());
            if(oreOnly&&!id.endsWith("_ore"))continue;
            digest.update((x+","+y+","+z+":"+id+"@"+state.getBlock().getMetaFromState(state)+";").getBytes(StandardCharsets.UTF_8));
        }return hex(digest.digest());
    }
    private void contracts()throws Exception{
        List<DepositDefinition> ds=definitions();check(ds.size()==2,"Copper definitions missing");
        int loaded=world.getChunkProvider().getLoadedChunkCount();
        GeologySampler sampler=OreSpawnApi.createSampler(world).get();
        JsonObject empty=new JsonParser().parse(profile.toString()).getAsJsonObject();
        empty.add("rocks",new JsonObject());empty.add("rock_formations",new JsonObject());
        if(empty.has("terrain_dimensions"))empty.getAsJsonObject("terrain_dimensions").getAsJsonObject("minecraft:overworld").addProperty("enabled",true);
        for(DepositDefinition d:ds){
            CopperGeology g=CopperPattern.site(world,d,sampler),none=new CopperGeology(d,world,sampler,empty);
            check(!none.acceptsGeome(0,0),"Active strata with no eligible hosts fell back");
            for(IBlockState state:new IBlockState[]{net.minecraft.init.Blocks.MONSTER_EGG.getDefaultState(),net.minecraft.init.Blocks.STONEBRICK.getDefaultState(),net.minecraft.init.Blocks.WATER.getDefaultState(),net.minecraft.init.Blocks.CHEST.getDefaultState(),net.minecraft.init.Blocks.IRON_ORE.getDefaultState(),net.minecraft.init.Blocks.STONE.getStateFromMeta(2)})
                check(!g.actualAllowed(state,0,24,0),"Protected/decorative state accepted: "+state);
            JsonObject captured=d.toJson();
            zone.moddev.mc.realisticdeposits.config.RealisticDepositsRuntime.reload();
            check(captured.equals(d.toJson()),"Reload mutated captured geometry");
        }
        check(world.getChunkProvider().getLoadedChunkCount()==loaded,"Contract planning loaded chunks");
        safety(ds.get(0));terrainCache();report.addProperty("exact_hosts_and_no_fallback",true);report.addProperty("captured_reload",true);
    }
    private void terrainCache()throws Exception{
        MineTerrainSampler bounded=new MineTerrainSampler(world,world.getChunkProvider().chunkGenerator,2);
        MineTerrainSampler ordinary=new MineTerrainSampler(world,world.getChunkProvider().chunkGenerator);
        int loaded=world.getChunkProvider().getLoadedChunkCount();
        for(int i=-8;i<=8;i++)check(bounded.naturalSurfaceY(i*128,i*208)==ordinary.naturalSurfaceY(i*128,i*208),"Terrain cache changed a prediction");
        GeologySampler geology=OreSpawnApi.createSampler(world).get();
        CopperPrediction prediction=CopperPrediction.forSampler(geology);
        if(prediction!=null){
            MineTerrainSampler oracle=new MineTerrainSampler(world,world.getChunkProvider().chunkGenerator);
            int n=0;
            for(int i=-12;i<=12;i++)for(int j=-4;j<=4;j++){
                int x=37*i+j,z=97*j-i,h=oracle.naturalSurfaceY(x,z);
                GeologyColumn accelerated=prediction.column(x,z,true);
                check(accelerated!=null&&accelerated.surfaceY()==h,"Opt-in native height differs");
                GeologyColumn lazy=prediction.column(x,z),reference=geology.sampleColumn(x,z,h);
                check(lazy!=null&&lazy.surfaceY()==h,"Natural height differs from ordinary dry/wet prediction");
                check(accelerated.geome().equals(lazy.geome()),"Opt-in native geome differs");
                check(lazy.geome().equals(reference.geome())&&prediction.geome(x,z,h).equals(reference.geome()),"Geome shortcut mismatch");
                for(int y=5;y<110;y+=3){
                    check(lazy.rockAt(y).equals(reference.rockAt(y))&&lazy.familyAt(y).equals(reference.familyAt(y)),"Natural host/family mismatch");
                    check(accelerated.rockAt(y).equals(lazy.rockAt(y))&&accelerated.familyAt(y).equals(lazy.familyAt(y)),"Opt-in formation/host differs");
                }
                n++;
            }
            report.addProperty("engine_natural_column_matches",n);
        }
        if(world.provider.getBiomeProvider().getClass()==net.minecraft.world.biome.BiomeProvider.class)
            for(int i=-8;i<=8;i++)check(geology.sampleColumn(i*128,i*208,64).geome().equals(geology.sampleColumn(i*128,i*208,ordinary.naturalSurfaceY(i*128,i*208)).geome()),"Vanilla geome depends on surface height");
        for(int i=8;i>=-8;i--)check(bounded.naturalSurfaceY(i*128,i*208)==ordinary.naturalSurfaceY(i*128,i*208),"Evicted terrain changed on reversed traversal");
        java.lang.reflect.Field primers=MineTerrainSampler.class.getDeclaredField("samples"),heights=MineTerrainSampler.class.getDeclaredField("heights");primers.setAccessible(true);heights.setAccessible(true);
        int boundedSize=((Map<?,?>)primers.get(bounded)).size(),defaultSize=((Map<?,?>)primers.get(ordinary)).size();
        check(boundedSize<=2&&((Map<?,?>)heights.get(bounded)).size()<=512,"Copper terrain cache exceeded bounds");
        check(defaultSize==17,"Ordinary mine sampler's default cache behavior changed");check(world.getChunkProvider().getLoadedChunkCount()==loaded,"Terrain cache checks loaded chunks");
        report.addProperty("bounded_test_primers",boundedSize);report.addProperty("ordinary_test_primers",defaultSize);
    }
    private void nativeHeightParity()throws Exception{
        int loaded=world.getChunkProvider().getLoadedChunkCount();
        int count=Integer.getInteger("rd.copper.chunks",128);
        int[][] tiles=new int[count][2];
        Random random=new Random(world.getSeed()^3152438898L);
        for(int[] tile:tiles){tile[0]=random.nextInt(384)-192;tile[1]=random.nextInt(384)-192;}
        Class<?> engine=Class.forName("zone.moddev.mc.orespawn.worldgen.NativeDryHeightLattice");
        java.lang.reflect.Method sample=engine.getDeclaredMethod("sample",WorldServer.class,int.class,int.class);
        sample.setAccessible(true);
        java.lang.management.ThreadMXBean clock=java.lang.management.ManagementFactory.getThreadMXBean();
        if(!clock.isThreadCpuTimeEnabled())clock.setThreadCpuTimeEnabled(true);
        Class<?> primerType=Class.forName("zone.moddev.mc.orespawn.worldgen.NaturalTerrainSurface$SurfacePrimer");
        java.lang.reflect.Constructor<?> initializer=primerType.getDeclaredConstructor();
        initializer.setAccessible(true);
        net.minecraft.world.chunk.ChunkPrimer reference=(net.minecraft.world.chunk.ChunkPrimer)initializer.newInstance();
        java.lang.reflect.Method reset=primerType.getDeclaredMethod("reset"),snapshot=primerType.getDeclaredMethod("snapshot");
        reset.setAccessible(true);snapshot.setAccessible(true);
        net.minecraft.world.gen.ChunkProviderOverworld generator=
                (net.minecraft.world.gen.ChunkProviderOverworld)world.getChunkProvider().chunkGenerator;
        JsonArray comparisons=new JsonArray();
        int wet=0,dry=0;
        for(int order=0;order<2;order++){
            short[][] fastTops=new short[count][],referenceTops=new short[count][];
            JsonObject times=new JsonObject();times.addProperty("fast_first",order==0);
            for(int arm=0;arm<2;arm++){
                boolean fast=arm==order;
                long start=clock.getCurrentThreadCpuTime(),wall=System.nanoTime();
                for(int i=0;i<count;i++){
                    if(fast){
                        fastTops[i]=(short[])sample.invoke(null,world,tiles[i][0],tiles[i][1]);
                        check(fastTops[i]!=null&&fastTops[i].length==256,"Native height lattice missing");
                    }else{
                        reset.invoke(reference);generator.setBlocksInChunk(tiles[i][0],tiles[i][1],reference);
                        referenceTops[i]=(short[])snapshot.invoke(reference);
                    }
                }
                String key=fast?"experimental_density":"full_primer";
                times.addProperty(key+"_cpu_ms",(clock.getCurrentThreadCpuTime()-start)/1e6);
                times.addProperty(key+"_wall_ms",(System.nanoTime()-wall)/1e6);
            }
            for(int i=0;i<count;i++){
                check(Arrays.equals(referenceTops[i],fastTops[i]),"Native lattice disagrees with vanilla primer in tile "+Arrays.toString(tiles[i]));
                if(order==0)for(short height:fastTops[i]){if(height<0)wet++;else dry++;}
            }
            comparisons.add(times);
        }
        report.add("counterbalanced_height_comparison",comparisons);
        check(world.getChunkProvider().getLoadedChunkCount()==loaded,"Height comparison loaded world chunks");
        report.addProperty("exact_dry_height_columns",dry);report.addProperty("exact_wet_or_empty_columns",wet);
    }
    /** Diagnostic only. Keep real anchor decisions but compare the local quota
     * with the count of actually admissible substrates, without writing terrain. */
    private void capacity(){
        int samples=Integer.getInteger("rd.copper.chunks",512),loaded=world.getChunkProvider().getLoadedChunkCount();
        JsonObject styles=new JsonObject();report.add("capacity",styles);
        for(DepositDefinition d:definitions()){
            CopperGeology real=CopperPattern.site(world,d,OreSpawnApi.createSampler(world).get());
            CopperDistrict.Site nominal=new CopperDistrict.Site(){
                public boolean mappedStrata(){return real.mappedStrata();}
                public boolean acceptsGeome(int x,int z){return real.acceptsGeome(x,z);}
                public boolean possibleGeome(int x,int z){return real.possibleGeome(x,z);}
                public int anchorY(int x,int z,int target,int lo,int hi,int cover){return real.anchorY(x,z,target,lo,hi,cover);}
                public int candidateSites(zone.moddev.mc.realisticdeposits.model.CopperSettings s){return real.candidateSites(s);}
                public boolean eligible(int x,int y,int z,int cover){return true;}
            };
            Map<Long,CopperLocalField.Region[]> cache=new LinkedHashMap<Long,CopperLocalField.Region[]>(128,.75f,true){
                protected boolean removeEldestEntry(Map.Entry<Long,CopperLocalField.Region[]> e){return size()>128;}
            };
            int span=d.regionSpacingChunks()*16,radius=d.copper().radius(),cover=d.copper().cover();
            long quotas=0,ceiling=0,fitted=0;int bodies=0,oreChunks=0;
            Random random=new Random(world.getSeed()^0x75698431L);
            for(int i=0;i<samples;i++){
                int cx=random.nextInt(512)-256,cz=random.nextInt(512)-256,mx=cx<<4,mz=cz<<4,quota=0;
                Set<Long> blocks=new HashSet<>();
                for(int x=Math.floorDiv(mx-radius,span);x<=Math.floorDiv(mx+15+radius,span);x++)for(int z=Math.floorDiv(mz-radius,span);z<=Math.floorDiv(mz+15+radius,span);z++){
                    long k=MinePoint.chunkKey(x,z);CopperLocalField.Region[] pair=cache.get(k);
                    if(pair==null){pair=new CopperLocalField.Region[]{new CopperLocalField.Region(d,world.getSeed(),"minecraft:overworld",x,z,nominal),
                        new CopperLocalField.Region(d,world.getSeed(),"minecraft:overworld",x,z,real)};cache.put(k,pair);}
                    for(CopperDistrict b:pair[0].inChunk(cx,cz)){quota+=b.ore().size();bodies++;}
                    for(CopperDistrict b:pair[1].inChunk(cx,cz))for(MinePoint p:b.ore())blocks.add(p.packed());
                }
                if(quota==0){check(blocks.isEmpty(),"Unexpected ore in a chunk without a quota");continue;}
                int hosts=0;
                for(int x=mx;x<mx+16&&hosts<quota;x++)for(int z=mz;z<mz+16&&hosts<quota;z++)
                    for(int y=d.minimumY();y<=d.maximumY()&&hosts<quota;y++)if(real.eligible(x,y,z,cover))hosts++;
                check(blocks.size()<=hosts,"Upper bound below fitted supply");
                quotas+=quota;ceiling+=hosts;fitted+=blocks.size();oreChunks++;
            }
            JsonObject row=new JsonObject();styles.add(d.id(),row);row.addProperty("sample_chunks",samples);
            row.addProperty("chunks_with_quota",oreChunks);row.addProperty("body_chunk_intersections",bodies);
            row.addProperty("nominal_slots",quotas);row.addProperty("suitable_host_upper_bound",ceiling);row.addProperty("unique_fitted_positions",fitted);
        }
        check(world.getChunkProvider().getLoadedChunkCount()==loaded,"Diagnostic loaded new chunks");report.addProperty("no_chunks_loaded",true);
    }
    private void calibrate()throws Exception{
        int loaded=world.getChunkProvider().getLoadedChunkCount(),samples=Integer.getInteger("rd.copper.chunks",512);
        List<int[]> chunks=new ArrayList<>();Random coordinates=new Random(world.getSeed()^0x75698431L);
        for(int i=0;i<samples;i++)chunks.add(new int[]{coordinates.nextInt(512)-256,coordinates.nextInt(512)-256});
        JsonObject results=new JsonObject();report.add("planned_samples",results);GeologySampler sampler=OreSpawnApi.createSampler(world).get();
        for(DepositDefinition original:definitions()){
            CopperGeology geology=CopperPattern.site(world,original,sampler);JsonObject style=new JsonObject();results.add(original.shape().type(),style);
            for(int count:new int[]{8,16,32,64,96,128}){
                JsonObject json=original.toJson();JsonObject shape=json.getAsJsonObject("shape");shape.addProperty("algorithm_revision",2);shape.addProperty("candidate_sites",count);shape.remove("unstratified_candidate_sites");
                DepositDefinition d=DepositCatalogLoader.loadDefinition(json,"local calibration");
                Map<Long,Optional<CopperDistrict>> cache=new HashMap<>();long ore=0;int fits=0,span=d.regionSpacingChunks()*16,radius=d.copper().radius();
                for(int[] chunk:chunks){Set<Long> positions=new HashSet<>();int x0=chunk[0]<<4,z0=chunk[1]<<4;
                    for(int rx=Math.floorDiv(x0-radius,span);rx<=Math.floorDiv(x0+15+radius,span);rx++)for(int rz=Math.floorDiv(z0-radius,span);rz<=Math.floorDiv(z0+15+radius,span);rz++)for(int index=0;index<count;index++){
                        CopperDistrict.Candidate header=CopperDistrict.candidate(d,world.getSeed(),"minecraft:overworld",rx,rz,index);
                        if(header==null||!header.intersectsChunk(chunk[0],chunk[1]))continue;
                        Optional<CopperDistrict> body=cache.get(header.identity.seed());
                        if(body==null){body=CopperDistrict.fitCandidate(d,header,geology);cache.put(header.identity.seed(),body);if(body.isPresent())fits++;}
                        if(body.isPresent())for(MinePoint p:body.get().oreInChunk(chunk[0],chunk[1]))positions.add(p.packed());
                    }ore+=positions.size();
                }
                JsonObject row=new JsonObject();row.addProperty("planned_ore",ore);row.addProperty("fitted_candidates",fits);row.addProperty("headers_fitted",cache.size());style.add(String.valueOf(count),row);write();
                System.out.println("COPPER_CALIBRATE "+d.shape().type()+" sites="+count+" ore="+ore);
            }
        }
        check(world.getChunkProvider().getLoadedChunkCount()==loaded,"Calibration loaded chunks");report.addProperty("sample_chunks",samples);
    }
    private void safety(DepositDefinition d)throws Exception{
        // Exercise the actual shared final-write guard in an already loaded disposable chunk.
        Chunk chunk=world.getChunkProvider().getLoadedChunk(world.getSpawnPoint().getX()>>4,world.getSpawnPoint().getZ()>>4);
        int x=(chunk.xPosition<<4)+8,z=(chunk.zPosition<<4)+8,y=24;
        MinePoint point=new MinePoint(x,y,z);Map<Long,MineBlock> blocks=new LinkedHashMap<>();blocks.put(point.packed(),MineBlock.AIR);
        // Constructor is package-private to the geometry module; use a real planner's cells instead.
        Class<?> sessionClass=Class.forName(MineWorkingsGenerator.class.getName()+"$Session");
        java.lang.reflect.Constructor<?> ctor=sessionClass.getDeclaredConstructor(WorldServer.class);ctor.setAccessible(true);Object session=ctor.newInstance(world);
        java.lang.reflect.Method guard=MineWorkingsGenerator.class.getDeclaredMethod("canPlace",List.class,DepositDefinition.class,Chunk.class,WorldServer.class,sessionClass);
        guard.setAccessible(true);
        java.lang.reflect.Constructor<AbandonedMinePlan.Cell> cellCtor=AbandonedMinePlan.Cell.class.getDeclaredConstructor(MinePoint.class,MineBlock.class);cellCtor.setAccessible(true);
        List<AbandonedMinePlan.Cell> cells=Collections.singletonList(cellCtor.newInstance(point,MineBlock.AIR));
        BlockPos p=new BlockPos(x,y,z);IBlockState prior=chunk.getBlockState(p);
        JsonArray checked=new JsonArray();
        Block copper=Block.REGISTRY.getObject(new ResourceLocation("basemetals:copper_ore"));
        for(IBlockState obstruction:new IBlockState[]{net.minecraft.init.Blocks.WATER.getDefaultState(),net.minecraft.init.Blocks.MONSTER_EGG.getDefaultState(),net.minecraft.init.Blocks.STONEBRICK.getDefaultState(),net.minecraft.init.Blocks.CHEST.getDefaultState(),copper.getDefaultState()}){
            chunk.setBlockState(p,obstruction);
            check(!(Boolean)guard.invoke(null,cells,d,chunk,world,session),"Unsafe copper working accepted "+obstruction);
            check(chunk.getBlockState(p).equals(obstruction),"Guard changed obstruction");checked.add(new JsonPrimitive(obstruction.toString()));
        }
        chunk.setBlockState(p,prior);report.add("workings_obstructions_preserved",checked);
        // Structure bounding-box guard, without mutating a real structure.
        net.minecraft.world.gen.structure.MapGenStructureData structure=new net.minecraft.world.gen.structure.MapGenStructureData("Temple");
        net.minecraft.nbt.NBTTagCompound entry=new net.minecraft.nbt.NBTTagCompound();entry.setIntArray("BB",new int[]{x-1,y-1,z-1,x+1,y+1,z+1});
        structure.getTagCompound().setTag("copper-test",entry);world.getMapStorage().setData("Temple",structure);
        java.lang.reflect.Method intersects=MineWorkingsGenerator.class.getDeclaredMethod("intersectsStructure",BlockBounds.class,WorldServer.class);intersects.setAccessible(true);
        check((Boolean)intersects.invoke(null,new BlockBounds(x,y,z,x,y,z),world),"Structure protection missing");report.addProperty("structure_guard",true);
    }
    private static String hex(byte[] bytes){StringBuilder s=new StringBuilder();for(byte b:bytes)s.append(String.format("%02X",b&255));return s.toString();}
    private static void check(boolean good,String text){if(!good)throw new AssertionError(text);}
}
