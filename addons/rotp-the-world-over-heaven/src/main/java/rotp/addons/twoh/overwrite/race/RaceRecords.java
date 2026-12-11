package rotp.addons.twoh.overwrite.race;

import java.util.Optional;
import java.util.UUID;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import rotp.addons.twoh.overwrite.race.RaceOrder.Operation;

/** The same authoritative record controls the live effect and the author's restore operation. */
final class RaceRecords {
    private static final String KEY = "rotp_twoh:race_overwrites";

    private RaceRecords() {}

    static Optional<CompoundTag> find(LivingEntity target, Operation operation) {
        CompoundTag data = root(target).getCompound(KEY).getCompound(operation.id().toString());
        return data.hasUUID("Author") ? Optional.of(data.copy()) : Optional.empty();
    }

    static boolean active(LivingEntity target, Operation operation) {
        return root(target).getCompound(KEY).getCompound(operation.id().toString()).hasUUID("Author");
    }

    static void put(LivingEntity target, Operation operation, UUID author, CompoundTag record) {
        CompoundTag data = root(target).getCompound(KEY);
        record.putUUID("Author", author);
        data.put(operation.id().toString(), record);
        write(target, data);
    }

    static void remove(LivingEntity target, Operation operation) {
        CompoundTag data = root(target).getCompound(KEY);
        data.remove(operation.id().toString());
        write(target, data);
    }

    private static CompoundTag root(LivingEntity target) {
        return target instanceof Player ? target.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                : target.getPersistentData();
    }

    private static void write(LivingEntity target, CompoundTag data) {
        CompoundTag root = root(target);
        if (data.isEmpty()) root.remove(KEY);
        else root.put(KEY, data);
        if (target instanceof Player) target.getPersistentData().put(Player.PERSISTED_NBT_TAG, root);
    }
}
