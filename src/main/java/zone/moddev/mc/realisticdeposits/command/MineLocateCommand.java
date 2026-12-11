package zone.moddev.mc.realisticdeposits.command;

import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.event.ClickEvent;
import net.minecraft.world.WorldServer;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import zone.moddev.mc.orespawn.api.OreSpawnApi;
import zone.moddev.mc.realisticdeposits.generation.MineLocatorPredictions;
import zone.moddev.mc.realisticdeposits.generation.MineWorldData;
import zone.moddev.mc.realisticdeposits.geometry.MinePoint;
import zone.moddev.mc.realisticdeposits.model.DepositDefinition;

/** Operator diagnostics only: no writable generation context and no chunk-loading calls. */
public final class MineLocateCommand {
    public static final MineLocateCommand INSTANCE = new MineLocateCommand();
    public static final String USAGE = "/realisticdeposits locate [type|any] [radius] (or locate cancel)";
    private static final Map<String, Job> JOBS = new LinkedHashMap<>();
    private MineLocateCommand() { }

    public static void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        if (!sender.canUseCommand(2, "realisticdeposits")) throw new CommandException("commands.generic.permission");
        String owner = owner(sender);
        if (args.length == 2 && "cancel".equals(args[1])) {
            tell(sender, JOBS.remove(owner) == null ? "No mine search is running." : "Mine search cancelled. No blocks were changed.");
            return;
        }
        if (args.length > 3) throw new CommandException(USAGE);
        String filter = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "any";
        int radius = MineLocator.DEFAULT_RADIUS;
        try {
            if (args.length == 2 && filter.matches("[0-9]+")) { radius = Integer.parseInt(filter); filter = "any"; }
            else if (args.length == 3) radius = Integer.parseInt(args[2]);
        } catch (NumberFormatException invalid) { throw new CommandException("Radius must be an integer from 1 to " + MineLocator.MAX_RADIUS); }
        if (radius < 1 || radius > MineLocator.MAX_RADIUS) throw new CommandException("Radius must be 1.." + MineLocator.MAX_RADIUS + " blocks");
        if (!(sender.getEntityWorld() instanceof WorldServer) || sender.getEntityWorld().provider.getDimension() != 0)
            throw new CommandException("Mine locating is available in the Overworld only");
        if (JOBS.containsKey(owner)) throw new CommandException("A mine search is already running; use /realisticdeposits locate cancel first");
        if (JOBS.size() >= 4) throw new CommandException("Four mine searches are already running; try again shortly");
        WorldServer world = (WorldServer) sender.getEntityWorld();
        try {
            // Unlike MineWorldData.get(), this lookup never creates/registers missing data.
            MineWorldData data = (MineWorldData) world.getPerWorldStorage().getOrLoadData(MineWorldData.class, MineWorldData.NAME);
            if (data == null && world.getSaveHandler().getMapFileFromName(MineWorldData.NAME).isFile())
                throw new IllegalStateException("Saved mine data could not be read; no predictions will replace it");
            Optional<zone.moddev.mc.orespawn.api.GeologyProfileView> view = OreSpawnApi.getActiveProfile(server);
            List<DepositDefinition> active = view.isPresent() ? MineLocatorPredictions.definitions(view.get().toJson()) : Collections.emptyList();
            boolean known = MineLocator.TYPES.contains(filter);
            for (DepositDefinition definition : active) known |= MineLocator.matches(filter, definition.id(), MineLocator.type(definition));
            if (data != null) for (Map.Entry<String, zone.moddev.mc.realisticdeposits.geometry.AbandonedMinePlan> entry : data.plans().entrySet()) {
                DepositDefinition definition = data.definition(entry.getKey());
                known |= filter.equals(MineLocator.definitionId(entry.getKey()))
                        || (definition != null && MineLocator.matches(filter, definition.id(), MineLocator.type(definition)));
            }
            if (!known) throw new CommandException("Unknown deposit type '" + filter + "'. Use iron, coal, diamond, gold, lapis, emerald, any, or an active definition ID");
            final String selected = filter;
            active.removeIf(d -> !MineLocator.matches(selected, d.id(), MineLocator.type(d)));
            BlockPos origin = sender.getPosition();
            MineLocator.Location recorded = MineLocator.recorded(data, filter, origin.getX(), origin.getZ(), radius);
            MineLocator.Search search = new MineLocator.Search(active, origin.getX(), origin.getZ(), radius);
            if (recorded == null) tell(sender, "No recorded mine entrance within " + radius + " horizontal blocks for " + filter + ".");
            else show(sender, "Nearest recorded mine", recorded, origin, true);
            if (!view.isPresent() || active.isEmpty()) {
                tell(sender, "No active world-captured underground deposit rules match. Existing workings remain unchanged."); return;
            }
            JOBS.put(owner, new Job(server, world, sender, origin, radius, search, new MineLocatorPredictions(world, view.get().toJson()), data));
            tell(sender, "Searching world-captured deposit candidates within " + radius + " horizontal blocks; no chunks will be loaded or generated.");
        } catch (IllegalArgumentException | IllegalStateException failure) {
            throw new CommandException("Mine locate failed: " + failure.getMessage());
        }
    }

    public static List<String> completions() {
        List<String> result = new ArrayList<>(MineLocator.TYPES); result.add("cancel");
        for (DepositDefinition d : zone.moddev.mc.realisticdeposits.config.RealisticDepositsRuntime.state().definitions())
            if (!d.isGoldPlacer() && !d.isDiamondPlacer()) result.add(d.id());
        return result;
    }
    public static void clear() { JOBS.clear(); }
    public static boolean running(ICommandSender sender) { return JOBS.containsKey(owner(sender)); }

    @SubscribeEvent public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        long deadline = System.nanoTime() + 4000000L;
        // One bounded batch per tick, rotating owners. One planner call is indivisible.
        List<String> owners = new ArrayList<>(JOBS.keySet());
        for (String owner : owners) {
            Job job = JOBS.remove(owner);
            if (job == null) continue;
            boolean finished;
            try { finished = job.step(deadline); }
            catch (RuntimeException failure) { tell(job.sender, "Mine search stopped: " + failure.getMessage() + ". No blocks were changed."); finished = true; }
            if (!finished) JOBS.put(owner, job);
            if (System.nanoTime() >= deadline) break;
        }
    }
    @SubscribeEvent public void unload(WorldEvent.Unload event) { JOBS.values().removeIf(job -> job.world == event.getWorld()); }

    private static final class Job {
        final MinecraftServer server;
        final WorldServer world;
        final ICommandSender sender;
        final BlockPos origin;
        final int radius;
        final MineLocator.Search search;
        final MineLocatorPredictions predictions;
        final MineWorldData data;
        final long started = System.nanoTime();
        Job(MinecraftServer server, WorldServer world, ICommandSender sender, BlockPos origin, int radius,
                MineLocator.Search search, MineLocatorPredictions predictions, MineWorldData data) {
            this.server=server;this.world=world;this.sender=sender;this.origin=origin;this.radius=radius;
            this.search=search;this.predictions=predictions;this.data=data;
        }
        boolean step(long deadline) {
            if (FMLCommonHandler.instance().getMinecraftServerInstance() != server || server.worldServerForDimension(0) != world) return true;
            if (System.nanoTime()-started > 120000000000L) {
                tell(sender,"Mine search timed out without a complete nearest result. Try a smaller radius or one deposit type.");return true;
            }
            for (int work=0;work<16;work++) {
                MineLocator.Cell cell=search.next();
                if(cell==null){
                    MineLocator.Location result=search.best();
                    if(result==null)tell(sender,"No qualifying deposit candidate found within "+radius+" horizontal blocks. No terrain was generated.");
                    else {
                        if(data!=null&&data.plan(result.key)!=null){
                            zone.moddev.mc.realisticdeposits.geometry.AbandonedMinePlan p=data.plan(result.key);
                            boolean built=!data.unbuiltMinesInChunk(Math.floorDiv(p.entrance().x(),16),Math.floorDiv(p.entrance().z(),16)).contains(result.key);
                            result=new MineLocator.Location(result.id,result.type,result.key,result.target,p.entrance(),built);
                        }
                        show(sender,"Nearest predicted deposit",result,origin,false);
                        if(data!=null&&data.rejectionReason(result.key)!=null)tell(sender,"Workings were skipped: "+data.rejectionReason(result.key)+".");
                    }
                    return true;
                }
                for(MineLocator.Location location:predictions.locate(cell)) {
                    if(world.getWorldBorder().contains(new BlockPos(location.target.x(),location.target.y(),location.target.z())))search.consider(location);
                }
                if(System.nanoTime()>=deadline)break;
            }
            return false;
        }
    }
    private static void show(ICommandSender sender,String label,MineLocator.Location result,BlockPos origin,boolean recorded){
        MinePoint p=recorded?result.entrance:result.target;
        tell(sender,label+": "+result.id+" at "+coordinates(p)+" ("+Math.round(Math.sqrt(MineLocator.squared(p,origin.getX(),origin.getZ())))+" horizontal blocks).");
        if(result.entrance!=null){
            TextComponentString entrance=new TextComponentString("Recorded entrance: "+coordinates(result.entrance)
                    +(result.entranceBuilt?" (entrance section handled; current blocks not verified).":" (entrance section not built yet)."));
            entrance.getStyle().setClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND,"/tp "+result.entrance.x()+" "+result.entrance.y()+" "+result.entrance.z()));
            sender.sendMessage(entrance);
        }else tell(sender,"Entrance unavailable: unrecorded prediction, not a confirmed tunnel. Terrain, ores and safety may prevent workings.");
    }
    private static String coordinates(MinePoint point){return point.x()+", "+point.y()+", "+point.z();}
    private static String owner(ICommandSender sender){return sender.getCommandSenderEntity()==null?"console:"+sender.getName():sender.getCommandSenderEntity().getUniqueID().toString();}
    private static void tell(ICommandSender sender,String text){sender.sendMessage(new TextComponentString(text));}
}
