package rotp.addons.twoh.client.overwrite;

import java.util.List;

import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.line.LineControl.Switch;
import rotp.addons.twoh.overwrite.OverwriteCost;

import net.minecraft.network.chat.Component;

/**
 * Whether what he writes in his own Dark Dimension ends with it, for a part of the price. It does until he turns that off
 * for this write, which then costs all of it and lasts, unless it stays a part of the ground there. The wire says it the other
 * way round ({@code permanent}). Whether he can choose is the server's word ({@link OwRows#realm}). Client thread.
 */
public final class RealmAnswer {
    public static final String ID = "realm_only";

    private boolean lasts;

    private static boolean offered() {
        return !Double.isNaN(OwRows.realmShare());
    }

    private static boolean offered(OpDef op, int option) {
        var definition = op.source();
        return definition != null && offered() && definition.hasRealmSwitch(
                option >= 0 && option < definition.options().size() ? definition.options().get(option) : "");
    }

    private List<Switch> switches(boolean offered) {
        return offered ? List.of(new Switch(ID, Component.translatable("gui.rotp_twoh.page.realm_only"), !lasts, null, true))
                : List.of();
    }

    /** Empty where he cannot choose. {@code option}: its place in the operation's list, -1 for none. */
    public List<Switch> switches(OpDef op, int option) {
        return switches(offered(op, option));
    }

    /** The same for a change that is no operation of the catalogue and always leaves something behind. */
    public List<Switch> switches() {
        return switches(offered());
    }

    /** Turns over what {@link #switches()} shows. */
    public void turn() {
        lasts = !lasts;
    }

    /** {@link #lasts(OpDef, int)} for what {@link #switches()} is for. */
    public boolean lasts() {
        return lasts && offered();
    }

    /** Turns it over when {@code id} is its own and he can choose; says whether it did. */
    public boolean turn(String id, OpDef op, int option) {
        if (!id.equals(ID) || !offered(op, option)) {
            return false;
        }
        lasts = !lasts;
        return true;
    }

    /** What goes out with the order: it is to last. */
    public boolean lasts(OpDef op, int option) {
        return lasts && offered(op, option);
    }

    /** What is paid as it is set, of a full price in souls that this client works out itself; what is not positive stays. */
    public long price(long souls, OpDef op, int option) {
        return souls > 0 && !lasts && offered(op, option) ? OverwriteCost.share(souls, OwRows.realmShare()) : souls;
    }
}
