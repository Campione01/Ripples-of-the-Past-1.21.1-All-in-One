package rotp.addons.maidinheaven.compat.mwp;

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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import com.cheaptrick.addon.api.CheapTricks;
import com.cheaptrick.addon.logic.CheapTrickManager;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.backpack.DiscBackpack;
import rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.Recorder;
import rotp.addons.maidinheaven.ops.MihDiscStands;
import rotp.addons.maidinheaven.ops.MihTrickHelp;
import rotp.addons.whitesnake.api.WhitesnakeDiscShows;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.stand.AppearedStands;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.api.stand.StandSlots;
import rotp.core.core.JojoMod;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * She rids her owner or herself of Cheap Trick by herself, with her own AI running and her fight switch off as at first.
 * There is one Cheap Trick on a server: every scene is a batch of its own.
 */
@GameTestHolder(MaidInHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MihTrickHelpGameTests {
    private static final String MOD = MaidInHeavenAddon.MOD_ID;
    private static final ResourceLocation CHEAP_TRICK =
            ResourceLocation.fromNamespaceAndPath("cheaptrickaddon", "cheap_trick");
    private static final ResourceLocation CRAZY_DIAMOND =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "crazy_diamond");
    private static final ResourceLocation REQUIEM = ResourceLocation.fromNamespaceAndPath("geraddon", "ger_stand");
    private static final ResourceLocation OVER_HEAVEN =
            ResourceLocation.fromNamespaceAndPath("rotp_twoh", "the_world_over_heaven");
    // she looks, her Stand acts, goes back into her, and nothing more happens
    private static final int DONE = MihTrickHelp.LOOK_TICKS + WhitesnakeDiscShows.DEFAULT_WINDUP_TICKS + 55;
    private static final Logger CORE_LOG = (Logger) LogManager.getLogger(JojoMod.class);
    private static final double TURNED = 20.0D;
    private static final int TIMEOUT = DONE + 40;

    private MihTrickHelpGameTests() {}

    @GameTest(template = "empty", templateNamespace = MOD, batch = "mih_trick_owner", timeoutTicks = TIMEOUT)
    public static void herWhitesnakeTakesItOffHerOwnerAndGivesThemTheDisc(GameTestHelper helper) {
        Scene scene = new Scene(helper, "mih-trick", WHITESNAKE);
        give(scene.owner, STAR_PLATINUM);
        // what Crazy Diamond sends home comes back: Whitesnake goes first
        scene.alsoHolds(CRAZY_DIAMOND);
        scene.on(scene.owner);
        checkFrom(helper, DONE, () -> {
            scene.assertFreed(scene.owner);
            helper.assertTrue(StandPower.get(scene.owner).getPowerType() == stand(STAR_PLATINUM),
                    "Her owner lost their own Stand");
            helper.assertTrue(scene.discsOf(scene.owner.getInventory()) == 1 && DiscBackpack.size(scene.maid) == 0,
                    "The disc is not her owner's: " + scene.discsOf(scene.owner.getInventory()) + " in the inventory, "
                            + DiscBackpack.size(scene.maid) + " in her backpack");
            helper.assertTrue(!CheapTrickExists.in(scene.server), "It is somewhere else besides the disc");
        }, scene::close);
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = "mih_trick_no_room", timeoutTicks = TIMEOUT)
    public static void withoutRoomTheDiscGoesIntoHerBackpackAndStaysThere(GameTestHelper helper) {
        Scene scene = new Scene(helper, "mih-trick-full", WHITESNAKE);
        Inventory inventory = scene.owner.getInventory();
        for (int slot = 0; slot < inventory.items.size(); slot++) {
            inventory.items.set(slot, new ItemStack(Items.DIRT, 64));
        }
        scene.on(scene.owner);
        checkFrom(helper, DONE, () -> {
            scene.assertFreed(scene.owner);
            helper.assertTrue(DiscBackpack.size(scene.maid) == 1 && CHEAP_TRICK.equals(DiscBackpack
                            .standOf(DiscBackpack.get(scene.maid, 0).orElseThrow().disc()).getStandId()),
                    "The disc is not in her backpack: " + DiscBackpack.size(scene.maid));
            helper.assertTrue(MihDiscStands.frontStands(scene.maid).isEmpty(), "She means to take it up herself");
        }, scene::close);
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = "mih_trick_herself", timeoutTicks = TIMEOUT)
    public static void sheRidsHerselfOfIt(GameTestHelper helper) {
        Scene scene = new Scene(helper, "mih-trick-self", WHITESNAKE);
        scene.on(scene.maid);
        checkFrom(helper, DONE, () -> {
            scene.assertFreed(scene.maid);
            helper.assertTrue(StandPower.get(scene.maid).getPowerType() == stand(WHITESNAKE), "She lost her own Stand");
            helper.assertTrue(scene.discsOf(scene.owner.getInventory()) == 1, "Her owner beside her did not get the disc");
        }, scene::close);
    }

    /** Her Stand comes after it, by the operator's command; with "true" behind it that takes Cheap Trick off her itself. */
    @GameTest(template = "empty", templateNamespace = MOD, batch = "mih_trick_late", timeoutTicks = TIMEOUT)
    public static void aStandSheGetsWhileItIsOnHerRidsHerOfIt(GameTestHelper helper) {
        Scene scene = new Scene(helper, "mih-trick-late", null);
        scene.on(scene.maid);
        scene.server.getCommands().performPrefixedCommand(scene.server.createCommandSourceStack(),
                "jojo_ripples stand give " + scene.maid.getStringUUID() + " " + WHITESNAKE);
        helper.assertTrue(StandPower.get(scene.maid).getPowerType() == stand(WHITESNAKE)
                && CheapTricks.isCarriedBy(scene.maid), "Fixture: she did not get Whitesnake, or it left her with the gift");
        checkFrom(helper, DONE, () -> {
            scene.assertFreed(scene.maid);
            helper.assertTrue(scene.discsOf(scene.owner.getInventory()) == 1, "Her owner beside her did not get the disc");
        }, scene::close);
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = "mih_trick_diamond", timeoutTicks = TIMEOUT)
    public static void herCrazyDiamondSendsItHomeOffHerOwner(GameTestHelper helper) {
        frees(helper, "mih-trick-diamond", CRAZY_DIAMOND, false, true);
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = "mih_trick_diamond_self", timeoutTicks = TIMEOUT)
    public static void herCrazyDiamondSendsItHomeOffHerself(GameTestHelper helper) {
        frees(helper, "mih-trick-diamond-self", CRAZY_DIAMOND, true, true);
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = "mih_trick_requiem", timeoutTicks = TIMEOUT)
    public static void herRequiemEndsItOnHerOwner(GameTestHelper helper) {
        frees(helper, "mih-trick-requiem", REQUIEM, false, false);
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = "mih_trick_heaven", timeoutTicks = TIMEOUT)
    public static void herWorldOverHeavenEndsItOnHerOwner(GameTestHelper helper) {
        frees(helper, "mih-trick-heaven", OVER_HEAVEN, false, false);
    }

    private static void frees(GameTestHelper helper, String name, ResourceLocation hers, boolean herself, boolean goesOn) {
        Scene scene = new Scene(helper, name, hers);
        LivingEntity host = herself ? scene.maid : scene.owner;
        scene.on(host);
        // sent home it comes back after five seconds: looked at before
        checkFrom(helper, DONE, () -> {
            scene.assertFreed(host);
            helper.assertTrue(CheapTrickExists.in(scene.server) == goesOn && scene.discsOf(scene.owner.getInventory()) == 0
                            && DiscBackpack.size(scene.maid) == 0,
                    "It is " + (goesOn ? "gone from the world" : "still in the world") + ", or somebody has its disc");
            helper.assertTrue(AppearedStands.isNeverAgain(scene.server, CHEAP_TRICK) == hers.equals(OVER_HEAVEN),
                    "Only The World Over Heaven erases it for good");
        }, scene::close);
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = "mih_trick_witness", timeoutTicks = 40)
    public static void aMaidWhoCanHelpBetraysNoOwnerByHerLook(GameTestHelper helper) {
        Scene scene = new Scene(helper, "mih-trick-look", WHITESNAKE);
        Recorder stranger = recorder(helper, "mih-trick-stranger", OWNER_AT.add(1, 0, 0));
        try {
            helper.assertTrue(!CheapTricks.isWitness(scene.maid, scene.owner), "What she sees of her owner's back betrays them");
            helper.assertTrue(CheapTricks.isWitness(scene.maid, stranger) && CheapTricks.isWitness(stranger, scene.owner),
                    "Others' backs or others' looks no longer count");
            StandPowerTransitions.clear(scene.power, new TransitionContext(MaidInHeavenAddon.id("test_setup"), null));
            helper.assertTrue(CheapTricks.isWitness(scene.maid, scene.owner), "A maid who cannot help counts for nothing too");
            helper.succeed();
        }
        finally {
            disconnect(stranger);
            scene.close();
        }
    }

    /** Whether Cheap Trick is in the world, on a back or loose. */
    private static final class CheapTrickExists {
        static boolean in(MinecraftServer server) {
            return com.cheaptrick.addon.data.CheapTrickData.get(server).exists();
        }
    }

    private static final class Scene {
        final GameTestHelper helper;
        final MinecraftServer server;
        final Recorder owner;
        final EntityMaid maid;
        final StandPower power;
        private int appearances;
        // the least angle to her owner while a Stand of hers was out
        private double herAngle = 180.0D;
        private double standsAngle = 180.0D;
        private final Consumer<EntityJoinLevelEvent> onJoin = this::count;
        // what the core says of a move asked of a Stand that has none such
        private final List<String> strayQuestions = new ArrayList<>();
        private final AbstractAppender log = new AbstractAppender("mih-trick", null, null, true, Property.EMPTY_ARRAY) {
            @Override
            public void append(LogEvent event) {
                String message = event.getMessage().getFormattedMessage();
                if (event.getLevel() == Level.WARN && message.contains(WhitesnakeDiscShows.ABILITY)) {
                    strayQuestions.add(message);
                }
            }
        };

        Scene(GameTestHelper helper, String name, @Nullable ResourceLocation hers) {
            this.helper = helper;
            server = helper.getLevel().getServer();
            owner = recorder(helper, name, OWNER_AT);
            maid = maid(helper, owner, MAID_AT, false);
            // her body stays where the test is; her Stand goal goes on
            maid.guiOpening = true;
            // she looks away from her owner at first
            maid.setYRot(180.0F);
            maid.setYHeadRot(180.0F);
            maid.setYBodyRot(180.0F);
            helper.onEachTick(() -> StandSlots.powers(maid).stream().map(StandPower::getSummonedStandEntity)
                    .filter(Objects::nonNull).forEach(stand -> {
                        herAngle = Math.min(herAngle, angle(maid));
                        standsAngle = Math.min(standsAngle, angle(stand));
                    }));
            power = hers != null ? give(maid, hers) : StandPower.get(maid);
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, EntityJoinLevelEvent.class, onJoin);
            log.start();
            CORE_LOG.addAppender(log);
        }

        private double angle(LivingEntity from) {
            Vec3 to = owner.getEyePosition().subtract(from.getEyePosition()).multiply(1.0D, 0.0D, 1.0D).normalize();
            Vec3 look = from.getViewVector(1.0F).multiply(1.0D, 0.0D, 1.0D).normalize();
            return Math.toDegrees(Math.acos(Math.clamp(look.dot(to), -1.0D, 1.0D)));
        }

        void alsoHolds(ResourceLocation id) {
            helper.assertTrue(StandSlots.enable(maid, MihDiscStands.SLOTS_OWNER, 2) && StandPowerTransitions.insert(
                    StandSlots.power(maid, 1), new StandInstance(stand(id)),
                    new TransitionContext(MaidInHeavenAddon.id("test_setup"), null)).applied(), "Fixture: no slot for " + id);
        }

        void on(LivingEntity host) {
            CheapTrickManager.assign(server, host);
            helper.assertTrue(CheapTricks.host(server) == host, "Fixture: Cheap Trick is on " + CheapTricks.host(server));
        }

        int discsOf(Inventory inventory) {
            int discs = 0;
            for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
                StandInstance on = StandDiscItem.getStandInstance(inventory.getItem(slot));
                discs += on != null && CHEAP_TRICK.equals(on.getStandId()) ? 1 : 0;
            }
            return discs;
        }

        void assertFreed(LivingEntity host) {
            helper.assertTrue(!CheapTricks.isCarriedBy(host), "It is still on that back; her Stands came out "
                    + appearances + " times");
            helper.assertTrue(host.isAlive() && host.getHealth() == host.getMaxHealth(),
                    "Being rid of it cost the host health: " + host.getHealth());
            helper.assertTrue(appearances == 1 && StandSlots.powers(maid).stream().noneMatch(StandPower::isSummoned)
                            && MobStandAI.use(maid) == MobStandAI.Use.DENY,
                    "Her Stand came out " + appearances + " times, or stayed out");
            helper.assertTrue(host == maid || herAngle < TURNED && standsAngle < TURNED,
                    "They did not turn to her owner: she stayed " + herAngle + " degrees off, her Stand " + standsAngle);
            helper.assertTrue(strayQuestions.isEmpty(), "Another Stand was asked for Whitesnake's move: " + strayQuestions);
        }

        private void count(EntityJoinLevelEvent event) {
            if (event.getEntity() instanceof StandEntity stand && !event.getLevel().isClientSide()
                    && stand.getUser() == maid) {
                appearances++;
            }
        }

        void close() {
            NeoForge.EVENT_BUS.unregister(onJoin);
            CORE_LOG.removeAppender(log);
            log.stop();
            CheapTrickManager.assign(server, null);
            AppearedStands.takeOff(server, CHEAP_TRICK);
            StandSlots.unsummonAll(maid);
            maid.discard();
            disconnect(owner);
        }
    }
}
