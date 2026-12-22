package rotp.core.subsystems.entity_puppetcontrol.mob;

import rotp.core.core.JojoMod;

import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PotionItem;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;

/** What steering a creature ({@link SteeredMob}) means to the world around it. */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class SteeredMobEvents {

	private SteeredMobEvents() {}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void spareWhomTheGuideMayNotHurt(LivingIncomingDamageEvent event) {
		LivingEntity victim = event.getEntity();
		if (!(victim.level() instanceof ServerLevel level)) {
			return;
		}
		Entity cause = event.getSource().getEntity() != null ? event.getSource().getEntity() : event.getSource().getDirectEntity();
		LivingEntity guide = SteeredHarm.guideBehind(level, cause);
		// an explosion set off beside one's own body, and what the creature does to itself, stay real
		if (guide != null && victim != cause && !SteeredHarm.mayHarm(guide, victim)
				&& !(victim == guide && event.getSource().is(DamageTypeTags.IS_EXPLOSION))) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void sparePoisonLikewise(MobEffectEvent.Applicable event) {
		LivingEntity victim = event.getEntity();
		if (victim.level() instanceof ServerLevel level && event.getEffectSource() != null
				&& event.getEffectSource() != victim
				&& event.getEffectInstance().getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
			LivingEntity guide = SteeredHarm.guideBehind(level, event.getEffectSource());
			if (guide != null && !SteeredHarm.mayHarm(guide, victim)) {
				event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
			}
		}
	}

	/** Before the shot is known to any client, so that they all see it fly where it was aimed. */
	@SubscribeEvent
	public static void followWhatItLetsFly(EntityJoinLevelEvent event) {
		if (event.getLevel().isClientSide() || event.loadedFromDisk()
				|| !(event.getEntity() instanceof TraceableEntity shot) || shot instanceof ItemEntity) {
			return;
		}
		Entity owner = shot.getOwner();
		SteeredMob steered = owner != null ? SteeredMob.of(owner) : null;
		if (steered != null && steered.buttons() != null && steered.mob() == owner) {
			SteeredHarm.mark(event.getEntity(), steered.guide());
			if (shot instanceof Projectile projectile) {
				steered.buttons().aim(projectile);
			}
		}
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
