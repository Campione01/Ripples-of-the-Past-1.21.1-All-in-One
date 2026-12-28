package rotp.addons.sbrextras.guns;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.FeatureState;

public final class GunEnchantments {
    public static final TagKey<Item> GUN = TagKey.create(Registries.ITEM, ExtrasAddon.id("gun"));
    public static final ResourceKey<Enchantment> DEADEYE = key("deadeye");
    public static final ResourceKey<Enchantment> KICKBACK = key("kickback");
    public static final ResourceKey<Enchantment> FAST_RELOAD = key("fast_reload");

    private GunEnchantments() {}

    private static ResourceKey<Enchantment> key(String path) {
        return ResourceKey.create(Registries.ENCHANTMENT, ExtrasAddon.id(path));
    }

    public static void register(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(GunEnchantments::refreshTables);
    }

    public static boolean isGunEnchantment(Holder<Enchantment> enchantment) {
        return enchantment.is(DEADEYE) || enchantment.is(KICKBACK) || enchantment.is(FAST_RELOAD);
    }

    // Existing enchantments remain active even while the server stops issuing new ones.
    public static boolean has(ItemStack stack, Level level, ResourceKey<Enchantment> key) {
        return stack.getEnchantmentLevel(level.registryAccess().holderOrThrow(key)) > 0;
    }

    private static void refreshTables(FeatureState.Changed event) {
        for (var level : event.server.getAllLevels()) {
            for (var player : level.players()) {
                if (player.containerMenu instanceof EnchantmentMenu table) {
                    var input = table.getSlot(0);
                    if (input.getItem().is(Items.BOOK) || input.getItem().getItem() instanceof GunItem) {
                        table.slotsChanged(input.container);
                        table.broadcastChanges();
                    }
                }
            }
        }
    }
}
