package rotp.addons.ger.state;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.history.ReturnForm;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldSession.Being;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.time.TimeImmunities;
import rotp.core.subsystems.history.copy.BlockCopies;
import rotp.core.subsystems.history.image.AttachmentHistory;

/** One press. Only those going back pass through the core's return form. Those staying keep their live bodies. */
final class GerRtzReturnForm implements ReturnForm {
    private static final String EFFECTS = "active_effects";
    private static final Set<String> HARM = Set.of(
            "rotp_hd:book_state", "rotp_hd:book_command_state", "rotp_hd:written_command_state",
            "rotp_echoes:freeze_state", "rotp_nextalbum:living_aging", "rotp_zgd:mold_state",
            "rotp_kraft_work:lock_state", "rotp_kraft_work:held_still", "rotp_metallica:iron_state",
            "rotp_tl:lock_state", "rotp_the_hand:erased_health", "rotp_sw:plundered",
            "speedking:heat_vision_target_state", "rotp_ttr:tears_wound_state", "rotp_civilwar:materialize_effect",
            "rotp_whitesnake:memory_loss_state", "jojo_ripples:hamon_hypnosis_state",
            "jojo_ripples:ge_lifeshot_state", "jojo_ripples:ge_stuck_objects_state");
    private static final Set<String> NEUTRAL_HARM = Set.of(
            "rotp_d4c:mummification", "rotp_echoes:sound_haunt", "rotp_tl:lock_effect", "rotp_twoh:dark_fog",
            "rotp_ttr:tears", "rotp_zbc:sat", "rotp_cream:voided", "rotp_stone_free:string_decomposition",
            "jojo_ripples:mr_president_key_removed", "jojo_ripples:mr_president_turtle_form",
            "rotp_hd:book_effect", "rotp_hd:blindness_entity_effect", "rotp_hd:kys_effect", "rotp_hd:cannot_move",
            "rotp_hd:forgot_attack", "rotp_hd:forgot_second_hand", "rotp_hd:forgot_swim", "rotp_hd:forgot_run",
            "rotp_hd:forgot_jump", "rotp_hd:forgot_break", "rotp_hd:forgot_craft", "rotp_hd:forgot_stand",
            "rotp_hd:forgot_containers", "rotp_hd:forgot_shift");

    private final GerRtzMark mark;
    private final Map<UUID, Being> beings = new HashMap<>();
    final Set<UUID> stays;
    /** They go back, but as friends do. */
    private final Set<UUID> refilledFriends;

    GerRtzReturnForm(ServerPlayer owner, GerRtzMark mark) {
        this.mark = mark;
        stays = GerRtzWhoStays.of(owner, mark, beings);
        refilledFriends = GerRtzWhoStays.takeOutRefilled(mark, beings, stays);
    }

    /** The square exposes creatures' saved forms. Only the user needs a separate sample, without inventory or position. */
    static CompoundTag noteOwner(ServerPlayer user) {
        CompoundTag saved = new CompoundTag();
        saved.putFloat("Health", user.getHealth());
        saved.putFloat("AbsorptionAmount", user.getAbsorptionAmount());
        saved.putShort("Air", (short) user.getAirSupply());
        saved.putInt("foodLevel", user.getFoodData().getFoodLevel());
        saved.putFloat("foodSaturationLevel", user.getFoodData().getSaturationLevel());
        saved.putFloat("foodExhaustionLevel", user.getFoodData().getExhaustionLevel());
        saved.putInt("XpLevel", user.experienceLevel);
        saved.putFloat("XpP", user.experienceProgress);
        saved.putInt("XpTotal", user.totalExperience);
        ListTag effects = new ListTag();
        user.getActiveEffects().forEach(effect -> effects.add(effect.save()));
        saved.put(EFFECTS, effects);
        CompoundTag powers = GerRtzPowers.sample(user);
        if (powers != null) saved.put(Entity.ATTACHMENTS_NBT_KEY, powers);
        return saved;
    }

    @Override
    public CompoundTag of(UUID id, CompoundTag then, @Nullable CompoundTag now) {
        Being being = beings.get(id);
        if (being != null && (being.kind() == null || !GerRtzWhoStays.isCreature(being.kind()))) return then;
        CompoundTag data = then.getCompound(Entity.ATTACHMENTS_NBT_KEY);
        data.remove("rotp_silver_chariot_requiem:requiem_soul_state");
        if (being == null && now == null) {
            // The core found no readable file for this absent player.
            return then;
        }
        if (being != null && (being.gone() || mark.diedFriendly(id) && now != null && health(now) <= 0)) {
            // A dead friend returns from the mark. Its corpse's zero health must not become the restored health.
            return then;
        }
        if (now == null || refilledFriends.contains(id)) {
            // Alive, stored with its chunk: there is no later form to compare. Or a friend, with whom nothing is.
            return then;
        }
        CompoundTag before = body(then);
        boolean parts = before != then;
        String hp = parts ? "health" : "Health";
        String absorption = parts ? "absorption" : "AbsorptionAmount";
        before.putFloat(hp, Math.min(before.getFloat(hp), health(now)));
        before.putFloat(absorption, Math.min(before.getFloat(absorption), absorption(now)));
        before.put(parts ? "effects" : EFFECTS, worseEffects(then, now));
        then.putShort("Fire", (short) Math.max(then.getShort("Fire"), now.getShort("Fire")));
        then.putInt("TicksFrozen", Math.max(then.getInt("TicksFrozen"), now.getInt("TicksFrozen")));
        then.putShort("Air", (short) Math.min(then.getShort("Air"), now.getShort("Air")));
        if (being == null) {
            then.putInt("foodLevel", Math.min(then.getInt("foodLevel"), now.getInt("foodLevel")));
            then.putFloat("foodSaturationLevel", Math.min(then.getFloat("foodSaturationLevel"), now.getFloat("foodSaturationLevel")));
            then.putFloat("foodExhaustionLevel", Math.max(then.getFloat("foodExhaustionLevel"), now.getFloat("foodExhaustionLevel")));
            if (experience(now) < experience(then)) {
                for (String key : List.of("XpLevel", "XpP", "XpTotal")) then.put(key, now.get(key).copy());
            }
        }
        CompoundTag current = now.getCompound(Entity.ATTACHMENTS_NBT_KEY);
        GerRtzPowers.worse(data, current);
        if (!data.isEmpty()) then.put(Entity.ATTACHMENTS_NBT_KEY, data);
        AttachmentHistory.keepCurrent(then, now, HARM);
        return then;
    }

    private static double experience(CompoundTag saved) {
        return (double) saved.getInt("XpLevel") + saved.getFloat("XpP");
    }

    private static CompoundTag body(CompoundTag saved) {
        return saved.contains(BlockCopies.PARTS) ? saved.getCompound(BlockCopies.PARTS) : saved;
    }

    private static float health(CompoundTag saved) {
        return saved.contains(BlockCopies.PARTS) ? body(saved).getFloat("health") : saved.getFloat("Health");
    }

    private static float absorption(CompoundTag saved) {
        return saved.contains(BlockCopies.PARTS) ? body(saved).getFloat("absorption") : saved.getFloat("AbsorptionAmount");
    }

    private static Map<Holder<MobEffect>, MobEffectInstance> effects(CompoundTag saved) {
        Map<Holder<MobEffect>, MobEffectInstance> result = new HashMap<>();
        for (Tag entry : body(saved).getList(saved.contains(BlockCopies.PARTS) ? "effects" : EFFECTS, Tag.TAG_COMPOUND)) {
            MobEffectInstance effect = MobEffectInstance.load((CompoundTag) entry);
            if (effect != null) result.put(effect.getEffect(), effect);
        }
        return result;
    }

    private static boolean harms(MobEffectInstance effect) {
        return effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL
                || NEUTRAL_HARM.contains(effect.getEffect().getRegisteredName());
    }

    private static int duration(MobEffectInstance effect) {
        return effect.isInfiniteDuration() ? Integer.MAX_VALUE : effect.getDuration();
    }

    private static ListTag worseEffects(CompoundTag then, CompoundTag now) {
        var earlier = effects(then);
        var current = effects(now);
        ListTag result = new ListTag();
        earlier.forEach((kind, old) -> {
            boolean harm = harms(old);
            MobEffectInstance active = current.remove(kind);
            if (active == null) {
                if (harm) result.add(old.save());
                return;
            }
            MobEffectInstance strength = (active.getAmplifier() > old.getAmplifier()) == harm ? active : old;
            MobEffectInstance length = (duration(active) > duration(old)) == harm ? active : old;
            CompoundTag saved = (CompoundTag) strength.save();
            saved.putInt("duration", length.getDuration());
            result.add(saved);
        });
        current.values().stream().filter(GerRtzReturnForm::harms).forEach(effect -> result.add(effect.save()));
        return result;
    }

    void restoreFriends(ServerPlayer user, RewindRequest request) {
        Set<UUID> restored = new HashSet<>();
        restored.add(user.getUUID());
        restore(user, user, mark.ownerThen);
        LivingEntity stand = GoldExperienceRequiemAddon.activeStand(user);
        if (stand != null) {
            restored.add(stand.getUUID());
            clearHarm(user, stand);
        }
        for (Being being : beings.values()) {
            UUID id = being.id();
            if (!(GerRtzWhoStays.find(user.server, id) instanceof LivingEntity living) || !living.isAlive()
                    || !GerRtzWhoStays.isCreature(living.getType())) continue;
            boolean revived = !request.untouched().contains(id)
                    && (mark.diedFriendly(id) || being.gone() || refilledFriends.contains(id))
                    && !GerSides.isHostile(user, living);
            if (!stays.contains(id) && !revived) continue;
            if (TimeImmunities.exemptFromRewind(living, mark.rewindPoint(), GerRtzRewindService.rewinder(mark.owner()))) continue;
            restored.add(id);
            restore(user, living, being.then());
        }
        FateLedger.takeBack(user.server, mark.rewindPoint(), node -> restored.contains(node.subject()));
    }

    private void restore(ServerPlayer user, LivingEntity living, @Nullable CompoundTag then) {
        clearHarm(user, living);
        if (then == null) return;
        GerRtzPowers.restore(living, then.getCompound(Entity.ATTACHMENTS_NBT_KEY));
        int elapsed = (int) (user.level().getGameTime() - mark.rewindPoint());
        for (MobEffectInstance old : effects(then).values()) {
            if (harms(old) || duration(old) <= elapsed) continue;
            MobEffectInstance active = living.getEffect(old.getEffect());
            int left = old.isInfiniteDuration() ? -1 : old.getDuration() - elapsed;
            if (active == null || active.getAmplifier() < old.getAmplifier()
                    || active.getAmplifier() == old.getAmplifier() && duration(active) < duration(old) - elapsed) {
                CompoundTag saved = (CompoundTag) old.save();
                saved.putInt("duration", left);
                living.addEffect(MobEffectInstance.load(saved));
            }
        }
        living.setHealth(Math.max(living.getHealth(), health(then)));
        living.setAbsorptionAmount(Math.max(living.getAbsorptionAmount(), absorption(then)));
        living.setAirSupply(Math.max(living.getAirSupply(), then.getShort("Air")));
        if (living == user) {
            var food = user.getFoodData();
            food.setFoodLevel(Math.max(food.getFoodLevel(), then.getInt("foodLevel")));
            food.setSaturation(Math.max(food.getSaturationLevel(), then.getFloat("foodSaturationLevel")));
            food.setExhaustion(Math.min(food.getExhaustionLevel(), then.getFloat("foodExhaustionLevel")));
            if (experience(then) > (double) user.experienceLevel + user.experienceProgress) {
                user.experienceLevel = then.getInt("XpLevel");
                user.experienceProgress = then.getFloat("XpP");
                user.totalExperience = then.getInt("XpTotal");
                user.connection.send(new ClientboundSetExperiencePacket(user.experienceProgress, user.totalExperience,
                        user.experienceLevel));
            }
            GerRtzPowers.clearOwnerHarm(user);
        }
    }

    private static void clearHarm(ServerPlayer user, LivingEntity living) {
        StandNullificationEvent.postStandHarm(living.level() == user.level() ? user : living, living,
                GerRtzRewindService.RETURN_TO_ZERO_SOURCE);
        for (MobEffectInstance effect : List.copyOf(living.getActiveEffects())) {
            if (harms(effect)) living.removeEffect(effect.getEffect());
        }
        living.clearFire();
        living.setTicksFrozen(0);
    }
}
