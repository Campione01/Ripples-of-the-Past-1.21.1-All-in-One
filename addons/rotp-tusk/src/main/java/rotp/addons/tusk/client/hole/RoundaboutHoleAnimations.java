package rotp.addons.tusk.client.hole;

import net.minecraft.client.animation.AnimationChannel;
import net.minecraft.client.animation.AnimationDefinition;
import net.minecraft.client.animation.Keyframe;
import net.minecraft.client.animation.KeyframeAnimations;
import net.minecraft.client.animation.AnimationChannel.Interpolations;
import net.minecraft.client.animation.AnimationChannel.Targets;
import net.minecraft.client.animation.AnimationDefinition.Builder;

public final class RoundaboutHoleAnimations {
    public static final AnimationDefinition LEFT_ARM_ENTER = Builder.withLength(0.5833F)
        .addAnimation(
            "head",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2222F, KeyframeAnimations.degreeVec(-117.5F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3056F, KeyframeAnimations.degreeVec(-190.2473F, -78.8834F, 94.4265F), Interpolations.CATMULLROM),
                    new Keyframe(0.3611F, KeyframeAnimations.degreeVec(-262.2685F, -23.8242F, 177.3558F), Interpolations.CATMULLROM),
                    new Keyframe(0.4167F, KeyframeAnimations.degreeVec(-214.9576F, 75.0655F, 228.1283F), Interpolations.CATMULLROM),
                    new Keyframe(0.5556F, KeyframeAnimations.degreeVec(-9.1894F, 36.6643F, 406.7195F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "head",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.posVec(0.0F, -9.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2222F, KeyframeAnimations.posVec(0.0F, -20.56F, 6.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3056F, KeyframeAnimations.posVec(-5.0F, -20.56F, 6.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3611F, KeyframeAnimations.posVec(-5.0F, -22.56F, 6.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.4167F, KeyframeAnimations.posVec(-3.0F, -22.56F, 4.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.5556F, KeyframeAnimations.posVec(-1.0F, -24.56F, 4.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "head",
            new AnimationChannel(
                Targets.SCALE,
                new Keyframe[]{
                    new Keyframe(0.4167F, KeyframeAnimations.scaleVec(1.0, 1.0, 1.0), Interpolations.LINEAR),
                    new Keyframe(0.5556F, KeyframeAnimations.scaleVec(1.0, 0.9F, 1.0), Interpolations.LINEAR)
                }
            )
        )
        .addAnimation(
            "body",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.degreeVec(-15.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2222F, KeyframeAnimations.degreeVec(-90.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3056F, KeyframeAnimations.degreeVec(-90.0F, -65.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3611F, KeyframeAnimations.degreeVec(90.0F, -27.5F, -180.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.4167F, KeyframeAnimations.degreeVec(102.5F, 37.5F, -180.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.5556F, KeyframeAnimations.degreeVec(0.7562F, 60.825F, -246.6464F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "body",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.posVec(0.0F, -9.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2222F, KeyframeAnimations.posVec(0.0F, -19.0F, 7.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3056F, KeyframeAnimations.posVec(-5.0F, -21.0F, 7.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3611F, KeyframeAnimations.posVec(-5.0F, -22.0F, 6.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.4167F, KeyframeAnimations.posVec(-3.0F, -22.0F, 2.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.5556F, KeyframeAnimations.posVec(-1.0F, -25.0F, 3.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(-60.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.0833F, KeyframeAnimations.degreeVec(-74.4644F, -66.5534F, -8.6931F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.degreeVec(-171.7097F, -39.2732F, 77.0371F), Interpolations.CATMULLROM),
                    new Keyframe(0.2222F, KeyframeAnimations.degreeVec(-177.9033F, -39.9541F, 86.7378F), Interpolations.CATMULLROM),
                    new Keyframe(0.3056F, KeyframeAnimations.degreeVec(-147.5284F, -87.0056F, 55.6485F), Interpolations.CATMULLROM),
                    new Keyframe(0.3611F, KeyframeAnimations.degreeVec(-266.7461F, -39.0635F, 176.1037F), Interpolations.CATMULLROM),
                    new Keyframe(0.4167F, KeyframeAnimations.degreeVec(-282.4276F, 10.8803F, 178.6416F), Interpolations.CATMULLROM),
                    new Keyframe(0.5F, KeyframeAnimations.degreeVec(-399.6141F, 70.4514F, 129.8326F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.0833F, KeyframeAnimations.posVec(1.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.posVec(1.0F, -10.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2222F, KeyframeAnimations.posVec(1.0F, -17.0F, 5.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3056F, KeyframeAnimations.posVec(-6.0F, -19.0F, 10.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3611F, KeyframeAnimations.posVec(-13.0F, -19.0F, 10.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.4167F, KeyframeAnimations.posVec(-13.0F, -19.0F, 1.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.5F, KeyframeAnimations.posVec(-6.0F, -25.0F, 1.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.5556F, KeyframeAnimations.posVec(-5.0F, -25.0F, 1.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.SCALE,
                new Keyframe[]{
                    new Keyframe(0.4167F, KeyframeAnimations.scaleVec(1.0, 1.0, 1.0), Interpolations.CATMULLROM),
                    new Keyframe(0.5F, KeyframeAnimations.scaleVec(0.7F, 0.8F, 0.7F), Interpolations.CATMULLROM),
                    new Keyframe(0.5556F, KeyframeAnimations.scaleVec(0.0, 0.0, 0.0), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(-149.3966F, -44.057F, 93.1966F), Interpolations.CATMULLROM),
                    new Keyframe(0.0278F, KeyframeAnimations.degreeVec(-109.9972F, 19.9618F, 41.6901F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2222F, KeyframeAnimations.degreeVec(-81.7808F, 13.9955F, -14.4327F), Interpolations.CATMULLROM),
                    new Keyframe(0.3056F, KeyframeAnimations.degreeVec(-99.2808F, 13.9955F, -14.4327F), Interpolations.CATMULLROM),
                    new Keyframe(0.3611F, KeyframeAnimations.degreeVec(-100.2031F, -27.9464F, -7.3478F), Interpolations.CATMULLROM),
                    new Keyframe(0.4167F, KeyframeAnimations.degreeVec(-260.4778F, -18.929F, 164.7158F), Interpolations.CATMULLROM),
                    new Keyframe(0.5556F, KeyframeAnimations.degreeVec(-317.7546F, 64.806F, 143.9825F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.posVec(0.0F, -10.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2222F, KeyframeAnimations.posVec(1.0F, -16.0F, 3.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3056F, KeyframeAnimations.posVec(1.0F, -19.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3611F, KeyframeAnimations.posVec(5.0F, -20.0F, 7.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.4167F, KeyframeAnimations.posVec(3.0F, -20.0F, 7.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.5556F, KeyframeAnimations.posVec(0.0F, -21.0F, 7.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "left_leg",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0833F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.degreeVec(90.0F, 10.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2222F, KeyframeAnimations.degreeVec(50.0F, 10.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3056F, KeyframeAnimations.degreeVec(-80.0091F, -9.7024F, -3.4542F), Interpolations.CATMULLROM),
                    new Keyframe(0.3611F, KeyframeAnimations.degreeVec(65.4653F, -65.6804F, -159.1685F), Interpolations.CATMULLROM),
                    new Keyframe(0.4167F, KeyframeAnimations.degreeVec(58.3901F, 31.8161F, -187.9355F), Interpolations.CATMULLROM),
                    new Keyframe(0.5556F, KeyframeAnimations.degreeVec(115.89F, 126.82F, -175.44F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "left_leg",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0833F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.posVec(0.0F, -10.0F, -4.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2222F, KeyframeAnimations.posVec(0.0F, -5.0F, -7.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3056F, KeyframeAnimations.posVec(6.0F, -8.0F, 4.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3611F, KeyframeAnimations.posVec(-2.0F, -8.0F, 18.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.4167F, KeyframeAnimations.posVec(-15.0F, -11.0F, 11.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.5556F, KeyframeAnimations.posVec(-13.0F, -7.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "right_leg",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0833F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.degreeVec(90.0F, -10.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2222F, KeyframeAnimations.degreeVec(50.0F, -10.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3056F, KeyframeAnimations.degreeVec(-72.659F, 31.7843F, 23.6093F), Interpolations.CATMULLROM),
                    new Keyframe(0.3611F, KeyframeAnimations.degreeVec(-80.5831F, -40.3478F, 1.4145F), Interpolations.CATMULLROM),
                    new Keyframe(0.4167F, KeyframeAnimations.degreeVec(71.8021F, -29.0179F, -168.4587F), Interpolations.CATMULLROM),
                    new Keyframe(0.5556F, KeyframeAnimations.degreeVec(-83.6223F, 64.272F, -381.7462F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "right_leg",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0833F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.posVec(0.0F, -10.0F, -4.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2222F, KeyframeAnimations.posVec(0.0F, -5.0F, -7.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3056F, KeyframeAnimations.posVec(9.0F, -9.0F, -1.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3611F, KeyframeAnimations.posVec(4.0F, -9.0F, 16.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.4167F, KeyframeAnimations.posVec(-6.0F, -10.0F, 13.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.5556F, KeyframeAnimations.posVec(-9.0F, -6.0F, 5.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .build();
    public static final AnimationDefinition RIGHT_ARM_ENTER = Builder.withLength(0.5833F)
        .addAnimation(
            "head",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2222F, KeyframeAnimations.degreeVec(-117.5F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3056F, KeyframeAnimations.degreeVec(-190.2473F, 78.8834F, -94.4265F), Interpolations.CATMULLROM),
                    new Keyframe(0.3611F, KeyframeAnimations.degreeVec(-262.2685F, 23.8242F, -177.3558F), Interpolations.CATMULLROM),
                    new Keyframe(0.4167F, KeyframeAnimations.degreeVec(-214.9576F, -75.0655F, -228.1283F), Interpolations.CATMULLROM),
                    new Keyframe(0.5556F, KeyframeAnimations.degreeVec(-9.1894F, -36.6643F, -406.7195F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "head",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.posVec(0.0F, -9.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2222F, KeyframeAnimations.posVec(0.0F, -20.56F, 6.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3056F, KeyframeAnimations.posVec(5.0F, -20.56F, 6.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3611F, KeyframeAnimations.posVec(5.0F, -22.56F, 6.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.4167F, KeyframeAnimations.posVec(3.0F, -22.56F, 4.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.5556F, KeyframeAnimations.posVec(1.0F, -24.56F, 4.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "body",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.degreeVec(-15.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2222F, KeyframeAnimations.degreeVec(-90.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3056F, KeyframeAnimations.degreeVec(-90.0F, 65.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3611F, KeyframeAnimations.degreeVec(90.0F, 27.5F, 180.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.4167F, KeyframeAnimations.degreeVec(102.5F, -37.5F, 180.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.5556F, KeyframeAnimations.degreeVec(0.7562F, -60.825F, 246.6464F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "body",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.posVec(0.0F, -9.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2222F, KeyframeAnimations.posVec(0.0F, -19.0F, 7.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3056F, KeyframeAnimations.posVec(5.0F, -21.0F, 7.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3611F, KeyframeAnimations.posVec(5.0F, -22.0F, 6.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.4167F, KeyframeAnimations.posVec(3.0F, -22.0F, 2.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.5556F, KeyframeAnimations.posVec(1.0F, -25.0F, 3.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(-149.3966F, 44.057F, -93.1966F), Interpolations.CATMULLROM),
                    new Keyframe(0.0278F, KeyframeAnimations.degreeVec(-109.9972F, -19.9618F, -41.6901F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2222F, KeyframeAnimations.degreeVec(-81.7808F, -13.9955F, 14.4327F), Interpolations.CATMULLROM),
                    new Keyframe(0.3056F, KeyframeAnimations.degreeVec(-99.2808F, -13.9955F, 14.4327F), Interpolations.CATMULLROM),
                    new Keyframe(0.3611F, KeyframeAnimations.degreeVec(-100.2031F, 27.9464F, 7.3478F), Interpolations.CATMULLROM),
                    new Keyframe(0.4167F, KeyframeAnimations.degreeVec(-260.4778F, 18.929F, -164.7158F), Interpolations.CATMULLROM),
                    new Keyframe(0.5556F, KeyframeAnimations.degreeVec(-317.7546F, -64.806F, -143.9825F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.posVec(0.0F, -10.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2222F, KeyframeAnimations.posVec(-1.0F, -16.0F, 3.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3056F, KeyframeAnimations.posVec(-1.0F, -19.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3611F, KeyframeAnimations.posVec(-5.0F, -20.0F, 7.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.4167F, KeyframeAnimations.posVec(-3.0F, -20.0F, 7.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.5556F, KeyframeAnimations.posVec(0.0F, -21.0F, 7.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(-60.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.0833F, KeyframeAnimations.degreeVec(-74.4644F, 66.5534F, 8.6931F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.degreeVec(-171.7097F, 39.2732F, -77.0371F), Interpolations.CATMULLROM),
                    new Keyframe(0.2222F, KeyframeAnimations.degreeVec(-177.9033F, 39.9541F, -86.7378F), Interpolations.CATMULLROM),
                    new Keyframe(0.3056F, KeyframeAnimations.degreeVec(-147.5284F, 87.0056F, -55.6485F), Interpolations.CATMULLROM),
                    new Keyframe(0.3611F, KeyframeAnimations.degreeVec(-266.7461F, 39.0635F, -176.1037F), Interpolations.CATMULLROM),
                    new Keyframe(0.4167F, KeyframeAnimations.degreeVec(-282.4276F, -10.8803F, -178.6416F), Interpolations.CATMULLROM),
                    new Keyframe(0.5F, KeyframeAnimations.degreeVec(-399.6141F, -70.4514F, -129.8326F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.0833F, KeyframeAnimations.posVec(-1.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.posVec(-1.0F, -10.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2222F, KeyframeAnimations.posVec(-1.0F, -17.0F, 5.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3056F, KeyframeAnimations.posVec(6.0F, -19.0F, 10.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3611F, KeyframeAnimations.posVec(13.0F, -19.0F, 10.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.4167F, KeyframeAnimations.posVec(13.0F, -19.0F, 1.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.5F, KeyframeAnimations.posVec(6.0F, -25.0F, 1.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.5556F, KeyframeAnimations.posVec(5.0F, -25.0F, 1.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.SCALE,
                new Keyframe[]{
                    new Keyframe(0.4167F, KeyframeAnimations.scaleVec(1.0, 1.0, 1.0), Interpolations.CATMULLROM),
                    new Keyframe(0.5F, KeyframeAnimations.scaleVec(0.7F, 0.8F, 0.7F), Interpolations.CATMULLROM),
                    new Keyframe(0.5556F, KeyframeAnimations.scaleVec(0.0, 0.0, 0.0), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "left_leg",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0833F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.degreeVec(90.0F, 10.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2222F, KeyframeAnimations.degreeVec(50.0F, 10.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3056F, KeyframeAnimations.degreeVec(-72.659F, -31.7843F, -23.6093F), Interpolations.CATMULLROM),
                    new Keyframe(0.3611F, KeyframeAnimations.degreeVec(-80.5831F, 40.3478F, -1.4145F), Interpolations.CATMULLROM),
                    new Keyframe(0.4167F, KeyframeAnimations.degreeVec(71.8021F, 29.0179F, 168.4587F), Interpolations.CATMULLROM),
                    new Keyframe(0.5556F, KeyframeAnimations.degreeVec(-83.6223F, -64.272F, 381.7462F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "left_leg",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0833F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.posVec(0.0F, -10.0F, -4.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2222F, KeyframeAnimations.posVec(0.0F, -5.0F, -7.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3056F, KeyframeAnimations.posVec(-9.0F, -9.0F, -1.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3611F, KeyframeAnimations.posVec(-4.0F, -9.0F, 16.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.4167F, KeyframeAnimations.posVec(6.0F, -10.0F, 13.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.5556F, KeyframeAnimations.posVec(9.0F, -6.0F, 5.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "right_leg",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0833F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.degreeVec(90.0F, -10.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2222F, KeyframeAnimations.degreeVec(50.0F, -10.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3056F, KeyframeAnimations.degreeVec(-80.0091F, 9.7024F, 3.4542F), Interpolations.CATMULLROM),
                    new Keyframe(0.3611F, KeyframeAnimations.degreeVec(65.4653F, 65.6804F, 159.1685F), Interpolations.CATMULLROM),
                    new Keyframe(0.4167F, KeyframeAnimations.degreeVec(58.3901F, -31.8161F, 187.9355F), Interpolations.CATMULLROM),
                    new Keyframe(0.5556F, KeyframeAnimations.degreeVec(115.89F, -126.82F, 175.44F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "right_leg",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0833F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.posVec(0.0F, -10.0F, -4.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2222F, KeyframeAnimations.posVec(0.0F, -5.0F, -7.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3056F, KeyframeAnimations.posVec(-6.0F, -8.0F, 4.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3611F, KeyframeAnimations.posVec(2.0F, -8.0F, 18.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.4167F, KeyframeAnimations.posVec(15.0F, -11.0F, 11.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.5556F, KeyframeAnimations.posVec(13.0F, -7.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .build();
    public static final AnimationDefinition LEFT_ARM_EXIT = Builder.withLength(0.2917F)
        .addAnimation(
            "head",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(-9.1894F, 36.6643F, 406.7195F), Interpolations.CATMULLROM),
                    new Keyframe(0.1458F, KeyframeAnimations.degreeVec(-112.1045F, 16.5966F, 364.8901F), Interpolations.CATMULLROM),
                    new Keyframe(0.2083F, KeyframeAnimations.degreeVec(33.1717F, 3.7739F, 355.0172F), Interpolations.CATMULLROM),
                    new Keyframe(0.2917F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 360.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "head",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(-1.0F, -24.56F, 4.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1458F, KeyframeAnimations.posVec(-1.0F, -20.56F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2083F, KeyframeAnimations.posVec(0.0F, -9.5F, -6.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2917F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "head",
            new AnimationChannel(
                Targets.SCALE,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.scaleVec(1.0, 0.9F, 1.0), Interpolations.LINEAR),
                    new Keyframe(0.0417F, KeyframeAnimations.scaleVec(1.0, 1.0, 1.0), Interpolations.LINEAR)
                }
            )
        )
        .addAnimation(
            "body",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(0.7562F, 60.825F, -246.6464F), Interpolations.CATMULLROM),
                    new Keyframe(0.125F, KeyframeAnimations.degreeVec(-95.0494F, 61.1403F, -344.6036F), Interpolations.CATMULLROM),
                    new Keyframe(0.2083F, KeyframeAnimations.degreeVec(0.2865F, 0.0F, -360.0238F), Interpolations.CATMULLROM),
                    new Keyframe(0.2917F, KeyframeAnimations.degreeVec(0.0F, 0.0F, -360.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "body",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(-1.0F, -25.0F, 3.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.125F, KeyframeAnimations.posVec(-1.27F, -23.81F, 2.94F), Interpolations.CATMULLROM),
                    new Keyframe(0.2083F, KeyframeAnimations.posVec(0.0F, -9.0F, -6.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2917F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(-170.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.0417F, KeyframeAnimations.degreeVec(-170.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1042F, KeyframeAnimations.degreeVec(-190.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.degreeVec(-74.8765F, -7.2431F, -1.9515F), Interpolations.CATMULLROM),
                    new Keyframe(0.2083F, KeyframeAnimations.degreeVec(-13.2746F, -19.5065F, 4.5044F), Interpolations.CATMULLROM),
                    new Keyframe(0.2917F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(-5.0F, -25.0F, 1.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.0417F, KeyframeAnimations.posVec(-5.0F, -22.0F, -1.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1042F, KeyframeAnimations.posVec(-5.12F, -21.12F, -0.81F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.posVec(-4.0F, -18.0F, -1.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2083F, KeyframeAnimations.posVec(0.0F, -13.0F, -6.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2917F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.SCALE,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.scaleVec(0.0, 0.0, 0.0), Interpolations.CATMULLROM),
                    new Keyframe(0.0417F, KeyframeAnimations.scaleVec(0.5, 0.1F, 0.7F), Interpolations.CATMULLROM),
                    new Keyframe(0.1042F, KeyframeAnimations.scaleVec(0.6F, 0.7F, 0.6F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.scaleVec(1.0, 1.0, 1.0), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(-317.7546F, 64.806F, 143.9825F), Interpolations.CATMULLROM),
                    new Keyframe(0.0417F, KeyframeAnimations.degreeVec(-499.7286F, 42.6248F, -29.31F), Interpolations.CATMULLROM),
                    new Keyframe(0.1042F, KeyframeAnimations.degreeVec(-494.9179F, -7.692F, -17.0727F), Interpolations.CATMULLROM),
                    new Keyframe(0.2083F, KeyframeAnimations.degreeVec(-370.2389F, 27.0772F, 5.3697F), Interpolations.CATMULLROM),
                    new Keyframe(0.2917F, KeyframeAnimations.degreeVec(-360.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(0.0F, -21.0F, 7.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1042F, KeyframeAnimations.posVec(0.0F, -17.0F, 4.5F), Interpolations.CATMULLROM),
                    new Keyframe(0.2083F, KeyframeAnimations.posVec(0.0F, -13.0F, -6.5F), Interpolations.CATMULLROM),
                    new Keyframe(0.2917F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "left_leg",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(115.89F, 126.82F, -175.44F), Interpolations.CATMULLROM),
                    new Keyframe(0.1042F, KeyframeAnimations.degreeVec(280.0126F, 15.9796F, -0.7289F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.degreeVec(310.0914F, 10.9937F, 12.3734F), Interpolations.CATMULLROM),
                    new Keyframe(0.2083F, KeyframeAnimations.degreeVec(416.4836F, -11.2277F, 11.4675F), Interpolations.CATMULLROM),
                    new Keyframe(0.2917F, KeyframeAnimations.degreeVec(360.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "left_leg",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(-13.0F, -7.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1042F, KeyframeAnimations.posVec(-11.0F, -7.0F, -3.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.posVec(-2.79F, -5.0F, -9.38F), Interpolations.CATMULLROM),
                    new Keyframe(0.2083F, KeyframeAnimations.posVec(2.0F, -7.0F, -13.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2917F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "right_leg",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(-83.6223F, 64.272F, -381.7462F), Interpolations.CATMULLROM),
                    new Keyframe(0.1042F, KeyframeAnimations.degreeVec(-196.3712F, 77.534F, -491.834F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.degreeVec(-68.8245F, 27.9856F, -370.4938F), Interpolations.CATMULLROM),
                    new Keyframe(0.2083F, KeyframeAnimations.degreeVec(12.8264F, 5.754F, -361.9525F), Interpolations.CATMULLROM),
                    new Keyframe(0.2917F, KeyframeAnimations.degreeVec(0.0F, 0.0F, -360.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "right_leg",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(-9.0F, -6.0F, 5.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1042F, KeyframeAnimations.posVec(-8.0F, -6.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.posVec(-4.0F, -6.0F, -8.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2083F, KeyframeAnimations.posVec(-1.0F, 0.0F, -11.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2917F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .build();
    public static final AnimationDefinition RIGHT_ARM_EXIT = Builder.withLength(0.2917F)
        .addAnimation(
            "head",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(-9.1894F, -36.6643F, -406.7195F), Interpolations.CATMULLROM),
                    new Keyframe(0.1458F, KeyframeAnimations.degreeVec(-112.1045F, -16.5966F, -364.8901F), Interpolations.CATMULLROM),
                    new Keyframe(0.2083F, KeyframeAnimations.degreeVec(33.1717F, -3.7739F, -355.0172F), Interpolations.CATMULLROM),
                    new Keyframe(0.2917F, KeyframeAnimations.degreeVec(0.0F, 0.0F, -360.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "head",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(1.0F, -24.56F, 4.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1458F, KeyframeAnimations.posVec(1.0F, -20.56F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2083F, KeyframeAnimations.posVec(0.0F, -9.5F, -6.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2917F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "head",
            new AnimationChannel(
                Targets.SCALE,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.scaleVec(1.0, 0.9F, 1.0), Interpolations.LINEAR),
                    new Keyframe(0.0417F, KeyframeAnimations.scaleVec(1.0, 1.0, 1.0), Interpolations.LINEAR)
                }
            )
        )
        .addAnimation(
            "body",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(0.7562F, -60.825F, 246.6464F), Interpolations.CATMULLROM),
                    new Keyframe(0.125F, KeyframeAnimations.degreeVec(-95.0494F, -61.1403F, 344.6036F), Interpolations.CATMULLROM),
                    new Keyframe(0.2083F, KeyframeAnimations.degreeVec(0.2865F, 0.0F, 360.0238F), Interpolations.CATMULLROM),
                    new Keyframe(0.2917F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 360.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "body",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(1.0F, -25.0F, 3.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.125F, KeyframeAnimations.posVec(1.27F, -23.81F, 2.94F), Interpolations.CATMULLROM),
                    new Keyframe(0.2083F, KeyframeAnimations.posVec(0.0F, -9.0F, -6.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2917F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(-317.7546F, -64.806F, -143.9825F), Interpolations.CATMULLROM),
                    new Keyframe(0.0417F, KeyframeAnimations.degreeVec(-499.7286F, -42.6248F, 29.31F), Interpolations.CATMULLROM),
                    new Keyframe(0.1042F, KeyframeAnimations.degreeVec(-494.9179F, 7.692F, 17.0727F), Interpolations.CATMULLROM),
                    new Keyframe(0.2083F, KeyframeAnimations.degreeVec(-370.2389F, -27.0772F, -5.3697F), Interpolations.CATMULLROM),
                    new Keyframe(0.2917F, KeyframeAnimations.degreeVec(-360.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(0.0F, -21.0F, 7.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1042F, KeyframeAnimations.posVec(0.0F, -17.0F, 4.5F), Interpolations.CATMULLROM),
                    new Keyframe(0.2083F, KeyframeAnimations.posVec(0.0F, -13.0F, -6.5F), Interpolations.CATMULLROM),
                    new Keyframe(0.2917F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(-170.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.0417F, KeyframeAnimations.degreeVec(-170.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1042F, KeyframeAnimations.degreeVec(-190.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.degreeVec(-74.8765F, 7.2431F, 1.9515F), Interpolations.CATMULLROM),
                    new Keyframe(0.2083F, KeyframeAnimations.degreeVec(-13.2746F, 19.5065F, -4.5044F), Interpolations.CATMULLROM),
                    new Keyframe(0.2917F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(5.0F, -25.0F, 1.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.0417F, KeyframeAnimations.posVec(5.0F, -22.0F, -1.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1042F, KeyframeAnimations.posVec(5.12F, -21.12F, -0.81F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.posVec(4.0F, -18.0F, -1.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2083F, KeyframeAnimations.posVec(0.0F, -13.0F, -6.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2917F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.SCALE,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.scaleVec(0.0, 0.0, 0.0), Interpolations.CATMULLROM),
                    new Keyframe(0.0417F, KeyframeAnimations.scaleVec(0.5, 0.1F, 0.7F), Interpolations.CATMULLROM),
                    new Keyframe(0.1042F, KeyframeAnimations.scaleVec(0.6F, 0.7F, 0.6F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.scaleVec(1.0, 1.0, 1.0), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "left_leg",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(-83.6223F, -64.272F, 381.7462F), Interpolations.CATMULLROM),
                    new Keyframe(0.1042F, KeyframeAnimations.degreeVec(-196.3712F, -77.534F, 491.834F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.degreeVec(-68.8245F, -27.9856F, 370.4938F), Interpolations.CATMULLROM),
                    new Keyframe(0.2083F, KeyframeAnimations.degreeVec(12.8264F, -5.754F, 361.9525F), Interpolations.CATMULLROM),
                    new Keyframe(0.2917F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 360.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "left_leg",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(9.0F, -6.0F, 5.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1042F, KeyframeAnimations.posVec(8.0F, -6.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.posVec(4.0F, -6.0F, -8.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2083F, KeyframeAnimations.posVec(1.0F, 0.0F, -11.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2917F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "right_leg",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(115.89F, -126.82F, 175.44F), Interpolations.CATMULLROM),
                    new Keyframe(0.1042F, KeyframeAnimations.degreeVec(280.0126F, -15.9796F, 0.7289F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.degreeVec(310.0914F, -10.9937F, -12.3734F), Interpolations.CATMULLROM),
                    new Keyframe(0.2083F, KeyframeAnimations.degreeVec(416.4836F, 11.2277F, -11.4675F), Interpolations.CATMULLROM),
                    new Keyframe(0.2917F, KeyframeAnimations.degreeVec(360.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "right_leg",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(13.0F, -7.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1042F, KeyframeAnimations.posVec(11.0F, -7.0F, -3.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1667F, KeyframeAnimations.posVec(2.79F, -5.0F, -9.38F), Interpolations.CATMULLROM),
                    new Keyframe(0.2083F, KeyframeAnimations.posVec(-2.0F, -7.0F, -13.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2917F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .build();
    public static final AnimationDefinition FLATTEN = Builder.withLength(2.0571F)
        .addAnimation(
            "head",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(0.0F, 32.5F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.0571F, KeyframeAnimations.degreeVec(-21.1975F, 25.2308F, -42.2963F), Interpolations.CATMULLROM),
                    new Keyframe(0.1143F, KeyframeAnimations.degreeVec(-68.6975F, 25.2308F, -42.2963F), Interpolations.CATMULLROM),
                    new Keyframe(0.1714F, KeyframeAnimations.degreeVec(-117.5F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2286F, KeyframeAnimations.degreeVec(-190.2473F, -78.8834F, 94.4265F), Interpolations.CATMULLROM),
                    new Keyframe(0.2857F, KeyframeAnimations.degreeVec(-262.2685F, -23.8242F, 177.3558F), Interpolations.CATMULLROM),
                    new Keyframe(0.3429F, KeyframeAnimations.degreeVec(-303.3059F, 30.5279F, 181.3368F), Interpolations.CATMULLROM),
                    new Keyframe(0.4F, KeyframeAnimations.degreeVec(-334.1259F, 66.4171F, 199.3002F), Interpolations.CATMULLROM),
                    new Keyframe(1.7714F, KeyframeAnimations.degreeVec(-182.5F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(1.8286F, KeyframeAnimations.degreeVec(-182.5F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(1.8857F, KeyframeAnimations.degreeVec(-218.26F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(2.0571F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "head",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1143F, KeyframeAnimations.posVec(0.0F, -9.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1714F, KeyframeAnimations.posVec(0.0F, -20.56F, 6.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2286F, KeyframeAnimations.posVec(-5.0F, -20.56F, 6.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2857F, KeyframeAnimations.posVec(-5.0F, -22.56F, 6.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3429F, KeyframeAnimations.posVec(-3.0F, -22.56F, 4.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.4F, KeyframeAnimations.posVec(-1.0F, -23.56F, 1.0F), Interpolations.CATMULLROM),
                    new Keyframe(1.7714F, KeyframeAnimations.posVec(0.0F, -23.56F, 1.0F), Interpolations.CATMULLROM),
                    new Keyframe(1.8857F, KeyframeAnimations.posVec(0.0F, -18.7F, 5.0F), Interpolations.CATMULLROM),
                    new Keyframe(1.9429F, KeyframeAnimations.posVec(0.0F, -9.58F, 10.56F), Interpolations.CATMULLROM),
                    new Keyframe(2.0571F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "head",
            new AnimationChannel(
                Targets.SCALE,
                new Keyframe[]{
                    new Keyframe(0.2286F, KeyframeAnimations.scaleVec(1.0, 1.0, 1.0), Interpolations.CATMULLROM),
                    new Keyframe(0.3429F, KeyframeAnimations.scaleVec(0.7F, 1.0, 0.7F), Interpolations.CATMULLROM),
                    new Keyframe(0.4F, KeyframeAnimations.scaleVec(0.3F, 0.5, 0.4F), Interpolations.CATMULLROM),
                    new Keyframe(0.4571F, KeyframeAnimations.scaleVec(0.0, 0.0, 0.0), Interpolations.CATMULLROM),
                    new Keyframe(1.7714F, KeyframeAnimations.scaleVec(0.0, 0.0, 0.0), Interpolations.CATMULLROM),
                    new Keyframe(1.8286F, KeyframeAnimations.scaleVec(0.0, 0.0, 0.0), Interpolations.CATMULLROM),
                    new Keyframe(1.8857F, KeyframeAnimations.scaleVec(0.5, 1.1F, 0.5), Interpolations.CATMULLROM),
                    new Keyframe(2.0F, KeyframeAnimations.scaleVec(1.0, 1.0, 1.0), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "body",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1143F, KeyframeAnimations.degreeVec(-15.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1714F, KeyframeAnimations.degreeVec(-90.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2286F, KeyframeAnimations.degreeVec(-90.0F, -65.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2857F, KeyframeAnimations.degreeVec(90.0F, -27.5F, -180.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3429F, KeyframeAnimations.degreeVec(102.5F, 37.5F, -180.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.4F, KeyframeAnimations.degreeVec(31.8161F, 64.4622F, -217.9046F), Interpolations.CATMULLROM),
                    new Keyframe(0.4571F, KeyframeAnimations.degreeVec(58.4337F, 73.74F, -133.4846F), Interpolations.CATMULLROM),
                    new Keyframe(1.7714F, KeyframeAnimations.degreeVec(-177.5F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(1.8286F, KeyframeAnimations.degreeVec(-177.5F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(2.0571F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "body",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1143F, KeyframeAnimations.posVec(0.0F, -9.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1714F, KeyframeAnimations.posVec(0.0F, -19.0F, 7.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2286F, KeyframeAnimations.posVec(-5.0F, -21.0F, 7.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2857F, KeyframeAnimations.posVec(-5.0F, -22.0F, 6.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3429F, KeyframeAnimations.posVec(-3.0F, -22.0F, 2.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.4F, KeyframeAnimations.posVec(-1.0F, -24.0F, 1.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.4571F, KeyframeAnimations.posVec(0.0F, -28.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(1.7714F, KeyframeAnimations.posVec(0.0F, -25.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(1.8286F, KeyframeAnimations.posVec(0.0F, -25.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(1.9429F, KeyframeAnimations.posVec(0.0F, -9.06F, 11.0F), Interpolations.CATMULLROM),
                    new Keyframe(2.0571F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "body",
            new AnimationChannel(
                Targets.SCALE,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.scaleVec(1.0, 1.0, 1.0), Interpolations.LINEAR),
                    new Keyframe(0.2857F, KeyframeAnimations.scaleVec(1.0, 1.0, 1.0), Interpolations.LINEAR),
                    new Keyframe(0.4F, KeyframeAnimations.scaleVec(0.7F, 1.1F, 1.0), Interpolations.CATMULLROM),
                    new Keyframe(0.4571F, KeyframeAnimations.scaleVec(0.5, 0.8F, 1.0), Interpolations.CATMULLROM),
                    new Keyframe(0.5143F, KeyframeAnimations.scaleVec(0.0, 0.0, 0.0), Interpolations.CATMULLROM),
                    new Keyframe(1.7714F, KeyframeAnimations.scaleVec(0.0, 0.0, 0.0), Interpolations.CATMULLROM),
                    new Keyframe(1.8286F, KeyframeAnimations.scaleVec(0.4F, 0.6F, 1.0), Interpolations.CATMULLROM),
                    new Keyframe(1.8857F, KeyframeAnimations.scaleVec(1.0, 1.0, 1.0), Interpolations.CATMULLROM),
                    new Keyframe(2.0571F, KeyframeAnimations.scaleVec(1.0, 1.0, 1.0), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(-154.2993F, 31.7723F, -47.571F), Interpolations.CATMULLROM),
                    new Keyframe(0.0571F, KeyframeAnimations.degreeVec(-143.9945F, -18.747F, 23.8585F), Interpolations.CATMULLROM),
                    new Keyframe(0.1143F, KeyframeAnimations.degreeVec(-171.7097F, -39.2732F, 77.0371F), Interpolations.CATMULLROM),
                    new Keyframe(0.1714F, KeyframeAnimations.degreeVec(-177.9033F, -39.9541F, 86.7378F), Interpolations.CATMULLROM),
                    new Keyframe(0.2286F, KeyframeAnimations.degreeVec(-147.5284F, -87.0056F, 55.6485F), Interpolations.CATMULLROM),
                    new Keyframe(0.2857F, KeyframeAnimations.degreeVec(-266.7461F, -39.0635F, 176.1037F), Interpolations.CATMULLROM),
                    new Keyframe(0.3429F, KeyframeAnimations.degreeVec(-282.4276F, 10.8803F, 178.6416F), Interpolations.CATMULLROM),
                    new Keyframe(0.4F, KeyframeAnimations.degreeVec(-420.984F, 53.8778F, 68.8833F), Interpolations.CATMULLROM),
                    new Keyframe(0.4571F, KeyframeAnimations.degreeVec(-399.6141F, 70.4514F, 129.8326F), Interpolations.CATMULLROM),
                    new Keyframe(1.7714F, KeyframeAnimations.degreeVec(-181.8438F, 1.6887F, 42.4728F), Interpolations.CATMULLROM),
                    new Keyframe(1.8286F, KeyframeAnimations.degreeVec(-181.8438F, 1.6887F, 42.4728F), Interpolations.CATMULLROM),
                    new Keyframe(1.8857F, KeyframeAnimations.degreeVec(-124.3218F, 0.2082F, 120.7045F), Interpolations.CATMULLROM),
                    new Keyframe(1.9429F, KeyframeAnimations.degreeVec(-68.369F, -28.0039F, 7.8831F), Interpolations.CATMULLROM),
                    new Keyframe(2.0571F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(5.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.0571F, KeyframeAnimations.posVec(1.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1143F, KeyframeAnimations.posVec(1.0F, -10.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1714F, KeyframeAnimations.posVec(1.0F, -17.0F, 5.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2286F, KeyframeAnimations.posVec(-6.0F, -19.0F, 10.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2857F, KeyframeAnimations.posVec(-13.0F, -19.0F, 10.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3429F, KeyframeAnimations.posVec(-13.0F, -19.0F, 1.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.4F, KeyframeAnimations.posVec(-9.0F, -19.0F, -1.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.4571F, KeyframeAnimations.posVec(-6.0F, -23.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(1.7714F, KeyframeAnimations.posVec(-4.0F, -19.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(1.8286F, KeyframeAnimations.posVec(-4.0F, -19.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(1.8857F, KeyframeAnimations.posVec(0.53F, -16.48F, 6.0F), Interpolations.CATMULLROM),
                    new Keyframe(1.9429F, KeyframeAnimations.posVec(-2.29F, -9.41F, 7.67F), Interpolations.CATMULLROM),
                    new Keyframe(2.0571F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "left_arm",
            new AnimationChannel(
                Targets.SCALE,
                new Keyframe[]{
                    new Keyframe(0.3429F, KeyframeAnimations.scaleVec(1.0, 1.0, 1.0), Interpolations.CATMULLROM),
                    new Keyframe(0.4F, KeyframeAnimations.scaleVec(0.7F, 1.0, 0.7F), Interpolations.CATMULLROM),
                    new Keyframe(0.5143F, KeyframeAnimations.scaleVec(0.4F, 0.4F, 0.4F), Interpolations.CATMULLROM),
                    new Keyframe(0.5714F, KeyframeAnimations.scaleVec(0.0, 0.0, 0.0), Interpolations.CATMULLROM),
                    new Keyframe(1.7714F, KeyframeAnimations.scaleVec(0.0, 0.0, 0.0), Interpolations.CATMULLROM),
                    new Keyframe(1.8286F, KeyframeAnimations.scaleVec(0.7F, 0.4F, 0.7F), Interpolations.CATMULLROM),
                    new Keyframe(1.8857F, KeyframeAnimations.scaleVec(0.8F, 0.8F, 0.8F), Interpolations.CATMULLROM),
                    new Keyframe(2.0571F, KeyframeAnimations.scaleVec(1.0, 1.0, 1.0), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1143F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1714F, KeyframeAnimations.degreeVec(-81.7808F, 13.9955F, -14.4327F), Interpolations.CATMULLROM),
                    new Keyframe(0.2286F, KeyframeAnimations.degreeVec(-99.2808F, 13.9955F, -14.4327F), Interpolations.CATMULLROM),
                    new Keyframe(0.2857F, KeyframeAnimations.degreeVec(-100.2031F, -27.9464F, -7.3478F), Interpolations.CATMULLROM),
                    new Keyframe(0.3429F, KeyframeAnimations.degreeVec(-260.4778F, -18.929F, 164.7158F), Interpolations.CATMULLROM),
                    new Keyframe(0.4F, KeyframeAnimations.degreeVec(-304.0973F, 47.5386F, 177.8008F), Interpolations.CATMULLROM),
                    new Keyframe(0.4571F, KeyframeAnimations.degreeVec(-250.8842F, 44.9134F, 272.2532F), Interpolations.CATMULLROM),
                    new Keyframe(0.5143F, KeyframeAnimations.degreeVec(-229.0772F, 69.2653F, 297.537F), Interpolations.CATMULLROM),
                    new Keyframe(1.7714F, KeyframeAnimations.degreeVec(-181.8438F, -1.6887F, -42.4728F), Interpolations.CATMULLROM),
                    new Keyframe(1.8286F, KeyframeAnimations.degreeVec(-181.8438F, -1.6887F, -42.4728F), Interpolations.CATMULLROM),
                    new Keyframe(1.8857F, KeyframeAnimations.degreeVec(-124.3217F, -0.2083F, -120.7045F), Interpolations.CATMULLROM),
                    new Keyframe(1.9429F, KeyframeAnimations.degreeVec(-68.369F, 28.0039F, -7.8831F), Interpolations.CATMULLROM),
                    new Keyframe(2.0571F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1143F, KeyframeAnimations.posVec(0.0F, -10.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1714F, KeyframeAnimations.posVec(1.0F, -16.0F, 3.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2286F, KeyframeAnimations.posVec(1.0F, -19.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2857F, KeyframeAnimations.posVec(5.0F, -20.0F, 7.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3429F, KeyframeAnimations.posVec(3.0F, -20.0F, 7.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.4F, KeyframeAnimations.posVec(3.0F, -19.0F, 4.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.4571F, KeyframeAnimations.posVec(6.0F, -23.0F, 1.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.5143F, KeyframeAnimations.posVec(6.0F, -23.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(1.7714F, KeyframeAnimations.posVec(4.0F, -19.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(1.8286F, KeyframeAnimations.posVec(4.0F, -19.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(1.8857F, KeyframeAnimations.posVec(-0.53F, -16.48F, 6.0F), Interpolations.CATMULLROM),
                    new Keyframe(1.9429F, KeyframeAnimations.posVec(2.29F, -9.41F, 7.67F), Interpolations.CATMULLROM),
                    new Keyframe(2.0571F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "right_arm",
            new AnimationChannel(
                Targets.SCALE,
                new Keyframe[]{
                    new Keyframe(0.3429F, KeyframeAnimations.scaleVec(1.0, 1.0, 1.0), Interpolations.CATMULLROM),
                    new Keyframe(0.4F, KeyframeAnimations.scaleVec(0.7F, 1.0, 0.6F), Interpolations.CATMULLROM),
                    new Keyframe(0.4571F, KeyframeAnimations.scaleVec(0.5, 0.8F, 0.5), Interpolations.CATMULLROM),
                    new Keyframe(0.5143F, KeyframeAnimations.scaleVec(0.0, 0.0, 0.0), Interpolations.CATMULLROM),
                    new Keyframe(1.7714F, KeyframeAnimations.scaleVec(0.0, 0.0, 0.0), Interpolations.CATMULLROM),
                    new Keyframe(1.8286F, KeyframeAnimations.scaleVec(0.7F, 0.4F, 0.7F), Interpolations.CATMULLROM),
                    new Keyframe(1.8857F, KeyframeAnimations.scaleVec(0.8F, 0.8F, 0.8F), Interpolations.CATMULLROM),
                    new Keyframe(2.0571F, KeyframeAnimations.scaleVec(1.0, 1.0, 1.0), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "left_leg",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.0571F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1143F, KeyframeAnimations.degreeVec(90.0F, 10.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1714F, KeyframeAnimations.degreeVec(50.0F, 10.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2286F, KeyframeAnimations.degreeVec(-80.0091F, -9.7024F, -3.4542F), Interpolations.CATMULLROM),
                    new Keyframe(0.2857F, KeyframeAnimations.degreeVec(65.4653F, -65.6804F, -159.1685F), Interpolations.CATMULLROM),
                    new Keyframe(0.3429F, KeyframeAnimations.degreeVec(58.3901F, 31.8161F, -187.9355F), Interpolations.CATMULLROM),
                    new Keyframe(0.4F, KeyframeAnimations.degreeVec(93.3901F, 31.8161F, -187.9355F), Interpolations.CATMULLROM),
                    new Keyframe(0.4571F, KeyframeAnimations.degreeVec(99.1797F, 71.6415F, -181.0044F), Interpolations.CATMULLROM),
                    new Keyframe(0.5143F, KeyframeAnimations.degreeVec(255.8976F, 25.6509F, 7.3118F), Interpolations.CATMULLROM),
                    new Keyframe(0.5714F, KeyframeAnimations.degreeVec(257.2411F, -3.3944F, 17.2135F), Interpolations.CATMULLROM),
                    new Keyframe(1.7714F, KeyframeAnimations.degreeVec(257.2411F, -3.3944F, 17.2135F), Interpolations.CATMULLROM),
                    new Keyframe(1.8286F, KeyframeAnimations.degreeVec(186.11F, -22.36F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(1.9429F, KeyframeAnimations.degreeVec(328.61F, -22.36F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(2.0571F, KeyframeAnimations.degreeVec(360.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "left_leg",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.0571F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1143F, KeyframeAnimations.posVec(0.0F, -10.0F, -4.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1714F, KeyframeAnimations.posVec(0.0F, -5.0F, -7.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2286F, KeyframeAnimations.posVec(6.0F, -8.0F, 4.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2857F, KeyframeAnimations.posVec(-2.0F, -8.0F, 18.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3429F, KeyframeAnimations.posVec(-15.0F, -11.0F, 11.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.4F, KeyframeAnimations.posVec(-15.0F, -7.0F, 2.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.4571F, KeyframeAnimations.posVec(-4.0F, -7.0F, 2.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.5143F, KeyframeAnimations.posVec(-1.0F, -9.0F, -2.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.5714F, KeyframeAnimations.posVec(-1.0F, -11.0F, -2.0F), Interpolations.CATMULLROM),
                    new Keyframe(1.7714F, KeyframeAnimations.posVec(-1.0F, -11.0F, -2.0F), Interpolations.CATMULLROM),
                    new Keyframe(1.9429F, KeyframeAnimations.posVec(-0.38F, 5.24F, -0.38F), Interpolations.CATMULLROM),
                    new Keyframe(2.0F, KeyframeAnimations.posVec(-0.15F, -0.36F, -0.09F), Interpolations.CATMULLROM),
                    new Keyframe(2.0571F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "right_leg",
            new AnimationChannel(
                Targets.ROTATION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.0571F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1143F, KeyframeAnimations.degreeVec(90.0F, -10.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1714F, KeyframeAnimations.degreeVec(50.0F, -10.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2286F, KeyframeAnimations.degreeVec(-72.659F, 31.7843F, 23.6093F), Interpolations.CATMULLROM),
                    new Keyframe(0.2857F, KeyframeAnimations.degreeVec(-80.5831F, -40.3478F, 1.4145F), Interpolations.CATMULLROM),
                    new Keyframe(0.3429F, KeyframeAnimations.degreeVec(71.8021F, -29.0179F, -168.4587F), Interpolations.CATMULLROM),
                    new Keyframe(0.4F, KeyframeAnimations.degreeVec(86.6512F, -0.2709F, -177.4423F), Interpolations.CATMULLROM),
                    new Keyframe(0.4571F, KeyframeAnimations.degreeVec(60.8788F, 59.5614F, -183.1733F), Interpolations.CATMULLROM),
                    new Keyframe(0.5714F, KeyframeAnimations.degreeVec(266.1098F, 22.3586F, 0.3008F), Interpolations.CATMULLROM),
                    new Keyframe(1.7714F, KeyframeAnimations.degreeVec(266.1098F, 22.3586F, 0.3008F), Interpolations.CATMULLROM),
                    new Keyframe(1.8286F, KeyframeAnimations.degreeVec(186.11F, 22.36F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(1.9429F, KeyframeAnimations.degreeVec(328.61F, 22.36F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(2.0571F, KeyframeAnimations.degreeVec(360.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .addAnimation(
            "right_leg",
            new AnimationChannel(
                Targets.POSITION,
                new Keyframe[]{
                    new Keyframe(0.0F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.0571F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1143F, KeyframeAnimations.posVec(0.0F, -10.0F, -4.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.1714F, KeyframeAnimations.posVec(0.0F, -5.0F, -7.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2286F, KeyframeAnimations.posVec(9.0F, -9.0F, -1.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.2857F, KeyframeAnimations.posVec(4.0F, -9.0F, 16.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.3429F, KeyframeAnimations.posVec(-6.0F, -10.0F, 13.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.4F, KeyframeAnimations.posVec(-10.0F, -6.0F, 5.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.4571F, KeyframeAnimations.posVec(1.0F, -6.0F, 5.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.5143F, KeyframeAnimations.posVec(2.0F, -10.0F, 1.0F), Interpolations.CATMULLROM),
                    new Keyframe(0.5714F, KeyframeAnimations.posVec(1.0F, -10.0F, -1.0F), Interpolations.CATMULLROM),
                    new Keyframe(1.7714F, KeyframeAnimations.posVec(1.0F, -10.0F, -1.0F), Interpolations.CATMULLROM),
                    new Keyframe(1.9429F, KeyframeAnimations.posVec(0.38F, 5.24F, -0.38F), Interpolations.CATMULLROM),
                    new Keyframe(2.0F, KeyframeAnimations.posVec(0.15F, -0.43F, -0.15F), Interpolations.CATMULLROM),
                    new Keyframe(2.0571F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.CATMULLROM)
                }
            )
        )
        .build();
}
