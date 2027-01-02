package rotp.addons.mandom.state;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.mandom.MandomAddon;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.pillarman.PillarmanData;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;

/** R778: a player holds several powers beside the Stand; Mandom gives back the ones of six seconds ago, all of them. */
@GameTestHolder(MandomAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MandomSeveralPowersGameTests {
    private static final float BREATHING = 52.5F;
    private static final int REWIND_TICKS = 120;

    private MandomSeveralPowersGameTests() {}

    @GameTest(template = "empty", templateNamespace = "rotp_mandom", batch = "mandom_several_powers", timeoutTicks = 180)
    public static void theRewindGivesBackEveryPowerOfThatMoment(GameTestHelper helper) {
        var level = helper.getLevel();
        Cow user = EntityType.COW.create(level);
        FakePlayer target = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "MandomPowers"));
        guard(user, target, () -> {
            MandomRewindService.clear(level.getServer());
            user.setNoAi(true);
            user.setNoGravity(true);
            user.setInvulnerable(true);
            user.setPos(helper.absoluteVec(new Vec3(1, 2, 1)));
            helper.assertTrue(level.addFreshEntity(user), "Could not add the rewind user");
            // A level keeps a rewind history only while a Mandom user is in it.
            PowerClass.STAND.attachGet(user).setStand(MandomAddon.MANDOM.get());
            target.setNoGravity(true);
            target.setInvulnerable(true);
            target.setPos(user.position().add(2, 0, 0));
            level.addNewPlayer(target);
            PlayerPower power = PowerClass.PLAYER_POWER.attachGet(target);
            power.setPowerType(ModPlayerPowers.HAMON.get());
            hamon(target).setBreathingLevel(BREATHING);
            power.setPowerType(ModPlayerPowers.VAMPIRISM.get());
            sampleThenChange(helper, user, target);
        });
    }

    private static void sampleThenChange(GameTestHelper helper, Cow user, FakePlayer target) {
        guard(user, target, () -> {
            var level = helper.getLevel();
            if (level.getGameTime() % 20L != 0L) {
                helper.runAfterDelay(1, () -> sampleThenChange(helper, user, target));
                return;
            }
            MandomRewindService.tick(level.getServer());
            // on the next tick, so that this one's sample has the two powers
            helper.runAfterDelay(1, () -> guard(user, target, () -> {
                PlayerPower power = PlayerPower.get(target);
                helper.assertTrue(power.takePower(ModPlayerPowers.HAMON.get()) && power.givePower(ModPlayerPowers.PILLAR_MAN.get())
                        && power.choosePower(ModPlayerPowers.PILLAR_MAN.get()), "setup: the powers did not change");
                helper.runAfterDelay(REWIND_TICKS - 1, () -> guard(user, target, () -> {
                    MandomRewindService.Result result = MandomRewindService.rewind(level, user, null);
                    helper.assertTrue(result == MandomRewindService.Result.SUCCESS, "The rewind failed: " + result);
                    PlayerPower back = PlayerPower.get(target);
                    helper.assertTrue(back.getPowerType() == ModPlayerPowers.VAMPIRISM.get() && back.heldTypes().equals(
                                    List.of(ModPlayerPowers.HAMON.get(), ModPlayerPowers.VAMPIRISM.get())),
                            "Six seconds ago the vampire had Hamon beside it; now " + back.getPowerType() + " of " + back.heldTypes());
                    helper.assertTrue(hamon(target).getBreathingLevel() == BREATHING, "Hamon came back untrained");
                    close(user, target);
                    helper.succeed();
                }));
            }));
        });
    }

    /** One becomes a Pillar Man after the sample and one is none any more; a rewind that fails is taken back before the one that holds. */
    @GameTest(template = "empty", templateNamespace = "rotp_mandom", batch = "mandom_health_of_powers", timeoutTicks = 180)
    public static void theMostHealthGoesBackWithThePowerThatGaveIt(GameTestHelper helper) {
        var level = helper.getLevel();
        Cow user = EntityType.COW.create(level);
        FakePlayer turned = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "MandomTurned"));
        FakePlayer cured = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "MandomCured"));
        guard(user, turned, cured, () -> {
            MandomRewindService.clear(level.getServer());
            user.setNoAi(true);
            user.setNoGravity(true);
            user.setInvulnerable(true);
            user.setPos(helper.absoluteVec(new Vec3(1, 2, 1)));
            helper.assertTrue(level.addFreshEntity(user), "Could not add the rewind user");
            PowerClass.STAND.attachGet(user).setStand(MandomAddon.MANDOM.get());
            for (FakePlayer target : List.of(turned, cured)) {
                target.setNoGravity(true);
                target.setInvulnerable(true);
                target.setPos(user.position().add(2, 0, 0));
                level.addNewPlayer(target);
            }
            turned.setHealth(18.0F);
            turned.addEffect(new MobEffectInstance(MobEffects.LUCK, 1200));
            becomePillarMan(cured);
            cured.setHealth(75.0F);
            health(helper, "setup", turned, 18.0F, 20.0F);
            health(helper, "setup", cured, 75.0F, 80.0F);
            sampleThenTurn(helper, user, turned, cured);
        });
    }

    private static void sampleThenTurn(GameTestHelper helper, Cow user, FakePlayer turned, FakePlayer cured) {
        guard(user, turned, cured, () -> {
            var level = helper.getLevel();
            if (level.getGameTime() % 20L != 0L) {
                helper.runAfterDelay(1, () -> sampleThenTurn(helper, user, turned, cured));
                return;
            }
            MandomRewindService.tick(level.getServer());
            helper.runAfterDelay(1, () -> guard(user, turned, cured, () -> {
                becomePillarMan(turned);
                turned.setHealth(60.0F);
                turned.removeEffect(MobEffects.LUCK);
                helper.assertTrue(PlayerPower.get(cured).takePower(ModPlayerPowers.PILLAR_MAN.get()), "setup: the power did not go");
                cured.setHealth(10.0F);
                health(helper, "setup, later", turned, 60.0F, 80.0F);
                health(helper, "setup, later", cured, 10.0F, 20.0F);
            }));
            helper.runAfterDelay(REWIND_TICKS, () -> guard(user, turned, cured, () -> {
                Consumer<MobEffectEvent.Applicable> refusal = event -> {
                    if (event.getEntity() == turned && event.getEffectInstance().is(MobEffects.LUCK)) {
                        event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
                    }
                };
                NeoForge.EVENT_BUS.addListener(MobEffectEvent.Applicable.class, refusal);
                MandomRewindService.Result refused;
                try {
                    refused = MandomRewindService.rewind(level, user, null);
                }
                finally {
                    NeoForge.EVENT_BUS.unregister(refusal);
                }
                helper.assertTrue(refused == MandomRewindService.Result.COMMIT_FAILED, "setup: the rewind did not fail: " + refused);
                health(helper, "the rewind that failed", turned, 60.0F, 80.0F);
                health(helper, "the rewind that failed", cured, 10.0F, 20.0F);

                MandomRewindService.Result result = MandomRewindService.rewind(level, user, null);
                helper.assertTrue(result == MandomRewindService.Result.SUCCESS, "The rewind failed: " + result);
                health(helper, "a human at the sample", turned, 18.0F, 20.0F);
                helper.assertTrue(turned.getAttributeValue(Attributes.ATTACK_DAMAGE) == turned.getAttributeBaseValue(Attributes.ATTACK_DAMAGE),
                        "a human at the sample strikes with " + turned.getAttributeValue(Attributes.ATTACK_DAMAGE));
                health(helper, "a Pillar Man at the sample", cured, 75.0F, 80.0F);
                helper.assertTrue(!PlayerPower.get(turned).holds(ModPlayerPowers.PILLAR_MAN.get())
                        && PlayerPower.get(cured).holds(ModPlayerPowers.PILLAR_MAN.get()), "the powers are not those of the sample");
                PlayerPower.get(cured).tick();
                helper.assertTrue(cured.getAttributeValue(Attributes.ATTACK_DAMAGE) == cured.getAttributeBaseValue(Attributes.ATTACK_DAMAGE) + 6.0D,
                        "a Pillar Man at the sample strikes with " + cured.getAttributeValue(Attributes.ATTACK_DAMAGE));
                close(user, turned, cured);
                helper.succeed();
            }));
        });
    }

    /** A zombie goes back by the core and a player key by key; neither had any power six seconds ago. */
    @GameTest(template = "empty", templateNamespace = "rotp_mandom", batch = "mandom_strength_of_powers", timeoutTicks = 180)
    public static void nothingOfAPillarManStaysOnWhoHadNoPowerAtTheSample(GameTestHelper helper) {
        var level = helper.getLevel();
        Cow user = EntityType.COW.create(level);
        Zombie zombie = EntityType.ZOMBIE.create(level);
        FakePlayer human = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "MandomHuman"));
        guard(user, human, () -> {
            MandomRewindService.clear(level.getServer());
            user.setNoAi(true);
            user.setNoGravity(true);
            user.setInvulnerable(true);
            user.setPos(helper.absoluteVec(new Vec3(1, 2, 1)));
            helper.assertTrue(level.addFreshEntity(user), "Could not add the rewind user");
            PowerClass.STAND.attachGet(user).setStand(MandomAddon.MANDOM.get());
            for (LivingEntity target : List.of(zombie, human)) {
                target.setNoGravity(true);
                target.setInvulnerable(true);
                target.setPos(user.position().add(2, 0, 0));
            }
            zombie.setNoAi(true);
            helper.assertTrue(level.addFreshEntity(zombie), "Could not add the zombie");
            level.addNewPlayer(human);
            sampleThenStrengthen(helper, user, zombie, human);
        });
    }

    private static void sampleThenStrengthen(GameTestHelper helper, Cow user, Zombie zombie, FakePlayer human) {
        guard(user, human, () -> {
            var level = helper.getLevel();
            if (level.getGameTime() % 20L != 0L) {
                helper.runAfterDelay(1, () -> sampleThenStrengthen(helper, user, zombie, human));
                return;
            }
            human.removeData(ModDataAttachmentTypes.PLAYER_POWER.get());
            helper.assertTrue(PlayerPower.get(zombie) == null, "setup: the zombie holds powers");
            List<Double> zombieBody = body(zombie);
            List<Double> humanBody = body(human);
            MandomRewindService.tick(level.getServer());
            helper.runAfterDelay(1, () -> guard(user, human, () -> {
                becomePillarMan(zombie);
                becomePillarMan(human);
                helper.assertTrue(zombie.getAttributeValue(Attributes.ATTACK_DAMAGE) > zombieBody.getFirst()
                        && human.getAttributeValue(Attributes.ATTACK_DAMAGE) > humanBody.getFirst(), "setup: the Pillar Men are no stronger");
            }));
            helper.runAfterDelay(REWIND_TICKS, () -> guard(user, human, () -> {
                MandomRewindService.Result result = MandomRewindService.rewind(level, user, null);
                helper.assertTrue(result == MandomRewindService.Result.SUCCESS, "The rewind failed: " + result);
                // the core may make a creature anew
                LivingEntity back = (LivingEntity) level.getEntity(zombie.getUUID());
                helper.assertTrue(back != null && PlayerPower.get(back) == null && PlayerPower.get(human) == null,
                        "Who had no power six seconds ago has one: " + back + ", " + human);
                List<Double> zombieNow = body(back);
                back.discard();
                helper.assertTrue(zombieNow.equals(zombieBody), "The zombie of six seconds ago had " + zombieBody
                        + " of strength, speed and most health, now " + zombieNow);
                helper.assertTrue(body(human).equals(humanBody), "The human of six seconds ago had " + humanBody
                        + " of strength, speed and most health, now " + body(human));
                close(user, human);
                helper.succeed();
            }));
        });
    }

    private static List<Double> body(LivingEntity target) {
        return Stream.of(Attributes.ATTACK_DAMAGE, Attributes.MOVEMENT_SPEED, Attributes.MAX_HEALTH)
                .map(target::getAttributeValue).toList();
    }

    private static void becomePillarMan(LivingEntity target) {
        PlayerPower power = PowerClass.PLAYER_POWER.attachGet(target);
        power.givePower(ModPlayerPowers.PILLAR_MAN.get());
        PlayerPower.getPowerData(target, ModPlayerPowers.PILLAR_MAN).orElseThrow()
                .setEvolutionStage(PillarmanData.MAX_STAGE_LEVEL, target);
        power.tick();
    }

    private static void health(GameTestHelper helper, String when, FakePlayer target, float health, float most) {
        helper.assertTrue(target.getHealth() == health && target.getMaxHealth() == most, when + ": "
                + target.getGameProfile().getName() + " has " + target.getHealth() + " of " + target.getMaxHealth()
                + " health instead of " + health + " of " + most);
    }

    private static HamonData hamon(FakePlayer target) {
        return PlayerPower.getPowerData(target, ModPlayerPowers.HAMON).orElseThrow();
    }

    private static void guard(Cow user, FakePlayer target, Runnable action) {
        guard(user, target, null, action);
    }

    private static void guard(Cow user, FakePlayer target, @Nullable FakePlayer other, Runnable action) {
        try {
            action.run();
        }
        catch (RuntimeException | Error failure) {
            close(user, target, other);
            throw failure;
        }
    }

    private static void close(Cow user, FakePlayer target) {
        close(user, target, null);
    }

    private static void close(Cow user, FakePlayer target, @Nullable FakePlayer other) {
        target.discard();
        if (other != null) {
            other.discard();
        }
        user.discard();
        MandomRewindService.clear(user.getServer());
    }
}
