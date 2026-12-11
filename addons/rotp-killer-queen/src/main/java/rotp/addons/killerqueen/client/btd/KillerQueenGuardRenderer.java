package rotp.addons.killerqueen.client.btd;

import rotp.core.client.ClientGlobals;
import com.mojang.blaze3d.vertex.PoseStack;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import rotp.addons.killerqueen.client.KillerQueenStandEntityRenderer;
import rotp.addons.killerqueen.entity.KillerQueenGuardEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Killer Queen's guard of a Bites the Dust host (DESIGN-btd.md 3.18): the user's Killer Queen skin and model drawn
 * from the guard's synced pose with the world's light, through the Killer Queen renderer's draw without a Stand entity.
 * Seen by whoever the core lets see Stands, and by the host himself.
 */
@OnlyIn(Dist.CLIENT)
public final class KillerQueenGuardRenderer extends EntityRenderer<KillerQueenGuardEntity> {
    private static final float STEP_TICKS = 6.0F;

    private record PoseClock(byte pose, float start) {}

    private final Int2ObjectMap<PoseClock> clocks = new Int2ObjectOpenHashMap<>();

    public KillerQueenGuardRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.0F;
    }

    @Override
    public boolean shouldRender(KillerQueenGuardEntity guard, Frustum frustum, double camX, double camY,
            double camZ) {
        return guard.guardPose() != KillerQueenGuardEntity.POSE_HIDDEN && visibleHere(guard)
                && super.shouldRender(guard, frustum, camX, camY, camZ);
    }

    private static boolean visibleHere(KillerQueenGuardEntity guard) {
        Player viewer = Minecraft.getInstance().player;
        return viewer != null && (viewer.getId() == guard.hostId() || ClientGlobals.canSeeStands);
    }

    @Override
    public void render(KillerQueenGuardEntity guard, float entityYaw, float partialTick, PoseStack poseStack,
            MultiBufferSource buffer, int light) {
        KillerQueenStandEntityRenderer renderer = KillerQueenStandEntityRenderer.latest();
        byte pose = guard.guardPose();
        if (renderer == null || pose == KillerQueenGuardEntity.POSE_HIDDEN) {
            return;
        }
        float now = BtdLook.now(partialTick);
        PoseClock clock = clocks.get(guard.getId());
        if (clock == null || clock.pose() != pose) {
            if (clocks.size() > 64) {
                clocks.clear();
            }
            clock = new PoseClock(pose, now);
            clocks.put(guard.getId(), clock);
        }
        float age = Math.max(now - clock.start(), 0.0F);
        float scale = switch (pose) {
            case KillerQueenGuardEntity.POSE_EMERGING -> BtdScreen.ramp(age, 0.0F, STEP_TICKS);
            case KillerQueenGuardEntity.POSE_RETURNING -> 1.0F - BtdScreen.ramp(age, 0.0F, STEP_TICKS);
            default -> 1.0F;
        };
        float bodyYaw = Mth.rotLerp(partialTick, guard.yBodyRotO, guard.yBodyRot);
        float headYaw = Mth.wrapDegrees(Mth.rotLerp(partialTick, guard.yHeadRotO, guard.yHeadRot) - bodyYaw);
        renderer.renderOutOfLevel(KillerQueenStandEntityRenderer.skin(guard.skinId()), clip(pose), age,
                guard.getViewXRot(partialTick), headYaw, bodyYaw, scale, poseStack, buffer, light);
    }

    /** The handed-off pose to Killer Queen's own clip (HANDOFF-BTD-L.md). */
    static String clip(byte pose) {
        return switch (pose) {
            case KillerQueenGuardEntity.POSE_BLOCK -> "block";
            case KillerQueenGuardEntity.POSE_PUNCH -> "punch";
            case KillerQueenGuardEntity.POSE_PUNCH2 -> "punch2";
            case KillerQueenGuardEntity.POSE_BARRAGE -> "barrage";
            case KillerQueenGuardEntity.POSE_HEAVY_PUNCH -> "heavy_punch";
            default -> "idle";
        };
    }

    @Override
    public ResourceLocation getTextureLocation(KillerQueenGuardEntity guard) {
        // drawn through the Stand renderer, which takes the skin's texture; this one is never bound
        return MissingTextureAtlasSprite.getLocation();
    }
}
