package rotp.addons.twoh.client.canonfx.bolt;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.client.canonfx.bolt.real.RealBolts;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.fx.TwohBoltColour;

/**
 * The renderer of the bolt entity {@code rotp_twoh:twoh_bolt} (CANON-FX.md 3.1, A1): our yellow or red bolt instead of
 * vanilla's white one, within the cap of {@link TwohBolts}. Registered by id, so nothing is registered until the backend's
 * type exists.
 */
@OnlyIn(Dist.CLIENT)
public final class TwohBoltRenderer extends EntityRenderer<Entity> {
    private static final double MAX_DISTANCE = 256.0;

    public TwohBoltRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public boolean shouldRender(Entity entity, Frustum frustum, double camX, double camY, double camZ) {
        return entity.distanceToSqr(camX, camY, camZ) < MAX_DISTANCE * MAX_DISTANCE;
    }

    @Override
    public void render(Entity entity, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        int id = entity.getId();
        float seen = TwohBolts.seenAge(id);
        TwohBoltColour c = entity instanceof TwohBoltColour colour ? colour : null;
        boolean red = c != null && c.twohRed();
        long seed = entity instanceof LightningBolt bolt ? bolt.seed : id * 0x9E3779B97F4A7C15L;
        Vec3 at = entity.getPosition(partial);
        boolean real = RealFx.draws(RealFx.Item.BOLTS);
        // The marks and a cast's centre flash count every bolt seen, the channel cap or not (CANON-FX.md 13.3).
        if (real) {
            RealBolts.mark(id, at, seed, red, seen, TwohBolts.now());
        }
        else {
            TwohBolts.mark(id, at, seed, seen);
        }
        if (c != null && c.twohCastId() != TwohBoltColour.NO_CAST) {
            ClusterCasts.note(c.twohCastId(), at, c.twohCastCentreX(), c.twohCastCentreY(), c.twohCastCentreZ(),
                    c.twohCastRadius(), red, TwohBolts.now() - seen);
        }
        float age = TwohBolts.entityAge(id);
        if (age < 0.0F) {
            return;
        }
        float skyX = c != null ? c.twohSkyOffsetX() : 0.0F;
        float skyZ = c != null ? c.twohSkyOffsetZ() : 0.0F;
        if (real) {
            RealBolts.submit(id, at, seed, red, age, TwohBolts.now(), skyX, skyZ);
            return;
        }
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        FxDraw.Ctx ctx = new FxDraw.Ctx(buffers, pose.last(), at, new Vector3f(camera.getLeftVector()),
                new Vector3f(camera.getUpVector()));
        TwohBolts.draw(ctx, 0.0F, 0.0F, 0.0F, at, seed, red, age, skyX, skyZ);
    }

    @Override
    public ResourceLocation getTextureLocation(Entity entity) {
        return FxDraw.SOLID;
    }
}
