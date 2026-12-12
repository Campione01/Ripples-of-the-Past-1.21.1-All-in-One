package rotp.addons.bnrwk.client;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import rotp.addons.bnrwk.BnrwkAddon;
import rotp.addons.bnrwk.entity.ClockBombEntity;

/** A clock pin on the local player: how to hold its fuse, with the Use key as bound, then that it is held (FuseHint). */
@EventBusSubscriber(modid = BnrwkAddon.MOD_ID, value = Dist.CLIENT)
public final class FuseHintClient {
    private static FuseHint.State shown = FuseHint.State.NONE;
    private static int age;

    private FuseHintClient() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.gameMode == null) {
            shown = FuseHint.State.NONE;
            return;
        }
        boolean attached = false;
        boolean held = false;
        for (ClockBombEntity bomb : mc.level.getEntitiesOfClass(ClockBombEntity.class,
                mc.player.getBoundingBox().inflate(3.0D), bomb -> bomb.isAttachedTo(mc.player))) {
            attached = true;
            held |= bomb.isHeld();
        }
        FuseHint.State now = FuseHint.state(attached, held);
        age++;
        if (FuseHint.show(shown, now, age)) {
            mc.gui.setOverlayMessage(Component.translatable(FuseHint.key(now),
                    mc.options.keyUse.getTranslatedKeyMessage()), false);
            age = 0;
        }
        shown = now;
    }
}
