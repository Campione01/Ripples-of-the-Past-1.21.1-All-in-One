package rotp.addons.rokakaka;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

import javax.annotation.Nullable;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudFrameState;
import rotp.core.client.ui.hud_layout.HudPacker;
import rotp.core.client.ui.hud_layout.HudRef;
import rotp.core.client.ui.hud_layout.HudSpec;

/**
 * The Rokakaka HUD elements in the core HUD layout, packed with the core's own packer from the specs the game
 * registers. A dedicated server cannot load the attack indicator option, so the frames here leave it unset and only
 * the stacks that never read it are packed; the crosshair and right-hand hotbar stacks are checked at their default
 * boxes, which the core packer only moves further from vanilla's boxes.
 */
@GameTestHolder(RokakakaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HudLayoutGameTests {
    private HudLayoutGameTests() {}

    /** The core contract's text widths: 6 per ASCII glyph, 9 per CJK glyph. */
    private static final ToIntFunction<Component> WIDTH =
            text -> text.getString().codePoints().map(c -> c < 0x2E80 ? 6 : 9).sum();
    private static final int[][] SIZES = {{768, 480, 5}, {640, 400, 2}};
    // the longest texts each element shows: English fallbacks and Chinese wording of about the length FE will use
    private static final Component BRAIN = Component.literal("腦部石化 5/5");
    private static final Component PAIRING_ZH = Component.literal("壁之眼共鳴 2.0 秒");
    private static final Component PAIRING_EN = Component.literal("Wall Eyes resonance 2.0 s");
    private static final Component NO_CONTACT = Component.literal("No contact");
    private static final Component LONGEST_NAME = Component.literal("MMMMMMMMMMMMMMMM");
    private static final Component MOB_NAME = Component.literal("Higashikata Josuke of the Wall Eyes");

    private static HudFrameState frame(int[] size, boolean rightArm, boolean offhand, int beneficial, int harmful,
                                       int bosses, int left, int right) {
        return new HudFrameState(size[0], size[1], size[2], rightArm, null, left, right, offhand, false, beneficial,
                harmful, false, bossBars(bosses, size[0], size[1]), WIDTH);
    }

    /** Where vanilla's BossHealthOverlay draws {@code count} bars: from y 12 every 19, each title 9 above its bar. */
    @Nullable
    private static HudBox bossBars(int count, int width, int height) {
        HudBox bars = null;
        int nameWidth = WIDTH.applyAsInt(Component.literal("Ender Dragon"));
        for (int i = 0, y = 12; i < count && y < height / 3; i++, y += 19) {
            HudBox bar = new HudBox(width / 2 - 91, y, 182, 5).union(new HudBox(width / 2 - nameWidth / 2, y - 9,
                    nameWidth, 9));
            bars = bars == null ? bar : bars.union(bar);
        }
        return bars;
    }

    private static HudSpec spec(String id, @Nullable Component text) {
        return RokakakaHudSpecs.spec(id, () -> true, () -> text, () -> text, null);
    }

    private static Map<String, HudBox> pack(HudFrameState frame, List<HudSpec> specs) {
        return HudPacker.pack(frame, specs, spec -> true, id -> false).packed();
    }

    private static boolean onScreen(HudBox box, HudFrameState frame) {
        return !box.isEmpty() && box.x() >= 0 && box.y() >= 0 && box.right() <= frame.width()
                && box.bottom() <= frame.height();
    }

    /** The disease badge stays at y 6 under the right edge and moves below vanilla's effect icons when they show. */
    @GameTest(template = "empty")
    public static void badgeKeepsUnderTheEffectIcons(GameTestHelper test) {
        int[][] effects = {{0, 0}, {1, 0}, {3, 0}, {8, 0}, {0, 1}, {3, 2}, {8, 8}};
        for (int[] size : SIZES) {
            for (int[] icons : effects) {
                var frame = frame(size, true, false, icons[0], icons[1], 0, 49, 49);
                var badge = spec(RokakakaHudSpecs.BADGE, null);
                HudBox at = pack(frame, List.of(badge)).get(badge.id());
                HudBox rows = frame.ref(HudRef.EFFECTS);
                String where = icons[0] + "+" + icons[1] + " effects at " + size[0] + "x" + size[1];
                test.assertTrue(at != null && onScreen(at, frame) && !at.overlaps(rows),
                        "The badge at " + at + " covers the effect icons " + rows + " with " + where);
                test.assertTrue(icons[0] + icons[1] > 0 || at.y() == 6 && at.x() == size[0] - 34,
                        "The badge left its place without effects: " + at);
                test.assertTrue(at.bottom() <= 80, "The badge drifts down the screen with " + where + ": " + at);
            }
        }
        test.succeed();
    }

    /** The mini figure sits 7 right of the hotbar (418 of 640) and moves past an off-hand slot drawn there. */
    @GameTest(template = "empty")
    public static void figureClearsTheHotbarSide(GameTestHelper test) {
        for (int[] size : SIZES) {
            var right = frame(size, true, true, 0, 0, 0, 49, 49);
            HudBox hotbar = right.ref(HudRef.HOTBAR);
            HudBox home = RokakakaHudSpecs.figure(right, BRAIN);
            test.assertTrue(home.x() == size[0] / 2 + 98 && home.bottom() == size[1] - 4 && !home.overlaps(hotbar)
                    && onScreen(home, right), "The figure left its 2.3 place: " + home);
            // left-handed with an item in the off hand: vanilla draws the off-hand slot right of the hotbar
            var left = frame(size, false, true, 0, 0, 0, 49, 49);
            var figure = spec(RokakakaHudSpecs.FIGURE, BRAIN);
            HudBox at = pack(left, List.of(figure)).get(figure.id());
            HudBox slot = left.ref(HudRef.HOTBAR_OFF);
            test.assertTrue(at != null && !at.overlaps(slot) && at.x() >= slot.right() && onScreen(at, left),
                    "The figure at " + at + " covers the off-hand slot " + slot);
            var empty = frame(size, false, false, 0, 0, 0, 49, 49);
            HudBox stays = pack(empty, List.of(figure)).get(figure.id());
            test.assertTrue(stays.x() == size[0] / 2 + 98, "The figure moved with nothing beside the hotbar: " + stays);
        }
        test.succeed();
    }

    /**
     * The owner's screen (3840x2400 at GUI scale 5 is 768x480) and the 640x400 of the suggestions: every element shown
     * at once, in Chinese and English, inside the screen, clear of each other and of vanilla's boxes, its text unclipped.
     */
    @GameTest(template = "empty")
    public static void everythingFitsTheOwnersScreen(GameTestHelper test) {
        int[][] columns = {{49, 49}, {59, 49}, {69, 59}};
        for (int[] size : SIZES) {
            for (int[] status : columns) {
                for (int bosses : new int[] {0, 1, 3}) {
                    for (boolean chinese : new boolean[] {true, false}) {
                        check(test, frame(size, true, false, 3, 2, bosses, status[0], status[1]), chinese);
                    }
                }
            }
        }
        test.succeed();
    }

    private static void check(GameTestHelper test, HudFrameState frame, boolean chinese) {
        Component pairing = chinese ? PAIRING_ZH : PAIRING_EN;
        Map<String, HudBox> boxes = new HashMap<>();
        boxes.put(RokakakaHudSpecs.BADGE,
                pack(frame, List.of(spec(RokakakaHudSpecs.BADGE, null))).get(RokakakaHudSpecs.BADGE));
        boxes.put(RokakakaHudSpecs.FIGURE, RokakakaHudSpecs.figure(frame, BRAIN));
        boxes.put(RokakakaHudSpecs.PAIRING, RokakakaHudSpecs.pairing(frame, pairing));
        boxes.put(RokakakaHudSpecs.CONTACT, RokakakaHudSpecs.contact(frame, null));
        String where = frame.width() + "x" + frame.height() + " status " + frame.leftHeight() + "/"
                + frame.rightHeight() + (chinese ? " zh" : " en") + " boss " + frame.ref(HudRef.BOSS_BARS);

        int lh = Math.max(frame.leftHeight(), frame.rightHeight());
        List<HudBox> vanilla = new ArrayList<>(List.of(frame.ref(HudRef.HOTBAR), frame.ref(HudRef.XP_SLOT),
                frame.ref(HudRef.ACTION_BAR), frame.ref(HudRef.CROSSHAIR), frame.ref(HudRef.EFFECTS),
                frame.ref(HudRef.BOSS_BARS), new HudBox(frame.width() / 2 - 91, frame.height() - lh, 182, lh - 29)));
        for (var entry : boxes.entrySet()) {
            HudBox box = entry.getValue();
            test.assertTrue(box != null && onScreen(box, frame), entry.getKey() + " is off the screen at " + where);
            for (HudBox other : vanilla) {
                test.assertFalse(box.overlaps(other), entry.getKey() + " " + box + " covers vanilla " + other + " at "
                        + where);
            }
        }
        // the pairing and contact bars share a place and never show together
        List<List<String>> together = List.of(
                List.of(RokakakaHudSpecs.BADGE, RokakakaHudSpecs.FIGURE, RokakakaHudSpecs.PAIRING),
                List.of(RokakakaHudSpecs.BADGE, RokakakaHudSpecs.FIGURE, RokakakaHudSpecs.CONTACT));
        for (var shown : together) {
            for (int i = 0; i < shown.size(); i++) {
                for (int j = i + 1; j < shown.size(); j++) {
                    test.assertFalse(boxes.get(shown.get(i)).overlaps(boxes.get(shown.get(j))),
                            shown.get(i) + " and " + shown.get(j) + " overlap at " + where);
                }
            }
        }
        // no text is cut: the countdown keeps its 91 strip, the contact line 19 for the fruit beside a 16-letter name
        test.assertTrue(WIDTH.applyAsInt(pairing) <= boxes.get(RokakakaHudSpecs.PAIRING).w()
                && RokakakaHudSpecs.BAR_WIDTH <= boxes.get(RokakakaHudSpecs.PAIRING).w(),
                "The countdown clips its words or its bar at " + where);
        test.assertTrue(WIDTH.applyAsInt(LONGEST_NAME) <= boxes.get(RokakakaHudSpecs.CONTACT).w() - 19
                && WIDTH.applyAsInt(NO_CONTACT) <= RokakakaHudSpecs.contact(frame, NO_CONTACT).w() - 19,
                "The contact line clips a player's name at " + where);
    }

    /**
     * Plan E (owner 2026-12-13): no strip or box behind any words. Each default box is its icon and text, or the 91 px
     * boss-bar strip under the countdown, and nothing more, so packing keeps no empty paper free around it; centred,
     * and a longer contact name than a player's is clipped rather than widening the line.
     */
    @GameTest(template = "empty")
    public static void boxesHoldOnlyTheirWords(GameTestHelper test) {
        for (int[] size : SIZES) {
            var frame = frame(size, true, false, 0, 0, 0, 49, 49);
            String at = " at " + size[0] + "x" + size[1] + ": ";
            for (boolean chinese : new boolean[] {true, false}) {
                Component pairing = chinese ? PAIRING_ZH : PAIRING_EN;
                HudBox count = RokakakaHudSpecs.pairing(frame, pairing);
                test.assertTrue(count.w() == Math.max(91, WIDTH.applyAsInt(pairing)) && count.h() == 16
                        && centred(count, frame), "The countdown is more than its words and strip" + at + count);
            }
            HudBox none = RokakakaHudSpecs.contact(frame, NO_CONTACT);
            HudBox widest = RokakakaHudSpecs.contact(frame, null);
            HudBox mob = RokakakaHudSpecs.contact(frame, MOB_NAME);
            test.assertTrue(none.w() == 19 + WIDTH.applyAsInt(NO_CONTACT) && none.h() == 16 && centred(none, frame)
                    && widest.w() == 19 + WIDTH.applyAsInt(LONGEST_NAME) && mob.w() == widest.w(),
                    "The contact line is not the fruit and the name" + at + none + " " + widest + " " + mob);
        }
        test.succeed();
    }

    private static boolean centred(HudBox box, HudFrameState frame) {
        return box.x() == frame.width() / 2 - box.w() / 2;
    }
}
