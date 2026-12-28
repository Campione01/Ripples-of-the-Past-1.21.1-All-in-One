package rotp.addons.ger.gametest;

import static rotp.addons.ger.gametest.GerRtzRecordsAllGameTests.assertHolds;
import static rotp.addons.ger.gametest.GerRtzRecordsAllGameTests.assertLies;
import static rotp.addons.ger.gametest.GerRtzRecordsAllGameTests.barrel;
import static rotp.addons.ger.gametest.GerRtzRecordsAllGameTests.carry;
import static rotp.addons.ger.gametest.GerRtzRecordsAllGameTests.stored;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Client;
import rotp.addons.ger.gametest.GerRtzRecordsAllGameTests.RimSequence;
import rotp.core.api.history.AreaHistory;
import rotp.core.api.history.AreaLabel;
import rotp.core.api.history.AreaMemory;
import rotp.core.api.history.AreaRules;
import rotp.core.api.history.AreaShape;
import rotp.core.api.history.AreaWritten;
import rotp.core.api.history.WorldHistory;

/** Return to Zero and places that another ability has written back to their past. */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerRtzWrittenPlaceGameTests {
    private static final int TIMEOUT = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100;
    private static final ResourceLocation WRITER = GoldExperienceRequiemAddon.id("gametest_written_places");
    private static final ResourceLocation WRITER_WITHOUT_RULE =
            GoldExperienceRequiemAddon.id("gametest_yielding_places");
    private static final Set<UUID> REMEMBERED = new HashSet<>();

    static {
        AreaHistory.remember(WRITER, player -> REMEMBERED.contains(player.getUUID()) ? new AreaMemory(8, 200) : null);
        AreaHistory.hold(WRITER, (write, rewinder) -> true);
    }

    private GerRtzWrittenPlaceGameTests() {}

    /** A write refills two barrels emptied before the first press. Another restores a deposit made since. */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_written_places")
    public static void whatAWriteGaveAPlaceThatStaysIsThereOnce(GameTestHelper helper) {
        new Writes(helper, "rtz/written-places", 3) {
            private BlockPos robbed;
            private BlockPos untouched;
            private BlockPos givenTo;
            private AreaShape emptied;

            @Override
            void prepare() {
                robbed = rim.inside();
                untouched = robbed.above(2);
                givenTo = robbed.above(4);
                emptied = new AreaShape(robbed, 0, 2, 0);
                rememberAroundOther();
                other.player().getInventory().setItem(9, new ItemStack(Items.GOLD_INGOT, 2));
                barrel(scene, robbed).setItem(0, new ItemStack(Items.DIAMOND, 5));
                barrel(scene, untouched).setItem(0, new ItemStack(Items.EMERALD, 3));
                barrel(scene, givenTo);
            }

            @Override
            boolean ready() {
                if (AreaHistory.rememberedTicks(scene.level, emptied) == 0) {
                    return false;
                }
                stored(scene, robbed).setItem(0, ItemStack.EMPTY);
                stored(scene, untouched).setItem(0, ItemStack.EMPTY);
                return true;
            }

            @Override
            void play(int step) {
                switch (step) {
                    case 1 -> {
                        carry(scene, other.player(), givenTo, Items.GOLD_INGOT);
                        write(WRITER, emptied, AreaHistory.rememberedTicks(scene.level, emptied));
                    }
                    case 2 -> {
                        stored(scene, givenTo).setItem(0, ItemStack.EMPTY);
                        write(WRITER, only(givenTo), 1);
                    }
                    case 3 -> {
                        scene.premise(written.size() == 2 && written.stream().allMatch(AreaWritten::written)
                                        && stored(scene, robbed).countItem(Items.DIAMOND) == 5
                                        && stored(scene, untouched).countItem(Items.EMERALD) == 3
                                        && stored(scene, givenTo).countItem(Items.GOLD_INGOT) == 2,
                                "the three barrels are full again: " + written);
                        carry(scene, other.player(), robbed, Items.DIAMOND);
                    }
                }
            }

            @Override
            void look() {
                helper.assertTrue(scene.bodyOf(other) != other.player(), "The player who emptied the barrel did not go back");
                assertHolds(scene, "who emptied it", scene.bodyOf(other).getInventory(),
                        Map.of(Items.DIAMOND, 0, Items.EMERALD, 0, Items.GOLD_INGOT, 0));
                assertHolds(scene, "the user", bag(), Map.of(Items.DIAMOND, 0, Items.EMERALD, 0, Items.GOLD_INGOT, 0));
                assertHolds(scene, "the emptied barrel", stored(scene, robbed), Map.of(Items.DIAMOND, 5));
                assertHolds(scene, "the barrel nobody touched", stored(scene, untouched), Map.of(Items.EMERALD, 3));
                assertHolds(scene, "the barrel with the gold", stored(scene, givenTo), Map.of(Items.GOLD_INGOT, 2));
                assertLies(scene, Map.of(Items.DIAMOND, 0, Items.EMERALD, 0, Items.GOLD_INGOT, 0));
            }
        }.start();
    }

    /**
     * A held write fills the first barrel again before its emeralds leave the square. A second write restores
     * the diamonds a stranger took, but gives way at the zero. The last barrel has never been written.
     */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_filled_again")
    public static void nobodyPaysForWhatWasTakenOutOfAPlaceThatIsFullAgain(GameTestHelper helper) {
        new Writes(helper, "rtz/filled-again", 5) {
            private BlockPos byTheStranger;
            private BlockPos byTheOther;
            private BlockPos neverWritten;
            private Client stranger;

            @Override
            void prepare() {
                byTheStranger = rim.inside();
                byTheOther = byTheStranger.above(2);
                neverWritten = byTheStranger.above(4);
                stranger = scene.listedClient(rim.strangerStands());
                rememberAroundOther();
                barrel(scene, byTheStranger).setItem(0, new ItemStack(Items.DIAMOND, 5));
                barrel(scene, byTheOther).setItem(0, new ItemStack(Items.EMERALD, 3));
                Container third = barrel(scene, neverWritten);
                third.setItem(0, new ItemStack(Items.DIAMOND, 5));
                third.setItem(1, new ItemStack(Items.EMERALD, 3));
                barrel(scene, rim.outside());
            }

            @Override
            boolean ready() {
                return AreaHistory.rememberedTicks(scene.level, only(byTheOther)) > 0;
            }

            @Override
            void play(int step) {
                switch (step) {
                    case 1 -> {
                        stored(scene, byTheStranger).removeItem(0, 2);
                        carry(scene, other.player(), byTheOther, Items.EMERALD);
                        int remembered = AreaHistory.rememberedTicks(scene.level, only(byTheOther));
                        scene.premise(remembered >= 2, "what is remembered begins before the first use");
                        write(WRITER, only(byTheOther), remembered);
                    }
                    case 2 -> carry(scene, stranger.player(), byTheStranger, Items.DIAMOND);
                    case 3 -> write(WRITER_WITHOUT_RULE, only(byTheStranger), 2);
                    case 4 -> {
                        scene.premise(written.size() == 2 && written.stream().allMatch(AreaWritten::written)
                                        && stored(scene, byTheStranger).countItem(Items.DIAMOND) == 3
                                        && stored(scene, byTheOther).countItem(Items.EMERALD) == 3
                                        && stranger.player().getInventory().countItem(Items.DIAMOND) == 3
                                        && other.player().getInventory().countItem(Items.EMERALD) == 3,
                                "both barrels hold it again, and both players keep what they took: " + written);
                        carry(scene, other.player(), rim.outside(), Items.EMERALD);
                    }
                    case 5 -> carry(scene, other.player(), neverWritten, Items.DIAMOND, Items.EMERALD);
                }
            }

            @Override
            void look() {
                helper.assertTrue(scene.bodyOf(other) != other.player() && scene.bodyOf(stranger) == stranger.player(),
                        "Only the player inside the square should have gone back");
                assertHolds(scene, "the stranger", scene.bodyOf(stranger).getInventory(),
                        Map.of(Items.DIAMOND, 3, Items.EMERALD, 0));
                assertHolds(scene, "the barrel outside", stored(scene, rim.outside()),
                        Map.of(Items.DIAMOND, 0, Items.EMERALD, 3));
                assertHolds(scene, "the barrel the stranger emptied", stored(scene, byTheStranger), Map.of(Items.DIAMOND, 2));
                assertHolds(scene, "the barrel the other one emptied", stored(scene, byTheOther), Map.of(Items.EMERALD, 3));
                assertHolds(scene, "the barrel no write has touched", stored(scene, neverWritten),
                        Map.of(Items.DIAMOND, 5, Items.EMERALD, 3));
                assertHolds(scene, "the other player", scene.bodyOf(other).getInventory(), Map.of(Items.DIAMOND, 0, Items.EMERALD, 0));
                assertHolds(scene, "the user", bag(), Map.of(Items.DIAMOND, 0, Items.EMERALD, 0));
                assertLies(scene, Map.of(Items.DIAMOND, 0, Items.EMERALD, 0));
            }
        }.start();
    }

    private static AreaShape only(BlockPos place) {
        return new AreaShape(place, 0, 0, 0);
    }

    private abstract static class Writes extends RimSequence {
        final List<AreaWritten> written = new ArrayList<>();
        Client other;

        Writes(GameTestHelper helper, String id, int steps) {
            super(helper, id, steps);
        }

        void rememberAroundOther() {
            other = scene.listedClient(rim.userStands());
            UUID id = other.player().getUUID();
            REMEMBERED.add(id);
            scene.onClose(() -> REMEMBERED.remove(id));
        }

        void write(ResourceLocation writer, AreaShape place, int ticksAgo) {
            MinecraftServer server = scene.level.getServer();
            AreaLabel label = new AreaLabel(UUID.randomUUID(), writer, null, new CompoundTag());
            scene.onClose(() -> AreaHistory.forgetWrite(server, label.id()));
            scene.premise(WorldHistory.runAtSafePoint(server, () -> written.add(
                            AreaHistory.planMoment(scene.level, place, ticksAgo, AreaRules.NONE).write(label))),
                    "the end of this tick takes a write");
        }
    }
}
