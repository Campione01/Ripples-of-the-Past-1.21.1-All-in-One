package rotp.addons.kingcrimson.epitaph.replay;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import rotp.addons.kingcrimson.epitaph.EpitaphSession;
import rotp.addons.kingcrimson.epitaph.record.Checkpoint;
import rotp.addons.kingcrimson.epitaph.record.EntityTrack;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp;
import rotp.addons.kingcrimson.epitaph.replay.PuppetBinder.Binding;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalStateService;
import rotp.addons.kingcrimson.state.KingCrimsonTimeEraseProjectionService;
import rotp.core.api.history.WorldCopies;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * The end of a track: the body stands where its phantom stood, and takes its phantom's end state. The saved data of
 * the phantom, with the real UUIDs back in it, is loaded onto the body, which keeps the health fate left it, its
 * place, whatever was taken out of its data when the copy was made (its raid, its lead, its riders), and what it holds,
 * wears and carries: the ops have moved these things for real, and whoever took one or put one in since the press did so
 * once. It keeps too what somebody did to it that the phantom's future says nothing of: it was tamed, sheared, given a
 * potion. Its target is the body of its phantom's target. From there it decides anew. A player and an entity made of
 * parts take nothing but what the ops did. What a goal kept to itself and an action in progress are not carried.
 */
public final class ReleaseState {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Kept from the body as it is now: what is not the phantom's to say. */
    private static final List<String> KEPT = List.of("UUID", "Pos", "Team", "RaidId", "leash", "Passengers", "NeoForgeData");
    private static final List<String> GEAR = List.of("HandItems", "ArmorItems");
    private static final String BODY_ARMOR = "body_armor_item";
    private static final String EFFECTS = "active_effects";

    private ReleaseState() {}

    public static void apply(EpitaphSession session, Binding binding) {
        Entity body = binding.body;
        if (body.isRemoved()) {
            return;
        }
        Checkpoint state = binding.track.checkpoint();
        if (state != null && !(body instanceof Player) && !(body instanceof StandEntity) && !body.isMultipartEntity()) {
            try {
                CompoundTag data = state.data().copy();
                session.room().uuids().toReals(data);
                CompoundTag now = body.saveWithoutId(new CompoundTag());
                CompoundTag began = state.began() != null ? state.began().copy() : now.copy();
                session.room().uuids().toReals(began);
                keepWhatIsReal(session, binding, data, began, now);
                // The entity data of the mods stays the own of the body: a load would put new objects in its place, and such
                // an object may hold what its saved form does not (the Stand power of the core holds its Stand). Out of the
                // present state too, or a backpack with a protected stack would come back with nothing but that one.
                data.remove(AttachmentHolder.ATTACHMENTS_NBT_KEY);
                now.remove(AttachmentHolder.ATTACHMENTS_NBT_KEY);
                List<ItemStack> displaced = EpitaphProtectedItems.prepareEntityState(body, data, now);
                if (body instanceof LivingEntity living) {
                    data.putFloat("Health", living.getHealth());
                    dropEffectsNotIn(living, data);
                }
                // No EntityStateRestore.restoreAttributes: a saved modifier the phantom lacks is what somebody really did to the body.
                body.load(data);
                WorldCopies.lay(session.level(), body.position(), displaced);
                if (body instanceof LivingEntity living) {
                    ActionMirror.takePower(session, binding, living);
                }
            }
            catch (RuntimeException failure) {
                LOGGER.warn("Epitaph[release] the end state of a {} could not be put on its body; it goes on as it is",
                        BuiltInRegistries.ENTITY_TYPE.getKey(body.getType()), failure);
            }
        }
        EpitaphSession.PressMind atPress = session.isFate() ? null : session.pressMind(body);
        if (body instanceof Mob mob && atPress != null) {
            // NH-12: what the caster's foreseen self drew on itself in the vision is not his; it is set on what it was set on
            if (mob instanceof net.minecraft.world.entity.NeutralMob neutral) {
                neutral.setPersistentAngerTarget(atPress.angryAt());
                neutral.setRemainingPersistentAngerTime(atPress.angerTime());
            }
            LivingEntity target = atPress.target();
            mob.setTarget(target != null && target.isAlive() && !target.isRemoved() ? target : null);
            mob.getNavigation().stop();
        } else if (body instanceof Mob mob) {
            Entity target = state != null ? session.bodyOf(state.target()) : null;
            // T7: one who erases time is out of reach, and his decoy stands for him.
            if (!(target instanceof ServerPlayer hunted && KingCrimsonTemporalStateService.isErasing(hunted)
                    && KingCrimsonTimeEraseProjectionService.retarget(hunted, mob))) {
                mob.setTarget(target instanceof LivingEntity living && living.isAlive() ? living : null);
            }
            mob.getNavigation().stop();
        }
    }

    /**
     * Puts into the end state of the phantom what is the body's own, and what somebody changed on the body that the phantom
     * had to its end as it was at the press.
     */
    private static void keepWhatIsReal(EpitaphSession session, Binding binding, CompoundTag end, CompoundTag began,
            CompoundTag now) {
        Map<String, Tag> merged = new HashMap<>();
        if (binding.body instanceof LivingEntity living) {
            for (String key : GEAR) {
                merged.put(key, gear(living, end.get(key), began.get(key), now.get(key)));
            }
            merged.put(BODY_ARMOR, worn(living, end.get(BODY_ARMOR), began.get(BODY_ARMOR), now.get(BODY_ARMOR)));
            merged.put(EFFECTS, effects(session, binding, end, began, now));
            keepChanged(memories(end), memories(began), memories(now), Set.of());
        }
        keepChanged(end, began, now, own(binding.body));
        merged.forEach((key, value) -> put(end, key, value));
    }

    private static void keepChanged(CompoundTag end, CompoundTag began, CompoundTag now, Set<String> own) {
        Set<String> keys = new HashSet<>(end.getAllKeys());
        keys.addAll(now.getAllKeys());
        for (String key : keys) {
            Tag is = now.get(key);
            if (own.contains(key) || !Objects.equals(is, began.get(key)) && Objects.equals(end.get(key), began.get(key))) {
                put(end, key, is);
            }
        }
    }

    // As the game saves them.
    private static Set<String> own(Entity body) {
        Set<String> keys = new HashSet<>(KEPT);
        if (body instanceof LivingEntity) {
            keys.addAll(List.of("HandDropChances", "ArmorDropChances", "body_armor_drop_chance"));
        }
        if (body instanceof AbstractHorse) {
            keys.addAll(List.of("ChestedHorse", "Items", "SaddleItem"));
        }
        if (body instanceof ContainerEntity) {
            keys.addAll(List.of("Items", "LootTable", "LootTableSeed"));
        }
        if (body instanceof InventoryCarrier) {
            keys.add(InventoryCarrier.TAG_INVENTORY);
        }
        if (body instanceof ItemEntity) {
            keys.add("Item");
        }
        if (body instanceof ExperienceOrb) {
            // Those that become one do so by themselves (OpExecutor).
            keys.addAll(List.of("Count", "Value"));
        }
        return keys;
    }

    @Nullable
    private static Tag gear(LivingEntity body, @Nullable Tag end, @Nullable Tag began, @Nullable Tag now) {
        if (!(end instanceof ListTag ends && began instanceof ListTag then && now instanceof ListTag is
                && ends.size() == is.size() && then.size() == is.size())) {
            return now;
        }
        ListTag gear = new ListTag();
        for (int slot = 0; slot < is.size(); slot++) {
            gear.add(worn(body, ends.get(slot), then.get(slot), is.get(slot)));
        }
        return gear;
    }

    // What the phantom did to a thing by itself, as the body would have in the ticks it did not live: a helmet worn by the
    // sun, a crossbow drawn. The hits on it have been the body's own.
    @Nullable
    private static Tag worn(LivingEntity body, @Nullable Tag end, @Nullable Tag began, @Nullable Tag now) {
        return now instanceof CompoundTag is && is.equals(began) && end instanceof CompoundTag ends
                && ends.getString("id").equals(is.getString("id")) && ends.getInt("count") == is.getInt("count")
                && !EpitaphProtectedItems.protectsSavedStack(is, body.registryAccess()) ? end : now;
    }

    private static CompoundTag memories(CompoundTag saved) {
        return saved.getCompound("Brain").getCompound("memories");
    }

    // Those of a body on its track do not run out, so an effect the record gave it or took off it is as the phantom has it.
    private static ListTag effects(EpitaphSession session, Binding binding, CompoundTag end, CompoundTag began, CompoundTag now) {
        CompoundTag effects = effectsById(end);
        CompoundTag then = effectsById(began);
        CompoundTag is = effectsById(now);
        Set<String> changed = new HashSet<>(then.getAllKeys());
        changed.addAll(is.getAllKeys());
        changed.removeIf(id -> Objects.equals(then.get(id), is.get(id)) || effects.contains(id) && !then.contains(id));
        if (!changed.isEmpty()) {
            changed.removeAll(foreseenEffects(session, binding.track));
        }
        for (String id : changed) {
            if (is.contains(id)) {
                effects.put(id, is.get(id));
            } else {
                effects.remove(id);
            }
        }
        ListTag merged = new ListTag();
        for (String id : effects.getAllKeys()) {
            merged.add(effects.get(id));
        }
        return merged;
    }

    private static CompoundTag effectsById(CompoundTag saved) {
        CompoundTag effects = new CompoundTag();
        for (Tag effect : saved.getList(EFFECTS, Tag.TAG_COMPOUND)) {
            effects.put(((CompoundTag) effect).getString("id"), effect);
        }
        return effects;
    }

    private static Set<String> foreseenEffects(EpitaphSession session, EntityTrack track) {
        Set<String> ids = new HashSet<>();
        for (int tick = track.firstTick(); tick <= track.lastTick(); tick++) {
            for (RecordedOp op : session.record().ops(tick)) {
                if (op instanceof RecordedOp.Effect given && given.victim().equals(track.key())) {
                    ids.add(idOf(given.effect().getEffect()));
                } else if (op instanceof RecordedOp.EffectRemoved gone && gone.victim().equals(track.key())) {
                    ids.add(idOf(gone.effect()));
                }
            }
        }
        return ids;
    }

    private static String idOf(Holder<MobEffect> effect) {
        return effect.unwrapKey().map(key -> key.location().toString()).orElse("");
    }

    private static void put(CompoundTag data, String key, @Nullable Tag value) {
        if (value != null) {
            // A copy: the present state is read once more, for the items proof against Stands in it.
            data.put(key, value.copy());
        } else {
            data.remove(key);
        }
    }

    // Loading saved data puts its effects on and takes none off: what the phantom no longer has is taken off first.
    private static void dropEffectsNotIn(LivingEntity living, CompoundTag data) {
        Set<String> kept = effectsById(data).getAllKeys();
        for (MobEffectInstance effect : List.copyOf(living.getActiveEffects())) {
            if (!kept.contains(idOf(effect.getEffect()))) {
                living.removeEffect(effect.getEffect());
            }
        }
    }
}
