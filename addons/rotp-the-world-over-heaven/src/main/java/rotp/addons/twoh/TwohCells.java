package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohItemOverwrite.Part;
import rotp.addons.twoh.TwohOverwriteRuntime.Bound;
import rotp.addons.twoh.TwohOverwriteRuntime.Check;
import rotp.addons.twoh.api.EraseProbe;
import rotp.addons.twoh.net.OverwriteWire.CrosshairKind;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.overwrite.ArenaHold;
import rotp.addons.twoh.overwrite.ItemGrantComponents;
import rotp.addons.twoh.overwrite.ItemProperties.Effect;
import rotp.addons.twoh.overwrite.NeverConsumed;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Facts;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.RealmPrice;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Target;
import rotp.addons.twoh.overwrite.OverwriteReach;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.FormTable;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.addons.twoh.overwrite.slots.Cell;
import rotp.addons.twoh.overwrite.slots.CellHolders;
import rotp.addons.twoh.overwrite.slots.CellLedger;
import rotp.addons.twoh.overwrite.slots.CellLedger.Change;
import rotp.addons.twoh.overwrite.slots.CellLedger.Way;
import rotp.addons.twoh.overwrite.slots.CellRef;
import rotp.addons.twoh.overwrite.slots.Cells;
import rotp.addons.twoh.overwrite.slots.Pockets;
import rotp.addons.twoh.overwrite.undo.TimedItems;
import rotp.addons.twoh.realm.RealmPricing;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.history.items.ItemEvents;

/** The cells of chests, things, bodies and bags as targets of the page: what stands against a write on them, its price, the write. */
final class TwohCells {
    /** The entry of the corpse limits with the gates {@code whole}, {@code player} and {@code boss}. */
    private static final ResourceLocation LIMITS = TheWorldOverHeavenAddon.id("cells");
    /** Its price for another being is that of every write by which that being loses something. */
    private static final ResourceLocation TAKE = TheWorldOverHeavenAddon.id("cell_take");

    private TwohCells() {}

    /** A cell with what the page showed in it. */
    record Shown(CellRef cell, ItemStack stack) {
        boolean is(Cell now) {
            return ItemStack.matches(now.stack(), stack);
        }
    }

    /**
     * What a row of the page stands for.
     *
     * @param holder the target whose cells these are
     * @param whole  he chose all that lies in it, not one cell
     */
    record Lock(int row, Bound holder, List<Shown> cells, boolean whole) {
        Lock {
            cells = List.copyOf(cells);
        }
    }

    /**
     * Whose cells these are, as far as he may reach them now.
     *
     * @param body the living being that wears or carries them; null for a chest and for a thing
     */
    record Holder(Code code, Cells.Found found, @Nullable Entity entity, @Nullable LivingEntity body, @Nullable Facts facts) {
        private Holder(Code code) {
            this(code, Cells.Found.NOTHING, null, null, null);
        }
    }

    /** {@code perform} returns the souls it was worth, or -1 when nothing was written. */
    record Plan(Check check, @Nullable LivingEntity target, @Nullable LongSupplier perform, List<TwohItemOverwrite.Part> parts) {}

    /**
     * What a write does to one cell.
     *
     * @param next  what lies there then
     * @param from  the place in his own bag that it comes from; -1 when it comes from nowhere
     * @param harms the one who wears or carries it is worse off for it
     */
    private record Step(Shown shown, Cell cell, ItemStack next, int from, long cost, boolean harms, List<TwohItemOverwrite.Part> parts) {}

    /** Null {@code step}: refused. {@code about}: the one change of an item edit that the refusal is about. */
    private record Attempt(Code code, @Nullable Step step, @Nullable ResourceLocation about) {
        private Attempt(Code code) {
            this(code, null, null);
        }

        private Attempt(Step step) {
            this(Code.OK, step, null);
        }
    }

    private record Prepared(Check check, @Nullable Job job, List<Step> steps) {
        private Prepared(Code code) {
            this(new Check(code, 0), null, List.of());
        }
    }

    static Holder holder(ServerPlayer player, StandEntity stand, Bound bound) {
        if (bound.object() != null) return chestOrThing(player, stand, bound);
        var body = TwohOverwriteSession.living(player, bound);
        if (body == null) return new Holder(Code.TARGET_LOST);
        if (bound.kind() != TargetKind.SELF) {
            if (bound.kind() != TargetKind.MARK || body == player || OverwriteMarks.isTrace(player, bound.identity())) {
                return new Holder(Code.WRONG_TARGET);
            }
            var near = OverwriteMarks.pageReach(player, body);
            if (near != Code.OK) return new Holder(near);
            double most = TwohConfig.value(TwohConfig.MARK_OVERWRITE_MAX_DISTANCE);
            if (most > 0 && body.distanceToSqr(player) > most * most) return new Holder(Code.OUT_OF_REACH);
        }
        return new Holder(Code.OK, Cells.of(body), body, body,
                TwohOverwriteView.facts(player, bound.kind(), body).availability());
    }

    private static Holder chestOrThing(ServerPlayer player, StandEntity stand, Bound bound) {
        if (bound.kind() != TargetKind.CROSSHAIR || bound.object().selection().kind() == CrosshairKind.FLUID) {
            return new Holder(Code.WRONG_TARGET);
        }
        if (!bound.object().initialHitInReach(TwohOverwritePlans.objectReach())) return new Holder(Code.OUT_OF_REACH);
        var target = TwohOverwritePlans.objectTarget(player, stand, bound);
        if (target.code() != Code.OK) return new Holder(target.code());
        var level = player.serverLevel();
        var facts = TwohOverwriteView.objectFacts(target).availability();
        var place = target.entity() != null ? target.entity().blockPosition() : target.position();
        if (!player.mayBuild() || !level.mayInteract(player, place)) return new Holder(Code.NO_PERMISSION);
        if (target.entity() != null) {
            return Cells.isSealedFrame(target.entity()) ? new Holder(Code.PROTECTED)
                    : new Holder(Code.OK, Cells.of(target.entity()), target.entity(), null, facts);
        }
        var found = Cells.in(level, place);
        return found.blocks().stream().anyMatch(block -> BlockOverwrites.containerSealedFor(level, block, player))
                ? new Holder(Code.PROTECTED) : new Holder(Code.OK, found, null, null, facts);
    }

    /**
     * What he has written on the cells of this block, or of the large chest it is a half of, the oldest first. What he wrote on
     * another one that stood there before is no matter of this one.
     */
    static List<CellLedger.Row> written(ServerPlayer author, BlockPos pos) {
        var level = author.serverLevel();
        var other = BlockOverwrites.otherChestHalf(level, pos, level.getBlockState(pos));
        var here = new HashSet<>(CellHolders.writes(level, pos));
        if (other != null) here.addAll(CellHolders.writes(level, other));
        return CellLedger.written(author, cell -> cell.holder().left().filter(block -> block.dimension() == level.dimension()
                && (block.pos().equals(pos) || block.pos().equals(other))).isPresent()).stream()
                .filter(write -> here.contains(write.id())).toList();
    }

    /** What he has written on the cells of this body or thing, the oldest first. */
    static List<CellLedger.Row> written(ServerPlayer author, Entity holder) {
        return CellLedger.written(author, cell -> cell.holder().right().filter(holder.getUUID()::equals).isPresent());
    }

    /** Asks the claims of other mods, as breaking it would. Only for a press. */
    static boolean permitted(ServerPlayer player, Lock lock) {
        var level = player.serverLevel();
        return lock.cells().stream().flatMap(shown -> shown.cell().holder().left().stream()).distinct()
                .allMatch(block -> EraseProbe.allows(level, block.pos(), level.getBlockState(block.pos()), player));
    }

    /** What keeps every write off this, wherever it lies. */
    static Code against(ServerPlayer player, ItemStack stack) {
        return StandProof.protects(stack) ? Code.SPECIAL
                : ConversionService.holds(player.server, stack) ? Code.BEING_INSIDE : Code.OK;
    }

    static Plan plan(ServerPlayer player, StandEntity stand, Lock lock, OverwriteOperationDefinition definition,
            TwohOverwriteOrder order) {
        var prepared = prepare(player, stand, lock, definition, order);
        if (prepared.job() == null) return new Plan(prepared.check(), null, null, List.of());
        long cost = prepared.check().cost();
        return new Plan(prepared.check(), prepared.job().holder.body(), () -> {
            if (TwohOverwriteRuntime.standFor(player) != stand) return -1;
            var now = prepare(player, stand, lock, definition, order);
            return now.job() == null || now.check().cost() != cost ? -1 : now.job().write(now.steps());
        }, lock.whole() ? List.of() : Part.share(prepared.steps().getFirst().parts(), prepared.job().realm()));
    }

    private static Prepared prepare(ServerPlayer player, StandEntity stand, Lock lock, OverwriteOperationDefinition definition,
            TwohOverwriteOrder order) {
        var way = way(definition, order);
        if (way == null || order.record() != null || TwohEraseArea.asked(definition, order)
                || TwohBlockFormArea.multiple(order.shape())) return new Prepared(Code.WRONG_TARGET);
        var holder = holder(player, stand, lock.holder());
        if (holder.code() != Code.OK) return new Prepared(holder.code());
        double magnitude = definition.handler() == Handler.ITEM_DURABILITY ? 0 : order.magnitude();
        var rules = TwohOverwriteView.rules();
        var allowed = OverwriteAvailability.checkCell(definition, holder.facts(), rules, magnitude, order.option(), false);
        if (allowed != Code.OK) return new Prepared(allowed);
        var take = OverwriteDefinitions.current().operation(TAKE);
        boolean others = holder.body() != null && holder.body() != player;
        if (others && take == null) return new Prepared(Code.DISABLED);
        // His own bag is where these come from and go to.
        if (holder.body() == player && (way == Way.TAKEN || way == Way.PUT)) return new Prepared(Code.WRONG_TARGET);
        var gate = lock.whole() ? "whole" : !others ? "" : holder.body() instanceof Player ? "player"
                : BossLikeEntities.is(holder.body()) ? "boss" : "";
        var decision = TwohCorpseLimits.check(player, LIMITS, new TwohCorpseLimits.Params(0, gate, 1));
        if (decision.status() == TwohCorpseLimits.Status.DENY) return new Prepared(TwohOverwriteChecks.corpseRefusal(decision));

        var blocks = holder.found().blocks();
        var realm = RealmPricing.written(player, definition.realmPrice(), holder.entity(),
                holder.entity() != null || blocks.isEmpty() ? null : blocks.getFirst(), order.permanent());
        var job = new Job(player, lock, holder, definition, order, way,
                others ? beingPrice(player, holder.body(), take, definition.realmPrice()) : 0, realm);
        var attempts = job.attempts();
        var steps = new ArrayList<Step>();
        long cost = 0;
        for (var attempt : attempts) {
            if (attempt.step() == null) continue;
            steps.add(attempt.step());
            cost += Math.min(Long.MAX_VALUE - cost, attempt.step().cost());
        }
        if (steps.isEmpty()) {
            // Where he chose all of it, an empty cell is no reason.
            var reason = attempts.stream().filter(attempt -> attempt.code() != Code.WRONG_TARGET).findFirst()
                    .orElse(new Attempt(Code.WRONG_TARGET));
            return new Prepared(new Check(reason.code(), 0, null, reason.about(), null), null, List.of());
        }
        if (others && steps.stream().anyMatch(Step::harms)) {
            allowed = OverwriteAvailability.checkCell(definition, holder.facts(), rules, magnitude, order.option(), true);
            if (allowed != Code.OK) return new Prepared(allowed);
        }
        return new Prepared(new Check(Code.OK, realm.of(cost), realm), job, steps);
    }

    private static @Nullable Way way(OverwriteOperationDefinition definition, TwohOverwriteOrder order) {
        return switch (definition.handler()) {
            case CELL_TAKE -> Way.TAKEN;
            case CELL_PUT -> Way.PUT;
            case ERASE -> Way.REPLACED;
            // What only looks like something else is still there.
            case FORM -> order.answers().looksOnly() ? Way.EDITED : Way.REPLACED;
            default -> TwohItemOverwrite.kind(definition) == null ? null : Way.EDITED;
        };
    }

    private static long beingPrice(ServerPlayer player, LivingEntity body, OverwriteOperationDefinition take, RealmPrice mode) {
        var cost = TwohOverwriteView.cost();
        double factor = cost.livingFactor(TwohOverwriteView.livingKind(player, body), body.getMaxHealth(), false);
        // What has a share of its own has it of the whole sum.
        double share = mode == RealmPrice.NONE ? RealmPricing.quote(player, body, RealmPrice.EVENT, false).factor() : 1;
        return cost.price(take.beingBaseCost(), 1, factor, 1, false, share, TwohOverwriteView.multiplier()).souls();
    }

    /**
     * One order on the cells of one row, looked at once. The prices of its steps are whole ones.
     *
     * @param beingPrice what each cell costs on top when somebody else is worse off for it, in souls; 0 where there is nobody
     * @param realm      the share of the price of all steps that is paid, and the arena they end with
     */
    private record Job(ServerPlayer player, Lock lock, Holder holder, OverwriteOperationDefinition definition,
            TwohOverwriteOrder order, Way way, long beingPrice, RealmPricing.Quote realm) {

        private List<Attempt> attempts() {
            Map<CellRef, Cell> now = new HashMap<>();
            for (var cell : holder.found().cells()) now.put(cell.ref(), cell);
            var attempts = new ArrayList<Attempt>();
            var there = new ArrayList<Step>();
            for (var shown : lock.cells()) {
                var cell = now.get(shown.cell());
                if (cell == null || !shown.is(cell)) {
                    attempts.add(new Attempt(Code.TARGET_LOST));
                } else {
                    there.add(new Step(shown, cell, ItemStack.EMPTY, -1, 0, true, List.of()));
                }
            }
            if (way == Way.PUT) {
                attempts.addAll(puts(there));
                return attempts;
            }
            var taken = new ArrayList<ItemStack>();
            for (var place : there) {
                var attempt = attempt(place.shown(), place.cell(), taken);
                if (attempt.step() != null && way == Way.TAKEN) taken.add(place.shown().stack());
                attempts.add(attempt);
            }
            return attempts;
        }

        private Attempt attempt(Shown shown, Cell cell, List<ItemStack> taken) {
            var stack = shown.stack();
            boolean fills = definition.handler() == Handler.FORM && way == Way.REPLACED && !lock.whole();
            if (stack.isEmpty() && !fills) return new Attempt(Code.WRONG_TARGET);
            var against = against(player, stack);
            if (against != Code.OK) return new Attempt(against);
            var cost = TwohOverwriteView.cost();
            return switch (definition.handler()) {
                case CELL_TAKE -> {
                    var all = new ArrayList<>(taken);
                    all.add(stack);
                    yield Pockets.fits(player.getInventory(), all)
                            ? new Attempt(new Step(shown, cell, ItemStack.EMPTY, -1, movePrice(), true, List.of()))
                            : new Attempt(Code.NO_ROOM);
                }
                case ERASE -> new Attempt(new Step(shown, cell, ItemStack.EMPTY, -1, plus(
                        cost.eraseItemStack(TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER)).souls(), beingPrice), true, List.of()));
                case FORM -> way == Way.EDITED ? edited(shown, cell, TwohLooks.prepare(player, stack, definition, order, arena()))
                        : formed(shown, cell);
                default -> edited(shown, cell, TwohItemOverwrite.prepare(player, stack, definition, order, arena()));
            };
        }

        private @Nullable UUID arena() {
            return realm.binding().orElse(null);
        }

        private Attempt formed(Shown shown, Cell cell) {
            var result = order.result();
            var item = result == null ? null : result.item();
            if (item == null) return new Attempt(Code.WRONG_TARGET);
            var refusal = FormTable.refusal(FormTable.Source.CELL, FormTable.Into.ITEM, result.answers());
            if (refusal != Code.OK) return new Attempt(refusal);
            var unowned = TwohItemForms.creationRefusal(player, item, result.count());
            if (unowned != null) return new Attempt(TwohOverwriteChecks.itemFormRefusal(unowned));
            if (TwohItemForms.creationCount(player, item, result.count()) < result.count()) {
                return new Attempt(Code.CORPSE_PART_REQUIRED);
            }
            var next = item.getDefaultInstance().copyWithCount(result.count());
            if (ItemStack.matches(next, shown.stack())) return new Attempt(Code.ALREADY_EXISTS);
            if (!cell.takes(next)) return new Attempt(Code.NO_ROOM);
            if (end() != 0) TimedItems.mark(next, end());
            if (arena() != null) ArenaHold.make(next, arena());
            long price = ItemCreation.price(player, item, result.count(), TwohItemScarcity.value(player.server, item));
            return new Attempt(new Step(shown, cell, next, -1, plus(price, beingPrice), true, List.of()));
        }

        /** The game time in ticks at which a change of form ends by itself; 0 for one that lasts until its undo, and for all else. */
        private long end() {
            int seconds = definition.handler() == Handler.FORM ? TwohOverwritePlans.formSeconds(order) : 0;
            return seconds == 0 ? 0 : player.serverLevel().getGameTime() + 20L * seconds;
        }

        private Attempt edited(Shown shown, Cell cell, TwohItemOverwrite.Preparation prepared) {
            if (prepared.code() != Code.OK) return new Attempt(prepared.code(), null, prepared.refused());
            var next = prepared.plan() == null ? null : prepared.plan().replacement();
            if (next == null) return new Attempt(Code.TARGET_LOST);
            if (!cell.takes(next)) return new Attempt(Code.NO_ROOM);
            boolean harms = worse(shown.stack(), next);
            return new Attempt(new Step(shown, cell, next, -1, plus(prepared.cost(), harms ? beingPrice : 0), harms, prepared.parts()));
        }

        /** What he holds goes into one free cell, or all that is in his backpack into the free cells of the whole store. */
        private List<Attempt> puts(List<Step> places) {
            var bag = player.getInventory();
            var attempts = new ArrayList<Attempt>();
            var free = new ArrayList<Step>();
            for (var place : places) {
                if (place.shown().stack().isEmpty()) free.add(place);
            }
            if (free.isEmpty()) return places.isEmpty() ? List.of() : List.of(new Attempt(lock.whole() ? Code.NO_ROOM : Code.WRONG_TARGET));
            int first = lock.whole() ? Inventory.getSelectionSize() : bag.selected;
            int end = lock.whole() ? Inventory.INVENTORY_SIZE : bag.selected + 1;
            for (int slot = first; slot < end; slot++) {
                var stack = bag.getItem(slot);
                var against = stack.isEmpty() ? Code.WRONG_TARGET : against(player, stack);
                if (against != Code.OK) {
                    attempts.add(new Attempt(against));
                    continue;
                }
                Step put = null;
                for (var place : free) {
                    var next = stack.copyWithCount(Math.min(stack.getCount(), place.cell().limit(stack)));
                    if (next.isEmpty() || !place.cell().takes(next)) continue;
                    put = new Step(place.shown(), place.cell(), next, slot, movePrice(), true, List.of());
                    free.remove(place);
                    break;
                }
                attempts.add(put == null ? new Attempt(Code.NO_ROOM) : new Attempt(put));
            }
            return attempts;
        }

        /** Out of a chest or into it for its own price, off a being or onto it for that of the being. */
        private long movePrice() {
            return beingPrice > 0 ? beingPrice : TwohOverwriteView.cost().price(definition.baseCost(), 1, 1, 1, false, 1,
                    TwohOverwriteView.blockMultiplier()).souls();
        }

        /** Writes cell by cell. One whose holder refuses it stays as it is and costs nothing. Returns what is paid. */
        private long write(List<Step> steps) {
            var bag = player.getInventory();
            var changes = new ArrayList<Change>();
            long paid = 0;
            for (var step : steps) {
                var was = step.shown().stack().copy();
                var next = step.next();
                var source = step.from() < 0 ? ItemStack.EMPTY : bag.getItem(step.from());
                if (!step.shown().is(step.cell()) || !CellLedger.keeps(player.server, was) || !CellLedger.keeps(player.server, next)
                        || way == Way.TAKEN && !Pockets.fits(bag, List.of(was))
                        || way == Way.PUT && (!ItemStack.isSameItemSameComponents(source, next) || source.getCount() < next.getCount())) continue;
                if (way == Way.TAKEN) step.cell().ref().holder().ifLeft(place -> {
                    var level = player.serverLevel();
                    ItemEvents.replayingBlockUse(player, level, place.pos(), level.getBlockState(place.pos()));
                });
                if (!step.cell().write(next)) continue;
                if (way == Way.TAKEN) Pockets.give(bag, was);
                if (way == Way.PUT) bag.removeItem(step.from(), next.getCount());
                if (way == Way.PUT && holder.entity() instanceof Mob mob) keepFor(mob, step.cell().ref());
                changes.add(new Change(step.cell().ref(), was, next, way == Way.EDITED ? added(was, next) : Set.of()));
                paid = plus(paid, step.cost());
            }
            if (changes.isEmpty()) return -1;
            // What he has written on his own things stands on the things themselves.
            if (way != Way.EDITED || holder.body() != player) remember(changes);
            if (holder.entity() != null) {
                keep(holder.entity());
                if (way == Way.TAKEN || way == Way.PUT) keep(player);
            }
            return realm.of(paid);
        }

        private Set<UUID> added(ItemStack was, ItemStack next) {
            var writes = new HashSet<>(OwnItems.writes(next, player));
            writes.removeAll(OwnItems.writes(was, player));
            return writes;
        }

        private void remember(List<Change> changes) {
            var place = changes.getFirst().cell().holder().left().orElseGet(() ->
                    GlobalPos.of(holder.entity().level().dimension(), holder.entity().blockPosition()));
            var name = TwohOverwriteView.descriptor(player, TwohOverwriteRuntime.state(player), lock.holder()).name();
            CellLedger.add(player, definition.id(), way, place, name, end(), realm.binding(), changes);
            // The one just added is the last.
            var write = CellLedger.all(player.server).getLast().id();
            for (var change : changes) CellHolders.note(player.server, write, change.cell());
        }

        /** No rewind takes back what an overwrite did to a body. */
        private static void keep(Entity body) {
            TwohRewindJournal.recordEntity((ServerLevel) body.level(), body.getUUID(),
                    TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES));
        }

        /** What he put on it is his: it drops when the creature dies, and the creature does not vanish with it. */
        private static void keepFor(Mob mob, CellRef cell) {
            if (cell.part() == CellRef.Part.STORE) return;
            // Curios drops what lies in its slots by itself.
            if (cell.part() == CellRef.Part.WORN) mob.setGuaranteedDrop(EquipmentSlot.values()[cell.slot()]);
            mob.setPersistenceRequired();
        }
    }

    private static long plus(long cost, long more) {
        return cost + Math.min(Long.MAX_VALUE - cost, more);
    }

    /** Whether the one who wears or carries it is worse off with the second. */
    private static boolean worse(ItemStack before, ItemStack after) {
        return after.getMaxDamage() < before.getMaxDamage()
                || before.has(DataComponents.UNBREAKABLE) && !after.has(DataComponents.UNBREAKABLE)
                || NeverConsumed.isPresent(before) && !NeverConsumed.isPresent(after)
                || worseEnchanted(before, after) || worseEffects(aura(before), aura(after)) || worseEffects(meal(before), meal(after));
    }

    private static boolean worseEnchanted(ItemStack before, ItemStack after) {
        var had = before.getOrDefault(OwnItems.storage(before), ItemEnchantments.EMPTY);
        var has = after.getOrDefault(OwnItems.storage(after), ItemEnchantments.EMPTY);
        var all = new HashSet<>(had.keySet());
        all.addAll(has.keySet());
        return all.stream().anyMatch(enchantment -> {
            int change = has.getLevel(enchantment) - had.getLevel(enchantment);
            return enchantment.is(EnchantmentTags.CURSE) ? change > 0 : change < 0;
        });
    }

    private static List<Effect> aura(ItemStack stack) {
        var aura = stack.get(ItemGrantComponents.AURA.get());
        return aura == null ? List.of() : aura.effects();
    }

    private static List<Effect> meal(ItemStack stack) {
        var meal = stack.get(ItemGrantComponents.MEAL.get());
        return meal == null ? List.of() : meal.effects();
    }

    private static boolean worseEffects(List<Effect> before, List<Effect> after) {
        var changes = new HashMap<ResourceLocation, Integer>();
        after.forEach(effect -> changes.merge(effect.effect(), effect.level(), Integer::sum));
        before.forEach(effect -> changes.merge(effect.effect(), -effect.level(), Integer::sum));
        return changes.entrySet().stream().anyMatch(change -> BuiltInRegistries.MOB_EFFECT.getOptional(change.getKey())
                .filter(effect -> effect.getCategory() == MobEffectCategory.HARMFUL).isPresent()
                ? change.getValue() > 0 : change.getValue() < 0);
    }
}
