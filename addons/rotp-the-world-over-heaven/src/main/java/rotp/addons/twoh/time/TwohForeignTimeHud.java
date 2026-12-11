package rotp.addons.twoh.time;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiPredicate;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.TimeImmunityPayload.Effect;
import rotp.addons.twoh.net.TimeImmunityPayload.Kind;
import rotp.core.api.stand.WorldEffects;
import rotp.core.api.stand.StandSlots;
import rotp.core.api.time.TimeEraseWitnesses;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.api.time.event.UniverseResetExemptionEvent;
import rotp.core.powersystem.standpower.entity.StandEntity;

public final class TwohForeignTimeHud {
    private static final String KING_CRIMSON = "rotp_kingcrimson";
    private static final String MADE_IN_HEAVEN = "rotp_mih";
    private static final long REWIND_DISPLAY_TICKS = 20;
    private static final ResourceLocation UNIVERSE_RESET = ResourceLocation.fromNamespaceAndPath(MADE_IN_HEAVEN, "universe_reset");
    private static final Map<MinecraftServer, Map<UUID, Integer>> UNIVERSE_EPOCHS = new WeakHashMap<>();
    private static BiPredicate<WorldEffects.Entry, LivingEntity> slowCoverage = WorldEffects.Entry::covers;

    private record RewindCue(ResourceKey<Level> dimension, long tick, Effect effect) {}

    private static final Map<ServerPlayer, RewindCue> REWINDS = new WeakHashMap<>();

    private TwohForeignTimeHud() {}

    public static void register() {
        TwohTimeImmunity.registerHudSource(TheWorldOverHeavenAddon.id("foreign_time"), TwohForeignTimeHud::effects);
        NeoForge.EVENT_BUS.addListener(TwohForeignTimeHud::rewound);
        NeoForge.EVENT_BUS.addListener(TwohForeignTimeHud::onUniverseExemption);
    }

    static List<Effect> effects(ServerPlayer holder) {
        var level = holder.serverLevel();
        long tick = level.getGameTime();
        var entries = WorldEffects.list(level).stream()
                .filter(entry -> isErase(entry) || isAcceleration(entry) || entry.type() == WorldEffects.Type.SLOW_FIELD)
                .sorted(Comparator.comparing(entry -> entry.key().effectId()))
                .toList();
        var effects = new ArrayList<Effect>();
        for (WorldEffects.Entry entry : entries) {
            var owner = entry.owner();
            if (owner == null || owner == holder || owner instanceof StandEntity stand && stand.getUser() == holder) {
                continue;
            }
            if (entry.type() == WorldEffects.Type.SLOW_FIELD && exemptFromCoveredSlow(entry, holder)) {
                effects.add(new Effect(Kind.SLOW, ownerName(owner.getDisplayName().getString()), 1));
            } else if (isErase(entry) && TimeEraseWitnesses.actsFreely(holder, owner)) {
                effects.add(new Effect(Kind.TIME_ERASE, ownerName(owner.getDisplayName().getString()), 1));
            } else if (isAcceleration(entry) && TimeImmunities.sharesAcceleration(holder)
                    && entry.magnitude() != null && "multiplier".equals(entry.magnitude().unit())
                    && entry.magnitude().value() > 1 && entry.magnitude().value() <= Float.MAX_VALUE) {
                effects.add(new Effect(Kind.TIME_ACCELERATION, ownerName(owner.getDisplayName().getString()),
                        (float) entry.magnitude().value()));
            }
        }
        var rewind = REWINDS.get(holder);
        if (rewind != null) {
            if (rewind.dimension.equals(level.dimension()) && tick >= rewind.tick && tick - rewind.tick < REWIND_DISPLAY_TICKS) {
                effects.add(rewind.effect);
            } else {
                REWINDS.remove(holder);
            }
        }
        return effects;
    }

    /** Replaces the live coverage query for isolated tests. */
    public static BiPredicate<WorldEffects.Entry, LivingEntity> setSlowCoverage(
            BiPredicate<WorldEffects.Entry, LivingEntity> coverage) {
        var previous = slowCoverage;
        slowCoverage = Objects.requireNonNull(coverage);
        return previous;
    }

    private static boolean exemptFromCoveredSlow(WorldEffects.Entry effect, ServerPlayer holder) {
        if (TimeImmunities.exemptFromSlow(holder) && slowCoverage.test(effect, holder)) {
            return true;
        }
        return StandSlots.powers(holder).stream()
                .map(power -> power.getSummonedStandEntity()).filter(Objects::nonNull)
                .anyMatch(stand -> stand.level() == holder.level() && TimeImmunities.exemptFromSlow(stand)
                        && slowCoverage.test(effect, stand));
    }

    private static void onUniverseExemption(UniverseResetExemptionEvent event) {
        universeResetExempted(event.getPlayer(), event.getSource(), event.getEpoch(), event.getRewindPoint(),
                event.getOwnerId(), event.getOwnerName());
    }

    /** Receives the authoritative per-player decision from the reset producer. */
    public static void universeResetExempted(ServerPlayer holder, ResourceLocation source, int epoch,
            long rewindPoint, @Nullable UUID ownerId, @Nullable Component ownerName) {
        if (!UNIVERSE_RESET.equals(source) || epoch < 0 || rewindPoint < 0 || holder.getUUID().equals(ownerId)
                || !TwohTimeImmunity.isImmuneHolder(holder) || !TimeImmunities.exemptFromRewind(holder, rewindPoint)) {
            return;
        }
        var epochs = UNIVERSE_EPOCHS.computeIfAbsent(holder.server, server -> new HashMap<>());
        if (epoch <= epochs.getOrDefault(holder.getUUID(), -1)) {
            return;
        }
        epochs.put(holder.getUUID(), epoch);
        String name = ownerName == null ? Component.translatable("stand.rotp_mih.made_in_heaven").getString()
                : ownerName.getString();
        showRewind(holder, name);
    }

    private static boolean isErase(WorldEffects.Entry entry) {
        return entry.type() == WorldEffects.Type.TIME_ERASE && KING_CRIMSON.equals(entry.key().modId());
    }

    private static boolean isAcceleration(WorldEffects.Entry entry) {
        return entry.type() == WorldEffects.Type.TIME_ACCELERATION && MADE_IN_HEAVEN.equals(entry.key().modId());
    }

    private static void rewound(RewindAppliedEvent event) {
        var owner = event.getRewinder();
        if (owner == null) {
            return;
        }
        var level = event.getLevel();
        for (ServerPlayer holder : level.players()) {
            if (holder != owner && TwohTimeImmunity.isImmuneHolder(holder) && event.isExcluded(holder)
                    && TimeImmunities.exemptFromRewind(holder, event.getRewindPoint())
                    && event.getRegion().intersects(holder.getBoundingBox())) {
                showRewind(holder, owner.getDisplayName().getString());
            }
        }
    }

    private static void showRewind(ServerPlayer holder, String name) {
        var level = holder.serverLevel();
        REWINDS.put(holder, new RewindCue(level.dimension(), level.getGameTime(),
                new Effect(Kind.REWIND, ownerName(name), 1)));
    }

    private static String ownerName(String name) {
        return name.substring(0, Math.min(name.length(), 256));
    }
}

