package rotp.addons.twoh.overwrite.conversion.abilities;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import javax.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.core.api.entity.PlayerForms;
import rotp.core.api.power.PowerEffectImmunity.Intent;
import rotp.core.api.power.PowerEffectImmunity.Kind;

@EventBusSubscriber(modid = "rotp_twoh")
public final class MorphStatusAbilities {
    private static final WeakHashMap<ServerPlayer, Feign> FEIGNING = new WeakHashMap<>();

    private MorphStatusAbilities() {}

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        FEIGNING.values().removeIf(feign -> feign.level.getServer() == event.getServer());
    }

    static boolean areaEffect(MorphAbilityContext context, MorphAbilitySpec spec) {
        boolean dolphin = context.form().entityType() == EntityType.DOLPHIN;
        String targets = spec.text("targets", dolphin ? "swimmers" : "hostile_players");
        boolean swimmers = targets.equals("swimmers");
        if (!swimmers && !targets.equals("hostile_players")) {
            return false;
        }
        double radius = spec.number("radius", swimmers ? 5 : 50);
        boolean elder = context.form().entityType() == EntityType.ELDER_GUARDIAN;
        int refresh = spec.integer("refresh_threshold", swimmers ? 100 : elder ? 1200 : 200);
        Status state = status(spec.text("effect", swimmers ? "minecraft:dolphins_grace" : "minecraft:mining_fatigue"),
                spec.integer("duration", swimmers ? 100 : elder ? 6000 : 260), spec.integer("amplifier", elder ? 2 : 0));
        if (state == null || radius <= 0 || refresh < 0) {
            return false;
        }

        ServerPlayer caster = context.player();
        boolean applied = false;
        if (swimmers && caster.isSwimming()) {
            applied = apply(context, caster, state, Intent.BENEFICIAL);
        }
        for (ServerPlayer target : context.level().getPlayers(candidate -> candidate != caster
                && candidate.isAlive() && !candidate.isSpectator()
                && caster.distanceToSqr(candidate) < radius * radius)) {
            if (swimmers) {
                if (target.isSwimming()) {
                    applied |= apply(context, target, state, Intent.BENEFICIAL);
                }
                continue;
            }
            if (target.gameMode.isSurvival() && context.canAffect(target) && (!elder || !guardianFriend(target))
                    && warrantsRefresh(target, state, refresh)) {
                applied |= apply(context, target, state, Intent.HARMFUL);
            }
        }
        return applied;
    }

    private static boolean guardianFriend(ServerPlayer target) {
        var form = MorphAbilityService.activeForm(target);
        return form != null && (form.entityType() == EntityType.GUARDIAN || form.entityType() == EntityType.ELDER_GUARDIAN);
    }

    private static boolean warrantsRefresh(LivingEntity target, Status state, int refresh) {
        var active = target.getEffect(state.effect());
        return active == null || active.getAmplifier() < state.amplifier() || active.endsWithin(refresh - 1);
    }

    static boolean selfEffect(MorphAbilityContext context, MorphAbilitySpec spec) {
        JsonElement values = spec.parameters().get("effects");
        int duration = spec.integer("duration", 1200);
        double range = spec.number("range", 16);
        ServerPlayer caster = context.player();
        if (values == null && context.form().entityType() == EntityType.ILLUSIONER) {
            boolean invisible = apply(context, caster, new Status(MobEffects.INVISIBILITY, duration, 0),
                    Intent.BENEFICIAL);
            return castAimedStatus(context, new Status(MobEffects.BLINDNESS, 400, 0), range) || invisible;
        }
        if (values == null || !values.isJsonArray()) {
            return false;
        }

        boolean applied = false;
        for (JsonElement value : values.getAsJsonArray()) {
            Status state;
            String target = "self";
            if (value.isJsonObject()) {
                JsonObject entry = value.getAsJsonObject();
                String id = string(entry.get("effect"), string(entry.get("id"), ""));
                state = status(id, integer(entry.get("duration"), duration), integer(entry.get("amplifier"), 0));
                target = string(entry.get("target"), target);
            } else {
                state = status(string(value, ""), duration, 0);
            }
            if (state != null) {
                applied |= switch (target) {
                    case "self" -> apply(context, caster, state, intent(state.effect()));
                    case "aim" -> castAimedStatus(context, state, range);
                    default -> false;
                };
            }
        }
        return applied;
    }

    private static boolean castAimedStatus(MorphAbilityContext context, Status state, double range) {
        LivingEntity target = range > 0 ? context.target(range) : null;
        return target != null && apply(context, target, state, intent(state.effect()));
    }

    static boolean playDead(MorphAbilityContext context, MorphAbilitySpec spec) {
        ServerPlayer player = context.player();
        double threshold = spec.number("hp_below", 0.5);
        int duration = spec.integer("duration", 200);
        Status state = status(spec.text("effect", "minecraft:regeneration"), duration, spec.integer("amplifier", 0));
        if (state == null || threshold <= 0 || threshold > 1 || player.getHealth() >= player.getMaxHealth() * threshold) {
            return false;
        }
        Feign feign = new Feign(context.form(), context.level(), context.level().getGameTime() + duration);
        FEIGNING.put(player, feign);
        context.onCancel(() -> endFeign(player, feign));
        context.after(duration, () -> endFeign(player, feign));
        grantFeignEffect(context, feign, state);
        return true;
    }

    private static void grantFeignEffect(MorphAbilityContext context, Feign feign, Status state) {
        ServerPlayer player = context.player();
        int remaining = (int) (feign.until - context.level().getGameTime());
        if (remaining <= 0 || FEIGNING.get(player) != feign) {
            return;
        }
        // Give the form its own effect instance after any existing effect ends.
        var active = player.getEffect(state.effect());
        if (active != null) {
            if (active.endsWithin(remaining - 1)) {
                context.after(Math.max(1, active.getDuration()), () -> grantFeignEffect(context, feign, state));
            }
            return;
        }
        var effect = state.instance(remaining);
        context.affect(player, Kind.STATE, intent(state.effect()), () -> {
            if (player.addEffect(effect, player) && player.getEffect(state.effect()) == effect) {
                feign.ownedEffect = effect;
            }
        });
    }

    private static void endFeign(ServerPlayer player, Feign feign) {
        if (FEIGNING.remove(player, feign) && feign.ownedEffect != null
                && player.getEffect(feign.ownedEffect.getEffect()) == feign.ownedEffect) {
            player.removeEffect(feign.ownedEffect.getEffect());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void excludeFeigningTarget(LivingChangeTargetEvent event) {
        if (event.getEntity() instanceof Mob && isFeigning(event.getNewAboutToBeSetTarget())) {
            event.setNewAboutToBeSetTarget(null);
        }
    }

    @SubscribeEvent
    public static void clearFeigningTargets(EntityTickEvent.Pre event) {
        if (FEIGNING.isEmpty() || !(event.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel)) {
            return;
        }
        if (isFeigning(mob.getTarget())) {
            mob.setTarget(null);
        }
        var brain = mob.getBrain();
        if (brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
                && isFeigning(brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null))) {
            brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
        }
    }

    @SubscribeEvent
    public static void releaseMergedFeignEffect(MobEffectEvent.Added event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            var feign = FEIGNING.get(player);
            if (feign != null && feign.ownedEffect != null
                    && event.getEffectInstance().getEffect().equals(feign.ownedEffect.getEffect())) {
                feign.ownedEffect = null;
            }
        }
    }

    private static boolean isFeigning(@Nullable LivingEntity target) {
        if (!(target instanceof ServerPlayer player)) {
            return false;
        }
        Feign state = FEIGNING.get(player);
        return state != null && player.isAlive() && player.level() == state.level
                && state.level.getGameTime() < state.until && MorphAbilityService.activeForm(player) == state.form;
    }

    static boolean puff(MorphAbilityContext context, MorphAbilitySpec spec) {
        int duration = spec.integer("duration", 60);
        Status state = status(spec.text("effect", "minecraft:poison"), spec.integer("effect_duration", 60),
                spec.integer("amplifier", 0));
        if (state == null || duration < 1) {
            return false;
        }
        touch(context, state, new HashSet<>(), context.level().getGameTime() + duration);
        return true;
    }

    private static void touch(MorphAbilityContext context, Status state, Set<UUID> attempted, long until) {
        var player = context.player();
        for (LivingEntity target : context.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox(),
                candidate -> (candidate instanceof Mob || candidate instanceof Player)
                        && !candidate.getType().is(EntityTypeTags.NOT_SCARY_FOR_PUFFERFISH)
                        && context.canAffect(candidate))) {
            if (attempted.add(target.getUUID())) {
                apply(context, target, state, Intent.HARMFUL);
            }
        }
        if (context.level().getGameTime() + 1 < until) {
            context.after(1, () -> touch(context, state, attempted, until));
        }
    }

    private static boolean apply(MorphAbilityContext context, LivingEntity target, Status state, Intent intent) {
        return state.duration() > 0 && context.affect(target, Kind.STATE, intent,
                () -> target.addEffect(state.instance(state.duration()), context.player()));
    }

    private static Intent intent(Holder<MobEffect> effect) {
        return switch (effect.value().getCategory()) {
            case BENEFICIAL -> Intent.BENEFICIAL;
            case HARMFUL -> Intent.HARMFUL;
            case NEUTRAL -> Intent.NEUTRAL;
        };
    }

    @Nullable
    private static Status status(String key, int duration, int amplifier) {
        ResourceLocation id = ResourceLocation.tryParse(key);
        if (id == null || duration < 1 || amplifier < 0 || amplifier > 255) {
            return null;
        }
        return BuiltInRegistries.MOB_EFFECT.getHolder(id).map(holder -> new Status(holder, duration, amplifier)).orElse(null);
    }

    private static String string(@Nullable JsonElement value, String fallback) {
        return value instanceof JsonPrimitive primitive && primitive.isString() ? primitive.getAsString() : fallback;
    }

    private static int integer(@Nullable JsonElement value, int fallback) {
        if (value instanceof JsonPrimitive primitive && primitive.isNumber()) {
            double number = primitive.getAsDouble();
            if (number >= Integer.MIN_VALUE && number <= Integer.MAX_VALUE && number == Math.rint(number)) {
                return (int) number;
            }
        }
        return fallback;
    }

    private record Status(Holder<MobEffect> effect, int duration, int amplifier) {
        MobEffectInstance instance(int ticks) {
            return new MobEffectInstance(effect, ticks, amplifier, false, false);
        }
    }

    private static final class Feign {
        private final PlayerForms.Form form;
        private final ServerLevel level;
        private final long until;
        @Nullable private MobEffectInstance ownedEffect;

        private Feign(PlayerForms.Form form, ServerLevel level, long until) {
            this.form = form;
            this.level = level;
            this.until = until;
        }
    }
}
