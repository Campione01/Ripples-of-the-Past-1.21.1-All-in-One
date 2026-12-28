package rotp.addons.frosttraveler.overwrite;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import rotp.addons.frosttraveler.FrostTravelerAddon;
import rotp.addons.frosttraveler.ability.CreamOperations;
import rotp.addons.frosttraveler.ability.CreamStandActionAbility;
import rotp.addons.frosttraveler.ability.CreamStandActionAbility.CreamStandAction;
import rotp.addons.frosttraveler.ability.CreamStandActionAbility.Operation;
import rotp.addons.frosttraveler.state.CreamStarterService;
import rotp.addons.frosttraveler.state.CreamStarterState;
import rotp.addons.frosttraveler.state.CreamStarterState.Infusion;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OperationSchema.Intent;
import rotp.core.api.overwrite.OperationSchema.Magnitude;
import rotp.core.api.overwrite.OperationSchema.Mode;
import rotp.core.api.overwrite.OverwriteProvider;
import rotp.core.api.overwrite.PriceTerms;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.Refusal.Code;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.SubjectRef.Kind;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** The sprayer's owner and the two live Cream Starter holds are the only writable subjects. */
public final class CreamStarterOverwriteProvider implements OverwriteProvider {
    public static final ResourceLocation HANDLER_ID = FrostTravelerAddon.id("cream_starter");
    public static final ResourceLocation SPRAY_CHARGES = FrostTravelerAddon.id("sbr/spray_charges");
    public static final ResourceLocation HEAL_WINDOW = FrostTravelerAddon.id("sbr/heal_window");
    public static final ResourceLocation DEFORM_ENTRY = FrostTravelerAddon.id("sbr/deform_entry");

    private static final int VERSION = 1;
    private static final int MAX_ADJUSTMENT = 20;
    private static final Set<Kind> PLAYERS = Set.of(Kind.SELF, Kind.PLAYER);
    private static final Magnitude DOSES = new Magnitude(0, CreamStarterState.MAX_INFUSED_SHOTS, 1, "doses");
    private static final Magnitude TICKS = new Magnitude(1, MAX_ADJUSTMENT, 1, "ticks");
    private static final Map<ResourceLocation, OperationSchema> SCHEMAS = Map.of(
            SPRAY_CHARGES, event(SPRAY_CHARGES, Map.of("", mode(PLAYERS, Intent.HOSTILE, DOSES))),
            HEAL_WINDOW, event(HEAL_WINDOW, Map.of(
                    "shorten", mode(PLAYERS, Intent.HOSTILE, TICKS),
                    "extend", mode(PLAYERS, Intent.BENEFICIAL, TICKS),
                    "end", mode(PLAYERS, Intent.HOSTILE, null))),
            DEFORM_ENTRY, event(DEFORM_ENTRY, Map.of("", mode(PLAYERS, Intent.BENEFICIAL, null))));

    private static Mode mode(Set<Kind> targets, Intent intent, @Nullable Magnitude amount) {
        return new Mode(targets, intent, OperationSchema.SelfAccess.DIRECT,
                Optional.ofNullable(amount), Set.of(), Map.of());
    }

    private static OperationSchema event(ResourceLocation id, Map<String, Mode> modes) {
        return new OperationSchema(id, VERSION, OperationSchema.Kind.EVENT, modes);
    }

    @Override
    public Collection<OperationSchema> schema() {
        return SCHEMAS.values();
    }

    @Override
    public WritePlan plan(WriteRequest request) {
        var schema = SCHEMAS.get(request.operationId());
        var params = request.parameters();
        if (!HANDLER_ID.equals(request.handlerId()) || schema == null
                || !(request.target() instanceof SubjectRef.Entity target)
                || !schema.accepts(target.kind(), params)
                || !target.dimension().equals(request.level().dimension().location())
                || request.writer().level() != request.level()) {
            return new Refusal(Code.WRONG_TARGET);
        }
        if (!request.tier().allows(params.option()) || request.tier().number("max_targets", 1) < 1) {
            return new Refusal(Code.TIER_REQUIRED);
        }

        UUID owner = target.entityId();
        UUID writer = request.writer().getUUID();
        if (target.kind() == Kind.SELF && !owner.equals(writer)) {
            return new Refusal(Code.NO_PERMISSION);
        }
        if (target.kind() == Kind.PLAYER && owner.equals(writer)) {
            return new Refusal(Code.WRONG_TARGET);
        }

        if (!(request.level().getEntity(owner) instanceof ServerPlayer player)
                || !player.isAlive() || player.isRemoved()) {
            return new Refusal(Code.TARGET_LOST);
        }
        StandEntity stand = FrostTravelerAddon.controller(player);
        if (stand == null || !player.hasData(FrostTravelerAddon.CREAM_STATE)
                || CreamStarterService.heldOwnedSprayer(player).isEmpty()) {
            return new Refusal(Code.NOT_OWNED);
        }
        CompoundTag data = new CompoundTag();
        data.putUUID("Owner", owner);
        data.putUUID("Writer", writer);
        data.putUUID("Stand", stand.getUUID());
        data.putString("Operation", request.operationId().toString());
        if (request.operationId().equals(SPRAY_CHARGES)) {
            return planInfusion(request, player, target, data);
        }
        return planHold(request, player, stand, target, data);
    }

    private static WritePlan planInfusion(WriteRequest request, ServerPlayer player,
            SubjectRef.Entity subject, CompoundTag data) {
        CreamStarterState state = CreamStarterService.state(player);
        Infusion before = state.infusion();
        if (before == null || !before.potion().hasEffects()) {
            return new Refusal(Code.TARGET_LOST);
        }
        int shots = (int) Math.round(request.parameters().magnitude());
        if (shots > request.tier().number("max", DOSES.max()) || shots > state.ammo()) {
            return new Refusal(Code.LIMIT_REACHED);
        }
        if (shots == before.shots()) {
            return new Refusal(Code.ALREADY_EXISTS);
        }
        var encoded = Infusion.CODEC.encodeStart(
                player.registryAccess().createSerializationContext(NbtOps.INSTANCE), before).result();
        if (encoded.isEmpty()) {
            return new Refusal(Code.CONFLICT);
        }
        data.put("Before", encoded.get());
        data.putInt("Shots", shots);
        data.putInt("Capacity", state.ammo());
        data.putLong("Revision", state.infusionRevision());
        return ready(request, subject, "infusion/" + state.infusionRevision(), 0, data);
    }

    private static WritePlan planHold(WriteRequest request, ServerPlayer player, StandEntity stand,
            SubjectRef.Entity subject, CompoundTag data) {
        boolean heal = request.operationId().equals(HEAL_WINDOW);
        if (!(stand.getCurStandAction() instanceof CreamStandAction action)
                || !held(player, action, heal)) {
            return new Refusal(Code.TARGET_LOST);
        }
        int elapsed = (int) action.getPhaseTick();
        int limit = (int) action.getCurPhaseLength();
        data.putLong("Action", action.networkGeneration());
        data.putInt("Elapsed", elapsed);
        data.putInt("Limit", limit);
        if (action.overwriteRecord() != null) {
            data.putUUID("Previous", action.overwriteRecord());
        }
        int duration;
        if (heal) {
            int adjustment = (int) Math.round(request.parameters().magnitude());
            int next = switch (request.parameters().option()) {
                case "shorten" -> Math.max(elapsed, limit - adjustment);
                case "extend" -> limit + adjustment;
                default -> elapsed;
            };
            if (adjustment > request.tier().number("max", MAX_ADJUSTMENT)
                    || next > CreamOperations.SELF_HEAL_MAX_TICKS
                    || next > request.tier().number("max_total_ticks", CreamOperations.SELF_HEAL_MAX_TICKS)) {
                return new Refusal(Code.LIMIT_REACHED);
            }
            if (next > elapsed && !CreamOperations.canBegin(player, Operation.HEAL)) {
                return new Refusal(Code.INSUFFICIENT_RESOURCE);
            }
            data.putInt("Next", next);
            duration = next - elapsed;
        } else {
            if (action.overwriteRecord() != null) {
                return new Refusal(Code.ALREADY_EXISTS);
            }
            var entry = action.pendingEntry();
            if (entry == null || CreamOperations.deformDestination(player, entry) == null) {
                return new Refusal(Code.POSITION_UNSAFE);
            }
            duration = limit - elapsed;
            int charge = CreamStandActionAbility.chargeTicks(Operation.DEFORM);
            if (limit > charge || duration > request.tier().number("duration_ticks", charge)) {
                return new Refusal(Code.LIMIT_REACHED);
            }
            data.putLong("Entrance", entry.hit().getBlockPos().asLong());
            data.putString("Face", entry.hit().getDirection().getSerializedName());
            data.putString("Through", entry.through().getSerializedName());
        }
        return ready(request, subject, stand.getUUID() + "/" + action.networkGeneration(), duration, data);
    }

    private static boolean held(ServerPlayer player, CreamStandAction action, boolean heal) {
        return action.operation() == (heal ? Operation.HEAL : Operation.DEFORM)
                && action.getPhase() == (heal ? ActionPhase.PERFORM : ActionPhase.BUTTON_CHARGE)
                && action.getPhaseTicksLeft() > 0 && action.getPowerUser() == player
                && AbilityInput.isHeldByKey(player, action);
    }

    private static WritePlan.Ready ready(WriteRequest request, SubjectRef.Entity subject,
            String generation, int duration, CompoundTag data) {
        var params = request.parameters();
        var intent = SCHEMAS.get(request.operationId()).modes().get(params.option()).intent();
        var participant = new WritePlan.Participant(subject, request.operationId(), generation, OptionalLong.empty());
        // The datapack owns soul prices, including the zero base for Slip Through.
        var price = new PriceTerms(params.option(), 1, 1, Map.of(), intent);
        return new WritePlan.Ready(params, duration, price, List.of(participant),
                Optional.empty(), Optional.empty(), data);
    }

    @Override
    public ApplyResult apply(ApplyContext context, WritePlan.Ready plan) {
        WriteRequest request = context.request();
        WritePlan fresh = plan(request);
        if (fresh instanceof Refusal refusal) {
            return refusal;
        }
        if (!plan.equals(fresh)) {
            return new Refusal(Code.TARGET_LOST);
        }
        if (plan.durationTicks() > 0 && (context.expiresAt().isEmpty()
                || context.expiresAt().getAsLong() <= context.gameTime()
                || context.expiresAt().getAsLong() - context.gameTime() > plan.durationTicks())) {
            return new Refusal(Code.LIMIT_REACHED);
        }
        CompoundTag data = plan.nativePlan();
        data.putUUID("Record", context.recordId());
        var player = (ServerPlayer) request.level().getEntity(data.getUUID("Owner"));
        if (SPRAY_CHARGES.equals(request.operationId())) {
            CreamStarterState state = CreamStarterService.state(player);
            state.writeInfusion(state.infusion().potion(), data.getInt("Shots"), context.recordId());
            syncSprayer(player);
        } else {
            var action = (CreamStandAction) FrostTravelerAddon.controller(player).getCurStandAction();
            if (HEAL_WINDOW.equals(request.operationId())) {
                action.setHealLimit(data.getInt("Next"), context.recordId());
            } else {
                action.cancelPassage(context.recordId());
            }
        }
        return new Receipt(VERSION, data);
    }

    @Override
    public RestoreOutcome restore(RestoreContext context, Receipt receipt) {
        return inspect(context, receipt, true);
    }

    @Override
    public RestoreOutcome reconcile(RestoreContext context, Receipt receipt) {
        return inspect(context, receipt, false);
    }

    private static RestoreOutcome inspect(RestoreContext context, Receipt receipt, boolean undo) {
        if (receipt.version() != VERSION) {
            return RestoreOutcome.UNAVAILABLE;
        }
        CompoundTag data = receipt.data();
        if (!HANDLER_ID.equals(context.handlerId()) || !SCHEMAS.containsKey(context.operationId())
                || !context.operationId().toString().equals(data.getString("Operation"))
                || !data.hasUUID("Record") || !context.recordId().equals(data.getUUID("Record"))
                || !data.hasUUID("Writer") || !context.authorId().equals(data.getUUID("Writer"))
                || !data.hasUUID("Owner") || !data.hasUUID("Stand") || context.participants().size() != 1
                || !(context.participants().getFirst().subject() instanceof SubjectRef.Entity subject)
                || !subject.entityId().equals(data.getUUID("Owner"))) {
            return RestoreOutcome.CONFLICT;
        }
        for (var level : context.server().getAllLevels()) {
            if (level.getEntity(subject.entityId()) instanceof ServerPlayer player) {
                if (!player.isAlive()) {
                    return RestoreOutcome.FINISHED;
                }
                if (context.operationId().equals(SPRAY_CHARGES)) {
                    return restoreInfusion(context, player, data, undo);
                }
                return restoreHold(context, player, data, undo);
            }
        }
        return RestoreOutcome.UNAVAILABLE;
    }

    private static RestoreOutcome restoreInfusion(RestoreContext context, ServerPlayer player,
            CompoundTag data, boolean undo) {
        var state = player.getExistingData(FrostTravelerAddon.CREAM_STATE).orElse(null);
        if (state == null || state.infusionRevision() != data.getLong("Revision") + 1) {
            return RestoreOutcome.SUPERSEDED;
        }
        if (!context.recordId().equals(state.infusionWrite())) {
            return RestoreOutcome.FINISHED;
        }
        if (!undo) {
            return RestoreOutcome.ACTIVE;
        }
        if (!data.contains("Before")) {
            return RestoreOutcome.CONFLICT;
        }
        var before = Infusion.CODEC.parse(player.registryAccess().createSerializationContext(NbtOps.INSTANCE),
                data.get("Before")).result().orElse(null);
        if (before == null) {
            return RestoreOutcome.CONFLICT;
        }
        // Doses sprayed since the write stay spent: only the rest of the earlier count comes back.
        int left = state.infusion() == null ? 0 : state.infusion().shots();
        int spent = Math.max(0, data.getInt("Shots") - left);
        state.writeInfusion(before.potion(), Math.max(0, before.shots() - spent), null);
        syncSprayer(player);
        return RestoreOutcome.RESTORED;
    }

    private static void syncSprayer(ServerPlayer player) {
        ItemStack held = CreamStarterService.heldOwnedSprayer(player);
        if (!held.isEmpty()) {
            CreamStarterService.syncStateToStack(player, held);
            player.getInventory().setChanged();
            player.containerMenu.broadcastChanges();
        }
    }

    private static RestoreOutcome restoreHold(RestoreContext context, ServerPlayer player,
            CompoundTag data, boolean undo) {
        StandEntity stand = FrostTravelerAddon.controller(player);
        boolean heal = context.operationId().equals(HEAL_WINDOW);
        if (stand == null || !(stand.getCurStandAction() instanceof CreamStandAction action)) {
            return RestoreOutcome.FINISHED;
        }
        if (!stand.getUUID().equals(data.getUUID("Stand")) || action.networkGeneration() != data.getLong("Action")
                || !context.recordId().equals(action.overwriteRecord())) {
            return RestoreOutcome.SUPERSEDED;
        }
        if (!held(player, action, heal)) {
            return RestoreOutcome.FINISHED;
        }
        // Resistance can end a hostile edit before the native hold reaches its changed limit.
        // Only this early expiry can reveal pending treatment. Never reopen a spent charge.
        long expires = context.expiresAt().orElse(Long.MAX_VALUE);
        if (expires <= context.gameTime() && (!heal
                || expires - context.createdAt() >= data.getInt("Next") - data.getInt("Elapsed"))) {
            return RestoreOutcome.FINISHED;
        }
        if (!undo) {
            return RestoreOutcome.ACTIVE;
        }
        if (heal) {
            if (action.getCurPhaseLength() != data.getInt("Next")
                    || data.getInt("Limit") > CreamOperations.SELF_HEAL_MAX_TICKS
                    || !CreamOperations.canBegin(player, Operation.HEAL)) {
                return RestoreOutcome.CONFLICT;
            }
            action.setHealLimit(data.getInt("Limit"), null);
        } else {
            var entry = action.pendingEntry();
            if (entry == null || entry.hit().getBlockPos().asLong() != data.getLong("Entrance")
                    || !entry.hit().getDirection().getSerializedName().equals(data.getString("Face"))
                    || !entry.through().getSerializedName().equals(data.getString("Through"))
                    || CreamStarterService.heldOwnedSprayer(player).isEmpty()
                    || CreamOperations.deformDestination(player, entry) == null) {
                return RestoreOutcome.CONFLICT;
            }
            action.cancelPassage(null);
        }
        return RestoreOutcome.RESTORED;
    }
}
