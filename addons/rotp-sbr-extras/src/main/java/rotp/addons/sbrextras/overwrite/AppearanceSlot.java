package rotp.addons.sbrextras.overwrite;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.FeatureState;
import rotp.addons.sbrextras.mount.MountSlot;
import rotp.addons.sbrextras.mount.MountSync;
import rotp.addons.sbrextras.mount.MountWardrobe;
import rotp.addons.sbrextras.wardrobe.AppearanceLayers;
import rotp.addons.sbrextras.wardrobe.AppearanceLayers.Layer;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OperationSchema.Field;
import rotp.core.api.overwrite.OperationSchema.Label;
import rotp.core.api.overwrite.OperationSchema.Mode;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModItemDataComponents;
import rotp.core.mechanics.clothes.EntityClothesInventory;
import rotp.core.mechanics.clothes.itemdata.ClothesSlotType;

/** One source-owned display layer, independent of physical clothing, tack and name changes. */
final class AppearanceSlot extends ExtrasProvider {
    private static final Field SLOT = new Field(OperationSchema.InputKind.CHOICE, true, Optional.empty(),
            Set.of("head", "chest", "legs", "feet"));
    private static final Field APPEARANCE = new Field(OperationSchema.InputKind.REGISTRY_ID, true, Optional.empty(),
            Set.of());

    AppearanceSlot() {
        super("appearance_slot", Feature.CLOTHING_AND_TACK, OperationSchema.Kind.STATE, Map.of(
                "slot", new Mode(Set.of(SubjectRef.Kind.SELF, SubjectRef.Kind.PLAYER, SubjectRef.Kind.MOB),
                        OperationSchema.Intent.NEUTRAL, OperationSchema.SelfAccess.DIRECT, Optional.empty(),
                        Set.of(), Map.of("slot", SLOT, "appearance", APPEARANCE)),
                "coat", new Mode(Set.of(SubjectRef.Kind.MOB), OperationSchema.Intent.NEUTRAL,
                        OperationSchema.SelfAccess.DIRECT, Optional.empty(), Set.of(), Map.of("appearance", APPEARANCE))));
    }

    private static String slot(WriteRequest request) {
        if (request.parameters().option().equals("coat")) return "coat";
        return request.parameters().inputs().get("slot") instanceof WriteRequest.Selection selection
                ? selection.key() : "";
    }

    private static LivingEntity wearer(WriteRequest request) {
        if (!(entity(request) instanceof LivingEntity target) || !target.isAlive()) return null;
        return switch (request.target().kind()) {
            case SELF -> target == request.writer() ? target : null;
            case PLAYER -> target instanceof ServerPlayer && target != request.writer() ? target : null;
            case MOB -> target instanceof Mob mob && (MountWardrobe.supports(mob) || AppearanceLayers.humanoid(mob))
                    ? target : null;
            default -> null;
        };
    }

    @Override
    public List<Choice> choices(WriteRequest request, String field) {
        var mode = schema().getFirst().modes().get(request.parameters().option());
        LivingEntity target = wearer(request);
        if (target == null || mode == null || !mode.targets().contains(request.target().kind())
                || !mode.inputs().containsKey(field) || !request.tier().allows(request.parameters().option())
                || !FeatureState.get(request.level()).allowsNew(Feature.CLOTHING_AND_TACK)) return List.of();
        if (field.equals("slot")) {
            return Arrays.stream(ClothesSlotType.values())
                    .filter(part -> part != ClothesSlotType.FEET || AppearanceLayers.humanoid(target))
                    .map(ClothesSlotType::getSerializedName)
                    .map(key -> new Choice(key, new Label(
                            "overwrite.rotp_twoh.op.rotp_sbr_extras.sbr/appearance_slot.slot." + key, List.of())))
                    .toList();
        }
        String slot = slot(request);
        if (slot.isEmpty()) return List.of();
        String label = slot.equals("coat") ? "character" : "clothes";
        return request.level().holderLookup(JojoRegistries.CLOTHES_SETS_REG_KEY).listElements()
                .map(holder -> holder.key().location())
                .filter(id -> AppearanceLayers.accepts(target, slot, id)).sorted()
                .map(id -> new Choice(id.toString(), new Label(id.toLanguageKey(label), List.of()))).toList();
    }

    @Override
    protected WritePlan preview(WriteRequest request) {
        LivingEntity target = wearer(request);
        String slot = slot(request);
        ResourceLocation id = ((WriteRequest.RegistryId) request.parameters().inputs().get("appearance")).id();
        if (target == null || !AppearanceLayers.accepts(target, slot, id)) {
            return new Refusal(Refusal.Code.WRONG_TARGET);
        }
        CompoundTag data = new CompoundTag();
        data.putUUID("wearer", target.getUUID());
        data.putString("slot", slot);
        data.putString("appearance", id.toString());
        String generation = generation(target, slot);
        data.putString("before", generation);
        return ready(request, data, participant(request.target(), "appearance/" + slot, generation));
    }

    private static String generation(LivingEntity target, String slot) {
        for (Layer layer : AppearanceLayers.layers(target).reversed()) {
            if (layer.slot().equals(slot) && layer.expiresAt() > target.level().getGameTime()) {
                return layer.recordId().toString();
            }
        }
        if (slot.equals("coat")) return MountSync.coat((Mob) target).map(ResourceLocation::toString).orElse("native");
        ClothesSlotType part = ClothesSlotType.valueOf(slot.toUpperCase(java.util.Locale.ROOT));
        ItemStack stack;
        if (target instanceof Mob mount && MountWardrobe.supports(mount)) {
            stack = MountWardrobe.equipped(mount, MountSlot.valueOf(part.name()));
        } else {
            var clothes = EntityClothesInventory.getExisting(target);
            stack = clothes == null ? ItemStack.EMPTY : clothes.getClothingPiece(part);
        }
        var piece = stack.get(ModItemDataComponents.CLOTHES_PIECE);
        return piece == null ? "native" : piece.getClothesSet().unwrapKey().orElseThrow().location().toString()
                + "/" + piece.getSubType();
    }

    @Override
    protected ApplyResult commit(ApplyContext context, WritePlan.Ready plan) {
        LivingEntity target = wearer(context.request());
        if (target == null) return new Refusal(Refusal.Code.TARGET_LOST);
        var layers = new ArrayList<>(AppearanceLayers.layers(target));
        if (layers.stream().anyMatch(layer -> layer.recordId().equals(context.recordId()))) {
            return new Refusal(Refusal.Code.CONFLICT);
        }
        var tag = plan.nativePlan();
        tag.putUUID("record", context.recordId());
        layers.add(new Layer(context.recordId(), tag.getString("slot"), ResourceLocation.parse(tag.getString("appearance")),
                context.expiresAt().orElse(Long.MAX_VALUE)));
        AppearanceLayers.replace(target, layers);
        return new Receipt(1, tag);
    }

    @Override
    protected RestoreOutcome undo(RestoreContext context, CompoundTag data) {
        return resolve(context, data, false);
    }

    @Override
    public RestoreOutcome reconcile(RestoreContext context, Receipt receipt) {
        if (receipt.version() != 1 || !context.operationId().equals(schema().getFirst().operationId())
                || !context.handlerId().equals(ExtrasAddon.id("appearance_slot"))) return RestoreOutcome.UNAVAILABLE;
        return resolve(context, receipt.data(), true);
    }

    private static RestoreOutcome resolve(RestoreContext context, CompoundTag data, boolean reconnect) {
        if (!data.hasUUID("record") || !data.getUUID("record").equals(context.recordId())
                || context.participants().size() != 1
                || !(context.participants().getFirst().subject() instanceof SubjectRef.Entity subject)
                || !data.hasUUID("wearer") || !subject.entityId().equals(data.getUUID("wearer"))) {
            return RestoreOutcome.CONFLICT;
        }
        LivingEntity target = resolveTarget(context, subject);
        if (target == null) return RestoreOutcome.UNAVAILABLE;
        List<Layer> layers = AppearanceLayers.layers(target);
        var owned = layers.stream().filter(layer -> layer.recordId().equals(context.recordId())).findFirst();
        String slot = data.getString("slot");
        if (owned.isEmpty()) {
            return layers.stream().anyMatch(layer -> layer.slot().equals(slot))
                    ? RestoreOutcome.SUPERSEDED : RestoreOutcome.FINISHED;
        }
        Layer layer = owned.get();
        if (!layer.slot().equals(slot) || !layer.appearance().toString().equals(data.getString("appearance"))) {
            return RestoreOutcome.CONFLICT;
        }
        if (reconnect && layer.expiresAt() > context.gameTime() && target.isAlive()) {
            if (!AppearanceLayers.accepts(target, slot, layer.appearance())) return RestoreOutcome.UNAVAILABLE;
            if (AppearanceLayers.humanoid(target) && AppearanceLayers.humanView(target).isEmpty()) {
                AppearanceLayers.refresh(target);
            }
            return RestoreOutcome.ACTIVE;
        }
        // Removing an older, covered source never erases or resurrects a different write.
        AppearanceLayers.replace(target, layers.stream().filter(other -> !other.equals(layer)).toList());
        return RestoreOutcome.RESTORED;
    }

    private static LivingEntity resolveTarget(RestoreContext context, SubjectRef.Entity subject) {
        if (subject.kind() != SubjectRef.Kind.MOB) return player(context, subject);
        for (var level : context.server().getAllLevels()) {
            if (level.getEntity(subject.entityId()) instanceof Mob mob) return mob;
        }
        return null;
    }
}
