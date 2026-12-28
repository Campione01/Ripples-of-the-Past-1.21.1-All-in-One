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
 * @param player the player the body looks like, also while this client does not see him, or null for no player
 */
public record ClothesLook(@Nullable LivingEntity owner, boolean slimArms, @Nullable UUID player) {
	public static final ClothesLook NONE = new ClothesLook(null, false);

	public ClothesLook(@Nullable LivingEntity owner, boolean slimArms) {
		this(owner, slimArms, null);
	}

	/** The clothes that player wears now; none while the client does not see him, as nothing else tells it what he wears. */
	public static ClothesLook ofPlayer(@Nullable UUID player, boolean slimArms) {
		var level = Minecraft.getInstance().level;
		LivingEntity owner = level != null && player != null ? level.getPlayerByUUID(player) : null;
		return new ClothesLook(owner, slimArms, player);
	}
}
