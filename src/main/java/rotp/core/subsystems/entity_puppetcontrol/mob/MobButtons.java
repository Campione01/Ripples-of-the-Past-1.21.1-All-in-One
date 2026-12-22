package rotp.core.subsystems.entity_puppetcontrol.mob;

import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import rotp.core.api.control.CreatureSpecialMove;
import rotp.core.subsystems.entity_puppetcontrol.client.mob.SteeredMobRestPacket;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The buttons and the item keys of the one inside a steered creature. A press does nothing while something keeps the
 * creature from acting, a release always counts. Server thread.
 */
public final class MobButtons {
	private final SteeredMob steered;
	private final MobBlow blow;
	private final MobWeapon weapon;
	private final MobHands hands;
	private final MobOwnFight ownFight;
	@Nullable private final WitchPotionBar potions;
	/** What it may do with the right button; the first that takes the press does it. */
	private final List<RightButtonWay> rightWays;

	private boolean leftHeld;
	private int blowRestTicks;
	@Nullable private RightButtonWay rightWay;
	private int rightHeldTicks;
	private int rightRestTicks;

	MobButtons(SteeredMob steered) {
		this.steered = steered;
		Mob mob = steered.mob();
		CreatureSpecialMove special = CreatureSpecialMove.of(mob);
		this.blow = new MobBlow(steered, this);
		this.weapon = new MobWeapon(steered, this);
		this.potions = mob instanceof Witch witch ? new WitchPotionBar(steered, witch, this) : null;
		this.hands = new MobHands(steered, potions);
		this.ownFight = new MobOwnFight(steered, this);
		this.rightWays = Stream.of(special != null ? new SpecialMoveWay(steered, special, this) : null,
				potions, weapon, hands, ownFight).filter(Objects::nonNull).toList();
	}

	/**
	 * @param potionSlot the potion a witch takes up, for {@link MobCommand#PICK_POTION}
	 * @param aimed what the guide saw in the crosshair as they pressed; it is checked here
	 */
	public void command(MobCommand command, int potionSlot, @Nullable HitResult aimed) {
		switch (command) {
			case RELEASE_LEFT -> leftHeld = false;
			case RELEASE_RIGHT -> releaseRight(steered.isFree());
			default -> {
				if (steered.isFree()) {
					press(command, potionSlot, aimed);
				}
			}
		}
	}

	private void press(MobCommand command, int potionSlot, @Nullable HitResult aimed) {
		switch (command) {
			case PRESS_LEFT -> {
				leftHeld = true;
				if (canStrike()) {
					blow.press(aimed);
				}
			}
			case PRESS_RIGHT -> {
				releaseRight(true);
				rightHeldTicks = 0;
				for (RightButtonWay way : rightWays) {
					if (way.press(aimed)) {
						rightWay = way;
						break;
					}
				}
			}
			case SWAP_HANDS -> hands.swap();
			case TOSS_ONE -> hands.toss(false);
			case TOSS_STACK -> hands.toss(true);
			case PICK_POTION -> {
				if (potions != null) {
					potions.pick(potionSlot);
				}
			}
			case RELEASE_LEFT, RELEASE_RIGHT -> throw new IllegalArgumentException("Not a press: " + command);
		}
	}

	/** Every tick of the creature, also while it may not act. */
	void tick() {
		blowRestTicks = Math.max(blowRestTicks - 1, 0);
		rightRestTicks = Math.max(rightRestTicks - 1, 0);
		blow.tick();
		if ((leftHeld || rightWay != null) && !steered.isFree()) {
			letGo();
		}
	}

	/** In the place of its own AI. */
	void act() {
		if (!steered.isFree()) {
			return;
		}
		if (rightWay != null) {
			rightHeldTicks++;
			if (rightWay == ownFight && !ownFight.isFighting() && hands.usesAgain(rightHeldTicks)) {
				rightWay = hands;
			}
			else {
				rightWay.hold(rightHeldTicks);
			}
		}
		if (leftHeld && canStrike()) {
			blow.hold();
		}
	}

	private boolean canStrike() {
		return blowRestTicks == 0 && !ownFight.isFighting();
	}

	private void releaseRight(boolean acts) {
		RightButtonWay way = rightWay;
		rightWay = null;
		if (way != null) {
			way.release(acts);
		}
	}

	private void letGo() {
		leftHeld = false;
		releaseRight(false);
	}

	void end() {
		letGo();
		blow.end();
		if (potions != null) {
			potions.takeBack();
		}
	}

	boolean fightsItsOwnWay() {
		return ownFight.isFighting();
	}

	/** Its brain thinks only while it fights by it. */
	boolean letsBrainThink() {
		return ownFight.isFightingByBrain();
	}

	boolean restsRight() {
		return rightRestTicks > 0;
	}

	void restAfterRight(int ticks) {
		rightRestTicks = ticks;
		showRest(ticks);
	}

	void restAfterBlow(int ticks) {
		blowRestTicks = ticks;
		showRest(ticks);
	}

	private void showRest(int ticks) {
		if (ticks > 0 && steered.guide() instanceof ServerPlayer guide) {
			PacketDistributor.sendToPlayer(guide, new SteeredMobRestPacket(ticks));
		}
	}

	/** Something the creature let fly is about to join the level. */
	void aim(Projectile shot) {
		weapon.aim(shot);
	}

	/** Whether what it holds in its main hand is only lent to it: a potion of the bar. */
	boolean isLentPotion(ItemStack held) {
		return potions != null && potions.isLent(held);
	}
}
