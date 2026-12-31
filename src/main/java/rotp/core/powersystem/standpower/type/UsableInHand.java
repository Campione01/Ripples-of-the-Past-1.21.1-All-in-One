package rotp.core.powersystem.standpower.type;

import rotp.core.core.JojoMod;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;

/**
 * Items whose right click the arms' mode leaves to the player (owner, R778 #808: food, a shield, a bow, a potion, a block):
 * those with a use of their own, whatever mod they are from. No client class here, so server gametests can run it.
 */
public final class UsableInHand {
	private static final ClassValue<Boolean> USED_IN_THE_AIR = overrides("use", Level.class, Player.class, InteractionHand.class);
	private static final ClassValue<Boolean> USED_ON_BLOCKS = overrides("useOn", UseOnContext.class);
	private static final ClassValue<Boolean> USED_ON_MOBS = overrides("interactLivingEntity",
			ItemStack.class, Player.class, LivingEntity.class, InteractionHand.class);

	private UsableInHand() {}

	/** @param aimedAt what the user has under the crosshair in reach: a block or a name tag has a use only there */
	public static boolean hasUse(LivingEntity user, HitResult.Type aimedAt) {
		return hasUse(user.getMainHandItem(), user, aimedAt) || hasUse(user.getOffhandItem(), user, aimedAt);
	}

	private static boolean hasUse(ItemStack stack, LivingEntity user, HitResult.Type aimedAt) {
		if (stack.isEmpty()) {
			return false;
		}
		Class<?> item = stack.getItem().getClass();
		return stack.getUseDuration(user) > 0 || stack.getUseAnimation() != UseAnim.NONE || USED_IN_THE_AIR.get(item)
				|| aimedAt == HitResult.Type.BLOCK && USED_ON_BLOCKS.get(item)
				|| aimedAt == HitResult.Type.ENTITY && USED_ON_MOBS.get(item);
	}

	private static ClassValue<Boolean> overrides(String method, Class<?>... parameters) {
		return new ClassValue<>() {
			@Override
			protected Boolean computeValue(Class<?> item) {
				try {
					return item.getMethod(method, parameters).getDeclaringClass() != Item.class;
				}
				catch (NoSuchMethodException | LinkageError e) {
					// an item class that cannot be looked into keeps its click, as without the Stand; computed once a class
					JojoMod.getLogger().warn("Cannot tell whether {} has a use of its own", item.getName(), e);
					return true;
				}
			}
		};
	}
}
