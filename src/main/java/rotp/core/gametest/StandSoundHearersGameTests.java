package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModSoundEvents;
import rotp.core.network.s2c.StandSkinSoundPacket;
import rotp.core.network.s2c.TrNonEntityStandSummonPacket;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 1.16: what a Stand sounds like reaches those who can hear Stands alone (StandEntity.playSound, playerCanHearStands). */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandSoundHearersGameTests {
	private StandSoundHearersGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aGuardingStandsBlockReachesStandUsersAlone(GameTestHelper helper) {
		Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
		Listener hearer = new Listener(helper, at.add(2, 0, 0), true);
		Listener deaf = new Listener(helper, at.add(-2, 0, 0), false);
		Player user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		StandType type = starPlatinum(helper);
		StandPower power = null;
		try {
			user.moveTo(at.x, at.y, at.z, 0, 0);
			user.setYHeadRot(0);
			user.getAbilities().invulnerable = false;
			helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add the Stand user");
			power = give(helper, user, type);
			helper.assertTrue(type.summon(user, power), "Could not summon Star Platinum");
			StandEntity stand = power.getSummonedStandEntity();
			power.setStamina(power.getMaxStamina());
			holdGuard(helper, user, power, stand);
			stand.moveTo(at.x, at.y, at.z + 0.5, 0, 0);
			stand.setYHeadRot(0);

			Zombie zombie = EntityType.ZOMBIE.create(helper.getLevel());
			zombie.moveTo(at.x, at.y, at.z + 3, 180, 0);
			hearer.packets.clear();
			deaf.packets.clear();
			user.hurt(helper.getLevel().damageSources().mobAttack(zombie), (float) stand.getDurability() / 2 + 3);
			helper.assertTrue(hearer.heard(ModSoundEvents.STAND_DAMAGE_BLOCK.get()),
					"A Stand user beside the guard did not hear the block");
			helper.assertTrue(!deaf.heard(ModSoundEvents.STAND_DAMAGE_BLOCK.get()),
					"A player without a Stand heard the Stand block");

			// what a sound bound to the guard asks each tick: go on while it is held, stop once the phase is over
			EntityActionInstance guard = LivingComponentAction.getCurEntityAction(stand);
			helper.assertTrue(guard != null && !guard.hasLeftPhase(ActionPhase.PERFORM), "The held guard has left its phase");
			guard.setPhaseStart(ActionPhase.RECOVERY);
			helper.assertTrue(guard.hasLeftPhase(ActionPhase.PERFORM), "A sound bound to the finished phase would go on");
		}
		finally {
			if (power != null && power.isSummoned()) type.forceUnsummon(user, power);
			user.discard();
			hearer.player.discard();
			deaf.player.discard();
		}
		helper.succeed();
	}

	// A Stand without a body has its summon and recall effect from its type, which sends them itself.
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aSummonAndRecallEffectReachesStandUsersAlone(GameTestHelper helper) {
		Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
		Listener hearer = new Listener(helper, at.add(2, 0, 0), true);
		Listener deaf = new Listener(helper, at.add(-2, 0, 0), false);
		FakePlayer summoner = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "stand-summoner"));
		RecordingConnection own = new RecordingConnection(summoner);
		StandType bodiless = new StandType(null, new MovesetBuilder(), JojoMod.resLoc("gametest_bodiless"));
		StandPower power = null;
		try {
			summoner.moveTo(at.x, at.y, at.z);
			helper.assertTrue(helper.getLevel().addFreshEntity(summoner), "Could not add the summoner");
			power = give(helper, summoner, starPlatinum(helper));
			hearer.packets.clear();
			deaf.packets.clear();

			helper.assertTrue(bodiless.summon(summoner, power), "Could not summon the Stand without a body");
			helper.assertTrue(deaf.packets.stream().anyMatch(packet -> packet instanceof ClientboundCustomPayloadPacket custom
					&& custom.payload() instanceof TrNonEntityStandSummonPacket), "Setup: the listener does not track the summoner");
			helper.assertTrue(hearer.heardEffect(ModSoundEvents.STAND_SUMMON.get())
					&& effectIn(own.packets, ModSoundEvents.STAND_SUMMON.get()), "A Stand user did not hear the summon");
			helper.assertTrue(!deaf.heardEffect(ModSoundEvents.STAND_SUMMON.get()), "A player without a Stand heard the summon");

			bodiless.forceUnsummon(summoner, power);
			helper.assertTrue(hearer.heardEffect(ModSoundEvents.STAND_UNSUMMON.get()), "A Stand user did not hear the recall");
			helper.assertTrue(!deaf.heardEffect(ModSoundEvents.STAND_UNSUMMON.get()), "A player without a Stand heard the recall");
		}
		finally {
			if (power != null && power.isSummoned()) bodiless.forceUnsummon(summoner, power);
			summoner.discard();
			hearer.player.discard();
			deaf.player.discard();
		}
		helper.succeed();
	}

	private static StandType starPlatinum(GameTestHelper helper) {
		StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
		helper.assertTrue(type != null, "Missing registered Star Platinum");
		return type;
	}

	private static StandPower give(GameTestHelper helper, Player user, StandType type) {
		StandPower power = PowerClass.STAND.attachGet(user);
		helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).status()
				== StandPowerTransitions.Status.APPLIED, "Could not grant the Stand");
		return power;
	}

	// the Stand's guard, held as a user holds it
	private static void holdGuard(GameTestHelper helper, Player user, StandPower power, StandEntity stand) {
		Ability ability = power.getAbility("guard");
		helper.assertTrue(ability instanceof EntityActionType, "Star Platinum's guard is missing");
		EntityActionType actionType = (EntityActionType) ability;
		LivingComponentAction.getComponent(stand).setAction(null, user, SyncType.NO_SYNC);
		EntityActionInstance action = actionType.createActionObj();
		actionType.initActionFromConfig(action, helper.getLevel(), user, stand);
		action.phasesLength.put(ActionPhase.BUTTON_CHARGE, 0F);
		action.phasesLength.put(ActionPhase.WINDUP, 0F);
		action.phasesLength.put(ActionPhase.PERFORM, 200F);
		action.setStartingPhase();
		LivingComponentAction.getComponent(stand).setAction(action, user, SyncType.NO_SYNC);
		helper.assertTrue(stand.isStandBlocking(), "The held guard is not blocking");
	}

	/** A server player beside the Stand, with a Stand of its own or without, and what it is sent. */
	private static final class Listener {
		final FakePlayer player;
		final List<Packet<?>> packets;

		Listener(GameTestHelper helper, Vec3 at, boolean standUser) {
			player = new FakePlayer(helper.getLevel(),
					new GameProfile(UUID.randomUUID(), standUser ? "stand-hearer" : "stand-deaf"));
			RecordingConnection connection = new RecordingConnection(player);
			packets = connection.packets;
			player.moveTo(at.x, at.y, at.z);
			helper.assertTrue(helper.getLevel().addFreshEntity(player), "Could not add a listener");
			// the chunks around count as sent, so it tracks whoever is added there
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					connection.chunkSender.dropChunk(player,
							new ChunkPos(player.chunkPosition().x + dx, player.chunkPosition().z + dz));
				}
			}
			if (standUser) give(helper, player, starPlatinum(helper));
		}

		boolean heard(SoundEvent sound) {
			return packets.stream().anyMatch(packet -> packet instanceof ClientboundSoundPacket played
					&& played.getSound().value() == sound);
		}

		boolean heardEffect(SoundEvent sound) {
			return effectIn(packets, sound);
		}
	}

	private static boolean effectIn(List<Packet<?>> packets, SoundEvent sound) {
		return packets.stream().anyMatch(packet -> packet instanceof ClientboundCustomPayloadPacket custom
				&& custom.payload() instanceof StandSkinSoundPacket played && played.sound().value() == sound);
	}

	private static final class RecordingConnection extends ServerGamePacketListenerImpl {
		final List<Packet<?>> packets = new ArrayList<>();

		RecordingConnection(FakePlayer player) {
			super(player.getServer(), player.connection.getConnection(), player,
					CommonListenerCookie.createInitial(player.getGameProfile(), false));
		}

		@Override
		public void send(Packet<?> packet) {
			if (packet instanceof ClientboundBundlePacket bundle) {
				bundle.subPackets().forEach(this::send);
			}
			else {
				packets.add(packet);
			}
		}

		@Override
		public void send(Packet<?> packet, PacketSendListener listener) {
			send(packet);
		}
	}
}
