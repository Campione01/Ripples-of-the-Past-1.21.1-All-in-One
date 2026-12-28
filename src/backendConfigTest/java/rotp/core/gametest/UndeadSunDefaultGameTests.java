package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.JojoModConfig;
import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.Interplay;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.vampirism.SunWeakness;
import rotp.core.init.ModStatusEffects;
import rotp.core.mechanics.CoreWeaknesses;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class UndeadSunDefaultGameTests {
    // a hit every 10 ticks: enough for more than one, too short to kill
    private static final int EXPOSURE_TICKS = 25;

    private UndeadSunDefaultGameTests() {}

    @GameTest(template = "empty", batch = "undead_sun_default", skyAccess = true, timeoutTicks = 4000)
    public static void byDefaultTheDaySparesUndeadMobsAndTheLightOfAStandBurnsThem(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ModConfigSpec.ConfigValue<Boolean> setting = JojoModConfig.COMMON_SPEC.getValues()
                .get(List.of("Stand settings", "undeadMobsSunDamage"));
        boolean configured = setting.get();
        long dayTime = level.getDayTime();
        List<Mob> mobs = new ArrayList<>();
        whenOver(helper, () -> {
            setting.set(configured);
            mobs.forEach(Mob::discard);
            level.setDayTime(dayTime);
            level.updateSkyBrightness();
        });
        level.setDayTime(6000L);
        level.updateSkyBrightness();
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        ChunkPos chunk = new ChunkPos(origin);
        Vec3 open = Vec3.atBottomCenterOf(new BlockPos(chunk.getMinBlockX() + 8, origin.getY() + 16, chunk.getMinBlockZ() + 8));
        Mob husk = undead(helper, EntityType.HUSK, open.add(-2, 0, 0), mobs);
        Mob zombie = undead(helper, EntityType.ZOMBIE, open, mobs);
        Mob cured = undead(helper, EntityType.ZOMBIE, open.add(2, 0, 0), mobs);
        GameTestLight.Wait light = new GameTestLight.Wait(level, chunk);

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(light.settled(helper, "the open sky"), "The light is not there yet"))
                .thenExecute(() -> {
                    helper.assertFalse(setting.getDefault() || configured, "The day burns undead mobs by default");
                    mobs.forEach(mob -> {
                        restore(mob);
                        helper.assertTrue(SunWeakness.isSunny(level, mob), "No open daylight on " + mob);
                    });
                })
                .thenIdle(EXPOSURE_TICKS)
                .thenExecute(() -> {
                    assertBurnt(helper, false, "by day, by default", husk, zombie, cured);
                    // a weakness can be taken away only while the setting gives it
                    setting.set(true);
                    helper.assertTrue(EntityWeaknesses.setSuppression(cured, CoreWeaknesses.SUNLIGHT, CoreWeaknesses.FULL),
                            "The weakness to sunlight could not be taken away");
                    setting.set(false);
                    Interplay.field(husk, open, 6.0D, Element.LIGHT, EXPOSURE_TICKS + 5);
                })
                .thenIdle(EXPOSURE_TICKS)
                .thenExecute(() -> {
                    assertBurnt(helper, true, "in the light of a Stand", husk, zombie);
                    assertBurnt(helper, false, "in the light of a Stand, without the weakness", cured);
                    Interplay.clearField(husk, Element.LIGHT);
                    mobs.forEach(UndeadSunDefaultGameTests::restore);
                    setting.set(true);
                })
                .thenIdle(EXPOSURE_TICKS)
                .thenExecute(() -> {
                    assertBurnt(helper, true, "by day, with the setting on", husk, zombie);
                    assertBurnt(helper, false, "by day, with the setting on, without the weakness", cured);
                })
                .thenSucceed();
    }

    /** The helmet keeps the game's own fire off a zombie, so that only the sun damage of this mod is left. */
    private static Mob undead(GameTestHelper helper, EntityType<? extends Mob> type, Vec3 pos, List<Mob> mobs) {
        Mob mob = type.create(helper.getLevel());
        helper.assertTrue(mob != null, "Could not create " + type);
        mobs.add(mob);
        mob.setNoAi(true);
        mob.setNoGravity(true);
        mob.setPersistenceRequired();
        mob.setItemSlot(EquipmentSlot.HEAD, Items.IRON_HELMET.getDefaultInstance());
        mob.setPos(pos);
        helper.assertTrue(helper.getLevel().addFreshEntity(mob), "Could not add " + type);
        return mob;
    }

    private static void restore(Mob mob) {
        mob.removeAllEffects();
        mob.setHealth(mob.getMaxHealth());
        mob.invulnerableTime = 0;
    }

    private static void assertBurnt(GameTestHelper helper, boolean burnt, String when, Mob... mobs) {
        for (Mob mob : mobs) {
            helper.assertTrue(mob.isAlive() && mob.getHealth() < mob.getMaxHealth() == burnt
                            && mob.hasEffect(ModStatusEffects.VAMPIRE_SUN_BURN) == burnt,
                    mob.getType().toShortString() + (burnt ? " did not burn " : " burned ") + when + ": health " + mob.getHealth());
        }
    }

    private static void whenOver(GameTestHelper helper, Runnable cleanup) {
        helper.testInfo.addListener(new GameTestListener() {
            @Override
            public void testStructureLoaded(GameTestInfo test) {}

            @Override
            public void testPassed(GameTestInfo test, GameTestRunner runner) { cleanup.run(); }

            @Override
            public void testFailed(GameTestInfo test, GameTestRunner runner) { cleanup.run(); }

            @Override
            public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { cleanup.run(); }
        });
    }
}
