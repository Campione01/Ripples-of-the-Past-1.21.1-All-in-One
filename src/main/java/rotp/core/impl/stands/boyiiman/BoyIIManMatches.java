package rotp.core.impl.stands.boyiiman;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.ServerSavedData;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Intent;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.power.PowerEffectImmunity.Verdict;
import rotp.core.api.stand.StandUserSize;
import rotp.core.command.commands.RockPaperScissorsCommand;
import rotp.core.core.JojoMod;
import rotp.core.impl.npc.rps.RockPaperScissorsGame;
import rotp.core.impl.stands.boyiiman.BoyIIManAbilityMessagePacket.Message;
import rotp.core.impl.stands.boyiiman.BoyIIManTheft.StolenRef;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.network.s2c.RPSGameStatePacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The player Boy II Man's Rock-Paper-Scissors challenge, as the donor add-on's RpsMatchManager: a player is invited
 * (accept or decline in chat) unless it is forced, a mob plays at once with random picks; first to three wins. The match
 * is played on the core's game (its screen, its picks, its rounds), which tells this one each round's winner.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class BoyIIManMatches {
	public static final double CHALLENGE_RANGE = 8.0;
	public static final int INACTIVITY_TICKS = 30 * 20;
	public static final int MAX_RESOLVE_LEVEL = 4;
	static final String KEY = "jojo_ripples.boy_ii_man.rps.";
	private static final Map<UUID, Match> MATCHES = new HashMap<>();

	private BoyIIManMatches() {}

	enum Phase {
		INVITED,
		PLAYING
	}

	static final class Match {
		final UUID challenger;
		final UUID target;
		Phase phase = Phase.INVITED;
		long lastActivity;
		int challengerWins;
		int targetWins;

		Match(UUID challenger, UUID target, long now) {
			this.challenger = challenger;
			this.target = target;
			this.lastActivity = now;
		}
	}

	/** The donor's forced challenge: the user at the highest Resolve level, with the Resolve effect on. */
	public static boolean isMaxResolveActive(@Nullable StandPower power) {
		LivingEntity user = power != null ? power.getUser() : null;
		return user != null && power.getResolveLevel() >= MAX_RESOLVE_LEVEL && user.hasEffect(ModStatusEffects.RESOLVE);
	}

	public static boolean isInMatch(UUID entity) {
		return MATCHES.containsKey(entity);
	}

	public static boolean isPlaying(UUID entity) {
		Match match = MATCHES.get(entity);
		return match != null && match.phase == Phase.PLAYING;
	}

	public static void challenge(ServerPlayer challenger, LivingEntity target, boolean forced) {
		if (target == challenger) {
			return;
		}
		ServerSavedData data = ServerSavedData.get(challenger.getServer());
		String refusal = challengeRefusal(data, challenger, target);
		if (refusal != null) {
			tell(challenger, refusal);
			return;
		}
		if (refusesChallenge(challenger, target, forced)) {
			return;
		}
		Match match = new Match(challenger.getUUID(), target.getUUID(), challenger.level().getGameTime());
		MATCHES.put(match.challenger, match);
		MATCHES.put(match.target, match);
		if (target instanceof ServerPlayer invited && !forced) {
			tell(challenger, "invite_sent", invited.getDisplayName());
			invited.sendSystemMessage(Component.translatable(KEY + "invite", challenger.getDisplayName())
					.append(" ").append(button(KEY + "btn.accept", "/b2m accept", ChatFormatting.GREEN))
					.append(" ").append(button(KEY + "btn.decline", "/b2m decline", ChatFormatting.RED)));
		}
		else {
			if (forced && target instanceof ServerPlayer) {
				tell(target, "forced", challenger.getDisplayName());
			}
			start(data, match);
		}
	}

	private static double challengeRange(LivingEntity challenger) {
		return CHALLENGE_RANGE * StandUserSize.stand(challenger).reachScale();
	}

	@Nullable
	private static String challengeRefusal(ServerSavedData data, ServerPlayer challenger, LivingEntity target) {
		if (MATCHES.containsKey(challenger.getUUID()) || MATCHES.containsKey(target.getUUID())
				|| data.rpsPvpGames.has(challenger.getUUID()) || target instanceof Player && data.rpsPvpGames.has(target.getUUID())) {
			return "busy";
		}
		if (BoyIIManTheft.isRobbedByOther(target, challenger.getUUID())) {
			return "already_robbed";
		}
		if (target instanceof WitherBoss || target instanceof EnderDragon) {
			return "no_boss";
		}
		if (challenger.level() != target.level() || challenger.distanceToSqr(target) > Mth.square(challengeRange(challenger))) {
			return "too_far";
		}
		return hasStand(target) ? null : "no_stand";
	}

	static boolean refusesChallengePress(ServerPlayer challenger, LivingEntity target, boolean forced) {
		return PowerEffectImmunity.isProtected(target)
				&& challengeRefusal(ServerSavedData.get(challenger.getServer()), challenger, target) == null
				&& refusesChallenge(challenger, target, forced);
	}

	private static boolean refusesChallenge(LivingEntity challenger, LivingEntity target, boolean forced) {
		return PowerEffectImmunity.resolve(new Query(target, challenger, PowerClass.STAND,
				(forced ? ModStandAbilities.BIIM_FORCED_CHALLENGE : ModStandAbilities.BIIM_CHALLENGE).getId(),
				Kind.CONTROL, Intent.HARMFUL, false, null)) != Verdict.PASS;
	}

	public static void accept(ServerPlayer player) {
		Match match = MATCHES.get(player.getUUID());
		if (match != null && match.phase == Phase.INVITED && match.target.equals(player.getUUID())) {
			LivingEntity challenger = find(match.challenger);
			if (challenger != null && refusesChallenge(challenger, player, false)) {
				end(match);
				return;
			}
			start(ServerSavedData.get(player.getServer()), match);
		}
		else {
			tell(player, "no_invite");
		}
	}

	public static void decline(ServerPlayer player) {
		Match match = MATCHES.get(player.getUUID());
		if (match != null && match.phase == Phase.INVITED && match.target.equals(player.getUUID())) {
			cancel(ServerSavedData.get(player.getServer()), match, "declined");
		}
		else {
			tell(player, "no_invite");
		}
	}

	private static void start(ServerSavedData data, Match match) {
		LivingEntity challenger = find(match.challenger);
		LivingEntity target = find(match.target);
		if (!(challenger instanceof ServerPlayer player) || target == null) {
			cancel(data, match, "cancelled");
			return;
		}
		match.phase = Phase.PLAYING;
		match.lastActivity = player.level().getGameTime();
		if (target instanceof ServerPlayer opponent) {
			// a fresh match, not a paused /rps one between them
			data.rpsPvpGames.discardPaused(player.getUUID(), opponent.getUUID());
			RockPaperScissorsCommand.startGame(data, player, opponent);
		}
		else {
			UUID oldOpponent = data.rpsPvpGames.leave(player.getUUID());
			ServerPlayer oldOpponentPlayer = oldOpponent != null ? player.getServer().getPlayerList().getPlayer(oldOpponent) : null;
			if (oldOpponentPlayer != null) {
				PacketDistributor.sendToPlayer(oldOpponentPlayer, RPSGameStatePacket.leftGame());
			}
			data.rpsPvpGames.put(player, target.getUUID(), true);
			RockPaperScissorsGame game = data.rpsPvpGames.get(player.getUUID());
			PacketDistributor.sendToPlayer(player, RPSGameStatePacket.enteredGame(target.getId(),
					List.of(), List.of(), game.round(), game.sessionEpoch()));
		}
		data.setDirty();
		tellBoth(match, "started");
	}

	/** Called by the core's game after each round of a match it plays, with the round's winner (null for a draw). */
	public static void onRoundResolved(ServerPlayer picker, LivingEntity opponent, @Nullable LivingEntity roundWinner,
			boolean gameOver) {
		Match match = MATCHES.get(picker.getUUID());
		if (match == null || match.phase != Phase.PLAYING
				|| !(match.challenger.equals(opponent.getUUID()) || match.target.equals(opponent.getUUID()))) {
			return;
		}
		LivingEntity challenger = find(match.challenger);
		LivingEntity target = find(match.target);
		if (challenger == null || target == null) {
			return;
		}
		match.lastActivity = picker.level().getGameTime();
		if (roundWinner != null && roundWinner.getUUID().equals(match.challenger)) {
			match.challengerWins++;
			boolean weakened = BoyIIManTheft.tryAddVictimTemp(target, 1, challenger, challenger.getUUID());
			if (weakened) {
				stealEffects(target);
			}
			tell(challenger, "round_won");
			if (weakened) {
				tell(challenger, "steal_thief");
			}
			voice(challenger, ModSoundEvents.OYANAGI_ROUND_WIN);
			tell(target, "round_lost");
			if (weakened) {
				tell(target, "steal_victim", challenger.getDisplayName());
			}
		}
		else if (roundWinner != null && roundWinner.getUUID().equals(match.target)) {
			match.targetWins++;
			tell(target, "round_won");
			tell(challenger, "round_lost");
			voice(challenger, ModSoundEvents.OYANAGI_ROUND_LOSE);
		}
		if (gameOver || match.challengerWins >= RockPaperScissorsGame.WINS_NEEDED || match.targetWins >= RockPaperScissorsGame.WINS_NEEDED) {
			finish(match, challenger, target);
		}
	}

	private static void finish(Match match, LivingEntity challenger, LivingEntity target) {
		BoyIIManTheft.clearVictimTemp(target);
		if (match.challengerWins > match.targetWins) {
			tell(challenger, "match_won");
			tell(target, "match_lost");
			voice(challenger, ModSoundEvents.OYANAGI_MATCH_WIN);
			if (!BoyIIManTheft.canStealMore(challenger, target)) {
				tell(challenger, "stolen_full", BoyIIManTheft.MAX_STOLEN);
			}
			else {
				StolenRef stolen = BoyIIManTheft.pickStealable(target);
				if (stolen == null) {
					tell(challenger, "no_ability");
				}
				else if (BoyIIManTheft.trySteal(challenger, target, stolen)) {
					stealEffects(target);
					voice(challenger, ModSoundEvents.OYANAGI_STEAL);
					tellAbility(challenger, Message.STOLEN_THIEF, stolen, null);
					tellAbility(target, Message.STOLEN_VICTIM, stolen, challenger.getDisplayName());
				}
			}
		}
		else {
			tell(target, "match_won");
			tell(challenger, "match_lost");
			voice(challenger, ModSoundEvents.OYANAGI_MATCH_LOSE);
			StolenRef returned = BoyIIManTheft.returnOne(challenger, target);
			if (returned != null) {
				tellAbility(target, Message.RETURNED_VICTIM, returned, null);
				tellAbility(challenger, Message.RETURNED_THIEF, returned, null);
			}
			else {
				tell(target, "nothing_to_return");
			}
		}
		end(match);
	}

	private static void end(Match match) {
		MATCHES.remove(match.challenger);
		MATCHES.remove(match.target);
	}

	private static void cancel(ServerSavedData data, Match match, String reasonKey) {
		if (match.phase == Phase.PLAYING) {
			LivingEntity target = find(match.target);
			if (target != null) {
				BoyIIManTheft.clearVictimTemp(target);
			}
			for (UUID side : List.of(match.challenger, match.target)) {
				RockPaperScissorsGame game = data.rpsPvpGames.get(side);
				UUID other = side.equals(match.challenger) ? match.target : match.challenger;
				if (game != null && other.equals(game.opponent())) {
					data.rpsPvpGames.remove(side);
					if (find(side) instanceof ServerPlayer player) {
						PacketDistributor.sendToPlayer(player, RPSGameStatePacket.leftGame());
					}
				}
			}
			data.rpsPvpGames.discardPaused(match.challenger, match.target);
			data.setDirty();
		}
		tellBoth(match, reasonKey);
		end(match);
	}

	private static void tick(MinecraftServer server) {
		if (MATCHES.isEmpty()) {
			return;
		}
		ServerSavedData data = ServerSavedData.get(server);
		boolean slowTick = server.getTickCount() % 20 == 0;
		for (Match match : new ArrayList<>(new LinkedHashSet<>(MATCHES.values()))) {
			if (MATCHES.get(match.challenger) != match) {
				continue;
			}
			LivingEntity challenger = find(match.challenger);
			LivingEntity target = find(match.target);
			if (challenger == null || target == null) {
				cancel(data, match, "cancelled");
				continue;
			}
			if (match.phase == Phase.PLAYING) {
				RockPaperScissorsGame game = data.rpsPvpGames.get(match.challenger);
				if (game == null || !match.target.equals(game.opponent())) {
					// the screen was left
					cancel(data, match, "cancelled");
					continue;
				}
			}
			if (slowTick) {
				double maxDistance = challengeRange(challenger) * 2.0;
				if (challenger.level() != target.level() || challenger.distanceToSqr(target) > maxDistance * maxDistance) {
					cancel(data, match, "too_far");
				}
				else if (challenger.level().getGameTime() - match.lastActivity > INACTIVITY_TICKS) {
					cancel(data, match, "timeout");
				}
			}
		}
	}


	private static boolean hasStand(LivingEntity entity) {
		StandPower power = StandPower.get(entity);
		return power != null && power.hasPower();
	}

	@Nullable
	private static LivingEntity find(UUID id) {
		return BoyIIManTheft.findEntity(id);
	}

	private static void stealEffects(LivingEntity victim) {
		victim.level().playSound(null, victim.blockPosition(), ModSoundEvents.BOY_II_MAN_STEAL.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
	}

	// the donor's Voice: Ken's line where he stands
	static void voice(LivingEntity user, Holder<SoundEvent> line) {
		if (user instanceof Player && !user.level().isClientSide()) {
			user.level().playSound(null, user.getX(), user.getY(), user.getZ(), line, SoundSource.PLAYERS, 1.0F, 1.0F);
		}
	}

	private static MutableComponent button(String labelKey, String command, ChatFormatting color) {
		return Component.translatable(labelKey).withStyle(style -> style
				.withColor(color)
				.withBold(true)
				.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
				.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(command))));
	}

	private static void tell(@Nullable Entity entity, String key, Object... args) {
		if (entity instanceof ServerPlayer player) {
			player.sendSystemMessage(Component.translatable(KEY + key, args));
		}
	}

	private static void tellAbility(Entity entity, Message message, StolenRef ability, @Nullable Component thief) {
		if (entity instanceof ServerPlayer player) {
			PacketDistributor.sendToPlayer(player,
					new BoyIIManAbilityMessagePacket(message, ability, Optional.ofNullable(thief)));
		}
	}

	private static void tellBoth(Match match, String key) {
		tell(find(match.challenger), key);
		tell(find(match.target), key);
	}


	@SubscribeEvent
	public static void onServerTick(ServerTickEvent.Post event) {
		tick(event.getServer());
	}

	@SubscribeEvent
	public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
		Match match = MATCHES.get(event.getEntity().getUUID());
		if (match != null && event.getEntity().getServer() != null) {
			cancel(ServerSavedData.get(event.getEntity().getServer()), match, "cancelled");
		}
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent event) {
		MATCHES.clear();
	}
}
