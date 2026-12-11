package rotp.addons.twoh.client.canonfx.armament;

import java.util.List;

import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.bolt.real.ElectricColours;
import rotp.addons.twoh.client.canonfx.bolt.real.ElectricSink;
import rotp.addons.twoh.client.canonfx.bolt.real.FrameSink;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.addons.twoh.client.canonfx.real.RealFxItem;

/**
 * Heaven's armament's fist trails, realistic (the lane's a50_proto real_trail): a line of light along each fist's path,
 * a white-gold core fading from the head (5) to the tail (0) as (i / (n - 1))^1.5, a gold glow. The paths are
 * {@link ArmamentTrails}'; the mist round the bodies is the core's aura.
 */
@OnlyIn(Dist.CLIENT)
public final class RealArmament implements RealFxItem {
    public static final RealArmament INSTANCE = new RealArmament();
    static final float[] GOLD = ElectricColours.hexUnit(ArmamentTrails.GOLD);
    static final float[] WHITE_GOLD = ElectricColours.mix(new float[] {1.0F, 1.0F, 1.0F}, GOLD, 0.55F);
    static final float CORE_I = 5.0F;
    static final float CORE_W = 0.014F;
    static final float GLOW_I = 0.55F;
    static final float GLOW_W = 0.07F;

    private RealArmament() {}

    @Override
    public RealFx.Item item() {
        return RealFx.Item.ARMAMENT;
    }

    @Override
    public boolean ready() {
        return true;
    }

    @Override
    public boolean active() {
        return ArmamentTrails.fists() > 0;
    }

    @Override
    public void collect(RealFxFrame frame) {
        render(new FrameSink(frame), ArmamentTrails.paths(frame.camera()));
    }

    public static void render(ElectricSink out, List<List<Vec3>> paths) {
        for (List<Vec3> path : paths) {
            trail(out, path);
        }
    }

    public static void trail(ElectricSink out, List<Vec3> path) {
        int n = path.size();
        if (n < 2) {
            return;
        }
        for (int i = 0; i + 1 < n; i++) {
            Vec3 a = path.get(i);
            Vec3 b = path.get(i + 1);
            float i0 = (float) Math.pow(i / (double) (n - 1), 1.5);
            float i1 = (float) Math.pow((i + 1) / (double) (n - 1), 1.5);
            out.ribbon(a.x, a.y, a.z, b.x, b.y, b.z, WHITE_GOLD[0], WHITE_GOLD[1], WHITE_GOLD[2], CORE_I, CORE_W,
                    GOLD[0], GOLD[1], GOLD[2], GLOW_I, GLOW_W, 0.0F, 0.0F, 0.0F, 0.0F, i0, i1);
        }
    }
}
