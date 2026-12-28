package rotp.addons.twoh.overwrite.revive;

import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import org.slf4j.Logger;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.sinner.SinnerQuotas;
import rotp.core.api.stand.StandSlots;

/** State at registration. Possession slots and transferable powers come from the death. */
public record ReviveSnapshot(UUID identity, ResourceLocation type, Component name, ReviveRecords.Category category,
                             float maxHealth, int kindBits, long gameTime, long wallTime, CompoundTag tag) {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<ResourceLocation> WARNED_SNAPSHOT_SIZES = new HashSet<>();
    private static final String ATTACHMENTS = AttachmentHolder.ATTACHMENTS_NBT_KEY;
    private static final String OVERWRITES = "rotp_twoh:overwrites";
    private static final List<String> DEATH_ATTACHMENTS = List.of(
            ATTACHMENTS + ".jojo_ripples:stand_power",
            ATTACHMENTS + ".jojo_ripples:player_power",
            ATTACHMENTS + ".jojo_ripples:stand_slots",
            ATTACHMENTS + "." + OVERWRITES);
    private static final Set<String> PLAYER_FIELDS = Set.of(
            "Health", "MaxHealth", "foodLevel", "foodSaturationLevel", "active_effects", "playerGameType");

    public static final int DEFAULT_MAX_BYTES = 262_144;
    public static final int BOSS = 1;
    public static final int STAND_USER = 1 << 1;
    public static final int PLAYER = 1 << 2;
    public static final int HUMANOID = 1 << 3;
    public static final int MONSTER = 1 << 4;

    /**
     * Paths descend through named compounds. The overwrite codec can supply a filter that keeps only permanent
     * records from its attachment.
     */
    public record Rules(Map<ResourceLocation, String> ownerPaths, Set<String> keepItemPaths,
                        List<String> atDeathPaths, UnaryOperator<Tag> permanentOverwrites) {
        public static final Rules DEFAULT = new Rules(Map.of(), Set.of("Offers"), List.of());

        public Rules(Map<ResourceLocation, String> ownerPaths, Set<String> keepItemPaths, List<String> atDeathPaths) {
            this(ownerPaths, keepItemPaths, atDeathPaths, OverwriteStates::permanentSnapshot);
        }

        public Rules {
            ownerPaths = Map.copyOf(ownerPaths);
            keepItemPaths = Set.copyOf(keepItemPaths);
            Set<String> paths = new LinkedHashSet<>(DEATH_ATTACHMENTS);
            paths.addAll(atDeathPaths);
            atDeathPaths = List.copyOf(paths);
            Objects.requireNonNull(permanentOverwrites);
        }
    }

    public ReviveSnapshot {
        Objects.requireNonNull(identity);
        Objects.requireNonNull(type);
        Objects.requireNonNull(name);
        Objects.requireNonNull(category);
        tag = tag.copy();
        if (category == ReviveRecords.Category.PLAYER) {
            tag.getAllKeys().removeIf(key -> !PLAYER_FIELDS.contains(key));
        }
    }

    @Override
    public CompoundTag tag() {
        return tag.copy();
    }

    public float health() {
        return tag.getFloat("Health");
    }

    @Nullable
    public GameType playerMode() {
        return category == ReviveRecords.Category.PLAYER ? GameType.byId(tag.getInt("playerGameType")) : null;
    }

    /** A size refusal leaves the previous registration untouched. */
    @Nullable
    public static ReviveSnapshot capture(UUID author, LivingEntity entity, Rules rules, int maxBytes) {
        if (!(entity.level() instanceof ServerLevel level)) {
            return null;
        }
        ResourceLocation type = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        CompoundTag tag;
        ReviveRecords.Category category;
        if (entity instanceof ServerPlayer player) {
            tag = capturePlayer(player);
            category = ReviveRecords.Category.PLAYER;
        } else {
            tag = EntityStateRestore.capture(entity).tag();
            category = author.equals(ownerOf(entity, tag, rules.ownerPaths().get(type)))
                    ? ReviveRecords.Category.FOLLOWER : ReviveRecords.Category.GENERAL;
            putLastingEffects(entity, tag);
            scrubMob(tag, rules);
        }
        int bytes = encodedBytes(tag);
        if (bytes > maxBytes) {
            if (WARNED_SNAPSHOT_SIZES.add(type)) {
                LOGGER.warn("Skipping {} revive snapshot of {} bytes (limit {})", type, bytes, maxBytes);
            }
            return null;
        }
        return new ReviveSnapshot(entity.getUUID(), type, entity.getDisplayName(), category,
                entity.getMaxHealth(), kindBitsOf(entity), level.getGameTime(), System.currentTimeMillis(), tag);
    }

    public static int kindBitsOf(LivingEntity entity) {
        int bits = 0;
        if (BossLikeEntities.is(entity)) {
            bits |= BOSS;
        }
        if (StandSlots.holdsAnyStand(entity)) {
            bits |= STAND_USER;
        }
        if (entity instanceof ServerPlayer) {
            bits |= PLAYER;
        }
        if (TwohSoulEnergy.isHumanoid(entity) || entity.getType().is(SinnerQuotas.SINNERS)) {
            bits |= HUMANOID;
        }
        if (entity instanceof Enemy) {
            bits |= MONSTER;
        }
        return bits;
    }

    private static CompoundTag capturePlayer(ServerPlayer player) {
        CompoundTag tag = new CompoundTag();
        tag.putFloat("Health", player.getHealth());
        tag.putFloat("MaxHealth", player.getMaxHealth());
        tag.putInt("foodLevel", player.getFoodData().getFoodLevel());
        tag.putFloat("foodSaturationLevel", player.getFoodData().getSaturationLevel());
        putLastingEffects(player, tag);
        tag.putInt("playerGameType", player.gameMode.getGameModeForPlayer().getId());
        return tag;
    }

    /** Of the effects on it only those that may come back with it. */
    public static void putLastingEffects(LivingEntity entity, CompoundTag state) {
        ListTag effects = new ListTag();
        LivingOverwriteHandlers.permanentSnapshotEffects(entity).forEach(effect -> effects.add(effect.save()));
        state.put("active_effects", effects);
    }

    /**
     * Takes out of a mob's saved state what cannot come back with it: its things, its riders and what holds only for this
     * life. A state from the moment of the death needs nothing else.
     */
    public static void makeReturnable(CompoundTag state, Rules rules) {
        scrubMob(state, rules);
        dropWrittenModifiers(state);
    }

    private static void dropWrittenModifiers(CompoundTag state) {
        ListTag attributes = state.getList("attributes", Tag.TAG_COMPOUND);
        for (int i = 0; i < attributes.size(); i++) {
            ListTag modifiers = attributes.getCompound(i).getList("modifiers", Tag.TAG_COMPOUND);
            modifiers.removeIf(modifier -> modifier instanceof CompoundTag data
                    && data.getString("id").startsWith("rotp_twoh:ow/"));
        }
    }

    /** An entry without a Value clears that path from the registered snapshot. */
    public static CompoundTag captureDeathOverlay(LivingEntity entity, Rules rules) {
        CompoundTag overlay = new CompoundTag();
        if (entity instanceof ServerPlayer) {
            return overlay;
        }
        CompoundTag state = EntityStateRestore.capture(entity).tag();
        putLastingEffects(entity, state);
        scrubMob(state, rules);
        ListTag entries = new ListTag();
        for (String path : rules.atDeathPaths()) {
            CompoundTag entry = new CompoundTag();
            entry.putString("Path", path);
            Tag value = pathValue(state, path);
            if (value != null) {
                entry.put("Value", value.copy());
            }
            entries.add(entry);
        }
        overlay.put("Entries", entries);
        return overlay;
    }

    /** Entity construction belongs to the revive operation. This method only reconciles the two saved states. */
    public CompoundTag mobTag(CompoundTag deathOverlay) {
        if (category == ReviveRecords.Category.PLAYER) {
            throw new IllegalStateException("A player revive may not load entity NBT");
        }
        CompoundTag prepared = tag();
        // An absent overlay must not recover powers from the registered snapshot.
        for (String path : DEATH_ATTACHMENTS) {
            replacePath(prepared, path, null);
        }
        ListTag entries = deathOverlay.getList("Entries", Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i);
            replacePath(prepared, entry.getString("Path"), entry.get("Value"));
        }
        dropWrittenModifiers(prepared);
        prepared.putUUID("UUID", identity);
        return prepared;
    }

    static boolean ownsFollower(UUID author, LivingEntity entity, Rules rules) {
        return !(entity instanceof Player) && author.equals(ownerOf(entity, null,
                rules.ownerPaths().get(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()))));
    }

    @Nullable
    private static UUID ownerOf(LivingEntity entity, @Nullable CompoundTag state, @Nullable String ownerPath) {
        UUID owner = CreatureBonds.ownerOf(entity);
        if (owner != null) {
            return owner;
        }
        if (entity instanceof OwnableEntity ownable && ownable.getOwnerUUID() != null) {
            return ownable.getOwnerUUID();
        }
        if (ownerPath != null) {
            if (state == null) {
                state = entity.saveWithoutId(new CompoundTag());
            }
            Tag value = pathValue(state, ownerPath);
            CompoundTag ownerTag = new CompoundTag();
            if (value != null) {
                ownerTag.put("Owner", value);
                return ReviveRecords.readUuid(ownerTag, "Owner");
            }
        }
        return null;
    }

    @Nullable
    private static Tag pathValue(CompoundTag tag, String path) {
        Tag value = tag;
        for (String segment : path.split("\\.", -1)) {
            if (segment.isEmpty() || !(value instanceof CompoundTag parent)) {
                return null;
            }
            value = parent.get(segment);
        }
        return value;
    }

    private static void replacePath(CompoundTag tag, String path, @Nullable Tag value) {
        if (path.isEmpty() || path.startsWith(".") || path.endsWith(".") || path.contains("..")) {
            return;
        }
        String[] segments = path.split("\\.");
        for (int i = 0; i < segments.length - 1; i++) {
            Tag child = tag.get(segments[i]);
            if (child instanceof CompoundTag compound) {
                tag = compound;
            } else if (value != null) {
                CompoundTag compound = new CompoundTag();
                tag.put(segments[i], compound);
                tag = compound;
            } else {
                return;
            }
        }
        String key = segments[segments.length - 1];
        if (value == null) {
            tag.remove(key);
        } else {
            tag.put(key, value.copy());
        }
    }

    private static void scrubMob(CompoundTag tag, Rules rules) {
        for (String key : List.of("Passengers", "Leash", "leash", "SleepingX", "SleepingY", "SleepingZ")) {
            tag.remove(key);
        }
        CompoundTag attachments = tag.getCompound(ATTACHMENTS);
        attachments.remove("rotp_twoh:realm_bound");
        Tag overwrites = attachments.get(OVERWRITES);
        if (overwrites != null) {
            Tag permanent = rules.permanentOverwrites().apply(overwrites);
            if (permanent == null) {
                attachments.remove(OVERWRITES);
            } else {
                attachments.put(OVERWRITES, permanent);
            }
        }
        scrubItems(tag, "", rules.keepItemPaths());
    }

    /** Returns false for an item-stack compound that its caller must remove. */
    private static boolean scrubItems(Tag tag, String path, Set<String> keepItemPaths) {
        if (keepItemPaths.contains(path)) {
            return true;
        }
        if (tag instanceof CompoundTag compound) {
            if (!path.isEmpty() && isItemStack(compound)) {
                return false;
            }
            for (String key : List.copyOf(compound.getAllKeys())) {
                String childPath = path.isEmpty() ? key : path + "." + key;
                if (!scrubItems(compound.get(key), childPath, keepItemPaths)) {
                    compound.remove(key);
                }
            }
        } else if (tag instanceof ListTag list) {
            for (int i = 0; i < list.size(); i++) {
                if (!scrubItems(list.get(i), path, keepItemPaths)) {
                    // Fixed-slot inventories use the element index as the slot.
                    list.set(i, new CompoundTag());
                }
            }
        }
        return true;
    }

    private static boolean isItemStack(CompoundTag tag) {
        if (!tag.contains("id", Tag.TAG_STRING) || !tag.contains("count", Tag.TAG_ANY_NUMERIC)) {
            return false;
        }
        ResourceLocation item = ResourceLocation.tryParse(tag.getString("id"));
        return item != null && BuiltInRegistries.ITEM.get(item) != Items.AIR;
    }

    static int encodedBytes(CompoundTag tag) {
        try (var output = new DataOutputStream(OutputStream.nullOutputStream())) {
            NbtIo.write(tag, output);
            return output.size();
        } catch (IOException exception) {
            throw new IllegalStateException("Could not measure revive snapshot NBT", exception);
        }
    }

    CompoundTag save(RegistryOps<Tag> ops) {
        CompoundTag saved = new CompoundTag();
        saved.putUUID("Identity", identity);
        saved.putString("Type", type.toString());
        saved.put("Name", ComponentSerialization.CODEC.encodeStart(ops, name).result()
                .orElseGet(() -> StringTag.valueOf(name.getString(512))));
        saved.putString("Category", category.name());
        saved.putFloat("MaxHealth", maxHealth);
        saved.putInt("KindBits", kindBits);
        saved.putLong("GameTime", gameTime);
        saved.putLong("WallTime", wallTime);
        saved.put("Tag", tag.copy());
        return saved;
    }

    @Nullable
    static ReviveSnapshot load(CompoundTag saved, RegistryOps<Tag> ops) {
        UUID identity = ReviveRecords.readUuid(saved, "Identity");
        String savedType = saved.getString("Type");
        ResourceLocation type = savedType.isEmpty() ? null : ResourceLocation.tryParse(savedType);
        ReviveRecords.Category category = ReviveRecords.Category.fromSaved(saved.getString("Category"));
        float maxHealth = saved.getFloat("MaxHealth");
        if (identity == null || type == null || category == null || !saved.contains("Tag", Tag.TAG_COMPOUND)
                || !Float.isFinite(maxHealth) || maxHealth <= 0.0F) {
            return null;
        }
        // The component codec also reads the literal string written by older snapshots.
        Component name = Optional.ofNullable(saved.get("Name"))
                .flatMap(value -> ComponentSerialization.CODEC.parse(ops, value).result())
                .orElseGet(Component::empty);
        return new ReviveSnapshot(identity, type, name, category, maxHealth,
                saved.getInt("KindBits"), saved.getLong("GameTime"), saved.getLong("WallTime"),
                saved.getCompound("Tag"));
    }
}
