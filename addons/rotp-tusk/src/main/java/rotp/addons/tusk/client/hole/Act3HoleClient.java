package rotp.addons.tusk.client.hole;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.animation.AnimationDefinition;
import net.minecraft.client.animation.KeyframeAnimations;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.TuskClientState;
import rotp.addons.tusk.client.TuskHudLayout;
import rotp.addons.tusk.entity.NailHoleEntity;
import rotp.addons.tusk.state.HoleControl;
import rotp.addons.tusk.state.HoleRecall;
import rotp.addons.tusk.state.TuskState;
import rotp.addons.tusk.util.HoleSurfaceFrame;
import rotp.core.client.input.controlscheme.VariationKeyName;
import rotp.core.client.ui.UiLook;
import rotp.core.client.ui.hud_layout.HudAnchor;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.HudSpec;
import rotp.core.client.ui.hud_layout.HudStack;
import rotp.core.client.ui.hud_layout.HudTier;
import rotp.core.client.ui.hud_layout.Placement;
import rotp.core.client.ui.hud_power.PowerHud;
import rotp.core.client.ui.utils.CjkText;
import rotp.core.client.util.functions.ClientUtil;

/**
 * ACT3 hole control on the client: the camera at the piloted hole, the user's reach pose, the selection outline and
 * the control hint (0.8.0 Act3HoleClient). The movement input it sent is the backend's TuskHoleInputSender.
 */
@EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT)
public final class Act3HoleClient {
    private static final int HINT_COLOR = 0xE6C45B;
    private static Entity camera;
    private static NailHoleEntity piloted;
    private static CameraType previousView;
    private static int frameHole = -1;
    private static Direction frameNormal = Direction.UP;
    private static WrappedHint wrappedHint = new WrappedHint("", 0, 0, List.of());
    private static final Quaternionf SURFACE_FRAME = new Quaternionf();
    private static final Quaternionf TURN_FROM = new Quaternionf();
    private static double turnStarted;
    private static ClientLevel world;
    private static final Map<HumanoidModel<?>, Map<ModelPart, SavedPart>> POSES = new IdentityHashMap<>();
    private static final Map<UUID, PoseClock> CLOCKS = new HashMap<>();

    private Act3HoleClient() {}

    public static boolean recallSelected(@Nullable Entity entity) {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && entity != null && !entity.isRemoved() && entity == HoleRecall.selected(player);
    }

    public static boolean controlling(@Nullable LivingEntity user) {
        TuskState state = user != null ? TuskAddon.state(user) : null;
        return state != null && state.holes().active();
    }

    public static boolean selected(NailHoleEntity hole) {
        LocalPlayer player = Minecraft.getInstance().player;
        TuskState state = state();
        return player != null && state != null && state.getAct() == TuskAddon.ACT_3
                && TuskClientState.enabled(player) && HoleControl.selected(player) == hole;
    }

    public static boolean firstPerson() {
        return camera != null && Minecraft.getInstance().options.getCameraType().isFirstPerson();
    }

    @Nullable
    private static TuskState state() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null ? TuskAddon.state(player) : null;
    }

    private static void savePose(PlayerModel<?> m) {
        Map<ModelPart, SavedPart> saved = new IdentityHashMap<>();
        for (ModelPart part : parts(m)) {
            saved.put(part, new SavedPart(part.storePose(), part.xScale, part.yScale, part.zScale, part.visible));
        }
        POSES.put(m, saved);
    }

    private static ModelPart[] parts(PlayerModel<?> m) {
        return new ModelPart[] {m.head, m.hat, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg, m.jacket,
                m.rightSleeve, m.leftSleeve, m.rightPants, m.leftPants};
    }

    public static void restorePose(HumanoidModel<?> model) {
        Map<ModelPart, SavedPart> saved = POSES.remove(model);
        if (saved != null) {
            saved.forEach((part, pose) -> pose.restore(part));
        }
    }

    private static PoseClock activeClock(LivingEntity user, TuskState state) {
        PoseClock clock = CLOCKS.get(user.getUUID());
        if (clock == null || clock.level != user.level() || clock.exit >= 0.0 || clock.hole != state.holes().id()
                || clock.stage != state.holes().stage()) {
            PoseClock previous = clock;
            clock = new PoseClock(user, state);
            clock.retreat = previous != null && previous.level == user.level() && previous.exit < 0.0
                    && (previous.stage == 2 && clock.stage == 1 || previous.retreat && previous.stage == clock.stage);
            CLOCKS.put(user.getUUID(), clock);
        }
        return clock;
    }

    public static float upperEmergence(LivingEntity user, float partial) {
        TuskState state = TuskAddon.state(user);
        if (state == null || state.holes().stage() != 2) {
            return 0.0F;
        }
        PoseClock clock = activeClock(user, state);
        float t = Mth.clamp((float) (user.level().getGameTime() + partial - clock.start - 12.0) / 6.0F, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    /** The model post-setup: the reach-into-the-hole pose, or the ACT1 leap pose. */
    public static void applyPose(LivingEntity user, HumanoidModel<?> model) {
        if (!(model instanceof PlayerModel<?> m) || !(user instanceof Player)) {
            return;
        }
        if (HoleRecallVisuals.selfWarpEmerging(user) || !user.isAlive()) {
            CLOCKS.remove(user.getUUID());
            return;
        }
        float partial = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        TuskState state = TuskAddon.state(user);
        if (state != null && state.isNailLeaping()) {
            savePose(m);
            NailLeapPose.apply(m, state.getNailLeapTicks() + partial);
            return;
        }
        double now = user.level().getGameTime() + partial;
        boolean active = controlling(user);
        PoseClock clock = CLOCKS.get(user.getUUID());
        if (active) {
            clock = activeClock(user, state);
        } else {
            if (clock == null || clock.level != user.level()) {
                CLOCKS.remove(user.getUUID());
                return;
            }
            if (clock.exit < 0.0) {
                clock.exit = now;
            }
            if (now - clock.exit > 6.0) {
                CLOCKS.remove(user.getUUID());
                return;
            }
        }
        savePose(m);
        m.head.resetPose();
        m.body.resetPose();
        m.rightArm.resetPose();
        m.leftArm.resetPose();
        m.rightLeg.resetPose();
        m.leftLeg.resetPose();
        AnimationDefinition animation = clock.self ? RoundaboutHoleAnimations.FLATTEN
                : active ? RoundaboutHoleAnimations.RIGHT_ARM_ENTER : RoundaboutHoleAnimations.RIGHT_ARM_EXIT;
        double seconds = Math.max(0.0, now - (active ? clock.start : clock.exit)) * 0.05;
        if (clock.retreat && active) {
            if (seconds < 0.5714) {
                animation = RoundaboutHoleAnimations.FLATTEN;
                seconds = 0.5714 - seconds;
            } else {
                animation = RoundaboutHoleAnimations.RIGHT_ARM_ENTER;
                seconds = Math.min(seconds - 0.5714, animation.lengthInSeconds());
            }
        } else if (clock.self) {
            seconds = active ? Math.min(seconds, 0.5714) : 1.7714 + seconds;
        } else if (active) {
            seconds = Math.min(seconds, animation.lengthInSeconds());
        }
        KeyframeAnimations.animate(new Bones(m), animation, (long) (seconds * 1000.0), 1.0F, new Vector3f());
        if (clock.stage == 2 && active && seconds >= 0.5714) {
            m.head.visible = m.body.visible = m.rightArm.visible = m.leftArm.visible = false;
        }
        copy(m.hat, m.head);
        copy(m.jacket, m.body);
        copy(m.rightSleeve, m.rightArm);
        copy(m.leftSleeve, m.leftArm);
        copy(m.rightPants, m.rightLeg);
        copy(m.leftPants, m.leftLeg);
    }

    private static void copy(ModelPart to, ModelPart from) {
        to.copyFrom(from);
        to.xScale = from.xScale;
        to.yScale = from.yScale;
        to.zScale = from.zScale;
        to.visible = to.visible && from.visible;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterPlayer(RenderPlayerEvent.Post event) {
        restorePose(event.getRenderer().getModel());
    }

    private static void restore() {
        HoleRecall.clearClientSelection();
        Minecraft mc = Minecraft.getInstance();
        if (piloted != null) {
            piloted.localPilot(false);
        }
        piloted = null;
        if (camera != null) {
            if (mc.getCameraEntity() == camera) {
                mc.setCameraEntity(mc.player);
            }
            if (previousView != null) {
                mc.options.setCameraType(previousView);
            }
        }
        camera = null;
        previousView = null;
        world = null;
        frameHole = -1;
        SURFACE_FRAME.identity();
        TURN_FROM.identity();
        frameNormal = Direction.UP;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        restore();
        CLOCKS.clear();
        for (HumanoidModel<?> model : List.copyOf(POSES.keySet())) {
            restorePose(model);
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        CLOCKS.entrySet().removeIf(entry -> {
            PoseClock clock = entry.getValue();
            if (mc.level == null || clock.level != mc.level) {
                return true;
            }
            Player player = mc.level.getPlayerByUUID(entry.getKey());
            if (player == null || !player.isAlive()) {
                return true;
            }
            if (controlling(player)) {
                return false;
            }
            if (clock.exit < 0.0) {
                clock.exit = mc.level.getGameTime();
            }
            return mc.level.getGameTime() - clock.exit > 6.0;
        });
        maintain();
        TuskState state = state();
        if (state != null && state.holes().active() && state.holes().hole() != null) {
            state.holes().clientLook(logicalLook());
            HoleRecall.selected(mc.player);
        }
    }

    public static void refresh() {
        maintain();
    }

    private static void maintain() {
        Minecraft mc = Minecraft.getInstance();
        TuskState state = state();
        if (state == null || !state.holes().active() || !mc.player.isAlive() || mc.level != world && camera != null) {
            restore();
            return;
        }
        NailHoleEntity hole = state.holes().hole();
        if (hole == null) {
            return;
        }
        if (piloted != hole) {
            if (piloted != null) {
                piloted.localPilot(false);
            }
            piloted = hole;
        }
        piloted.localPilot(true);
        if (camera == null) {
            world = mc.level;
            camera = EntityType.MARKER.create(world);
            previousView = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        }
        mc.setCameraEntity(camera);
        updateCamera(mc.getTimer().getGameTimeDeltaPartialTick(false));
        Vec3 body = state.holes().anchor();
        mc.player.setPos(body.x, mc.player.getY(), body.z);
        mc.player.setDeltaMovement(0.0, mc.player.getDeltaMovement().y, 0.0);
    }

    /** Places the camera marker at the hole's eye point; vanilla's camera setup then reads it. */
    private static void updateCamera(float partial) {
        Minecraft mc = Minecraft.getInstance();
        TuskState state = state();
        if (camera == null || state == null || !state.holes().active()) {
            return;
        }
        NailHoleEntity hole = state.holes().hole();
        if (hole == null) {
            return;
        }
        updateFrame(hole, partial);
        double height = state.holes().stage() == 1 ? 0.6 : 0.6 + 0.35 * upperEmergence(mc.player, partial);
        Vec3 pos = hole.getPosition(ClientUtil.partialTick(hole)).add(HoleSurfaceFrame.rotate(renderFrame(partial), new Vec3(0.0, height, 0.0)));
        camera.setPos(pos);
        camera.xo = camera.xOld = pos.x;
        camera.yo = camera.yOld = pos.y;
        camera.zo = camera.zOld = pos.z;
        Vector3f angles = HoleSurfaceFrame.angles(viewRotation(partial), camera.getYRot());
        camera.setYRot(angles.y);
        camera.yRotO = camera.getYRot();
        camera.setXRot(angles.x);
        camera.xRotO = camera.getXRot();
    }

    private static double frameTime(float partial) {
        return Minecraft.getInstance().level.getGameTime() + partial;
    }

    private static Quaternionf renderFrame(float partial) {
        float t = (float) Math.max(0.0, Math.min(1.0, (frameTime(partial) - turnStarted) / 3.0));
        return new Quaternionf(TURN_FROM).slerp(SURFACE_FRAME, t);
    }

    private static Vec3 logicalLook() {
        LocalPlayer player = Minecraft.getInstance().player;
        return HoleSurfaceFrame.rotate(new Quaternionf(SURFACE_FRAME)
                .rotateY((float) Math.toRadians(-player.getYRot()))
                .rotateX((float) Math.toRadians(player.getXRot())), new Vec3(0.0, 0.0, 1.0));
    }

    private static Quaternionf viewRotation(float partial) {
        LocalPlayer player = Minecraft.getInstance().player;
        return renderFrame(partial).rotateY((float) Math.toRadians(-player.getViewYRot(partial)))
                .rotateX((float) Math.toRadians(player.getViewXRot(partial)));
    }

    private static void updateFrame(NailHoleEntity hole, float partial) {
        Direction next = hole.getSurfaceNormal();
        if (frameHole != hole.getId()) {
            frameHole = hole.getId();
            SURFACE_FRAME.set(HoleSurfaceFrame.turn(Direction.UP, next, new Vec3(0.0, 0.0, 1.0)));
            frameNormal = next;
            TURN_FROM.set(SURFACE_FRAME);
            turnStarted = frameTime(partial) - 3.0;
        } else if (frameNormal != next) {
            TURN_FROM.set(renderFrame(partial));
            SURFACE_FRAME.premul(HoleSurfaceFrame.turn(frameNormal, next,
                    HoleSurfaceFrame.rotate(SURFACE_FRAME, new Vec3(0.0, 0.0, 1.0)))).normalize();
            frameNormal = next;
            turnStarted = frameTime(partial);
        }
    }

    /**
     * The view turns with the hole's surface. 0.8.0 also pulled the third-person camera to 3.5 blocks; in 1.21.1
     * this event comes before the camera takes its position, so the vanilla third-person distance applies.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void cameraAngles(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        TuskState state = state();
        if (camera == null || mc.getCameraEntity() != camera || state == null || !state.holes().active()
                || state.holes().hole() == null) {
            return;
        }
        float partial = (float) event.getPartialTick();
        updateFrame(state.holes().hole(), partial);
        Quaternionf rotation = viewRotation(partial);
        state.holes().clientLook(logicalLook());
        if (mc.options.getCameraType() == CameraType.THIRD_PERSON_FRONT) {
            rotation.rotateY((float) Math.PI);
        }
        Vector3f angles = HoleSurfaceFrame.angles(rotation, event.getYaw());
        event.setYaw(angles.y);
        event.setPitch(angles.x);
        event.setRoll(angles.z);
    }

    @SubscribeEvent
    public static void hands(RenderHandEvent event) {
        if (camera == null) {
            return;
        }
        TuskState state = state();
        hidePlayerHands(event, Minecraft.getInstance().getCameraEntity() == camera,
                state != null && state.holes().armOnly());
    }

    private static void hidePlayerHands(RenderHandEvent event, boolean holeView, boolean armOnly) {
        // HoleBodyRenderer already draws the right arm. Neither vanilla hand belongs to this projection.
        if (holeView && armOnly) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void frame(RenderFrameEvent.Pre event) {
        if (Minecraft.getInstance().level == null || Minecraft.getInstance().player == null) {
            return;
        }
        maintain();
        updateCamera(event.getPartialTick().getGameTimeDeltaPartialTick(false));
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void click(InputEvent.InteractionKeyMappingTriggered event) {
        if (!controlling(Minecraft.getInstance().player)) {
            return;
        }
        PowerHud.AbilityHud hud = PowerHud.abilityHUDInstance;
        // a tap fires the quick nail, a hold charges the nail shot: both go on to the core's click input
        if (event.isAttack() && (hud.isAbilitySelected("tusk_quick_nail") || hud.isAbilitySelected("tusk_nail_shot"))) {
            return;
        }
        if (event.isUseItem() && (hud.isAbilitySelected("tusk_hole_control") || hud.isAbilitySelected("tusk_hole_enter")
                || hud.isAbilitySelected("tusk_hole_recall") || hud.isAbilitySelected("tusk_hole_mark"))) {
            return;
        }
        event.setCanceled(true);
        event.setSwingHand(false);
    }

    // a left click the Stand did not take must not reach vanilla: no swing or mining while looking out of a hole
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void unclaimedClick(InputEvent.InteractionKeyMappingTriggered event) {
        if (event.isAttack() && controlling(Minecraft.getInstance().player)) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    @SubscribeEvent
    public static void hud(RenderGuiEvent.Post event) {
        String key = hintKey();
        if (key != null) {
            TuskHudLayout.HintPlace place = TuskHudLayout.hintPlace(HudLayout.frame(), UiLook.classic());
            List<FormattedCharSequence> lines = hintLines(key, place);
            GuiGraphics g = event.getGuiGraphics();
            HudBox box = hintBox(place, lines);
            try (Placement p = HudLayout.place(g, TuskHudLayout.HOLE_HINT, box)) {
                if (p.shown()) {
                    drawHint(g, lines, box);
                }
            }
        }
    }

    @Nullable
    private static String hintKey() {
        Minecraft mc = Minecraft.getInstance();
        TuskState state = state();
        if (state == null || mc.options.hideGui) {
            return null;
        }
        if (!state.holes().active()) {
            return null;
        }
        return !state.holes().ready() ? "rotp_t.hole.preparing"
                : state.holes().stage() == 1 ? "rotp_t.hole.controls_arm" : "rotp_t.hole.controls_body";
    }

    private static Component hint(String key) {
        Minecraft mc = Minecraft.getInstance();
        Component hint = Component.translatable(key, VariationKeyName.get(),
                mc.options.keyJump.getTranslatedKeyMessage(), mc.options.keyTogglePerspective.getTranslatedKeyMessage(),
                MovementKeyNames.get());
        return hint;
    }

    /** The hint as last wrapped: a frame asks for it twice, to place it and to draw it. The classic look's room is its own. */
    private record WrappedHint(String text, int width, int room, List<FormattedCharSequence> lines) {}

    private static List<FormattedCharSequence> hintLines(String key, TuskHudLayout.HintPlace place) {
        Font font = Minecraft.getInstance().font;
        Component hint = hint(key);
        String text = hint.getString();
        int width = font.width(hint);
        if (wrappedHint.room() != place.room() || wrappedHint.width() != width || !wrappedHint.text().equals(text)) {
            wrappedHint = new WrappedHint(text, width, place.room(), CjkText.split(font, hint, place.room()));
        }
        return wrappedHint.lines();
    }

    // its default box: the core packs it under the boss bars instead of over them
    private static HudBox hintBox(TuskHudLayout.HintPlace place, List<FormattedCharSequence> lines) {
        Font font = Minecraft.getInstance().font;
        int width = 0;
        for (FormattedCharSequence line : lines) {
            width = Math.max(width, font.width(line));
        }
        return TuskHudLayout.hintBox(place, width, lines.size(), font.lineHeight);
    }

    private static void drawHint(GuiGraphics g, List<FormattedCharSequence> lines, HudBox box) {
        Font font = Minecraft.getInstance().font;
        int y = box.y();
        for (FormattedCharSequence line : lines) {
            g.drawCenteredString(font, line, box.x() + box.w() / 2, y, HINT_COLOR);
            y += font.lineHeight;
        }
    }

    public static void registerLayout() {
        HudLayout.register(HudSpec.builder(TuskHudLayout.HOLE_HINT, TuskAddon.MOD_ID)
                .anchor(HudAnchor.TOP_CENTRE).stack(HudStack.TOP_CENTRE, HudTier.PERSISTENT).tags("stand:tusk")
                .box(frame -> {
                    String key = hintKey();
                    TuskHudLayout.HintPlace place = TuskHudLayout.hintPlace(frame, UiLook.classic());
                    return hintBox(place, hintLines(key != null ? key : "rotp_t.hole.controls_body", place));
                })
                .visible(() -> hintKey() != null).relevant(TuskHudLayout::tuskUser)
                .preview((graphics, frame, box) -> drawHint(graphics, hintLines("rotp_t.hole.controls_body",
                        TuskHudLayout.hintPlace(frame, UiLook.classic())), box))
                .build());
    }

    private static final class Bones extends HierarchicalModel<LivingEntity> {
        private final ModelPart root;

        Bones(PlayerModel<?> m) {
            root = new ModelPart(List.of(), Map.of("head", m.head, "body", m.body, "right_arm", m.rightArm,
                    "left_arm", m.leftArm, "right_leg", m.rightLeg, "left_leg", m.leftLeg));
        }

        @Override
        public ModelPart root() {
            return root;
        }

        @Override
        public void setupAnim(LivingEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks,
                float netHeadYaw, float headPitch) {
        }
    }

    private static final class PoseClock {
        final Level level;
        final double start;
        double exit = -1.0;
        boolean retreat;
        final int hole;
        final boolean self;
        final int stage;

        PoseClock(LivingEntity user, TuskState state) {
            level = user.level();
            start = level.getGameTime() - state.holes().stageTicks();
            hole = state.holes().id();
            self = state.holes().stage() == 2;
            stage = state.holes().stage();
        }
    }

    private record SavedPart(PartPose pose, float x, float y, float z, boolean visible) {
        void restore(ModelPart part) {
            part.loadPose(pose);
            part.xScale = x;
            part.yScale = y;
            part.zScale = z;
            part.visible = visible;
        }
    }
}
