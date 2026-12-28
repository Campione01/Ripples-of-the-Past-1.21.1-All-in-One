package rotp.addons.twoh.client.overwrite.quick;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.stream.IntStream;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.hud.CorpsePower;
import rotp.addons.twoh.client.overwrite.CorpseCaps;
import rotp.addons.twoh.client.overwrite.OwModel.Defs;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwModel.Preset;
import rotp.addons.twoh.client.overwrite.OwRequests;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.OwText;
import rotp.addons.twoh.client.overwrite.QuickSlots;
import rotp.addons.twoh.client.overwrite.WorldModel;
import rotp.addons.twoh.client.overwrite.line.LineOffer;
import rotp.addons.twoh.client.overwrite.line.LinePress;
import rotp.addons.twoh.client.overwrite.line.LineTarget;
import rotp.addons.twoh.net.OverwriteWire;
import rotp.addons.twoh.net.SlotPricesPayload;
import rotp.addons.twoh.net.SlotPricesPayload.Price;
import rotp.addons.twoh.net.TouchPress;
import rotp.core.api.skillbar.SelectionWheelRing;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** The writes he has put into his eight slots in the book, each at the number key of its slot. An empty slot is no entry. */
public final class SlotsSource implements QuickSource {
    private static final List<QuickSeat> SEATS = IntStream.range(0, OverwriteWire.PRESET_SLOTS)
            .mapToObj(slot -> new QuickSeat(id(slot), slot + 1)).toList();
    /** As the page calls him. */
    private static final Component HIMSELF = Component.translatable("gui.rotp_twoh.page.self");

    /** What the entries are made of. */
    private record Facts(List<Preset> slots, Defs defs, int parts, @Nullable OwState.LatestDead dead) {}

    private final SlotPrices prices;
    private final QuickLink press;
    private final Function<LineTarget, Component> names;
    private final LongSupplier souls;
    @Nullable
    private Facts facts;
    private List<QuickEntry> entries = List.of();
    /** The name of what he aims at; null for nothing. */
    @Nullable
    private Component aimed;

    /**
     * @param names the name of what he aims at; null for nothing
     * @param souls how many he has, in whole souls
     */
    public SlotsSource(SlotPrices prices, QuickLink press, Function<LineTarget, Component> names, LongSupplier souls) {
        this.prices = prices;
        this.press = press;
        this.names = names;
        this.souls = souls;
    }

    private static String id(int slot) {
        return "slot/" + (slot + 1);
    }

    @Override
    public List<QuickSeat> seats() {
        return SEATS;
    }

    @Override
    public List<QuickEntry> entries() {
        Facts now = new Facts(OwState.presets(), OwState.defs(), CorpsePower.mask(), OwState.latestDead());
        if (!now.equals(facts)) {
            facts = now;
            entries = now.slots().stream().map(slot -> entry(slot, now)).filter(Objects::nonNull).toList();
        }
        return entries;
    }

    @Nullable
    private static QuickEntry entry(Preset slot, Facts facts) {
        Component name = QuickSlots.name(slot, facts.defs());
        if (name == null) {
            return null;
        }
        OpDef op = facts.defs().op(slot.opIndex()).orElse(null);
        if (op == null) {
            return entry(slot, says(name, WorldModel.scopeLabel(slot.world().scope(), slot.world().radius(), null, true)),
                    QuickSlots.icon(slot, facts.defs()), null);
        }
        String option = slot.option() >= 0 && slot.option() < op.options().size() ? op.options().get(slot.option()).id() : "";
        CorpseCaps.Entry corpse = CorpseCaps.of(op.id());
        return entry(slot, revives(op) && facts.dead() != null
                ? Component.translatable("rotp_twoh.quick.slot.revive", facts.dead().name()) : says(name, QuickSlots.choice(op, slot)),
                OwText.optionIcon(op, option), CorpseCaps.locked(corpse, facts.parts()) ? corpse.gate().needs() : null);
    }

    /** With what tells it apart from another slot of the same name: over which area, with which option, where to. */
    private static Component says(Component name, @Nullable Component choice) {
        return choice == null ? name : Component.empty().append(name).append(" ").append(choice);
    }

    private static QuickEntry entry(Preset slot, Component says, ResourceLocation sprite, @Nullable Component lock) {
        return new QuickEntry(id(slot.slot()), says, SelectionWheelRing.Entry.guiSprite(sprite), QuickEntry.LASTS, lock);
    }

    private static boolean revives(OpDef op) {
        return "revive".equals(op.id().getPath());
    }

    @Override
    @Nullable
    public String start() {
        return press.chosen() == TouchPress.NO_SLOT ? null : id(press.chosen());
    }

    @Override
    @Nullable
    public Component target(String id) {
        Preset slot = slot(id);
        Price told = slot == null ? null : prices.of(slot.slot());
        return told == null ? null : switch (told.on()) {
            case TARGET -> aimed;
            case HIMSELF -> HIMSELF;
            case ELSE -> null;
        };
    }

    @Override
    public LineOffer offer(String id) {
        Preset slot = slot(id);
        if (slot == null) {
            return LineOffer.refused(null);
        }
        Price told = prices.of(slot.slot());
        return told == null ? LineOffer.asking() : told.souls() == SlotPricesPayload.NOT_NOW ? LineOffer.refused(null)
                : LineOffer.at(told.souls(), told.souls() <= souls.getAsLong());
    }

    @Override
    public LinePress cast(String id) {
        Preset slot = slot(id);
        return slot == null ? LinePress.refused(null) : press.write(slot.slot());
    }

    @Override
    public LinePress pick(String id) {
        Preset slot = slot(id);
        if (slot == null) {
            return LinePress.refused(null);
        }
        OwRequests.presetPick(slot.slot());
        return LinePress.SENT;
    }

    @Override
    public void tick() {
        LineTarget at = press.aimed();
        aimed = names.apply(at);
        prices.tick(at, press.standing(), OwState.presets(), press::ask);
    }

    @Override
    public void rest() {
        aimed = null;
        prices.forget();
    }

    /** What he has put into the slot of this seat; null for an empty slot, and for a seat that is none. Client thread only. */
    @Nullable
    public static Preset slot(String id) {
        for (Preset slot : OwState.presets()) {
            if (id(slot.slot()).equals(id)) {
                return slot;
            }
        }
        return null;
    }
}
