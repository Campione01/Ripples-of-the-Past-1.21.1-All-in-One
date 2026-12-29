package rotp.addons.oasis.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.client.GroundPicture.Source;
import rotp.addons.oasis.client.GroundPicture.Waves;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.addons.oasis.entity.SuitsInWorld;
import rotp.addons.oasis.ground.HardLand;
import rotp.addons.oasis.ground.Heard;
import rotp.addons.oasis.ground.SoftGround;
import rotp.core.api.client.render.WorldRenderBuffers;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** The waves in soft ground, for everybody, and the rings of what a listening wearer hears, for that wearer alone. */
@EventBusSubscriber(modid = OasisAddon.MOD_ID, value = Dist.CLIENT)
public final class SoftGroundRenderer {
    private static final int DRAWN_ANEW_TICKS = 2;
    private static final double SEEN_WITHIN_BLOCKS = 48;
    /** The hand touches the ground first; then it takes half a second to the rim, and as long again until all of it moves. */
    private static final double TOUCH_TICKS = 4;
    private static final double SPREAD_TICKS = 10;
    private static final double TOUCH_REACH_BLOCKS = 0.95;
    private static final double SWELL = 0.85;
    private static final double RING_STRENGTH = 1.65;
    private static final double TURNS_PER_TICK = 0.05;
    private static final double IN_IT_BLOCKS = 0.1;
    private static final int RING_COLOR = 0xDEC89E;
    private static final int RINGS = 3;
    private static final double RING_PIXEL_BLOCKS = 1.0 / 8;

    private record Drawn(GroundPicture picture, long at) {}

    /** By the controller's id, and for its shock by the id's complement. */
    private static final Map<Integer, Drawn> DRAWN = new HashMap<>();

    private SoftGroundRenderer() {}

    @SubscribeEvent
    public static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) {
        DRAWN.clear();
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            DRAWN.clear();
        }
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.player == null
                || !WorldRenderBuffers.atSharedStage(event, RenderLevelStageEvent.Stage.AFTER_ENTITIES)) {
            return;
        }
        SuitsInWorld suits = SuitsInWorld.of(level);
        if (suits.isEmpty() && Heard.isEmpty()) {
            if (!DRAWN.isEmpty()) {
                DRAWN.clear();
            }
            return;
        }
        long now = level.getGameTime();
        Vec3 camera = event.getCamera().getPosition();
        DRAWN.values().removeIf(drawn -> now - drawn.at > DRAWN_ANEW_TICKS * 2 || now < drawn.at);
        List<GroundPicture> pictures = new ArrayList<>();
        for (OasisControllerEntity stand : suits.now()) {
            if (stand.distanceToSqr(camera) < SEEN_WITHIN_BLOCKS * SEEN_WITHIN_BLOCKS) {
                LivingEntity wearer = stand.getUser();
                if (stand.isGroundSoft() && wearer != null) {
                    pictures.add(picture(stand.getId(), now, () -> carried(level, stand, wearer, now)));
                }
                if (stand.shockedSince() != OasisControllerEntity.HARD && now - stand.shockedSince() < OasisSpec.SHOCK_SOFT_TICKS) {
                    pictures.add(picture(~stand.getId(), now, () -> shock(level, stand, now)));
                }
            }
        }
        List<Heard.Ring> rings = Heard.rings(now);
        if (pictures.isEmpty() && rings.isEmpty()) {
            return;
        }
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = WorldRenderBuffers.ordered(minecraft.renderBuffers().bufferSource());
        if (!pictures.isEmpty()) {
            RenderType ground = RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS);
            VertexConsumer to = buffers.getBuffer(ground);
            pictures.forEach(picture -> picture.draw(poseStack, to, camera));
            buffers.endBatch(ground);
        }
        if (!rings.isEmpty()) {
            RenderType through = RenderType.textBackgroundSeeThrough();
            VertexConsumer to = buffers.getBuffer(through);
            float partial = event.getPartialTick().getGameTimeDeltaPartialTick(true);
            rings.forEach(ring -> ring(poseStack, to, ring, camera, now - ring.since() + partial));
            buffers.endBatch(through);
        }
    }

    private static GroundPicture picture(int key, long now, Supplier<GroundPicture> anew) {
        Drawn drawn = DRAWN.get(key);
        if (drawn == null || now - drawn.at >= DRAWN_ANEW_TICKS) {
            drawn = new Drawn(anew.get(), now);
            DRAWN.put(key, drawn);
        }
        return drawn.picture;
    }

    private static GroundPicture carried(ClientLevel level, OasisControllerEntity stand, LivingEntity wearer, long now) {
        double age = now - stand.groundSoftSince();
        HardLand hard = stand.hardLand();
        Vec3 middle = wearer.position();
        if (age < TOUCH_TICKS) {
            Vec3 hand = middle.add(Vec3.directionFromRotation(0, wearer.yBodyRot).scale(0.75));
            return GroundPicture.of(level, hand, new Waves(List.of(new Source(hand.x, hand.z, RING_STRENGTH)),
                    TOUCH_REACH_BLOCKS, -1, 0, now * TURNS_PER_TICK), hard);
        }
        double spread = (age - TOUCH_TICKS) / SPREAD_TICKS;
        return GroundPicture.of(level, middle, waves(level, middle, OasisSpec.SOFT_RADIUS_BLOCKS, spread, now), hard);
    }

    private static GroundPicture shock(ClientLevel level, OasisControllerEntity stand, long now) {
        Vec3 middle = Vec3.atBottomCenterOf(stand.shockedAt());
        double spread = (now - stand.shockedSince()) / SPREAD_TICKS;
        return GroundPicture.of(level, middle, waves(level, middle, OasisSpec.SHOCK_RADIUS_BLOCKS, spread, now),
                stand.shockedHardLand());
    }

    private static Waves waves(ClientLevel level, Vec3 middle, double radius, double spread, long now) {
        List<Source> sources = new ArrayList<>();
        for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(middle, radius * 2, 4, radius * 2),
                body -> !(body instanceof StandEntity) && isInGround(level, body))) {
            sources.add(new Source(body.getX(), body.getZ(), RING_STRENGTH));
            crumble(level, body);
        }
        return new Waves(sources, radius, spread < 1 ? spread * radius : -1, SWELL * Mth.clamp(spread - 1, 0, 1), now * TURNS_PER_TICK);
    }

    // A few crumbs of the ground round whoever moves in it.
    private static void crumble(ClientLevel level, LivingEntity body) {
        RandomSource random = level.random;
        boolean moves = Mth.square(body.getX() - body.xo) + Mth.square(body.getZ() - body.zo) > 1.0E-4;
        BlockPos at = BlockPos.containing(body.getX(), body.getY() + IN_IT_BLOCKS, body.getZ());
        BlockState ground = level.getBlockState(at);
        if (Minecraft.getInstance().isPaused() || !moves || ground.isAir() || random.nextInt(3) != 0) {
            return;
        }
        double top = body.getY();
        while (top < body.getEyeY() && !level.getBlockState(BlockPos.containing(body.getX(), top, body.getZ())).isAir()) {
            top = Math.floor(top) + 1;
        }
        double angle = random.nextDouble() * Math.PI * 2, out = 0.35 + random.nextDouble() * 0.45;
        level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, ground), body.getX() + Math.cos(angle) * out, top + 0.05,
                body.getZ() + Math.sin(angle) * out, 0, 0.08, 0);
    }

    // Others' clients are not told who has sunk. They see it: feet and ground are in one place.
    private static boolean isInGround(ClientLevel level, LivingEntity body) {
        return SoftGround.touches(level, body.getBoundingBox().setMaxY(body.getEyeY()).setMinY(body.getY() + IN_IT_BLOCKS), pos -> false);
    }

    // Three flat rings of pixels that run out from the place and fade.
    private static void ring(PoseStack poseStack, VertexConsumer to, Heard.Ring ring, Vec3 camera, float age) {
        float life = age / OasisSpec.HEARD_RING_TICKS;
        if (life >= 1) {
            return;
        }
        poseStack.pushPose();
        poseStack.translate(ring.at().x - camera.x, ring.at().y - camera.y + 0.03, ring.at().z - camera.z);
        PoseStack.Pose pose = poseStack.last();
        int most = Mth.ceil(1.75 / RING_PIXEL_BLOCKS);
        for (int x = -most; x <= most; x++) {
            for (int z = -most; z <= most; z++) {
                double away = Math.hypot(x, z);
                for (int i = 0; i < RINGS; i++) {
                    double radius = (i + 1) * 4 * (0.4 + 0.6 * life);
                    if (Math.abs(away - radius) < 0.5) {
                        int color = Math.round((0.6F - 0.15F * i) * (1 - life) * 255) << 24 | RING_COLOR;
                        float x0 = (float) ((x - 0.5) * RING_PIXEL_BLOCKS), z0 = (float) ((z - 0.5) * RING_PIXEL_BLOCKS);
                        float x1 = x0 + (float) RING_PIXEL_BLOCKS, z1 = z0 + (float) RING_PIXEL_BLOCKS;
                        to.addVertex(pose, x0, 0, z0).setColor(color).setLight(LightTexture.FULL_BRIGHT);
                        to.addVertex(pose, x0, 0, z1).setColor(color).setLight(LightTexture.FULL_BRIGHT);
                        to.addVertex(pose, x1, 0, z1).setColor(color).setLight(LightTexture.FULL_BRIGHT);
                        to.addVertex(pose, x1, 0, z0).setColor(color).setLight(LightTexture.FULL_BRIGHT);
                        break;
                    }
                }
            }
        }
        poseStack.popPose();
    }
}
