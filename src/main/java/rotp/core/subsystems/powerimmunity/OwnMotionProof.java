package rotp.core.subsystems.powerimmunity;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;

/**
 * Whether a player is proof now against being moved by somebody else's power, told to that player's own client, which
 * moves them ({@link rotp.core.api.entity.SteeredMotion#isProof}) and knows of no protection by itself.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class OwnMotionProof {
	private OwnMotionProof() {}

	/** What the player's client was told last. On a client of others false. */
	public static boolean isSeen(Player player) {
		return player.getExistingData(ModDataAttachmentTypes.OWN_MOTION_PROOF.get()).orElse(false);
	}

	/** Asked after each of the player's ticks: a protection begins, ends and lets one kind of harm through by rules of its own. */
	@SubscribeEvent
	public static void onPlayerTick(PlayerTickEvent.Post event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			// by a power nobody knows: what gets through to them all the same is sent (SteeredMotion)
			boolean proof = PowerEffectImmunity.isProof(player, null, null, null, Kind.DISPLACEMENT);
			if (proof != isSeen(player)) {
				player.setData(ModDataAttachmentTypes.OWN_MOTION_PROOF.get(), proof);
			}
		}
	}
}
