package rotp.addons.milagroman.client;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import rotp.addons.milagroman.Content;
import rotp.addons.milagroman.MilagromanAddon;
import rotp.core.client.util.functions.ClientUtil;

/**
 * The money heaped round a buried player: to the ankles, after three seconds to the knees, after six to the waist. Drawn into
 * the level and not with the player, so that they see it themselves when they look down. It is nothing one can touch.
 */
final class MoneyHeap {
    private static final ResourceLocation TEXTURE = MilagromanAddon.id("textures/entity/milagro_heap.png");
    private static final int TICKS_PER_STAGE = 60;
    private static final float FALLS_TICKS = 8.0F;
    private static final double SEEN_BLOCKS = 64.0;
    /** A model that is not a body's still counts its height from 24 units up. */
    private static final float MODEL_GROUND_BLOCKS = 1.5F;

    private record Seen(int stage, long gameTime) {}

    private static final Map<UUID, Seen> LAST = new HashMap<>();

    private MoneyHeap() {}

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.player == null) return;
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        boolean drawn = false;
        // Whoever is out of sight is not among the players any more, and nobody asks for their heap again.
        LAST.values().removeIf(seen -> level.getGameTime() - seen.gameTime > FALLS_TICKS);
        for (Player player : level.players()) {
            drawn |= heapOf(player, level, event.getCamera().getPosition(), partialTick, buffers);
        }
        if (drawn) buffers.endBatch(RenderType.entityCutoutNoCull(TEXTURE));
    }

    private static boolean heapOf(Player player, ClientLevel level, Vec3 camera, float partialTick, MultiBufferSource buffers) {
        long now = level.getGameTime();
        Long since = player.getExistingDataOrNull(Content.BURIED_SINCE);
        float height = 1.0F;
        int stage;
        if (since != null) {
            stage = (int) Math.clamp((now - since) / TICKS_PER_STAGE, 0, BoxModels.HEAP_STAGES - 1);
            LAST.put(player.getUUID(), new Seen(stage, now));
        } else {
            Seen seen = LAST.get(player.getUUID());
            if (seen == null) return false;
            float fallen = (now - seen.gameTime + partialTick) / FALLS_TICKS;
            if (fallen >= 1.0F || fallen < 0.0F) {
                LAST.remove(player.getUUID());
                return false;
            }
            stage = seen.stage;
            height = 1.0F - fallen;
        }
        ModelPart model = BoxModels.heap(stage);
        Vec3 at = player.getPosition(ClientUtil.partialTick(player));
        if (model == null || player.isSpectator() || at.distanceToSqr(camera) > SEEN_BLOCKS * SEEN_BLOCKS) return false;
        var pose = new PoseStack();
        pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
        pose.scale(-1.0F, -height, 1.0F);
        pose.translate(0.0F, -MODEL_GROUND_BLOCKS, 0.0F);
        model.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)),
                LevelRenderer.getLightColor(level, BlockPos.containing(at.x, at.y + 0.5, at.z)), OverlayTexture.NO_OVERLAY);
        return true;
    }

    static void forget() {
        LAST.clear();
    }
}
