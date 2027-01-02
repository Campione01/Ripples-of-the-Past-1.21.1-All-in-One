package rotp.addons.twoh.overwrite.race;

import java.util.UUID;
import java.util.function.Predicate;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohOperatorOverwrites;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.overwrite.race.RaceOrder.Operation;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.addons.twoh.time.ZeroingContest;
import rotp.core.api.stand.ZeroingEvent;

@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class RacePhaseTwoEvents {
    private static final int LEFTOVERS_EVERY_TICKS = 20;

    private RacePhaseTwoEvents() {}

    public static void register() {
        RaceArchives.registerForHistory();
        RaceRewindSlots.register();
        RaceWeaknesses.registerForHistory();
        RaceVanillaWeaknesses.register();
    }

    @SubscribeEvent
    public static void onZeroing(ZeroingEvent event) {
        var user = event.getUser();
        if (event.isAutomatic() || !user.isAlive() || user.level() != event.getLevel()
                || event.getLevel().dimension().equals(TwohRealm.DIMENSION) || StandOverwrites.isZeroingSealed(user)) return;
        restoreWrites(user, event.getLevel(), writer -> ZeroingContest.mayTakeBack(user, writer));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onClone(PlayerEvent.Clone event) {
        LivingEntity player = event.getEntity();
        if (!event.isWasDeath() || !(player.level() instanceof ServerLevel level) || RaceRewindSlots.inProgress(level.getServer())
                || !TwohConfig.value(TwohConfig.OVERWRITE_ENDS_ON_DEATH)) return;
        restoreWrites(player, level, writer -> true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        settle(event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() && event.getEntity() instanceof LivingEntity being) settle(being);
    }

    private static void settle(LivingEntity being) {
        RaceChange.settle(being);
        RaceWeaknesses.settle(being);
    }

    /** Ends what was written on somebody's race until this Dark Dimension closes. Server thread. */
    public static void leftArena(Entity entity, UUID session) {
        if (!(entity instanceof LivingEntity being)) return;
        RaceWeaknesses.endRealm(being, session);
        RaceChange.endRealm(being, session);
    }

    /**
     * A passing form can hide the race of somebody who leaves, whoever was erased leaves without a body, and after a crash
     * nobody has left at all. Each gives back what belongs to an arena he is not in as soon as that can be done.
     */
    @SubscribeEvent
    public static void endLeftovers(ServerTickEvent.Post event) {
        var server = event.getServer();
        if (server.getTickCount() % LEFTOVERS_EVERY_TICKS != 0) return;
        var writes = WeaknessWrites.existing(server);
        if (writes != null) {
            for (var write : writes.all()) {
                write.row().arena().ifPresent(arena -> endLeftover(server, write.target(), arena.session()));
            }
        }
        var archives = RaceArchives.existing(server);
        if (archives != null) archives.arenas().forEach((holder, session) -> endLeftover(server, holder, session));
    }

    private static void endLeftover(MinecraftServer server, UUID holder, UUID session) {
        if (TwohOperatorOverwrites.loaded(server, holder) instanceof LivingEntity being && being.isAlive()
                && !TwohRealm.isInSession(being, session)) {
            leftArena(being, session);
        }
    }

    private static void restoreWrites(LivingEntity target, ServerLevel level, Predicate<UUID> ofWriter) {
        // The current racial training is still present before the original slot is put back.
        for (Operation operation : Operation.values()) {
            RaceRecords.find(target, operation).filter(row -> ofWriter.test(row.getUUID("Author")))
                    .ifPresent(row -> RaceOverwrites.endRecord(target, operation, row));
        }
        RaceWeaknesses.restoreSystem(target, level, ofWriter);
        RaceChange.observeNativeRace(target);
        // The second one is what lasts under a change that was to end with a Dark Dimension, and it has a writer of its own.
        if (restoreRace(target, level, ofWriter)) restoreRace(target, level, ofWriter);
    }

    private static boolean restoreRace(LivingEntity target, ServerLevel level, Predicate<UUID> ofWriter) {
        return RaceArchives.get(level.getServer()).view(target.getUUID()).rewrite().filter(row -> ofWriter.test(row.author())).isPresent()
                && RaceChange.restoreSystem(target);
    }
}
