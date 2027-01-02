package rotp.addons.yellowtemperance.ability;

import java.util.List;
import java.util.UUID;

import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.yellowtemperance.YellowTemperanceAddon;
import rotp.addons.yellowtemperance.YellowTemperanceConfig;
import rotp.addons.yellowtemperance.effect.ErosionService;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandTuning;
import rotp.core.subsystems.target.ActionTarget;

/**
 * R772.1 EV-STANDCFG item3: erosion hurts from the eroded creature's own tick, outside the Stand's code, so it is
 * applied in the name of the user who eroded it: a damage share of 50 % to mobs halves what a cow takes a second.
 */
@GameTestHolder(YellowTemperanceAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class YellowTemperanceErosionShareGameTests {
    private YellowTemperanceErosionShareGameTests() {}

    @GameTest(template = "empty", templateNamespace = YellowTemperanceAddon.MOD_ID, batch = "yt_erosion_share",
            timeoutTicks = 40)
    public static void erosionTakesTheStandsDamageShare(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        StandTuning tuning = YellowTemperanceAddon.YELLOW_TEMPERANCE.get().getTuning();
        Vec3 feet = YellowTemperanceDisguiseGameTests.sceneFeet(helper);
        FakePlayer user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "YTErosionShare"));
        user.setPos(feet.x, feet.y, feet.z);
        user.setNoGravity(true);
        level.addNewPlayer(user);
        Cow cow = EntityType.COW.create(level);
        cow.setNoAi(true);
        cow.setNoGravity(true);
        // three blocks from the user towards the middle of the cell's chunk, so that the cow stays in it too
        double chunkMinX = SectionPos.sectionToBlockCoord(SectionPos.blockToSectionCoord(Mth.floor(feet.x)));
        double cowX = feet.x - chunkMinX < 8.0D ? feet.x + 3.0D : feet.x - 3.0D;
        cow.moveTo(cowX, feet.y, feet.z, 0.0F, 0.0F);
        try {
            PowerClass.STAND.attachGet(user).setStand(YellowTemperanceAddon.YELLOW_TEMPERANCE.get());
            helper.assertTrue(level.addFreshEntity(cow), "Fixture: the cow was not added");
            cow.addEffect(new MobEffectInstance(YellowTemperanceAddon.EROSION, 2000, 0, false, true, true));
            cow.getPersistentData().putUUID(ErosionService.CASTER_KEY, user.getUUID());
            float base = YellowTemperanceConfig.EROSION_BASE_DAMAGE.get().floatValue();
            float whole = erosionTick(cow);
            helper.assertTrue(Math.abs(whole - base) < 1.0E-4F,
                    "At the default share erosion of level 0 deals " + base + " a second; the cow took " + whole);
            JsonObject half = new JsonObject();
            half.addProperty("damageVsMobs", 50);
            tuning.applyConfig(half);
            float halved = erosionTick(cow);
            helper.assertTrue(Math.abs(halved - base / 2.0F) < 1.0E-4F,
                    "At 50 % damage to mobs erosion deals half of " + base + "; the cow took " + halved);
            LogUtils.getLogger().info("R772_YT_EROSION_PASS share");
        }
        finally {
            tuning.restoreDefaults();
            cow.discard();
            level.removePlayerImmediately(user, Entity.RemovalReason.DISCARDED);
        }
        helper.succeed();
    }

    // A new user's punch on his own dog starts no erosion; on a cow it does, and he can take it back from the first level.
    @GameTest(template = "empty", templateNamespace = YellowTemperanceAddon.MOD_ID, batch = "yt_erosion_own",
            timeoutTicks = 40)
    public static void erosionSparesHisOwnPetAndCanBeTakenBackFromTheBeginning(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        FakePlayer user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "YTErosionOwn"));
        user.setPos(YellowTemperanceDisguiseGameTests.sceneFeet(helper));
        user.setNoGravity(true);
        level.addNewPlayer(user);
        Wolf dog = EntityType.WOLF.create(level);
        Cow cow = EntityType.COW.create(level);
        try {
            StandPower power = PowerClass.STAND.attachGet(user);
            power.setStand(YellowTemperanceAddon.YELLOW_TEMPERANCE.get());
            for (Mob mob : List.of(dog, cow)) {
                mob.setNoAi(true);
                mob.setNoGravity(true);
                mob.setPos(user.position());
                helper.assertTrue(level.addFreshEntity(mob), "Fixture: a creature was not added");
            }
            dog.setTame(true, false);
            dog.setOwnerUUID(user.getUUID());
            CreatureBonds.invalidate(dog);
            for (Mob mob : List.of(dog, cow)) {
                ErosionService.applyPunch(mob, user);
                ErosionService.applyAbsorption(mob, user);
            }
            helper.assertTrue(!dog.hasEffect(YellowTemperanceAddon.EROSION), "Yellow Temperance eats its user's own dog");
            helper.assertTrue(cow.hasEffect(YellowTemperanceAddon.EROSION), "Yellow Temperance does not eat a cow");
            helper.assertTrue(power.getResolveLevel() == 0 && !power.isAbilityUnlocked(YellowTemperanceAddon.ABSORPTION_NAME)
                            && power.isAbilityUnlocked(YellowTemperanceAddon.CLEAR_NAME),
                    "A new user cannot take Yellow Temperance back");
        }
        finally {
            dog.discard();
            cow.discard();
            level.removePlayerImmediately(user, Entity.RemovalReason.DISCARDED);
        }
        helper.succeed();
    }

    // Who leaves the End for the first time is a new player to the game; the erosion on them still belongs to the user who
    // caused it, and ends with that user.
    @GameTest(template = "empty", templateNamespace = YellowTemperanceAddon.MOD_ID, batch = "yt_erosion_new_player",
            timeoutTicks = 40)
    public static void erosionStaysItsUsersOnTheNewPlayer(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        FakePlayer user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "YTErosionEndUser"));
        FakePlayer old = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "YTErosionEnd"));
        FakePlayer now = new FakePlayer(level, old.getGameProfile());
        for (FakePlayer player : List.of(user, old, now)) {
            player.setPos(YellowTemperanceDisguiseGameTests.sceneFeet(helper));
            player.setNoGravity(true);
        }
        ErosionService.applyPunch(old, user);
        helper.assertTrue(old.hasEffect(YellowTemperanceAddon.EROSION), "Fixture: the punch started no erosion");
        now.restoreFrom(old, true);
        level.addNewPlayer(now);
        try {
            helper.assertTrue(now.hasEffect(YellowTemperanceAddon.EROSION)
                    && user.getUUID().equals(ErosionService.casterId(now)), "The erosion on the new player is nobody's");
            ErosionService.clearOwned(user);
            helper.assertTrue(!now.hasEffect(YellowTemperanceAddon.EROSION), "Its user could not end the erosion");
        }
        finally {
            level.removePlayerImmediately(now, Entity.RemovalReason.DISCARDED);
        }
        helper.succeed();
    }

    // Absorption reaches the root of 7.5 blocks at size 1; the user's body size scales it.
    @GameTest(template = "empty", templateNamespace = YellowTemperanceAddon.MOD_ID, batch = "yt_absorption_size",
            timeoutTicks = 40)
    public static void absorptionReachesByTheUsersBodySize(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        FakePlayer user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "YTAbsorbSize"));
        user.setPos(YellowTemperanceDisguiseGameTests.sceneFeet(helper));
        user.setNoGravity(true);
        level.addNewPlayer(user);
        try {
            PowerClass.STAND.attachGet(user).setStand(YellowTemperanceAddon.YELLOW_TEMPERANCE.get());
            for (double size : new double[] {0.5D, 1.0D, 2.0D}) {
                user.getAttribute(Attributes.SCALE).setBaseValue(size);
                boolean near = absorptionReaches(helper, user, 2.4D);
                boolean far = absorptionReaches(helper, user, 3.8D);
                helper.assertTrue(near == size >= 1.0D && far == size > 1.0D, "At size " + size
                        + " absorption reached 2.4 blocks: " + near + ", 3.8 blocks: " + far);
            }
        }
        finally {
            LivingComponentAction.getComponent(user).entityAim.setTarget(ActionTarget.EMPTY);
            level.removePlayerImmediately(user, Entity.RemovalReason.DISCARDED);
        }
        helper.succeed();
    }

    private static boolean absorptionReaches(GameTestHelper helper, FakePlayer user, double up) {
        Cow cow = EntityType.COW.create(helper.getLevel());
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.setPos(user.getEyePosition().add(0.0D, up, 0.0D));
        helper.assertTrue(helper.getLevel().addFreshEntity(cow), "Fixture: the cow was not added");
        LivingComponentAction.getComponent(user).entityAim.setTarget(new ActionTarget(cow));
        StandPower power = StandPower.get(user);
        ConditionCheck check = ((YellowTemperanceAbsorptionAbility) power.getAbility(YellowTemperanceAddon.ABSORPTION_NAME))
                .checkSpecificConditions(power);
        cow.discard();
        return !ConditionCheck.message("target_too_far").equals(check.getWarning());
    }

    // the second's tick of the cow's erosion; what it lost
    private static float erosionTick(Cow cow) {
        cow.setHealth(cow.getMaxHealth());
        cow.invulnerableTime = 0;
        cow.tickCount = 20;
        float before = cow.getHealth();
        ErosionService.tick(cow);
        return before - cow.getHealth();
    }
}
