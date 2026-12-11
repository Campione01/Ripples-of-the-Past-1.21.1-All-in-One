package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohOverwriteRuntime.Bound;
import rotp.addons.twoh.TwohOverwriteRuntime.UserState;
import rotp.addons.twoh.blackhole.BlackHoleRuntime;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.overwrite.*;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Target;
import rotp.addons.twoh.overwrite.OverwriteTargetLock.Resolution;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.ConversionService.RecordView;
import rotp.addons.twoh.overwrite.individualtime.IndividualTimePolicy;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;
import rotp.addons.twoh.overwrite.revive.ReviveService;
import rotp.addons.twoh.overwrite.revive.ReviveSnapshot;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.addons.twoh.overwrite.worldeffects.WorldEffectOverwrites;
import rotp.addons.twoh.realm.RealmPricing;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.powersystem.standpower.StandPower;

final class TwohOverwriteView {
    private static final TagKey<net.minecraft.world.entity.EntityType<?>> IMMUNE =
            TagKey.create(Registries.ENTITY_TYPE, TheWorldOverHeavenAddon.id("overwrite/immune"));
    private static final ResourceLocation CONVERSION_OPERATION = TheWorldOverHeavenAddon.id("form");

    private TwohOverwriteView() {}

    static OverwriteAvailability.Rules rules() {
        return new OverwriteAvailability.Rules(TwohConfig.enabled(), Set.copyOf(TwohConfig.value(TwohConfig.DISABLED_OPERATIONS)),
                TwohConfig.disabledOperationsOnPlayers(), TwohConfig.overwriteHostileOnPlayers(), TwohConfig.allowPlayerErase(),
                TwohConfig.allowBossErase(), TwohConfig.allowBossWill(), TwohConfig.allowBossRevive(),
                TwohConfig.value(TwohConfig.ALLOW_BLOCK_OVERWRITE), TwohConfig.value(TwohConfig.ALLOW_ITEM_OVERWRITE),
                TwohConfig.value(TwohConfig.ALLOW_PROJECTILE_OVERWRITE),
                TwohConfig.value(TwohConfig.ALLOW_FORM_CHANGE), TwohConfig.value(TwohConfig.ALLOW_ENCHANT_OVERWRITE),
                TwohConfig.value(TwohConfig.ENCHANT_OVERWRITE_MAX_LEVEL));
    }

    static TargetFacts facts(ServerPlayer player, TargetKind kind, LivingEntity target) {
        int bits = ReviveSnapshot.kindBitsOf(target);
        boolean isPlayer = flag(bits, ReviveSnapshot.PLAYER);
        boolean standUser = flag(bits, ReviveSnapshot.STAND_USER);
        boolean boss = flag(bits, ReviveSnapshot.BOSS);
        Target type = kind == TargetKind.WORLD ? Target.AREA : kind == TargetKind.SELF ? Target.SELF
                : target instanceof Player ? Target.PLAYER : Target.MOB;
        boolean hostile = !(target instanceof Player victim) || victim == player
                || player.server.isPvpAllowed() && player.canHarmPlayer(victim);
        Code status = target.getType().is(IMMUNE) ? Code.IMMUNE : Code.OK;
        var records = OverwriteStates.records(target);
        var allIds = records.stream().map(record -> OverwriteAvailability.stateKey(record.operation(), record.handler(), record.option()))
                .collect(java.util.stream.Collectors.toSet());
        var localIds = records.stream().filter(value -> value.author().equals(player.getUUID()))
                .map(record -> OverwriteAvailability.stateKey(record.operation(), record.handler(), record.option()))
                .collect(java.util.stream.Collectors.toSet());
        var availability = new OverwriteAvailability.Facts(type, standUser, boss, hostile, status,
                TwohConfig.limitReached(records.size(), OverwriteStates.perTargetLimit(player)),
                OverwriteStates.authorLimitReached(player),
                allIds, localIds);
        return new TargetFacts(availability, isPlayer, flag(bits, ReviveSnapshot.HUMANOID),
                flag(bits, ReviveSnapshot.MONSTER), cost().livingFactor(livingKind(bits), target.getMaxHealth(), false), false);
    }

    static OverwriteAvailability.Facts deadFacts(ServerPlayer player, ReviveRecords.DeadRecord row) {
        var status = switch (ReviveService.check(player, row)) {
            case OK -> Code.OK;
            case ALREADY_EXISTS -> Code.ALREADY_EXISTS;
            case DISABLED -> Code.DISABLED;
            case OFFLINE -> Code.OFFLINE;
            case CORPSE_ALL_NINE_REQUIRED -> Code.CORPSE_ALL_NINE_REQUIRED;
            case MISSING -> Code.TARGET_LOST;
            default -> Code.NO_PERMISSION;
        };
        int bits = row.snapshot().kindBits();
        return new OverwriteAvailability.Facts(Target.DEAD, flag(bits, ReviveSnapshot.STAND_USER),
                flag(bits, ReviveSnapshot.BOSS), true, status);
    }

    static long revivePrice(ServerPlayer player, ReviveRecords.DeadRecord row) {
        var snapshot = row.snapshot();
        var details = ReviveRecords.get(player.server).death(row.deathId());
        int bits = details == null ? snapshot.kindBits() : details.kindBits();
        return cost().revive(livingKind(bits), snapshot.maxHealth(), snapshot.category() == ReviveRecords.Category.FOLLOWER,
                multiplier()).souls();
    }

    static long livingPrice(ServerPlayer player, LivingEntity target, OverwriteOperationDefinition definition,
            TwohOverwriteOrder order) {
        return livingPrice(player, target, definition, order, 1.0);
    }

    static long livingPrice(ServerPlayer player, LivingEntity target, OverwriteOperationDefinition definition,
            TwohOverwriteOrder order, double realmFactor) {
        var formula = cost();
        var kind = livingKind(ReviveSnapshot.kindBitsOf(target));
        double health = target.getHealth();
        double max = target.getMaxHealth();
        double effectiveMagnitude = LivingOverwriteHandlers.normalizedMagnitude(player, target, definition,
                order.option(), order.magnitude());
        if (Double.isNaN(effectiveMagnitude)) return 0;
        order = new TwohOverwriteOrder(order.id(), order.mode(), effectiveMagnitude, order.shape(),
                order.option(), order.permanent(), order.record(), order.result());
        if (definition.handler().value()) {
            return ValueOverwrites.price(target, definition, order.option(), order.magnitude(), formula, kind,
                    realmFactor, multiplier()).souls();
        }
        double factor = definition.handler() == OverwriteOperationDefinition.Handler.NEGATE_TARGET
                ? 1.0 : formula.livingFactor(kind, max, definition.isBeneficial(order.magnitude(), order.option()));
        var magnitude = definition.magnitude();
        double base = definition.optionBaseCost(order.option());
        double amount = "full".equals(order.option()) ? max : order.magnitude();
        return switch (definition.handler()) {
            case ERASE -> formula.eraseLiving(kind, health, max, multiplier()).souls();
            case INFUSION -> formula.infuseLiving(kind, health, max, realmFactor, multiplier()).souls();
            case INDIVIDUAL_TIME -> IndividualTimePolicy.price(formula, base, order.magnitude(),
                    formula.livingFactor(kind, max, LivingOverwriteHandlers.beneficial(target, definition, order.option(),
                            order.magnitude())), realmFactor, multiplier());
            case HEAL -> (definition.fullRestore() ? formula.restoreFull(base, amount, health, max, factor, realmFactor, multiplier())
                    : formula.heal(base, amount, health, max, factor, realmFactor, multiplier())).souls();
            case NEGATE_FIELD -> formula.negateField(order.magnitude(), realmFactor, multiplier()).souls();
            case NEGATE_SELF -> formula.negateSelf(realmFactor, multiplier()).souls();
            case RESTORE_TRUTH -> {
                var state = order.record() == null ? null : OverwriteStates.find(target, order.record());
                yield state == null ? 0 : restorePrice(state.soulsPaid(), realmFactor);
            }
            default -> formula.price(base, magnitude == null ? 1.0
                    : OverwriteCost.magnitudeFactor(order.magnitude(), magnitude.reference(), magnitude.exponent()),
                    factor, 1, false, realmFactor, multiplier()).souls();
        };
    }

    private static long restorePrice(OverwriteStates.StateRecord state) {
        return restorePrice(state.soulsPaid(), 1.0);
    }

    static long conversionRestoreCost(RecordView record) {
        return restorePrice(record.paidSouls(), 1.0);
    }

    private static long restorePrice(long paidSouls) {
        return restorePrice(paidSouls, 1.0);
    }

    static long restorePrice(long paidSouls, double realmFactor) {
        double factor = TwohConfig.value(TwohConfig.RESTORE_OWN_FACTOR);
        return cost().restoreTruth(paidSouls, factor, realmFactor, multiplier()).souls();
    }

    static double blockMultiplier() {
        return TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER) * TwohConfig.value(TwohConfig.COST_MULTIPLIER_BLOCK);
    }

    static double multiplier() {
        return TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER) * TwohConfig.value(TwohConfig.COST_MULTIPLIER_LIVING);
    }

    static OverwriteCost cost() {
        return new OverwriteCost(OverwriteDefinitions.current().tuning());
    }

    private static boolean flag(int bits, int flag) {
        return (bits & flag) != 0;
    }

    static OverwriteCost.LivingKind livingKind(int bits) {
        return OverwriteCost.livingKind(flag(bits, ReviveSnapshot.BOSS), flag(bits, ReviveSnapshot.STAND_USER),
                flag(bits, ReviveSnapshot.PLAYER), flag(bits, ReviveSnapshot.HUMANOID), flag(bits, ReviveSnapshot.MONSTER));
    }

    static TargetFacts objectFacts(Resolution target) {
        return objectFacts(objectType(target), target.code());
    }

    private static Target objectType(Resolution target) {
        if (target.state() != null) {
            return Target.BLOCK;
        }
        if (target.entity() instanceof ItemEntity) {
            return Target.ITEM_ENTITY;
        }
        return target.entity() instanceof Projectile ? Target.PROJECTILE : Target.OBJECT;
    }

    private static TargetFacts objectFacts(Target type, Code code) {
        return new TargetFacts(new OverwriteAvailability.Facts(type, false, false, true, code));
    }

    static CrosshairRow crosshair(ServerPlayer player, UserState state, TwohOverwritePage page, OverwriteTargetLock lock,
            boolean renewal) {
        double reach = TwohOverwriteRuntime.objectReach();
        var hit = lock.selection();
        var target = lock.revalidate(player.serverLevel(), TwohOverwriteRuntime.standFor(player),
                TargetKind.CROSSHAIR, reach);
        Code code = target.code();
        if (code == Code.OK || (!renewal && code == Code.OUT_OF_REACH)) {
            code = lock.initialHitInReach(reach) ? Code.OK : Code.OUT_OF_REACH;
        }
        var facts = objectFacts(hit.kind() == CrosshairKind.ENTITY ? objectType(target) : Target.BLOCK, code);
        var snapshot = objectSnapshot(player, page, lock, target);
        return new CrosshairRow(hit.kind(), objectName(lock, TargetKind.CROSSHAIR, target), hit.position(),
                renewal ? target.distance() : hit.distance(), reach, target.present(), facts, snapshot, crosshairPending(state, lock));
    }

    static CrosshairStatus crosshairStatus(ServerPlayer player, UserState state, OverwriteTargetLock lock) {
        var target = lock.revalidate(player.serverLevel(), TwohOverwriteRuntime.standFor(player),
                TargetKind.CROSSHAIR, TwohOverwriteRuntime.objectReach());
        return target.status(crosshairPending(state, lock));
    }

    private static @Nullable Operation crosshairPending(UserState state, OverwriteTargetLock lock) {
        var operation = pending(state, Bound.object(TargetKind.CROSSHAIR, lock));
        return operation == null && lock.front() != null
                ? pending(state, Bound.object(TargetKind.CROSSHAIR_FRONT, lock)) : operation;
    }

    private static ObjectSnapshot objectSnapshot(ServerPlayer player, TwohOverwritePage page,
            OverwriteTargetLock lock, Resolution target) {
        var hit = lock.selection();
        var state = target.state();
        var pos = target.position();
        double scarcity = cost().objectScarcity();
        if (state != null && pos != null) {
            double resistance = hit.kind() == CrosshairKind.FLUID ? state.getFluidState().getExplosionResistance()
                    : state.getBlock().getExplosionResistance();
            var states = new ArrayList<StateRow>();
            for (var write : rotp.addons.twoh.overwrite.block.BlockOverwrites.restorable(player, pos)) {
                int index = states.size();
                states.add(new StateRow(index, write.operation(), restoreObjectOrder(write.operation(), index),
                        player.getGameProfile().getName(),
                        rotp.addons.twoh.overwrite.block.BlockOverwrites.restorePrice(write, blockMultiplier()), false, 0));
            }
            return new ObjectSnapshot(hit.type(), state.getDestroySpeed(player.serverLevel(), pos), resistance,
                    scarcity, state.hasBlockEntity(), states, null);
        }
        var entity = target.entity();
        ItemSnapshot stack = entity instanceof ItemEntity item ? itemSnapshot(player, item.getItem()) : null;
        var states = new ArrayList<StateRow>();
        var definition = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("restore_truth"));
        var stand = TwohOverwriteRuntime.standFor(player);
        if (entity != null && definition != null && stand != null) {
            var projectile = TwohProjectileStasis.restorable(player, entity);
            if (projectile != null) {
                var plan = TwohProjectileOverwrites.prepareRestore(player, stand, entity, definition, projectile.id(), false);
                if (plan.code() == Code.OK) {
                    int index = page.objectRestoreRow(projectile.id());
                    states.add(new StateRow(index, projectile.operation(), restoreObjectOrder(projectile.operation(), index),
                            projectile.authorName(), plan.cost(), projectile.realm().isPresent(), 0));
                }
            }
            var individual = IndividualTimeOverwrite.state(entity);
            if (individual != null && target.code() == Code.OK) {
                var check = TwohOverwriteRuntime.checkIndividualTimeObjectRestore(player, entity, definition, individual.id(), false);
                if (check.code() == Code.OK) {
                    int index = page.objectRestoreRow(individual.id());
                    var order = new TwohOverwriteOrder(individual.operation(), TargetMode.CROSSHAIR, individual.magnitude(),
                            "", individual.option(), false, null);
                    states.add(new StateRow(index, individual.operation(), order.wire(index), individual.authorName(),
                            check.cost(), individual.realm() != null, individual.expiresGameTime()));
                }
            }
        }
        return new ObjectSnapshot(hit.type(), 0.0, 0.0, scarcity, false, states, stack);
    }

    private static Operation restoreObjectOrder(ResourceLocation operation, int index) {
        return new TwohOverwriteOrder(operation, TargetMode.CROSSHAIR, 0, "", "", false, null).wire(index);
    }

    private static Component objectName(OverwriteTargetLock lock, TargetKind kind, Resolution target) {
        if (kind == TargetKind.CROSSHAIR_FRONT) {
            return target.state() == null ? Component.empty() : target.state().getBlock().getName();
        }
        if (target.entity() instanceof ItemEntity item) {
            return item.getItem().getHoverName();
        }
        if (target.entity() != null) {
            return target.entity().getDisplayName();
        }

        var hit = lock.selection();
        Component fallback = Component.literal(hit.type().toString());
        return switch (hit.kind()) {
            case BLOCK -> BuiltInRegistries.BLOCK.getOptional(hit.type())
                    .<Component>map(block -> block.getName()).orElse(fallback);
            case FLUID -> BuiltInRegistries.FLUID.getOptional(hit.type())
                    .map(fluid -> fluid.getFluidType().getDescription()).orElse(fallback);
            case ENTITY -> BuiltInRegistries.ENTITY_TYPE.getOptional(hit.type())
                    .map(EntityType::getDescription).orElse(fallback);
        };
    }

    static TargetDescriptor descriptor(ServerPlayer player, UserState state, Bound bound) {
        if (bound.worldRestore() != null) {
            var selected = bound.worldRestore();
            return new TargetDescriptor(new TargetRef(TargetKind.WORLD, selected.row()), -1, Component.empty(),
                    TwohOverwritePage.worldTarget(player, selected.target()));
        }
        var ref = state.session == null ? fallback(bound) : state.session.ref(bound);
        if (bound.worldEffect() != null) {
            var name = WorldEffectOverwrites.find(player, bound.worldEffect())
                    .map(effect -> effect.name()).orElseGet(Component::empty);
            return new TargetDescriptor(ref, -1, name, null);
        }
        if (bound.standKey() != null) {
            var target = TwohOverwriteRuntime.resolveStand(player, bound.standKey());
            var manifestation = target == null ? null : target.power().getSummonedStandEntity();
            return new TargetDescriptor(ref, manifestation == null ? -1 : manifestation.getId(),
                    target == null ? Component.literal(bound.standKey().standId().toString()) : standName(target), null);
        }
        var lock = bound.object();
        if (lock != null) {
            var target = lock.revalidate(player.serverLevel(), TwohOverwriteRuntime.standFor(player),
                    bound.kind(), TwohOverwriteRuntime.objectReach());
            BlockPos pos = bound.kind() == TargetKind.CROSSHAIR_FRONT ? lock.front() : lock.selection().position();
            return new TargetDescriptor(ref, target.entity() == null ? -1 : target.entity().getId(),
                    objectName(lock, bound.kind(), target), pos);
        }
        var living = TwohOverwriteRuntime.living(player, bound);
        var trace = bound.kind() == TargetKind.MARK ? OverwriteMarks.traceInfo(player, bound.identity()) : null;
        if (trace != null) return new TargetDescriptor(ref, -1, trace.name(), null);
        var dead = TwohOverwriteRuntime.dead(player, bound);
        var erased = TwohOverwriteRuntime.displaced(player, bound);
        var conversion = dead == null && erased == null ? TwohOverwriteRuntime.conversionVessel(player, bound) : null;
        return new TargetDescriptor(ref, living == null ? -1 : living.getId(), living != null ? living.getName()
                : dead != null ? dead.snapshot().name() : erased != null ? Component.literal(erased.targetName())
                : conversion != null ? conversionName(conversion) : Component.empty(), null);
    }

    private static TargetRef fallback(Bound bound) {
        return bound.kind() == TargetKind.MARK || bound.kind() == TargetKind.DEAD || bound.kind() == TargetKind.STAND
                ? TargetRef.NONE : new TargetRef(bound.kind(), -1);
    }

    static StandRow stand(ServerPlayer player, UserState state, int row, StandOverwrites.Target target,
            TwohOverwritePage page) {
        var records = StandOverwrites.records(target.user()).stream()
                .filter(record -> record.key().equals(target.key())).toList();
        var indices = page.standRestoreRows(target.key(), records.stream().map(StandOverwrites.Row::id).toList());
        var states = new ArrayList<StateRow>();
        for (var record : records) {
            states.add(standState(player, record, indices.get(record.id())));
        }
        var manifestation = target.power().getSummonedStandEntity();
        return new StandRow(row, manifestation == null ? -1 : manifestation.getId(), target.key().standId(),
                standName(target), target.user().getDisplayName(),
                Math.max(0, target.power().getResolveLevel()), Math.max(0, target.power().getMaxResolveLevel()),
                manifestation != null, pending(state, Bound.stand(target.key())), states);
    }

    static StandRow erasedStand(ServerPlayer player, UserState state, int row, StandOverwrites.Row record,
            TwohOverwritePage page) {
        var key = record.key();
        int index = page.standRestoreRows(key, List.of(record.id())).get(record.id());
        return new StandRow(row, -1, key.standId(), Component.literal(key.standId().toString()),
                record.targetName(),
                0, 0, false, pending(state, Bound.stand(key)), List.of(standState(player, record, index)));
    }

    private static StateRow standState(ServerPlayer player, StandOverwrites.Row record, int index) {
        long price = -1;
        if (record.author().equals(player.getUUID())) {
            var restore = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("restore_truth"), TargetMode.CROSSHAIR,
                    0, "", "", false, record.id());
            var quote = TwohOverwriteRuntime.check(player, Bound.stand(record.key()), restore);
            if (quote.code() == Code.OK) price = quote.cost();
        }
        return new StateRow(index, record.operation().id(), restoreObjectOrder(record.operation().id(), index),
                record.authorName(), price, record.realmBinding().isPresent(), record.expires());
    }

    private static Component standName(StandOverwrites.Target target) {
        return target.power().getPowerType().getName(target.power());
    }

    static MarkRow mark(ServerPlayer player, UserState state, int row, LivingEntity target) {
        return mark(player, state, row, target, null, null);
    }

    static MarkRow mark(ServerPlayer player, UserState state, int row, LivingEntity target,
            @Nullable TwohOverwritePage page, @Nullable RecordView conversion) {
        var offset = target.position().subtract(player.position());
        return new MarkRow(row, target.getId(), offset.length(), offset.normalize(), facts(player, TargetKind.MARK, target),
                snapshot(player, target, page, conversion), pending(state, new Bound(TargetKind.MARK, target.getUUID(), false)),
                TwohOvertimePreferences.get(player).favorites().contains(target.getUUID()));
    }

    static MarkRow trace(ServerPlayer player, UserState state, int row, UUID identity, OverwriteMarks.TraceInfo trace) {
        var remote = OverwriteMarks.resolveTrace(player, identity);
        var facts = remote == null
                ? new OverwriteAvailability.Facts(trace.player() ? Target.PLAYER : Target.MOB, false, false, true, Code.TRACE)
                : facts(player, TargetKind.MARK, remote).availability();
        var traceFacts = new OverwriteAvailability.Facts(facts.target(), facts.standUser(), facts.boss(),
                facts.hostilePlayerAllowed(), Code.TRACE);
        var binding = new Bound(TargetKind.MARK, identity, false);
        var pull = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("pos_pull"));
        var summon = pull == null ? null : new TwohOverwriteOrder(pull.id(), TargetMode.CROSSHAIR,
                pull.defaultMagnitude(), "", pull.defaultOption(), false, null);
        var price = summon == null ? null : TwohOverwriteRuntime.check(player, binding, summon);
        var details = new LivingSnapshot(trace.name(), trace.type(), 0, 0, 0, 0, 0, List.of(), null, null, List.of(), 0);
        return new MarkRow(row, -1, 0, net.minecraft.world.phys.Vec3.ZERO,
                new TargetFacts(traceFacts, trace.player(), false, false, 1, false), details, pending(state, binding),
                TwohOvertimePreferences.get(player).favorites().contains(identity), Optional.of(trace.dimension()),
                Math.toIntExact(Math.ceilDiv(trace.expiresAt() - player.server.overworld().getGameTime(), 20)), price != null && price.code() == Code.OK ? price.cost() : -1);
    }

    static SelfRow self(ServerPlayer player, UserState state, TwohOverwritePage page, @Nullable RecordView conversion) {
        return new SelfRow(facts(player, TargetKind.SELF, player), snapshot(player, player, page, conversion),
                pending(state, new Bound(TargetKind.SELF, null, false)));
    }

    static @Nullable DeadRow dead(ServerPlayer player, UserState state, int index, ReviveRecords.DeadRecord row) {
        var details = ReviveRecords.get(player.server).death(row.deathId());
        if (details == null) {
            return null;
        }
        var snapshot = row.snapshot();
        var tag = snapshot.tag();
        var list = tag.getList("active_effects", Tag.TAG_COMPOUND);
        List<Effect> effects = new ArrayList<>();
        for (int i = 0; i < list.size() && i < 128; i++) {
            var effect = list.getCompound(i);
            var id = ResourceLocation.tryParse(effect.getString("id"));
            if (id != null) {
                effects.add(new Effect(id, effect.getInt("amplifier")));
            }
        }
        String owner = tag.hasUUID("Owner") ? player.server.getProfileCache().get(tag.getUUID("Owner"))
                .map(com.mojang.authlib.GameProfile::getName).orElse(null) : null;
        var summary = new DeadSnapshot(snapshot.health(), snapshot.maxHealth(), effects, owner, null);
        var bound = new Bound(TargetKind.DEAD, row.id(), false);
        return new DeadRow(index, snapshot.name(), snapshot.type(), DeadCategory.valueOf(snapshot.category().name()),
                Math.max(0, (System.currentTimeMillis() - details.wallTime()) / 1000), details.gameTime(),
                details.dimension().location(), BlockPos.containing(details.position()), summary, revivePrice(player, row),
                deadFacts(player, row).status(), pending(state, bound));
    }

    static DeadRow erased(ServerPlayer player, UserState state, int index, DisplacedPlayers.Row row) {
        var status = DisplacedPlayers.canRestore(player, row.id()) ? Code.OK : Code.NO_PERMISSION;
        return new DeadRow(index, Component.literal(row.targetName()), ResourceLocation.withDefaultNamespace("player"),
                DeadCategory.ERASED, Math.max(0, (player.server.overworld().getGameTime() - row.createdGameTime()) / 20),
                row.createdGameTime(), row.dimension(), BlockPos.containing(row.position()),
                new DeadSnapshot(0, 0, List.of(), null, null), erasedPrice(row), status,
                pending(state, new Bound(TargetKind.DEAD, row.id(), false)));
    }

    static long erasedPrice(DisplacedPlayers.Row row) {
        return restorePrice(row.paidSouls());
    }

    static boolean conversionMatchesLiving(LivingEntity target, RecordView row) {
        if (!row.active()) return false;
        if (row.player()) {
            return target instanceof ServerPlayer && target.getUUID().equals(row.subject())
                    && (!row.vessel() || row.author().equals(row.subject()));
        }
        return !row.vessel() && target.getUUID().equals(row.site().entity())
                && target.level().dimension().equals(row.site().dimension());
    }

    static boolean conversionMatchesVessel(ServerPlayer player, RecordView row) {
        UUID author = player.getUUID();
        return row.active() && row.vessel() && row.author().equals(author) && !row.subject().equals(author);
    }

    static Component conversionName(RecordView row) {
        var result = row.result();
        Optional<Component> description = switch (result.kind()) {
            case CREATURE, OBJECT -> result.entityType().map(EntityType::getDescription);
            case BLOCK -> result.blockState().map(state -> state.getBlock().getName());
            case ITEM -> result.itemStack().map(ItemStack::getHoverName);
        };
        return description.orElseGet(() -> Component.literal(result.id().toString()));
    }

    static DeadRow erasedConversion(ServerPlayer player, UserState state, int index, RecordView record) {
        var definition = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("restore_truth"));
        Code status = definition == null ? Code.DISABLED
                : OverwriteAvailability.checkEnabled(definition, rules(), definition.defaultMagnitude());
        if (status == Code.OK) {
            status = TwohLivingForms.code(ConversionService.restoreRefusal(player, record.id(), () -> true));
        }
        var type = switch (record.result().kind()) {
            case BLOCK -> EntityType.getKey(EntityType.FALLING_BLOCK);
            case ITEM -> EntityType.getKey(EntityType.ITEM);
            default -> record.result().id();
        };
        var site = record.site();
        // The shared ERASED row uses the current vessel site and neutral time fields for conversions.
        return new DeadRow(index, conversionName(record), type, DeadCategory.ERASED, 0, 0,
                site.dimension().location(), BlockPos.containing(site.position()), new DeadSnapshot(0, 0, List.of(), null, null),
                conversionRestoreCost(record), status, pending(state, new Bound(TargetKind.DEAD, record.id(), false)));
    }

    static @Nullable ItemSnapshot item(ServerPlayer player, boolean offhand) {
        return itemSnapshot(player, offhand ? player.getOffhandItem() : player.getMainHandItem());
    }

    private static @Nullable ItemSnapshot itemSnapshot(ServerPlayer player, ItemStack item) {
        if (item.isEmpty()) {
            return null;
        }
        var enchantments = item.get(DataComponents.ENCHANTMENTS);
        List<Enchantment> entries = enchantments == null ? List.of() : enchantments.entrySet().stream().limit(128)
                .flatMap(entry -> entry.getKey().unwrapKey().stream()
                        .map(key -> new Enchantment(key.location(), entry.getIntValue()))).toList();
        return new ItemSnapshot(item.getHoverName(), BuiltInRegistries.ITEM.getKey(item.getItem()),
                item.getCount(), item.getDamageValue(), item.getMaxDamage(), item.getRarity().name().toLowerCase(Locale.ROOT),
                entries, TwohItemScarcity.value(player.server, item.getItem()), null, TwohItemWireViews.props(player, item));
    }

    static List<rotp.addons.twoh.net.OverwriteWire.Process> processes(ServerPlayer player) {
        long process = TwohTimeStop.runningProcessId(player);
        var processes = new ArrayList<rotp.addons.twoh.net.OverwriteWire.Process>();
        if (process >= 0) {
            processes.add(new rotp.addons.twoh.net.OverwriteWire.Process(process,
                    TheWorldOverHeavenAddon.id("time_stop"), TwohTimeStop.currentDrain(player).perSecond(),
                    TwohTimeStop.processElapsedSeconds(player)));
        }
        var blackHole = BlackHoleRuntime.pageProcess(player);
        if (blackHole != null) {
            processes.add(blackHole);
        }
        var fist = TwohFistErasure.pageProcess(player);
        if (fist != null) {
            processes.add(fist);
        }
        var inviolability = TwohInviolability.process(player);
        if (inviolability != null) {
            processes.add(inviolability);
        }
        return List.copyOf(processes);
    }

    static List<AuthoredState> authored(ServerPlayer author) {
        return OverwriteStates.authored(author).stream().map(record -> {
            var target = new TargetDescriptor(TargetRef.NONE, -1, record.description(), null);
            return new AuthoredState(record.id().getMostSignificantBits(), record.operation(), target);
        }).toList();
    }

    static List<OverwriteStates.StateRecord> restorableRecords(ServerPlayer author, LivingEntity target) {
        return OverwriteStates.records(target).stream()
                .filter(state -> state.author().equals(author.getUUID())).toList();
    }

    static @Nullable UUID restorableRecordId(ServerPlayer author, LivingEntity target, int index) {
        var page = TwohOverwriteRuntime.state(author).session;
        return page == null || !page.alive(author) ? null : page.livingRestoreId(target, index);
    }

    private static LivingSnapshot snapshot(ServerPlayer viewer, LivingEntity target, @Nullable TwohOverwritePage page,
            @Nullable RecordView conversion) {
        var stand = StandPower.get(target);
        var standType = stand == null ? null : stand.getPowerType();
        var standTypeId = standType == null ? null : standType.getId();
        String standName = standTypeId == null ? null : standTypeId.toString();
        var ownerId = CreatureBonds.ownerOf(target);
        var owner = ownerId == null ? null : viewer.server.getPlayerList().getPlayer(ownerId);
        var effects = target.getActiveEffects().stream().limit(128).flatMap(effect -> effect.getEffect()
                .unwrapKey().stream().map(key -> new Effect(key.location(), effect.getAmplifier()))).toList();
        List<StateRow> states = new ArrayList<>();
        var records = restorableRecords(viewer, target);
        boolean showConversion = conversion != null && conversionMatchesLiving(target, conversion);
        Map<UUID, Integer> indexes = null;
        if (page != null) {
            var identities = new ArrayList<UUID>(records.size() + 1);
            records.forEach(record -> identities.add(record.id()));
            if (showConversion) identities.add(conversion.id());
            indexes = page.livingRestoreRows(target, identities);
        }
        for (var record : records) {
            var order = new TwohOverwriteOrder(record.operation(), TargetMode.CROSSHAIR, record.magnitude(), "",
                    record.option(), false, null);
            int index = indexes == null ? states.size() : indexes.get(record.id());
            states.add(new StateRow(index, record.operation(), order.wire(index), record.authorName(),
                    restorePrice(record), record.realm() != null, record.expiresGameTime()));
        }
        if (showConversion) {
            int index = indexes == null ? states.size() : indexes.get(conversion.id());
            states.add(new StateRow(index, CONVERSION_OPERATION, restoreObjectOrder(CONVERSION_OPERATION, index), "",
                    conversionRestoreCost(conversion), conversion.realm() != null, 0));
        }
        return new LivingSnapshot(target.getDisplayName(), BuiltInRegistries.ENTITY_TYPE.getKey(target.getType()),
                target.getHealth(), target.getMaxHealth(), target.getArmorValue(),
                target.getAttribute(Attributes.ATTACK_DAMAGE) == null ? 0.0 : target.getAttributeValue(Attributes.ATTACK_DAMAGE),
                target.getAttributeValue(Attributes.MOVEMENT_SPEED), effects, standName,
                owner == null ? null : owner.getGameProfile().getName(), states, TwohSoulEnergy.killValue(target, false),
                standTypeId, LivingOverwriteHandlers.sealableAbilities(target).stream().toList());
    }

    private static @Nullable Operation pending(UserState state, Bound bound) {
        var order = state.assignments.get(bound);
        return order == null ? null : order.wire(-1);
    }
}
