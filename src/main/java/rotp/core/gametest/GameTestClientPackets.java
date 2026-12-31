package rotp.core.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.function.Function;

import rotp.core.PacketsRegister.PacketOGHandler;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;

import io.netty.buffer.Unpooled;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** For a game test, the core's and an add-on's alike: a core packet as a player's client sends it, up to its server handler. */
public final class GameTestClientPackets {
	private GameTestClientPackets() {}

	/** The key {@code keyId} goes down on an ability of the player's own power. */
	public static void press(ServerPlayer from, short keyId, Ability ability, InputEventType event) {
		long generation = from.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).latestInputGeneration(keyId) + 1;
		send(from, ClAbilityInputPacket.keyPress(keyId, generation, from, ability, event, 0), ClAbilityInputPacket.Handler::new);
	}

	/** The key {@code keyId} of the player's last {@link #press} goes up. */
	public static void release(ServerPlayer from, short keyId) {
		long generation = from.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).latestInputGeneration(keyId);
		send(from, ClAbilityInputPacket.releaseHold(keyId, generation), ClAbilityInputPacket.Handler::new);
	}

	/**
	 * Takes the packet through its codec, as a dedicated server reads it, and has it handled on the server thread.
	 *
	 * @param handler the packet's Handler constructor
	 */
	public static <T extends CustomPacketPayload> void send(ServerPlayer from, T packet,
			Function<ResourceLocation, PacketOGHandler<T>> handler) {
		IPayloadContext context = (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
				new Class<?>[] { IPayloadContext.class }, (proxy, method, args) -> {
					if (method.getName().equals("player")) {
						return from;
					}
					throw new UnsupportedOperationException("Fixture: the handler asked the context for " + method.getName());
				});
		RegistryFriendlyByteBuf wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), from.registryAccess());
		try {
			// a Handler constructor writes the packet's static type: the registered one is put back
			Field type = packet.getClass().getDeclaredField("type");
			type.setAccessible(true);
			Object registered = type.get(null);
			try {
				PacketOGHandler<T> receiver = handler.apply(packet.type().id());
				receiver.encode(packet, wire);
				receiver.handle(receiver.decode(wire), context);
			}
			finally {
				type.set(null, registered);
			}
		}
		catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Fixture: cannot put back the type of " + packet.getClass().getSimpleName(), e);
		}
		finally {
			wire.release();
		}
	}
}
