package rotp.core.subsystems.movement_input_sync;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

import rotp.core.api.entity.SteeredMotion;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.network.s2c.MotionImpulsePayload;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * On a player's own client: the pushes the server has sent ({@link SteeredMotion#push}), put into effect one server tick's in
 * each tick of theirs. A slow line delivers several at once and then none; together they would throw the player.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class ReceivedPushes {
	/** 150 ms. What a stalled line has kept back longer than that is dropped. */
	private static final int MAX_WAITING_TICKS = 3;

	private record OfServerTick(int tick, List<MotionImpulsePayload> pushes) {}

	private final ArrayDeque<OfServerTick> waiting = new ArrayDeque<>();

	public static void receive(Player player, MotionImpulsePayload push) {
		ArrayDeque<OfServerTick> waiting = player.getData(ModDataAttachmentTypes.RECEIVED_PUSHES.get()).waiting;
		if (waiting.isEmpty() || waiting.getLast().tick() != push.serverTick()) {
			waiting.addLast(new OfServerTick(push.serverTick(), new ArrayList<>()));
			if (waiting.size() > MAX_WAITING_TICKS) {
				waiting.removeFirst();
			}
		}
		waiting.getLast().pushes().add(push);
	}

	@SubscribeEvent
	public static void onPlayerTick(PlayerTickEvent.Pre event) {
		if (event.getEntity().level().isClientSide()) {
			putIntoEffect(event.getEntity());
		}
	}

	/** Before the player's tick moves them. */
	public static void putIntoEffect(Player player) {
		player.getExistingData(ModDataAttachmentTypes.RECEIVED_PUSHES.get()).ifPresent(received -> {
			OfServerTick next = received.waiting.pollFirst();
			if (next != null) {
				next.pushes().forEach(push -> SteeredMotion.addTo(player, new Vec3(push.x(), push.y(), push.z()), push.maxSpeed()));
			}
		});
	}
}
