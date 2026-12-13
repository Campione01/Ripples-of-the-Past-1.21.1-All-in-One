package rotp.core.gametest;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.client.hitfeel.HitFeel;
import rotp.core.client.hitfeel.HitFeel.Kind;
import rotp.core.client.hitfeel.HitFeel.Options;
import rotp.core.client.hitfeel.HitFeel.Reaction;
import rotp.core.client.hitfeel.HitFeel.Viewer;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * HitFeel's signal from the server's side: a landed Stand punch sends the vanilla damage event to the attacker and to the
 * target, each rebuilt as the client rebuilds it reads as a core Stand hit of the right kind, and with the settings on it
 * stops the picture (and for a heavy punch shakes the view) for both, with them off nothing. The client half that reads
 * the same packet is LivingEntityHitFeelMixin; the timing and caps are HitFeelSmokeTest's. Own batch: PvP and difficulty
 * are set for the server while it runs.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HitFeelGameTests {
	private static final String BATCH = "jojo_ripples_hit_feel";
	private static final Options ON = new Options(true, 1.0F, true, 1.0F);

	private HitFeelGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH)
	public static void landedStandPunchesReachAttackerAndTargetAsHitFeel(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			scene.checkHits(scene.strike("heavy_punch"), Kind.HEAVY, true);
		}
		helper.succeed();
	}

	// a scene of its own: right after a heavy punch the target's Stand-hit invulnerability (applyStandInvulDamage) takes a light one
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH)
	public static void landedLightStandPunchStopsThePictureWithoutShaking(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			scene.checkHits(scene.strike("punch"), Kind.LIGHT, false);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH)
	public static void barrageHitsStopThePictureOnlyAFewTimesASecond(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			EntityActionInstance action = scene.start("barrage");
			LivingComponentAction component = LivingComponentAction.getComponent(scene.stand);
			HitFeel attackerFeel = new HitFeel();
			HitFeel targetFeel = new HitFeel();
			int hits = 0;
			int attackerStops = 0;
			int targetStops = 0;
			for (int tick = 0; tick < 20; tick++) {
				scene.clearPackets();
				component.tick();
				for (DamageSource source : scene.damageEvents(scene.attacker)) {
					helper.assertTrue(HitFeel.attacker(source) == scene.stand && HitFeel.kind(scene.stand) == Kind.BARRAGE,
							"A barrage hit must read as the Stand's barrage, read " + source + " as " + HitFeel.kind(scene.stand));
					hits++;
					Reaction dealt = attackerFeel.react(ON, scene.hit(source), scene.attackerView(), tick * 50L);
					Reaction taken = targetFeel.react(ON, scene.hit(source), scene.targetView(), tick * 50L);
					helper.assertTrue(dealt.shake() == 0.0F && taken.shake() == 0.0F, "A barrage hit must not shake the view");
					attackerStops += dealt.holdMillis() > 0 ? 1 : 0;
					targetStops += taken.holdMillis() > 0 ? 1 : 0;
				}
			}
			helper.assertTrue(component.getAction() == action, "Fixture: the barrage ended early");
			GameTestChunkSending.assertCounted(helper, hits, "barrage damage event to the attacker");
			// one second of barrage: at most one stop in each 300 ms
			helper.assertTrue(hits > 4 && attackerStops >= 1 && attackerStops <= 4 && targetStops == attackerStops,
					"A second of barrage (" + hits + " hits) must stop the picture 1 to 4 times, stopped it " + attackerStops
							+ " times for the attacker and " + targetStops + " for the target");
		}
		helper.succeed();
	}

	private static final class Scene implements AutoCloseable {
		final GameTestHelper helper;
		final RecordingPlayer attacker;
		final RecordingPlayer target;
		final StandPower power;
		final StandType type;
		final StandEntity stand;
		final List<Runnable> cleanup = new ArrayList<>();

		Scene(GameTestHelper helper) {
			this.helper = helper;
			ServerLevel level = helper.getLevel();
			MinecraftServer server = level.getServer();
			boolean pvp = server.isPvpAllowed();
			Difficulty difficulty = level.getDifficulty();
			server.setPvpAllowed(true);
			cleanup.add(() -> server.setPvpAllowed(pvp));
			if (difficulty == Difficulty.PEACEFUL) {
				server.setDifficulty(Difficulty.NORMAL, true);
				cleanup.add(() -> server.setDifficulty(difficulty, true));
			}
			Vec3 origin = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
			attacker = new RecordingPlayer(level, "HF-attacker");
			target = new RecordingPlayer(level, "HF-target");
			attacker.join(origin);
			target.join(origin.add(0, 0, 1.5));
			attacker.setNoGravity(true);
			target.setNoGravity(true);
			target.setYRot(180);
			unprotect(target);
			target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);
			target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
			target.setHealth(500);
			GameTestChunkSending.assertTracks(helper, attacker, target, "the target");

			power = PowerClass.STAND.attachGet(attacker);
			type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
			helper.assertTrue(type != null && StandPowerTransitions.insert(power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED, "Could not grant Star Platinum");
			helper.assertTrue(type.summon(attacker, power), "Could not summon Star Platinum");
			stand = power.getSummonedStandEntity();
			helper.assertTrue(stand != null && stand.getUser() == attacker, "Missing Star Platinum entity");
			GameTestChunkSending.assertTracks(helper, attacker, stand, "its Stand");
			GameTestChunkSending.assertTracks(helper, target, stand, "the Stand");
			stand.summonLockTicks = 0;
			stand.setNoGravity(true);
			stand.moveTo(origin.x, origin.y, origin.z, 0, 0);
			stand.setYHeadRot(0);
			attacker.getData(ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS.get()).standAttackTargetLock = true;
		}

		// a survival player who has lost the join protection a real player loses in its connection tick
		private static void unprotect(ServerPlayer player) {
			player.setGameMode(GameType.SURVIVAL);
			try {
				Field protection = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
				protection.setAccessible(true);
				protection.setInt(player, 0);
			}
			catch (ReflectiveOperationException error) {
				throw new AssertionError("Could not reach ServerPlayer.spawnInvulnerableTime", error);
			}
		}

		EntityActionInstance start(String abilityName) {
			LivingComponentAction component = LivingComponentAction.getComponent(stand);
			component.setAction(null, attacker, SyncType.NO_SYNC);
			component.entityAim.setTarget(new ActionTarget(target));
			LivingComponentAction.getComponent(attacker).entityAim.setTarget(new ActionTarget(target));
			Ability ability = power.getAbility(abilityName);
			helper.assertTrue(ability instanceof EntityActionType, "Missing action " + abilityName);
			power.setStamina(power.getMaxStamina());
			EntityActionInstance action = ((EntityActionType) ability).initActionOnAbilityUse(helper.getLevel(), attacker, stand, null);
			component.setAction(action, attacker, SyncType.NO_SYNC);
			return action;
		}

		/** One punch's perform on the target: the damage events the attacker received for the target. */
		List<DamageSource> strike(String abilityName) {
			EntityActionInstance action = start(abilityName);
			clearPackets();
			float health = target.getHealth();
			action.actionPerformStart();
			helper.assertTrue(action.punchedTarget != null && action.punchedTarget.getMainEntity() == target
					&& target.getHealth() < health, "Fixture: the " + abilityName + " did not land on the target player: "
							+ action.punchedTarget + ", health " + health + " -> " + target.getHealth());
			List<DamageSource> seen = damageEvents(attacker);
			List<DamageSource> own = damageEvents(target);
			helper.assertTrue(!seen.isEmpty() && !own.isEmpty(), "A landed " + abilityName + " must send its damage event to "
					+ "the attacker and to the target, sent " + seen.size() + " and " + own.size());
			return List.of(seen.getFirst(), own.getFirst());
		}

		/** The attacker's and the target's damage event of one hit, as each client reads it. */
		void checkHits(List<DamageSource> sources, Kind kind, boolean shakes) {
			Viewer[] viewers = { attackerView(), targetView() };
			for (int i = 0; i < 2; i++) {
				DamageSource source = sources.get(i);
				String who = i == 0 ? "the attacker" : "the target";
				helper.assertTrue(HitFeel.attacker(source) == stand, "To " + who + " the hit must read as the Stand's: " + source);
				helper.assertTrue(HitFeel.kind(stand) == kind, "To " + who + " the hit must read as " + kind + ", read "
						+ HitFeel.kind(stand));
				HitFeel.Hit hit = hit(source);
				helper.assertTrue(new HitFeel().react(Options.OFF, hit, viewers[i], 0) == Reaction.NONE,
						"With the settings off a " + kind + " hit must do nothing for " + who);
				Reaction reaction = new HitFeel().react(ON, hit, viewers[i], 0);
				List<Integer> held = i == 0 ? List.of(stand.getId(), target.getId()) : List.of(stand.getId());
				helper.assertTrue(reaction.holdMillis() > 0 && reaction.held().equals(held), "A landed " + kind + " must stop "
						+ held + " for " + who + ": " + reaction);
				helper.assertTrue(shakes == reaction.shake() > 0.0F, "A landed " + kind + (shakes ? " must" : " must not")
						+ " shake the view of " + who + ": " + reaction);
			}
		}

		HitFeel.Hit hit(DamageSource source) {
			StandEntity hitter = HitFeel.attacker(source);
			return new HitFeel.Hit(hitter.getId(), hitter.getUser() != null ? hitter.getUser().getId() : -1, target.getId(),
					HitFeel.kind(hitter));
		}

		Viewer attackerView() {
			return new Viewer(attacker.getId(), attacker.getId(), stand.getId());
		}

		Viewer targetView() {
			return new Viewer(target.getId(), target.getId(), -1);
		}

		void clearPackets() {
			attacker.packets.clear();
			target.packets.clear();
		}

		/** The damage events of the target a player received, rebuilt as ClientPacketListener.handleDamageEvent does. */
		List<DamageSource> damageEvents(RecordingPlayer receiver) {
			List<DamageSource> sources = new ArrayList<>();
			for (Packet<?> packet : receiver.packets) {
				if (packet instanceof ClientboundDamageEventPacket damage && damage.entityId() == target.getId()) {
					sources.add(damage.getSource(helper.getLevel()));
				}
			}
			return sources;
		}

		@Override
		public void close() {
			LivingComponentAction.getComponent(stand).setAction(null, attacker, SyncType.NO_SYNC);
			if (power.isSummoned()) type.forceUnsummon(attacker, power);
			attacker.close();
			target.close();
			cleanup.forEach(Runnable::run);
		}
	}

	private static final class RecordingPlayer extends ServerPlayer {
		final List<Packet<?>> packets = new ArrayList<>();
		final EmbeddedChannel channel;

		RecordingPlayer(ServerLevel level, String name) {
			super(level.getServer(), level, new GameProfile(UUID.randomUUID(), name), ClientInformation.createDefault());
			Connection connection = new Connection(PacketFlow.SERVERBOUND);
			this.channel = new EmbeddedChannel(connection);
			this.connection = new ServerGamePacketListenerImpl(level.getServer(), connection, this,
					CommonListenerCookie.createInitial(getGameProfile(), false)) {
				@Override public void send(Packet<?> packet, PacketSendListener listener) {
					record(packet);
				}
			};
		}

		void join(Vec3 pos) {
			setPos(pos);
			serverLevel().addNewPlayer(this);
			GameTestChunkSending.markSentAround(this);
		}

		private void record(Packet<?> packet) {
			if (packet instanceof ClientboundBundlePacket bundle) {
				bundle.subPackets().forEach(this::record);
			}
			else {
				packets.add(packet);
			}
		}

		void close() {
			discard();
			channel.finishAndReleaseAll();
		}
	}
}
