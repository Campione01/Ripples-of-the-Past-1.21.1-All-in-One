package rotp.addons.maidinheaven.compat.tlm.client;

import com.github.tartaricacid.touhoulittlemaid.api.event.client.MaidContainerGuiEvent;
import com.github.tartaricacid.touhoulittlemaid.client.gui.entity.maid.AbstractMaidContainerGui;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;

import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.network.MihOpenBackpackPayload;
import rotp.addons.maidinheaven.ops.MihMaids;

final class MihBackpackButton {
    private static final String TAB_KEY = MaidInHeavenAddon.MOD_ID + ":backpack";

    private MihBackpackButton() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(MihBackpackButton::onMaidScreen);
    }

    private static void onMaidScreen(MaidContainerGuiEvent.Init event) {
        if (!TlmClientCompat.canShowBackpack()) {
            return;
        }
        AbstractMaidContainerGui<?> screen = event.getGui();
        EntityMaid maid = screen.getMaid();
        if (maid == null || screen instanceof MihBackpackScreen
                || !MihMaids.isOwner(maid, Minecraft.getInstance().player)) {
            return;
        }
        int maidId = maid.getId();
        event.addButton(TAB_KEY, new MihDiscTab(event.getLeftPos(), event.getTopPos(), false,
                pressed -> PacketDistributor.sendToServer(new MihOpenBackpackPayload(maidId))));
    }
}
