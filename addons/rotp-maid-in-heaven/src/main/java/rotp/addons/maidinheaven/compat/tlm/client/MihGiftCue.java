package rotp.addons.maidinheaven.compat.tlm.client;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.backpack.DiscBackpack;
import rotp.addons.maidinheaven.compat.tlm.hooks.TlmHooks;
import rotp.addons.maidinheaven.config.MihConfig;
import rotp.addons.maidinheaven.ops.MihOperations;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.standpower.StandInstance;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/**
 * How the owner learns he can give a Stand-less maid a job Stand: she asks, once, as he comes within reach of her with a
 * disc she may take in hand, and the disc says it after a rest of 1.5 s under the pointer. Both ask the rule the click
 * itself asks (MihOperations.giftable), so they never offer what the gift would refuse.
 */
public final class MihGiftCue {
    private static final String LINE = MaidInHeavenAddon.MOD_ID + ".gift.offer";
    private static final String HINT = MaidInHeavenAddon.MOD_ID + ".gift.hint";
    private static final Set<Integer> TOLD = new HashSet<>();
    private static final MihGiftRules.DiscHover HOVER = new MihGiftRules.DiscHover();

    private MihGiftCue() {}

    public static void onClientTick(ClientTickEvent.Post event) {
        HOVER.idle(Util.getMillis());
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null) {
            TOLD.clear();
            return;
        }
        if (player.tickCount % MihGiftRules.LOOK_TICKS != 0) {
            return;
        }
        Set<Integer> inCondition = new LinkedHashSet<>();
        if (holdsGiftable(player)) {
            for (Mob maid : minecraft.level.getEntitiesOfClass(Mob.class,
                    player.getBoundingBox().inflate(MihGiftRules.REACH), TlmHooks::isMaid)) {
                if (player.distanceToSqr(maid) <= MihGiftRules.REACH * MihGiftRules.REACH && gives(player, maid)) {
                    inCondition.add(maid.getId());
                }
            }
        }
        for (int id : MihGiftRules.entered(TOLD, inCondition)) {
            if (minecraft.level.getEntity(id) instanceof Mob maid) {
                minecraft.gui.getChat().addMessage(Component.translatable("chat.type.text", maid.getDisplayName(),
                        Component.translatable(LINE)));
            }
        }
    }

    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        TOLD.clear();
    }

    public static void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (!DiscBackpack.isStandDisc(stack)) {
            return;
        }
        StandInstance stand = StandDiscItem.getStandInstance(stack);
        if (stand == null || !MihGiftRules.discHint(MihConfig.ownerGift(),
                MihConfig.isJobStand(stand.getStandId()))) {
            return;
        }
        if (HOVER.shows(stack, Util.getMillis())) {
            event.getToolTip().add(Component.translatable(HINT).withStyle(ChatFormatting.GRAY));
        }
    }

    // a hand holds a disc some maid of his could take; the maid is asked about after this cheaper look
    private static boolean holdsGiftable(LocalPlayer player) {
        for (InteractionHand hand : InteractionHand.values()) {
            if (DiscBackpack.isStandDisc(player.getItemInHand(hand))) {
                return true;
            }
        }
        return false;
    }

    private static boolean gives(LocalPlayer player, Mob maid) {
        for (InteractionHand hand : InteractionHand.values()) {
            if (MihOperations.giftable(player, maid, player.getItemInHand(hand)) != null) {
                return true;
            }
        }
        return false;
    }
}
