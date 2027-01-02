package rotp.addons.maidinheaven.compat.tlm.gametest;

import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.AFTER_SHOW;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.MAGICIANS_RED;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.MAID_AT;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.OWNER_AT;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.STAR_PLATINUM;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.WHITESNAKE;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.checkFrom;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.clearStand;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.disconnect;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.give;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.maid;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.recorder;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.stand;

import java.util.List;
import java.util.stream.IntStream;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.backpack.DiscBackpack;
import rotp.addons.maidinheaven.compat.tlm.MihBackpackMenu;
import rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.Recorder;
import rotp.addons.maidinheaven.ops.MihMaids;
import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandSlots;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.gametest.GameTestStandUsers;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.standpower.StandInstance;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The owner, room #860: a Stand has one user. A maid takes none that a player or another creature has. */
@GameTestHolder(MaidInHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MihUniqueStandsGameTests {
    private static final ResourceLocation SILVER_CHARIOT =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "silver_chariot");

    private MihUniqueStandsGameTests() {}

    // The third disc is on record as every disc is that holds a taken Stand, and lies in her own bag: that is no other user.
    @GameTest(template = "empty", templateNamespace = MaidInHeavenAddon.MOD_ID, batch = "mih_unique_discs", timeoutTicks = 100)
    public static void sheTakesUpOnlyWhatNobodyElseHas(GameTestHelper helper) {
        var counted = GameTestStandUsers.counted(helper.getLevel().getServer());
        ModConfigSpec.BooleanValue skipDiscs = JojoModConfig.COMMON_SPEC.getValues()
                .get(List.of("Stand settings", "Stand uniqueness", "excludeDiscStands"));
        boolean skipBefore = skipDiscs.get();
        skipDiscs.set(true);
        Recorder owner = recorder(helper, "mih-unique-owner", OWNER_AT);
        Husk husk = husk(helper);
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        Runnable after = () -> {
            husk.discard();
            maid.discard();
            clearStand(owner);
            disconnect(owner);
            skipDiscs.set(skipBefore);
            counted.close();
        };
        try {
            give(owner, STAR_PLATINUM);
            give(husk, MAGICIANS_RED);
            give(maid, WHITESNAKE);
            ItemStack onRecord = disc(SILVER_CHARIOT);
            StandDiscItem.markPutOut(maid, onRecord);
            DiscBackpack.add(maid, disc(STAR_PLATINUM), null);
            DiscBackpack.add(maid, disc(MAGICIANS_RED), null);
            DiscBackpack.add(maid, onRecord, null);
            helper.assertTrue(StandUniquenessApi.isOnExcludedDisc(helper.getLevel().getServer(), SILVER_CHARIOT),
                    "setup: the disc in her bag is on no record");
            MihBackpackMenu page = new MihBackpackMenu(51, owner.getInventory(), maid.getId());
            List<Integer> marked = IntStream.range(0, 3).filter(page::rowWillEquip).boxed().toList();
            helper.assertTrue(marked.equals(List.of(2)), "Her page says she will take up the rows " + marked);
            page.removed(owner);
        }
        catch (RuntimeException failure) {
            after.run();
            throw failure;
        }
        helper.runAfterDelay(AFTER_SHOW, () -> {
            List<ResourceLocation> hers = StandSlots.powers(maid).stream()
                    .flatMap(power -> power.getStandInstance().stream()).map(StandInstance::getStandId).toList();
            int discs = DiscBackpack.size(maid);
            after.run();
            helper.assertTrue(hers.equals(List.of(WHITESNAKE, SILVER_CHARIOT)) && discs == 3,
                    "She has " + hers + " and " + discs + " discs");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MaidInHeavenAddon.MOD_ID, batch = "mih_unique_gift", timeoutTicks = 40)
    public static void aGiftThatSomebodyElseHasStaysInTheHand(GameTestHelper helper) {
        var counted = GameTestStandUsers.counted(helper.getLevel().getServer());
        Recorder owner = recorder(helper, "mih-unique-gift", OWNER_AT);
        Husk husk = husk(helper);
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        try {
            give(husk, WHITESNAKE);
            owner.setShiftKeyDown(true);
            owner.setItemInHand(InteractionHand.MAIN_HAND, disc(WHITESNAKE));
            owner.interactOn(maid, InteractionHand.MAIN_HAND);
            helper.assertTrue(!MihMaids.hasStand(maid) && !owner.getMainHandItem().isEmpty(),
                    "She has the husk's Stand too, or the disc is gone");
            helper.assertTrue(owner.actionBar.equals(List.of("rotp_maid_in_heaven.refuse.held")),
                    "The owner reads " + owner.actionBar);
            clearStand(husk);
            owner.interactOn(maid, InteractionHand.MAIN_HAND);
            helper.assertTrue(WHITESNAKE.equals(MihMaids.standIdOf(maid)) && owner.getMainHandItem().isEmpty(),
                    "Nobody has the Stand, and she did not get it");
            helper.succeed();
        }
        finally {
            husk.discard();
            maid.discard();
            disconnect(owner);
            counted.close();
        }
    }

    private static Husk husk(GameTestHelper helper) {
        Husk husk = helper.spawnWithNoFreeWill(EntityType.HUSK, new Vec3(3.5D, 2.0D, 3.5D));
        husk.setPersistenceRequired();
        return husk;
    }

    private static ItemStack disc(ResourceLocation id) {
        return StandDiscItem.withStand(new StandInstance(stand(id)));
    }
}
