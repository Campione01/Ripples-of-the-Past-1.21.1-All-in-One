package rotp.addons.twoh.client.overwrite.page;

import static rotp.addons.twoh.client.overwrite.page.PageOps.holdKey;

import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.TwohStands;
import rotp.addons.twoh.client.hud.CorpsePower;
import rotp.addons.twoh.client.overwrite.AttrCatalogue;
import rotp.addons.twoh.client.overwrite.EnchantmentChoice;
import rotp.addons.twoh.client.overwrite.IndividualTimeStates;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwModel.Page;
import rotp.addons.twoh.client.overwrite.OwPrefs;
import rotp.addons.twoh.client.overwrite.OwQuotes;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.WriteReceipts.Receipt;
import rotp.addons.twoh.client.overwrite.fx.IndividualTimeFx;
import rotp.addons.twoh.client.overwrite.past.KnownPast;
import rotp.addons.twoh.client.overwrite.past.ToldPast;
import rotp.addons.twoh.net.OverwriteWire.HoldKey;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;

/** The session this client has open. Who shows it gives its snapshot, and the times he has set there. */
abstract class ClientSession implements PageSession {
    /** How the session he looks at goes on. */
    enum Turn {
        /** It has ended, or he cannot write any more. */
        OVER,
        SAME,
        /** Under a new number: rows keep theirs, and what is gone is not listed any more. */
        RENEWED,
        /** The server opened another one. */
        ANOTHER
    }

    private final Kept kept = new Kept();

    /**
     * Keeps the session alive that {@code shown} belongs to and says how it goes on, for whoever shows it: once each client
     * tick. The page to go on with is then {@link OwState#page()}.
     */
    static Turn turn(Page shown) {
        Page latest = OwState.page();
        Player player = Minecraft.getInstance().player;
        long now = OwState.now();
        if (latest == null || now > latest.expiresAt() || player == null || !TwohStands.isTwoh(player)
                || OwState.twohDisabled()) {
            return Turn.OVER;
        }
        PageKeepAlive.tick(latest.nonce(), now);
        PageRenewal.tick(latest.nonce(), now);
        return OwModel.sameSession(latest.nonce(), shown.nonce()) ? Turn.SAME
                : OwState.renewalOf(latest.nonce(), shown.nonce()) ? Turn.RENEWED : Turn.ANOTHER;
    }

    @Override
    public List<OpDef> operations() {
        return OwState.defs().ops();
    }

    @Override
    public long gameTime() {
        return OwState.now();
    }

    @Override
    @Nullable
    public OwQuotes.Answer answer(OwQuotes.Key order) {
        return OwQuotes.answer(page().nonce(), order, gameTime());
    }

    @Override
    public boolean answers(OwQuotes.Key order) {
        return OwQuotes.answers(page().nonce(), order);
    }

    @Override
    public long lastReceipt() {
        return OwState.lastReceipt();
    }

    @Override
    public List<Receipt> receiptsAfter(long seq) {
        return OwState.receiptsAfter(seq);
    }

    @Override
    public List<Receipt> receiptsSince(long asked) {
        return OwState.receiptsSince(asked);
    }

    @Override
    @Nullable
    public AttrCatalogue.View catalogue(TargetKind kind, int row) {
        return kind == TargetKind.NONE ? null : AttrCatalogue.of(page().nonce(), kind, row, Util.getMillis());
    }

    @Override
    @Nullable
    public ToldPast past(TargetKind kind, int row, boolean whole) {
        return kind != TargetKind.SELF && kind != TargetKind.MARK ? null
                : KnownPast.of(page().nonce(), kind, row, whole, lastReceipt(), Util.getMillis());
    }

    @Override
    @Nullable
    public Level level() {
        return Minecraft.getInstance().level;
    }

    @Override
    @Nullable
    public Registry<Enchantment> enchantments() {
        return EnchantmentChoice.registry();
    }

    @Override
    @Nullable
    public IndividualTimeStates.State timeOf(TargetKind kind, int row) {
        Entity body = body(kind, row);
        return body == null ? null : IndividualTimeFx.states().of(body.getId(), body.getUUID());
    }

    @Override
    @Nullable
    public Entity body(TargetKind kind, int row) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return null;
        }
        return switch (kind) {
            case SELF -> mc.player;
            case MARK -> page().mark(row).map(mark -> mc.level.getEntity(mark.entityId())).orElse(null);
            case CROSSHAIR -> page().crosshair() == null ? null : mc.level.getEntity(page().crosshair().entityId());
            default -> null;
        };
    }

    @Override
    public Places places() {
        return ClientPlaces.INSTANCE;
    }

    @Override
    public int holdSeconds(OpDef op) {
        return op.timed() ? seconds(holdKey(op)) : 0;
    }

    /** The time he set for it, in seconds; 0 for none. */
    int seconds(HoldKey key) {
        return OwPrefs.holdSeconds(key);
    }

    @Override
    @Nullable
    public Component speaking() {
        return OwState.busy();
    }

    @Override
    public int corpseParts() {
        return CorpsePower.mask();
    }

    @Override
    public Kept kept() {
        return kept;
    }
}
