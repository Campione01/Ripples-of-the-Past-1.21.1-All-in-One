package rotp.core.client.phantom;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.entity.LevelEntityGetter;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import rotp.core.api.phantom.PacketBytes;
import rotp.core.api.phantom.PhantomMoment;
import rotp.core.api.phantom.PhantomMoments;
import rotp.core.config.client.ClientModSettings;
import rotp.core.core.JojoMod;

/**
 * The moments the local player is shown, as phantoms (the client half of rotp.core.api.phantom.PhantomMoments): at most
 * {@link #MAX_SHOWN} at once, the nearest, each on its own clock. A moment appears at its recorded place its lead (the
 * client setting phantomMomentLeadTicks) before it comes due, plays its clip one tick a client tick, so that the moment
 * itself shows lead - momentTick ticks before the real one, holds its last pose, fades over the last
 * {@link #FADE_TICKS} ticks and is gone when it comes due. It is gone at once when the player leaves its level, and
 * when the server takes it back ({@link #withdraw}).
 * Applying a tick is King Crimson's frame applier on the moment's own clock: the clip's packets go through the game's own
 * handlers inside the core's flag, so that what they add, move and remove is a phantom of that moment.
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class PhantomMomentsClient {
	public static final int MAX_SHOWN = 8;
	public static final int FADE_TICKS = 20;
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final List<Shown> MOMENTS = new ArrayList<>();
	private static long clock;
	/** The moment whose packets are applied, whose phantoms live or are drawn now: what the hooks of the level answer for. */
	@Nullable
	private static Shown current;
	private static boolean failureLogged;

	private PhantomMomentsClient() {}

	/** One moment on the client: its clip, its look, its clock and its phantoms. */
	static final class Shown {
		final PhantomMoment moment;
		final UUID id;
		final UUID source;
		final PhantomLook look;
		final long appearAt;
		final long dueAt;
		final PhantomWorld world;
		int cursor;
		boolean resting;

		private Shown(PhantomMoment moment, UUID id, UUID source, PhantomLook look, long appearAt, long dueAt, PhantomWorld world) {
			this.moment = moment;
			this.id = id;
			this.source = source;
			this.look = look;
			this.appearAt = appearAt;
			this.dueAt = dueAt;
			this.world = world;
		}

		/** How solid it is drawn: 1 until the last FADE_TICKS before it comes due, then down to 0. */
		float fade(float partialTick) {
			return Mth.clamp((dueAt - clock - partialTick) / FADE_TICKS, 0.0F, 1.0F);
		}
	}

	/** From the network handler, on the client thread. */
	public static void accept(PhantomMoment moment, ResourceLocation look, int leadTicks, UUID id, UUID source) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null || minecraft.player == null || !level.dimension().equals(moment.dimension()) || leadTicks < 1) {
			return;
		}
		int lead = Mth.clamp(ClientModSettings.getSettingsReadOnly().phantomMomentLeadTicks, PhantomMoments.MIN_LEAD_TICKS,
				PhantomMoments.MAX_LEAD_TICKS);
		long dueAt = clock + leadTicks;
		long appearAt = clock + Math.max(0, leadTicks - lead);
		MOMENTS.add(new Shown(moment, id, source, PhantomLook.get(look), appearAt, dueAt, new PhantomWorld(level, moment.profile())));
	}

	/**
	 * From the network handler, on the client thread: the server takes back the moment of this id, or every moment of
	 * this source. It goes at once with its phantoms, waiting, playing or resting.
	 */
	public static void withdraw(UUID id, boolean bySource) {
		for (Shown shown : List.copyOf(MOMENTS)) {
			if ((bySource ? shown.source : shown.id).equals(id)) {
				remove(shown);
			}
		}
	}

	/** How many moments this client holds now, shown or waiting. */
	public static int count() {
		return MOMENTS.size();
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		if (MOMENTS.isEmpty()) {
			clock++;
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || minecraft.player == null) {
			clear();
			return;
		}
		if (minecraft.isPaused()) {
			return;
		}
		clock++;
		for (Shown shown : List.copyOf(MOMENTS)) {
			if (clock >= shown.dueAt || shown.world.level() != minecraft.level) {
				remove(shown);
			}
		}
		List<Shown> visible = new ArrayList<>();
		for (Shown shown : MOMENTS) {
			if (clock >= shown.appearAt) {
				visible.add(shown);
			}
		}
		if (visible.size() > MAX_SHOWN) {
			visible.sort(Comparator.comparingDouble(shown -> shown.moment.place().distanceToSqr(minecraft.player.position())));
			for (Shown far : List.copyOf(visible.subList(MAX_SHOWN, visible.size()))) {
				remove(far);
				visible.remove(far);
			}
		}
		ClientPacketListener connection = minecraft.getConnection();
		for (Shown shown : visible) {
			if (shown.cursor < shown.moment.ticks().size() && connection != null) {
				apply(shown, shown.moment.tick(shown.cursor++), connection);
				live(shown);
			}
			else if (!shown.resting) {
				shown.resting = true;
				shown.world.rest();
			}
		}
	}

	@SubscribeEvent
	public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
		clear();
	}

	/** Every moment goes, whatever state it was in. */
	public static void clear() {
		for (Shown shown : List.copyOf(MOMENTS)) {
			remove(shown);
		}
		current = null;
		PhantomContext.active = false;
		PhantomContext.applying = false;
	}

	private static void remove(Shown shown) {
		MOMENTS.remove(shown);
		shown.world.clear();
	}

	private static void apply(Shown shown, byte[] bytes, ClientPacketListener connection) {
		Shown before = current;
		current = shown;
		PhantomContext.active = true;
		PhantomContext.applying = true;
		try {
			for (Packet<? super ClientGamePacketListener> packet : PacketBytes.decode(bytes, connection.registryAccess())) {
				handle(shown, packet, connection);
			}
		}
		catch (RuntimeException failure) {
			// A tick that cannot be read is left out; the next ones may still be whole.
			warn("a tick of a phantom moment could not be read", failure);
		}
		finally {
			PhantomContext.applying = false;
			PhantomContext.active = false;
			current = before;
		}
	}

	/**
	 * Whether a packet of a clip is handled at all. A mod's payload is not: its handler is that mod's code, not the game's
	 * handler of an entity, and it would run inside the core's flag. King Crimson's Epitaph frame, for one, would apply its
	 * own phantoms there, and its carriers would be taken as phantoms of this moment; a phantom moment's own payloads would
	 * show or take back moments from inside one.
	 */
	static boolean replays(Class<?> packetType) {
		return !ClientboundCustomPayloadPacket.class.isAssignableFrom(packetType);
	}

	private static void handle(Shown shown, Packet<? super ClientGamePacketListener> packet, ClientPacketListener connection) {
		if (!replays(packet.getClass())) {
			return;
		}
		try {
			if (packet instanceof ClientboundAddEntityPacket add && add.getType() == EntityType.PLAYER) {
				shown.world.addHuman(add);
			}
			else {
				packet.handle(connection);
			}
		}
		catch (RuntimeException failure) {
			warn("a " + packet.getClass().getSimpleName() + " of a phantom moment could not be handled", failure);
		}
	}

	private static void live(Shown shown) {
		Shown before = current;
		current = shown;
		PhantomContext.active = true;
		try {
			shown.world.tick();
		}
		finally {
			PhantomContext.active = false;
			current = before;
		}
	}

	private static void warn(String what, RuntimeException failure) {
		if (!failureLogged) {
			failureLogged = true;
			LOGGER.warn("Phantom moment: {}", what, failure);
		}
	}

	/** The moment this phantom is of, null for any other entity. */
	@Nullable
	static Shown ownerOf(@Nullable Entity puppet) {
		for (Shown shown : MOMENTS) {
			if (shown.world.isPuppet(puppet)) {
				return shown;
			}
		}
		return null;
	}

	/** While a moment's phantoms are drawn: the hooks answer for that moment. */
	static Shown enter(Shown shown) {
		Shown before = current;
		current = shown;
		return before;
	}

	static void leave(@Nullable Shown before) {
		current = before;
	}

	/** From the level, inside the flag: an entity a packet of a clip made. True when it was taken as a phantom. */
	public static boolean adopt(Entity entity) {
		Shown shown = current;
		if (shown == null) {
			return false;
		}
		shown.world.add(entity);
		return true;
	}

	/** From the level, inside the flag: a packet of a clip removes the phantom with this id, and nothing else. */
	public static void discard(int entityId) {
		Shown shown = current;
		if (shown != null) {
			shown.world.remove(entityId);
		}
	}

	/** From the level, inside the flag: its lookups with the moment's phantoms before the world. */
	public static LevelEntityGetter<Entity> over(LevelEntityGetter<Entity> worldEntities) {
		Shown shown = current;
		return shown != null ? shown.world.over(worldEntities) : worldEntities;
	}

	/** The look of the moment being handled, for its particles. */
	public static PhantomLook look() {
		Shown shown = current;
		return shown != null ? shown.look : PhantomLook.GOLD;
	}
}
