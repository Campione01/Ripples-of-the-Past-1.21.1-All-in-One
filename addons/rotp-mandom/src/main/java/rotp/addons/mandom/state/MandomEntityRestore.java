package rotp.addons.mandom.state;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import com.mojang.datafixers.util.Pair;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundRemoveMobEffectPacket;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.history.EntityCopy;
import rotp.core.api.history.HistoryPreservation;
import rotp.core.api.history.ProofItems;
import rotp.core.api.history.WorldCopies;
import rotp.core.api.history.WorldCopies.MadeEntity;
import rotp.core.core.EventHandler;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.playerpower.PassiveEffects;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.subsystems.history.apply.AttachmentRestore;
import rotp.core.subsystems.history.image.StandProofHistory;

/**
 * Gives an entity the state of a sample, and tells the clients. What the core records goes back by the core; a player, a
 * Stand and a shot that is never saved go back key by key. Each says which stacks have no place in the entity any more: they
 * lie down only once nothing takes the rewind back.
 */
final class MandomEntityRestore {
    static final String LEFT_SHOULDER = "ShoulderEntityLeft";
    static final String RIGHT_SHOULDER = "ShoulderEntityRight";
    private static final String EFFECT_CURES_KEY = "neoforge:cures";
    /** What an entity does right now stays its own: its actions (the rewind is one), the keys it holds, its client's settings. */
    private static final List<Supplier<? extends AttachmentType<?>>> PRESENT = List.of(
            ModDataAttachmentTypes.LIVING_ACTION,
            ModDataAttachmentTypes.LIVING_STAND_POWER_ACTION,
            ModDataAttachmentTypes.ENTITY_ABILITY_INPUT,
            ModDataAttachmentTypes.SYNCHED_MOVEMENT_INPUT,
            ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS);

    private MandomEntityRestore() {}

    // ---- by the core

    /**
     * Puts one that the core records back to a sample.
     *
     * @param keepObject whoever performs the rewind stays the object it is; another may get a new one with its UUID
     */
    static List<ItemStack> putBack(ServerLevel level, Entity entity, MandomEntitySnapshot present, MandomEntitySnapshot target,
            boolean keepObject) {
        CompoundTag data = target.copy().data();
        CompoundTag attached = data.getCompound(MandomEntitySnapshot.ATTACHMENTS).copy();
        PRESENT.forEach(type -> MandomEntitySnapshot.copyKeys(
                present.tag().getCompound(MandomEntitySnapshot.ATTACHMENTS), attached, key(type)));
        EntityCopy copy = target.copy();
        if (!attached.equals(data.getCompound(MandomEntitySnapshot.ATTACHMENTS))) {
            CompoundTag changed = data.copy();
            putOrRemove(changed, MandomEntitySnapshot.ATTACHMENTS, attached);
            copy = copy.withData(changed);
        }
        return load(level, entity, copy, target.noPhysics(), ProofItems.STAY, keepObject);
    }

    /** Takes a rewind back for one that the core records: everything as right before it. */
    static List<ItemStack> undo(ServerLevel level, Entity entity, MandomEntitySnapshot present, boolean keepObject) {
        return load(level, entity, present.copy(), present.noPhysics(), ProofItems.GO_BACK, keepObject);
    }

    private static List<ItemStack> load(ServerLevel level, Entity entity, EntityCopy copy, boolean noPhysics,
            ProofItems proofItems, boolean keepObject) {
        Set<Holder<MobEffect>> oldEffects = effectTypes(entity);
        MadeEntity made = keepObject ? new MadeEntity(entity, WorldCopies.load(entity, copy, proofItems))
                : WorldCopies.putBack(entity, copy, proofItems);
        made.entity().noPhysics = noPhysics;
        if (made.entity() == entity) {
            syncRemovedEffects(level, entity, oldEffects);
            if (entity instanceof LivingEntity) {
                syncAttachedData(level, entity);
            }
        }
        return made.over();
    }

    // ---- key by key

    static List<ItemStack> applyEntitySnapshot(ServerLevel level, Entity entity, MandomEntitySnapshot snapshot) {
        Set<Holder<MobEffect>> oldEffects = effectTypes(entity);
        CompoundTag merged = entity.saveWithoutId(new CompoundTag());
        CompoundTag historical = snapshot.tag().copy();
        List<ItemStack> over = new ArrayList<>();
        switch (snapshot.kind()) {
            case LIVING, STAND, PLAYER -> {
                StandProofHistory.turnBack(historical, merged, entity.registryAccess(), over);
                MandomEntitySnapshot.copyKeys(historical, merged,
                        "Pos", "Rotation", "FallDistance",
                        "Fire", "Air", "Tags",
                        "Health", "HurtTime", "HurtByTimestamp",
                        "DeathTime", "AbsorptionAmount",
                        "active_effects", "ArmorDropChances", "HandDropChances");
                MandomEntitySnapshot.copyKeys(historical, merged, MandomEntitySnapshot.CARGO_FIELDS);
                if (snapshot.kind() == MandomEntitySnapshot.Kind.PLAYER) {
                    MandomEntitySnapshot.copyKeys(historical, merged,
                            "foodLevel", "foodTickTimer", "foodSaturationLevel", "foodExhaustionLevel",
                            // what the powers and forms of that moment add, and the health is read by it
                            "attributes");
                    emptyShoulders(merged);
                }
                copyAttachments(entity, historical, merged);
            }
            case PROJECTILE -> MandomEntitySnapshot.copyKeys(historical, merged,
                    "Pos", "Motion", "Rotation", "Fire", "Air", "Tags", "NoGravity");
            case ITEM -> MandomEntitySnapshot.copyKeys(historical, merged,
                    "Pos", "Motion", "Tags", "Item", "PickupDelay", "Age");
            case ORB -> MandomEntitySnapshot.copyKeys(historical, merged,
                    "Pos", "Motion", "Health", "Value", "Count", "Age");
            case CARRIER, STILL -> {
                StandProofHistory.turnBack(historical, merged, entity.registryAccess(), over);
                MandomEntitySnapshot.copyKeys(historical, merged, MandomEntitySnapshot.CARGO_FIELDS);
                MandomEntitySnapshot.copyKeys(historical, merged, "Pos", "Motion", "Rotation", "FallDistance");
            }
        }
        load(level, entity, snapshot, merged, oldEffects, over, true);
        return over;
    }

    /** Takes a rewind back: everything as in the sample, items proof against Stands too. */
    static List<ItemStack> applyFullSnapshot(ServerLevel level, Entity entity, MandomEntitySnapshot snapshot) {
        Set<Holder<MobEffect>> oldEffects = effectTypes(entity);
        CompoundTag tag = snapshot.tag().copy();
        tag.remove("id");
        if (entity instanceof Player) {
            emptyShoulders(tag);
        }
        if (entity instanceof LivingEntity) {
            // The load reads every attachment the snapshot names; what the entity got since has to go first.
            AttachmentRestore.removeAbsent(entity, entity.serializeAttachments(entity.registryAccess()),
                    tag.getCompound(MandomEntitySnapshot.ATTACHMENTS));
        }
        List<ItemStack> over = new ArrayList<>();
        load(level, entity, snapshot, tag, oldEffects, over, false);
        return over;
    }

    private static void load(ServerLevel level, Entity entity, MandomEntitySnapshot snapshot, CompoundTag tag,
            Set<Holder<MobEffect>> oldEffects, List<ItemStack> over, boolean protect) {
        tag.putUUID(Entity.UUID_TAG, entity.getUUID());
        loadPreservingRuntimeLinks(entity, tag);
        entity.noPhysics = snapshot.noPhysics();
        restorePlayerPower(entity, snapshot);
        if (entity instanceof ServerPlayer player) {
            over.addAll(MandomMenu.restore(
                    player, snapshot.tag(), snapshot.craftingGrid(), snapshot.carried(), protect));
        }
        restoreSnapshotEffects(entity, snapshot.tag());
        syncRemovedEffects(level, entity, oldEffects);
        if (entity instanceof LivingEntity) {
            // Reading attachments tells no client; the core's own way, for whoever it records, does it by itself.
            AttachmentRestore.sync(entity, tag.getCompound(MandomEntitySnapshot.ATTACHMENTS).getAllKeys());
            syncAttachedData(level, entity);
        }
    }

    // A player saves only a shoulder that carries something, and reads only one that is there.
    private static void emptyShoulders(CompoundTag tag) {
        for (String shoulder : List.of(LEFT_SHOULDER, RIGHT_SHOULDER)) {
            if (!tag.contains(shoulder)) {
                tag.put(shoulder, new CompoundTag());
            }
        }
    }

    /**
     * Makes one that is gone, and brings it into its level.
     *
     * @param over gets the stacks that have no place in it, and its items proof against Stands if it cannot come in
     */
    static Entity recreate(ServerLevel level, MandomEntitySnapshot snapshot, ProofItems proofItems, List<ItemStack> over) {
        Entity entity;
        if (snapshot.copy() != null) {
            MadeEntity made = WorldCopies.makeEntity(level, snapshot.copy(), proofItems);
            if (made == null) {
                throw new IllegalStateException("Could not make " + snapshot.typeId() + " " + snapshot.uuid() + " again");
            }
            entity = made.entity();
            over.addAll(made.over());
            if (!WorldCopies.addEntity(entity)) {
                over.addAll(WorldCopies.takeOut(entity));
                throw new IllegalStateException("Could not bring " + snapshot.typeId() + " " + snapshot.uuid() + " back");
            }
        }
        else {
            CompoundTag tag = snapshot.tag().copy();
            if (proofItems == ProofItems.STAY) {
                StandProofHistory.turnBack(tag, new CompoundTag(), level.registryAccess(), over);
            }
            entity = EntityType.loadEntityRecursive(tag, level, current -> current);
            if (entity == null || !WorldCopies.addEntity(entity)) {
                throw new IllegalStateException("Could not recreate entity " + snapshot.uuid());
            }
            restorePlayerPower(entity, snapshot);
        }
        entity.noPhysics = snapshot.noPhysics();
        return entity;
    }

    // ---- attachments

    /**
     * The saved data mods attach to a living entity is part of what it was at the sample: a power's state, an inventory of
     * its own. It goes back with the entity, or it would stay six seconds ahead of the items and health beside it. What the
     * entity does right now stays, and what its owner keeps out of every rewind.
     */
    private static void copyAttachments(Entity entity, CompoundTag sample, CompoundTag merged) {
        CompoundTag now = merged.getCompound(MandomEntitySnapshot.ATTACHMENTS);
        CompoundTag then = sample.getCompound(MandomEntitySnapshot.ATTACHMENTS).copy();
        PRESENT.forEach(type -> MandomEntitySnapshot.copyKeys(now, then, key(type)));
        Set<String> all = new HashSet<>(now.getAllKeys());
        all.addAll(then.getAllKeys());
        for (String id : all) {
            if (entity instanceof Player ? HistoryPreservation.isPlayerAttachmentKept(id)
                    : HistoryPreservation.isEntityAttachmentKept(id)) {
                MandomEntitySnapshot.copyKeys(now, then, id);
            }
        }
        AttachmentRestore.removeAbsent(entity, now, then);
        putOrRemove(merged, MandomEntitySnapshot.ATTACHMENTS, then);
    }

    private static String key(Supplier<? extends AttachmentType<?>> type) {
        return NeoForgeRegistries.ATTACHMENT_TYPES.getKey(type.get()).toString();
    }

    private static void putOrRemove(CompoundTag tag, String key, CompoundTag value) {
        if (value.isEmpty()) {
            tag.remove(key);
        }
        else {
            tag.put(key, value);
        }
    }

    /**
     * A client keeps copies of attached data. The core sends them when a player starts tracking an entity and when a
     * player's own are due again; after a rewind changed them, both are due. Most of a body's state is told only to whoever
     * starts tracking it, so the player's own client is asked for like a watcher's, and gets what only it may know last.
     * A player's Stand may be another one now, which the server's count of taken Stands has to know.
     */
    private static void syncAttachedData(ServerLevel level, Entity entity) {
        if (entity instanceof ServerPlayer player && !(player instanceof FakePlayer)) {
            if (player.connection != null) {
                EventHooks.onStartEntityTracking(player, player);
                EventHandler.syncAttachedData(player);
            }
            StandPower power = StandPower.get(player);
            StandUtil.trackTakenStand(player, power != null && power.hasPower() ? power.getPowerType() : null);
        }
        for (ServerPlayer watcher : level.getChunkSource().chunkMap.getPlayersWatching(entity)) {
            EventHooks.onStartEntityTracking(entity, watcher);
        }
    }

    // ---- effects

    /**
     * Takes the effects a player has got since the sample off him while he still is who he is now. An ability that hangs on
     * one, as a Time Erase does, ends by its own rules with that, and puts others in their places as it ends.
     */
    static void endLaterEffects(ServerLevel level, ServerPlayer player, MandomEntitySnapshot sample) {
        Set<Holder<MobEffect>> removed = new HashSet<>(effectTypes(player));
        endEffectsBeyond(player, sample.tag());
        removed.removeIf(player::hasEffect);
        syncRemovedEffects(level, player, removed);
    }

    // D4C's mixin gives this the sample with the running Love Train in it, as it does for restoreSnapshotEffects.
    private static void endEffectsBeyond(LivingEntity living, CompoundTag snapshot) {
        removeLaterEffects(living, effectsOf(snapshot).keySet());
    }

    private static Map<Holder<MobEffect>, MobEffectInstance> effectsOf(CompoundTag snapshot) {
        Map<Holder<MobEffect>, MobEffectInstance> effects = new LinkedHashMap<>();
        var tags = snapshot.getList("active_effects", Tag.TAG_COMPOUND);
        for (int index = 0; index < tags.size(); index++) {
            MobEffectInstance effect = MobEffectInstance.load(tags.getCompound(index));
            if (effect != null) {
                effects.put(effect.getEffect(), effect);
            }
        }
        return effects;
    }

    // One that refuses to go, as Tusk's Infinite Spin does, stays, and the rewind goes on without it.
    private static void removeLaterEffects(LivingEntity living, Set<Holder<MobEffect>> then) {
        for (MobEffectInstance current : new ArrayList<>(living.getActiveEffects())) {
            if (!then.contains(current.getEffect()) && !PassiveEffects.isKept(living, current)) {
                living.removeEffect(current.getEffect());
            }
        }
    }

    private static void restoreSnapshotEffects(Entity entity, CompoundTag snapshot) {
        if (!(entity instanceof LivingEntity living)) {
            return;
        }
        Map<Holder<MobEffect>, MobEffectInstance> effects = effectsOf(snapshot);
        // Current-only effects can veto historical additions, so remove them before restoring the snapshot.
        removeLaterEffects(living, effects.keySet());
        for (MobEffectInstance effect : effects.values()) {
            MobEffectInstance current = living.getEffect(effect.getEffect());
            Tag expected = effect.save();
            if (current != null && sameEffectState(expected, current.save())) {
                continue;
            }
            if (current != null && PassiveEffects.isKept(living, current)) {
                // The donor respects cancelled removal and then uses the normal effect merge.
                MobEffectInstance merged = MobEffectInstance.load((CompoundTag) current.save());
                if (merged == null) {
                    throw new IllegalStateException("Could not copy kept effect while rewinding " + entity.getUUID());
                }
                merged.update(effect);
                expected = merged.save();
                living.addEffect(effect);
            }
            else if (current != null) {
                // Replacement checks applicability without first deleting the original or its modifiers.
                replaceSnapshotEffect(living, current, effect);
            }
            else {
                living.addEffect(effect);
            }
            MobEffectInstance restored = living.getEffect(effect.getEffect());
            if (restored == null || !sameEffectState(expected, restored.save())) {
                throw new IllegalStateException("Could not restore effect while rewinding " + entity.getUUID());
            }
        }
        // Effect callbacks can change health caps and absorption before the snapshot values are applied.
        if (snapshot.contains("Health", Tag.TAG_ANY_NUMERIC)) {
            living.setHealth(snapshot.getFloat("Health"));
        }
        if (snapshot.contains("AbsorptionAmount", Tag.TAG_ANY_NUMERIC)) {
            living.setAbsorptionAmount(snapshot.getFloat("AbsorptionAmount"));
        }
    }

    // NeoForge saves an effect's cures from an identity hash set, so a copy can list the same cures in another order.
    static boolean sameEffectState(@Nullable Tag first, @Nullable Tag second) {
        return first == null ? second == null
                : second != null && effectStateKey(first).equals(effectStateKey(second));
    }

    private static Tag effectStateKey(Tag tag) {
        if (!(tag instanceof CompoundTag compound)) {
            return tag;
        }
        CompoundTag key = compound.copy();
        if (key.get(EFFECT_CURES_KEY) instanceof ListTag cures && cures.getElementType() == Tag.TAG_STRING) {
            List<String> names = new ArrayList<>();
            for (int index = 0; index < cures.size(); index++) {
                names.add(cures.getString(index));
            }
            names.sort(null);
            ListTag sorted = new ListTag();
            for (String name : names) {
                sorted.add(StringTag.valueOf(name));
            }
            key.put(EFFECT_CURES_KEY, sorted);
        }
        if (key.contains("hidden_effect", Tag.TAG_COMPOUND)) {
            key.put("hidden_effect", effectStateKey(key.getCompound("hidden_effect")));
        }
        return key;
    }

    private static void replaceSnapshotEffect(LivingEntity entity, MobEffectInstance current, MobEffectInstance replacement) {
        Tag expected = replacement.save();
        entity.forceAddEffect(replacement, null);
        MobEffectInstance restored = entity.getEffect(replacement.getEffect());
        if (restored != null && sameEffectState(expected, restored.save())) {
            // forceAddEffect checks applicability and updates modifiers but omits normal merge notifications.
            NeoForge.EVENT_BUS.post(new MobEffectEvent.Added(entity, current, replacement, null));
            replacement.onEffectStarted(entity);
        }
    }

    private static Set<Holder<MobEffect>> effectTypes(Entity entity) {
        return entity instanceof LivingEntity living ? Set.copyOf(living.getActiveEffectsMap().keySet()) : Set.of();
    }

    private static void syncRemovedEffects(ServerLevel level, Entity entity, Set<Holder<MobEffect>> oldEffects) {
        for (Holder<MobEffect> effect : oldEffects) {
            level.getChunkSource().broadcastAndSend(entity, new ClientboundRemoveMobEffectPacket(entity.getId(), effect));
        }
    }

    // ---- links that no saved data has

    private static void loadPreservingRuntimeLinks(Entity entity, CompoundTag tag) {
        StandPower previous = entity instanceof LivingEntity living ? StandPower.get(living) : null;
        var summoned = previous != null ? previous.getSummonedStand() : null;
        var type = previous != null ? previous.getPowerType() : null;
        LivingComponentAction action = entity instanceof LivingEntity living
                ? LivingComponentAction.getExistingComponent(living) : null;
        // Loading merges effect instances without running their attribute callbacks.
        CompoundTag loadTag = tag.copy();
        if (entity instanceof LivingEntity) {
            loadTag.remove("active_effects");
        }
        if (action != null && loadTag.contains(AttachmentHolder.ATTACHMENTS_NBT_KEY, Tag.TAG_COMPOUND)) {
            // Empty action NBT must not construct a replacement tick listener.
            loadTag.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY).remove(key(ModDataAttachmentTypes.LIVING_ACTION));
        }
        if (entity instanceof LivingEntity living) {
            EntityStateRestore.restoreAttributes(living, loadTag);
        }
        try {
            entity.load(loadTag);
            if (entity instanceof LivingEntity living) {
                // They come with their effects afterwards: one that an ability keeps off must not leave its weakness here.
                effectsOf(tag).keySet().stream().filter(effect -> !living.hasEffect(effect))
                        .forEach(effect -> effect.value().removeAttributeModifiers(living.getAttributes()));
            }
        }
        finally {
            // The live manifestation is not part of the serialized attachment.
            if (summoned != null && type != null && entity instanceof LivingEntity living) {
                StandPower restored = StandPower.get(living);
                if (restored != null && restored.getPowerType() == type) {
                    restored.setSummonedStand(summoned);
                }
                else {
                    // The Stand that was out is not the user's any more, and the clients still link him to it.
                    previous.sendStandEntityLink(0);
                }
            }
        }
    }

    private static void restorePlayerPower(Entity entity, MandomEntitySnapshot snapshot) {
        if (!(entity instanceof LivingEntity living) || snapshot.playerPower() == null) {
            return;
        }
        PlayerPower power = PlayerPower.get(living);
        if (power == null) {
            return;
        }
        String currentType = power.serializeNBT(entity.registryAccess()).getString("PowerType");
        String targetType = snapshot.playerPower().getString("PowerType");
        if (!targetType.isBlank() && targetType.equals(currentType)) {
            power.deserializeNBT(entity.registryAccess(), snapshot.playerPower().copy());
        }
    }

    /** Whom it rides, hunts or was shot by, once everybody is there. */
    static void restoreRelationships(ServerLevel level, MandomEntitySnapshot snapshot) {
        Entity entity = level.getEntity(snapshot.uuid());
        if (entity == null) {
            return;
        }
        Entity vehicle = snapshot.vehicle() != null ? level.getEntity(snapshot.vehicle()) : null;
        if (entity.getVehicle() != vehicle) {
            entity.stopRiding();
            if (vehicle != null) {
                entity.startRiding(vehicle, true);
            }
        }
        if (entity instanceof Mob mob) {
            Entity target = snapshot.mobTarget() != null ? level.getEntity(snapshot.mobTarget()) : null;
            mob.setTarget(target instanceof LivingEntity living ? living : null);
        }
        if (entity instanceof Projectile projectile) {
            projectile.setOwner(snapshot.projectileOwner() != null ? level.getEntity(snapshot.projectileOwner()) : null);
        }
    }

    // ---- clients

    static void syncEntity(ServerLevel level, Entity entity) {
        if (!(entity instanceof BlockAttachedEntity)) {
            // one that hangs derives its block from its place, and a client would move it by a block; it never moves anyway
            level.getChunkSource().broadcastAndSend(entity, new ClientboundTeleportEntityPacket(entity));
        }
        if (entity instanceof LivingEntity living) {
            for (var effect : living.getActiveEffectsMap().values()) {
                level.getChunkSource().broadcastAndSend(entity,
                        new ClientboundUpdateMobEffectPacket(entity.getId(), effect, true));
            }
            List<Pair<EquipmentSlot, ItemStack>> equipment = new ArrayList<>();
            for (EquipmentSlot slot : EnumSet.of(EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.FEET,
                    EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD)) {
                equipment.add(Pair.of(slot, living.getItemBySlot(slot).copy()));
            }
            level.getChunkSource().broadcastAndSend(entity, new ClientboundSetEquipmentPacket(entity.getId(), equipment));
        }
        if (entity instanceof ServerPlayer player) {
            player.connection.teleport(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
            player.inventoryMenu.broadcastFullState();
            player.containerMenu.broadcastFullState();
            player.connection.send(new ClientboundSetCarriedItemPacket(player.getInventory().selected));
            player.connection.send(new ClientboundSetHealthPacket(
                    player.getHealth(), player.getFoodData().getFoodLevel(), player.getFoodData().getSaturationLevel()));
            player.connection.send(new ClientboundSetExperiencePacket(
                    player.experienceProgress, player.totalExperience, player.experienceLevel));
            player.resetSentInfo();
            PlayerPower power = PlayerPower.get(player);
            if (power != null) {
                power.syncToPlayer(player);
            }
        }
    }
}
