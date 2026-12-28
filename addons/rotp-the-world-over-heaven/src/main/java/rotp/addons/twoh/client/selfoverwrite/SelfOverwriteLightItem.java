package rotp.addons.twoh.client.selfoverwrite;

import org.joml.Vector3f;

import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.bolt.real.ElectricSink;
import rotp.addons.twoh.client.canonfx.bolt.real.FrameSink;
import rotp.addons.twoh.client.canonfx.hit.RealTrueHit;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.addons.twoh.client.canonfx.real.RealFxItem;
import rotp.addons.twoh.client.canonfx.real.RealFxView;
import rotp.addons.twoh.client.selfoverwrite.SelfOverwritePlaces.Eyes;
import rotp.addons.twoh.client.selfoverwrite.SelfOverwriteShows.Show;

/**
 * The light of the acts, realistic. It takes its place in {@link RealFx#ITEMS} with the {@link RealFx.Item} given here;
 * the acts are {@link SelfOverwriteShows}'.
 */
@OnlyIn(Dist.CLIENT)
public record SelfOverwriteLightItem(RealFx.Item item) implements RealFxItem {
    @Override
    public boolean ready() {
        return true;
    }

    @Override
    public boolean active() {
        return SelfOverwriteShows.any();
    }

    @Override
    public void collect(RealFxFrame frame) {
        RealFxView view = frame.view();
        Eyes eyes = new Eyes(frame.camera(), vec(view.right()), vec(view.up()), vec(view.fwd()),
                Eyes.handToWorld(1.0 / view.p11(), SelfOverwriteHand.halfFovTangent()));
        double[] right = {view.right().x, view.right().y, view.right().z};
        double[] up = {view.up().x, view.up().y, view.up().z};
        ElectricSink world = new FrameSink(frame);
        for (Show show : SelfOverwriteShows.all()) {
            SelfOverwriteScene scene = SelfOverwriteScene.of(show, frame.level(), eyes, frame.partial());
            if (scene == null) {
                continue;
            }
            scene.draw(scene.ownEyes() ? NearSink.before(world, eyes.at()) : world);
            if (scene.starSize() > 0.0) {
                Vec3 at = scene.starAt(eyes.at());
                RealTrueHit.hit(new VioletSink(world, eyes.at(), scene.nearness(), at, scene.starSize()), at, eyes.at(), right,
                        up, SelfOverwriteLight.STAR_SCALE, show.moment().sinceWrite(), show.seed());
            }
        }
    }

    static Vec3 vec(Vector3f v) {
        return new Vec3(v.x, v.y, v.z);
    }
}
