package rotp.addons.maidinheaven.compat.tlm.gametest;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import com.github.tartaricacid.touhoulittlemaid.api.event.MaidTombstoneEvent;
import com.github.tartaricacid.touhoulittlemaid.entity.item.EntityTombstone;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.task.TaskManager;
import com.github.tartaricacid.touhoulittlemaid.item.ItemFilm;
import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import rotp.addons.d4c.D4CAddon;
import rotp.addons.d4c.D4CSaintCorpse;
import rotp.addons.d4c.network.OpenCompanionCorpsePayload;
import rotp.addons.maidinheaven.ops.MihVessel;
import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.backpack.DiscBackpack;
import rotp.addons.maidinheaven.compat.tlm.MihAwakening;
import rotp.addons.maidinheaven.compat.tlm.MihBackpackMenu;
import rotp.addons.maidinheaven.compat.tlm.MihJobGuard;
import rotp.addons.maidinheaven.compat.tlm.MihPanelMenu;
import rotp.addons.maidinheaven.compat.tlm.MihTask;
import rotp.addons.maidinheaven.config.MihConfig;
import rotp.addons.maidinheaven.monologue.MihMonologue;
import rotp.addons.maidinheaven.network.MihMonologuePayload;
import rotp.addons.maidinheaven.ops.MihDiscStands;
import rotp.addons.maidinheaven.ops.MihMaids;
import rotp.addons.maidinheaven.ops.MihOperations;
import rotp.addons.whitesnake.WhitesnakeAddon;
import rotp.addons.whitesnake.disc.StandDiscAuthorityData;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.stand.StandAwakeningRolls;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.api.stand.StandSlots;
import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModItems;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.powersystem.standpower.type.StandTypePersistentData;
import rotp.core.subsystems.ServerDuplicateCounter;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ServerboundContainerButtonClickPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/**
 * RotP Maid in Heaven with real Touhou Little Maid maids and mock players (recording connections): the job, the panel
 * and backpack menus, extract and swap through her Whitesnake's show, the disc gift, death, film and photo, the
 * monologue's audience, and Revision 3's awakening rule. Run with Touhou Little Maid and Whitesnake on the test server.
 */
@GameTestHolder(MaidInHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MihGameTests {
    private static final String TEMPLATES = MaidInHeavenAddon.MOD_ID;
    private static final ResourceLocation MAID = ResourceLocation.fromNamespaceAndPath("touhou_little_maid", "maid");
    private static final ResourceLocation FILM = ResourceLocation.fromNamespaceAndPath("touhou_little_maid", "film");
    public static final ResourceLocation WHITESNAKE =
            ResourceLocation.fromNamespaceAndPath("rotp_whitesnake", "whitesnake");
    public static final ResourceLocation STAR_PLATINUM =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "star_platinum");
    public static final ResourceLocation MAGICIANS_RED =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "magicians_red");
    public static final ResourceLocation THE_WORLD =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "the_world");
    public static final Vec3 MAID_AT = new Vec3(0.5D, 2.0D, 0.5D);
    public static final Vec3 OWNER_AT = new Vec3(0.5D, 2.0D, 2.5D);
    // the show's windup (30), its perform, then MiH's put-away 10 ticks later
    public static final int AFTER_SHOW = 50;
    private static final AtomicBoolean CANCEL_TOMBSTONE = new AtomicBoolean();
    private static boolean tombstoneListener;

    private MihGameTests() {}

    // ---- the job ----

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 40)
    public static void theJobNeedsAWhitesnakeFamilyStand(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-job-owner", OWNER_AT);
        try {
            EntityMaid maid = maid(helper, owner, MAID_AT, true);
            helper.assertTrue(TaskManager.findTask(MihTask.UID).isPresent(), "The job was not added to Touhou Little Maid");
            helper.assertTrue(!MihTask.INSTANCE.isEnable(maid) && !MihTask.INSTANCE.isHidden(maid),
                    "A Stand-less maid was not shown the job, off, or was allowed it");
            give(maid, STAR_PLATINUM);
            helper.assertTrue(!MihTask.INSTANCE.isEnable(maid) && !MihTask.INSTANCE.isHidden(maid),
                    "A Star Platinum maid was allowed the job, or the job is hidden from her");
            List<? extends String> before = MihConfig.JOB_STANDS.get();
            try {
                MihConfig.JOB_STANDS.set(List.of(WHITESNAKE.toString(), STAR_PLATINUM.toString()));
                helper.assertTrue(MihTask.INSTANCE.isEnable(maid), "A configured job Stand did not unlock the job");
            }
            finally {
                MihConfig.JOB_STANDS.set(before);
            }
            clearStand(maid);
            give(maid, WHITESNAKE);
            helper.assertTrue(MihTask.INSTANCE.isEnable(maid) && !MihTask.INSTANCE.isHidden(maid),
                    "A Whitesnake maid was not offered the job");
            helper.succeed();
        }
        finally {
            disconnect(owner);
        }
    }

    // the guard looks every PERIOD ticks of her brain: the timeout leaves it one look and a little more
    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = "mih_job_guard",
            timeoutTicks = MihJobGuard.PERIOD + 30)
    public static void theJobGoesBackToIdleWhenHerStandLeaves(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-guard-owner", OWNER_AT);
        helper.getLevel().setDayTime(6000L);
        EntityMaid maid = maid(helper, owner, MAID_AT, false);
        give(maid, WHITESNAKE);
        maid.setTask(MihTask.INSTANCE);
        clearStand(maid);
        checkFrom(helper, 1, () -> helper.assertTrue(!MihTask.isMihJob(maid),
                "A maid without Whitesnake kept the job"), () -> disconnect(owner));
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 40)
    public static void theFightSwitchSurvivesJobChanges(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-fight-owner", OWNER_AT);
        try {
            EntityMaid maid = maid(helper, owner, MAID_AT, true);
            give(maid, WHITESNAKE);
            maid.setTask(MihTask.INSTANCE);
            MihOperations.toggleFight(owner, maid);
            maid.setTask(TaskManager.getIdleTask());
            maid.setTask(MihTask.INSTANCE);
            helper.assertTrue(DiscBackpack.fight(maid), "The fight switch did not survive a job change");
            MihOperations.toggleFight(owner, maid);
            helper.assertTrue(!DiscBackpack.fight(maid), "The fight switch did not turn off");
            helper.succeed();
        }
        finally {
            disconnect(owner);
        }
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = "mih_missing_mwp", timeoutTicks = 40)
    public static void theFightSwitchDoesNotWriteWithoutStandBearingCreatures(GameTestHelper helper)
            throws ReflectiveOperationException {
        Recorder owner = recorder(helper, "mih-no-mwp", OWNER_AT);
        ModList mods = ModList.get();
        Field indexedMods = ModList.class.getDeclaredField("indexedMods");
        indexedMods.setAccessible(true);
        Map<?, ?> loaded = (Map<?, ?>) indexedMods.get(mods);
        Map<?, ?> withoutMwp = new HashMap<>(loaded);
        withoutMwp.remove(MaidInHeavenAddon.MWP_ID);
        try {
            EntityMaid maid = maid(helper, owner, MAID_AT, true);
            give(maid, WHITESNAKE);
            maid.setTask(MihTask.INSTANCE);
            MihPanelMenu panel = new MihPanelMenu(7, owner.getInventory(), maid.getId());
            indexedMods.set(mods, withoutMwp);
            helper.assertFalse(panel.mwpPresent(), "The fixture did not hide Stand-bearing Creatures");
            panel.clickMenuButton(owner, MihPanelMenu.TOGGLE_FIGHT);
            helper.assertFalse(DiscBackpack.fight(maid), "The panel wrote Fight without Stand-bearing Creatures");
            helper.assertFalse(MihOperations.toggleFight(owner, maid) || DiscBackpack.fight(maid),
                    "The authoritative operation wrote Fight without Stand-bearing Creatures");
            helper.succeed();
        }
        finally {
            indexedMods.set(mods, loaded);
            disconnect(owner);
        }
    }

    // ---- extract and swap ----

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 200)
    public static void extractPutsHisStandOnADiscInHerBackpackAndKeepsHisGrowth(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-extract-owner", OWNER_AT);
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        give(maid, WHITESNAKE);
        StandPower power = give(owner, STAR_PLATINUM);
        ((StandTypePersistentData) power.getCurTypeData()).setExp(37.0F, power);
        helper.assertTrue(MihOperations.extract(owner, maid), "The extraction did not start: " + owner.actionBar);
        helper.assertTrue(MihMaids.hasStand(owner) && DiscBackpack.size(maid) == 0,
                "The Stand moved before her Whitesnake's perform");
        helper.assertTrue(StandPower.get(maid).isSummoned(), "Her Whitesnake did not come out for the show");
        checkFrom(helper, AFTER_SHOW, () -> {
            helper.assertTrue(!MihMaids.hasStand(owner), "The owner kept his Stand: " + owner.actionBar);
            helper.assertTrue(DiscBackpack.size(maid) == 1, "Her backpack holds " + DiscBackpack.size(maid));
            ItemStack disc = DiscBackpack.get(maid, 0).orElseThrow().disc();
            helper.assertTrue(STAR_PLATINUM.equals(DiscBackpack.standOf(disc).getStandId())
                            && StandDiscItem.isPutOut(disc),
                    "The disc is not his Star Platinum marked put out");
            StandType starPlatinum = stand(STAR_PLATINUM);
            int exp = ((StandTypePersistentData) power.getPowerTypeData(starPlatinum)).getExp();
            helper.assertTrue(exp == 37, "His Star Platinum growth was not kept: " + exp);
            helper.assertTrue(owner.monologues(maid) == 1,
                    "The monologue was not sent once to the owner: " + owner.monologues(maid));
            // the Stand MiH summoned for the show retracts to her and goes
            helper.assertTrue(!StandPower.get(maid).isSummoned(), "Her Whitesnake MiH summoned stayed out");
        }, () -> disconnect(owner));
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 160)
    public static void swapWorksOnlyWhenHeHasNoStand(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-swap-owner", OWNER_AT);
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        give(maid, WHITESNAKE);
        maid.setTask(MihTask.INSTANCE);
        give(owner, STAR_PLATINUM);
        // somebody else's Stand: whoever takes the disc in has it, and the disc's record ends
        ItemStack taken = takenByWhitesnake(owner, MAGICIANS_RED);
        UUID record = StandDiscItem.discId(taken.get(DataComponents.CUSTOM_DATA).copyTag());
        DiscBackpack.add(maid, taken, null);
        helper.assertTrue(!MihOperations.swapIn(owner, maid, 0)
                        && owner.actionBar.contains(MaidInHeavenAddon.MOD_ID + ".refuse.extract_first"),
                "A swap went ahead while he had a Stand: " + owner.actionBar);
        clearStand(owner);
        MihOperations.clearClickGuard(maid);
        helper.assertTrue(MihOperations.swapIn(owner, maid, 0), "The swap did not start: " + owner.actionBar);
        checkFrom(helper, AFTER_SHOW, () -> {
            helper.assertTrue(MAGICIANS_RED.equals(MihMaids.standIdOf(owner)),
                    "He did not get Magician's Red: " + MihMaids.standIdOf(owner) + " " + owner.actionBar);
            helper.assertTrue(DiscBackpack.size(maid) == 0, "The disc stayed in her backpack");
            helper.assertTrue(!holders(helper).takeFromDisc(record, MAGICIANS_RED),
                    "The Stand is still recorded as on a disc after the swap");
            helper.assertTrue(owner.monologues(maid) == 0, "A swap sent the monologue");
        }, () -> disconnect(owner));
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 200)
    public static void extractThenSwapBackGivesHisOwnGrowthBack(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-round-owner", OWNER_AT);
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        give(maid, WHITESNAKE);
        maid.setTask(MihTask.INSTANCE);
        StandPower power = give(owner, STAR_PLATINUM);
        ((StandTypePersistentData) power.getCurTypeData()).setExp(37.0F, power);
        helper.assertTrue(MihOperations.extract(owner, maid), "The extraction did not start");
        boolean[] swapStarted = {false};
        // the swap is a button of her disc page, whose opening puts down the disc Stand she took up meanwhile
        MihBackpackMenu[] page = {null};
        helper.startSequence().thenIdle(AFTER_SHOW).thenExecute(() -> {
            page[0] = new MihBackpackMenu(10, owner.getInventory(), maid.getId());
            MihOperations.clearClickGuard(maid);
            swapStarted[0] = MihOperations.swapIn(owner, maid, 0);
        });
        checkFrom(helper, AFTER_SHOW * 2, () -> {
            helper.assertTrue(swapStarted[0], "The swap back did not start: " + owner.actionBar);
            helper.assertTrue(STAR_PLATINUM.equals(MihMaids.standIdOf(owner)), "He did not get Star Platinum back");
            int exp = ((StandTypePersistentData) StandPower.get(owner).getCurTypeData()).getExp();
            helper.assertTrue(exp == 37, "His growth came back as " + exp);
            helper.assertTrue(DiscBackpack.size(maid) == 0, "A disc is left in her backpack");
        }, () -> {
            if (page[0] != null) {
                page[0].removed(owner);
            }
            disconnect(owner);
        });
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 40)
    public static void usingAStoredDiscRequiresTheJobAndItsStand(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-use-gate", OWNER_AT);
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        give(maid, MAGICIANS_RED);
        DiscBackpack.add(maid, StandDiscItem.withStand(new StandInstance(stand(STAR_PLATINUM))), null);
        MihBackpackMenu page = new MihBackpackMenu(7, owner.getInventory(), maid.getId());
        try {
            page.clickMenuButton(owner, MihBackpackMenu.SWAP);
            helper.assertTrue(!MihMaids.hasStand(owner) && DiscBackpack.size(maid) == 1,
                    "Use bypassed the job Stand requirement through the backpack");
            helper.assertTrue(menuMessage(page, "useRefusal").equals(TEMPLATES + ".refuse.not_whitesnake"),
                    "The backpack did not explain the incompatible Stand");
            clearStand(maid);
            helper.assertTrue(menuMessage(page, "useRefusal").equals(TEMPLATES + ".refuse.maid_no_stand"),
                    "The backpack did not explain the missing Stand");
            give(maid, WHITESNAKE);
            MihOperations.clearClickGuard(maid);
            helper.assertFalse(MihOperations.swapIn(owner, maid, 0), "Use began with the maid on the idle job");
            helper.assertTrue(menuMessage(page, "useRefusal").equals(TEMPLATES + ".refuse.not_job"),
                    "The backpack did not explain the inactive job");
            MihOperations.clearClickGuard(maid);
            helper.assertTrue(MihOperations.takeOut(owner, maid, 0) && countDiscs(owner, STAR_PLATINUM) == 1,
                    "The job requirement blocked disc storage");
            helper.succeed();
        }
        finally {
            page.removed(owner);
            disconnect(owner);
        }
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 100)
    public static void usingAStoredDiscRechecksTheJobAtPerform(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-use-race", OWNER_AT);
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        give(maid, WHITESNAKE);
        maid.setTask(MihTask.INSTANCE);
        DiscBackpack.add(maid, StandDiscItem.withStand(new StandInstance(stand(STAR_PLATINUM))), null);
        helper.assertTrue(MihOperations.swapIn(owner, maid, 0) && MihOperations.isBusy(maid),
                "The eligible Use show did not start");
        maid.setTask(TaskManager.getIdleTask());
        checkFrom(helper, AFTER_SHOW, () -> {
            helper.assertTrue(!MihMaids.hasStand(owner) && DiscBackpack.size(maid) == 1,
                    "Use moved the disc after the maid left the job");
            helper.assertTrue(owner.actionBar.contains(TEMPLATES + ".refuse.not_job"),
                    "Use did not report that the job changed");
        }, () -> disconnect(owner));
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 100)
    public static void anotherPlayerChangesNothing(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-stranger-owner", OWNER_AT);
        Recorder stranger = recorder(helper, "mih-stranger", new Vec3(1.5D, 2.0D, 2.5D));
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        give(maid, WHITESNAKE);
        give(stranger, STAR_PLATINUM);
        DiscBackpack.add(maid, StandDiscItem.withStand(new StandInstance(stand(MAGICIANS_RED))), null);
        helper.assertTrue(!MihOperations.extract(stranger, maid) && !MihOperations.takeOut(stranger, maid, 0)
                        && !MihOperations.toggleFight(stranger, maid)
                        && !MihOperations.deposit(stranger, maid, StandDiscItem.withStand(
                                new StandInstance(stand(STAR_PLATINUM)))),
                "A stranger's action went through");
        // a show the stranger started would have moved his Stand by now
        checkFrom(helper, AFTER_SHOW, () -> helper.assertTrue(STAR_PLATINUM.equals(MihMaids.standIdOf(stranger))
                        && DiscBackpack.size(maid) == 1 && !DiscBackpack.fight(maid)
                        && !StandPower.get(maid).isSummoned(),
                "A stranger changed something"), () -> {
                    disconnect(stranger);
                    disconnect(owner);
                });
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 120)
    public static void returnGivesHerStandToTheOwnerAsADisc(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-return-owner", OWNER_AT);
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        give(maid, WHITESNAKE);
        // a disc Stand of hers, as she holds one after a take-up
        DiscBackpack.add(maid, StandDiscItem.withStand(new StandInstance(stand(STAR_PLATINUM))), null);
        helper.assertTrue(StandSlots.enable(maid, MihDiscStands.SLOTS_OWNER, 2)
                        && StandPowerTransitions.insert(StandSlots.power(maid, 1), new StandInstance(stand(STAR_PLATINUM)),
                                new TransitionContext(MaidInHeavenAddon.id("test_setup"), null)).applied(),
                "Fixture: no disc Stand for her");
        helper.assertTrue(MihOperations.returnStand(owner, maid), "The return did not start: " + owner.actionBar);
        checkFrom(helper, AFTER_SHOW, () -> {
            helper.assertTrue(!MihMaids.hasStand(maid), "She kept her Stand");
            helper.assertTrue(countDiscs(owner, WHITESNAKE) == 1 && owner.getInventory().items.stream()
                    .anyMatch(stack -> StandDiscItem.isPutOut(stack) && DiscBackpack.isStandDisc(stack)
                            && WHITESNAKE.equals(DiscBackpack.standOf(stack).getStandId())),
                    "He did not get one recorded Whitesnake disc");
            owner.getInventory().items.stream().filter(StandDiscItem::isPutOut)
                    .forEach(stack -> StandDiscItem.takePutOut(owner, stack));
            helper.assertTrue(StandSlots.extraSlots(maid) == 0 && !StandSlots.holdsExtraStand(maid),
                    "Without Whitesnake she kept her disc Stand");
        }, () -> disconnect(owner));
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 100)
    public static void thePanelExtractsOnlyInTheJob(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-panel-owner", OWNER_AT);
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        give(maid, WHITESNAKE);
        give(owner, STAR_PLATINUM);
        MihPanelMenu idle = new MihPanelMenu(7, owner.getInventory(), maid.getId());
        idle.clickMenuButton(owner, MihPanelMenu.EXTRACT);
        helper.assertTrue(!StandPower.get(maid).isSummoned() && MihMaids.hasStand(owner),
                "The panel extracted outside the job");
        idle.removed(owner);
        maid.setTask(MihTask.INSTANCE);
        MihPanelMenu panel = new MihPanelMenu(8, owner.getInventory(), maid.getId());
        panel.clickMenuButton(owner, MihPanelMenu.TOGGLE_FIGHT);
        panel.clickMenuButton(owner, MihPanelMenu.EXTRACT);
        checkFrom(helper, AFTER_SHOW, () -> {
            panel.broadcastChanges();
            helper.assertTrue(!MihMaids.hasStand(owner) && DiscBackpack.size(maid) == 1,
                    "The panel did not extract in the job: " + owner.actionBar);
            helper.assertTrue(DiscBackpack.fight(maid), "The panel's fight switch did not turn on");
        }, () -> {
            panel.removed(owner);
            disconnect(owner);
        });
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 40)
    public static void aRefusedExtractionReportsInsideTheOpenPanel(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-panel-refused", OWNER_AT);
        try {
            EntityMaid maid = maid(helper, owner, MAID_AT, true);
            give(maid, WHITESNAKE);
            maid.setTask(MihTask.INSTANCE);
            MihPanelMenu panel = new MihPanelMenu(7, owner.getInventory(), maid.getId());
            owner.containerMenu = panel;
            owner.connection.handleContainerButtonClick(
                    new ServerboundContainerButtonClickPacket(panel.containerId, MihPanelMenu.EXTRACT));
            helper.assertTrue(owner.containerMenu == panel
                            && menuMessage(panel, "refusal").equals(TEMPLATES + ".refuse.no_stand")
                            && !owner.actionBar.contains(TEMPLATES + ".refuse.no_stand"),
                    "A refused extraction did not explain the missing Stand in the open panel");
            helper.succeed();
        }
        finally {
            owner.closeContainer();
            disconnect(owner);
        }
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 100)
    public static void anAcceptedExtractionClosesThePanelDuringTheShow(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-panel-show", OWNER_AT);
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        give(maid, WHITESNAKE);
        maid.setTask(MihTask.INSTANCE);
        give(owner, STAR_PLATINUM);
        MihPanelMenu panel = new MihPanelMenu(7, owner.getInventory(), maid.getId());
        owner.containerMenu = panel;
        owner.connection.handleContainerButtonClick(
                new ServerboundContainerButtonClickPacket(panel.containerId, MihPanelMenu.EXTRACT));
        helper.assertTrue(MihOperations.isBusy(maid), "The panel did not start a Whitesnake show");
        boolean[] closedDuringShow = {false};
        helper.startSequence().thenIdle(5).thenExecute(() -> closedDuringShow[0] = MihOperations.isBusy(maid)
                && owner.containerMenu == owner.inventoryMenu);
        checkFrom(helper, AFTER_SHOW, () -> {
            helper.assertTrue(closedDuringShow[0], "The panel obscured the accepted extraction animation");
            helper.assertTrue(!MihMaids.hasStand(owner) && DiscBackpack.size(maid) == 1,
                    "The extraction did not complete after the panel closed");
        }, () -> disconnect(owner));
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 40)
    public static void maidPanelOpensHerCorpseFigure(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-figure", OWNER_AT);
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        give(maid, WHITESNAKE);
        maid.setTask(MihTask.INSTANCE);
        MihPanelMenu panel = new MihPanelMenu(8, owner.getInventory(), maid.getId());
        owner.containerMenu = panel;
        owner.connection.handleContainerButtonClick(
                new ServerboundContainerButtonClickPacket(panel.containerId, 5));
        helper.startSequence().thenIdle(2).thenExecute(() -> {
            try {
                if (ModList.get().isLoaded("rotp_d4c")) {
                    helper.assertTrue(MihVessel.supportsCorpsePanel(type -> true)
                                    && !MihVessel.supportsCorpsePanel(OpenCompanionCorpsePayload.TYPE::equals),
                            "The button needs both the figure and the withdrawal channel");
                    helper.assertTrue(owner.containerMenu == owner.inventoryMenu && receivedFigure(owner, maid, 0),
                            "Her panel did not switch to her empty Saint's Corpse figure");
                }
                else {
                    helper.assertTrue(owner.containerMenu == panel && !panel.clickMenuButton(owner, 5),
                            "Her panel accepted a corpse request without D4C");
                }
            }
            finally {
                owner.closeContainer();
                maid.discard();
                disconnect(owner);
            }
        }).thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 40)
    public static void offhandCorpseWinsOverMaidArrow(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-offhand", OWNER_AT);
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        try {
            give(maid, WHITESNAKE);
            owner.setShiftKeyDown(true);
            ItemStack arrow = new ItemStack(ModItems.STAND_ARROW.get());
            owner.setItemInHand(InteractionHand.MAIN_HAND, arrow);
            if (ModList.get().isLoaded("rotp_d4c")) {
                var ears = D4CAddon.SAINT_CORPSE_EARS.get();
                owner.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ears));
                var click = new PlayerInteractEvent.EntityInteract(owner, InteractionHand.MAIN_HAND, maid);
                NeoForge.EVENT_BUS.post(click);
                helper.assertTrue(click.isCanceled() && click.getCancellationResult().consumesAction()
                                && owner.getOffhandItem().isEmpty() && D4CSaintCorpse.hasAbsorbed(maid, ears)
                                && owner.getMainHandItem() == arrow && arrow.getDamageValue() == 0
                                && !owner.actionBar.contains(TEMPLATES + ".arrow.already_awakened"),
                        "The maid's Arrow interaction took precedence over the offhand part");
                owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                var open = new PlayerInteractEvent.EntityInteract(owner, InteractionHand.MAIN_HAND, maid);
                NeoForge.EVENT_BUS.post(open);
                helper.assertTrue(D4CSaintCorpse.hasAbsorbed(maid, ears)
                                && !receivedFigure(owner, maid, D4CSaintCorpse.absorbedMask(maid)),
                        "Empty hands opened her figure or removed her part");
                rotp.addons.d4c.D4CCorpseSlots.requestPanel(owner, maid.getId());
                helper.assertTrue(receivedFigure(owner, maid, D4CSaintCorpse.absorbedMask(maid)),
                        "The panel key did not open the maid's figure");
                helper.assertTrue(rotp.addons.d4c.D4CCorpseSlots.extractCompanion(owner, maid.getUUID(),
                                D4CAddon.SAINT_CORPSE_EARS.getId()) && !D4CSaintCorpse.hasAbsorbed(maid, ears)
                                && owner.getInventory().countItem(ears) == 1, "Her part did not reach the owner");
            }
            else {
                NeoForge.EVENT_BUS.post(new PlayerInteractEvent.EntityInteract(owner, InteractionHand.MAIN_HAND, maid));
                helper.assertTrue(owner.actionBar.contains(TEMPLATES + ".arrow.already_awakened"),
                        "The Arrow interaction stopped working without D4C");
            }
        }
        finally {
            maid.discard();
            // D4C scans carried parts at logout. A random Stand would stay registered for later Arrow tests.
            owner.getInventory().clearContent();
            disconnect(owner);
        }
        if (ModList.get().isLoaded("rotp_d4c")) {
            helper.assertFalse(StandAwakeningRolls.hasRolled(owner, D4CAddon.id("saint_corpse_part")),
                    "The offhand fixture rolled a corpse Stand at logout");
        }
        helper.succeed();
    }

    private static boolean receivedFigure(Recorder owner, EntityMaid maid, int mask) {
        return owner.sent.stream().filter(packet -> packet instanceof ClientboundCustomPayloadPacket custom
                && custom.payload() instanceof OpenCompanionCorpsePayload figure && !figure.refresh()
                && figure.entityId() == maid.getId() && figure.petId().equals(maid.getUUID()) && figure.mask() == mask)
                .count() == 1;
    }

    /** Her panel and her disc page answer the owner within 4 blocks of her; a click sent from farther does nothing. */
    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 100)
    public static void herMenusRefuseAnOwnerBeyondFourBlocks(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-reach-owner", OWNER_AT);
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        give(maid, WHITESNAKE);
        give(owner, STAR_PLATINUM);
        maid.setTask(MihTask.INSTANCE);
        DiscBackpack.add(maid, StandDiscItem.withStand(new StandInstance(stand(MAGICIANS_RED))), null);
        MihPanelMenu panel = new MihPanelMenu(10, owner.getInventory(), maid.getId());
        MihBackpackMenu page = new MihBackpackMenu(11, owner.getInventory(), maid.getId());
        helper.assertTrue(panel.stillValid(owner) && page.stillValid(owner),
                "Fixture: her menus are not valid 2 blocks from her");
        owner.setPos(helper.absoluteVec(MAID_AT.add(0.0D, 0.0D, 3.9D)));
        helper.assertTrue(panel.stillValid(owner) && page.stillValid(owner), "Her menus closed 3.9 blocks from her");
        owner.setPos(helper.absoluteVec(MAID_AT.add(0.0D, 0.0D, 4.5D)));
        helper.assertTrue(!panel.stillValid(owner) && !page.stillValid(owner), "Her menus stayed open 4.5 blocks from her");
        owner.setPos(helper.absoluteVec(MAID_AT.add(0.0D, 0.0D, 7.2D)));
        owner.containerMenu = panel;
        owner.connection.handleContainerButtonClick(
                new ServerboundContainerButtonClickPacket(panel.containerId, MihPanelMenu.EXTRACT));
        MihOperations.clearClickGuard(maid);
        page.broadcastChanges();
        owner.containerMenu = page;
        owner.connection.handleContainerButtonClick(
                new ServerboundContainerButtonClickPacket(page.containerId, MihBackpackMenu.TAKE_OUT));
        checkFrom(helper, AFTER_SHOW, () -> {
            helper.assertTrue(STAR_PLATINUM.equals(MihMaids.standIdOf(owner)) && !StandPower.get(maid).isSummoned(),
                    "The panel extracted from 7.2 blocks: " + MihMaids.standIdOf(owner) + " " + owner.actionBar);
            helper.assertTrue(DiscBackpack.size(maid) == 1 && countDiscs(owner, MAGICIANS_RED) == 0,
                    "The disc page took a disc out from 7.2 blocks: backpack " + DiscBackpack.size(maid));
        }, () -> {
            owner.containerMenu = owner.inventoryMenu;
            page.removed(owner);
            panel.removed(owner);
            disconnect(owner);
        });
    }

    // ---- the backpack ----

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 40)
    public static void theBackpackTakesOnlyStandDiscsAndGivesThemBack(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-bag-owner", OWNER_AT);
        try {
            EntityMaid maid = maid(helper, owner, MAID_AT, true);
            MihBackpackMenu menu = new MihBackpackMenu(9, owner.getInventory(), maid.getId());
            owner.getInventory().setItem(0, new ItemStack(Items.DIAMOND));
            menu.quickMoveStack(owner, 27);
            helper.assertTrue(DiscBackpack.size(maid) == 0 && owner.getInventory().getItem(0).is(Items.DIAMOND),
                    "A diamond went into her backpack");
            helper.assertTrue(!MihOperations.deposit(owner, maid, new ItemStack(Items.DIAMOND))
                            && DiscBackpack.size(maid) == 0,
                    "The owner's deposit took a diamond");
            owner.getInventory().setItem(1, new ItemStack(BuiltInRegistries.ITEM.get(
                    ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_disc"))));
            menu.quickMoveStack(owner, 28);
            helper.assertTrue(DiscBackpack.size(maid) == 0, "A blank Stand disc went into her backpack");
            owner.getInventory().setItem(2, StandDiscItem.withStand(new StandInstance(stand(STAR_PLATINUM))));
            menu.quickMoveStack(owner, 29);
            helper.assertTrue(DiscBackpack.size(maid) == 1 && owner.getInventory().getItem(2).isEmpty(),
                    "A Star Platinum disc did not go into her backpack");
            menu.broadcastChanges();
            helper.assertTrue(STAR_PLATINUM.equals(DiscBackpack.standOf(menu.shown(0)).getStandId()),
                    "The page does not show the disc");
            menu.clickMenuButton(owner, MihBackpackMenu.TAKE_OUT);
            helper.assertTrue(DiscBackpack.size(maid) == 0 && countDiscs(owner, STAR_PLATINUM) == 1,
                    "Take out did not give the disc back");
            menu.removed(owner);
            helper.succeed();
        }
        finally {
            disconnect(owner);
        }
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 40)
    public static void theBackpackHasNoCapAndPages(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-paging-owner", OWNER_AT);
        try {
            EntityMaid maid = maid(helper, owner, MAID_AT, true);
            StandType[] stands = {stand(STAR_PLATINUM), stand(MAGICIANS_RED)};
            for (int i = 0; i < 300; i++) {
                DiscBackpack.add(maid, StandDiscItem.withStand(new StandInstance(stands[i % 2])), null);
            }
            helper.assertTrue(DiscBackpack.size(maid) == 300, "Her backpack holds " + DiscBackpack.size(maid));
            int last = (300 - 1) / DiscBackpack.PAGE_SIZE;
            List<DiscBackpack.Entry> page = DiscBackpack.page(maid, last);
            helper.assertTrue(DiscBackpack.pages(maid) == last + 1
                            && page.size() == 300 - last * DiscBackpack.PAGE_SIZE,
                    "The last page holds " + page.size());
            helper.assertTrue(page.get(page.size() - 1).id().equals(DiscBackpack.get(maid, 299).orElseThrow().id()),
                    "The last page does not end with the last disc");
            // full pages, front and middle: every row there, each the disc of its index
            for (int index : new int[] {0, 20}) {
                List<DiscBackpack.Entry> full = DiscBackpack.page(maid, index);
                int start = index * DiscBackpack.PAGE_SIZE;
                helper.assertTrue(full.size() == DiscBackpack.PAGE_SIZE
                                && full.get(0).id().equals(DiscBackpack.get(maid, start).orElseThrow().id())
                                && full.get(DiscBackpack.PAGE_SIZE - 1).id().equals(
                                        DiscBackpack.get(maid, start + DiscBackpack.PAGE_SIZE - 1).orElseThrow().id()),
                        "Page " + index + " holds " + full.size() + " rows or the wrong discs");
            }
            helper.succeed();
        }
        finally {
            disconnect(owner);
        }
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = "mih_drop", timeoutTicks = 40)
    public static void takeOutWithAFullInventoryDropsTheDisc(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-full-owner", OWNER_AT);
        try {
            EntityMaid maid = maid(helper, owner, MAID_AT, true);
            for (int i = 0; i < owner.getInventory().items.size(); i++) {
                owner.getInventory().items.set(i, new ItemStack(Items.DIRT, 64));
            }
            // a full Creative inventory swallows what is added to it
            for (GameType mode : List.of(GameType.SURVIVAL, GameType.CREATIVE)) {
                owner.setGameMode(mode);
                MihOperations.clearClickGuard(maid);
                ItemStack taken = StandDiscItem.withStand(new StandInstance(stand(STAR_PLATINUM)));
                StandDiscItem.markPutOut(owner, taken);
                DiscBackpack.add(maid, taken, null);
                helper.assertTrue(MihOperations.takeOut(owner, maid, 0), "Take out was refused in " + mode);
                List<ItemEntity> dropped = helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                        owner.getBoundingBox().inflate(4.0D), item -> DiscBackpack.isStandDisc(item.getItem()));
                helper.assertTrue(DiscBackpack.size(maid) == 0 && dropped.size() == 1
                                && StandDiscItem.isPutOut(dropped.getFirst().getItem()),
                        "The disc was not dropped at his feet in " + mode + ": " + dropped.size());
                dropped.forEach(item -> {
                    StandDiscItem.takePutOut(owner, item.getItem());
                    item.discard();
                });
            }
            helper.succeed();
        }
        finally {
            disconnect(owner);
        }
    }

    // ---- the gift ----

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 40)
    public static void theOwnerGivesHisMaidAWhitesnakeDiscOnly(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-gift-owner", OWNER_AT);
        try {
            EntityMaid maid = maid(helper, owner, MAID_AT, true);
            owner.setShiftKeyDown(true);
            owner.setItemInHand(InteractionHand.MAIN_HAND,
                    StandDiscItem.withStand(new StandInstance(stand(STAR_PLATINUM))));
            owner.interactOn(maid, InteractionHand.MAIN_HAND);
            helper.assertTrue(!MihMaids.hasStand(maid) && !owner.getMainHandItem().isEmpty(),
                    "A Star Platinum disc was given");
            owner.setShiftKeyDown(false);
            owner.setItemInHand(InteractionHand.MAIN_HAND,
                    StandDiscItem.withStand(new StandInstance(stand(WHITESNAKE))));
            owner.interactOn(maid, InteractionHand.MAIN_HAND);
            helper.assertTrue(!MihMaids.hasStand(maid), "A disc was given without sneaking");
            owner.closeContainer();
            owner.setShiftKeyDown(true);
            owner.interactOn(maid, InteractionHand.MAIN_HAND);
            helper.assertTrue(WHITESNAKE.equals(MihMaids.standIdOf(maid)) && owner.getMainHandItem().isEmpty(),
                    "The Whitesnake disc did not go into her");
            helper.succeed();
        }
        finally {
            disconnect(owner);
        }
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 40)
    public static void aTakenDiscIsAGiftLikeAnyOther(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-gift-taken", OWNER_AT);
        try {
            EntityMaid maid = maid(helper, owner, MAID_AT, true);
            ItemStack taken = takenByWhitesnake(owner, WHITESNAKE);
            UUID record = StandDiscItem.discId(taken.get(DataComponents.CUSTOM_DATA).copyTag());
            owner.setShiftKeyDown(true);
            owner.setItemInHand(InteractionHand.MAIN_HAND, taken);
            owner.interactOn(maid, InteractionHand.MAIN_HAND);
            helper.assertTrue(WHITESNAKE.equals(MihMaids.standIdOf(maid)) && owner.getMainHandItem().isEmpty(),
                    "A disc with a taken Stand was refused as a gift: " + owner.actionBar);
            helper.assertTrue(!holders(helper).takeFromDisc(record, WHITESNAKE),
                    "The Stand is still recorded as on a disc after the gift");
            helper.succeed();
        }
        finally {
            disconnect(owner);
        }
    }

    // A recorded disc as Whitesnake made it before R775, bound to somebody else.
    private static ItemStack takenByWhitesnake(ServerPlayer anybody, ResourceLocation standId) {
        ItemStack disc = StandDiscItem.withStand(new StandInstance(stand(standId)));
        StandDiscItem.markPutOut(anybody, disc);
        disc.set(WhitesnakeAddon.STAND_DISC_AUTHORITY.get(),
                new StandDiscAuthorityData(UUID.randomUUID(), UUID.randomUUID(), standId, "someone"));
        return disc;
    }

    private static ServerDuplicateCounter.StandHolders holders(GameTestHelper helper) {
        return ServerDuplicateCounter.StandHolders.get(helper.getLevel().getServer());
    }

    // ---- death, film, photo ----

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = "mih_death_tombstone", timeoutTicks = 60)
    public static void herDiscsGoToHerTombstoneAndHerFilmBringsHerStandBack(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-death-owner", OWNER_AT);
        try {
            EntityMaid maid = maid(helper, owner, MAID_AT, true);
            give(maid, WHITESNAKE);
            DiscBackpack.setFight(maid, true);
            for (ResourceLocation id : List.of(STAR_PLATINUM, MAGICIANS_RED)) {
                DiscBackpack.add(maid, StandDiscItem.withStand(new StandInstance(stand(id))), null);
            }
            Vec3 where = maid.position();
            maid.kill();
            List<EntityTombstone> tombstones = helper.getLevel().getEntitiesOfClass(EntityTombstone.class,
                    new AABB(where, where).inflate(2.5D));
            helper.assertTrue(tombstones.size() == 1, "Touhou Little Maid made " + tombstones.size() + " tombstones");
            ItemStackHandler items = tombstones.get(0).getItems();
            int discs = 0;
            ItemStack film = ItemStack.EMPTY;
            for (int slot = 0; slot < items.getSlots(); slot++) {
                ItemStack stack = items.getStackInSlot(slot);
                if (DiscBackpack.isStandDisc(stack)) {
                    discs++;
                }
                if (FILM.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()))) {
                    film = stack.copy();
                }
            }
            helper.assertTrue(discs == 2, "Her tombstone holds " + discs + " of her 2 discs");
            helper.assertTrue(groundDiscs(helper, where) == 0, "A disc of hers also lies on the ground");
            helper.assertTrue(!film.isEmpty(), "No revival film in her tombstone");
            BlockPos at = BlockPos.containing(where);
            ItemFilm.filmToMaid(film, helper.getLevel(), at, owner);
            List<EntityMaid> revived = helper.getLevel().getEntitiesOfClass(EntityMaid.class,
                    new AABB(at).inflate(4.0D), EntityMaid::isAlive);
            helper.assertTrue(revived.size() == 1, "The film brought " + revived.size() + " maids back");
            EntityMaid back = revived.get(0);
            helper.assertTrue(WHITESNAKE.equals(MihMaids.standIdOf(back)),
                    "Her Stand did not come back with her (keepStandOnDeath is true)");
            helper.assertTrue(DiscBackpack.fight(back) && DiscBackpack.size(back) == 0,
                    "Her switch was lost or a disc came back twice");
            back.discard();
            tombstones.get(0).discard();
            helper.succeed();
        }
        finally {
            disconnect(owner);
        }
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = "mih_overflow", timeoutTicks = 60)
    public static void onlyDiscsThatOverflowTheTombstoneDropAtDeath(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-overflow", OWNER_AT);
        try {
            EntityMaid maid = maid(helper, owner, MAID_AT, true);
            int supplied = 257;
            for (int i = 0; i < supplied; i++) {
                ItemStack disc = StandDiscItem.withStand(new StandInstance(stand(STAR_PLATINUM)));
                disc.set(DataComponents.CUSTOM_NAME, Component.literal("Disc " + i));
                DiscBackpack.add(maid, disc, null);
            }
            Vec3 where = maid.position();
            AABB deathSite = new AABB(where, where).inflate(2.5D);
            maid.kill();
            List<EntityTombstone> tombstones = helper.getLevel().getEntitiesOfClass(EntityTombstone.class, deathSite);
            helper.assertTrue(tombstones.size() == 1, "Fixture did not produce one tombstone");
            ItemStackHandler items = tombstones.getFirst().getItems();
            int stored = 0;
            for (int slot = 0; slot < items.getSlots(); slot++) {
                if (DiscBackpack.isStandDisc(items.getStackInSlot(slot))) {
                    stored++;
                }
            }
            List<ItemEntity> drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, deathSite,
                    drop -> DiscBackpack.isStandDisc(drop.getItem()));
            helper.assertTrue(stored > 0 && drops.size() == supplied - stored,
                    "Tombstone overflow lost discs: " + stored + " stored, " + drops.size() + " dropped");
            helper.assertTrue(drops.stream().allMatch(drop -> drop.position().equals(where.add(0.0D, 0.5D, 0.0D))),
                    "The overflow discs did not drop at the maid's death site");
            drops.forEach(ItemEntity::discard);
            tombstones.getFirst().discard();
            helper.succeed();
        }
        finally {
            disconnect(owner);
        }
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = "mih_death_ground", timeoutTicks = 60)
    public static void aCancelledTombstoneLeavesHerDiscsOnTheGround(GameTestHelper helper) {
        listenForTombstones();
        Recorder owner = recorder(helper, "mih-nostone-owner", OWNER_AT);
        CANCEL_TOMBSTONE.set(true);
        try {
            EntityMaid maid = maid(helper, owner, MAID_AT, true);
            for (ResourceLocation id : List.of(STAR_PLATINUM, MAGICIANS_RED)) {
                DiscBackpack.add(maid, StandDiscItem.withStand(new StandInstance(stand(id))), null);
            }
            Vec3 where = maid.position();
            maid.kill();
            CANCEL_TOMBSTONE.set(false);
            helper.assertTrue(groundDiscs(helper, where) == 2, "Her discs are not on the ground: "
                    + groundDiscs(helper, where));
            helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(where, where).inflate(2.5D))
                    .forEach(ItemEntity::discard);
            helper.succeed();
        }
        finally {
            CANCEL_TOMBSTONE.set(false);
            disconnect(owner);
        }
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 40)
    public static void aPhotoCarriesHerDiscsSwitchAndStand(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-photo-owner", OWNER_AT);
        try {
            EntityMaid maid = maid(helper, owner, MAID_AT, true);
            give(maid, WHITESNAKE);
            DiscBackpack.setFight(maid, true);
            DiscBackpack.add(maid, StandDiscItem.withStand(new StandInstance(stand(STAR_PLATINUM))), null);
            // what a photo stores and gives back (AbstractStoreMaidItem: saveWithoutId, then load)
            var saved = maid.saveWithoutId(new net.minecraft.nbt.CompoundTag());
            EntityMaid copy = maidType().create(helper.getLevel());
            copy.load(saved);
            helper.assertTrue(DiscBackpack.size(copy) == 1 && DiscBackpack.fight(copy)
                            && WHITESNAKE.equals(MihMaids.standIdOf(copy)),
                    "The photo lost her discs, switch or Stand");
            helper.succeed();
        }
        finally {
            disconnect(owner);
        }
    }

    // ---- the monologue's audience ----

    // its own batch: NEARBY reaches every player around, other tests' owners included
    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = "mih_monologue_audience", timeoutTicks = 40)
    public static void theMonologueGoesToTheOwnerOrToPlayersNearby(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-voice-owner", OWNER_AT);
        Recorder near = recorder(helper, "mih-voice-near", new Vec3(0.5D, 2.0D, 6.5D));
        Recorder far = recorder(helper, "mih-voice-far", new Vec3(0.5D, 2.0D, 40.5D));
        MihConfig.Audience before = MihConfig.MONOLOGUE_AUDIENCE.get();
        try {
            EntityMaid maid = maid(helper, owner, MAID_AT, true);
            MihConfig.MONOLOGUE_AUDIENCE.set(MihConfig.Audience.OWNER);
            MihMonologue.trigger(owner, maid);
            helper.assertTrue(owner.monologues(maid) == 1 && near.monologues(maid) == 0,
                    "OWNER sent to someone else or not to him");
            MihConfig.MONOLOGUE_AUDIENCE.set(MihConfig.Audience.NEARBY);
            MihMonologue.trigger(owner, maid);
            helper.assertTrue(owner.monologues(maid) == 2 && near.monologues(maid) == 1 && far.monologues(maid) == 0,
                    "NEARBY: owner " + owner.monologues(maid) + ", near " + near.monologues(maid) + ", far "
                            + far.monologues(maid));
            helper.succeed();
        }
        finally {
            MihConfig.MONOLOGUE_AUDIENCE.set(before);
            disconnect(far);
            disconnect(near);
            disconnect(owner);
        }
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 40)
    public static void monologueFallbackPreservesMaidName(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-name-owner", OWNER_AT);
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        try {
            String key = maid.getType().getDescriptionId();
            maid.setCustomName(Component.translatableWithFallback("mih_fixture.maid_name", "Maid %s",
                    Component.literal("Alice").withStyle(ChatFormatting.GOLD)));
            Object translated = monologueNameOnWire(helper, owner, maid);
            helper.assertTrue(translated instanceof Component && maid.getDisplayName().equals(translated),
                    "The monologue fallback flattened the maid's translatable display name");

            maid.setCustomName(null);
            helper.assertTrue(maid.getDisplayName().equals(monologueNameOnWire(helper, owner, maid)),
                    "The monologue changed the maid's default display name");

            maid.setCustomName(Component.literal(key).withStyle(ChatFormatting.BOLD));
            helper.assertTrue(maid.getDisplayName().equals(monologueNameOnWire(helper, owner, maid)),
                    "The monologue changed the maid's styled literal name");

            String shortName = "a".repeat(63) + Character.toString(0x1F642);
            String longName = shortName + "b".repeat(2048);
            maid.setCustomName(Component.literal(longName));
            helper.assertTrue(Component.literal(shortName).equals(monologueNameOnWire(helper, owner, maid)),
                    "The monologue failed to shorten the oversized literal name at a character boundary");

            maid.setCustomName(Component.translatableWithFallback("mih_fixture.maid_name", "Maid %s",
                    Component.literal(longName)));
            helper.assertTrue(maid.getType().getDescription().equals(monologueNameOnWire(helper, owner, maid)),
                    "The monologue did not use the localized default when the name could not fit");
            helper.succeed();
        }
        finally {
            maid.discard();
            disconnect(owner);
        }
    }

    private static Object monologueNameOnWire(GameTestHelper helper, Recorder owner, EntityMaid maid) {
        int previousCount = owner.monologues(maid);
        MihMonologue.trigger(owner, maid);
        helper.assertTrue(owner.monologues(maid) == previousCount + 1, "The owner did not receive one monologue");
        MihMonologuePayload sent = owner.sent.reversed().stream()
                .filter(ClientboundCustomPayloadPacket.class::isInstance)
                .map(ClientboundCustomPayloadPacket.class::cast)
                .map(ClientboundCustomPayloadPacket::payload)
                .filter(MihMonologuePayload.class::isInstance)
                .map(MihMonologuePayload.class::cast)
                .filter(payload -> payload.maidId() == maid.getId())
                .findFirst().orElseThrow();
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        try {
            MihMonologuePayload.STREAM_CODEC.encode(buffer, sent);
            MihMonologuePayload decoded = MihMonologuePayload.STREAM_CODEC.decode(buffer);
            helper.assertTrue(!buffer.isReadable() && decoded.maidId() == maid.getId(),
                    "The monologue codec lost the maid ID or left trailing bytes");
            return decoded.maidName();
        }
        finally {
            buffer.release();
        }
    }

    // ---- Revision 3: the maid of a The World owner awakens as Whitesnake ----

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 40)
    public static void aTheWorldOwnersMaidAwakensAsWhitesnake(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-tw-owner", OWNER_AT);
        double before = MihConfig.THE_WORLD_AWAKENS_WHITESNAKE.get();
        try {
            EntityMaid maid = maid(helper, owner, MAID_AT, true);
            give(owner, THE_WORLD);
            StandType rolled = stand(STAR_PLATINUM);
            for (MobStandSource source : MobStandSource.values()) {
                StandType got = MihAwakening.adjust(maid, rolled, source, maid.getRandom());
                helper.assertTrue(got != null && WHITESNAKE.equals(got.getId()),
                        "A The World owner's maid rolled " + (got != null ? got.getId() : null) + " from " + source);
            }
            MihConfig.THE_WORLD_AWAKENS_WHITESNAKE.set(0.0D);
            helper.assertTrue(MihAwakening.adjust(maid, rolled, MobStandSource.ARROW, maid.getRandom()) == rolled,
                    "p = 0 still gave Whitesnake");
            helper.succeed();
        }
        finally {
            MihConfig.THE_WORLD_AWAKENS_WHITESNAKE.set(before);
            disconnect(owner);
        }
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 40)
    public static void otherOwnersOtherMobsAndDiscsKeepTheirStand(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-notw-owner", OWNER_AT);
        try {
            EntityMaid maid = maid(helper, owner, MAID_AT, true);
            StandType rolled = stand(MAGICIANS_RED);
            give(owner, STAR_PLATINUM);
            helper.assertTrue(MihAwakening.adjust(maid, rolled, MobStandSource.ARROW, maid.getRandom()) == rolled,
                    "A Star Platinum owner's maid got Whitesnake");
            clearStand(owner);
            give(owner, THE_WORLD);
            // another tamed animal of the same The World owner
            Wolf wolf = helper.spawn(EntityType.WOLF, new Vec3(1.5D, 2.0D, 0.5D));
            wolf.setNoAi(true);
            wolf.setTame(true, false);
            wolf.setOwnerUUID(owner.getUUID());
            helper.assertTrue(MihAwakening.adjust(wolf, rolled, MobStandSource.ARROW, wolf.getRandom()) == rolled,
                    "The owner's wolf got Whitesnake");
            ItemStack disc = StandDiscItem.withStand(new StandInstance(stand(STAR_PLATINUM)));
            PowerClass.STAND.attachGet(maid);
            helper.assertTrue(StandDiscItem.giveStandFromDisc(maid, disc)
                            && STAR_PLATINUM.equals(MihMaids.standIdOf(maid)),
                    "A Star Platinum disc did not give a The World owner's maid Star Platinum");
            wolf.discard();
            helper.succeed();
        }
        finally {
            disconnect(owner);
        }
    }

    // ---- fixtures ----

    private static String menuMessage(Object menu, String method) {
        try {
            Object value = menu.getClass().getMethod(method).invoke(menu);
            if (value instanceof Component component && component.getContents() instanceof TranslatableContents text) {
                return text.getKey();
            }
            return "";
        }
        catch (NoSuchMethodException absentOnBaseline) {
            return "";
        }
        catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Could not read the menu's message", failure);
        }
    }

    @SuppressWarnings("unchecked")
    public static EntityType<EntityMaid> maidType() {
        return (EntityType<EntityMaid>) BuiltInRegistries.ENTITY_TYPE.get(MAID);
    }

    public static EntityMaid maid(GameTestHelper helper, ServerPlayer owner, Vec3 relative, boolean still) {
        EntityMaid maid = helper.spawn(maidType(), relative);
        maid.setTame(true, false);
        maid.setOwnerUUID(owner.getUUID());
        CreatureBonds.invalidate(maid);
        maid.setNoGravity(true);
        if (still) {
            maid.setNoAi(true);
        }
        PowerClass.STAND.attachGet(maid);
        return maid;
    }

    public static StandType stand(ResourceLocation id) {
        StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(id);
        if (type == null) {
            throw new IllegalStateException("Fixture: no Stand " + id);
        }
        return type;
    }

    public static StandPower give(net.minecraft.world.entity.LivingEntity entity, ResourceLocation id) {
        StandPower power = PowerClass.STAND.attachGet(entity);
        power.setStand(stand(id));
        power.skipProgression();
        return power;
    }

    public static void clearStand(net.minecraft.world.entity.LivingEntity entity) {
        StandPower power = StandPower.get(entity);
        if (power != null && power.hasPower()) {
            if (power.isSummoned()) {
                power.getPowerType().forceUnsummon(entity, power);
            }
            power.setStandInstance(Optional.empty());
        }
    }

    private static int countDiscs(ServerPlayer player, ResourceLocation id) {
        int count = 0;
        for (ItemStack stack : player.getInventory().items) {
            StandInstance stand = DiscBackpack.isStandDisc(stack) ? DiscBackpack.standOf(stack) : null;
            if (stand != null && id.equals(stand.getStandId())) {
                count += stack.getCount();
            }
        }
        return count;
    }

    private static int groundDiscs(GameTestHelper helper, Vec3 where) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(where, where).inflate(2.5D),
                item -> DiscBackpack.isStandDisc(item.getItem())).size();
    }

    /**
     * Checks retried each tick from tick {@code from} until they all hold, then {@code after} and success; otherwise the
     * test fails at its timeout with the last check's message (GameTestHelper.succeedWhen). A failing check never
     * throws out of a scheduled runnable: the framework's runnable map cannot take a failure while it holds other
     * entries (it crashed the test server), and anything thrown besides an assertion becomes one.
     */
    public static void checkFrom(GameTestHelper helper, int from, Runnable checks, Runnable after) {
        helper.succeedWhen(() -> {
            if (helper.getTick() < from) {
                throw new GameTestAssertException("waiting until tick " + from);
            }
            try {
                checks.run();
            }
            catch (GameTestAssertException failure) {
                throw failure;
            }
            catch (RuntimeException failure) {
                throw new GameTestAssertException("unexpected " + failure);
            }
            after.run();
        });
    }

    private static synchronized void listenForTombstones() {
        if (!tombstoneListener) {
            tombstoneListener = true;
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, MaidTombstoneEvent.class, event -> {
                if (CANCEL_TOMBSTONE.get()) {
                    event.setCanceled(true);
                }
            });
        }
    }

    public static void disconnect(ServerPlayer player) {
        StandPower power = StandPower.get(player);
        if (power != null && power.hasPower() && power.isSummoned()) {
            power.getPowerType().forceUnsummon(player, power);
        }
        player.connection.disconnect(Component.literal("Maid in Heaven test complete"));
    }

    public static Recorder recorder(GameTestHelper helper, String name, Vec3 relative) {
        GameProfile profile = new GameProfile(UUID.randomUUID(), name);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        Recorder player = new Recorder(helper.getLevel(), profile, cookie);
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        helper.getLevel().getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(helper.absoluteVec(relative));
        player.listen(connection, cookie);
        return player;
    }

    /** A mock player that records what reaches its connection and its action bar. */
    public static final class Recorder extends ServerPlayer {
        private final List<Packet<?>> sent = new ArrayList<>();
        public final List<String> actionBar = new ArrayList<>();
        public Component awakening;

        private Recorder(ServerLevel level, GameProfile profile, CommonListenerCookie cookie) {
            super(level.getServer(), level, profile, cookie.clientInformation());
        }

        @Override
        public void displayClientMessage(Component message, boolean overlay) {
            if (overlay && actionBar != null) {
                if (message.getContents() instanceof TranslatableContents line
                        && line.getKey().equals("rotp_maid_in_heaven.arrow.awakened")) awakening = message;
                actionBar.add(message.getContents() instanceof TranslatableContents translated
                        ? translated.getKey() : message.getString());
            }
            super.displayClientMessage(message, overlay);
        }

        private void listen(Connection connection, CommonListenerCookie cookie) {
            new Recording(this, connection, cookie);
            serverLevel().getChunkSource().move(this);
            ChunkPos home = chunkPosition();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    this.connection.chunkSender.dropChunk(this, new ChunkPos(home.x + dx, home.z + dz));
                }
            }
        }

        private int monologues(EntityMaid maid) {
            int count = 0;
            for (Packet<?> packet : List.copyOf(sent)) {
                if (packet instanceof ClientboundCustomPayloadPacket custom
                        && custom.payload() instanceof MihMonologuePayload monologue
                        && monologue.maidId() == maid.getId()) {
                    count++;
                }
            }
            return count;
        }
    }

    private static final class Recording extends ServerGamePacketListenerImpl {
        private final Recorder recorder;

        private Recording(Recorder player, Connection connection, CommonListenerCookie cookie) {
            super(player.getServer(), connection, player, cookie);
            this.recorder = player;
        }

        @Override
        public void send(Packet<?> packet, PacketSendListener listener) {
            if (recorder != null) {
                recorder.sent.add(packet);
            }
            super.send(packet, listener);
        }
    }
}
