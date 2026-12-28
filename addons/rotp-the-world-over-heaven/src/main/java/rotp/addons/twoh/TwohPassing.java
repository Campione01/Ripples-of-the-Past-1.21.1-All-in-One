package rotp.addons.twoh;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import rotp.addons.twoh.overwrite.conversion.sounds.MorphSounds;
import rotp.addons.twoh.overwrite.conversion.weaknesses.MorphWeaknesses;
import rotp.addons.twoh.overwrite.slots.CuriosSlotOverwrites;

/** What the server remembers beside a living body goes with it: at logout, at respawn, and when a creature dies or unloads. */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class TwohPassing {
    private TwohPassing() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void left(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof LivingEntity body)) {
            return;
        }
        if (body instanceof ServerPlayer player) {
            // Behind a portal he is still the same body, and his cooldowns go on.
            if (player.getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION) {
                return;
            }
            TwohCombat.forget(player);
            MorphWeaknesses.onFormChanged(player);
            MorphSounds.forget(player);
        }
        TwohVoice.forget(body);
        CuriosSlotOverwrites.forget(body);
    }
}
