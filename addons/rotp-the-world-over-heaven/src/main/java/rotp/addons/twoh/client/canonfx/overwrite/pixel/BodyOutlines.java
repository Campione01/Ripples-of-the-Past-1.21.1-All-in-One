package rotp.addons.twoh.client.canonfx.overwrite.pixel;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidArmorModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.SheepFurModel;
import net.minecraft.client.model.SheepModel;
import net.minecraft.client.model.SlimeModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import rotp.addons.twoh.client.overwrite.fx.FxShapes;
import rotp.addons.twoh.client.overwrite.looks.LookRenderer;
import rotp.core.api.client.render.ClientRenderCompatibility;

/**
 * The shapes of the bodies that wear a flame, so that what lies before them keeps to the outline that is seen, whatever
 * creature it is: while the game draws such a body, the faces of its model are taken down in the pose it stands in, and those
 * of its wool, its slime or its armor, as the game's own layers put them round it. What is held is no part of it. Render
 * thread only.
 */
@OnlyIn(Dist.CLIENT)
public final class BodyOutlines {
    /** Numbers a face has: four corners in blocks, x, y and z each. */
    static final int FACE = 12;
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private static final Map<Integer, Outline> WANTED = new HashMap<>();
    /** Only while the level's own entities are drawn: a body on a screen has another place and size. */
    private static boolean open;

    private BodyOutlines() {}

    /** A body's faces, from its feet, as they were when it was last drawn. */
    static final class Outline implements VertexConsumer {
        private static final int FACES_AT_FIRST = 96;
        float[] corners = new float[FACES_AT_FIRST * FACE];
        private int numbers;
        private boolean fresh;
        /** Frames in a row in which it was in the picture and its model was not drawn. */
        private int missed;

        int faces() {
            return numbers / FACE;
        }

        /** How far along {@code forward}, a unit direction, its nearest corner lies from the feet; negative before them. */
        float nearest(Vector3f forward) {
            float nearest = Float.MAX_VALUE;
            for (int i = 0; i + 2 < numbers; i += 3) {
                nearest = Math.min(nearest, forward.dot(corners[i], corners[i + 1], corners[i + 2]));
            }
            return nearest;
        }

        int missed() {
            return missed;
        }

        /** Once a frame, after the entities are drawn, for a body in the picture. */
        void counted() {
            missed = fresh ? 0 : missed + 1;
            fresh = false;
        }

        /** @param stands on the ground: what reaches under it, as the soles of boots do, is not seen */
        private void taken(Vec3 feet, boolean stands) {
            for (int i = 0; i < numbers; i += 3) {
                corners[i] -= (float) feet.x;
                corners[i + 1] -= (float) feet.y;
                corners[i + 2] -= (float) feet.z;
                if (stands) {
                    corners[i + 1] = Math.max(corners[i + 1], 0.0F);
                }
            }
            fresh = numbers >= FACE;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if (numbers + 3 > corners.length) {
                corners = Arrays.copyOf(corners, 2 * corners.length);
            }
            corners[numbers++] = x;
            corners[numbers++] = y;
            corners[numbers++] = z;
            return this;
        }

        @Override
        public void addVertex(float x, float y, float z, int color, float u, float v, int overlay, int light, float normalX, float normalY,
                              float normalZ) {
            addVertex(x, y, z);
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
    }

    // ---- who asks

    /** The entity ids of the bodies whose faces are to be taken from now on; whoever is not among them is forgotten. */
    static void want(Set<Integer> ids) {
        WANTED.keySet().retainAll(ids);
        for (Integer id : ids) {
            WANTED.computeIfAbsent(id, key -> new Outline());
        }
    }

    /** Null for a body that was not asked for in the last frame. */
    @Nullable
    static Outline of(int id) {
        return WANTED.get(id);
    }

    static void clear() {
        WANTED.clear();
        open = false;
    }

    /** The level's entities are drawn next. */
    public static void open() {
        open = true;
    }

    /** They have been drawn. */
    static void close() {
        open = false;
    }

    // ---- the taking

    public static void addTo(EntityRenderersEvent.AddLayers event) {
        Around around = new Around(event.getEntityModels());
        event.getEntityTypes().forEach(type -> add(event.getRenderer(type), around));
        event.getSkins().forEach(skin -> add(event.getSkin(skin), around));
    }

    private static void add(@Nullable EntityRenderer<?> renderer, Around around) {
        if (renderer instanceof LivingEntityRenderer<?, ?> living) {
            addTo(living, around);
        }
    }

    private static <T extends LivingEntity, M extends EntityModel<T>> void addTo(LivingEntityRenderer<T, M> renderer, Around around) {
        renderer.addLayer(new Layer<>(renderer, around));
    }

    /** The models the game's own layers have round a body, one set for all: SheepFurLayer, SlimeOuterLayer, HumanoidArmorLayer. */
    private static final class Around {
        final SheepFurModel<Sheep> wool;
        final SlimeModel<LivingEntity> slime;
        final HumanoidModel<LivingEntity> leggings;
        final HumanoidModel<LivingEntity> armor;

        Around(EntityModelSet models) {
            wool = new SheepFurModel<>(models.bakeLayer(ModelLayers.SHEEP_FUR));
            slime = new SlimeModel<>(models.bakeLayer(ModelLayers.SLIME_OUTER));
            leggings = new HumanoidArmorModel<>(models.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR));
            armor = new HumanoidArmorModel<>(models.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR));
        }
    }

    /** Draws nothing: a layer is asked where the model stands in its pose, with the body's own transformation. */
    private static final class Layer<T extends LivingEntity, M extends EntityModel<T>> extends RenderLayer<T, M> {
        private final Around around;

        Layer(RenderLayerParent<T, M> renderer, Around around) {
            super(renderer);
            this.around = around;
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, T drawn, float limbSwing, float limbSwingAmount, float partial,
                           float age, float headYaw, float headPitch) {
            if (!open || WANTED.isEmpty() || drawn.isInvisible() || ClientRenderCompatibility.isIrisShadowPass()) {
                return;
            }
            // where somebody looks like another creature, that one is drawn for them
            LivingEntity body = LookRenderer.original(drawn);
            Outline outline = WANTED.get(body.getId());
            Minecraft mc = Minecraft.getInstance();
            Entity known = outline == null || mc.level == null ? null : mc.level.getEntity(body.getId());
            if (known != body) {
                return;
            }
            outline.numbers = 0;
            M model = getParentModel();
            take(model, pose, outline, light);
            if (model instanceof SheepModel<?> && drawn instanceof Sheep sheep && !sheep.isSheared()) {
                pose(model, around.wool, sheep, limbSwing, limbSwingAmount, partial, age, headYaw, headPitch);
                take(around.wool, pose, outline, light);
            } else if (model instanceof SlimeModel<?>) {
                pose(model, around.slime, drawn, limbSwing, limbSwingAmount, partial, age, headYaw, headPitch);
                take(around.slime, pose, outline, light);
            } else if (model instanceof HumanoidModel<?> people) {
                armor(people, drawn, pose, outline, light);
            }
            // not by the model's own partial tick, which a hit can hold while the body moves on
            outline.taken(body.getPosition(FxShapes.drawnTick(body, partial)).subtract(mc.gameRenderer.getMainCamera().getPosition()), body.onGround());
        }

        private static void take(EntityModel<?> model, PoseStack pose, Outline outline, int light) {
            model.renderToBuffer(pose, outline, light, OverlayTexture.NO_OVERLAY, -1);
        }

        /** As the game's layers do it for a model round another one; both are of the creature that is drawn. */
        @SuppressWarnings("unchecked")
        private static <E extends LivingEntity> void pose(EntityModel<?> model, EntityModel<E> round, E drawn, float limbSwing,
                                                          float limbSwingAmount, float partial, float age, float headYaw, float headPitch) {
            ((EntityModel<E>) model).copyPropertiesTo(round);
            round.prepareMobModel(drawn, limbSwing, limbSwingAmount, partial);
            round.setupAnim(drawn, limbSwing, limbSwingAmount, age, headYaw, headPitch);
        }

        /** As HumanoidArmorLayer has it, piece by piece. */
        @SuppressWarnings("unchecked")
        private void armor(HumanoidModel<?> people, LivingEntity drawn, PoseStack pose, Outline outline, int light) {
            for (EquipmentSlot slot : ARMOR) {
                if (!(drawn.getItemBySlot(slot).getItem() instanceof ArmorItem piece) || piece.getEquipmentSlot() != slot) {
                    continue;
                }
                HumanoidModel<LivingEntity> round = slot == EquipmentSlot.LEGS ? around.leggings : around.armor;
                ((HumanoidModel<LivingEntity>) people).copyPropertiesTo(round);
                boolean legs = slot == EquipmentSlot.LEGS || slot == EquipmentSlot.FEET;
                round.setAllVisible(false);
                round.head.visible = slot == EquipmentSlot.HEAD;
                round.hat.visible = slot == EquipmentSlot.HEAD;
                round.body.visible = slot == EquipmentSlot.CHEST || slot == EquipmentSlot.LEGS;
                round.rightArm.visible = slot == EquipmentSlot.CHEST;
                round.leftArm.visible = slot == EquipmentSlot.CHEST;
                round.rightLeg.visible = legs;
                round.leftLeg.visible = legs;
                take(round, pose, outline, light);
            }
        }
    }
}
