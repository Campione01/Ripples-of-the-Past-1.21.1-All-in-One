package rotp.core.gametest;

import java.util.ArrayList;

import javax.annotation.Nullable;

import rotp.core.api.control.PlayerSteering;
import rotp.core.api.control.PlayerSteering.View;
import rotp.core.api.control.PlayerSteering.Wish;
import rotp.core.subsystems.playersteering.HeldPlayerState;
import rotp.core.subsystems.playersteering.OwnKeysPacket;
import rotp.core.subsystems.playersteering.SteeredSteps;
import rotp.core.subsystems.playersteering.SteeredSteps.Walk;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.FakePlayer;

import io.netty.buffer.Unpooled;

/**
 * For GameTests, also those of add-ons: the client of a fake player somebody steers through {@link PlayerSteering}. It hears
 * what the server tells that client, turns and walks the body by it and says what its player presses. Without
 * {@link #hold} its player lets everything happen; one who holds keys against the wish struggles; {@link #ignoring} is a
 * changed client that does only what its own player wants.
 */
public final class SteeredPlayerClient {
	private final FakePlayer body;
	private Walk keys = new Walk(0.0F, 0.0F, false, false, false);
	private boolean attack;
	private boolean ignores;
	private int keysTold;
	@Nullable private HeldPlayerState lastTold;
	@Nullable private HeldPlayerState known;
	private int wishAgeTicks;

	private SteeredPlayerClient(FakePlayer body) {
		this.body = body;
	}

	/** Gives the fake player a client: from now on it can be steered. Call {@link #tick} once a tick; nothing else ticks it. */
	public static SteeredPlayerClient of(FakePlayer body) {
		if (!body.connection.isAcceptingMessages()) {
			new CreatureScene.RecordingListener(body, new ArrayList<>());
		}
		return new SteeredPlayerClient(body);
	}

	/** Does what its own player wants, whatever the server says. */
	public SteeredPlayerClient ignoring() {
		ignores = true;
		return this;
	}

	public ServerPlayer body() {
		return body;
	}

	/** Its player holds these walking keys from now on, and no others. */
	public void hold(float forward, float left, boolean jump, boolean sneak) {
		keys = new Walk(forward, left, jump, sneak, false);
	}

	public void holdAttack(boolean down) {
		attack = down;
	}

	/** What the client knows of the hold; null while there is none. */
	@Nullable
	public View view() {
		return known != null ? known.view() : null;
	}

	public void tick() {
		hear();
		tellKeys();
		Wish wish = known != null && !ignores ? known.wish().orElse(null) : null;
		Walk walk = keys;
		if (wish != null) {
			SteeredSteps.turn(body, wish, 1.0F, 1.0F);
			walk = SteeredSteps.walk(body, wish, known.avoidsWater(), keys);
		}
		body.xxa = walk.left();
		body.zza = walk.forward();
		body.setJumping(walk.jump());
		body.setShiftKeyDown(walk.sneak());
		body.setSprinting(walk.sprint());
		body.setOldPosAndRot();
		body.doTick();
	}

	private void hear() {
		HeldPlayerState told = HeldPlayerState.of(body);
		if (told == null) {
			known = null;
			keysTold = 0;
		}
		else if (told != lastTold) {
			known = overTheWire(told);
			wishAgeTicks = 0;
		}
		else if (known != null && ++wishAgeTicks >= PlayerSteering.WISH_TICKS) {
			known = known.withoutWish();
		}
		lastTold = told;
	}

	private HeldPlayerState overTheWire(HeldPlayerState told) {
		RegistryFriendlyByteBuf wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), body.registryAccess());
		try {
			HeldPlayerState.STREAM_CODEC.encode(wire, told);
			return HeldPlayerState.STREAM_CODEC.decode(wire);
		}
		finally {
			wire.release();
		}
	}

	private void tellKeys() {
		if (known == null) {
			return;
		}
		int flags = (keys.forward() > 0.0F ? OwnKeysPacket.FORWARD : 0) | (keys.forward() < 0.0F ? OwnKeysPacket.BACK : 0)
				| (keys.left() > 0.0F ? OwnKeysPacket.LEFT : 0) | (keys.left() < 0.0F ? OwnKeysPacket.RIGHT : 0)
				| (keys.jump() ? OwnKeysPacket.JUMP : 0) | (keys.sneak() ? OwnKeysPacket.SNEAK : 0)
				| (attack ? OwnKeysPacket.ATTACK : 0);
		if (flags != keysTold) {
			boolean pressed = attack && (keysTold & OwnKeysPacket.ATTACK) == 0;
			keysTold = flags;
			PuppetScene.send(body, new OwnKeysPacket(flags | (pressed ? OwnKeysPacket.PRESSED_ATTACK : 0)), OwnKeysPacket.Handler::new);
		}
	}
}
