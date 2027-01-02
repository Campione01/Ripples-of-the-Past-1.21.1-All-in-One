package rotp.addons.twoh.client.canonfx.overwrite.lasting;

import java.util.List;

import org.joml.Vector3f;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.StoppedTime;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.addons.twoh.client.canonfx.real.RealFxShaders;
import rotp.addons.twoh.client.overwrite.fx.AuraArmorFx;
import rotp.addons.twoh.client.overwrite.fx.FxShapes;

/**
 * The Aura Armor as it stops or weakens a blow: where it struck, the aura gathers in a small light and licks out of it towards
 * where the blow came from ({@link ArmorFan}). Which blows show, and since when, is {@link AuraArmorFx}'s.
 */
@OnlyIn(Dist.CLIENT)
public final class RealArmor extends LastingItem {
    public static final RealArmor INSTANCE = new RealArmor();
    private static final float PLAYER_HEIGHT = 1.8F;
    /** The light stands so far before the body's box, in blocks: a player's arms reach out of it. */
    private static final double BEFORE_THE_SKIN = 0.24;
    /** How low and how high it may lie, of half the height from the middle: a blow in reach comes from the striker's feet. */
    private static final double LOWEST = -0.1;
    private static final double HIGHEST = 0.7;

    private final Tongues tongues = new Tongues();
    private final Tongues dark = new Tongues();

    /**
     * @param age     ticks since the blow, with the partial tick
     * @param towards where it came from as seen from the body, of any length but 0
     */
    public record Blow(Entity body, float age, boolean stopped, Vec3 towards) {}

    private RealArmor() {
        super(RealFx.Item.AURA_ARMOR);
    }

    @Override
    public boolean ready() {
        return true;
    }

    @Override
    public boolean active() {
        return AuraArmorFx.any();
    }

    /** {@link Tongues}' program too, which the others share. */
    @Override
    public List<RealFxShaders.Spec> programs() {
        return List.of(Tongues.PROGRAM);
    }

    @Override
    public void collect(RealFxFrame frame) {
        tongues.begin(frame.now());
        dark.begin(frame.now());
        float nearest = Float.MAX_VALUE;
        for (Blow blow : AuraArmorFx.blows(frame.camera(), frame.partial())) {
            Entity body = blow.body();
            float own = (float) StoppedTime.now(body, frame.now());
            tongues.runBy(own);
            dark.runBy(own);
            lay(tongues, dark, blow, frame.camera(), frame.partial(), 1.0F, own);
            nearest = Math.min(nearest, (float) body.getPosition(FxShapes.drawnTick(body, frame.partial())).add(0.0, 0.5 * body.getBbHeight(), 0.0)
                    .distanceTo(frame.camera()));
        }
        // the aura's plane stands behind the body: both lie over it, whatever side the blow came from
        dark.takeBack(frame.batch(), nearest);
        tongues.draw(frame.batch(), nearest - 0.05F);
    }

    /**
     * What a blow looks like, for either style; the numbers are {@link ArmorFan#lay}'s.
     *
     * @param camera in the world
     * @param endOn  the size of the tongues where they point at the viewer
     * @param now    the frame's clock, in ticks
     */
    public static void lay(TongueSink tongues, TongueSink dark, Blow blow, Vec3 camera, float partial, float endOn, float now) {
        Entity body = blow.body();
        Vec3 towards = blow.towards().normalize();
        Vec3 struck = body.getPosition(FxShapes.drawnTick(body, partial)).add(0.0, 0.5 * body.getBbHeight(), 0.0)
                .add(struck(towards, 0.5 * body.getBbWidth() + BEFORE_THE_SKIN, 0.5 * body.getBbHeight())).subtract(camera);
        ArmorFan.lay(tongues, dark, struck.toVector3f(), towards.toVector3f(), body.getBbHeight() / PLAYER_HEIGHT, endOn, blow.stopped(),
                blow.age(), body.getId(), now);
    }

    /** Where the line from the body's middle towards the blow leaves its box, as seen from the middle; within the trunk's height. */
    static Vec3 struck(Vec3 towards, double halfWide, double halfHigh) {
        double flat = Math.max(Math.abs(towards.x), Math.abs(towards.z));
        double far = Math.min(halfWide / Math.max(flat, 1.0E-6), halfHigh / Math.max(Math.abs(towards.y), 1.0E-6));
        return new Vec3(far * towards.x, Mth.clamp(far * towards.y, LOWEST * halfHigh, HIGHEST * halfHigh), far * towards.z);
    }

    @Override
    public void close() {
        tongues.close();
        dark.close();
    }
}
