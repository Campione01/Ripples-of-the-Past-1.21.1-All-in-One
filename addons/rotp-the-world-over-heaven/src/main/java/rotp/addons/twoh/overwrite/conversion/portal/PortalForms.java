package rotp.addons.twoh.overwrite.conversion.portal;

import javax.annotation.Nullable;

import net.minecraft.world.entity.Entity;
import rotp.addons.twoh.overwrite.conversion.body.WalkingForm;
import rotp.addons.twoh.overwrite.conversion.body.WalkingForms;

/** Who is a walking portal: whoever walks about as a block that takes others along. */
public final class PortalForms {
    private PortalForms() {}

    /** What this entity is while it is a walking portal, else null. Both sides. */
    @Nullable
    public static PortalForm of(Entity entity) {
        WalkingForm form = WalkingForms.of(entity);
        return form == null ? null : of(form);
    }

    /** The portal this form is, or null for one that is another block. */
    @Nullable
    public static PortalForm of(WalkingForm form) {
        PortalForm.Kind kind = PortalForm.Kind.of(form.block().getBlock());
        return kind == null ? null : new PortalForm(kind, form.patch());
    }
}
