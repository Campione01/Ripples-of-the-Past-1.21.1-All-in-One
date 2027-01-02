package rotp.addons.twoh.client.blackhole;

import java.util.Locale;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.slf4j.Logger;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.blackhole.BlackHoleAim;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.LivingEntityRenderLayerContext;
import rotp.core.client.ClientTimeStopHandler;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * The charge in the caster's hands, before any hole exists (BLACKHOLE-FX.md 5.1, 5.1b, 5.2, 9): the dot between the
 * palms, taken each frame from the Stand's posed model, the release's flight to the target, and the aim marker the
 * caster alone sees. Driven by the backend's CHARGE and CANCEL phases and by the caster's synced action state: its
 * BUTTON_CHARGE phase holds the charge, a WINDUP after a full charge is the release. Each charge keeps its own clock,
 * which stops while the Stand (the caster with none) is frozen in stopped time. Render thread only.
 */
@OnlyIn(Dist.CLIENT)
final class BlackHoleCast {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** The palms' midpoint at full charge in the animation (anim/gate/r8-palms.json), model px: up, forward. */
    static final float PALMS_UP_PX = 20.16F;
    static final float PALMS_FORWARD_PX = 7.02F;
    /** The forearm's locator (left_item / right_item) to the palm, in the forearm's frame, model px (anim/tools/bh_probe.py). */
    static final float PALM_FROM_LOCATOR_Y_PX = 1.25F;
    static final float PALM_FROM_LOCATOR_Z_PX = 2.0F;
    /** A landed dot waits this long for the hole's OPEN before it goes. */
    private static final int LANDED_TIMEOUT_TICKS = 20;
    private static final int MISSING_TIMEOUT_TICKS = 40;
    /** The server's AIM wins over the client's own copy of the rule when they are this far apart. */
    private static final double AIM_DISAGREE = 1.0;

    enum Stage { CHARGING, CANCELLED, FLYING, LANDED }

    static final class Charge {
        final int casterId;
        int standId;
        int chargeTicks;
        float clock;
        float prevClock;
        Stage stage = Stage.CHARGING;
        float stageStart;
        float massAtCancel;
        float ringAtCancel;
        @Nullable EntityActionInstance action;
        Vec3 flightFrom = Vec3.ZERO;
        Vec3 flightTo = Vec3.ZERO;
        @Nullable Vec3 palms;
        long palmsFrame = Long.MIN_VALUE;
        float palmsGapPx;
        boolean palmsLogged;
        @Nullable Vec3 lastDot;
        /** Where a dot cancelled in flight shrinks away. */
        @Nullable Vec3 fixedDot;
        @Nullable Vec3 serverAim;
        boolean serverClamped;
        @Nullable String serverCode;
        long serverAimTick = Long.MIN_VALUE;
        boolean disagreeLogged;
        float yawDeg;
        int missingTicks;
        boolean frozen;
        @Nullable BlackHoleSounds.Loop loop;

        Charge(int casterId) {
            this.casterId = casterId;
        }

        float renderClock(float partial) {
            return prevClock + (clock - prevClock) * partial;
        }
    }

    private static final Int2ObjectOpenHashMap<Charge> CHARGES = new Int2ObjectOpenHashMap<>();
    private static long frame;
    private static boolean inLevel;

    private BlackHoleCast() {}

    // ---- the backend's phases ----

    static void charge(ClientLevel level, int casterId, int standId, long startGameTime, int chargeTicks) {
        Charge c = CHARGES.get(casterId);
        if (c == null || c.stage != Stage.CHARGING) {
            stopLoop(c);
            c = new Charge(casterId);
            CHARGES.put(casterId, c);
            c.clock = Math.max(0.0F, level.getGameTime() - startGameTime);
            c.prevClock = c.clock;
        }
        c.standId = standId;
        c.chargeTicks = chargeTicks > 0 ? chargeTicks : BlackHoleTimeline.CHARGE_TICKS;
        Entity caster = level.getEntity(casterId);
        if (c.loop == null && caster != null) {
            c.loop = BlackHoleSounds.start(BlackHoleSounds.CHARGE, caster, caster.position());
        }
    }

    static void cancel(int casterId) {
        Charge c = CHARGES.get(casterId);
        if (c != null && c.stage != Stage.CANCELLED) {
            toCancelled(c);
        }
    }

    /** The release seen another way than the action state (the isolate's fixture). */
    static void release(ClientLevel level, int casterId) {
        Charge c = CHARGES.get(casterId);
        if (c != null && c.stage == Stage.CHARGING) {
            toFlying(level, c);
        }
    }

    static void aim(int casterId, Vec3 centre, boolean clamped, @Nullable String code, long gameTime) {
        Charge c = CHARGES.get(casterId);
        if (c != null) {
            c.serverAim = centre;
            c.serverClamped = clamped;
            c.serverCode = code;
            c.serverAimTick = gameTime;
        }
    }

    /** The hole took over: the dot's work is done. */
    static void opened(int casterId) {
        Charge c = CHARGES.remove(casterId);
        stopLoop(c);
    }

    static void reset() {
        for (Charge c : CHARGES.values()) {
            stopLoop(c);
        }
        CHARGES.clear();
    }

    private static void stopLoop(@Nullable Charge c) {
        if (c != null && c.loop != null) {
            c.loop.stopNow();
            c.loop = null;
        }
    }

    private static void fadeLoop(Charge c) {
        if (c.loop != null && !c.loop.fadingOut()) {
            c.loop.fadeTo(0.0F, BlackHoleTimeline.CHARGE_LOOP_FADE_TICKS, true);
        }
    }

    private static void toCancelled(Charge c) {
        BlackHoleTimeline.Shape s = new BlackHoleTimeline.Shape();
        if (c.stage == Stage.FLYING || c.stage == Stage.LANDED) {
            BlackHoleTimeline.flyingDot(s);
            c.fixedDot = c.lastDot != null ? c.lastDot : c.flightTo;
        } else {
            BlackHoleTimeline.dot(s, c.clock);
        }
        c.massAtCancel = s.mass;
        c.ringAtCancel = s.ring;
        c.stage = Stage.CANCELLED;
        c.stageStart = c.clock;
        fadeLoop(c);
    }

    private static void toFlying(ClientLevel level, Charge c) {
        Entity caster = level.getEntity(c.casterId);
        Entity stand = c.standId >= 0 ? level.getEntity(c.standId) : null;
        c.flightFrom = c.lastDot != null ? c.lastDot : fallbackDot(caster, stand);
        c.flightTo = target(level, c, caster, stand, 1.0F).centre();
        c.stage = Stage.FLYING;
        c.stageStart = c.clock;
        fadeLoop(c);
    }

    // ---- the client tick ----

    static void tick(ClientLevel level) {
        var it = CHARGES.int2ObjectEntrySet().iterator();
        while (it.hasNext()) {
            Int2ObjectMap.Entry<Charge> entry = it.next();
            Charge c = entry.getValue();
            Entity caster = level.getEntity(c.casterId);
            Entity stand = c.standId >= 0 ? level.getEntity(c.standId) : null;
            if (caster == null) {
                if (++c.missingTicks > MISSING_TIMEOUT_TICKS) {
                    stopLoop(c);
                    it.remove();
                }
                continue;
            }
            c.missingTicks = 0;
            // as the hole it becomes: a steered Stand's own
            c.yawDeg = (stand instanceof StandEntity steered && steered.isManuallyControlled() ? stand : caster).getYRot();
            Entity body = stand != null ? stand : caster;
            c.frozen = ClientTimeStopHandler.isEntityVisuallyFrozen(body);
            c.prevClock = c.clock;
            if (!c.frozen) {
                c.clock += 1.0F;
            }
            if (c.loop != null && c.loop.isStopped()) {
                c.loop = null;
            }
            boolean done = switch (c.stage) {
                case CHARGING -> {
                    followAction(level, c, caster, stand);
                    yield false;
                }
                case CANCELLED -> c.clock - c.stageStart >= BlackHoleTimeline.CANCEL_TICKS;
                case FLYING -> {
                    if (c.clock - c.stageStart >= BlackHoleTimeline.BEAM_TICKS) {
                        c.stage = Stage.LANDED;
                        c.stageStart = c.clock;
                    }
                    yield false;
                }
                case LANDED -> c.clock - c.stageStart > LANDED_TIMEOUT_TICKS;
            };
            if (done) {
                stopLoop(c);
                it.remove();
            }
        }
    }

    /** BUTTON_CHARGE holds the charge; a WINDUP after a full charge is the release, an end before one is a cancel. */
    private static void followAction(ClientLevel level, Charge c, Entity caster, @Nullable Entity stand) {
        EntityActionInstance now = currentAction(stand);
        if (now == null) {
            now = currentAction(caster);
        }
        if (c.action == null) {
            if (now != null && now.getPhase() == ActionPhase.BUTTON_CHARGE && !now.isOver()) {
                c.action = now;
            }
            return;
        }
        EntityActionInstance held = c.action;
        if (now != null && now != held && now.getPhase() == ActionPhase.BUTTON_CHARGE && !now.isOver()) {
            // the same charge under a new instance (a resync)
            c.action = now;
            return;
        }
        boolean full = c.clock >= c.chargeTicks;
        if (!held.isOver() && (held.getPhase() == ActionPhase.WINDUP || held.getPhase() == ActionPhase.PERFORM)) {
            toFlying(level, c);
        } else if (held.isOver() || now != held) {
            if (full && (now == null || now.getPhase() != ActionPhase.BUTTON_CHARGE)) {
                toFlying(level, c);
            } else if (!full) {
                toCancelled(c);
            }
        }
    }

    @Nullable
    private static EntityActionInstance currentAction(@Nullable Entity e) {
        if (!(e instanceof LivingEntity living)) {
            return null;
        }
        EntityActionInstance a = LivingComponentAction.getCurEntityAction(living, PowerClass.STAND);
        return a != null ? a : LivingComponentAction.getCurEntityAction(living, null);
    }

    // ---- the palms, from the Stand's posed model ----

    static void beginFrame() {
        frame++;
    }

    static void setInLevel(boolean value) {
        inLevel = value;
    }

    /** Called from the core's living layer pass: the Stand being drawn, already posed, in this frame's world pass. */
    static void layer(LivingEntityRenderLayerContext context) {
        if (!inLevel || ClientRenderCompatibility.isIrisShadowPass() || CHARGES.isEmpty()) {
            return;
        }
        LivingEntity entity = context.entity();
        Charge c = null;
        for (Charge each : CHARGES.values()) {
            if (each.standId == entity.getId() && (each.stage == Stage.CHARGING || each.stage == Stage.CANCELLED)) {
                c = each;
                break;
            }
        }
        if (c == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        EntityRenderer<?> renderer = mc.getEntityRenderDispatcher().getRenderer(entity);
        if (!(renderer instanceof LivingEntityRenderer<?, ?> living) || !(living.getModel() instanceof ArmedModel armed)) {
            return;
        }
        Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        float partial = context.partialTick();
        PoseStack pose = context.poseStack();
        // an afterimage of the Stand is drawn elsewhere: only the pass at the Stand's own place counts
        Vector3f origin = pose.last().pose().transformPosition(0.0F, 0.0F, 0.0F, new Vector3f());
        Vec3 at = entity.getPosition(partial).subtract(camera);
        if (Math.hypot(origin.x - at.x, origin.z - at.z) > 0.05) {
            return;
        }
        Vector3f left = palm(armed, pose, HumanoidArm.LEFT);
        Vector3f right = palm(armed, pose, HumanoidArm.RIGHT);
        if (left.distanceSquared(right) < 1.0E-8F) {
            return;
        }
        c.palms = new Vec3((left.x + right.x) * 0.5 + camera.x, (left.y + right.y) * 0.5 + camera.y,
                (left.z + right.z) * 0.5 + camera.z);
        c.palmsGapPx = left.distance(right) * 16.0F;
        c.palmsFrame = frame;
        if (!c.palmsLogged && c.clock >= c.chargeTicks) {
            c.palmsLogged = true;
            Vec3 rel = c.palms.subtract(entity.getPosition(partial));
            LOGGER.info(String.format(Locale.ROOT, "Black hole: palms of %d at full charge %.2f px apart, midpoint "
                    + "%.3f %.3f %.3f from the Stand", entity.getId(), c.palmsGapPx, rel.x, rel.y, rel.z));
        }
    }

    private static Vector3f palm(ArmedModel armed, PoseStack pose, HumanoidArm arm) {
        pose.pushPose();
        armed.translateToHand(arm, pose);
        // the core's translateToHand ends with ItemInHandLayer's counter-offset: undo it, then the locator to the palm
        pose.translate((arm == HumanoidArm.LEFT ? 1.0F : -1.0F) / 16.0F, 0.5F, -0.125F);
        pose.translate(0.0F, PALM_FROM_LOCATOR_Y_PX / 16.0F, PALM_FROM_LOCATOR_Z_PX / 16.0F);
        Vector3f p = pose.last().pose().transformPosition(0.0F, 0.0F, 0.0F, new Vector3f());
        pose.popPose();
        return p;
    }

    /** The animation's palms point, from the Stand's body (the caster's when there is no Stand), for frames with no capture. */
    static Vec3 fallbackDot(@Nullable Entity caster, @Nullable Entity stand) {
        Entity body = stand != null ? stand : caster;
        if (body == null) {
            return Vec3.ZERO;
        }
        float yaw = body instanceof LivingEntity living ? living.yBodyRot : body.getYRot();
        double r = Math.toRadians(yaw);
        Vec3 forward = new Vec3(-Math.sin(r), 0.0, Math.cos(r));
        Vec3 base = body.getPosition(ClientUtil.partialTick(body));
        if (stand == null) {
            return base.add(0.0, body.getBbHeight() * 0.62, 0.0).add(forward.scale(0.7));
        }
        return base.add(0.0, PALMS_UP_PX / 16.0, 0.0).add(forward.scale(PALMS_FORWARD_PX / 16.0));
    }

    // ---- what a frame draws ----

    /** The dot's centre this frame, or null when the charge shows none. */
    @Nullable
    static Vec3 dotCentre(ClientLevel level, Charge c, float partial) {
        Entity caster = level.getEntity(c.casterId);
        Entity stand = c.standId >= 0 ? level.getEntity(c.standId) : null;
        Vec3 p = switch (c.stage) {
            case CHARGING, CANCELLED -> c.fixedDot != null ? c.fixedDot
                    : c.palms != null && c.palmsFrame == frame ? c.palms : fallbackDot(caster, stand);
            case FLYING -> {
                float k = BlackHoleTimeline.clamp01((c.renderClock(partial) - c.stageStart) / BlackHoleTimeline.BEAM_TICKS);
                yield c.flightFrom.add(c.flightTo.subtract(c.flightFrom).scale(k));
            }
            case LANDED -> c.flightTo;
        };
        c.lastDot = p;
        return p;
    }

    /** The shape of the dot of charge {@code c} this frame. */
    static void dotShape(Charge c, float partial, BlackHoleTimeline.Shape out) {
        float t = c.renderClock(partial);
        switch (c.stage) {
            case CHARGING -> BlackHoleTimeline.dot(out, t);
            case CANCELLED -> BlackHoleTimeline.cancelled(out, c.massAtCancel, c.ringAtCancel, t - c.stageStart);
            case FLYING, LANDED -> BlackHoleTimeline.flyingDot(out);
        }
    }

    /** The flight's progress 0..1 while flying, -1 otherwise. */
    static float flight(Charge c, float partial) {
        return c.stage == Stage.FLYING
                ? BlackHoleTimeline.clamp01((c.renderClock(partial) - c.stageStart) / BlackHoleTimeline.BEAM_TICKS) : -1.0F;
    }

    static Iterable<Charge> charges() {
        return CHARGES.values();
    }

    static boolean any() {
        return !CHARGES.isEmpty();
    }

    /** The target a release would use now: the shared rule (the server's own BlackHoleAim.compute), or the
     * server's last AIM when they disagree. */
    static BlackHoleAim.Target target(ClientLevel level, Charge c, @Nullable Entity caster, @Nullable Entity stand,
                                      float partial) {
        if (caster == null) {
            return new BlackHoleAim.Target(c.serverAim != null ? c.serverAim : Vec3.ZERO, c.serverClamped, 0.0F);
        }
        BlackHoleAim.Target local = BlackHoleAim.compute(level, caster, stand, partial);
        boolean fresh = c.serverAim != null && level.getGameTime() - c.serverAimTick <= 10;
        if (fresh && local.centre().distanceTo(c.serverAim) > AIM_DISAGREE) {
            if (!c.disagreeLogged) {
                c.disagreeLogged = true;
                LOGGER.info(String.format(Locale.ROOT, "Black hole: the client's aim is %.2f blocks from the server's AIM; "
                        + "the server's is used", local.centre().distanceTo(c.serverAim)));
            }
            return new BlackHoleAim.Target(c.serverAim, c.serverClamped, local.aimedDistance());
        }
        return local;
    }

    /** The marker shows to the caster while he charges, unless the server says the centre cannot hold a hole at all. */
    static boolean showsMarker(Charge c, int localPlayerId) {
        return c.casterId == localPlayerId && c.stage == Stage.CHARGING
                && !"OUTSIDE_WORLD".equals(c.serverCode) && !"NOT_LOADED".equals(c.serverCode);
    }
}
