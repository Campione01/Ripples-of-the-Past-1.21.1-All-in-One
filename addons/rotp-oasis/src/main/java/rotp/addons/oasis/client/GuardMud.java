package rotp.addons.oasis.client;

import java.util.List;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;

/** The mud over the forearms and the chest of a guarding wearer: a thin film that runs down, and under a blow a thick one that fades. */
record GuardMud(ResourceLocation picture, float alpha) {
    private static final ResourceLocation THICK = picture("thick");
    /** Of the thin film, each two pixels further down. */
    private static final int FRAMES = 6;
    private static final int FRAME_TICKS = 6;
    private static final float COMES_TICKS = 5;
    /** The thick mud is there for the ten ticks of red after a blow, and over the last of them it fades. */
    private static final float FADES_TICKS = 7;
    private static final float THIN_ALPHA = 0.6F;
    private static final float THICK_ALPHA = 0.95F;

    /** @return one over the other, none while he does not guard */
    static List<GuardMud> on(OasisControllerEntity stand, LivingEntity wearer, float partialTick) {
        EntityActionInstance guard = stand.isStandBlocking() ? LivingComponentAction.getCurEntityAction(stand) : null;
        if (guard == null) {
            return List.of();
        }
        float comes = Mth.clamp((guard.getPhaseTick() + partialTick) / COMES_TICKS, 0, 1);
        GuardMud thin = new GuardMud(picture("thin_" + Math.floorMod(wearer.tickCount / FRAME_TICKS, FRAMES)), comes * THIN_ALPHA);
        float struck = Mth.clamp((struck(stand, wearer) - partialTick) / FADES_TICKS, 0, 1);
        return struck > 0 ? List.of(thin, new GuardMud(THICK, struck * THICK_ALPHA)) : List.of(thin);
    }

    /** Ticks left of the last blow, 0 for none: a guard lets some land on the wearer and some on the Stand. */
    static int struck(OasisControllerEntity stand, LivingEntity wearer) {
        return Math.max(stand.hurtTime, wearer.hurtTime);
    }

    private static ResourceLocation picture(String name) {
        return OasisAddon.id("textures/entity/guard_mud/" + name + ".png");
    }
}
