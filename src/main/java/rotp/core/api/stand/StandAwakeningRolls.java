package rotp.core.api.stand;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/** Server-side lifetime rolls for passive Stand awakening. Source IDs are independent across add-ons. */
public final class StandAwakeningRolls {
	private static final String ROLLS = "jojo_ripples:passive_awakening_rolls";

	private StandAwakeningRolls() {}

	/** For effects that can be refused, check first and record only after the infection takes hold. */
	public static boolean hasRolled(LivingEntity entity, ResourceLocation source) {
		CompoundTag data = entity.getPersistentData();
		CompoundTag owner = entity instanceof Player ? data.getCompound(Player.PERSISTED_NBT_TAG) : data;
		return owner.getCompound(ROLLS).getBoolean(source.toString());
	}

	/** Claims a source before drawing. A failed draw still spends the attempt. */
	public static boolean tryFirstRoll(LivingEntity entity, ResourceLocation source) {
		if (entity.level().isClientSide()) return false;
		CompoundTag data = entity.getPersistentData();
		CompoundTag owner = entity instanceof Player ? data.getCompound(Player.PERSISTED_NBT_TAG) : data;
		CompoundTag rolls = owner.getCompound(ROLLS);
		String key = source.toString();
		if (rolls.getBoolean(key)) return false;
		rolls.putBoolean(key, true);
		owner.put(ROLLS, rolls);
		if (entity instanceof Player) data.put(Player.PERSISTED_NBT_TAG, owner);
		return true;
	}
}
