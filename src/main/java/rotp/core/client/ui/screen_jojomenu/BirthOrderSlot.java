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
import rotp.core.api.creature.Stance;
import rotp.core.client.creature.ClientBirthPresets;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.impl.stands.goldexperience.GoldExperienceOrders;
import rotp.core.network.c2s.ClBirthPresetPacket;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Choose Lifeform's birth order slot (創生後指令): the order the next lifeform is born with. A click takes the next one,
 * a right click the one before, the wheel changes a timed one's time in 5-second steps; the server keeps the choice.
 */
final class BirthOrderSlot extends PaperKit.Action {
    static final String TEXT = "jojo_ripples.birth_orders.";
    private static final int STEP_TICKS = 100;
    private final CommanderProfile profile;
    private final List<BirthOrderSlot> slots;
    @Nullable private final StandPower power;
    private final List<BirthOrder> options = new ArrayList<>();
    private int index;

    BirthOrderSlot(int x, int y, int width, int height, CommanderProfile profile, @Nullable StandPower power,
            List<BirthOrderSlot> slots) {
        super(x, y, width, height, Component.empty(), () -> {});
        this.profile = profile;
        this.slots = slots;
        this.power = power;
        options.add(null);
        options.addAll(choices());
        List<BirthOrder> saved = ClientBirthPresets.get(profile.id());
        BirthOrder current = slots.size() < saved.size() ? saved.get(slots.size()) : null;
        index = 0;
        for (int i = 1; current != null && i < options.size(); i++) {
            BirthOrder option = options.get(i);
            if (option.orderId().equals(current.orderId()) && sameMode(option.param(), current.param())) {
                index = i;
                options.set(i, current);
                break;
            }
        }
        refresh();
    }

    /** The longest label the slot shows, for its width. */
    static Component widest() {
        return label(new BirthOrder(GoldExperienceOrders.TIMED_RETURN.getId(), OrderParam.ticks(1200)));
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

    private boolean inAnotherSlot(@Nullable BirthOrder order) {
        return order != null && slots.stream().anyMatch(slot -> {
            BirthOrder chosen = slot.options.get(slot.index);
            return slot != this && chosen != null && chosen.orderId().equals(order.orderId());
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
        setMessage(label(chosen));
        Component what = chosen != null ? typeOf(chosen).description() : Component.translatable(TEXT + "none.desc");
        setTooltip(Tooltip.create(Component.empty().append(what).append("\n").append(Component.translatable(TEXT + "hint"))));
    }

    private static Component label(@Nullable BirthOrder order) {
        Component name;
        if (order == null) {
            name = Component.translatable(TEXT + "none");
        }
        else if (order.param().shape() == OrderParam.Shape.TICKS) {
            name = Component.translatable(TEXT + "timed", typeOf(order).name(), order.param().ticks() / 20);
        }
        else if (order.param().shape() == OrderParam.Shape.MODE) {
            name = Component.translatable(TEXT + "mode", typeOf(order).name(),
                    Component.translatable((order.orderId().equals(CoreOrders.STANCE.getId())
                            ? "jojo_ripples.stance." : typeOf(order).translationKey() + ".mode.") + order.param().mode()));
        }
        else {
            name = typeOf(order).name();
        }
        return Component.translatable(TEXT + "slot", name);
    }

    private static CreatureOrderType typeOf(BirthOrder order) {
        return CreatureOrders.type(order.orderId());
    }

    // what the profile offers at birth, each with its default parameter: a third of its longest time, every stance
    private List<BirthOrder> choices() {
        List<BirthOrder> choices = new ArrayList<>();
        for (ResourceLocation id : profile.orderIds()) {
            CreatureOrderType type = CreatureOrders.type(id);
            if (type == null || !type.timing().atBirth()) {
                continue;
            }
            if (type.param() == OrderParamKind.TICKS) {
                int max = maxTicks(id);
                choices.add(new BirthOrder(id, OrderParam.ticks(Math.max(Math.min(STEP_TICKS, max), max / 3 / STEP_TICKS * STEP_TICKS))));
            }
            else if (type.param() == OrderParamKind.MODE) {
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
                choices.add(new BirthOrder(id, OrderParam.NONE));
            }
        }
        return choices;
    }

    private int maxTicks(ResourceLocation id) {
        return Math.max(20, GoldExperienceOrders.maxTicks(id, power));
    }

    private static boolean sameMode(OrderParam a, OrderParam b) {
        return a.shape() != OrderParam.Shape.MODE || a.equals(b);
    }
}
