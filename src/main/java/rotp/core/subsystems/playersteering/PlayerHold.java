package rotp.core.subsystems.playersteering;

import java.util.Optional;

import javax.annotation.Nullable;

import rotp.core.api.control.PlayerSteering;
import rotp.core.api.control.PlayerSteering.Claim;
import rotp.core.api.control.PlayerSteering.EndReason;
import rotp.core.api.control.PlayerSteering.Lease;
import rotp.core.api.control.PlayerSteering.OwnKeys;
import rotp.core.api.control.PlayerSteering.Refusal;
import rotp.core.api.control.PlayerSteering.Wish;
import rotp.core.init.ModDataAttachmentTypes;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;

/** One mind's hold on one player's body, from {@link HeldPlayer#take} until it ends. Server thread. */
final class PlayerHold implements Lease {
	/** How often the player's client hears of a hold that wants nothing of the body for now. */
	private static final int QUIET_NEWS_TICKS = 20;
	/** Straight to the side is already against it; a degree less, so that a view in between two ticks does not decide. */
	private static final float AGAINST_DEGREES = 89.0F;

	private final ServerPlayer body;
	private final ServerLevel level;
	private final Claim claim;
	@Nullable private Wish wish;
	private int wishAgeTicks;
	private int usedTicks;
	private int struggledTicks;
	private int ticksSinceNews;
	private boolean paused;
	private OwnKeysPacket keys = new OwnKeysPacket(0);
	private boolean hasPressedAttack;
	private int attackPressedAtServerTick;
	@Nullable private EndReason end;

	PlayerHold(ServerPlayer body, Claim claim) {
		this.body = body;
		this.level = body.serverLevel();
		this.claim = claim;
		this.paused = shouldPause();
	}

	/** One tick of the body's own time: none of it passes while the body is stopped in time. */
	void tick() {
		if (isOver()) {
			return;
		}
		Refusal refusal = HoldRules.refusal(body, claim, this);
		if (refusal != null) {
			finish(EndReason.NOT_ALLOWED);
			return;
		}
		boolean wasPaused = paused;
		boolean hadWish = wish != null;
		int hadStruggled = struggledTicks;
		paused = shouldPause();
		if (!paused) {
			usedTicks++;
			if (wish != null && isAgainst(wish)) {
				struggledTicks++;
			}
			if (claim.struggleTicks() > 0 && struggledTicks >= claim.struggleTicks()) {
				finish(EndReason.STRUGGLE);
				return;
			}
			if (claim.maxTicks() > 0 && usedTicks >= claim.maxTicks()) {
				finish(EndReason.TIME);
				return;
			}
			if (wish != null && ++wishAgeTicks >= PlayerSteering.WISH_TICKS) {
				wish = null;
			}
		}
		if (paused != wasPaused || hadWish && wish == null || hadStruggled != struggledTicks
				|| ++ticksSinceNews >= QUIET_NEWS_TICKS) {
			tellBody();
		}
	}

	private boolean shouldPause() {
		return !claim.isFull() && (HoldRules.isAway(body) || body.containerMenu != body.inventoryMenu || keys.has(OwnKeysPacket.SCREEN));
	}

	/** Walks the player against the wish, or at all while it wants the body to stand? */
	private boolean isAgainst(Wish wish) {
		float forward = keys.forward();
		float left = keys.left();
		if (wish.walkShare() == 0.0F || forward == 0.0F && left == 0.0F) {
			return false;
		}
		if (wish.forward() == 0.0F && wish.left() == 0.0F) {
			return true;
		}
		float ownWay = body.getYRot() - turnOf(forward, left);
		float wishedWay = wish.aim().yawDegrees() - turnOf(wish.forward(), wish.left());
		return Mth.degreesDifferenceAbs(ownWay, wishedWay) >= AGAINST_DEGREES;
	}

	/** By how many degrees to the left of straight ahead somebody walks with these keys. */
	private static float turnOf(float forward, float left) {
		return (float) Math.toDegrees(Math.atan2(left, forward));
	}

	void hear(OwnKeysPacket keys) {
		this.keys = keys;
		if (keys.has(OwnKeysPacket.PRESSED_ATTACK)) {
			hasPressedAttack = true;
			attackPressedAtServerTick = body.server.getTickCount();
		}
	}

	boolean takesHandsNow() {
		return claim.takesHands() && wish != null && !isOver();
	}

	void displace() {
		if (!isOver()) {
			finish(EndReason.DISPLACED);
		}
	}

	private void finish(EndReason reason) {
		end = reason;
		wish = null;
		HeldPlayer.release(this);
	}

	void tellBody() {
		ticksSinceNews = 0;
		body.setData(ModDataAttachmentTypes.HELD_PLAYER_STATE.get(), state());
	}

	private HeldPlayerState state() {
		return new HeldPlayerState(claim.source(), claim.maxShare(), claim.takesHands(), claim.avoidsWater(), struggleShare(),
				ticksLeft(), paused, paused ? Optional.empty() : Optional.ofNullable(wish));
	}

	PlayerSteering.View view() {
		return state().view();
	}

	@Override
	public ServerPlayer body() {
		return body;
	}

	@Override
	public Claim claim() {
		return claim;
	}

	@Override
	public boolean steer(Wish wish) {
		if (wish.lookShare() > claim.maxShare() || wish.walkShare() > claim.maxShare()) {
			throw new IllegalArgumentException("A share above " + claim.maxShare() + " in " + wish);
		}
		if (isOver()) {
			return false;
		}
		if (this.wish == null && claim.takesHands()) {
			emptyHands();
		}
		this.wish = wish;
		wishAgeTicks = 0;
		tellBody();
		return true;
	}

	/** Ends what the player has open or in use when their hands are taken, again as well as the first time. */
	private void emptyHands() {
		if (body.containerMenu != body.inventoryMenu) {
			body.closeContainer();
		}
		body.stopUsingItem();
	}

	@Override
	public OwnKeys ownKeys() {
		return new OwnKeys(keys.forward(), keys.left(), keys.has(OwnKeysPacket.JUMP), keys.has(OwnKeysPacket.SNEAK),
				keys.has(OwnKeysPacket.ATTACK),
				hasPressedAttack ? body.server.getTickCount() - attackPressedAtServerTick : Integer.MAX_VALUE);
	}

	@Override
	public float struggleShare() {
		return claim.struggleTicks() == 0 ? 0.0F : Math.min(1.0F, struggledTicks / (float) claim.struggleTicks());
	}

	@Override
	public int ticksLeft() {
		return claim.maxTicks() == 0 ? Integer.MAX_VALUE : claim.maxTicks() - usedTicks;
	}

	@Override
	public boolean isPaused() {
		return paused;
	}

	@Override
	public boolean isOver() {
		return endReason() != null;
	}

	@Nullable
	@Override
	public EndReason endReason() {
		// a body that died or left is not ticked any more
		if (end == null && (HoldRules.isGone(body) || body.level() != level)) {
			finish(EndReason.GONE);
		}
		return end;
	}

	@Override
	public void end() {
		if (!isOver()) {
			finish(EndReason.LET_GO);
		}
	}
}
