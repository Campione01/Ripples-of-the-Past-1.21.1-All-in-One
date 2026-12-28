package rotp.addons.anubis.client.render;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.google.common.base.Suppliers;
import com.google.common.collect.MapMaker;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.model.CompositeModel;
import net.neoforged.neoforge.client.model.data.ModelData;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.BladeBonds;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.client.fx.FxTime;
import rotp.addons.anubis.client.fx.Mood;
import rotp.addons.anubis.client.fx.Moods;
import rotp.addons.anubis.client.fx.SwordHand;
import rotp.addons.anubis.strike.MoveView;
import rotp.addons.anubis.sword.SwordSetup;
import rotp.core.api.client.render.LivingEntityRenderLayerContext;
import rotp.core.api.client.render.LivingEntityRenderLayerExtensions;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * The empty scabbard of our own sword, at the hip of whoever has the blade in hand, on the side without it. While the blade goes in or
 * out the sword's own model has the scabbard, so its way to the hip begins where it was on the sword in the last frame, and its way back
 * ends there. A Stand has none: its user has the scabbard in hand.
 */
final class HipScabbard {
    /** Before the face: no body has both in the same place. */
    private static final int LAYER_ORDER = 80;
    private static final float UNIT_BLOCKS = 1 / 16F;
    private static final float LEVEL_WITHIN_BLOCKS = 0.05F * UNIT_BLOCKS;

    /** Where its mouth hangs, seen from the neck. */
    private static final float ASIDE_UNITS = 4.95F;
    private static final float BELOW_UNITS = 11.9F;
    private static final float BEFORE_UNITS = 4.5F;
    private static final float FARTHER_ASIDE_ON_CLOTHES_UNITS = 0.6F;
    /** From there it goes backward. */
    private static final float DOWN_DEGREES = 13;
    private static final float DOWN_WHILE_RIDING_DEGREES = 5;
    private static final float OUTWARD_DEGREES = 7;

    private static final float TO_THE_HIP_TICKS = 5;
    /** Of a sword nobody has seen for longer than that before it came out, the scabbard is at the hip at once. */
    private static final float SEEN_BEFORE_TICKS = 3;

    /**
     * Where the scabbard was on the sword, or would be on one half drawn.
     *
     * @param onHips in the space of the hips
     * @param seenAt in the ticks of the holder's mood
     */
    private record OnSword(Swing.Place onHips, float seenAt) {}

    /** @param at the middle of the mouth in the space of this model; from there it goes up, and the side of the edge is where x grows */
    private record Mouth(BakedModel of, Vector3f at) {}

    /** Of the one drawn last: a model is one object until the resources are loaded anew. */
    @Nullable
    private static Mouth mouth;

    /** By identity: a player who comes back out of another world is another being with the same number. */
    private static final Map<LivingEntity, OnSword> LAST = new MapMaker().weakKeys().makeMap();

    /** What is enchanted is the blade, and the rust is on it. */
    private static final Supplier<ItemStack> PLAIN = Suppliers.memoize(() -> SwordSetup.ANTIQUE_SWORD.toStack());

    private HipScabbard() {}

    static void register() {
        LivingEntityRenderLayerExtensions.register(AnubisAddon.id("hip_scabbard"), LAYER_ORDER, HipScabbard::draw);
    }

    private static void draw(LivingEntityRenderLayerContext context) {
        LivingEntity body = context.entity();
        if (!hasScabbardOf(body.getMainHandItem()) && !hasScabbardOf(body.getOffhandItem()) || body instanceof StandEntity
                || body instanceof ArmorStand || BladeBonds.isUnseen(body)) {
            return;
        }
        EntityModel<?> model = BodyFrame.modelOf(body);
        PoseStack hips = context.poseStack();
        if (model == null || !BodyFrame.toHips(model, hips)) {
            return;
        }
        BakedModel scabbard = OurModels.in(Posture.EMPTY_SCABBARD, PLAIN.get(), body);
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack sword = body.getItemInHand(hand);
            Swing.Place place = hasScabbardOf(sword) ? place(body, hand, sword, model, hips.last().pose()) : null;
            if (place != null) {
                hips.pushPose();
                hips.mulPose(place.matrix(mouthOf(scabbard)));
                // The game's own drawing takes the middle of a model for its zero.
                hips.translate(0.5F, 0.5F, 0.5F);
                Minecraft.getInstance().getItemRenderer().render(PLAIN.get(), ItemDisplayContext.NONE, false, hips, context::getBuffer,
                        context.packedLight(), OverlayTexture.NO_OVERLAY, scabbard);
                hips.popPose();
            }
        }
    }

    /** It is the lowest there is of the scabbard. */
    private static Vector3f mouthOf(BakedModel scabbard) {
        if (mouth == null || mouth.of != scabbard) {
            Vector3f sum = new Vector3f();
            int count = 0;
            float lowest = Float.POSITIVE_INFINITY;
            for (BakedQuad face : faces(scabbard)) {
                for (int i = 0; i < 4; i++) {
                    Vector3f corner = corner(face, i);
                    if (corner.y < lowest - LEVEL_WITHIN_BLOCKS) {
                        lowest = corner.y;
                        sum.zero();
                        count = 0;
                    }
                    if (corner.y <= lowest + LEVEL_WITHIN_BLOCKS) {
                        sum.add(corner);
                        count++;
                    }
                }
            }
            mouth = new Mouth(scabbard, count == 0 ? sum : sum.div(count));
        }
        return mouth.at;
    }

    private static boolean hasScabbardOf(ItemStack sword) {
        return OurModels.isAntiqueSword(sword) && !SwordStacks.isLent(sword);
    }

    /** In the space of the hips; null while the scabbard is on the sword. */
    @Nullable
    private static Swing.Place place(LivingEntity body, InteractionHand hand, ItemStack sword, EntityModel<?> model, Matrix4f hips) {
        float partialTick = FxTime.partialOf(body);
        Mood mood = Moods.of(body);
        MoveView move = SwordHand.move(body, hand, partialTick);
        Posture posture = Posture.inHand(body, sword, mood, move, partialTick);
        float home = Posture.homeShare(body, sword, mood, partialTick);
        float now = mood.ticks(partialTick);
        if (WorldPass.isOn() && (posture == Posture.AJAR || posture == Posture.HALF || home > 0)) {
            note(body, posture == Posture.BARE ? Posture.HALF : posture, hips, now);
        }
        if (posture != Posture.BARE) {
            return null;
        }
        Swing.Place atHip = atHip(body, model, SwordHand.side(body, hand));
        float out = Posture.outSince(body, sword, mood, move, partialTick);
        OnSword last = LAST.get(body);
        if (last == null || now - last.seenAt > Math.max(out, 0) + SEEN_BEFORE_TICKS) {
            return atHip;
        }
        if (home > 0) {
            // Slowly at first, or it would follow the sword that is still on its own way.
            return new Swing(atHip, last.onHips).at(home * home);
        }
        float left = 1 - out / TO_THE_HIP_TICKS;
        return out < 0 || left <= 0 ? atHip : new Swing(last.onHips, atHip).at(1 - left * left);
    }

    /** @param toItsLeft 1 for the hip on the left of the body, -1 for the other */
    private static Swing.Place atHip(LivingEntity body, EntityModel<?> model, int toItsLeft) {
        boolean onClothes = !(model instanceof HumanoidModel) || body.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof ArmorItem
                || body.getItemBySlot(EquipmentSlot.LEGS).getItem() instanceof ArmorItem;
        float down = (model.riding ? DOWN_WHILE_RIDING_DEGREES : DOWN_DEGREES) * Mth.DEG_TO_RAD;
        float outward = toItsLeft * OUTWARD_DEGREES * Mth.DEG_TO_RAD;
        Vector3f along = new Vector3f(Mth.sin(outward) * Mth.cos(down), Mth.sin(down), Mth.cos(outward) * Mth.cos(down));
        // The edge looks up, as far as it can. In this space y grows downward.
        Vector3f edge = new Vector3f(0, -1, 0).add(new Vector3f(along).mul(along.y)).normalize();
        return new Swing.Place(
                new Vector3f(toItsLeft * (ASIDE_UNITS + (onClothes ? FARTHER_ASIDE_ON_CLOTHES_UNITS : 0)), BELOW_UNITS, -BEFORE_UNITS).mul(UNIT_BLOCKS),
                new Quaternionf().setFromNormalized(new Matrix3f(edge, along, new Vector3f(edge).cross(along))), 1);
    }

    /** @param posture the one whose model shows where the scabbard is on the sword now */
    private static void note(LivingEntity body, Posture posture, Matrix4f hips, float now) {
        BladePlace sword = BladePlace.of(body);
        BakedQuad onSword = firstFace(posture, body);
        BakedQuad alone = firstFace(Posture.EMPTY_SCABBARD, body);
        if (sword != null && onSword != null && alone != null) {
            // Both are made of the same faces in the same order, so one of them says how far the scabbard has slid.
            Matrix4f slid = frame(onSword).mul(frame(alone).invert());
            Vector3f at = mouthOf(OurModels.in(Posture.EMPTY_SCABBARD, PLAIN.get(), body));
            LAST.put(body, new OnSword(Swing.Place.of(new Matrix4f(hips).invert().mul(sword.fromModel()).mul(slid), at), now));
        }
    }

    /** Of the scabbard in the model of that posture; null when a resource pack has put something else in its place. */
    @Nullable
    private static BakedQuad firstFace(Posture posture, LivingEntity body) {
        BakedModel scabbard = OurModels.in(posture, PLAIN.get(), body) instanceof CompositeModel.Baked parts ? parts.getPart("scabbard") : null;
        List<BakedQuad> faces = scabbard == null ? List.of() : faces(scabbard);
        return faces.isEmpty() ? null : faces.getFirst();
    }

    private static List<BakedQuad> faces(BakedModel model) {
        return model.getQuads(null, null, RandomSource.create(), ModelData.EMPTY, null);
    }

    /** From a space in which the face lies flat at zero to that of its model. */
    private static Matrix4f frame(BakedQuad face) {
        Vector3f zero = corner(face, 0);
        Vector3f side = corner(face, 1).sub(zero).normalize();
        Vector3f across = new Vector3f(side).cross(corner(face, 3).sub(zero)).normalize();
        return new Matrix4f(new Matrix3f(side, new Vector3f(across).cross(side), across)).setTranslation(zero);
    }

    private static Vector3f corner(BakedQuad face, int number) {
        int[] data = face.getVertices();
        int from = number * data.length / 4;
        return new Vector3f(Float.intBitsToFloat(data[from]), Float.intBitsToFloat(data[from + 1]), Float.intBitsToFloat(data[from + 2]));
    }
}
