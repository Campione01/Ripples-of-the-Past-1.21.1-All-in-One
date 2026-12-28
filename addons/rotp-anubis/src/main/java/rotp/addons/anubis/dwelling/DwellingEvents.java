package rotp.addons.anubis.dwelling;

import java.util.List;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AnvilUpdateEvent;
import net.neoforged.neoforge.event.GrindstoneEvent;
import net.neoforged.neoforge.event.ItemAttributeModifierEvent;
import net.neoforged.neoforge.event.enchanting.GetEnchantmentLevelEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.furnace.FurnaceFuelBurnTimeEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.AnubisConfig;
import rotp.addons.anubis.AnubisLine;
import rotp.addons.anubis.api.Dwelling;
import rotp.addons.anubis.api.Outcome;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.breaking.Mending;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.host.Hosts;
import rotp.addons.anubis.ledger.SpiritLedger;

/** What the game does with stacks, for whichever sword the spirit lives in: no item class of ours stands behind them. */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID)
final class DwellingEvents {
    private static final List<DataComponentType<?>> OF_THE_EDGE = List.of(EnchantmentEffectComponents.DAMAGE,
            EnchantmentEffectComponents.ARMOR_EFFECTIVENESS, EnchantmentEffectComponents.KNOCKBACK,
            EnchantmentEffectComponents.POST_ATTACK, EnchantmentEffectComponents.EQUIPMENT_DROPS);
    /** SlashBlade's stand works on a blade by making a new one: the spirit would be gone. */
    private static final String REMAKES_WHAT_HANGS_ON_IT = "slashblade";

    private DwellingEvents() {}

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            if ((event.getServer().getTickCount() + player.getId()) % Dwellings.LOOK_EVERY_TICKS == 0) {
                Dwellings.look(player);
            }
        }
        if (SpiritLedger.get(event.getServer()).tick(System.currentTimeMillis(), AnubisConfig.settings().goesBackAfterHours())) {
            Dwellings.goBack(event.getServer());
        }
    }

    /** Cancelled, a thrown item is gone for the game: {@code Grips.letsThrow} has it back in the hand by then. */
    @SubscribeEvent
    static void onToss(ItemTossEvent event) {
        if (event.getPlayer() instanceof ServerPlayer player && !Grips.letsThrow(player, event.getEntity().getItem())) {
            event.setCanceled(true);
        }
    }

    /** While the Stand has the blade, neither what is left with the holder nor the copy in the Stand's hand is a weapon. */
    @SubscribeEvent
    static void onAttributes(ItemAttributeModifierEvent event) {
        if (SwordStacks.isLent(event.getItemStack()) || SwordStacks.isDisplay(event.getItemStack())) {
            event.clearModifiers();
        }
    }

    /** Without the edge there is nothing for an enchanted edge to do, and no curse makes the spirit vanish with the dead. */
    @SubscribeEvent
    static void onEnchantments(GetEnchantmentLevelEvent event) {
        ItemStack stack = event.getStack();
        if (SwordStacks.isLent(stack) || !Hosts.kindOf(stack).isBare(stack)) {
            event.getEnchantments().removeIf(enchantment -> OF_THE_EDGE.stream().anyMatch(enchantment.value().effects()::has));
        }
        if (Dwelling.of(stack) != null) {
            event.getEnchantments().removeIf(enchantment ->
                    enchantment.value().effects().has(EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP));
        }
    }

    /**
     * In the first slot it is the sword that is worked on and stays what it is; in the second it would be used up, unless both are
     * halves of one blade.
     */
    @SubscribeEvent
    static void onAnvil(AnvilUpdateEvent event) {
        if (Dwelling.of(event.getRight()) != null && !Mending.fitTogether(event.getLeft(), event.getRight())) {
            event.setCanceled(true);
        }
    }

    /** One sword alone keeps everything but its enchantments; of two, one is used up. */
    @SubscribeEvent
    static void onGrindstone(GrindstoneEvent.OnPlaceItem event) {
        ItemStack top = event.getTopItem();
        ItemStack bottom = event.getBottomItem();
        if (!top.isEmpty() && !bottom.isEmpty() && (Dwelling.of(top) != null || Dwelling.of(bottom) != null)) {
            event.setCanceled(true);
        }
    }

    /** Even a wooden one. */
    @SubscribeEvent
    static void onFuel(FurnaceFuelBurnTimeEvent event) {
        if (Dwelling.of(event.getItemStack()) != null) {
            event.setBurnTime(0);
        }
    }

    @SubscribeEvent
    static void onHang(PlayerInteractEvent.EntityInteract event) {
        if (event.getTarget() instanceof ItemFrame frame && Dwelling.of(event.getItemStack()) != null
                && BuiltInRegistries.ENTITY_TYPE.getKey(frame.getType()).getNamespace().equals(REMAKES_WHAT_HANGS_ON_IT)) {
            Outcome.refused(AnubisLine.WILL_NOT_HANG.text()).tell(event.getEntity());
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
        }
    }
}
