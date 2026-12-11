package zone.moddev.mc.realisticdeposits.generation;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.command.*;
import net.minecraft.entity.Entity;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.*;
import net.minecraft.util.text.*;
import net.minecraft.world.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.*;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import zone.moddev.mc.orespawn.api.OreSpawnApi;
import zone.moddev.mc.realisticdeposits.command.MineLocateCommand;

/** Read-only public command routing, in disposable packaged worlds only. */
@Mod(modid="coppercommandprobe",name="Local Copper Command Checks",version="1",dependencies="required-after:realisticdeposits")
public final class CopperCommandProbe {
    MinecraftServer server;WorldServer world;Sender sender;boolean active;int step;long start;
    String profile,journal;boolean dirty;int loaded;
    final JsonArray chunkLoads=new JsonArray(),chunkUnloads=new JsonArray();
    int phaseLoaded;String phaseProfile,phaseJournal;boolean commandPhase;
    final JsonObject report=new JsonObject();final JsonArray rows=new JsonArray();
    final String[] queue={"locate copper 128","locate copper 512","locate realisticdeposits:overworld_copper_stockworks 256","locate copper 1"};
    public CopperCommandProbe(){MinecraftForge.EVENT_BUS.register(this);}
    @Mod.EventHandler public void started(FMLServerStartedEvent e)throws Exception{
        if(!Boolean.getBoolean("rd.copper.audit")||!System.getProperty("rd.copper.mode","").equals("commands"))return;
        check(new File("COPPER-DISPOSABLE").isFile(),"Wrong command runtime");
        server=FMLCommonHandler.instance().getMinecraftServerInstance();world=server.worldServerForDimension(0);
        sender=new Sender(2);profile=profile();journal=journal();dirty=data()!=null&&data().isDirty();loaded=world.getChunkProvider().getLoadedChunkCount();
        Sender denied=new Sender(0);run(denied,"locate copper 128");check(!MineLocateCommand.running(denied),"Unprivileged copper lookup queued");
        check(denied.messages.toString().contains("permission"),"Permission error missing");
        for(String args:new String[]{"locate copper 0","locate copper nope","locate copper 32769"}){run(sender,args);check(!MineLocateCommand.running(sender),"Invalid lookup queued");}
        run(sender,"locate copper 8192");check(MineLocateCommand.running(sender),"Search did not queue");
        run(sender,"locate cancel");check(!MineLocateCommand.running(sender),"Cancel failed");
        for(String id:new String[]{"stockworks","stratabound"})run(sender,"preview 0 0 realisticdeposits:overworld_copper_"+id);
        start=System.currentTimeMillis();active=true;
    }
    @SubscribeEvent(priority=net.minecraftforge.fml.common.eventhandler.EventPriority.HIGHEST)
    public void beforeCommands(TickEvent.ServerTickEvent e){
        if(!active||e.phase!=TickEvent.Phase.END)return;
        phaseLoaded=world.getChunkProvider().getLoadedChunkCount();phaseProfile=profile();phaseJournal=journal();commandPhase=true;
    }
    @SubscribeEvent(priority=net.minecraftforge.fml.common.eventhandler.EventPriority.LOWEST) public void tick(TickEvent.ServerTickEvent e){
        if(!active||e.phase!=TickEvent.Phase.END)return;
        try{
            check(System.currentTimeMillis()-start<210000,"Copper command timeout");
            check(world.getChunkProvider().getLoadedChunkCount()==phaseLoaded,"Command phase loaded chunks");
            check(profile().equals(phaseProfile)&&journal().equals(phaseJournal),"Command phase changed profile/journal");commandPhase=false;
            if(MineLocateCommand.running(sender))return;
            if(step>0){
                String message=sender.messages.toString();check(!message.contains("failed")&&!message.contains("timed out")&&!message.contains("stopped"),message);
                check(message.contains("Nearest predicted deposit")||message.contains("No qualifying deposit candidate")||message.contains("No active world-captured"),"Missing lookup completion: "+message);
                row(queue[step-1],sender);
            }
            if(step<queue.length){run(sender,queue[step++]);return;}
            check(profile().equals(profile),"Command changed saved profile");check(journal().equals(journal),"Command changed mine journal");
            check((data()!=null&&data().isDirty())==dirty,"Command dirtied mine journal");
            report.addProperty("loaded_before",loaded);report.addProperty("loaded_after",world.getChunkProvider().getLoadedChunkCount());
            report.add("chunk_loads",chunkLoads);report.add("chunk_unloads",chunkUnloads);
            for(JsonElement load:chunkLoads)check(!load.getAsJsonObject().get("during_commands").getAsBoolean(),"Command loaded a chunk");
            report.addProperty("read_only",true);finish(null);
        }catch(Throwable error){finish(error);}
    }
    @SubscribeEvent public void chunkLoaded(net.minecraftforge.event.world.ChunkEvent.Load e){
        if(world!=null&&e.getWorld()==world){
            JsonObject row=new JsonObject();row.addProperty("x",e.getChunk().xPosition);row.addProperty("z",e.getChunk().zPosition);
            row.addProperty("during_commands",commandPhase);
            row.add("stack",new Gson().toJsonTree(Thread.currentThread().getStackTrace()));chunkLoads.add(row);
        }
    }
    @SubscribeEvent public void chunkUnloaded(net.minecraftforge.event.world.ChunkEvent.Unload e){
        if(world!=null&&e.getWorld()==world){JsonObject row=new JsonObject();row.addProperty("x",e.getChunk().xPosition);row.addProperty("z",e.getChunk().zPosition);chunkUnloads.add(row);}
    }
    void run(Sender target,String args){
        int count=world.getChunkProvider().getLoadedChunkCount();String p=profile(),j=journal();
        target.messages.clear();server.getCommandManager().executeCommand(target,"realisticdeposits "+args);row(args,target);
        check(world.getChunkProvider().getLoadedChunkCount()==count&&p.equals(profile())&&j.equals(journal()),"Immediate command wrote/loaded world state");
    }
    void row(String args,Sender target){JsonObject row=new JsonObject();row.addProperty("command",args);row.add("messages",new Gson().toJsonTree(target.messages));rows.add(row);System.out.println("COPPER_COMMAND "+args+" => "+target.messages);}
    void finish(Throwable error){
        active=false;report.add("commands",rows);report.addProperty("passed",error==null);if(error!=null){report.addProperty("error",error.toString());error.printStackTrace();}
        try(Writer out=new OutputStreamWriter(new FileOutputStream("copper-result.json"),StandardCharsets.UTF_8)){new GsonBuilder().setPrettyPrinting().create().toJson(report,out);}catch(IOException failure){throw new RuntimeException(failure);}
        if(error==null)System.out.println("COPPER_PROBE_PASS commands");server.initiateShutdown();
    }
    MineWorldData data(){return(MineWorldData)world.getPerWorldStorage().getOrLoadData(MineWorldData.class,MineWorldData.NAME);}
    String journal(){MineWorldData d=data();return d==null?"absent":d.writeToNBT(new NBTTagCompound()).toString();}
    String profile(){return OreSpawnApi.getActiveProfile(server).get().toJson().toString();}
    static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
    final class Sender implements ICommandSender{
        final int level;final List<String> messages=new ArrayList<>();Sender(int level){this.level=level;}
        public String getName(){return"copper-probe-"+level;}
        public ITextComponent getDisplayName(){return new TextComponentString(getName());}
        public void sendMessage(ITextComponent text){messages.add(text.getUnformattedText());}
        public boolean canUseCommand(int required,String name){return level>=required;}
        public BlockPos getPosition(){return world.getSpawnPoint();}
        public Vec3d getPositionVector(){return new Vec3d(getPosition());}
        public World getEntityWorld(){return world;}
        public Entity getCommandSenderEntity(){return null;}
        public boolean sendCommandFeedback(){return true;}
        public void setCommandStat(CommandResultStats.Type type,int value){}
        public MinecraftServer getServer(){return server;}
    }
}
