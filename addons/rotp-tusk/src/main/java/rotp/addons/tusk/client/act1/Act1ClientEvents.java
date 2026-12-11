package rotp.addons.tusk.client.act1;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.MountedSkillClient;
import rotp.addons.tusk.client.TuskArmPoses;
import rotp.addons.tusk.client.TuskClientState;
import rotp.addons.tusk.client.TuskHudLayout;
import rotp.addons.tusk.client.hole.Act3HoleClient;
import rotp.addons.tusk.network.TuskRequestStatePayload;
import rotp.addons.tusk.state.TuskState;
import rotp.core.powersystem.standpower.StandPower;

/** ACT1-3 on the client: arm poses, first-person hands, the nail HUD and the state resync (0.8.0 Act1ClientEvents). */
@EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT)
public final class Act1ClientEvents {
    private static final ResourceLocation HUD = TuskAddon.id("textures/gui/act1_nail_hud.png");
    private static LocalPlayer syncPlayer;
    private static Object syncStandType;
    private static int stateRetryTicks;
    private static Act1HandModel normalArms;
    private static Act1HandModel slimArms;

    /** 0.8.0 ArmPose TUSK_NAIL_AIR_SLASH. */
    private static final TuskArmPoses.Transform AIR_SLASH = (model, part, entity, side, partial) ->
            NailAirSlashArmPose.third(part, model.head, entity, side, partial);

    /** 0.8.0 ArmPose TUSK_ACT1_AIM. */
    private static final TuskArmPoses.Transform AIM = (model, part, entity, side, partial) -> {
        part.xRot = (float) (-Math.PI / 2) + model.head.xRot;
        part.yRot = model.head.yRot + (side == HumanoidArm.RIGHT ? -0.12F : 0.12F);
        part.zRot = 0.0F;
        TuskState state = TuskAddon.state(entity);
        if (state != null && state.getAct() != TuskAddon.ACT_1) {
            Act2ArmRecoil.apply(part, side, state, partial);
        }
    };

    private static final TuskArmPoses.Transform EMPTY = (model, part, entity, side, partial) -> {};

    private Act1ClientEvents() {}

    @SubscribeEvent
    public static void cloned(ClientPlayerNetworkEvent.Clone event) {
        syncPlayer = null;
        syncStandType = null;
        stateRetryTicks = 0;
        PacketDistributor.sendToServer(TuskRequestStatePayload.INSTANCE);
    }

    @SubscribeEvent
    public static void retryState(ClientTickEvent.Post event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || Minecraft.getInstance().getConnection() == null) {
            syncPlayer = null;
            syncStandType = null;
            stateRetryTicks = 0;
            return;
        }
        StandPower power = StandPower.get(player);
        Object type = power != null ? power.getPowerType() : null;
        boolean changed = syncPlayer != player || syncStandType != type;
        syncPlayer = player;
        syncStandType = type;
        if (type != TuskAddon.TUSK.get()) {
            stateRetryTicks = 0;
            return;
        }
        TuskState state = TuskAddon.state(player);
        if (changed || state != null && !state.isStateSynced() && ++stateRetryTicks >= 20) {
            stateRetryTicks = 0;
            PacketDistributor.sendToServer(TuskRequestStatePayload.INSTANCE);
        }
    }

    @SubscribeEvent
    public static void pose(RenderPlayerEvent.Pre event) {
        AbstractClientPlayer player = (AbstractClientPlayer) event.getEntity();
        PlayerModel<AbstractClientPlayer> model = event.getRenderer().getModel();
        if (!TuskClientState.enabled(player)) {
            TuskArmPoses.clear(player);
            return;
        }
        float partial = event.getPartialTick();
        if (NailAirSlashEffects.active(player)) {
            boolean right = NailAirSlashEffects.arm(player) == HumanoidArm.RIGHT;
            TuskArmPoses.record(player, model, right ? AIR_SLASH : EMPTY, right ? EMPTY : AIR_SLASH, partial);
        } else if (Act3HoleClient.controlling(player)) {
            TuskArmPoses.record(player, model, EMPTY, EMPTY, partial);
        } else if (MountedSkillClient.intro(player)) {
            TuskArmPoses.record(player, model, MountedSkillClient.RIDER, MountedSkillClient.RIDER, partial);
        } else {
            TuskState state = TuskAddon.state(player);
            boolean act1 = state == null || state.getAct() == TuskAddon.ACT_1;
            boolean right = (act1 ? player.getMainArm() : state.getFiringArm()) == HumanoidArm.RIGHT;
            boolean both = state != null && (state.isShockwaving() || act1 && (state.getChargeCount() > 5
                    || state.getShotTicks() > 0 && state.getShotCount() > 5));
            TuskArmPoses.record(player, model, right || both ? AIM : null, !right || both ? AIM : null, partial);
        }
    }

    @SubscribeEvent
    public static void afterPlayer(RenderPlayerEvent.Post event) {
        TuskArmPoses.clear(event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void hands(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (!TuskClientState.enabled(player) || mc.getCameraEntity() != player) {
            return;
        }
        TuskState state = TuskAddon.state(player);
        if (state == null) {
            return;
        }
        event.setCanceled(true);
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (normalArms == null) {
            normalArms = new Act1HandModel(false);
            slimArms = new Act1HandModel(true);
        }
        PoseStack stack = event.getPoseStack();
        stack.pushPose();
        (player.getSkin().model() == PlayerSkin.Model.SLIM ? slimArms : normalArms).renderHands(player, state,
                event.getPartialTick(), stack, event.getMultiBufferSource(), event.getPackedLight());
        stack.popPose();
    }

    private static void hud(GuiGraphics gui, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !player.isAlive() || player.isSpectator() || mc.options.hideGui) {
            return;
        }
        StandPower power = StandPower.get(player);
        TuskState state = TuskAddon.state(player);
        if (power == null || !power.isSummoned() || power.getPowerType() != TuskAddon.TUSK.get() || state == null
                || state.getAct() > TuskAddon.ACT_3) {
            return;
        }
        int width = gui.guiWidth();
        int height = gui.guiHeight();
        int x = TuskHudLayout.x(width);
        int y = TuskHudLayout.nailsY(mc.gui, height);
        if (state.getAct() != TuskAddon.ACT_1) {
            renderNailCooldowns(gui, state, x, y);
            TuskHudLayout.reserve(mc.gui, height, y - NailHud.CHARGE_OFFSET);
            return;
        }
        int count = state.isCharging() ? (state.hasFired() ? 0 : state.getChargeCount()) : 20;
        gui.blit(HUD, x, y, 0, 71, 182, 5);
        int filled = count * 182 / 20;
        if (filled > 0) {
            gui.blit(HUD, x, y, 0, 86, filled, 5);
        }
        for (int i = 1; i < 20; i++) {
            int divider = x + i * 182 / 20;
            gui.fill(divider, y + 1, divider + 1, y + 4, 0x99001527);
        }
        gui.drawString(mc.font, count + "/20", x + 187, y - 1, 0x80C2F9, true);
        TuskHudLayout.reserve(mc.gui, height, y - 1);
    }

    public static void renderNailCooldowns(GuiGraphics gui, TuskState state, int x, int y) {
        gui.blit(HUD, x, y, 0, NailHud.V_EMPTY, NailHud.WIDTH, NailHud.HEIGHT);
        for (int i = 0; i < NailHud.SLOTS; i++) {
            NailHud.Cell cell = NailHud.cell(i, state.availableHoleSlot(i), state.getNailCooldown(i),
                    state.getNailCooldownLength(i));
            if (cell.width() > 0) {
                gui.blit(HUD, x + cell.x(), y, cell.x(), cell.v(), cell.width(), NailHud.HEIGHT);
            }
        }
        gui.drawString(Minecraft.getInstance().font, NailHud.count(state.getNailCount(), state.holes().nailCapacity()),
                x + 187, y - 1, NailHud.TEXT_COLOR, true);
        if (state.isCharging()) {
            int charge = NailHud.chargeFill(state.getChargeTicks());
            int line = NailHud.chargeFull(state.getChargeTicks()) ? NailHud.V_CHARGE_FULL : NailHud.V_CHARGE;
            for (int row = 0; row < 2; row++) {
                gui.blit(HUD, x, y - NailHud.CHARGE_OFFSET + row, 1, line, charge, 1);
            }
        }
    }

    @EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class HudRegistration {
        @SubscribeEvent
        public static void layers(RegisterGuiLayersEvent event) {
            event.registerAbove(VanillaGuiLayers.VEHICLE_HEALTH, TuskAddon.id("nail_status"), Act1ClientEvents::hud);
        }

        private HudRegistration() {}
    }
}
