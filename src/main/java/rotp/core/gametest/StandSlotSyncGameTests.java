package rotp.core.gametest;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;

import rotp.core.api.stand.StandSlots;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.resolve.TrResolvePacket;
import rotp.core.network.s2c.TrAbilityUsePacket;
import rotp.core.network.s2c.TrPowerStandInstancePacket;
import rotp.core.network.s2c.TrSetStandEntityPacket;
import rotp.core.network.s2c.TrStandAwakeningStagePacket;
import rotp.core.network.s2c.TrStandSkinPacket;
import rotp.core.network.s2c.TrStandSlotPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId.AbilityInputNetwork;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandAwakening.AwakeningStage;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.packet.TrStaminaPacket;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * What an extra Stand slot sends and how it is pressed: never the packets keyed by its host that clients apply to the
 * host's ordinary Stand, only its own slot packet; a mob's press goes to that slot's Stand.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandSlotSyncGameTests {
	private static final ResourceLocation OWNER = ResourceLocation.fromNamespaceAndPath("rotp_test", "stand_slot_sync");

	private StandSlotSyncGameTests() {}

	/**
	 * A player tracking the host sees slot 1 change, summon, spend stamina and Resolve, change skin and awakening stage as
	 * slot 1's packets only, and so does a player who starts tracking it; slot 0's changes still come as the ordinary ones.
	 */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void slotSendsOnlyItsOwnPackets(GameTestHelper helper) {
		Zombie host = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 2, 2);
		host.setNoGravity(true);
		FakePlayer watcher = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "SlotSyncWatcher"));
		Recorder recorder = new Recorder(watcher, host);
		watcher.connection = recorder;
		ChunkMap.TrackedEntity tracked = helper.getLevel().getChunkSource().chunkMap.entityMap.get(host.getId());
		try {
			helper.assertTrue(tracked != null, "Fixture: the host is not tracked");
			tracked.seenBy.add(recorder);
			// a Stand user's ordinary power exists before an add-on gives it slots
			PowerClass.STAND.attachGet(host);
			helper.assertTrue(StandSlots.enable(host, OWNER, 1), "Could not enable the slots");
			StandPower slot = StandSlots.power(host, 1);
			recorder.payloads.clear();
			StandSlotsGameTests.give(helper, slot, ModStands.MAGICIANS_RED.get());
			helper.assertTrue(StandSlots.summon(host, 1), "Could not summon slot 1's Stand");
			slot.setStamina(slot.getMaxStamina() / 3);
			slot.getResolveCounter().setResolveValue(slot, 10.0F);
			slot.setSelectedSkin(Optional.empty());
			slot.userStandAwakeningState.setStage(host, AwakeningStage.PARTIALLY_AWAKENED);
			StandSlots.unsummon(host, 1);
			List<CustomPacketPayload> slotChanges = List.copyOf(recorder.payloads);
			helper.assertTrue(slotChanges.stream().noneMatch(StandSlotSyncGameTests::isHostKeyedStandPacket),
					"Slot 1 sent packets keyed by its host: " + slotChanges);
			helper.assertTrue(slotChanges.stream().anyMatch(payload -> payload instanceof TrStandSlotPacket slotPacket
					&& slotPacket.slot() == 1 && slotPacket.standInstance().isPresent()),
					"Slot 1 sent no slot packet of its own: " + slotChanges);

			// a player who starts tracking the host: slot 0 (no Stand, full control) as the ordinary packets, slot 1 as its own
			recorder.payloads.clear();
			new ServerEntity(helper.getLevel(), host, 1, true, packet -> {}).addPairing(watcher);
			List<CustomPacketPayload> pairing = List.copyOf(recorder.payloads);
			helper.assertTrue(pairing.stream().anyMatch(payload -> payload instanceof TrPowerStandInstancePacket),
					"Starting to track the host sent nothing of its ordinary Stand: " + pairing);
			helper.assertTrue(pairing.stream().noneMatch(payload -> payload instanceof TrPowerStandInstancePacket instance
					&& standOf(instance).isPresent() || payload instanceof TrStandAwakeningStagePacket stage
					&& stage.stage() != AwakeningStage.FULL_CONTROL),
					"Starting to track the host sent slot 1's Stand as the host's: " + pairing);
			helper.assertTrue(pairing.stream().anyMatch(payload -> payload instanceof TrStandSlotPacket slotPacket
					&& slotPacket.slot() == 1 && slotPacket.standInstance().isPresent()),
					"Starting to track the host sent no packet of slot 1: " + pairing);

			recorder.payloads.clear();
			StandSlotsGameTests.give(helper, PowerClass.STAND.attachGet(host), ModStands.STAR_PLATINUM.get());
			helper.assertTrue(recorder.payloads.stream().anyMatch(payload -> payload instanceof TrPowerStandInstancePacket),
					"control: slot 0's Stand did not come as its ordinary packet: " + recorder.payloads);
			helper.succeed();
		}
		finally {
			if (tracked != null) {
				tracked.seenBy.remove(recorder);
			}
			StandSlots.unsummonAll(host);
			host.discard();
		}
	}

	/** A mob's press of a slot's Stand ability is that slot's: its Stand acts, slot 0's does not. User-side or held: refused. */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void pressGoesToItsSlot(GameTestHelper helper) {
		Zombie host = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 2, 2);
		host.setNoGravity(true);
		FriendlyByteBuf extra = new FriendlyByteBuf(Unpooled.buffer());
		try {
			StandPower base = PowerClass.STAND.attachGet(host);
			StandSlotsGameTests.give(helper, base, ModStands.STAR_PLATINUM.get());
			helper.assertTrue(StandSlots.enable(host, OWNER, 1), "Could not enable the slots");
			StandPower slot = StandSlots.power(host, 1);
			StandSlotsGameTests.give(helper, slot, ModStands.MAGICIANS_RED.get());
			helper.assertTrue(StandSlots.summon(host, 0) && StandSlots.summon(host, 1), "Could not summon the Stands");
			Ability punch = slot.getAbility("punch");
			helper.assertTrue(punch != null, "fixture: Magician's Red has no punch");
			helper.assertTrue(StandSlots.press(host, 1, punch, extra, InputMethod.HOLD) == null, "A held press of a slot was taken");
			StandSlots.press(host, 1, punch, extra, InputMethod.CLICK);
			StandEntity own = base.getSummonedStandEntity();
			StandEntity lent = slot.getSummonedStandEntity();
			helper.assertTrue(lent.getCurStandAction() != null && own.getCurStandAction() == null,
					"Slot 1's press did not go to slot 1's Stand alone: slot 1 " + lent.getCurStandAction() + ", slot 0 "
							+ own.getCurStandAction());
			helper.succeed();
		}
		finally {
			extra.release();
			StandSlots.unsummonAll(host);
			host.discard();
		}
	}

	/**
	 * UC-D17: a watcher's client is told of a press to replay it, and it must find the ability in the slot the press was made
	 * in. Slot 0's Stand here has no grab, so read in slot 0 the replay of slot 1's press names an ability its Stand lacks.
	 */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void pressOfASlotIsReplayedToWatchersInThatSlot(GameTestHelper helper) {
		Zombie host = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 2, 2);
		host.setNoGravity(true);
		FakePlayer watcher = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "SlotReplayWatcher"));
		Recorder recorder = new Recorder(watcher, host);
		watcher.connection = recorder;
		ChunkMap.TrackedEntity tracked = helper.getLevel().getChunkSource().chunkMap.entityMap.get(host.getId());
		FriendlyByteBuf extra = new FriendlyByteBuf(Unpooled.buffer());
		try {
			helper.assertTrue(tracked != null, "Fixture: the host is not tracked");
			tracked.seenBy.add(recorder);
			StandPower base = PowerClass.STAND.attachGet(host);
			StandSlotsGameTests.give(helper, base, ModStands.MAGICIANS_RED.get());
			helper.assertTrue(StandSlots.enable(host, OWNER, 1), "Could not enable the slots");
			StandPower slot = StandSlots.power(host, 1);
			StandSlotsGameTests.give(helper, slot, ModStands.STAR_PLATINUM.get());
			helper.assertTrue(StandSlots.summon(host, 0) && StandSlots.summon(host, 1), "Could not summon the Stands");
			Ability ofSlot = slot.getMoveset().getAbility("grab");
			Ability ofBase = base.getMoveset().getAbility("punch");
			helper.assertTrue(ofSlot != null && base.getMoveset().getAbility("grab") == null && ofBase != null,
					"Fixture: grab is not Star Platinum's alone, or Magician's Red has no punch");

			recorder.payloads.clear();
			StandSlots.press(host, 1, ofSlot, extra, InputMethod.CLICK);
			Replay replay = replayWatchersSee(helper, recorder, host);
			helper.assertTrue(replay.found() == ofSlot,
					"The press of slot 1's Stand was replayed to its watchers in slot " + replay.slot() + ", where it found "
							+ (replay.found() != null ? replay.found().name() + " of another Stand" : replay.failure()));

			// control: a press of the ordinary Stand names slot 0 and is found there
			recorder.payloads.clear();
			StandSlots.press(host, 0, ofBase, extra, InputMethod.CLICK);
			Replay ordinary = replayWatchersSee(helper, recorder, host);
			helper.assertTrue(ordinary.slot() == 0 && ordinary.found() == ofBase,
					"control: the press of slot 0's Stand was replayed in slot " + ordinary.slot() + ", found "
							+ ordinary.found() + " " + ordinary.failure());
			helper.succeed();
		}
		finally {
			if (tracked != null) {
				tracked.seenBy.remove(recorder);
			}
			extra.release();
			StandSlots.unsummonAll(host);
			host.discard();
		}
	}

	/**
	 * What a watcher's client does with the replay it is sent: the packet over the wire, its ability found in the slot it names.
	 * The client's own handler needs a running client, so this does what it does with the packet, on the server's host.
	 */
	private static Replay replayWatchersSee(GameTestHelper helper, Recorder recorder, Zombie host) {
		List<TrAbilityUsePacket> sent = recorder.payloads.stream().filter(TrAbilityUsePacket.class::isInstance)
				.map(TrAbilityUsePacket.class::cast).toList();
		helper.assertTrue(sent.size() == 1, "The press reached its watcher as " + sent.size() + " replay packets: " + sent);
		RegistryFriendlyByteBuf wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
		try {
			TrAbilityUsePacket.Handler codec = new TrAbilityUsePacket.Handler(JojoMod.resLoc("abilityuse"));
			codec.encode(sent.get(0), wire);
			TrAbilityUsePacket arrived = codec.decode(wire);
			int slot = slotNamedBy(arrived);
			AbilityInputNetwork named = (AbilityInputNetwork) field(arrived, "abilityDecoded");
			try {
				Ability found = slot == 0 ? named.getAbility(host, helper.getLevel())
						: StandSlots.inSlot(host, slot, () -> named.getAbility(host, helper.getLevel()));
				return new Replay(slot, found, null);
			}
			catch (IllegalStateException unresolved) {
				return new Replay(slot, null, unresolved.getMessage());
			}
		}
		finally {
			wire.release();
		}
	}

	// 0 for a packet that names no slot, which is every replay a press made in a slot sent before it could
	private static int slotNamedBy(TrAbilityUsePacket packet) {
		try {
			Field slot = TrAbilityUsePacket.class.getDeclaredField("slot");
			slot.setAccessible(true);
			return slot.getInt(packet);
		}
		catch (NoSuchFieldException noSlot) {
			return 0;
		}
		catch (IllegalAccessException e) {
			throw new IllegalStateException("Could not read the replay packet's slot", e);
		}
	}

	private record Replay(int slot, @Nullable Ability found, @Nullable String failure) {}

	// the packets clients apply to the host's ordinary Stand power
	private static boolean isHostKeyedStandPacket(CustomPacketPayload payload) {
		return payload instanceof TrPowerStandInstancePacket || payload instanceof TrStaminaPacket
				|| payload instanceof TrResolvePacket || payload instanceof TrSetStandEntityPacket
				|| payload instanceof TrStandSkinPacket || payload instanceof TrStandAwakeningStagePacket;
	}

	private static Optional<?> standOf(TrPowerStandInstancePacket packet) {
		return (Optional<?>) field(packet, "standInstance");
	}

	private static Object field(Object packet, String name) {
		try {
			Field field = packet.getClass().getDeclaredField(name);
			field.setAccessible(true);
			return field.get(packet);
		}
		catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Could not read the " + packet.getClass().getSimpleName() + "'s " + name, e);
		}
	}

	private static final class Recorder extends ServerGamePacketListenerImpl {
		private final List<CustomPacketPayload> payloads = new ArrayList<>();
		private final Zombie host;

		Recorder(FakePlayer player, Zombie host) {
			super(player.getServer(), player.connection.getConnection(), player,
					CommonListenerCookie.createInitial(player.getGameProfile(), false));
			this.host = host;
		}

		@Override
		public void send(Packet<?> packet, @Nullable PacketSendListener listener) {
			if (packet instanceof ClientboundBundlePacket bundle) {
				bundle.subPackets().forEach(sub -> send(sub, null));
			}
			else if (packet instanceof ClientboundCustomPayloadPacket custom && concernsHost(custom.payload())) {
				payloads.add(custom.payload());
			}
		}

		private boolean concernsHost(CustomPacketPayload payload) {
			int id = host.getId();
			return switch (payload) {
				case TrStandSlotPacket slot -> slot.hostId() == id;
				case TrStaminaPacket stamina -> stamina.entityId() == id;
				case TrResolvePacket resolve -> resolve.entityId() == id;
				case TrSetStandEntityPacket link -> link.userId() == id;
				case TrStandSkinPacket skin -> skin.userId() == id;
				case TrStandAwakeningStagePacket stage -> stage.userId() == id;
				case TrPowerStandInstancePacket instance -> (Integer) field(instance, "entityId") == id;
				case TrAbilityUsePacket replay -> true;
				default -> false;
			};
		}
	}
}
