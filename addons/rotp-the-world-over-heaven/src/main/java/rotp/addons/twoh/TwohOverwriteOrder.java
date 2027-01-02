package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.net.OverwriteWire.FormKind;
import rotp.addons.twoh.net.OverwriteWire.EffectChoice;
import rotp.addons.twoh.net.OverwriteWire.ItemEdit;
import rotp.addons.twoh.net.OverwriteWire.HoldDomain;
import rotp.addons.twoh.net.OverwriteWire.HoldKey;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultRef;
import rotp.addons.twoh.net.OverwriteWire.Preset;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.overwrite.ExternalLedger;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.core.api.overwrite.WriteRequest;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.conversion.FormAnswers;
import rotp.addons.twoh.overwrite.position.PositionInput;
import rotp.addons.twoh.timeflow.TwohTimeFlow;
import rotp.core.subsystems.target.ActionTargetRange;

record TwohOverwriteOrder(ResourceLocation id, TargetMode mode, double magnitude, String shape, String option,
                          boolean permanent, @Nullable UUID record, @Nullable ResultSelection result,
                          @Nullable PositionInput positionInput, @Nullable UUID secondMark,
                          @Nullable TwohItemWriteTarget itemTarget, @Nullable GrantChoice grant,
                          @Nullable TwohWorldRuleOrder worldRule, @Nullable TwohTimeFlow.Selection timeFlow,
                          Map<String, WriteRequest.Input> inputs, @Nullable UUID quoteId, int processSeconds,
                          @Nullable ItemEdit edit) {
    TwohOverwriteOrder {
        inputs = Map.copyOf(inputs);
    }

    TwohOverwriteOrder(ResourceLocation id, TargetMode mode, double magnitude, String shape, String option,
            boolean permanent, @Nullable UUID record, @Nullable ResultSelection result,
            @Nullable PositionInput positionInput, @Nullable UUID secondMark,
            @Nullable TwohItemWriteTarget itemTarget, @Nullable GrantChoice grant,
            @Nullable TwohWorldRuleOrder worldRule, @Nullable TwohTimeFlow.Selection timeFlow) {
        this(id, mode, magnitude, shape, option, permanent, record, result, positionInput, secondMark, itemTarget,
                grant, worldRule, timeFlow, Map.of(), null, 0, null);
    }

    TwohOverwriteOrder withExternal(Map<String, WriteRequest.Input> fields, @Nullable UUID quote) {
        return new TwohOverwriteOrder(id, mode, magnitude, shape, option, permanent, record, result,
                positionInput, secondMark, itemTarget, grant, worldRule, timeFlow, fields, quote, processSeconds, edit);
    }

    int holdSeconds() {
        return worldRule == null ? processSeconds : worldRule.holdSeconds();
    }

    TwohOverwriteOrder withProcessSeconds(int seconds) {
        if (processSeconds == seconds) return this;
        return new TwohOverwriteOrder(id, mode, magnitude, shape, option, permanent, record, result,
                positionInput, secondMark, itemTarget, grant, worldRule, timeFlow, inputs, quoteId, seconds, edit);
    }

    WriteRequest.Parameters parameters() {
        return new WriteRequest.Parameters(magnitude, option, shape, permanent, inputs);
    }

    boolean external() {
        var definition = definition();
        return definition != null && definition.handler() == OverwriteOperationDefinition.Handler.EXTERNAL;
    }

    private static final ResourceLocation WORLD_RULE = TheWorldOverHeavenAddon.id("world_rule");

    TwohOverwriteOrder(ResourceLocation id, TargetMode mode, double magnitude, String shape, String option,
            boolean permanent, @Nullable UUID record, @Nullable ResultSelection result,
            @Nullable PositionInput positionInput, @Nullable UUID secondMark,
            @Nullable TwohItemWriteTarget itemTarget, @Nullable GrantChoice grant) {
        this(id, mode, magnitude, shape, option, permanent, record, result, positionInput,
                secondMark, itemTarget, grant, null, null);
    }

    static TwohOverwriteOrder worldRule(TwohWorldRuleOrder order) {
        return new TwohOverwriteOrder(WORLD_RULE, TargetMode.WORLD, 0, "", "", order.permanent(),
                null, null, null, null, null, null, order, null);
    }

    static TwohOverwriteOrder timeFlow(TwohTimeFlow.Selection selection) {
        return new TwohOverwriteOrder(TwohTimeFlow.ID, TargetMode.WORLD, selection.spec().multiplier(), "", "",
                false, null, null, null, null, null, null, null, selection);
    }

    /** Once he has begun, the place he aimed at stays chosen, even out of his reach. */
    TwohOverwriteOrder placed() {
        return timeFlow == null || timeFlow.aimedAt() == null ? this : timeFlow(new TwohTimeFlow.Selection(
                timeFlow.spec(), timeFlow.dimension(), timeFlow.center(), timeFlow.realm()));
    }

    TwohOverwriteOrder(ResourceLocation id, TargetMode mode, double magnitude, String shape, String option,
            boolean permanent, @Nullable UUID record, @Nullable ResultSelection result) {
        this(id, mode, magnitude, shape, option, permanent, record, result, null, null, null, null);
    }

    TwohOverwriteOrder(ResourceLocation id, TargetMode mode, double magnitude, String shape, String option,
            boolean permanent, @Nullable UUID record, @Nullable ResultSelection result,
            @Nullable PositionInput positionInput, @Nullable UUID secondMark) {
        this(id, mode, magnitude, shape, option, permanent, record, result, positionInput, secondMark, null, null);
    }
    TwohOverwriteOrder(ResourceLocation id, TargetMode mode, double magnitude, String shape, String option,
            boolean permanent, @Nullable UUID record) {
        this(id, mode, magnitude, shape, option, permanent, record, null);
    }

    TwohOverwriteOrder withItemTarget(@Nullable TwohItemWriteTarget target) {
        return new TwohOverwriteOrder(id, mode, magnitude, shape, option, permanent, record, result,
                positionInput, secondMark, target, grant, worldRule, timeFlow, inputs, quoteId, processSeconds, edit);
    }

    TwohOverwriteOrder withMagnitude(double value) {
        return new TwohOverwriteOrder(id, mode, value, shape, option, permanent, record, result,
                positionInput, secondMark, itemTarget, grant, worldRule, timeFlow, inputs, quoteId, processSeconds, edit);
    }

    TwohOverwriteOrder withPermanent(boolean permanent) {
        return new TwohOverwriteOrder(id, mode, magnitude, shape, option, permanent, record, result,
                positionInput, secondMark, itemTarget, grant, worldRule, timeFlow, inputs, quoteId, processSeconds, edit);
    }

    TwohOverwriteOrder withGrant(ItemEdit edit) {
        return new TwohOverwriteOrder(id, mode, magnitude, shape, option, permanent, record, result, positionInput,
                secondMark, itemTarget, GrantChoice.of(edit), worldRule, timeFlow, inputs, quoteId, processSeconds, this.edit);
    }

    /** Every change of the item editor's press. A quick-write slot keeps only its own operation's part. */
    TwohOverwriteOrder withEdit(ItemEdit whole) {
        return new TwohOverwriteOrder(id, mode, magnitude, shape, option, permanent, record, result, positionInput,
                secondMark, itemTarget, grant, worldRule, timeFlow, inputs, quoteId, processSeconds, whole);
    }

    record GrantChoice(List<EffectChoice> effects, int ticks, boolean remove) {
        GrantChoice {
            effects = List.copyOf(effects);
        }

        static GrantChoice of(ItemEdit edit) {
            return new GrantChoice(edit.effects(), edit.permanent() ? -1 : edit.ticks(), edit.removeGrant());
        }

        CompoundTag save() {
            var tag = new CompoundTag();
            tag.putBoolean("remove", remove);
            tag.putInt("ticks", ticks);
            var stored = new ListTag();
            for (var effect : effects) {
                var entry = new CompoundTag();
                entry.putString("id", effect.effect().toString());
                entry.putInt("level", effect.level());
                stored.add(entry);
            }
            tag.put("effects", stored);
            return tag;
        }

        static @Nullable GrantChoice load(CompoundTag tag) {
            var stored = tag.getList("effects", Tag.TAG_COMPOUND);
            if (stored.size() > 256) {
                return null;
            }
            var effects = new ArrayList<EffectChoice>(stored.size());
            for (int i = 0; i < stored.size(); i++) {
                var entry = stored.getCompound(i);
                var id = ResourceLocation.tryParse(entry.getString("id"));
                if (id == null) {
                    return null;
                }
                effects.add(new EffectChoice(id, entry.getInt("level")));
            }
            return new GrantChoice(effects, tag.getInt("ticks"), tag.getBoolean("remove"));
        }
    }

    /** What a change of form ends in, and what he asks of it beside that. */
    record ResultSelection(FormKind kind, ResourceLocation id, int count, FormAnswers answers) {
        ResultSelection(FormKind kind, ResourceLocation id, int count) {
            this(kind, id, count, FormAnswers.NONE);
        }

        @Nullable Item item() {
            return kind == FormKind.ITEM
                    ? BuiltInRegistries.ITEM.getOptional(id).filter(item -> item != Items.AIR).orElse(null)
                    : null;
        }

        @Nullable Block block() {
            return kind == FormKind.BLOCK ? BuiltInRegistries.BLOCK.getOptional(id).orElse(null) : null;
        }

        private static @Nullable ResultSelection fromWire(ResultRef ref) {
            ResourceLocation id = keyByIndex(registry(ref.kind()), ref.registryIndex());
            if (id == null || ref.kind() == FormKind.ITEM && id.equals(BuiltInRegistries.ITEM.getKey(Items.AIR))) {
                return null;
            }
            return new ResultSelection(ref.kind(), id, ref.count(), ref.answers());
        }

        private @Nullable ResultRef wire() {
            if (count < 1 || (kind != FormKind.ITEM && count != 1) || (kind == FormKind.ITEM && item() == null)) {
                return null;
            }
            int index = indexByKey(registry(kind), id);
            return index < 0 ? null : new ResultRef(kind, index, count, answers);
        }

        private static Registry<?> registry(FormKind kind) {
            return switch (kind) {
                case ITEM -> BuiltInRegistries.ITEM;
                case ENTITY -> BuiltInRegistries.ENTITY_TYPE;
                case BLOCK -> BuiltInRegistries.BLOCK;
            };
        }

        private static <T> @Nullable ResourceLocation keyByIndex(Registry<T> registry, int index) {
            T value = registry.byId(index);
            return value != null && registry.getId(value) == index ? registry.getKey(value) : null;
        }

        private static <T> int indexByKey(Registry<T> registry, ResourceLocation id) {
            return registry.getOptional(id).map(registry::getId).orElse(-1);
        }

        private void save(CompoundTag tag) {
            if (kind == FormKind.ITEM) {
                tag.putString("form_item", id.toString());
            }
            else {
                tag.putString("form_kind", kind.name());
                tag.putString("form_id", id.toString());
            }
            tag.putInt("form_count", count);
            tag.put("form_answers", FormAnswers.CODEC.encodeStart(NbtOps.INSTANCE, answers).getOrThrow());
        }

        private static @Nullable ResultSelection load(CompoundTag tag) {
            FormKind kind = tag.contains("form_kind") ? FormKind.valueOf(tag.getString("form_kind")) : FormKind.ITEM;
            ResourceLocation id = ResourceLocation.tryParse(tag.getString(kind == FormKind.ITEM ? "form_item" : "form_id"));
            if (id == null) {
                return null;
            }
            var answers = FormAnswers.CODEC.parse(NbtOps.INSTANCE, tag.getCompound("form_answers")).result().orElse(null);
            if (answers == null) return null;
            var result = new ResultSelection(kind, id, tag.getInt("form_count"), answers);
            return result.wire() == null ? null : result;
        }
    }
    private static final String[] DEFAULT_IDS = {"harm", "erase", "heal", "will_ally", "recall_stand", "revive",
            "cleanse", "fist_erase"};
    private static final TargetMode[] DEFAULT_MODES = {TargetMode.CROSSHAIR, TargetMode.CROSSHAIR, TargetMode.SELF,
            TargetMode.CROSSHAIR, TargetMode.CROSSHAIR, TargetMode.LATEST_DEAD, TargetMode.SELF, TargetMode.SELF};

    static @Nullable TwohOverwriteOrder fromWire(Operation input, @Nullable UUID record) {
        return fromWire(null, input, record, List.of(), null);
    }

    static @Nullable TwohOverwriteOrder fromWire(Operation input, @Nullable UUID record,
            List<ResourceLocation> sealable, @Nullable UUID secondMark) {
        return fromWire(null, input, record, sealable, secondMark);
    }

    static @Nullable TwohOverwriteOrder fromWire(@Nullable ServerPlayer player, Operation input, @Nullable UUID record,
            List<ResourceLocation> sealable, @Nullable UUID secondMark) {
        var definition = OverwriteDefinitions.current().operation(input.operationIndex());
        if (definition == null || definition.handler() == OverwriteOperationDefinition.Handler.TIME_FLOW
                || input.recordIndex() >= 0 && record == null) {
            return null;
        }
        boolean form = definition.handler() == OverwriteOperationDefinition.Handler.FORM;
        var requested = input.result();
        if (form != (requested != null)) {
            return null;
        }
        var result = requested == null ? null : ResultSelection.fromWire(requested);
        if (requested != null && result == null) {
            return null;
        }
        var handler = definition.handler();
        if (handler == OverwriteOperationDefinition.Handler.EXTERNAL) {
            if (input.recordIndex() >= 0 || record != null) return null;
        } else if (!input.inputs().isEmpty() || input.quoteId() != null) {
            return null;
        }
        if ((input.positionInput() != null || input.secondMarkRow() >= 0)
                && (handler != OverwriteOperationDefinition.Handler.POSITION
                    || input.secondMarkRow() >= 0 && secondMark == null)) {
            return null;
        }
        String option;
        if (handler == OverwriteOperationDefinition.Handler.ITEM_ENCHANT) {
            if (player == null || input.optionIndex() < 0) {
                return null;
            }
            var registry = player.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
            var candidate = registry.byId(input.optionIndex());
            if (candidate == null) {
                return null;
            }
            option = registry.getKey(candidate).toString();
        } else if (handler == OverwriteOperationDefinition.Handler.SEAL_ABILITY) {
            option = choice(sealable.stream().map(ResourceLocation::toString).toList(), input.optionIndex());
        } else if (handler == OverwriteOperationDefinition.Handler.CURIOS_SLOTS) {
            option = choice(rotp.addons.twoh.overwrite.slots.CuriosSlotOverwrites.slotIds(), input.optionIndex());
        } else {
            option = choice(definition.options(), input.optionIndex());
        }
        var shapes = definition.shapes();
        String shape = choice(shapes.stream().map(value -> value.name().toLowerCase(Locale.ROOT)).toList(), input.shapeIndex());
        if (option == null || shape == null || !definition.acceptsParameters(input.magnitude(), option, shape)) {
            return null;
        }
        return new TwohOverwriteOrder(definition.id(), input.targetMode(), input.magnitude(), shape,
                definition.resolvedOption(option), input.permanent(), record, result, input.positionInput(), secondMark)
                .withExternal(input.inputs(), input.quoteId());
    }

    private static @Nullable String choice(List<String> choices, int index) {
        if (index < 0) {
            return "";
        }
        return index < choices.size() ? choices.get(index) : null;
    }

    @Nullable OverwriteOperationDefinition definition() {
        return OverwriteDefinitions.current().operation(id);
    }

    @Nullable ResultRef resultRef() {
        return result == null ? null : result.wire();
    }

    /** What he asks of a change of form; nothing for any other write. */
    FormAnswers answers() {
        return result == null ? FormAnswers.NONE : result.answers();
    }

    Operation wire(int recordIndex) {
        return wire(null, recordIndex);
    }

    Operation wire(@Nullable ServerPlayer player, int recordIndex) {
        var current = OverwriteDefinitions.current();
        var definition = current.operation(id);
        if (definition == null) {
            return new Operation(-1, mode, magnitude, -1, -1, permanent, null, -1);
        }
        var ref = resultRef();
        int optionIndex = definition.options().indexOf(option);
        if (definition.handler() == OverwriteOperationDefinition.Handler.CURIOS_SLOTS) {
            optionIndex = rotp.addons.twoh.overwrite.slots.CuriosSlotOverwrites.slotIds().indexOf(option);
        }
        if (player != null && definition.handler() == OverwriteOperationDefinition.Handler.ITEM_ENCHANT) {
            var registry = player.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
            var key = ResourceLocation.tryParse(option);
            var enchantment = key == null ? null : registry.get(key);
            optionIndex = enchantment == null ? -1 : registry.getId(enchantment);
        }
        return new Operation(current.indexOf(id), mode, magnitude,
                definition.shapes().stream().map(OverwriteOperationDefinition::key).toList().indexOf(shape),
                optionIndex, permanent, ref, recordIndex, positionInput, -1, inputs, quoteId);
    }

    private CompoundTag save() {
        CompoundTag saved = new CompoundTag();
        saved.putString("id", id.toString());
        saved.putString("mode", mode.name());
        if (worldRule != null) {
            saved.put("world_rule", worldRule.save());
            return saved;
        }
        if (processSeconds != 0) saved.putInt("hold_seconds", processSeconds);
        saved.putDouble("magnitude", magnitude);
        saved.putString("shape", shape);
        saved.putString("option", option);
        saved.putBoolean("permanent", permanent);
        // Page quotes expire with the session.
        if (!inputs.isEmpty()) saved.put("external", ExternalLedger.saveParameters(parameters()));
        if (record != null) {
            saved.putUUID("record", record);
        }
        if (secondMark != null) saved.putUUID("second_mark", secondMark);
        if (result != null) {
            result.save(saved);
        }
        if (grant != null) {
            saved.put("item_grant", grant.save());
        }
        if (positionInput != null && !(positionInput instanceof PositionInput.Default)) {
            saved.put("position", savePosition(positionInput));
        }
        return saved;
    }

    private static CompoundTag savePosition(PositionInput input) {
        var tag = new CompoundTag();
        switch (input) {
            case PositionInput.Crosshair ignored -> tag.putString("kind", "crosshair");
            case PositionInput.Coordinates coordinates -> {
                tag.putString("kind", "coordinates");
                tag.putString("dimension", coordinates.dimension().toString());
                tag.putDouble("x", coordinates.position().x);
                tag.putDouble("y", coordinates.position().y);
                tag.putDouble("z", coordinates.position().z);
            }
            case PositionInput.ReturnPoint point -> {
                tag.putString("kind", "return_point");
                tag.putInt("slot", point.slot());
                tag.putBoolean("save", point.save());
            }
            case PositionInput.Throw thrust -> {
                tag.putString("kind", "throw");
                tag.putDouble("x", thrust.direction().x);
                tag.putDouble("y", thrust.direction().y);
                tag.putDouble("z", thrust.direction().z);
            }
            case PositionInput.Default ignored -> throw new IllegalArgumentException("Default position is omitted");
        }
        return tag;
    }

    private static PositionInput loadPosition(ServerPlayer player, CompoundTag tag) {
        return switch (tag.getString("kind")) {
            case "crosshair" -> PositionInput.Crosshair.INSTANCE;
            case "coordinates" -> {
                if (!tag.contains("x", Tag.TAG_ANY_NUMERIC) || !tag.contains("y", Tag.TAG_ANY_NUMERIC)
                        || !tag.contains("z", Tag.TAG_ANY_NUMERIC)) throw new IllegalArgumentException("Missing position coordinates");
                var position = new Vec3(tag.getDouble("x"), tag.getDouble("y"), tag.getDouble("z"));
                if (!Double.isFinite(position.x) || !Double.isFinite(position.y) || !Double.isFinite(position.z)) {
                    throw new IllegalArgumentException("Invalid position coordinates");
                }
                yield new PositionInput.Coordinates(ResourceLocation.parse(tag.getString("dimension")), position);
            }
            case "return_point" -> {
                if (!tag.contains("slot", Tag.TAG_INT) || tag.getInt("slot") < 0 || !tag.contains("save", Tag.TAG_BYTE)) {
                    throw new IllegalArgumentException("Invalid return point");
                }
                yield new PositionInput.ReturnPoint(tag.getInt("slot"), tag.getBoolean("save"));
            }
            case "throw" -> new PositionInput.Throw(tag.contains("x", Tag.TAG_ANY_NUMERIC)
                    ? new Vec3(tag.getDouble("x"), tag.getDouble("y"), tag.getDouble("z"))
                    : ActionTargetRange.standLooker(player).getLookAngle());
            default -> throw new IllegalArgumentException("Invalid wheel position");
        };
    }

    private static @Nullable TwohOverwriteOrder load(ServerPlayer player, CompoundTag tag) {
        ResourceLocation id = ResourceLocation.tryParse(tag.getString("id"));
        int seconds = tag.getInt("hold_seconds");
        if (seconds < 0 || seconds != 0 && (id == null
                || !TwohOvertimePreferences.supportsHold(new HoldKey(HoldDomain.OPERATION, id)))) return null;
        if (WORLD_RULE.equals(id)) {
            var order = TwohWorldRuleOrder.load(tag.getCompound("world_rule"));
            return order == null ? null : worldRule(order);
        }
        var definition = id == null ? null : OverwriteDefinitions.current().operation(id);
        if (definition == null || definition.handler() == OverwriteOperationDefinition.Handler.TIME_FLOW) {
            return null;
        }
        double magnitude = tag.getDouble("magnitude");
        boolean itemDurability = definition.handler() == OverwriteOperationDefinition.Handler.ITEM_DURABILITY;
        String option = tag.getString("option");
        String shape = tag.getString("shape");
        var range = definition.magnitude();
        if (!itemDurability && range != null && Double.isFinite(magnitude)) {
            magnitude = Math.clamp(magnitude, range.min(), range.max());
            if (!definition.acceptsParameters(magnitude, option, shape)) {
                magnitude = range.min() + Math.floor((magnitude - range.min()) / range.step()) * range.step();
            }
        }
        if (!Double.isFinite(magnitude) || !definition.acceptsParameters(itemDurability ? 0 : magnitude, option, shape)) {
            return null;
        }
        try {
            boolean form = definition.handler() == OverwriteOperationDefinition.Handler.FORM;
            var result = form ? ResultSelection.load(tag) : null;
            if (form && result == null) return null;
            var grant = tag.contains("item_grant", Tag.TAG_COMPOUND) ? GrantChoice.load(tag.getCompound("item_grant")) : null;
            if (tag.contains("position") && (!tag.contains("position", Tag.TAG_COMPOUND)
                    || definition.handler() != OverwriteOperationDefinition.Handler.POSITION)) return null;
            var position = tag.contains("position") ? loadPosition(player, tag.getCompound("position")) : null;
            var order = new TwohOverwriteOrder(id, TargetMode.valueOf(tag.getString("mode")), magnitude,
                    shape, option, tag.getBoolean("permanent"),
                    tag.hasUUID("record") ? tag.getUUID("record") : null, result, position,
                    tag.hasUUID("second_mark") ? tag.getUUID("second_mark") : null, null, grant);
            if (tag.contains("external")) {
                if (!order.external()) return null;
                order = order.withExternal(ExternalLedger.loadParameters(tag.getCompound("external")).inputs(), null);
            }
            if (order.external()) {
                var schema = OverwriteDefinitions.current().schema(id);
                var selected = schema == null ? null : schema.modes().get(option);
                if (selected == null || !selected.accepts(order.parameters())) return null;
            }
            return order.withProcessSeconds(seconds);
        }
        catch (IllegalArgumentException badMode) {
            return null;
        }
    }

    private @Nullable ItemEdit itemEditWire() {
        var kind = TwohItemOverwrite.kind(definition());
        if (kind == null) {
            return null;
        }
        return switch (kind) {
            case AURA, MEAL -> grant == null ? null : new ItemEdit(kind.name().toLowerCase(Locale.ROOT),
                    grant.effects(), grant.ticks(), grant.ticks() == -1, grant.remove(), 0, false, false);
            case DURABILITY -> new ItemEdit("durability", List.of(), 0, false, false, (int) magnitude, false, false);
            case UNBREAKABLE -> new ItemEdit("durability", List.of(), 0, false, false, 0, magnitude != 0, false);
            case NEVER_CONSUMED -> new ItemEdit("never_consumed", List.of(), 0, false, false, 0, false, magnitude != 0);
            default -> null;
        };
    }

    private static @Nullable TwohOverwriteOrder defaultPreset(ServerPlayer player, int slot) {
        if (slot < 0 || slot >= DEFAULT_IDS.length) {
            return null;
        }
        var id = TheWorldOverHeavenAddon.id(DEFAULT_IDS[slot]);
        var definition = OverwriteDefinitions.current().operation(id);
        if (definition == null) {
            return null;
        }
        String option = slot == 2 ? "full" : definition.defaultOption();
        var order = new TwohOverwriteOrder(id, DEFAULT_MODES[slot], definition.defaultMagnitude(), "", option, false, null);
        return order.withOwnSeconds(player);
    }

    /** With the time he set for this operation, where it has one. */
    TwohOverwriteOrder withOwnSeconds(ServerPlayer player) {
        var definition = definition();
        return definition == null || !definition.timed() ? this : withProcessSeconds(
                TwohOvertimePreferences.get(player).holdSeconds(new HoldKey(HoldDomain.OPERATION, id)));
    }

    static @Nullable TwohOverwriteOrder armed(ServerPlayer player) {
        CompoundTag loadout = TwohOvertimePreferences.get(player).loadout();
        return loadout.contains("armed") ? load(player, loadout.getCompound("armed")) : null;
    }

    static @Nullable TwohOverwriteOrder preset(ServerPlayer player, int slot) {
        CompoundTag loadout = TwohOvertimePreferences.get(player).loadout();
        String key = "slot" + slot;
        return loadout.contains(key) ? load(player, loadout.getCompound(key)) : defaultPreset(player, slot);
    }

    static void store(ServerPlayer player, TwohOverwriteOrder order, int slot) {
        CompoundTag loadout = TwohOvertimePreferences.get(player).loadout();
        if (slot >= 0) {
            loadout.put("slot" + slot, order.save());
        }
        else {
            loadout.put("armed", order.save());
        }
        TwohOvertimePreferences.setLoadout(player, loadout);
    }

    static void clearPreset(ServerPlayer player, int slot) {
        var loadout = TwohOvertimePreferences.get(player).loadout();
        // An absent slot still supplies its shipped default for older saves.
        loadout.put("slot" + slot, new CompoundTag());
        TwohOvertimePreferences.setLoadout(player, loadout);
    }

    static int selectedSlot(ServerPlayer player) {
        var loadout = TwohOvertimePreferences.get(player).loadout();
        return loadout.contains("selected_slot", Tag.TAG_INT) ? loadout.getInt("selected_slot") : -1;
    }

    static void select(ServerPlayer player, TwohOverwriteOrder order, int slot) {
        var loadout = TwohOvertimePreferences.get(player).loadout();
        loadout.put("armed", order.save());
        loadout.putInt("selected_slot", slot);
        TwohOvertimePreferences.setLoadout(player, loadout);
    }

    static void clearSelection(ServerPlayer player) {
        var loadout = TwohOvertimePreferences.get(player).loadout();
        loadout.put("armed", new CompoundTag());
        loadout.putInt("selected_slot", -1);
        TwohOvertimePreferences.setLoadout(player, loadout);
    }

    static List<Preset> presets(ServerPlayer player) {
        List<Preset> result = new ArrayList<>(8);
        for (int slot = 0; slot < 8; slot++) {
            var order = preset(player, slot);
            if (order != null) {
                var world = order.worldRule() == null ? null : order.worldRule().wire();
                if (order.worldRule() == null || world != null) {
                    result.add(new Preset(slot, order.wire(player, -1), world, order.itemEditWire(), order.holdSeconds()));
                }
            }
        }
        return List.copyOf(result);
    }
}
