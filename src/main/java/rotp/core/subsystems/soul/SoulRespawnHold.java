package rotp.core.subsystems.soul;

import java.util.IdentityHashMap;
import java.util.Map;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Keeps a dead player from respawning until their own soul's ascension is over (owner, 12-22), whichever button or mod
 * asks for it: ServerGamePacketListenerSoulRespawnMixin brings the client's request here. Powers that bring a player
 * back ask the player list itself and are not held up. A hold begins with the soul, or with its wait for stopped time
 * to resume, and ends with whatever ends either, the player's return to life among them; the client then hears that no
 * soul comes any more, on which its death screen opens. Kept by player object: a respawn or a new login makes another.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class SoulRespawnHold {
	/** The last way out, 30 seconds: so many ticks in which the soul's life does not run on end it and the hold. */
	static final int STALLED_TICKS = 600;
	// LivingEntity.tickDeath takes the body away at 20
	private static final int KEPT_DEATH_TIME = 18;

	private static final Map<ServerPlayer, SoulRespawnHold> HOLDS = new IdentityHashMap<>();

	private final StandPower power;
	// null while stopped time keeps it from rising
	@Nullable
	private final SoulEntity soul;
	private int life = Integer.MAX_VALUE;
	private int stalled;

	private SoulRespawnHold(StandPower power, @Nullable SoulEntity soul) {
		this.power = power;
		this.soul = soul;
	}

	/** @param soul the soul that rises, null for one that waits for stopped time to resume */
	public static void begin(ServerPlayer player, StandPower power, @Nullable SoulEntity soul) {
		HOLDS.put(player, new SoulRespawnHold(power, soul));
	}

	/** The soul does not come after all, which the client has been told. */
	public static void drop(ServerPlayer player) {
		HOLDS.remove(player);
	}

	public static boolean holds(ServerPlayer player) {
		return HOLDS.containsKey(player);
	}

	/** Whether the dead player still waits for a soul that stopped time keeps from rising. */
	public static boolean awaitsSoul(ServerPlayer player) {
		SoulRespawnHold hold = HOLDS.get(player);
		return hold != null && hold.soul == null && !hold.isOver(player);
	}

	/** Whether the player's request to respawn comes before their soul's end. */
	public static boolean refusesRespawn(ServerPlayer player) {
		SoulRespawnHold hold = HOLDS.get(player);
		if (hold == null) {
			return false;
		}
		if (hold.isOver(player)) {
			HOLDS.remove(player);
			hold.end(player);
			return false;
		}
		return true;
	}

	@SubscribeEvent
	public static void onServerTick(ServerTickEvent.Post event) {
		if (HOLDS.isEmpty()) {
			return;
		}
		HOLDS.entrySet().removeIf(entry -> {
			SoulRespawnHold hold = entry.getValue();
			hold.countStalled();
			if (!hold.isOver(entry.getKey())) {
				// a soul that stands still in stopped time does not keep the body, and would end without it
				entry.getKey().deathTime = Math.min(entry.getKey().deathTime, KEPT_DEATH_TIME);
				return false;
			}
			hold.end(entry.getKey());
			return true;
		});
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent event) {
		HOLDS.clear();
	}

	private void countStalled() {
		if (soul != null && soul.getLifeSpan() < life) {
			life = soul.getLifeSpan();
		}
		else {
			stalled++;
		}
	}

	private boolean isOver(ServerPlayer player) {
		return player.isRemoved() || !player.isDeadOrDying() || player.isSpectator()
				|| player.serverLevel().getGameRules().getBoolean(GameRules.RULE_DO_IMMEDIATE_RESPAWN)
				|| soul != null && (soul.isRemoved() || soul.level() != player.level())
				|| stalled > STALLED_TICKS;
	}

	private void end(ServerPlayer player) {
		if (soul != null && stalled > STALLED_TICKS) {
			soul.endEarly();
		}
		if (!player.isRemoved()) {
			power.tellNoSoulComes();
		}
	}
}
