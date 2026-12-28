package rotp.addons.twoh.overwrite.past;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.RealityOverwriteEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.standpower.type.SummonedStand;

/**
 * Whose past is kept: that of every living being in the loaded world, whoever is near, while the server allows the Stand.
 * Somebody who gets the Stand later finds what happened before. Whatever listens asks here first. Server thread only.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
final class PastWatch {
    private static boolean on;
    private static boolean overwriting;
    private static int quiet;
    @Nullable private static Entity ticking;
    private static List<Runnable> later = new ArrayList<>();

    private PastWatch() {}

    private static void look() {
        boolean was = on;
        on = PastRules.current() != null && TwohConfig.enabled();
        if (was && !on) forget();
    }

    private static void forget() {
        ticking = null;
        overwriting = false;
        later.clear();
        PastPlaces.forget();
        PastGround.forget();
        PastCare.forget();
        PastFights.forget();
        PastThings.forget();
        PastOrigins.forget();
        PastStops.forget();
    }

    static boolean isOn() {
        return on;
    }

    /** Whether somebody's tick is running while pasts are kept. */
    static boolean isActing() {
        return on && ticking != null;
    }

    /** Whether what happens to this being now is worth an entry. What a rewrite does to it is not: that is told as a rewrite. */
    static boolean watches(LivingEntity being) {
        return on && !overwriting && quiet == 0 && !being.level().isClientSide()
                && !(being instanceof FakePlayer || being instanceof ArmorStand || being instanceof SummonedStand);
    }

    /** The time a past is told in: the overworld's, which is the same everywhere. */
    static long now(Entity entity) {
        return entity.getServer().overworld().getGameTime();
    }

    /** The one whose tick is running: a Stand acts for its user, a missile or a cloud for its owner. Null between ticks. */
    @Nullable
    static LivingEntity actor() {
        return ticking == null ? null : StandNullificationEvent.standUserOf(ticking);
    }

    /** Compares at the end of the tick, when what an event announced has happened or has not. */
    static void later(Runnable look) {
        later.add(look);
    }

    @FunctionalInterface
    interface Write<E extends Exception> {
        void run() throws E;
    }

    /** Runs a write of the past itself, which is no event of its own. */
    static <E extends Exception> void quietly(Write<E> write) throws E {
        quiet++;
        try {
            write.run();
        } finally {
            quiet--;
        }
    }

    static boolean isQuiet() {
        return quiet > 0;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void beforeTick(EntityTickEvent.Pre event) {
        if (on && !event.getEntity().level().isClientSide()) ticking = event.getEntity();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void afterTick(EntityTickEvent.Post event) {
        if (ticking == event.getEntity()) ticking = null;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void beforeOverwrite(RealityOverwriteEvent.Pre event) {
        overwriting = true;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void afterOverwrite(RealityOverwriteEvent.Post event) {
        overwriting = false;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void afterServerTick(ServerTickEvent.Post event) {
        ticking = null;
        // A write that failed after its announcement has no end of its own.
        overwriting = false;
        var looks = later;
        later = new ArrayList<>();
        looks.forEach(Runnable::run);
        look();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void serverStarted(ServerStartedEvent event) {
        look();
    }

    @SubscribeEvent
    static void serverStopped(ServerStoppedEvent event) {
        on = false;
        forget();
    }
}
