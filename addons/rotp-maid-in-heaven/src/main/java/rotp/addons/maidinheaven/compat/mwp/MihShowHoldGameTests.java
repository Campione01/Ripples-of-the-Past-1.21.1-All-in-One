package rotp.addons.maidinheaven.compat.mwp;

import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.AFTER_SHOW;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.MAID_AT;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.OWNER_AT;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.STAR_PLATINUM;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.WHITESNAKE;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.checkFrom;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.disconnect;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.give;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.maid;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.recorder;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.stand;

import java.util.function.Consumer;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.backpack.DiscBackpack;
import rotp.addons.maidinheaven.compat.tlm.MihBackpackMenu;
import rotp.addons.maidinheaven.compat.tlm.MihTask;
import rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.Recorder;
import rotp.addons.maidinheaven.ops.MihDiscStands;
import rotp.addons.maidinheaven.ops.MihMaids;
import rotp.addons.maidinheaven.ops.MihOperations;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.stand.StandSlots;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Her Whitesnake's shows with her own AI running, as in a game: a maid whose fight switch is off (as every maid's is at
 * first) has her Stands put away by her Stand goal every tick, and the Whitesnake MiH called out for a show has to be
 * left out until the show is over. The other show tests keep her without AI, so that goal never runs in them.
 */
@GameTestHolder(MaidInHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MihShowHoldGameTests {
    private static final String MOD = MaidInHeavenAddon.MOD_ID;
    private static final String BATCH = "mih_show_hold";
    private static final int PAGE_OPEN_TICKS = 30;
    // the page closed, then as long as every further try of a take-up that is broken off each time would take
    private static final int EVERY_TRY = PAGE_OPEN_TICKS + MihDiscStands.MAX_TRIES * MihDiscStands.RETRY_TICKS + 10;

    private MihShowHoldGameTests() {}

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH, timeoutTicks = EVERY_TRY + 30)
    public static void anIdleMaidTakesADiscUpInOneAppearance(GameTestHelper helper) {
        takesUp(helper, "hold-idle", false, false);
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH, timeoutTicks = EVERY_TRY + 30)
    public static void anIdleMaidTakesADiscUpInOneAppearanceWithAnAttackerNear(GameTestHelper helper) {
        takesUp(helper, "hold-idle-hit", false, true);
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH, timeoutTicks = EVERY_TRY + 30)
    public static void aMaidInTheJobTakesADiscUpInOneAppearance(GameTestHelper helper) {
        takesUp(helper, "hold-job", true, false);
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH, timeoutTicks = 100)
    public static void useGivesHimTheStandInOneAppearance(GameTestHelper helper) {
        gives(helper, "hold-use", false, false);
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH, timeoutTicks = 100)
    public static void useGivesHimTheStandInOneAppearanceWithAnAttackerNear(GameTestHelper helper) {
        gives(helper, "hold-use-hit", true, false);
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH, timeoutTicks = 100)
    public static void useGivesHimTheStandWhileHerStandsFight(GameTestHelper helper) {
        gives(helper, "hold-use-fight", true, true);
    }

    // a disc put into her open page: she stays as she is until the page closes, then takes it up, once
    private static void takesUp(GameTestHelper helper, String name, boolean job, boolean attacked) {
        Scene scene = new Scene(helper, name, job);
        if (attacked) {
            scene.attack();
        }
        MihBackpackMenu page = scene.pageWithADisc(41);
        int[] whileOpen = {-1};
        helper.startSequence().thenIdle(PAGE_OPEN_TICKS).thenExecute(() -> {
            whileOpen[0] = scene.appearances;
            page.removed(scene.owner);
            // her body stays where the test is; her Stand goal goes on
            scene.maid.guiOpening = true;
        });
        checkFrom(helper, EVERY_TRY, () -> {
            helper.assertTrue(whileOpen[0] == 0, "With the page open her Stand came out " + whileOpen[0] + " times");
            StandPower slot = StandSlots.power(scene.maid, 1);
            helper.assertTrue(scene.appearances == 1 && slot != null && slot.getStandInstance()
                            .map(StandInstance::getStandId).filter(STAR_PLATINUM::equals).isPresent(),
                    "Her Whitesnake came out " + scene.appearances + " times, and she holds "
                            + (slot != null ? slot.getStandInstance().map(StandInstance::getStandId) : "no slot"));
            scene.assertPutAwayAndDenied();
        }, scene::close);
    }

    // Use on her open page, by the row's button
    private static void gives(GameTestHelper helper, String name, boolean attacked, boolean fight) {
        Scene scene = new Scene(helper, name, true);
        MihBackpackMenu page = scene.pageWithADisc(42);
        if (attacked) {
            scene.attack();
        }
        if (fight) {
            helper.assertTrue(MihOperations.toggleFight(scene.owner, scene.maid), "Fixture: no fight switch");
        }
        // her Stands' fight is under way when he presses Use
        helper.startSequence().thenIdle(PAGE_OPEN_TICKS)
                .thenExecute(() -> page.clickMenuButton(scene.owner, MihBackpackMenu.SWAP));
        checkFrom(helper, PAGE_OPEN_TICKS + AFTER_SHOW, () -> {
            helper.assertTrue(STAR_PLATINUM.equals(MihMaids.standIdOf(scene.owner)) && DiscBackpack.size(scene.maid) == 0,
                    "Use gave him " + MihMaids.standIdOf(scene.owner) + " and left " + DiscBackpack.size(scene.maid)
                            + " discs, saying " + scene.owner.actionBar);
            if (!fight) {
                helper.assertTrue(scene.appearances == 1, "Her Whitesnake came out " + scene.appearances + " times");
                scene.assertPutAwayAndDenied();
            }
        }, () -> {
            page.removed(scene.owner);
            scene.close();
        });
    }

    private static final class Scene {
        final GameTestHelper helper;
        final Recorder owner;
        final EntityMaid maid;
        final StandPower power;
        private Mob attacker;
        // how many times a Stand of hers was called out
        int appearances;
        private final Consumer<EntityJoinLevelEvent> onJoin = this::count;

        Scene(GameTestHelper helper, String name, boolean job) {
            this.helper = helper;
            owner = recorder(helper, name, OWNER_AT);
            maid = maid(helper, owner, MAID_AT, false);
            power = give(maid, WHITESNAKE);
            if (job) {
                maid.setTask(MihTask.INSTANCE);
            }
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, EntityJoinLevelEvent.class, onJoin);
        }

        private void count(EntityJoinLevelEvent event) {
            if (event.getEntity() instanceof StandEntity stand && !event.getLevel().isClientSide()
                    && stand.getUser() == maid) {
                appearances++;
            }
        }

        /** Her disc page, open, with one disc he moved into it from his inventory (Shift + click). */
        MihBackpackMenu pageWithADisc(int menuId) {
            ItemStack disc = StandDiscItem.withStand(new StandInstance(stand(STAR_PLATINUM)));
            owner.getInventory().setItem(9, disc);
            MihBackpackMenu page = new MihBackpackMenu(menuId, owner.getInventory(), maid.getId());
            for (Slot slot : page.slots) {
                if (slot.container == owner.getInventory() && slot.getItem() == disc) {
                    page.quickMoveStack(owner, slot.index);
                    break;
                }
            }
            helper.assertTrue(DiscBackpack.size(maid) == 1, "Fixture: the disc did not go into her backpack");
            return page;
        }

        void attack() {
            attacker = helper.spawn(EntityType.HUSK, MAID_AT.add(3, 0, 0));
            attacker.setNoAi(true);
            attacker.setNoGravity(true);
            helper.assertTrue(maid.hurt(helper.getLevel().damageSources().mobAttack(attacker), 1),
                    "Fixture: the attacker's blow did not land");
        }

        void assertPutAwayAndDenied() {
            helper.assertTrue(!power.isSummoned() && MobStandAI.use(maid) == MobStandAI.Use.DENY,
                    "After the show her Stand stayed out, or her fight switch no longer keeps it in");
        }

        void close() {
            NeoForge.EVENT_BUS.unregister(onJoin);
            StandSlots.unsummonAll(maid);
            maid.discard();
            if (attacker != null) {
                attacker.discard();
            }
            disconnect(owner);
        }
    }
}
