package rotp.core.subsystems.entity_puppetcontrol.player;

import java.util.function.Supplier;

import javax.annotation.Nullable;

import rotp.core.api.control.PlayerSteering;
import rotp.core.api.control.PlayerSteering.Aim;
import rotp.core.api.control.PlayerSteering.Lease;
import rotp.core.api.control.PlayerSteering.Wish;
import rotp.core.api.timestop.TimeStopRestrictions;
import rotp.core.init.ModStatusEffects;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;
import rotp.core.subsystems.entity_puppetcontrol.BodyCrosshair;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;
import rotp.core.subsystems.entity_puppetcontrol.ShownEffects;
import rotp.core.subsystems.entity_puppetcontrol.SteeringKeys;
import rotp.core.subsystems.entity_puppetcontrol.SteeringRange;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * A player's body while another player holds its reins ({@link EntityComponentController} keeps this, for {@link
 * EntityComponentController#TYPE_PLAYER}). The guide's client only says where they look and what they press: the body walks
 * on its own player's client ({@link PlayerSteering}), its blows and shots are made here. Server thread.
 */
public final class SteeredPlayer {
	/** However fast the guide turns about, the body has followed within a few ticks. */
	private static final float TURN_DEGREES_PER_TICK = 45.0F;
	/** So far from the edge of the range it no longer walks outward; a run or a leap ends within it. */
	private static final double RANGE_BRAKE_BLOCKS = 2.0D;

	private final ServerPlayer body;
	private final ServerPlayer guide;
	private final BodyCrosshair crosshair;
	private final ShownEffects shownEffects;
	private final SteeredPlayerHands hands;
	@Nullable private Lease lease;
	private Runnable strikeSign = () -> {};
	private float yRot;
	private float xRot;
	private SteeringKeys keys = SteeringKeys.NONE;
	/** Since the guide's client said anything; a hold without news is let go of, so that a lost connection moves nobody. */
	private int silentTicks = PlayerSteering.WISH_TICKS;
	private boolean acting;

	public SteeredPlayer(ServerPlayer body, ServerPlayer guide) {
		this.body = body;
		this.guide = guide;
		this.crosshair = new BodyCrosshair(body, () -> Vec3.directionFromRotation(xRot, yRot));
		this.shownEffects = new ShownEffects(body, guide);
		this.hands = new SteeredPlayerHands(this);
		this.yRot = body.getYRot();
		this.xRot = body.getXRot();
	}

	/** The steering of this body; null for any other. */
	@Nullable
	public static SteeredPlayer of(Entity body) {
		EntityComponentController reins = EntityComponentController.getCurrentController(body);
		return reins != null ? reins.getSteeredPlayer() : null;
	}

	/**
	 * Before this nothing moves: the power that took the reins has to have the body as well.
	 *
	 * @param lease the hold on the body, a full one; whoever took it ends it
	 * @param sign  shown with every blow of the body
	 */
	public void walkBy(Lease lease, Runnable sign) {
		this.lease = lease;
		this.strikeSign = sign;
		body.stopUsingItem();
	}

	public ServerPlayer body() {
		return body;
	}

	public ServerPlayer guide() {
		return guide;
	}

	BodyCrosshair crosshair() {
		return crosshair;
	}

	/** Whether what the body does right now is its guide's doing and not its own player's. */
	public boolean isActing() {
		return acting || hands.usesSomething();
	}

	void showItStruck() {
		strikeSign.run();
	}

	void hear(SteeredPlayerKeysPacket said) {
		if (said.pressesAnything()) {
			guide.resetLastActionTime();
		}
		yRot = said.yRot();
		xRot = Mth.clamp(said.xRot(), -90.0F, 90.0F);
		keys = said.keys();
		silentTicks = 0;
		hands.hear(said);
	}

	// ---- lifecycle, called by EntityComponentController

	/** Every tick of the body, also while it may not act. */
	public void tick() {
		shownEffects.tick();
		boolean hears = silentTicks < PlayerSteering.WISH_TICKS;
		silentTicks = Math.min(silentTicks + 1, PlayerSteering.WISH_TICKS);
		if (hears && lease != null && isFree() && lease.steer(wish())) {
			hands.act();
		}
		else {
			hands.letGo();
		}
	}

	public void end() {
		hands.letGo();
		shownEffects.end();
		lease = null;
	}

	/** This player's client begins to see the body, perhaps again. */
	public void onSeenBy(ServerPlayer player) {
		if (player == guide) {
			shownEffects.forget();
		}
	}

	/** Nothing keeps the body from doing what its guide wants. */
	private boolean isFree() {
		return body.isAlive() && !ModStatusEffects.isStunned(body) && LivingComponentGrab.getEntityGrabbing(body) == null
				&& !TimeStopState.shouldFreezeOnServer(body) && !TimeStopRestrictions.blocksStandInput(guide);
	}

	/** With no key held it wants the body to stand: whoever walks then walks against it. */
	private Wish wish() {
		Vec3 forward = Vec3.directionFromRotation(0.0F, yRot);
		Vec3 left = Vec3.directionFromRotation(0.0F, yRot - 90.0F);
		Vec3 way = withinRange(forward.scale(keys.forward()).add(left.scale(keys.left())));
		return new Wish(Aim.direction(yRot, xRot), TURN_DEGREES_PER_TICK, 1.0F, share(way.dot(forward)), share(way.dot(left)),
				1.0F, 0.0F, keys.jump(), keys.sneak(), keys.sprint());
	}

	private static float share(double part) {
		return (float) Mth.clamp(part, -1.0D, 1.0D);
	}

	private Vec3 withinRange(Vec3 way) {
		Vec3 out = body.position().subtract(guide.position());
		double edge = SteeringRange.blocks(guide, body, SteeringRange.sightBlocks(guide, body)) - RANGE_BRAKE_BLOCKS;
		if (out.lengthSqr() <= edge * edge) {
			return way;
		}
		Vec3 flat = new Vec3(out.x, 0.0D, out.z).normalize();
		double outwards = way.dot(flat);
		return outwards > 0.0D ? way.subtract(flat.scale(outwards)) : way;
	}

	/** The body looks where its guide looks for as long as this takes: its own client is still on the way there. */
	<T> T act(Supplier<T> deed) {
		float bodyYRot = body.getYRot();
		float bodyXRot = body.getXRot();
		float bodyYHeadRot = body.getYHeadRot();
		body.setYRot(yRot);
		body.setXRot(xRot);
		body.setYHeadRot(yRot);
		acting = true;
		try {
			return deed.get();
		}
		finally {
			acting = false;
			body.setYRot(bodyYRot);
			body.setXRot(bodyXRot);
			body.setYHeadRot(bodyYHeadRot);
		}
	}
}
