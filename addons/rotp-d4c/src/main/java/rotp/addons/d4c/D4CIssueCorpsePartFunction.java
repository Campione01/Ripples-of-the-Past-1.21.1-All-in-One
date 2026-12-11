package rotp.addons.d4c;

import java.util.List;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.functions.LootItemConditionalFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctionType;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.phys.Vec3;

/**
 * {@code rotp_d4c:issue_corpse_part}: a corpse part in a loot table comes from the world registry (R773 corpse design,
 * section 1). A source with a base chance rolls it for the player in the loot context. While uniqueness is on a
 * successful roll issues a random unassigned part with its token, or nothing when every part is out. All issuance
 * runs on the server thread.
 */
public final class D4CIssueCorpsePartFunction extends LootItemConditionalFunction {
    public static final MapCodec<D4CIssueCorpsePartFunction> CODEC = RecordCodecBuilder.mapCodec(
            instance -> commonFields(instance).and(Codec.doubleRange(0.0D, 1.0D)
                    .optionalFieldOf("base_chance", 1.0D).forGetter(function -> function.baseChance))
                    .apply(instance, D4CIssueCorpsePartFunction::new));

    private final double baseChance;

    private D4CIssueCorpsePartFunction(List<LootItemCondition> conditions, double baseChance) {
        super(conditions);
        this.baseChance = baseChance;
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
        if (baseChance < 1.0D && context.getRandom().nextDouble() >= chance(context)) {
            return ItemStack.EMPTY;
        }
        if (!D4CCorpseRegistry.enforced(level.getServer())) {
            return stack;
        }
        Vec3 origin = context.getParamOrNull(LootContextParams.ORIGIN);
        return D4CCorpseRegistry.get(level.getServer())
                .issueRandom(level, origin != null ? BlockPos.containing(origin) : null, context.getRandom());
    }

    private double chance(LootContext context) {
        if (!D4CConfig.corpseAttraction()
                || !(context.getParamOrNull(LootContextParams.THIS_ENTITY) instanceof ServerPlayer player)) {
            return baseChance;
        }
        long held = D4CSaintCorpse.parts().stream()
                .filter(part -> D4CSaintCorpse.hasPart(player, D4CSaintCorpse.id(part)))
                .count();
        double multiplier = Math.min(D4CConfig.corpseAttractionMaxMultiplier(),
                1.0D + held * D4CConfig.corpseAttractionBonusPerPart());
        return Math.min(1.0D, baseChance * multiplier);
    }
}
