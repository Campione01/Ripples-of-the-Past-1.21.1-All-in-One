package rotp.addons.tomboftheboom.client;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.tomboftheboom.Blademail;
import rotp.addons.tomboftheboom.TombOfTheBoomAddon;
import rotp.core.api.client.render.BodyJoints;
import rotp.core.client.firstperson.FirstPersonModelLayer;

@EventBusSubscriber(modid = TombOfTheBoomAddon.MOD_ID, value = Dist.CLIENT)
public final class BlademailLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>>
        implements FirstPersonModelLayer {
    private static final SandShard SHARD = new SandShard();
    private final float armEdge;

    private BlademailLayer(PlayerRenderer renderer, boolean slim) {
        super(renderer);
        armEdge = slim ? 1.75F : 2.75F;
    }

    static void addLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model shape : event.getSkins()) {
            PlayerRenderer renderer = event.getSkin(shape);
            if (renderer != null) {
                renderer.addLayer(new BlademailLayer(renderer, shape == PlayerSkin.Model.SLIM));
            }
        }
        Set<LivingEntityRenderer<?, ?>> attached = Collections.newSetFromMap(new IdentityHashMap<>());
        for (var type : event.getEntityTypes()) {
            EntityRenderer<?> renderer = event.getRenderer(type);
            if (renderer instanceof LivingEntityRenderer<?, ?> living
                    && !(living instanceof PlayerRenderer) && attached.add(living)) {
                addMobLayer(living);
            }
        }
    }

    private static <T extends LivingEntity, M extends EntityModel<T>> void addMobLayer(LivingEntityRenderer<T, M> renderer) {
        renderer.addLayer(new MobSpikes<>(renderer));
    }

    private static final class MobSpikes<T extends LivingEntity, M extends EntityModel<T>> extends RenderLayer<T, M> {
        private MobSpikes(LivingEntityRenderer<T, M> renderer) {
            super(renderer);
        }

        @Override
        public void render(PoseStack poses, MultiBufferSource buffers, int light, T wearer,
                float swing, float amount, float partialTick, float age, float yaw, float pitch) {
            if (wearer instanceof Player || !Blademail.showsSpikes(wearer)) return;
            VertexConsumer vertices = buffers.getBuffer(SandShard.MATERIAL);
            if (getParentModel() instanceof HumanoidModel<?> model && !model.young) {
                humanoid(poses, vertices, light, model, 2.75F);
                return;
            }

            // The renderer already applies body yaw and entity scale. Feet are at Y=24 in model units.
            float width = 16 * wearer.getBbWidth() / wearer.getScale();
            float height = 16 * wearer.getBbHeight() / wearer.getScale();
            float scale = Mth.clamp(width * 0.065F, 0.32F, 1.25F);
            for (int side = -1; side <= 1; side += 2) {
                spike(poses, vertices, light, null, side * width * 0.34F, 24 - height * 0.61F,
                        -width * 0.09F, side * 107, 24, scale);
                spike(poses, vertices, light, null, side * width * 0.31F, 24 - height * 0.46F,
                        width * 0.12F, side * 66, 9, scale * 0.85F);
            }
        }
    }

    /** The shavings encircle every wearer, including animals with no player limb anchors. */
    @SubscribeEvent
    public static void orbit(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity living) || !living.level().isClientSide()
                || !Blademail.showsSpikes(living)) {
            return;
        }
        double radius = living.getBbWidth() * 0.5 + 0.22;
        double phase = living.tickCount * 0.33;
        for (int i = 0; i < 2; i++) {
            double angle = phase + i * Math.PI;
            double height = 0.5 + 0.34 * Math.sin(phase * 0.4 + i * Math.PI);
            double x = radius * Math.cos(angle);
            double z = radius * Math.sin(angle);
            living.level().addParticle(TombOfTheBoomAddon.IRON_SAND.get(), living.getX() + x, living.getY(height),
                    living.getZ() + z, -z * 0.08, 0.006, x * 0.08);
        }
    }

    @Override
    public void render(PoseStack poses, MultiBufferSource buffers, int light, AbstractClientPlayer player,
            float swing, float amount, float partialTick, float age, float yaw, float pitch) {
        if (!Blademail.showsSpikes(player)) {
            return;
        }
        humanoid(poses, buffers.getBuffer(SandShard.MATERIAL), light, getParentModel(), armEdge);
    }

    private static void humanoid(PoseStack poses, VertexConsumer vertices, int light, HumanoidModel<?> model, float armEdge) {
        poses.pushPose();
        BodyJoints.toHips(model, poses);
        for (HumanoidArm side : HumanoidArm.values()) {
            int sign = side == HumanoidArm.LEFT ? 1 : -1;
            ModelPart leg = side == HumanoidArm.LEFT ? model.leftLeg : model.rightLeg;
            spike(poses, vertices, light, leg, 1.7F * sign, 6, 0, 105 * sign, 25, 0.59F);
        }
        poses.popPose();
        poses.pushPose();
        BodyJoints.toChest(model, poses);
        for (HumanoidArm side : HumanoidArm.values()) {
            int sign = side == HumanoidArm.LEFT ? 1 : -1;
            arm(poses, vertices, light, side, model, armEdge);
            spike(poses, vertices, light, model.body, 2.5F * sign, 3, 1.7F, 25 * sign, 28, 0.78F);
            poses.pushPose();
            model.body.translateAndRotate(poses);
            BodyJoints.belowWaist(model, poses);
            spike(poses, vertices, light, null, 2.2F * sign, 7, -1.7F, 160 * sign, 12, 0.57F);
            poses.popPose();
        }
        poses.popPose();
    }

    @Override
    public void renderHandFirstPerson(HumanoidArm side, PoseStack poses, MultiBufferSource buffers, int light,
            LivingEntity entity, LivingEntityRenderer<?, ?> renderer, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != entity || mc.getCameraEntity() != entity || !mc.options.getCameraType().isFirstPerson()
                || !Blademail.showsSpikes(entity)) {
            return;
        }
        arm(poses, buffers.getBuffer(SandShard.MATERIAL), light, side, getParentModel(), armEdge);
    }

    private static void arm(PoseStack poses, VertexConsumer vertices, int light, HumanoidArm side,
            HumanoidModel<?> model, float armEdge) {
        int sign = side == HumanoidArm.LEFT ? 1 : -1;
        ModelPart arm = FirstPersonModelLayer.getArm(model, side);
        spike(poses, vertices, light, arm, armEdge * sign, 1, 0, 75 * sign, 29, 0.76F);
        poses.pushPose();
        arm.translateAndRotate(poses);
        BodyJoints.belowElbow(model, side, poses);
        spike(poses, vertices, light, null, armEdge * sign, 6, -0.5F, 111 * sign, 17, 0.65F);
        poses.popPose();
    }

    private static void spike(PoseStack poses, VertexConsumer vertices, int light, @Nullable ModelPart part,
            float x, float y, float z, float yaw, float pitch, float scale) {
        poses.pushPose();
        if (part != null) part.translateAndRotate(poses);
        poses.translate(x / 16.0F, y / 16.0F, z / 16.0F);
        poses.mulPose(Axis.YP.rotationDegrees(yaw));
        poses.mulPose(Axis.XP.rotationDegrees(pitch));
        poses.scale(scale, scale, scale);
        SHARD.render(poses, vertices, light);
        poses.popPose();
    }
}
