package rotp.core.impl.stands.goldexperience;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.stand.StandProofItems;
import rotp.core.api.stand.StandUserSize;
import rotp.core.api.creature.BirthOrder;
import rotp.core.api.creature.LifeformBudget;
import rotp.core.api.creature.LifeformBudgets;
import rotp.core.api.creature.LifeformCopies;
import rotp.core.api.creature.LifeformGene;
import rotp.core.api.creature.LifeformPoints;
import rotp.core.api.creature.LifeformSourceConversions;
import rotp.core.api.creature.LifeformTier;
import rotp.core.api.history.AreaHistory;
import rotp.core.api.history.WorldCopies;
import rotp.core.client.ClientProxy;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformVariants.Selection;
import rotp.core.client.input.ClientsideAim;
import rotp.core.customobjects.entity_projectile.KnifeEntity;
import rotp.core.customobjects.RoadRollerEntity;
import rotp.core.core.JojoMod;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModItems;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.init.power.ModStands;
import rotp.core.mrpresident.CocoJumboTurtleEntity;
import rotp.core.mrpresident.MrPresidentRoomStateOwner;
import rotp.core.modcompat.ModInteractionUtil;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.history.copy.BlockCopies;
import rotp.core.subsystems.history.items.ItemWatcher;
import rotp.core.subsystems.itemtracking.ItemTracker;
import rotp.core.subsystems.itemtracking.ItemTracking;
import rotp.core.subsystems.itemtracking.KnownItemState;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.ActionTargetRange;
import rotp.core.subsystems.target.StandPrecisionRay;
import rotp.core.util.functions.JojoModUtil;
import rotp.core.util.mc.entitysubtype.EntitySubtype;
import rotp.core.impl.powers.hamon.HamonUtil;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;

import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SnowyDirtBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;

public class GoldExperienceCreateLifeformAbility extends GoldExperienceChosenLifeformAbility {
    private static final int MAX_LIFEFORM_ID_LENGTH = 256;
    private static final float STAMINA_COST_TICK = 0.2F;
    private static final double SOURCE_ENTITY_TARGET_RANGE = 8.0D;
    private static final double SOURCE_BLOCK_TARGET_RANGE = 10.0D;
    private static final ResourceLocation ENCH_TABLE_ID = ResourceLocation.fromNamespaceAndPath("minecraft", "enchanting_table");
    static final String CREATE_LIFEFORM_ABILITY_NAME = "create_lifeform";
    /** Items it never gives life to, whatever they are made of: the Saint's Corpse parts of the D4C add-on. */
    public static final TagKey<Item> NEVER_GIVEN_LIFE = TagKey.create(Registries.ITEM, JojoMod.resLoc("never_given_life"));

    public GoldExperienceCreateLifeformAbility(AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId);
        partsRequired(StandPart.ARMS);
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        LivingEntity user = context.getUser();
        StandPower standPower = user != null ? StandPower.get(user) : null;
        if (user == null || standPower == null) {
            return ConditionCheck.NEGATIVE;
        }
        Level level = user.level();
        Map<Item, EntityType<?>> conversions = LifeformSourceConversions.forStand(standPower);
        ItemTracker markedItem = GoldExperienceMarkItemAbility.getTargetedMarkedItem(standPower, user);
        boolean marked = isValidMarkedItem(markedItem);
        ActionTarget aimTarget = marked ? ActionTarget.EMPTY : findLifeformTarget(level, user, standPower);
        boolean aimedEntity = aimTarget.getType() == ActionTarget.TargetType.ENTITY;
        boolean aimedBlock = aimTarget.getType() == ActionTarget.TargetType.BLOCK;
        ItemStack material = marked ? markedItem.getItem()
                : aimedEntity && aimTarget.getMainEntity() instanceof ItemEntity item ? item.getItem() : user.getOffhandItem();
        boolean convertsBoss = !material.isEmpty() && canGiveLifeTo(material) && conversions.containsKey(material.getItem());
        var state = GoldExperienceLifeformState.get(user);
        ConditionCheck choice;
        if (state.selectedGeneId() != null) {
            choice = copyCondition(user, standPower, state.selectedGene());
            if (choice.isPositive() && !marked && !aimedEntity && material.isEmpty()) {
                choice = ConditionCheck.createNegative("ge_gene_item_only");
            }
        }
        else if (!marked && !aimedEntity && !aimedBlock && material.isEmpty()) {
            if (!hasSelectedLifeform(user)) return ConditionCheck.createNegative("choose_lifeform");
            return ConditionCheck.createNegative(JojoModUtil.breakingBlocksEnabled(level, user)
                    ? "ge_lifeform_material" : "ge_lifeform_material_only_item");
        }
        else {
            choice = convertsBoss ? bossCondition(user, standPower) : creationCondition(user, null);
        }
        if (!choice.isPositive()) {
            return choice;
        }

        if (marked || aimedEntity) {
            return sourceConditions(context);
        }

        // 1.16 checkSpecificConditions: without a targeted entity, the off-hand item or the targeted block must fit
        ItemStack offHandItem = user.getOffhandItem();
        boolean hasAnItem = !offHandItem.isEmpty();
        boolean itemFits = hasAnItem && canGiveLifeTo(offHandItem);
        boolean blockFits = aimedBlock && isUsableBlockSource(level, user, aimTarget.getBlockPos(),
                level.getBlockState(aimTarget.getBlockPos()));
        if (!itemFits && !blockFits) {
            return ConditionCheck.createNegative(hasAnItem ? "ge_lifeform_material_item" : "ge_lifeform_material_block");
        }
        return sourceConditions(context);
    }

    private ConditionCheck sourceConditions(Power<?> context) {
        return super.checkSpecificConditions(context);
    }

    @Override
    public void writeExtraInput(FriendlyByteBuf serverboundBuf, LivingEntity user, boolean isClientPlayer) {
        var state = GoldExperienceLifeformState.get(user);
        String selectedLifeformId = state.selectedOrFirstMetId(user.level());
        serverboundBuf.writeBoolean(selectedLifeformId != null);
        if (selectedLifeformId != null) {
            serverboundBuf.writeUtf(selectedLifeformId, MAX_LIFEFORM_ID_LENGTH);
        }

        StandPower standPower = StandPower.get(user);
        ItemTracker markedItem = standPower != null ? GoldExperienceMarkItemAbility.getTargetedMarkedItem(standPower, user) : null;
        serverboundBuf.writeBoolean(markedItem != null);
        if (markedItem != null) {
            serverboundBuf.writeUUID(markedItem.trackerId);
        }
        Selection.STREAM_CODEC.encode(serverboundBuf, state.selectedVariant(selectedLifeformId));
    }

    @Override
    public void onClick(Level level, LivingEntity user, FriendlyByteBuf extraClientInput) {
        if (level.isClientSide() || !(level instanceof ServerLevel serverLevel)) {
            return;
        }

        StandPower standPower = StandPower.get(user);
        if (standPower == null) {
            return;
        }

        LifeformInput input = readLifeformInput(extraClientInput, user);
        if (input == null) {
            ConditionCheck.sendActionFailedMessage(this, ConditionCheck.createNegative("ge_lifeform_spawn"), user);
            return;
        }
        GoldExperienceLifeformState state = GoldExperienceLifeformState.get(user);
        LifeformGene gene = state.selectedGene();
        String selectedLifeformInput = input.selectedLifeformId();
        UUID markedItemTrackerInput = input.markedItemTrackerId();

        LivingEntity performer = getControlledEntity(user, standPower);
        // 1.16 perform: the marked item, the targeted entity, the off-hand item, then the targeted block
        LifeformSource source = markedItemSource(serverLevel, standPower, user, markedItemTrackerInput);
        if (source == null) {
            ActionTarget target = findLifeformTarget(level, user, standPower);
            if (target.getType() == ActionTarget.TargetType.ENTITY) {
                source = targetedSource(level, user, target);
            }
            if (source == null) {
                source = offhandSource(level, user);
            }
            if (source == null && target.getType() == ActionTarget.TargetType.BLOCK) {
                source = targetedSource(level, user, target);
            }
        }
        if (source == null) {
            return;
        }

        EntityType<?> sourceResult = LifeformSourceConversions.forStand(standPower).get(source.conversionItem().getItem());
        Entity createdEntity;
        LifeformCopies.Plan copy = null;
        ItemStack geneMaterial = ItemStack.EMPTY;
        int points;
        String kindId;
        if (gene != null) {
            geneMaterial = source.geneMaterial(user);
            if (geneMaterial.isEmpty() || !canGiveLifeTo(geneMaterial)) {
                ConditionCheck.sendActionFailedMessage(this, ConditionCheck.createNegative("ge_gene_item_only"), user);
                return;
            }
            copy = LifeformCopies.plan(standPower, gene).orElse(null);
            ConditionCheck condition = copy == null ? ConditionCheck.createNegative("ge_gene_target")
                    : LifeformCopies.creationCondition(standPower, copy);
            if (!condition.isPositive()) {
                ConditionCheck.sendActionFailedMessage(this, condition, user);
                return;
            }
            Mob body = GoldExperienceLifeforms.createCopyBody(copy.kind(), serverLevel, user);
            if (body == null || !LifeformCopies.apply(body, copy)) {
                if (body != null) body.discard();
                ConditionCheck.sendActionFailedMessage(this, ConditionCheck.createNegative("ge_lifeform_spawn"), user);
                return;
            }
            body.getPersistentData().putLong(GECreatedLifeformEffect.BORN_TAG, level.getGameTime());
            createdEntity = body;
            kindId = copy.kind().getId().toString();
            points = copy.points();
            sourceResult = null;
        }
        else if (sourceResult != null) {
            ConditionCheck budget = bossCondition(user, standPower);
            if (!budget.isPositive()) {
                ConditionCheck.sendActionFailedMessage(this, budget, user);
                return;
            }
            Entity converted = sourceResult.create(level);
            createdEntity = converted instanceof Mob ? converted : null;
            kindId = EntityType.getKey(sourceResult).toString();
            points = LifeformTier.of(standPower).pointCap();
        }
        else {
            Optional<EntitySubtype<?>> selectedLifeform = selectedLifeformSubtype(level, user, selectedLifeformInput);
            if (selectedLifeform.isEmpty()) {
                ConditionCheck.sendActionFailedMessage(this, ConditionCheck.createNegative("choose_lifeform"), user);
                return;
            }
            EntitySubtype<?> kind = selectedLifeform.get();
            ConditionCheck condition = GoldExperienceLifeforms.creatable(kind, serverLevel, standPower);
            if (!condition.isPositive()) {
                ConditionCheck.sendActionFailedMessage(this, condition, user);
                return;
            }
            createdEntity = createLifeformEntity(level, user, kind);
            if (createdEntity == null && GoldExperienceLifeforms.innateAbility(kind, serverLevel) == GoldExperienceLifeforms.InnateAbility.B4) {
                ConditionCheck.sendActionFailedMessage(this, ConditionCheck.createNegative("ge_lifeform_born_with_ability"), user);
                return;
            }
            kindId = kind.getId().toString();
            points = LifeformPoints.of(kind, serverLevel);
        }
        if (createdEntity == null) {
            ConditionCheck.sendActionFailedMessage(this, ConditionCheck.createNegative("ge_lifeform_spawn"), user);
            return;
        }
        if (!source.canStillConsume(level, user)) {
            return;
        }

        GETransformationEntity transformation = ModEntityTypes.GE_LIFEFORM_TRANSFORMATION.get().create(level);
        if (transformation == null) {
            return;
        }

        int ticks = getTicksToCreate(user, standPower, createdEntity);
        if (sourceResult != null || copy != null && copy.boss()) {
            ticks = LifeformSourceConversions.capFormationTicks(standPower, ticks);
        }
        if (copy == null) source.applyCustomName(createdEntity);
        LifeformFollowTarget followTarget = chooseFollowTarget(source, level, createdEntity, user, standPower);

        placeTransformationEntity(transformation, createdEntity, source, performer, user);
        transformation.withTransformationTarget(createdEntity).withDuration(ticks);
        List<BirthOrder> birthOrders = GoldExperienceBirthOrders.presetOf(user);
        int dormantTicks = GoldExperienceBirthOrders.delayTicks(birthOrders, standPower);
        transformation.withDormantTicks(dormantTicks);
        if (copy != null) {
            transformation.withSourceItem(geneMaterial, true);
            transformation.getPersistentData().putBoolean(GECreatedLifeformEffect.GENE_COPY_TAG, true);
            if (source.stuckProjectileHolder() != null) transformation.withHost(source.stuckProjectileHolder(), user);
        }
        else if (source.sourceBlock == null) source.applyToTransformation(transformation, user);
        applyFollowTarget(transformation, followTarget, user);
        BlockEntity block = source.sourceBlockPos != null && source.sourceBlock.hasBlockEntity()
                ? level.getBlockEntity(source.sourceBlockPos) : null;
        if (!(copy != null ? source.consumeGene(serverLevel, user, geneMaterial) : source.consume(level, user))) {
            createdEntity.discard();
            return;
        }
        if (source.sourceBlock != null) {
            // onRemove may have emptied some or all slots. Keep only what went with the block.
            if (block != null && !shouldIgnoreBlockEntityNbt(block)) {
                source = blockSource(source.sourceBlockPos, source.sourceBlock, block.saveWithFullMetadata(level.registryAccess()));
            }
            source.applyToTransformation(transformation, user);
        }

        if (!standPower.isUserCreative()) {
            int cooldown = Math.max(ticks / 2, 1);
            transformation.actionCooldown = cooldown;
            standPower.setAbilityCooldown(CREATE_LIFEFORM_ABILITY_NAME, cooldown, cooldown);
        }
        if (!level.addFreshEntity(transformation)) {
            if (copy != null) level.addFreshEntity(new ItemEntity(level, transformation.getX(), transformation.getY(), transformation.getZ(), geneMaterial));
            createdEntity.discard();
            return;
        }
        source.givenLife(serverLevel, user, geneMaterial);
        if (source.takenEntity() != null) {
            AreaHistory.turnedInto(source.takenEntity(), transformation);
        }
        sayShout(user, ModSoundEvents.GIORNO_NEW_LIFE);

        GECreatedLifeformEffect createdLifeform = ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get().create(level);
        createdLifeform.setLifeformPoints(kindId, points);
        if (copy != null) {
            createdLifeform.setSourceItem(geneMaterial, true);
            createdLifeform.setGeneCopy(gene.id(), level.getGameTime() + ticks + dormantTicks + copy.ticks(),
                    copy.weakening().weakened(), copy.boss() ? null : gene.standId(), copy.weakening().weakened() ? 0 : gene.standResolveLevel());
        }
        else source.applyToEffect(createdLifeform);
        createdLifeform.setFollowTarget(transformation.getFollowTarget(), transformation.getFollowTargetMode());
        createdLifeform.setBirthOrders(birthOrders);
        createdLifeform.withTarget(transformation);
        standPower.userStandEffects.addEffect(createdLifeform);
        GoldExperienceLifeformState.onBudgetMayHaveChanged(user);
        enterMrPresidentRoomOnCreation(serverLevel, user, standPower, transformation, createdEntity, source);
        if (source.markedItemTracker() != null) {
            standPower.userStandEffects.getEffectsOfType(ModStandAbilities.EFFECT_GE_ITEM_MARK.get())
                    .toList()
                    .forEach(standPower.userStandEffects::removeEffect);
        }
    }

    @Nullable
    private static LifeformInput readLifeformInput(@Nullable FriendlyByteBuf extraClientInput, LivingEntity user) {
        if (extraClientInput == null || extraClientInput.readableBytes() <= 0) {
            return LifeformInput.EMPTY;
        }
        try {
            String selectedLifeformId = extraClientInput.readBoolean()
                    ? extraClientInput.readUtf(MAX_LIFEFORM_ID_LENGTH)
                    : null;
            UUID markedItemTrackerId = extraClientInput.readBoolean() ? extraClientInput.readUUID() : null;
            // Consume the existing Create format, but only the picker changes the saved form.
            if (extraClientInput.isReadable()) Selection.STREAM_CODEC.decode(extraClientInput);
            return new LifeformInput(selectedLifeformId, markedItemTrackerId);
        }
        catch (RuntimeException e) {
            JojoMod.getLogger().warn("Ignoring malformed Gold Experience create lifeform input from {}.",
                    user.getName().getString(), e);
            return null;
        }
    }

    private static record LifeformInput(@Nullable String selectedLifeformId, @Nullable UUID markedItemTrackerId) {
        private static final LifeformInput EMPTY = new LifeformInput(null, null);
    }

    public static boolean canGiveLifeTo(ItemStack item) {
        return !StandProofItems.isProtected(item)
                && (!(item.getItem() instanceof BucketItem bucket) || !StandProofItems.isProtected(new ItemStack(bucket.content.getBucket())))
                && !item.is(NEVER_GIVEN_LIFE)
                && (!isItemLivingMatter(item) || isFishBucketItem(item.getItem()));
    }

    /**
     * Whether an item may be used up to plug a wound: unlike a lifeform's material it never comes back, so nothing that
     * wears out and nothing that does not stack is taken. The fish buckets are, as in 1.16: their fish goes free.
     */
    public static boolean canPlugWoundWith(ItemStack item) {
        return canGiveLifeTo(item)
                && (isFishBucketItem(item.getItem()) || !item.isDamageableItem() && item.getMaxStackSize() > 1);
    }

    /** @deprecated Use {@link LifeformBudgets#refusal(StandPower, int)} with the selected lifeform's point cost. */
    @Deprecated
    public static boolean canCreateMoreLifeforms(@Nullable StandPower standPower) {
        return standPower != null && LifeformBudgets.refusal(standPower, 1) == null;
    }

    /** Compatibility display accessor for the existing lifeform roster. */
    @Deprecated
    public static int maxCounted(@Nullable StandPower standPower) {
        return LifeformTier.of(standPower).pointCap();
    }

    private static ConditionCheck bossCondition(LivingEntity user, StandPower power) {
        LifeformBudget budget = user.level().isClientSide() ? GoldExperienceLifeformState.get(user).budgetFromSync()
                : LifeformBudgets.of(power);
        return budget.used() == 0 ? ConditionCheck.POSITIVE : ConditionCheck.createNegative("ge_points_boss_empty");
    }

    private static ConditionCheck copyCondition(LivingEntity user, StandPower power, @Nullable LifeformGene gene) {
        String unavailable = LifeformCopies.availabilityRefusal(power);
        if (unavailable != null) return ConditionCheck.createNegative(unavailable);
        if (user.level().isClientSide()) return ConditionCheck.POSITIVE;
        return gene != null ? LifeformCopies.plan(power, gene).map(plan -> LifeformCopies.creationCondition(power, plan))
                .orElseGet(() -> ConditionCheck.createNegative("ge_gene_target")) : ConditionCheck.createNegative("ge_gene_target");
    }

    public static ConditionCheck creationCondition(LivingEntity user, @Nullable String requestedLifeformId) {
        Level level = user.level();
        var selected = selectedLifeformSubtype(level, user, requestedLifeformId);
        if (selected.isEmpty()) return ConditionCheck.createNegative("choose_lifeform");
        var kind = selected.get();
        if (level instanceof ServerLevel serverLevel) return GoldExperienceLifeforms.creatable(kind, serverLevel, StandPower.get(user));
        var state = GoldExperienceLifeformState.get(user);
        var cost = state.kindCost(kind.getId().toString());
        if (cost == null) return ConditionCheck.POSITIVE;
        if (cost.humanoid() && !state.createsHumanoidsFromSync()) return GoldExperienceLifeforms.humanoidRefusal(kind.getDescription());
        var refusal = LifeformBudgets.refusal(state.budgetFromSync(), cost.points());
        return refusal == null ? ConditionCheck.POSITIVE : ConditionCheck.createNegative(refusal.message(kind.getDescription()));
    }

    public static boolean hasSelectedLifeform(LivingEntity user) {
        return GoldExperienceLifeformState.get(user).selectedLifeformSubtype(user.level()).isPresent();
    }

    @Nullable
    public static Entity createSelectedLifeformEntity(Level level, LivingEntity user) {
        return createLifeformEntity(level, user, (String) null);
    }

    @Nullable
    static Entity createLifeformEntity(Level level, LivingEntity user, @Nullable String requestedLifeformId) {
        return selectedLifeformSubtype(level, user, requestedLifeformId)
                .map(subtype -> createLifeformEntity(level, user, subtype))
                .orElse(null);
    }

    static Optional<EntitySubtype<?>> selectedLifeformSubtype(Level level, LivingEntity user, @Nullable String requestedLifeformId) {
        GoldExperienceLifeformState state = GoldExperienceLifeformState.get(user);
        return requestedLifeformId == null ? state.selectedLifeformSubtype(level)
                : state.eligibleMetSubtype(requestedLifeformId, level);
    }

    @Nullable
    private static Entity createLifeformEntity(Level level, LivingEntity user, EntitySubtype<?> subtype) {
        var state = GoldExperienceLifeformState.get(user);
        return GoldExperienceLifeforms.createEntity(subtype, level, user, state.selectedVariant(subtype.getId().toString()));
    }

    private static boolean isItemLivingMatter(ItemStack itemStack) {
        return HamonUtil.isItemLivingMatter(itemStack);
    }

    private static boolean isFishBucketItem(Item item) {
        return item == Items.COD_BUCKET
                || item == Items.SALMON_BUCKET
                || item == Items.TROPICAL_FISH_BUCKET
                || item == Items.PUFFERFISH_BUCKET;
    }

    private static boolean isBlockLiving(BlockState blockState) {
        Block block = blockState.getBlock();
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
        String blockName = id.getPath();
        if (blockName.contains("dead")) {
            return false;
        }

        return blockState.is(BlockTags.LOGS)
                || block instanceof BushBlock
                || block instanceof CactusBlock
                || block instanceof LeavesBlock
                || block instanceof SnowyDirtBlock
                || blockName.contains("mossy")
                || blockName.contains("coral")
                || blockName.contains("bamboo");
    }

    @Nullable
    private static LifeformSource targetedSource(Level level, LivingEntity user, ActionTarget target) {
        return switch (target.getType()) {
            case ENTITY -> {
                Entity entity = target.getMainEntity();
                if (entity instanceof ItemEntity itemEntity && isDroppedItemSource(itemEntity)) {
                    // 1.16 mobFromEntity: the item entity itself, with its whole stack, is the source
                    yield new LifeformSource(SourceType.ITEM_ENTITY, ItemStack.EMPTY, null, null,
                            saveSourceEntity(itemEntity), itemEntity.getItem().copy(),
                            null, itemEntity, null, null, itemEntityThrowerFollowTarget(itemEntity), null);
                }
                if (isConvertibleEntitySource(entity)) {
                    yield new LifeformSource(SourceType.ENTITY, ItemStack.EMPTY, null, null,
                            saveSourceEntity(entity), sourceEntityItemView(entity), null, null, entity, null, null, null);
                }
                yield null;
            }
            case BLOCK -> {
                BlockPos blockPos = target.getBlockPos();
                BlockState blockState = level.getBlockState(blockPos);
                if (isUsableBlockSource(level, user, blockPos, blockState)) {
                    yield blockSource(blockPos, blockState, null);
                }
                yield null;
            }
            default -> null;
        };
    }

    @Nullable
    private static LifeformSource offhandSource(Level level, LivingEntity user) {
        ItemStack offHandItem = user.getOffhandItem();
        if (!offHandItem.isEmpty() && canGiveLifeTo(offHandItem)) {
            return itemBackedSource(SourceType.OFFHAND_ITEM, offHandItem, level, user, null);
        }
        return null;
    }

    @Nullable
    private static LifeformSource markedItemSource(ServerLevel serverLevel, StandPower standPower, LivingEntity user,
            @Nullable UUID requestedTrackerId) {
        ItemTracker itemTracker = requestedTrackerId != null
                ? ItemTracking.getItemTracker(requestedTrackerId, serverLevel)
                : GoldExperienceMarkItemAbility.getTargetedMarkedItem(standPower, user);
        if (!GoldExperienceMarkItemAbility.hasMarkedItemTracker(standPower, itemTracker)
                || !isValidMarkedItem(itemTracker)
                || !itemTracker.checkItemIsThere(serverLevel)) {
            return null;
        }
        LifeformSource stuckProjectileSource = markedStuckProjectileSource(serverLevel, user, itemTracker);
        if (stuckProjectileSource != null) {
            return stuckProjectileSource;
        }
        LifeformSource entitySource = markedEntitySource(serverLevel, itemTracker);
        if (entitySource != null) {
            return entitySource;
        }
        return itemBackedSource(SourceType.MARKED_ITEM, itemTracker.getItem(), serverLevel, user, itemTracker,
                markedItemEntityThrowerFollowTarget(serverLevel, itemTracker));
    }

    private static LifeformSource itemBackedSource(SourceType type, ItemStack itemStack, Level level,
            LivingEntity wouldBeThrower, @Nullable ItemTracker markedItemTracker) {
        return itemBackedSource(type, itemStack, level, wouldBeThrower, markedItemTracker, null);
    }

    private static LifeformSource itemBackedSource(SourceType type, ItemStack itemStack, Level level,
            LivingEntity wouldBeThrower, @Nullable ItemTracker markedItemTracker,
            @Nullable LifeformFollowTarget followTarget) {
        ItemStack sourceItem = itemStack.copy();
        sourceItem = transformedInventorySourceItem(sourceItem);
        Entity projectileSource = sourceEntityFromInventoryItem(level, wouldBeThrower, sourceItem);
        CompoundTag sourceEntityNbt = projectileSource != null ? saveSourceEntity(projectileSource) : null;
        ItemStack sourceEntityItemView = projectileSource != null ? sourceItem.copy() : ItemStack.EMPTY;
        return new LifeformSource(type, sourceItem, null, null, sourceEntityNbt, sourceEntityItemView,
                null, null, null, markedItemTracker, followTarget, null);
    }

    // 1.16 perform, ENTITY_IS_ITEM: mobFromEntity takes the entity the marked item is (a dropped item, a thrown
    // knife), whole, like a targeted entity
    @Nullable
    private static LifeformSource markedEntitySource(Level level, ItemTracker itemTracker) {
        if (itemTracker.getItemState() != KnownItemState.ENTITY_IS_ITEM) {
            return null;
        }
        Entity entity = itemTracker.getAtEntity(level);
        if (entity == null || !entity.isAlive()) {
            return null;
        }
        CompoundTag entityNbt = saveSourceEntity(entity);
        if (!entityNbt.contains("id")) {
            return null;
        }
        ItemStack itemView = itemTracker.getItem().copy();
        ItemTracker.clearTrackingFromItem(itemView);
        return new LifeformSource(SourceType.MARKED_ENTITY, ItemStack.EMPTY, null, null, entityNbt, itemView,
                null, null, entity, itemTracker,
                entity instanceof ItemEntity itemEntity ? itemEntityThrowerFollowTarget(itemEntity) : null, null);
    }

    @Nullable
    private static LifeformFollowTarget markedItemEntityThrowerFollowTarget(Level level, ItemTracker itemTracker) {
        if (itemTracker.getItemState() != KnownItemState.ENTITY_IS_ITEM) {
            return null;
        }
        Entity trackedEntity = itemTracker.getAtEntity(level);
        return trackedEntity instanceof ItemEntity itemEntity ? itemEntityThrowerFollowTarget(itemEntity) : null;
    }

    @Nullable
    private static LifeformFollowTarget itemEntityThrowerFollowTarget(ItemEntity itemEntity) {
        Entity thrower = itemEntity.getOwner();
        return thrower != null
                ? new LifeformFollowTarget(thrower.getUUID(), GETransformationEntity.FollowTargetMode.TRACK)
                : null;
    }

    @Nullable
    private static LifeformSource markedStuckProjectileSource(Level level, LivingEntity user, ItemTracker itemTracker) {
        KnownItemState itemState = itemTracker.getItemState();
        if (itemState != KnownItemState.STUCK_ARROW && itemState != KnownItemState.STUCK_KNIFE) {
            return null;
        }
        Entity holderEntity = itemTracker.getAtEntity(level);
        if (!(holderEntity instanceof LivingEntity holder)) {
            return null;
        }
        SourceType sourceType = itemState == KnownItemState.STUCK_ARROW ? SourceType.STUCK_ARROW : SourceType.STUCK_KNIFE;
        if (!hasStuckProjectile(holder, sourceType)) {
            return null;
        }

        ItemStack projectileItem = itemTracker.getItem() != null ? itemTracker.getItem().copy() : ItemStack.EMPTY;
        if (projectileItem.isEmpty()) {
            projectileItem = defaultStuckProjectileItem(sourceType);
        }
        projectileItem.setCount(1);

        AbstractArrow projectileSource = sourceEntityFromStuckProjectile(sourceType, level, user, projectileItem);
        return new LifeformSource(sourceType, ItemStack.EMPTY, null, null,
                saveSourceEntity(projectileSource), projectileItem, null, null, null, itemTracker,
                new LifeformFollowTarget(holder.getUUID(), GETransformationEntity.FollowTargetMode.AGGRO_TRACK),
                holder);
    }

    private static void enterMrPresidentRoomOnCreation(ServerLevel level, LivingEntity user, StandPower standPower,
            GETransformationEntity transformation, Entity createdEntity, LifeformSource source) {
        if (!(createdEntity instanceof CocoJumboTurtleEntity turtle)) {
            return;
        }
        StandPower turtleStand = StandPower.get(turtle);
        if (turtleStand == null || !turtleStand.hasPower() || turtleStand.getPowerType() != ModStands.MR_PRESIDENT.get()) {
            return;
        }

        MrPresidentRoomStateOwner rooms = MrPresidentRoomStateOwner.get(level.getServer());
        rooms.rememberTurtlePosition(turtle);
        Entity standEntity = standPower.getSummonedStandEntity();
        ArrayList<Entity> targets = new ArrayList<>(CocoJumboTurtleEntity.findTargets(turtle,
                target -> target != transformation && target != user && target != standEntity));
        Entity nonUserItemHolder = source.nonUserItemHolder(level, user);
        if (nonUserItemHolder != null && !targets.contains(nonUserItemHolder)) {
            targets.add(nonUserItemHolder);
        }
        rooms.enterTargets(level, turtle, targets);
    }

    private static AbstractArrow sourceEntityFromStuckProjectile(SourceType sourceType, Level level,
            LivingEntity user, ItemStack projectileItem) {
        AbstractArrow projectile = switch (sourceType) {
            case STUCK_ARROW -> new Arrow(level, user, projectileItem.copy(), null);
            case STUCK_KNIFE -> new KnifeEntity(level, user, projectileItem.copy());
            default -> throw new IllegalArgumentException("Unsupported stuck projectile source: " + sourceType);
        };
        projectile.pickup = AbstractArrow.Pickup.ALLOWED;
        return projectile;
    }

    private static ItemStack defaultStuckProjectileItem(SourceType sourceType) {
        return switch (sourceType) {
            case STUCK_ARROW -> new ItemStack(Items.ARROW);
            case STUCK_KNIFE -> new ItemStack(ModItems.KNIFE.get());
            default -> ItemStack.EMPTY;
        };
    }

    private static boolean isValidMarkedItem(@Nullable ItemTracker itemTracker) {
        return itemTracker != null
                && itemTracker.getItem() != null
                && !itemTracker.getItem().isEmpty()
                && canGiveLifeTo(itemTracker.getItem());
    }

    // 1.16 PowerBaseImpl.checkTarget: on every use the item entity on the look ray replaces what is under the
    // crosshair (overrideVanillaMouseTarget), and only then come the range and the action's own checkTarget.
    // A target that fails either is no target (TargetRequirement.NONE); nothing else is picked in its place.
    // A press on an entity the server no longer has empties the whole target, the item entity with it (checkTarget:295).
    private static ActionTarget findLifeformTarget(Level level, LivingEntity user, StandPower standPower) {
        LivingEntity aiming = getControlledEntity(user, standPower);
        var aim = !level.isClientSide() ? LivingComponentAction.getAim(aiming) : null;
        if (aim != null && aim.isClientEntityMissing()) {
            return ActionTarget.EMPTY;
        }
        ActionTarget crosshair = getSyncedLookTarget(level, user, standPower, aiming);
        ActionTarget target = clipItemEntity(level, aiming);
        if (target.isEmpty(level)) {
            target = crosshair;
        }
        return !target.isEmpty(level) && isWithinSourceRange(level, target, aiming)
                && isSourceTarget(level, target, user, standPower.isUserCreative())
                ? target : ActionTarget.EMPTY;
    }

    // 1.16 overrideVanillaMouseTarget: JojoModUtil.rayTraceMultipleEntities over the block range with checkPickable
    // off. Its entity pass ignores blocks, so an item entity behind one is picked too; out of the performer's sight
    // the range rule then leaves it a quarter of the squared entity range.
    private static ActionTarget clipItemEntity(Level level, LivingEntity aiming) {
        Vec3 from = aiming.getEyePosition();
        double range = SOURCE_BLOCK_TARGET_RANGE * StandUserSize.stand(aiming).reachScale();
        Vec3 ray = aiming.getLookAngle().scale(range);
        Vec3 to = from.add(ray);
        ItemEntity nearest = null;
        double nearestDistSqr = range * range;
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class,
                aiming.getBoundingBox().expandTowards(ray).inflate(1.0D))) {
            AABB box = item.getBoundingBox().inflate(item.getPickRadius());
            double distSqr = box.contains(from) ? 0.0D
                    : box.clip(from, to).map(from::distanceToSqr).orElse(Double.MAX_VALUE);
            if (distSqr < nearestDistSqr) {
                nearest = item;
                nearestDistSqr = distSqr;
            }
        }
        return nearest != null ? new ActionTarget(nearest) : ActionTarget.EMPTY;
    }

    // 1.16 GoldExperienceCreateLifeform.checkTarget
    private static boolean isSourceTarget(Level level, ActionTarget target, LivingEntity user, boolean userCreative) {
        return switch (target.getType()) {
            case ENTITY -> {
                Entity entity = target.getMainEntity();
                yield entity instanceof ItemEntity itemEntity
                        ? isDroppedItemSource(itemEntity)
                        : isConvertibleEntitySource(entity);
            }
            case BLOCK -> JojoModUtil.breakingBlocksEnabled(level, user)
                    && (userCreative
                            || level.getBlockState(target.getBlockPos()).getDestroySpeed(level, target.getBlockPos()) >= 0);
            default -> false;
        };
    }

    // 1.16 checkTarget asks isItemLivingMatter of a dropped item, without canGiveLifeTo's fish bucket exception
    public static boolean isDroppedItemSource(ItemEntity itemEntity) {
        ItemStack item = itemEntity.getItem();
        return !item.isEmpty() && !StandProofItems.isProtected(item) && !isItemLivingMatter(item) && !item.is(NEVER_GIVEN_LIFE);
    }

    // 1.16 has no server-side pick of its own. The target is the one its client sends: the vanilla pick, or the
    // Stand's precision ray when that missed and the Stand is out (EntityStandType.clientHitResult). The vanilla pick
    // is the user's synced aim. The precision ray is cast here, on either side, from the same eyes and with the same
    // reach, because the Stand's own synced aim only reaches the Stand's 2.5 blocks.
    private static ActionTarget getSyncedLookTarget(Level level, LivingEntity user, StandPower standPower,
            LivingEntity aiming) {
        // The aims only go from the user's client to the server, so that client reads the aims it sends.
        boolean ownClient = level.isClientSide() && user == ClientProxy.getClientPlayer();
        ActionTarget target = ownClient
                ? (aiming == user ? ClientsideAim.playerAim : ClientsideAim.standAim).getTarget()
                : getAimTarget(aiming);
        if (target.getType() == ActionTarget.TargetType.EMPTY && aiming == user) {
            StandEntity stand = standPower.getSummonedStandEntity();
            if (stand != null) {
                // without the aim assist the strict crosshair at the same reach, as the punches take it
                target = StandEntityPunchAbility.aimAssist(user)
                        ? StandPrecisionRay.trace(user, stand)
                        : StandPrecisionRay.crosshair(user, stand, StandPrecisionRay.reach(user, stand), true);
            }
        }
        target.resolveEntityId(level);
        return target;
    }

    // The same client target for Gold Experience's Bone Meal, Heal Other, Life Shot and Extract Gene
    static ActionTarget getClientLookTarget(Level level, LivingEntity user) {
        StandPower standPower = StandPower.get(user);
        if (standPower == null) {
            return ActionTarget.EMPTY;
        }
        ActionTarget target = getSyncedLookTarget(level, user, standPower, getControlledEntity(user, standPower));
        // a steered Stand can look at its user, who is no target of their own (1.16 Action.checkTarget)
        return target.getMainEntity() == user ? ActionTarget.EMPTY : target;
    }

    private static ActionTarget getAimTarget(LivingEntity aiming) {
        var aim = LivingComponentAction.getAim(aiming);
        ActionTarget target = aim != null ? aim.getTarget() : null;
        return target != null ? target : ActionTarget.EMPTY;
    }

    // 1.16 Action.checkRangeAndTarget: from the Stand while it is out, an entity less without a line of sight
    private static boolean isWithinSourceRange(Level level, ActionTarget target, LivingEntity aiming) {
        return ActionTargetRange.isTargetWithinRange(ActionTargetRange.standPerformer(aiming), target, level,
                ActionTargetRange.scaledStandRangeSq(aiming, SOURCE_ENTITY_TARGET_RANGE * SOURCE_ENTITY_TARGET_RANGE),
                ActionTargetRange.scaledStandRangeSq(aiming, SOURCE_BLOCK_TARGET_RANGE * SOURCE_BLOCK_TARGET_RANGE));
    }

	private static boolean isConvertibleEntitySource(Entity entity) {
		return (entity instanceof PrimedTnt || entity instanceof EndCrystal
				|| entity instanceof Boat || entity instanceof RoadRollerEntity)
				&& !StandProofItems.isProtected(sourceEntityItemView(entity));
	}

    static CompoundTag saveSourceEntity(Entity entity) {
        CompoundTag nbt = new CompoundTag();
        String entityId = entity.getEncodeId();
        if (entityId != null) {
            nbt.putString("id", entityId);
            entity.saveWithoutId(nbt);
            nbt.remove("Passengers");
        }
        return nbt;
    }

    static ItemStack sourceEntityItemView(Entity entity) {
        if (entity instanceof PrimedTnt) {
            return new ItemStack(Items.TNT);
        }
        if (entity instanceof EndCrystal) {
            return new ItemStack(Items.END_CRYSTAL);
        }
		if (entity instanceof Boat boat) {
			return new ItemStack(boat.getDropItem());
		}
		if (entity.getType() == ModEntityTypes.ROAD_ROLLER.get()) {
			return new ItemStack(ModItems.ROAD_ROLLER.get());
		}
		return ItemStack.EMPTY;
	}

    @Nullable
    private static Entity sourceEntityFromInventoryItem(Level level, LivingEntity wouldBeThrower, ItemStack itemStack) {
        Item item = itemStack.getItem();
        if (item == Items.SPLASH_POTION || item == Items.LINGERING_POTION) {
            ThrownPotion potion = new ThrownPotion(level, wouldBeThrower);
            potion.setItem(itemStack.copy());
            return potion;
        }
        if (item == Items.ENDER_PEARL) {
            return new ThrownEnderpearl(level, wouldBeThrower);
        }
        return null;
    }

    private static ItemStack transformedInventorySourceItem(ItemStack itemStack) {
        ItemStack transformedItem = null;
        if (itemStack.getItem() instanceof BucketItem bucketItem) {
            Fluid fluid = bucketItem.content;
            Item bucketWithoutFish = fluid.getBucket();
            if (bucketWithoutFish != Items.AIR) {
                transformedItem = new ItemStack(bucketWithoutFish);
            }
        }
        if (transformedItem == null) {
            transformedItem = itemStack.copy();
        }
        if (itemStack.has(DataComponents.CUSTOM_NAME)) {
            transformedItem.set(DataComponents.CUSTOM_NAME, itemStack.get(DataComponents.CUSTOM_NAME));
        }
        transformedItem.setCount(1);
        return transformedItem;
    }

    private static void checkBucketExtraContent(Level level, LivingEntity user, ItemStack itemStack, BlockPos pos) {
        if (itemStack.getItem() instanceof BucketItem bucketItem && user instanceof Player player) {
            bucketItem.checkExtraContent(player, level, itemStack, pos);
        }
    }

    private static boolean isUsableBlockSource(Level level, LivingEntity user, BlockPos blockPos, BlockState blockState) {
        return JojoModUtil.breakingBlocksEnabled(level, user)
                && !blockState.isAir()
                && !StandProofItems.isProtected(new ItemStack(blockState.getBlock().asItem()))
                && (!blockState.hasBlockEntity() || isUsableBlockEntitySource(level, blockPos))
                && (isCreative(user) || blockState.getDestroySpeed(level, blockPos) >= 0)
                && !isBlockLiving(blockState)
                && (!(level instanceof ServerLevel serverLevel) || JojoModUtil.canEntityDestroy(serverLevel, blockPos, blockState, user));
    }

    // StandPower.isUserCreative
    private static boolean isCreative(LivingEntity user) {
        return user instanceof Player player && player.getAbilities().instabuild;
    }

    private static boolean isUsableBlockEntitySource(Level level, BlockPos blockPos) {
        BlockEntity blockEntity = level.getBlockEntity(blockPos);
        return blockEntity != null;
    }

    private static LifeformSource blockSource(BlockPos pos, BlockState state, @Nullable CompoundTag data) {
        return new LifeformSource(SourceType.BLOCK, ItemStack.EMPTY, data == null ? state : BlockCopies.stateFor(state, data),
                data, null, ItemStack.EMPTY, pos, null, null, null, null, null);
    }

    private static boolean shouldIgnoreBlockEntityNbt(BlockEntity blockEntity) {
        ResourceLocation blockEntityId = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(blockEntity.getType());
        return ModInteractionUtil.isModLoaded("apotheosis") && ENCH_TABLE_ID.equals(blockEntityId);
    }

    private static LivingEntity getControlledEntity(LivingEntity user, StandPower standPower) {
        return ActionTargetRange.standLooker(standPower.getSummonedStandEntity(), user);
    }

    private static void placeTransformationEntity(GETransformationEntity transformation, Entity createdEntity,
            LifeformSource source, LivingEntity performer, LivingEntity user) {
        Vec3 pos = source.spawnPos(performer, user, createdEntity);
        // 1.16 mobFromEntity: an entity that is taken whole hands on its rotation, fire and motion
        Entity taken = source.takenEntity();
        Entity markedHolder = taken == null ? source.markedItemHolder(user.level()) : null;
        float yaw = performer.getYRot();
        float pitch = 0.0F;
        if (taken != null) {
            yaw = taken.getYRot();
            pitch = taken.getXRot();
        }
        // 1.16 perform: a stuck arrow or knife takes both angles of the entity it is stuck in, an item a holder
        // carries only its yaw, and an item in a block's inventory none
        else if (markedHolder != null) {
            yaw = markedHolder.getYRot();
            pitch = source.stuckProjectileHolder() != null ? markedHolder.getXRot() : 0.0F;
        }
        else if (source.markedItemBlockPos() != null) {
            yaw = 0.0F;
        }
        transformation.moveTo(pos.x, pos.y, pos.z, yaw, pitch);
        createdEntity.moveTo(pos.x, pos.y, pos.z, yaw, pitch);
        if (createdEntity instanceof LivingEntity livingCreated) {
            livingCreated.setYHeadRot(livingCreated.getYRot());
        }
        if (taken != null) {
            if (taken.isOnFire()) {
                transformation.igniteForSeconds((taken.getRemainingFireTicks() + 19) / 20);
            }
            if (!(taken instanceof AbstractArrow arrow && arrow.inGround)) {
                transformation.setDeltaMovement(taken.getDeltaMovement());
            }
        }
    }

    @Nullable
    private static LifeformFollowTarget chooseFollowTarget(LifeformSource source, Level level, Entity createdEntity,
            LivingEntity user, StandPower standPower) {
        LifeformFollowTarget followTarget = source.followTarget();
        if (followTarget == null) {
            followTarget = source.deliveryFollowTarget(level, createdEntity);
        }
        LivingEntity hurtTarget = getLastHurtTarget(user, standPower.getSummonedStandEntity());
        if (hurtTarget != null) {
            UUID hitTargetId = hurtTarget.getUUID();
            if (followTarget == null || followTarget.entityId().equals(hitTargetId)
                    && followTarget.mode() != GETransformationEntity.FollowTargetMode.AGGRO_TRACK) {
                followTarget = new LifeformFollowTarget(hitTargetId, GETransformationEntity.FollowTargetMode.AGGRO_FORGETFUL);
            }
        }
        return followTarget;
    }

    @Nullable
    private static LivingEntity getLastHurtTarget(LivingEntity user, @Nullable StandEntity standEntity) {
        if (standEntity == null) {
            return user.getLastHurtMob();
        }

        LivingEntity userTarget = user.getLastHurtMob();
        LivingEntity standTarget = standEntity.getLastHurtMob();
        if (userTarget == null) {
            return standTarget;
        }
        if (standTarget == null) {
            return userTarget;
        }

        int hurtByUserTime = user.tickCount - user.getLastHurtMobTimestamp();
        int hurtByStandTime = standEntity.tickCount - standEntity.getLastHurtMobTimestamp();
        return hurtByUserTime < hurtByStandTime ? userTarget : standTarget;
    }

    private static void applyFollowTarget(GETransformationEntity transformation,
            @Nullable LifeformFollowTarget followTarget, LivingEntity user) {
        if (followTarget != null) {
            transformation.withFollowTarget(followTarget.entityId(), followTarget.mode(), user);
        }
    }

    public static int getTicksToCreate(LivingEntity user, StandPower standPower, Entity targetEntity) {
        double entityStrength = getAttackStrength(targetEntity);
        float volume = getVolume(targetEntity);
        double standSpeed = 0.0;
        if (standPower != null && standPower.hasPower() && standPower.getPowerType() != null) {
            standSpeed = standPower.getPowerType().getStandStats().speed();
        }

            double value = 240.0 / Math.max(standSpeed, 1.0)
                + Mth.ceil(volume * (1.0 + entityStrength * 0.125)
                        * Mth.clamp(100.0 - standSpeed * 2.0, 0.0, 100.0));
        if (GoldExperienceLifeforms.isNativeLifeform(targetEntity, user.level(), user)) {
            value *= 0.5D;
        }
        value *= LifeformTier.of(standPower).creationTimeFactor();
        return Math.max((int) value, 1);
    }

    public static float getStaminaCostTicking(StandPower standPower, @Nullable Entity lifeform) {
        return getStaminaCostTicking(lifeform, LifeformTier.of(standPower));
    }

    static float getStaminaCostTicking(@Nullable Entity lifeform, LifeformTier tier) {
        if (lifeform != null) {
            double entityStrength = getAttackStrength(lifeform);
            float volume = getVolume(lifeform);

            float entityMultiplier = Mth.clamp(volume, 1.0F, 3.0F);
            if (entityStrength > 0.0) {
                entityMultiplier *= Mth.clamp((float) entityStrength, 2.0F, 6.0F) * 0.45F + 0.3F;
            }
            return STAMINA_COST_TICK * entityMultiplier * tier.tieStaminaFactor();
        }
        return STAMINA_COST_TICK * tier.tieStaminaFactor();
    }

    public static float getVolume(Entity entity) {
        return GoldExperienceLifeforms.getVolume(entity);
    }

    public static double getAttackStrength(Entity entity) {
        return GoldExperienceLifeforms.getAttackStrength(entity);
    }

    private static enum SourceType {
        OFFHAND_ITEM,
        ITEM_ENTITY,
        MARKED_ITEM,
        MARKED_ENTITY,
        ENTITY,
        STUCK_ARROW,
        STUCK_KNIFE,
        BLOCK
    }

    private static record LifeformFollowTarget(UUID entityId, GETransformationEntity.FollowTargetMode mode) {}

    private static record LifeformSource(SourceType type, ItemStack sourceItem, @Nullable BlockState sourceBlock,
            @Nullable CompoundTag sourceBlockEntityNbt, @Nullable CompoundTag sourceEntityNbt,
            ItemStack sourceEntityItemView, @Nullable BlockPos sourceBlockPos, @Nullable ItemEntity sourceItemEntity,
            @Nullable Entity sourceEntity, @Nullable ItemTracker markedItemTracker,
            @Nullable LifeformFollowTarget followTarget, @Nullable LivingEntity stuckProjectileHolder) {
        ItemStack geneMaterial(LivingEntity user) {
            ItemStack item = switch (type) {
                case OFFHAND_ITEM -> user.getOffhandItem();
                case ITEM_ENTITY -> sourceItemEntity != null ? sourceItemEntity.getItem() : ItemStack.EMPTY;
                case MARKED_ITEM, MARKED_ENTITY -> markedItemTracker != null ? markedItemTracker.getItem() : ItemStack.EMPTY;
                case STUCK_ARROW, STUCK_KNIFE -> sourceEntityItemView;
                default -> ItemStack.EMPTY;
            };
            return item != null ? item.copy() : ItemStack.EMPTY;
        }

        boolean consumeGene(ServerLevel level, LivingEntity user, ItemStack expected) {
            if (!canStillConsume(level, user) || !ItemStack.matches(geneMaterial(user), expected)) return false;
            return switch (type) {
                case OFFHAND_ITEM -> {
                    user.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                    yield true;
                }
                case MARKED_ITEM -> {
                    ItemStack taken = markedItemTracker.clearAndCopyItem(level);
                    yield taken != null && ItemStack.matches(taken, expected);
                }
                case ITEM_ENTITY, MARKED_ENTITY, STUCK_ARROW, STUCK_KNIFE -> consume(level, user);
                default -> false;
            };
        }

        ItemStack conversionItem() {
            return switch (type) {
                case OFFHAND_ITEM, MARKED_ITEM -> sourceItem;
                case ITEM_ENTITY, MARKED_ENTITY -> sourceEntityItemView;
                default -> ItemStack.EMPTY;
            };
        }

        boolean canStillConsume(Level level, LivingEntity user) {
            return switch (type) {
                case OFFHAND_ITEM -> {
                    ItemStack offhand = user.getOffhandItem();
                    yield !offhand.isEmpty() && canGiveLifeTo(offhand);
                }
                case ITEM_ENTITY -> sourceItemEntity != null
                        && sourceItemEntity.isAlive()
                        && isDroppedItemSource(sourceItemEntity);
                case ENTITY -> sourceEntity != null
                        && sourceEntity.isAlive()
                        && isConvertibleEntitySource(sourceEntity);
                case STUCK_ARROW, STUCK_KNIFE -> markedItemTracker != null
                        && !StandProofItems.isProtected(sourceEntityItemView)
                        && level instanceof ServerLevel serverLevel
                        && markedItemTracker.checkItemIsThere(serverLevel)
                        && stuckProjectileHolder != null
                        && stuckProjectileHolder.isAlive()
                        && hasStuckProjectile(stuckProjectileHolder, type);
                case MARKED_ITEM -> markedItemTracker != null
                        && level instanceof ServerLevel serverLevel
                        && markedItemTracker.checkItemIsThere(serverLevel)
                        && markedItemTracker.getItem() != null
                        && !markedItemTracker.getItem().isEmpty()
                        && canGiveLifeTo(markedItemTracker.getItem());
                case MARKED_ENTITY -> sourceEntity != null
                        && sourceEntity.isAlive()
                        && level instanceof ServerLevel serverLevel
                        && markedItemTracker != null
                        && markedItemTracker.checkItemIsThere(serverLevel)
                        && isValidMarkedItem(markedItemTracker);
                case BLOCK -> sourceBlockPos != null
                        && sourceBlock != null
                        && level.getBlockState(sourceBlockPos).is(sourceBlock.getBlock())
                        && isUsableBlockSource(level, user, sourceBlockPos, level.getBlockState(sourceBlockPos));
            };
        }

        boolean consume(Level level, LivingEntity user) {
            return switch (type) {
                case OFFHAND_ITEM -> GoldExperienceHealAbility.spendHealingMaterial(user);
                case ITEM_ENTITY -> {
                    if (sourceItemEntity == null || !sourceItemEntity.isAlive() || !isDroppedItemSource(sourceItemEntity)) {
                        yield false;
                    }
                    sourceItemEntity.discard();
                    yield true;
                }
                case ENTITY -> {
                    if (sourceEntity == null || !sourceEntity.isAlive() || !isConvertibleEntitySource(sourceEntity)) {
                        yield false;
                    }
                    // what a chest boat holds went along in its data and must not fall out as well
                    WorldCopies.takeOut(sourceEntity);
                    yield true;
                }
                case STUCK_ARROW, STUCK_KNIFE -> !StandProofItems.isProtected(sourceEntityItemView)
                        && consumeStuckProjectile(level, markedItemTracker, stuckProjectileHolder, type);
                case MARKED_ITEM -> {
                    if (markedItemTracker == null || !(level instanceof ServerLevel serverLevel)
                            || markedItemTracker.getItem() == null
                            || markedItemTracker.getItem().isEmpty()
                            || !canGiveLifeTo(markedItemTracker.getItem())) {
                        yield false;
                    }
                    Vec3 markerPos = markedItemTracker.getPos(level, 1.0F);
                    BlockPos bucketPos = markerPos != null ? BlockPos.containing(markerPos) : user.blockPosition();
                    checkBucketExtraContent(level, user, markedItemTracker.getItem(), bucketPos);
                    ItemStack consumed = markedItemTracker.clearAndCopyItem(serverLevel);
                    yield consumed != null && !consumed.isEmpty() && canGiveLifeTo(consumed);
                }
                case MARKED_ENTITY -> {
                    if (!canStillConsume(level, user)) {
                        yield false;
                    }
                    WorldCopies.takeOut(sourceEntity);
                    yield true;
                }
                case BLOCK -> sourceBlockPos != null
                        && sourceBlock != null
                        && isUsableBlockSource(level, user, sourceBlockPos, level.getBlockState(sourceBlockPos))
                        && GEContainerDropGuard.removeBlockKeepingContainerItems(level, sourceBlockPos,
                                level.getBlockEntity(sourceBlockPos));
            };
        }

        // A material from the user's own hand is already theirs, as it is for Life Shot.
        void givenLife(ServerLevel level, LivingEntity user, ItemStack geneMaterial) {
            if (takenEntity() instanceof ItemEntity drop) {
                ItemWatcher.givenLife(user, drop, null, drop.getItem());
            }
            else if (sourceEntity != null && sourceEntityNbt != null) {
                ItemWatcher.lifeformEntity(sourceEntity, user, sourceEntityItemView, sourceEntityNbt);
            }
            else if (type == SourceType.MARKED_ITEM) {
                ItemWatcher.givenLife(user, markedItemHolder(level), markedItemBlockPos(),
                        geneMaterial.isEmpty() ? sourceItem : geneMaterial);
            }
            else if (type == SourceType.BLOCK) {
                ItemWatcher.lifeformBlock(level, sourceBlockPos, sourceBlock, sourceBlockEntityNbt, user.getUUID(), false, null);
            }
        }

        @Nullable
        Entity takenEntity() {
            return sourceItemEntity != null ? sourceItemEntity : sourceEntity;
        }

        @Nullable
        Entity markedItemHolder(Level level) {
            if (stuckProjectileHolder != null) {
                return stuckProjectileHolder;
            }
            return markedItemTracker != null && markedItemTracker.getItemState() == KnownItemState.ENTITY_HAS_ITEM
                    ? markedItemTracker.getAtEntity(level) : null;
        }

        @Nullable
        BlockPos markedItemBlockPos() {
            return markedItemTracker != null && markedItemTracker.getItemState() == KnownItemState.BLOCK_HAS_ITEM
                    ? markedItemTracker.getAtBlockPos() : null;
        }

        Vec3 spawnPos(LivingEntity performer, LivingEntity user, Entity createdEntity) {
            if (sourceItemEntity != null) {
                return sourceItemEntity.position();
            }
            if (sourceEntity != null) {
                return sourceEntity.position();
            }
            if (stuckProjectileHolder != null) {
                return stuckProjectileHolder.position();
            }
            if (sourceBlockPos != null) {
                return Vec3.atBottomCenterOf(sourceBlockPos);
            }
            // 1.16 perform: at the feet of the holder that carries the marked item, or on the corner one block above
            // the block whose inventory holds it
            Entity markedHolder = markedItemHolder(user.level());
            if (markedHolder != null) {
                return markedHolder.position();
            }
            BlockPos markedBlockPos = markedItemBlockPos();
            if (markedBlockPos != null) {
                return new Vec3(markedBlockPos.getX(), markedBlockPos.getY() + 1, markedBlockPos.getZ());
            }
            if (markedItemTracker != null) {
                Vec3 markerPos = markedItemTracker.getPos(user.level(), 1.0F);
                if (markerPos != null) {
                    return markerPos;
                }
            }
            double distance = createdEntity.getBbWidth() + 1.0;
            Vec3 look = performer.getLookAngle();
            return performer.position().add(look.x * distance, 0.0D, look.z * distance);
        }

        void applyToTransformation(@Nullable GETransformationEntity transformation, LivingEntity user) {
            if (transformation == null) {
                return;
            }
            if (!sourceItem.isEmpty()) {
                transformation.withSourceItem(sourceItem);
            }
            if (sourceEntityNbt != null) {
                transformation.withSourceEntity(sourceEntityNbt, sourceEntityItemView);
            }
            if (sourceBlock != null) {
                transformation.withSourceBlock(sourceBlock, sourceBlockEntityNbt);
            }
            if (stuckProjectileHolder != null) {
                transformation.withHost(stuckProjectileHolder, user);
            }
        }

        void applyCustomName(Entity createdEntity) {
            if (!sourceItem.isEmpty() && sourceItem.has(DataComponents.CUSTOM_NAME)) {
                createdEntity.setCustomName(sourceItem.getHoverName());
            }
        }

        @Nullable
        LifeformFollowTarget deliveryFollowTarget(Level level, Entity createdEntity) {
            if (type != SourceType.BLOCK || sourceBlockPos == null || !isPigeonLifeform(createdEntity)) {
                return null;
            }
            BlockEntity blockEntity = level.getBlockEntity(sourceBlockPos);
            if (!(blockEntity instanceof Container container)) {
                return null;
            }
            return deliveryTargetFromContainer(level, container)
                    .map(id -> new LifeformFollowTarget(id, GETransformationEntity.FollowTargetMode.DELIVERY))
                    .orElse(null);
        }

        void applyToEffect(GECreatedLifeformEffect effect) {
            if (!sourceItem.isEmpty()) {
                effect.setSourceItem(sourceItem);
            }
            if (sourceEntityNbt != null) {
                effect.setSourceEntity(sourceEntityNbt, sourceEntityItemView);
            }
            if (sourceBlock != null) {
                effect.setSourceBlock(sourceBlock, sourceBlockEntityNbt);
            }
        }

        @Nullable
        Entity nonUserItemHolder(Level level, LivingEntity user) {
            if (type != SourceType.MARKED_ITEM || markedItemTracker == null
                    || markedItemTracker.getItemState() != KnownItemState.ENTITY_HAS_ITEM) {
                return null;
            }
            Entity holder = markedItemTracker.getAtEntity(level);
            return holder != null && holder != user ? holder : null;
        }
    }

    private static boolean isPigeonLifeform(Entity createdEntity) {
        ResourceLocation entityId = BuiltInRegistries.ENTITY_TYPE.getKey(createdEntity.getType());
        return entityId != null && entityId.getPath().contains("pigeon");
    }

    private static Optional<UUID> deliveryTargetFromContainer(Level level, Container container) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return Optional.empty();
        }
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack item = container.getItem(slot);
            if (!item.isEmpty() && item.is(Items.NAME_TAG) && item.has(DataComponents.CUSTOM_NAME)) {
                String name = item.getHoverName().getString();
                if (name.isBlank()) {
                    continue;
                }
                ServerPlayer onlinePlayer = serverLevel.getServer().getPlayerList().getPlayerByName(name);
                return Optional.of(onlinePlayer != null ? onlinePlayer.getUUID() : UUIDUtil.createOfflinePlayerUUID(name));
            }
        }
        return Optional.empty();
    }

    private static boolean consumeStuckProjectile(Level level, @Nullable ItemTracker markedItemTracker,
            @Nullable LivingEntity holder, SourceType sourceType) {
        if (!(level instanceof ServerLevel serverLevel) || markedItemTracker == null || holder == null
                || !holder.isAlive() || !markedItemTracker.checkItemIsThere(serverLevel)
                || !hasStuckProjectile(holder, sourceType)) {
            return false;
        }
        switch (sourceType) {
            case STUCK_ARROW -> holder.setArrowCount(Math.max(holder.getArrowCount() - 1, 0));
            case STUCK_KNIFE -> {
                if (!GEStuckObjectsState.get(holder).decrementStuckKnife()) {
                    return false;
                }
            }
            default -> {
                return false;
            }
        }
        ItemStack consumed = markedItemTracker.clearAndCopyItem(serverLevel);
        return consumed != null && !consumed.isEmpty();
    }

    private static boolean hasStuckProjectile(LivingEntity holder, SourceType sourceType) {
        return switch (sourceType) {
            case STUCK_ARROW -> holder.getArrowCount() > 0;
            case STUCK_KNIFE -> GEStuckObjectsState.get(holder).getStuckKnives() > 0;
            default -> false;
        };
    }
}
