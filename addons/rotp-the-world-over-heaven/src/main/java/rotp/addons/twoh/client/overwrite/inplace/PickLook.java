package rotp.addons.twoh.client.overwrite.inplace;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.line.LineControl;

import net.minecraft.resources.ResourceLocation;

/**
 * How the window to pick from by pictures looks: its sprites, its distances in GUI pixels, counted from its own upper left
 * corner, and its colours (0xRRGGBB). The slate and the bevels are in the sprites, so a resource pack can have others.
 */
final class PickLook {
    static final ResourceLocation WINDOW = sprite("window");
    static final ResourceLocation TAB = sprite("tab");
    /** Drawn over the window, whose edge it opens. */
    static final ResourceLocation TAB_SELECTED = sprite("tab_selected");
    static final ResourceLocation SLOT = sprite("slot");
    static final ResourceLocation SLOT_SELECTED = sprite("slot_selected");
    /** A box to type into. */
    static final ResourceLocation FIELD = sprite("search");
    static final ResourceLocation SCROLL_TRACK = sprite("scroll_track");
    static final ResourceLocation BUTTON = sprite("button");
    static final ResourceLocation BUTTON_HIGHLIGHTED = sprite("button_highlighted");
    /** Of the button that writes, and of a switch that is on. */
    static final ResourceLocation WRITE = sprite("write");
    static final ResourceLocation WRITE_HIGHLIGHTED = sprite("write_highlighted");

    static final int WIDTH = 200;
    /** The most it gets: with {@link PickRows#MOST} rows in sight and one of settings. */
    static final int HEIGHT = 146;
    static final int MARGIN = 8;

    static final int TAB_X = 4;
    static final int TAB_STEP = 30;
    static final int TAB_WIDTH = 28;
    static final int TAB_HEIGHT = 25;
    static final int TAB_SELECTED_HEIGHT = 26;
    /** How far the tabs stand above the window. */
    static final int TAB_RISE = 21;
    static final int TAB_ICON_X = 6;
    static final int TAB_ICON_Y = 5;

    static final int TITLE_Y = 8;
    static final int SEARCH_X = 114;
    static final int SEARCH_Y = 6;
    static final int SEARCH_HEIGHT = 12;
    static final int FROM_TITLE = 6;

    static final int FIELD_TEXT_X = 3;
    /** How high the letters in a field are, without their shadow. */
    static final int FIELD_LETTERS = 8;

    static final int COLUMNS = LineControl.Window.COLUMNS;
    static final int GRID_Y = 23;
    static final int SLOT_SIZE = 18;
    static final int SLOT_SELECTED_SIZE = 20;
    static final int TRACK_X = MARGIN + COLUMNS * SLOT_SIZE + 4;
    static final int TRACK_WIDTH = 14;
    static final int THUMB_LEAST = 16;
    static final int WIDTH_WITHOUT_TRACK = MARGIN + COLUMNS * SLOT_SIZE + MARGIN;

    /** Below as many rows as can be in sight. */
    static final int CHOICES_Y = GRID_Y + PickRows.MOST * SLOT_SIZE + 6;
    static final int CHOICE_HEIGHT = 16;
    /** As high as a row of pictures, which gives way to a second one of these. */
    static final int CHOICE_ROW = SLOT_SIZE;
    static final int CHOICE_GAP = 4;
    static final int CHOICE_LEAST_WIDTH = 46;
    static final int CHOICE_PADDING = 12;
    /** The same three where they would take another row otherwise: four words of four characters are one row so. */
    static final int CHOICE_GAP_CLOSE = 2;
    static final int CHOICE_LEAST_WIDTH_CLOSE = 44;
    static final int CHOICE_PADDING_CLOSE = 8;
    /** From the top of the last row of settings to the row with the name and the button that writes. */
    static final int FOOT = 21;
    static final int WRITE_HEIGHT = 17;
    static final int WRITE_PADDING = 7;
    static final int BEFORE_PRICE = 6;
    static final int BUTTON_TEXT_Y = 4;

    /** On a screen lower than this the window stands a little further from its target, where there is room for that. */
    static final int LOW_SCREEN = 320;
    static final int FURTHER_ON_LOW_SCREEN = 6;

    /** From the mouse to the frame round a name, which is right below it, and over it only at the screen's lower edge. */
    static final int NAME_RIGHT = 10;
    static final int NAME_BELOW = 12;
    static final int NAME_ABOVE = 4;
    static final int NAME_WIDEST = 170;

    static final int TITLE = 0xEAE6DC;
    static final int FIELD_TEXT = 0xEAE6DC;
    static final int FIELD_HINT = 0x6E7482;
    static final int CHOICE_TEXT = 0xE6E4DC;
    static final int NAME = 0xF2EFE6;
    static final int WRITE_TEXT = 0x24221E;
    static final int WRITE_PRICE = 0x1A525C;
    /** On the plain stone the button is while nothing can be written, and on a setting that something stands against. */
    static final int CANNOT_TEXT = 0x8A909E;
    /** Of a price that is too high, and of a text that cannot be used. */
    static final int CANNOT_PRICE = 0xFF7272;
    /** In the slots of a page of creatures, some of which are nearly black. */
    static final int CREATURE_GROUND = 0x2C3240;
    /** 0xAARRGGBB, in the slot under the mouse: over the picture, and along the slot's inner edge. */
    static final int HOVERED = 0x28FFFFFF;
    static final int HOVERED_EDGE = 0xB0A8B0C2;
    /** 0xAARRGGBB, round the button the keys are on. */
    static final int FOCUSED = 0xB0C8C3B8;
    /** What is left of the light of a picture that cannot be picked, from 0 to 1. */
    static final float LOCKED_LIGHT = 0.55F;

    private PickLook() {}

    private static ResourceLocation sprite(String name) {
        return TheWorldOverHeavenAddon.id("overwrite/picker/" + name);
    }
}
