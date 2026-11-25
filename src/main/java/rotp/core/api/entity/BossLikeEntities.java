package rotp.core.api.entity;

import rotp.core.init.ModEntityTypeTags;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.common.Tags;

/**
 * The beings treated as bosses wherever a rule leaves bosses out (Gold Experience's creatures, an add-on's own): the
 * common tag {@code c:bosses}, the Ender Dragon, the Wither, the Warden, the Elder Guardian, and the entity type tag
 * {@code jojo_ripples:boss_like} (empty, for packs). One set, so the rules cannot drift apart.
 */
public final class BossLikeEntities {
	private BossLikeEntities() {}

	public static boolean is(EntityType<?> type) {
		return type == EntityType.ENDER_DRAGON || type == EntityType.WITHER || type == EntityType.WARDEN
				|| type == EntityType.ELDER_GUARDIAN || type.is(Tags.EntityTypes.BOSSES)
				|| type.is(ModEntityTypeTags.BOSS_LIKE);
	}

	public static boolean is(Entity entity) {
		return is(entity.getType());
	}
}
