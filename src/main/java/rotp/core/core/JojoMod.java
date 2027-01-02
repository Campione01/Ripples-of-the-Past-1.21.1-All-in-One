package rotp.core.core;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;

import rotp.core.JojoModConfig;
import rotp.core.config.StandUniquenessOldSettings;
import rotp.core.impl.stands.goldexperience.LifeformBudgetConfig;
import rotp.core.PacketsRegister;
import rotp.core.api.control.LivingSwingDurationModifiers;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.history.HistoryPreservation;
import rotp.core.api.power.NativeGifts;
import rotp.core.command.argument.ModCommandArguments;
import rotp.core.init.ModArmorMaterials;
import rotp.core.init.ModBlockEntities;
import rotp.core.init.ModBlocks;
import rotp.core.init.ModContainers;
import rotp.core.init.ModCriteriaTriggers;
import rotp.core.init.ModCustomStats;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModEntityAttributes;
import rotp.core.init.ModEntityCustomEffects;
import rotp.core.init.ModEntityDataSerializers;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModFluids;
import rotp.core.init.ModGamerules;
import rotp.core.init.ModItemDataComponents;
import rotp.core.init.ModItems;
import rotp.core.init.ModLootModifiers;
import rotp.core.init.ModMapDecorationTypes;
import rotp.core.init.ModParticles;
import rotp.core.init.ModPotions;
import rotp.core.init.ModRecipeSerializers;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.ModSpecialActions;
import rotp.core.init.ModStructures;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.CoreWeaknesses;
import rotp.core.mechanics.TempleMapTradeHandler;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.impl.stands.goldexperience.GETransformationEntity;
import rotp.core.impl.stands.goldexperience.GoldExperienceOrders;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.history.HistorySettings;
import rotp.core.subsystems.timestop.TimeStopWorldEffects;
import com.mojang.logging.LogUtils;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// TODO (!) reorganize the packages after merging the two branches (+ don't forget to update the readme)
// XXX allow PowerType to override controls/HUD rendering
@Mod(JojoMod.MOD_ID)
public class JojoMod {
	public static final String MOD_ID = "jojo_ripples";
	@Deprecated
	public static final Logger LOGGER = LogUtils.getLogger();

	public JojoMod(IEventBus modEventBus, ModContainer modContainer) {
		String implementationVersion = JojoMod.class.getPackage()
				.getImplementationVersion();
		LOGGER.info("ROTP build identity: modVersion={}, artifact={}",
				modContainer.getModInfo().getVersion(),
				implementationVersion != null
						? implementationVersion
						: "development");
		modEventBus.register(this);
		// before any other LOWEST listener of ours: within a priority the bus goes by the order of registration
		NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingDeathEvent.class, EventHandler::settleDeath);
		TimeStopWorldEffects.register();
		CoreWeaknesses.register();
		// before an add-on's: they scale the duration this answers with
		LivingSwingDurationModifiers.register(resLoc("native_haste"), NativeGifts::swingDuration);
		// a possession is a live link to its target: a rewind neither puts it back nor takes it from the player
		HistoryPreservation.keepPlayerAttachments(resLoc("possession").toString());
		StandUniquenessOldSettings.migrate(FMLPaths.CONFIGDIR.get());
		modContainer.registerConfig(ModConfig.Type.COMMON, JojoModConfig.COMMON_SPEC);
		modContainer.registerConfig(ModConfig.Type.SERVER, rotp.core.api.interplay.InterplayConfig.SPEC, "jojo-ripples-interplay.toml");
		modContainer.registerConfig(ModConfig.Type.COMMON, LifeformBudgetConfig.SPEC, LifeformBudgetConfig.FILE_NAME);
		modContainer.registerConfig(ModConfig.Type.COMMON, HistorySettings.SPEC, HistorySettings.FILE_NAME);
		modEventBus.addListener(JojoModConfig::onConfigReloading);

		ModBlocks.BLOCKS.register(modEventBus);
		ModFluids.FLUIDS.register(modEventBus);
		ModFluids.FLUID_TYPES.register(modEventBus);
		ModArmorMaterials.ARMOR_MATERIALS.register(modEventBus);
		ModItems.ITEMS.register(modEventBus);
		ModItems.CREATIVE_MODE_TABS.register(modEventBus);
		ModEntityTypes.ENTITY_TYPES.register(modEventBus);
		ModDataAttachmentTypes.ATTACHMENT_TYPES.register(modEventBus);
		ModCommandArguments.ARGUMENT_TYPES.register(modEventBus);
		ModSoundEvents.SOUNDS.register(modEventBus);
		ModRecipeSerializers.RECIPE_SERIALIZERS.register(modEventBus);
		ModParticles.PARTICLES.register(modEventBus);
		ModItemDataComponents.DATA_COMPONENT_TYPES.register(modEventBus);
		ModMapDecorationTypes.MAP_DECORATION_TYPES.register(modEventBus);
		ModEntityAttributes.ATTRIBUTES.register(modEventBus);
		ModEntityDataSerializers.SERIALIZERS.register(modEventBus);
		ModStatusEffects.STATUS_EFFECTS.register(modEventBus);
		ModPotions.POTIONS.register(modEventBus);
		ModLootModifiers.register(modEventBus);
		ModBlockEntities.BLOCK_ENTITY_TYPES.register(modEventBus);
		ModContainers.CONTAINERS.register(modEventBus);
		ModCriteriaTriggers.TRIGGER_TYPES.register(modEventBus);
		modEventBus.addListener(ModCustomStats::registerCustomStats);
		ModStructures.register(modEventBus);

		ModStandAbilities.ABILITY_TYPES.register(modEventBus);
		ModEntityCustomEffects.CUSTOM_EFFECTS.register(modEventBus);
		ModPlayerPowers.PLAYER_POWERS.register(modEventBus);
		ModHamonSkills.HAMON_SKILLS.register(modEventBus);
		ModHamonSkills.HAMON_CHARACTER_TECHNIQUES.register(modEventBus);
		ModStands.DEFAULT_STANDS.register(modEventBus);
		ModSpecialActions.ACTIONS.register(modEventBus);
		CoreOrders.ORDERS.register(modEventBus);
		GoldExperienceOrders.ORDERS.register(modEventBus);
	}
	
	public static ResourceLocation resLoc(String path) {
		return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
	}
	
	@SubscribeEvent
	private void commonSetup(FMLCommonSetupEvent event) {
		checkStandControlPolicies();
		GETransformationEntity.nameShownItems();
		event.enqueueWork(() -> {
			ModGamerules.load();
			TempleMapTradeHandler
					.registerContextualTrades();
		});
	}
	
	/**
	 * Checks the control policy of every registered Stand (core and add-ons) as the load ends, see
	 * {@link #checkStandControlPolicies(Iterable, boolean)}.
	 */
	public static void checkStandControlPolicies() {
		checkStandControlPolicies(JojoRegistries.DEFAULT_STANDS_REG, standControlPolicyProblemsStopTheLoad());
	}

	/**
	 * Whether a Stand whose control policy lacks a field stops the load: in a development environment and on a game test
	 * server, where our modules' game test servers and the boot check see it. In a player's game one faulty add-on must
	 * not keep the game from starting.
	 */
	public static boolean standControlPolicyProblemsStopTheLoad() {
		return !FMLEnvironment.production || Boolean.getBoolean("neoforge.gameTestServer")
				|| Boolean.getBoolean("neoforge.enableGameTest");
	}

	/**
	 * A Stand whose control policy lacks a field (or breaks its type's rules), named with the field. With stopTheLoad
	 * each is logged and one IllegalStateException lists them all; otherwise each is logged once, with the core's
	 * defaults its Stand then uses in play (StandType#reportStandControlPolicyProblem), and the load goes on.
	 * @return the problems found
	 */
	public static List<String> checkStandControlPolicies(Iterable<? extends StandType> stands, boolean stopTheLoad) {
		List<String> problems = new ArrayList<>();
		for (StandType stand : stands) {
			String problem = stand.standControlPolicyProblem();
			if (problem != null) {
				problems.add(problem);
				if (!stopTheLoad) {
					stand.reportStandControlPolicyProblem();
				}
			}
		}
		if (stopTheLoad && !problems.isEmpty()) {
			problems.forEach(LOGGER::error);
			throw new IllegalStateException(problems.size() + " registered Stand(s) with an incomplete control policy: "
					+ String.join("; ", problems));
		}
		return problems;
	}
	
	@SubscribeEvent
	private void registerNetwork(RegisterPayloadHandlersEvent event) {
		PacketsRegister.register(event);
	}
	
	public static Logger getLogger() {
		return LOGGER;
	}
	
	
	@Deprecated
	public static boolean disableDevStuff() {
		return FMLLoader.isProduction();
	}

}
