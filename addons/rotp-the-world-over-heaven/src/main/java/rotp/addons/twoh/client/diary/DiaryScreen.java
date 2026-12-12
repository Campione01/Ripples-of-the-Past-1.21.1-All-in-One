package rotp.addons.twoh.client.diary;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;

import rotp.addons.twoh.HeavenPlace;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohAscensionRequirements;
import rotp.addons.twoh.client.TwohStands;
import rotp.addons.twoh.client.diary.DiaryNotes.Facts;
import rotp.addons.twoh.client.diary.DiaryNotes.Stage;
import rotp.addons.twoh.client.diary.DiaryProse.Kind;
import rotp.addons.twoh.client.diary.DiaryProse.Reading;
import rotp.addons.twoh.client.diary.ProseLayout.Ink;
import rotp.addons.twoh.client.diary.ProseLayout.Laid;
import rotp.addons.twoh.client.diary.ProseLayout.Piece;
import rotp.addons.twoh.client.overwrite.DimensionNames;
import rotp.core.api.sinner.SinnerQuotas;
import rotp.core.api.sinner.SinnerSoulLedger;
import rotp.core.config.client.screen.PaperKit;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * DIO's Diary as an open book of eight pages shown two at a time, kept as plain records (owner, 2026-12-03, diary
 * v5): each page a list ({@link DiaryProse}), one record a paragraph ("Label: value."), a record met in dark ink and
 * one unmet in faint ink that still reads as a hint; the manga's notes as they are. The mouse over a record that has a
 * voice line darkens it a little; a right click plays the line.
 * The pages turn by a click on a page's outer edge (an arrow and a folded corner show where there is more; each page
 * carries its number), the arrow keys or the wheel. The nether star placed in the diary sits in the binding. Over
 * Heaven reads the server's snapshot ({@link DiaryState}); Whitesnake reads Way to Heaven's own state. Read-only: it
 * sends nothing to the server.
 * <p>
 * The book is laid out in its own units and drawn at a whole number of screen pixels per unit, the largest that fits
 * the window and is no larger than the GUI scale, so the font and the paper stay crisp at every size.
 */
public class DiaryScreen extends Screen {
    static final int BOOK_W = 424;
    static final int BOOK_H = 316;
    static final int PAGE_W = 200;
    static final int PAGE_H = 300;
    static final int PAGE_Y = 8;
    static final int LEFT_X = 8;
    static final int RIGHT_X = 216;
    static final int SPREADS = 4;
    /** The outer strip of a page a click turns it by. */
    static final int EDGE = 26;
    static final int EAR = 9;

    /** The ink: met, unmet (3.3:1 on the paper; readable at the owner's 4K, GUI 5, unicode font), struck. */
    static final int DARK = 0xFF2A1C16;
    static final int FAINT = 0xFF8E7860;
    static final int STRUCK = 0xFF806A56;
    /** The same a little deeper, under the mouse. */
    static final int DARK_HOVER = 0xFF140C08;
    static final int FAINT_HOVER = 0xFF6E5A46;
    static final int COVER = 0xFF46222C;
    static final int COVER_DARK = 0xFF28181C;
    static final int SPINE = 0xFF1E1416;
    static final int GOLD = 0xFFB0801E;
    static final int RIM = 0xFF967446;
    static final int EAR_BACK = 0xFFCFB584;
    static final int EAR_BACK_HOVER = 0xFFBA9A66;
    /** The phrase-done mark in the lang text, drawn as the paper glyph in its place. */
    private static final String DONE_MARK = "✓";
    /** The core's paper glyph sheet (PaperUi.GLYPHS: 72 x 72, cells of 9; ARROW at column 7 of row 0). */
    private static final ResourceLocation PAPER_GLYPHS =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "textures/gui/settings/glyphs.png");
    /** The Whitesnake line's Stands as their own add-ons name them, with the English name when one is absent. */
    private static final String[] STAGE_FALLBACK = {"Whitesnake", "C-Moon", "Made in Heaven"};

    private final InteractionHand hand;
    private final Item item;
    private final DiaryPath path;
    private int spread;
    private int unitPx = 1;
    private double guiScale = 1;
    private int leftPx;
    private int topPx;
    private double mouseBx;
    private double mouseBy;
    /** This frame's two pages, as laid. */
    private final Laid[] laid = new Laid[2];

    public DiaryScreen(InteractionHand hand, Item item, DiaryPath path) {
        super(Component.translatable("gui.rotp_twoh.diary.title"));
        this.hand = hand;
        this.item = item;
        this.path = path;
    }

    private static ResourceLocation sprite(String name) {
        return ResourceLocation.fromNamespaceAndPath(TheWorldOverHeavenAddon.MOD_ID, "diary/" + name);
    }

    InteractionHand hand() {
        return hand;
    }

    private ItemStack diary() {
        if (minecraft == null || minecraft.player == null) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = minecraft.player.getItemInHand(hand);
        return stack.is(item) ? stack : ItemStack.EMPTY;
    }

    private boolean whitesnake() {
        return path == DiaryPath.WHITESNAKE;
    }

    @Override
    protected void init() {
        Window window = minecraft.getWindow();
        guiScale = window.getGuiScale();
        int fit = Math.min((window.getWidth() - 16) / BOOK_W, (window.getHeight() - 16) / BOOK_H);
        unitPx = Math.max(1, Math.min(fit, (int) Math.floor(guiScale)));
        leftPx = (window.getWidth() - BOOK_W * unitPx) / 2;
        topPx = (window.getHeight() - BOOK_H * unitPx) / 2;
        ItemStack diary = diary();
        if (whitesnake()) {
            DiaryVoice.friend();
        }
        else if (!diary.isEmpty() && SinnerSoulLedger.effective(diary) == 0) {
            DiaryVoice.intro();
        }
        onSpreadShown();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        DiaryVoice.stop();
        super.removed();
    }

    private void turn(int by) {
        int next = Math.max(0, Math.min(SPREADS - 1, spread + by));
        if (next != spread) {
            spread = next;
            DiaryVoice.stop();
            minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                    net.minecraft.sounds.SoundEvents.BOOK_PAGE_TURN, 1F));
            onSpreadShown();
        }
    }

    private void onSpreadShown() {
        if (spread == SPREADS - 1) {
            DiaryVoice.pageShown(7, DiaryNotes.autoPlay(path, 1, 5));
            DiaryVoice.pageShown(8, DiaryNotes.autoPlay(path, 6, 10));
        }
    }

    // ---------------------------------------------------------------------------------------------- input
    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_RIGHT || key == GLFW.GLFW_KEY_PAGE_DOWN) {
            turn(1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_PAGE_UP) {
            turn(-1);
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0) {
            turn(scrollY < 0 ? 1 : -1);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double bx = toBookX(mouseX);
        double by = toBookY(mouseY);
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            int note = noteAt(bx, by);
            if (note > 0) {
                DiaryVoice.line(note);
                return true;
            }
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            if (onEdge(bx, by, false) && spread > 0) {
                turn(-1);
                return true;
            }
            if (onEdge(bx, by, true) && spread < SPREADS - 1) {
                turn(1);
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /** The outer strip of the left page ({@code right} false) or of the right page. */
    static boolean onEdge(double bx, double by, boolean right) {
        if (by < PAGE_Y || by >= PAGE_Y + PAGE_H) {
            return false;
        }
        return right ? bx >= RIGHT_X + PAGE_W - EDGE && bx < RIGHT_X + PAGE_W : bx >= LEFT_X && bx < LEFT_X + EDGE;
    }

    /** The line of the sentence under the point, 0 for none: a sentence with a line answers its whole width. */
    private int noteAt(double bx, double by) {
        for (int side = 0; side < 2; side++) {
            Laid page = laid[side];
            if (page == null) {
                continue;
            }
            int px = side == 0 ? LEFT_X : RIGHT_X;
            for (Piece p : page.pieces()) {
                if (p.note() > 0 && bx >= px + p.x() && bx < px + p.x() + p.w() && by >= PAGE_Y + p.y() - 1
                        && by < PAGE_Y + p.y() + 10) {
                    return p.note();
                }
            }
        }
        return 0;
    }

    private double toBookX(double mouseX) {
        return (mouseX * guiScale - leftPx) / unitPx;
    }

    private double toBookY(double mouseY) {
        return (mouseY * guiScale - topPx) / unitPx;
    }

    // ---------------------------------------------------------------------------------------------- drawing
    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        ItemStack diary = diary();
        if (diary.isEmpty()) {
            onClose();
            return;
        }
        mouseBx = toBookX(mouseX);
        mouseBy = toBookY(mouseY);
        Reading reading = reading(diary);
        DiaryProse.Lang lang = new DiaryProse.Lang() {
            @Override
            public String t(String key, Object... args) {
                return I18n.get(key, args);
            }

            @Override
            public boolean has(String key) {
                return I18n.exists(key);
            }
        };
        // the souls counted as the page's language counts them (coordinator, 2026-12-03, G6)
        Tally tally = Tally.of(minecraft.getLanguageManager().getSelected());
        for (int side = 0; side < 2; side++) {
            int page = 2 * spread + 1 + side;
            laid[side] = ProseLayout.layout(DiaryProse.page(page, reading, lang), font::width, tally, 7L * page + 4);
        }
        int hovered = noteAt(mouseBx, mouseBy);
        g.pose().pushPose();
        g.pose().translate(leftPx / guiScale, topPx / guiScale, 0);
        float s = (float) (unitPx / guiScale);
        g.pose().scale(s, s, 1F);
        drawBook(g);
        for (int side = 0; side < 2; side++) {
            int px = side == 0 ? LEFT_X : RIGHT_X;
            RenderSystem.enableBlend();
            g.blitSprite(sprite("page_" + (2 * spread + 1 + side)), px, PAGE_Y, PAGE_W, PAGE_H);
            RenderSystem.disableBlend();
            drawPage(g, laid[side], px, hovered, tally, 7L * (2 * spread + 1 + side));
        }
        if (spread > 0) {
            ear(g, LEFT_X, false, onEdge(mouseBx, mouseBy, false));
            arrow(g, false, onEdge(mouseBx, mouseBy, false));
        }
        if (spread < SPREADS - 1) {
            ear(g, RIGHT_X, true, onEdge(mouseBx, mouseBy, true));
            arrow(g, true, onEdge(mouseBx, mouseBy, true));
        }
        for (int side = 0; side < 2; side++) {
            String number = (2 * spread + 1 + side) + " / " + DiaryProse.PAGES;
            int px = side == 0 ? LEFT_X : RIGHT_X;
            g.drawString(font, number, px + (PAGE_W - font.width(number)) / 2, PAGE_Y + PAGE_H - 11, FAINT, false);
        }
        ItemStack star = DiaryBackend.star(diary);
        boolean starShown = spread == 0 && !star.isEmpty() && !whitesnake();
        int sx = LEFT_X + PAGE_W - 8;
        int sy = PAGE_Y + 236;
        if (starShown) {
            g.renderItem(star, sx, sy);
        }
        g.pose().popPose();
        if (starShown && mouseBx >= sx && mouseBx < sx + 16 && mouseBy >= sy && mouseBy < sy + 16) {
            g.renderTooltip(font, star, mouseX, mouseY);
        }
    }

    private void drawBook(GuiGraphics g) {
        g.fill(0, 0, BOOK_W, BOOK_H, COVER_DARK);
        g.fill(1, 1, BOOK_W - 1, BOOK_H - 1, COVER);
        // gold corner fittings, as on the diary's own icon
        int[][] corners = {{2, 2, 1, 1}, {BOOK_W - 3, 2, -1, 1}, {2, BOOK_H - 3, 1, -1}, {BOOK_W - 3, BOOK_H - 3, -1, -1}};
        for (int[] c : corners) {
            for (int i = 0; i < 4; i++) {
                px(g, c[0] + i * c[2], c[1], GOLD);
                px(g, c[0], c[1] + i * c[3], GOLD);
            }
        }
        g.fill(LEFT_X + PAGE_W, PAGE_Y - 2, RIGHT_X, PAGE_Y + PAGE_H + 2, SPINE);
    }

    private static void px(GuiGraphics g, int x, int y, int colour) {
        g.fill(x, y, x + 1, y + 1, colour);
    }

    private void drawPage(GuiGraphics g, Laid page, int px, int hovered, Tally tally, long seed) {
        for (Piece p : page.pieces()) {
            boolean hot = hovered > 0 && p.note() == hovered;
            int colour = switch (p.ink()) {
                case DARK -> hot ? DARK_HOVER : DARK;
                case FAINT -> hot ? FAINT_HOVER : FAINT;
                case STRUCK -> STRUCK;
            };
            int x = px + p.x();
            int y = PAGE_Y + p.y();
            if (p.tally() > 0) {
                for (int[] b : tally.strokes(p.tally(), seed + p.x() * 31L + p.y())) {
                    g.fill(x + b[0], y + b[1], x + b[2], y + b[3], colour);
                }
                continue;
            }
            int mark = p.text().indexOf(DONE_MARK);
            if (mark >= 0) {
                // the done mark is the paper style's own check, not the font's (a pack without Unifont boxes it)
                String before = p.text().substring(0, mark);
                g.drawString(font, before, x, y, colour, false);
                int gx = x + font.width(before);
                PaperKit.glyph(g, PaperKit.Glyph.CHECK, gx, y - 1, colour);
                g.drawString(font, p.text().substring(mark + DONE_MARK.length()), gx + font.width(DONE_MARK), y,
                        colour, false);
            }
            else {
                g.drawString(font, p.text(), x, y, colour, false);
            }
            if (p.ink() == Ink.STRUCK) {
                strike(g, x - 1, x + p.w() + 1, y + 4, hot ? DARK_HOVER : DARK);
            }
        }
    }

    /** A pen stroke through a word: a pixel up for its middle third, as a hand draws it. */
    private static void strike(GuiGraphics g, int x0, int x1, int y, int colour) {
        int third = Math.max(1, (x1 - x0) / 3);
        g.fill(x0, y, x0 + third, y + 1, colour);
        g.fill(x0 + third, y - 1, x1 - third, y, colour);
        g.fill(x1 - third, y, x1, y + 1, colour);
    }

    /** The folded corner of a page with more pages behind it, on its outer bottom corner. */
    private static void ear(GuiGraphics g, int px, boolean right, boolean hot) {
        int x0 = right ? px + PAGE_W - EAR - 1 : px + 1;
        int y0 = PAGE_Y + PAGE_H - EAR - 1;
        for (int j = 0; j < EAR; j++) {
            for (int i = 0; i < EAR; i++) {
                boolean folded = right ? i + j >= EAR - 1 : i <= j;
                if (folded) {
                    px(g, x0 + i, y0 + j, hot ? EAR_BACK_HOVER : EAR_BACK);
                }
            }
        }
        for (int k = 0; k < EAR; k++) {
            px(g, x0 + (right ? EAR - 1 - k : k), y0 + k, RIM);
        }
    }

    /**
     * The way to turn, beside the folded corner: the core paper style's arrow (its glyph sheet's ARROW cell, as
     * PaperKit.glyph draws it), mirrored on the left page; darker while the click strip is under the mouse.
     */
    private static void arrow(GuiGraphics g, boolean forward, boolean hot) {
        int x = forward ? RIGHT_X + PAGE_W - EAR - 14 : LEFT_X + EAR + 5;
        int y = PAGE_Y + PAGE_H - 11;
        int colour = hot ? DARK : FAINT;
        RenderSystem.enableBlend();
        g.setColor((colour >> 16 & 0xFF) / 255F, (colour >> 8 & 0xFF) / 255F, (colour & 0xFF) / 255F, 1F);
        g.blit(PAPER_GLYPHS, x, y, 9, 9, forward ? 63 : 72, 0, forward ? 9 : -9, 9, 72, 72);
        g.setColor(1F, 1F, 1F, 1F);
        RenderSystem.disableBlend();
    }

    // ---------------------------------------------------------------------------------------------- the reader
    private Stage stage() {
        return WhitesnakeSteps.stage(TwohStands.standId(minecraft.player).orElse(null));
    }

    static Component standName(int stage) {
        ResourceLocation id = WhitesnakeSteps.STANDS.get(stage);
        return Component.translatableWithFallback(Util.makeDescriptionId("stand", id), STAGE_FALLBACK[stage]);
    }

    private static Component ability(ResourceLocation id) {
        return Component.translatableWithFallback(id.getNamespace() + ".ability." + id.getPath(), id.getPath());
    }

    private static String dimensionName(ResourceKey<Level> dimension) {
        return DimensionNames.of(dimension.location()).getString();
    }

    /** The kinds a vessel (the diary, or the bone) holds, in words; and its any-kind souls (-1: no such kind). */
    private static List<Kind> kinds(ItemStack vessel, int[] wildcard) {
        SinnerQuotas.Quotas quotas = SinnerQuotas.current();
        List<Kind> out = new ArrayList<>();
        wildcard[0] = -1;
        for (SinnerSoulLedger.Row row : SinnerSoulLedger.describe(vessel)) {
            if (quotas.kind(row.id()).map(SinnerQuotas.Kind::wildcard).orElse(false)) {
                wildcard[0] = row.have();
                continue;
            }
            out.add(new Kind(row.id(), I18n.get(row.name()), I18n.get(row.crime()), I18n.get(row.where()), row.have(),
                    row.need()));
        }
        return out;
    }

    /** Everything the pages say of their reader, gathered once a frame. */
    private Reading reading(ItemStack diary) {
        var player = minecraft.player;
        int total = SinnerQuotas.current().total();
        int[] wild = {-1};
        boolean ws = whitesnake();
        boolean wayToHeaven = DiaryBackend.bone().isPresent();
        ItemStack bone = ws ? DiaryBackend.firstBone(player) : ItemStack.EMPTY;
        List<Kind> kinds = kinds(ws ? bone : diary, wild);
        DiaryState.Snapshot snap = ws ? null : DiaryState.latest(hand);
        List<DiaryProse.Phrase> phrases = new ArrayList<>();
        if (snap != null) {
            for (int i = 0; i < snap.phrases().size(); i++) {
                DiaryState.Row row = snap.phrases().get(i);
                int n = i + 1;
                String words = n <= DiaryNotes.PHRASES ? I18n.get("gui.rotp_twoh.diary.phrase." + n)
                        : I18n.get("gui.rotp_twoh.diary.phrase.more", n);
                phrases.add(new DiaryProse.Phrase(n, words, row.title().getString(), row.done(), how(row)));
            }
        }
        double distance = HeavenPlace.distance(player);
        boolean other = Double.isInfinite(distance);
        boolean overworld = HeavenPlace.dimension().equals(Level.OVERWORLD);
        int souls = ws ? (bone.isEmpty() ? 0 : SinnerSoulLedger.effective(bone)) : SinnerSoulLedger.effective(diary);
        Optional<String> owner = DiaryBackend.ownerName(diary);
        List<String> stands = List.of(standName(0).getString(), standName(1).getString(), standName(2).getString());
        boolean[] notes = new boolean[DiaryNotes.NOTES + 1];
        Reading partial = new Reading(path, TwohStands.isTwoh(player), snap != null && snap.world(),
                snap != null ? snap.friend() : null, TwohAscensionRequirements.settings().friendRange(), souls, total,
                ws ? !bone.isEmpty() && SinnerSoulLedger.isComplete(bone) : SinnerSoulLedger.isComplete(diary), phrases,
                snap != null && snap.courage(), HeavenPlace.needsPlace(), HeavenPlace.x(), HeavenPlace.z(),
                overworld ? null : dimensionName(HeavenPlace.dimension()), HeavenPlace.atPlace(player),
                DiaryNotes.blocksLeft(distance, HeavenPlace.radius()), HeavenPlace.needsMoon(),
                HeavenPlace.isNewMoonNight(player), HeavenPlace.nightsUntilNewMoon(player.level()),
                HeavenPlace.isNight(player.level()), HeavenPlace.skyOpen(player), !DiaryBackend.star(diary).isEmpty(),
                kinds, wild[0], owner.orElse(null), wayToHeaven, ws ? stage() : Stage.UNKNOWN, !bone.isEmpty(),
                DiaryBackend.resolveLevel(player), DiaryNotes.RESOLVE_NEEDED, Math.round(player.getY()),
                DiaryNotes.SINGULARITY_Y, stands, ability(WhitesnakeSteps.PHRASES).getString(),
                ability(WhitesnakeSteps.SINGULARITY).getString(), notes);
        Facts facts = facts(partial, other);
        for (int n = 1; n <= DiaryNotes.NOTES; n++) {
            notes[n] = DiaryProse.noteMet(DiaryNotes.mark(n, facts));
        }
        return partial;
    }

    /** How an advancement is had: the server's hint (it follows the rules in force), else the diary's own words. */
    @Nullable
    private static String how(DiaryState.Row row) {
        String key = DiaryProse.V4 + "how." + row.advancement().getNamespace() + "."
                + row.advancement().getPath().replace('/', '.');
        return DiaryProse.how(row.hint() != null ? row.hint().getString() : null,
                I18n.exists(key) ? I18n.get(key) : null);
    }

    /** The notes' marks read the same facts as the pages. */
    static Facts facts(Reading r, boolean otherDimension) {
        int done = r.phrasesDone();
        int all = r.phrases().size();
        boolean placeOk = (!r.needsPlace() || r.atPlace()) && (!r.needsMoon() || r.newMoonNight());
        boolean canAscend = r.world() && r.friend() != null && r.soulsComplete() && all > 0 && done >= all && r.star()
                && placeOk;
        boolean ws = r.path() == DiaryPath.WHITESNAKE;
        return new Facts(r.path(), r.stage(), r.wayToHeaven(), r.total(), ws ? 0 : r.souls(), !ws && r.soulsComplete(),
                r.hasBone(), ws ? r.souls() : 0, r.needsPlace(), r.atPlace(), r.blocksLeft(), otherDimension,
                r.needsMoon(), r.newMoonNight(), r.nightsLeft(), r.night(), r.skyOpen(), canAscend, r.ascended(),
                r.friend(), done, all);
    }
}
