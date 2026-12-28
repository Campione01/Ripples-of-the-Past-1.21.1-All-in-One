package rotp.core.loot;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import rotp.core.api.loot.LootChanceSettings;
import rotp.core.init.ModLootModifiers;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParam;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemConditionType;

/**
 * A chance the player can set, see {@link LootChanceSettings}. It takes one number of the random, as vanilla's
 * {@code random_chance} and {@code table_bonus} do, so a chest rolls the same finds with either.
 */
public record ConfiguredChanceCondition(ResourceLocation setting, List<Float> chances, Optional<Holder<Enchantment>> enchantment)
		implements LootItemCondition {
	private static final Codec<Float> CHANCE = Codec.floatRange(0, 1);
	public static final MapCodec<ConfiguredChanceCondition> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			ResourceLocation.CODEC.fieldOf("setting").forGetter(ConfiguredChanceCondition::setting),
			Codec.withAlternative(ExtraCodecs.nonEmptyList(CHANCE.listOf()), CHANCE, List::of).fieldOf("chance")
					.forGetter(ConfiguredChanceCondition::chances),
			Enchantment.CODEC.optionalFieldOf("enchantment").forGetter(ConfiguredChanceCondition::enchantment))
			.apply(instance, ConfiguredChanceCondition::new));

	@Override
	public LootItemConditionType getType() {
		return ModLootModifiers.CONFIGURED_CHANCE.get();
	}

	@Override
	public Set<LootContextParam<?>> getReferencedContextParams() {
		return enchantment.isPresent() ? Set.of(LootContextParams.TOOL) : Set.of();
	}

	@Override
	public boolean test(LootContext context) {
		ItemStack tool = context.getParamOrNull(LootContextParams.TOOL);
		int level = tool != null && enchantment.isPresent() ? EnchantmentHelper.getItemEnchantmentLevel(enchantment.get(), tool) : 0;
		float first = chances.getFirst();
		float chance = chances.get(Math.min(level, chances.size() - 1));
		double set = LootChanceSettings.chance(setting, first);
		if (set != first) {
			chance = (float) (first > 0 ? chance * set / first : set);
		}
		return context.getRandom().nextFloat() < chance;
	}
}
