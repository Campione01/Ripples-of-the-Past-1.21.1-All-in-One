package rotp.addons.scarymonsters.gametest;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.gametest.ScaryOwnerDeathGameTests.OnlinePlayer;

/**
 * Owner 2026-11-25: 「恐龍化無持續時間限制，只在駭人惡獸死亡/主動解除後解除」. A dinosaur neither despawns nor expires; the
 * zombie-villager cure by anyone is a third ending, so it is off unless the server turns it on; a server may cap how
 * long a converted player stays a dinosaur (default: no cap).
 */
@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryDurationGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int OWN_TICKS = 200;

    private ScaryDurationGameTests() {}

    @GameTest(template = "empty", batch = "scary_p2_duration_despawn", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void anOwnedDinosaurNeverDespawns(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "P2Stay");
            try {
                Cow cow = f.mob(EntityType.COW, f.at(2.0D, 0.0D, 0.0D));
                ScaryMonstersService.convert(f.owner.getUUID(), cow);
                ScaryDinosaurEntity dinosaur = f.dinosaurFrom(cow);
                h.assertTrue(dinosaur.requiresCustomPersistence() && !dinosaur.removeWhenFarAway(1.0E8D),
                        "An owned dinosaur may despawn");
                // Far beyond every player: Mob.checkDespawn removes what may despawn at 128 blocks.
                dinosaur.moveTo(f.at(300.0D, 0.0D, 0.0D));
                dinosaur.checkDespawn();
                h.assertTrue(!dinosaur.isRemoved(), "An owned dinosaur despawned 300 blocks from every player");
                LOGGER.info("R773_SCARY_P2_NO_DESPAWN_PASS");
            }
            finally {
                f.close();
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_p2_duration_cure", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void theZombieVillagerCureIsOffUnlessTheServerTurnsItOn(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "P2Cure");
            boolean previous = ScaryMonstersConfig.DINOSAUR_CURE.get();
            try {
                h.assertTrue(!previous, "The cure is on by default");
                Cow cow = f.mob(EntityType.COW, f.at(2.0D, 0.0D, 0.0D));
                ScaryMonstersService.convert(f.owner.getUUID(), cow);
                ScaryDinosaurEntity dinosaur = f.dinosaurFrom(cow);
                dinosaur.setNoAi(true);
                OnlinePlayer healer = f.player("P2CureH", f.at(3.0D, 0.0D, 0.0D));
                healer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GOLDEN_APPLE, 2));
                dinosaur.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 200));
                dinosaur.interact(healer, InteractionHand.MAIN_HAND);
                h.assertTrue(healer.getMainHandItem().getCount() == 2 && !dinosaur.isCuring()
                                && dinosaur.getPersistentData().getInt("ScaryCureTicks") == 0,
                        "Weakness and a golden apple began a cure the owner's rule does not allow");
                ScaryMonstersConfig.DINOSAUR_CURE.set(true);
                dinosaur.interact(healer, InteractionHand.MAIN_HAND);
                h.assertTrue(healer.getMainHandItem().getCount() == 1
                                && dinosaur.getPersistentData().getInt("ScaryCureTicks") >= 3600,
                        "The cure did not begin once the server turned it on");
            }
            finally {
                ScaryMonstersConfig.DINOSAUR_CURE.set(previous);
                f.close();
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_p2_duration_cap", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void aServerMayCapHowLongAPlayerStaysADinosaur(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "P2Cap");
            int previous = ScaryMonstersConfig.POSSESSED_PLAYER_MAX_TICKS.get();
            Runnable restore = () -> {
                ScaryMonstersConfig.POSSESSED_PLAYER_MAX_TICKS.set(previous);
                f.close();
            };
            try {
                h.assertTrue(previous == 0, "A converted player's time is capped by default: " + previous);
                OnlinePlayer captive = f.player("P2CapV", f.at(2.0D, 0.0D, 0.0D));
                ScaryMonstersService.convert(f.owner.getUUID(), captive);
                h.assertTrue(captive.isSpectator() && captive.getVehicle() instanceof ScaryDinosaurEntity,
                        "fixture: the player was not converted");
                h.startSequence().thenIdle(40).thenExecute(() -> {
                    h.assertTrue(captive.isSpectator() && captive.getVehicle() instanceof ScaryDinosaurEntity,
                            "Without a cap the converted player was released");
                    ScaryMonstersConfig.POSSESSED_PLAYER_MAX_TICKS.set(60);
                }).thenIdle(30).thenExecute(() -> {
                    h.assertTrue(!captive.isSpectator() && captive.getVehicle() == null,
                            "The capped player was not released after the server's time");
                    LOGGER.info("R773_SCARY_P2_CAP_PASS");
                }).thenExecute(restore).thenSucceed();
            }
            catch (RuntimeException | Error failure) {
                restore.run();
                throw failure;
            }
        });
    }
}
