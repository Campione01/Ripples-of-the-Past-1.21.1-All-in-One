package rotp.addons.twoh;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import rotp.addons.twoh.net.OverwriteWire.InputKind;
import rotp.addons.twoh.net.OverwriteWire.RuleForm;
import rotp.addons.twoh.net.OverwriteWire.RuleScope;
import rotp.addons.twoh.net.OverwriteWire.WorldOrder;
import rotp.addons.twoh.net.OverwriteWire.WorldRuleDefinition;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Form;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.addons.twoh.worldrules.WorldRuleViews;

/**
 * Keeps stable IDs and input values after resolving indices on the server's catalogue.
 *
 * @param permanent see {@link TwohWorldRules.Request}
 */
record TwohWorldRuleOrder(ResourceLocation id, String option, RuleScope scope, RuleForm form, int radius,
        InputKind inputKind, int holdSeconds, boolean permanent) {
    TwohWorldRuleOrder(ResourceLocation id, String option, RuleScope scope, RuleForm form, int radius,
            InputKind inputKind) {
        this(id, option, scope, form, radius, inputKind, 0, false);
    }

    TwohWorldRuleOrder {
        if (holdSeconds < 0 || holdSeconds != 0 && form != RuleForm.MAINTAINED) {
            throw new IllegalArgumentException("Invalid world rule duration");
        }
    }

    TwohWorldRuleOrder withHoldSeconds(int seconds) {
        return new TwohWorldRuleOrder(id, option, scope, form, radius, inputKind, seconds, permanent);
    }

    TwohWorldRuleOrder withPermanent(boolean whole) {
        return new TwohWorldRuleOrder(id, option, scope, form, radius, inputKind, holdSeconds, whole);
    }

    static @Nullable TwohWorldRuleOrder fromWire(List<WorldRuleDefinition> definitions, WorldOrder wire) {
        if (wire.ruleIndex() >= definitions.size()) {
            return null;
        }
        var definition = definitions.get(wire.ruleIndex());
        if (!definition.scopes().contains(wire.scope()) || !definition.forms().contains(wire.form())) {
            return null;
        }
        int index = wire.optionIndex();
        var kind = definition.inputKind();
        if ((kind == InputKind.INTEGER) != (wire.integerValue() != null)) {
            return null;
        }
        String option = switch (kind) {
            case NONE -> index == -1 ? "" : null;
            case CHOICE -> index >= 0 && index < definition.options().size() ? definition.options().get(index) : null;
            case BOOLEAN -> index == 0 ? "false" : index == 1 ? "true" : null;
            case INTEGER -> definition.integerBounds() == null ? null : wire.integerValue().toString();
        };
        return option == null ? null
                : new TwohWorldRuleOrder(definition.id(), option, wire.scope(), wire.form(), wire.radius(), kind);
    }

    @Nullable WorldOrder wire() {
        return wire(WorldRuleViews.definitions());
    }

    @Nullable WorldOrder wire(List<WorldRuleDefinition> definitions) {
        for (int index = 0; index < definitions.size(); index++) {
            var definition = definitions.get(index);
            if (!definition.id().equals(id)) continue;
            var selection = optionIndex(definition);
            return selection == null ? null : new WorldOrder(index, selection, scope, form, radius,
                    inputKind == InputKind.INTEGER ? integerValue(option) : null);
        }
        return null;
    }

    boolean matchesDefinition() {
        var definition = WorldRuleViews.definition(id);
        return definition != null && optionIndex(definition) != null;
    }

    private @Nullable Integer optionIndex(WorldRuleDefinition definition) {
        if (definition.inputKind() != inputKind || !definition.scopes().contains(scope)
                || !definition.forms().contains(form)) {
            return null;
        }
        if (inputKind == InputKind.NONE) {
            return option.isEmpty() ? -1 : null;
        }
        if (inputKind == InputKind.INTEGER) {
            return definition.integerBounds() != null && integerValue(option) != null ? -1 : null;
        }
        int index = inputKind == InputKind.BOOLEAN ? booleanIndex(option) : definition.options().indexOf(option);
        return index < 0 ? null : index;
    }

    private static int booleanIndex(String option) {
        return switch (option) {
            case "false" -> 0;
            case "true" -> 1;
            default -> -1;
        };
    }

    private static @Nullable Integer integerValue(String option) {
        try {
            int value = Integer.parseInt(option);
            return option.equals(Integer.toString(value)) ? value : null;
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    CompoundTag save() {
        var tag = new CompoundTag();
        tag.putString("rule", id.toString());
        tag.putString("option", option);
        tag.putString("scope", scope.name());
        tag.putString("form", form.name());
        tag.putInt("radius", radius);
        if (holdSeconds != 0) tag.putInt("hold_seconds", holdSeconds);
        if (permanent) tag.putBoolean("permanent", true);
        if (inputKind == InputKind.BOOLEAN || inputKind == InputKind.INTEGER) {
            tag.putString("inputKind", inputKind.name());
        }
        return tag;
    }

    static @Nullable TwohWorldRuleOrder load(CompoundTag tag) {
        var id = ResourceLocation.tryParse(tag.getString("rule"));
        if (id == null) {
            return null;
        }
        int radius = tag.getInt("radius");
        try {
            var scope = RuleScope.valueOf(tag.getString("scope"));
            var form = RuleForm.valueOf(tag.getString("form"));
            var option = tag.getString("option");
            var kind = tag.contains("inputKind") ? InputKind.valueOf(tag.getString("inputKind"))
                    : option.isEmpty() ? InputKind.NONE : InputKind.CHOICE;
            if (radius < 0 || scope != RuleScope.RADIUS && radius != 0
                    || kind == InputKind.INTEGER && integerValue(option) == null
                    || kind == InputKind.BOOLEAN && booleanIndex(option) < 0) {
                return null;
            }
            return new TwohWorldRuleOrder(id, option, scope, form, radius, kind, tag.getInt("hold_seconds"),
                    tag.getBoolean("permanent"));
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    TwohWorldRules.Quote preview(ServerPlayer player) {
        return preview(player, player.blockPosition());
    }

    TwohWorldRules.Quote preview(ServerPlayer player, BlockPos center) {
        return matchesDefinition() ? TwohWorldRules.preview(player, request(), center)
                : new TwohWorldRules.Quote(Code.WRONG_TARGET, 0, 0);
    }

    TwohWorldRules.Quote quote(ServerPlayer player) {
        return quote(player, player.blockPosition());
    }

    TwohWorldRules.Quote quote(ServerPlayer player, BlockPos center) {
        return matchesDefinition() ? TwohWorldRules.quote(player, request(), center)
                : new TwohWorldRules.Quote(Code.WRONG_TARGET, 0, 0);
    }

    TwohWorldRules.CastResult cast(ServerPlayer player) {
        return cast(player, player.blockPosition());
    }

    TwohWorldRules.CastResult cast(ServerPlayer player, BlockPos center) {
        return matchesDefinition() ? TwohWorldRules.cast(player, request(), center)
                : new TwohWorldRules.CastResult(Code.WRONG_TARGET, TwohWorldRules.Failure.REFUSED, null);
    }

    boolean global() {
        return scope == RuleScope.DIMENSION || scope == RuleScope.UNIVERSE;
    }

    private TwohWorldRules.Request request() {
        Scope area = switch (scope) {
            case REALM -> Scope.REALM;
            case RADIUS -> Scope.AREA;
            case DIMENSION -> Scope.DIMENSION;
            case UNIVERSE -> Scope.UNIVERSE;
        };
        Form writing = form == RuleForm.MAINTAINED ? Form.HELD : Form.INSCRIBED;
        return new TwohWorldRules.Request(id, option, area, writing, radius, holdSeconds, permanent);
    }
}
