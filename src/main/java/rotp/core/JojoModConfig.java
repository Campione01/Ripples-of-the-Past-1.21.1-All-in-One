package rotp.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.apache.commons.lang3.tuple.Pair;

import rotp.core.api.loot.LootChanceSettings;
import rotp.core.api.stand.StandStatRank;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.api.temporal.TemporalSuspension;
import rotp.core.api.world.StructureSpreadSettings;
import rotp.core.subsystems.timestop.TimeStopVehicles;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.impl.stands.goldexperience.LifeformBudgetConfig;
import rotp.core.impl.stands.goldexperience.LifeformExceptionChoices;
import rotp.core.impl.stands.goldexperience.returneffect.LifeformReturnConfig;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.mechanics.resolve.ResolveCounter;
import rotp.core.network.NetworkPayloadValidation;
import rotp.core.network.s2c.CommonConfigPacket;
import rotp.core.network.s2c.ResetSyncedCommonConfigPacket;
import rotp.core.powersystem.standpower.AbilityFatigueOverrides;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.subsystems.creature.LifeClassification;

import javax.annotation.Nullable;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

public class JojoModConfig {
	public static final ModConfigSpec COMMON_SPEC;
	private static final Common COMMON_FROM_FILE;
	private static final Common COMMON_SYNCED_TO_CLIENT;
	public enum TimeStopMovementMode { NO_GRAVITY, VANILLA_TRAVEL, LEGACY_SPRINT_FLOAT }
	public enum FrozenEntityContact { NO_SOFT_PUSHBACK, VANILLA }

	public static final String BODY_MODE_STANDARD = "standard";
	public static final String BODY_MODE_PHASING = "phasing";
	// the values of R770 test builds; a file that still has them reads as the mode they meant
	public static final String LEGACY_BODY_MODE_1_16 = "1.16";
	public static final String LEGACY_BODY_MODE_MANGA = "manga";
	// the owner, 2026-11-06: "都固定1.5秒，並且可以由玩家在設定裡更改，最短不能低於0.5秒"
	public static final double TIME_STOP_CHARGE_SECONDS_DEFAULT = 1.5D;
	public static final double TIME_STOP_CHARGE_SECONDS_MIN = 0.5D;
	public static final double TIME_STOP_CHARGE_SECONDS_MAX = 5.0D;
	public static final int STAND_OXYGEN_TANK_TICKS_DEFAULT = 300;
	public static final double TIME_STOP_WINDUP_PUSH_DEFAULT = 0.6D;
	private static final int DEFAULT_MAX_TIME_STOP_SUSPENSIONS = 2;
	private static final int MAX_TIME_STOP_SUSPENSIONS = 64;
	private static final int DEFAULT_TIME_STOP_OPENER_TICKS = 35;
	private static final List<Double> DEFAULT_TIME_STOP_HOLD_WINDOW_SECONDS = List.of(5.0D, 3.0D);
	private static final List<Double> DEFAULT_TIME_STOP_EXTRA_COOLDOWN_SECONDS = List.of(1.5D, 1.5D);

	static {
		Pair<Common, ModConfigSpec> specPair = new ModConfigSpec.Builder().configure(Common::new);
		COMMON_FROM_FILE = specPair.getLeft();
		COMMON_SPEC = specPair.getRight();
		COMMON_SYNCED_TO_CLIENT = Common.syncedDefaults();
	}

	public static Common getCommonConfigInstance(boolean isClientSide) {
		return isClientSide ? COMMON_SYNCED_TO_CLIENT : COMMON_FROM_FILE;
	}

	public static double timeStopChargeSecondsInRange(double seconds) {
		return Double.isNaN(seconds) ? TIME_STOP_CHARGE_SECONDS_DEFAULT
				: Mth.clamp(seconds, TIME_STOP_CHARGE_SECONDS_MIN, TIME_STOP_CHARGE_SECONDS_MAX);
	}

	public static float getResolveLevelMax(boolean isClientSide, int level) {
		List<? extends Double> values = getCommonConfigInstance(isClientSide).resolveLvlPoints.get();
		if (values.isEmpty()) {
			return ResolveCounter.DEFAULT_MAX_RESOLVE_VALUES[0];
		}
		int index = Mth.clamp(level, 0, values.size() - 1);
		return values.get(index).floatValue();
	}

	public static void syncWithClient(ServerPlayer player) {
		PacketDistributor.sendToPlayer(player, new CommonConfigPacket(new Common.SyncedValues(COMMON_FROM_FILE)));
	}

	/** The common config file edited while a server runs: the players' synced copies follow without a relog. */
	public static void onConfigReloading(ModConfigEvent.Reloading event) {
		if (event.getConfig().getSpec() != COMMON_SPEC && event.getConfig().getSpec() != LifeformBudgetConfig.SPEC) {
			return;
		}
		LifeClassification.invalidate();
		MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
		if (server != null) {
			server.execute(() -> syncWithClients(server));
		}
	}

	public static void syncWithClients(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			syncWithClient(player);
			if (player.hasData(ModDataAttachmentTypes.GE_LIFEFORM_STATE)) {
				GoldExperienceLifeformState.get(player).syncToPlayer(player);
			}
		}
	}

	public static void resetClientSyncedConfig(ServerPlayer player) {
		PacketDistributor.sendToPlayer(player, new ResetSyncedCommonConfigPacket());
	}

	public static void applySyncedConfig(Common.SyncedValues values) {
		COMMON_SYNCED_TO_CLIENT.apply(values);
	}

	public static void resetSyncedConfig() {
		COMMON_SYNCED_TO_CLIENT.resetSyncedValues();
	}

	/** The same ordered definitions drive the file, packet and client defaults. */
	public static final class BodyScale {
		private final List<ConfigValue<Boolean>> flags = new ArrayList<>();
		private final List<ConfigValue<Double>> numbers = new ArrayList<>();
		private final List<ConfigValue<StandStatRank>> ranks = new ArrayList<>();
		public final ConfigValue<Boolean> enableBodyScale;
		public final ConfigValue<Boolean> scaleBodyBaseAttributes;
		public final ConfigValue<Boolean> scaleIncomingDamage;
		public final ConfigValue<Boolean> enlargementSymmetricDamageTaken;
		public final ConfigValue<Boolean> scaleNonStandPowers;
		public final ConfigValue<Boolean> scaleNonStandSkillDamage;
		public final ConfigValue<Boolean> speciesScalesStandSize;
		public final ConfigValue<Boolean> speciesScalesStandStats;
		public final ConfigValue<Double> largeSpeciesThreshold;
		public final ConfigValue<Double> vanillaBabyStatScale;
		public final ConfigValue<Double> vanillaBabyVisualScale;
		public final ConfigValue<Double> statShrinkFloor;
		public final ConfigValue<Double> incomingDamageMaxMultiplier;
		public final ConfigValue<Double> growthSoftCap;
		public final ConfigValue<Double> growthSoftOverflow;
		public final ConfigValue<Double> attackSpeedFloor;
		public final ConfigValue<Boolean> smallBodyBlockBreaking;
		public final ConfigValue<StandStatRank> smallBodyFullBlockRank;
		public final ConfigValue<StandStatRank> smallBodyHalfBlockRank;
		public final ConfigValue<StandStatRank> smallBodyDecorationRank;
		public final ConfigValue<Double> smallBodyHumanBaselinePower;
		public final ConfigValue<Double> smallBodyHumanBaselineSpeed;
		public final ConfigValue<Double> smallBodyBreakSpeedA;
		public final ConfigValue<Double> smallBodyBreakSpeedB;
		public final ConfigValue<Double> smallBodyBreakSpeedC;
		public final ConfigValue<Double> smallBodyBreakSpeedD;
		public final ConfigValue<Double> smallBodyBreakSpeedE;
		public final ConfigValue<Double> momentumDamageMaxMultiplier;
		public final ConfigValue<Double> meleeImpulse;
		public final ConfigValue<Double> standScaleMin;
		public final ConfigValue<Double> standScaleMax;
		public final ConfigValue<Double> reachAndMoveScaleMin;
		public final ConfigValue<Double> reachAndMoveScaleMax;
		public final ConfigValue<Double> reachAndMoveExponent;
		public final ConfigValue<Double> projectileScaleMin;
		public final ConfigValue<Double> projectileScaleMax;
		public final ConfigValue<Double> projectileExponent;
		public final ConfigValue<Double> fxScaleMin;
		public final ConfigValue<Double> fxScaleMax;
		public final ConfigValue<Double> rangeScaleMin;
		public final ConfigValue<Double> rangeScaleMax;
		public final ConfigValue<Double> rangeExponent;
		public final ConfigValue<Double> standSpeedScaleMin;
		public final ConfigValue<Double> standSpeedScaleMax;
		public final ConfigValue<Double> standSpeedExponent;
		public final ConfigValue<Double> giantClearance;
		public final ConfigValue<Double> approachDistanceMin;
		public final ConfigValue<Double> approachDistanceMax;
		public final ConfigValue<Double> mobTargetScaleMin;
		public final ConfigValue<Double> mobTargetScaleMax;
		public final ConfigValue<Double> comboScaleMin;
		public final ConfigValue<Double> comboScaleMax;
		public final ConfigValue<List<? extends String>> bodyScaleExemptStands;
		public final ConfigValue<List<? extends Number>> maidMarriageStageStatScales;
		public final ConfigValue<List<? extends Number>> maidMarriageStageVisualScales;

		private BodyScale(@Nullable ModConfigSpec.Builder builder) {
			if (builder != null) builder.translation("jojo.config.standBodyScale").push("standBodyScale");
			enableBodyScale = flag(builder, "enableBodyScale", true);
			scaleBodyBaseAttributes = flag(builder, "scaleBodyBaseAttributes", true);
			scaleIncomingDamage = flag(builder, "scaleIncomingDamage", true);
			enlargementSymmetricDamageTaken = flag(builder, "enlargementSymmetricDamageTaken", false);
			scaleNonStandPowers = flag(builder, "scaleNonStandPowers", true);
			scaleNonStandSkillDamage = flag(builder, "scaleNonStandSkillDamage", true);
			speciesScalesStandSize = flag(builder, "speciesScalesStandSize", true);
			speciesScalesStandStats = flag(builder, "speciesScalesStandStats", false);
			largeSpeciesThreshold = number(builder, "largeSpeciesThreshold", 1.5D, 1.1D, 4D);
			vanillaBabyStatScale = number(builder, "vanillaBabyStatScale", 0.35D, 0.2D, 1D);
			vanillaBabyVisualScale = number(builder, "vanillaBabyVisualScale", 0.5D, 0.0625D, 1D);
			statShrinkFloor = number(builder, "statShrinkFloor", 0.2D, 0.05D, 1D);
			incomingDamageMaxMultiplier = number(builder, "incomingDamageMaxMultiplier", 5D, 1D, 20D);
			growthSoftCap = number(builder, "growthSoftCap", 1.6D, 1D, 4D);
			growthSoftOverflow = number(builder, "growthSoftOverflow", 0.4D, 0D, 2D);
			attackSpeedFloor = number(builder, "attackSpeedFloor", 0.5D, 0.05D, 1D);
			smallBodyBlockBreaking = flag(builder, "smallBodyBlockBreaking", true);
			smallBodyFullBlockRank = rank(builder, "smallBodyFullBlockRank", StandStatRank.B);
			smallBodyHalfBlockRank = rank(builder, "smallBodyHalfBlockRank", StandStatRank.C);
			smallBodyDecorationRank = rank(builder, "smallBodyDecorationRank", StandStatRank.D);
			smallBodyHumanBaselinePower = number(builder, "smallBodyHumanBaselinePower", 11D, 0D, 1024D);
			smallBodyHumanBaselineSpeed = number(builder, "smallBodyHumanBaselineSpeed", 11D, 0D, 1024D);
			smallBodyBreakSpeedA = number(builder, "smallBodyBreakSpeedA", 1D, Double.MIN_NORMAL, Double.MAX_VALUE);
			smallBodyBreakSpeedB = number(builder, "smallBodyBreakSpeedB", 0.8D, Double.MIN_NORMAL, Double.MAX_VALUE);
			smallBodyBreakSpeedC = number(builder, "smallBodyBreakSpeedC", 0.6D, Double.MIN_NORMAL, Double.MAX_VALUE);
			smallBodyBreakSpeedD = number(builder, "smallBodyBreakSpeedD", 0.4D, Double.MIN_NORMAL, Double.MAX_VALUE);
			smallBodyBreakSpeedE = number(builder, "smallBodyBreakSpeedE", 0.2D, Double.MIN_NORMAL, Double.MAX_VALUE);
			momentumDamageMaxMultiplier = number(builder, "momentumDamageMaxMultiplier", 2D, 1D, 6D);
			meleeImpulse = number(builder, "meleeImpulse", 0.4D, 0D, 1D);
			standScaleMin = number(builder, "standScaleMin", 0.15D, 0.0625D, 1D);
			standScaleMax = number(builder, "standScaleMax", 4D, 1D, 16D);
			reachAndMoveScaleMin = number(builder, "reachAndMoveScaleMin", 0.3D, 0.15D, 1D);
			reachAndMoveScaleMax = number(builder, "reachAndMoveScaleMax", 2.5D, 1D, 4D);
			reachAndMoveExponent = number(builder, "reachAndMoveExponent", 0.75D, 0D, 1D);
			projectileScaleMin = number(builder, "projectileScaleMin", 0.25D, 0.0625D, 1D);
			projectileScaleMax = number(builder, "projectileScaleMax", 2.5D, 1D, 4D);
			projectileExponent = number(builder, "projectileExponent", 0.75D, 0D, 1D);
			fxScaleMin = number(builder, "fxScaleMin", 0.25D, 0.0625D, 1D);
			fxScaleMax = number(builder, "fxScaleMax", 2.5D, 1D, 4D);
			rangeScaleMin = number(builder, "rangeScaleMin", 0.35D, 0.0625D, 1D);
			rangeScaleMax = number(builder, "rangeScaleMax", 2D, 1D, 4D);
			rangeExponent = number(builder, "rangeExponent", 0.5D, 0D, 1D);
			standSpeedScaleMin = number(builder, "standSpeedScaleMin", 0.5D, 0.0625D, 1D);
			standSpeedScaleMax = number(builder, "standSpeedScaleMax", 1.5D, 1D, 4D);
			standSpeedExponent = number(builder, "standSpeedExponent", 0.35D, 0D, 1D);
			giantClearance = number(builder, "giantClearance", 0.15D, 0D, 2D);
			approachDistanceMin = number(builder, "approachDistanceMin", 0.65D, 0D, 1D);
			approachDistanceMax = number(builder, "approachDistanceMax", 5D, 1D, 16D);
			mobTargetScaleMin = number(builder, "mobTargetScaleMin", 0.5D, 0.0625D, 1D);
			mobTargetScaleMax = number(builder, "mobTargetScaleMax", 1.5D, 1D, 4D);
			comboScaleMin = number(builder, "comboScaleMin", 0.35D, 0.0625D, 1D);
			comboScaleMax = number(builder, "comboScaleMax", 2D, 1D, 4D);
			maidMarriageStageStatScales = stages(builder, "maidMarriageStageStatScales", List.of(0.25D, 0.40D, 0.65D), 0.20D);
			maidMarriageStageVisualScales = stages(builder, "maidMarriageStageVisualScales", List.of(0.56D, 0.72D, 0.86D), 0.0625D);
			if (builder != null) {
				var ids = builder.translation("jojo.config.bodyScaleExemptStands")
						.defineListAllowEmpty("bodyScaleExemptStands", List.<String>of(),
								() -> JojoMod.MOD_ID + ":star_platinum", JojoModConfig::isStandIdString);
				rotp.core.config.editor.ConfigChoices.register(ids, rotp.core.config.editor.ConfigChoices.stands());
				bodyScaleExemptStands = ConfigValue.fromSpec(ids, List.of());
				builder.pop();
			}
			else {
				bodyScaleExemptStands = ConfigValue.synced(List.of());
			}
		}

		private ConfigValue<Boolean> flag(ModConfigSpec.Builder builder, String key, boolean value) {
			var field = builder == null ? ConfigValue.synced(value)
					: ConfigValue.fromSpec(builder.translation("jojo.config." + key).define(key, value), value);
			flags.add(field);
			return field;
		}

		private ConfigValue<Double> number(ModConfigSpec.Builder builder, String key, double value, double min, double max) {
			var field = builder == null ? ConfigValue.synced(value)
					: ConfigValue.fromSpec(builder.translation("jojo.config." + key).defineInRange(key, value, min, max), value);
			numbers.add(field);
			return field;
		}

		private ConfigValue<StandStatRank> rank(ModConfigSpec.Builder builder, String key, StandStatRank value) {
			var field = builder == null ? ConfigValue.synced(value)
					: ConfigValue.fromSpec(builder.translation("jojo.config." + key).defineEnum(key, value), value);
			ranks.add(field);
			return field;
		}

		public double breakSpeed(int rank) {
			return switch (rank) {
				case 5 -> smallBodyBreakSpeedA.get();
				case 4 -> smallBodyBreakSpeedB.get();
				case 3 -> smallBodyBreakSpeedC.get();
				case 2 -> smallBodyBreakSpeedD.get();
				default -> smallBodyBreakSpeedE.get();
			};
		}

		private static ConfigValue<List<? extends Number>> stages(ModConfigSpec.Builder builder, String key,
				List<? extends Number> defaults, double min) {
			if (builder == null) return ConfigValue.synced(defaults);
			return ConfigValue.fromSpec(builder.translation("jojo.config." + key)
					.<Number>defineList(key, defaults, () -> 1.0D, value -> value instanceof Number stage
							&& stage.doubleValue() >= min && stage.doubleValue() <= 1), defaults);
		}

		public float stage(ConfigValue<List<? extends Number>> field, int index) {
			var scales = field.get();
			return (index < scales.size() ? scales : field.defaultValue).get(index).floatValue();
		}

		private BodyScale copy() {
			BodyScale copy = new BodyScale(null);
			for (int i = 0; i < flags.size(); i++) copy.flags.get(i).set(flags.get(i).get());
			for (int i = 0; i < numbers.size(); i++) copy.numbers.get(i).set(numbers.get(i).get());
			for (int i = 0; i < ranks.size(); i++) copy.ranks.get(i).set(ranks.get(i).get());
			copy.maidMarriageStageStatScales.set(List.copyOf(maidMarriageStageStatScales.get()));
			copy.maidMarriageStageVisualScales.set(List.copyOf(maidMarriageStageVisualScales.get()));
			copy.bodyScaleExemptStands.set(List.copyOf(bodyScaleExemptStands.get()));
			return copy;
		}

		private void write(RegistryFriendlyByteBuf buf) {
			for (var field : flags) buf.writeBoolean(field.get());
			for (var field : numbers) buf.writeDouble(field.get());
			for (var field : ranks) buf.writeEnum(field.get());
			for (int i = 0; i < 3; i++) {
				buf.writeFloat(stage(maidMarriageStageStatScales, i));
				buf.writeFloat(stage(maidMarriageStageVisualScales, i));
			}
			var ids = bodyScaleExemptStands.get();
			NetworkPayloadValidation.requireOutboundCollectionSize(ids.size(), Common.SyncedValues.MAX_SYNCED_STAND_IDS,
					"scale-exempt Stand");
			buf.writeVarInt(ids.size());
			for (String id : ids) buf.writeUtf(id, Common.SyncedValues.MAX_STAND_ID_LENGTH);
		}

		private static BodyScale read(RegistryFriendlyByteBuf buf) {
			BodyScale result = new BodyScale(null);
			for (var field : result.flags) field.set(buf.readBoolean());
			for (var field : result.numbers) field.set(buf.readDouble());
			for (var field : result.ranks) field.set(buf.readEnum(StandStatRank.class));
			List<Float> stats = new ArrayList<>(), visuals = new ArrayList<>();
			for (int i = 0; i < 3; i++) {
				stats.add(buf.readFloat());
				visuals.add(buf.readFloat());
			}
			result.maidMarriageStageStatScales.set(List.copyOf(stats));
			result.maidMarriageStageVisualScales.set(List.copyOf(visuals));
			int count = NetworkPayloadValidation.requireCollectionSize(buf.readVarInt(),
					Common.SyncedValues.MAX_SYNCED_STAND_IDS, "scale-exempt Stand");
			List<String> ids = new ArrayList<>(count);
			for (int i = 0; i < count; i++) ids.add(buf.readUtf(Common.SyncedValues.MAX_STAND_ID_LENGTH));
			result.bodyScaleExemptStands.set(List.copyOf(ids));
			return result;
		}
	}

	/** How rare a structure is, in chunks. The structure set of the same name takes both when a world is opened. */
	public static final class StructureSpread {
		public final ConfigValue<Integer> spacing;
		public final ConfigValue<Integer> separation;

		private StructureSpread(ModConfigSpec.Builder builder, String structureSet, String name, int spacing, int separation) {
			ModConfigSpec.IntValue spacingValue = builder
					.comment("At most one per area of this many chunks a side; larger is rarer.",
							"Counts for new chunks once the world is reopened.")
					.translation("jojo.config." + name + "SpacingChunks").worldRestart()
					.defineInRange(name + "SpacingChunks", spacing, 1, StructureSpreadSettings.MAX_SPACING);
			ModConfigSpec.IntValue separationValue = builder
					.comment("Minimum distance between two, in chunks. At most the spacing minus 1 is used.")
					.translation("jojo.config." + name + "SeparationChunks").worldRestart()
					.defineInRange(name + "SeparationChunks", separation, 0, StructureSpreadSettings.MAX_SPACING - 1);
			this.spacing = ConfigValue.fromSpec(spacingValue, spacing);
			this.separation = ConfigValue.fromSpec(separationValue, separation);
			StructureSpreadSettings.register(ResourceLocation.fromNamespaceAndPath(JojoMod.MOD_ID, structureSet),
					spacingValue, separationValue);
		}

		private StructureSpread(int spacing, int separation) {
			this.spacing = ConfigValue.synced(spacing);
			this.separation = ConfigValue.synced(separation);
		}
	}

	public static boolean isBodyScaleExemptStand(ResourceLocation id) {
		MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
		var config = getCommonConfigInstance(server == null || !server.isSameThread()).standBodyScale;
		for (String entry : config.bodyScaleExemptStands.get()) {
			if (id.equals(normalizeStandId(entry))) return true;
		}
		return false;
	}

	public static class Common {
		public BodyScale standBodyScale;
		public final ConfigValue<Boolean> keepStandOnDeath;
		public final ConfigValue<Boolean> keepVampirismOnDeath;
		public final ConfigValue<Boolean> keepHamonOnDeath;
		public final ConfigValue<Boolean> dropStandDisc;
		public final ConfigValue<Boolean> playersCanEjectStandDisc;
		public final ConfigValue<Boolean> hamonTempleSpawn;
		public final StructureSpread hamonTempleSpread;
		public final ConfigValue<Boolean> meteoriteSpawn;
		public final StructureSpread meteoriteSpread;
		public final ConfigValue<Boolean> pillarManTempleSpawn;
		public final StructureSpread pillarManTempleSpread;
		public final ConfigValue<Double> suspiciousBlockFirstArrowChance;
		public final ConfigValue<Double> suspiciousBlockArrowChance;
		public final ConfigValue<Double> suspiciousBlockBeetleArrowChance;
		public final ConfigValue<Double> desertPyramidBeetleArrowChance;
		public final ConfigValue<Double> jungleTempleStoneMaskChance;
		public final ConfigValue<Double> redstoneOreAjaStoneChance;
		public final ConfigValue<Double> redstoneOreSuperAjaChance;
		public final ConfigValue<Double> weaponsmithTommyGunChance;
		public final ConfigValue<Double> fishingRedCoffinChance;
		public final ConfigValue<Boolean> skipStandProgression;
		public final ConfigValue<List<? extends Double>> resolveLvlPoints;
		public final ConfigValue<Double> standExpMultiplier;
		public final ConfigValue<Integer> timeStopChunkRange;
		public final ConfigValue<TimeStopMovementMode> ownerMovementMode;
		public final ConfigValue<TimeStopVehicles.Mode> ownerVehicleMode;
		public final ConfigValue<FrozenEntityContact> frozenEntityContact;
		public final ConfigValue<Double> timeStopDamageMultiplier;
		public final ConfigValue<Double> timeStopChargeSeconds;
		// server-side only
		public final ConfigValue<Double> timeStopWindupPush;
		public final ConfigValue<Boolean> frozenPlayersCanSee;
		public final ConfigValue<Integer> maxSuspensions;
		public final ConfigValue<Integer> tempCancelOpenerTicks;
		public final ConfigValue<List<? extends Number>> holdWindowSeconds;
		public final ConfigValue<List<? extends Number>> extraCooldownSeconds;
		public final ConfigValue<Double> standDamageMultiplier;
		public final ConfigValue<Double> standResistanceMultiplier;
		public final ConfigValue<String> standBodyThroughWalls;
		public final ConfigValue<Integer> standOxygenTankTicks;
		public final ConfigValue<Boolean> strictMeleeStandDistance;
		public final ConfigValue<Boolean> limitMeleeStandReach;
		// server-side only
		public final ConfigValue<Boolean> puppetOnPlayers;
		public final ConfigValue<Double> hamonPointsMultiplier;
		public final ConfigValue<Double> breathingTrainingMultiplier;
		public final ConfigValue<Boolean> breathingTrainingDeterioration;
		public final ConfigValue<Integer> breathingHamonStatGap;
		public final ConfigValue<Boolean> hamonEnergyTicksDown;
		public final ConfigValue<Double> hamonDamageMultiplier;
		public final ConfigValue<Boolean> mixHamonTechniques;
		public final ConfigValue<List<? extends Integer>> techniqueSkillRequirements;
		public final ConfigValue<Boolean> spawnCocoJumboTurtle;
		public final ConfigValue<Double> cocoJumboTurtleChance;
		public final ConfigValue<List<? extends String>> goldExperienceLifeformExceptions;
		public final ConfigValue<List<? extends String>> lifeClassifierExceptions;
		@Nullable
		public final LifeformReturnConfig lifeformReturn;
		public final ConfigValue<List<? extends Double>> maxBloodMultiplier;
		public final ConfigValue<List<? extends Double>> bloodDrainMultiplier;
		public final ConfigValue<List<? extends Double>> bloodTickDown;
		public final ConfigValue<List<? extends Double>> bloodHealCost;
		public final ConfigValue<Boolean> vampiresAggroMobs;
		public final ConfigValue<Boolean> undeadMobsSunDamage;
		public final ConfigValue<Integer> vampirismCuringDuration;
		public final ConfigValue<Boolean> standStamina;
		public final ConfigValue<Boolean> soulAscension;
		public final ConfigValue<Boolean> soulAscensionSkip;
		public final ConfigValue<Boolean> saveDestroyedBlocks;
		public final ConfigValue<Boolean> endermenBeyondTimeSpace;
		// server-side only
		public final ConfigValue<Boolean> plantSpread;
		public final ConfigValue<Double> plantSpreadRate;
		public final ConfigValue<Boolean> powerAbilityGuards;
		public final ConfigValue<List<? extends String>> bannedStands;
		/** Stand ids that only the players' random pool leaves out, unlike {@link #bannedStands}. */
		public final ConfigValue<List<? extends String>> playerArrowPoolBlacklist;
		private static final List<String> DEFAULT_PLAYER_ARROW_POOL_BLACKLIST =
				List.of("cheaptrickaddon:cheap_trick", "survivor:survivor");
		public final ConfigValue<List<? extends String>> standAbilityFatigueOverrides;
		public final ConfigValue<StandUtil.StandRandomPoolFilter> standArrowMode;
		public final ConfigValue<Integer> standXpCostInitial;
		public final ConfigValue<Integer> standXpCostIncrease;
		public final ConfigValue<Integer> arrowDurability;
		public final ConfigValue<Integer> arrowDurabilityBeetle;
		// Stand uniqueness (R773); server-side only
		public final ConfigValue<Boolean> mobsAvoidPlayerStands;
		public final ConfigValue<Boolean> uniquePlayerStands;
		public final ConfigValue<Boolean> excludeDiscStands;
		public final ConfigValue<StandUniquenessApi.MultiplayerMode> multiplayerMode;
		public final ConfigValue<StandUniquenessApi.Identity> standIdentity;
		public final ConfigValue<Boolean> offlinePlayersHold;
		public final ConfigValue<Integer> offlineHoldExpiryDays;
		public final ConfigValue<Boolean> reservationsCountAsHeld;
		public final ConfigValue<StandUniquenessApi.MobRuleScope> mobRuleScope;
		public final ConfigValue<StandUniquenessApi.FixedStandMobPolicy> fixedStandMobsWhenBlocked;
		public final ConfigValue<Boolean> revealHolderToPlayers;
		public final ConfigValue<Boolean> operatorOverride;
		public final ConfigValue<Boolean> refundArrowLevelsOnRefusal;

		private Common(ModConfigSpec.Builder builder) {
			standBodyScale = new BodyScale(builder);
			builder.push("Keep Powers After Death");
			keepStandOnDeath = ConfigValue.fromSpec(
					builder.translation("jojo.config.keepStandOnDeath")
					.define("keepStandOnDeath", true), true);
			keepVampirismOnDeath = ConfigValue.fromSpec(
					builder.comment("The weak vampirism version from the Blood Gift ability will not be kept.")
					.translation("jojo.config.keepVampirismOnDeath")
					.define("keepVampirismOnDeath", true), true);
			keepHamonOnDeath = ConfigValue.fromSpec(
					builder.translation("jojo.config.keepHamonOnDeath")
					.define("keepHamonOnDeath", true), true);
			dropStandDisc = ConfigValue.fromSpec(
					builder.comment("If enabled, Stand users drop their Stand's Disc upon death.",
							"Works only when keepStandOnDeath is set to false.")
					.translation("jojo.config.dropStandDisc")
					.define("dropStandDisc", false), false);
			builder.pop();

			// 1.16 structure toggles and how rare each structure is; server-side worldgen only, not synced.
			builder.push("Structures Spawn");
			hamonTempleSpawn = ConfigValue.fromSpec(
					builder.translation("jojo.config.hamonTempleSpawn")
					.define("hamonTempleSpawn", true), true);
			hamonTempleSpread = new StructureSpread(builder, "hamon_temple", "hamonTemple", 64, 32);
			meteoriteSpawn = ConfigValue.fromSpec(
					builder.translation("jojo.config.meteoriteSpawn")
					.define("meteoriteSpawn", true), true);
			meteoriteSpread = new StructureSpread(builder, "meteorite", "meteorite", 96, 48);
			pillarManTempleSpawn = ConfigValue.fromSpec(
					builder.translation("jojo.config.pillarManTempleSpawn")
					.define("pillarManTempleSpawn", true), true);
			pillarManTempleSpread = new StructureSpread(builder, "pillarman_temple", "pillarManTemple", 112, 56);
			builder.pop();

			// how often this mod's finds turn up; rolled on the server, not synced
			builder.comment("Chances in percent.").push("Loot");
			suspiciousBlockFirstArrowChance = chance(builder, "suspiciousBlockFirstArrowChance", 25, null,
					"Stand Arrow in a suspicious block, for the first finder of a world: up to five in five minutes.");
			suspiciousBlockArrowChance = chance(builder, "suspiciousBlockArrowChance", 0.5, null,
					"The same after that, for players without a Stand who have never found one.");
			suspiciousBlockBeetleArrowChance = chance(builder, "suspiciousBlockBeetleArrowChance", 1, null,
					"How often such a later arrow is the Beetle Arrow; once per world.");
			desertPyramidBeetleArrowChance = chance(builder, "desertPyramidBeetleArrowChance", 2, "desert_pyramid_beetle_arrow");
			jungleTempleStoneMaskChance = chance(builder, "jungleTempleStoneMaskChance", 8, "jungle_temple_stone_mask");
			redstoneOreAjaStoneChance = chance(builder, "redstoneOreAjaStoneChance", 2, "redstone_ore_aja_stone",
					"Without Fortune; Fortune I to III give 1.5, 2 and 2.5 times this.");
			redstoneOreSuperAjaChance = chance(builder, "redstoneOreSuperAjaChance", 0.02, "redstone_ore_super_aja",
					"Without Fortune; Fortune I to III give 1.5, 2 and 2.5 times this.");
			weaponsmithTommyGunChance = chance(builder, "weaponsmithTommyGunChance", 5, "weaponsmith_tommy_gun");
			fishingRedCoffinChance = chance(builder, "fishingRedCoffinChance", 5, "fishing_coffin");
			builder.pop();

			builder.push("Stand settings");
			builder.push("Stand Progression");
			skipStandProgression = ConfigValue.fromSpec(
					builder.comment("Whether or not all of the abilities are unlocked after gaining a Stand in Survival.")
					.translation("jojo.config.skipStandProgression")
					.define("skipStandProgression", false), false);
			resolveLvlPoints = ConfigValue.doublesFromSpec(
					builder.comment("Max resolve points at each Resolve level (starting from 0).",
							"Decrease these values to make getting to each level easier.",
							"All values must be higher than 0.")
					.translation("jojo.config.resolveLvlPoints")
					.defineList("resolveLvlPoints", JojoModConfig::defaultResolveLvlPoints, JojoModConfig::isPositiveFiniteDouble),
					defaultResolveLvlPoints());
			// server-side only, the exp reaches the client already scaled
			standExpMultiplier = ConfigValue.fromSpec(
					builder.comment("Multiplier for the Stand EXP earned in play. The stand_exp command gives its amount as it is.")
					.translation("jojo.config.standExpMultiplier")
					.defineInRange("standExpMultiplier", 1.0D, 0.0D, 5000.0D), 1.0D);
			builder.pop();

			standArrowMode = ConfigValue.fromSpec(
					builder.comment("Special rule limiting the pool of Stands randomly chosen from on multiplayer servers.",
							"NONE - can randomly give any of the available Stands",
							"LEAST_TAKEN - can only choose from the Stands fewer players on the server have",
							"NOT_TAKEN - can only give a Stand no other player on the server has")
					.translation("jojo.config.standArrowMode")
					.defineEnum("standArrowMode", StandUtil.StandRandomPoolFilter.NONE),
					StandUtil.StandRandomPoolFilter.NONE);

			ModConfigSpec.ConfigValue<List<? extends String>> bannedStandsSpec =
					builder.comment("List of Stands excluded from the pool used by Arrows, \"/stand random\" and \"/standdisc random\".",
							"These Stands are still available via commands such as \"/stand give\".",
							"Their Discs are not shown in the mod's Creative tab (only in the Search tab) and can't be used.",
							"The format is the same as for the \"/stand give\" command (e.g., \"" + JojoMod.MOD_ID + ":star_platinum\").")
					.translation("jojo.config.bannedStands")
					.defineListAllowEmpty("bannedStands", List.<String>of(),
							() -> JojoMod.MOD_ID + ":star_platinum", JojoModConfig::isStandIdString);
			// the settings screen shows the game's Stands as tick boxes, each with its head, instead of ids to type
			rotp.core.config.editor.ConfigChoices.register(bannedStandsSpec, rotp.core.config.editor.ConfigChoices.stands());
			bannedStands = ConfigValue.fromSpec(bannedStandsSpec, List.<String>of());
			ModConfigSpec.ConfigValue<List<? extends String>> playerArrowPoolBlacklistSpec =
					builder.comment("Stands a player never gets from a Stand Arrow or a random roll, in the format of bannedStands.",
							"Discs, the Creative tab and the Stands of creatures are not affected.")
					.translation("jojo.config.playerArrowPoolBlacklist")
					.defineListAllowEmpty("playerArrowPoolBlacklist", DEFAULT_PLAYER_ARROW_POOL_BLACKLIST,
							() -> JojoMod.MOD_ID + ":star_platinum", JojoModConfig::isStandIdString);
			rotp.core.config.editor.ConfigChoices.register(playerArrowPoolBlacklistSpec, rotp.core.config.editor.ConfigChoices.stands());
			playerArrowPoolBlacklist = ConfigValue.fromSpec(playerArrowPoolBlacklistSpec, DEFAULT_PLAYER_ARROW_POOL_BLACKLIST);

			// 1.16 Arrow section; server-side only
			standXpCostInitial = ConfigValue.fromSpec(
					builder.comment("The initial cost of getting a Stand from a Stand Arrow (in experience levels).")
					.translation("jojo.config.standXpCostInitial")
					.defineInRange("standXpCostInitial", 30, 0, 9999), 30);
			standXpCostIncrease = ConfigValue.fromSpec(
					builder.comment("The increase of the cost for getting a Stand for each previous one the player has got before.")
					.translation("jojo.config.standXpCostIncrease")
					.defineInRange("standXpCostIncrease", 5, 0, 9999), 5);
			// 1.16 arrowDurability; synced, the client draws the durability bar
			arrowDurability = ConfigValue.fromSpec(
					builder.comment("Durability of ordinary and crafted Stand Arrows.")
					.translation("jojo.config.arrowDurability")
					.defineInRange("arrowDurability", 25, 1, Integer.MAX_VALUE), 25);
			arrowDurabilityBeetle = ConfigValue.fromSpec(
					builder.comment("Durability of Beetle Arrows found in desert temples.")
					.translation("jojo.config.arrowDurabilityBeetle")
					.defineInRange("arrowDurabilityBeetle", 250, 1, Integer.MAX_VALUE), 250);
			// synced: the Stand info page shows the button only when the server allows it
			playersCanEjectStandDisc = ConfigValue.fromSpec(
					builder.comment("If enabled, players can turn their own Stand into its Disc from the Stand info page.",
							"The Stand stays counted as taken and its progress stays with the player.")
					.translation("jojo.config.playersCanEjectStandDisc")
					.define("playersCanEjectStandDisc", false), false);

			builder.push("Stand uniqueness");
			excludeDiscStands = ConfigValue.fromSpec(
					builder.comment("Keep Stands stored on discs out of player and creature awakening pools.")
					.translation("jojo.config.excludeDiscStands")
					.define("excludeDiscStands", true), true);
			mobsAvoidPlayerStands = ConfigValue.fromSpec(
					builder.comment("Rule 1, in single player and multiplayer: Stand Arrows and Stand-bearing mobs never give a mob",
							"a Stand a player holds. A Stand a mob holds never keeps it from a player.")
					.translation("jojo.config.mobsAvoidPlayerStands")
					.define("mobsAvoidPlayerStands", true), true);
			uniquePlayerStands = ConfigValue.fromSpec(
					builder.comment("Rule 2, in multiplayer: no two players hold the same Stand, by any means.",
							"Players who already share a Stand keep it until one of them changes; forms and evolutions of a",
							"player's own Stand are never refused.")
					.translation("jojo.config.uniquePlayerStands")
					.define("uniquePlayerStands", true), true);
			multiplayerMode = ConfigValue.fromSpec(
					builder.comment("When rule 2 applies.",
							"AUTO - on a dedicated server, and in a world open to LAN while it is open",
							"ALWAYS - also in single player",
							"NEVER - never")
					.translation("jojo.config.multiplayerMode")
					.defineEnum("multiplayerMode", StandUniquenessApi.MultiplayerMode.AUTO),
					StandUniquenessApi.MultiplayerMode.AUTO);
			standIdentity = ConfigValue.fromSpec(
					builder.comment("What one Stand is.",
							"FAMILY - a Stand with its forms, acts and evolution line, as the data's stand_families say",
							"STAND_ID - every Stand id on its own")
					.translation("jojo.config.standIdentity")
					.defineEnum("standIdentity", StandUniquenessApi.Identity.FAMILY),
					StandUniquenessApi.Identity.FAMILY);
			offlinePlayersHold = ConfigValue.fromSpec(
					builder.comment("Whether the Stand of a player who is offline still counts as held.",
							"An operator frees it with \"/" + JojoMod.MOD_ID + " stand_registry release\".")
					.translation("jojo.config.offlinePlayersHold")
					.define("offlinePlayersHold", true), true);
			offlineHoldExpiryDays = ConfigValue.fromSpec(
					builder.comment("Days offline after which a player's Stand no longer counts as held. 0: never.")
					.translation("jojo.config.offlineHoldExpiryDays")
					.defineInRange("offlineHoldExpiryDays", 0, 0, 36500), 0);
			reservationsCountAsHeld = ConfigValue.fromSpec(
					builder.comment("Whether a Stand a player gave up for a time still counts as his: the original during a",
							"Temporary Stand Disc loan, the Stand Boy II Man took.")
					.translation("jojo.config.reservationsCountAsHeld")
					.define("reservationsCountAsHeld", true), true);
			mobRuleScope = ConfigValue.fromSpec(
					builder.comment("Where rule 1 applies.",
							"ARROW_AND_SPAWN - Stand Arrows and every spawn of a Stand-bearing mob",
							"WITH_RANDOM_COMMANDS - also commands that give a mob a random Stand",
							"ALL_RANDOM - also Stand abilities that give a mob a random Stand")
					.translation("jojo.config.mobRuleScope")
					.defineEnum("mobRuleScope", StandUniquenessApi.MobRuleScope.WITH_RANDOM_COMMANDS),
					StandUniquenessApi.MobRuleScope.WITH_RANDOM_COMMANDS);
			fixedStandMobsWhenBlocked = ConfigValue.fromSpec(
					builder.comment("A mob whose Stand is fixed (the kid with Boy II Man, the turtle with Mr. President) while a",
							"player holds that Stand.",
							"SKIP - no such mob is made and the Stand is not given",
							"NO_STAND - the mob comes without its Stand",
							"EXEMPT - rule 1 does not apply to them")
					.translation("jojo.config.fixedStandMobsWhenBlocked")
					.defineEnum("fixedStandMobsWhenBlocked", StandUniquenessApi.FixedStandMobPolicy.SKIP),
					StandUniquenessApi.FixedStandMobPolicy.SKIP);
			revealHolderToPlayers = ConfigValue.fromSpec(
					builder.comment("Whether a refusal names the player who holds the Stand. Operators always see the name.")
					.translation("jojo.config.revealHolderToPlayers")
					.define("revealHolderToPlayers", false), false);
			operatorOverride = ConfigValue.fromSpec(
					builder.comment("Whether operators of level 4 may give a held Stand anyway with \"/" + JojoMod.MOD_ID
							+ " stand give <targets> <stand> <replace> force\". Each use is logged.")
					.translation("jojo.config.operatorOverride")
					.define("operatorOverride", false), false);
			refundArrowLevelsOnRefusal = ConfigValue.fromSpec(
					builder.comment("Whether a Stand Arrow whose Stand another player took during the virus, with no other one",
							"left to give, returns the experience levels it took.")
					.translation("jojo.config.refundArrowLevelsOnRefusal")
					.define("refundArrowLevelsOnRefusal", true), true);
			builder.pop();

			builder.push("Time Stop");
			// A new TOML key lets NeoForge replace the old finite range on existing installs.
			timeStopChunkRange = ConfigValue.fromSpec(
					builder.comment("0 (default): stops time throughout the current dimension.",
							"A positive value limits the range in chunks.")
					.translation("jojo.config.timeStopChunkRange")
					.defineInRange("timeStopRangeChunks", 0, 0, Integer.MAX_VALUE), 0);
			ownerMovementMode = ConfigValue.fromSpec(
					builder.comment("Travel for actors who can move by their Time Stop permission.")
							.defineEnum("ownerMovementMode", TimeStopMovementMode.NO_GRAVITY),
					TimeStopMovementMode.NO_GRAVITY);
			ownerVehicleMode = ConfigValue.fromSpec(
					builder.comment("Which vehicles can move with an eligible rider in stopped time.")
							.defineEnum("ownerVehicleMode", TimeStopVehicles.Mode.DONOR_SPECIALS),
					TimeStopVehicles.Mode.DONOR_SPECIALS);
			frozenEntityContact = ConfigValue.fromSpec(
					builder.comment("Whether frozen soft entities shove time-stop movers.")
							.defineEnum("frozenEntityContact", FrozenEntityContact.NO_SOFT_PUSHBACK),
					FrozenEntityContact.NO_SOFT_PUSHBACK);
			timeStopDamageMultiplier = ConfigValue.fromSpec(
					builder.comment("Damage multiplier for entities frozen in time.")
					.translation("jojo.config.timeStopDamageMultiplier")
					.defineInRange("timeStopDamageMultiplier", 1.0D, 0.0D, 1.0D), 1.0D);
			timeStopChargeSeconds = ConfigValue.fromSpec(
					builder.comment("Seconds Star Platinum's and The World's Time Stop take to charge.",
							"The World takes two thirds of this from Resolve level 4, never under the minimum here.",
							"Letting go at half the charge or later stops time for that share; before half nothing happens.",
							"Defaults to 1.5.")
					.translation("jojo.config.timeStopChargeSeconds")
					.defineInRange("timeStopChargeSeconds", TIME_STOP_CHARGE_SECONDS_DEFAULT,
							TIME_STOP_CHARGE_SECONDS_MIN, TIME_STOP_CHARGE_SECONDS_MAX), TIME_STOP_CHARGE_SECONDS_DEFAULT);
			timeStopWindupPush = ConfigValue.fromSpec(
					builder.comment("How hard a push must be to break Star Platinum's Time Stop charge (and King Crimson's Time Erase charge),",
							"in blocks per tick after the user's knockback resistance; the knockback every hit carries does not count.",
							"Broken before the minimum release, nothing happens; later, the stop starts as if let go.",
							"Defaults to 0.6: a Stand's heavy punch, a Knockback II hit or a close explosion breaks it; a plain, sprinting or Knockback I hit does not.")
					.translation("jojo.config.timeStopWindupPush")
					.defineInRange("timeStopWindupPush", TIME_STOP_WINDUP_PUSH_DEFAULT, 0.0D, 10.0D), TIME_STOP_WINDUP_PUSH_DEFAULT);
			frozenPlayersCanSee = ConfigValue.fromSpec(
					builder.comment("When enabled, frozen players keep their usual view during Time Stop.",
							"When disabled, players without Time Stop awareness or a special exemption see a greyscale still frame.")
					.translation("jojo.config.frozenPlayersCanSee")
					.define("frozenPlayersCanSee", false), false);
			builder.push("suspension");
			maxSuspensions = ConfigValue.fromSpec(
					builder.comment("Maximum temporary cancellations per full Time Stop. Zero disables suspension.",
							"Each enabled suspension needs an entry in both lists below.")
					.translation("jojo.config.timeStopMaxSuspensions")
					.defineInRange("maxSuspensions", DEFAULT_MAX_TIME_STOP_SUSPENSIONS, 0, MAX_TIME_STOP_SUSPENSIONS),
					DEFAULT_MAX_TIME_STOP_SUSPENSIONS);
			tempCancelOpenerTicks = ConfigValue.fromSpec(
					builder.comment("Ticks after the full Time Stop begins before Temporary Cancel can be used.")
					.translation("jojo.config.timeStopTempCancelOpenerTicks")
					.defineInRange("tempCancelOpenerTicks", DEFAULT_TIME_STOP_OPENER_TICKS, 0, Integer.MAX_VALUE),
					DEFAULT_TIME_STOP_OPENER_TICKS);
			holdWindowSeconds = ConfigValue.fromSpec(
					builder.comment("Seconds to resume Time Stop after each temporary cancellation, in order.")
					.translation("jojo.config.timeStopHoldWindowSeconds")
					.defineListAllowEmpty("holdWindowSeconds", DEFAULT_TIME_STOP_HOLD_WINDOW_SECONDS, () -> 3.0D,
							value -> isTimeStopDurationSeconds(value, false)),
					DEFAULT_TIME_STOP_HOLD_WINDOW_SECONDS);
			extraCooldownSeconds = ConfigValue.fromSpec(
					builder.comment("Extra cooldown seconds added for each temporary cancellation, in order.")
					.translation("jojo.config.timeStopExtraCooldownSeconds")
					.defineListAllowEmpty("extraCooldownSeconds", DEFAULT_TIME_STOP_EXTRA_COOLDOWN_SECONDS, () -> 1.5D,
							value -> isTimeStopDurationSeconds(value, true)),
					DEFAULT_TIME_STOP_EXTRA_COOLDOWN_SECONDS);
			builder.pop();
			builder.pop();

			standDamageMultiplier = ConfigValue.fromSpec(
					builder.comment("Damage multiplier applied to all Stands.")
					.translation("jojo.config.standPowerMultiplier")
					.defineInRange("standPowerMultiplier", 1.0D, 0.0D, 128.0D), 1.0D);
			standResistanceMultiplier = ConfigValue.fromSpec(
					builder.comment("Damage resistance applied to all Stands.")
					.translation("jojo.config.standResistanceMultiplier")
					.defineInRange("standResistanceMultiplier", 1.0D, 1.0D, 128.0D), 1.0D);
			standBodyThroughWalls = ConfigValue.fromSpec(
					builder.comment("When a Stand's body passes through blocks.",
							"standard - as in 1.16 and as the original story shows Stands in general: a Stand passes through blocks",
							"           only while it follows its user and performs no action. It collides with blocks while it",
							"           performs an action, while it is manually controlled and while it is left at a fixed",
							"           position away from its user; a manually controlled Stand stuck in a block is pushed out",
							"           toward its user.",
							"phasing  - the same, except that a manually controlled Stand also passes through blocks while it",
							"           performs no action; seen from inside a block, the view shows that block, as it does for",
							"           a player inside a block. It still collides while it performs an action.",
							"Stands with a solid body always collide, and a Stand whose own power passes through matter keeps its own rule.",
							"Allowed values: standard, phasing.")
					.translation("jojo.config.standBodyThroughWalls")
					.defineInList("standBodyThroughWalls", BODY_MODE_STANDARD,
							Arrays.asList(BODY_MODE_STANDARD, BODY_MODE_PHASING, LEGACY_BODY_MODE_1_16, LEGACY_BODY_MODE_MANGA)),
					BODY_MODE_STANDARD);
			// server-side only: the reserve's size reaches its user's client with its value
			standOxygenTankTicks = ConfigValue.fromSpec(
					builder.comment("Ticks of air a Stand with an oxygen reserve (The World; add-ons may give one to theirs) holds",
							"for its user while it is out: under water he breathes from it before his own air, and it tops his",
							"own air up when that is not full. It refills while he is out of the water with full air.",
							"0 turns it off. Defaults to 300 (15 seconds).")
					.translation("jojo.config.standOxygenTankTicks")
					.defineInRange("standOxygenTankTicks", STAND_OXYGEN_TANK_TICKS_DEFAULT, 0, 72000),
					STAND_OXYGEN_TANK_TICKS_DEFAULT);
			// synced: a client moves the Stand it controls itself
			strictMeleeStandDistance = ConfigValue.fromSpec(
					builder.comment("When enabled, a melee Stand strikes at full strength only within its full-strength range, loses half of",
							"its strength for each block past it (keeping a tenth at least) and reaches no more than two blocks past",
							"it, under remote control too. When disabled, a Stand whose range is shorter than its user's reach keeps",
							"85% of its strength up to that reach, then weakens to a quarter at its farthest reach.",
							"Chases and skills with their own range are not affected.")
					.translation("jojo.config.strictMeleeStandDistance")
					.define("strictMeleeStandDistance", false), false);
			limitMeleeStandReach = ConfigValue.fromSpec(
					builder.comment("When enabled, the punches, barrages and melee specials of a melee Stand, and its remote control, reach",
							"no further than 8 blocks from its user (at normal size). Chases and skills with their own range are not affected.",
							"On in the PvP preset.")
					.translation("jojo.config.limitMeleeStandReach")
					.define("limitMeleeStandReach", false), false);
			puppetOnPlayers = ConfigValue.fromSpec(
					builder.comment("When enabled, Hierophant Green can also slip into another player's body, where PvP is on: never into friends,",
							"team mates or creative players, for 10 seconds at most, and 3 seconds of walking against it throw it out.",
							"When disabled, it only enters creatures.")
					.translation("jojo.config.puppetOnPlayers")
					.define("puppetOnPlayers", true), true);

			builder.push("Hamon settings");
			hamonPointsMultiplier = ConfigValue.fromSpec(
					builder.comment("Multiplier for Hamon Strength and Control training from actions.")
					.translation("jojo.config.hamonPointsMultiplier")
					.defineInRange("hamonPointsMultiplier", 1.0D, 0.0D, 5000.0D), 1.0D);
			breathingTrainingMultiplier = ConfigValue.fromSpec(
					builder.comment("Multiplier for positive Hamon breathing training progress.")
					.translation("jojo.config.breathingTrainingMultiplier")
					.defineInRange("breathingTrainingMultiplier", 1.0D, 0.0D, 100.0D), 1.0D);
			breathingTrainingDeterioration = ConfigValue.fromSpec(
					builder.comment("If enabled, Hamon breathing training can decrease on days without enough exercises.")
					.translation("jojo.config.breathingTrainingDeterioration")
					.define("breathingTrainingDeterioration", true), true);
			breathingHamonStatGap = ConfigValue.fromSpec(
					builder.comment("Maximum number of levels Hamon Strength/Control may exceed breathing training.",
							"Set to -1 to disable this limit.")
					.translation("jojo.config.breathingStatGap")
					.defineInRange("breathingHamonStatGap", -1, -1, 100), -1);
			hamonEnergyTicksDown = ConfigValue.fromSpec(
					builder.comment("Whether or not Hamon energy ticks down a few seconds after the user performs Hamon Breath.")
					.translation("jojo.config.hamonEnergyTicksDown")
					.define("hamonEnergyTicksDown", true), true);
			hamonDamageMultiplier = ConfigValue.fromSpec(
					builder.comment("Damage multiplier applied to all Hamon attacks.")
					.translation("jojo.config.hamonDamageMultiplier")
					.defineInRange("hamonDamageMultiplier", 1.0D, 0.0D, 128.0D), 1.0D);
			mixHamonTechniques = ConfigValue.fromSpec(
					builder.comment("Whether or not picking skills from different character-specific Hamon techniques is allowed.")
					.translation("jojo.config.mixHamonTechniques")
					.define("mixHamonTechniques", false), false);
			techniqueSkillRequirements = ConfigValue.fromSpec(
					builder.comment("At what levels of Hamon Strength and Hamon Control each slot for a skill from the Technique tab is unlocked, and how many slots are there.",
							"Could be used to increase the default limit of 3 slots when paired with mixHamonTechniques setting enabled.")
					.translation("jojo.config.techniqueSkillRequirements")
					.defineListAllowEmpty("techniqueSkillRequirements", defaultTechniqueSkillRequirements(),
							() -> 20, JojoModConfig::isNonNegativeInteger),
					defaultTechniqueSkillRequirements());
			builder.pop();
			maxBloodMultiplier = ConfigValue.doublesFromSpec(
					builder.comment("Max vampire blood multiplier by difficulty.",
							"Values are used for Peaceful, Easy, Normal and Hard respectively.")
					.translation("jojo.config.maxBloodMultiplier")
					.defineList("maxBloodMultiplier", JojoModConfig::defaultMaxBloodMultiplier,
							JojoModConfig::isPositiveFiniteDouble), defaultMaxBloodMultiplier());
			bloodDrainMultiplier = ConfigValue.doublesFromSpec(
					builder.comment("Blood and energy gain multiplier from blood-draining abilities by difficulty.",
							"Values are used for Peaceful, Easy, Normal and Hard respectively.")
					.translation("jojo.config.bloodDrainMultiplier")
					.defineList("bloodDrainMultiplier", JojoModConfig::defaultBloodDrainMultiplier,
							JojoModConfig::isNonNegativeFiniteDouble), defaultBloodDrainMultiplier());
			bloodTickDown = ConfigValue.doublesFromSpec(
					builder.comment("Vampire blood decrease per tick by difficulty.",
							"Values are used for Peaceful, Easy, Normal and Hard respectively.")
					.translation("jojo.config.bloodTickDown")
					.defineList("bloodTickDown", JojoModConfig::defaultBloodTickDown,
							JojoModConfig::isNonNegativeFiniteDouble), defaultBloodTickDown());
			bloodHealCost = ConfigValue.doublesFromSpec(
					builder.comment("Blood consumed for each point of natural healing by difficulty.",
							"Values are used for Peaceful, Easy, Normal and Hard respectively.")
					.translation("jojo.config.bloodHealCost")
					.defineList("bloodHealCost", JojoModConfig::defaultBloodHealCost,
							JojoModConfig::isNonNegativeFiniteDouble), defaultBloodHealCost());
			vampiresAggroMobs = ConfigValue.fromSpec(
					builder.comment("Whether hostile mobs target vampire players normally.")
					.translation("jojo.config.vampiresAggroMobs")
					.define("vampiresAggroMobs", false), false);
			undeadMobsSunDamage = ConfigValue.fromSpec(
					builder.comment("Whether or not undead mobs take damage under the sun similarly to vampires.")
					.translation("jojo.config.undeadMobsSunDamage")
					.define("undeadMobsSunDamage", false), false);
			vampirismCuringDuration = ConfigValue.fromSpec(
					builder.comment("Duration of the vampirism curing process in ticks.")
					.translation("jojo.config.vampirismCuringDuration")
					.defineInRange("vampirismCuringDuration", 48000, 1, Integer.MAX_VALUE), 48000);
			standStamina = ConfigValue.fromSpec(
					builder.comment("Whether or not Stand stamina mechanic is enabled.")
					.translation("jojo.config.standStamina")
					.define("standStamina", true), true);
			soulAscension = ConfigValue.fromSpec(
					builder.translation("jojo.config.soulAscension")
					.define("soulAscension", true), true);
			soulAscensionSkip = ConfigValue.fromSpec(
					builder.translation("jojo.config.soulAscensionSkip")
					.define("soulAscensionSkip", true), true);
			// server-side only: the fatigue of the no-cooldown mode is the server's
			standAbilityFatigueOverrides = ConfigValue.fromSpec(
					builder.comment("Hand-set fatigue of Stand abilities in a player's no-cooldown mode, by Stand id and ability name.",
							"\"<stand id>/<ability>=<ticks>\" derives the ability's fatigue from that many ticks instead of its",
							"normal cooldown (0: no fatigue); \"<stand id>/<ability>=practical\" makes its first repeats cheaper.")
					.translation("jojo.config.standAbilityFatigueOverrides")
					.defineListAllowEmpty("standAbilityFatigueOverrides", AbilityFatigueOverrides.DEFAULTS,
							() -> JojoMod.MOD_ID + ":star_platinum/star_finger=80", AbilityFatigueOverrides::isValid),
					AbilityFatigueOverrides.DEFAULTS);
			builder.pop();

			saveDestroyedBlocks = ConfigValue.fromSpec(
					builder.comment("Whether or not blocks which can be restored by Crazy Diamond's terrain restoration ability are saved in the save files.",
							"It may cause longer saving and loading time for larger worlds.")
					.translation("jojo.config.saveDestroyedBlocks")
					.define("saveDestroyedBlocks", false), false);
			spawnCocoJumboTurtle = ConfigValue.fromSpec(
					builder.comment("Whether or not a turtle mob that can get Mr. President Stand spawns naturally.")
					.translation("jojo.config.spawnCocoJumboTurtle")
					.define("spawnCocoJumboTurtle", true), true);
			cocoJumboTurtleChance = chance(builder, "cocoJumboTurtleChance", 1.5, null,
					"Chance in percent that a turtle spawning near a player brings that one along: five times this in newly generated",
					"chunks, half to a sixth of it for a player who has met one.");
			lifeformReturn = new LifeformReturnConfig(builder);
			var lifeformExceptionsSpec = builder.comment("Gold Experience roster exceptions by entity type ID.",
							"+namespace:entity admits a construct that meets the other rules; -namespace:entity excludes it.")
					.translation("jojo.config.goldExperienceLifeformExceptions")
					.defineListAllowEmpty("goldExperienceLifeformExceptions", List.<String>of(),
							() -> "+example:creature", Common::validLifeformException);
			goldExperienceLifeformExceptions = ConfigValue.fromSpec(lifeformExceptionsSpec, List.of());
			LifeformExceptionChoices.register(lifeformExceptionsSpec);
			lifeClassifierExceptions = ConfigValue.fromSpec(
					builder.comment("Creature classification exceptions by entity type ID or tag.",
							"Use +id, -id, +#tag or -#tag. A matching + takes priority over -.")
					.translation("jojo.config.lifeClassifierExceptions")
					.defineListAllowEmpty("lifeClassifierExceptions", List.<String>of(),
							() -> "+example:creature", LifeClassification::validException), List.of());
			powerAbilityGuards = ConfigValue.fromSpec(
					builder.translation("jojo.config.powerAbilityGuards").define("powerAbilityGuards", true), true);
			endermenBeyondTimeSpace = ConfigValue.fromSpec(
					builder.comment("Disable this to make endermen also be frozen in stopped time.",
							"But what if there is an in-mod lore reason for this...")
					.translation("jojo.config.endermenBeyondTimeSpace")
					.define("endermenBeyondTimeSpace", true), true);
			plantSpread = ConfigValue.fromSpec(
					builder.translation("jojo.config.plantSpread").define("plantSpread", true), true);
			plantSpreadRate = ConfigValue.fromSpec(
					builder.translation("jojo.config.plantSpreadRate").defineInRange("plantSpreadRate", 1.0D, 0.0D, 4.0D), 1.0D);
		}

		/** A chance in percent; the loot modifier {@code find}, if there is one, takes it (LootChanceSettings). */
		private static ConfigValue<Double> chance(ModConfigSpec.Builder builder, String name, double percent, @Nullable String find,
				String... comment) {
			ModConfigSpec.DoubleValue chance = builder.comment(comment).translation("jojo.config." + name).defineInRange(name, percent, 0, 100);
			if (find != null) {
				LootChanceSettings.register(JojoMod.resLoc(find), chance, 100);
			}
			return ConfigValue.fromSpec(chance, percent);
		}

		private static boolean validLifeformException(Object value) {
			return value instanceof String entry && entry.length() > 3
					&& (entry.charAt(0) == '+' || entry.charAt(0) == '-')
					&& entry.indexOf(':') > 1
					&& ResourceLocation.tryParse(entry.substring(1)) != null;
		}

		private Common() {
			standBodyScale = new BodyScale(null);
			keepStandOnDeath = ConfigValue.synced(true);
			keepVampirismOnDeath = ConfigValue.synced(true);
			keepHamonOnDeath = ConfigValue.synced(true);
			dropStandDisc = ConfigValue.synced(false);
			playersCanEjectStandDisc = ConfigValue.synced(false);
			hamonTempleSpawn = ConfigValue.synced(true);
			hamonTempleSpread = new StructureSpread(64, 32);
			meteoriteSpawn = ConfigValue.synced(true);
			meteoriteSpread = new StructureSpread(96, 48);
			pillarManTempleSpawn = ConfigValue.synced(true);
			pillarManTempleSpread = new StructureSpread(112, 56);
			suspiciousBlockFirstArrowChance = ConfigValue.synced(25.0D);
			suspiciousBlockArrowChance = ConfigValue.synced(0.5D);
			suspiciousBlockBeetleArrowChance = ConfigValue.synced(1.0D);
			desertPyramidBeetleArrowChance = ConfigValue.synced(2.0D);
			jungleTempleStoneMaskChance = ConfigValue.synced(8.0D);
			redstoneOreAjaStoneChance = ConfigValue.synced(2.0D);
			redstoneOreSuperAjaChance = ConfigValue.synced(0.02D);
			weaponsmithTommyGunChance = ConfigValue.synced(5.0D);
			fishingRedCoffinChance = ConfigValue.synced(5.0D);
			skipStandProgression = ConfigValue.synced(false);
			resolveLvlPoints = ConfigValue.synced(defaultResolveLvlPoints());
			standExpMultiplier = ConfigValue.synced(1.0D);
			timeStopChunkRange = ConfigValue.synced(0);
			ownerMovementMode = ConfigValue.synced(TimeStopMovementMode.NO_GRAVITY);
			ownerVehicleMode = ConfigValue.synced(TimeStopVehicles.Mode.DONOR_SPECIALS);
			frozenEntityContact = ConfigValue.synced(FrozenEntityContact.NO_SOFT_PUSHBACK);
			timeStopDamageMultiplier = ConfigValue.synced(1.0D);
			timeStopChargeSeconds = ConfigValue.synced(TIME_STOP_CHARGE_SECONDS_DEFAULT);
			timeStopWindupPush = ConfigValue.synced(TIME_STOP_WINDUP_PUSH_DEFAULT);
			frozenPlayersCanSee = ConfigValue.synced(false);
			maxSuspensions = ConfigValue.synced(DEFAULT_MAX_TIME_STOP_SUSPENSIONS);
			tempCancelOpenerTicks = ConfigValue.synced(DEFAULT_TIME_STOP_OPENER_TICKS);
			holdWindowSeconds = ConfigValue.synced(DEFAULT_TIME_STOP_HOLD_WINDOW_SECONDS);
			extraCooldownSeconds = ConfigValue.synced(DEFAULT_TIME_STOP_EXTRA_COOLDOWN_SECONDS);
			standDamageMultiplier = ConfigValue.synced(1.0D);
			standResistanceMultiplier = ConfigValue.synced(1.0D);
			standBodyThroughWalls = ConfigValue.synced(BODY_MODE_STANDARD);
			standOxygenTankTicks = ConfigValue.synced(STAND_OXYGEN_TANK_TICKS_DEFAULT);
			strictMeleeStandDistance = ConfigValue.synced(false);
			limitMeleeStandReach = ConfigValue.synced(false);
			puppetOnPlayers = ConfigValue.synced(true);
			hamonPointsMultiplier = ConfigValue.synced(1.0D);
			breathingTrainingMultiplier = ConfigValue.synced(1.0D);
			breathingTrainingDeterioration = ConfigValue.synced(true);
			breathingHamonStatGap = ConfigValue.synced(-1);
			hamonEnergyTicksDown = ConfigValue.synced(true);
			hamonDamageMultiplier = ConfigValue.synced(1.0D);
			mixHamonTechniques = ConfigValue.synced(false);
			techniqueSkillRequirements = ConfigValue.synced(defaultTechniqueSkillRequirements());
			spawnCocoJumboTurtle = ConfigValue.synced(true);
			cocoJumboTurtleChance = ConfigValue.synced(1.5D);
			goldExperienceLifeformExceptions = ConfigValue.synced(List.<String>of());
			lifeClassifierExceptions = ConfigValue.synced(List.<String>of());
			lifeformReturn = null;
			maxBloodMultiplier = ConfigValue.synced(defaultMaxBloodMultiplier());
			bloodDrainMultiplier = ConfigValue.synced(defaultBloodDrainMultiplier());
			bloodTickDown = ConfigValue.synced(defaultBloodTickDown());
			bloodHealCost = ConfigValue.synced(defaultBloodHealCost());
			vampiresAggroMobs = ConfigValue.synced(false);
			undeadMobsSunDamage = ConfigValue.synced(false);
			vampirismCuringDuration = ConfigValue.synced(48000);
			standStamina = ConfigValue.synced(true);
			soulAscension = ConfigValue.synced(true);
			soulAscensionSkip = ConfigValue.synced(true);
			saveDestroyedBlocks = ConfigValue.synced(false);
			endermenBeyondTimeSpace = ConfigValue.synced(true);
			plantSpread = ConfigValue.synced(true);
			plantSpreadRate = ConfigValue.synced(1.0D);
			powerAbilityGuards = ConfigValue.synced(true);
			bannedStands = ConfigValue.synced(List.<String>of());
			playerArrowPoolBlacklist = ConfigValue.synced(DEFAULT_PLAYER_ARROW_POOL_BLACKLIST);
			standAbilityFatigueOverrides = ConfigValue.synced(AbilityFatigueOverrides.DEFAULTS);
			standArrowMode = ConfigValue.synced(StandUtil.StandRandomPoolFilter.NONE);
			standXpCostInitial = ConfigValue.synced(30);
			standXpCostIncrease = ConfigValue.synced(5);
			arrowDurability = ConfigValue.synced(25);
			arrowDurabilityBeetle = ConfigValue.synced(250);
			mobsAvoidPlayerStands = ConfigValue.synced(true);
			uniquePlayerStands = ConfigValue.synced(true);
			excludeDiscStands = ConfigValue.synced(true);
			multiplayerMode = ConfigValue.synced(StandUniquenessApi.MultiplayerMode.AUTO);
			standIdentity = ConfigValue.synced(StandUniquenessApi.Identity.FAMILY);
			offlinePlayersHold = ConfigValue.synced(true);
			offlineHoldExpiryDays = ConfigValue.synced(0);
			reservationsCountAsHeld = ConfigValue.synced(true);
			mobRuleScope = ConfigValue.synced(StandUniquenessApi.MobRuleScope.WITH_RANDOM_COMMANDS);
			fixedStandMobsWhenBlocked = ConfigValue.synced(StandUniquenessApi.FixedStandMobPolicy.SKIP);
			revealHolderToPlayers = ConfigValue.synced(false);
			operatorOverride = ConfigValue.synced(false);
			refundArrowLevelsOnRefusal = ConfigValue.synced(true);
		}

		private static Common syncedDefaults() {
			return new Common();
		}

		/**
		 * standBodyThroughWalls: whether a manually controlled Stand passes through blocks while it performs no action
		 * ("phasing") or collides with them ("standard", the default).
		 */
		public boolean manualStandPassesThroughBlocks() {
			String mode = standBodyThroughWalls.get();
			return BODY_MODE_PHASING.equals(mode) || LEGACY_BODY_MODE_MANGA.equals(mode);
		}

		/** A whole tick count, in range whatever a hand-edited file or a server's packet said. */
		public int timeStopChargeTicks() {
			return Math.round((float) (timeStopChargeSecondsInRange(timeStopChargeSeconds.get()) * 20.0D));
		}

		public TemporalSuspension.Settings timeStopSuspensionSettings() {
			List<? extends Number> holdWindows = holdWindowSeconds.get();
			List<? extends Number> extraCooldowns = extraCooldownSeconds.get();
			int count = Math.min(maxSuspensions.get(), Math.min(holdWindows.size(), extraCooldowns.size()));
			return new TemporalSuspension.Settings(count, tempCancelOpenerTicks.get(),
					holdWindows.stream().limit(count).map(seconds -> secondsToTicks(seconds, 1)).toList(),
					extraCooldowns.stream().limit(count).map(seconds -> secondsToTicks(seconds, 0)).toList());
		}

		public boolean isStandBanned(@Nullable ResourceLocation standId) {
			return standId != null && bannedStandIds().contains(standId.toString());
		}

		public List<String> bannedStandIds() {
			return standIds(bannedStands);
		}

		/** Whether a player's Stand Arrow and random rolls leave this Stand out; false for null. */
		public boolean isOnPlayerArrowPoolBlacklist(@Nullable ResourceLocation standId) {
			return standId != null && standIds(playerArrowPoolBlacklist).contains(standId.toString());
		}

		private static List<String> standIds(ConfigValue<List<? extends String>> list) {
			List<String> ids = new ArrayList<>();
			for (String entry : list.get()) {
				ResourceLocation id = normalizeStandId(entry);
				if (id != null) {
					ids.add(id.toString());
				}
			}
			return ids;
		}

		private void apply(SyncedValues values) {
			standBodyScale = values.standBodyScale;
			keepStandOnDeath.set(values.keepStandOnDeath);
			keepVampirismOnDeath.set(values.keepVampirismOnDeath);
			keepHamonOnDeath.set(values.keepHamonOnDeath);
			dropStandDisc.set(values.dropStandDisc);
			playersCanEjectStandDisc.set(values.playersCanEjectStandDisc);
			skipStandProgression.set(values.skipStandProgression);
			resolveLvlPoints.set(List.copyOf(values.resolveLvlPoints));
			timeStopChunkRange.set(values.timeStopChunkRange);
			ownerMovementMode.set(values.ownerMovementMode);
			ownerVehicleMode.set(values.ownerVehicleMode);
			frozenEntityContact.set(values.frozenEntityContact);
			timeStopChargeSeconds.set(values.timeStopChargeSeconds);
			frozenPlayersCanSee.set(values.frozenPlayersCanSee);
			maxSuspensions.set(values.maxSuspensions);
			tempCancelOpenerTicks.set(values.tempCancelOpenerTicks);
			holdWindowSeconds.set(values.holdWindowSeconds);
			extraCooldownSeconds.set(values.extraCooldownSeconds);
			standDamageMultiplier.set(values.standDamageMultiplier);
			standResistanceMultiplier.set(values.standResistanceMultiplier);
			standBodyThroughWalls.set(values.standBodyThroughBlocks ? BODY_MODE_PHASING : BODY_MODE_STANDARD);
			strictMeleeStandDistance.set(values.strictMeleeStandDistance);
			limitMeleeStandReach.set(values.limitMeleeStandReach);
			hamonPointsMultiplier.set(values.hamonPointsMultiplier);
			breathingTrainingMultiplier.set(values.breathingTrainingMultiplier);
			breathingTrainingDeterioration.set(values.breathingTrainingDeterioration);
			breathingHamonStatGap.set(values.breathingHamonStatGap);
			hamonEnergyTicksDown.set(values.hamonEnergyTicksDown);
			mixHamonTechniques.set(values.mixHamonTechniques);
			techniqueSkillRequirements.set(List.copyOf(values.techniqueSkillRequirements));
			maxBloodMultiplier.set(List.copyOf(values.maxBloodMultiplier));
			bloodDrainMultiplier.set(List.copyOf(values.bloodDrainMultiplier));
			bloodTickDown.set(List.copyOf(values.bloodTickDown));
			vampirismCuringDuration.set(values.vampirismCuringDuration);
			standStamina.set(values.standStamina);
			soulAscension.set(values.soulAscension);
			soulAscensionSkip.set(values.soulAscensionSkip);
			saveDestroyedBlocks.set(values.saveDestroyedBlocks);
			endermenBeyondTimeSpace.set(values.endermenBeyondTimeSpace);
			bannedStands.set(values.bannedStands);
			playerArrowPoolBlacklist.set(values.playerArrowPoolBlacklist);
			standArrowMode.set(values.standArrowMode);
			arrowDurability.set(values.arrowDurability);
			arrowDurabilityBeetle.set(values.arrowDurabilityBeetle);
		}

		private void resetSyncedValues() {
			standBodyScale = new BodyScale(null);
			keepStandOnDeath.clearCache();
			keepVampirismOnDeath.clearCache();
			keepHamonOnDeath.clearCache();
			dropStandDisc.clearCache();
			playersCanEjectStandDisc.clearCache();
			skipStandProgression.clearCache();
			resolveLvlPoints.clearCache();
			timeStopChunkRange.clearCache();
			ownerMovementMode.clearCache();
			ownerVehicleMode.clearCache();
			frozenEntityContact.clearCache();
			timeStopDamageMultiplier.clearCache();
			timeStopChargeSeconds.clearCache();
			frozenPlayersCanSee.clearCache();
			maxSuspensions.clearCache();
			tempCancelOpenerTicks.clearCache();
			holdWindowSeconds.clearCache();
			extraCooldownSeconds.clearCache();
			standDamageMultiplier.clearCache();
			standResistanceMultiplier.clearCache();
			standBodyThroughWalls.clearCache();
			strictMeleeStandDistance.clearCache();
			limitMeleeStandReach.clearCache();
			hamonPointsMultiplier.clearCache();
			breathingTrainingMultiplier.clearCache();
			breathingTrainingDeterioration.clearCache();
			breathingHamonStatGap.clearCache();
			hamonEnergyTicksDown.clearCache();
			mixHamonTechniques.clearCache();
			techniqueSkillRequirements.clearCache();
			maxBloodMultiplier.clearCache();
			bloodDrainMultiplier.clearCache();
			bloodTickDown.clearCache();
			vampirismCuringDuration.clearCache();
			standStamina.clearCache();
			soulAscension.clearCache();
			soulAscensionSkip.clearCache();
			saveDestroyedBlocks.clearCache();
			endermenBeyondTimeSpace.clearCache();
			bannedStands.clearCache();
			playerArrowPoolBlacklist.clearCache();
			standArrowMode.clearCache();
			arrowDurability.clearCache();
			arrowDurabilityBeetle.clearCache();
		}

		public static class SyncedValues {
			private final BodyScale standBodyScale;
			private static final int MAX_SYNCED_DOUBLE_VALUES = 64;
			private final boolean keepStandOnDeath;
			private final boolean keepVampirismOnDeath;
			private final boolean keepHamonOnDeath;
			private final boolean dropStandDisc;
			private final boolean playersCanEjectStandDisc;
			private final boolean skipStandProgression;
			private final List<Double> resolveLvlPoints;
			private final int timeStopChunkRange;
			private final TimeStopMovementMode ownerMovementMode;
			private final TimeStopVehicles.Mode ownerVehicleMode;
			private final FrozenEntityContact frozenEntityContact;
			private final double timeStopChargeSeconds;
			private final boolean frozenPlayersCanSee;
			private final int maxSuspensions;
			private final int tempCancelOpenerTicks;
			private final List<Double> holdWindowSeconds;
			private final List<Double> extraCooldownSeconds;
			private final double standDamageMultiplier;
			private final double standResistanceMultiplier;
			private final boolean standBodyThroughBlocks;
			private final boolean strictMeleeStandDistance;
			private final boolean limitMeleeStandReach;
			private final double hamonPointsMultiplier;
			private final double breathingTrainingMultiplier;
			private final boolean breathingTrainingDeterioration;
			private final int breathingHamonStatGap;
			private final boolean hamonEnergyTicksDown;
			// the Hamon screen reads these two on the client
			private static final int MAX_SYNCED_TECHNIQUE_SLOTS = 64;
			private final boolean mixHamonTechniques;
			private final List<Integer> techniqueSkillRequirements;
			private final List<Double> maxBloodMultiplier;
			private final List<Double> bloodDrainMultiplier;
			private final List<Double> bloodTickDown;
			private final int vampirismCuringDuration;
			private final boolean standStamina;
			private final boolean soulAscension;
			private final boolean soulAscensionSkip;
			private final boolean saveDestroyedBlocks;
			private final boolean endermenBeyondTimeSpace;
			private static final int MAX_SYNCED_STAND_IDS = 1024;
			private static final int MAX_STAND_ID_LENGTH = 256;
			private final List<String> bannedStands;
			// the arrow tooltip counts the Stands of the pool
			private final List<String> playerArrowPoolBlacklist;
			// the arrow tooltip names the pool mode on multiplayer
			private final StandUtil.StandRandomPoolFilter standArrowMode;
			private final int arrowDurability;
			private final int arrowDurabilityBeetle;

			public SyncedValues(Common config) {
				standBodyScale = config.standBodyScale.copy();
				this.keepStandOnDeath = config.keepStandOnDeath.get();
				this.keepVampirismOnDeath = config.keepVampirismOnDeath.get();
				this.keepHamonOnDeath = config.keepHamonOnDeath.get();
				this.dropStandDisc = config.dropStandDisc.get();
				this.playersCanEjectStandDisc = config.playersCanEjectStandDisc.get();
				this.skipStandProgression = config.skipStandProgression.get();
				this.resolveLvlPoints = config.resolveLvlPoints.get().stream().map(Double::valueOf).toList();
				this.timeStopChunkRange = config.timeStopChunkRange.get();
				this.ownerMovementMode = config.ownerMovementMode.get();
				this.ownerVehicleMode = config.ownerVehicleMode.get();
				this.frozenEntityContact = config.frozenEntityContact.get();
				this.timeStopChargeSeconds = config.timeStopChargeSeconds.get();
				this.frozenPlayersCanSee = config.frozenPlayersCanSee.get();
				this.maxSuspensions = config.maxSuspensions.get();
				this.tempCancelOpenerTicks = config.tempCancelOpenerTicks.get();
				this.holdWindowSeconds = config.holdWindowSeconds.get().stream().limit(MAX_TIME_STOP_SUSPENSIONS)
						.map(Number::doubleValue).toList();
				this.extraCooldownSeconds = config.extraCooldownSeconds.get().stream().limit(MAX_TIME_STOP_SUSPENSIONS)
						.map(Number::doubleValue).toList();
				this.standDamageMultiplier = config.standDamageMultiplier.get();
				this.standResistanceMultiplier = config.standResistanceMultiplier.get();
				this.standBodyThroughBlocks = config.manualStandPassesThroughBlocks();
				this.strictMeleeStandDistance = config.strictMeleeStandDistance.get();
				this.limitMeleeStandReach = config.limitMeleeStandReach.get();
				this.hamonPointsMultiplier = config.hamonPointsMultiplier.get();
				this.breathingTrainingMultiplier = config.breathingTrainingMultiplier.get();
				this.breathingTrainingDeterioration = config.breathingTrainingDeterioration.get();
				this.breathingHamonStatGap = config.breathingHamonStatGap.get();
				this.hamonEnergyTicksDown = config.hamonEnergyTicksDown.get();
				this.mixHamonTechniques = config.mixHamonTechniques.get();
				this.techniqueSkillRequirements = config.techniqueSkillRequirements.get().stream()
						.limit(MAX_SYNCED_TECHNIQUE_SLOTS).map(value -> Math.max(0, value)).toList();
				this.maxBloodMultiplier = config.maxBloodMultiplier.get().stream().map(Double::valueOf).toList();
				this.bloodDrainMultiplier = config.bloodDrainMultiplier.get().stream().map(Double::valueOf).toList();
				this.bloodTickDown = config.bloodTickDown.get().stream().map(Double::valueOf).toList();
				this.vampirismCuringDuration = config.vampirismCuringDuration.get();
				this.standStamina = config.standStamina.get();
				this.soulAscension = config.soulAscension.get();
				this.soulAscensionSkip = config.soulAscensionSkip.get();
				this.saveDestroyedBlocks = config.saveDestroyedBlocks.get();
				this.endermenBeyondTimeSpace = config.endermenBeyondTimeSpace.get();
				this.bannedStands = sentStandIds(config.bannedStands);
				this.playerArrowPoolBlacklist = sentStandIds(config.playerArrowPoolBlacklist);
				this.standArrowMode = config.standArrowMode.get();
				this.arrowDurability = Math.max(1, config.arrowDurability.get());
				this.arrowDurabilityBeetle = Math.max(1, config.arrowDurabilityBeetle.get());
			}

			public SyncedValues(RegistryFriendlyByteBuf buf) {
				byte flags = buf.readByte();
				this.keepStandOnDeath = (flags & 1) > 0;
				this.dropStandDisc = (flags & 2) > 0;
				this.skipStandProgression = (flags & 4) > 0;
				this.soulAscension = (flags & 8) > 0;
				this.saveDestroyedBlocks = (flags & 16) > 0;
				this.standStamina = (flags & 32) > 0;
				this.endermenBeyondTimeSpace = (flags & 64) > 0;
				this.breathingTrainingDeterioration = (flags & 0x80) != 0;
				this.keepVampirismOnDeath = buf.readBoolean();
				this.keepHamonOnDeath = buf.readBoolean();
				this.playersCanEjectStandDisc = buf.readBoolean();
				this.standDamageMultiplier = buf.readDouble();
				this.standResistanceMultiplier = buf.readDouble();
				this.hamonPointsMultiplier = buf.readDouble();
				this.breathingTrainingMultiplier = buf.readDouble();
				this.breathingHamonStatGap = Mth.clamp(buf.readVarInt(), -1, 100);
				this.hamonEnergyTicksDown = buf.readBoolean();
				this.mixHamonTechniques = buf.readBoolean();
				int techniqueSlots = NetworkPayloadValidation.requireCollectionSize(
						buf.readVarInt(), MAX_SYNCED_TECHNIQUE_SLOTS, "technique slot");
				List<Integer> requirements = new ArrayList<>(techniqueSlots);
				for (int i = 0; i < techniqueSlots; i++) {
					requirements.add(Math.max(0, buf.readVarInt()));
				}
				this.techniqueSkillRequirements = List.copyOf(requirements);
				this.timeStopChunkRange = Math.max(0, buf.readVarInt());
				this.ownerMovementMode = buf.readEnum(TimeStopMovementMode.class);
				this.ownerVehicleMode = buf.readEnum(TimeStopVehicles.Mode.class);
				this.frozenEntityContact = buf.readEnum(FrozenEntityContact.class);
				this.timeStopChargeSeconds = timeStopChargeSecondsInRange(buf.readDouble());
				this.frozenPlayersCanSee = buf.readBoolean();
				this.maxSuspensions = Mth.clamp(buf.readVarInt(), 0, MAX_TIME_STOP_SUSPENSIONS);
				this.tempCancelOpenerTicks = Math.max(0, buf.readVarInt());
				this.holdWindowSeconds = readDoubleList(buf, List.of(), true);
				this.extraCooldownSeconds = readDoubleList(buf, List.of(), false);
				int resolvePointsCount = NetworkPayloadValidation.requireCollectionSize(
						buf.readVarInt(), MAX_SYNCED_DOUBLE_VALUES,
						"resolve level point");
				List<Double> resolvePoints = new ArrayList<>(resolvePointsCount);
				for (int i = 0; i < resolvePointsCount; i++) {
					double value = buf.readDouble();
					if (value > 0 && Double.isFinite(value)) {
						resolvePoints.add(value);
					}
				}
				this.resolveLvlPoints = resolvePoints.isEmpty() ? defaultResolveLvlPoints() : List.copyOf(resolvePoints);
				this.maxBloodMultiplier = readDoubleList(buf, defaultMaxBloodMultiplier(), true);
				this.bloodDrainMultiplier = readDoubleList(buf, defaultBloodDrainMultiplier(), false);
				this.bloodTickDown = readDoubleList(buf, defaultBloodTickDown(), false);
				this.vampirismCuringDuration = Math.max(1, buf.readVarInt());
				this.bannedStands = readStandIds(buf, "banned Stand");
				this.playerArrowPoolBlacklist = readStandIds(buf, "blacklisted Stand");
				StandUtil.StandRandomPoolFilter[] poolFilters = StandUtil.StandRandomPoolFilter.values();
				this.standArrowMode = poolFilters[Mth.clamp(buf.readVarInt(), 0, poolFilters.length - 1)];
				this.arrowDurability = Math.max(1, buf.readVarInt());
				this.arrowDurabilityBeetle = Math.max(1, buf.readVarInt());
				this.standBodyThroughBlocks = buf.readBoolean();
				this.strictMeleeStandDistance = buf.readBoolean();
				this.limitMeleeStandReach = buf.readBoolean();
				this.soulAscensionSkip = buf.readBoolean();
				standBodyScale = BodyScale.read(buf);
			}

			public void writeToBuf(RegistryFriendlyByteBuf buf) {
				byte flags = 0;
				if (keepStandOnDeath) flags |= 1;
				if (dropStandDisc) flags |= 2;
				if (skipStandProgression) flags |= 4;
				if (soulAscension) flags |= 8;
				if (saveDestroyedBlocks) flags |= 16;
				if (standStamina) flags |= 32;
				if (endermenBeyondTimeSpace) flags |= 64;
				if (breathingTrainingDeterioration) flags |= (byte) 0x80;
				buf.writeByte(flags);
				buf.writeBoolean(keepVampirismOnDeath);
				buf.writeBoolean(keepHamonOnDeath);
				buf.writeBoolean(playersCanEjectStandDisc);
				buf.writeDouble(standDamageMultiplier);
				buf.writeDouble(standResistanceMultiplier);
				buf.writeDouble(hamonPointsMultiplier);
				buf.writeDouble(breathingTrainingMultiplier);
				buf.writeVarInt(Mth.clamp(breathingHamonStatGap, -1, 100));
				buf.writeBoolean(hamonEnergyTicksDown);
				buf.writeBoolean(mixHamonTechniques);
				buf.writeVarInt(techniqueSkillRequirements.size());
				for (int value : techniqueSkillRequirements) {
					buf.writeVarInt(value);
				}
				buf.writeVarInt(timeStopChunkRange);
				buf.writeEnum(ownerMovementMode);
				buf.writeEnum(ownerVehicleMode);
				buf.writeEnum(frozenEntityContact);
				buf.writeDouble(timeStopChargeSeconds);
				buf.writeBoolean(frozenPlayersCanSee);
				buf.writeVarInt(maxSuspensions);
				buf.writeVarInt(tempCancelOpenerTicks);
				writeDoubleList(buf, holdWindowSeconds);
				writeDoubleList(buf, extraCooldownSeconds);
				NetworkPayloadValidation.requireOutboundCollectionSize(
						resolveLvlPoints.size(), MAX_SYNCED_DOUBLE_VALUES,
						"resolve level point");
				buf.writeVarInt(resolveLvlPoints.size());
				for (double value : resolveLvlPoints) {
					buf.writeDouble(value);
				}
				writeDoubleList(buf, maxBloodMultiplier);
				writeDoubleList(buf, bloodDrainMultiplier);
				writeDoubleList(buf, bloodTickDown);
				buf.writeVarInt(vampirismCuringDuration);
				writeStandIds(buf, bannedStands, "banned Stand");
				writeStandIds(buf, playerArrowPoolBlacklist, "blacklisted Stand");
				buf.writeVarInt(standArrowMode.ordinal());
				buf.writeVarInt(arrowDurability);
				buf.writeVarInt(arrowDurabilityBeetle);
				buf.writeBoolean(standBodyThroughBlocks);
				buf.writeBoolean(strictMeleeStandDistance);
				buf.writeBoolean(limitMeleeStandReach);
				buf.writeBoolean(soulAscensionSkip);
				standBodyScale.write(buf);
			}

			private static List<String> sentStandIds(ConfigValue<List<? extends String>> list) {
				return standIds(list).stream()
						.filter(id -> id.length() <= MAX_STAND_ID_LENGTH)
						.distinct()
						.limit(MAX_SYNCED_STAND_IDS)
						.toList();
			}

			private static List<String> readStandIds(RegistryFriendlyByteBuf buf, String what) {
				int count = NetworkPayloadValidation.requireCollectionSize(buf.readVarInt(), MAX_SYNCED_STAND_IDS, what);
				List<String> ids = new ArrayList<>(count);
				for (int i = 0; i < count; i++) {
					ids.add(buf.readUtf(MAX_STAND_ID_LENGTH));
				}
				return List.copyOf(ids);
			}

			private static void writeStandIds(RegistryFriendlyByteBuf buf, List<String> ids, String what) {
				NetworkPayloadValidation.requireOutboundCollectionSize(ids.size(), MAX_SYNCED_STAND_IDS, what);
				buf.writeVarInt(ids.size());
				for (String id : ids) {
					buf.writeUtf(id, MAX_STAND_ID_LENGTH);
				}
			}

			private static List<Double> readDoubleList(RegistryFriendlyByteBuf buf, List<Double> defaults,
					boolean positiveOnly) {
				int count = NetworkPayloadValidation.requireCollectionSize(
						buf.readVarInt(), MAX_SYNCED_DOUBLE_VALUES,
						"synced multiplier");
				List<Double> values = new ArrayList<>(count);
				for (int i = 0; i < count; i++) {
					double value = buf.readDouble();
					if (Double.isFinite(value) && (positiveOnly ? value > 0 : value >= 0)) {
						values.add(value);
					}
				}
				return values.isEmpty() ? defaults : List.copyOf(values);
			}

			private static void writeDoubleList(RegistryFriendlyByteBuf buf, List<Double> values) {
				NetworkPayloadValidation.requireOutboundCollectionSize(
						values.size(), MAX_SYNCED_DOUBLE_VALUES,
						"synced multiplier");
				buf.writeVarInt(values.size());
				for (double value : values) {
					buf.writeDouble(value);
				}
			}
		}
	}

	public static class ConfigValue<T> {
		private final T defaultValue;
		private final Supplier<T> getter;
		private final Consumer<T> setter;
		private T syncedValue;
		private boolean syncedValueSet;

		private ConfigValue(T defaultValue, Supplier<T> getter, Consumer<T> setter) {
			this.defaultValue = defaultValue;
			this.getter = getter;
			this.setter = setter;
		}

		private static <T> ConfigValue<T> fromSpec(ModConfigSpec.ConfigValue<T> value, T defaultValue) {
			return new ConfigValue<>(defaultValue, value::get, null);
		}

		/**
		 * A list of decimals read as Doubles: a whole number written by hand ("resolveLvlPoints = [10, 20]") passes the
		 * list's check but comes back an Integer, which its readers cast to Double. Read once for each list the spec holds.
		 */
		private static ConfigValue<List<? extends Double>> doublesFromSpec(ModConfigSpec.ConfigValue<List<? extends Double>> value,
				List<? extends Double> defaultValue) {
			java.util.concurrent.atomic.AtomicReference<DoublesRead> last = new java.util.concurrent.atomic.AtomicReference<>();
			return new ConfigValue<>(defaultValue, () -> {
				List<?> raw = value.get();
				if (raw == null) {
					return null;
				}
				DoublesRead read = last.get();
				if (read == null || read.raw() != raw) {
					read = new DoublesRead(raw, raw.stream().map(element -> ((Number) element).doubleValue()).toList());
					last.set(read);
				}
				return read.doubles();
			}, null);
		}

		private record DoublesRead(List<?> raw, List<Double> doubles) {}

		private static <T> ConfigValue<T> synced(T defaultValue) {
			return new ConfigValue<>(defaultValue, null, null);
		}

		public T get() {
			if (getter != null) {
				try {
					T value = getter.get();
					return value != null ? value : defaultValue;
				}
				catch (IllegalStateException | NullPointerException e) {
					JojoMod.LOGGER.debug("ROTP common config value was requested before config load; using default.", e);
				}
			}
			return syncedValueSet ? syncedValue : defaultValue;
		}

		public void set(T value) {
			if (setter != null) {
				setter.accept(value);
			}
			else {
				this.syncedValue = value;
				this.syncedValueSet = true;
			}
		}

		public void clearCache() {
			this.syncedValue = null;
			this.syncedValueSet = false;
		}
	}

	private static List<Double> defaultResolveLvlPoints() {
		List<Double> values = new ArrayList<>(ResolveCounter.DEFAULT_MAX_RESOLVE_VALUES.length);
		for (float value : ResolveCounter.DEFAULT_MAX_RESOLVE_VALUES) {
			values.add((double) value);
		}
		return List.copyOf(values);
	}

	private static List<Double> defaultBloodDrainMultiplier() {
		return List.of(0.0D, 1.0D, 1.75D, 2.5D);
	}

	private static List<Double> defaultMaxBloodMultiplier() {
		return List.of(1.0D, 1.0D, 1.0D, 1.0D);
	}

	private static List<Double> defaultBloodTickDown() {
		return List.of(0.13889D, 0.00278D, 0.00278D, 0.0D);
	}

	private static List<Double> defaultBloodHealCost() {
		return List.of(10.0D, 4.0D, 2.0D, 1.0D);
	}

	private static List<Integer> defaultTechniqueSkillRequirements() {
		return List.of(20, 30, 40);
	}

	private static boolean isNonNegativeInteger(Object value) {
		return value instanceof Integer intValue && intValue >= 0;
	}

	private static boolean isPositiveFiniteDouble(Object value) {
		if (value instanceof Double doubleValue) {
			return doubleValue > 0 && Double.isFinite(doubleValue);
		}
		if (value instanceof Integer intValue) {
			return intValue > 0;
		}
		return false;
	}

	private static boolean isTimeStopDurationSeconds(Object value, boolean allowZero) {
		if (!(value instanceof Number number)) {
			return false;
		}
		double seconds = number.doubleValue();
		return Double.isFinite(seconds) && (allowZero ? seconds >= 0.0D : seconds > 0.0D);
	}

	private static int secondsToTicks(Number seconds, int minimum) {
		return Math.clamp(Math.round(seconds.doubleValue() * 20.0D), minimum, Integer.MAX_VALUE);
	}

	// bare paths and 1.16 "jojo:" ids name this mod's Stands
	@Nullable
	static ResourceLocation normalizeStandId(@Nullable String value) {
		ResourceLocation id = value != null ? ResourceLocation.tryParse(value.trim()) : null;
		if (id != null && ("minecraft".equals(id.getNamespace()) || "jojo".equals(id.getNamespace()))) {
			id = ResourceLocation.fromNamespaceAndPath(JojoMod.MOD_ID, id.getPath());
		}
		return id;
	}

	private static boolean isStandIdString(Object value) {
		return value instanceof String string && ResourceLocation.tryParse(string.trim()) != null;
	}

	private static boolean isNonNegativeFiniteDouble(Object value) {
		if (value instanceof Double doubleValue) {
			return doubleValue >= 0 && Double.isFinite(doubleValue);
		}
		if (value instanceof Integer intValue) {
			return intValue >= 0;
		}
		return false;
	}
}
