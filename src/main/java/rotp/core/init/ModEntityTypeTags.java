package rotp.core.init;

import rotp.core.core.JojoMod;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;

public class ModEntityTypeTags {
	public static final TagKey<EntityType<?>> VAMPIRE_CAN_DRAIN = create("vampire_can_drain");
	public static final TagKey<EntityType<?>> VAMPIRE_CANNOT_DRAIN = create("vampire_cannot_drain");
	// JojoDefinitions: beside its classes, who bleeds, and who is a person for whoever drinks blood (a person bleeds too)
	public static final TagKey<EntityType<?>> CAN_BLEED = create("can_bleed");
	public static final TagKey<EntityType<?>> PEOPLE = create("people");
	// 1.16 ModTags: datapack overrides for JojoDefinitions.isAffectedByHamon
	public static final TagKey<EntityType<?>> HAMON_DAMAGE = create("hamon_damage");
	public static final TagKey<EntityType<?>> NO_HAMON_DAMAGE = create("no_hamon_damage");
	// MobAiPause: types never paused
	public static final TagKey<EntityType<?>> NEVER_AI_PAUSED = create("never_ai_paused");
	// StandNullificationEvent: what the core's answer must not discard: the non-Stand powers' projectiles (owner Q8), and
	// Whitesnake's thrown disc, whose disc stays (owner decision 2) and which only its own end drops
	// (rotp_whitesnake:disc, optional)
	public static final TagKey<EntityType<?>> NULLIFICATION_EXEMPT = create("nullification_exempt");
	// BossLikeEntities: packs' own bosses, beside c:bosses and the vanilla four
	public static final TagKey<EntityType<?>> BOSS_LIKE = create("boss_like");

	private static TagKey<EntityType<?>> create(String path) {
		return TagKey.create(Registries.ENTITY_TYPE, JojoMod.resLoc(path));
	}
}
