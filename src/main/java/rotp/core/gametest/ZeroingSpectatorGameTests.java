package rotp.core.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.core.api.power.AbilityRefusals;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.ZeroingAbilities;
import rotp.core.api.stand.ZeroingSpectatorAccess;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModStands;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.network.s2c.TrZeroingSpectatorAccessPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ZeroingSpectatorGameTests {

	private static final String BATCH = "zeroing_spectator";
	// Core runs without the add-ons. Use an existing native Stand action in place of GER's registered move.
	private static final String ZEROING_MOVE = "heavy_punch";
	private static final ResourceLocation PROOF = JojoMod.resLoc("gametest_zeroing_spectator_proof");
	private static final ResourceLocation REFUSAL = JojoMod.resLoc("gametest_zeroing_spectator_refusal");
	private static final short INPUT_KEY = 174;

	private ZeroingSpectatorGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void verifiedSpectatorStartsExactZeroingAndLosesItWhenProofEnds(GameTestHelper helper) {
		AtomicBoolean erased = new AtomicBoolean(true);
		try (var fixture = new Fixture(helper);
				var proof = ZeroingSpectatorAccess.register(PROOF,
						player -> player == fixture.player && erased.get())) {
			fixture.give(ModStands.STAR_PLATINUM.get());
			Ability zeroing = fixture.move(ZEROING_MOVE);
			ResourceLocation standId = ModStands.STAR_PLATINUM.getId();
			ZeroingAbilities.register(standId, ZEROING_MOVE);
			try {
				fixture.connection.access.clear();
				helper.assertTrue(fixture.player.isSpectator() && !fixture.power.canUsePower()
						&& ZeroingSpectatorAccess.canShow(fixture.power)
						&& ZeroingSpectatorAccess.allows(fixture.power, zeroing)
						&& fixture.power.canUsePower(zeroing), "Proof did not admit only the ability-specific power gate");
				fixture.press(zeroing);
				StandEntity stand = fixture.assertStarted(zeroing);
				fixture.power.tick();
				helper.assertTrue(fixture.power.getSummonedStandEntity() == stand && !stand.isRemoved(),
						"The spectator tick removed the Stand while its verified zeroing action was running");
				fixture.power.tick();
				helper.assertTrue(fixture.connection.access.equals(List.of(
						new TrZeroingSpectatorAccessPacket(true, helper.getLevel().dimension()))),
						"The current eligibility was not sent exactly once to the erased spectator");

				erased.set(false);
				fixture.power.tick();
				helper.assertTrue(!ZeroingSpectatorAccess.canShow(fixture.power) && !fixture.power.canUsePower(zeroing)
						&& stand.isRemoved() && !fixture.power.isSummoned(),
						"Revoking erasure proof did not remove the Stand or revoke zeroing access");
				helper.assertTrue(fixture.connection.access.equals(List.of(
						new TrZeroingSpectatorAccessPacket(true, helper.getLevel().dimension()),
						new TrZeroingSpectatorAccessPacket(false, helper.getLevel().dimension()))),
						"Proof revocation was not sent to the erased spectator");
				for (var access : fixture.connection.access) {
					RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), fixture.player.registryAccess());
					try {
						var codec = TrZeroingSpectatorAccessPacket.Handler.STREAM_CODEC;
						codec.encode(buf, access);
						helper.assertTrue(access.equals(codec.decode(buf)) && !buf.isReadable(),
								"The eligibility payload did not round-trip its verdict and dimension");
					}
					finally {
						buf.release();
					}
				}
				fixture.press(zeroing);
				helper.assertTrue(!fixture.power.isSummoned(), "A fresh zeroing input worked after proof was revoked");
			}
			finally {
				ZeroingAbilities.unregister(standId, ZEROING_MOVE);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void spectatorZeroingRejectsOtherUsersAbilitiesAndStands(GameTestHelper helper) {
		AtomicBoolean erased = new AtomicBoolean(false);
		try (var verified = new Fixture(helper);
				var otherStand = new Fixture(helper);
				var proof = ZeroingSpectatorAccess.register(PROOF,
						player -> player == otherStand.player || player == verified.player && erased.get())) {
			var standType = ModStands.STAR_PLATINUM.get();
			verified.give(standType);
			otherStand.give(ModStands.THE_WORLD.get());
			Ability zeroing = verified.move(ZEROING_MOVE);
			Ability otherMovesetMove = standType.getBaseMoveset().getAbility(ZEROING_MOVE);
			Ability unregistered = verified.move("punch");
			Ability otherStandMove = otherStand.move(ZEROING_MOVE);
			ResourceLocation standId = standType.getId();
			ZeroingAbilities.register(standId, ZEROING_MOVE);
			try {
				verified.player.setData(ModDataAttachmentTypes.ZEROING_SPECTATOR_ACCESS.get(), true);
				helper.assertTrue(!ZeroingSpectatorAccess.canShow(verified.power) && !verified.power.canUsePower(zeroing),
						"A stale mirrored eligibility flag admitted a spectator with no erasure proof");
				verified.press(zeroing);
				helper.assertTrue(!verified.power.isSummoned(), "An ordinary spectator started the registered ability");

				erased.set(true);
				verified.power.tick();
				helper.assertTrue(otherMovesetMove != null && otherMovesetMove != zeroing
						&& otherMovesetMove.getAbilityId().equals(zeroing.getAbilityId()),
						"Fixture must have distinct ability instances with the same ability ID");
				helper.assertTrue(!ZeroingSpectatorAccess.allows(verified.power, otherMovesetMove),
						"Proof admitted an ability instance outside the player's current moveset");
				helper.assertTrue(!ZeroingSpectatorAccess.canShow(otherStand.power) && !otherStand.power.canUsePower(otherStandMove),
						"A different Stand inherited access to an ability with the same name");
				otherStand.press(otherStandMove);
				helper.assertTrue(!otherStand.power.isSummoned(), "A different Stand started its same-named ability");

				standType.onUserSummonCommand(verified.player, verified.power);
				helper.assertTrue(!verified.power.isSummoned() && !standType.summon(verified.player, verified.power),
						"A verified spectator summoned a Stand without a zeroing input");
				helper.assertTrue(!verified.power.canUsePower(unregistered), "Proof admitted an unregistered ability");
				verified.press(unregistered);
				helper.assertTrue(!verified.power.isSummoned(), "An unregistered ability auto-summoned the Stand");

				verified.press(zeroing);
				StandEntity stand = verified.assertStarted(zeroing);
				LivingComponentAction.getComponent(stand).setAction(null, SyncType.NO_SYNC);
				stand.summonLockTicks = 0;
				verified.power.refreshMoveset();
				verified.press(verified.move("punch"));
				helper.assertTrue(LivingComponentAction.getCurEntityAction(stand) == null,
						"An unregistered ability started on the already summoned Stand");
				verified.power.tick();
				helper.assertTrue(stand.isRemoved() && !verified.power.isSummoned(),
						"The proof kept the Stand summoned after its registered action ended");
			}
			finally {
				ZeroingAbilities.unregister(standId, ZEROING_MOVE);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void spectatorZeroingStillObeysNativeRefusalAndStandRemoval(GameTestHelper helper) {
		AtomicBoolean sealed = new AtomicBoolean(true);
		try (var fixture = new Fixture(helper);
				var proof = ZeroingSpectatorAccess.register(PROOF, player -> player == fixture.player)) {
			fixture.give(ModStands.STAR_PLATINUM.get());
			Ability zeroing = fixture.move(ZEROING_MOVE);
			ResourceLocation standId = ModStands.STAR_PLATINUM.getId();
			ZeroingAbilities.register(standId, ZEROING_MOVE);
			AbilityRefusals.register(REFUSAL, (ability, power, player) ->
					sealed.get() && player == fixture.player && ZEROING_MOVE.equals(ability.name())
							? ConditionCheck.createNegative("on_disable") : null);
			try {
				helper.assertTrue(ZeroingSpectatorAccess.allows(fixture.power, zeroing),
						"Fixture did not reach the native condition checks");
				fixture.press(zeroing);
				helper.assertTrue(!fixture.power.isSummoned(), "An ability refusal was bypassed by erasure proof");

				sealed.set(false);
				fixture.power.tick();
				helper.assertTrue(fixture.power.updateAvailableMoves().getConditionCheck(zeroing).isPositive(),
						"Fixture must cache a usable zeroing ability before it is sealed");
				sealed.set(true);
				fixture.press(zeroing);
				helper.assertTrue(!fixture.power.isSummoned(), "A cached ability preview bypassed a new seal");

				sealed.set(false);
				fixture.power.tick();
				fixture.press(zeroing);
				StandEntity sealedStand = fixture.assertStarted(zeroing);

				sealed.set(true);
				fixture.power.tick();
				helper.assertTrue(sealedStand.isRemoved() && !fixture.power.isSummoned(),
						"The newly applied ability refusal left the admitted action's Stand active");

				sealed.set(false);
				fixture.power.restoreAbilityCooldown(ZEROING_MOVE, 0);
				fixture.power.tick();
				fixture.press(zeroing);
				StandEntity stand = fixture.assertStarted(zeroing);
				helper.assertTrue(StandPowerTransitions.extract(fixture.power, standId).status()
						== StandPowerTransitions.Status.APPLIED, "Could not remove the registered Stand");
				helper.assertTrue(!fixture.power.hasPower() && !fixture.power.isSummoned() && stand.isRemoved()
						&& !ZeroingSpectatorAccess.canShow(fixture.power) && !fixture.power.canUsePower(zeroing),
						"Erasure proof still granted zeroing access after the Stand itself was removed");
			}
			finally {
				AbilityRefusals.unregister(REFUSAL);
				ZeroingAbilities.unregister(standId, ZEROING_MOVE);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aStandsOwnSpectatorModeAdmitsOnlyItsMoveAndLeavesZeroingAlone(GameTestHelper helper) {
		AtomicBoolean erased = new AtomicBoolean(false);
		AtomicBoolean inOwnMode = new AtomicBoolean(false);
		ResourceLocation standId = ModStands.STAR_PLATINUM.getId();
		String ownMove = "heavy_punch";
		String zeroingMove = "punch";
		try (var fixture = new Fixture(helper);
				var proof = ZeroingSpectatorAccess.register(PROOF, player -> player == fixture.player && erased.get());
				var mode = ZeroingSpectatorAccess.registerOwnMode(standId, ownMove,
						user -> user == fixture.player && inOwnMode.get())) {
			fixture.give(ModStands.STAR_PLATINUM.get());
			Ability zeroing = fixture.move(zeroingMove);
			Ability own = fixture.move(ownMove);
			ZeroingAbilities.register(standId, zeroingMove);
			try {
				fixture.connection.access.clear();
				helper.assertTrue(!ZeroingSpectatorAccess.canShow(fixture.power) && !fixture.power.canUsePower(own)
						&& !fixture.power.canUsePower(zeroing), "A spectator outside the Stand's own mode was given a move");

				erased.set(true);
				helper.assertTrue(ZeroingSpectatorAccess.canShow(fixture.power) && fixture.power.canUsePower(zeroing)
						&& !fixture.power.canUsePower(own), "Outside the own mode its move changed what zeroing admits");
				erased.set(false);

				inOwnMode.set(true);
				helper.assertTrue(ZeroingSpectatorAccess.canShow(fixture.power) && fixture.power.canUsePower(own)
						&& !fixture.power.canUsePower() && !fixture.power.canUsePower(zeroing),
						"The Stand's own mode did not admit its move alone");
				helper.assertTrue(!ZeroingSpectatorAccess.isZeroingAbility(fixture.power, own),
						"The move that ends the Stand's own mode counts as zeroing");
				fixture.power.tick();
				helper.assertTrue(fixture.connection.access.isEmpty(), "The own mode was sent as a zeroing permission");

				fixture.press(own);
				StandEntity stand = fixture.assertStarted(own);
				fixture.power.tick();
				helper.assertTrue(stand.isRemoved() && !fixture.power.isSummoned(),
						"The own mode kept a Stand out beside a spectator, as only zeroing does");

				inOwnMode.set(false);
				fixture.press(own);
				helper.assertTrue(!fixture.power.isSummoned() && !ZeroingSpectatorAccess.canShow(fixture.power),
						"The move still worked after the Stand's own mode had ended");
			}
			finally {
				ZeroingAbilities.unregister(standId, zeroingMove);
			}
		}
		helper.succeed();
	}

	private static final class Fixture implements AutoCloseable {
		private final GameTestHelper helper;
		private final FakePlayer player;
		private final StandPower power;
		private final RecordingConnection connection;
		private long generation;

		private Fixture(GameTestHelper helper) {
			this.helper = helper;
			player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "ZeroingAccess"));
			connection = new RecordingConnection(player);
			player.connection = connection;
			player.moveTo(helper.absoluteVec(new Vec3(1.5, 2, 1.5)));
			power = PowerClass.STAND.attachGet(player);
		}

		private void give(EntityStandType type) {
			helper.assertTrue(helper.getLevel().addFreshEntity(player), "Could not track the fixture player");
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED, "Could not grant " + type.getId());
			power.setStamina(power.getMaxStamina());
			player.setGameMode(GameType.SPECTATOR);
		}

		private Ability move(String name) {
			Ability move = power.getAbility(name);
			helper.assertTrue(move != null, "No fixture ability " + name);
			return move;
		}

		private void press(Ability ability) {
			ClAbilityInputPacket sent = ClAbilityInputPacket.keyPress(INPUT_KEY, ++generation, player, ability,
					InputEventType.PRESS_CLICK, 0);
			IPayloadContext context = (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
					new Class<?>[] { IPayloadContext.class }, (proxy, method, args) -> {
						if (method.getName().equals("player")) {
							return player;
						}
						throw new UnsupportedOperationException(method.getName());
					});
			RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), player.registryAccess());
			try {
				// The handler constructor assigns a static type. Preserve the registered instance for later tests.
				Field typeField = ClAbilityInputPacket.class.getDeclaredField("type");
				typeField.setAccessible(true);
				Object originalType = typeField.get(null);
				try {
					var handler = new ClAbilityInputPacket.Handler(sent.type().id());
					handler.encode(sent, buf);
					handler.handle(handler.decode(buf), context);
				}
				finally {
					typeField.set(null, originalType);
				}
			}
			catch (ReflectiveOperationException e) {
				throw new IllegalStateException("Could not preserve the registered ability packet type", e);
			}
			finally {
				buf.release();
			}
		}

		private StandEntity assertStarted(Ability ability) {
			StandEntity stand = power.getSummonedStandEntity();
			helper.assertTrue(stand != null && stand.isAddedToLevel() && stand.getCurStandAction() != null
					&& stand.getCurStandAction().ability == ability,
					"The admitted input did not auto-summon the Stand and start " + ability.name());
			return stand;
		}

		@Override
		public void close() {
			try {
				power.setStand(null);
			}
			finally {
				GameTestPlayers.discardAfterFailedSetup(player);
			}
		}
	}

	private static final class RecordingConnection extends ServerGamePacketListenerImpl {
		private final List<TrZeroingSpectatorAccessPacket> access = new ArrayList<>();

		private RecordingConnection(FakePlayer player) {
			super(player.getServer(), player.connection.getConnection(), player,
					CommonListenerCookie.createInitial(player.getGameProfile(), false));
		}

		@Override
		public void send(Packet<?> packet, PacketSendListener listener) {
			if (packet instanceof ClientboundBundlePacket bundle) {
				bundle.subPackets().forEach(sub -> send(sub, null));
			}
			else if (packet instanceof ClientboundCustomPayloadPacket custom
					&& custom.payload() instanceof TrZeroingSpectatorAccessPacket payload) {
				access.add(payload);
			}
		}
	}
}
