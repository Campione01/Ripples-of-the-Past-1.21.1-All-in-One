package rotp.addons.sbrextras.overwrite;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.FeatureState;
import rotp.core.api.RotpAddonApi;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OverwriteProvider;
import rotp.core.api.overwrite.OverwriteProviders;
import rotp.core.api.overwrite.PriceTerms;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;

/** Common dispatch for the seven native operations. World state is never held by the registry. */
public abstract class ExtrasProvider implements OverwriteProvider {
    private static final TagKey<Item> STAND_PROOF = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));
    private static final TagKey<Item> CORPSE = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_parts"));
    private static final ResourceLocation TOKEN = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "corpse_token");

    private final ResourceLocation handler;
    private final Feature feature;
    private final OperationSchema schema;

    protected ExtrasProvider(String path, Feature feature, OperationSchema.Kind kind, Map<String, OperationSchema.Mode> modes) {
        this.feature = feature;
        handler = ExtrasAddon.id(path);
        schema = new OperationSchema(ExtrasAddon.id("sbr/" + path), 1, kind, modes);
    }

    public static void setup(FMLCommonSetupEvent event) {
        if (RotpAddonApi.supportsAbi(1) && RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_OVERWRITE_PROVIDERS_V1)) {
            event.enqueueWork(() -> {
                for (ExtrasProvider provider : List.of(new CampHome(), new EquipmentAdjust(), new EquipmentSnapshot(),
                        new PackCount(), new RestStat(), new PlateDetail(), new AppearanceSlot())) {
                    OverwriteProviders.register(ExtrasAddon.MOD_ID, provider.handler, provider);
                }
            });
        }
    }

    @Override
    public final List<OperationSchema> schema() {
        return List.of(schema);
    }

    @Override
    public final WritePlan plan(WriteRequest request) {
        if (!handler.equals(request.handlerId()) || !schema.operationId().equals(request.operationId())
                || !schema.accepts(request.target().kind(), request.parameters())) {
            return new Refusal(Refusal.Code.WRONG_TARGET);
        }
        if (!FeatureState.get(request.level()).allowsNew(feature)) {
            return new Refusal(Refusal.Code.DISABLED, Optional.of(new OperationSchema.Label(
                    "overwrite.rotp_sbr_extras.disabled." + feature.name().toLowerCase(java.util.Locale.ROOT), List.of())));
        }
        if (!request.tier().allows(request.parameters().option())) {
            return new Refusal(Refusal.Code.PART_REQUIRED);
        }
        if (!request.target().dimension().equals(request.level().dimension().location())) {
            return new Refusal(Refusal.Code.TARGET_LOST);
        }
        return preview(request);
    }

    @Override
    public final ApplyResult apply(ApplyContext context, WritePlan.Ready plan) {
        WritePlan current = plan(context.request());
        if (current instanceof Refusal refusal) {
            return refusal;
        }
        if (!current.equals(plan)) {
            return new Refusal(Refusal.Code.TARGET_LOST);
        }
        return commit(context, plan);
    }

    @Override
    public final RestoreOutcome restore(RestoreContext context, Receipt receipt) {
        if (receipt.version() != schema.receiptVersion() || !context.handlerId().equals(handler)
                || !context.operationId().equals(schema.operationId())) {
            return RestoreOutcome.UNAVAILABLE;
        }
        // Disabling a feature stops new writes only. An old receipt remains reversible.
        return undo(context, receipt.data());
    }

    protected abstract WritePlan preview(WriteRequest request);
    protected abstract ApplyResult commit(ApplyContext context, WritePlan.Ready plan);
    protected abstract RestoreOutcome undo(RestoreContext context, CompoundTag data);

    protected final WritePlan.Ready ready(WriteRequest request, CompoundTag tag, WritePlan.Participant... participants) {
        var parameters = request.parameters();
        var mode = schema.modes().get(parameters.option());
        var price = new PriceTerms(parameters.option(), 1, 1, Map.of(), mode.intent());
        return new WritePlan.Ready(parameters, 0, price, List.of(participants), Optional.empty(), Optional.empty(), tag);
    }

    protected static WritePlan.Participant participant(SubjectRef subject, String key, String generation) {
        return new WritePlan.Participant(subject, ExtrasAddon.id(key), generation, OptionalLong.empty());
    }

    protected static ServerLevel level(RestoreContext context, SubjectRef subject) {
        return context.server().getLevel(ResourceKey.create(Registries.DIMENSION, subject.dimension()));
    }

    private static UUID uuid(SubjectRef subject) {
        if (subject instanceof SubjectRef.Entity entity) return entity.entityId();
        if (subject instanceof SubjectRef.Item item) return item.holder();
        return null;
    }

    protected static Entity entity(WriteRequest request) {
        UUID id = uuid(request.target());
        if (id == null) return null;
        boolean writer = id.equals(request.writer().getUUID());
        if (request.target().kind() == SubjectRef.Kind.SELF && !writer) return null;
        Entity found = writer ? request.writer() : request.level().getEntity(id);
        return found != null && found.level() == request.level() && !found.isRemoved() ? found : null;
    }

    protected static ServerPlayer player(WriteRequest request) {
        return entity(request) instanceof ServerPlayer player ? player : null;
    }

    protected static ServerPlayer player(RestoreContext context, SubjectRef subject) {
        UUID id = uuid(subject);
        if (id == null) return null;
        ServerLevel world = level(context, subject);
        if (world != null && world.getEntity(id) instanceof ServerPlayer player) return player;
        return context.actor().filter(actor -> actor.getUUID().equals(id))
                .orElseGet(() -> context.server().getPlayerList().getPlayer(id));
    }

    protected static InteractionHand hand(SubjectRef subject) {
        if (subject instanceof SubjectRef.Item item) {
            return switch (item.location()) {
                case "main_hand", "mainhand" -> InteractionHand.MAIN_HAND;
                case "off_hand", "offhand" -> InteractionHand.OFF_HAND;
                default -> null;
            };
        }
        return subject.kind() == SubjectRef.Kind.SELF || subject.kind() == SubjectRef.Kind.PLAYER
                ? InteractionHand.MAIN_HAND : null;
    }

    /** Match the host's nested item protection and D4C's public custody tag without either dependency. */
    public static boolean protectedItem(ItemStack stack) {
        if (stack.isEmpty()) return false;
        var token = BuiltInRegistries.DATA_COMPONENT_TYPE.get(TOKEN);
        return stack.is(STAND_PROOF) || stack.is(CORPSE) || token != null && stack.has(token)
                || containsProtected(stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItems())
                || containsProtected(stack.getOrDefault(DataComponents.BUNDLE_CONTENTS, BundleContents.EMPTY).items())
                || containsProtected(stack.getOrDefault(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY).getItems());
    }

    private static boolean containsProtected(Iterable<ItemStack> stacks) {
        for (var stack : stacks) {
            if (protectedItem(stack)) return true;
        }
        return false;
    }
}
