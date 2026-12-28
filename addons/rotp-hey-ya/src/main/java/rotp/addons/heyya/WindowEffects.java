package rotp.addons.heyya;

import java.util.Objects;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import rotp.core.api.creature.CreatureBonds;

/** The three grants share vanilla's two effect slots. Keep the independent, aging vanilla baseline. */
@EventBusSubscriber(modid = HeyYaMod.MOD_ID)
public final class WindowEffects {
    private static final String POTIONS = "WindowPotions";
    private static final String PERSONAL = "Personal";
    private static final String BORROWED = "Borrowed";
    private static final String SLIDE = "Slide";

    private WindowEffects() {}

    static void cheer(LivingEntity recipient, LivingEntity user, long now) {
        if (recipient == user && !CreatureBonds.isBonded(user)) {
            WindowWrites.nativeCheer(user, now);
            change(user, PERSONAL, now + 160, user);
        } else {
            change(recipient, BORROWED, now + 160, user);
        }
    }

    static boolean borrowed(LivingEntity recipient, long until) {
        return change(recipient, BORROWED, until, null);
    }

    static boolean personal(LivingEntity recipient, long until) {
        return change(recipient, PERSONAL, until, null);
    }

    static boolean slide(LivingEntity recipient, long until) {
        return change(recipient, SLIDE, until, null);
    }

    static void checkpoint(LivingEntity user) {
        var state = HeyYaWrite.peek(user);
        if (!state.contains(POTIONS)) return;
        var layers = state.getCompound(POTIONS);
        long now = user.level().getGameTime();
        if (Math.max(layers.getLong(PERSONAL), Math.max(layers.getLong(BORROWED), layers.getLong(SLIDE))) >= now) {
            // Vanilla saves relative durations. The world clock keeps advancing while the holder is away.
            layers.putLong("LastTick", now);
        }
    }

    static void resume(LivingEntity user) {
        var layers = HeyYaWrite.peek(user).getCompound(POTIONS);
        if (!layers.isEmpty()) projectLayers(user, layers.copy(), true, null);
    }

    private static boolean change(LivingEntity user, String slot, long until, LivingEntity source) {
        long now = user.level().getGameTime();
        var layers = HeyYaWrite.peek(user).getCompound(POTIONS).copy();
        if (until <= now && !layers.contains(slot)) return true;
        if (until > now) layers.putLong(slot, until);
        else layers.remove(slot);
        return projectLayers(user, layers, !slot.equals(SLIDE), source);
    }

    private static boolean projectLayers(LivingEntity user, CompoundTag layers, boolean haste, LivingEntity source) {
        long now = user.level().getGameTime();
        long cheer = Math.max(layers.getLong(PERSONAL), layers.getLong(BORROWED));
        long slide = layers.getLong(SLIDE);
        var speed = user.getEffect(MobEffects.MOVEMENT_SPEED);
        if (!project(user, MobEffects.MOVEMENT_SPEED, "Speed", layers, cheer, slide, source)) return false;
        if (haste && !project(user, MobEffects.DIG_SPEED, "Haste", layers, cheer, 0, source)) {
            install(user, MobEffects.MOVEMENT_SPEED, speed, source);
            return false;
        }
        if (Math.max(cheer, slide) <= now) HeyYaWrite.data(user).remove(POTIONS);
        else HeyYaWrite.data(user).put(POTIONS, layers);
        return true;
    }

    private static boolean project(LivingEntity user, Holder<MobEffect> type, String key,
            CompoundTag layers, long cheer, long slide, LivingEntity source) {
        long now = user.level().getGameTime();
        var previous = layers.getCompound(key);
        var live = user.getEffect(type);
        var base = baseline(previous, live, layers.contains("LastTick") ? layers.getLong("LastTick") : now);
        var desired = copy(base);
        if (cheer > now) desired = merge(desired, new MobEffectInstance(type, (int) (cheer - now)));
        if (slide > now) desired = merge(desired, new MobEffectInstance(type, (int) (slide - now), 1));
        if (!install(user, type, desired, source)) return false;
        if (Math.max(cheer, slide) > now) layers.put(key, snapshot(base, desired, now));
        else layers.remove(key);
        return true;
    }

    private static boolean install(LivingEntity user, Holder<MobEffect> type, MobEffectInstance effect,
            LivingEntity source) {
        var current = user.getEffect(type);
        if (Objects.equals(saved(effect), saved(current))) return true;
        if (effect == null) return user.removeEffect(type);
        user.forceAddEffect(effect, source);
        return user.getEffect(type) == effect;
    }

    // Vanilla merges in place, including weaker incoming effects that never surface before undo.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void added(MobEffectEvent.Added event) {
        var user = event.getEntity();
        if (user.level().isClientSide() || !user.hasData(HeyYaMod.WRITES)) return;
        var incoming = event.getEffectInstance();
        var type = incoming.getEffect();
        String key = type.equals(MobEffects.MOVEMENT_SPEED) ? "Speed" : type.equals(MobEffects.DIG_SPEED) ? "Haste" : null;
        if (key == null) return;
        var layers = HeyYaWrite.peek(user).getCompound(POTIONS);
        if (!layers.contains(key)) return;
        long now = user.level().getGameTime();
        if (layers.getLong(PERSONAL) <= now && layers.getLong(BORROWED) <= now && layers.getLong(SLIDE) <= now) {
            HeyYaWrite.data(user).remove(POTIONS);
            return;
        }
        var old = event.getOldEffectInstance();
        var base = baseline(layers.getCompound(key), old, now);
        layers.put(key, snapshot(merge(base, incoming), merge(copy(old), incoming), now));
    }

    private static MobEffectInstance baseline(CompoundTag previous, MobEffectInstance live, long now) {
        if (!previous.isEmpty() && live != null) {
            long age = Math.max(0, now - previous.getLong("Time"));
            var actual = saved(live);
            // The effect tick and a write may run in either order within a server tick.
            for (long elapsed : new long[] { age, age + 1, Math.max(0, age - 1), 0 }) {
                if (actual.equals(aged(previous.getCompound("Visible"), elapsed))) {
                    var left = aged(previous.getCompound("Other"), elapsed);
                    return left == null ? null : MobEffectInstance.load(left);
                }
            }
        }
        return copy(live);
    }

    private static CompoundTag snapshot(MobEffectInstance base, MobEffectInstance visible, long now) {
        var snapshot = new CompoundTag();
        snapshot.putLong("Time", now);
        if (base != null) snapshot.put("Other", base.save());
        if (visible != null) snapshot.put("Visible", visible.save());
        return snapshot;
    }

    private static MobEffectInstance merge(MobEffectInstance base, MobEffectInstance addition) {
        if (base == null) return copy(addition);
        base.update(addition);
        return base;
    }

    private static CompoundTag saved(MobEffectInstance effect) {
        return effect == null ? null : (CompoundTag) effect.save();
    }

    private static MobEffectInstance copy(MobEffectInstance effect) {
        return effect == null ? null : MobEffectInstance.load(saved(effect));
    }

    private static CompoundTag aged(CompoundTag saved, long elapsed) {
        if (saved.isEmpty()) return null;
        var left = saved.copy();
        var hidden = aged(saved.getCompound("hidden_effect"), elapsed);
        left.remove("hidden_effect");
        if (hidden != null) left.put("hidden_effect", hidden);
        int duration = saved.getInt("duration");
        if (duration == MobEffectInstance.INFINITE_DURATION) return left;
        if (duration <= elapsed) {
            // Only the root of a vanilla effect chain carries the registry id.
            if (hidden != null && saved.contains("id")) hidden.putString("id", saved.getString("id"));
            return hidden;
        }
        left.putInt("duration", (int) (duration - elapsed));
        return left;
    }
}
