package rotp.addons.tusk.client.act1;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.function.IntFunction;
import javax.annotation.Nullable;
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
import rotp.addons.tusk.client.TuskSteelBars;
import rotp.addons.tusk.client.hole.Act3HoleClient;
import rotp.addons.tusk.client.spin.Act4SpinHud;
import rotp.addons.tusk.network.TuskRequestStatePayload;
import rotp.addons.tusk.state.TuskState;
import rotp.core.client.ClientGlobals;
import rotp.core.client.ui.UiLook;
import rotp.core.client.ui.hud_layout.HudAnchor;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.HudRef;
import rotp.core.client.ui.hud_layout.HudSpec;
import rotp.core.client.ui.hud_layout.Placement;
import rotp.core.client.ui.hud_power.BarMotion;
import rotp.core.client.ui.hud_power.BarReadout;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.powersystem.standpower.StandPower;

/** ACT1-3 on the client: arm poses, first-person hands, the nail HUD and the state resync (0.8.0 Act1ClientEvents). */
@EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT)
public final class Act1ClientEvents {
    private static final ResourceLocation HUD = TuskAddon.id("textures/gui/act1_nail_hud.png");
    private static final int SHOTS = NailHud.ACT1_SLOTS;
    // what the ACT1 shots and the nails did over the last ticks: the count of a full, still bar fades out
    private static final BarMotion SHOTS_MOTION = new BarMotion();
    private static final BarMotion NAILS_MOTION = new BarMotion();
    // never ticked: the layout editor's count, shown unless the bar numbers are off
    private static final BarMotion PREVIEW_MOTION = new BarMotion();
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
    public static void tickCounts(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) {
            return;
        }
        LocalPlayer player = mc.player;
        TuskState state = player != null && TuskAddon.isTuskUser(player) ? TuskAddon.state(player) : null;
        if (state != null && state.getAct() == TuskAddon.ACT_1) {
            SHOTS_MOTION.tick((float) shots(state) / SHOTS, false);
        } else {
            SHOTS_MOTION.reset();
        }
        int capacity = state != null ? state.holes().nailCapacity() : 0;
        if (state != null && state.getAct() != TuskAddon.ACT_1 && capacity > 0) {
            NAILS_MOTION.tick(Math.min(1.0F, (float) state.getNailCount() / capacity), false);
        } else {
            NAILS_MOTION.reset();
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
            boolean right = (state == null ? player.getMainArm() : state.getFiringArm()) == HumanoidArm.RIGHT;
            boolean both = state != null && (state.isShockwaving() || state.usesBothHands());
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
                ClientUtil.partialTick(player), stack, event.getMultiBufferSource(), event.getPackedLight());
        stack.popPose();
    }

    private static void hud(GuiGraphics gui, DeltaTracker delta) {
        TuskState state = hudState();
        if (state == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        int width = gui.guiWidth();
        int height = gui.guiHeight();
        int x = TuskHudLayout.x(width);
        int y = TuskHudLayout.nailsY(mc.gui, height);
        try (Placement p = HudLayout.place(gui, TuskHudLayout.NAIL_BAR, TuskHudLayout.nailBox(x, y,
                TuskHudLayout.countWidth(BarReadout.visibility(), mc.font.width(TuskHudLayout.COUNT_SAMPLE)),
                mc.font.lineHeight))) {
            if (!p.shown()) {
                return;
            }
            if (state.getAct() != TuskAddon.ACT_1) {
                renderNailCooldowns(gui, state, x, y);
                if (!p.moved()) {
                    TuskHudLayout.reserve(mc.gui, height, y - NailHud.CHARGE_OFFSET);
                }
                return;
            }
            renderShots(gui, x, y, slot -> NailHud.act1Cell(slot, state.goesNext(slot), state.getNailCooldown(slot),
                    state.getNailCooldownLength(slot)), shots(state), SHOTS_MOTION);
            if (!p.moved()) {
                TuskHudLayout.reserve(mc.gui, height, y - 1);
            }
        }
    }

    // ACT1 to ACT3 while the Stand is out; ACT4 draws its nails with its spin bar (Act4SpinHud)
    @Nullable
    private static TuskState hudState() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !player.isAlive() || player.isSpectator() || mc.options.hideGui) {
            return null;
        }
        StandPower power = StandPower.get(player);
        TuskState state = TuskAddon.state(player);
        if (power == null || !ClientGlobals.isStandRowShown(power.isSummoned()) || power.getPowerType() != TuskAddon.TUSK.get()
                || state == null || state.getAct() > TuskAddon.ACT_3) {
            return null;
        }
        return state;
    }

    // the nails ACT1 has: those grown, or while it charges those its burst has loaded
    private static int shots(TuskState state) {
        return state.isCharging() ? state.getChargeCount() : state.getNailCount();
    }

    private static void renderShots(GuiGraphics gui, int x, int y, IntFunction<NailHud.Cell> cells, int count,
            BarMotion motion) {
        gui.blit(HUD, x, y, 0, NailHud.V_EMPTY, NailHud.WIDTH, NailHud.HEIGHT);
        for (int i = 0; i < SHOTS; i++) {
            renderCell(gui, x, y, cells.apply(i));
        }
        for (int i = 1; i < SHOTS; i++) {
            int divider = x + i * NailHud.WIDTH / SHOTS;
            gui.fill(divider, y + 1, divider + 1, y + 4, 0x99001527);
        }
        renderCount(gui, x, y, count, SHOTS, motion);
    }

    private static void renderCell(GuiGraphics gui, int x, int y, NailHud.Cell cell) {
        if (cell.width() > 0) {
            gui.blit(HUD, x + cell.x(), y, cell.x(), cell.v(), cell.width(), NailHud.HEIGHT);
        }
    }

    // the layout editor's sample: three fingers just shot and growing back
    private static NailHud.Cell previewCell(int slot) {
        return NailHud.act1Cell(slot, slot < NailHud.SLOTS, slot < 3 ? 3 - slot : 0, 4);
    }

    // the core's number beside the bar (BarReadout) in the 0.8.x count's place, as the bar numbers setting has it
    private static void renderCount(GuiGraphics gui, int x, int y, int value, int max, BarMotion motion) {
        int alpha = BarReadout.alpha(BarReadout.visibility(), value >= max, motion.stillTicks());
        BarReadout.Tone tone = BarReadout.tone(value, max, 0.0F, motion);
        BarReadout.render(gui, Minecraft.getInstance().font, x + 187, y - 1, tone, value, max, NailHud.TEXT_COLOR,
                alpha);
    }

    /** The nail bar in the core's HUD layout: over the status bars, its own rows reserved while it is in place. */
    public static void registerLayout() {
        HudLayout.register(HudSpec.builder(TuskHudLayout.NAIL_BAR, TuskAddon.MOD_ID)
                .anchor(HudAnchor.above(HudRef.STATUS_TOP)).statusRow(HudRef.STATUS_TOP).tags("stand:tusk")
                .box(frame -> TuskHudLayout.nailBox(TuskHudLayout.x(frame.width()),
                        TuskHudLayout.nailsY(frame.height(), frame.leftHeight(), frame.rightHeight()),
                        TuskHudLayout.countWidth(BarReadout.visibility(), frame.textWidth(TuskHudLayout.COUNT_SAMPLE)),
                        frame.lineHeight()))
                .visible(() -> hudState() != null || Act4SpinHud.shown()).relevant(TuskHudLayout::tuskUser)
                .preview((graphics, frame, box) -> renderShots(graphics, box.x(), box.y() + NailHud.CHARGE_OFFSET,
                        Act1ClientEvents::previewCell, SHOTS - 3, PREVIEW_MOTION))
                .build());
    }

    // the nails keep the 0.8.x atlas in both looks (owner, 12-20); the new look draws the charge line in the core bars'
    // antique bronze
    public static void renderNailCooldowns(GuiGraphics gui, TuskState state, int x, int y) {
        gui.blit(HUD, x, y, 0, NailHud.V_EMPTY, NailHud.WIDTH, NailHud.HEIGHT);
        for (int i = 0; i < NailHud.SLOTS; i++) {
            renderCell(gui, x, y, NailHud.cell(i, state.availableHoleSlot(i), state.getNailCooldown(i),
                    state.getNailCooldownLength(i)));
        }
        renderCount(gui, x, y, state.getNailCount(), state.holes().nailCapacity(), NAILS_MOTION);
        if (state.isCharging()) {
            int charge = NailHud.chargeFill(state.getChargeTicks());
            if (!UiLook.classic()) {
                TuskSteelBars.charge(gui, x, y - NailHud.CHARGE_OFFSET, charge,
                        NailHud.chargeFull(state.getChargeTicks()));
                return;
            }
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
            registerLayout();
            Act3HoleClient.registerLayout();
        }

        private HudRegistration() {}
    }
}
