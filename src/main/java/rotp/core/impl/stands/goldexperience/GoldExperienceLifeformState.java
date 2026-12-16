package rotp.core.impl.stands.goldexperience;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.creature.LifeformCaps;
import rotp.core.api.creature.LifeformCopies;
import rotp.core.api.creature.LifeformGene;
import rotp.core.api.creature.LifeformGenes;
import rotp.core.api.creature.LifeformBudget;
import rotp.core.api.creature.LifeformBudgets;
import rotp.core.api.creature.LifeformPoints;
import rotp.core.api.creature.LifeformTier;
import rotp.core.api.creature.LifeformKindRules;
import rotp.core.api.entity.Humanoids;
import rotp.core.entityattachment.SynchronizablePlayerData;
import rotp.core.entityattachment.TickingEntityData;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformVariants.Selection;
import rotp.core.network.c2s.ClGELifeformButtonPacket;
import rotp.core.network.s2c.TrGELifeformStatePacket;
import rotp.core.network.s2c.TrGELifeformGenesPacket;
import rotp.core.network.s2c.TrGELifeformPointDetailPacket;
import rotp.core.network.s2c.TrGELifeformStatePacket.KindCost;
import rotp.core.network.s2c.TrGELifeformStatePacket.RosterKind;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.util.mc.entitysubtype.EntitySubtype;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.EntityTypeTags;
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
    private final Set<String> creativeFavorites = new LinkedHashSet<>();
    private final Set<String> creativeRosterFromSync = new LinkedHashSet<>();
    private final Map<String, KindCost> costsFromSync = new LinkedHashMap<>();
    private LifeformBudget budgetFromSync = new LifeformBudget(0, 4);
    private List<LifeformBudgets.Held> heldFromSync = List.of();
    private boolean humanoidsFromSync;
    private boolean lifeformAllowUndeadFromSync;
    private boolean rosterOpen;
    private boolean lastCreative;
    private final Map<UUID, LifeformGene> genes = new LinkedHashMap<>();
    @Nullable private UUID selectedGeneId;
    private List<TrGELifeformGenesPacket.GeneRow> geneRowsFromSync = List.of();
    private int geneCapFromSync = 16;
    private int hiddenGeneCountFromSync;
    private boolean genesEnabledFromSync;
    @Nullable private TrGELifeformPointDetailPacket pointDetailFromSync;
    private long pointQueryWindow = Long.MIN_VALUE;
    private int pointQueries;
    private int lastPointQuery = -1;
    @Nullable private String selectedLifeformId;
    @Nullable private String creativeSelectedLifeformId;
    private Selection selectedVariant = Selection.DEFAULT;
    private Selection creativeSelectedVariant = Selection.DEFAULT;
    private int animalAgeCooldown;
    private int rosterRevision;

    public GoldExperienceLifeformState(LivingEntity entity) {
        this.entity = entity;
        this.lastCreative = creative();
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
            return GoldExperienceLifeforms.sortedLifeforms((creative() ? creativeRosterFromSync : metLifeformIds).stream()
                    .map(GoldExperienceLifeforms::subtypeFromId).flatMap(Optional::stream)
                    .filter(kind -> allowsUndeadKind(kind, lifeformAllowUndeadFromSync)));
        }
        return creative() ? GoldExperienceLifeforms.validLifeforms(level)
                : GoldExperienceLifeforms.knownValidLifeforms(level, metLifeformIds);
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
        setSelected(lifeformId, Selection.DEFAULT);
    }

    public void setSelected(String lifeformId, Selection variant) {
        String normalized = normalizeLifeformId(lifeformId);
        if (eligibleMetSubtype(normalized, entity.level()).isEmpty()) {
            return;
        }
        if (!normalized.equals(selectedLifeformId()) || !variant.equals(selectedVariant(normalized)) || selectedGeneId != null) {
            selectedGeneId = null;
            setSelection(normalized, variant, creative());
            syncStateToOwner();
        }
    }

    /** Ask when a creature is expanded. No additional discovery is needed. */
    public GoldExperienceLifeformVariants variants(String kindId) {
        return GoldExperienceLifeforms.subtypeFromId(kindId)
                .map(kind -> GoldExperienceLifeformVariants.of(kind, entity.level()))
                .orElseGet(() -> new GoldExperienceLifeformVariants(false, List.of()));
    }

    public Selection selectedVariant(@Nullable String kindId) {
        if (kindId == null || !kindId.equals(selectedLifeformId())) return Selection.DEFAULT;
        return creative() ? creativeSelectedVariant : selectedVariant;
    }

    /** Keep the picker responsive until the server confirms the choice. */
    public ClGELifeformButtonPacket selectionRequest(String kindId, @Nullable String appearanceId, boolean baby) {
        Selection variant = new Selection(appearanceId, baby);
        setSelection(normalizeLifeformId(kindId), variant, creative());
        return new ClGELifeformButtonPacket(kindId, variant);
    }

    public void setSelectedFromSync(@Nullable String lifeformId) {
        setSelection(normalizeLifeformId(lifeformId), Selection.DEFAULT, creative());
    }

    private void setSelection(@Nullable String kind, Selection variant, boolean creative) {
        if (creative) {
            creativeSelectedLifeformId = kind;
            creativeSelectedVariant = variant;
        }
        else {
            selectedLifeformId = kind;
            selectedVariant = variant;
        }
    }

    private boolean creative() {
        return entity instanceof Player player && player.isCreative();
    }

    private Set<String> favorites() {
        return creative() ? creativeFavorites : favoriteLifeformIds;
    }

    @Nullable
    public String selectedLifeformId() {
        return creative() ? creativeSelectedLifeformId : selectedLifeformId;
    }

    public String selectedLifeformIdForSync() {
        return selectedLifeformId() != null ? selectedLifeformId() : "";
    }

    public Optional<EntitySubtype<?>> selectedLifeformSubtype(Level level) {
        Optional<EntitySubtype<?>> selected = eligibleMetSubtype(selectedLifeformId(), level);
        return selected.or(() -> visibleLifeforms(level).stream().findFirst());
    }

    public Optional<EntitySubtype<?>> eligibleMetSubtype(@Nullable String id, Level level) {
        String normalized = normalizeLifeformId(id);
        if (normalized == null) {
            return Optional.empty();
        }
        if (level.isClientSide()) {
            boolean listed = (creative() ? creativeRosterFromSync : metLifeformIds).contains(normalized);
            return listed || normalized.equals(selectedLifeformId()) ? GoldExperienceLifeforms.subtypeFromId(normalized)
                    .filter(kind -> allowsUndeadKind(kind, lifeformAllowUndeadFromSync)) : Optional.empty();
        }
        if (!creative() && !metLifeformIds.contains(normalized)) return Optional.empty();
        return GoldExperienceLifeforms.subtypeFromId(normalized)
                .filter(subtype -> GoldExperienceLifeforms.isValidLifeform(subtype, level));
    }

    private static boolean allowsUndeadKind(EntitySubtype<?> kind, boolean allowUndead) {
        return allowUndead || !kind.vanillaType.is(EntityTypeTags.UNDEAD);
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

    /** Compatibility view for the existing picker until it reads the point state directly. */
    @Nullable
    public LifeformCaps.Excess lockReason(@Nullable String lifeformId, Level level) {
        KindCost cost;
        LifeformBudget budget;
        boolean humanoids;
        if (level instanceof ServerLevel server) {
            var kind = eligibleMetSubtype(lifeformId, level);
            if (kind.isEmpty()) return null;
            var power = StandPower.get(entity);
            cost = costOf(kind.get(), server);
            budget = LifeformBudgets.of(power);
            humanoids = LifeformTier.of(power).createsHumanoids();
        }
        else {
            cost = costsFromSync.get(lifeformId);
            budget = budgetFromSync;
            humanoids = humanoidsFromSync;
        }
        if (cost == null) return null;
        if (cost.humanoid() && !humanoids) return new LifeformCaps.Excess(LifeformCaps.Cap.HUMANOID, cost.points(), budget.cap());
        return budget.fits(cost.points()) ? null : new LifeformCaps.Excess(LifeformCaps.Cap.POINTS, cost.points(), budget.remaining());
    }

    public LifeformBudget budgetFromSync() { return budgetFromSync; }
    public List<LifeformBudgets.Held> heldFromSync() { return heldFromSync; }
    @Nullable public KindCost kindCost(String id) { return costsFromSync.get(id); }
    public boolean createsHumanoidsFromSync() { return humanoidsFromSync; }
    public boolean lifeformAllowUndeadFromSync() { return lifeformAllowUndeadFromSync; }

    public static void onBudgetMayHaveChanged(@Nullable LivingEntity user) {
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
        return creative() ? !creativeRosterFromSync.isEmpty() || creativeSelectedLifeformId != null
                : !metLifeformIds.isEmpty() || selectedLifeformId != null;
    }

    public boolean learnLifeformsForEntity(Entity seenEntity, Level level) {
        var rule = LifeformKindRules.ruleFor(seenEntity.getType());
        if (level.isClientSide() || creative() || GoldExperienceLifeforms.isStandBodyOrPart(seenEntity)
                || rule != null && !rule.recordable(seenEntity)) {
            return false;
        }
        GoldExperienceLifeforms.ensureExtraEntitySubtypesRegistered();
        boolean addedAny = false;
        for (EntitySubtype<?> subtype : EntitySubtype.getMatchingSubtypes(seenEntity).toList()) {
            if (GoldExperienceLifeforms.isDiscoverableLifeform(subtype, level)) {
                addedAny |= recordLifeform(subtype.getId().toString());
            }
        }
        if (addedAny) {
            syncStateToOwner();
        }
        return addedAny;
    }

    public boolean learnLifeformId(String lifeformId) {
        if (creative()) return false;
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
        if (metLifeformIds.size() >= TrGELifeformStatePacket.MAX_LIFEFORM_IDS) return false;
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
        return normalized != null && favorites().contains(normalized);
    }

    public boolean addFavoriteLifeform(String lifeformId) {
        String normalized = normalizeLifeformId(lifeformId);
        if (eligibleMetSubtype(normalized, entity.level()).isEmpty()) {
            return false;
        }
        boolean added = favorites().size() < TrGELifeformStatePacket.MAX_LIFEFORM_IDS && favorites().add(normalized);
        if (added) {
            syncStateToOwner();
        }
        return added;
    }

    public boolean removeFavoriteLifeform(String lifeformId) {
        String normalized = normalizeLifeformId(lifeformId);
        boolean removed = normalized != null && favorites().remove(normalized);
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
            favorites().add(normalized);
        }
        else {
            favorites().remove(normalized);
        }
    }

    public void setFavoriteLifeformsFromSync(Collection<String> lifeformIds) {
        favorites().clear();
        lifeformIds.forEach(lifeformId -> setFavoriteFromSync(lifeformId, true));
    }

    public List<String> favoriteLifeformIdsForSync() {
        return List.copyOf(favorites());
    }

    public boolean isNewUnseen(String lifeformId) {
        String normalized = normalizeLifeformId(lifeformId);
        return !creative() && normalized != null && newUnseenLifeformIds.contains(normalized);
    }

    public boolean hasAnyNewUnseenLifeforms() {
        return !creative() && !newUnseenLifeformIds.isEmpty();
    }

    public void clearNewUnseenLifeforms() {
        if (!creative() && !newUnseenLifeformIds.isEmpty()) {
            newUnseenLifeformIds.clear();
            syncStateToOwner();
        }
    }

    public void clearNewUnseenLifeformsFromSync() {
        if (!creative()) newUnseenLifeformIds.clear();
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
            setSelection(null, Selection.DEFAULT, false);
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
        if (!entity.level().isClientSide() && creative() != lastCreative) {
            lastCreative = creative();
            syncStateToOwner();
        }
        // 1.16 PlayerUtilCap counted this down in the player tick, which a player frozen in stopped time skips.
        if (!entity.level().isClientSide() && animalAgeCooldown > 0 && !TimeStopState.shouldFreezeOnServer(entity)) {
            --animalAgeCooldown;
        }
    }

    private static void saveVariant(CompoundTag tag, String key, Selection variant) {
        if (variant.appearanceId() != null) tag.putString(key + "Appearance", variant.appearanceId());
        if (variant.baby()) tag.putBoolean(key + "Baby", true);
    }

    private static Selection loadVariant(CompoundTag tag, String key) {
        String appearance = tag.getString(key + "Appearance");
        return new Selection(appearance.isEmpty() ? null : appearance, tag.getBoolean(key + "Baby"));
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        if (selectedLifeformId != null) {
            tag.putString("ChosenType", selectedLifeformId);
            saveVariant(tag, "Chosen", selectedVariant);
        }
        tag.put("MetLifeforms", stringList(metLifeformIds));
        tag.put("FavoritesMobs", stringList(favoriteLifeformIds));
        if (creativeSelectedLifeformId != null) {
            tag.putString("CreativeChosenType", creativeSelectedLifeformId);
            saveVariant(tag, "CreativeChosen", creativeSelectedVariant);
        }
        tag.put("CreativeFavorites", stringList(creativeFavorites));
        tag.put("NewMobs", stringList(newUnseenLifeformIds));
        ListTag library = new ListTag();
        genes.values().forEach(gene -> library.add(gene.save(provider)));
        tag.put("Genes", library);
        if (selectedGeneId != null) tag.putUUID("SelectedGene", selectedGeneId);
        tag.putInt("AnimalAgeCd", animalAgeCooldown);
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
        metLifeformIds.clear();
        favoriteLifeformIds.clear();
        creativeFavorites.clear();
        genes.clear();
        newUnseenLifeformIds.clear();
        selectedLifeformId = null;
        creativeSelectedLifeformId = normalizeLifeformId(tag.getString("CreativeChosenType"));
        selectedVariant = loadVariant(tag, "Chosen");
        creativeSelectedVariant = loadVariant(tag, "CreativeChosen");
        animalAgeCooldown = tag.getInt("AnimalAgeCd");

        if (tag.contains("MetLifeforms", Tag.TAG_LIST)) {
            readIds(tag.getList("MetLifeforms", Tag.TAG_STRING), metLifeformIds);
        }
        if (tag.contains("FavoritesMobs", Tag.TAG_LIST)) {
            readIds(tag.getList("FavoritesMobs", Tag.TAG_STRING), favoriteLifeformIds);
        }
        readIds(tag.getList("CreativeFavorites", Tag.TAG_STRING), creativeFavorites);
        ListTag library = tag.getList("Genes", Tag.TAG_COMPOUND);
        for (int i = 0; i < library.size(); i++) {
            LifeformGene gene = LifeformGene.load(library.getCompound(i), provider);
            if (gene != null) genes.putIfAbsent(gene.id(), gene);
        }
        selectedGeneId = tag.hasUUID("SelectedGene") && genes.containsKey(tag.getUUID("SelectedGene")) ? tag.getUUID("SelectedGene") : null;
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
            selectedLifeformId = normalizeLifeformId(tag.getString("ChosenType"));
        }
        else if (tag.contains("SelectedType", Tag.TAG_STRING)) {
            selectedLifeformId = normalizeLifeformId(tag.getString("SelectedType"));
        }
        else if (tag.contains("SelectedIndex", Tag.TAG_INT)) {
            int legacyIndex = Math.floorMod(tag.getInt("SelectedIndex"), LEGACY_INDEX_IDS.size());
            selectedLifeformId = LEGACY_INDEX_IDS.get(legacyIndex);
        }
        if (selectedLifeformId != null && metLifeformIds.size() < TrGELifeformStatePacket.MAX_LIFEFORM_IDS) metLifeformIds.add(selectedLifeformId);
    }

    @Override
    public void syncToPlayer(ServerPlayer entityAsPlayer) {
        var level = entityAsPlayer.serverLevel();
        var power = StandPower.get(entity);
        boolean allowUndead = LifeformBudgetConfig.get().allowsUndead();
        List<EntitySubtype<?>> kinds = rosterOpen ? visibleLifeforms(level).stream()
                .filter(kind -> kind.getId().toString().length() <= TrGELifeformStatePacket.MAX_LIFEFORM_ID_LENGTH)
                .limit(TrGELifeformStatePacket.MAX_LIFEFORM_IDS).toList() : List.of();
        List<String> roster = kinds.stream().map(kind -> kind.getId().toString()).toList();
        Set<String> eligible = Set.copyOf(roster);
        String selected = selectedLifeformIdForSync();
        if (rosterOpen && !eligible.contains(selected)) {
            selected = roster.isEmpty() ? "" : roster.getFirst();
        }
        else if (!allowUndead && GoldExperienceLifeforms.subtypeFromId(selected)
                .filter(kind -> kind.vanillaType.is(EntityTypeTags.UNDEAD)).isPresent()) {
            selected = "";
        }
        var selectedGene = selectedGene();
        if (selectedGene != null && !LifeformCopies.allowsUndeadGene(selectedGene)) {
            selectedGeneId = null;
        }
        PacketDistributor.sendToPlayer(entityAsPlayer,
                new TrGELifeformStatePacket(entity.getId(), selected, roster,
                        favorites().stream().filter(eligible::contains).toList(),
                        creative() ? List.of() : newUnseenLifeformIds.stream().filter(eligible::contains).toList(),
                        creative() ? RosterKind.CREATIVE : RosterKind.SURVIVAL,
                        kinds.stream().map(kind -> costOf(kind, level)).toList(), LifeformBudgets.of(power),
                        rosterOpen && power != null ? LifeformBudgets.held(power) : List.of(),
                        LifeformTier.of(power).createsHumanoids(), rosterOpen, selectedGeneId, allowUndead, selectedVariant(selected)));
        if (rosterOpen) syncGenes(entityAsPlayer, power);
    }

    private void syncGenes(ServerPlayer player, @Nullable StandPower power) {
        var profile = LifeformCopies.profile(power);
        List<TrGELifeformGenesPacket.GeneRow> rows = genes.values().stream().filter(LifeformCopies::allowsUndeadGene)
                .limit(TrGELifeformGenesPacket.MAX_ROWS).map(gene -> {
            var plan = power != null ? LifeformCopies.plan(power, gene).orElse(null) : null;
            return plan != null ? new TrGELifeformGenesPacket.GeneRow(gene, plan.points(), plan.ticks(), plan.humanoid(), plan.boss(), plan.weakening())
                    : new TrGELifeformGenesPacket.GeneRow(gene, 0, 0, false, false, new LifeformCopies.Weakening(1, 1, 1, false));
        }).toList();
        int hiddenCount = (int) genes.values().stream().filter(LifeformCopies::isGeneHiddenByUndeadSetting).count();
        PacketDistributor.sendToPlayer(player, new TrGELifeformGenesPacket(entity.getId(), LifeformCopies.enabled(power),
                profile.libraryCap(), selectedGeneId, rows, hiddenCount));
    }

    public void applySync(TrGELifeformStatePacket payload) {
        boolean creative = payload.rosterKind() == RosterKind.CREATIVE;
        setSelection(normalizeLifeformId(payload.selectedLifeformId()), payload.variant(), creative);
        selectedGeneId = payload.selectedGeneId();
        budgetFromSync = payload.budget();
        humanoidsFromSync = payload.createsHumanoids();
        lifeformAllowUndeadFromSync = payload.lifeformAllowUndead();
        heldFromSync = payload.held();
        if (!payload.rosterIncluded()) return;
        ++rosterRevision;
        Set<String> roster = creative ? creativeRosterFromSync : metLifeformIds;
        Set<String> favorites = creative ? creativeFavorites : favoriteLifeformIds;
        roster.clear();
        roster.addAll(payload.metLifeformIds());
        favorites.clear();
        favorites.addAll(payload.favoriteLifeformIds());
        if (!creative) setNewUnseenLifeformsFromSync(payload.newUnseenLifeformIds());
        costsFromSync.clear();
        for (int i = 0; i < payload.metLifeformIds().size(); i++) {
            costsFromSync.put(payload.metLifeformIds().get(i), payload.kindCosts().get(i));
        }
    }

    private static KindCost costOf(EntitySubtype<?> kind, ServerLevel level) {
        return new KindCost(LifeformPoints.of(kind, level), Humanoids.signal(kind, level).humanoid());
    }

    public boolean rosterOpen() { return rosterOpen; }

    public void openRoster(ServerPlayer player) {
        if (!rosterOpen) lastPointQuery = -1;
        rosterOpen = true;
        syncToPlayer(player);
    }

    public void closeRoster() { rosterOpen = false; }

    public List<LifeformGene> genes() { return List.copyOf(genes.values()); }
    public long visibleGeneCount() { return genes.values().stream().filter(LifeformCopies::allowsUndeadGene).count(); }
    @Nullable public UUID selectedGeneId() { return selectedGeneId; }
    @Nullable public LifeformGene selectedGene() { return selectedGeneId != null ? genes.get(selectedGeneId) : null; }
    @Nullable public LifeformGene gene(UUID id) { return genes.get(id); }
    public List<TrGELifeformGenesPacket.GeneRow> geneRowsFromSync() { return geneRowsFromSync; }
    public int geneCapFromSync() { return geneCapFromSync; }
    public int hiddenGeneCountFromSync() { return hiddenGeneCountFromSync; }
    public boolean genesEnabledFromSync() { return genesEnabledFromSync; }

    public void rememberGene(LifeformGene gene) {
        if (genes.putIfAbsent(gene.id(), gene) == null) syncStateToOwner();
    }

    public boolean selectGene(UUID id) {
        LifeformGene gene = genes.get(id);
        if (gene == null || !LifeformCopies.enabled(StandPower.get(entity)) || !LifeformCopies.allowsUndeadGene(gene)) return false;
        selectedGeneId = id;
        syncStateToOwner();
        return true;
    }

    public boolean forgetGene(UUID id) {
        if (genes.remove(id) == null) return false;
        if (id.equals(selectedGeneId)) selectedGeneId = null;
        syncStateToOwner();
        return true;
    }

    public void applyGeneSync(TrGELifeformGenesPacket payload) {
        selectedGeneId = payload.selectedGeneId();
        geneRowsFromSync = payload.genes();
        geneCapFromSync = payload.cap();
        hiddenGeneCountFromSync = payload.hiddenCount();
        genesEnabledFromSync = payload.enabled();
        genes.clear();
        for (var row : payload.genes()) genes.put(row.gene().id(), row.gene());
    }

    public boolean allowPointQuery(int requestId, long now) {
        if (!rosterOpen || requestId == lastPointQuery) return false;
        if (pointQueryWindow == Long.MIN_VALUE || now - pointQueryWindow >= 20) {
            pointQueryWindow = now;
            pointQueries = 0;
        }
        if (pointQueries >= 10) return false;
        ++pointQueries;
        lastPointQuery = requestId;
        return true;
    }

    public void applyPointDetail(TrGELifeformPointDetailPacket packet) { pointDetailFromSync = packet; }
    @Nullable public TrGELifeformPointDetailPacket pointDetailFromSync() { return pointDetailFromSync; }

    @Override
    public void syncToTracking(ServerPlayer trackingPlayer) {
    }

    @Override
    public void onPlayerClone(Player newPlayer, boolean wasDeath) {
        GoldExperienceLifeformState newState = GoldExperienceLifeformState.get(newPlayer);
        newState.selectedLifeformId = selectedLifeformId;
        newState.selectedVariant = selectedVariant;
        newState.creativeSelectedVariant = creativeSelectedVariant;
        newState.metLifeformIds.clear();
        newState.metLifeformIds.addAll(metLifeformIds);
        newState.favoriteLifeformIds.clear();
        newState.favoriteLifeformIds.addAll(favoriteLifeformIds);
        newState.newUnseenLifeformIds.clear();
        newState.newUnseenLifeformIds.addAll(newUnseenLifeformIds);
        newState.animalAgeCooldown = animalAgeCooldown;
        newState.creativeSelectedLifeformId = creativeSelectedLifeformId;
        newState.creativeFavorites.clear();
        newState.creativeFavorites.addAll(creativeFavorites);
        newState.genes.clear();
        newState.genes.putAll(genes);
        newState.selectedGeneId = selectedGeneId;
    }

    private void syncStateToOwner() {
        if (!entity.level().isClientSide() && entity instanceof ServerPlayer serverPlayer && serverPlayer.connection != null) {
            syncToPlayer(serverPlayer);
        }
    }

    private static ListTag stringList(Collection<String> strings) {
        ListTag list = new ListTag();
        strings.forEach(string -> list.add(StringTag.valueOf(string)));
        return list;
    }

    private static void readIds(ListTag tags, Set<String> ids) {
        for (int i = 0; i < tags.size() && ids.size() < TrGELifeformStatePacket.MAX_LIFEFORM_IDS; i++) {
            String id = normalizeLifeformId(tags.getString(i));
            if (id != null) ids.add(id);
        }
    }

    @Nullable
    private static String normalizeLifeformId(@Nullable String lifeformId) {
        if (lifeformId == null || lifeformId.isBlank() || lifeformId.length() > TrGELifeformStatePacket.MAX_LIFEFORM_ID_LENGTH) {
            return null;
        }
        return LEGACY_CHOICE_IDS.getOrDefault(lifeformId, lifeformId);
    }
}
