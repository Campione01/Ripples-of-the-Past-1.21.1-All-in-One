package rotp.core.api.creature;

import java.util.HashMap;
import java.util.Map;

import com.mojang.serialization.Codec;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.FlyingAnimal;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.CrossbowAttackMob;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.DataMapsUpdatedEvent;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeforms;
import rotp.core.impl.stands.goldexperience.LifeformBudgetConfig;
import rotp.core.subsystems.creature.LifeClassification;
import rotp.core.util.functions.AttributeUtil;
import rotp.core.util.mc.entitysubtype.EntitySubtype;
import rotp.core.util.mc.entitysubtype.EntityTypeToInstance;

@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class LifeformPoints {
	public static final int MAX_POINTS = 36;
	public static final int FLYING = 1;
	public static final int RANGED = 2;
	public static final int EXPLOSIVE = 4;
	public static final Codec<Integer> POINTS_CODEC = Codec.intRange(1, MAX_POINTS)
			.fieldOf("points").codec();
	public static final DataMapType<EntityType<?>, Integer> OVERRIDES = DataMapType.builder(
			JojoMod.resLoc("lifeform_points"), Registries.ENTITY_TYPE, POINTS_CODEC).synced(POINTS_CODEC, false).build();

	private static final TagKey<EntityType<?>> FLYING_TYPES = trait("flying");
	private static final TagKey<EntityType<?>> RANGED_TYPES = trait("ranged");
	private static final TagKey<EntityType<?>> EXPLOSIVE_TYPES = trait("explosive");
	private static final Map<String, Breakdown> CACHE = new HashMap<>();
	private static MinecraftServer cachedServer;
	private static long cachedRevision = -1;

	private LifeformPoints() {}

	public record Breakdown(double width, double height, double health, double attack, double armor, int traits,
			double score, int points, boolean overridden) {}

	public static int of(EntitySubtype<?> kind, ServerLevel level) {
		return breakdown(kind, level).points();
	}

	public static Breakdown breakdown(EntitySubtype<?> kind, ServerLevel level) {
		MinecraftServer server = level.getServer();
		long revision = LifeClassification.revision();
		if (cachedServer != server || cachedRevision != revision) {
			CACHE.clear();
			cachedServer = server;
			cachedRevision = revision;
		}
		return CACHE.computeIfAbsent(kind.getId().toString(), key -> measure(kind, server.overworld()));
	}

	public static int copyPoints(int basePoints, boolean hasStand) {
		return hasStand ? Math.min(MAX_POINTS, (int) Math.round(basePoints * config().standFactor.get())) : basePoints;
	}

	private static Breakdown measure(EntitySubtype<?> kind, ServerLevel level) {
		Entity probe = EntityTypeToInstance.getEntityInstance(kind, level);
		var type = kind.vanillaType;
		double width = probe != null ? probe.getBbWidth() : type.getWidth();
		double height = probe != null ? probe.getBbHeight() : type.getHeight();
		double health = probe instanceof LivingEntity living ? AttributeUtil.getValueOrDefault(living, Attributes.MAX_HEALTH, 20.0) : 20.0;
		if (probe instanceof AbstractHorse && health == 53.0) health = 30.0;
		double attack = GoldExperienceLifeforms.getAttackStrength(probe);
		double armor = probe instanceof LivingEntity living ? AttributeUtil.getValueOrDefault(living, Attributes.ARMOR, 0.0) : 0.0;
		width = nonnegative(width, 1.0);
		height = nonnegative(height, 1.0);
		health = nonnegative(health, 20.0);
		attack = nonnegative(attack, 0.0);
		armor = nonnegative(armor, 0.0);
		var config = config();
		int traits = traits(type, probe);
		double score = config.scoreFactor.get() * Math.sqrt(width * width * height) * Math.sqrt(health)
				* (1.0 + attack / 20.0) * (1.0 + armor / 20.0);
		if ((traits & FLYING) != 0) score *= config.flyingFactor.get();
		if ((traits & RANGED) != 0) score *= config.rangedFactor.get();
		if ((traits & EXPLOSIVE) != 0) score *= config.explosiveFactor.get();
		double points = score;
		if (score >= config.mediumScore.get()) {
			points = config.mediumPoints.get() + Math.max(0.0, score - config.mediumPoints.get()) * config.excessFactor.get();
		}
		Integer fixed = type.builtInRegistryHolder().getData(OVERRIDES);
		int rounded = fixed != null ? fixed : (int) Math.round(Mth.clamp(points, 1.0, config.kindMax.get()));
		return new Breakdown(width, height, health, attack, armor, traits, score, rounded, fixed != null);
	}

	private static int traits(EntityType<?> type, Entity probe) {
		int flags = 0;
		if (type.is(FLYING_TYPES) || probe instanceof FlyingAnimal || probe instanceof FlyingMob) flags |= FLYING;
		if (type.is(RANGED_TYPES) || probe instanceof RangedAttackMob || probe instanceof CrossbowAttackMob) flags |= RANGED;
		if (type.is(EXPLOSIVE_TYPES) || probe instanceof Creeper) flags |= EXPLOSIVE;
		return flags;
	}

	private static double nonnegative(double value, double fallback) {
		return Double.isFinite(value) ? Math.max(0.0, value) : fallback;
	}

	private static TagKey<EntityType<?>> trait(String name) {
		ResourceLocation id = JojoMod.resLoc("lifeform_traits/" + name);
		return TagKey.create(Registries.ENTITY_TYPE, id);
	}

	private static LifeformBudgetConfig config() {
		return LifeformBudgetConfig.get();
	}

	@SubscribeEvent
	public static void registerMap(RegisterDataMapTypesEvent event) {
		event.register(OVERRIDES);
	}

	@SubscribeEvent
	public static void onDataMapsUpdated(DataMapsUpdatedEvent event) {
		if (event.getCause() == DataMapsUpdatedEvent.UpdateCause.SERVER_RELOAD && event.getRegistryKey().equals(Registries.ENTITY_TYPE)) {
			LifeClassification.invalidate();
		}
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent event) {
		if (cachedServer == event.getServer()) {
			cachedServer = null;
			CACHE.clear();
		}
	}
}
