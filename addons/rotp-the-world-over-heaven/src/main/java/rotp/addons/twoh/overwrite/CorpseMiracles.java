package rotp.addons.twoh.overwrite;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import org.joml.Vector3f;
import rotp.addons.twoh.CorpsePower;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.OwnerCombatMemory;

/** Passive resistance and the server side of the Light of the Corpse. */
public final class CorpseMiracles {
    private static final int LASTING_LIMIT = 20 * 60;
    private static final int WILL_PROTECTION = 20 * 10;
    private static final double LIGHT_RANGE = 8;
    private static final String PROTECTED_UNTIL = "rotp_twoh:corpse_light_will_until";
    private static final ResourceLocation DATA = TheWorldOverHeavenAddon.id("rotp_twoh/corpse_light.json");
    private static final ResourceLocation LOVE_TRAIN = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "love_train");
    private static final ResourceLocation FIRE = TheWorldOverHeavenAddon.id("set_fire");
    private static final ResourceLocation FREEZE = TheWorldOverHeavenAddon.id("set_freeze");
    private static final DustParticleOptions GOLD = new DustParticleOptions(new Vector3f(1, 0.72F, 0.2F), 1);
    private static volatile LightRules rules = new LightRules(Set.of(), Set.of());

    private CorpseMiracles() {}

    public static void register(IEventBus bus) {
        bus.addListener((AddReloadListenerEvent event) -> event.addListener(new Loader()));
    }

    public static boolean resists(LivingEntity writer, LivingEntity target) {
        return writer != target && partCount(target) > partCount(writer);
    }

    public static boolean repels(LivingEntity target) {
        var custody = CorpseCustody.get();
        return custody != null && (custody.countParts(target) == CorpsePower.PART_COUNT || custody.hostingLoveTrain(target))
                || target.getActiveEffects().stream().anyMatch(effect ->
                effect.getEffect().is(LOVE_TRAIN)
                        || effect.getEffect().is(ResourceLocation.fromNamespaceAndPath("rotp_d4c", "love_train_light_wall")));
    }

    /**
     * Ends the Love Train of a user on the server, as D4C ends one it cannot keep up; somebody without one is left alone.
     * The Corpse is back with whoever gave it before this returns.
     */
    public static void endLoveTrain(LivingEntity user) {
        var custody = CorpseCustody.get();
        if (custody == null) return;
        var running = user.getActiveEffects().stream().map(MobEffectInstance::getEffect)
                .filter(effect -> effect.is(LOVE_TRAIN)).findFirst();
        if (running.isPresent() && user.removeEffect(running.get()) && user instanceof ServerPlayer player) {
            custody.afterLoveTrain(player);
        }
    }

    public static int partCount(LivingEntity holder) {
        var custody = CorpseCustody.get();
        return custody == null ? 0 : custody.countParts(holder);
    }

    public static long resistedDuration(long duration) {
        return duration > 0 ? Math.max(1, duration / 2) : LASTING_LIMIT;
    }

    public static void showResistance(ServerPlayer writer, LivingEntity target) {
        var message = Component.translatable("message.rotp_twoh.corpse.weakens");
        writer.displayClientMessage(message, true);
        if (target instanceof ServerPlayer player && player != writer) player.displayClientMessage(message, true);
    }

    public static boolean protectsWill(LivingEntity target) {
        return target.level() instanceof ServerLevel level
                && target.getPersistentData().getLong(PROTECTED_UNTIL) > OverwriteStates.gameTime(level);
    }

    public static boolean clear(LivingEntity holder, LivingEntity target, Consumer<ServerPlayer> sync) {
        if (!(holder.level() instanceof ServerLevel level) || target.level() != level || !holder.isAlive()
                || !target.isAlive() || holder.distanceToSqr(target) > LIGHT_RANGE * LIGHT_RANGE
                || !allies(holder, target, level) || partCount(holder) == 0) return false;
        boolean changed = clearRecords(holder, target, level, sync);
        changed |= clearTimer(holder, target, level, FIRE, target.getRemainingFireTicks(), target::setRemainingFireTicks);
        changed |= clearTimer(holder, target, level, FREEZE, target.getTicksFrozen(), target::setTicksFrozen);
        for (var id : rules.effects()) {
            var type = BuiltInRegistries.MOB_EFFECT.getHolder(ResourceKey.create(Registries.MOB_EFFECT, id));
            if (type.isPresent() && !ownerMatches(holder, target.getPersistentData().getCompound(sourceKey(id)))
                    && target.removeEffect(type.get())) {
                target.getPersistentData().remove(sourceKey(id));
                changed = true;
            }
        }
        if (!changed) return false;
        target.getPersistentData().putLong(PROTECTED_UNTIL, OverwriteStates.gameTime(level) + WILL_PROTECTION);
        level.sendParticles(GOLD, target.getX(), target.getY(0.55), target.getZ(), 20, 0.35, 0.5, 0.35, 0);
        if (target instanceof ServerPlayer player) {
            sync.accept(player);
            player.displayClientMessage(Component.translatable("message.rotp_twoh.corpse.light"), true);
        }
        return true;
    }

    private static boolean clearRecords(LivingEntity holder, LivingEntity target, ServerLevel level,
            Consumer<ServerPlayer> sync) {
        boolean changed = false;
        var open = new ArrayDeque<>(OverwriteStates.records(target));
        for (var record = open.poll(); record != null; record = open.poll()) {
            if (record.hostile() && rules.operations().contains(record.operation())
                    && !holder.getUUID().equals(record.author()) && OverwriteStates.active(target, record)
                    && OverwriteStates.restore(target, record.id())) {
                changed = true;
                var author = level.getServer().getPlayerList().getPlayer(record.author());
                if (author != null && author != target) sync.accept(author);
                if (record.realm() != null) open.addAll(record.realm().covered());
            }
        }
        return changed;
    }

    private static boolean allies(LivingEntity holder, LivingEntity target, ServerLevel level) {
        if (holder == target || holder.isAlliedTo(target) || CreatureBonds.alliedByBond(holder, target)
                || target instanceof OwnableEntity pet && holder.getUUID().equals(pet.getOwnerUUID())) return true;
        if (!(holder instanceof ServerPlayer) || !(target instanceof ServerPlayer)) return false;
        var holderId = holder.getUUID();
        var targetId = target.getUUID();
        long now = level.getGameTime();
        return !OwnerCombatMemory.isFight(holderId, targetId, now) && !OwnerCombatMemory.isFight(targetId, holderId, now)
                && !OwnerCombatMemory.attackedRecently(holderId, targetId, now)
                && !OwnerCombatMemory.attackedRecently(targetId, holderId, now);
    }

    public static void recordTimer(LivingEntity writer, LivingEntity target, ResourceLocation operation,
            int before, int written) {
        String key = sourceKey(operation);
        if (written <= before || !(target.level() instanceof ServerLevel level)) {
            target.getPersistentData().remove(key);
            return;
        }
        var data = author(writer);
        data.putLong("start", OverwriteStates.gameTime(level));
        data.putInt("before", Math.max(0, before));
        data.putInt("ticks", written);
        target.getPersistentData().put(key, data);
    }

    private static boolean clearTimer(LivingEntity holder, LivingEntity target, ServerLevel level,
            ResourceLocation id, int ticks, IntConsumer setTicks) {
        if (!rules.operations().contains(id) || ticks <= 0) return false;
        String key = sourceKey(id);
        var data = target.getPersistentData().getCompound(key);
        if (!data.contains("start", Tag.TAG_LONG) || ownerMatches(holder, data)) return false;
        long elapsed = OverwriteStates.gameTime(level) - data.getLong("start");
        if (elapsed >= data.getInt("ticks") || ticks > data.getInt("ticks")) return false;
        int remaining = (int) Math.max(0, data.getInt("before") - elapsed);
        if (remaining >= ticks) return false;
        setTicks.accept(remaining);
        target.getPersistentData().remove(key);
        return true;
    }

    public static void recordWithering(LivingEntity writer, LivingEntity target, ResourceLocation effect) {
        target.getPersistentData().put(sourceKey(effect), author(writer));
    }

    private static CompoundTag author(LivingEntity writer) {
        var data = new CompoundTag();
        data.putUUID("writer", writer.getUUID());
        return data;
    }

    private static boolean ownerMatches(LivingEntity holder, CompoundTag data) {
        return data.hasUUID("writer") && holder.getUUID().equals(data.getUUID("writer"));
    }

    private static String sourceKey(ResourceLocation id) {
        return "rotp_twoh:corpse_light_source/" + id;
    }

    private record LightRules(Set<ResourceLocation> operations, Set<ResourceLocation> effects) {}

    private static final class Loader extends SimplePreparableReloadListener<LightRules> {
        @Override
        protected LightRules prepare(ResourceManager resources, ProfilerFiller profiler) {
            var resource = resources.getResource(DATA);
            if (resource.isEmpty()) return new LightRules(Set.of(), Set.of());
            try (var reader = resource.get().openAsReader()) {
                JsonObject json = GsonHelper.parse(reader);
                return new LightRules(ids(json, "operations"), ids(json, "effects"));
            } catch (IOException | RuntimeException error) {
                LogUtils.getLogger().error("Cannot load {}", DATA, error);
                return rules;
            }
        }

        @Override
        protected void apply(LightRules loaded, ResourceManager resources, ProfilerFiller profiler) {
            rules = loaded;
        }

        private static Set<ResourceLocation> ids(JsonObject json, String key) {
            return StreamSupport.stream(GsonHelper.getAsJsonArray(json, key).spliterator(), false)
                    .map(value -> ResourceLocation.parse(value.getAsString())).collect(Collectors.toUnmodifiableSet());
        }
    }
}
