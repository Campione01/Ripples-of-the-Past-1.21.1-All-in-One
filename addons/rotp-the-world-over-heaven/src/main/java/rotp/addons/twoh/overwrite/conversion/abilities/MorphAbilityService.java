package rotp.addons.twoh.overwrite.conversion.abilities;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.addons.twoh.TwohTrueDamage;
import rotp.addons.twoh.net.MorphAbilityPayload;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;
import rotp.addons.twoh.overwrite.conversion.traits.MorphTraits;
import rotp.core.api.entity.PlayerForms;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.powersystem.PowerClass;
import rotp.core.subsystems.timestop.TimeStopState;

@EventBusSubscriber(modid = "rotp_twoh")
public final class MorphAbilityService {
    private static final String PROJECTILE_SOURCE = "rotp_twoh:morph_ability_source";
    private static final double FX_DISTANCE_SQUARED = 64 * 64;
    private static final Map<ServerPlayer, PlayerState> PLAYERS = new WeakHashMap<>();
    private static volatile Provider provider = MorphAbilitySpeciesSource::abilities;
    private static BiConsumer<ServerPlayer, MorphAbilityPayload.State> stateSender = (player, payload) -> {};
    private static BiConsumer<ServerPlayer, MorphAbilityPayload.Effect> effectSender = (player, payload) -> {};

    private MorphAbilityService() {}

    @FunctionalInterface
    public interface Provider {
        List<MorphAbilitySpec> abilities(ServerPlayer player, EntityType<?> type);
    }

    public static void configure(Provider abilities) {
        provider = Objects.requireNonNull(abilities);
    }

    public static void configureSync(BiConsumer<ServerPlayer, MorphAbilityPayload.State> state,
            BiConsumer<ServerPlayer, MorphAbilityPayload.Effect> effects) {
        stateSender = Objects.requireNonNull(state);
        effectSender = Objects.requireNonNull(effects);
    }

    public static boolean cast(ServerPlayer player, int slot) {
        if (slot < 0 || slot > 1 || !canAct(player)) {
            return false;
        }
        var form = activeForm(player);
        if (form == null) {
            return false;
        }
        var spec = slot(provider.abilities(player, form.entityType()), slot);
        if (spec == null) {
            return false;
        }
        var state = state(player);
        long tick = player.serverLevel().getGameTime();
        var cooldown = state.cooldowns.get(spec.type());
        if (cooldown != null && tick < cooldown.until
                || state.pending.stream().anyMatch(cast -> cast.spec().type() == spec.type() && isCurrent(cast))) {
            return false;
        }

        var cast = new MorphAbilityContext(player, form, spec, MorphTraits.isCharged(player));
        try (var scope = cast.openScope()) {
            if (!dispatch(cast, spec)) {
                cast.cancel();
                return false;
            }
        }
        state.cooldowns.put(spec.type(), new Cooldown(tick + spec.cooldownTicks(), spec.cooldownTicks()));
        if (cast.hasPending()) {
            state.pending.add(cast);
        }
        sync(player);
        return true;
    }

    private static boolean dispatch(MorphAbilityContext cast, MorphAbilitySpec spec) {
        return switch (spec.type()) {
            case EXPLODE -> MorphWorldAbilities.explode(cast, spec);
            case SHOOT_PROJECTILE -> MorphProjectiles.cast(cast, spec);
            case TELEPORT -> MorphWorldAbilities.teleport(cast, spec);
            case SUMMON_FANGS -> MorphWorldAbilities.summonFangs(cast, spec);
            case BEAM -> MorphCombatAbilities.beam(cast, spec);
            case SONIC_BOOM -> MorphCombatAbilities.sonicBoom(cast, spec);
            case ROAR -> MorphCombatAbilities.roar(cast, spec);
            case AREA_EFFECT -> MorphStatusAbilities.areaEffect(cast, spec);
            case RAM -> MorphMotionAbilities.ram(cast, spec);
            case LEAP -> MorphMotionAbilities.leap(cast, spec);
            case DASH -> MorphMotionAbilities.dash(cast, spec);
            case SELF_EFFECT -> MorphStatusAbilities.selfEffect(cast, spec);
            case PLAY_DEAD -> MorphStatusAbilities.playDead(cast, spec);
            case PUFF -> MorphStatusAbilities.puff(cast, spec);
            case CLEAR_EFFECTS -> MorphItemAbilities.clearEffects(cast);
            case LAY_ITEM -> MorphItemAbilities.layItem(cast, spec);
            case SATURATE -> MorphItemAbilities.saturate(cast, spec);
            case DIG -> MorphItemAbilities.dig(cast, spec);
            case GRAZE -> MorphItemAbilities.graze(cast, spec);
            case INK -> MorphCreatureAbilities.ink(cast, spec);
            case TONGUE -> MorphCreatureAbilities.tongue(cast, spec);
            case CALL_FRIENDS -> MorphWorldAbilities.callFriends(cast, spec);
            case TOSS, INFECT -> false;
        };
    }

    @Nullable
    static PlayerForms.Form activeForm(ServerPlayer player) {
        return PlayerForms.form(player).filter(form -> ConversionMorphs.SOURCE.equals(form.source())).orElse(null);
    }

    private static boolean canAct(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && !TimeStopState.shouldFreezeOnServer(player);
    }

    static boolean isCurrent(MorphAbilityContext cast) {
        var player = cast.player();
        var form = activeForm(player);
        if (player.level() != cast.level() || !canAct(player) || form != cast.form()) {
            return false;
        }
        var list = provider.abilities(player, form.entityType());
        return cast.spec().type().passive() ? list.contains(cast.spec())
                : cast.spec().equals(slot(list, cast.spec().slot()));
    }

    @Nullable
    private static MorphAbilitySpec slot(List<MorphAbilitySpec> specs, int index) {
        for (var spec : specs) {
            if (spec.slot() == index) {
                return spec;
            }
        }
        return null;
    }

    private static PlayerState state(ServerPlayer player) {
        return PLAYERS.computeIfAbsent(player, ignored -> new PlayerState());
    }

    public static MorphAbilityPayload.State snapshot(ServerPlayer player) {
        return stamp(player, PLAYERS.get(player)).payload(player.serverLevel().getGameTime());
    }

    public static void sync(ServerPlayer player) {
        var state = state(player);
        var stamp = stamp(player, state);
        state.publication = stamp;
        stateSender.accept(player, stamp.payload(player.serverLevel().getGameTime()));
    }

    private static void syncIfChanged(ServerPlayer player) {
        var state = PLAYERS.get(player);
        var stamp = stamp(player, state);
        if (state == null && stamp.primary == null && stamp.secondary == null) {
            return;
        }
        if (state == null || !stamp.equals(state.publication)) {
            state(player).publication = stamp;
            stateSender.accept(player, stamp.payload(player.serverLevel().getGameTime()));
        }
    }

    private static Stamp stamp(ServerPlayer player, @Nullable PlayerState state) {
        var form = activeForm(player);
        if (form == null) {
            return new Stamp(null, null, false);
        }
        var specs = provider.abilities(player, form.entityType());
        long tick = player.serverLevel().getGameTime();
        var primary = slotStamp(slot(specs, 0), state, tick);
        var secondary = slotStamp(slot(specs, 1), state, tick);
        return new Stamp(primary, secondary, (primary != null || secondary != null) && canAct(player));
    }

    @Nullable
    private static SlotStamp slotStamp(@Nullable MorphAbilitySpec spec, @Nullable PlayerState state, long tick) {
        if (spec == null) {
            return null;
        }
        var cooldown = state == null ? null : state.cooldowns.get(spec.type());
        if (cooldown == null || cooldown.until <= tick) {
            return new SlotStamp(spec.type().id(), 0, spec.cooldownTicks());
        }
        return new SlotStamp(spec.type().id(), cooldown.until, cooldown.duration);
    }

    static Runnable observeEffects(BiConsumer<ServerPlayer, MorphAbilityPayload.Effect> observer) {
        var previous = effectSender;
        effectSender = previous.andThen(observer);
        return () -> effectSender = previous;
    }

    static void emit(MorphAbilityContext cast, MorphAbilityPayload.Effect payload) {
        var player = cast.player();
        effectSender.accept(player, payload);
        for (var viewer : cast.level().players()) {
            if (viewer != player && (viewer.distanceToSqr(payload.from()) <= FX_DISTANCE_SQUARED
                    || viewer.distanceToSqr(payload.to()) <= FX_DISTANCE_SQUARED)) {
                effectSender.accept(viewer, payload);
            }
        }
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        PLAYERS.keySet().removeIf(player -> player.getServer() == event.getServer());
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        var server = event.getServer();
        for (var player : new ArrayList<>(PLAYERS.keySet())) {
            if (player.getServer() != server) {
                continue;
            }
            var state = PLAYERS.get(player);
            if (state == null) {
                continue;
            }
            if (player.isRemoved() || !player.isAlive()) {
                state.pending.forEach(MorphAbilityContext::cancel);
                PLAYERS.remove(player);
                continue;
            }
            for (var cast : List.copyOf(state.pending)) {
                if (isCurrent(cast)) {
                    cast.advance();
                } else {
                    cast.cancel();
                }
                if (!cast.hasPending()) {
                    state.pending.remove(cast);
                }
            }
        }
        for (var player : server.getPlayerList().getPlayers()) {
            syncIfChanged(player);
        }
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            sync(player);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer player)) {
            return;
        }
        var form = activeForm(player);
        if (form == null) {
            return;
        }
        for (var spec : provider.abilities(player, form.entityType())) {
            if (spec.type() == MorphAbilitySpec.Type.INFECT) {
                try (var scope = PowerAbilityScope.open(player, PowerClass.PLAYER_POWER,
                        spec.type().scopeId(), event.getSource().getDirectEntity())) {
                    MorphInfection.tryInfect(player, event.getEntity(), spec);
                }
                return;
            }
        }
    }

    @SubscribeEvent
    public static void meleeToss(Post event) {
        var damage = event.getSource();
        if (!(damage.getEntity() instanceof ServerPlayer player) || damage.getDirectEntity() != player
                || !TwohTrueDamage.originatesAs(damage, DamageTypes.PLAYER_ATTACK) || !canAct(player)
                || (event.getNewDamage() <= 0 && event.getReduction(DamageContainer.Reduction.ABSORPTION) <= 0)) {
            return;
        }
        var form = activeForm(player);
        if (form == null) {
            return;
        }
        var spec = provider.abilities(player, form.entityType()).stream()
                .filter(candidate -> candidate.type() == MorphAbilitySpec.Type.TOSS).findFirst().orElse(null);
        if (spec == null) {
            return;
        }
        var state = state(player);
        long now = player.serverLevel().getGameTime();
        var cooldown = state.cooldowns.get(spec.type());
        if (cooldown != null && cooldown.until > now
                || state.pending.stream().anyMatch(cast -> cast.spec().type() == spec.type() && isCurrent(cast))) {
            return;
        }
        var cast = new MorphAbilityContext(player, form, spec, false);
        // Post runs before vanilla hurt knockback. Apply the lift after that hit has finished.
        cast.after(1, () -> {
            if (MorphMotionAbilities.toss(cast, event.getEntity(), spec)) {
                state.cooldowns.put(spec.type(),
                        new Cooldown(cast.level().getGameTime() + spec.cooldownTicks(), spec.cooldownTicks()));
            }
        });
        state.pending.add(cast);
    }

    @SubscribeEvent
    public static void rememberEffectSource(EntityJoinLevelEvent event) {
        var entity = event.getEntity();
        if (event.getLevel().isClientSide() || !(entity instanceof Projectile || entity instanceof AreaEffectCloud)) {
            return;
        }
        var scope = PowerAbilityScope.current();
        if (scope != null && scope.user() == owner(entity) && isMorphSource(scope.sourceId())) {
            entity.getPersistentData().putString(PROJECTILE_SOURCE, scope.sourceId().toString());
        }
    }

    @Nullable
    public static PowerAbilityScope.Scope effectSourceScope(Entity entity) {
        var id = ResourceLocation.tryParse(entity.getPersistentData().getString(PROJECTILE_SOURCE));
        if (isMorphSource(id) && owner(entity) instanceof LivingEntity owner) {
            return PowerAbilityScope.open(owner, PowerClass.PLAYER_POWER, id, entity);
        }
        return null;
    }

    @Nullable
    private static Entity owner(Entity entity) {
        if (entity instanceof Projectile projectile) {
            return projectile.getOwner();
        }
        return entity instanceof AreaEffectCloud cloud ? cloud.getOwner() : null;
    }

    private static boolean isMorphSource(@Nullable ResourceLocation id) {
        return id != null && id.getNamespace().equals("rotp_twoh") && id.getPath().startsWith("morph_ability/");
    }

    private static final class PlayerState {
        private final Map<MorphAbilitySpec.Type, Cooldown> cooldowns = new EnumMap<>(MorphAbilitySpec.Type.class);
        private final List<MorphAbilityContext> pending = new ArrayList<>();
        @Nullable private Stamp publication;
    }

    private record Cooldown(long until, int duration) {}

    private record SlotStamp(ResourceLocation id, long until, int duration) {
        MorphAbilityPayload.Slot payload(long tick) {
            return new MorphAbilityPayload.Slot(id, (int) Math.max(0, until - tick), duration);
        }
    }

    private record Stamp(@Nullable SlotStamp primary, @Nullable SlotStamp secondary, boolean usable) {
        MorphAbilityPayload.State payload(long tick) {
            return new MorphAbilityPayload.State(primary == null ? null : primary.payload(tick),
                    secondary == null ? null : secondary.payload(tick), usable);
        }
    }
}
