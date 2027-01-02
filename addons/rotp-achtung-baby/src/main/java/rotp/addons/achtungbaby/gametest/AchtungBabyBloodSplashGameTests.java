package rotp.addons.achtungbaby.gametest;

import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.achtungbaby.AchtungBabyAddon;
import rotp.addons.achtungbaby.AchtungBabyGameEvents;
import rotp.addons.achtungbaby.AchtungBabyService;
import rotp.addons.achtungbaby.network.AchtungBabyStatePayload;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandPower;

/** Blood Splash does what its text says: what is invisible near the user can be seen for a while. */
@GameTestHolder(AchtungBabyPerfectInvisibilityGameTests.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class AchtungBabyBloodSplashGameTests {
    private static final String NAMESPACE = AchtungBabyPerfectInvisibilityGameTests.NAMESPACE;
    private static final short KEY = 7;
    private static final int GLOW_TICKS = 100;

    private AchtungBabyBloodSplashGameTests() {}

    @GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 160)
    public static void bloodShowsTheInvisibleNearTheUserForAWhile(GameTestHelper helper) {
        // Everybody stands above the user, clear of the neighbouring tests.
        Vec3 at = AchtungBabyPerfectInvisibilityGameTests.insideOriginChunk(helper, new Vec3(0.5D, 2.0D, 0.5D), 1.5D);
        ServerPlayer user = user(helper, "ABBlood", at);
        ServerPlayer perfect = user(helper, "ABBloodHidden", at.add(0.0D, 3.0D, 0.0D));
        AchtungBabyService.togglePerfect(perfect);
        tick(perfect);
        perfect.doTick();
        Pig hidden = pig(helper, at.add(1.0D, 2.0D, 0.0D), true);
        Pig visible = pig(helper, at.add(-1.0D, 2.0D, 0.0D), false);
        Pig distant = pig(helper, at.add(0.0D, 8.0D, 0.0D), true);
        StandPower power = StandPower.get(user);
        Runnable close = () -> {
            hidden.discard();
            visible.discard();
            distant.discard();
            if (power.isSummoned()) {
                AchtungBabyAddon.ACHTUNG_BABY.get().forceUnsummon(user, power);
            }
            remove(helper, perfect);
            remove(helper, user);
        };
        helper.assertTrue(AchtungBabyAddon.ACHTUNG_BABY.get().summon(user, power), "Setup: the Stand was not summoned");
        power.getSummonedStandEntity().summonLockTicks = 0;
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(hidden.isInvisible() && distant.isInvisible() && perfect.isInvisible()
                            && AchtungBabyStatePayload.from(perfect).perfectInvisible(),
                    "Setup: a being that was to be invisible is not");
            Ability splash = power.getAbility(AchtungBabyAddon.BLOOD_SPLASH_NAME);
            helper.assertTrue(AbilityInput.withConditionCheck(splash, user), "Setup: Blood Splash was refused");
            BufferingState press = BufferingState.clickOnly();
            AbilityInput.keyPress(KEY, splash, user, null, InputMethod.CLICK, 0, press, splash.getAbilityId());
            AbilityInput.keyRelease(KEY, user);
            helper.assertTrue(press.isActionSuccess, "Setup: the press did not start Blood Splash");
        });
        helper.runAfterDelay(8, () -> {
            boolean hiddenGlows = hidden.hasEffect(MobEffects.GLOWING);
            boolean perfectGlows = perfect.hasEffect(MobEffects.GLOWING);
            boolean perfectGivesWay = !AchtungBabyStatePayload.from(perfect).perfectInvisible()
                    && AchtungBabyAddon.state(perfect).perfectInvisible();
            boolean others = visible.hasEffect(MobEffects.GLOWING) || distant.hasEffect(MobEffects.GLOWING)
                    || user.hasEffect(MobEffects.GLOWING);
            if (!hiddenGlows || !perfectGlows || !perfectGivesWay || others) {
                close.run();
            }
            helper.assertTrue(hiddenGlows, "The invisible pig 2 blocks off does not glow");
            helper.assertTrue(perfectGlows && perfectGivesWay, "Perfect Invisibility still hides a user with blood on them: glows "
                    + perfectGlows + ", gives way " + perfectGivesWay);
            helper.assertTrue(!others, "The splash also lit the user, a visible pig or one 8 blocks off");
        });
        helper.runAfterDelay(2 + GLOW_TICKS + 10, () -> {
            tick(perfect);
            boolean over = !hidden.hasEffect(MobEffects.GLOWING);
            boolean hiddenAgain = AchtungBabyStatePayload.from(perfect).perfectInvisible();
            close.run();
            helper.assertTrue(over, "The pig still glows after " + GLOW_TICKS + " ticks");
            helper.assertTrue(hiddenAgain, "Perfect Invisibility did not come back when the blood was off");
            helper.succeed();
        });
    }

    private static ServerPlayer user(GameTestHelper helper, String name, Vec3 at) {
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
        player.setPos(at);
        helper.getLevel().addNewPlayer(player);
        player.setGameMode(GameType.SURVIVAL);
        StandPower power = PowerClass.STAND.attachGet(player);
        power.setStand(AchtungBabyAddon.ACHTUNG_BABY.get());
        power.setStamina(power.getMaxStamina());
        helper.assertTrue(AchtungBabyAddon.isUser(player), "Setup: the test player is not an Achtung Baby user");
        return player;
    }

    private static Pig pig(GameTestHelper helper, Vec3 at, boolean invisible) {
        Pig pig = EntityType.PIG.create(helper.getLevel());
        pig.setPos(at);
        pig.setNoAi(true);
        pig.setNoGravity(true);
        if (invisible) {
            pig.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 400));
        }
        helper.assertTrue(helper.getLevel().addFreshEntity(pig), "Setup: the pig was not added");
        return pig;
    }

    private static void tick(ServerPlayer player) {
        AchtungBabyGameEvents.onPlayerTick(new PlayerTickEvent.Post(player));
    }

    private static void remove(GameTestHelper helper, ServerPlayer player) {
        helper.getLevel().removePlayerImmediately(player, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
    }
}
