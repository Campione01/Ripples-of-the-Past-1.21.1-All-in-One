package rotp.core.mechanics;

import java.util.Collections;
import java.util.Set;

import com.google.common.collect.MapMaker;

import rotp.core.network.s2c.TrResetDeathTimePacket;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * A dead player brought back to life where he lay, in the same ServerPlayer (Mandom's rewind loads his health of before
 * his death into it), gets no respawn: his client keeps its death screen, whose respawn button the server ignores while
 * he has health, and the clients around him go on showing him fallen. Once he ends a tick alive after ending one dead,
 * they are all told he lives (TrResetDeathTimePacket), as 1.16's Mandom told them. A revival from within his death
 * (JojoModUtil.onLivingResurrect) tells them itself and never leaves him dead at a tick's end; a respawn makes a new
 * ServerPlayer, which is why the players seen dead are told apart by identity and not by their shared entity id.
 * Run after each tick of an entity in a level (EventHandler.onEntityTick), not for a copy kept outside it.
 */
public final class InPlaceRevival {
	private static final Set<Player> SEEN_DEAD = Collections.newSetFromMap(new MapMaker().weakKeys().makeMap());

	private InPlaceRevival() {}

	public static void afterTick(Entity entity) {
		if (!(entity instanceof ServerPlayer player)) {
			return;
		}
		if (player.isDeadOrDying()) {
			SEEN_DEAD.add(player);
		}
		else if (SEEN_DEAD.remove(player) && !player.isRemoved()) {
			player.deathTime = 0;
			PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new TrResetDeathTimePacket(player.getId()));
		}
	}
}
