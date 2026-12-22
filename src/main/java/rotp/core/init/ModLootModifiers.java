package rotp.core.init;

import rotp.core.core.JojoMod;
import rotp.core.loot.AdditionalSingleItemLootModifier;
import rotp.core.loot.ConfiguredChanceCondition;
import rotp.core.loot.StrayFreezeArrowLootModifier;
import com.mojang.serialization.MapCodec;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.storage.loot.predicates.LootItemConditionType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

public class ModLootModifiers {
	public static final DeferredRegister<MapCodec<? extends IGlobalLootModifier>> LOOT_MODIFIER_SERIALIZERS =
			DeferredRegister.create(NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, JojoMod.MOD_ID);
	public static final DeferredRegister<LootItemConditionType> LOOT_CONDITION_TYPES =
			DeferredRegister.create(Registries.LOOT_CONDITION_TYPE, JojoMod.MOD_ID);
	
	public static final DeferredHolder<MapCodec<? extends IGlobalLootModifier>, MapCodec<StrayFreezeArrowLootModifier>> STRAY_FREEZE_ARROW =
			LOOT_MODIFIER_SERIALIZERS.register("stray_freeze_arrow", () -> StrayFreezeArrowLootModifier.CODEC);

	public static final DeferredHolder<MapCodec<? extends IGlobalLootModifier>, MapCodec<AdditionalSingleItemLootModifier>> ADDITIONAL_SINGLE_ITEM =
			LOOT_MODIFIER_SERIALIZERS.register("additional_single_item", () -> AdditionalSingleItemLootModifier.CODEC);

	// the finds of this mod and of add-ons whose chance is a setting (LootChanceSettings)
	public static final DeferredHolder<LootItemConditionType, LootItemConditionType> CONFIGURED_CHANCE =
			LOOT_CONDITION_TYPES.register("configured_chance", () -> new LootItemConditionType(ConfiguredChanceCondition.CODEC));

	public static void register(IEventBus modEventBus) {
		LOOT_MODIFIER_SERIALIZERS.register(modEventBus);
		LOOT_CONDITION_TYPES.register(modEventBus);
	}
}
