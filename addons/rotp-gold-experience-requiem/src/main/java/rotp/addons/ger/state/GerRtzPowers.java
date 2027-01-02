package rotp.addons.ger.state;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.api.playerpower.PlayerPowerTransitions;
import rotp.core.api.playerpower.PlayerPowerTransitions.Snapshot;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandSlots;
import rotp.core.impl.powers.hamon.EntityHamonChargeState;
import rotp.core.mechanics.UndeadBody;
import rotp.core.mixin.history.AttachmentHolderHistoryAccessor;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.slots.StandSlotHolder;
import rotp.core.subsystems.history.apply.AttachmentRestore;
import rotp.core.subsystems.history.image.AttachmentHistory;

final class GerRtzPowers {
    private static final String STAND = "jojo_ripples:stand_power";
    private static final String SLOTS = "jojo_ripples:stand_slots";
    private static final String OTHER = "jojo_ripples:player_power";
    private static final String GER = "geraddon:living_state";
    private static final String STONE = "rotp_rokakaka:rokakaka_state";
    private static final String DISC = "rotp_whitesnake:buff_disc_state";
    private static final String INSTANCE = "StandInstance";
    private static final String COOLDOWNS = "AbilityCooldowns";
    private static final String LEAP = "LeapCd";
    private static final String RESOLVE = "Resolve";
    private static final String STAMINA = "Stamina";
    private static final Set<String> POWERS = Set.of(STAND, SLOTS, OTHER);
    private static final Set<String> OWNER_HARM = Set.of(STONE, DISC, "rotp_whitesnake:memory_loss_state",
            "rotp_sugarmountain:combat_trial", "rotp_ul:entity_ultimate_hamon");

    private GerRtzPowers() {}

    @Nullable
    static CompoundTag sample(ServerPlayer user) {
        return AttachmentHistory.sample(user, user.registryAccess(), id -> !POWERS.contains(id));
    }

    static void worse(CompoundTag then, CompoundTag now) {
        CompoundTag ger = now.getCompound(GER);
        if (ger.getInt("DisablerTicks") > then.getCompound(GER).getInt("DisablerTicks")) {
            CompoundTag state = then.getCompound(GER);
            state.putInt("DisablerTicks", ger.getInt("DisablerTicks"));
            state.putUUID("DisablerCaster", ger.getUUID("DisablerCaster"));
            then.put(GER, state);
        }
        for (CompoundTag power : StandSlotHolder.savedPowers(then.getCompound(SLOTS))) {
            worseStand(power, slot(now, power.getInt("Slot")));
        }
        worseStand(then.getCompound(STAND), now.getCompound(STAND));
        CompoundTag other = then.getCompound(OTHER);
        other.putInt(LEAP, Math.max(other.getInt(LEAP), now.getCompound(OTHER).getInt(LEAP)));
    }

    private static CompoundTag slot(CompoundTag data, int slot) {
        if (slot == 0) return data.getCompound(STAND);
        return StandSlotHolder.savedPowers(data.getCompound(SLOTS)).stream()
                .filter(power -> power.getInt("Slot") == slot).findFirst().orElseGet(CompoundTag::new);
    }

    private static void worseStand(CompoundTag then, CompoundTag now) {
        if (!then.contains(INSTANCE) || !now.contains(INSTANCE)) return;
        then.putFloat(STAMINA, Math.min(then.getFloat(STAMINA), now.getFloat(STAMINA)));
        then.putInt(LEAP, Math.max(then.getInt(LEAP), now.getInt(LEAP)));
        CompoundTag resolve = then.getCompound(RESOLVE);
        resolve.putFloat(RESOLVE, Math.min(resolve.getFloat(RESOLVE), now.getCompound(RESOLVE).getFloat(RESOLVE)));
        CompoundTag old = then.getCompound(COOLDOWNS);
        CompoundTag current = now.getCompound(COOLDOWNS);
        for (String name : current.getAllKeys()) {
            if (cooldown(current, name)[0] > cooldown(old, name)[0]) old.put(name, current.get(name).copy());
        }
        if (!old.isEmpty()) then.put(COOLDOWNS, old);
    }

    private static int[] cooldown(CompoundTag times, String name) {
        if (times.contains(name, Tag.TAG_INT_ARRAY)) return times.getIntArray(name);
        int ticks = times.getInt(name);
        return new int[] {ticks, ticks};
    }

    /** Only restore a missing power. Never reload a living Stand's old actions, effects or progression. */
    static void restore(LivingEntity living, CompoundTag data) {
        if (data.getCompound(STAND).contains(INSTANCE)) PowerClass.STAND.attachGet(living);
        for (StandPower stand : StandSlots.powers(living)) {
            CompoundTag saved = slot(data, stand.getSlot());
            if (!saved.contains(INSTANCE)) continue;
            StandInstance before = StandInstance.CODEC.parse(NbtOps.INSTANCE, saved.getCompound(INSTANCE)).getOrThrow();
            if (!stand.hasPower()) StandPowerTransitions.insert(stand, before);
            if (!stand.hasPower() || !stand.getPowerType().getId().equals(before.getStandId())) continue;
            stand.getStandInstance().ifPresent(current -> before.getAllParts().forEach(current::addPart));
            if (stand.getStamina() < saved.getFloat(STAMINA)) stand.setStamina(saved.getFloat(STAMINA));
            if (stand.getLeapCooldown() > saved.getInt(LEAP)) stand.setLeapCooldown(saved.getInt(LEAP));
            float points = saved.getCompound(RESOLVE).getFloat(RESOLVE);
            if (stand.getResolveCounter().getResolveValue() < points) stand.getResolveCounter().setResolveValue(stand, points);
            CompoundTag old = saved.getCompound(COOLDOWNS);
            for (String name : stand.serializeNBT(living.registryAccess()).getCompound(COOLDOWNS).getAllKeys()) {
                int[] time = cooldown(old, name);
                if (stand.getAbilityCooldown(name) > time[0]) {
                    stand.restoreAbilityCooldown(name, time[0], time[1], time.length > 2 ? time[2] : 0);
                }
            }
        }
        CompoundTag other = data.getCompound(OTHER);
        List<Snapshot> before = PlayerPowerTransitions.savedPowers(other);
        if (!before.isEmpty()) {
            PlayerPower power = PowerClass.PLAYER_POWER.attachGet(living);
            giveBackLost(power, before);
            if (power.getLeapCooldown() > other.getInt(LEAP)) power.setLeapCooldown(other.getInt(LEAP));
        }
    }

    /**
     * Each power that is gone comes back beside those held now, of which the chosen one stays the chosen one. A body that
     * has become proof against sun and Hamon since does not turn into the Pillar Man's it came of again.
     */
    private static void giveBackLost(PlayerPower power, List<Snapshot> before) {
        PlayerPowerType<?> chosen = power.getPowerType();
        boolean becameProof = power.heldTypes().stream().anyMatch(type -> type.liftsUndeadBody(power.heldPower(type))
                && before.stream().noneMatch(old -> old.powerTypeId().equals(type.getId())));
        for (Snapshot old : before) {
            PlayerPowerType<?> type = PlayerPowerType.fromId(old.powerTypeId());
            if (power.holds(type) || becameProof && UndeadBody.comesWith(type)) continue;
            boolean back = PlayerPowerTransitions.exchangeArchived(power, null,
                    new PlayerPowerTransitions.SlotSnapshot(Optional.of(old))).isPresent();
            if (back && chosen == null) chosen = type;
        }
        if (chosen != null) power.choosePower(chosen);
    }

    /** Leave the paid fruit pairing, cooldown, disc unlocks and enlightenment on the live player. */
    static void clearOwnerHarm(ServerPlayer user) {
        EntityHamonChargeState.get(user).clear();
        CompoundTag current = AttachmentHistory.sample(user, user.registryAccess(), id -> !OWNER_HARM.contains(id));
        if (current == null) return;
        CompoundTag target = new CompoundTag();
        if (current.contains(STONE)) {
            CompoundTag stone = current.getCompound(STONE).copy();
            for (String key : Set.of("Zones", "Brain", "Limb", "LimbTicks", "Heart", "Disease", "DiseaseTicks")) {
                stone.remove(key);
            }
            target.put(STONE, stone);
        }
        if (current.contains(DISC)) {
            CompoundTag disc = current.getCompound(DISC).copy();
            disc.remove("ExplosionTimer");
            disc.remove("ExplosionPower");
            target.put(DISC, disc);
        }
        AttachmentRestore.restore(user, current, target,
                saved -> ((AttachmentHolderHistoryAccessor) user).jojo_ripples$historyReadAttachments(user.registryAccess(), saved),
                id -> !OWNER_HARM.contains(id));
    }
}
