package rotp.addons.scarymonsters.client;

import rotp.core.client.entityanim.AnimationLoader;
import rotp.core.client.entityanim.AnimationSet;
import rotp.core.client.entityanim.RotpAnimDefinition;
import rotp.core.client.entityanim.molang.AnimMolangQuery.AnimMolangVariables;
import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.compat.v1_21_4.missingmethods.Model_1_21_2plus;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.kind.DinosaurKind;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * The 1.16 dinosaur was a GeckoLib entity whose controllers played the donor clips: {@code walk} while moving (sped up
 * by the movement attribute relative to the donor's 0.3), {@code idle} otherwise and {@code attack} for 15 ticks after
 * each swing. The port renders the same geometry through the core model loader and drives the clips through the core
 * animation system; R774's controller (CONTROLLER-SPEC) adds run, bite, swim, fly and glide, times the walk and run by
 * the distance travelled where the kind's gaits are known, fades between clips and turns the head to the look.
 */
public final class ScaryDinosaurModel extends EntityModel<ScaryDinosaurEntity> {
    public static final ResourceLocation CONTROLLED_ANIMS = ScaryDinosaurArt.SELF_FORM_ANIMATIONS;

    private static final ActionAnimIdentifier IDLE = ActionAnimIdentifier.getOrCreate("idle", true);
    private static final ActionAnimIdentifier WALK = ActionAnimIdentifier.getOrCreate("walk", false);
    private static final ActionAnimIdentifier RUN = ActionAnimIdentifier.getOrCreate("run", false);
    private static final ActionAnimIdentifier ATTACK = ActionAnimIdentifier.getOrCreate("attack", false);
    private static final ActionAnimIdentifier BITE = ActionAnimIdentifier.getOrCreate("bite", false);
    private static final ActionAnimIdentifier SWIM = ActionAnimIdentifier.getOrCreate("swim", false);
    private static final ActionAnimIdentifier FLY = ActionAnimIdentifier.getOrCreate("fly", false);
    private static final ActionAnimIdentifier GLIDE = ActionAnimIdentifier.getOrCreate("glide", false);
    private static final ActionAnimIdentifier EMERGE = ActionAnimIdentifier.getOrCreate("emerge", false);
    private static final ActionAnimIdentifier CRUMBLE = ActionAnimIdentifier.getOrCreate("crumble", false);
    private static final float DONOR_MOVEMENT_SPEED = 0.3F;
    private static final float MOVING_THRESHOLD = 0.05F;
    private static final float DEG_TO_RAD = (float) Math.PI / 180.0F;
    private static final float BLOCK_UNITS = 16.0F;
    /** Each dinosaur's controller; a model is shared by every dinosaur of its kind. */
    private static final Map<ScaryDinosaurEntity, DinosaurMotion> MOTIONS = new WeakHashMap<>();
    /** No offsets: a bone the outgoing clip posed and the incoming one does not goes back to rest with the fade. */
    private static final AnimFramePose.ModelPartFrame REST = new AnimFramePose.ModelPartFrame();

    private final ModelPart root;
    private final ScaryDinosaurArt.LookBones look;
    private final ResourceLocation animSetPath;
    @Nullable private final ScaryDinosaurType type;
    /** The entity being drawn's tint (setupAnim runs right before renderToBuffer for each entity); -1 for none. */
    private int tint = -1;
    /** The entity being drawn's material and its kind's tint rules by bone (empty: {@link #tint} on the whole model). */
    private int material = -1;
    private Map<String, String> boneTints = Map.of();

    public ScaryDinosaurModel(ModelPart root) {
        this(root, ScaryDinosaurType.MEDIUM);
    }

    public ScaryDinosaurModel(ModelPart root, ResourceLocation animSetPath) {
        this(root, animSetPath, null);
    }

    ScaryDinosaurModel(ModelPart root, ScaryDinosaurType type) {
        this(root, ScaryDinosaurArt.animations(type), type);
    }

    ScaryDinosaurModel(ModelPart root, ResourceLocation animSetPath, @Nullable ScaryDinosaurType type) {
        this.root = root;
        this.look = ScaryDinosaurArt.lookBones(root, animSetPath);
        this.animSetPath = animSetPath;
        this.type = type;
        ((Model_1_21_2plus) (Object) this).jojo_ripples$initRoot(root);
    }

    @Override
    public void setupAnim(
            ScaryDinosaurEntity entity,
            float limbSwing,
            float limbSwingAmount,
            float ageInTicks,
            float netHeadYaw,
            float headPitch) {
        root.getAllParts().forEach(ModelPart::resetPose);
        material = entity.getMaterialColor();
        tint = ScaryDinosaurArt.tint(material);
        boneTints = entity.getKind().profile().tint();
        float partialTick = ageInTicks - entity.tickCount;
        AnimationLoader loader = AnimationLoader.getInstance();
        AnimationSet anims = loader != null ? loader.getAnimSet(animSetPath) : null;
        if (anims != null) {
            AnimationSet controlled = type != null && entity.hasPossessedPlayer()
                    ? loader.getAnimSet(ScaryDinosaurArt.controlledAnimations(type)) : null;
            DinosaurMotion motion = MOTIONS.computeIfAbsent(entity, key -> new DinosaurMotion());
            DinosaurGaits.Gaits gaits = controlled == null ? DinosaurGaits.of(animSetPath) : null;
            float scale = ScaryDinosaurRenderer.sourceScale(entity);
            motion.follow(entity.tickCount, entity.getX(), entity.getY(), entity.getZ(),
                    BLOCK_UNITS / (scale > 0.0F ? scale : 1.0F), gaits,
                    ScaryDinosaurArt.clip(RUN, anims, controlled) != null);

            // the swing it shows: the server's synced one; a dinosaur outside the level (a form's proxy) has only its own
            boolean inLevel = entity.isAddedToLevel();
            DinosaurKind.Melee melee = entity.getKind().profile().melee();
            long shownSwing = motion.swing();
            RotpAnimDefinition shownStrike = shownSwing < 0L ? null
                    : strike(anims, controlled, DinosaurPresentation.bites(entity.getUUID(), shownSwing, melee));
            long latest = inLevel ? entity.getMeleeTick() : entity.swinging && entity.swingTime <= 0 ? entity.tickCount : -1L;
            long swing = motion.showSwing(latest, shownStrike != null ? shownStrike.lengthInSeconds : 0.0F);
            long now = entity.level().getGameTime();
            float meleeSeconds = DinosaurPresentation.sinceSeconds(inLevel ? now : entity.tickCount, partialTick, swing);

            boolean moving;
            float gaitSeconds;
            float gaitLength;
            float gaitRate;
            if (gaits != null) {
                moving = motion.moving(gaits);
                gaitSeconds = motion.gaitSeconds(gaits, partialTick);
                gaitLength = motion.gaitLength(gaits);
                gaitRate = motion.gaitRate();
            } else {
                // clips without gaits: the 1.16 walk, by age and the movement attribute
                gaitRate = (float) (entity.getAttributeValue(Attributes.MOVEMENT_SPEED) / DONOR_MOVEMENT_SPEED);
                moving = entity.walkAnimation.speed(partialTick) > MOVING_THRESHOLD;
                gaitSeconds = ageInTicks / 20.0F * gaitRate;
                gaitLength = 0.0F;
            }
            Shown shown = choose(anims, controlled, new Frame(
                    DinosaurPresentation.sinceSeconds(now, partialTick, entity.getCrumbleTick()),
                    DinosaurPresentation.sinceSeconds(now, partialTick, entity.getEmergeTick()), meleeSeconds, swing,
                    swing >= 0L && DinosaurPresentation.bites(entity.getUUID(), swing, melee),
                    DinosaurMotion.place(inLevel, entity.onGround(), entity.isInWater(), motion.climb()), moving,
                    gaits != null && motion.running(), gaitSeconds, gaitLength, gaitRate, ageInTicks / 20.0F));
            if (shown != null) {
                pose(AnimMolangVariables.extract(entity, partialTick), shown, motion.show(shown, ageInTicks));
            }
        }
        turnToLook(root, look, netHeadYaw, headPitch);
    }

    /** The clip fading out at full weight, then the shown one at its fade's weight (CONTROLLER-SPEC 6). */
    private void pose(AnimMolangVariables variables, Shown shown, DinosaurMotion.Fade fade) {
        List<String> fading = List.of();
        if (fade.anim() != null) {
            AnimFramePose outgoing = fade.anim().calcAnimPose(variables, null, fade.seconds(), 1.0F);
            RotpAnimDefinition.animate(this, outgoing);
            fading = List.copyOf(outgoing.pose.keySet());
        }
        AnimFramePose frame = shown.anim().calcAnimPose(variables, null, shown.seconds(), 1.0F);
        frame.blendWeight = fade.weight();
        RotpAnimDefinition.animate(this, frame);
        for (String bone : fading) {
            if (frame.getIfPresent(bone) != null) continue;
            ModelPart part = RotpAnimDefinition.getModelPart(bone, this, null, (Model_1_21_2plus) (Object) this);
            if (part != null) REST.apply(part, fade.weight(), false);
        }
        frame.blendWeight = 1.0F;
    }

    /**
     * CONTROLLER-SPEC 7: the look (the head's yaw from the body's, degrees) on the neck and head after the clip's pose, the
     * root turning for what they cannot take. A rig without a head only faces its body.
     */
    static void turnToLook(ModelPart root, ScaryDinosaurArt.LookBones look, float netHeadYaw, float headPitch) {
        if (look.head() == null) return;
        float[] turn = DinosaurPresentation.look(netHeadYaw, headPitch, look.neck() != null);
        if (look.flat() != null) {
            turnFlat(look, turn);
        } else {
            if (look.neck() != null) look.neck().yRot += turn[0] * DEG_TO_RAD;
            look.head().yRot += turn[1] * DEG_TO_RAD;
            look.head().xRot += turn[3] * DEG_TO_RAD;
        }
        root.yRot += turn[2] * DEG_TO_RAD;
    }

    /**
     * A flat rig pivots its head and neck at the body's centre, so turning them there swings the head away from the neck.
     * The neck turns about its joint on the trunk and takes the head along; then the head turns about its joint on the
     * neck. Each joint rides the part it sits on as the clip posed it.
     */
    private static void turnFlat(ScaryDinosaurArt.LookBones look, float[] turn) {
        ScaryDinosaurArt.FlatJoints flat = look.flat();
        if (turn[0] != 0.0F) {
            Quaternionf neckTurn = new Quaternionf().rotationY(turn[0] * DEG_TO_RAD);
            Vector3f neckJoint = carried(flat.trunk(), flat.neckOnTrunk());
            turnAbout(look.neck(), neckJoint, neckTurn);
            turnAbout(look.head(), neckJoint, neckTurn);
        }
        if (turn[1] != 0.0F || turn[3] != 0.0F) {
            Vector3f headJoint = carried(look.neck(), flat.headOnNeck());
            turnAbout(look.head(), headJoint, new Quaternionf().rotationZYX(0.0F, turn[1] * DEG_TO_RAD, turn[3] * DEG_TO_RAD));
        }
    }

    /** Where a point of a part's own space is in its parent's, with the part as posed now. */
    static Vector3f carried(ModelPart part, Vector3f local) {
        return rotation(part).transform(new Vector3f(local)).add(part.x, part.y, part.z);
    }

    private static void turnAbout(ModelPart part, Vector3f pivot, Quaternionf turn) {
        Vector3f position = turn.transform(new Vector3f(part.x, part.y, part.z).sub(pivot)).add(pivot);
        part.setPos(position.x, position.y, position.z);
        // rotationZYX inverted is rotationXYZ of the negated angles (as OfficialPlayerBones.fold)
        Vector3f angles = new Quaternionf(turn).mul(rotation(part)).conjugate().getEulerAnglesXYZ(new Vector3f()).negate();
        part.setRotation(angles.x, angles.y, angles.z);
    }

    private static Quaternionf rotation(ModelPart part) {
        return new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot);
    }

    /** Turns the posed model to face its body's yaw (degrees, the entity's), after setupAnim. */
    void faceBody(float bodyYaw) {
        faceBody(root, bodyYaw);
    }

    static void faceBody(ModelPart root, float bodyYaw) {
        root.yRot += bodyYaw * DEG_TO_RAD;
    }

    static boolean hasRequiredAnimations(ResourceLocation path) {
        AnimationLoader loader = AnimationLoader.getInstance();
        AnimationSet anims = loader != null ? loader.getAnimSet(path) : null;
        return anims != null && anims.getNamedAnim(IDLE) != null && anims.getNamedAnim(WALK) != null
                && anims.getNamedAnim(ATTACK) != null;
    }

    /**
     * A clip and the time into it, in seconds, the model is posed at; how fast that time runs (clip seconds a second),
     * whether the clip loops, whether it fades in and out, and the swing a strike belongs to (0 for the rest).
     */
    record Shown(RotpAnimDefinition anim, float seconds, float rate, boolean loop, boolean blends, long key) {}

    /**
     * What the controller knows at one frame: the seconds since the crumble, the emergence and the shown swing (negative
     * when none), the swing and whether it bites, where the dinosaur is, whether it moves and runs, its walk/run clip
     * time and the length that time loops over (0: plain seconds of the walk, for clips without gaits) and its rate, and
     * its age in seconds.
     */
    record Frame(float crumbleSeconds, float emergeSeconds, float meleeSeconds, long swing, boolean bite,
            DinosaurMotion.Place place, boolean moving, boolean running, float gaitSeconds, float gaitLength,
            float gaitRate, float ageSeconds) {}

    /**
     * What a dinosaur shows, highest first: an attack-born dinosaur's crumble, held on its last frame until the server
     * removes it; its kind's emerge clip while it comes out of its source; the swing's bite or strike for the clip's own
     * length; fly, or glide while it sinks, in the air; swim, or a half-paced walk, afloat; run, walk; idle. A kind
     * without a clip falls back: bite to attack, glide to fly, swim to the paddling walk, run to walk.
     */
    @Nullable
    static Shown choose(AnimationSet own, @Nullable AnimationSet controlled, Frame frame) {
        RotpAnimDefinition crumble = own.getNamedAnim(CRUMBLE);
        if (crumble != null && frame.crumbleSeconds() >= 0.0F) {
            return new Shown(crumble, Math.min(frame.crumbleSeconds(), crumble.lengthInSeconds), 1.0F, false, false, 0L);
        }
        RotpAnimDefinition emerge = own.getNamedAnim(EMERGE);
        if (emerge != null && frame.emergeSeconds() >= 0.0F && frame.emergeSeconds() < emerge.lengthInSeconds) {
            return new Shown(emerge, frame.emergeSeconds(), 1.0F, false, false, 0L);
        }
        RotpAnimDefinition strike = strike(own, controlled, frame.bite());
        if (strike != null && frame.meleeSeconds() >= 0.0F && frame.meleeSeconds() < strike.lengthInSeconds) {
            return new Shown(strike, frame.meleeSeconds(), 1.0F, false, true, frame.swing());
        }
        DinosaurMotion.Place place = frame.place();
        if (place == DinosaurMotion.Place.CLIMBING || place == DinosaurMotion.Place.DESCENDING) {
            RotpAnimDefinition glide = place == DinosaurMotion.Place.DESCENDING
                    ? ScaryDinosaurArt.clip(GLIDE, own, controlled) : null;
            RotpAnimDefinition fly = glide != null ? glide : ScaryDinosaurArt.clip(FLY, own, controlled);
            if (fly != null) return aged(fly, frame.ageSeconds(), 1.0F);
        }
        if (place == DinosaurMotion.Place.FLOATING) {
            RotpAnimDefinition swim = ScaryDinosaurArt.clip(SWIM, own, controlled);
            if (swim != null) return aged(swim, frame.ageSeconds(), 1.0F);
            RotpAnimDefinition walk = ScaryDinosaurArt.clip(WALK, own, controlled);
            if (walk != null) return aged(walk, frame.ageSeconds(), DinosaurPresentation.PADDLE_RATE);
        }
        if (frame.moving()) {
            RotpAnimDefinition run = frame.running() ? ScaryDinosaurArt.clip(RUN, own, controlled) : null;
            RotpAnimDefinition stride = run != null ? run : ScaryDinosaurArt.clip(WALK, own, controlled);
            if (stride != null) return stride(stride, frame);
        }
        RotpAnimDefinition idle = ScaryDinosaurArt.clip(IDLE, own, controlled);
        return idle != null ? aged(idle, frame.ageSeconds(), 1.0F) : null;
    }

    /** The swing's clip: its bite if it bites and the kind has one, else its strike. */
    @Nullable
    static RotpAnimDefinition strike(AnimationSet own, @Nullable AnimationSet controlled, boolean bite) {
        RotpAnimDefinition clip = bite ? ScaryDinosaurArt.clip(BITE, own, controlled) : null;
        return clip != null ? clip : ScaryDinosaurArt.clip(ATTACK, own, controlled);
    }

    private static Shown aged(RotpAnimDefinition anim, float ageSeconds, float rate) {
        return new Shown(anim, loopTime(anim, ageSeconds * rate), rate, true, true, 0L);
    }

    /** A walk or run at the gait's place in its stride, whichever of the two loops it is. */
    private static Shown stride(RotpAnimDefinition anim, Frame frame) {
        if (!(frame.gaitLength() > 0.0F) || !(anim.lengthInSeconds > 0.0F)) {
            return new Shown(anim, loopTime(anim, frame.gaitSeconds()), frame.gaitRate(), true, true, 0L);
        }
        float share = anim.lengthInSeconds / frame.gaitLength();
        return new Shown(anim, DinosaurPresentation.wrap(frame.gaitSeconds() * share, anim.lengthInSeconds),
                frame.gaitRate() * share, true, true, 0L);
    }

    private static float loopTime(RotpAnimDefinition anim, float seconds) {
        if (anim == null || anim.lengthInSeconds <= 0.0F) {
            return seconds;
        }
        return seconds % anim.lengthInSeconds;
    }

    @Override
    public void renderToBuffer(
            PoseStack stack,
            VertexConsumer buffer,
            int light,
            int overlay,
            int color) {
        if (!boneTints.isEmpty()) {
            ScaryDinosaurArt.renderTinted(root, stack, buffer, light, overlay, color, boneTints, material);
            return;
        }
        root.render(stack, buffer, light, overlay, tint == -1 ? color : FastColor.ARGB32.multiply(color, tint));
    }
}
