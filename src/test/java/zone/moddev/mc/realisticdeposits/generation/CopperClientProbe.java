package zone.moddev.mc.realisticdeposits.generation;

import com.google.gson.*;
import java.io.*;
import java.util.Properties;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import zone.moddev.mc.orespawn.api.OreSpawnApi;

/** Exact-jar disposable client save/reopen check. Never packaged into the product. */
@Mod(modid="copperclientprobe",name="Local Copper Client Checks",version="1",clientSideOnly=true,dependencies="required-after:realisticdeposits;required-after:basemetals")
public final class CopperClientProbe {
    private int phase,ticks;private volatile boolean ready;private volatile Throwable failure;
    private JsonObject captured,visit;
    @Mod.EventHandler public void initialize(FMLInitializationEvent event)throws IOException {
        if(!Boolean.getBoolean("rd.copper.client"))return;
        if(!new File("COPPER-CLIENT-DISPOSABLE").isFile())throw new AssertionError("Wrong client runtime");
        try(Reader input=new FileReader("client-visit.json")){visit=new JsonParser().parse(input).getAsJsonObject();}
        MinecraftForge.EVENT_BUS.register(this);
    }
    @SubscribeEvent public void tick(TickEvent.ClientTickEvent event)throws Exception {
        if(event.phase!=TickEvent.Phase.END)return;Minecraft mc=Minecraft.getMinecraft();
        if(++ticks>7200||failure!=null){
            if(failure!=null)failure.printStackTrace();try(Writer out=new FileWriter("copper-client-failure.txt")){out.write("phase="+phase+" failure="+failure);}mc.shutdown();return;
        }
        if((phase==0||phase==4)&&mc.currentScreen instanceof GuiMainMenu&&!mc.isIntegratedServerRunning()
                &&(mc.getIntegratedServer()==null||!mc.getIntegratedServer().getServerThread().isAlive())&&ticks>80){
            models(mc);mc.gameSettings.pauseOnLostFocus=false;mc.gameSettings.renderDistanceChunks=4;
            mc.launchIntegratedServer("copper-client-world","Copper Deposits - Local Test",new WorldSettings(3346071746553592696L,GameType.CREATIVE,true,false,WorldType.DEFAULT));
            phase=phase==0?1:5;ticks=0;ready=false;
        }else if((phase==1||phase==5)&&mc.player!=null){
            boolean reload=phase==5;phase++;ticks=0;
            mc.getIntegratedServer().addScheduledTask(()->{
                try{
                    EntityPlayerMP player=mc.getIntegratedServer().getPlayerList().getPlayerByUUID(mc.player.getUniqueID());WorldServer world=player.getServerWorld();
                    JsonObject profile=OreSpawnApi.getActiveProfile(mc.getIntegratedServer()).get().toJson();
                    long copper=profile.getAsJsonObject("ores").entrySet().stream().filter(e->e.getKey().contains("overworld_copper_")).count();check(copper==2,"Client copper profile missing");
                    if(reload){check(captured.equals(profile),"Client reload changed authoritative profile");ItemStack stack=player.inventory.getStackInSlot(0);check(stack!=null&&"Saved copper test stack".equals(stack.getDisplayName()),"Copper inventory did not reload");}
                    else{
                        captured=profile;Block ore=Block.REGISTRY.getObject(new ResourceLocation("basemetals:copper_ore"));ItemStack stack=new ItemStack(ore,32);stack.setStackDisplayName("Saved copper test stack");player.inventory.setInventorySlotContents(0,stack);
                        player.inventory.setInventorySlotContents(1,new ItemStack(Items.DIAMOND_PICKAXE));player.inventory.setInventorySlotContents(2,new ItemStack(net.minecraft.init.Blocks.TORCH,64));
                    }
                    String[] entrance=visit.get("entrance").getAsString().split(","),landing=visit.get("landing").getAsString().split(",");
                    int x=Integer.parseInt(entrance[0]),y=Integer.parseInt(entrance[1]),z=Integer.parseInt(entrance[2]);
                    float yaw=(float)Math.toDegrees(Math.atan2(x-Integer.parseInt(landing[0]),Integer.parseInt(landing[2])-z));
                    float pitch=18;
                    if(reload&&visit.has("ore_faces")&&visit.getAsJsonArray("ore_faces").size()>0){
                        JsonObject face=visit.getAsJsonArray("ore_faces").get(0).getAsJsonObject();String[] stand=face.get("stand").getAsString().split(","),ore=face.get("ore").getAsString().split(",");
                        x=Integer.parseInt(stand[0]);y=Integer.parseInt(stand[1]);z=Integer.parseInt(stand[2]);
                        double dx=Integer.parseInt(ore[0])-x,dz=Integer.parseInt(ore[2])-z;
                        yaw=(float)Math.toDegrees(Math.atan2(-dx,dz));pitch=(float)Math.toDegrees(Math.atan2(y+1.6-(Integer.parseInt(ore[1])+.5),Math.sqrt(dx*dx+dz*dz)));
                    }
                    player.setGameType(GameType.CREATIVE);player.capabilities.isFlying=false;player.sendPlayerAbilities();player.connection.setPlayerLocation(x+.5,y+.05,z+.5,yaw,pitch);
                    player.addPotionEffect(new net.minecraft.potion.PotionEffect(net.minecraft.init.MobEffects.NIGHT_VISION,24000,0,false,false));
                    world.setSpawnPoint(new BlockPos(x,y,z));world.setWorldTime(6000);world.getGameRules().setOrCreateGameRule("doDaylightCycle","false");world.getGameRules().setOrCreateGameRule("spawnRadius","0");ready=true;
                }catch(Throwable error){failure=error;}
            });
        }else if((phase==2||phase==6)&&ready&&mc.world!=null&&ticks>140){
            models(mc);ScreenShotHelper.saveScreenshot(new File("."),"copper-client-"+phase+".png",mc.displayWidth,mc.displayHeight,mc.getFramebuffer());mc.displayGuiScreen(new GuiIngameMenu());phase++;ticks=0;
        }else if((phase==3||phase==7)&&ticks>30){
            check(mc.currentScreen instanceof GuiIngameMenu,"Save menu missing");java.lang.reflect.Method quit=GuiIngameMenu.class.getDeclaredMethod("func_146284_a",GuiButton.class);quit.setAccessible(true);quit.invoke(mc.currentScreen,new GuiButton(1,0,0,"Save and Quit to Title"));phase=phase==3?4:8;ticks=0;
        }else if(phase==8&&mc.world==null&&!mc.isIntegratedServerRunning()&&(mc.getIntegratedServer()==null||!mc.getIntegratedServer().getServerThread().isAlive())&&ticks>30){
            Properties result=new Properties();result.setProperty("profile_reload","PASS exact");result.setProperty("inventory_reload","PASS");result.setProperty("copper_models","PASS block and item");
            try(OutputStream out=new FileOutputStream("copper-client-pass.properties")){result.store(out,"Local exact-jar copper client proof; not manual visual acceptance");}
            System.out.println("COPPER_CLIENT_PASS");MinecraftForge.EVENT_BUS.unregister(this);mc.shutdown();
        }
    }
    private void models(Minecraft mc){
        Block copper=Block.REGISTRY.getObject(new ResourceLocation("basemetals:copper_ore"));check(copper!=net.minecraft.init.Blocks.AIR,"Copper block missing");
        IBakedModel block=mc.getBlockRendererDispatcher().getBlockModelShapes().getModelForState(copper.getDefaultState());
        IBakedModel item=mc.getRenderItem().getItemModelMesher().getItemModel(new ItemStack(copper));
        check(block!=null&&item!=null&&!block.getParticleTexture().getIconName().contains("missingno")&&!item.getParticleTexture().getIconName().contains("missingno"),"Copper model/texture missing");
    }
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
