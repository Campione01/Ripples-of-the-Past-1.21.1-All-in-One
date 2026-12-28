package rotp.addons.twoh;

import java.util.UUID;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohItemOverwrite.Preparation;
import rotp.addons.twoh.TwohLivingForms.Quote;
import rotp.addons.twoh.TwohOverwriteOrder.ResultSelection;
import rotp.addons.twoh.net.OverwriteWire.FormKind;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.overwrite.ArenaHold;
import rotp.addons.twoh.overwrite.ItemGrantComponents;
import rotp.addons.twoh.overwrite.ItemLook;
import rotp.addons.twoh.overwrite.ItemWrites.Origin;
import rotp.addons.twoh.overwrite.Looks;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.FormAnswers;
import rotp.addons.twoh.overwrite.conversion.FormTable.Source;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.realm.RealmPricing;
import rotp.core.api.entity.BossLikeEntities;

/**
 * A change of form that is only seen: the being stays itself, the stack the item it is. It costs the same whatever it shows, asks
 * for nothing he has owned and lasts as long as he likes. Server side.
 */
final class TwohLooks {
    private static final FormAnswers LOOKS_ONLY = new FormAnswers(0, false, true, false);

    private TwohLooks() {}

    /** Whether the order gives a stack another picture, one in his hand or on the ground. */
    static boolean isOnStack(TwohOverwriteRuntime.Bound target, TwohOverwriteOrder order) {
        return order.answers().looksOnly() && order.result().kind() == FormKind.ITEM && (target.object() != null
                || target.kind() == TargetKind.HELD_MAIN || target.kind() == TargetKind.HELD_OFF);
    }

    static Quote quote(ServerPlayer caster, LivingEntity target, OverwriteOperationDefinition definition, TwohOverwriteOrder order,
            ConversionResult shown) {
        var source = target == caster ? Source.SELF : target instanceof ServerPlayer ? Source.PLAYER : Source.LIVING;
        var decision = TwohCorpseLimits.check(caster, definition, new TwohCorpseLimits.Params(order.magnitude(),
                TwohCorpseLimits.lookVariant(source, BossLikeEntities.is(target)), 1));
        if (decision.status() == TwohCorpseLimits.Status.DENY) return refused(TwohOverwriteChecks.corpseRefusal(decision));
        var realm = RealmPricing.written(caster, definition.realmPrice(), target, null, order.permanent());
        UUID session = realm.binding().orElse(null);
        Code code = Looks.refusal(caster, target, definition, shown, session);
        if (code != Code.OK) return refused(code);
        var formula = TwohOverwriteView.cost();
        double factor = formula.livingFactor(TwohOverwriteView.livingKind(caster, target), target.getMaxHealth(), false);
        double time = OverwriteCost.timeFactor(20L * TwohOverwritePlans.formSeconds(order), caster != target);
        return new Quote(Code.OK, formula.look(factor, time, realm.factor(), TwohOverwriteView.multiplier()).souls(), shown, session, null);
    }

    private static Quote refused(Code code) {
        return new Quote(code, 0, null, null, null);
    }

    static boolean write(ServerPlayer caster, LivingEntity target, OverwriteOperationDefinition definition, TwohOverwriteOrder order,
            Quote quote) {
        return Looks.write(caster, target, definition, quote.result(), TwohOverwritePlans.formSeconds(order), quote.cost(), quote.realm());
    }

    /**
     * Another picture for the stack he has locked; {@link TwohItemOverwrite} says what a preparation is.
     *
     * @param arena the arena that it ends with; null for one that lasts. The price is the whole one either way
     */
    static Preparation prepare(ServerPlayer player, @Nullable TwohItemWriteTarget target, @Nullable Entity drop,
            OverwriteOperationDefinition definition, TwohOverwriteOrder order, @Nullable UUID arena) {
        if (target == null || TwohBlockFormArea.multiple(order.shape())) return Preparation.fail(Code.WRONG_TARGET);
        ItemStack stack = target.current(player, drop);
        return stack.isEmpty() ? Preparation.fail(Code.TARGET_LOST) : prepare(player, stack, definition, order, arena);
    }

    /** {@code stack} is what lies in a cell; it stays as it is. {@code arena} as above. */
    static Preparation prepare(ServerPlayer player, ItemStack stack, OverwriteOperationDefinition definition, TwohOverwriteOrder order,
            @Nullable UUID arena) {
        Item shown = order.result() == null ? null : order.result().item();
        if (shown == null) return Preparation.fail(Code.WRONG_TARGET);
        Code allowed = OverwriteAvailability.checkEnabled(definition, TwohOverwriteView.rules(), order.magnitude());
        if (allowed != Code.OK) return Preparation.fail(allowed);
        if (StandProof.protects(stack)) return Preparation.fail(Code.SPECIAL);
        // What lasts is written as if no other look on the stack ended with an arena.
        ItemStack base = stack.copy();
        boolean bared = arena == null && ArenaHold.takeOff(base, ArenaHold.Kind.LOOK);
        ItemLook look = base.get(ItemGrantComponents.LOOK.get());
        if (stack.is(shown) || look != null && look.end() == 0 && look.item().equals(order.result().id())
                && look.origin().author().equals(player.getUUID())) {
            return bared && !stack.is(shown) ? Preparation.success(0, base, copy -> true) : Preparation.fail(Code.ALREADY_EXISTS);
        }
        int seconds = TwohOverwritePlans.formSeconds(order);
        long souls = TwohOverwriteView.cost().look(1, OverwriteCost.timeFactor(20L * seconds, false), 1,
                TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER)).souls();
        return Preparation.success(souls, base, copy -> {
            long now = player.server.overworld().getGameTime();
            copy.set(ItemGrantComponents.LOOK.get(), new ItemLook(order.result().id(), seconds == 0 ? 0 : now + 20L * seconds,
                    new Origin(UUID.randomUUID(), player.getUUID(), now)));
            if (arena != null) ArenaHold.cover(base, copy, ArenaHold.Kind.LOOK, arena);
            return true;
        });
    }

    /**
     * How the row of a look tells a page what it shows, and which one to take back.
     *
     * @param word {@link ConversionResult#word} of what it shows
     */
    static Operation row(ResourceLocation operation, String word, int index) {
        var shown = ConversionResult.read(word).map(result -> new ResultSelection(switch (result.kind()) {
            case CREATURE, OBJECT -> FormKind.ENTITY;
            case ITEM -> FormKind.ITEM;
            case BLOCK -> FormKind.BLOCK;
        }, result.id(), 1, LOOKS_ONLY)).orElse(null);
        return new TwohOverwriteOrder(operation, TargetMode.CROSSHAIR, 0, "", "", false, null, shown).wire(index);
    }
}
