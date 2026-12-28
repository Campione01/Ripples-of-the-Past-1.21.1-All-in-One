package rotp.addons.sugarmountain.client;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import javax.annotation.Nullable;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.sugarmountain.SpringPackets;
import rotp.addons.sugarmountain.SugarStand;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonLayout.Box;
import rotp.core.client.ui.hamonkit.HamonTheme;
import rotp.core.client.ui.hamonkit.HamonThemes;
import rotp.core.client.ui.hamonkit.HamonWindow;
import rotp.core.client.ui.utils.CjkText;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.client.ui.utils.HoverTip;
import rotp.core.config.client.screen.PaperKit;

/**
 * The spring's prompt in the 1.16 Hamon window, in Sugar Mountain's own colours. The trial: the girl's question, the
 * two items in slots in the order the server gave them, the warning and the sunset line; a click on an item answers. The
 * trade: the offer, the treasure and the drink in their slots, the same warning, Accept and Decline. Esc or Later leaves
 * the question or offer in chat, with its answers to click.
 */
public final class SpringScreen extends Screen {
    static final String PREFIX = "rotp_sugarmountain.screen.";
    static final int TRIAL_FIRST = 1;
    static final int TRIAL_SECOND = 2;
    static final int ACCEPT = 3;
    static final int DECLINE = 4;
    private static final int ICON = 12;

    private final boolean trade;
    private SpringView view;
    private final HoverTip hover = new HoverTip(0x100010, 0x5000FF, 0xFFFFFF);
    private SpringLayout layout;
    private HamonTheme theme;
    @Nullable private StandSkin skin;
    private boolean answered;

    SpringScreen(SpringView view, boolean trade) {
        super(trade ? Component.translatable("rotp_sugarmountain.ability.fair_trade")
                : Component.translatable("entity.rotp_sugarmountain.guardian"));
        this.view = view;
        this.trade = trade;
    }

    boolean trade() {
        return trade;
    }

    /** A newer snapshot: the countdown moves on; a prompt the server no longer holds closes. */
    void update(SpringView next) {
        if (trade ? next.pact() == null || !next.pact().signature().equals(view.pact().signature())
                : !next.trial() || !next.trialSignature().equals(view.trialSignature())) {
            answered = true;
            onClose();
            return;
        }
        view = next;
    }

    @Override
    protected void init() {
        skin = sugarMountain();
        theme = HamonThemes.of(skin);
        layout = SpringLayout.of(width, height, trade);
        List<SpringLayout.Rect> buttons = layout.buttons();
        if (trade) {
            button(buttons.get(0), Component.translatable(PREFIX + "accept"), () -> answer(ACCEPT));
            button(buttons.get(1), Component.translatable(PREFIX + "decline"), () -> answer(DECLINE));
        }
        else {
            button(buttons.get(0), Component.translatable(PREFIX + "later"), this::onClose);
        }
    }

    private void button(SpringLayout.Rect place, Component label, Runnable action) {
        addRenderableWidget(Button.builder(label, button -> action.run()).bounds(place.x(), place.y(), place.w(), place.h())
                .build());
    }

    private void answer(int decision) {
        UUID id = trade ? view.pact().id() : view.offering();
        if (!answered && id != null) {
            answered = true;
            PacketDistributor.sendToServer(new SpringPackets.Decision(decision, id));
        }
        onClose();
    }

    @Override
    public void onClose() {
        SpringClient.closed(view, trade);
        if (!answered) {
            answered = true;
            leaveInChat();
        }
        super.onClose();
    }

    private void leaveInChat() {
        ChatComponent chat = minecraft.gui.getChat();
        if (trade) {
            UUID id = view.pact().id();
            chat.addMessage(exchange(ItemStack::getDisplayName)
                    .append(clickable(Component.translatable("message.rotp_sugarmountain.accept"), "trade " + id))
                    .append(clickable(Component.translatable("message.rotp_sugarmountain.decline"), "decline " + id)));
            return;
        }
        chat.addMessage(prompt());
        chat.addMessage(choice(TRIAL_FIRST, view.first()));
        chat.addMessage(choice(TRIAL_SECOND, view.second()));
    }

    private Component choice(int number, ItemStack stack) {
        return clickable(Component.translatable("message.rotp_sugarmountain.choice", number, stack.getCount(),
                stack.getDisplayName()), "answer " + number + " " + view.offering());
    }

    private static Component clickable(MutableComponent text, String action) {
        return text.withStyle(style -> style.withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/sugarmountain " + action)));
    }

    // the world as vanilla draws it, the inside, the prompt, then the frame and the title
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        Box window = box(layout.window());
        HamonWindow.inside(graphics, theme, box(layout.inside()));
        renderPrompt(graphics, mouseX, mouseY);
        HamonWindow.frame(graphics, theme, window);
        renderTitle(graphics, window);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        hover.render(graphics, font, mouseX, mouseY);
    }

    private void renderPrompt(GuiGraphics graphics, int mouseX, int mouseY) {
        lines(graphics, prompt(), layout.text(), SpringLayout.TEXT_LINES, theme.text);
        if (trade) {
            SpringView.Pact pact = view.pact();
            card(graphics, layout.first(), pact.price(), Component.translatable(PREFIX + "price"), mouseX, mouseY);
            card(graphics, layout.second(), pact.drink(), Component.translatable(PREFIX + "drink"), mouseX, mouseY);
        }
        else {
            card(graphics, layout.first(), view.first(), null, mouseX, mouseY);
            card(graphics, layout.second(), view.second(), null, mouseX, mouseY);
        }
        lines(graphics, warning(), layout.warning(), SpringLayout.WARNING_LINES, theme.bad);
        long left = minecraft.level != null ? view.ticksLeft(minecraft.level.getGameTime()) : -1;
        if (left >= 0) {
            Component ledger = Component.translatable(PREFIX + "deadline", SpringLayout.clock(left));
            if (view.outstanding() > 0) {
                ledger = ledger.copy().append(" · ").append(Component.translatable(PREFIX + "outstanding", view.outstanding()));
            }
            lines(graphics, ledger, layout.ledger(), 1, theme.soft);
        }
    }

    // Sugar Mountain's head before the title on the frame, as the paper prompt had it
    private void renderTitle(GuiGraphics graphics, Box window) {
        int x = window.x() + HamonLayout.TITLE_X;
        GuiIcon icon = skin != null ? skin.getStandIcon() : null;
        if (icon != null) {
            RenderSystem.enableBlend();
            icon.render(graphics.pose(), x, window.y() + HamonLayout.TITLE_Y - 2, ICON, ICON, 0xFFFFFFFF);
            RenderSystem.disableBlend();
            x += ICON + 3;
        }
        String text = PaperKit.oneLine(font, title.getString(), window.right() - HamonLayout.TITLE_X - x);
        graphics.drawString(font, text, x, window.y() + HamonLayout.TITLE_Y, 0xFF000000 | HamonTheme.TITLE, false);
    }

    private Component prompt() {
        return trade ? exchange(ItemStack::getHoverName) : Component.translatable("screen.rotp_sugarmountain.honesty");
    }

    private MutableComponent exchange(Function<ItemStack, Component> name) {
        SpringView.Pact pact = view.pact();
        // the seller is the partner, or this player when a creature buys for them
        Component seller = pact.support() && minecraft.player != null ? minecraft.player.getDisplayName()
                : partnerName(pact);
        return Component.translatable("screen.rotp_sugarmountain.exchange", seller,
                pact.price().getCount(), name.apply(pact.price()), name.apply(pact.drink()));
    }

    // what is at stake: the trial's own warning; in a trade, who still owes the tree after it
    private Component warning() {
        if (!trade) {
            return Component.translatable("screen.rotp_sugarmountain.warning");
        }
        return Component.translatable(PREFIX + (view.pact().support() ? "trade_seller" : "trade_buyer"));
    }

    // A creature buys for the local player. Only a player can be the remote seller.
    private Component partnerName(SpringView.Pact pact) {
        if (pact.partnerName() != null) {
            return pact.partnerName();
        }
        if (minecraft.getConnection() != null) {
            PlayerInfo info = minecraft.getConnection().getPlayerInfo(pact.partner());
            if (info != null) {
                return Component.literal(info.getProfile().getName());
            }
        }
        return Component.translatable(PREFIX + "partner");
    }

    private void lines(GuiGraphics graphics, Component text, SpringLayout.Rect box, int max, int colour) {
        List<FormattedCharSequence> split = CjkText.split(font, text, box.w());
        for (int i = 0; i < split.size() && i < max; i++) {
            FormattedCharSequence line = split.get(i);
            HamonWindow.text(graphics, font, theme, line, box.x() + (box.w() - font.width(line)) / 2,
                    box.y() + i * SpringLayout.LINE, colour);
        }
    }

    /**
     * An item in its slot: a trial's names it under the slot and rings under the mouse, as it answers on a click; a
     * trade's names its role, as the offer above names the items.
     */
    private void card(GuiGraphics graphics, SpringLayout.Rect card, @Nullable ItemStack stack, @Nullable Component role,
            int mouseX, int mouseY) {
        int slotX = SpringLayout.slotX(card);
        int slotY = card.y();
        HamonWindow.slot(graphics, theme, slotX, slotY, HamonWindow.Slot.OPEN);
        if (role == null && card.contains(mouseX, mouseY)) {
            HamonWindow.slotHover(graphics, theme, slotX, slotY);
        }
        SpringLayout.Rect words = new SpringLayout.Rect(card.x(), card.y() + SpringLayout.NAME_TOP, card.w(),
                card.h() - SpringLayout.NAME_TOP);
        if (role != null) {
            lines(graphics, Component.literal(PaperKit.oneLine(font, role.getString(), card.w())), words, 1, theme.soft);
        }
        if (stack == null || stack.isEmpty()) {
            return;
        }
        int itemX = slotX + (SpringLayout.SLOT - 16) / 2;
        int itemY = slotY + (SpringLayout.SLOT - 16) / 2;
        graphics.renderItem(stack, itemX, itemY);
        graphics.renderItemDecorations(font, stack, itemX, itemY);
        if (role == null) {
            lines(graphics, stack.getHoverName(), words, SpringLayout.NAME_LINES, theme.text);
        }
        hover.offer(stack, card.x(), card.y(), card.w(), card.h(), mouseX, mouseY, () -> tooltip(stack));
    }

    private List<Component> tooltip(ItemStack stack) {
        List<Component> out = new ArrayList<>();
        for (Component line : stack.getTooltipLines(Item.TooltipContext.of(minecraft.level), minecraft.player,
                TooltipFlag.Default.NORMAL)) {
            out.add(Component.literal(line.getString()));
        }
        return out;
    }

    @Nullable
    private static StandSkin sugarMountain() {
        StandSkinsLoader skins = StandSkinsLoader.getInstance();
        return skins != null ? skins.getDefaultSkin(SugarStand.ID) : null;
    }

    private static Box box(SpringLayout.Rect rect) {
        return new Box(rect.x(), rect.y(), rect.w(), rect.h());
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        hover.cancel();
        if (!trade && button == 0) {
            if (layout.first().contains(mouseX, mouseY)) {
                click();
                answer(TRIAL_FIRST);
                return true;
            }
            if (layout.second().contains(mouseX, mouseY)) {
                click();
                answer(TRIAL_SECOND);
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void click() {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        hover.cancel();
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
