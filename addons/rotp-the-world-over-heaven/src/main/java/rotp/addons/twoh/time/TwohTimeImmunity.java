package rotp.addons.twoh.time;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.net.TimeImmunityPayload;
import rotp.addons.twoh.net.TimeImmunityPayload.Effect;
import rotp.addons.twoh.net.TimeImmunityPayload.Kind;
import rotp.core.api.stand.HitAnswerExemptions;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.time.TimeEraseWitnesses;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.timestop.TimeStopAwareness;
import rotp.core.api.timestop.TimeStopAwarenessProviders;
import rotp.core.api.timestop.TimeStopEntityMovementAuthorizers;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopState;

public final class TwohTimeImmunity {
    private static final ResourceLocation SOURCE = TheWorldOverHeavenAddon.id("time_immunity");
    private record HudSnapshot(ResourceKey<Level> dimension, TimeImmunityPayload payload) {}

    private static final Map<ServerPlayer, HudSnapshot> LAST_SENT = new WeakHashMap<>();
    private static final Map<ResourceLocation, Function<ServerPlayer, List<Effect>>> HUD_SOURCES = new LinkedHashMap<>();
    private static BooleanSupplier enabled = () -> true;
    private static BiConsumer<ServerPlayer, TimeImmunityPayload> hudSender = (holder, payload) -> {};

    private TwohTimeImmunity() {}

    public static void register() {
        TimeStopEntityMovementAuthorizers.register(SOURCE, entity -> isImmuneHolder(entity) && entity instanceof Player);
        TimeStopAwarenessProviders.register(SOURCE,
                player -> isImmuneHolder(player) ? TimeStopAwareness.FULL : TimeStopAwareness.NONE);
        TimeEraseWitnesses.register(SOURCE,
                (witness, eraser, question) -> witness != eraser && isImmuneHolder(witness),
                TimeEraseWitnesses.Question.SEES_ERASER, TimeEraseWitnesses.Question.KEEPS_PLACE,
                TimeEraseWitnesses.Question.ACTS_FREELY);
        TimeImmunities.register(SOURCE, (entity, question, rewindPoint) -> isImmuneHolder(entity));
        HitAnswerExemptions.register(TheWorldOverHeavenAddon.id("hit_answer_exemption"), (victim, source) ->
                TwohConfig.enabled() && (holder(StandNullificationEvent.standUserOf(source.getEntity())) != null
                        || holder(StandNullificationEvent.standUserOf(source.getDirectEntity())) != null
                        || source.typeHolder().unwrapKey().map(key -> key.location().getNamespace().equals(
                                TheWorldOverHeavenAddon.MOD_ID)).orElse(false)));
        NeoForge.EVENT_BUS.addListener(TwohTimeImmunity::onLevelTick);
    }

    public static BooleanSupplier setEnabled(BooleanSupplier setting) {
        var previous = enabled;
        enabled = Objects.requireNonNull(setting);
        return previous;
    }

    public static BiConsumer<ServerPlayer, TimeImmunityPayload> setHudSender(
            BiConsumer<ServerPlayer, TimeImmunityPayload> sender) {
        var previous = hudSender;
        hudSender = Objects.requireNonNull(sender);
        return previous;
    }

    /** A foreign time effect can report its actual coverage, resolved owner and shared rate for this holder. */
    public static synchronized void registerHudSource(ResourceLocation owner,
            Function<ServerPlayer, List<Effect>> source) {
        if (HUD_SOURCES.putIfAbsent(Objects.requireNonNull(owner), Objects.requireNonNull(source)) != null) {
            throw new IllegalArgumentException("Duplicate time immunity display source " + owner);
        }
    }

    public static @Nullable Player holder(@Nullable Entity entity) {
        Player player = entity instanceof Player owner ? owner
                : entity instanceof StandEntity stand && TheWorldOverHeavenAddon.STAND_ID.equals(stand.getStandType())
                        && stand.getUser() instanceof Player owner ? owner : null;
        return player != null && player.level() == entity.level() && player.isAlive() && entity.isAlive()
                && TheWorldOverHeavenAddon.isTwoh(player) ? player : null;
    }

    static boolean isImmuneHolder(Entity entity) {
        return TwohConfig.enabled() && enabled.getAsBoolean() && holder(entity) != null;
    }

    private static void onLevelTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level) {
            for (ServerPlayer player : level.players()) {
                syncHud(player);
            }
        }
    }

    private static void syncHud(ServerPlayer player) {
        TimeImmunityPayload current = isImmuneHolder(player) ? hudSnapshot(player) : TimeImmunityPayload.EMPTY;
        if (current.effects().isEmpty()) {
            if (LAST_SENT.remove(player) != null) {
                hudSender.accept(player, current);
            }
            return;
        }
        var snapshot = new HudSnapshot(player.serverLevel().dimension(), current);
        if (!snapshot.equals(LAST_SENT.put(player, snapshot))) {
            hudSender.accept(player, current);
        }
    }

    private static TimeImmunityPayload hudSnapshot(ServerPlayer player) {
        var level = player.serverLevel();
        List<Effect> effects = new ArrayList<>();
        level.getExistingData(ModDataAttachmentTypes.TIME_STOP.get()).ifPresent(state ->
                state.getInstances().stream()
                        .filter(stop -> stop.isActive() && stop.userId() != player.getId() && !stop.absolute()
                                && stop.covers(player.chunkPosition()))
                        .sorted(Comparator.comparingInt(TimeStopState.Instance::id))
                        .forEach(stop -> {
                            if (level.getEntity(stop.userId()) instanceof LivingEntity owner) {
                                String name = owner.getDisplayName().getString();
                                effects.add(new Effect(Kind.TIME_STOP, name.substring(0, Math.min(name.length(), 256)), 1));
                            }
                        }));
        synchronized (TwohTimeImmunity.class) {
            for (var source : HUD_SOURCES.values()) {
                effects.addAll(source.apply(player));
            }
        }
        return new TimeImmunityPayload(effects.stream().limit(TimeImmunityPayload.MAX_EFFECTS).toList());
    }
}
