package rotp.addons.anubis.client.render;

import java.util.List;

import net.minecraft.util.Mth;
import rotp.addons.anubis.client.fx.Apparition;
import rotp.addons.anubis.client.fx.JackalScene;
import rotp.core.client.entityanim.pose.AnimFramePose;

/**
 * The spirit at a moment of its scene.
 *
 * @param opacity of the whole figure, 0 to 1
 * @param eyes how much of the light in its eyes is there, 0 to 1
 * @param carried how far it is on its way into a sword, 0 to 1
 */
record JackalPlay(AnimFramePose pose, Edge edge, float opacity, float eyes, float carried) {
    private static final float RISES_IN_TICKS = 5;
    private static final float CUT_BLEND_TICKS = 2;
    private static final float EYES_GO_OUT_IN_TICKS = 2;
    private static final float SHADE_OPACITY = 0.24F;
    private static final float SHADE_EYES = 0.9F;
    private static final float SHADE_COMES_TICKS = 2;
    private static final float SHADE_GOES_TICKS = 3;
    private static final float TORN_WHOLE_TICKS = 2;
    /** On the way into the sword, counted from when it begins to go. */
    private static final float INTO_ITS_OWN_TICKS = 7;
    private static final float INTO_THE_OTHER_AFTER_TICKS = 2;
    private static final float INTO_THE_OTHER_TICKS = 6;
    /** Before its holder's own eyes it goes a little earlier in a fit, or something of it would hang on at the rim of the picture. */
    private static final float FIT_BEFORE_OWN_EYES_LEAVES_AT = 18;
    private static final float FIT_BEFORE_OWN_EYES_LEAVES_IN_TICKS = 6;

    /** @param ownEyes whether it is its holder who looks at it, out of their own eyes: then it looks where they look */
    static JackalPlay of(Apparition jackal, JackalFigure figure, boolean leftHanded, boolean ownEyes, float partialTick) {
        JackalScene scene = jackal.scene();
        float ticks = jackal.ticks(partialTick);
        Look look = new Look(figure, leftHanded, ownEyes ? 0 : jackal.headDown(figure.look(), partialTick),
                ownEyes || scene == JackalScene.SHADE ? 0 : jackal.headTurn(partialTick));
        AnimFramePose pose = look.pose(scene, ticks);
        Apparition.Cut cut = jackal.cut();
        float sinceCut = jackal.sinceCut(partialTick);
        if (cut != null && sinceCut < CUT_BLEND_TICKS) {
            AnimFramePose before = look.pose(cut.scene(), cut.ticks() + sinceCut);
            before.blendToward(pose, sinceCut / CUT_BLEND_TICKS);
            pose = before;
        }
        float stays = jackal.stays(partialTick);
        return new JackalPlay(pose, edge(scene, ticks, cut == null, ownEyes), stays * opacity(scene, ticks), stays * eyes(scene, ticks),
                carried(scene, ticks - scene.leavesAt()));
    }

    /** One that is there only faintly must not take anything away that lies behind it. */
    boolean isFaint() {
        return opacity < 1;
    }

    private static Edge edge(JackalScene scene, float ticks, boolean comes, boolean ownEyes) {
        if (scene == JackalScene.SHADE || scene == JackalScene.TORN) {
            return Edge.NONE;
        }
        if (comes && ticks < RISES_IN_TICKS) {
            return Edge.at(ticks / RISES_IN_TICKS, true);
        }
        boolean earlier = ownEyes && scene == JackalScene.TAKES;
        float leavesAt = earlier ? FIT_BEFORE_OWN_EYES_LEAVES_AT : scene.leavesAt();
        float leavesIn = earlier ? FIT_BEFORE_OWN_EYES_LEAVES_IN_TICKS : scene.ticks() - scene.leavesAt();
        return ticks > leavesAt ? Edge.at((ticks - leavesAt) / leavesIn, false) : Edge.NONE;
    }

    private static float opacity(JackalScene scene, float ticks) {
        return switch (scene) {
            case SHADE -> SHADE_OPACITY * shade(ticks);
            case TORN -> 1 - Mth.clamp((ticks - TORN_WHOLE_TICKS) / (scene.ticks() - TORN_WHOLE_TICKS), 0, 1);
            default -> 1;
        };
    }

    private static float eyes(JackalScene scene, float ticks) {
        return switch (scene) {
            case SHADE -> SHADE_EYES * shade(ticks);
            case TORN -> opacity(scene, ticks);
            case BOWS -> Mth.clamp((scene.leavesAt() - ticks) / EYES_GO_OUT_IN_TICKS, 0, 1);
            default -> 1;
        };
    }

    private static float shade(float ticks) {
        return Mth.clamp(Math.min(ticks / SHADE_COMES_TICKS, (JackalScene.SHADE.ticks() - ticks) / SHADE_GOES_TICKS), 0, 1);
    }

    private static float carried(JackalScene scene, float leavesFor) {
        float share = switch (scene) {
            case BOWS -> leavesFor / INTO_ITS_OWN_TICKS;
            case GOES_OVER -> (leavesFor - INTO_THE_OTHER_AFTER_TICKS) / INTO_THE_OTHER_TICKS;
            default -> 0;
        };
        float by = Mth.clamp(share, 0, 1);
        return by * by * (3 - 2 * by);
    }

    private record Look(JackalFigure figure, boolean leftHanded, float headDown, float headTurn) {
        AnimFramePose pose(JackalScene scene, float ticks) {
            List<JackalScene.Part> parts = scene.parts();
            int now = parts.size() - 1;
            while (now > 0 && parts.get(now).from() > ticks) {
                now--;
            }
            JackalScene.Part part = parts.get(now);
            float since = ticks - part.from();
            // A shade is only a picture: the first moment of its clip.
            AnimFramePose pose = clip(part, scene == JackalScene.SHADE ? 0 : since);
            if (now == 0 || since >= part.blendTicks()) {
                return pose;
            }
            JackalScene.Part last = parts.get(now - 1);
            AnimFramePose before = clip(last, ticks - last.from());
            before.blendToward(pose, since / part.blendTicks());
            return before;
        }

        private AnimFramePose clip(JackalScene.Part part, float ticks) {
            return figure.clip(part.clip(), ticks, leftHanded, headDown, headTurn);
        }
    }
}
