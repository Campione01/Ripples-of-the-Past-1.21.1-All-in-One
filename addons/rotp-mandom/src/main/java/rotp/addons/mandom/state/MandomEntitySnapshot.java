package rotp.addons.mandom.state;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import org.slf4j.Logger;
import rotp.core.api.history.CopyWay;
import rotp.core.api.history.EntityCopy;
import rotp.core.api.history.WorldCopies;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.util.mod.LogOnce;

/**
 * An entity at the end of one tick. Its data is read only, and snapshots that follow each other share what did not change.
 *
 * @param copy        the core's record of it; null for a player and for what only its own ability keeps, a Stand or a shot
 *                    that is never saved: those go back key by key
 * @param tag         what it saves, that of the copy if there is one
 * @param playerPower only without a copy
 * @param farSample   to see cheaply whether it changed; null if it is taken whole in every tick
 */
record MandomEntitySnapshot(
        UUID uuid,
        long tick,
        Kind kind,
        String typeId,
        CompoundTag tag,
        @Nullable EntityCopy copy,
        Vec3 position,
        boolean noPhysics,
        @Nullable UUID mobTarget,
        @Nullable UUID vehicle,
        @Nullable UUID projectileOwner,
        @Nullable CompoundTag playerPower,
        List<ItemStack> craftingGrid,
        ItemStack carried,
        @Nullable MandomFarSample farSample) {
    enum Kind {
        LIVING,
        /** Comes and goes with its user's power. */
        STAND,
        PLAYER,
        PROJECTILE,
        ITEM,
        ORB,
        CARRIER,
        /** Stands or hangs there and changes rarely: a frame, an armour stand, a boat, what another mod put there. */
        STILL
    }

    private static final Logger LOGGER = LogUtils.getLogger();
    static final String ATTACHMENTS = AttachmentHolder.ATTACHMENTS_NBT_KEY;
    private static final String BACKPACK = "jojo_ripples:creature_backpack";
    /** What a player or a creature owns. It goes back with the world's time, also for a body that goes back by its own. */
    static final String[] CARGO_FIELDS = {
            "Inventory", "EnderItems", "SelectedItemSlot", "XpP", "XpLevel", "XpTotal", "XpSeed",
            "Items", "ChestedHorse", "SaddleItem", "body_armor_item", "ArmorItems", "HandItems",
            MandomEntityRestore.LEFT_SHOULDER, MandomEntityRestore.RIGHT_SHOULDER,
            // a mob's pickup makes what it took a sure drop: the chances go with the equipment they belong to
            "body_armor_drop_chance", "ArmorDropChances", "HandDropChances",
            "LootTable", "LootTableSeed", "MandomInputs", "MandomCursor", "MandomMenu", "MandomXpDelay"
    };

    static boolean isTracked(Entity entity) {
        return entity instanceof Player || !WorldCopies.isExempt(entity)
                && (WorldCopies.isRecorded(entity) || kind(entity) != Kind.STILL);
    }

    static Kind kind(Entity entity) {
        if (entity instanceof Player) {
            return Kind.PLAYER;
        }
        if (entity instanceof StandEntity) {
            return Kind.STAND;
        }
        if (entity instanceof LivingEntity && !(entity instanceof ArmorStand)) {
            return Kind.LIVING;
        }
        if (entity instanceof Projectile) {
            return Kind.PROJECTILE;
        }
        if (entity instanceof ItemEntity) {
            return Kind.ITEM;
        }
        if (entity instanceof ExperienceOrb) {
            return Kind.ORB;
        }
        return entity instanceof Container ? Kind.CARRIER : Kind.STILL;
    }

    /** The whole entity as it is now; null if it cannot be saved at all, which the log says once for its type. */
    @Nullable
    static MandomEntitySnapshot capture(Entity entity, long tick) {
        return capture(entity, tick, false);
    }

    /**
     * For one that is not taken whole in every tick.
     *
     * @param previous the last sample; null to take the entity whole all the same
     * @return the last sample itself if one that keeps still has not changed
     */
    @Nullable
    static MandomEntitySnapshot next(Entity entity, long tick, @Nullable MandomEntitySnapshot previous) {
        if (previous == null || previous.farSample == null || !previous.farSample.matches(entity, previous.tag)) {
            return capture(entity, tick, true);
        }
        CompoundTag body = MandomFarSample.body(entity, previous.tag);
        if (previous.kind == Kind.STILL) {
            if (body == previous.tag && Objects.equals(previous.vehicle, id(entity.getVehicle()))) {
                return previous;
            }
            if (body != previous.tag && entity instanceof BlockAttachedEntity) {
                // it saves the block it hangs at beside its place
                return capture(entity, tick, true);
            }
        }
        return of(entity, tick, previous.kind, previous.typeId, body, previous.copy == null || body == previous.tag
                ? previous.copy : previous.copy.withData(body), previous.playerPower, previous.craftingGrid, previous.carried,
                previous.farSample);
    }

    @Nullable
    private static MandomEntitySnapshot capture(Entity entity, long tick, boolean comparable) {
        Kind kind = kind(entity);
        String typeId = EntityType.getKey(entity.getType()).toString();
        MandomFarSample sample = null;
        if (WorldCopies.isRecorded(entity)) {
            EntityCopy copy = WorldCopies.takeEntity(entity);
            if (copy == null) {
                return null;
            }
            if (comparable) {
                sample = new MandomFarSample(entity, kind == Kind.STILL, copy.way() == CopyWay.WHOLE);
            }
            return of(entity, tick, kind, typeId, copy.data(), copy, null, List.of(), ItemStack.EMPTY, sample);
        }
        CompoundTag tag;
        try {
            tag = entity.saveWithoutId(new CompoundTag());
        }
        catch (RuntimeException failure) {
            LogOnce.warn(LOGGER, typeId, "{} cannot be saved; Mandom's rewind leaves it as it is", typeId, failure);
            return null;
        }
        tag.putString("id", typeId);
        tag.remove("Passengers");
        CompoundTag playerPower = null;
        if (entity instanceof LivingEntity living) {
            PlayerPower power = PlayerPower.get(living);
            playerPower = power != null ? power.serializeNBT(entity.registryAccess()) : null;
        }
        List<ItemStack> craftingGrid = new ArrayList<>();
        ItemStack carried = ItemStack.EMPTY;
        if (entity instanceof ServerPlayer player) {
            for (int index = 1; index <= 4; index++) {
                craftingGrid.add(index < player.inventoryMenu.slots.size()
                        ? player.inventoryMenu.getSlot(index).getItem().copy() : ItemStack.EMPTY);
            }
            carried = player.containerMenu.getCarried().copy();
            MandomMenu.capture(player, tag, craftingGrid, carried);
        }
        if (comparable) {
            sample = new MandomFarSample(entity, false, true);
        }
        return of(entity, tick, kind, typeId, tag, null, playerPower, List.copyOf(craftingGrid), carried, sample);
    }

    private static MandomEntitySnapshot of(Entity entity, long tick, Kind kind, String typeId, CompoundTag tag,
            @Nullable EntityCopy copy, @Nullable CompoundTag playerPower, List<ItemStack> craftingGrid, ItemStack carried,
            @Nullable MandomFarSample farSample) {
        // Passengers have their own samples. Each one's vehicle link is its side of the ride.
        return new MandomEntitySnapshot(entity.getUUID(), tick, kind, typeId, tag, copy, entity.position(), entity.noPhysics,
                entity instanceof Mob mob ? id(mob.getTarget()) : null, id(entity.getVehicle()),
                entity instanceof Projectile projectile ? id(projectile.getOwner()) : null,
                playerPower, craftingGrid, carried, farSample);
    }

    @Nullable
    private static UUID id(@Nullable Entity entity) {
        return entity == null ? null : entity.getUUID();
    }

    /**
     * This body with what the source owns: personal position and body time may differ from the world's, item and XP
     * ownership never do. One of another mod whose data alone is not enough cannot be divided: the answer is the source.
     */
    MandomEntitySnapshot withCargo(MandomEntitySnapshot source) {
        if (source == this || !isWhole() || !source.isWhole()) {
            return source;
        }
        CompoundTag combined = tag.copy();
        copyKeys(source.tag, combined, CARGO_FIELDS);
        CompoundTag attached = combined.getCompound(ATTACHMENTS);
        CompoundTag attachedToSource = source.tag.getCompound(ATTACHMENTS);
        copyKeys(attachedToSource, attached, BACKPACK);
        if (copy != null) {
            for (String key : keys(tag, source.tag)) {
                if (!key.equals(ATTACHMENTS) && (holdsStack(key, tag.get(key)) || holdsStack(key, source.tag.get(key)))) {
                    copyKeys(source.tag, combined, key);
                }
            }
            for (String key : keys(attached, attachedToSource)) {
                if (attachmentHoldsStack(key, attached) || attachmentHoldsStack(key, attachedToSource)) {
                    copyKeys(attachedToSource, attached, key);
                }
            }
        }
        if (attached.isEmpty()) {
            combined.remove(ATTACHMENTS);
        }
        else {
            combined.put(ATTACHMENTS, attached);
        }
        return new MandomEntitySnapshot(uuid, tick, kind, typeId, combined, copy != null ? copy.withData(combined) : null,
                position, noPhysics, mobTarget, vehicle, projectileOwner, playerPower, source.craftingGrid, source.carried, null);
    }

    private boolean isWhole() {
        return copy == null || copy.way() == CopyWay.WHOLE;
    }

    /** Whether this one owns the same as in an earlier sample, whose data shares with it what did not change. */
    boolean ownsTheSame(CompoundTag earlier) {
        if (earlier == tag) {
            return true;
        }
        if (kind == Kind.ORB) {
            return false;
        }
        if (copy == null || typeId.startsWith("minecraft:") && isWhole()) {
            return MandomTransferHistory.sameCargo(earlier, tag);
        }
        for (String key : keys(earlier, tag)) {
            if (earlier.get(key) != tag.get(key) && (holdsStack(key, earlier.get(key)) || holdsStack(key, tag.get(key)))) {
                return false;
            }
        }
        return true;
    }

    private static Set<String> keys(CompoundTag first, CompoundTag second) {
        Set<String> keys = new HashSet<>(first.getAllKeys());
        keys.addAll(second.getAllKeys());
        return keys;
    }

    private boolean attachmentHoldsStack(String key, CompoundTag attachments) {
        CompoundTag alone = new CompoundTag();
        if (attachments.contains(key)) {
            alone.put(key, attachments.get(key));
        }
        return holdsStack(ATTACHMENTS, alone);
    }

    private boolean holdsStack(String key, @Nullable Tag value) {
        if (!(value instanceof CompoundTag) && !(value instanceof ListTag)) {
            return false;
        }
        CompoundTag alone = new CompoundTag();
        alone.putString("id", typeId);
        alone.put(key, value);
        boolean[] holds = new boolean[1];
        EntityCopy.of(alone, null).forEachStack((stack, amount) -> holds[0] = true);
        return holds[0];
    }

    /** Whether it is an item proof against Stands itself, lying or flying: no rewind touches it. */
    boolean wasItself(HolderLookup.Provider registries) {
        return StandProofHistory.wasItself(tag, registries);
    }

    /** The same sample, compared by a newer look from now on. */
    MandomEntitySnapshot comparedBy(@Nullable MandomFarSample newer) {
        return new MandomEntitySnapshot(uuid, tick, kind, typeId, tag, copy, position, noPhysics, mobTarget, vehicle,
                projectileOwner, playerPower, craftingGrid, carried, newer);
    }

    BlockPos blockPosition() {
        return BlockPos.containing(position);
    }

    /** Whether nothing would change if this one, which keeps still, were put back to an earlier sample. */
    boolean isAsIn(MandomEntitySnapshot earlier) {
        return kind == Kind.STILL && isWhole() && earlier.isWhole() && tag.equals(earlier.tag) && noPhysics == earlier.noPhysics
                && Objects.equals(vehicle, earlier.vehicle);
    }

    static void copyKeys(CompoundTag source, CompoundTag target, String... keys) {
        for (String key : keys) {
            Tag value = source.get(key);
            if (value != null) {
                target.put(key, value.copy());
            }
            else {
                target.remove(key);
            }
        }
    }
}
