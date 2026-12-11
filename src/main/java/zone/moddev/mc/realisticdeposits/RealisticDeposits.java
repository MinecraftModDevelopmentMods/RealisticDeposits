package zone.moddev.mc.realisticdeposits;

import zone.moddev.mc.realisticdeposits.command.RealisticDepositsCommand;
import zone.moddev.mc.realisticdeposits.command.MineLocateCommand;
import zone.moddev.mc.realisticdeposits.config.RealisticDepositsRuntime;
import zone.moddev.mc.realisticdeposits.generation.StratiformSeamPattern;
import zone.moddev.mc.realisticdeposits.generation.CoalMeasuresPattern;
import zone.moddev.mc.realisticdeposits.generation.MineWorkingsGenerator;
import zone.moddev.mc.realisticdeposits.generation.DiamondPattern;
import zone.moddev.mc.realisticdeposits.generation.GoldPattern;
import zone.moddev.mc.realisticdeposits.generation.LapisPattern;
import zone.moddev.mc.realisticdeposits.generation.EmeraldPattern;
import zone.moddev.mc.realisticdeposits.content.ModContent;
import zone.moddev.mc.realisticdeposits.integration.OreSpawnIntegration;
import zone.moddev.mc.realisticdeposits.proxy.CommonProxy;

import zone.moddev.mc.orespawn.api.OrePatternType;

import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.SidedProxy;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import net.minecraftforge.fml.common.event.FMLServerAboutToStartEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.registry.GameRegistry;

/**
 * Forge entry point for Realistic Deposits.
 *
 * <p>Definitions are registered as deterministic custom OreSpawn patterns.
 * Each chunk renders only its own slice of every intersecting region-scale
 * deposit, so generation order cannot change the result.</p>
 */
@Mod(modid = RealisticDeposits.MOD_ID, name = RealisticDeposits.NAME,
		version = RealisticDeposits.VERSION, acceptedMinecraftVersions = "[1.10.2]",
        dependencies = "required-after:orespawn@[4.1.8.110021,5.0.0)",
		guiFactory = "zone.moddev.mc.realisticdeposits.client.RealisticDepositsGuiFactory")
public final class RealisticDeposits {
	public static final String MOD_ID = "realisticdeposits";
	public static final String NAME = "Realistic Deposits";
	public static final String VERSION = "0.10.0.110021";
	private static final OrePatternType COPPER_STOCKWORK = zone.moddev.mc.realisticdeposits.generation.CopperPattern.type()
			.setRegistryName(OreSpawnIntegration.COPPER_STOCKWORK_ID);
	private static final OrePatternType COPPER_STRATABOUND = zone.moddev.mc.realisticdeposits.generation.CopperPattern.type()
			.setRegistryName(OreSpawnIntegration.COPPER_STRATABOUND_ID);
	private static final OrePatternType STRATIFORM_SEAM = StratiformSeamPattern.type()
			.setRegistryName(OreSpawnIntegration.PATTERN_ID);
	private static final OrePatternType COAL_MEASURES = CoalMeasuresPattern.type()
			.setRegistryName(OreSpawnIntegration.COAL_PATTERN_ID);
	private static final OrePatternType DIAMOND_PIPE = DiamondPattern.type(false)
			.setRegistryName(OreSpawnIntegration.DIAMOND_PIPE_ID);
	private static final OrePatternType DIAMOND_PLACER = DiamondPattern.type(true)
			.setRegistryName(OreSpawnIntegration.DIAMOND_PLACER_ID);
	private static final OrePatternType GOLD_LODE = GoldPattern.type(false)
			.setRegistryName(OreSpawnIntegration.GOLD_LODE_ID);
	private static final OrePatternType GOLD_PLACER = GoldPattern.type(true)
			.setRegistryName(OreSpawnIntegration.GOLD_PLACER_ID);
	private static final OrePatternType LAPIS_LENS = LapisPattern.type()
			.setRegistryName(OreSpawnIntegration.LAPIS_LENS_ID);
	private static final OrePatternType EMERALD_POCKETS = EmeraldPattern.type()
			.setRegistryName(OreSpawnIntegration.EMERALD_POCKETS_ID);

	@SidedProxy(clientSide = "zone.moddev.mc.realisticdeposits.proxy.ClientProxy",
			serverSide = "zone.moddev.mc.realisticdeposits.proxy.CommonProxy")
	public static CommonProxy proxy;

	public RealisticDeposits() {
		MinecraftForge.EVENT_BUS.register(this);
		MinecraftForge.EVENT_BUS.register(MineWorkingsGenerator.INSTANCE);
		MinecraftForge.EVENT_BUS.register(MineLocateCommand.INSTANCE);
	}

	@SubscribeEvent
	public void registerPatterns(RegistryEvent.Register<OrePatternType> event) {
		event.getRegistry().register(STRATIFORM_SEAM);
		event.getRegistry().register(COAL_MEASURES);
		event.getRegistry().register(DIAMOND_PIPE);
		event.getRegistry().register(DIAMOND_PLACER);
		event.getRegistry().register(GOLD_LODE);
		event.getRegistry().register(GOLD_PLACER);
		event.getRegistry().register(LAPIS_LENS);
		event.getRegistry().register(EMERALD_POCKETS);
		event.getRegistry().register(COPPER_STOCKWORK);
		event.getRegistry().register(COPPER_STRATABOUND);
	}

	@Mod.EventHandler
	public void preInitialize(FMLPreInitializationEvent event) {
		ModContent.register();
		proxy.registerClientModels();
		RealisticDepositsRuntime.initialize(event.getModConfigurationDirectory());
		GameRegistry.registerWorldGenerator(MineWorkingsGenerator.INSTANCE, Integer.MAX_VALUE);
	}

	@Mod.EventHandler
	public void initialize(FMLInitializationEvent event) {
		if (!OreSpawnIntegration.enqueue(RealisticDepositsRuntime.state().definitions())) {
			throw new IllegalStateException("OreSpawn rejected the Realistic Deposits provider");
		}
		proxy.initializeClient();
	}

	@Mod.EventHandler
	public void serverAboutToStart(FMLServerAboutToStartEvent event) {
		MineLocateCommand.clear();
		CoalMeasuresPattern.newServerSession();
		DiamondPattern.newServerSession();
		GoldPattern.newServerSession();
		LapisPattern.newServerSession();
		EmeraldPattern.newServerSession();
		zone.moddev.mc.realisticdeposits.generation.CopperPattern.newServerSession();
	}

	@Mod.EventHandler
	public void serverStarting(FMLServerStartingEvent event) {
		event.registerServerCommand(new RealisticDepositsCommand());
	}

	@Mod.EventHandler
	public void serverStopped(net.minecraftforge.fml.common.event.FMLServerStoppedEvent event) {
		MineLocateCommand.clear();
	}
}
