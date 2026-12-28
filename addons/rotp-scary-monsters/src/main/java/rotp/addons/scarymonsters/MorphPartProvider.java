package rotp.addons.scarymonsters;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import rotp.addons.scarymonsters.DinosaurParts.Part;
import rotp.addons.scarymonsters.MorphOverlays.Layer;
import rotp.addons.scarymonsters.kind.DinosaurKind.Body;
import rotp.core.api.entity.PlayerForms;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OperationSchema.Intent;
import rotp.core.api.overwrite.OperationSchema.SelfAccess;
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

/** Temporary choices on a running self morph. Neither operation enters or leaves a transformation. */
final class MorphPartProvider implements OverwriteProvider {
    static final ResourceLocation HANDLER = ScaryMonstersAddon.id("morph_parts");
    private static final ResourceLocation MORPH = ScaryMonstersAddon.id("sbr/morph_part");
    private static final ResourceLocation GROUND = ScaryMonstersAddon.id("sbr/ground_part");
    private static final int VERSION = 1;
    private static final Map<String, Change> MORPH_OPTIONS = options(true);
    private static final Map<String, Change> GROUND_OPTIONS = options(false);
    private static final OperationSchema MORPH_SCHEMA = schema(MORPH, MORPH_OPTIONS, Set.of(Kind.SELF, Kind.PLAYER),
            Intent.BENEFICIAL, SelfAccess.DIRECT);
    private static final OperationSchema GROUND_SCHEMA = schema(GROUND, GROUND_OPTIONS, Set.of(Kind.PLAYER),
            Intent.HOSTILE, SelfAccess.DIRECT);

    private record Change(Part part, Body body) {
        ResourceLocation conflictKey() {
            return ScaryMonstersAddon.id("morph_part/" + part.name().toLowerCase(Locale.ROOT));
        }
    }

    private static Map<String, Change> options(boolean morph) {
        var options = new LinkedHashMap<String, Change>();
        for (Part part : Part.values()) {
            String key = part.name().toLowerCase(Locale.ROOT);
            if (morph) {
                for (Body body : Body.values()) {
                    options.put(key + "_" + body.name().toLowerCase(Locale.ROOT), new Change(part, body));
                }
            } else {
                options.put(key, new Change(part, Body.GROUND));
            }
        }
        return Map.copyOf(options);
    }

    private static OperationSchema schema(ResourceLocation operation, Map<String, Change> options,
            Set<Kind> targets, Intent intent, SelfAccess access) {
        var mode = new OperationSchema.Mode(targets, intent, access, Optional.empty(), Set.of(), Map.of());
        var modes = new LinkedHashMap<String, OperationSchema.Mode>();
        options.keySet().forEach(key -> modes.put(key, mode));
        return new OperationSchema(operation, VERSION, OperationSchema.Kind.STATE, modes);
    }

    @Override
    public Collection<OperationSchema> schema() {
        return List.of(MORPH_SCHEMA, GROUND_SCHEMA);
    }

    private static boolean activeMorph(ServerPlayer player) {
        return player.hasData(ScaryMonstersAddon.MORPH_OVERLAYS) && player.hasData(ScaryMonstersAddon.STATE)
                && ScaryMonstersAddon.state(player).dinosaurForm()
                && ScaryMonstersAddon.state(player).controlledDinosaur() == null
                && ScaryMonstersAddon.isUser(player) && !ScaryPossessions.occupied(player)
                && PlayerForms.form(player).filter(form -> ScaryMonstersAddon.DINOSAUR_FORM_SOURCE.equals(form.source())
                        && form.entityType() == ScaryMonstersAddon.DINOSAUR.get()).isPresent();
    }

    private static boolean authorized(WriteRequest request, ServerPlayer target, boolean morph) {
        if (request.target().kind() == Kind.SELF) {
            return morph && request.route() == WriteRequest.Route.SELF && request.writer() == target;
        }
        if (request.writer() == target) return false;
        return switch (request.route()) {
            case MARK -> request.evidence().mark().isPresent();
            case CONTACT -> request.evidence().contact().isPresent();
            case DOMAIN -> request.evidence().realmSession().isPresent();
            default -> false;
        };
    }

    @Override
    public WritePlan plan(WriteRequest request) {
        boolean morph = MORPH.equals(request.operationId());
        var schema = morph ? MORPH_SCHEMA : GROUND_SCHEMA;
        if (!HANDLER.equals(request.handlerId()) || !schema.operationId().equals(request.operationId())
                || !(request.target() instanceof SubjectRef.Entity subject)
                || !schema.accepts(subject.kind(), request.parameters())) return new Refusal(Code.WRONG_TARGET);
        String option = request.parameters().option();
        if (!request.tier().allows(option)) return new Refusal(Code.TIER_REQUIRED);
        long limit = morph ? 2400L : 300L;
        long duration = Math.min(limit, (long) request.tier().number("duration_ticks", limit));
        if (duration <= 0 || request.tier().number("max_targets", 1) < 1) return new Refusal(Code.LIMIT_REACHED);
        ServerPlayer target = request.server().getPlayerList().getPlayer(subject.entityId());
        if (target == null) return new Refusal(Code.OFFLINE);
        if (!subject.dimension().equals(request.level().dimension().location()) || target.serverLevel() != request.level()
                || request.writer().serverLevel() != request.level() || !target.isAlive() || target.isRemoved()) {
            return new Refusal(Code.TARGET_LOST);
        }
        if (!authorized(request, target, morph)) return new Refusal(Code.NO_PERMISSION);
        if (!activeMorph(target)) return new Refusal(Code.WRONG_TARGET);
        Change change = (morph ? MORPH_OPTIONS : GROUND_OPTIONS).get(option);
        var overlays = target.getData(ScaryMonstersAddon.MORPH_OVERLAYS);
        DinosaurParts preset = DinosaurParts.preset(target);
        Body before = overlays.view(preset, request.gameTime()).form(change.part);
        if (before == change.body) return new Refusal(Code.ALREADY_EXISTS);
        // on someone else, taking away the form a part has takes its trait away as the grounding does: as hostile, as short
        boolean hostile = !morph || request.target().kind() != Kind.SELF && before != Body.GROUND;
        if (hostile) duration = Math.min(duration, 300L);
        String revision = overlays.revision(change.part, preset.form(change.part), request.gameTime());
        var participant = new WritePlan.Participant(subject, change.conflictKey(), revision, OptionalLong.empty());
        var nativePlan = new CompoundTag();
        nativePlan.putUUID("Writer", request.writer().getUUID());
        nativePlan.putString("Operation", request.operationId().toString());
        nativePlan.putString("Before", before.name());
        var price = new PriceTerms("", 1, 1, Map.of(), hostile ? Intent.HOSTILE : Intent.BENEFICIAL);
        return new WritePlan.Ready(request.parameters(), duration, price, List.of(participant),
                Optional.empty(), Optional.empty(), nativePlan);
    }

    @Override
    public ApplyResult apply(ApplyContext context, WritePlan.Ready plan) {
        WriteRequest request = context.request();
        WritePlan current = plan(request);
        if (current instanceof Refusal refusal) return refusal;
        var fresh = (WritePlan.Ready) current;
        if (!fresh.participants().equals(plan.participants()) || !fresh.nativePlan().equals(plan.nativePlan())
                || !fresh.effective().equals(plan.effective()) || !fresh.price().equals(plan.price())
                || plan.durationTicks() <= 0 || plan.durationTicks() > fresh.durationTicks()) {
            return new Refusal(Code.CONFLICT);
        }
        long deadline = context.gameTime() + plan.durationTicks();
        long until = context.expiresAt().orElse(deadline);
        if (until <= context.gameTime() || until > deadline) return new Refusal(Code.LIMIT_REACHED);
        var subject = (SubjectRef.Entity) request.target();
        ServerPlayer player = request.server().getPlayerList().getPlayer(subject.entityId());
        if (player == null) return new Refusal(Code.OFFLINE);
        var overlays = player.getData(ScaryMonstersAddon.MORPH_OVERLAYS);
        if (overlays.layers().stream().anyMatch(layer -> layer.recordId().equals(context.recordId()))) {
            return new Refusal(Code.CONFLICT);
        }
        Change change = (MORPH.equals(request.operationId()) ? MORPH_OPTIONS : GROUND_OPTIONS).get(plan.effective().option());
        Layer layer = new Layer(context.recordId(), change.part, change.body, until);
        CompoundTag data = fresh.nativePlan();
        data.putUUID("Player", subject.entityId());
        data.putUUID("Generation", overlays.generation());
        data.putUUID("Record", layer.recordId());
        data.putString("Option", plan.effective().option());
        data.putLong("Until", until);
        var receipt = new Receipt(VERSION, data);
        player.setData(ScaryMonstersAddon.MORPH_OVERLAYS, overlays.add(layer));
        DinosaurParts.refresh(player);
        return receipt;
    }

    @Override
    public RestoreOutcome restore(RestoreContext context, Receipt receipt) {
        return resolve(context, receipt, true);
    }

    @Override
    public RestoreOutcome reconcile(RestoreContext context, Receipt receipt) {
        return resolve(context, receipt, false);
    }

    private static RestoreOutcome resolve(RestoreContext context, Receipt receipt, boolean undo) {
        if (receipt.version() != VERSION) return RestoreOutcome.UNAVAILABLE;
        CompoundTag data = receipt.data();
        boolean morph = MORPH.equals(context.operationId());
        Change change = (morph ? MORPH_OPTIONS : GROUND_OPTIONS).get(context.effective().option());
        if (!HANDLER.equals(context.handlerId()) || !morph && !GROUND.equals(context.operationId())
                || !context.operationId().toString().equals(data.getString("Operation"))
                || !context.effective().option().equals(data.getString("Option")) || change == null
                || !data.hasUUID("Record") || !data.getUUID("Record").equals(context.recordId())
                || !data.hasUUID("Writer") || !data.getUUID("Writer").equals(context.authorId())
                || !data.hasUUID("Generation") || !data.hasUUID("Player")
                || context.participants().size() != 1
                || !(context.participants().getFirst().subject() instanceof SubjectRef.Entity subject)
                || !subject.entityId().equals(data.getUUID("Player"))
                || !change.conflictKey().equals(context.participants().getFirst().conflictKey())) {
            return RestoreOutcome.CONFLICT;
        }
        ServerPlayer player = context.server().getPlayerList().getPlayer(subject.entityId());
        if (player == null) return RestoreOutcome.UNAVAILABLE;
        if (!player.hasData(ScaryMonstersAddon.MORPH_OVERLAYS)) return RestoreOutcome.FINISHED;
        var overlays = player.getData(ScaryMonstersAddon.MORPH_OVERLAYS);
        if (!overlays.generation().equals(data.getUUID("Generation"))) return RestoreOutcome.SUPERSEDED;
        Layer layer = overlays.layers().stream().filter(value -> value.recordId().equals(context.recordId()))
                .findFirst().orElse(null);
        if (layer == null) return RestoreOutcome.FINISHED;
        if (layer.part() != change.part || layer.body() != change.body || layer.until() != data.getLong("Until")) {
            return RestoreOutcome.CONFLICT;
        }
        boolean expired = context.gameTime() >= layer.until();
        if (undo || expired) player.setData(ScaryMonstersAddon.MORPH_OVERLAYS, overlays.remove(context.recordId()));
        DinosaurParts.refresh(player);
        if (expired && !undo) return RestoreOutcome.FINISHED;
        return undo ? RestoreOutcome.RESTORED : RestoreOutcome.ACTIVE;
    }
}
