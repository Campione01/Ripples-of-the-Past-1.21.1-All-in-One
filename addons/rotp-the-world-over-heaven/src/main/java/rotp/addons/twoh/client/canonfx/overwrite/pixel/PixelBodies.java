package rotp.addons.twoh.client.canonfx.overwrite.pixel;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.client.canonfx.StoppedTime;
import rotp.addons.twoh.client.canonfx.overwrite.lasting.RealArmor;
import rotp.addons.twoh.client.canonfx.overwrite.lasting.RealBodyTime;
import rotp.addons.twoh.client.canonfx.overwrite.lasting.RealCharge;
import rotp.addons.twoh.client.canonfx.overwrite.lasting.RealHeldShots;
import rotp.addons.twoh.client.canonfx.overwrite.lasting.TongueSink;
import rotp.addons.twoh.client.canonfx.overwrite.real.AuraFlames;
import rotp.addons.twoh.client.canonfx.overwrite.real.FlameStance;
import rotp.addons.twoh.client.canonfx.overwrite.real.RealOverwrite;
import rotp.addons.twoh.client.canonfx.overwrite.real.WrittenBody;
import rotp.addons.twoh.client.canonfx.refvideo.RefAura;
import rotp.addons.twoh.client.canonfx.refvideo.RefAuraFx;
import rotp.addons.twoh.client.fx.AscensionFx;
import rotp.addons.twoh.client.overwrite.fx.AuraArmorFx;
import rotp.addons.twoh.client.overwrite.fx.FxShapes;
import rotp.addons.twoh.client.overwrite.fx.OwFx;
import rotp.addons.twoh.client.overwrite.fx.Written;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * The bodies the Stand's aura stands on in cells: by itself, in a write, while something is charged, where the armor meets a
 * blow, on a body whose own time runs otherwise. One flame a body, however many of these it has, and the body stands in it: a
 * picture on a plane behind it and two before it, cell on cell as they are seen ({@link PixelFront}). The nearest are painted anew every two ticks, the others every four; of a crowd
 * the farthest have a small light alone. Render thread; the painting is {@link PixelPainter}'s.
 */
@OnlyIn(Dist.CLIENT)
final class PixelBodies {
    private static final int QUICK_BODIES = 4;
    private static final int QUICK_TICKS = 2;
    private static final int SLOW_TICKS = 4;
    private static final int MOST_BODIES = PixelPlaces.BODIES;
    /** A body up to this height has the finest cells; each doubling of it doubles them, or the flame would not fit its place. */
    private static final double FINEST_UP_TO = 2.2;
    private static final float FINEST_CELL = 1.0F / 32.0F;
    /** How much of the light seen from the side a blow keeps that comes from where the viewer stands. */
    private static final float END_ON = 0.5F;
    /** A blow whose direction leans at the viewer by more than this is seen before the body. */
    private static final double BEFORE_THE_BODY = 0.35;
    /** And by more than this, 32 degrees off the line of sight, its tongues would only be crumbs on the body. */
    private static final double STRAIGHT_AHEAD = 0.85;
    /** A blow is over in five ticks: its first frame is to show it as it is, not as it begins. */
    private static final float BLOW_BEGINS_AT = 0.9F;
    /** So long a write's light lies on a body of a far crowd. */
    private static final float LIGHT_TICKS = 13.0F;
    /** And from this part of a charge on: about when the growing one of the nearer bodies is first seen. */
    private static final float CHARGED_FROM = 0.3F;
    /** The keys of places that are charged and have no body; no entity and no write has them. */
    private static final long PLACES_BELOW = -1L << 40;

    /** What one body wears in this frame. */
    private static final class Worn {
        final long key;
        final Vec3 feet;
        final double height;
        final double width;
        @Nullable RefAuraFx.Body aura;
        @Nullable Written write;
        final List<FlameStance> stances = new ArrayList<>();
        @Nullable RealArmor.Blow blow;
        @Nullable RealBodyTime.Look few;
        /** Its own time runs otherwise. */
        boolean timed;
        @Nullable RealCharge.Target gathers;
        /** How far a charge of its own has let the front come out, 0 without one. */
        float charged;
        /** A stopped time holds it; the times by which its pictures and its aura's tongues go on, in ticks. */
        boolean held;
        double now;
        double flameNow;

        Worn(long key, Vec3 feet, double height, double width) {
            this.key = key;
            this.feet = feet;
            this.height = height;
            this.width = width;
        }

        boolean flame() {
            return aura != null || write != null || !stances.isEmpty();
        }

        /** What has just begun is shown at once. */
        long event(double now) {
            long event = write != null ? 31L * write.seed() + 1L : 0L;
            return blow != null ? 31L * event + Math.round(now - blow.age()) : event;
        }
    }

    /** The plane before the body: so far before the nearest corner of its model, and no nearer to the eye than this. */
    private static final float BEFORE_THE_SKIN = 0.06F;
    private static final float NEAREST_PLANE = 0.15F;
    /** So many frames a body's faces hold that are not drawn any more; so many are waited for the first ones. */
    private static final int FRAMES_KEPT = 10;
    private static final int FRAMES_WAITED = 2;
    /** Higher than this, and by so much than it is wide, a body stands upright and has its head on top. */
    private static final float UPRIGHT_HEIGHT = 1.0F;
    private static final float UPRIGHT = 1.6F;
    /** Half the width with the arms, in heights of the body: from the front, and from the side at least. */
    private static final float ARMS = 0.267F;
    private static final float ARMS_FROM_THE_SIDE = 0.139F;
    /** Half a head: of upright bodies in heights, of others in widths; those have it so many widths before their middle. */
    private static final float HEAD = 0.14F;
    private static final float HEAD_OF_WIDTH = 0.25F;
    private static final float HEAD_BEFORE = 0.80F;
    /** The eyes lie above the middle of the face, in halves of it. */
    private static final float EYES_ABOVE = 0.35F;
    private static final float COMES_OUT_TICKS = 4.0F;
    private static final float CHARGE_BEGINS_AT = 0.25F;

    /** A picture that waits for all solid ones, on the plane at {@code at}, camera-relative. */
    private record Veil(PixelSlot slot, Vector3f at, float cell) {}

    private final PixelRoster places = new PixelRoster(MOST_BODIES, PixelPlaces::body);
    private final PixelOwnView ownView = new PixelOwnView();
    private final List<Veil> veils = new ArrayList<>();
    private final Map<Long, PixelBeat> beats = new HashMap<>();

    void clear() {
        places.clear();
        beats.clear();
        ownView.clear();
        veils.clear();
        BodyOutlines.clear();
    }

    void render(PixelFrame frame, List<RefAuraFx.Body> auras, PixelStill still) {
        List<Worn> all = new ArrayList<>(collect(frame, auras).values());
        Vec3 eye = frame.ctx().camera();
        Comparator<Worn> nearest = Comparator.comparingDouble(worn -> worn.feet.distanceToSqr(eye));
        Set<Worn> unseen = all.stream().filter(worn -> !inSight(frame, worn)).collect(Collectors.toSet());
        // who is out of the picture takes no place from those in it, but keeps one that is left over: turning round, one finds
        // its flame painted. Then those with the aura: it lasts, and it would change its look with who stands nearer
        all.sort(Comparator.comparing((Worn worn) -> unseen.contains(worn)).thenComparing(worn -> worn.aura == null).thenComparing(nearest));
        List<Worn> painted = new ArrayList<>(all.subList(0, Math.min(all.size(), MOST_BODIES)));
        painted.sort(Comparator.comparing((Worn worn) -> unseen.contains(worn)).thenComparing(nearest));
        Set<Long> keys = painted.stream().map(worn -> worn.key).collect(Collectors.toSet());
        places.keep(keys);
        beats.keySet().retainAll(keys);
        Set<Integer> bodies = new HashSet<>();
        for (Worn worn : painted) {
            if (living(frame, worn) != null) {
                bodies.add((int) worn.key);
                BodyOutlines.Outline outline = BodyOutlines.of((int) worn.key);
                if (outline != null && !unseen.contains(worn)) {
                    outline.counted();
                }
            }
        }
        BodyOutlines.want(bodies);
        veils.clear();
        for (int rank = 0; rank < painted.size(); rank++) {
            body(frame, painted.get(rank), rank, !unseen.contains(painted.get(rank)));
        }
        for (Worn worn : all.subList(painted.size(), all.size())) {
            far(frame, worn, still);
        }
        // the bolts of a cast are as they were; the whole old aura where more than all places are auras, and until the first
        // picture stands
        List<RefAuraFx.Body> whole = new ArrayList<>();
        List<RefAuraFx.Body> withoutFlame = new ArrayList<>();
        for (RefAuraFx.Body aura : auras) {
            (painted.stream().anyMatch(worn -> worn.aura == aura && places.of(worn.key).ready()) ? withoutFlame : whole).add(aura);
        }
        RefAuraFx.render(frame.ctx(), withoutFlame, (float) frame.now(), false);
        RefAuraFx.render(frame.ctx(), whole, (float) frame.now(), true);
        ownView.render(frame);
    }

    /** Whether anything of its pictures can be in the camera's picture, whichever way they are turned. */
    private static boolean inSight(PixelFrame frame, Worn worn) {
        double cell = cell(worn.height);
        double reach = 0.5 * PixelPlaces.BODY_WIDE * cell + RefAura.BEHIND;
        Vec3 middle = worn.feet.add(0.0, RefAura.CENTRE * worn.height, 0.0);
        return frame.sight().isVisible(new AABB(middle.x - reach, middle.y - PixelPlaces.BODY_BELOW * cell - RefAura.BEHIND, middle.z - reach,
                middle.x + reach, middle.y + (PixelPlaces.BODY_HIGH - PixelPlaces.BODY_BELOW) * cell + RefAura.BEHIND, middle.z + reach));
    }

    // ---- who wears what

    private Map<Long, Worn> collect(PixelFrame frame, List<RefAuraFx.Body> auras) {
        Map<Long, Worn> all = new LinkedHashMap<>();
        float partial = frame.partial();
        for (RefAuraFx.Body aura : auras) {
            Worn worn = worn(all, aura.seed(), aura.feet(), aura.h(), aura.w());
            worn.aura = aura;
            FlameStance ascending = AscensionFx.auraStance(aura.entity().getId(), partial);
            if (ascending != null) {
                worn.stances.add(ascending);
            }
        }
        ownView.begin();
        // what hangs in the air or is let go has a flame of its own along it, by PixelShots: no body there would hide the
        // middle of one that stands round it
        Set<Integer> shots = RealHeldShots.INSTANCE.nearestFirst(frame.ctx().camera(), partial).stream().map(RealHeldShots.Shot::number)
                .collect(Collectors.toSet());
        for (Written written : OwFx.written(partial)) {
            if (!written.flares() || shots.contains(written.entityId())) {
                continue;
            }
            if (written.ownEyes()) {
                ownView.write(written);
                continue;
            }
            long key = written.entityId() >= 0 ? written.entityId() : AuraFlames.WRITES_BELOW - Integer.toUnsignedLong(written.seed());
            Worn worn = worn(all, key, written.feet(), written.height(), written.width());
            if (worn.write == null || written.age() < worn.write.age()) {
                worn.write = written;
            }
        }
        Minecraft mc = Minecraft.getInstance();
        for (RealCharge.Target target : RealCharge.INSTANCE.targets(partial)) {
            Entity body = target.body();
            if (!target.onItself() || body == null) {
                long key = body != null ? body.getId() : PLACES_BELOW - Integer.toUnsignedLong(target.chest().hashCode());
                worn(all, key, target.feet(), target.height(), target.width()).gathers = target;
            } else if (body == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson()) {
                ownView.stand(body.getId(), RealCharge.stance(target, false));
            } else {
                Worn worn = worn(all, body, partial);
                worn.stances.add(RealCharge.stance(target, worn.aura != null));
                worn.charged = CHARGE_BEGINS_AT + (1.0F - CHARGE_BEGINS_AT) * (float) PixelTongue.smooth(target.level());
            }
        }
        for (RealArmor.Blow blow : AuraArmorFx.blows(frame.ctx().camera(), partial)) {
            worn(all, blow.body(), partial).blow = blow;
        }
        for (RealBodyTime.Look look : RealBodyTime.INSTANCE.looks(partial, frame.now())) {
            Worn worn = worn(all, look.timed().body(), partial);
            worn.timed = true;
            if (look.whole()) {
                worn.stances.add(look.stance());
            } else {
                worn.few = look;
            }
        }
        PixelEchoes.flames((seed, feet, height, width, stance) -> worn(all, seed, feet, height, width).stances.add(stance));
        return all;
    }

    private static Worn worn(Map<Long, Worn> all, Entity body, float partial) {
        return worn(all, body.getId(), body.getPosition(FxShapes.drawnTick(body, partial)), body.getBbHeight(), body.getBbWidth());
    }

    private static Worn worn(Map<Long, Worn> all, long key, Vec3 feet, double height, double width) {
        return all.computeIfAbsent(key, k -> new Worn(k, feet, height, width));
    }

    // ---- one body

    /** @param inSight whether it can be in the camera's picture */
    private void body(PixelFrame frame, Worn worn, int rank, boolean inSight) {
        PixelSlot slot = places.of(worn.key);
        slot.receive(frame.sheet());
        float cell = cell(worn.height);
        Vector3f behind = plane(frame, worn, behind(worn));
        int ticks = rank < QUICK_BODIES ? QUICK_TICKS : SLOW_TICKS;
        Entity on = worn.key >= 0L ? frame.level().getEntity((int) worn.key) : null;
        worn.held = on != null ? StoppedTime.holds(on) : worn.write != null;
        worn.now = beats.computeIfAbsent(worn.key, key -> new PixelBeat()).now(frame.now(), worn.held,
                worn.write == null ? PixelBeat.NONE : worn.write.age(), worn.blow == null ? PixelBeat.NONE : worn.blow.age());
        worn.flameNow = on != null ? StoppedTime.now(on, frame.now()) : worn.now;
        double at = slot.due(worn.now, ticks, worn.event(worn.now));
        long millis = Util.getMillis();
        if (Double.isNaN(at) && inSight) {
            at = slot.again(behind, frame.forward(), ticks, millis);
        }
        if (!Double.isNaN(at)) {
            PixelOrder order = order(frame, worn, at, rank < QUICK_BODIES, behind, cell);
            slot.ask(frame.worker(), at, ticks, (painter, into) -> painter.paint(order, into));
            if (order.shape() == null && living(frame, worn) != null) {
                slot.seenInPart(millis);
            } else {
                slot.seen(behind, frame.forward(), millis);
            }
        }
        lay(frame, slot, PixelPlaces.BEHIND, behind, cell);
        // what lies before the body has the same cells as they are seen: nearer to the eye, and smaller by as much
        float deep = behind.dot(frame.forward());
        float share = (deep - (float) behind(worn) - reach(frame, worn)) / deep;
        if (share * deep < NEAREST_PLANE) {
            return;
        }
        behind.mul(share);
        lay(frame, slot, PixelPlaces.BEFORE, behind, share * cell);
        if (slot.picture(PixelPlaces.VEIL) != null) {
            veils.add(new Veil(slot, behind, share * cell));
        }
    }

    private static void lay(PixelFrame frame, PixelSlot slot, int i, Vector3f at, float cell) {
        PixelPicture picture = slot.picture(i);
        if (picture != null) {
            frame.lay(slot.places[i], picture, at, cell);
        }
    }

    /**
     * After all that writes depth has been drawn: the veils of this frame, in the core's queue of what is half transparent, as
     * the Stands are. That writes no depth, and a shader pack does not darken it.
     */
    void veils(PixelFrame frame, MultiBufferSource.BufferSource source) {
        if (veils.isEmpty()) {
            return;
        }
        RenderType type = FxDraw.translucentType(PixelSheet.ID);
        VertexConsumer out = source.getBuffer(type);
        for (Veil veil : veils) {
            PixelSheet.lay(out, frame.plane().set(frame.ctx().pose(), veil.at, frame.right(), frame.up(), veil.cell),
                    veil.slot.places[PixelPlaces.VEIL], veil.slot.picture(PixelPlaces.VEIL));
        }
        veils.clear();
        source.endBatch(type);
    }

    // ---- the body itself

    /** The living body whose front the flame has a part on, or null: a place, an echo and what is gone have none. */
    @Nullable
    private static LivingEntity living(PixelFrame frame, Worn worn) {
        return worn.key >= 0L && (worn.flame() || worn.few != null) && frame.level().getEntity((int) worn.key) instanceof LivingEntity body
                && !body.isInvisible() ? body : null;
    }

    /**
     * How far before a body's middle the plane of its front pictures stands: by its model's corner that is nearest in this
     * frame, whenever the pictures were painted, or the plane would lie in the body as soon as it is seen from another side.
     */
    private static float reach(PixelFrame frame, Worn worn) {
        BodyOutlines.Outline outline = worn.key >= 0L ? BodyOutlines.of((int) worn.key) : null;
        if (outline == null || outline.faces() == 0) {
            return (float) -before(worn);
        }
        float middle = (float) (RefAura.CENTRE * worn.height) * frame.forward().y;
        return middle - outline.nearest(frame.forward()) + BEFORE_THE_SKIN;
    }

    /** Null where there is no front, and until the game has drawn the body once. */
    @Nullable
    private static PixelShape shape(PixelFrame frame, Worn worn, Vector3f behind) {
        LivingEntity body = living(frame, worn);
        BodyOutlines.Outline outline = body == null ? null : BodyOutlines.of(body.getId());
        if (outline == null) {
            return null;
        }
        boolean model = outline.faces() > 0 && outline.missed() < FRAMES_KEPT;
        if (!model && outline.missed() < FRAMES_WAITED) {
            return null;
        }
        float partial = FxShapes.drawnTick(body, frame.partial());
        float width = (float) worn.width;
        float height = (float) worn.height;
        boolean upright = body instanceof Player || body instanceof StandEntity || height > UPRIGHT_HEIGHT && height > UPRIGHT * width;
        Vec3 eye = frame.ctx().camera();
        PixelShape shape = new PixelShape(new Vector3f(behind), frame.right(), frame.up(), frame.forward(), frame.relative(worn.feet));
        if (model) {
            shape.of(outline);
        } else if (upright) {
            Vec3 front = Vec3.directionFromRotation(0.0F, Mth.rotLerp(partial, body.yBodyRotO, body.yBodyRot));
            float facing = (float) Math.abs(eye.subtract(worn.feet).multiply(1.0, 0.0, 1.0).normalize().dot(front));
            shape.ofPeople(height, height * Math.max(ARMS * facing, ARMS_FROM_THE_SIDE));
        } else {
            shape.ofBox(width, height);
        }
        // four legs carry the head before the body, two over it
        Vec3 looks = Vec3.directionFromRotation(0.0F, Mth.rotLerp(partial, body.yHeadRotO, body.yHeadRot));
        float half = upright ? HEAD * height : HEAD_OF_WIDTH * width;
        Vec3 face = worn.feet.add(0.0, body.getEyeHeight() - EYES_ABOVE * half, 0.0).add(looks.scale(upright ? 0.0 : HEAD_BEFORE * width));
        shape.withFace(frame.relative(face), half, eye.subtract(face).dot(looks) > 0.0);
        shape.shown = shown(worn);
        return shape;
    }

    /** How far the front has come out of the breast: where the aura is up already it is all there. */
    private static float shown(Worn worn) {
        if (worn.aura != null || worn.timed) {
            return 1.0F;
        }
        float written = worn.write == null ? 0.0F : (float) PixelTongue.smooth(worn.write.age() / COMES_OUT_TICKS);
        return Math.max(written, worn.charged);
    }

    /** How much larger the body is seen than what lies on the flame's plane. */
    private static float seen(PixelFrame frame, Worn worn, Vector3f behind) {
        float deep = behind.dot(frame.forward());
        return deep / Math.max(deep - (float) behind(worn), NEAREST_PLANE);
    }

    private static float cell(double height) {
        float cell = FINEST_CELL;
        for (double fits = FINEST_UP_TO; height > fits; fits *= 2.0) {
            cell *= 2.0F;
        }
        return cell;
    }

    /** As AuraFlare has it: a flame that stands without the aura is made smaller with a small body. */
    private static double behind(Worn worn) {
        return RefAura.BEHIND * (worn.aura != null ? 1.0 : Math.min(worn.height, 1.0));
    }

    private static Vector3f plane(PixelFrame frame, Worn worn, double away) {
        return frame.relative(worn.feet.add(0.0, RefAura.CENTRE * worn.height, 0.0)).fma((float) away, frame.forward());
    }

    /** All of it as it is at the frame's time {@code at}, by the picture's own clock, which lies up to a frame's length back. */
    private static PixelOrder order(PixelFrame frame, Worn worn, double at, boolean whole, Vector3f behind, float cell) {
        float late = (float) (worn.now - at);
        // on a held body the flame stands, also where a write that has begun in the stop goes on
        double flameNow = worn.held ? worn.flameNow : worn.flameNow - late;
        List<FlameStance> stances = new ArrayList<>(worn.stances.size());
        float pale = worn.few != null ? worn.few.stance().pale() : 0.0F;
        for (FlameStance stance : worn.stances) {
            stances.add(inSteps(stance));
            pale = Math.max(pale, stance.pale());
        }
        FlameStance few = worn.few == null ? null : inSteps(worn.few.stance());
        PixelOrder.Flame flame = !worn.flame() && few == null ? null
                : new PixelOrder.Flame(worn.write == null ? null : earlier(frame.level(), worn.write, late), whole, List.copyOf(stances), worn.height,
                        worn.width, worn.key, flameNow, worn.aura != null && worn.aura.armament(), worn.aura == null ? 0.0F : (float) worn.aura.strength(),
                        breastSeen(frame, worn), few);
        // the plane is moved with the frames that follow
        Vector3f plane = new Vector3f(behind);
        PixelStrokes back = null;
        PixelStrokes front = null;
        if (worn.blow != null || worn.few != null) {
            back = new PixelStrokes(plane, frame.right(), frame.up(), frame.forward(), cell);
        }
        if (worn.blow != null) {
            RealArmor.Blow blow = worn.blow;
            double facing = -blow.towards().normalize().toVector3f().dot(frame.forward());
            if (facing > BEFORE_THE_BODY) {
                front = new PixelStrokes(plane, frame.right(), frame.up(), frame.forward(), cell);
            }
            PixelStrokes behindIt = back;
            PixelStrokes beforeIt = front;
            // seen end-on the blow is no fan but one light: where it lies before the body is what the dark says
            TongueSink dark = facing < STRAIGHT_AHEAD ? back : (root, mid, tip, halfWide, much, number, middle, haze) -> {
                behindIt.add(root, mid, tip, halfWide, much, number, middle, haze);
                beforeIt.add(root, mid, tip, halfWide, much, number, middle, haze);
            };
            RealArmor.lay(front != null ? front : back, dark,
                    new RealArmor.Blow(blow.body(), blow.age() - late + BLOW_BEGINS_AT, blow.stopped(), blow.towards()), frame.ctx().camera(),
                    frame.partial(), END_ON, (float) at);
        }
        if (worn.few != null) {
            RealBodyTime.few(back, inSteps(worn.few), frame.ctx().camera(), frame.right(), frame.up(), frame.partial());
        }
        return new PixelOrder(flame, shape(frame, worn, behind), back, front, gathers(worn), pale, cell, seen(frame, worn, behind),
                Math.round(at / QUICK_TICKS));
    }

    /** From the front half of a body; what has no body of a living being, or has it no longer, has no back. */
    private static boolean breastSeen(PixelFrame frame, Worn worn) {
        if (worn.write == null || !(frame.level().getEntity(worn.write.entityId()) instanceof LivingEntity body)) {
            return true;
        }
        Vec3 front = Vec3.directionFromRotation(0.0F,
                Mth.rotLerp(FxShapes.drawnTick(body, frame.partial()), body.yBodyRotO, body.yBodyRot));
        return frame.ctx().camera().subtract(worn.feet).dot(front) >= 0.0;
    }

    @Nullable
    private static PixelOrder.Patch gathers(Worn worn) {
        RealCharge.Target target = worn.gathers;
        if (target == null) {
            return null;
        }
        float much = (float) PixelTongue.smooth(target.level()) * target.fade();
        return new PixelOrder.Patch((float) (target.chest().y - worn.feet.y - RefAura.CENTRE * worn.height),
                (float) Math.max(worn.height / 1.8, 0.4), much);
    }

    /** The body of a write as it was so many ticks ago. */
    static WrittenBody earlier(ClientLevel level, Written written, float ticks) {
        WrittenBody now = RealOverwrite.bodyOf(level, written);
        return new WrittenBody(now.x(), now.y(), now.z(), now.width(), now.height(), now.seed(), Math.max(now.age() - ticks, 0.0F), now.share(),
                now.strength());
    }

    /** A body's own clock moves by whole frames of two ticks, as everything here does. */
    static FlameStance inSteps(FlameStance stance) {
        return Double.isNaN(stance.clock()) ? stance : stance.atClock(QUICK_TICKS * Math.floor(stance.clock() / QUICK_TICKS));
    }

    private static RealBodyTime.Look inSteps(RealBodyTime.Look look) {
        return new RealBodyTime.Look(look.timed(), look.whole(), inSteps(look.stance()));
    }

    /** Of the farthest in a crowd: where something is written or charged, or a body's time runs otherwise, a light and no more. */
    private static void far(PixelFrame frame, Worn worn, PixelStill still) {
        boolean charged = worn.gathers != null && worn.gathers.level() * worn.gathers.fade() > CHARGED_FROM;
        if ((worn.timed || charged || worn.write != null && worn.write.age() < LIGHT_TICKS) && still.ready(frame)) {
            frame.lay(still.place(PixelStill.SPARK), still.picture(PixelStill.SPARK), plane(frame, worn, before(worn)), cell(worn.height));
        }
    }

    /** The plane before a body, its arms as well, whichever way it stands. */
    private static double before(Worn worn) {
        return -(0.71 * worn.width + 0.10);
    }
}
