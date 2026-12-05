package rotp.core.client.ui.screen_jojomenu;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import javax.annotation.Nullable;

import rotp.core.api.creature.BirthOrder;
import rotp.core.api.creature.CommanderProfile;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureOrderType;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.OrderParamKind;
import rotp.core.api.creature.OrderVariants;
import rotp.core.api.creature.Stance;
import rotp.core.client.creature.ClientBirthPresets;
import rotp.core.client.ui.utils.HoverTip;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.impl.stands.goldexperience.GoldExperienceOrders;
import rotp.core.network.c2s.ClBirthPresetPacket;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Choose Lifeform's birth order slot (創生後指令): the order the next lifeform is born with. A click takes the next one,
 * a right click the one before, the wheel changes a timed one's time in 5-second steps; the server keeps the choice. An
 * order and its variants are one stop (OrderVariants: Timed return), and a chevron beside the slot picks the variant
 * among those a lifeform may be born with.
 */
final class BirthOrderSlot extends PaperKit.Action {
    static final String TEXT = "jojo_ripples.birth_orders.";
    private static final int STEP_TICKS = OrderVariants.TICKS_STEP;
    private final CommanderProfile profile;
    private final List<BirthOrderSlot> slots;
    @Nullable private final StandPower power;
    private final List<OrderVariants.Entry> entries;
    private final List<BirthOrder> options = new ArrayList<>();
    private final int fullWidth;
    private final VariantButton variants;
    // "Birth:" before the order only when alone in its row; two half slots say it in their hover box
    private final boolean saysBirth;
    private int index;
    private List<Component> hoverLines = List.of();

    BirthOrderSlot(int x, int y, int width, int height, CommanderProfile profile, @Nullable StandPower power,
            List<BirthOrderSlot> slots) {
        super(x, y, width, height, Component.empty(), () -> {});
        this.profile = profile;
        this.slots = slots;
        this.power = power;
        this.fullWidth = width;
        this.saysBirth = GoldExperienceChooseLifeformLayout.slotSaysBirth(profile.birthOrderSlots());
        this.entries = OrderVariants.atBirth(profile.orderIds());
        this.variants = new VariantButton(this, x + width - height, y, height);
        options.add(null);
        options.addAll(choices());
        List<BirthOrder> saved = ClientBirthPresets.get(profile.id());
        BirthOrder current = slots.size() < saved.size() ? saved.get(slots.size()) : null;
        index = 0;
        for (int i = 1; current != null && i < options.size(); i++) {
            BirthOrder option = options.get(i);
            boolean sameStop = grouped(option) ? entryOf(option) == entryOf(current)
                    : option.orderId().equals(current.orderId()) && sameMode(option.param(), current.param());
            if (sameStop) {
                index = i;
                options.set(i, current);
                break;
            }
        }
        refresh();
    }

    /** The chevron that picks the variant, added to the screen beside the slot. */
    PaperKit.Action variantButton() {
        return variants;
    }

    /** The longest label a slot alone in its row shows, for its width. */
    static Component widest() {
        return label(new BirthOrder(GoldExperienceOrders.TOUCH_RETURN_TARGET.getId(), OrderParam.ticks(1200)), true);
    }

    @Override
    public void onPress() {
        step(1);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 1 && active && visible && isMouseOver(mouseX, mouseY)) {
            playDownSound(Minecraft.getInstance().getSoundManager());
            step(-1);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        BirthOrder chosen = options.get(index);
        if (chosen == null || chosen.param().shape() != OrderParam.Shape.TICKS || scrollY == 0) {
            return false;
        }
        int max = maxTicks(chosen.orderId());
        int ticks = Mth.clamp(chosen.param().ticks() + (scrollY > 0 ? STEP_TICKS : -STEP_TICKS), Math.min(STEP_TICKS, max), max);
        options.set(index, new BirthOrder(chosen.orderId(), OrderParam.ticks(ticks)));
        changed();
        return true;
    }

    private void step(int by) {
        do {
            index = Math.floorMod(index + by, options.size());
        } while (inAnotherSlot(options.get(index)));
        changed();
    }

    // the next or previous variant of the chosen stop; a time already set carries over to another timed variant
    private void stepVariant(int by) {
        BirthOrder chosen = options.get(index);
        OrderVariants.Entry entry = chosen != null ? entryOf(chosen) : null;
        if (entry == null || !entry.grouped()) {
            return;
        }
        List<ResourceLocation> members = entry.members();
        ResourceLocation next = members.get(Math.floorMod(members.indexOf(chosen.orderId()) + by, members.size()));
        BirthOrder order = defaultOrder(next);
        if (order != null && order.param().shape() == OrderParam.Shape.TICKS && chosen.param().shape() == OrderParam.Shape.TICKS) {
            order = new BirthOrder(next, OrderParam.ticks(Math.min(chosen.param().ticks(), maxTicks(next))));
        }
        if (order != null) {
            options.set(index, order);
            changed();
        }
    }

    // one stop in two slots would give a lifeform the same order, or two variants of it, twice
    private boolean inAnotherSlot(@Nullable BirthOrder order) {
        return order != null && slots.stream().anyMatch(slot -> {
            BirthOrder chosen = slot.options.get(slot.index);
            return slot != this && chosen != null
                    && OrderVariants.entryOf(chosen.orderId()).equals(OrderVariants.entryOf(order.orderId()));
        });
    }

    private void changed() {
        List<BirthOrder> orders = slots.stream().map(slot -> slot.options.get(slot.index))
                .filter(Objects::nonNull).toList();
        ClientBirthPresets.set(profile.id(), orders);
        PacketDistributor.sendToServer(new ClBirthPresetPacket(profile.id(), orders));
        refresh();
    }

    private void refresh() {
        BirthOrder chosen = options.get(index);
        setMessage(label(chosen, saysBirth));
        Component what = chosen != null ? typeOf(chosen).description() : Component.translatable(TEXT + "none.desc");
        // a half slot does not say "Birth:" on its face, so its hover box does
        List<Component> lines = new ArrayList<>();
        if (!saysBirth) {
            lines.add(Component.translatable(TEXT + "slot_title"));
        }
        lines.add(what);
        lines.add(Component.translatable(TEXT + "hint").withColor(PaperKit.INK_SOFT & 0xFFFFFF));
        hoverLines = List.copyOf(lines);
        // the chevron shows only for a stop with variants, and the slot gives it its room
        boolean grouped = chosen != null && grouped(chosen);
        setWidth(grouped ? fullWidth - getHeight() - 2 : fullWidth);
        variants.visible = grouped;
        variants.setX(getX() + fullWidth - getHeight());
        variants.setY(getY());
        variants.hoverLines = grouped ? List.of(Component.translatable(TEXT + "variant_now", variantName(typeOf(chosen))),
                typeOf(chosen).description(), Component.translatable(TEXT + "variant_hint").withColor(PaperKit.INK_SOFT & 0xFFFFFF))
                : List.of();
    }

    /** The slot and its chevron are their own items: what the order does and how to change it, in the hover box. */
    void offerHoverTips(HoverTip tip, int mouseX, int mouseY) {
        if (visible) {
            tip.offer(this, mouseX, mouseY, () -> hoverLines);
        }
        if (variants.visible) {
            tip.offer(variants, mouseX, mouseY, () -> variants.hoverLines);
        }
    }

    private static Component label(@Nullable BirthOrder order, boolean saysBirth) {
        Component name;
        if (order == null) {
            name = Component.translatable(TEXT + "none");
        }
        else {
            // a variant shows its own name, the one its row and its notices use: Return on touch (trap)
            Component orderName = typeOf(order).name();
            if (order.param().shape() == OrderParam.Shape.TICKS) {
                name = Component.translatable(TEXT + "timed", orderName, order.param().ticks() / 20);
            }
            else if (order.param().shape() == OrderParam.Shape.MODE) {
                name = Component.translatable(TEXT + "mode", orderName,
                        Component.translatable((order.orderId().equals(CoreOrders.STANCE.getId())
                                ? "jojo_ripples.stance." : typeOf(order).translationKey() + ".mode.") + order.param().mode()));
            }
            else {
                name = orderName;
            }
        }
        return saysBirth ? Component.translatable(TEXT + "slot", name) : name;
    }

    private static Component variantName(CreatureOrderType type) {
        return Component.translatableWithFallback(OrderVariants.variantKey(type), type.name().getString());
    }

    private static CreatureOrderType typeOf(BirthOrder order) {
        return CreatureOrders.type(order.orderId());
    }

    @Nullable
    private OrderVariants.Entry entryOf(BirthOrder order) {
        return OrderVariants.entryHolding(entries, order.orderId());
    }

    private boolean grouped(BirthOrder order) {
        OrderVariants.Entry entry = entryOf(order);
        return entry != null && entry.grouped();
    }

    // what the profile offers at birth, each with its default parameter: a third of its longest time, every stance;
    // an order with variants is one stop, on its first member
    private List<BirthOrder> choices() {
        List<BirthOrder> choices = new ArrayList<>();
        for (OrderVariants.Entry entry : entries) {
            if (entry.grouped()) {
                BirthOrder first = defaultOrder(entry.first());
                if (first != null) {
                    choices.add(first);
                }
                continue;
            }
            ResourceLocation id = entry.first();
            CreatureOrderType type = CreatureOrders.type(id);
            if (type.param() == OrderParamKind.MODE) {
                if (id.equals(CoreOrders.STANCE.getId())) {
                    for (Stance stance : Stance.values()) {
                        if (stance != Stance.NATURAL) {
                            choices.add(new BirthOrder(id, OrderParam.mode(stance.id())));
                        }
                    }
                }
                else {
                    for (String mode : type.modes()) {
                        choices.add(new BirthOrder(id, OrderParam.mode(mode)));
                    }
                }
            }
            else {
                choices.add(defaultOrder(id));
            }
        }
        return choices;
    }

    // an order with its default parameter at birth: a third of its longest time, its first mode, else none
    @Nullable
    private BirthOrder defaultOrder(ResourceLocation id) {
        CreatureOrderType type = CreatureOrders.type(id);
        if (type == null) {
            return null;
        }
        if (type.param() == OrderParamKind.TICKS) {
            return new BirthOrder(id, OrderParam.ticks(OrderVariants.defaultTicks(maxTicks(id))));
        }
        if (type.param() == OrderParamKind.MODE) {
            String mode = type.modes().isEmpty() ? null : type.modes().get(0);
            for (Stance stance : Stance.values()) {
                if (mode == null && id.equals(CoreOrders.STANCE.getId()) && stance != Stance.NATURAL) {
                    mode = stance.id();
                }
            }
            return mode != null ? new BirthOrder(id, OrderParam.mode(mode)) : null;
        }
        return new BirthOrder(id, OrderParam.NONE);
    }

    private int maxTicks(ResourceLocation id) {
        return Math.max(20, GoldExperienceOrders.maxTicks(id, power));
    }

    private static boolean sameMode(OrderParam a, OrderParam b) {
        return a.shape() != OrderParam.Shape.MODE || a.equals(b);
    }

    /** The slot's variant chevron: a click takes the next variant, a right click the one before. */
    private static final class VariantButton extends PaperKit.Action {
        private final BirthOrderSlot slot;
        private List<Component> hoverLines = List.of();

        VariantButton(BirthOrderSlot slot, int x, int y, int size) {
            super(x, y, size, size, Component.empty(), () -> slot.stepVariant(1));
            this.slot = slot;
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (button == 1 && active && visible && isMouseOver(mouseX, mouseY)) {
                playDownSound(Minecraft.getInstance().getSoundManager());
                slot.stepVariant(-1);
                return true;
            }
            return super.mouseClicked(mouseX, mouseY, button);
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            super.renderWidget(graphics, mouseX, mouseY, partialTick);
            PaperKit.glyph(graphics, PaperKit.Glyph.CHEVRON_DOWN, getX() + (width - 9) / 2, getY() + (height - 9) / 2,
                    active ? PaperKit.INK_SOFT : PaperKit.INK_FAINT);
        }
    }
}
