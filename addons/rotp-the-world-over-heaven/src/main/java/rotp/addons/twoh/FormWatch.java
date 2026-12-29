package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.FormTrials;
import rotp.addons.twoh.overwrite.conversion.ConversionEvents;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.undo.WriteLog;

/**
 * Some kinds go at once, by themselves, when they lack whoever or whatever their mod makes them for: they vanish, die of nothing
 * or leave another one in their place. Then the change is taken back, its souls return, and nobody is offered the kind any more.
 * Server thread.
 */
final class FormWatch {
    /** A thing that has lasted so long stays; what makes it go later is part of its life, as a bee that flies into its hive. */
    private static final int WATCHED_TICKS = 5;

    private record Watched(ServerPlayer author, ConversionResult form, long paidSouls) {}
    private record Lost(UUID body, Watched change) {}

    private static final Map<UUID, Watched> WATCHED = new HashMap<>();
    private static final List<Lost> LOST = new ArrayList<>();
    /** The watched one whose own tick is running. The events come on other threads too: the client's, and those that generate a world. */
    private static final ThreadLocal<Entity> TICKING = new ThreadLocal<>();
    /** What came into the world in that tick. */
    private static final List<Entity> CAME = new ArrayList<>();

    private FormWatch() {}

    static void register(IEventBus bus) {
        bus.addListener(EntityTickEvent.Pre.class, event -> {
            if (event.getEntity().level().isClientSide) return;
            if (!WATCHED.isEmpty() && WATCHED.containsKey(event.getEntity().getUUID())) TICKING.set(event.getEntity());
        });
        bus.addListener(EntityTickEvent.Post.class, event -> {
            if (event.getEntity().level().isClientSide || event.getEntity() != TICKING.get()) return;
            TICKING.remove();
            var ticked = event.getEntity().getUUID();
            if (event.getEntity().tickCount >= WATCHED_TICKS) WATCHED.remove(ticked);
            // What it left in its place would be there beside what it is made of.
            if (LOST.stream().anyMatch(one -> one.body().equals(ticked))) CAME.forEach(Entity::discard);
            CAME.clear();
        });
        bus.addListener(EntityJoinLevelEvent.class, event -> {
            if (event.getLevel().isClientSide()) return;
            var ticking = TICKING.get();
            if (ticking != null && ticking.level() == event.getLevel()) CAME.add(event.getEntity());
        });
        // Before anybody takes the going of a thing for the end of the being in it.
        bus.addListener(EventPriority.HIGHEST, EntityLeaveLevelEvent.class, FormWatch::left);
        bus.addListener(EventPriority.HIGHEST, LivingDeathEvent.class, FormWatch::dies);
        // It became another creature, and that is the one now. By then the game has taken the former out of the world.
        bus.addListener(LivingConversionEvent.Post.class, event -> {
            var former = event.getEntity().getUUID();
            WATCHED.remove(former);
            LOST.removeIf(one -> one.body().equals(former));
        });
        bus.addListener(ServerTickEvent.Post.class, event -> takeBack(event.getServer()));
        bus.addListener(ServerStoppedEvent.class, event -> {
            WATCHED.clear();
            LOST.clear();
            CAME.clear();
            TICKING.remove();
        });
    }

    /**
     * @param made      what a change has just put into the world; null and a drop are not watched
     * @param paidSouls what he paid for it
     */
    static void watch(ServerPlayer author, @Nullable Entity made, ConversionResult form, long paidSouls) {
        if (made != null && !(made instanceof ItemEntity)) WATCHED.put(made.getUUID(), new Watched(author, form, paidSouls));
    }

    private static void left(EntityLeaveLevelEvent event) {
        var gone = event.getEntity();
        if (WATCHED.isEmpty() || event.getLevel().isClientSide()) return;
        var change = WATCHED.remove(gone.getUUID());
        // Whoever else takes it away has his reason, and what dies has lived.
        boolean byItself = gone == TICKING.get() && gone.isRemoved() && gone.getRemovalReason().shouldDestroy()
                && !(gone instanceof LivingEntity living && living.isDeadOrDying());
        if (change == null || !byItself) return;
        ConversionEvents.isTakenBack(gone);
        LOST.add(new Lost(gone.getUUID(), change));
    }

    /** One that kills itself in its own tick, as the game's own command does it, is as good as gone. It lives until the tick is over. */
    private static void dies(LivingDeathEvent event) {
        var body = event.getEntity();
        if (body != TICKING.get() || !event.getSource().is(DamageTypes.GENERIC_KILL)) return;
        var change = WATCHED.remove(body.getUUID());
        if (change == null) return;
        event.setCanceled(true);
        body.setHealth(body.getMaxHealth());
        LOST.add(new Lost(body.getUUID(), change));
    }

    private static void takeBack(MinecraftServer server) {
        if (LOST.isEmpty()) return;
        var lost = List.copyOf(LOST);
        LOST.clear();
        for (var one : lost) {
            var change = one.change();
            FormTrials.brokeOff(server, change.form(), "goes by itself at once", null);
            // He may have died since.
            var author = Objects.requireNonNullElse(server.getPlayerList().getPlayer(change.author().getUUID()), change.author());
            var being = ConversionService.writeOn(server, one.body());
            var write = being != null ? being : WriteLog.all(server).stream().filter(row -> row.made().containsKey(one.body()))
                    .map(WriteLog.Write::id).findFirst().orElse(null);
            if (write == null) continue;
            TwohSoulEnergy.add(author, change.paidSouls());
            OwnWrites.takeBack(author, Set.of(write));
        }
    }
}
