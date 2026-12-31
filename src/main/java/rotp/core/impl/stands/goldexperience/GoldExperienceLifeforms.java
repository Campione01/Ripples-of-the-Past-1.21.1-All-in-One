package rotp.core.impl.stands.goldexperience;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import rotp.core.JojoModConfig;
import rotp.core.api.creature.LifeformCaps;
import rotp.core.api.creature.LifeformBudgets;
import rotp.core.api.creature.LifeformPoints;
import rotp.core.api.creature.LifeformTier;
import rotp.core.api.creature.LifeformKindRule;
import rotp.core.api.creature.LifeformKindRules;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.entity.Humanoids;
import rotp.core.api.entity.LifeClassifier;
import rotp.core.api.entity.LifeClassifier.Verdict;
import rotp.core.core.JojoMod;
import rotp.core.customobjects.EntityStandVisibility;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformVariants.Selection;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.SummonedStand;
import rotp.core.powersystem.standpower.effect.UserStandEffects;
import rotp.core.subsystems.entity_playerwrapper.EntityAsPlayerWrapper;
import rotp.core.util.functions.AttributeUtil;
import rotp.core.util.mc.entitysubtype.EntitySubtype;
import rotp.core.util.mc.entitysubtype.EntityTypeToInstance;
import rotp.core.util.mc.entitysubtype.SubtypeResourceLocation;

import net.minecraft.ResourceLocationException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.npc.VillagerDataHolder;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.Level;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.common.IShearable;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.entity.PartEntity;

public final class GoldExperienceLifeforms {
    private static final String COCO_JUMBO_STAND_SUBTYPE = "stand";
    private static boolean extraSubtypesRegistered;

    private GoldExperienceLifeforms() {
    }

    public static void ensureExtraEntitySubtypesRegistered() {
        if (extraSubtypesRegistered) {
            return;
        }
        EntitySubtype.registerSubtype(
                ModEntityTypes.COCO_JUMBO_TURTLE.get(),
                COCO_JUMBO_STAND_SUBTYPE,
                GoldExperienceLifeforms::giveMrPresidentStand,
                GoldExperienceLifeforms::isCocoJumboStandSubtype);
        extraSubtypesRegistered = true;
    }

    public static List<EntitySubtype<?>> validLifeforms(Level level) {
        ensureExtraEntitySubtypesRegistered();
        return sortedLifeforms(EntitySubtype.values().filter(rosterFilter(level)));
    }

    static List<EntitySubtype<?>> sortedLifeforms(Stream<EntitySubtype<?>> values) {
        return sortedByStableKeys(values, subtype -> subtype.getDescription().getString(),
                subtype -> subtype.getId().toString());
    }

    static <T> List<T> sortedByStableKeys(Stream<T> values,
            Function<? super T, String> priorityKey,
            Function<? super T, String> tieBreaker) {
        return values
                .map(value -> new StableSortValue<>(
                        value, priorityKey.apply(value), tieBreaker.apply(value)))
                .sorted(Comparator.comparing(
                        (StableSortValue<T> value) -> value.priorityKey())
                        .thenComparing(StableSortValue::tieBreaker))
                .map(StableSortValue::value)
                .toList();
    }

    private record StableSortValue<T>(
            T value, String priorityKey, String tieBreaker) {}

    public static List<EntitySubtype<?>> knownValidLifeforms(Level level, Collection<String> knownIds) {
        if (knownIds.isEmpty()) {
            return List.of();
        }
        return sortedLifeforms(knownIds.stream().map(GoldExperienceLifeforms::subtypeFromId)
                .flatMap(Optional::stream).filter(rosterFilter(level)));
    }

    public static Optional<EntitySubtype<?>> subtypeFromId(@Nullable String id) {
        ensureExtraEntitySubtypesRegistered();
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        try {
            SubtypeResourceLocation key = new SubtypeResourceLocation(id);
            return Optional.<EntitySubtype<?>>ofNullable(EntitySubtype.getSubtype(key))
                    .filter(subtype -> subtype.getId().equals(key));
        }
        catch (ResourceLocationException e) {
            return Optional.empty();
        }
    }

    public static boolean isKnownSubtypeId(@Nullable String id) {
        return subtypeFromId(id).isPresent();
    }

    public static boolean isValidLifeformId(@Nullable String id, Level level) {
        return subtypeFromId(id).filter(subtype -> isValidLifeform(subtype, level)).isPresent();
    }

    public static boolean isValidLifeform(EntitySubtype<?> entitySubtype, Level level) {
        return level instanceof ServerLevel serverLevel && admission(entitySubtype, serverLevel).allowed();
    }

    static boolean isDiscoverableLifeform(EntitySubtype<?> kind, Level level) {
        return level instanceof ServerLevel serverLevel && admission(kind, serverLevel,
                JojoModConfig.getCommonConfigInstance(false).goldExperienceLifeformExceptions.get(), true).allowed();
    }

    public static Component capText(LifeformCaps.Excess excess) {
        return excess.cap() == LifeformCaps.Cap.HUMANOID ? Component.translatable("jojo_ripples.lifeform.humanoid")
                : Component.translatable("jojo_ripples.lifeform.points_lock", (int) excess.value(), (int) excess.limit());
    }

    public static ConditionCheck creatable(EntitySubtype<?> kind, ServerLevel level, @Nullable StandPower power) {
        Admission admission = admission(kind, level);
        if (!admission.allowed()) {
            return ConditionCheck.createNegative(admission == Admission.BORN_WITH_ABILITY ? "ge_lifeform_born_with_ability" : "ge_lifeform_spawn");
        }
        if (admission == Admission.HUMANOID && !LifeformTier.of(power).createsHumanoids()) {
            return humanoidRefusal(kind.getDescription());
        }
        LifeformBudgets.Refusal refusal = LifeformBudgets.refusal(LifeformBudgets.of(power), LifeformPoints.of(kind, level));
        return refusal != null ? ConditionCheck.createNegative(refusal.message(kind.getDescription())) : ConditionCheck.POSITIVE;
    }

    public static ConditionCheck humanoidRefusal(Component name) {
        return ConditionCheck.createNegative(LifeformBudgets.humanoidMessage(name));
    }

    private static Predicate<EntitySubtype<?>> rosterFilter(Level level) {
        return level instanceof ServerLevel serverLevel ? kind -> admission(kind, serverLevel).allowed() : kind -> false;
    }

    public enum Admission {
        LIFE, HUMANOID, PLAYER, STAND, UNDEAD, BOSS, BORN_WITH_ABILITY, KIND_RULE, CANNOT_SPAWN, EXCLUDED, CONSTRUCT, NOT_LIVING;

        public boolean allowed() {
            return this == LIFE || this == HUMANOID;
        }
    }

    public enum InnateAbility { NONE, B1, B2, B3, B4 }

    public static Admission admission(EntitySubtype<?> kind, ServerLevel level) {
        return admission(kind, level, JojoModConfig.getCommonConfigInstance(false).goldExperienceLifeformExceptions.get(),
                LifeformBudgetConfig.get().allowsUndead());
    }

    private static Admission admission(EntitySubtype<?> kind, ServerLevel level, List<? extends String> exceptions,
            boolean allowUndead) {
        EntityType<?> type = kind.vanillaType;
        LifeClassifier.Signs signs = LifeClassifier.signs(type, level);
        Verdict verdict = signs.verdict();
        if (verdict == Verdict.PLAYER) return Admission.PLAYER;
        Entity probe = EntityTypeToInstance.getEntityInstance(kind, level);
        if (verdict == Verdict.STAND || isStandBodyOrPart(probe)) return Admission.STAND;
        boolean boss = BossLikeEntities.is(type);
        if (type.is(EntityTypeTags.UNDEAD) && (boss || !allowUndead)) return Admission.UNDEAD;
        if (boss) return Admission.BOSS;
        if (innateAbility(kind, level, probe) != InnateAbility.NONE) return Admission.BORN_WITH_ABILITY;
        LifeformKindRule rule = LifeformKindRules.ruleFor(type);
        if (signs.decisiveRow().equals("SCARY_PENDING") || rule != null && !rule.listable(kind)) return Admission.KIND_RULE;
        if (verdict == Verdict.NOT_LIVING) return Admission.NOT_LIVING;
        if (!(probe instanceof Mob) || !type.canSummon()) return Admission.CANNOT_SPAWN;
        ResourceLocation id = EntityType.getKey(type);
        if (exceptions.contains("-" + id)) return Admission.EXCLUDED;
        if (verdict == Verdict.CONSTRUCT && !exceptions.contains("+" + id)) return Admission.CONSTRUCT;
        return Humanoids.signal(kind, level).humanoid() ? Admission.HUMANOID : Admission.LIFE;
    }

    public static InnateAbility innateAbility(EntitySubtype<?> kind, ServerLevel level) {
        return innateAbility(kind, level, EntityTypeToInstance.getEntityInstance(kind, level));
    }

    private static InnateAbility innateAbility(EntitySubtype<?> kind, ServerLevel level, @Nullable Entity probe) {
        if (probe instanceof LivingEntity living && hasPower(living)) return InnateAbility.B1;
        if (probe instanceof EntityAsPlayerWrapper) return InnateAbility.B2;
        LifeformKindRule rule = LifeformKindRules.ruleFor(kind.vanillaType);
        if (rule != null && rule.bornWithAbility()) return InnateAbility.B3;
        return BornWithAbilityKinds.contains(kind, level) ? InnateAbility.B4 : InnateAbility.NONE;
    }

    public record ExceptionChoice(ResourceLocation id, Component name, Admission admission, boolean allowInclude, boolean allowExclude) {}

    public static List<ExceptionChoice> exceptionChoices(ServerLevel level) {
        boolean allowUndead = LifeformBudgetConfig.get().allowsUndead();
        return BuiltInRegistries.ENTITY_TYPE.stream()
                .filter(type -> EntityTypeToInstance.getEntityInstance(EntitySubtype.base(type), level) instanceof Mob)
                .sorted(Comparator.comparing((EntityType<?> type) -> !EntityType.getKey(type).getNamespace().equals("minecraft"))
                        .thenComparing(type -> EntityType.getKey(type).getNamespace())
                        .thenComparing(type -> type.getDescription().getString())
                        .thenComparing(EntityType::getKey))
                .limit(1024)
                .map(type -> {
                    Admission admission = admission(EntitySubtype.base(type), level, List.of(), allowUndead);
                    return new ExceptionChoice(EntityType.getKey(type), type.getDescription(), admission,
                            admission == Admission.CONSTRUCT, admission.allowed());
                }).toList();
    }

    static boolean isStandBodyOrPart(@Nullable Entity entity) {
        return entity instanceof SummonedStand || entity instanceof PartEntity<?> || entity instanceof EntityStandVisibility;
    }

    private static boolean hasPower(LivingEntity entity) {
        return Stream.of(PowerClass.values()).anyMatch(powerClass -> powerClass.getOptional(entity).filter(power -> power.hasPower()).isPresent());
    }

    private static boolean isCocoJumboStandSubtype(Entity entity) {
        if (!(entity instanceof LivingEntity livingEntity) || entity.getType() != ModEntityTypes.COCO_JUMBO_TURTLE.get()) {
            return false;
        }
        StandPower standPower = StandPower.get(livingEntity);
        return standPower != null && standPower.hasPower() && standPower.getPowerType() == ModStands.MR_PRESIDENT.get();
    }

    private static void giveMrPresidentStand(LivingEntity entity) {
        StandPower standPower = PowerClass.STAND.attachGet(entity);
        if (!standPower.hasPower()) {
            entity.getPersistentData().putBoolean(GECreatedLifeformEffect.BORN_WITH_STAND_TAG, true);
            standPower.setStand(ModStands.MR_PRESIDENT.get());
        }
    }

    @Nullable
    public static Entity createEntity(EntitySubtype<?> type, Level level, LivingEntity user) {
        return createEntity(type, level, user, Selection.DEFAULT);
    }

    @Nullable
    static Entity createEntity(EntitySubtype<?> type, Level level, LivingEntity user, Selection variant) {
        if (!(level instanceof ServerLevel server) || !creatable(type, server, StandPower.get(user)).isPositive()) {
            return null;
        }
        return createMob(type, server, user, false, variant);
    }

    @Nullable
    static Mob createCopyBody(EntitySubtype<?> type, ServerLevel level, LivingEntity user) {
        return createMob(type, level, user, true, Selection.DEFAULT);
    }

    @Nullable
    private static Mob createMob(EntitySubtype<?> type, ServerLevel level, LivingEntity user, boolean copy, Selection variant) {
        Entity lifeFormCreated;
        try {
            lifeFormCreated = type.create(level);
        }
        catch (RuntimeException e) {
            JojoMod.getLogger().warn(
                    "Failed to create Gold Experience lifeform subtype {} for {}. Skipping this lifeform.",
                    type.getId(), user, e);
            return null;
        }
        if (!(lifeFormCreated instanceof Mob mob) || isStandBodyOrPart(mob)) {
            return null;
        }
        if (!copy && hasPower(mob)) {
            mob.discard();
            return null;
        }

        CompoundTag nbt = new CompoundTag();
        nbt.putString("DeathLootTable", "empty");
        if (!level.dimensionType().piglinSafe()) {
            nbt.putBoolean("IsImmuneToZombification", true);
        }
        lifeFormCreated.load(nbt);

        mob.finalizeSpawn(level, level.getCurrentDifficultyAt(user.blockPosition()), MobSpawnType.COMMAND, null);
        if (!copy && hasPower(mob)) {
            BornWithAbilityKinds.remember(type, level);
            mob.discard();
            return null;
        }
        if (mob instanceof VillagerDataHolder villager) {
            villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.NONE).setLevel(1));
            if (mob instanceof Merchant merchant) {
                merchant.overrideXp(0);
                merchant.overrideOffers(new MerchantOffers());
            }
        }
        mob.setPersistenceRequired();
        for (EquipmentSlot slot : EquipmentSlot.values()) mob.setItemSlot(slot, ItemStack.EMPTY);

        if (!copy) {
            // Spawn randomizes appearances. Apply the validated choice before charging the age cooldown.
            if (!GoldExperienceLifeformVariants.apply(mob, variant)) {
                mob.discard();
                return null;
            }
            if (mob instanceof AgeableMob ageable) {
                int ageCooldown = GoldExperienceLifeformState.get(user).addAnimalAgeCooldown(3000);
                if (!variant.baby()) ageable.setAge(Math.max(ageCooldown - 3000, 0));
                if (mob instanceof AbstractHorse horse) {
                    horse.setTemper(0);
                }
            }
            else if (mob instanceof Slime slime) {
                slime.setSize(0, true);
            }
        }

        return mob;
    }

    public static Component displayName(@Nullable String lifeformId) {
        return subtypeFromId(lifeformId).map(EntitySubtype::getDescription).orElseGet(() -> Component.empty());
    }

    /**
     * Whether a press of Choose or Revert, run on this client, is this client's own. The server replays every press to
     * the clients watching its user (TrAbilityUsePacket), where the user is a remote player: those must open nothing.
     */
    public static boolean pressedOnThisClient(LivingEntity user) {
        return user instanceof Player player && player.isLocalPlayer();
    }

    public static float getVolume(Entity entity) {
        float width = entity.getBbWidth();
        float height = entity.getBbHeight();
        return width * width * height;
    }

    public static double getAttackStrength(Entity entity) {
        return entity instanceof LivingEntity living
                ? AttributeUtil.getValueOrDefault(living, Attributes.ATTACK_DAMAGE, 0.0D)
                : 0.0D;
    }

    // 1.16 ShearsItemMixin: shears that would shear a GE lifeform are refused instead (the shearer takes 1 damage)
    public static boolean refusesShearing(Player player, ItemStack stack, Entity target) {
        return target instanceof LivingEntity living && target instanceof IShearable shearable
                && (stack.getItem() instanceof ShearsItem || stack.canPerformAction(ItemAbilities.SHEARS_HARVEST))
                && UserStandEffects.isTargetedBy(living, ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get())
                && shearable.isShearable(player, stack, target.level(), target.blockPosition());
    }

    public static boolean isNativeLifeform(Entity targetEntity, Level level, LivingEntity user) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return false;
        }
        EntityType<?> entityType = targetEntity.getType();
        MobCategory category = entityType.getCategory();
        if (category == MobCategory.MISC) {
            return false;
        }

        BlockPos pos = user.blockPosition();
        boolean waterPlacement = SpawnPlacements.getPlacementType(entityType) == SpawnPlacementTypes.IN_WATER;
        if (waterPlacement != serverLevel.getFluidState(pos).is(FluidTags.WATER)) {
            return false;
        }

        boolean listedInBiome = serverLevel.getBiome(pos).value().getMobSettings().getMobs(category).unwrap().stream()
                .anyMatch(spawnerData -> spawnerData.type == entityType);
        if (!listedInBiome) {
            return false;
        }

        return !SpawnPlacements.hasPlacement(entityType)
                || checkNativeSpawnRules(entityType, serverLevel, pos);
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private static boolean checkNativeSpawnRules(EntityType<?> entityType, ServerLevel serverLevel, BlockPos pos) {
        return SpawnPlacements.checkSpawnRules((EntityType) entityType, serverLevel, MobSpawnType.SPAWNER,
                pos, RandomSource.create(0L));
    }

}
