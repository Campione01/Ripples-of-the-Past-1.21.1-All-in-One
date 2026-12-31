package rotp.core.gametest;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.MobDespawnEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import rotp.core.core.JojoMod;

/**
 * The cells of a game test server stand for worlds of their own. The game takes a creature away once the nearest player is
 * more than 128 blocks off (Mob.checkDespawn), and with none in its own cell that is a player of another scene. So the game's
 * creatures and the core's stay there however far that player is; an add-on's own kinds are left to its scenes, some of which
 * ask when theirs go. Peaceful takes them as ever. Add-on game test servers load this mod and are covered too.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class GameTestCreatures {
	private GameTestCreatures() {}

	// a game test server posts no ServerAboutToStartEvent; no other server asks about its creatures here
	@SubscribeEvent
	public static void onServerStarting(ServerStartingEvent event) {
		if (event.getServer() instanceof GameTestServer) {
			NeoForge.EVENT_BUS.addListener(GameTestCreatures::onDespawn);
		}
	}

	private static void onDespawn(MobDespawnEvent event) {
		Mob creature = event.getEntity();
		if (creature.level().getDifficulty() == Difficulty.PEACEFUL || !isOfTheGameOrTheCore(creature)) {
			return;
		}
		Player nearest = creature.level().getNearestPlayer(creature, -1.0);
		int despawnBlocks = creature.getType().getCategory().getDespawnDistance();
		if (nearest != null && nearest.distanceToSqr(creature) > despawnBlocks * despawnBlocks) {
			event.setResult(MobDespawnEvent.Result.DENY);
		}
	}

	private static boolean isOfTheGameOrTheCore(Mob creature) {
		String namespace = BuiltInRegistries.ENTITY_TYPE.getKey(creature.getType()).getNamespace();
		return namespace.equals(ResourceLocation.DEFAULT_NAMESPACE) || namespace.equals(JojoMod.MOD_ID);
	}
}
