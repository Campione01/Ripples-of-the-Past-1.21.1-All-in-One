package rotp.addons.twoh;

import java.util.List;

import com.mojang.serialization.MapCodec;

import rotp.addons.twoh.item.DioDiaryItem;
import rotp.addons.twoh.item.DioDiaryItem.DiaryOwner;
import rotp.addons.twoh.item.DioDiaryItem.DiaryStar;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.CreativeModeTab.TabVisibility;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

public final class TwohItems {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(TheWorldOverHeavenAddon.MOD_ID);
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, TheWorldOverHeavenAddon.MOD_ID);
    private static final DeferredRegister<MapCodec<? extends ICondition>> CONDITIONS =
            DeferredRegister.create(NeoForgeRegistries.Keys.CONDITION_CODECS, TheWorldOverHeavenAddon.MOD_ID);
    /** The pages of the diary, TWOH's own or the one of an add-on that has them already. */
    private static final TagKey<Item> PAGES = TagKey.create(Registries.ITEM, TheWorldOverHeavenAddon.id("diary_pages"));

    public static final DeferredItem<DioDiaryItem> DIO_DIARY = ITEMS.registerItem("dio_diary", DioDiaryItem::new,
            new Item.Properties().stacksTo(1).rarity(Rarity.EPIC).fireResistant());
    public static final DeferredItem<Item> DIARY_PAGE = ITEMS.registerItem("diary_page", DiaryPage::new,
            new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<DiaryStar>> DIARY_STAR =
            COMPONENTS.registerComponentType("diary_star", builder -> builder
                    .persistent(DiaryStar.CODEC).networkSynchronized(DiaryStar.STREAM_CODEC));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<DiaryOwner>> DIARY_OWNER =
            COMPONENTS.registerComponentType("diary_owner", builder -> builder
                    .persistent(DiaryOwner.CODEC).networkSynchronized(DiaryOwner.STREAM_CODEC));

    static {
        CONDITIONS.register("config_enabled", () -> ConfigEnabled.CODEC);
    }

    private TwohItems() {}

    public static void register(IEventBus modBus) {
        COMPONENTS.register(modBus);
        ITEMS.register(modBus);
        CONDITIONS.register(modBus);
    }

    static void showDiary(BuildCreativeModeTabContentsEvent event) {
        ItemStack page = null;
        for (var shown : event.getParentEntries()) {
            if (shown.is(PAGES) && event.getSearchEntries().contains(shown)) page = shown;
        }
        if (page != null) event.insertAfter(page, DIO_DIARY.toStack(), TabVisibility.PARENT_AND_SEARCH_TABS);
        else event.accept(DIO_DIARY);
    }

    private record ConfigEnabled() implements ICondition {
        private static final MapCodec<ConfigEnabled> CODEC = MapCodec.unit(new ConfigEnabled());

        @Override
        public boolean test(IContext context) {
            return TwohConfig.COMMON.isLoaded() ? TwohConfig.CRAFTABLE_DIARY.get() : TwohConfig.CRAFTABLE_DIARY.getDefault();
        }

        @Override
        public MapCodec<? extends ICondition> codec() {
            return CODEC;
        }
    }

    private static final class DiaryPage extends Item {
        private DiaryPage(Properties properties) {
            super(properties);
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
            OptionalText.add(tooltip, Component.translatable("tooltip.rotp_twoh.diary_page").withStyle(ChatFormatting.GRAY));
        }
    }
}
