package rotp.core.api.client.render;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;

/**
 * Whose clothes a body is drawn in.
 *
 * @param owner the entity whose worn clothes are drawn, or null for none
 * @param slimArms whether the arms under the sleeves are slim ones
 */
public record ClothesLook(@Nullable LivingEntity owner, boolean slimArms) {
	public static final ClothesLook NONE = new ClothesLook(null, false);

	/** The clothes that player wears now; none while the client does not see him, as nothing else tells it what he wears. */
	public static ClothesLook ofPlayer(@Nullable UUID player, boolean slimArms) {
		var level = Minecraft.getInstance().level;
		LivingEntity owner = level != null && player != null ? level.getPlayerByUUID(player) : null;
		return owner != null ? new ClothesLook(owner, slimArms) : NONE;
	}
}
