package rotp.addons.twoh.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohItems;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Final acceptance G6-D8: a right click on DIO's Diary by a player whose Stand is neither The World's line nor the
 * Whitesnake line leaves the book shut with the lock line and line 52 (the client, DiaryOpener); the server must not
 * answer with the rite's missing-condition line ("the ascension needs The World summoned"), which covered the lock.
 * The World's reader still hears the rite. It reads only what the player sees, so it runs the same before the fix
 * (where it fails) and after it.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohDiaryLockGameTests {
    private static final String NEEDS_WORLD = "message.rotp_twoh.ascension_needs_world";

    private TwohDiaryLockGameTests() {}

    @GameTest(template = "empty")
    public static void g6d8LockedReaderHearsNoRite(GameTestHelper helper) {
        LockPlayer player = new LockPlayer(helper);
        try {
            ItemStack diary = new ItemStack(TwohItems.DIO_DIARY.get());
            player.setItemInHand(InteractionHand.MAIN_HAND, diary);

            diary.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
            helper.assertFalse(player.isUsingItem(), "G6-D8: a player with no Stand started the diary's hold");
            helper.assertTrue(player.actionBar.isEmpty(),
                    "G6-D8: a player with no Stand got the rite's line over the diary lock: " + player.actionBar);

            StandPower power = PowerClass.STAND.attachGet(player);
            power.setStand(ModStands.STAR_PLATINUM.get());
            player.actionBar.clear();
            diary.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
            helper.assertFalse(player.isUsingItem(), "G6-D8: a Star Platinum user started the diary's hold");
            helper.assertTrue(player.actionBar.isEmpty(),
                    "G6-D8: a Star Platinum user got the rite's line over the diary lock: " + player.actionBar);

            power.setStand(ModStands.THE_WORLD.get());
            player.actionBar.clear();
            diary.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
            helper.assertTrue(player.actionBar.contains(NEEDS_WORLD),
                    "G6-D8: The World's reader, not summoned, no longer hears what the rite needs: " + player.actionBar);
        }
        finally {
            player.discard();
        }
        helper.succeed();
    }

    /** A player that keeps the keys of its action-bar lines. */
    private static final class LockPlayer extends FakePlayer {
        private final List<String> actionBar = new ArrayList<>();

        LockPlayer(GameTestHelper helper) {
            super(helper.getLevel(), new GameProfile(UUID.randomUUID(), "TwohDiaryLock"));
        }

        @Override
        public void displayClientMessage(Component message, boolean overlay) {
            if (overlay && message.getContents() instanceof TranslatableContents contents) {
                actionBar.add(contents.getKey());
            }
        }
    }
}
