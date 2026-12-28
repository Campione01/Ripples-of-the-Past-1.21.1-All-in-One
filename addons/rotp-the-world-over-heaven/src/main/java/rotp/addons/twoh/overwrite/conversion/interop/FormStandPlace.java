package rotp.addons.twoh.overwrite.conversion.interop;

import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;
import rotp.core.api.entity.PlayerForms;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Where a Stand stands beside a user whose form is wider than a person: as far past the edge of the box as it stands past a
 * person's. Boxes do not turn, so all of it is measured along the axes of the world. Both sides.
 */
public final class FormStandPlace {
    private FormStandPlace() {}

    /** How much farther the edge of the user's form is from its middle than a person's, in blocks at normal size; 0 for no wider form. */
    private static double widerBlocks(LivingEntity user) {
        if (!(user instanceof Player player) || PlayerForms.form(player).filter(form -> form.speciesDimensions()
                && ConversionMorphs.SOURCE.equals(form.source())).isEmpty()) return 0;
        EntityDimensions form = PlayerForms.dimensions(player, Pose.STANDING);
        return form == null ? 0 : Math.max(0, edge(form) - edge(player.getType().getDimensions()));
    }

    private static double edge(EntityDimensions body) {
        return body.width() / 2;
    }

    private static double alongAxis(Vec3 offset) {
        return Math.max(Math.abs(offset.x), Math.abs(offset.z));
    }

    /**
     * What a horizontal offset made for a person is multiplied by for the user's wider form; 1 for no wider one. An offset that
     * ends inside a person's box ends at the same place inside the form's.
     */
    public static double spread(LivingEntity user, Vec3 offset) {
        double wider = widerBlocks(user);
        double person = edge(user.getType().getDimensions());
        return 1 + wider / Math.max(alongAxis(offset), person);
    }

    /**
     * How many blocks of the way from the user's middle {@link #spread} adds by itself: whoever wants the Stand at a certain place
     * past the edge takes them off first. 0 for no wider form.
     *
     * @param way the horizontal way there, of any length
     */
    public static double addedBlocks(LivingEntity user, StandEntity stand, Vec3 way) {
        double wider = widerBlocks(user);
        double along = alongAxis(way);
        return wider == 0 || along == 0 ? 0
                : wider * stand.offsetFromUser.horizontalScale(user) * way.horizontalDistance() / along;
    }
}
