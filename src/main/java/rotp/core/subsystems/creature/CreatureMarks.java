package rotp.core.subsystems.creature;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.creature.Bond;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureDisguise;
import rotp.core.api.creature.CreatureOutlines;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.mobcontrol.MobControlState;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;

/**
 * Keeps each creature's {@link CreatureMark} in step on the server: a creature whose bond has a theme colour
 * (CreatureOutlines) is marked for its owner while the bond lasts; a Gold Experience lifeform that became permanent has
 * no bond, so no mark.
 */
@ApiStatus.Internal
public final class CreatureMarks {
	public static final int REFRESH_INTERVAL = 20;

	private CreatureMarks() {}

	public static void requestRefresh(Mob mob) {
		if (!mob.level().isClientSide()) {
			MobControlState.get(mob).markDirty = true;
		}
	}

	/** At the end of the mob's tick: when asked, and every second in any case. */
	public static void afterTick(Mob mob, MobControlState state) {
		if (state.markDirty || (mob.tickCount + mob.getId()) % REFRESH_INTERVAL == 0) {
			refresh(mob, state);
		}
	}

	public static void refresh(Mob mob, MobControlState state) {
		state.markDirty = false;
		CreatureMark wanted = wanted(mob);
		CreatureMark held = mob.getExistingDataOrNull(ModDataAttachmentTypes.CREATURE_MARK);
		if (wanted == null) {
			if (held != null) {
				mob.removeData(ModDataAttachmentTypes.CREATURE_MARK);
			}
		}
		else if (!wanted.equals(held)) {
			mob.setData(ModDataAttachmentTypes.CREATURE_MARK, wanted);
		}
	}

	@Nullable
	public static CreatureMark wanted(Mob mob) {
		Bond bond = CreatureBonds.bondOf(mob);
		if (bond == null) {
			return null;
		}
		Integer rgb = CreatureOutlines.themeOf(bond.source());
		if (rgb == null) {
			return null;
		}
		boolean disguised = CreatureDisguise.isDisguised(mob);
		BlockPos block = null;
		int entity = -1;
		if (disguised) {
			CreatureDisguise.HidingPlace place = CreatureDisguise.hidingPlace(mob);
			if (place != null) {
				block = place.block();
				entity = place.entityId();
			}
		}
		return new CreatureMark(bond.owner(), rgb, disguised, block, entity);
	}
}
