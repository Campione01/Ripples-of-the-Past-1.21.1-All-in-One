package rotp.addons.sbrextras.cigarettes;

import java.util.List;
import java.util.function.Supplier;

import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.inventory.CrafterMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.FeatureState;
import rotp.addons.sbrextras.mixin.cigarettes.CrafterCacheAccess;
import rotp.addons.sbrextras.mixin.cigarettes.RecipeCacheAccess;

public final class CigarettesFeature {
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ExtrasAddon.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ExtrasAddon.MOD_ID);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ExtrasAddon.MOD_ID);
    private static final DeferredRegister<RecipeSerializer<?>> RECIPES =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, ExtrasAddon.MOD_ID);

    public static final Supplier<DataComponentType<Integer>> BURN =
            COMPONENTS.<Integer>registerComponentType("cigarette_burn", builder -> builder
                    .persistent(Codec.intRange(1, CigaretteItem.MAX_BURN)).networkSynchronized(ByteBufCodecs.VAR_INT));
    public static final Supplier<DataComponentType<Integer>> COUNT =
            COMPONENTS.<Integer>registerComponentType("cigarette_count", builder -> builder
                    .persistent(Codec.intRange(0, CigarettePackItem.CAPACITY)).networkSynchronized(ByteBufCodecs.VAR_INT));
    public static final DeferredItem<CigaretteItem> CIGARETTE = ITEMS.register("cigarette",
            () -> new CigaretteItem(new Item.Properties().stacksTo(8)));
    public static final DeferredItem<CigarettePackItem> PACK = ITEMS.register("cigarette_pack",
            () -> new CigarettePackItem(new Item.Properties().stacksTo(1).component(COUNT, 0)));
    public static final Supplier<AttachmentType<ExhaleState>> EXHALE = ATTACHMENTS.register("exhale_ticks",
            () -> AttachmentType.builder(() -> new ExhaleState(0)).sync(ExhaleState.CODEC).build());
    static final Supplier<RecipeSerializer<CigaretteRecipe>> RECIPE =
            RECIPES.register("cigarette_crafting", CigaretteRecipe.Serializer::new);

    private CigarettesFeature() {}

    public static List<ItemStack> tabStacks(FeatureState state) {
        if (state == null || !state.allowsNew(Feature.CIGARETTES)) return List.of();
        var full = PACK.toStack();
        full.set(COUNT.get(), CigarettePackItem.CAPACITY);
        return List.of(CIGARETTE.toStack(), PACK.toStack(), full);
    }

    public static void register(IEventBus modBus) {
        COMPONENTS.register(modBus);
        ITEMS.register(modBus);
        ATTACHMENTS.register(modBus);
        RECIPES.register(modBus);
        ExtrasAddon.newRecipes(Feature.CIGARETTES, "cigarette", "cigarette_pack");
        modBus.addListener(SmokeOriginBridge::register);
        NeoForge.EVENT_BUS.addListener(ExhaleState::tick);
        NeoForge.EVENT_BUS.addListener(CigarettesFeature::refreshCrafters);
    }

    private static void refreshCrafters(FeatureState.Changed event) {
        // Vanilla caches misses as well as hits by input only. Invalidate as on a recipe reload.
        ((RecipeCacheAccess) CrafterCacheAccess.extras$recipes()).extras$manager().clear();
        for (var player : event.server.getPlayerList().getPlayers()) {
            if (player.containerMenu instanceof CrafterMenu menu) {
                menu.slotChanged(menu, 0, menu.getSlot(0).getItem());
                menu.broadcastChanges();
            }
        }
    }
}
