package rotp.addons.sexpistols.client;

import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.Placement;

import rotp.addons.sexpistols.SexPistolsIds;
import rotp.addons.sexpistols.content.revolver.item.RevolverItem;
import rotp.addons.sexpistols.content.revolver.state.RevolverMemberAttachments;
import rotp.addons.sexpistols.content.revolver.state.RevolverSpecialChambers;
import rotp.addons.sexpistols.content.revolver.state.RevolverSpecialChambers.ShotType;
import rotp.addons.sexpistols.content.revolver.state.RevolverState;
import rotp.addons.sexpistols.content.revolver.state.RevolverState.Chamber;
import rotp.addons.sexpistols.content.sexpistols.SexPistolsCoordinator;
import rotp.addons.sexpistols.registry.SexPistolsAttachments;
import rotp.addons.sexpistols.registry.SexPistolsItems;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** The revolver's chambers while its cylinder is open: an element of the core's HUD layout, over the action bar. */
public final class SexPistolsHud implements LayeredDraw.Layer {
    public static final String REVOLVER_AMMO = "rotp_sex_pistols:revolver_ammo";
    private static final ResourceLocation AMMO_EMPTY =
            SexPistolsIds.id("textures/gui/ammo_empty.png");
    private static final ResourceLocation AMMO_LIVE =
            SexPistolsIds.id("textures/gui/ammo_shell.png");
    private static final ResourceLocation AMMO_SPENT =
            SexPistolsIds.id(
                    "textures/gui/ammo_shell_casing.png");
    private static final ResourceLocation AMMO_HIGHLIGHT =
            SexPistolsIds.id(
                    "textures/gui/ammo_highlight.png");
    private static final ResourceLocation
            AMMO_HIGHLIGHT_ENCIRCLEMENT_SELECTED =
                    SexPistolsIds.id(
                            "textures/gui/ammo_highlight_big.png");
    private static final ResourceLocation
            AMMO_HIGHLIGHT_ENCIRCLEMENT =
                    SexPistolsIds.id(
                            "textures/gui/"
                                    + "ammo_highlight_encirclement.png");
    private static final ResourceLocation
            AMMO_HIGHLIGHT_PIERCING =
                    SexPistolsIds.id(
                            "textures/gui/"
                                    + "ammo_highlight_piercing.png");
    private static final ResourceLocation
            AMMO_HIGHLIGHT_SPLITTING =
                    SexPistolsIds.id(
                            "textures/gui/"
                                    + "ammo_highlight_splitting.png");
    private static final int ICON_SIZE = 16;
    private static final int PISTOL_ICON_SIZE = 10;
    private static final int ICON_STEP = 18;
    private static final int TOTAL_WIDTH = 106;

    @Override
    public void render(
            GuiGraphics graphics,
            DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui
                || minecraft.player == null) {
            return;
        }
        renderRevolver(graphics, minecraft.player);
    }

    private static void renderRevolver(
            GuiGraphics graphics,
            Player player) {
        ItemStack stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof RevolverItem)
                || !RevolverItem.state(stack).reloadMode()) {
            return;
        }
        RevolverState state = RevolverItem.state(stack);
        int x = (graphics.guiWidth() - TOTAL_WIDTH) / 2;
        // Vanilla's selected-item name starts 59 GUI pixels above the bottom.
        int y = graphics.guiHeight() - 64 - ICON_SIZE;
        try (Placement p = HudLayout.place(graphics, REVOLVER_AMMO,
                revolverBox(x, y, memberRows(stack)))) {
            if (!p.shown()) {
                return;
            }
            renderChambers(graphics, player, stack, state, x, y);
        }
    }

    // the chambers, and the members riding them in rows of two over them
    static HudBox revolverBox(int x, int y, int memberRows) {
        int top = memberRows > 0 ? y - 2 - memberRows * PISTOL_ICON_SIZE : y;
        return HudBox.ofEdges(x, top, x + TOTAL_WIDTH, y + ICON_SIZE);
    }

    static HudBox revolverBox(int width, int height) {
        Player player = Minecraft.getInstance().player;
        ItemStack stack = player != null ? player.getMainHandItem() : ItemStack.EMPTY;
        return revolverBox((width - TOTAL_WIDTH) / 2, height - 64 - ICON_SIZE,
                stack.getItem() instanceof RevolverItem ? memberRows(stack) : 0);
    }

    static boolean revolverShown() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui || minecraft.player == null) {
            return false;
        }
        ItemStack stack = minecraft.player.getMainHandItem();
        return stack.getItem() instanceof RevolverItem && RevolverItem.state(stack).reloadMode();
    }

    /** Six chambers, four of them loaded and the first selected. */
    static void previewRevolver(GuiGraphics graphics, int width, int height) {
        int x = (width - TOTAL_WIDTH) / 2;
        int y = height - 64 - ICON_SIZE;
        for (int chamber = 0; chamber < RevolverState.CHAMBER_COUNT; chamber++) {
            int iconX = x + chamber * ICON_STEP;
            blitIcon(graphics, AMMO_EMPTY, iconX, y);
            if (chamber < 4) {
                blitIcon(graphics, AMMO_LIVE, iconX, y);
            }
        }
        blitIcon(graphics, AMMO_HIGHLIGHT, x, y);
    }

    private static int memberRows(ItemStack stack) {
        int rows = 0;
        for (int chamber = 0; chamber < RevolverState.CHAMBER_COUNT; chamber++) {
            rows = Math.max(rows, (Integer.bitCount(RevolverMemberAttachments.chamberMemberMask(stack, chamber)) + 1) / 2);
        }
        return rows;
    }

    private static void renderChambers(
            GuiGraphics graphics,
            Player player,
            ItemStack stack,
            RevolverState state,
            int x,
            int y) {
        int renderedMemberIcons = 0;
        int remappedMemberIcons = 0;
        SexPistolsCoordinator coordinator =
                player.hasData(
                        SexPistolsAttachments
                                .SEX_PISTOLS_COORDINATOR)
                        ? SexPistolsAttachments.coordinator(player)
                        : null;
        for (int chamber = 0;
                chamber < RevolverState.CHAMBER_COUNT;
                chamber++) {
            int iconX = x + chamber * ICON_STEP;
            graphics.blit(
                    AMMO_EMPTY,
                    iconX,
                    y,
                    0,
                    0,
                    ICON_SIZE,
                    ICON_SIZE,
                    ICON_SIZE,
                    ICON_SIZE);
            ResourceLocation chamberTexture =
                    switch (state.chamber(chamber)) {
                        case LIVE -> AMMO_LIVE;
                        case SPENT -> AMMO_SPENT;
                        case EMPTY -> null;
                    };
            if (chamberTexture != null) {
                graphics.blit(
                        chamberTexture,
                        iconX,
                        y,
                        0,
                        0,
                        ICON_SIZE,
                        ICON_SIZE,
                        ICON_SIZE,
                        ICON_SIZE);
            }
            // 1.16 (RevolverAmmoHudClientEvents) drew every special round primed in the chamber, and for the selected
            // chamber the big encirclement frame, else the piercing, else the splitting highlight, else the plain one.
            // A chamber can carry more than one flag; the port had drawn only the one the chamber fires with.
            boolean encirclement = RevolverSpecialChambers.has(
                    stack, chamber, ShotType.ENCIRCLEMENT);
            boolean piercing = RevolverSpecialChambers.has(
                    stack, chamber, ShotType.PIERCING);
            boolean splitting = RevolverSpecialChambers.has(
                    stack, chamber, ShotType.SPLITTING);
            if (encirclement) {
                blitIcon(graphics, AMMO_HIGHLIGHT_ENCIRCLEMENT, iconX, y);
            }
            if (piercing) {
                blitIcon(graphics, AMMO_HIGHLIGHT_PIERCING, iconX, y);
            }
            if (splitting) {
                blitIcon(graphics, AMMO_HIGHLIGHT_SPLITTING, iconX, y);
            }
            if (chamber == state.selectedChamber()) {
                blitIcon(
                        graphics,
                        encirclement
                                ? AMMO_HIGHLIGHT_ENCIRCLEMENT_SELECTED
                                : piercing
                                        ? AMMO_HIGHLIGHT_PIERCING
                                        : splitting
                                                ? AMMO_HIGHLIGHT_SPLITTING
                                                : AMMO_HIGHLIGHT,
                        iconX,
                        y);
            }
            int memberMask = RevolverMemberAttachments
                    .chamberMemberMask(stack, chamber);
            int renderedInChamber = 0;
            for (int slot = 0;
                    slot < SexPistolsIds.SEX_PISTOLS_NUMBERS.length;
                    slot++) {
                if ((memberMask & 1 << slot) == 0) {
                    continue;
                }
                int row = renderedInChamber / 2;
                int column = renderedInChamber % 2;
                int iconsInRow = Math.min(
                        2,
                        Integer.bitCount(memberMask) - row * 2);
                int iconXInChamber = iconX
                        + (ICON_SIZE
                                - iconsInRow * PISTOL_ICON_SIZE)
                                / 2
                        + column * PISTOL_ICON_SIZE;
                int iconY = y - 2
                        - (row + 1) * PISTOL_ICON_SIZE;
                SexPistolsClientTextures.ResolvedTexture icon =
                        SexPistolsClientTextures.memberIcon(
                                coordinator != null
                                        ? coordinator.skin()
                                        : java.util.Optional.empty(),
                                SexPistolsIds
                                        .SEX_PISTOLS_NUMBERS[slot]);
                graphics.blit(
                        icon.texture(),
                        iconXInChamber,
                        iconY,
                        0,
                        0,
                        PISTOL_ICON_SIZE,
                        PISTOL_ICON_SIZE,
                        PISTOL_ICON_SIZE,
                        PISTOL_ICON_SIZE);
                renderedInChamber++;
                renderedMemberIcons++;
                if (icon.remapped()) {
                    remappedMemberIcons++;
                }
            }
        }
        SexPistolsPresentationDiagnostics.recordHud(
                renderedMemberIcons, remappedMemberIcons);
    }

    private static void blitIcon(
            GuiGraphics graphics,
            ResourceLocation texture,
            int x,
            int y) {
        graphics.blit(
                texture,
                x,
                y,
                0,
                0,
                ICON_SIZE,
                ICON_SIZE,
                ICON_SIZE,
                ICON_SIZE);
    }

}
