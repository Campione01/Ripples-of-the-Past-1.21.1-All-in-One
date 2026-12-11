package rotp.addons.tusk.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.core.client.input.InputHandler;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.NoSummonStandType;

/**
 * 0.8.0 ActChangeHud: after an ACT change the new ACT's Stand comes back summoned; once it is here (the entity and ACT
 * the server named, within 200 ticks) the Stand bar shows it again, as 0.8.0 called ActionsOverlayGui.onStandSummon.
 * A bar the player toggled to another power stays as it is.
 */
@EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT)
public final class ActChangeHud {
    private static final int WAIT_TICKS = 200;
    private static LocalPlayer owner;
    private static ClientLevel world;
    private static int entityId = -1;
    private static int act;
    private static int remaining;

    private ActChangeHud() {}

    /** TuskClientHooks.onActSummoned. */
    public static void summoned() {
        Minecraft minecraft = Minecraft.getInstance();
        int id = TuskClientHooks.lastSummonedEntityId;
        int nextAct = TuskClientHooks.lastSummonedAct;
        if (minecraft.player != null && minecraft.level != null && id >= 0
                && nextAct >= TuskAddon.ACT_1 && nextAct <= TuskAddon.ACT_4) {
            owner = minecraft.player;
            world = minecraft.level;
            entityId = id;
            act = nextAct;
            remaining = WAIT_TICKS;
        }
    }

    private static void clear() {
        owner = null;
        world = null;
        entityId = -1;
        remaining = 0;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (entityId < 0) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != owner || minecraft.level != world || !owner.isAlive() || --remaining <= 0
                || !TuskAddon.isTuskUser(owner)) {
            clear();
            return;
        }
        StandPower power = StandPower.get(owner);
        if (power != null && power.getSummonedStandEntity() instanceof TuskEntity stand && stand.getId() == entityId
                && stand.getAct() == act && !stand.isRemoved()) {
            InputHandler input = InputHandler.getInstance();
            NoSummonStandType.StandHud hud = input.getStandHud();
            if (hud.toggle() == null || hud.toggle() == PowerClass.STAND) {
                input.setStandHud(NoSummonStandType.StandHud.NONE);
            }
            clear();
        }
    }
}
