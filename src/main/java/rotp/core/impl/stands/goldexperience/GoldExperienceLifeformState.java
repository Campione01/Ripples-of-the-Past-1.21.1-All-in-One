package rotp.core.impl.stands.goldexperience;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import javax.annotation.Nullable;

import rotp.core.api.creature.LifeformCaps;
import rotp.core.entityattachment.SynchronizablePlayerData;
import rotp.core.entityattachment.TickingEntityData;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.network.s2c.TrGELifeformStatePacket;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.util.mc.entitysubtype.EntitySubtype;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.util.INBTSerializable;
import net.neoforged.neoforge.network.PacketDistributor;

public final class GoldExperienceLifeformState implements TickingEntityData, SynchronizablePlayerData, INBTSerializable<CompoundTag> {
    private static final List<String> LEGACY_INDEX_IDS = List.of(
            "minecraft:frog",
            "minecraft:bee",
            "minecraft:rabbit",
            "minecraft:fox",
            "minecraft:wolf",
            "minecraft:cat",
            "minecraft:parrot");
    private static final Map<String, String> LEGACY_CHOICE_IDS = Map.of(
            "frog", "minecraft:frog",
            "bee", "minecraft:bee",
            "rabbit", "minecraft:rabbit",
            "fox", "minecraft:fox",
            "wolf", "minecraft:wolf",
            "cat", "minecraft:cat",
            "parrot", "minecraft:parrot");

    private final LivingEntity entity;
    private final Set<String> metLifeformIds = new LinkedHashSet<>();
    private final Set<String> favoriteLifeformIds = new LinkedHashSet<>();
    private final Set<String> newUnseenLifeformIds = new LinkedHashSet<>();
    // a client's copy of the recorded kinds its user cannot create now, and why (the server works them out)
    private final Map<String, LifeformCaps.Excess> lockedFromSync = new LinkedHashMap<>();
    @Nullable private String selectedLifeformId;
    private int animalAgeCooldown;
    private int rosterRevision;

    public GoldExperienceLifeformState(LivingEntity entity) {
        this.entity = entity;
        addTicking(entity);
        if (entity instanceof Player) {
            addSynchronization(entity);
        }
    }

    public static GoldExperienceLifeformState get(LivingEntity user) {
        return user.getData(ModDataAttachmentTypes.GE_LIFEFORM_STATE);
    }

    public List<EntitySubtype<?>> visibleLifeforms(Level level) {
        if (level.isClientSide()) {
            return GoldExperienceLifeforms.sortedLifeforms(metLifeformIds.stream()
                    .map(GoldExperienceLifeforms::subtypeFromId).flatMap(Optional::stream));
        }
        return GoldExperienceLifeforms.knownValidLifeforms(level, metLifeformIds);
    }

    public int rosterRevision() {
        return rosterRevision;
    }

    public void cycleForward(Level level) {
        setSelected(nextMetId(level, selectedOrFirstMetId(level), 1));
    }

    public void cycleBackward(Level level) {
        setSelected(nextMetId(level, selectedOrFirstMetId(level), -1));
    }

    public void setSelected(String lifeformId) {
        String normalized = normalizeLifeformId(lifeformId);
        if (eligibleMetSubtype(normalized, entity.level()).isEmpty()) {
            return;
        }
        if (!normalized.equals(selectedLifeformId)) {
            selectedLifeformId = normalized;
            syncStateToOwner();
        }
    }

    public void setSelectedFromSync(@Nullable String lifeformId) {
        selectedLifeformId = normalizeLifeformId(lifeformId);
        if (selectedLifeformId != null && !GoldExperienceLifeforms.isKnownSubtypeId(selectedLifeformId)) {
            selectedLifeformId = null;
        }
    }

    @Nullable
    public String selectedLifeformId() {
        return selectedLifeformId;
    }

    public String selectedLifeformIdForSync() {
        return selectedLifeformId != null ? selectedLifeformId : "";
    }

    public Optional<EntitySubtype<?>> selectedLifeformSubtype(Level level) {
        Optional<EntitySubtype<?>> selected = eligibleMetSubtype(selectedLifeformId, level);
        return selected.or(() -> visibleLifeforms(level).stream().findFirst());
    }

    Optional<EntitySubtype<?>> eligibleMetSubtype(@Nullable String id, Level level) {
        String normalized = normalizeLifeformId(id);
        if (normalized == null || !metLifeformIds.contains(normalized)) {
            return Optional.empty();
        }
        return GoldExperienceLifeforms.subtypeFromId(normalized)
                .filter(subtype -> level.isClientSide() || GoldExperienceLifeforms.isValidLifeform(subtype, level));
    }

    @Nullable
    public String selectedOrFirstMetId(Level level) {
        return selectedLifeformSubtype(level).map(subtype -> subtype.getId().toString()).orElse(null);
    }

    @Nullable
    public String nextMetId(Level level, @Nullable String fromId, int direction) {
        List<EntitySubtype<?>> visible = visibleLifeforms(level);
        if (visible.isEmpty()) {
            return null;
        }
        int fromIndex = 0;
        if (fromId != null) {
            for (int i = 0; i < visible.size(); i++) {
                if (visible.get(i).getId().toString().equals(fromId)) {
                    fromIndex = i;
                    break;
                }
            }
        }
        int step = direction >= 0 ? 1 : -1;
        int nextIndex = Math.floorMod(fromIndex + step, visible.size());
        return visible.get(nextIndex).getId().toString();
    }

    /**
     * The recorded kinds the user cannot create now, each with the cap of his Stand it is over: worked out on the server,
     * as last sent on a client. A locked kind stays recorded, and selected if it was.
     */
    public Map<String, LifeformCaps.Excess> lockedLifeforms(Level level) {
        if (level.isClientSide()) {
            return new LinkedHashMap<>(lockedFromSync);
        }
        Map<String, LifeformCaps.Excess> locked = new LinkedHashMap<>();
        LifeformCaps caps = LifeformCaps.of(StandPower.get(entity));
        if (!caps.isUnlimited()) {
            for (EntitySubtype<?> subtype : visibleLifeforms(level)) {
                LifeformCaps.Excess excess = GoldExperienceLifeforms.capExcess(subtype, level, caps);
                if (excess != null) {
                    locked.put(subtype.getId().toString(), excess);
                }
            }
        }
        return locked;
    }

    /** Why the user cannot create this recorded kind now, or null when he can. */
    @Nullable
    public LifeformCaps.Excess lockReason(@Nullable String lifeformId, Level level) {
        String normalized = normalizeLifeformId(lifeformId);
        if (normalized == null) {
            return null;
        }
        if (level.isClientSide()) {
            return lockedFromSync.get(normalized);
        }
        return GoldExperienceLifeforms.subtypeFromId(normalized)
                .map(subtype -> GoldExperienceLifeforms.capExcess(subtype, level, entity))
                .orElse(null);
    }

    public void setLockedFromSync(Map<String, LifeformCaps.Excess> locked) {
        lockedFromSync.clear();
        locked.forEach((id, excess) -> {
            String normalized = normalizeLifeformId(id);
            if (normalized != null && GoldExperienceLifeforms.isKnownSubtypeId(normalized)) {
                lockedFromSync.put(normalized, excess);
            }
        });
    }

    /** The user's Stand or its Resolve level changed: his client is told again which kinds he can create. */
    public static void onCapsMayHaveChanged(@Nullable LivingEntity user) {
        // not while a player is loaded before his connection is up: his login sync tells him
        if (user instanceof ServerPlayer player && player.connection != null
                && player.hasData(ModDataAttachmentTypes.GE_LIFEFORM_STATE)) {
            get(player).syncToPlayer(player);
        }
    }

    public boolean hasMetLifeform(String lifeformId) {
        String normalized = normalizeLifeformId(lifeformId);
        return normalized != null && metLifeformIds.contains(normalized);
    }

    public boolean hasAnyMetLifeforms() {
        return !metLifeformIds.isEmpty();
    }

    public boolean learnLifeformsForEntity(Entity seenEntity, Level level) {
        if (GoldExperienceLifeforms.isStandBodyOrPart(seenEntity)) {
            return false;
        }
        GoldExperienceLifeforms.ensureExtraEntitySubtypesRegistered();
        boolean addedAny = false;
        for (EntitySubtype<?> subtype : EntitySubtype.getMatchingSubtypes(seenEntity).toList()) {
            if (GoldExperienceLifeforms.isValidLifeform(subtype, level)) {
                addedAny |= recordLifeform(subtype.getId().toString());
            }
        }
        if (addedAny) {
            syncStateToOwner();
        }
        return addedAny;
    }

    public boolean learnLifeformId(String lifeformId) {
        String normalized = normalizeLifeformId(lifeformId);
        boolean added = GoldExperienceLifeforms.isValidLifeformId(normalized, entity.level())
                && recordLifeform(normalized);
        if (added) {
            syncStateToOwner();
        }
        return added;
    }

    public boolean learnAllValidLifeforms(Level level) {
        boolean addedAny = false;
        for (EntitySubtype<?> subtype : GoldExperienceLifeforms.validLifeforms(level)) {
            addedAny |= recordLifeform(subtype.getId().toString());
        }
        if (addedAny) {
            syncStateToOwner();
        }
        return addedAny;
    }

    private boolean recordLifeform(String lifeformId) {
        boolean added = metLifeformIds.add(lifeformId);
        if (added) {
            newUnseenLifeformIds.add(lifeformId);
            if (selectedLifeformId == null) {
                selectedLifeformId = lifeformId;
            }
        }
        return added;
    }

    public void learnLifeformIdFromSync(String lifeformId) {
        String normalized = normalizeLifeformId(lifeformId);
        if (normalized != null && GoldExperienceLifeforms.isKnownSubtypeId(normalized)) {
            metLifeformIds.add(normalized);
            if (selectedLifeformId == null) {
                selectedLifeformId = normalized;
            }
        }
    }

    public boolean isFavorite(String lifeformId) {
        String normalized = normalizeLifeformId(lifeformId);
        return normalized != null && favoriteLifeformIds.contains(normalized);
    }

    public boolean addFavoriteLifeform(String lifeformId) {
        String normalized = normalizeLifeformId(lifeformId);
        if (eligibleMetSubtype(normalized, entity.level()).isEmpty()) {
            return false;
        }
        boolean added = favoriteLifeformIds.add(normalized);
        if (added) {
            syncStateToOwner();
        }
        return added;
    }

    public boolean removeFavoriteLifeform(String lifeformId) {
        String normalized = normalizeLifeformId(lifeformId);
        boolean removed = normalized != null && favoriteLifeformIds.remove(normalized);
        if (removed) {
            syncStateToOwner();
        }
        return removed;
    }

    public void setFavoriteFromSync(String lifeformId, boolean favorite) {
        String normalized = normalizeLifeformId(lifeformId);
        if (normalized == null || !GoldExperienceLifeforms.isKnownSubtypeId(normalized)) {
            return;
        }
        if (favorite) {
            favoriteLifeformIds.add(normalized);
        }
        else {
            favoriteLifeformIds.remove(normalized);
        }
    }

    public void setFavoriteLifeformsFromSync(Collection<String> lifeformIds) {
        favoriteLifeformIds.clear();
        lifeformIds.forEach(lifeformId -> setFavoriteFromSync(lifeformId, true));
    }

    public List<String> favoriteLifeformIdsForSync() {
        return List.copyOf(favoriteLifeformIds);
    }

    public boolean isNewUnseen(String lifeformId) {
        String normalized = normalizeLifeformId(lifeformId);
        return normalized != null && newUnseenLifeformIds.contains(normalized);
    }

    public boolean hasAnyNewUnseenLifeforms() {
        return !newUnseenLifeformIds.isEmpty();
    }

    public void clearNewUnseenLifeforms() {
        if (!newUnseenLifeformIds.isEmpty()) {
            newUnseenLifeformIds.clear();
            syncStateToOwner();
        }
    }

    public void clearNewUnseenLifeformsFromSync() {
        newUnseenLifeformIds.clear();
    }

    public void setNewUnseenLifeformsFromSync(Collection<String> lifeformIds) {
        newUnseenLifeformIds.clear();
        lifeformIds.stream()
                .map(GoldExperienceLifeformState::normalizeLifeformId)
                .filter(id -> id != null && GoldExperienceLifeforms.isKnownSubtypeId(id))
                .forEach(newUnseenLifeformIds::add);
    }

    public List<String> newUnseenLifeformIdsForSync() {
        return List.copyOf(newUnseenLifeformIds);
    }

    public void setMetLifeformsFromSync(Collection<String> lifeformIds) {
        ++rosterRevision;
        metLifeformIds.clear();
        lifeformIds.forEach(this::learnLifeformIdFromSync);
        if (selectedLifeformId != null && !hasMetLifeform(selectedLifeformId)) {
            selectedLifeformId = null;
        }
    }

    public List<String> metLifeformIdsForSync() {
        return List.copyOf(metLifeformIds);
    }

    public int addAnimalAgeCooldown(int ticks) {
        animalAgeCooldown += ticks;
        return animalAgeCooldown;
    }

    @Override
    public void tick() {
        // 1.16 PlayerUtilCap counted this down in the player tick, which a player frozen in stopped time skips.
        if (!entity.level().isClientSide() && animalAgeCooldown > 0 && !TimeStopState.shouldFreezeOnServer(entity)) {
            --animalAgeCooldown;
        }
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        if (selectedLifeformId != null) {
            tag.putString("ChosenType", selectedLifeformId);
        }
        tag.put("MetLifeforms", stringList(metLifeformIds));
        tag.put("FavoritesMobs", stringList(favoriteLifeformIds));
        tag.put("NewMobs", stringList(newUnseenLifeformIds));
        tag.putInt("AnimalAgeCd", animalAgeCooldown);
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
        metLifeformIds.clear();
        favoriteLifeformIds.clear();
        newUnseenLifeformIds.clear();
        selectedLifeformId = null;
        animalAgeCooldown = tag.getInt("AnimalAgeCd");

        if (tag.contains("MetLifeforms", Tag.TAG_LIST)) {
            ListTag metLifeforms = tag.getList("MetLifeforms", Tag.TAG_STRING);
            metLifeforms.forEach(lifeformId -> learnLifeformIdFromSync(lifeformId.getAsString()));
        }
        if (tag.contains("FavoritesMobs", Tag.TAG_LIST)) {
            ListTag favoriteLifeforms = tag.getList("FavoritesMobs", Tag.TAG_STRING);
            favoriteLifeforms.forEach(lifeformId -> setFavoriteFromSync(lifeformId.getAsString(), true));
        }
        if (tag.contains("NewMobs", Tag.TAG_LIST)) {
            ListTag newUnseenLifeforms = tag.getList("NewMobs", Tag.TAG_STRING);
            newUnseenLifeforms.forEach(lifeformId -> {
                String normalized = normalizeLifeformId(lifeformId.getAsString());
                if (normalized != null && GoldExperienceLifeforms.isKnownSubtypeId(normalized)) {
                    newUnseenLifeformIds.add(normalized);
                }
            });
        }

        if (tag.contains("ChosenType", Tag.TAG_STRING)) {
            setSelectedFromSync(tag.getString("ChosenType"));
        }
        else if (tag.contains("SelectedType", Tag.TAG_STRING)) {
            setSelectedFromSync(tag.getString("SelectedType"));
        }
        else if (tag.contains("SelectedIndex", Tag.TAG_INT)) {
            int legacyIndex = Math.floorMod(tag.getInt("SelectedIndex"), LEGACY_INDEX_IDS.size());
            setSelectedFromSync(LEGACY_INDEX_IDS.get(legacyIndex));
        }
        if (selectedLifeformId != null && !hasMetLifeform(selectedLifeformId)) {
            learnLifeformIdFromSync(selectedLifeformId);
        }
    }

    @Override
    public void syncToPlayer(ServerPlayer entityAsPlayer) {
        List<String> roster = visibleLifeforms(entity.level()).stream().map(subtype -> subtype.getId().toString()).toList();
        Set<String> eligible = Set.copyOf(roster);
        if (selectedLifeformId == null || !eligible.contains(selectedLifeformId)) {
            selectedLifeformId = roster.isEmpty() ? null : roster.getFirst();
        }
        PacketDistributor.sendToPlayer(entityAsPlayer,
                new TrGELifeformStatePacket(entity.getId(), selectedLifeformIdForSync(), roster,
                        favoriteLifeformIds.stream().filter(eligible::contains).toList(),
                        newUnseenLifeformIds.stream().filter(eligible::contains).toList(),
                        lockedLifeforms(entity.level())));
    }

    @Override
    public void syncToTracking(ServerPlayer trackingPlayer) {
    }

    @Override
    public void onPlayerClone(Player newPlayer, boolean wasDeath) {
        GoldExperienceLifeformState newState = GoldExperienceLifeformState.get(newPlayer);
        newState.selectedLifeformId = selectedLifeformId;
        newState.metLifeformIds.clear();
        newState.metLifeformIds.addAll(metLifeformIds);
        newState.favoriteLifeformIds.clear();
        newState.favoriteLifeformIds.addAll(favoriteLifeformIds);
        newState.newUnseenLifeformIds.clear();
        newState.newUnseenLifeformIds.addAll(newUnseenLifeformIds);
        newState.animalAgeCooldown = animalAgeCooldown;
    }

    private void syncStateToOwner() {
        if (!entity.level().isClientSide() && entity instanceof ServerPlayer serverPlayer) {
            syncToPlayer(serverPlayer);
        }
    }

    private static ListTag stringList(Collection<String> strings) {
        ListTag list = new ListTag();
        strings.forEach(string -> list.add(StringTag.valueOf(string)));
        return list;
    }

    @Nullable
    private static String normalizeLifeformId(@Nullable String lifeformId) {
        if (lifeformId == null || lifeformId.isBlank()) {
            return null;
        }
        return LEGACY_CHOICE_IDS.getOrDefault(lifeformId, lifeformId);
    }
}
