package rotp.addons.sbrextras.client.explosives;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.sbrextras.explosives.BeltHistory;
import rotp.addons.sbrextras.explosives.ExtrasItems;
import rotp.addons.sbrextras.explosives.ScaryMountBridge;
import rotp.core.api.client.render.BodyJoints;
import rotp.core.compat.v1_21_4.missingmethods.Model_1_21_2plus;

public final class BeltLayer<T extends LivingEntity, M extends EntityModel<T>> extends RenderLayer<T, M> {
    private static final Map<ModelPart, Torso> TORSOS = new IdentityHashMap<>();
    private static ModelPart belt;

    static void reload() {
        TORSOS.clear();
        belt = BeltModel.create();
    }

    private BeltLayer(LivingEntityRenderer<T, M> renderer) {
        super(renderer);
    }

    static <T extends LivingEntity, M extends EntityModel<T>> void attach(LivingEntityRenderer<T, M> renderer) {
        renderer.addLayer(new BeltLayer<>(renderer));
    }

    @Override
    public void render(PoseStack poses, MultiBufferSource buffers, int light, T wearer, float swing, float amount,
            float partialTick, float age, float yaw, float pitch) {
        if (!wearer.getItemBySlot(EquipmentSlot.CHEST).is(ExtrasItems.KAMIKAZE_BELT.get())
                || !(getParentModel() instanceof HumanoidModel<?> model)) return;
        poses.pushPose();
        if (model.young) {
            poses.scale(0.5F, 0.5F, 0.5F);
            poses.translate(0, 1.5F, 0);
        }
        BodyJoints.toChest(model, poses);
        model.body.translateAndRotate(poses);
        BodyJoints.belowWaist(model, poses);
        poses.translate(0, 9.5F / 16, 0);
        draw(poses, buffers, light, wearer);
        poses.popPose();
    }

    public static void minion(LivingEntity wearer, EntityModel<?> model, PoseStack poses,
            MultiBufferSource buffers, int light) {
        if (ScaryMountBridge.belt(wearer).isEmpty()) return;
        ModelPart root = ((Model_1_21_2plus) model).jojo_ripples$root();
        Torso torso = TORSOS.computeIfAbsent(root, Torso::new);
        poses.pushPose();
        torso.align(poses);
        draw(poses, buffers, light, wearer);
        poses.popPose();
    }

    private static void draw(PoseStack poses, MultiBufferSource buffers, int light, LivingEntity wearer) {
        var material = RenderType.armorCutoutNoCull(BeltModel.TEXTURE);
        belt.render(poses, ItemRenderer.getArmorFoilBuffer(buffers, material, BeltHistory.glint(wearer)), light,
                LivingEntityRenderer.getOverlayCoords(wearer, 0));
    }

    // The Gecko loader turns tilted body boxes into child bones in declaration order.
    // Match the baked rig, independent of the skin or the current animation.
    private record Waist(float down, float back, float pitch, float width, float height,
            float lengthScale, boolean dorsal) {
        private static final String BODY = "\u8eab\u4f53";

        static Waist forChest(String path, ModelPart.Cube cube) {
            int w = Math.round(cube.maxX - cube.minX);
            int h = Math.round(cube.maxY - cube.minY);
            int d = Math.round(cube.maxZ - cube.minZ);
            if (path.endsWith("/" + BODY)) {
                if (w == 14 && h == 9 && d == 22) return new Waist(0, 0, 0, 14, 9, 0.85F, false);
            } else if (path.endsWith("/" + BODY + "/" + BODY + "_r2")) {
                // Pteranodon: use the narrow abdomen, with packs above and below the wing membranes.
                if (w == 8 && h == 8 && d == 9) return new Waist(-0.35F, 2.95F, 35, 8, 8, 0.7F, true);
            } else if (path.endsWith("/" + BODY + "/" + BODY + "_r1")) {
                // Velociraptor: follow the ribcage ahead of the two thigh pivots.
                if (w == 9 && h == 12 && d == 13) return new Waist(0, 2.5F, 0, 9, 12, 0.85F, false);
                if (w == 5 && h == 7 && d == 8) return new Waist(0, 0, 0, 5, 7, 1, false);
                // The medium ribcage spans two overlapping chest boxes ahead of the hips.
                if (w == 12 && h == 9 && d == 10) return new Waist(3.5F, -2.25F, -12.5F, 12, 16, 1, false);
                if (w == 22 && h == 28 && d == 22) return new Waist(0, 3, 0, 22, 28, 1, false);
            }
            return null;
        }
    }

    // Cache the part chain, never an animated matrix from a previous frame or animal.
    private static final class Torso {
        private final List<ModelPart> bones = new ArrayList<>();
        private ModelPart.Cube box;
        private float volume;
        private Waist waist;

        Torso(ModelPart root) {
            root.visit(new PoseStack(), (pose, path, index, cube) -> {
                if (waist != null) return;
                waist = Waist.forChest(path, cube);
                float size = (cube.maxX - cube.minX) * (cube.maxY - cube.minY) * (cube.maxZ - cube.minZ);
                if (waist == null && size <= volume) return;
                volume = size;
                box = cube;
                bones.clear();
                ModelPart bone = root;
                bones.add(bone);
                for (String name : path.split("/")) {
                    if (!name.isEmpty()) {
                        bone = bone.getChild(name);
                        bones.add(bone);
                    }
                }
            });
        }

        void align(PoseStack poses) {
            for (ModelPart bone : bones) bone.translateAndRotate(poses);
            poses.translate((box.minX + box.maxX) / 32, (box.minY + box.maxY) / 32, (box.minZ + box.maxZ) / 32);
            float width = box.maxX - box.minX;
            float height = box.maxY - box.minY;
            float depth = box.maxZ - box.minZ;
            if (waist != null) {
                poses.translate(0, waist.down() / 16, waist.back() / 16);
                poses.mulPose(Axis.XP.rotationDegrees(waist.pitch()));
                width = waist.width();
                height = waist.height();
            } else if (height > depth) {
                poses.scale(width / 8.5F, Math.min(width, depth) / 8, depth / 4.5F);
                return;
            }
            float length = Math.min(width, height) / 8 * (waist == null ? 1 : waist.lengthScale());
            if (waist != null && waist.dorsal()) {
                poses.mulPose(Axis.XP.rotationDegrees(-90));
                poses.scale(width / 8.5F, length, height / 4.5F);
            } else {
                poses.mulPose(Axis.YP.rotationDegrees(90));
                poses.mulPose(Axis.ZP.rotationDegrees(90));
                poses.scale(height / 8.5F, length, width / 4.5F);
            }
        }
    }
}
