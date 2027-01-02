package rotp.addons.twoh.client.overwrite.fx;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.canonfx.hit.TrueHitFx;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;

/**
 * A write on an item: a flash where it is held, worn or carried, or lies. Whoever has it was not written on, so they have no
 * flare ({@link Releases}).
 */
final class BodyWriteFx {
    /** On a body of a player's height; in first person the flash is little more than half a block from the eye. */
    private static final float FLASH = 0.7F;
    private static final float FLASH_IN_VIEW = HeldItemStar.SIZE;

    private BodyWriteFx() {}

    /** False when it is no item that is written on, or one that is taken away. {@code body} may have left the level already. */
    static boolean play(FxStyle style, @Nullable Entity body, OwFx.Spot spot, Vec3 feet, float height) {
        if (body != null && spot.hand() != null) {
            onItem(body, spot.hand() == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND);
            return true;
        }
        if (spot.cell()) {
            if (body instanceof LivingEntity) {
                onItem(body, spot.slot());
            }
            else {
                Vec3 middle = body != null ? WritePlace.middle(body, 1F) : feet.add(0, height * 0.5, 0);
                TrueHitFx.follow(() -> middle, FLASH);
            }
            return true;
        }
        if (body instanceof ItemEntity && style != FxStyle.ERASE_OBJECT) {
            TrueHitFx.follow(() -> WritePlace.middle(body, FxShapes.drawnTick(body, partialTick())), FLASH);
            return true;
        }
        return false;
    }

    /**
     * On what a body holds or wears in this slot, or at its breast for what it has elsewhere ({@code slot} null). What the viewer
     * holds has it where they see it ({@link HeldItemStar}); what they wear or carry they do not see, that has it beside the hand.
     */
    private static void onItem(Entity body, @Nullable EquipmentSlot slot) {
        InteractionHand hand = slot == EquipmentSlot.MAINHAND ? InteractionHand.MAIN_HAND
                : slot == EquipmentSlot.OFFHAND ? InteractionHand.OFF_HAND : null;
        boolean ownEyes = FxShapes.viewerInside(body);
        if (ownEyes && hand != null && body instanceof LocalPlayer holder) {
            HeldItemStar.start(holder, hand);
        }
        else if (ownEyes || hand != null) {
            flash(body, handSide(body, hand != null ? hand : InteractionHand.MAIN_HAND));
        }
        else {
            TrueHitFx.follow(() -> worn(body, slot), FLASH * body.getBbHeight() / 1.8F);
        }
    }

    /** {@link FxPlaces#worn}, moved out of the body towards the viewer, who sees it at the same place. */
    static Vec3 worn(Entity body, @Nullable EquipmentSlot slot) {
        Vec3 at = FxPlaces.worn(FxShapes.feet(body, partialTick()), body.getBbHeight(), body.getEyeHeight(), slot);
        Vec3 way = FxShapes.eye().subtract(at);
        double length = Math.max(way.length(), 1e-6);
        return at.add(way.scale(Math.min(body.getBbWidth(), length) / 2 / length));
    }

    private static int handSide(Entity body, InteractionHand hand) {
        boolean leftHanded = body instanceof LivingEntity living && living.getMainArm() == HumanoidArm.LEFT;
        return (hand == InteractionHand.MAIN_HAND) != leftHanded ? 1 : -1;
    }

    /** In the holder's own eyes beside the hand in view. */
    private static void flash(Entity body, int side) {
        if (FxShapes.viewerInside(body)) {
            FxPlaces.Area place = FxPlaces.besideHand(side);
            float near = FxShapes.clear(place);
            TrueHitFx.follow(() -> FxPlaces.behind(FxShapes.eye(),
                    FxShapes.inView(place.x() * near, place.y() * near, place.ahead() * near), TrueHitFx.TOWARD_EYE),
                    FLASH_IN_VIEW * near);
        }
        else {
            TrueHitFx.follow(() -> handOf(body, side), FLASH * body.getBbHeight() / 1.8F);
        }
    }

    private static Vec3 handOf(Entity body, int side) {
        float partialTick = FxShapes.drawnTick(body, partialTick());
        float yaw = body instanceof LivingEntity living ? Mth.rotLerp(partialTick, living.yBodyRotO, living.yBodyRot)
                : body.getViewYRot(partialTick);
        return FxPlaces.hand(FxShapes.feet(body, partialTick), body.getBbHeight(), yaw, side);
    }

    private static float partialTick() {
        return Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
    }
}
