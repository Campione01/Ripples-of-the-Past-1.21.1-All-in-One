package rotp.addons.spin.client.render;

import java.util.List;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import rotp.addons.spin.SpinAddon;
import rotp.addons.spin.entity.SteelBallEntity;
import rotp.addons.spin.entity.WreckingBall;
import rotp.addons.spin.item.SteelBallDyeRecipe;

@EventBusSubscriber(modid = SpinAddon.MOD_ID, value = Dist.CLIENT)
public final class SteelBallRenderer extends EntityRenderer<SteelBallEntity> {
    private static final float RADIUS = 0.19F;
    private static final float STEEL_RADIUS = 2.0F / 16.0F;
    private static final ModelPart STEEL_MODEL = steelModel();
    private static final SpinSphere OTHER_MESH = SpinSphere.build(RADIUS, 24, 16);
    private static final SpinSphere SATELLITE_MESH = SpinSphere.build(0.055F, 12, 8);
    private static final SpinSphere FLIGHT_MESH = SpinSphere.build(0.12F, 16, 12);
    private static final SpinSphere EYE_MESH = SpinSphere.build(0.105F, 16, 12);
    private static final List<Vec3> SOCKETS = WreckingBall.socketDirections(14);
    private static final ResourceLocation STEEL = SpinAddon.id("textures/entity/steel_ball_wrapped.png");
    private static final ResourceLocation DYED_STEEL = SpinAddon.id("textures/entity/steel_ball_wrapped_dye.png");
    private static final ResourceLocation STONE = ResourceLocation.withDefaultNamespace("textures/block/stone.png");
    private static final int STONE_ITEM_TINT = 0xFF958E82;
    private ResourceLocation wreckingTexture, satelliteTexture, socketTexture, eyeTexture;

    public SteelBallRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    private static ModelPart steelModel() {
        // One model pixel per box unit, drawn at two pixels per Minecraft model unit.
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("steel_ball", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-3, -3, -3, 6, 6, 6)
                .texOffs(24, 0).addBox(-2, -2, -4, 4, 4, 8)
                .texOffs(0, 12).addBox(-2, -4, -2, 4, 8, 4)
                .texOffs(16, 12).addBox(-4, -2, -2, 8, 4, 4), PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 32).bakeRoot().getChild("steel_ball");
    }

    @SubscribeEvent
    public static void registerItemColors(RegisterColorHandlersEvent.Item event) {
        event.register((stack, layer) -> {
            int dye = SteelBallDyeRecipe.color(stack);
            if (layer == 0) return dye == -1 ? -1 : 0;
            return dye == -1 ? 0 : FastColor.ARGB32.opaque(dye);
        }, SpinAddon.STEEL_BALL.get());
        event.register((stack, layer) -> layer == 0 ? STONE_ITEM_TINT : -1, SpinAddon.STONE_SPHERE.get());
    }

    @Override
    public void render(SteelBallEntity ball, float yaw, float partialTick, PoseStack poses, MultiBufferSource buffers, int light) {
        boolean satellite = ball.isSatellite();
        boolean steel = !satellite && !ball.isWrecking() && !ball.isStoneSphere();
        poses.pushPose();
        try {
            var speed = ball.getDeltaMovement();
            var axis = new Vector3f((float) -speed.z, 0.0F, (float) speed.x);
            if (axis.lengthSquared() < 1.0E-8F) axis.set(1.0F, 0.0F, 0.0F);
            else axis.normalize();
            poses.mulPose(new Quaternionf().rotationAxis((float) Math.toRadians((ball.tickCount + partialTick) * 40.0F), axis));
            int color = FastColor.ARGB32.opaque(ball.getBallDyeColor());
            if (steel) {
                VertexConsumer vertices = buffers.getBuffer(RenderType.entityCutoutNoCull(getTextureLocation(ball)));
                drawSteel(poses, vertices, light, OverlayTexture.NO_OVERLAY, color);
            } else {
                draw(poses, buffers, getTextureLocation(ball), satellite ? FLIGHT_MESH : OTHER_MESH,
                        satellite ? LightTexture.FULL_BRIGHT : light, color);
            }
            if (ball.isWrecking() && !satellite) {
                boolean empty = ball.areSatellitesReleased();
                ResourceLocation texture = empty ? socket() : satellite();
                float depth = RADIUS * (empty ? 0.96F : 0.98F);
                for (Vec3 direction : SOCKETS) {
                    poses.pushPose();
                    try {
                        poses.translate(direction.x * depth, direction.y * depth, direction.z * depth);
                        draw(poses, buffers, texture, SATELLITE_MESH, light, -1);
                    } finally {
                        poses.popPose();
                    }
                }
            }
        } finally {
            poses.popPose();
        }
        if (ball.hasScanEye()) {
            poses.pushPose();
            try {
                poses.mulPose(entityRenderDispatcher.cameraOrientation());
                if (steel) {
                    float scale = STEEL_RADIUS / RADIUS;
                    poses.scale(scale, scale, scale);
                }
                poses.translate(0, 0.04F, -RADIUS * 0.88F);
                if (eyeTexture == null) eyeTexture = register("scan_eye", SpinSphereTexture.scanEye());
                draw(poses, buffers, eyeTexture, EYE_MESH, steel ? light : LightTexture.FULL_BRIGHT, -1);
            } finally {
                poses.popPose();
            }
        }
        super.render(ball, yaw, partialTick, poses, buffers, light);
    }

    private static ResourceLocation steelTexture(int dye) {
        return dye == -1 ? STEEL : DYED_STEEL;
    }

    public static void drawSteelItem(ItemStack stack, PoseStack poses, MultiBufferSource buffers, int light, int overlay) {
        int dye = SteelBallDyeRecipe.color(stack);
        var type = RenderType.entityCutoutNoCull(steelTexture(dye));
        var vertices = ItemRenderer.getFoilBufferDirect(buffers, type, false, stack.hasFoil());
        drawSteel(poses, vertices, light, overlay, FastColor.ARGB32.opaque(dye));
    }

    private static void drawSteel(PoseStack poses, VertexConsumer vertices, int light, int overlay, int color) {
        poses.pushPose();
        try {
            // Convert the model's down/forward axes and fit the four-unit diameter.
            poses.scale(0.5F, -0.5F, -0.5F);
            STEEL_MODEL.render(poses, vertices, light, overlay, color);
        } finally {
            poses.popPose();
        }
    }

    private static void draw(PoseStack poses, MultiBufferSource buffers, ResourceLocation texture, SpinSphere mesh, int light, int color) {
        drawSphere(poses, buffers.getBuffer(RenderType.entityCutoutNoCull(texture)), mesh, light, color);
    }

    static void drawSphere(PoseStack poses, VertexConsumer out, SpinSphere mesh, int light, int color) {
        var pose = poses.last();
        for (int index : mesh.indices) {
            int pos = index * 3, uv = index * 2;
            out.addVertex(pose, mesh.positions[pos], mesh.positions[pos + 1], mesh.positions[pos + 2])
                    .setColor(color).setUv(mesh.uvs[uv], mesh.uvs[uv + 1])
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                    .setNormal(pose, mesh.normals[pos], mesh.normals[pos + 1], mesh.normals[pos + 2]);
        }
    }

    @Override
    public ResourceLocation getTextureLocation(SteelBallEntity ball) {
        if (ball.isSatellite()) return satellite();
        if (ball.isStoneSphere()) return STONE;
        if (!ball.isWrecking()) return steelTexture(ball.getBallDyeColor());
        if (wreckingTexture == null) wreckingTexture = register("wrecking_ball_sphere", SpinSphereTexture.wreckingBall());
        return wreckingTexture;
    }

    private ResourceLocation satellite() {
        if (satelliteTexture == null) satelliteTexture = register("wrecking_satellite_sphere", SpinSphereTexture.satelliteBall());
        return satelliteTexture;
    }

    private ResourceLocation socket() {
        if (socketTexture == null) socketTexture = register("wrecking_socket_sphere", SpinSphereTexture.emptySocket());
        return socketTexture;
    }

    private static ResourceLocation register(String name, NativeImage image) {
        var key = SpinAddon.id("dynamic/" + name);
        Minecraft.getInstance().getTextureManager().register(key, new DynamicTexture(image));
        return key;
    }
}
