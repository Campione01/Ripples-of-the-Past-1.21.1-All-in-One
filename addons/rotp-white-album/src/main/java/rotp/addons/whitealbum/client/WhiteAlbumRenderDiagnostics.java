package rotp.addons.whitealbum.client;

import java.util.UUID;

import rotp.core.client.entityrender.stand.StandVisualContext;
import com.mojang.blaze3d.systems.RenderSystem;

import rotp.addons.whitealbum.entity.WhiteAlbumControllerEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

/**
 * Acceptance-only receipts emitted after the production wearable model has
 * submitted its vertices. Resource bytes and displayed-frame pixels remain
 * separate evidence owned by the client profile harness.
 */
public final class WhiteAlbumRenderDiagnostics {
    public static final String SUIT_DEFAULT_RESOURCE_SHA256 =
            "C39E75B3566B8D0D7D89494009BE60F2BCD41D71B288662D11D8DD1EC874F4D2";
    public static final String SUIT_SLIM_RESOURCE_SHA256 =
            "76E19BF1BEEE316D2C00F27A3A2542708EF735044B672700F8629E27926914E5";

    private static volatile boolean enabled;
    private static UUID expectedPlayerUuid;
    private static long sequence;
    private static long baselineSequence;
    private static Snapshot latest = Snapshot.empty();

    private WhiteAlbumRenderDiagnostics() {}

    public static synchronized void begin(UUID playerUuid) {
        enabled = true;
        expectedPlayerUuid = playerUuid;
        baselineSequence = sequence;
        latest = Snapshot.awaiting(sequence, playerUuid);
    }

    public static synchronized void end() {
        enabled = false;
        expectedPlayerUuid = null;
    }

    public static synchronized boolean observing(UUID playerUuid) {
        return enabled && playerUuid != null
                && playerUuid.equals(expectedPlayerUuid);
    }

    public static synchronized Snapshot snapshot() {
        return latest;
    }

    static void recordLayerDraw(
            LivingEntity player,
            WhiteAlbumControllerEntity controller,
            WhiteAlbumWearableModel<?> model,
            ResourceLocation texture,
            StandVisualContext context) {
        if (!enabled
                || model.donorLayer()
                        != WhiteAlbumWearableModel.DonorLayer.SUIT) {
            return;
        }
        synchronized (WhiteAlbumRenderDiagnostics.class) {
            if (!enabled
                    || expectedPlayerUuid == null
                    || !expectedPlayerUuid.equals(player.getUUID())) {
                return;
            }
            boolean slim = model.slim();
            ResourceLocation expectedTexture = slim
                    ? WhiteAlbumVisuals.SUIT_SLIM
                    : WhiteAlbumVisuals.SUIT_DEFAULT;
            WhiteAlbumWearableModel.DonorGeometryProof geometry =
                    model.donorGeometryProof();
            long drawSequence = ++sequence;
            latest = new Snapshot(
                    drawSequence,
                    drawSequence - baselineSequence,
                    System.nanoTime(),
                    RenderSystem.isOnRenderThread(),
                    player.getUUID(),
                    controller.getUUID(),
                    geometry.donorLayer(),
                    slim,
                    geometry.inflation(),
                    geometry.textureWidth(),
                    geometry.textureHeight(),
                    geometry.partCount(),
                    geometry.cubeCount(),
                    geometry.matched(),
                    geometry.actualSha256(),
                    geometry.expectedSha256(),
                    geometry.mismatch(),
                    texture.toString(),
                    expectedTexture.toString(),
                    texture.equals(expectedTexture),
                    slim
                            ? SUIT_SLIM_RESOURCE_SHA256
                            : SUIT_DEFAULT_RESOURCE_SHA256,
                    context.effectiveAlpha());
        }
    }

    public record Snapshot(
            long sequence,
            long drawCountSinceBegin,
            long renderNanos,
            boolean renderThread,
            UUID playerUuid,
            UUID controllerUuid,
            String donorLayer,
            boolean slim,
            float inflation,
            int logicalTextureWidth,
            int logicalTextureHeight,
            int partCount,
            int cubeCount,
            boolean donorGeometryMatched,
            String actualGeometrySha256,
            String expectedGeometrySha256,
            String geometryMismatch,
            String textureResource,
            String expectedTextureResource,
            boolean donorTexturePathMatched,
            String expectedRuntimeResourceSha256,
            float effectiveAlpha) {
        private static Snapshot empty() {
            return awaiting(0L, null);
        }

        private static Snapshot awaiting(
                long sequence,
                UUID playerUuid) {
            return new Snapshot(
                    sequence,
                    0L,
                    -1L,
                    false,
                    playerUuid,
                    null,
                    "not_observed",
                    false,
                    -1.0F,
                    -1,
                    -1,
                    -1,
                    -1,
                    false,
                    "not_observed",
                    "not_observed",
                    "draw_not_observed",
                    "not_observed",
                    "not_observed",
                    false,
                    "not_observed",
                    -1.0F);
        }
    }
}
