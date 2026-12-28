package rotp.core.api.stand;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import rotp.core.JojoModConfig;
import rotp.core.JojoModConfig.BodyScale;
import rotp.core.mixin.entity_like_player.npc.LivingEntityAccessor;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.scale.BodyScaleMath;
import rotp.core.subsystems.scale.MaidMarriageStageDetector;
import rotp.core.subsystems.scale.PehkuiScaleBridge;

/** Physical size is independent of pose, Stand strength loss over distance and temporary hitbox disguises. */
public final class StandUserSize {
	public static final float HUMAN_REF_WIDTH = 0.6F;
	public static final float HUMAN_REF_HEIGHT = 1.8F;

	public record Snapshot(float visualScale, float reachScale, float moveSizeScale, float projectileScale,
			float fxScale, float rangeScale, float movementSpeedScale, float statScale, float bodyScale,
			float bodyHealthScale, float juvenileVisualScale, boolean juvenile) {}

	public static final Snapshot IDENTITY = new Snapshot(1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, false);
	// add-ons register from common setup, which NeoForge runs for all mods at once
	private static final List<StandScaleContributor> CONTRIBUTORS = new CopyOnWriteArrayList<>();

	private StandUserSize() {}

	public static void registerContributor(StandScaleContributor contributor) {
		CONTRIBUTORS.add(contributor);
	}

	/** A contributor supplies its own positive shrink factor, not the combined size of the user. */
	public static final class Builder {
		private float stand = 1, body = 1, health = 1;
		private float juvenileVisual = 1, juvenileStat = 1;
		private boolean juvenile;
		private ResourceLocation recoveryLock;

		private Builder() {}

		public void exemptStandShrink(float factor) {
			stand *= factor;
		}

		public void exemptBodyHealthShrink(float factor) {
			health *= factor;
		}

		public void exemptAllShrink(float factor) {
			exemptStandShrink(factor);
			exemptBodyHealthShrink(factor);
			body *= factor;
		}

		public void lockScaleRecovery(ResourceLocation id) {
			recoveryLock = id;
		}

		public void setJuvenile(boolean juvenile, float visualScale, float statScale) {
			this.juvenile = juvenile;
			juvenileVisual = juvenile ? visualScale : 1;
			juvenileStat = juvenile ? statScale : 1;
		}
	}

	private static BodyScale settings(LivingEntity user) {
		return JojoModConfig.getCommonConfigInstance(user.level().isClientSide()).standBodyScale;
	}

	private static boolean powered(LivingEntity user) {
		PlayerPower power = PlayerPower.get(user);
		return power != null && power.hasPower() || StandSlots.holdsAnyStand(user);
	}

	private static Builder context(LivingEntity user, BodyScale config) {
		Builder result = new Builder();
		if (powered(user)) {
			int stage = MaidMarriageStageDetector.stage(user);
			if (stage >= 0) {
				result.setJuvenile(true, config.stage(config.maidMarriageStageVisualScales, stage),
						config.stage(config.maidMarriageStageStatScales, stage));
			}
			else if (user.isBaby()) {
				float age = user.getAgeScale();
				result.setJuvenile(true, age > 0 ? age : config.vanillaBabyVisualScale.get().floatValue(),
						config.vanillaBabyStatScale.get().floatValue());
			}
		}
		for (var contributor : CONTRIBUTORS) contributor.contribute(user, result);
		return result;
	}

	/** The user's own stats and size. Stand-specific exemptions never exempt the user's body. */
	public static Snapshot of(@Nullable LivingEntity user) {
		if (user == null) return IDENTITY;
		if (user instanceof StandEntity stand) return of(stand);
		return measure(user, Measurement.STAND);
	}

	/** The living tick only needs the body factors, never pose dimensions or a Stand's species bonus. */
	public static Snapshot body(LivingEntity user) {
		return measure(user, Measurement.BODY);
	}

	/** Block ranks use the complete physical shrink, even when the source preserves combat or health. */
	static float blockBreakingStatScale(LivingEntity user) {
		return measure(user, Measurement.BLOCK_BREAKING).statScale();
	}

	private static float directScale(LivingEntity user) {
		return user.getScale() * PehkuiScaleBridge.baseScale(user);
	}

	/** Physical size before stat floors, species bonuses and ability-specific stat exemptions. */
	public static float physicalScale(LivingEntity user, Snapshot body) {
		return directScale(user) * body.juvenileVisualScale();
	}

	private enum Measurement { BODY, STAND, BLOCK_BREAKING }

	private static Snapshot measure(LivingEntity user, Measurement measurement) {
		BodyScale config = settings(user);
		if (!config.enableBodyScale.get()) return IDENTITY;
		boolean bodyOnly = measurement == Measurement.BODY;
		float direct = directScale(user);
		if (bodyOnly && direct == 1 && CONTRIBUTORS.isEmpty() && !powered(user)) return IDENTITY;
		Builder context = context(user, config);
		double floor = config.statShrinkFloor.get();
		double knee = config.growthSoftCap.get();
		double overflow = config.growthSoftOverflow.get();
		float body = BodyScaleMath.stats(direct / context.body, 1, context.juvenileStat, 1, floor, knee, overflow);
		float health = context.health == context.body ? body
				: BodyScaleMath.stats(direct / context.health, 1, context.juvenileStat, 1, floor, knee, overflow);
		if (bodyOnly) {
			if (body == 1 && health == 1 && !context.juvenile) return IDENTITY;
			return new Snapshot(1, 1, 1, 1, 1, 1, 1, 1, body, health, context.juvenileVisual, context.juvenile);
		}
		EntityDimensions dimensions = ((LivingEntityAccessor) user).jojo_ripples$defaultDimensions(Pose.STANDING);
		double species = Math.sqrt((dimensions.width() / HUMAN_REF_WIDTH) * (dimensions.height() / HUMAN_REF_HEIGHT))
				/ user.getAgeScale();
		double large = BodyScaleMath.largeSpecies(species, config.largeSpeciesThreshold.get());
		double innate = config.speciesScalesStandSize.get() ? Math.min(species, 1) * large : 1;
		double longRange = config.speciesScalesStandSize.get() ? large : 1;
		double raw = innate * context.juvenileVisual * direct;
		double small = config.speciesScalesStandStats.get() ? Math.clamp(species, floor, 1) : 1;
		float statSize = measurement == Measurement.BLOCK_BREAKING ? direct : direct / context.stand;
		float stats = BodyScaleMath.stats(statSize, large, context.juvenileStat, small, floor, knee, overflow);
		float reach = ruler(raw, config.reachAndMoveExponent.get(), config.reachAndMoveScaleMin.get(),
				config.reachAndMoveScaleMax.get());
		return new Snapshot((float) Math.clamp(raw, config.standScaleMin.get(), config.standScaleMax.get()),
				reach, reach,
				ruler(raw, config.projectileExponent.get(), config.projectileScaleMin.get(), config.projectileScaleMax.get()),
				(float) Math.clamp(raw, config.fxScaleMin.get(), config.fxScaleMax.get()),
				ruler(longRange * context.juvenileVisual * direct, config.rangeExponent.get(),
						config.rangeScaleMin.get(), config.rangeScaleMax.get()),
				ruler(raw, config.standSpeedExponent.get(), config.standSpeedScaleMin.get(), config.standSpeedScaleMax.get()),
				stats, body, health, context.juvenileVisual, context.juvenile);
	}

	private static float ruler(double raw, double exponent, double min, double max) {
		return (float) Math.clamp(Math.pow(raw, exponent), min, max);
	}

	public static Snapshot of(@Nullable StandEntity stand) {
		if (stand == null || stand.getUser() == null) return IDENTITY;
		StandPower power = stand.getUserPower();
		StandType type = power != null ? power.getPowerType() : null;
		ResourceLocation id = stand.getStandType();
		if (id != null && (type == null || !id.equals(type.getId()))) type = StandType.fromId(id);
		return type != null && type.isExemptFromBodyScale() ? IDENTITY : of(stand.getUser());
	}

	/** Use for a Stand move originating from its user, including an extra slot's action. */
	public static Snapshot stand(@Nullable LivingEntity user) {
		if (user == null || user instanceof StandEntity) return of(user);
		StandPower power = StandPower.get(user);
		return power != null && power.hasPower() && power.getPowerType().isExemptFromBodyScale()
				? IDENTITY : of(user);
	}

	public static Snapshot power(@Nullable LivingEntity user) {
		if (user == null || !settings(user).scaleNonStandPowers.get()) return IDENTITY;
		Snapshot s = of(user);
		if (settings(user).scaleNonStandSkillDamage.get() || s.statScale == 1) return s;
		return new Snapshot(s.visualScale, s.reachScale, s.moveSizeScale, s.projectileScale, s.fxScale, s.rangeScale,
				s.movementSpeedScale, 1, s.bodyScale, s.bodyHealthScale, s.juvenileVisualScale, s.juvenile);
	}

	public static float moveSizeScale(LivingEntity user) {
		return stand(user).moveSizeScale;
	}

	public static float giantClearance() {
		var server = ServerLifecycleHooks.getCurrentServer();
		return JojoModConfig.getCommonConfigInstance(server == null || !server.isSameThread())
				.standBodyScale.giantClearance.get().floatValue();
	}

	public static double approachDistance(LivingEntity user, double base) {
		BodyScale c = settings(user);
		return Math.clamp(base * stand(user).reachScale, c.approachDistanceMin.get(), c.approachDistanceMax.get());
	}

	public static float mobTargetScale(LivingEntity user) {
		BodyScale c = settings(user);
		return (float) Math.clamp((double) stand(user).rangeScale, c.mobTargetScaleMin.get(), c.mobTargetScaleMax.get());
	}

	public static float comboScale(LivingEntity user) {
		BodyScale c = settings(user);
		return (float) Math.clamp((double) stand(user).reachScale, c.comboScaleMin.get(), c.comboScaleMax.get());
	}

	/** Server only. A caller pays energy only for a true result. An overwrite locks every recovery source. */
	public static boolean stepTowardNaturalSize(LivingEntity user, float maxStep) {
		BodyScale config = settings(user);
		if (user.level().isClientSide() || maxStep <= 0 || !config.enableBodyScale.get()
				|| context(user, config).recoveryLock != null) return false;
		for (var contributor : CONTRIBUTORS) {
			if (contributor.stepScaleRecovery(user, maxStep)) return true;
		}
		if (PehkuiScaleBridge.step(user, maxStep)) return true;
		AttributeInstance scale = user.getAttribute(Attributes.SCALE);
		if (scale == null || scale.getBaseValue() == 1) return false;
		double next = BodyScaleMath.towardOne(scale.getBaseValue(), maxStep);
		if (next == scale.getBaseValue()) return false;
		scale.setBaseValue(next);
		return true;
	}
}
