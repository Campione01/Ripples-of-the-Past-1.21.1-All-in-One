package rotp.addons.anubis.client.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.client.fx.FxTime;
import rotp.addons.anubis.client.fx.Mood;
import rotp.addons.anubis.client.fx.Moods;
import rotp.addons.anubis.client.fx.SwordHand;
import rotp.core.api.client.render.HumanoidModelPostSetup;

/**
 * What the sword does with the body of a player besides its strokes, as everybody else sees it: when it pulls, the arm jerks; in a fit
 * the arm is stretched out after the blade and the other one is left behind. The clips of strokes and gestures come after this and
 * win. Creatures have a way of their own to be dragged along.
 */
final class LedBody {
    private static final float JERKS_UP_DEGREES = 14;
    private static final float JERKS_ASIDE_AT_MOST_DEGREES = 12;

    private static final float ARM_RAISED_DEGREES = 84;
    private static final float FOLLOWS_UP_AND_DOWN_AT_MOST_DEGREES = 35;
    private static final float FOLLOWS_OUTWARD_AT_MOST_DEGREES = 45;
    private static final float FOLLOWS_ACROSS_AT_MOST_DEGREES = 30;
    private static final float SHOULDER_AHEAD_DEGREES = 14;
    private static final float OTHER_ARM_BACK_DEGREES = 14;
    private static final float OTHER_ARM_OUTWARD_DEGREES = 5;
    /** So much of its swing it keeps while they walk. */
    private static final float OTHER_ARM_SWINGS_SHARE = 0.4F;
    /** Where the shoulders are, to both sides of the neck. */
    private static final float SHOULDER_UNITS = 5;

    private LedBody() {}

    /** On the client's setup. */
    static void register() {
        HumanoidModelPostSetup.register(AnubisAddon.id("led_body"), LedBody::lead);
    }

    private static void lead(LivingEntity body, HumanoidModel<?> model) {
        Mood mood = body instanceof Player ? Moods.known(body) : null;
        if (mood == null || SwordHand.of(body) == null || isBeforeOwnEyes(body)) {
            return;
        }
        float partialTick = FxTime.partialOf(body);
        // A swimmer needs both arms.
        float share = 1 - model.swimAmount;
        float jerks = mood.pull(partialTick) * share;
        float led = mood.led(partialTick) * share;
        int side = SwordHand.side(body, SwordHand.of(body));
        ModelPart arm = side > 0 ? model.rightArm : model.leftArm;
        if (jerks > 0) {
            Vec3 wanted = mood.pullsTo(partialTick);
            arm.xRot -= jerks * JERKS_UP_DEGREES * Mth.DEG_TO_RAD;
            arm.yRot += wanted == null ? 0
                    : jerks * Mth.clamp(aside(body, wanted, partialTick), -JERKS_ASIDE_AT_MOST_DEGREES, JERKS_ASIDE_AT_MOST_DEGREES) * Mth.DEG_TO_RAD;
        }
        if (led > 0) {
            stretchOut(body, model, arm, side, mood.ledTo(partialTick), led, partialTick);
        }
    }

    private static void stretchOut(LivingEntity body, HumanoidModel<?> model, ModelPart arm, int side, Vec3 wanted, float led, float partialTick) {
        ModelPart other = side > 0 ? model.leftArm : model.rightArm;
        Vec3 there = wanted.subtract(body.getEyePosition(partialTick));
        float up = Mth.clamp((float) Mth.atan2(there.y, there.horizontalDistance()) * Mth.RAD_TO_DEG,
                -FOLLOWS_UP_AND_DOWN_AT_MOST_DEGREES, FOLLOWS_UP_AND_DOWN_AT_MOST_DEGREES);
        float outward = Mth.clamp(side * aside(body, wanted, partialTick), -FOLLOWS_ACROSS_AT_MOST_DEGREES, FOLLOWS_OUTWARD_AT_MOST_DEGREES);
        turn(arm, led, -ARM_RAISED_DEGREES - up, side * outward, 0);
        turn(other, led, OTHER_ARM_BACK_DEGREES + OTHER_ARM_SWINGS_SHARE * other.xRot * Mth.RAD_TO_DEG, 0, -side * OTHER_ARM_OUTWARD_DEGREES);
        // As the game turns the chest for a swing of the arm: the shoulders go with it.
        float chest = Mth.lerp(led, model.body.yRot, -side * SHOULDER_AHEAD_DEGREES * Mth.DEG_TO_RAD);
        model.body.yRot = chest;
        model.rightArm.x = -Mth.cos(chest) * SHOULDER_UNITS;
        model.rightArm.z = Mth.sin(chest) * SHOULDER_UNITS;
        model.leftArm.x = Mth.cos(chest) * SHOULDER_UNITS;
        model.leftArm.z = -Mth.sin(chest) * SHOULDER_UNITS;
    }

    /** How far to the right of the way this body faces somebody is, in degrees. */
    private static float aside(LivingEntity body, Vec3 wanted, float partialTick) {
        Vec3 there = wanted.subtract(body.getPosition(partialTick));
        return Mth.wrapDegrees((float) Mth.atan2(there.z, there.x) * Mth.RAD_TO_DEG - 90 - Mth.rotLerp(partialTick, body.yBodyRotO, body.yBodyRot));
    }

    private static void turn(ModelPart part, float share, float xDegrees, float yDegrees, float zDegrees) {
        part.xRot = Mth.lerp(share, part.xRot, xDegrees * Mth.DEG_TO_RAD);
        part.yRot = Mth.lerp(share, part.yRot, yDegrees * Mth.DEG_TO_RAD);
        part.zRot = Mth.lerp(share, part.zRot, zDegrees * Mth.DEG_TO_RAD);
    }

    /** The arm in the picture before one's own eyes goes through the same setup. */
    private static boolean isBeforeOwnEyes(LivingEntity body) {
        Minecraft mc = Minecraft.getInstance();
        return body == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson();
    }
}
