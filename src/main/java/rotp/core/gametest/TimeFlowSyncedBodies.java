package rotp.core.gametest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import rotp.core.api.time.TimeFlowFields;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.time.TimeFlowPlayerActions;

/**
 * The parity harness of the time-flow GameTests: the server's player, whose rates come from a field, and beside it the
 * body a client would move, a plain player that knows of the field only what the server's packets tell it. Each
 * attribute packet goes through its wire format and is applied the way ClientPacketListener applies it. What the two
 * do with the same input must then be the same, bit for bit.
 */
final class TimeFlowSyncedBodies implements AutoCloseable {
	/** A player as a client holds it: no field can be asked about it, only its synced attributes. */
	static final class Twin extends Player implements TimeFlowPlayerActions.SyncedBody {
		private Twin(ServerLevel level, GameProfile profile) {
			super(level, BlockPos.ZERO, 0.0F, profile);
		}

		@Override
		public boolean isSpectator() {
			return false;
		}

		@Override
		public boolean isCreative() {
			return false;
		}

		/** Ends an item use the way a client's copy does when the server's flag says so: no stopUsingItem. */
		void endUseBySyncedFlag() {
			entityData.set(DATA_LIVING_ENTITY_FLAGS, (byte) 0);
		}
	}

	/** Where a body is after a tick. */
	record Step(Vec3 position, Vec3 motion, boolean onGround) {
		static Step of(Player body) {
			return new Step(body.position(), body.getDeltaMovement(), body.onGround());
		}
	}

	/** Blocks placed for a course above the structure, put back on close. */
	static final class Arena implements AutoCloseable {
		static final int LENGTH = 28;
		private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
		// Above the structure and its neighbours, which stand at ground level.
		private static final BlockPos ORIGIN = new BlockPos(1, 12, 1);

		private final GameTestHelper helper;
		private final ServerLevel level;
		private final BlockPos origin;
		private final LinkedHashMap<BlockPos, BlockState> replaced = new LinkedHashMap<>();

		Arena(GameTestHelper helper) {
			this.helper = helper;
			level = helper.getLevel();
			origin = helper.absolutePos(ORIGIN);
		}

		/** The corridor's start: the bottom centre of its first block. */
		Vec3 start() {
			return Vec3.atBottomCenterOf(origin);
		}

		BlockPos origin() {
			return origin;
		}

		void set(int x, int y, int z, BlockState state) {
			BlockPos pos = origin.offset(x, y, z);
			BlockState before = level.getBlockState(pos);
			if (replaced.putIfAbsent(pos, before) == null) {
				helper.assertTrue(before.isAir(), "Fixture: the course would overwrite " + before + " at " + pos);
			}
			level.setBlock(pos, state, FLAGS);
		}

		/** A stone floor three wide under the whole corridor. */
		Arena floor() {
			return layer(-1, Blocks.STONE.defaultBlockState());
		}

		/** Fills the corridor from its floor this many blocks up. */
		Arena fill(Block block, int height) {
			return fill(block.defaultBlockState(), height);
		}

		Arena fill(BlockState state, int height) {
			for (int y = 0; y < height; y++) {
				layer(y, state);
			}
			return this;
		}

		private Arena layer(int y, BlockState state) {
			for (int x = -1; x <= 1; x++) {
				for (int z = -1; z <= LENGTH; z++) {
					set(x, y, z, state);
				}
			}
			return this;
		}

		@Override
		public void close() {
			// What a course shot or broke loose lies in the corridor still: no tick has passed.
			AABB corridor = new AABB(origin.getX() - 4, origin.getY() - 4, origin.getZ() - 4, origin.getX() + 5,
					origin.getY() + 24, origin.getZ() + LENGTH + 5);
			level.getEntitiesOfClass(Entity.class, corridor,
					entity -> entity instanceof ItemEntity || entity instanceof Projectile || entity instanceof ExperienceOrb)
					.forEach(Entity::discard);
			replaced.reversed().forEach((pos, state) -> level.setBlock(pos, state, FLAGS));
		}
	}

	final ServerLevel level;
	final ServerPlayer server;
	final Twin twin;
	private final List<Packet<?>> sent = new ArrayList<>();
	private final EmbeddedChannel channel;
	private UUID field;

	TimeFlowSyncedBodies(GameTestHelper helper, Vec3 start) {
		level = helper.getLevel();
		GameProfile profile = new GameProfile(UUID.randomUUID(), "tf-server-body");
		server = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
		Connection transport = new Connection(PacketFlow.SERVERBOUND);
		channel = new EmbeddedChannel(transport);
		server.connection = new ServerGamePacketListenerImpl(level.getServer(), transport, server,
				CommonListenerCookie.createInitial(profile, false)) {
			@Override
			public void send(Packet<?> packet, PacketSendListener listener) {
				sent.add(packet);
			}
		};
		server.moveTo(start.x, start.y, start.z, 0.0F, 0.0F);
		helper.assertTrue(level.addFreshEntity(server), "Fixture: could not add the server player");
		server.setGameMode(GameType.SURVIVAL);
		server.getAbilities().flying = false;
		server.setInvulnerable(true);
		server.connection.resetPosition();
		sent.clear();

		twin = new Twin(level, new GameProfile(UUID.randomUUID(), "tf-client-body"));
		twin.moveTo(start.x, start.y, start.z, 0.0F, 0.0F);
		twin.setInvulnerable(true);
	}

	/** The field rate of the server's player from now on: 1 removes the field. The twin is never asked about. */
	void setRate(float rate) {
		if (rate == 1.0F) {
			if (field != null) {
				TimeFlowFields.remove(level.getServer(), field);
				field = null;
			}
			return;
		}
		TimeFlowFields.Field next = new TimeFlowFields.Field(JojoMod.resLoc("gametest_client_parity"),
				TimeFlowFields.Scope.dimension(level.dimension()), rate, entity -> entity == server);
		if (field == null) {
			field = TimeFlowFields.add(level.getServer(), next);
		}
		else {
			TimeFlowFields.update(level.getServer(), field, next);
		}
	}

	/** One server tick of the server's player: its game mode's, then its own, as a server runs them. */
	void tickServer() {
		server.gameMode.tick();
		server.doTick();
	}

	/** Runs one course with the server's player and repeats it with the client body acting on the recorded wire. */
	List<Step> runMotion(GameTestHelper helper, String label, float rate, int ticks, Consumer<Player> start,
			BiConsumer<Player, Integer> steer) {
		List<Step> expected = new ArrayList<>(ticks);
		List<List<Packet<?>>> wire = new ArrayList<>(ticks);
		setRate(rate);
		start.accept(server);
		for (int tick = 0; tick < ticks; tick++) {
			steer.accept(server, tick);
			tickServer();
			wire.add(drain());
			expected.add(Step.of(server));
		}

		server.setPos(server.position().add(0.0, 160.0, 0.0));
		start.accept(twin);
		for (int tick = 0; tick < ticks; tick++) {
			deliver(wire.get(tick));
			steer.accept(twin, tick);
			twin.tick();
			Step actual = Step.of(twin);
			if (!actual.equals(expected.get(tick))) {
				helper.fail(label + " left the server path on tick " + tick + ": server " + expected.get(tick)
						+ ", client " + actual);
			}
		}
		return expected;
	}

	/** What the server sent its player since the last call. */
	List<Packet<?>> drain() {
		List<Packet<?>> packets = List.copyOf(sent);
		sent.clear();
		return packets;
	}

	/** Hands the twin the packets a client acts on here: attribute updates, and the end of an item use. */
	void deliver(List<Packet<?>> packets) {
		for (Packet<?> packet : packets) {
			if (packet instanceof ClientboundUpdateAttributesPacket attributes && attributes.getEntityId() == server.getId()) {
				applyLikeClient(attributes);
			}
			else if (packet instanceof ClientboundEntityEventPacket event && event.getEntity(level) == server) {
				twin.handleEntityEvent(event.getEventId());
			}
		}
	}

	/** How many attribute packets these are, for the player itself. */
	int attributePackets(List<Packet<?>> packets) {
		int count = 0;
		for (Packet<?> packet : packets) {
			if (packet instanceof ClientboundUpdateAttributesPacket attributes && attributes.getEntityId() == server.getId()) {
				count++;
			}
		}
		return count;
	}

	// ClientPacketListener.handleUpdateAttributes, after the packet's own wire format
	private void applyLikeClient(ClientboundUpdateAttributesPacket sentPacket) {
		RegistryFriendlyByteBuf wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
		try {
			ClientboundUpdateAttributesPacket.STREAM_CODEC.encode(wire, sentPacket);
			ClientboundUpdateAttributesPacket received = ClientboundUpdateAttributesPacket.STREAM_CODEC.decode(wire);
			for (ClientboundUpdateAttributesPacket.AttributeSnapshot snapshot : received.getValues()) {
				AttributeInstance instance = twin.getAttributes().getInstance(snapshot.attribute());
				if (instance == null) {
					continue;
				}
				instance.setBaseValue(snapshot.base());
				instance.removeModifiers();
				for (AttributeModifier modifier : snapshot.modifiers()) {
					instance.addTransientModifier(modifier);
				}
			}
		}
		finally {
			wire.release();
		}
	}

	@Override
	public void close() {
		setRate(1.0F);
		server.discard();
		channel.finishAndReleaseAll();
	}
}
