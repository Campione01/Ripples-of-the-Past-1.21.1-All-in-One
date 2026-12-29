package rotp.addons.kingcrimson.gametest;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.ability.KingCrimsonEndTimeEraseAbility;
import rotp.addons.kingcrimson.shatter.KingCrimsonShatterEntry;
import rotp.addons.kingcrimson.shatter.KingCrimsonShatterPlan;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalState;
import rotp.core.api.temporal.TemporalSuspension.Action;
import rotp.core.api.temporal.TemporalSuspension.Phase;
import rotp.core.api.temporal.TemporalSuspensionInput.SlotIcons;
import rotp.core.powersystem.ability.AbilityId;

/** R773 TS-SUSPEND: a Swift re-entry comes in on settled ground, as the passive's erase does, and its slot art ships. */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonShatterEntryGameTests {
    private KingCrimsonShatterEntryGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_shatter_plan")
    public static void aSwiftReentryStartsSettledWithoutTheFlashWait(GameTestHelper helper) {
        int end = (int) Math.ceil(KingCrimsonShatterPlan.END_TICK);
        helper.assertTrue(!KingCrimsonShatterEntry.settled(false, false)
                        && KingCrimsonShatterEntry.waitTicks(false) == 4
                        && KingCrimsonShatterEntry.firstTick(false, 5) == 0
                        && KingCrimsonShatterEntry.firstTick(false, 20) == 2,
                "The key's own erase must keep its flash wait and its breaking from the start");
        helper.assertTrue(KingCrimsonShatterEntry.settled(true, false) && KingCrimsonShatterEntry.settled(false, true),
                "The passive's erase and a Swift re-entry must both come in settled");
        helper.assertTrue(KingCrimsonShatterEntry.waitTicks(true) == 0 && KingCrimsonShatterEntry.firstTick(true, 1) == end,
                "A settled erase must run from the end of the breaking on its first built tick");
        // the eraser's client as the sync payload leaves it: mode TIME_ERASE (1), kind ACTIVE (0)
        KingCrimsonTemporalState swift = new KingCrimsonTemporalState(true);
        swift.applyClientSnapshot(1, 100L, 300L, false, 0, true, 7L);
        KingCrimsonTemporalState full = new KingCrimsonTemporalState(true);
        full.applyClientSnapshot(1, 100L, 300L, false, 0, false, 6L);
        KingCrimsonTemporalState passive = new KingCrimsonTemporalState(true);
        passive.applyClientSnapshot(1, 100L, 300L, false, 1, false, 8L);
        KingCrimsonTemporalState skip = new KingCrimsonTemporalState(true);
        skip.applyClientSnapshot(2, 100L, 300L, false, 0, true, 9L);
        helper.assertTrue(KingCrimsonShatterEntry.settled(swift) && !KingCrimsonShatterEntry.settled(full)
                        && KingCrimsonShatterEntry.settled(passive) && !KingCrimsonShatterEntry.settled(skip),
                "The synced Swift flag must settle a key erase, and only an erase");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_shatter_plan")
    public static void theTimeEraseSlotArtIsShipped(GameTestHelper helper) {
        SlotIcons icons = SlotIcons.TIME_ERASE;
        for (ResourceLocation id : List.of(icons.temporaryCancel(), icons.temporaryCancelLocked(), icons.swift())) {
            String path = "/assets/" + id.getNamespace() + "/textures/ability/" + id.getPath() + ".png";
            helper.assertTrue(pngSize(path) == 32 * 65536 + 32, path + " must be a 32x32 icon");
        }
        helper.assertTrue(icons.temporaryCancel().getNamespace().equals(KingCrimsonAddon.MOD_ID)
                        && !icons.temporaryCancel().equals(icons.temporaryCancelLocked()),
                "The locked Temporary Cancel must have art of its own in King Crimson's namespace");
        helper.succeed();
    }

    // R773: every Cancel reads as resume; a donor skin with no End art keeps its own erase art (AbilityIconSprites)
    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_shatter_plan")
    public static void theEndShowsItsOwnArtAndEverySkinHasItsErase(GameTestHelper helper) {
        ResourceLocation end = KingCrimsonAddon.KING_CRIMSON_END_TIME_ERASE_ABILITY.get().createInstance(new AbilityId(null,
                ResourceLocation.fromNamespaceAndPath(KingCrimsonAddon.MOD_ID, "kingcrimson"), KingCrimsonEndTimeEraseAbility.NAME))
                .getSpriteId(null);
        helper.assertTrue(end.equals(ResourceLocation.fromNamespaceAndPath(KingCrimsonAddon.MOD_ID, KingCrimsonEndTimeEraseAbility.NAME))
                        && end.equals(SlotIcons.TIME_ERASE.spriteIdFor(Action.FINAL_CANCEL, Phase.ACTIVE)),
                "The End and the suspended erase's original Cancel must both show the End art: " + end);
        String skins = "/assets/" + KingCrimsonAddon.MOD_ID + "/stand_skins/";
        String ability = "/assets/" + KingCrimsonAddon.MOD_ID + "/textures/ability/";
        helper.assertTrue(pngSize(skins + "kingcrimson" + ability + end.getPath() + ".png") == 32 * 65536 + 32,
                "King Crimson's own skin must carry the 32x32 End art");
        for (char letter = 'a'; letter <= 'o'; letter++) {
            String erase = skins + "skin" + letter + ability + "kingcrimson_timeerase.png";
            helper.assertTrue(pngSize(erase) > 0, erase + " must stay, the skin's own Time Erase icon");
            // R773 TSS-12: its End (its pause face), its Temporary Cancel, locked or not, and its Swift follow the skin
            for (ResourceLocation id : List.of(SlotIcons.TIME_ERASE.finalCancel(), SlotIcons.TIME_ERASE.temporaryCancel(),
                    SlotIcons.TIME_ERASE.temporaryCancelLocked(), SlotIcons.TIME_ERASE.swift())) {
                String own = skins + "skin" + letter + ability + id.getPath() + ".png";
                helper.assertTrue(pngSize(own) == 32 * 65536 + 32, own + " must be the skin's own 32x32 icon");
            }
        }
        helper.succeed();
    }

    private static int pngSize(String path) {
        try (InputStream in = KingCrimsonShatterEntryGameTests.class.getResourceAsStream(path)) {
            if (in == null) {
                return -1;
            }
            DataInputStream data = new DataInputStream(in);
            data.skipNBytes(16);
            return data.readInt() * 65536 + data.readInt();
        } catch (IOException e) {
            return -1;
        }
    }
}
