package rotp.core.gametest;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;

import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * The moves of {@link SimulatedMover}. Never run as it is: SimulatedMover runs a renamed copy outside the core's
 * packages. It refers to no class of the core but the interface it implements, which the copy shares.
 */
public final class ForeignMover implements SimulatedMover.Moves {
	private final Map<Player, Consumer<Player>> atTickStart = new WeakHashMap<>();
	private final Consumer<PlayerTickEvent.Pre> listener = this::onTickStart;

	public ForeignMover() {}

	@Override
	public void dash(Player player) {
		Vec3 motion = player.getDeltaMovement();
		player.setDeltaMovement(0.0, motion.y, SimulatedMover.DASH);
	}

	@Override
	public void thrust(Player player) {
		player.push(0.0, 0.0, SimulatedMover.THRUST);
	}

	@Override
	public void thrustByWrite(Player player) {
		player.setDeltaMovement(player.getDeltaMovement().add(0.0, 0.0, SimulatedMover.THRUST));
	}

	@Override
	public void steer(Player player) {
		player.moveRelative(SimulatedMover.STEERING, new Vec3(0.0, 0.0, 1.0));
	}

	@Override
	public double verticalSpeed(Player player) {
		return player.getDeltaMovement().y;
	}

	@Override
	public double hover(Player player) {
		Vec3 motion = player.getDeltaMovement();
		if (motion.y < SimulatedMover.HOVER) {
			player.setDeltaMovement(motion.x, SimulatedMover.HOVER, motion.z);
		}
		return motion.y;
	}

	@Override
	public double jetpack(Player player) {
		Vec3 motion = player.getDeltaMovement();
		player.setDeltaMovement(motion.x, Math.min(motion.y + SimulatedMover.JETPACK_PUSH, SimulatedMover.JETPACK_CAP),
				motion.z);
		return motion.y;
	}

	@Override
	public void lift(Player player) {
		player.addDeltaMovement(new Vec3(0.0, SimulatedMover.LIFT, 0.0));
	}

	@Override
	public void support(Player player) {
		player.addDeltaMovement(new Vec3(0.0, SimulatedMover.SUPPORT, 0.0));
	}

	@Override
	public void supportByWrite(Player player) {
		player.setDeltaMovement(player.getDeltaMovement().add(0.0, SimulatedMover.SUPPORT, 0.0));
	}

	@Override
	public void brake(Player player) {
		Vec3 motion = player.getDeltaMovement();
		player.setDeltaMovement(motion.x, motion.y * SimulatedMover.BRAKE, motion.z);
	}

	@Override
	public void zipline(Player player) {
		player.move(MoverType.SELF, new Vec3(0.0, 0.0, SimulatedMover.ZIPLINE));
	}

	@Override
	public void shove(Player player) {
		player.move(MoverType.SHULKER_BOX, new Vec3(0.0, 0.0, SimulatedMover.SHOVE));
	}

	@Override
	public void hold(Player player) {
		Vec3 motion = player.getDeltaMovement();
		player.setDeltaMovement(motion.x, SimulatedMover.HOLD, motion.z);
	}

	@Override
	public void doubleJump(Player player) {
		Vec3 motion = player.getDeltaMovement();
		player.setDeltaMovement(motion.x, SimulatedMover.DOUBLE_JUMP, motion.z);
	}

	@Override
	public void writeBack(Player player, Vec3 kept) {
		player.setDeltaMovement(kept);
	}

	@Override
	public void atTickStart(Player player, Consumer<Player> move) {
		if (atTickStart.isEmpty()) {
			NeoForge.EVENT_BUS.addListener(PlayerTickEvent.Pre.class, listener);
		}
		atTickStart.put(player, move);
	}

	@Override
	public void sendMotion(Player player, Vec3 motion) {
		((ServerPlayer) player).connection.send(new ClientboundSetEntityMotionPacket(player.getId(), motion));
	}

	@Override
	public void sendOwnMotion(Player player) {
		((ServerPlayer) player).connection.send(new ClientboundSetEntityMotionPacket(player));
	}

	@Override
	public void sendReadMotion(Player player) {
		((ServerPlayer) player).connection.send(new ClientboundSetEntityMotionPacket(player.getId(),
				player.getDeltaMovement()));
	}

	@Override
	public void sendMotionToAll(Player player, Vec3 motion) {
		player.getServer().getPlayerList().broadcastAll(new ClientboundSetEntityMotionPacket(player.getId(), motion));
	}

	@Override
	public void sendMotionToTrackers(Player player, Vec3 motion) {
		((ServerLevel) player.level()).getChunkSource().broadcastAndSend(player,
				new ClientboundSetEntityMotionPacket(player.getId(), motion));
	}

	@Override
	public void stopAll() {
		if (!atTickStart.isEmpty()) {
			atTickStart.clear();
			NeoForge.EVENT_BUS.unregister(listener);
		}
	}

	private void onTickStart(PlayerTickEvent.Pre event) {
		Consumer<Player> move = atTickStart.get(event.getEntity());
		if (move != null) {
			move.accept(event.getEntity());
		}
	}
}
