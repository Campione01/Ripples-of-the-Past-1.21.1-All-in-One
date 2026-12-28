package rotp.addons.ger.state;

import java.util.List;
import java.util.function.BiConsumer;

import rotp.core.api.time.event.RewindAppliedEvent;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;

/** Which side a creature was on when it could last be asked: as it died, changed or went out of memory with its chunk. */
@EventBusSubscriber(modid = GoldExperienceRequiemAddon.MOD_ID)
public final class GerRtzMarkEvents {
    private GerRtzMarkEvents() {}

    // a real death only: a loop death is cancelled before it gets here
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        tellEachMark(event.getEntity(), (mark, hostile) -> mark.died(event.getEntity().getUUID(), hostile));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        GerRtzHistory history = GerRtzHistory.existing(player.server);
        if (history == null) return;
        for (GerRtzMark mark : history.marks.values()) {
            if (!mark.owner().equals(player.getUUID()) && mark.session().playersReached().contains(player.getUUID())) {
                event.getDrops().forEach(item -> mark.playerDrops.add(item.getUUID()));
            }
        }
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getEntity().getRemovalReason() == Entity.RemovalReason.UNLOADED_TO_CHUNK
                && GerRtzWhoStays.isCreature(event.getEntity().getType())) {
            tellEachMark(event.getEntity(), (mark, hostile) ->
                    mark.wentOutOfMemory(event.getEntity().getUUID(), hostile));
        }
    }

    @SubscribeEvent
    public static void onConversion(LivingConversionEvent.Post event) {
        tellEachMark(event.getEntity(), (mark, hostile) ->
                mark.converted(event.getEntity().getUUID(), event.getOutcome().getUUID(), hostile));
    }

    /**
     * Somebody else's rewind took the user to before the first use: it never happened. The core closes the session itself
     * where the whole world went back; this is for the rewinds that do not go through its sessions.
     */
    @SubscribeEvent
    public static void onRewind(RewindAppliedEvent event) {
        GerRtzHistory history = GerRtzHistory.existing(event.getLevel().getServer());
        if (history == null) {
            return;
        }
        for (GerRtzMark mark : List.copyOf(history.marks.values())) {
            ServerPlayer owner = mark.ownerIn(event.getLevel());
            if (owner != null
                    && owner.level() == event.getLevel()
                    && event.getRewindPoint() < mark.rewindPoint()
                    && event.getRegion().contains(owner.position())
                    && !event.isExcluded(owner)) {
                GerRtzRewindService.end(event.getLevel().getServer(), mark);
            }
        }
    }

    /** With whether the creature stands against the user of each. */
    private static void tellEachMark(Entity entity, BiConsumer<GerRtzMark, Boolean> tell) {
        if (!(entity.level() instanceof ServerLevel level) || entity instanceof Player) {
            return;
        }
        GerRtzHistory history = GerRtzHistory.existing(level.getServer());
        if (history != null) {
            history.marks.values().forEach(mark ->
                    tell.accept(mark, GerSides.isHostile(mark.ownerIn(level), entity)));
        }
    }
}
