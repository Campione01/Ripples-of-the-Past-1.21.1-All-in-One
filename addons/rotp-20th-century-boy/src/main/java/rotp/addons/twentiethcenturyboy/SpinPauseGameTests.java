package rotp.addons.twentiethcenturyboy;

import static rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon.DEFENSE;
import static rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon.defending;

import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.compat.TuskSpinApi;
import rotp.addons.tusk.effect.InfiniteSpinEffect;
import rotp.addons.tusk.entity.NailEntity;
import rotp.addons.tusk.entity.NailHoleEntity;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.util.functions.DamageUtil;

@GameTestHolder(TwentiethCenturyBoyAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SpinPauseGameTests {
    private SpinPauseGameTests() {}

    @GameTest(template = "empty", batch = "twenty_spin_hit", timeoutTicks = 100)
    public static void aGoldenNailAndItsHoleHitTheBracedWearerWithoutHarm(GameTestHelper helper) {
        helper.assertTrue(ModList.get().isLoaded("rotp_t"), "The rotation test needs Tusk");
        var scene = new DefenseGameTests.Scene(helper);
        var user = scene.user;
        scene.at(0, scene::summon);
        scene.at(3, () -> {
            var level = helper.getLevel();
            var wall = new BlockHitResult(Vec3.atBottomCenterOf(scene.feet), Direction.UP, scene.feet.below(), false);
            for (boolean infinite : new boolean[] {false, true}) {
                var nail = new NailEntity(TuskAddon.NAIL_ENTITY.get(), level);
                var saved = nail.saveWithoutId(new CompoundTag());
                saved.putInt("TuskAct", TuskAddon.ACT_4);
                nail.load(saved);
                nail.setInfiniteNail(infinite, infinite);
                var hole = new NailHoleEntity(user, wall, infinite);
                hole.setAct4(infinite);
                for (Entity carrier : new Entity[] {nail, hole}) {
                    user.invulnerableTime = 0;
                    boolean hit = user.hurt(DamageUtil.make(level, ModDamageTypes.STAND_ATTACK, carrier, null), 8);
                    scene.check(defending(user) && hit == infinite && user.getHealth() == user.getMaxHealth(),
                            "Expected hit " + infinite + " and no harm from " + carrier);
                }
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twenty_spin", timeoutTicks = 140)
    public static void aBracedHitWaitsAndBracingAgainPausesTheSameRotation(GameTestHelper helper) {
        helper.assertTrue(ModList.get().isLoaded("rotp_t"), "The rotation test needs Tusk");
        var scene = new DefenseGameTests.Scene(helper);
        var user = scene.user;
        int[] step = new int[1];
        scene.at(0, scene::summon);
        scene.at(3, () -> {
            scene.check(defending(user), "The wearer did not brace");
            InfiniteSpinEffect.applyNail(user, null, true);
            scene.check(TuskSpinApi.infiniteSpinAppliedWithPerfectGoldenSpin(user), "The suit kept the rotation off");
            scene.place(scene.feet.east(4).below(), Blocks.OBSIDIAN);
            user.setPos(Vec3.atBottomCenterOf(scene.feet.east(4)));
        });
        scene.at(15, () -> {
            scene.check(defending(user) && InfiniteSpinEffect.step(user) == 0
                    && user.getHealth() == user.getMaxHealth() && scene.debris == 0
                    && user.getDeltaMovement().x == 0 && !user.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                    "The braced rotation advanced, hurt, redirected, pulled or slowed the wearer");
            user.setPos(Vec3.atBottomCenterOf(scene.feet));
            scene.press(DEFENSE, InputMethod.CLICK);
        });
        scene.at(26, () -> {
            scene.check(InfiniteSpinEffect.step(user) > 0 && user.getHealth() < user.getMaxHealth()
                    && user.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "Release did not let the rotation begin");
            scene.summon();
        });
        scene.at(29, () -> {
            step[0] = InfiniteSpinEffect.step(user);
            scene.check(defending(user) && step[0] > 0 && !user.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                    "Bracing again lost the rotation or left its Slowness");
        });
        scene.at(41, () -> {
            scene.check(InfiniteSpinEffect.step(user) == step[0], "The rotation advanced under the second brace");
            scene.press(DEFENSE, InputMethod.CLICK);
        });
        scene.at(52, () -> {
            scene.check(InfiniteSpinEffect.step(user) > step[0], "The rotation did not resume at its old step");
            TuskSpinApi.clearInfiniteSpin(user);
            helper.succeed();
        });
    }
}
