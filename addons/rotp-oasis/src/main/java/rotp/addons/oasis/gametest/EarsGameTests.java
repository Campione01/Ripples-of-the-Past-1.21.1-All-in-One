package rotp.addons.oasis.gametest;

import static rotp.addons.oasis.OasisAddon.GRAB_MOVE;
import static rotp.addons.oasis.OasisAddon.LISTEN_MOVE;
import static rotp.addons.oasis.OasisAddon.MOD_ID;
import static rotp.addons.oasis.OasisAddon.SOFTEN_GROUND;

import java.util.Arrays;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.gametest.OasisScene.Actor;
import rotp.addons.oasis.ground.Sunken;
import rotp.core.core.JojoRegistries;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.playerpower.PlayerPower;

/** What a wearer in the ground cannot bear: loud sounds. And whom the ground cannot take: Hamon users with enough of it. */
@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class EarsGameTests {
    private static final float EAST = -90;
    /** From here on the wearer is two blocks deep. */
    private static final int DIVED = 24;

    private EarsGameTests() {}

    private static OasisScene dived(GameTestHelper helper, int ticks) {
        OasisScene s = new OasisScene(helper);
        s.at(0, s.user::summon);
        s.clientsFrom(1, ticks);
        s.at(2, () -> s.user.press(SOFTEN_GROUND, InputMethod.CLICK));
        s.at(5, () -> s.user.sneak(true));
        s.at(18, () -> s.user.sneak(false));
        s.at(DIVED - 1, () -> s.check(s.depthOf(s.user.player) > 1.9 && Sunken.find(s.user.player).isInside(), "He is not in the ground"));
        return s;
    }

    private static void bang(OasisScene s, double high, float power) {
        Vec3 at = Vec3.atBottomCenterOf(s.feet).add(0, high, 0);
        s.level.explode(null, at.x, at.y, at.z, power, Level.ExplosionInteraction.NONE);
    }

    private static void isWhole(OasisScene s, String when) {
        s.check(s.user.player.getHealth() == s.user.player.getMaxHealth(), () -> when + " he has " + s.user.player.getHealth() + " health left");
    }

    private static void isHurtAndAlive(OasisScene s, String when) {
        ServerPlayer wearer = s.user.player;
        s.check(wearer.isAlive() && wearer.getHealth() >= 1 && wearer.getHealth() <= 5, () -> when + " he has " + wearer.getHealth() + " health left");
    }

    private static void hasBurst(OasisScene s, String when) {
        ServerPlayer wearer = s.user.player;
        isHurtAndAlive(s, when);
        s.check(!s.user.stand().isGroundSoft() && s.isFree(wearer) && s.depthOf(wearer) < 0.05,
                () -> when + " he was not thrown out: " + s.depthOf(wearer) + " deep, soft " + s.user.stand().isGroundSoft());
    }

    @GameTest(template = "empty", batch = "oasis_ears_burst", timeoutTicks = 420)
    public static void anExplosionBurstsThemThrowsOutAndDeafens(GameTestHelper helper) {
        OasisScene s = dived(helper, 250);
        s.at(DIVED, () -> bang(s, 6, 0.1F));
        s.at(DIVED + 2, () -> hasBurst(s, "After the bang"));
        s.at(DIVED + 40, () -> s.user.press(LISTEN_MOVE, InputMethod.HOLD));
        s.at(DIVED + OasisSpec.DEAF_TICKS - 10, () -> s.check(s.user.stand().hearsBlocks() == 0, "He is not deaf for ten seconds"));
        s.at(DIVED + OasisSpec.DEAF_TICKS + 5, () -> {
            s.check(s.user.stand().hearsBlocks() == OasisSpec.HEARS_BLOCKS, "He stays deaf");
            s.user.letGo();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_ears_domain", timeoutTicks = 300)
    public static void anExplosionThrowsHimOutOfHisDomainWhichStaysOpen(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Actor user = s.user;
        s.at(0, user::summon);
        s.clientsFrom(1, 120);
        s.at(2, () -> s.check(user.stand().openDomain(), "No domain opens"));
        s.at(5, () -> user.sneak(true));
        s.at(18, () -> user.sneak(false));
        s.at(DIVED, () -> {
            s.check(s.depthOf(user.player) > 1.9 && user.stand().isInOwnGround() && !user.stand().isGroundSoft(),
                    () -> "The scene did not come about: he is " + s.depthOf(user.player) + " deep in his domain");
            s.check(user.stand().hearsBlocks() == OasisSpec.HEARS_IN_GROUND_BLOCKS, "He hears nothing in his domain");
            bang(s, 6, 0.1F);
        });
        s.at(DIVED + 2, () -> {
            isHurtAndAlive(s, "After the bang");
            s.check(!user.stand().isInOwnGround() && s.depthOf(user.player) < 0.05, () -> "He was not thrown out: " + s.depthOf(user.player) + " deep");
        });
        s.at(DIVED + 40, () -> {
            s.check(user.stand().hasDomain(), "The bang ended his domain");
            s.check(Math.abs(s.depthOf(user.player)) < 0.01, () -> "Without sneaking he is " + s.depthOf(user.player) + " deep");
            user.sneak(true);
        });
        s.at(DIVED + 53, () -> user.sneak(false));
        // In the ground he hears without the key, so it is there that one sees he is deaf.
        s.at(DIVED + 55, () -> {
            s.check(user.stand().isInOwnGround() && s.depthOf(user.player) > 1, "He does not dive again");
            s.check(user.stand().hearsBlocks() == 0, "He is not deaf");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_ears_spare", timeoutTicks = 200)
    public static void fromMoreThanHalfAHeartHalfAHeartIsLeft(GameTestHelper helper) {
        OasisScene s = dived(helper, 40);
        s.at(DIVED, () -> {
            s.user.player.setHealth(1.5F);
            bang(s, 6, 0.1F);
        });
        s.at(DIVED + 2, () -> {
            hasBurst(s, "From three quarters of a heart");
            s.check(s.user.player.getHealth() == 1, () -> "He is left with " + s.user.player.getHealth());
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_ears_kill", timeoutTicks = 200)
    public static void atHalfAHeartItKills(GameTestHelper helper) {
        OasisScene s = dived(helper, 40);
        s.at(DIVED, () -> {
            s.user.player.setHealth(1);
            bang(s, 6, 0.1F);
        });
        s.at(DIVED + 2, () -> {
            s.check(!s.user.player.isAlive(), () -> "He lives with " + s.user.player.getHealth());
            helper.succeed();
        });
    }

    /** The explosion hurts by itself as well, after it was heard, and the two together do not kill either. */
    @GameTest(template = "empty", batch = "oasis_ears_blast", timeoutTicks = 200)
    public static void aBlastThatHurtsByItselfStillLeavesHalfAHeart(GameTestHelper helper) {
        OasisScene s = dived(helper, 40);
        float[] byTheBlast = new float[1];
        Consumer<LivingDamageEvent.Post> blast = event -> {
            if (event.getEntity() == s.user.player && event.getSource().is(DamageTypeTags.IS_EXPLOSION)) {
                byTheBlast[0] += event.getNewDamage();
            }
        };
        s.at(DIVED, () -> {
            NeoForge.EVENT_BUS.addListener(LivingDamageEvent.Post.class, blast);
            try {
                bang(s, 3.5, 4);
            }
            finally {
                NeoForge.EVENT_BUS.unregister(blast);
            }
        });
        s.at(DIVED + 2, () -> {
            s.check(byTheBlast[0] > 2 && byTheBlast[0] < 19, () -> "The scene did not come about: the blast took " + byTheBlast[0]);
            hasBurst(s, "After a blast of " + byTheBlast[0]);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_ears_bell", timeoutTicks = 200)
    public static void aBellBurstsThemOnlyInTheGroundAndNear(GameTestHelper helper) {
        OasisScene s = dived(helper, 60);
        BlockPos near = s.feet.offset(0, 4, 0);
        BlockPos far = s.feet.offset(0, 12, 0);
        s.at(0, () -> {
            s.place(near, Blocks.BELL);
            s.place(far, Blocks.BELL);
        });
        s.at(4, () -> ring(s, near));
        s.at(DIVED, () -> {
            isWhole(s, "Rung over his head while he stood on it,");
            ring(s, far);
        });
        s.at(DIVED + 3, () -> {
            isWhole(s, "Rung fourteen blocks away,");
            ring(s, near);
        });
        s.at(DIVED + 5, () -> {
            hasBurst(s, "Rung six blocks away,");
            helper.succeed();
        });
    }

    private static void ring(OasisScene s, BlockPos at) {
        s.check(((BellBlock) Blocks.BELL).attemptToRing(s.level, at, Direction.NORTH), "The bell does not ring");
    }

    // ---- Echoes, which this module knows by name only; the run has the real one

    @GameTest(template = "empty", batch = "oasis_ears_echoes_sound", timeoutTicks = 200)
    public static void aSoundOfEchoesOnHimBurstsThemAsHeDives(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Actor caster = s.player(4, 4);
        s.at(0, () -> {
            s.user.summon();
            giveEchoes(s, caster, "echoes_act1");
        });
        s.clientsFrom(1, 110);
        s.at(2, () -> {
            echoes("state.EchoesSoundService", "select", new Class<?>[] { ServerPlayer.class, ResourceLocation.class },
                    caster.player, ResourceLocation.withDefaultNamespace("entity.cow.ambient"));
            Object given = echoes("state.EchoesSoundService", "give",
                    new Class<?>[] { ServerPlayer.class, LivingEntity.class }, caster.player, s.user.player);
            s.check(Boolean.TRUE.equals(given), "Echoes did not give its sound");
        });
        s.at(75, () -> {
            Holder<MobEffect> haunt = BuiltInRegistries.MOB_EFFECT.getHolder(ResourceLocation.parse("rotp_echoes:sound_haunt")).orElseThrow();
            s.check(!s.user.player.hasEffect(haunt), "The scene did not come about: the sound is still shown on him");
            s.check(s.user.stand() != null && !s.user.stand().isGroundSoft(), "Above the ground it did something");
            s.user.player.setHealth(s.user.player.getMaxHealth());
            s.user.press(SOFTEN_GROUND, InputMethod.CLICK);
        });
        s.at(78, () -> {
            s.check(s.user.stand().isGroundSoft(), "He only stands on it, and is thrown out all the same");
            s.user.sneak(true);
        });
        // At once, for the sound itself goes on hurting him every second.
        boolean[] burst = new boolean[1];
        for (int i = 79; i < 90; i++) {
            s.at(i, () -> {
                if (!burst[0] && !s.user.stand().isGroundSoft()) {
                    burst[0] = true;
                    hasBurst(s, "Diving with the sound on him");
                    echoes("state.EchoesSoundService", "cancelAllGives", new Class<?>[] { ServerPlayer.class }, caster.player);
                }
            });
        }
        s.at(90, () -> {
            s.check(burst[0], () -> "He dives " + s.depthOf(s.user.player) + " deep with the sound on him");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_ears_echoes_word", timeoutTicks = 200)
    public static void aWordOfEchoesThatStrikesBurstsThem(GameTestHelper helper) {
        OasisScene s = dived(helper, 60);
        Actor caster = s.player(4, 4);
        s.at(0, () -> giveEchoes(s, caster, "echoes_act2"));
        s.at(DIVED, () -> {
            say(caster, s.user.player, "NUANNUAN");
            isWhole(s, "After a word that only warms");
        });
        s.at(DIVED + 2, () -> {
            isWhole(s, "Two ticks after it");
            s.check(s.user.stand().isGroundSoft(), "A word that only warms threw him out");
            say(caster, s.user.player, "HONG");
        });
        s.at(DIVED + 4, () -> {
            hasBurst(s, "After a word that strikes");
            helper.succeed();
        });
    }

    private static void giveEchoes(OasisScene s, Actor caster, String act) {
        var type = JojoRegistries.DEFAULT_STANDS_REG.get(ResourceLocation.fromNamespaceAndPath("rotp_echoes", act));
        s.check(type != null, "Echoes is not in this run");
        PowerClass.STAND.attachGet(caster.player).setStand(type);
    }

    private static void say(Actor caster, ServerPlayer target, String word) {
        Class<?> words = echoesClass("state.EchoesOnomatopoeia");
        Object one = Arrays.stream(words.getEnumConstants()).filter(constant -> constant.toString().equals(word)).findFirst().orElseThrow();
        echoes("state.EchoesOnomatopoeiaService", "applyBy", new Class<?>[] { UUID.class, words, LivingEntity.class },
                caster.player.getUUID(), one, target);
    }

    private static Class<?> echoesClass(String name) {
        try {
            return Class.forName("rotp.addons.echoes." + name);
        }
        catch (ClassNotFoundException e) {
            throw new IllegalStateException("Echoes is not in this run", e);
        }
    }

    /** Its own public entries, by name: nothing of this module may link to it. */
    private static Object echoes(String service, String method, Class<?>[] signature, Object... args) {
        try {
            return echoesClass(service).getMethod(method, signature).invoke(null, args);
        }
        catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Echoes has no " + service + "." + method, e);
        }
    }

    // ---- Hamon

    @GameTest(template = "empty", batch = "oasis_hamon", timeoutTicks = 300)
    public static void whoHasHamonEnoughIsNotTakenDown(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Actor user = s.user;
        Actor other = s.player(1.8, 0);
        s.at(0, () -> {
            user.summon();
            user.look(EAST, 10);
            PowerClass.PLAYER_POWER.attachGet(other.player).setPowerType(ModPlayerPowers.HAMON.get());
        });
        s.clientsFrom(1, 150);
        // It ebbs by itself within the tick, so it is held well above and well below the line.
        float[] energy = { OasisSpec.HAMON_STANDS_ON_TOP_ENERGY * 2 };
        for (int i = 1; i < 150; i++) {
            s.at(i, () -> PlayerPower.getPowerData(other.player, ModPlayerPowers.HAMON).orElseThrow().setEnergy(energy[0]));
        }
        s.at(2, () -> user.press(SOFTEN_GROUND, InputMethod.CLICK));
        s.at(20, () -> {
            s.check(s.depthOf(other.player) < 0.01 && Sunken.find(other.player) == null, () -> "With enough he is " + s.depthOf(other.player) + " deep");
            user.press(GRAB_MOVE, InputMethod.HOLD);
        });
        s.at(30, () -> {
            s.check(Sunken.find(other.player) == null, "The hand has taken hold of him");
            user.letGo();
        });
        s.at(40, () -> energy[0] = OasisSpec.HAMON_STANDS_ON_TOP_ENERGY / 2);
        s.at(70, () -> {
            s.check(s.depthOf(other.player) > 0.5, () -> "With too little he is only " + s.depthOf(other.player) + " deep");
            helper.succeed();
        });
    }
}
