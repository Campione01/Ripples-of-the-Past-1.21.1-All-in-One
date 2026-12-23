package rotp.core.subsystems.entity_puppetcontrol.mob;

import rotp.core.core.JojoMod;
import rotp.core.subsystems.entity_playerwrapper.EntityAsPlayerWrapper;

import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** What a steered creature ({@link SteeredMob}) does otherwise than by itself. */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class SteeredMobEvents {

	private SteeredMobEvents() {}

	/** Before the shot is known to any client, so that they all see it fly where it was aimed. */
	@SubscribeEvent
	public static void aimWhatItLetsFly(EntityJoinLevelEvent event) {
		if (event.getLevel().isClientSide() || event.loadedFromDisk() || !(event.getEntity() instanceof Projectile shot)) {
			return;
		}
		Entity owner = shot.getOwner();
		SteeredMob steered = owner != null ? SteeredMob.of(owner) : null;
		if (steered != null && steered.buttons() != null && steered.mob() == owner) {
			steered.buttons().aim(shot);
		}
	}

	/** Its hands open doors and work buttons and levers; what somebody keeps in a block they leave alone. */
	@SubscribeEvent
	public static void openNothingButDoors(PlayerInteractEvent.RightClickBlock event) {
		if (event.getEntity() instanceof EntityAsPlayerWrapper hands && SteeredMob.of(hands.getEntity()) != null
				&& !isDoorOrSwitch(event.getLevel().getBlockState(event.getPos()))) {
			event.setUseBlock(TriState.FALSE);
		}
	}

	private static boolean isDoorOrSwitch(BlockState state) {
		return state.is(BlockTags.DOORS) || state.is(BlockTags.TRAPDOORS) || state.is(BlockTags.FENCE_GATES)
				|| state.is(BlockTags.BUTTONS) || state.getBlock() instanceof LeverBlock;
	}

	/** Drunk or eaten by a creature a potion would never run out, and a bowl, a bottle or a bucket would be gone. */
	@SubscribeEvent
	public static void leaveWhatAPlayerIsLeftWith(LivingEntityUseItemEvent.Finish event) {
		LivingEntity body = event.getEntity();
		SteeredMob steered = body.level().isClientSide() ? null : SteeredMob.of(body);
		if (steered == null || steered.mob() != body || steered.buttons() == null
				|| steered.buttons().isLentPotion(event.getResultStack())) {
			return;
		}
		ItemStack before = event.getItem();
		ItemStack after = event.getResultStack();
		if (before.getItem() instanceof PotionItem && ItemStack.matches(before, after)) {
			after.shrink(1);
		}
		ItemStack remainder = remainderOf(before);
		boolean used = after.isEmpty() || ItemStack.isSameItemSameComponents(before, after) && after.getCount() < before.getCount();
		if (remainder.isEmpty() || !used) {
			return;
		}
		if (after.isEmpty()) {
			event.setResultStack(remainder);
		}
		else {
			body.spawnAtLocation(remainder);
		}
	}

	private static ItemStack remainderOf(ItemStack used) {
		if (used.getItem() instanceof PotionItem) {
			return new ItemStack(Items.GLASS_BOTTLE);
		}
		FoodProperties food = used.get(DataComponents.FOOD);
		if (food != null && food.usingConvertsTo().isPresent()) {
			return food.usingConvertsTo().get().copy();
		}
		return used.getCraftingRemainingItem();
	}
}
