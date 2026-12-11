package rotp.addons.maidinheaven.compat.tlm.gametest;

import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.*;

import java.util.List;
import java.util.UUID;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;

import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.backpack.DiscBackpack;
import rotp.addons.maidinheaven.compat.tlm.MihBackpackMenu;
import rotp.addons.maidinheaven.compat.tlm.TlmCompat;
import rotp.addons.maidinheaven.network.MihBackpackFilterPayload;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.standpower.StandInstance;

/**
 * The disc page as a scrolled, searched view of her backpack (the TLM-look page of the UI redo): scrolling by row and
 * its clamp, the search's Stand filter and the backpack index behind each row, a row click that no longer matches
 * its disc, and the search payload reaching only the page the owner has open.
 */
@GameTestHolder(MaidInHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MihBackpackViewGameTests {
    private static final String TEMPLATES = MaidInHeavenAddon.MOD_ID;

    private MihBackpackViewGameTests() {}

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 40)
    public static void theDiscPageScrollsByRowWithinItsView(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-scroll-owner", OWNER_AT);
        try {
            EntityMaid maid = maid(helper, owner, MAID_AT, true);
            fill(maid, 10);
            MihBackpackMenu page = new MihBackpackMenu(31, owner.getInventory(), maid.getId());
            helper.assertTrue(page.clickMenuButton(owner, MihBackpackMenu.SCROLL_TO + 3) && page.first() == 3
                            && sameDisc(page.shown(0), maid, 3) && sameDisc(page.shown(MihBackpackMenu.ROWS - 1), maid, 8),
                    "Scrolling to row 3 showed from " + page.first());
            page.clickMenuButton(owner, MihBackpackMenu.SCROLL_TO + 99);
            int last = 10 - MihBackpackMenu.ROWS;
            helper.assertTrue(page.first() == last && sameDisc(page.shown(MihBackpackMenu.ROWS - 1), maid, 9),
                    "Scrolling past the end stopped at " + page.first() + ", not " + last);
            page.clickMenuButton(owner, MihBackpackMenu.SCROLL_TO);
            helper.assertTrue(page.first() == 0 && sameDisc(page.shown(0), maid, 0), "Scrolling back stopped at "
                    + page.first());
            page.removed(owner);
            helper.succeed();
        }
        finally {
            disconnect(owner);
        }
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 40)
    public static void aSearchShowsOnlyItsStandsAndTakesTheRightDisc(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-search-owner", OWNER_AT);
        try {
            EntityMaid maid = maid(helper, owner, MAID_AT, true);
            fill(maid, 10);
            MihBackpackMenu page = new MihBackpackMenu(32, owner.getInventory(), maid.getId());
            page.setFilter(List.of(MAGICIANS_RED));
            boolean onlyRed = true;
            for (int row = 0; row < MihBackpackMenu.ROWS; row++) {
                ItemStack shown = page.shown(row);
                onlyRed &= row < 5 ? MAGICIANS_RED.equals(standId(shown)) : shown.isEmpty();
            }
            helper.assertTrue(page.viewSize() == 5 && page.total() == 10 && onlyRed,
                    "The search showed " + page.viewSize() + " of " + page.total() + " discs, only Magician's Red: "
                            + onlyRed);
            // row 1 of the search is her disc 3, the second Magician's Red
            UUID expected = DiscBackpack.get(maid, 3).orElseThrow().id();
            page.clickMenuButton(owner, MihBackpackMenu.TAKE_OUT + 1);
            helper.assertTrue(DiscBackpack.size(maid) == 9 && countDiscs(owner, MAGICIANS_RED) == 1
                            && DiscBackpack.find(maid, expected).isEmpty()
                            && countIn(maid, STAR_PLATINUM) == 5,
                    "Take out on the search's second row did not take her disc 3");
            page.setFilter(null);
            helper.assertTrue(page.viewSize() == 9 && page.first() == 0, "Clearing the search left a view of "
                    + page.viewSize());
            page.removed(owner);
            helper.succeed();
        }
        finally {
            disconnect(owner);
        }
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 40)
    public static void aRowThatChangedUnderTheClickTakesNothing(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-stale-owner", OWNER_AT);
        try {
            EntityMaid maid = maid(helper, owner, MAID_AT, true);
            fill(maid, 2);
            MihBackpackMenu page = new MihBackpackMenu(33, owner.getInventory(), maid.getId());
            // the disc of row 0 leaves her backpack before the page refreshes: row 0 would now point at another disc
            DiscBackpack.remove(maid, DiscBackpack.get(maid, 0).orElseThrow().id());
            page.clickMenuButton(owner, MihBackpackMenu.TAKE_OUT);
            helper.assertTrue(DiscBackpack.size(maid) == 1 && countDiscs(owner, MAGICIANS_RED) == 0
                            && countDiscs(owner, STAR_PLATINUM) == 0,
                    "A click on a row whose disc had left took another disc");
            helper.assertTrue(MAGICIANS_RED.equals(standId(page.shown(0))), "The page did not refresh after the click");
            page.removed(owner);
            helper.succeed();
        }
        finally {
            disconnect(owner);
        }
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 40)
    public static void aSearchReachesOnlyThePageHeHasOpen(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-filter-owner", OWNER_AT);
        try {
            EntityMaid maid = maid(helper, owner, MAID_AT, true);
            fill(maid, 4);
            MihBackpackMenu page = new MihBackpackMenu(34, owner.getInventory(), maid.getId());
            owner.containerMenu = page;
            TlmCompat.filterBackpack(owner, new MihBackpackFilterPayload(35, true, List.of(STAR_PLATINUM)));
            helper.assertTrue(page.viewSize() == 4, "A search for another page's id filtered this one");
            TlmCompat.filterBackpack(owner, new MihBackpackFilterPayload(34, true, List.of(STAR_PLATINUM)));
            helper.assertTrue(page.viewSize() == 2, "The search of the open page left " + page.viewSize() + " discs");
            TlmCompat.filterBackpack(owner, new MihBackpackFilterPayload(34, false, List.of()));
            helper.assertTrue(page.viewSize() == 4, "Clearing the search left " + page.viewSize() + " discs");
            owner.containerMenu = owner.inventoryMenu;
            page.removed(owner);
            helper.succeed();
        }
        finally {
            disconnect(owner);
        }
    }

    /**
     * {@code count} discs, Star Platinum at the even indexes and Magician's Red at the odd ones, each named by its index
     * so that no two are the same item.
     */
    private static void fill(EntityMaid maid, int count) {
        for (int i = 0; i < count; i++) {
            ResourceLocation id = i % 2 == 0 ? STAR_PLATINUM : MAGICIANS_RED;
            ItemStack disc = StandDiscItem.withStand(new StandInstance(stand(id)));
            disc.set(DataComponents.CUSTOM_NAME, Component.literal("disc " + i));
            DiscBackpack.add(maid, disc, null);
        }
    }

    private static boolean sameDisc(ItemStack shown, EntityMaid maid, int index) {
        return !shown.isEmpty() && ItemStack.isSameItemSameComponents(shown,
                DiscBackpack.get(maid, index).orElseThrow().disc());
    }

    private static ResourceLocation standId(ItemStack disc) {
        StandInstance stand = disc.isEmpty() ? null : DiscBackpack.standOf(disc);
        return stand != null ? stand.getStandId() : null;
    }

    private static int countDiscs(ServerPlayer player, ResourceLocation id) {
        int count = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (DiscBackpack.isStandDisc(stack) && id.equals(standId(stack))) {
                count += stack.getCount();
            }
        }
        return count;
    }

    private static int countIn(EntityMaid maid, ResourceLocation id) {
        int count = 0;
        for (int i = 0; i < DiscBackpack.size(maid); i++) {
            if (id.equals(standId(DiscBackpack.get(maid, i).orElseThrow().disc()))) {
                count++;
            }
        }
        return count;
    }
}
