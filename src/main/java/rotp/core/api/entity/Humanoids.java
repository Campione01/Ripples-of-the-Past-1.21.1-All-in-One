package rotp.core.api.entity;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.AbstractIllager;
import net.minecraft.world.entity.monster.CrossbowAttackMob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.npc.Npc;
import net.minecraft.world.item.trading.Merchant;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.LifeformBudgetConfig;
import rotp.core.util.mc.entitysubtype.EntitySubtype;
import rotp.core.util.mc.entitysubtype.EntityTypeToInstance;

/** Humanoid signals of a kind's blank server-side instance. */
public final class Humanoids {
	public static final TagKey<EntityType<?>> HUMANOID = TagKey.create(Registries.ENTITY_TYPE, JojoMod.resLoc("humanoid"));
	public static final TagKey<EntityType<?>> NOT_HUMANOID = TagKey.create(Registries.ENTITY_TYPE, JojoMod.resLoc("not_humanoid"));
	private static final double EPSILON = 1.0E-4;

	private Humanoids() {}

	public enum Signal {
		NONE, NOT_HUMANOID_TAG, HUMANOID_TAG, H1, H2, H3, H4;

		public boolean humanoid() {
			return this != NONE && this != NOT_HUMANOID_TAG;
		}
	}

	public static boolean is(EntityType<?> type, ServerLevel level) {
		return signal(type, level).humanoid();
	}

	public static Signal signal(EntityType<?> type, ServerLevel level) {
		return signal(EntitySubtype.base(type), level);
	}

	public static Signal signal(EntitySubtype<?> kind, ServerLevel level) {
		if (kind.vanillaType.is(NOT_HUMANOID)) return Signal.NOT_HUMANOID_TAG;
		if (kind.vanillaType.is(HUMANOID)) return Signal.HUMANOID_TAG;
		if (!(EntityTypeToInstance.getEntityInstance(kind, level) instanceof Mob mob)) return Signal.NONE;
		if (mob instanceof AbstractVillager || mob instanceof AbstractIllager || mob instanceof Witch || mob instanceof AbstractPiglin) {
			return Signal.H1;
		}
		if (mob instanceof Merchant || mob instanceof Npc) return Signal.H2;
		if (!hasHumanShape(mob)) return Signal.NONE;
		if (hasHumanBehaviour(mob)) return Signal.H3;
		return !(mob instanceof Animal || mob instanceof Enemy || mob instanceof AbstractGolem) ? Signal.H4 : Signal.NONE;
	}

	public static boolean unclassifiedHostile(EntityType<?> type, ServerLevel level) {
		return signal(type, level) == Signal.NONE
				&& EntityTypeToInstance.getEntityInstance(EntitySubtype.base(type), level) instanceof Mob mob
				&& mob instanceof Enemy && hasHumanShape(mob) && !hasHumanBehaviour(mob);
	}

	private static boolean hasHumanShape(Mob mob) {
		var config = LifeformBudgetConfig.get();
		double width = mob.getBbWidth();
		double height = mob.getBbHeight();
		return width <= config.humanoidWidth.get() + EPSILON
				&& height >= config.humanoidMinHeight.get() - EPSILON
				&& height <= config.humanoidMaxHeight.get() + EPSILON
				&& height >= config.humanoidHeightRatio.get() * width - EPSILON;
	}

	private static boolean hasHumanBehaviour(Mob mob) {
		return mob instanceof OwnableEntity || mob instanceof InventoryCarrier || mob instanceof CrossbowAttackMob
				|| mob.getNavigation() instanceof GroundPathNavigation navigation && navigation.getNodeEvaluator().canOpenDoors();
	}
}
