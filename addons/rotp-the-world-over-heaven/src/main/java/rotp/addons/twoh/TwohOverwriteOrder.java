package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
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
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultRef;
import rotp.addons.twoh.net.OverwriteWire.Preset;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.position.PositionInput;
import rotp.addons.twoh.timeflow.TwohTimeFlow;

record TwohOverwriteOrder(ResourceLocation id, TargetMode mode, double magnitude, String shape, String option,
                          boolean permanent, @Nullable UUID record, @Nullable ResultSelection result,
                          @Nullable PositionInput positionInput, @Nullable UUID secondMark,
                          @Nullable TwohItemWriteTarget itemTarget, @Nullable GrantChoice grant,
                          @Nullable TwohWorldRuleOrder worldRule, @Nullable TwohTimeFlow.Selection timeFlow) {
    private static final ResourceLocation WORLD_RULE = TheWorldOverHeavenAddon.id("world_rule");

    TwohOverwriteOrder(ResourceLocation id, TargetMode mode, double magnitude, String shape, String option,
            boolean permanent, @Nullable UUID record, @Nullable ResultSelection result,
            @Nullable PositionInput positionInput, @Nullable UUID secondMark,
            @Nullable TwohItemWriteTarget itemTarget, @Nullable GrantChoice grant) {
        this(id, mode, magnitude, shape, option, permanent, record, result, positionInput,
                secondMark, itemTarget, grant, null, null);
    }

    static TwohOverwriteOrder worldRule(TwohWorldRuleOrder order) {
        return new TwohOverwriteOrder(WORLD_RULE, TargetMode.WORLD, 0, "", "", false,
                null, null, null, null, null, null, order, null);
    }

    static TwohOverwriteOrder timeFlow(TwohTimeFlow.Selection selection) {
        return new TwohOverwriteOrder(TwohTimeFlow.ID, TargetMode.WORLD, selection.spec().multiplier(), "", "",
                false, null, null, null, null, null, null, null, selection);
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
                positionInput, secondMark, target, grant, worldRule, timeFlow);
    }

    TwohOverwriteOrder withMagnitude(double value) {
        return new TwohOverwriteOrder(id, mode, value, shape, option, permanent, record, result,
                positionInput, secondMark, itemTarget, grant, worldRule, timeFlow);
    }

    TwohOverwriteOrder withPermanent(boolean permanent) {
        return new TwohOverwriteOrder(id, mode, magnitude, shape, option, permanent, record, result,
                positionInput, secondMark, itemTarget, grant, worldRule, timeFlow);
    }

    TwohOverwriteOrder withGrant(ItemEdit edit) {
        var choice = new GrantChoice(edit.effects(), edit.permanent() ? -1 : edit.ticks(), edit.removeGrant());
        return new TwohOverwriteOrder(id, mode, magnitude, shape, option, permanent, record, result,
                positionInput, secondMark, itemTarget, choice, worldRule, timeFlow);
    }

    record GrantChoice(List<EffectChoice> effects, int ticks, boolean remove) {
        GrantChoice {
            effects = List.copyOf(effects);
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

    record ResultSelection(FormKind kind, ResourceLocation id, int count) {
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
            return new ResultSelection(ref.kind(), id, ref.count());
        }

        private @Nullable ResultRef wire() {
            if (count < 1 || (kind != FormKind.ITEM && count != 1) || (kind == FormKind.ITEM && item() == null)) {
                return null;
            }
            int index = indexByKey(registry(kind), id);
            return index < 0 ? null : new ResultRef(kind, index, count);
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
        }

        private static @Nullable ResultSelection load(CompoundTag tag) {
            FormKind kind = tag.contains("form_kind") ? FormKind.valueOf(tag.getString("form_kind")) : FormKind.ITEM;
            ResourceLocation id = ResourceLocation.tryParse(tag.getString(kind == FormKind.ITEM ? "form_item" : "form_id"));
            if (id == null) {
                return null;
            }
            var result = new ResultSelection(kind, id, tag.getInt("form_count"));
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
                definition.resolvedOption(option), input.permanent(), record, result, input.positionInput(), secondMark);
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
                optionIndex, permanent, ref, recordIndex, positionInput, -1);
    }

    private CompoundTag save() {
        CompoundTag saved = new CompoundTag();
        saved.putString("id", id.toString());
        saved.putString("mode", mode.name());
        if (worldRule != null) {
            saved.put("world_rule", worldRule.save());
            return saved;
        }
        saved.putDouble("magnitude", magnitude);
        saved.putString("shape", shape);
        saved.putString("option", option);
        saved.putBoolean("permanent", permanent);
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
                    ? new Vec3(tag.getDouble("x"), tag.getDouble("y"), tag.getDouble("z")) : player.getLookAngle());
            default -> throw new IllegalArgumentException("Invalid wheel position");
        };
    }

    private static @Nullable TwohOverwriteOrder load(ServerPlayer player, CompoundTag tag) {
        ResourceLocation id = ResourceLocation.tryParse(tag.getString("id"));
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
            return new TwohOverwriteOrder(id, TargetMode.valueOf(tag.getString("mode")), magnitude,
                    shape, option, tag.getBoolean("permanent"),
                    tag.hasUUID("record") ? tag.getUUID("record") : null, result, position,
                    tag.hasUUID("second_mark") ? tag.getUUID("second_mark") : null, null, grant);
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

    private static @Nullable TwohOverwriteOrder defaultPreset(int slot) {
        if (slot < 0 || slot >= DEFAULT_IDS.length) {
            return null;
        }
        var id = TheWorldOverHeavenAddon.id(DEFAULT_IDS[slot]);
        var definition = OverwriteDefinitions.current().operation(id);
        if (definition == null) {
            return null;
        }
        String option = slot == 2 ? "full" : definition.defaultOption();
        return new TwohOverwriteOrder(id, DEFAULT_MODES[slot], definition.defaultMagnitude(), "", option, false, null);
    }

    static @Nullable TwohOverwriteOrder armed(ServerPlayer player) {
        CompoundTag loadout = TwohOvertimePreferences.get(player).loadout();
        return loadout.contains("armed") ? load(player, loadout.getCompound("armed")) : null;
    }

    static @Nullable TwohOverwriteOrder preset(ServerPlayer player, int slot) {
        CompoundTag loadout = TwohOvertimePreferences.get(player).loadout();
        String key = "slot" + slot;
        return loadout.contains(key) ? load(player, loadout.getCompound(key)) : defaultPreset(slot);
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
                    result.add(new Preset(slot, order.wire(player, -1), world, order.itemEditWire()));
                }
            }
        }
        return List.copyOf(result);
    }
}
