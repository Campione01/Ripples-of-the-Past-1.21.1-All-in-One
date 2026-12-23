package rotp.core.api.client.hud;

/**
 * For a {@link net.minecraft.client.gui.screens.Screen} that covers the game without a window and writes its own title at the
 * top, where the bars stand: while it is open no element of the HUD layout is drawn, the core's or an add-on's. Vanilla's HUD
 * stays, and all of ours is back as the screen closes. A screen in a window needs it not. Client only.
 */
public interface HidesModHud {}
