package rotp.core.impl.stands.goldexperience;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreaturePanels;
import rotp.core.api.creature.FollowerMode;
import rotp.core.api.creature.FollowerRow;
import rotp.core.subsystems.creature.CoreBondProviders;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/**
 * A Gold Experience user's lifeforms on his overall follower panel (CreaturePanels' roster source), from his records:
 * the counting ones his panel does not find near him (elsewhere, unloaded, still forming), which take no orders there,
 * and the permanent ones, view only (the owner: 永久的，原生AI，不可還原，面板中僅可查看，可從面板移除).
 */
@ApiStatus.Internal
public final class GoldExperienceFollowerRows {
	private GoldExperienceFollowerRows() {}

	public static List<FollowerRow> rows(ServerPlayer owner) {
		List<FollowerRow> rows = new ArrayList<>();
		for (GoldExperienceLifeformRoster.Row row : GoldExperienceLifeformRoster.allRows(owner)) {
			Entity here = owner.serverLevel().getEntity(row.id());
			if (here != null && !here.isAlive()) {
				here = null;
			}
			if (row.counts() && here instanceof Mob mob && CreatureBonds.isBondedTo(mob, owner.getUUID())
					&& CreaturePanels.profileFor(owner, mob) != null) {
				rows.add(CreaturePanels.rowOf(owner, mob));
				continue;
			}
			ResourceLocation type = row.type() != null ? row.type()
					: here != null ? BuiltInRegistries.ENTITY_TYPE.getKey(here.getType()) : null;
			if (type == null) {
				continue;
			}
			boolean permanent = !row.counts();
			float health = here instanceof LivingEntity living ? living.getHealth() : 0.0F;
			float maxHealth = here instanceof LivingEntity living ? living.getMaxHealth() : 0.0F;
			ResourceLocation dimension = row.dimension() != null ? row.dimension() : owner.level().dimension().location();
			Vec3 pos = row.pos() != null ? row.pos() : owner.position();
			long bondLeft = permanent ? -1L : row.geneCopyTicksLeft() >= 0 ? row.geneCopyTicksLeft()
					: Math.max(0L, GECreatedLifeformEffect.COUNTED_TICKS - row.age());
			// a counting one listed here is one the panel cannot order now; a permanent one is never ordered
			rows.add(new FollowerRow(row.id(), here != null ? here.getId() : -1, type, row.name(),
					CoreBondProviders.GOLD_EXPERIENCE, health, maxHealth, dimension, pos, permanent && here != null, false,
					FollowerMode.IDLE, null, List.of(), List.of(), 0, false, row.age(), bondLeft, permanent,
					row.standId(), row.standResolveLevel(), row.geneCopyTicksLeft(), row.lifeformPoints()));
		}
		return rows;
	}

	/** Takes his permanent lifeform off the panel (its record ends); a counting one stays. */
	public static boolean forget(ServerPlayer owner, UUID id) {
		return GoldExperienceLifeformRoster.forget(owner, id) == GoldExperienceLifeformRoster.Answer.FORGOTTEN;
	}
}
