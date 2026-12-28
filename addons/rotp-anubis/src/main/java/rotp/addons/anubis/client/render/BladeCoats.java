package rotp.addons.anubis.client.render;

import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import org.joml.Matrix3f;
import org.joml.Vector3f;

import com.google.common.collect.MapMaker;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.anubis.api.BladeCoat;
import rotp.addons.anubis.client.fx.FxTime;
import rotp.addons.anubis.client.fx.Moods;
import rotp.addons.anubis.grip.GripView;
import rotp.core.client.rendertype.AlphaMultiBufferSource;

/**
 * Lays on a blade in somebody's hand what other powers have put there ({@link BladeCoat}), while the sword itself is drawn. Which coats
 * there are is told with the hold on the holder; {@link Coats} knows how each looks. Render thread only.
 */
final class BladeCoats {
    private static final int MOST_KEPT = 256;
    /** So long a coat takes to come and to go. */
    private static final float SOFT_TICKS = 5;
    /** Whoever has not been seen for longer has their coats as they are now, without a beginning or an end. */
    private static final float UNSEEN_TICKS = 10;

    /** By identity: a sword that has been read is one object until the resources are loaded anew. */
    private static final Map<ShadeForm.Sword, CoatGrid> GRIDS = new IdentityHashMap<>();
    /** By identity of the holder, as {@link Moods} has it. */
    private static final Map<LivingEntity, Laid> LAID = new MapMaker().weakKeys().makeMap();

    /** What has been seen on one holder's blade. */
    private static final class Laid {
        final Map<BladeCoat.Kind, Layer> layers = new EnumMap<>(BladeCoat.Kind.class);
        float seenAtTicks = Float.NEGATIVE_INFINITY;
        int bitsAtTick;
    }

    private static final class Layer {
        BladeCoat coat;
        float shown;

        Layer(BladeCoat coat, float shown) {
            this.coat = coat;
            this.shown = shown;
        }
    }

    private BladeCoats() {}

    static void forgetAll() {
        GRIDS.clear();
        LAID.clear();
    }

    /**
     * @param body who has the blade in hand, the holder or their Stand
     * @param wholeUntil how far up from its root the steel is whole now, 1 for all of it: what is see-through or not there has no coat
     * @param pose in the space of the sword's model
     */
    static void draw(LivingEntity body, ShadeForm.Sword sword, float wholeUntil, PoseStack.Pose pose, MultiBufferSource buffers, int light,
            boolean firstPerson) {
        if (buffers instanceof AlphaMultiBufferSource.FadingCopies) {
            return;
        }
        LivingEntity holder = Moods.holderOf(body);
        GripView view = GripView.of(holder);
        float ticks = Moods.of(body).ticks(FxTime.partialOf(body));
        // A bare blade is remembered as well, or nobody would know that a coat has only just come.
        Laid laid = LAID.computeIfAbsent(holder, unused -> new Laid());
        goOn(laid, view == null ? List.of() : view.coats(), ticks);
        if (laid.layers.isEmpty()) {
            return;
        }
        boolean inWindow = !firstPerson && WorldPass.isInWindow();
        CoatGrid grid = grid(sword);
        CoatPaint paint = new CoatPaint(grid, wholeUntil, pose, buffers, light, inWindow);
        // Before one's own eyes too, things are drawn in the directions of the world.
        Vector3f up = new Matrix3f(pose.pose()).transpose().transform(new Vector3f(0, inWindow ? -1 : 1, 0)).normalize();
        if (!firstPerson && WorldPass.isOn() && laid.bitsAtTick != (int) ticks) {
            laid.bitsAtTick = (int) ticks;
            laid.layers.keySet().forEach(kind -> CoatBits.comeOff(body, kind, grid, wholeUntil, pose));
        }
        for (Layer layer : laid.layers.values()) {
            // The vines carry the same Hamon and show it themselves.
            if (layer.coat.kind() != BladeCoat.Kind.HAMON || !laid.layers.containsKey(BladeCoat.Kind.VINES)) {
                Coats.draw(layer.coat, grid, paint, ticks, up, layer.shown);
            }
        }
    }

    /**
     * The same sword is drawn more than once in a frame: only the time that has gone by since counts. In stopped time holder and Stand can
     * be a part of a tick from one another.
     */
    private static void goOn(Laid laid, List<BladeCoat> coats, float ticks) {
        float since = ticks - laid.seenAtTicks;
        boolean atOnce = since < -1 || since > UNSEEN_TICKS;
        float step = atOnce ? 1 : Math.max(0, since) / SOFT_TICKS;
        laid.seenAtTicks = atOnce ? ticks : Math.max(laid.seenAtTicks, ticks);
        for (BladeCoat coat : coats) {
            Layer layer = laid.layers.computeIfAbsent(coat.kind(), unused -> new Layer(coat, 0));
            layer.coat = coat;
        }
        laid.layers.values().removeIf(layer -> {
            boolean isThere = coats.contains(layer.coat);
            layer.shown = Mth.clamp(layer.shown + (isThere ? step : -step), 0, 1);
            return !isThere && layer.shown <= 0;
        });
    }

    private static CoatGrid grid(ShadeForm.Sword sword) {
        CoatGrid grid = GRIDS.get(sword);
        if (grid == null) {
            if (GRIDS.size() >= MOST_KEPT) {
                GRIDS.clear();
            }
            grid = switch (sword) {
                case BladeShape shape -> CoatGrid.of(shape);
                case SolidSword solid -> CoatGrid.of(solid);
            };
            GRIDS.put(sword, grid);
        }
        return grid;
    }
}
