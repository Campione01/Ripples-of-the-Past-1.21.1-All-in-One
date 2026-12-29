package rotp.addons.d4c;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryType;
import net.minecraft.world.level.storage.loot.entries.LootPoolSingletonContainer;
import net.minecraft.world.level.storage.loot.functions.LootItemConditionalFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctionType;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.LootTableLoadEvent;
import rotp.addons.d4c.world.DevilPalmPiece;
import rotp.core.api.loot.LootChanceSettings;

/**
 * {@code rotp_d4c:issue_corpse_part}: a corpse part in a loot table comes from the world registry (R773 corpse design,
 * section 1). A source with a base chance rolls it for the player or companion in the loot context; {@code setting} names
 * the {@link LootChanceSettings} entry that takes its place once the player has changed it. Only the part chosen by
 * this table can be issued. An unavailable part leaves the roll empty.
 */
public final class D4CIssueCorpsePartFunction extends LootItemConditionalFunction {
    public static final MapCodec<D4CIssueCorpsePartFunction> CODEC = RecordCodecBuilder.mapCodec(
            instance -> commonFields(instance).and(instance.group(
                    Codec.doubleRange(0.0D, 1.0D).optionalFieldOf("base_chance", 1.0D)
                            .forGetter(function -> function.baseChance),
                    ResourceLocation.CODEC.optionalFieldOf("setting").forGetter(function -> function.setting)))
                    .apply(instance, D4CIssueCorpsePartFunction::new));

    private final double baseChance;
    private final Optional<ResourceLocation> setting;

    private D4CIssueCorpsePartFunction(List<LootItemCondition> conditions, double baseChance,
            Optional<ResourceLocation> setting) {
        super(conditions);
        this.baseChance = baseChance;
        this.setting = setting;
    }

    @Override
    public LootItemFunctionType<D4CIssueCorpsePartFunction> getType() {
        return D4CAddon.ISSUE_CORPSE_PART.get();
    }

    @Override
    protected ItemStack run(ItemStack stack, LootContext context) {
        ServerLevel level = context.getLevel();
        if (!level.getServer().isSameThread()) {
            return ItemStack.EMPTY;
        }
        Vec3 origin = context.getParamOrNull(LootContextParams.ORIGIN);
        BlockPos at = origin != null ? BlockPos.containing(origin) : null;
        // An opened Palm is spent for the rumor maps whether or not a part was left to give.
        // The queried table ID is assigned only after the loot functions run.
        if (at != null && level.dimension() == Level.OVERWORLD && context.hasVisitedElement(
                LootContext.createVisitedEntry(level.getServer().reloadableRegistries().getLootTable(DevilPalmPiece.LOOT)))) {
            // The chest can be in a different chunk from the unrotated template's centre.
            BlockPos offset = new DevilPalmPiece(level.getStructureManager(), BlockPos.ZERO).lootChest();
            if (offset != null) {
                D4CCorpseRegistry.get(level.getServer()).recordLootedPalm(at.subtract(offset));
            }
        }
        double base = setting.map(id -> LootChanceSettings.chance(id, baseChance)).orElse(baseChance);
        if (base < 1.0D && context.getRandom().nextDouble() >= attracted(context, base)) {
            return ItemStack.EMPTY;
        }
        if (D4CCorpseRegistry.springOnly(stack.getItem())) {
            return ItemStack.EMPTY;
        }
        return D4CCorpseRegistry.enforced(level.getServer())
                ? D4CCorpseRegistry.get(level.getServer()).issueChest(stack, level, at) : stack;
    }

    private static double attracted(LootContext context, double base) {
        if (!D4CConfig.corpseAttraction()
                || !(context.getParamOrNull(LootContextParams.THIS_ENTITY) instanceof LivingEntity opener)
                || !(opener instanceof ServerPlayer) && !D4CCompanions.isCompanion(opener)) {
            return base;
        }
        long held = D4CSaintCorpse.parts().stream()
                .filter(part -> D4CSaintCorpse.hasPart(opener, D4CSaintCorpse.id(part)))
                .count();
        double multiplier = Math.min(D4CConfig.corpseAttractionMaxMultiplier(),
                1.0D + held * D4CConfig.corpseAttractionBonusPerPart());
        return Math.min(1.0D, base * multiplier);
    }

    // A vault rolls reward_rare as a nested table, so global loot modifiers see only the outer reward.
    static final class TrialArm extends LootPoolSingletonContainer {
        static final MapCodec<TrialArm> CODEC = RecordCodecBuilder.mapCodec(
                instance -> singletonFields(instance).apply(instance, TrialArm::new));
        private static final D4CIssueCorpsePartFunction ISSUE = new D4CIssueCorpsePartFunction(
                List.of(), 0.09D, Optional.of(D4CAddon.id("chest_corpse_parts")));

        private TrialArm(int weight, int quality, List<LootItemCondition> conditions, List<LootItemFunction> functions) {
            super(weight, quality, conditions, functions);
        }

        static void addToRareReward(LootTableLoadEvent event) {
            if (event.getKey().equals(BuiltInLootTables.TRIAL_CHAMBERS_REWARD_RARE)) {
                event.getTable().addPool(LootPool.lootPool().name("rotp_d4c:trial_arm")
                        .add(simpleBuilder(TrialArm::new)).build());
            }
        }

        @Override
        public LootPoolEntryType getType() {
            return D4CAddon.TRIAL_ARM.get();
        }

        @Override
        protected void createItemStack(Consumer<ItemStack> output, LootContext context) {
            // Display cycles have no opener. An empty stack would still consume a vault ejection.
            if (!context.hasParam(LootContextParams.THIS_ENTITY)) return;
            ItemStack arm = ISSUE.apply(new ItemStack(D4CAddon.SAINT_CORPSE_RIGHT_ARM.get()), context);
            if (!arm.isEmpty()) output.accept(arm);
        }
    }
}
