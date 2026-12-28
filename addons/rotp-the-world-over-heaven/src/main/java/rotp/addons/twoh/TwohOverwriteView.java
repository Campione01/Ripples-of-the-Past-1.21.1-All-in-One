package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohOverwriteRuntime.Bound;
import rotp.addons.twoh.TwohOverwriteRuntime.UserState;
import rotp.addons.twoh.blackhole.BlackHoleRuntime;
import rotp.addons.twoh.net.ItemPicture;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.overwrite.*;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.RealmPrice;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Target;
import rotp.addons.twoh.overwrite.OverwriteTargetLock.Resolution;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.ConversionService.RecordView;
import rotp.addons.twoh.overwrite.individualtime.IndividualTimePolicy;
import rotp.addons.twoh.overwrite.past.PastBeing;
import rotp.addons.twoh.overwrite.past.PastGrudge;
import rotp.addons.twoh.overwrite.past.RelationProvider;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;
import rotp.addons.twoh.overwrite.revive.ReviveService;
import rotp.addons.twoh.overwrite.revive.ReviveSnapshot;
import rotp.addons.twoh.overwrite.slots.CellLedger;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.addons.twoh.overwrite.undo.StateWrites;
import rotp.addons.twoh.overwrite.worldeffects.WorldEffectOverwrites;
import rotp.addons.twoh.realm.RealmPricing;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.powersystem.standpower.StandPower;

public final class TwohOverwriteView {
    private static final TagKey<net.minecraft.world.entity.EntityType<?>> IMMUNE =
            TagKey.create(Registries.ENTITY_TYPE, TheWorldOverHeavenAddon.id("overwrite/immune"));
    private static final ResourceLocation CONVERSION_OPERATION = TheWorldOverHeavenAddon.id("form");
    static final long AUTHORED_STATE_ID_MIN = 1L << 62;

    private TwohOverwriteView() {}

    static OverwriteAvailability.Rules rules() {
        var disabled = new HashSet<String>(TwohConfig.value(TwohConfig.DISABLED_OPERATIONS));
        for (var definition : OverwriteDefinitions.current().operations()) {
            if (definition.handler() == Handler.CORPSE_INTERVENTION && !CorpseInterventions.supported(definition.id())) {
                disabled.add(definition.id().toString());
            }
        }
        return new OverwriteAvailability.Rules(TwohConfig.enabled(), disabled,
                TwohConfig.disabledOperationsOnPlayers(), TwohConfig.overwriteHostileOnPlayers(), TwohConfig.allowPlayerErase(),
                TwohConfig.allowBossErase(), TwohConfig.allowBossCommands(), TwohConfig.allowBossAllies(),
                TwohConfig.allowBossRevive(),
                TwohConfig.value(TwohConfig.ALLOW_BLOCK_OVERWRITE), TwohConfig.value(TwohConfig.ALLOW_ITEM_OVERWRITE),
                TwohConfig.value(TwohConfig.ALLOW_PROJECTILE_OVERWRITE),
                TwohConfig.value(TwohConfig.ALLOW_FORM_CHANGE), TwohConfig.value(TwohConfig.ALLOW_ENCHANT_OVERWRITE),
                TwohConfig.value(TwohConfig.ENCHANT_OVERWRITE_MAX_LEVEL), TwohConfig.value(TwohConfig.FORM_MAX_SECONDS));
    }

    static TargetFacts facts(ServerPlayer player, TargetKind kind, LivingEntity target) {
        int bits = ReviveSnapshot.kindBitsOf(target);
        boolean isPlayer = flag(bits, ReviveSnapshot.PLAYER);
        boolean standUser = flag(bits, ReviveSnapshot.STAND_USER);
        boolean boss = flag(bits, ReviveSnapshot.BOSS);
        Target type = kind == TargetKind.WORLD ? Target.AREA : kind == TargetKind.SELF ? Target.SELF
                : target instanceof Player ? Target.PLAYER : Target.MOB;
        Code status = target.getType().is(IMMUNE) ? Code.IMMUNE
                : HostileWrites.hasWholeCorpse(player, target) ? Code.PROTECTED : Code.OK;
        var records = OverwriteStates.visibleRecords(target);
        var allIds = records.stream().map(OverwriteStates::stateKey).collect(java.util.stream.Collectors.toSet());
        var localIds = records.stream().filter(value -> value.author().equals(player.getUUID()))
                .map(OverwriteStates::stateKey).collect(java.util.stream.Collectors.toSet());
        var availability = new OverwriteAvailability.Facts(type, standUser, boss, HostileWrites.reaches(player, target), status,
                TwohConfig.limitReached(records.size(), OverwriteStates.perTargetLimit(player)),
                OverwriteStates.authorLimitReached(player),
                allIds, localIds);
        return new TargetFacts(availability, isPlayer, flag(bits, ReviveSnapshot.HUMANOID),
                flag(bits, ReviveSnapshot.MONSTER), cost().livingFactor(livingKind(player, target), target.getMaxHealth(), false),
                RealmPricing.written(player, RealmPrice.BOUND, target, null, false).binding().isPresent());
    }

    static Code reviveStatus(ReviveService.Check check) {
        return switch (check) {
            case OK -> Code.OK;
            case ALREADY_EXISTS -> Code.ALREADY_EXISTS;
            case DISABLED -> Code.DISABLED;
            case OFFLINE -> Code.OFFLINE;
            case CORPSE_PART_REQUIRED -> Code.CORPSE_PART_REQUIRED;
            case CORPSE_ALL_NINE_REQUIRED -> Code.CORPSE_ALL_NINE_REQUIRED;
            case MISSING -> Code.TARGET_LOST;
            default -> Code.NO_PERMISSION;
        };
    }

    static OverwriteAvailability.Facts deadFacts(ServerPlayer player, ReviveRecords.DeadRecord row) {
        var status = reviveStatus(ReviveService.check(player, row));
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
        return livingPrice(player, target, definition, order, 1.0, false);
    }

    /** {@code bound}: the write ends with the player's Heaven. */
    static long livingPrice(ServerPlayer player, LivingEntity target, OverwriteOperationDefinition definition,
            TwohOverwriteOrder order, double realmFactor, boolean bound) {
        var formula = cost();
        var kind = livingKind(player, target);
        double health = target.getHealth();
        double max = target.getMaxHealth();
        double effectiveMagnitude = LivingOverwriteHandlers.normalizedMagnitude(player, target, definition,
                order.option(), order.magnitude());
        if (Double.isNaN(effectiveMagnitude)) return 0;
        order = new TwohOverwriteOrder(order.id(), order.mode(), effectiveMagnitude, order.shape(),
                order.option(), order.permanent(), order.record(), order.result()).withProcessSeconds(order.holdSeconds());
        if (definition.handler().value() || definition.handler() == OverwriteOperationDefinition.Handler.ATTRIBUTE) {
            return ValueOverwrites.price(player, bound, target, definition, order.option(), order.magnitude(), formula, kind,
                    realmFactor, multiplier()).souls();
        }
        if (LivingOverwriteHandlers.takesLife(target, definition, order.option(), order.magnitude())) {
            return formula.lifePrice(kind, health, max, multiplier()).souls();
        }
        double factor = definition.handler() == OverwriteOperationDefinition.Handler.NEGATE_TARGET
                ? 1.0 : formula.livingFactor(kind, max, definition.isBeneficial(order.magnitude(), order.option()));
        var magnitude = definition.magnitude();
        double base = definition.optionBaseCost(order.option());
        boolean onOthers = target != player;
        return switch (definition.handler()) {
            case ERASE -> formula.eraseLiving(kind, health, max, multiplier()).souls();
            case INFUSION -> formula.infuseLiving(kind, health, max, realmFactor, multiplier()).souls();
            case HARM -> formula.harmLiving(kind, LivingOverwriteHandlers.harmCap(target, order.magnitude()), max, realmFactor,
                    multiplier()).souls();
            case INDIVIDUAL_TIME -> IndividualTimePolicy.price(formula, base, order.magnitude(),
                    formula.livingFactor(kind, max, LivingOverwriteHandlers.beneficial(player, target, definition, order.option(), order.magnitude()))
                            * OverwriteCost.timeFactor(IndividualTimeOverwrite.durationTicks(player, target, order.magnitude()), onOthers),
                    realmFactor, multiplier());
            case HEAL -> healPrice(player, target, definition, order, healAsked(order, health, max), health, max, realmFactor);
            case NEGATE_FIELD -> formula.negateField(order.magnitude(), realmFactor, multiplier()).souls();
            case NEGATE_SELF -> formula.negateSelf(realmFactor, multiplier()).souls();
            case RESTORE_TRUTH -> {
                var state = order.record() == null ? null : OverwriteStates.visibleFind(target, order.record());
                if (state == null || state.author().equals(player.getUUID())) yield 0;
                double restoreFactor = TwohConfig.value(TwohConfig.RESTORE_OWN_FACTOR);
                yield formula.price(Math.max(5, state.soulsPaid() * restoreFactor),
                        1, 1, 1, false, realmFactor, multiplier()).souls();
            }
            default -> {
                double time = definition.kind() != OverwriteOperationDefinition.Kind.STATE ? 1
                        : OverwriteCost.timeFactor(LivingOverwriteHandlers.durationTicks(player, target, definition, order.option(),
                                order.magnitude(), order.holdSeconds()), onOthers);
                yield formula.price(base, magnitude == null ? 1.0
                        : OverwriteCost.magnitudeFactor(order.magnitude(), magnitude.reference(), magnitude.exponent()),
                        factor * time, 1, false, realmFactor, multiplier()).souls();
            }
        };
    }

    static double blockMultiplier() {
        return TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER) * TwohConfig.value(TwohConfig.COST_MULTIPLIER_BLOCK);
    }

    /** The points of health a heal is to give a target that has {@code health} of {@code max}. */
    static double healAsked(TwohOverwriteOrder order, double health, double max) {
        return OverwriteCost.healAmount("full".equals(order.option()) ? max : order.magnitude(), health, max);
    }

    /** What healing by {@code points} costs in souls, on a target that had {@code health} of {@code max}. */
    static long healPrice(ServerPlayer player, LivingEntity target, OverwriteOperationDefinition definition,
            TwohOverwriteOrder order, double points, double health, double max, double realmFactor) {
        var formula = cost();
        double base = definition.optionBaseCost(order.option());
        return (definition.fullRestore() ? formula.restoreFull(base, points, health, max,
                formula.livingFactor(livingKind(player, target), max, definition.isBeneficial(order.magnitude(), order.option())),
                realmFactor, multiplier()) : formula.heal(base, points, health, max, realmFactor, multiplier())).souls();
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

    static OverwriteCost.LivingKind livingKind(ServerPlayer author, LivingEntity target) {
        return target == author ? OverwriteCost.LivingKind.SELF : livingKind(ReviveSnapshot.kindBitsOf(target));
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
        double reach = TwohOverwritePlans.objectReach();
        var hit = lock.selection();
        var target = lock.revalidate(player.serverLevel(), TwohOverwriteRuntime.standFor(player),
                TargetKind.CROSSHAIR, reach);
        Code code = target.code();
        // what he has touched keeps its offers when he steps back: each write asks for the reach itself
        if (code == Code.OK || code == Code.OUT_OF_REACH && (!renewal || lock.touched())) {
            code = lock.initialHitInReach(reach) ? Code.OK : Code.OUT_OF_REACH;
        }
        var facts = objectFacts(hit.kind() == CrosshairKind.ENTITY ? objectType(target) : Target.BLOCK, code);
        var snapshot = objectSnapshot(player, page, lock, target);
        return new CrosshairRow(hit.kind(), objectName(lock, TargetKind.CROSSHAIR, target), hit.position(),
                target.entity() == null ? -1 : target.entity().getId(),
                renewal ? target.distance() : hit.distance(), reach, target.present(), facts, snapshot, null);
    }

    static CrosshairStatus crosshairStatus(ServerPlayer player, TwohOverwritePage page, OverwriteTargetLock lock) {
        var target = lock.revalidate(player.serverLevel(), TwohOverwriteRuntime.standFor(player),
                TargetKind.CROSSHAIR, TwohOverwritePlans.objectReach());
        return target.status(null, objectStates(player, page, target));
    }

    private static ObjectSnapshot objectSnapshot(ServerPlayer player, TwohOverwritePage page,
            OverwriteTargetLock lock, Resolution target) {
        var hit = lock.selection();
        var state = target.state();
        var pos = target.position();
        double scarcity = cost().objectScarcity();
        var states = objectStates(player, page, target);
        if (state != null && pos != null) {
            double resistance = hit.kind() == CrosshairKind.FLUID ? state.getFluidState().getExplosionResistance()
                    : state.getBlock().getExplosionResistance();
            return new ObjectSnapshot(hit.type(), state.getDestroySpeed(player.serverLevel(), pos), resistance,
                    scarcity, state.hasBlockEntity(), states, null);
        }
        ItemSnapshot stack = target.entity() instanceof ItemEntity item ? itemSnapshot(player, item.getItem()) : null;
        return new ObjectSnapshot(hit.type(), 0.0, 0.0, scarcity, false, states, stack);
    }

    /** His overwrites on the locked thing. A row keeps its number while the page lives. */
    private static List<StateRow> objectStates(ServerPlayer player, TwohOverwritePage page, Resolution target) {
        var states = new ArrayList<StateRow>();
        var form = OwnWrites.form(player, target);
        // the first of them: whatever else he wrote on it came later
        if (form != null) states.add(formState(player, form, page.objectRestoreRow(form.id())));
        if (target.position() != null) {
            for (var write : BlockOverwrites.restorable(player, target.position())) {
                int index = page.objectRestoreRow(write.id());
                var order = write.look() == null ? restoreObjectOrder(write.operation(), index) : TwohLooks.row(write.operation(),
                        ConversionResult.block(write.look().defaultBlockState()).word(), index);
                states.add(new StateRow(index, write.operation(), order, player.getGameProfile().getName(), 0, false, write.end()));
            }
            for (var write : TwohCells.written(player, target.position())) {
                states.add(cellState(player, write, page.objectRestoreRow(write.id())));
            }
            for (var write : StateWrites.on(player.serverLevel(), target.position(), player.getUUID())) {
                var definition = OverwriteDefinitions.current().operation(write.operation());
                var fact = definition == null ? null : definition.blockFact();
                if (fact == null) continue;
                int index = page.objectRestoreRow(write.id());
                String written = fact.now(write.written());
                // as its amount: the place of the word that was true before, -1 when there is none
                var order = new TwohOverwriteOrder(write.operation(), TargetMode.CROSSHAIR,
                        definition.options().indexOf(fact.now(write.before())), "", written == null ? "" : written, false, null);
                states.add(new StateRow(index, write.operation(), order.wire(index), player.getGameProfile().getName(), 0,
                        write.bound(), 0));
            }
            return states;
        }
        var entity = target.entity();
        if (entity instanceof ItemEntity drop) {
            for (var write : OwnItems.on(drop.getItem(), player.getUUID(), player.registryAccess())) {
                int index = page.objectRestoreRow(write.id());
                var order = write.operation().equals(CONVERSION_OPERATION) ? TwohLooks.row(write.operation(), write.option(), index)
                        : new TwohOverwriteOrder(write.operation(), TargetMode.CROSSHAIR, 0, "", write.option(), false, null).wire(player, index);
                states.add(new StateRow(index, write.operation(), order, player.getGameProfile().getName(), 0, write.bound(), write.end()));
            }
        }
        var definition = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("restore_truth"));
        var stand = TwohOverwriteRuntime.standFor(player);
        if (entity != null && definition != null && stand != null) {
            for (var write : TwohCells.written(player, entity)) {
                states.add(cellState(player, write, page.objectRestoreRow(write.id())));
            }
            for (var row : OverwriteStates.visibleRecords(entity)) {
                if (row.handler() != Handler.EXTERNAL || !row.author().equals(player.getUUID())) continue;
                int index = page.objectRestoreRow(row.id());
                states.add(new StateRow(index, row.operation(), restoreObjectOrder(row.operation(), index),
                        row.authorName(), 0, row.realm() != null, row.expiresGameTime()));
            }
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
                var check = TwohOverwriteChecks.checkIndividualTimeObjectRestore(player, entity, definition, individual.id(), false);
                if (check.code() == Code.OK) {
                    int index = page.objectRestoreRow(individual.id());
                    var order = new TwohOverwriteOrder(individual.operation(), TargetMode.CROSSHAIR, individual.magnitude(),
                            "", individual.option(), false, null);
                    states.add(new StateRow(index, individual.operation(), order.wire(index), individual.authorName(),
                            check.cost(), individual.realm() != null, individual.expiresGameTime()));
                }
            }
        }
        return states;
    }

    private static StateRow formState(ServerPlayer player, OwnWrites.Form form, int index) {
        return new StateRow(index, CONVERSION_OPERATION, restoreObjectOrder(CONVERSION_OPERATION, index),
                player.getGameProfile().getName(), 0, form.bound(), form.end(), null, form.former());
    }

    private static Operation restoreObjectOrder(ResourceLocation operation, int index) {
        return new TwohOverwriteOrder(operation, TargetMode.CROSSHAIR, 0, "", "", false, null).wire(index);
    }

    private static StateRow cellState(ServerPlayer author, CellLedger.Row write, int index) {
        return new StateRow(index, write.operation(), restoreObjectOrder(write.operation(), index),
                author.getGameProfile().getName(), 0, write.realm().isPresent(), write.end(), OwnWrites.thing(write));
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
        if (bound.cell() != null) {
            var holder = descriptor(player, state, bound.cell().holder());
            var stack = bound.cell().whole() ? ItemStack.EMPTY : bound.cell().cells().getFirst().stack();
            return new TargetDescriptor(new TargetRef(TargetKind.CELL, bound.cell().row()), holder.entityId(),
                    stack.isEmpty() ? holder.name() : stack.getHoverName(), holder.position());
        }
        if (bound.worldRestore() != null) {
            var selected = bound.worldRestore();
            return new TargetDescriptor(new TargetRef(TargetKind.WORLD, selected.row()), -1, Component.empty(),
                    player.blockPosition());
        }
        var ref = state.session == null ? fallback(bound) : state.session.ref(bound);
        if (bound.worldEffect() != null) {
            var effect = WorldEffectOverwrites.find(player, bound.worldEffect()).orElse(null);
            var owner = effect == null ? null : effect.owner();
            boolean near = owner != null && owner.level() == player.level()
                    && owner.distanceToSqr(player) <= TwohPayloads.OVERWRITE_FX_RANGE_SQR;
            return new TargetDescriptor(ref, near ? owner.getId() : player.getId(),
                    effect == null ? Component.empty() : effect.name(), null);
        }
        if (bound.standKey() != null) {
            var target = TwohOverwritePlans.resolveStand(player, bound.standKey());
            var manifestation = target == null ? null : target.power().getSummonedStandEntity();
            return new TargetDescriptor(ref, manifestation != null ? manifestation.getId()
                    : target != null ? target.user().getId() : -1,
                    target == null ? Component.literal(bound.standKey().standId().toString()) : standName(target), null);
        }
        var lock = bound.object();
        if (lock != null) {
            var target = lock.revalidate(player.serverLevel(), TwohOverwriteRuntime.standFor(player),
                    bound.kind(), TwohOverwritePlans.objectReach());
            BlockPos pos = bound.kind() == TargetKind.CROSSHAIR_FRONT ? lock.front() : lock.selection().position();
            return new TargetDescriptor(ref, target.entity() == null ? -1 : target.entity().getId(),
                    objectName(lock, bound.kind(), target), pos);
        }
        var living = TwohOverwriteSession.living(player, bound);
        var trace = bound.kind() == TargetKind.MARK ? OverwriteMarks.traceInfo(player, bound.identity()) : null;
        if (trace != null) return new TargetDescriptor(ref, -1, trace.name(), null);
        var dead = TwohOverwriteSession.dead(player, bound);
        var erased = TwohOverwriteSession.displaced(player, bound);
        var conversion = dead == null && erased == null ? TwohOverwriteSession.conversionVessel(player, bound) : null;
        boolean held = bound.kind() == TargetKind.HELD_MAIN || bound.kind() == TargetKind.HELD_OFF;
        return new TargetDescriptor(ref, living != null ? living.getId() : held ? player.getId() : -1,
                living != null ? living.getName()
                : dead != null ? dead.snapshot().name() : erased != null ? erased.displayName()
                : conversion != null ? conversionName(conversion) : Component.empty(), null);
    }

    private static TargetRef fallback(Bound bound) {
        return bound.kind() == TargetKind.MARK || bound.kind() == TargetKind.DEAD || bound.kind() == TargetKind.STAND
                ? TargetRef.NONE : new TargetRef(bound.kind(), -1);
    }

    static StandRow stand(ServerPlayer player, UserState state, int row, StandOverwrites.Target target,
            TwohOverwritePage page, long markExpiresAt) {
        var records = StandOverwrites.records(target.user()).stream()
                .filter(record -> record.key().equals(target.key())).toList();
        var external = restorableRecords(player, target.user()).stream()
                .filter(record -> record.handler() == Handler.EXTERNAL
                        && rotp.addons.twoh.overwrite.ExternalLedger.onStand(player.server, record.id(),
                                target.key().userId(), target.key().standId())).toList();
        var identities = new ArrayList<UUID>();
        records.forEach(record -> identities.add(record.id()));
        external.forEach(record -> identities.add(record.id()));
        var indices = page.standRestoreRows(target.key(), identities);
        var states = new ArrayList<StateRow>();
        for (var record : records) {
            states.add(standState(player, record, indices.get(record.id())));
        }
        for (var record : external) {
            int index = indices.get(record.id());
            states.add(new StateRow(index, record.operation(), restoreObjectOrder(record.operation(), index),
                    record.authorName(), 0, record.realm() != null, record.expiresGameTime()));
        }
        // An entity id means something only in the level he is in.
        var manifestation = target.user().level() == player.level() ? target.power().getSummonedStandEntity() : null;
        return new StandRow(row, manifestation == null ? -1 : manifestation.getId(), target.key().standId(),
                standName(target), target.user().getDisplayName(),
                Math.max(0, target.power().getResolveLevel()), Math.max(0, target.power().getMaxResolveLevel()),
                manifestation != null, null, states, markExpiresAt);
    }

    /** An erased Stand, or one whose user is away: only his own records on it are there to show. */
    static StandRow absentStand(ServerPlayer player, int row, List<StandOverwrites.Row> records, TwohOverwritePage page) {
        var key = records.getFirst().key();
        var indices = page.standRestoreRows(key, records.stream().map(StandOverwrites.Row::id).toList());
        return new StandRow(row, -1, key.standId(), standName(key.standId()), records.getLast().targetName(),
                0, 0, false, null, records.stream().map(record -> standState(player, record, indices.get(record.id()))).toList());
    }

    private static StateRow standState(ServerPlayer player, StandOverwrites.Row record, int index) {
        long price = -1;
        if (record.author().equals(player.getUUID())) {
            var restore = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("restore_truth"), TargetMode.CROSSHAIR,
                    0, "", "", false, record.id());
            var quote = TwohOverwriteChecks.check(player, Bound.stand(record.key()), restore);
            if (quote.code() == Code.OK) price = quote.cost();
        }
        return new StateRow(index, record.operation().id(), restoreObjectOrder(record.operation().id(), index),
                record.authorName(), price, record.realmBinding().isPresent(), record.expires());
    }

    private static Component standName(StandOverwrites.Target target) {
        return target.power().getPowerType().getName(target.power());
    }

    static Component standName(ResourceLocation standId) {
        return Component.translatable(Util.makeDescriptionId("stand", standId));
    }

    static MarkRow mark(ServerPlayer player, UserState state, int row, LivingEntity target) {
        return mark(player, state, row, target, null, null);
    }

    static MarkRow mark(ServerPlayer player, UserState state, int row, LivingEntity target,
            @Nullable TwohOverwritePage page, @Nullable RecordView conversion) {
        var offset = target.position().subtract(player.position());
        return new MarkRow(row, target.getId(), offset.length(), offset.normalize(), facts(player, TargetKind.MARK, target),
                snapshot(player, target, page, conversion), null,
                TwohOvertimePreferences.get(player).favorites().contains(target.getUUID()));
    }

    /** Of one at whom the page still stands though the mark on him has run out. */
    static MarkRow held(ServerPlayer player, UserState state, int row, LivingEntity target, TwohOverwritePage page,
            @Nullable RecordView conversion) {
        return mark(player, state, row, target, page, conversion).stillHeld(OverwriteMarks.pageReach(player, target));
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
        var price = summon == null ? null : TwohOverwriteChecks.check(player, binding, summon);
        var details = new LivingSnapshot(trace.name(), trace.type(), 0, 0, 0, 0, 0, List.of(), null, null, List.of(), 0);
        return new MarkRow(row, -1, 0, net.minecraft.world.phys.Vec3.ZERO,
                new TargetFacts(traceFacts, trace.player(), false, false, 1, false), details, null,
                TwohOvertimePreferences.get(player).favorites().contains(identity), Optional.of(trace.dimension()),
                Math.toIntExact(Math.ceilDiv(trace.expiresAt() - player.server.overworld().getGameTime(), 20)), price != null && price.code() == Code.OK ? price.cost() : -1);
    }

    static SelfRow self(ServerPlayer player, UserState state, TwohOverwritePage page, @Nullable RecordView conversion) {
        return new SelfRow(facts(player, TargetKind.SELF, player), snapshot(player, player, page, conversion), null,
                TwohSoulEnergy.hasAscended(player));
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
        return new DeadRow(index, snapshot.name(), snapshot.type(), DeadCategory.valueOf(snapshot.category().name()),
                Math.max(0, (System.currentTimeMillis() - details.wallTime()) / 1000), details.gameTime(),
                details.dimension().location(), BlockPos.containing(details.position()), summary, revivePrice(player, row),
                deadFacts(player, row).status(), null);
    }

    static MarkRow erased(ServerPlayer player, int index, DisplacedPlayers.Row row) {
        var definition = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("restore_truth"));
        Code status = definition == null ? Code.DISABLED
                : OverwriteAvailability.checkEnabled(definition, rules(), definition.defaultMagnitude());
        if (status == Code.OK && !DisplacedPlayers.canRestore(player, row.id())) status = Code.NO_PERMISSION;
        var facts = new OverwriteAvailability.Facts(row.player() ? Target.PLAYER : Target.MOB,
                false, false, false, Code.TARGET_LOST);
        var snapshot = new LivingSnapshot(row.displayName(), row.type(), 0, 0, 0, 0, 0, List.of(), null, null, List.of(), 0);
        return new MarkRow(index, -1, 0, net.minecraft.world.phys.Vec3.ZERO,
                new TargetFacts(facts, row.player(), false, false, 1, false), snapshot, null,
                TwohOvertimePreferences.get(player).favorites().contains(row.targetId()), Optional.empty(), 0, -1, true, status);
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
        return row.result().name();
    }

    static RestorableRow vessel(ServerPlayer player, int index, RecordView record) {
        var definition = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("restore_truth"));
        Code status = definition == null ? Code.DISABLED
                : OverwriteAvailability.checkEnabled(definition, rules(), definition.defaultMagnitude());
        if (status == Code.OK) {
            status = TwohLivingForms.code(ConversionService.restoreRefusal(player, record.id(), () -> true));
        }
        var site = record.site();
        return new RestorableRow(index, conversionName(record), vesselType(record.result()),
                site.dimension().location(), BlockPos.containing(site.position()), 0, status);
    }

    /**
     * The type a vessel row's icon and search go by: a block or an item as its own item, which the page draws (the
     * falling_block and item entities it sent before have none, so a hay bale showed the page's plain glyph), sent as
     * {@link IconItems#itemType} so that an item sharing an entity's id (a potion, raw chicken) is not drawn as that
     * entity; a creature or an object as its entity type.
     */
    static ResourceLocation vesselType(ConversionResult result) {
        return switch (result.kind()) {
            case BLOCK, ITEM -> result.itemStack()
                    .map(stack -> IconItems.itemType(BuiltInRegistries.ITEM.getKey(stack.getItem())))
                    .orElse(result.id());
            default -> result.id();
        };
    }

    static @Nullable ItemSnapshot item(ServerPlayer player, boolean offhand) {
        return itemSnapshot(player, offhand ? player.getOffhandItem() : player.getMainHandItem());
    }

    static @Nullable ItemSnapshot itemSnapshot(ServerPlayer player, ItemStack item) {
        return itemSnapshot(player, item, ItemPicture.STACK_BYTES);
    }

    static @Nullable ItemSnapshot itemSnapshot(ServerPlayer player, ItemStack item, int mostPictureBytes) {
        if (item.isEmpty()) {
            return null;
        }
        var enchantments = item.get(OwnItems.storage(item));
        List<Enchantment> entries = enchantments == null ? List.of() : enchantments.entrySet().stream().limit(128)
                .flatMap(entry -> entry.getKey().unwrapKey().stream()
                        .map(key -> new Enchantment(key.location(), entry.getIntValue()))).toList();
        return new ItemSnapshot(item.getHoverName(), BuiltInRegistries.ITEM.getKey(item.getItem()),
                item.getCount(), item.getDamageValue(), item.getMaxDamage(), item.getRarity().name().toLowerCase(Locale.ROOT),
                entries, TwohItemScarcity.value(player.server, item.getItem()), null, TwohItemWireViews.props(player, item),
                ItemPicture.of(item, player.registryAccess(), mostPictureBytes));
    }

    static List<rotp.addons.twoh.net.OverwriteWire.Process> processes(ServerPlayer player) {
        long process = TwohTimeStop.runningProcessId(player);
        var processes = new ArrayList<rotp.addons.twoh.net.OverwriteWire.Process>();
        if (process >= 0) {
            processes.add(new rotp.addons.twoh.net.OverwriteWire.Process(process,
                    TheWorldOverHeavenAddon.id("time_stop"), TwohTimeStop.costPerSecond(player),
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
        return OwnWrites.rows(author).stream().map(row -> new AuthoredState(authoredStateId(row.id()), row.operation(),
                row.target(), row.place(), row.waiting())).toList();
    }

    /**
     * The ledger and process stop buttons share the same nonnegative wire field. The page finds the row of My Overwrites by
     * the UUID of its record with this.
     */
    public static long authoredStateId(UUID id) {
        return AUTHORED_STATE_ID_MIN | (id.getLeastSignificantBits() & (AUTHORED_STATE_ID_MIN - 1));
    }

    static List<OverwriteStates.StateRecord> restorableRecords(ServerPlayer author, LivingEntity target) {
        return OverwriteStates.visibleRecords(target).stream()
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
        var made = OwnWrites.made(viewer, target);
        var records = restorableRecords(viewer, target);
        var cells = TwohCells.written(viewer, target);
        boolean showConversion = conversion != null && conversion.author().equals(viewer.getUUID())
                && conversionMatchesLiving(target, conversion);
        Map<UUID, Integer> indexes = null;
        if (page != null) {
            var identities = new ArrayList<UUID>(records.size() + cells.size() + 2);
            if (made != null) identities.add(made.id());
            records.forEach(record -> identities.add(record.id()));
            cells.forEach(write -> identities.add(write.id()));
            if (showConversion) identities.add(conversion.id());
            indexes = page.livingRestoreRows(target, identities);
        }
        if (made != null) states.add(formState(viewer, made, indexes == null ? states.size() : indexes.get(made.id())));
        for (var record : records) {
            var label = AttributeWrites.label(record);
            int index = indexes == null ? states.size() : indexes.get(record.id());
            var order = Looks.is(record) ? TwohLooks.row(record.operation(), record.option(), index)
                    : new TwohOverwriteOrder(label.operation(), TargetMode.CROSSHAIR, record.magnitude(), "", label.option(), false,
                            null).wire(index);
            states.add(new StateRow(index, label.operation(), order, record.authorName(),
                    0, record.realm() != null, record.expiresGameTime()));
        }
        for (var write : cells) {
            states.add(cellState(viewer, write, indexes == null ? states.size() : indexes.get(write.id())));
        }
        if (showConversion) {
            int index = indexes == null ? states.size() : indexes.get(conversion.id());
            states.add(new StateRow(index, CONVERSION_OPERATION, restoreObjectOrder(CONVERSION_OPERATION, index), "",
                    0, conversion.realm() != null, conversion.expires(), null, conversion.source()));
        }
        return new LivingSnapshot(target.getDisplayName(), BuiltInRegistries.ENTITY_TYPE.getKey(target.getType()),
                target.getHealth(), target.getMaxHealth(), target.getArmorValue(),
                target.getAttribute(Attributes.ATTACK_DAMAGE) == null ? 0.0 : target.getAttributeValue(Attributes.ATTACK_DAMAGE),
                target.getAttributeValue(Attributes.MOVEMENT_SPEED), effects, standName,
                owner == null ? null : owner.getGameProfile().getName(), states, TwohSoulEnergy.killValue(target, viewer, false),
                standTypeId, LivingOverwriteHandlers.sealableAbilities(target).stream().toList(), relations(target),
                target.getAbsorptionAmount());
    }

    private static @Nullable Relations relations(LivingEntity target) {
        return target instanceof Mob mob ? new Relations(somebody(RelationProvider.master(mob)),
                somebody(RelationProvider.foe(mob)), PastGrudge.canHold(mob)) : null;
    }

    private static @Nullable Somebody somebody(Optional<PastBeing> being) {
        return being.map(known -> new Somebody(known.id(), known.name())).orElse(null);
    }
}
