package rotp.addons.twoh.overwrite.past;

import java.util.Objects;
import java.util.UUID;

import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.DisplacedPlayers;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwritePosition;
import rotp.addons.twoh.overwrite.ReturnPlaces;
import rotp.addons.twoh.overwrite.past.PastRefusal.Why;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;
import rotp.addons.twoh.overwrite.revive.ReviveRecords.Category;
import rotp.addons.twoh.overwrite.revive.ReviveService;
import rotp.addons.twoh.overwrite.revive.ReviveSnapshot;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.core.api.overwrite.Refusal.Code;

/** The only way by which a body that is no more comes back out of a past, and by which one goes again. */
final class PastBodies {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final TagKey<EntityType<?>> IMMUNE = TagKey.create(Registries.ENTITY_TYPE, TheWorldOverHeavenAddon.id("overwrite/immune"));

    private PastBodies() {}

    /** Refuses a body that is there already, and one that could not be revived either. */
    static void mayReturn(ServerPlayer writer, PastBody body, boolean ownFollower) throws PastRefusal {
        MinecraftServer server = writer.server;
        if (PastBeing.find(server, body.id()) != null || ReviveRecords.get(server).isBack(body.id())) throw new PastRefusal(Why.ALIVE);
        if (DisplacedPlayers.isErased(server, body.id())) throw new PastRefusal(Code.DISABLED);
        boolean boss = (body.kindBits() & ReviveSnapshot.BOSS) != 0;
        switch (ReviveService.eligibility(writer, body.id(), BuiltInRegistries.ENTITY_TYPE.getOptional(body.type()).orElse(null),
                ownFollower ? Category.FOLLOWER : Category.GENERAL, boss, false, null)) {
            case OK -> {}
            case CORPSE_PART_REQUIRED, CORPSE_ALL_NINE_REQUIRED, NO_PERMISSION -> {
                PastGates.livesAgain(writer, boss);
                throw new PastRefusal(Code.PROTECTED);
            }
            default -> throw new PastRefusal(Code.DISABLED);
        }
    }

    /** Where it was if that is in this world, otherwise beside this being; refuses when it would be buried there. */
    static Vec3 landing(PastBody body, LivingEntity beside) throws PastRefusal {
        ServerLevel level = (ServerLevel) beside.level();
        BlockPos place = BlockPos.containing(body.place());
        // Whoever fell out of the world comes back into it.
        boolean there = body.dimension().equals(level.dimension()) && level.isInWorldBounds(place) && isReady(level, place);
        Vec3 landing = there ? room(level, body.place(), type(body), null)
                : OverwritePosition.find(level, beside.position(), bounds(type(body)), null);
        if (landing == null) throw new PastRefusal(Why.NO_ROOM);
        return landing;
    }

    /** No ground is asked for: a fish comes back into the water, and whoever flew into the air. */
    @Nullable
    private static Vec3 room(ServerLevel level, Vec3 wanted, EntityType<?> type, @Nullable Entity body) {
        return ReturnPlaces.near(level, wanted, bounds(type), type, body);
    }

    private static AABB bounds(EntityType<?> type) {
        return type.getDimensions().makeBoundingBox(Vec3.ZERO);
    }

    static boolean isReady(ServerLevel level, BlockPos place) {
        return level.isLoaded(place) && level.areEntitiesLoaded(ChunkPos.asLong(place));
    }

    private static EntityType<?> type(PastBody body) {
        return BuiltInRegistries.ENTITY_TYPE.get(body.type());
    }

    static double revivedHealth(PastBody body) {
        return body.maxHealth() * OverwriteDefinitions.current().tuning().revive().minHealthFraction();
    }

    /** What the game makes of this, not yet in the world; null when it can make nothing of it. */
    @Nullable
    static Entity make(ServerLevel level, CompoundTag being) {
        try {
            return EntityType.create(being, level).orElse(null);
        } catch (RuntimeException broken) {
            LOGGER.warn("The body of a {} cannot be made again", being.getString(Entity.ID_TAG), broken);
            return null;
        }
    }

    /**
     * Null when no body can be made of it or there is no room; the world is then as it was.
     *
     * @param died whether it gave its things and its experience up when it went, and does not do so a second time
     * @param writer whose write brings it, null for an undo
     */
    @Nullable
    static LivingEntity enter(ServerLevel level, PastBody body, Vec3 wanted, double health, boolean died, @Nullable UUID writer) {
        CompoundTag tag = body.tag().copy();
        tag.putString(Entity.ID_TAG, body.type().toString());
        PastShape.PASSING.forEach(tag::remove);
        if (!(make(level, tag) instanceof LivingEntity living) || !living.getUUID().equals(body.id())) return null;
        living.setHealth((float) health);
        if (!living.isAlive()) return null;
        living.refreshDimensions();
        Vec3 landing = room(level, wanted, living.getType(), living);
        if (landing == null) return null;
        living.moveTo(landing, living.getYRot(), living.getXRot());
        living.setAirSupply(living.getMaxAirSupply());
        if (died) markRevived(living);
        if (!level.addFreshEntity(living)) return null;
        ReviveRecords.get(level.getServer()).dropDeadForIdentity(living.getUUID());
        TwohRewindJournal.recordTouched(level.getServer(), living.getUUID(), writer);
        return living;
    }

    @SuppressWarnings("unchecked")
    private static void markRevived(LivingEntity being) {
        var revived = (AttachmentType<Boolean>) NeoForgeRegistries.ATTACHMENT_TYPES.get(TheWorldOverHeavenAddon.id("revived"));
        being.setData(Objects.requireNonNull(revived), true);
    }

    /** Takes a body out of the world. What it got since it came back stays behind; a part of the corpse on it keeps it here. */
    static boolean leave(LivingEntity being) {
        if (StandProof.carriesProtected(being)) return false;
        dropThings(being);
        if (being instanceof Leashable leashed && leashed.isLeashed()) leashed.dropLeash(true, true);
        being.ejectPassengers();
        being.discard();
        return true;
    }

    static void dropThings(LivingEntity being) {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = being.getItemBySlot(slot);
            if (stack.isEmpty()) continue;
            being.setItemSlot(slot, ItemStack.EMPTY);
            being.spawnAtLocation(stack);
        }
        if (being instanceof InventoryCarrier carrier) carrier.getInventory().removeAllItems().forEach(being::spawnAtLocation);
        var held = being.getCapability(Capabilities.ItemHandler.ENTITY);
        for (int i = 0; held != null && i < held.getSlots(); i++) {
            being.spawnAtLocation(held.extractItem(i, held.getStackInSlot(i).getCount(), false));
        }
    }
}
