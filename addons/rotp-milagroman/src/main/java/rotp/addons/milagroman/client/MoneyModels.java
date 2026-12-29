package rotp.addons.milagroman.client;

import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import rotp.addons.milagroman.MilagromanAddon;
import rotp.addons.milagroman.Money;

/** Cursed money has pictures of its own. The game's models of these items, also those of a resource pack, stay as they are. */
final class MoneyModels {
    private static final Map<Item, ModelResourceLocation> CURSED = Map.of(
            Items.EMERALD, model("cursed_emerald"),
            Items.GOLD_INGOT, model("cursed_gold_ingot"),
            Items.GOLD_NUGGET, model("cursed_gold_nugget"));

    private MoneyModels() {}

    private static ModelResourceLocation model(String name) {
        return ModelResourceLocation.standalone(MilagromanAddon.id("item/" + name));
    }

    static void register(IEventBus modBus) {
        modBus.addListener((ModelEvent.RegisterAdditional event) -> CURSED.values().forEach(event::register));
        modBus.addListener((ModelEvent.ModifyBakingResult event) -> CURSED.forEach((item, cursed) -> {
            BakedModel picture = event.getModels().get(cursed);
            if (picture == null) return;
            event.getModels().computeIfPresent(ModelResourceLocation.inventory(BuiltInRegistries.ITEM.getKey(item)),
                    (id, plain) -> new Marked(plain, picture));
        }));
    }

    private static final class Marked extends BakedModelWrapper<BakedModel> {
        private final ItemOverrides overrides;

        Marked(BakedModel plain, BakedModel cursed) {
            super(plain);
            overrides = new ItemOverrides() {
                @Override
                public BakedModel resolve(BakedModel model, ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity entity, int seed) {
                    return Money.isCursed(stack) ? cursed : plain.getOverrides().resolve(plain, stack, level, entity, seed);
                }
            };
        }

        @Override
        public ItemOverrides getOverrides() {
            return overrides;
        }
    }
}
