package rotp.addons.sbrextras.client.guns;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.CreativeModeTab.TabVisibility;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ComputeFovModifierEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.client.ExtrasClient;
import rotp.addons.sbrextras.guns.GunEnchantments;
import rotp.addons.sbrextras.guns.GunItem;
import rotp.addons.sbrextras.guns.GunItems;
import rotp.addons.sbrextras.guns.GunKind;
import rotp.addons.sbrextras.guns.GunState;
import rotp.addons.sbrextras.network.GunInputPayload;
import rotp.core.api.item.LivingHandUseBlockers;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;

@EventBusSubscriber(modid = ExtrasAddon.MOD_ID, value = Dist.CLIENT)
public final class GunClient {
    private static final long[] LAST_SHOT = {-1, -1};
    private static LocalPlayer owner;
    private static int focus;

    private GunClient() {}

    @EventBusSubscriber(modid = ExtrasAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        @SubscribeEvent
        public static void extensions(RegisterClientExtensionsEvent event) {
            event.registerItem(new GunPoses(), GunItems.REVOLVER.get(), GunItems.SHOTGUN.get(), GunItems.WINCHESTER_RIFLE.get());
        }

        @SubscribeEvent
        public static void creative(BuildCreativeModeTabContentsEvent event) {
            var state = ExtrasClient.current();
            if (event.getTabKey() == CreativeModeTabs.COMBAT) {
                GunItems.tabStacks(state).forEach(event::accept);
            }
            if (state != null && state.allowsNew(Feature.GUNS)) return;
            if (event.getTabKey() == CreativeModeTabs.INGREDIENTS || event.getTabKey() == CreativeModeTabs.SEARCH) {
                event.getParentEntries().stream().filter(GunClient::gunBook).toList()
                        .forEach(stack -> event.remove(stack, TabVisibility.PARENT_TAB_ONLY));
                event.getSearchEntries().stream().filter(GunClient::gunBook).toList()
                        .forEach(stack -> event.remove(stack, TabVisibility.SEARCH_TAB_ONLY));
            }
        }
    }

    private static boolean gunBook(ItemStack stack) {
        return stack.is(Items.ENCHANTED_BOOK) && EnchantmentHelper.getEnchantmentsForCrafting(stack).keySet()
                .stream().anyMatch(GunEnchantments::isGunEnchantment);
    }

    private static InteractionHand primary(LocalPlayer user) {
        return GunItem.primary(user);
    }

    @SubscribeEvent
    public static void attack(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameMode == null || mc.level == null || mc.player == null || !event.isAttack()) return;
        if (mc.player.getItemInHand(primary(mc.player)).getItem() instanceof GunItem && !mc.player.isSpectator()) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void input(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameMode == null || mc.level == null || mc.player == null) {
            owner = null;
            focus = 0;
            return;
        }
        LocalPlayer user = mc.player;
        if (owner != user) {
            owner = user;
            focus = 0;
            LAST_SHOT[0] = LAST_SHOT[1] = -1;
        }
        InteractionHand hand = primary(user);
        ItemStack stack = user.getItemInHand(hand);
        if (mc.screen != null || !mc.isWindowActive() || user.isSpectator() || !user.isAlive()
                || !(stack.getItem() instanceof GunItem)) {
            focus = 0;
            return;
        }
        boolean dual = GunItem.dual(user);
        // The keys are read past vanilla's and the core's own refusal of a click. The aim stays as it was.
        if (user.isHandsBusy() || !LivingHandUseBlockers.canUseHand(user, hand)
                && !(dual && LivingHandUseBlockers.canUseHand(user, InteractionHand.OFF_HAND))) {
            return;
        }
        boolean attack = mc.options.keyAttack.isDown();
        boolean variation = StandManualInput.isShiftHeld(user);
        InteractionHand alternate = variation ? GunItem.alternateHand(user) : null;
        focus = dual || GunItem.busy(user) ? 0 : Mth.clamp(focus + (attack && alternate == null ? 1 : -1), 0, 4);
        if (dual || alternate != null) {
            boolean click = mc.options.keyAttack.consumeClick();
            if (alternate != null && (click || attack)) {
                request(user, alternate, true, click);
            } else if (alternate == null && (click || attack && !variation)) {
                request(user, InteractionHand.OFF_HAND, false, click);
            }
        }
        for (var side : InteractionHand.values()) {
            ItemStack held = user.getItemInHand(side);
            GunState state = GunState.of(held);
            long last = state.lastShotTick();
            long age = mc.level.getGameTime() - last;
            if (held.getItem() instanceof GunItem item && last >= 0 && age >= 0 && age < 4
                    && last != LAST_SHOT[side.ordinal()] && mc.getCameraEntity() == user) {
                float amount = item.recoil(state);
                user.setYRot(user.getYRot() + (user.getRandom().nextFloat() - .5F) * amount * .5F);
                user.setXRot(Mth.clamp(user.getXRot() - amount, -90, 90));
                LAST_SHOT[side.ordinal()] = last;
            }
        }
    }

    private static void request(LocalPlayer player, InteractionHand hand, boolean alternate, boolean click) {
        var stack = player.getItemInHand(hand);
        GunItem gun = (GunItem) stack.getItem();
        if (LivingHandUseBlockers.canUseHand(player, hand) && !GunItem.busy(player) && (click || gun.ammo(stack) > 0
                && player.level().getGameTime() >= GunState.of(stack).cooldownEndTick())) {
            PacketDistributor.sendToServer(new GunInputPayload(hand, alternate));
        }
    }

    static float aim(LocalPlayer player, ItemStack stack, float partial) {
        if (GunItem.dual(player) || GunItem.busy(player)) return 0;
        long end = GunState.of(stack).aimEndTick();
        float release = end < 0 ? 0 : 1 - (player.level().getGameTime() - end + partial) / 4;
        float hold = player.isUsingItem() && player.getUseItem().is(stack.getItem())
                ? (player.getTicksUsingItem() + partial) / 4 : 0;
        return Mth.clamp(Math.max(focus * .25F, Math.max(hold, release)), 0, 1);
    }

    @SubscribeEvent
    public static void zoom(ComputeFovModifierEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameMode == null || mc.level == null || mc.player == null || event.getPlayer() != mc.player
                || mc.getCameraEntity() != mc.player || !mc.options.getCameraType().isFirstPerson()) return;
        ItemStack stack = mc.player.getItemInHand(primary(mc.player));
        if (stack.getItem() instanceof GunItem gun) {
            float zoom = gun.kind() == GunKind.WINCHESTER ? .4F : .3F;
            event.setNewFovModifier(event.getNewFovModifier() * (1 - zoom * aim(mc.player, stack, 0)));
        }
    }
}
