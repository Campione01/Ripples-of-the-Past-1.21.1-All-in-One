package rotp.addons.oasis.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.chunk.LevelChunk;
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
import rotp.addons.oasis.client.GroundPicture.Detail;
import rotp.addons.oasis.client.GroundWaves.Area;
import rotp.addons.oasis.client.GroundWaves.Source;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.addons.oasis.entity.SuitsInWorld;
import rotp.addons.oasis.ground.HardLand;
import rotp.addons.oasis.ground.Heard;
import rotp.addons.oasis.ground.SoftBlocks;
import rotp.core.api.client.render.WorldRenderBuffers;

/** The waves in soft ground, for everybody, and the rings of what a listening wearer hears, for that wearer alone. */
@EventBusSubscriber(modid = OasisAddon.MOD_ID, value = Dist.CLIENT)
public final class SoftGroundRenderer {
    private static final int DRAWN_ANEW_TICKS = 2;
    private static final double SEEN_WITHIN_BLOCKS = 48;
    /** Small waves are lost to the eye sooner. */
    private static final double SMALL_SEEN_WITHIN_BLOCKS = 32;
    private static final int LAID_SEEN_WITHIN_CHUNKS = 2;
    /** The hand touches the ground first; then it takes half a second to the rim, and as long again until all of it moves. */
    private static final double TOUCH_TICKS = 4;
    private static final double SPREAD_TICKS = 10;
    private static final double TOUCH_REACH_BLOCKS = 0.95;
    private static final double SPREAD_STRENGTH = 1.5;
    private static final double SWELL = 0.85;
    private static final double TURNS_PER_TICK = 0.05;
    private static final int RING_COLOR = 0xDEC89E;
    private static final int RINGS = 3;
    private static final double RING_PIXEL_BLOCKS = 1.0 / 8;

    /** Of whom or what a picture is. */
    private enum Kind { CARRIED, SHOCK, LAID, RISING }

    /** @param of the controller's id, or the chunk */
    private record Key(Kind kind, long of) {}

    private record Drawn(@Nullable GroundPicture picture, long at) {}

    /** The round of a wearer or of a shock: what lies in it is painted with it. */
    private record Round(Vec3 middle, double radius) {
        boolean touches(BlockPos pos) {
            return Math.abs(pos.getY() - middle.y) <= radius
                    && Math.hypot(pos.getX() + 0.5 - middle.x, pos.getZ() + 0.5 - middle.z) < radius + 1;
        }
    }

    private static final Map<Key, Drawn> DRAWN = new HashMap<>();
    /** By the controller's id. */
    private static final Map<Integer, DomainPicture> DOMAINS = new HashMap<>();

    private SoftGroundRenderer() {}

    @SubscribeEvent
    public static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) {
        forget();
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            forget();
        }
    }

    private static void forget() {
        DRAWN.clear();
        DOMAINS.clear();
        GroundStir.forget();
        BurstEars.forget();
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.player == null
                || !WorldRenderBuffers.atSharedStage(event, RenderLevelStageEvent.Stage.AFTER_ENTITIES)) {
            return;
        }
        long now = level.getGameTime();
        SuitsInWorld suits = SuitsInWorld.of(level);
        if (suits.isEmpty() && Heard.isEmpty() && !GroundStir.hasThings(level) && BurstEars.isQuiet(now)) {
            DRAWN.clear();
            DOMAINS.clear();
            return;
        }
        Vec3 camera = event.getCamera().getPosition();
        List<GroundPicture> pictures = pictures(level, suits.now(), camera, event, now);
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

    private static List<GroundPicture> pictures(ClientLevel level, List<OasisControllerEntity> suits, Vec3 camera, RenderLevelStageEvent event,
            long now) {
        DRAWN.values().removeIf(drawn -> now - drawn.at > DRAWN_ANEW_TICKS * 2 || now < drawn.at);
        List<GroundPicture> pictures = new ArrayList<>();
        Set<Integer> open = new HashSet<>();
        for (OasisControllerEntity stand : suits) {
            if (stand.hasDomain()) {
                DomainPicture domain = DOMAINS.computeIfAbsent(stand.getId(), id -> new DomainPicture());
                if (domain.isOld(now)) {
                    domain.look(level, stand.domain(), now);
                }
                domain.draw(level, camera, event.getFrustum(), now, now * TURNS_PER_TICK, pictures);
                open.add(stand.getId());
            }
        }
        DOMAINS.keySet().retainAll(open);
        // One piece of ground is painted once, or the two would fight for it.
        Predicate<BlockPos> painted = pos -> DOMAINS.values().stream().anyMatch(domain -> domain.has(pos));
        List<Round> rounds = new ArrayList<>();
        for (OasisControllerEntity stand : suits) {
            if (stand.distanceToSqr(camera) < SEEN_WITHIN_BLOCKS * SEEN_WITHIN_BLOCKS) {
                LivingEntity wearer = stand.getUser();
                if (stand.isGroundSoft() && wearer != null) {
                    rounds.add(new Round(wearer.position(), OasisSpec.SOFT_RADIUS_BLOCKS));
                    draw(pictures, new Key(Kind.CARRIED, stand.getId()), now, () -> carried(level, stand, wearer, now, painted));
                }
                if (stand.shockedSince() != OasisControllerEntity.HARD && now - stand.shockedSince() < OasisSpec.SHOCK_SOFT_TICKS) {
                    rounds.add(new Round(Vec3.atBottomCenterOf(stand.shockedAt()), OasisSpec.SHOCK_RADIUS_BLOCKS));
                    draw(pictures, new Key(Kind.SHOCK, stand.getId()), now, () -> shock(level, stand, now, painted));
                }
            }
        }
        Predicate<BlockPos> paintedAlready = painted.or(pos -> rounds.stream().anyMatch(round -> round.touches(pos)));
        if (!suits.isEmpty()) {
            int chunkX = SectionPos.blockToSectionCoord(camera.x), chunkZ = SectionPos.blockToSectionCoord(camera.z);
            for (int x = chunkX - LAID_SEEN_WITHIN_CHUNKS; x <= chunkX + LAID_SEEN_WITHIN_CHUNKS; x++) {
                for (int z = chunkZ - LAID_SEEN_WITHIN_CHUNKS; z <= chunkZ + LAID_SEEN_WITHIN_CHUNKS; z++) {
                    LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                    if (chunk != null) {
                        draw(pictures, new Key(Kind.LAID, chunk.getPos().toLong()), now, () -> laid(level, chunk, now, paintedAlready));
                    }
                }
            }
        }
        if (GroundStir.hasThings(level)) {
            draw(pictures, new Key(Kind.RISING, 0), now, () -> rising(level, camera, now, paintedAlready));
        }
        pictures.addAll(BurstEars.pictures(level, now));
        return pictures;
    }

    private static void draw(List<GroundPicture> pictures, Key key, long now, Supplier<GroundPicture> anew) {
        Drawn drawn = DRAWN.get(key);
        if (drawn == null || now - drawn.at >= DRAWN_ANEW_TICKS) {
            drawn = new Drawn(anew.get(), now);
            DRAWN.put(key, drawn);
        }
        if (drawn.picture != null) {
            pictures.add(drawn.picture);
        }
    }

    private static GroundPicture round(ClientLevel level, Vec3 middle, double radius, List<Source> sources, double front, double swell, long now,
            Predicate<BlockPos> hard) {
        BlockPos at = BlockPos.containing(middle);
        return GroundPicture.of(level, at, GroundPicture.round(level, at, radius, hard),
                new GroundWaves(middle, Area.round(middle, radius), sources, front, SPREAD_STRENGTH, swell, now * TURNS_PER_TICK), Detail.FINE, -1);
    }

    private static GroundPicture carried(ClientLevel level, OasisControllerEntity stand, LivingEntity wearer, long now, Predicate<BlockPos> painted) {
        double age = now - stand.groundSoftSince();
        HardLand hard = stand.hardLand();
        Vec3 middle = wearer.position();
        if (age < TOUCH_TICKS) {
            Vec3 hand = middle.add(Vec3.directionFromRotation(0, wearer.yBodyRot).scale(0.75));
            return round(level, hand, TOUCH_REACH_BLOCKS, List.of(Source.body(hand.x, hand.z)), -1, 0, now, hard.or(painted));
        }
        return spreading(level, middle, OasisSpec.SOFT_RADIUS_BLOCKS, (age - TOUCH_TICKS) / SPREAD_TICKS, now, hard.or(painted));
    }

    private static GroundPicture shock(ClientLevel level, OasisControllerEntity stand, long now, Predicate<BlockPos> painted) {
        return spreading(level, Vec3.atBottomCenterOf(stand.shockedAt()), OasisSpec.SHOCK_RADIUS_BLOCKS,
                (now - stand.shockedSince()) / SPREAD_TICKS, now, stand.shockedHardLand().or(painted));
    }

    private static GroundPicture spreading(ClientLevel level, Vec3 middle, double radius, double spread, long now, Predicate<BlockPos> hard) {
        List<Source> sources = GroundStir.in(level, AABB.ofSize(middle, radius * 2, 4, radius * 2), body -> true);
        return round(level, middle, radius, sources, spread < 1 ? spread * radius : -1, SWELL * Mth.clamp(spread - 1, 0, 1), now, hard);
    }

    /** @return null if nobody has laid any there, or none of them is seen from above */
    @Nullable
    private static GroundPicture laid(ClientLevel level, LevelChunk chunk, long now, Predicate<BlockPos> painted) {
        List<BlockPos> blocks = SoftBlocks.laidIn(chunk).stream().filter(pos -> SoftBlocks.isSoftNow(level, pos) && !painted.test(pos)
                && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()).toList();
        if (blocks.isEmpty()) {
            return null;
        }
        AABB box = new AABB(blocks.getFirst());
        for (BlockPos pos : blocks) {
            box = box.minmax(new AABB(pos));
        }
        return GroundPicture.of(level, blocks.getFirst(), blocks, new GroundWaves(Vec3.ZERO, (x, z) -> 1,
                GroundStir.in(level, box.inflate(1), body -> true), -1, 0, SWELL, now * TURNS_PER_TICK), Detail.FINE, -1);
    }

    /** @return null if none is near */
    @Nullable
    private static GroundPicture rising(ClientLevel level, Vec3 camera, long now, Predicate<BlockPos> painted) {
        List<ItemEntity> things = GroundStir.rising(level, camera, SMALL_SEEN_WITHIN_BLOCKS);
        if (things.isEmpty()) {
            return null;
        }
        Set<BlockPos> ground = new LinkedHashSet<>();
        things.forEach(item -> ground.addAll(GroundPicture.round(level, item.blockPosition().above(), 0, painted)));
        return GroundPicture.of(level, things.getFirst().blockPosition(), List.copyOf(ground), new GroundWaves(Vec3.ZERO, (x, z) -> 1,
                things.stream().map(item -> GroundStir.thing(level, item)).toList(), -1, 0, 0, now * TURNS_PER_TICK), Detail.FINE, -1);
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
