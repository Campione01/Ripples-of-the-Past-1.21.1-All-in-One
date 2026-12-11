package rotp.addons.tusk.client.act1;

import net.minecraft.client.animation.AnimationChannel;
import net.minecraft.client.animation.AnimationDefinition;
import net.minecraft.client.animation.Keyframe;
import net.minecraft.client.animation.KeyframeAnimations;
import net.minecraft.client.animation.AnimationChannel.Interpolations;
import net.minecraft.client.animation.AnimationChannel.Targets;
import net.minecraft.client.animation.AnimationDefinition.Builder;

public final class Act1Animations {
    public static final AnimationDefinition Launch = Builder.withLength(0.3333F)
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(344.2048F, -8.8918F, -318.2615F), Interpolations.LINEAR),
                    new Keyframe(0.0833F, KeyframeAnimations.degreeVec(355.1382F, -17.425F, -363.7519F), Interpolations.LINEAR),
                    new Keyframe(0.3333F, KeyframeAnimations.degreeVec(344.2048F, -8.8918F, -318.2615F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(1.362F, -12.4383F, 16.6483F), Interpolations.LINEAR),
                    new Keyframe(0.0833F, KeyframeAnimations.posVec(7.2598F, -17.7002F, 17.8848F), Interpolations.LINEAR),
                    new Keyframe(0.3333F, KeyframeAnimations.posVec(1.362F, -12.4383F, 16.6483F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(-18.9274F, 10.5F, -42.2695F), Interpolations.LINEAR),
                    new Keyframe(0.0833F, KeyframeAnimations.degreeVec(-5.9334F, 20.7556F, 3.398F), Interpolations.LINEAR),
                    new Keyframe(0.3333F, KeyframeAnimations.degreeVec(-18.9274F, 10.5F, -42.2695F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(-1.0187F, -12.8081F, 17.3978F), Interpolations.LINEAR),
                    new Keyframe(0.0833F, KeyframeAnimations.posVec(-6.8395F, -18.0989F, 18.8557F), Interpolations.LINEAR),
                    new Keyframe(0.3333F, KeyframeAnimations.posVec(-1.0187F, -12.8081F, 17.3978F), Interpolations.CATMULLROM)
                }
            )
        )
        .build();
    public static final AnimationDefinition NAIL_FLOAT = Builder.withLength(0.5417F)
        .looping()
        .addAnimation(
            "bb_main",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR),
                    new Keyframe(0.25F, KeyframeAnimations.degreeVec(0.0F, -180.0F, 0.0F), Interpolations.LINEAR),
                    new Keyframe(0.5F, KeyframeAnimations.degreeVec(0.0F, -360.0F, 0.0F), Interpolations.LINEAR)
                }
            )
        )
        .addAnimation(
            "bb_main",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0417F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR),
                    new Keyframe(0.125F, KeyframeAnimations.posVec(0.0F, 0.25F, 0.0F), Interpolations.LINEAR),
                    new Keyframe(0.25F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR)
                }
            )
        )
        .build();
    public static final AnimationDefinition Shooting = Builder.withLength(0.1667F)
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.ROTATION, new Keyframe[]{new Keyframe(0.0F, KeyframeAnimations.degreeVec(344.2048F, -8.8918F, -318.2615F), Interpolations.LINEAR)}
            )
        )
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.POSITION, new Keyframe[]{new Keyframe(0.0F, KeyframeAnimations.posVec(1.362F, -12.4383F, 16.6483F), Interpolations.LINEAR)}
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.ROTATION, new Keyframe[]{new Keyframe(0.0F, KeyframeAnimations.degreeVec(-18.9274F, 10.5F, -42.2695F), Interpolations.LINEAR)}
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.POSITION, new Keyframe[]{new Keyframe(0.0F, KeyframeAnimations.posVec(-1.0187F, -12.8081F, 17.3978F), Interpolations.LINEAR)}
            )
        )
        .build();
    public static final AnimationDefinition Shockwave = Builder.withLength(0.6667F)
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(344.2048F, -8.8918F, -318.2615F), Interpolations.LINEAR),
                    new Keyframe(0.4167F, KeyframeAnimations.degreeVec(342.7251F, 5.3851F, -272.816F), Interpolations.LINEAR),
                    new Keyframe(0.5F, KeyframeAnimations.degreeVec(350.7038F, -15.5646F, -348.2242F), Interpolations.CATMULLROM),
                    new Keyframe(0.6667F, KeyframeAnimations.degreeVec(344.2048F, -8.8918F, -318.2615F), Interpolations.LINEAR)
                }
            )
        )
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(1.362F, -12.4383F, 16.6483F), Interpolations.LINEAR),
                    new Keyframe(0.4167F, KeyframeAnimations.posVec(-1.5889F, -9.8091F, 16.0317F), Interpolations.LINEAR),
                    new Keyframe(0.5F, KeyframeAnimations.posVec(1.362F, -12.4383F, 16.6483F), Interpolations.CATMULLROM),
                    new Keyframe(0.6667F, KeyframeAnimations.posVec(1.362F, -12.4383F, 16.6483F), Interpolations.LINEAR)
                }
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(-18.9274F, 10.5F, -42.2695F), Interpolations.LINEAR),
                    new Keyframe(0.4167F, KeyframeAnimations.degreeVec(-20.6125F, -6.4323F, -86.8436F), Interpolations.LINEAR),
                    new Keyframe(0.5F, KeyframeAnimations.degreeVec(-11.255F, 18.4991F, -12.3531F), Interpolations.CATMULLROM),
                    new Keyframe(0.6667F, KeyframeAnimations.degreeVec(-18.9274F, 10.5F, -42.2695F), Interpolations.LINEAR)
                }
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(-1.0187F, -12.8081F, 17.3978F), Interpolations.LINEAR),
                    new Keyframe(0.4167F, KeyframeAnimations.posVec(1.8904F, -10.1646F, 16.6711F), Interpolations.LINEAR),
                    new Keyframe(0.5F, KeyframeAnimations.posVec(-1.0187F, -12.8081F, 17.3978F), Interpolations.CATMULLROM),
                    new Keyframe(0.6667F, KeyframeAnimations.posVec(-1.0187F, -12.8081F, 17.3978F), Interpolations.LINEAR)
                }
            )
        )
        .build();
    public static final AnimationDefinition Shoot = Builder.withLength(0.5F)
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(344.2048F, -8.8918F, -318.2615F), Interpolations.LINEAR),
                    new Keyframe(0.125F, KeyframeAnimations.degreeVec(342.0701F, -2.2861F, -296.6367F), Interpolations.CATMULLROM),
                    new Keyframe(0.25F, KeyframeAnimations.degreeVec(344.2062F, -8.8955F, -318.265F), Interpolations.LINEAR)
                }
            )
        )
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.POSITION, new Keyframe[]{new Keyframe(0.0F, KeyframeAnimations.posVec(1.362F, -12.4383F, 16.6483F), Interpolations.LINEAR)}
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(-18.9274F, 10.5F, -42.2695F), Interpolations.LINEAR),
                    new Keyframe(0.125F, KeyframeAnimations.degreeVec(-21.2682F, 3.5639F, -61.1838F), Interpolations.CATMULLROM),
                    new Keyframe(0.25F, KeyframeAnimations.degreeVec(-18.4745F, 11.2986F, -39.8546F), Interpolations.LINEAR)
                }
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.POSITION, new Keyframe[]{new Keyframe(0.0F, KeyframeAnimations.posVec(-1.0187F, -12.8081F, 17.3978F), Interpolations.LINEAR)}
            )
        )
        .build();
    public static final AnimationDefinition FireBothRight = Builder.withLength(0.5417F)
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(344.2048F, -8.8918F, -318.2615F), Interpolations.LINEAR),
                    new Keyframe(0.125F, KeyframeAnimations.degreeVec(342.0701F, -2.2861F, -296.6367F), Interpolations.CATMULLROM),
                    new Keyframe(0.25F, KeyframeAnimations.degreeVec(344.2062F, -8.8955F, -318.265F), Interpolations.LINEAR),
                    new Keyframe(0.3333F, KeyframeAnimations.degreeVec(344.2062F, -8.8955F, -318.265F), Interpolations.LINEAR),
                    new Keyframe(0.5417F, KeyframeAnimations.degreeVec(344.2F, -8.89F, -318.26F), Interpolations.LINEAR)
                }
            )
        )
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(1.362F, -12.4383F, 16.6483F), Interpolations.LINEAR),
                    new Keyframe(0.25F, KeyframeAnimations.posVec(1.362F, -12.4383F, 16.6483F), Interpolations.LINEAR),
                    new Keyframe(0.3333F, KeyframeAnimations.posVec(1.362F, -12.4383F, 16.6483F), Interpolations.LINEAR),
                    new Keyframe(0.5417F, KeyframeAnimations.posVec(8.7321F, -19.0175F, 18.1954F), Interpolations.LINEAR)
                }
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(-18.9274F, 10.5F, -42.2695F), Interpolations.LINEAR),
                    new Keyframe(0.125F, KeyframeAnimations.degreeVec(-21.2682F, 3.5639F, -61.1838F), Interpolations.CATMULLROM),
                    new Keyframe(0.25F, KeyframeAnimations.degreeVec(-18.4745F, 11.2986F, -39.8546F), Interpolations.LINEAR)
                }
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.POSITION, new Keyframe[]{new Keyframe(0.0F, KeyframeAnimations.posVec(-1.0187F, -12.8081F, 17.3978F), Interpolations.LINEAR)}
            )
        )
        .build();
    public static final AnimationDefinition FireBothLeft = Builder.withLength(0.5417F)
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(344.2048F, -8.8918F, -318.2615F), Interpolations.LINEAR),
                    new Keyframe(0.125F, KeyframeAnimations.degreeVec(342.0701F, -2.2861F, -296.6367F), Interpolations.CATMULLROM),
                    new Keyframe(0.25F, KeyframeAnimations.degreeVec(344.2062F, -8.8955F, -318.265F), Interpolations.LINEAR)
                }
            )
        )
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.POSITION, new Keyframe[]{new Keyframe(0.0F, KeyframeAnimations.posVec(1.362F, -12.4383F, 16.6483F), Interpolations.LINEAR)}
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(-18.9274F, 10.5F, -42.2695F), Interpolations.LINEAR),
                    new Keyframe(0.125F, KeyframeAnimations.degreeVec(-21.2682F, 3.5639F, -61.1838F), Interpolations.CATMULLROM),
                    new Keyframe(0.25F, KeyframeAnimations.degreeVec(-18.4745F, 11.2986F, -39.8546F), Interpolations.LINEAR),
                    new Keyframe(0.3333F, KeyframeAnimations.degreeVec(-18.4745F, 11.2986F, -39.8546F), Interpolations.LINEAR),
                    new Keyframe(0.5F, KeyframeAnimations.degreeVec(-18.93F, 10.5F, -42.27F), Interpolations.LINEAR)
                }
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(-1.0187F, -12.8081F, 17.3978F), Interpolations.LINEAR),
                    new Keyframe(0.25F, KeyframeAnimations.posVec(-1.0187F, -12.8081F, 17.3978F), Interpolations.LINEAR),
                    new Keyframe(0.3333F, KeyframeAnimations.posVec(-1.0187F, -12.8081F, 17.3978F), Interpolations.LINEAR),
                    new Keyframe(0.5F, KeyframeAnimations.posVec(-8.2959F, -19.4236F, 19.2224F), Interpolations.LINEAR)
                }
            )
        )
        .build();
    public static final AnimationDefinition RaiseLeft = Builder.withLength(0.1667F)
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.ROTATION, new Keyframe[]{new Keyframe(0.0F, KeyframeAnimations.degreeVec(344.2048F, -8.8918F, -318.2615F), Interpolations.LINEAR)}
            )
        )
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.POSITION, new Keyframe[]{new Keyframe(0.0F, KeyframeAnimations.posVec(1.362F, -12.4383F, 16.6483F), Interpolations.LINEAR)}
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(-18.93F, 10.5F, -42.27F), Interpolations.LINEAR),
                    new Keyframe(0.1667F, KeyframeAnimations.degreeVec(-18.9274F, 10.5F, -42.2695F), Interpolations.LINEAR)
                }
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(-8.2959F, -19.4236F, 19.2224F), Interpolations.LINEAR),
                    new Keyframe(0.1667F, KeyframeAnimations.posVec(-1.0187F, -12.8081F, 17.3978F), Interpolations.LINEAR)
                }
            )
        )
        .build();
    public static final AnimationDefinition RaiseRight = Builder.withLength(0.1667F)
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(344.2F, -8.89F, -318.26F), Interpolations.LINEAR),
                    new Keyframe(0.1667F, KeyframeAnimations.degreeVec(344.2048F, -8.8918F, -318.2615F), Interpolations.LINEAR)
                }
            )
        )
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(8.7321F, -19.0175F, 18.1954F), Interpolations.LINEAR),
                    new Keyframe(0.1667F, KeyframeAnimations.posVec(1.362F, -12.4383F, 16.6483F), Interpolations.LINEAR)
                }
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.ROTATION, new Keyframe[]{new Keyframe(0.1667F, KeyframeAnimations.degreeVec(-18.9274F, 10.5F, -42.2695F), Interpolations.LINEAR)}
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.POSITION, new Keyframe[]{new Keyframe(0.1667F, KeyframeAnimations.posVec(-1.0187F, -12.8081F, 17.3978F), Interpolations.LINEAR)}
            )
        )
        .build();
}
