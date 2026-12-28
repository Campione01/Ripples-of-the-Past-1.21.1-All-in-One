package rotp.addons.sbrextras.plate;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.FeatureState;
import rotp.addons.sbrextras.mount.MountSlot;
import rotp.addons.sbrextras.mount.MountWardrobe;

public final class PlateFeature {
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ExtrasAddon.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ExtrasAddon.MOD_ID);
    private static final DeferredRegister<RecipeSerializer<?>> RECIPES =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, ExtrasAddon.MOD_ID);

    public static final Supplier<DataComponentType<NumberPlate>> DATA = COMPONENTS.registerComponentType(
            "number_plate", builder -> builder.persistent(NumberPlate.CODEC).networkSynchronized(NumberPlate.STREAM_CODEC));
    public static final DeferredItem<Item> ITEM = ITEMS.register("number_plate",
            NumberPlateItem::new);
    public static final Supplier<RecipeSerializer<PlateRecipe>> RECIPE =
            RECIPES.register("number_plate", () -> PlateRecipe.SERIALIZER);
    public static final Supplier<RecipeSerializer<PlateDyeRecipe>> DYE =
            RECIPES.register("number_plate_dye", () -> PlateDyeRecipe.SERIALIZER);

    private PlateFeature() {}

    public static List<ItemStack> tabStacks(FeatureState state) {
        if (state == null || !state.allowsNew(Feature.NUMBER_TAGS)) return List.of();
        var stacks = new ArrayList<ItemStack>();
        stacks.add(ITEM.toStack());
        for (var preset : NumberPlate.Preset.values()) {
            stacks.add(preset.create());
        }
        return stacks;
    }

    public static void register(IEventBus modBus) {
        COMPONENTS.register(modBus);
        ITEMS.register(modBus);
        RECIPES.register(modBus);
        ExtrasAddon.newRecipes(Feature.NUMBER_TAGS, "number_plate");
        MountWardrobe.register(MountSlot.PLATE, (mount, stack) -> stack.is(ITEM.get()), (mount, copy) -> {
            NumberPlate face = NumberPlate.get(copy);
            return NumberPlate.stack(face.number(), face.cloth(), face.base(), face.text());
        });
        modBus.addListener(RaceTransfer::register);
        NeoForge.EVENT_BUS.addListener(PlateAnvil::preview);
        NeoForge.EVENT_BUS.addListener(PlateAnvil::settingsChanged);
        NeoForge.EVENT_BUS.addListener(RaceTransfer::commands);
    }
}
