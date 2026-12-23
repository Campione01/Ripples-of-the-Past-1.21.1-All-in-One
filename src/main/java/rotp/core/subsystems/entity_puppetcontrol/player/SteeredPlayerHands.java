package rotp.core.subsystems.entity_puppetcontrol.player;

import javax.annotation.Nullable;

import rotp.core.item.KnifeItem;
import rotp.core.item.MolotovItem;
import rotp.core.item.StoneMaskItem;
import rotp.core.subsystems.entity_puppetcontrol.BodyCrosshair;
import rotp.core.subsystems.entity_puppetcontrol.SteeredHarm;
import rotp.core.subsystems.entity_puppetcontrol.StrengthFromWithin;
import rotp.core.subsystems.entity_puppetcontrol.client.SteeredBodyRestPacket;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.ExperienceBottleItem;
import net.minecraft.world.item.FireworkRocketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.item.WindChargeItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The two buttons of the one inside a player's body, made with what that player has in their hands, as vanilla's server
 * makes them for a client. The left one only strikes, blocks are left alone. Server thread.
 */
final class SteeredPlayerHands {
	private static final float AIM_MARGIN_BLOCKS = 0.3F;
	/** As far as vanilla's server trusts what a client says it struck. */
	private static final double REACH_SLACK_BLOCKS = 1.0D;
	/** As vanilla's client lets a held button use something again. */
	private static final int USE_AGAIN_TICKS = 4;

	private final SteeredPlayer steered;
	private final ServerPlayer body;
	private boolean leftPressed;
	private boolean leftHeld;
	private boolean rightPressed;
	private boolean rightHeld;
	private int aimedId = SteeredPlayerKeysPacket.NOBODY;
	private int useAgainTicks;
	/** It draws, raises or aims something for its guide. */
	private boolean uses;

	SteeredPlayerHands(SteeredPlayer steered) {
		this.steered = steered;
		this.body = steered.body();
	}

	/** A press shorter than a tick still counts, however many of these come in one. */
	void hear(SteeredPlayerKeysPacket said) {
		leftPressed |= said.pressesLeft();
		leftHeld = said.holdsLeft();
		rightPressed |= said.pressesRight();
		rightHeld = said.holdsRight();
		aimedId = said.aimedId();
	}

	boolean usesSomething() {
		return uses && body.isUsingItem();
	}

	void act() {
		useAgainTicks = Math.max(useAgainTicks - 1, 0);
		if (usesSomething()) {
			if (!rightHeld) {
				release();
			}
		}
		else if (!body.isUsingItem()) {
			uses = false;
			left();
			right();
		}
		leftPressed = false;
		rightPressed = false;
	}

	/** Whatever it draws or raises for its guide sinks, and nothing is shot. */
	void letGo() {
		if (usesSomething()) {
			body.stopUsingItem();
		}
		uses = false;
		leftPressed = false;
		leftHeld = false;
		rightPressed = false;
		rightHeld = false;
	}

	// a press strikes at once with the strength there is; a held button strikes whoever comes into reach, in full strength
	private void left() {
		if (!leftPressed && !(leftHeld && body.getAttackStrengthScale(0.5F) >= 1.0F)) {
			return;
		}
		LivingEntity being = inFront();
		if (being != null && SteeredHarm.mayHarm(steered.guide(), being)) {
			steered.act(() -> StrengthFromWithin.lend(body, () -> {
				body.attack(being);
				return being;
			}));
			struck();
		}
		else if (leftPressed) {
			struck();
		}
	}

	private void struck() {
		body.swing(InteractionHand.MAIN_HAND, true);
		body.resetAttackStrengthTicker();
		steered.showItStruck();
		PacketDistributor.sendToPlayer(steered.guide(),
				new SteeredBodyRestPacket(Mth.ceil(body.getCurrentItemAttackStrengthDelay())));
	}

	/** Whom its guide saw in the crosshair, if the body can reach them, or else whom it has before its eyes. */
	@Nullable
	private LivingEntity inFront() {
		LivingEntity seen = BodyCrosshair.beingOf(body.level().getEntity(aimedId));
		if (seen != null && steered.crosshair().canBeAimedAt(seen) && body.canInteractWithEntity(seen, REACH_SLACK_BLOCKS)
				&& body.hasLineOfSight(seen)) {
			return seen;
		}
		return BodyCrosshair.beingIn(steered.crosshair()
				.pick(body.entityInteractionRange(), AIM_MARGIN_BLOCKS, ClipContext.Block.COLLIDER));
	}

	private void right() {
		if (!rightPressed && !(rightHeld && useAgainTicks == 0)) {
			return;
		}
		useAgainTicks = USE_AGAIN_TICKS;
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack held = body.getItemInHand(hand);
			if (!isForAFight(held)) {
				continue;
			}
			Vec3 motion = body.getDeltaMovement();
			InteractionResult result = steered.act(() -> body.gameMode.useItem(body, body.level(), held, hand));
			if (result.consumesAction()) {
				uses = body.isUsingItem();
				if (result.shouldSwing()) {
					body.swing(hand, true);
				}
				carryAlong(motion);
				return;
			}
		}
	}

	private void release() {
		uses = false;
		Vec3 motion = body.getDeltaMovement();
		steered.act(() -> {
			body.releaseUsingItem();
			return null;
		});
		carryAlong(motion);
	}

	// an item that moves whoever uses it: only their own client can make the steps, and it did not use the item
	private void carryAlong(Vec3 motionBefore) {
		if (!body.getDeltaMovement().equals(motionBefore)) {
			body.hurtMarked = true;
		}
	}

	/** Whoever is inside fights with the body; its bread, its blocks and its treasures they leave alone. */
	private boolean isForAFight(ItemStack held) {
		Item item = held.getItem();
		if (held.isEmpty() || !held.isItemEnabled(body.level().enabledFeatures()) || item instanceof ArrowItem
				|| item instanceof ExperienceBottleItem || item instanceof FireworkRocketItem || turnsOnItsUser(held)) {
			return false;
		}
		// with a stone mask on, one knife is for the wearer's own blood
		if (item instanceof KnifeItem && body.getItemBySlot(EquipmentSlot.HEAD).getItem() instanceof StoneMaskItem) {
			return false;
		}
		// a splash potion is thrown, though its animation says that it is drunk
		if (item instanceof ProjectileItem) {
			return true;
		}
		return switch (held.getUseAnimation()) {
			case BLOCK, BOW, CROSSBOW, SPEAR -> true;
			case NONE, CUSTOM -> held.getUseDuration(body) > 0 || strikes(held);
			case EAT, DRINK, SPYGLASS, TOOT_HORN, BRUSH -> false;
		};
	}

	/** It would carry the body over whatever edge there is, or leave a fire that nobody's hand is behind. */
	private boolean turnsOnItsUser(ItemStack held) {
		return held.getItem() instanceof WindChargeItem || held.getItem() instanceof MolotovItem
				|| EnchantmentHelper.getTridentSpinAttackStrength(held, body) > 0.0F;
	}

	private static boolean strikes(ItemStack held) {
		return held.getAttributeModifiers().modifiers().stream().anyMatch(entry ->
				entry.attribute().equals(Attributes.ATTACK_DAMAGE) && entry.slot().test(EquipmentSlot.MAINHAND));
	}
}
