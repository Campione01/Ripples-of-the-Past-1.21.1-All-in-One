package rotp.addons.twoh.client.fx;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.TwohCastPoses;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.client.canonfx.overwrite.real.FlameStance;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.core.api.client.animation.AddonPlayerAnimations.PlayerAnimationState;
import rotp.core.api.client.animation.AddonStandAnimations.StandAnimationState;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.WorldRenderBuffers;
import rotp.core.client.entityanim.AnimationLoader;
import rotp.core.client.entityanim.AnimationSet;
import rotp.core.client.entityanim.RotpAnimDefinition;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.standpower.entity.StandEntity;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import virtuoel.pehkui.util.ScaleUtils;

/**
 * In their own Dark Dimension the user offers the whole Saint's Corpse. Gold motes rise as the parts circle
 * and enter the breast. The press at tick 48 brings four ticks of warm light, then the aura breaks out.
 * The awakening at evolution is the end of that alone, without parts or motes: the user crosses their arms and flings them
 * open, with the same flash and the aura's burst, and the Stand that has just come folds its own behind them.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class AscensionFx {
    private static final Clip RITE_USER = Clip.of("ascension_user");
    private static final Clip AWAKENING_USER = Clip.of("awakening_user");
    private static final Clip AWAKENING_STAND = Clip.of("awakening_stand");
    private static final int MOTE_GOLD = 0xF3D77A;
    private static final float MOTE_START_BELOW_CENTRE_BLOCKS = 0.15F;
    private static final float MOTE_START_RADIUS_BLOCKS = 0.7F;
    private static final int MOTES_FROM = 4;
    private static final int TICKS_A_MOTE = 2;
    private static final int MOTE_TICKS = 18;
    /** The highest end at the user's breast, well under their eyes. */
    private static final double MOTES_UP_BLOCKS = 0.5;
    private static final float MOTE_BLOCKS = 1F / 16F;
    /** So far to each side of the user's middle a mote before them would cover them, their arms as well, in blocks. */
    private static final double BODY_ASIDE = 0.6;
    private static final double BODY_EDGE = 0.3;
    /** An eye nearer to the user's middle than this is their own. */
    private static final double OWN_EYES_BLOCKS = 0.5;
    /** The aura as it breaks out, against the usual one. */
    private static final float AURA_LONGER = 0.25F;
    private static final float AURA_FULLER = 0.10F;
    /** A Stand that has been here longer than this has not come out for the rite: its user's aura was up. */
    private static final int STAND_WAS_OUT_TICKS = 5;
    private static final int AFTER_THE_RITE_TICKS = 20;
    private static final float FEET_RING_FADE_TICKS = 6F;
    private static final List<Effect> ACTIVE = new ArrayList<>();

    /** A clip that is alone in the file of its name. */
    private record Clip(ActionAnimIdentifier id, ResourceLocation set) {
        static Clip of(String name) {
            return new Clip(new ActionAnimIdentifier(name, 0, false), TheWorldOverHeavenAddon.id(name));
        }

        boolean plays(float tick) {
            AnimationSet file = AnimationLoader.getInstance().getAnimSet(set);
            RotpAnimDefinition clip = file != null ? file.getNamedAnim(id) : null;
            return clip != null && tick >= 0 && tick <= clip.lengthInSeconds * 20F;
        }
    }

    /**
     * @param auraWasUp     before it began
     * @param standHasMoved a move of the Stand has ended the pose it has at an awakening
     */
    private record Effect(int userId, int standId, long start, int duration, boolean rite, boolean auraWasUp, boolean standHasMoved) {
        Effect withStandMoved() {
            return new Effect(userId, standId, start, duration, rite, auraWasUp, true);
        }

        float sinceStart(float partialTick) {
            return now() - start + partialTick;
        }

        /** The rite's clock; an awakening begins as the arms cross. */
        float tick(float partialTick) {
            return sinceStart(partialTick) + (rite ? 0 : AscensionRelics.T_ARMS_CROSS);
        }

        int flashAt() {
            return rite ? Math.max(0, duration - 12) : AscensionRelics.T_PRESS;
        }

        /** The tick after which nothing of it is left. */
        int over() {
            return rite ? duration + AFTER_THE_RITE_TICKS : AscensionRelics.T_AURA_USUAL;
        }
    }

    private AscensionFx() {}

    /**
     * rotp_twoh:ascension_fx
     *
     * @param rite the rite of the whole corpse; false: the awakening of the Stand
     */
    public static void start(int userId, int standId, long startGameTime, int durationTicks, boolean rite) {
        Minecraft mc = Minecraft.getInstance();
        Entity stand = mc.level != null ? mc.level.getEntity(standId) : null;
        ACTIVE.removeIf(effect -> effect.userId() == userId);
        ACTIVE.add(new Effect(userId, standId, startGameTime, Math.max(20, durationTicks), rite,
                stand != null && stand.tickCount > STAND_WAS_OUT_TICKS, false));
    }

    public static void reset() {
        ACTIVE.clear();
    }

    @Nullable
    public static PlayerAnimationState userAnimation(Player user, float partialTick) {
        for (Effect effect : ACTIVE) {
            if (effect.userId() != user.getId()) {
                continue;
            }
            float tick = effect.sinceStart(partialTick);
            Clip clip = effect.rite() ? RITE_USER : AWAKENING_USER;
            return tick <= effect.duration() && !user.isPassenger() && !user.isRemoved() && clip.plays(tick)
                    ? new PlayerAnimationState(clip.set(), clip.id().name(), tick) : null;
        }
        return null;
    }

    /** At an awakening the Stand has no action, so that its user may use it at once: its first move ends this pose. */
    @Nullable
    public static StandAnimationState standAnimation(StandEntity stand, float partialTick) {
        for (int i = 0; i < ACTIVE.size(); i++) {
            Effect effect = ACTIVE.get(i);
            if (effect.rite() || effect.standHasMoved() || effect.standId() != stand.getId()) {
                continue;
            }
            LivingEntity user = stand.getUser();
            if (user == null) {
                return null;
            }
            if (TwohCastPoses.busy(stand, user)) {
                ACTIVE.set(i, effect.withStandMoved());
                return null;
            }
            float tick = effect.sinceStart(partialTick);
            return AWAKENING_STAND.plays(tick)
                    ? new StandAnimationState(AWAKENING_STAND.set(), AWAKENING_STAND.id().name(), tick) : null;
        }
        return null;
    }

    /** How much of the Dark Dimension's own ring at its user's feet there is, 0 to 1: it makes way for the rite. */
    public static float feetRing(int userId, float partialTick) {
        for (Effect effect : ACTIVE) {
            if (effect.userId() == userId && effect.rite()) {
                float tick = effect.tick(partialTick);
                float gone = tick / FEET_RING_FADE_TICKS;
                float back = (effect.over() - tick) / FEET_RING_FADE_TICKS;
                return 1F - Mth.clamp(Math.min(gone, back), 0F, 1F);
            }
        }
        return 1F;
    }

    /** How much of a user's own aura there is, 0 to 1: none in the rite until the burst, 1 for everybody else. */
    public static float aura(int userId, float partialTick) {
        for (Effect effect : ACTIVE) {
            if (effect.userId() == userId) {
                float tick = effect.tick(partialTick);
                return Math.max(AscensionRelics.aura(tick), effect.auraWasUp() ? AscensionRelics.auraLeft(tick) : 0F);
            }
        }
        return 1F;
    }

    /** How that aura stands while it is larger than usual, after the burst; null for as usual. */
    @Nullable
    public static FlameStance auraStance(int userId, float partialTick) {
        for (Effect effect : ACTIVE) {
            float tick = effect.tick(partialTick);
            if (effect.userId() == userId && tick >= AscensionRelics.T_BURST && tick < AscensionRelics.T_AURA_USUAL) {
                float larger = AscensionRelics.auraLarger(tick);
                return FlameStance.of(0F).withLength(1F + AURA_LONGER * larger).withWidth(1F + AURA_FULLER * larger);
            }
        }
        return null;
    }

    /** The clip and the relics share the user's clock, including the current fraction of a tick. {@code rite}: else the awakening. */
    public record Live(Player user, double tick, AscensionRelics.Pose pose, boolean rite) {}

    /** Something of an ascension may still draw (cheap). */
    public static boolean running() {
        return !ACTIVE.isEmpty();
    }

    /** Whether this user's arms cross before their face at this moment, in the rite or at the awakening. */
    public static boolean armsCross(int userId, float partialTick) {
        for (Effect effect : ACTIVE) {
            if (effect.userId() == userId) {
                float tick = effect.tick(partialTick);
                return tick >= AscensionRelics.T_ARMS_CROSS && tick < AscensionRelics.T_BURST;
            }
        }
        return false;
    }

    /** The last burst can outlive the clip. */
    public static List<Live> live(float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        List<Live> out = new ArrayList<>();
        if (mc.level == null) {
            return out;
        }
        for (Effect effect : ACTIVE) {
            double tick = effect.tick(partialTick);
            if (tick < 0 || tick > effect.over()) {
                continue;
            }
            if (mc.level.getEntity(effect.userId()) instanceof Player user) {
                float drawn = ClientUtil.partialTick(user);
                float yaw = Mth.rotLerp(drawn, user.yBodyRotO, user.yBodyRot);
                float scale = user.getScale();
                out.add(new Live(user, tick, new AscensionRelics.Pose(user.getPosition(drawn), yaw,
                        scale * ScaleUtils.getModelWidthScale(user, drawn),
                        scale * ScaleUtils.getModelHeightScale(user, drawn)), effect.rite()));
            }
        }
        return out;
    }

    private static long now() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null ? mc.level.getGameTime() : 0L;
    }

    private static Vec3 centre(Effect effect) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.level.getEntity(effect.userId()) instanceof Player user)) {
            return null;
        }
        return user.getPosition(ClientUtil.partialTick(user)).add(0, user.getBbHeight() * 0.55, 0);
    }

    private static float moteRadius(int born) {
        float grow = Math.min(1F, born / 20F);
        return MOTE_START_RADIUS_BLOCKS + MOTE_START_RADIUS_BLOCKS * (1 - (1 - grow) * (1 - grow));
    }

    /**
     * A mote of gold rising beside the user.
     *
     * @param large twice as large as the others
     * @param much  how much of it there is, 0 to 1
     */
    public record Mote(Vec3 at, boolean large, float much) {}

    /** The motes that are in the air, for either style; none before the user as seen from {@code eye}. */
    public static List<Mote> motes(Vec3 eye, float partialTick) {
        List<Mote> out = new ArrayList<>();
        if (Minecraft.getInstance().level == null) {
            return out;
        }
        for (Effect effect : ACTIVE) {
            float tick = effect.tick(partialTick);
            Vec3 c = centre(effect);
            if (!effect.rite() || c == null) {
                continue;
            }
            for (int born = MOTES_FROM; born < effect.flashAt() && born <= tick; born += TICKS_A_MOTE) {
                float age = (tick - born) / MOTE_TICKS;
                if (age >= 1) {
                    continue;
                }
                double a = AscensionRelics.hash2(born, effect.userId(), 811) * Math.PI * 2;
                double up = MOTES_UP_BLOCKS * (0.6 + 0.4 * AscensionRelics.hash2(born, effect.userId(), 812)) * age;
                float r = moteRadius(born);
                Vec3 at = c.add(Math.cos(a) * r, up - MOTE_START_BELOW_CENTRE_BLOCKS, -Math.sin(a) * r);
                float much = (float) Math.sin(Math.PI * age) * besideTheUser(eye, c, at);
                if (much > 0.01F) {
                    out.add(new Mote(at, born / TICKS_A_MOTE % 3 == 0, much));
                }
            }
        }
        return out;
    }

    /** 1 for what is seen beside the user or behind them, 0 for what would lie on them. */
    private static float besideTheUser(Vec3 eye, Vec3 user, Vec3 at) {
        double x = user.x - eye.x;
        double z = user.z - eye.z;
        double far = Math.hypot(x, z);
        if (far < OWN_EYES_BLOCKS || (at.x - user.x) * x + (at.z - user.z) * z >= 0) {
            return 1F;
        }
        double aside = Math.abs((at.x - user.x) * z - (at.z - user.z) * x) / far;
        return (float) Mth.clamp((aside - BODY_ASIDE) / BODY_EDGE, 0.0, 1.0);
    }

    /** Each client tick: old effects dropped. */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            ACTIVE.clear();
            return;
        }
        for (Iterator<Effect> it = ACTIVE.iterator(); it.hasNext();) {
            Effect effect = it.next();
            if (effect.tick(0F) > effect.over() || now() - effect.start() < -40) {
                it.remove();
            }
        }
    }

    /**
     * The parts of the corpse at AFTER_BLOCK_ENTITIES, before water and glass. While the realistic step draws, RealAscension
     * does it at the same stage, before the depth is copied that its light asks.
     */
    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (ACTIVE.isEmpty() || event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES
                || ClientRenderCompatibility.isIrisShadowPass() || RealFx.draws(RealFx.Item.ASCENSION)) {
            return;
        }
        PoseStack.Pose pose = event.getPoseStack() == null ? new PoseStack().last() : event.getPoseStack().last();
        renderRelics(FxDraw.Ctx.of(Minecraft.getInstance().renderBuffers().bufferSource(), pose, event.getCamera()),
                event.getPartialTick().getGameTimeDeltaPartialTick(false), true);
    }

    /** {@code steps}: grown in steps, as the pixel look has it. In the light their user stands in, as what they hold is. */
    static void renderRelics(FxDraw.Ctx ctx, float partialTick, boolean steps) {
        Minecraft mc = Minecraft.getInstance();
        for (Live live : live(partialTick)) {
            if (live.rite()) {
                AscensionClassic.relics(WorldRenderBuffers.ordered(mc.renderBuffers().bufferSource()), ctx,
                        AscensionRelics.relics(live.tick(), live.pose(), steps),
                        mc.getEntityRenderDispatcher().getPackedLightCoords(live.user(), partialTick));
            }
        }
    }

    /**
     * Over a shader pack the classic light and motes come after its final picture and the realm's paint, where the realistic
     * light comes too: before them the pack darkens added light, and the paint lies over what is left of it.
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onRenderOverPack(RenderLevelStageEvent event) {
        if (ACTIVE.isEmpty() || event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || !overPack()
                || ClientRenderCompatibility.isIrisShadowPass()) {
            return;
        }
        Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
        var view = RenderSystem.getModelViewStack();
        view.pushMatrix();
        view.identity().mul(event.getModelViewMatrix());
        RenderSystem.applyModelViewMatrix();
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(event.getProjectionMatrix(), VertexSorting.DISTANCE_TO_ORIGIN);
        try {
            renderWorld(new PoseStack(), event.getCamera(), event.getPartialTick().getGameTimeDeltaPartialTick(false));
        }
        finally {
            RenderSystem.restoreProjectionMatrix();
            view.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    public static boolean overPack() {
        return ClientRenderCompatibility.snapshot().irisShaderPackInUse();
    }

    /** The classic light and motes after translucency. RealAscension draws them in the realistic style. */
    public static void renderWorld(PoseStack poseStack, Camera camera, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (ACTIVE.isEmpty() || mc.level == null || RealFx.draws(RealFx.Item.ASCENSION)) {
            return;
        }
        MultiBufferSource.BufferSource buffers = WorldRenderBuffers.ordered(mc.renderBuffers().bufferSource());
        Vec3 cam = camera.getPosition();
        FxDraw.Ctx ctx = FxDraw.Ctx.of(buffers, poseStack.last(), camera);
        for (Live live : live(partialTick)) {
            AscensionClassic.render(ctx, AscensionRelics.classic(live.tick(), live.pose(), cam, live.rite()));
        }
        for (Mote mote : motes(cam, partialTick)) {
            FxDraw.squareAt(ctx.additive(), ctx, mote.at().x, mote.at().y, mote.at().z,
                    MOTE_BLOCKS * (mote.large() ? 1F : 0.5F),
                    FxDraw.premultiply(MOTE_GOLD, Mth.ceil(mote.much() * 4) / 4F));
        }
        buffers.endBatch(RenderType.eyes(FxDraw.SOLID));
        buffers.endBatch(ctx.glass());
    }

    /** The warm gold flash over the screen at the press: a GUI layer above everything. */
    public static void renderFlash(GuiGraphics g, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (ACTIVE.isEmpty() || mc.player == null || mc.level == null) {
            return;
        }
        float partialTick = deltaTracker.getGameTimeDeltaPartialTick(true);
        float strongest = 0;
        for (Effect effect : ACTIVE) {
            float since = effect.tick(partialTick) - effect.flashAt();
            if (since < 0 || since >= 4) {
                continue;
            }
            strongest = Math.max(strongest, AscensionRelics.flash(since) * viewer(effect));
        }
        strongest = AscensionRelics.accessibleFlash(strongest, mc.options.screenEffectScale().get().floatValue(),
                mc.options.hideLightningFlash().get());
        if (strongest > 0) {
            int alpha = (int) (255 * strongest);
            g.fill(0, 0, g.guiWidth(), g.guiHeight(), alpha << 24 | AscensionRelics.FLASH_GOLD);
        }
    }

    /** 1 for the user; for others, by distance (full within 16 blocks, none past 64) and by looking towards it. */
    private static float viewer(Effect effect) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player.getId() == effect.userId()) {
            return 1F;
        }
        Vec3 c = centre(effect);
        if (c == null) {
            return 0F;
        }
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        Vec3 to = c.subtract(eye);
        double distance = to.length();
        if (distance > 64) {
            return 0F;
        }
        float near = distance <= 16 ? 1F : (float) (1 - (distance - 16) / 48);
        Vec3 look = Vec3.directionFromRotation(mc.gameRenderer.getMainCamera().getXRot(),
                mc.gameRenderer.getMainCamera().getYRot());
        double facing = distance < 1e-3 ? 1 : look.dot(to.scale(1 / distance));
        float view = facing >= 0.5 ? 1F : facing >= 0 ? 0.5F : 0.2F;
        return near * view;
    }
}
