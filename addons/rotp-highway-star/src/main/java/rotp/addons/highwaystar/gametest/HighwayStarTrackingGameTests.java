package rotp.addons.highwaystar.gametest;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;
import javax.imageio.ImageIO;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.sounds.SoundSource;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.highwaystar.HighwayStarAddon;
import rotp.addons.highwaystar.client.TrackingLayout;
import rotp.addons.highwaystar.network.HighwayStarPayloads.TrackTargetPayload;
import rotp.core.client.ui.hamonkit.HamonColors;
import rotp.core.client.ui.hamonkit.HamonGrain;
import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonTheme;

/**
 * R775: the tracking page in the Hamon window. On every screen size its search field, its six filter tabs and its grid
 * stay inside the window apart from each other, the grid clear of the scroll bar; every creature's slot can be scrolled
 * into sight and clicked, and only a slot takes a click: not a gap, the empty end of the last row, the scroll bar, the
 * tabs or a slot scrolled up out of the grid. The window is the slate of the owner's approved sheet and its words read
 * on it.
 */
@GameTestHolder(HighwayStarAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HighwayStarTrackingGameTests {
    private static final int TABS = 6;
    private static final int[][] SCREENS = {{768, 480}, {640, 400}, {427, 240}, {320, 240}, {1920, 1080}};
    /** The approved sheet's swatches of Highway Star: frame, inside, accent, text. */
    private static final String SHEET = "E6E4F0 3D3A4C 8470FF FFFFFF";

    private HighwayStarTrackingGameTests() {}

    @GameTest(template = "empty", templateNamespace = HighwayStarAddon.MOD_ID, batch = "hsTrackingVoice", timeoutTicks = 40)
    public static void remoteTrackingHasOnePrivateVoiceAndOnePhysicalVoice(GameTestHelper helper) {
        RoomTestScene.run(helper, scene -> {
            var owner = scene.player();
            var witness = scene.player();
            var power = scene.grant(owner.player);
            power.skipProgression();
            scene.check(power.getPowerType().summon(owner.player, power), "Need a summoned Highway Star");
            var stand = power.getSummonedStandEntity();
            stand.setManuallyControlled(true);
            RoomTestScene.move(stand, owner.player.position().add(0, 20, 0));
            var target = witness.player.getUUID();
            owner.player.getData(HighwayStarAddon.SMELL_TARGETS).addTarget(target);
            NetworkRegistry.handleModdedPayload(owner.player.connection,
                    new ServerboundCustomPayloadPacket(new TrackTargetPayload(target)));
            scene.check(owner.trackingVoices().size() == 1
                    && owner.trackingVoices().getFirst() instanceof ClientboundSoundEntityPacket own
                    && own.getId() == owner.player.getId() && own.getSource() == SoundSource.VOICE
                    && own.getVolume() == 1 && own.getPitch() == 1, "The controller needs one private copy");
            scene.check(witness.trackingVoices().size() == 1
                    && witness.trackingVoices().getFirst() instanceof ClientboundSoundPacket nearby
                    && nearby.getSource() == SoundSource.VOICE && nearby.getVolume() == 1 && nearby.getPitch() == 1
                    && owner.player.distanceToSqr(nearby.getX(), nearby.getY(), nearby.getZ()) < 1,
                    "The witness needs one physical copy at the user");
            scene.finish();
        });
    }

    @GameTest(template = "empty", templateNamespace = HighwayStarAddon.MOD_ID, timeoutTicks = 20)
    public static void theTrackingGridFitsItsWindowAndOnlyASlotTakesAClick(GameTestHelper helper) {
        List<String> wrong = new ArrayList<>();
        for (int[] screen : SCREENS) {
            for (int count : new int[] {0, 1, 7, 10, 23, 70, 141}) {
                check(wrong, screen[0], screen[1], count);
            }
        }
        TrackingLayout owner = TrackingLayout.of(640, 400, TABS, 45);
        if (owner.window().width() != HamonLayout.WIDTH || owner.window().height() != HamonLayout.HEIGHT
                || owner.columns() < 10) {
            wrong.add("640x400: the window is " + owner.window() + " with " + owner.columns() + " columns, not the full "
                    + HamonLayout.WIDTH + "x" + HamonLayout.HEIGHT + " with 10");
        }
        helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong.subList(0, Math.min(8, wrong.size())))
                + (wrong.size() > 8 ? " (" + wrong.size() + " in all)" : ""));
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = HighwayStarAddon.MOD_ID, timeoutTicks = 20)
    public static void theWindowIsHighwayStarsSlateAndItsWordsRead(GameTestHelper helper) {
        String color = json("stand_skins/highway_star/skin.json").get("color").getAsString();
        HamonTheme.Spec spec = HamonTheme.spec(Integer.parseInt(color.substring(1), 16),
                json("ui_themes/" + HighwayStarAddon.HIGHWAY_STAR.getId().getPath() + ".json"));
        helper.assertTrue(spec.tile().equals(HamonTheme.pattern("slate")) && spec.tinted()
                        && spec.grain() == HamonGrain.SLATE,
                "the inside is " + spec.tile() + " and the frame's grain " + spec.grain() + ", not slate");
        HamonTheme theme = theme(spec);
        String drawn = String.format("%06X %06X %06X %06X", theme.frame(), theme.main, spec.accent(), theme.text);
        helper.assertTrue(drawn.equals(SHEET),
                "frame, inside, accent and text are " + drawn + ", the sheet's " + SHEET);
        helper.assertTrue(HamonColors.contrastOnBody(HamonTheme.TITLE, theme.frame(), spec.grain().worst()) >= 4.5,
                "the title does not read on the frame");
        for (int words : new int[] {theme.text, theme.soft, theme.heading, theme.good, theme.wait, theme.bad}) {
            double worst = HamonColors.worstContrast(words, theme.tones());
            helper.assertTrue(worst >= 4.5, String.format("#%06X reads at %.2f on the slate", words, worst));
        }
        helper.succeed();
    }

    @Nullable
    private static JsonObject json(String asset) {
        Path path = file(HighwayStarAddon.MOD_ID, asset);
        if (!Files.exists(path)) {
            return null;
        }
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
        catch (IOException e) {
            throw new IllegalStateException("Could not read " + asset, e);
        }
    }

    /** The theme as the client makes it: the spec over its tile's pixels. */
    private static HamonTheme theme(HamonTheme.Spec spec) {
        try (InputStream in = Files.newInputStream(file(spec.tile().getNamespace(), spec.tile().getPath()))) {
            BufferedImage tile = ImageIO.read(in);
            int width = tile.getWidth();
            return new HamonTheme(spec, tile.getRGB(0, 0, width, tile.getHeight(), null, 0, width), width);
        }
        catch (IOException e) {
            throw new IllegalStateException("Could not read the window's tile " + spec.tile(), e);
        }
    }

    private static Path file(String namespace, String asset) {
        return ModList.get().getModFileById(namespace).getFile()
                .findResource(("assets/" + namespace + "/" + asset).split("/"));
    }

    private static void check(List<String> wrong, int width, int height, int count) {
        TrackingLayout layout = TrackingLayout.of(width, height, TABS, count);
        String at = width + "x" + height + " with " + count + ": ";
        HamonLayout.Box inside = layout.inside();
        if (layout.fieldX() < inside.x() || layout.fieldX() + layout.fieldWidth() > inside.right()
                || layout.fieldY() < inside.y() || layout.tabY() < layout.fieldY() + TrackingLayout.CONTROL) {
            wrong.add(at + "the search field leaves the inside or runs into the tabs");
        }
        int lastTab = layout.tabX(TABS - 1) + layout.tabWidth();
        if (layout.tabWidth() < 24 || lastTab > inside.right() - TrackingLayout.PAD
                || layout.tabX(1) < layout.tabX(0) + layout.tabWidth()) {
            wrong.add(at + "the tabs overlap, leave the inside or are too narrow to read");
        }
        if (layout.top() < layout.tabY() + TrackingLayout.CONTROL || layout.bottom() > inside.bottom()
                || layout.viewport() < 2 * TrackingLayout.PITCH) {
            wrong.add(at + "the grid runs into the tabs, leaves the inside or shows under two rows");
        }
        int gridRight = layout.left() + layout.gridWidth();
        if (layout.left() < inside.x() || gridRight > layout.scrollX() - TrackingLayout.BAR_GAP
                || layout.scrollX() + HamonLayout.SCROLL_BAR_WIDTH > inside.right() || layout.columns() < 7) {
            wrong.add(at + "the grid of " + layout.columns() + " columns reaches the scroll bar or the inside's edge");
        }
        double max = layout.maxScroll();
        for (int i = 0; i < count; i++) {
            double scroll = Math.max(0, Math.min(max, layout.cellY(i, 0) - layout.top()));
            int x = layout.cellX(i);
            int y = layout.cellY(i, scroll);
            if (y < layout.top() || y + TrackingLayout.SLOT > layout.bottom() + 0.5) {
                wrong.add(at + "creature " + i + " cannot be scrolled whole into sight");
                continue;
            }
            if (layout.cellAt(x + TrackingLayout.SLOT / 2.0, y + TrackingLayout.SLOT / 2.0, scroll) != i
                    || layout.cellAt(x, y, scroll) != i
                    || layout.cellAt(x + TrackingLayout.SLOT - 0.5, y + TrackingLayout.SLOT - 0.5, scroll) != i) {
                wrong.add(at + "creature " + i + "'s slot does not take its click");
            }
            if (layout.cellAt(x + TrackingLayout.SLOT + 0.5, y + 4, scroll) != -1
                    || layout.cellAt(x + 4, y + TrackingLayout.SLOT + 0.5, scroll) != -1) {
                wrong.add(at + "the gap after creature " + i + " takes a click");
            }
        }
        if (count > 0 && count % layout.columns() != 0) {
            int y = layout.cellY(count, max);
            if (layout.cellAt(layout.cellX(count) + 4, y + 4, max) != -1) {
                wrong.add(at + "the empty end of the last row takes a click");
            }
        }
        if (count > 0) {
            int top = layout.top();
            if (layout.cellAt(layout.scrollX() + 2, top + 4, 0) != -1
                    || layout.cellAt(layout.tabX(0) + 4, layout.tabY() + 4, 0) != -1
                    || layout.cellAt(layout.cellX(0) + 4, top - 2, 0) != -1) {
                wrong.add(at + "the scroll bar, a tab or the room above the grid takes a click");
            }
            if (max >= TrackingLayout.PITCH && layout.cellAt(layout.cellX(0) + 4, top - 2, max) != -1) {
                wrong.add(at + "a slot scrolled up out of the grid takes a click");
            }
        }
        if (count == 0 && max != 0) {
            wrong.add(at + "an empty grid scrolls");
        }
    }
}
