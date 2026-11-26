package rotp.core.impl.npc.rps;

import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.ServerSavedData;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Verdict;
import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.init.power.ModStands;
import rotp.core.network.s2c.RPSGameStatePacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.uniqueness.StandUniqueness;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Rock Paper Scissors Kid encounter mob.
 */
public class RockPaperScissorsKidEntity extends PathfinderMob {

	public RockPaperScissorsKidEntity(EntityType<? extends RockPaperScissorsKidEntity> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return PathfinderMob.createMobAttributes()
				.add(Attributes.MAX_HEALTH, 12.0)
				.add(Attributes.MOVEMENT_SPEED, 0.3)
				.add(Attributes.FOLLOW_RANGE, 24.0);
	}

	private StandPower ensureBoyIIManPower() {
		StandPower standPower = PowerClass.STAND.attachGet(this);
		// rule 1: a kid gets Boy II Man only while no player holds it
		if (standPower.getPowerType() != ModStands.BOY_II_MAN.get()
				&& StandUniqueness.fixedStandMobMayGet(this, ModStands.BOY_II_MAN.get(), MobStandSource.SPAWN)) {
			standPower.setStand(ModStands.BOY_II_MAN.get());
		}
		return standPower;
	}

	@Override
	public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, MobSpawnType spawnType,
			@Nullable SpawnGroupData spawnGroupData) {
		ensureBoyIIManPower();
		return super.finalizeSpawn(level, difficulty, spawnType, spawnGroupData);
	}

	@Override
	protected void registerGoals() {
		super.registerGoals();
		this.goalSelector.addGoal(1, new WaterAvoidingRandomStrollGoal(this, 0.6));
		this.goalSelector.addGoal(2, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(3, new RandomLookAroundGoal(this));
	}

	@Override
	public InteractionResult mobInteract(Player player, InteractionHand hand) {
		if (hand != InteractionHand.MAIN_HAND) {
			return InteractionResult.PASS;
		}
		if (!level().isClientSide() && player instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
			StandPower standPower = ensureBoyIIManPower();
			ServerSavedData data = ServerSavedData.get(serverPlayer.getServer());
			RockPaperScissorsGame game = data.rpsPvpGames.get(serverPlayer.getUUID());
			if (game == null || !game.opponentIsNpc() || !getUUID().equals(game.opponent()) || game.isMatchOver()) {
				if (game != null && !game.opponentIsNpc()) {
					leavePvpGame(data, serverPlayer);
				}
				data.rpsPvpGames.put(serverPlayer, getUUID(), true);
				game = data.rpsPvpGames.get(serverPlayer.getUUID());
				if (game != null) {
					game.setOpponentThoughts(RockPaperScissorsGame.Pick.SCISSORS);
					if (standPower.getPowerType() == ModStands.BOY_II_MAN.get()
							&& PowerEffectImmunity.test(RockPaperScissorsGame.partTheft(serverPlayer, this)) == Verdict.VOID) {
						serverPlayer.sendSystemMessage(Component.translatable("jojo_ripples.boy_ii_man.rps.nothing_at_stake"));
					}
				}
			}
			if (game != null) {
				PacketDistributor.sendToPlayer(serverPlayer, RPSGameStatePacket.enteredGame(getId(),
						game.playerPreviousPicks(), game.opponentPreviousPicks(),
						game.round(), game.sessionEpoch()));
			}
			data.setDirty();
		}
		return InteractionResult.sidedSuccess(level().isClientSide());
	}

	// a PvP match left open by death or relog is paused (1.16 keeps it apart from kid games)
	// and its opponent is told, as the quit packet and the command do
	private static void leavePvpGame(ServerSavedData data, ServerPlayer player) {
		UUID opponent = data.rpsPvpGames.leave(player.getUUID());
		if (opponent != null) {
			ServerPlayer opponentPlayer = player.getServer().getPlayerList().getPlayer(opponent);
			if (opponentPlayer != null) {
				PacketDistributor.sendToPlayer(opponentPlayer, RPSGameStatePacket.leftGame());
			}
		}
	}
}
