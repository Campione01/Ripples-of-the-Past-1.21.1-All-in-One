package rotp.addons.sbrextras.guns;

import java.util.List;
import java.util.function.DoubleSupplier;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.ExtrasConfig.Chance;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.FeatureState;

/** Vanilla clears the pending table before filling the chest. Never revisit its inventory. */
public final class GunLoot extends LootModifier {
    private static final List<Chance> POOL = List.of(Chance.REVOLVER, Chance.SHOTGUN, Chance.WINCHESTER,
            Chance.DEADEYE, Chance.KICKBACK, Chance.FAST_RELOAD);
    private static final MapCodec<GunLoot> CODEC =
            RecordCodecBuilder.mapCodec(i -> codecStart(i).apply(i, GunLoot::new));

    private GunLoot(LootItemCondition[] conditions) {
        super(conditions);
    }

    static void register(IEventBus bus) {
        DeferredRegister<MapCodec<? extends IGlobalLootModifier>> codecs = DeferredRegister.create(
                NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, ExtrasAddon.MOD_ID);
        codecs.register("outpost_guns", () -> CODEC);
        codecs.register(bus);
    }

    @Override
    public MapCodec<GunLoot> codec() {
        return CODEC;
    }

    @Override
    protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext context) {
        var level = context.getLevel();
        ItemStack result = draw(FeatureState.get(level), level.registryAccess(), context.getRandom()::nextDouble);
        if (!result.isEmpty()) {
            loot.add(result);
        }
        return loot;
    }

    public static ItemStack draw(FeatureState state, HolderLookup.Provider lookup, DoubleSupplier random) {
        if (state.allowsNew(Feature.CAMP) || !state.allowsNew(Feature.GUNS)) {
            return ItemStack.EMPTY;
        }
        double roll = random.getAsDouble();
        double end = 0;
        for (Chance prize : POOL) {
            end += state.chance(prize);
            if (roll < end) {
                return switch (prize) {
                    case REVOLVER -> GunItems.REVOLVER.toStack();
                    case SHOTGUN -> GunItems.SHOTGUN.toStack();
                    case WINCHESTER -> GunItems.WINCHESTER_RIFLE.toStack();
                    case DEADEYE -> book(lookup, GunEnchantments.DEADEYE);
                    case KICKBACK -> book(lookup, GunEnchantments.KICKBACK);
                    case FAST_RELOAD -> book(lookup, GunEnchantments.FAST_RELOAD);
                    default -> throw new IllegalArgumentException(prize.name());
                };
            }
        }
        return ItemStack.EMPTY;
    }

    private static ItemStack book(HolderLookup.Provider lookup, ResourceKey<Enchantment> key) {
        return EnchantedBookItem.createForEnchantment(new EnchantmentInstance(lookup.holderOrThrow(key), 1));
    }
}
