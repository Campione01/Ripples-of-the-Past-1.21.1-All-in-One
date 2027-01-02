package rotp.addons.twoh.client.canonfx.refvideo.real;

import java.util.List;

import org.joml.Vector3f;

import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.addons.twoh.client.canonfx.real.RealFxItem;
import rotp.addons.twoh.client.canonfx.real.RealFxShaders;
import rotp.addons.twoh.client.canonfx.refvideo.EraseMotes;

/** The realistic look of what hangs in the air after an erased body (EraseMotes): soft lights, and a faint one round them. */
@OnlyIn(Dist.CLIENT)
public final class RealEraseMotes implements RealFxItem {
    public static final RealEraseMotes INSTANCE = new RealEraseMotes();
    private static final float[] GLOW = LinearColours.linear(EraseMotes.COLOUR);
    private static final float[] CORE = LinearColours.linear(EraseMotes.CORE);
    /** Of the bodies' height: where the light round them all is, and how far before it, in blocks. */
    private static final double MIDDLE = 0.55;
    private static final double BEFORE_BLOCKS = 0.2;

    private RealEraseMotes() {}

    @Override
    public RealFx.Item item() {
        return RealFx.Item.ERASE_MOTES;
    }

    @Override
    public boolean ready() {
        return true;
    }

    @Override
    public boolean active() {
        return !EraseMotes.sets().isEmpty();
    }

    @Override
    public List<RealFxShaders.Spec> programs() {
        return List.of();
    }

    @Override
    public void collect(RealFxFrame frame) {
        for (EraseMotes.Set set : EraseMotes.sets()) {
            EraseMotes.Glow glow = EraseMotes.glow(set.seed(), frame.now() - set.start());
            float strength = (float) glow.strength();
            if (strength <= 0.0F) {
                continue;
            }
            Vec3 feet = set.feet();
            Vector3f ahead = frame.view().fwd();
            Vec3 middle = feet.add(-ahead.x() * BEFORE_BLOCKS, MIDDLE * set.height() - ahead.y() * BEFORE_BLOCKS, -ahead.z() * BEFORE_BLOCKS);
            frame.glow(middle, 0.7F, GLOW, 0.7F * strength);
            for (double[] mote : glow.motes()) {
                Vec3 at = feet.add(mote[0], mote[1], mote[2]);
                float size = (float) mote[3];
                frame.glow(at, 0.05F * size, CORE, 4.0F * strength);
                frame.glow(at, 0.22F * size, GLOW, 0.5F * strength);
            }
        }
    }
}
