package rotp.addons.twoh.client.overwrite.page;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.AttrText;
import rotp.addons.twoh.client.overwrite.AttrUi;
import rotp.addons.twoh.client.overwrite.BodySize;
import rotp.addons.twoh.client.overwrite.IndividualTime;
import rotp.addons.twoh.client.overwrite.IndividualTimeStates;
import rotp.addons.twoh.client.overwrite.OwCodes.CrosshairKind;
import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwItems;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwModel.CrosshairRow;
import rotp.addons.twoh.client.overwrite.OwModel.EffectView;
import rotp.addons.twoh.client.overwrite.OwModel.MarkRow;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwModel.Page;
import rotp.addons.twoh.client.overwrite.OwModel.Truth;
import rotp.addons.twoh.client.overwrite.RealmAnswer;
import rotp.addons.twoh.client.overwrite.WriteReceipts;
import rotp.addons.twoh.client.overwrite.line.LineClass;
import rotp.addons.twoh.client.overwrite.line.LinePlace;
import rotp.addons.twoh.client.overwrite.line.LineWords;
import rotp.addons.twoh.client.overwrite.line.TruthLine;
import rotp.addons.twoh.client.overwrite.page.LineDraft.Become.Tab;
import rotp.addons.twoh.client.overwrite.page.PageOps.Target;
import rotp.addons.twoh.client.overwrite.page.WrittenStates.Entry;
import rotp.addons.twoh.client.overwrite.placed.DrawnCells;
import rotp.addons.twoh.client.overwrite.timeflow.TimeFlowText;
import rotp.addons.twoh.net.OverwriteWire.Somebody;
import rotp.addons.twoh.overwrite.ItemLook;
import rotp.addons.twoh.overwrite.Looks;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.FormTable;
import rotp.addons.twoh.overwrite.conversion.body.WalkingForm;
import rotp.addons.twoh.overwrite.conversion.body.WalkingForms;
import rotp.addons.twoh.overwrite.past.PastWords;
import rotp.core.api.entity.PlayerForms;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Fallable;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What there is to tell of a target, each fact by its shortest name, and what each can become: which of the operations that
 * the target can take belong to it, and which of his records. Told is only what is special to this one and cannot be seen;
 * the rest has no words and is here for its ways. All of it is read from what this client knows, so that it is there at once;
 * the server is asked only whether there is a fact that it alone can know. An operation that has no fact here, and one that
 * has to be told a name, is for the book alone. Draws nothing. Client thread.
 */
final class PageFacts {
    /** What other parts of the module know of a target; their facts follow those here, and what it was after what it is. */
    static final List<FactPart> PARTS = List.of(new BlockStateFacts(), new CellFacts(), new PastFacts(false));
    /** For a fact that has nothing to say. */
    static final Component NOTHING = CommonComponents.EMPTY;
    /** How a name stands with what is true of it, and with how much of it there is. */
    static final String SET = "gui.rotp_twoh.individual_time.state", COUNTED = "gui.rotp_twoh.page.ledger.count";

    /**
     * A way of a fact; {@code draft} sets it up. One that {@code keeps} stays as he sets it while he is on the fact.
     * {@code op}: what is written on the target itself, which the server may still refuse there; null for any other way.
     * {@code place}: as {@link rotp.addons.twoh.client.overwrite.line.LineWay} has it.
     */
    record Way(String id, boolean keeps, @Nullable OpDef op, @Nullable LinePlace place, Supplier<LineDraft> draft) {}

    /** As {@link TruthLine} has them. */
    record Fact(String id, Component says, boolean usual, @Nullable Component before, List<Way> ways) {}

    private static final String FORM = "form", SIZE = "scale", SPEED = "movement_speed", RELATION = "relation",
            SERVES = "will_ally", SUPPRESSED = "corpse_passive_suppression", UNDO = "undo/";
    private static final List<String> EFFECTS = List.of("effect_beneficial", "effect_hostile");
    private static final List<String> WILLS = List.of("will_pacify", "will_stop", "will_enrage", SERVES);
    private static final List<String> CORPSE = List.of("corpse_erosion_handover", "corpse_force_unslot", SUPPRESSED);
    /** The most effects that are told of one target, unless he wrote more. */
    private static final int NAMED_EFFECTS = 3;
    /** What moves faster than this is on its way somewhere (blocks per tick, squared). */
    private static final double MOVING = 0.01;

    private final PageSession session;
    private final OpList ops;
    private final WrittenStates written;
    /** What he wrote on himself, looked at from another target. */
    private final WrittenStates himself;
    private final PageAnswers answers;
    /** All there is to tell comes from this part; null while everything is told. */
    @Nullable
    private final FactPart only;
    /** Whether what he writes here ends with his Dark Dimension: one answer for all of it. */
    private final RealmAnswer realm = new RealmAnswer();
    /** What was written last by an operation, by its catalogue index: a draft that starts again still knows its last press. */
    private final Map<Integer, WrittenChoice> wrote = new HashMap<>();
    /** The change of form that the drafts of its groups go by; null while there was no need for one. */
    @Nullable
    private PageDraft form;
    @Nullable
    private FormDraft results;

    PageFacts(PageSession session, OpList ops, PageAnswers answers, @Nullable FactPart only) {
        this.session = session;
        this.ops = ops;
        this.answers = answers;
        this.only = only;
        written = new WrittenStates(session, answers);
        himself = new WrittenStates(session, answers);
    }

    /** The target is another one, or became another: what can come of it is gathered anew. */
    void forget() {
        form = null;
        results = null;
    }

    /** The facts in their order, {@link TruthLine#EXISTENCE} the first. */
    List<Fact> of(Target target) {
        return new Look(target).facts();
    }

    static MutableComponent text(String key, Object... with) {
        return Component.translatable("gui.rotp_twoh.lines." + key, with);
    }

    /** A name with what is true of it now. */
    static Component set(Component name, Component word) {
        return Component.translatable(SET, name, LineWords.word(word));
    }

    /** The path of one of the module's own operations; "" for any other mod's. */
    private static String path(@Nullable OpDef op) {
        return op != null && TheWorldOverHeavenAddon.MOD_ID.equals(op.id().getNamespace()) ? op.id().getPath() : "";
    }

    /** What an option of an operation is called; empty for one it does not have. */
    static Component option(OpDef op, String id) {
        return op.options().stream().filter(option -> option.id().equals(id)).findFirst().map(OwModel.Option::name).orElse(NOTHING);
    }

    // ---------------------------------------------------------------------------------------------- one target
    /** One target at one look. */
    final class Look {
        private final Target target;
        private final Page page = session.page();
        @Nullable
        private final Entity body;
        /** His records that no fact has told yet, the newest last. */
        private final List<Entry> records;
        private final List<Entry> inCells;
        /** His records on himself; null until a fact asks for one. */
        @Nullable
        private List<Entry> onHimself;
        private final List<Fact> facts = new ArrayList<>();
        private boolean canBeOpened;

        private Look(Target target) {
            this.target = target;
            body = session.body(target.kind(), target.row());
            Map<Boolean, List<Entry>> all = written.on(target.kind(), target.row()).stream()
                    .collect(Collectors.partitioningBy(entry -> entry.record().thing() == null));
            records = new ArrayList<>(all.get(true));
            inCells = all.get(false);
        }

        /** His records on what lies in the cells of this target; no other fact has them. */
        List<Entry> inCells() {
            return inCells;
        }

        PageSession session() {
            return session;
        }

        OpList ops() {
            return ops;
        }

        Target target() {
            return target;
        }

        /** Where a block or a fluid is; null for anything else. */
        @Nullable
        BlockPos pos() {
            CrosshairRow cross = target.kind() == TargetKind.CROSSHAIR ? page.crosshair() : null;
            return cross == null || cross.kind() == CrosshairKind.ENTITY ? null : cross.pos();
        }

        /** One of the module's own operations by its path, when the target can take it as far as this client knows; else null. */
        @Nullable
        OpDef listed(String path) {
            OpDef op = any(path);
            return op != null && ops.takes(op, target.kind(), target.row()) ? op : null;
        }

        /** The same whether it is listed here or not; null when this server has no such operation. */
        @Nullable
        OpDef any(String path) {
            return session.operations().stream().filter(op -> path(op).equals(path)).findFirst().orElse(null);
        }

        /** Whether the server has said that the operation can be written here, or that a part of the Saint's Corpse opens it. */
        private boolean offered(@Nullable OpDef op) {
            StateCode said = op == null ? null : ops.word(op, target.kind(), target.row());
            return said != null && PageOps.offered(said);
        }

        /** An operation's order on this target, set as the page opens it. */
        PageDraft draft(OpDef op) {
            return new PageDraft(session, ops, wrote.computeIfAbsent(op.index(), any -> new WrittenChoice(session::receiptsAfter)),
                    realm(), op, target.kind(), target.row());
        }

        /** In a list of one part of the facts each write has an answer of its own. */
        RealmAnswer realm() {
            return only == null ? realm : new RealmAnswer();
        }

        /** A fact in the making. {@code id} stays the same as long as the fact does; {@code natural} is what is true of it by nature. */
        Telling fact(String id, Component natural) {
            return new Telling(this, id, natural);
        }

        /** His records by one operation that no fact has told yet, each to be told by itself. */
        void each(String path, Consumer<Entry> tell) {
            for (Entry entry : List.copyOf(records)) {
                if (path(entry.op()).equals(path)) {
                    records.remove(entry);
                    tell.accept(entry);
                }
            }
        }

        private List<Fact> facts() {
            if (only != null) {
                only.tell(this);
                return facts;
            }
            Optional<MarkRow> mark = target.kind() == TargetKind.MARK ? page.mark(target.row()) : Optional.empty();
            if (!PageOps.exists(page, target.kind(), target.row()) || mark.filter(MarkRow::erased).isPresent()) {
                gone(mark.isPresent());
                return facts;
            }
            existence();
            if (mark.isPresent()) {
                living(mark.get().truth());
            }
            else if (target.kind() == TargetKind.SELF) {
                living(page.self());
            }
            else if (target.kind() == TargetKind.CROSSHAIR && page.crosshair().kind() == CrosshairKind.BLOCK) {
                block(pos());
            }
            else if (target.kind() == TargetKind.CROSSHAIR && page.crosshair().kind() == CrosshairKind.ENTITY) {
                thing();
            }
            PARTS.forEach(part -> part.tell(this));
            records.forEach(entry -> fact("record", NOTHING).back(entry, entry.record().label()).tell());
            return facts;
        }

        /** Whether it is a block that can be opened or holds things, so that he can seal it, or has. For what follows the facts here. */
        boolean canBeOpened() {
            return canBeOpened;
        }

        /** Whether he has written that here and no fact has told it yet. */
        boolean recorded(String path) {
            return records.stream().anyMatch(entry -> path(entry.op()).equals(path));
        }

        /** What nothing shows but its name, told while a record of his holds it, and the operation of that name. */
        private void property(LineClass kind, String path) {
            OpDef op = any(path);
            if (op != null) {
                property(kind, path, op.name());
            }
        }

        private void property(LineClass kind, String path, Component name) {
            fact(path, NOTHING).records(entry -> name, path).way(kind, path).tell();
        }

        // ------------------------------------------------------------------------------------------ what it is
        private void gone(boolean erased) {
            Component name = PageOps.name(page, target.kind(), target.row());
            OpDef erase = any("erase");
            WriteReceipts.Line his = erase == null ? null : answers.to(target.kind(), target.row(), erase);
            boolean by = erase != null && (erased || his != null && his.result().succeeded());
            Telling it = fact(TruthLine.EXISTENCE, by ? erase.name() : PageOps.gone(target.kind()));
            it.before = by ? name : null;
            it.whole().tell();
        }

        private void existence() {
            Component name = PageOps.name(page, target.kind(), target.row());
            Component made = made();
            Component natural = made != null ? made : name != null ? name : PageOps.gone(target.kind());
            Component look = look();
            // under a look it is still what it is, and what it was before he changed that itself is no matter then
            Component was = look != null ? natural : made != null ? name
                    : records.stream().filter(entry -> path(entry.op()).equals(FORM)).map(entry -> entry.record().former())
                            .filter(Objects::nonNull).reduce((older, newer) -> newer).orElse(null);
            Component says = look != null ? look : natural;
            Telling it = fact(TruthLine.EXISTENCE, says).was(was);
            OpDef op = any(FORM);
            it.place = op == null ? null : place(LineClass.FORM, op);
            it.records(entry -> says, FORM).whole();
            if (look != null || made != null) {
                it.rewritten();
            }
            becomes(it);
            it.way(LineClass.FORM, "erase").way(LineClass.LIFE, "revive").tell();
        }

        /** What an overwrite has made of a body that goes on under its own name: a being that walks as a block, a player. */
        @Nullable
        private Component made() {
            WalkingForm walks = body == null ? null : WalkingForms.of(body);
            return walks != null ? walks.block().getBlock().getName() : !(body instanceof Player player) ? null
                    : PlayerForms.form(player).filter(form -> form.source().equals(ConversionMorphs.SOURCE))
                            .map(form -> form.entityType().getDescription()).orElse(null);
        }

        /** What it is only seen as; null while it is seen as what it is. */
        @Nullable
        private Component look() {
            BlockPos pos = pos();
            if (pos != null) {
                Level level = session.level();
                if (level == null || page.crosshair().kind() != CrosshairKind.BLOCK) {
                    return null;
                }
                BlockState there = level.getBlockState(pos);
                Block seen = DrawnCells.shown(level, pos, there).getBlock();
                return there.is(seen) ? null : seen.getName();
            }
            OwItems.Held kept = PageOps.stack(page, target.kind(), target.row());
            ItemStack stack = body instanceof ItemEntity dropped ? dropped.getItem() : kept != null ? kept.picture() : ItemStack.EMPTY;
            if (!stack.isEmpty()) {
                return ItemLook.shown(stack, session.gameTime()).map(Item::getDescription).orElse(null);
            }
            ConversionResult seen = body == null ? null : Looks.of(body);
            return seen == null ? null : seen.name();
        }

        /** Every group of what can come of it: first what it is itself, another of its kind. */
        private void becomes(Telling it) {
            OpDef op = listed(FORM);
            FormTable.Source source = op == null ? null : PageOps.source(page, target.kind(), target.row());
            if (source == null) {
                return;
            }
            List<Tab> tabs = switch (source) {
                case BLOCK, FLUID, EMPTY -> List.of(Tab.BLOCK, Tab.ITEM, Tab.CREATURE, Tab.OBJECT);
                case OBJECT, ITEM, HELD, CELL -> List.of(Tab.ITEM, Tab.BLOCK, Tab.OBJECT, Tab.CREATURE);
                case LIVING, PLAYER, SELF -> List.of(Tab.CREATURE, Tab.BLOCK, Tab.ITEM, Tab.OBJECT, Tab.PORTAL);
            };
            LinePlace place = place(LineClass.FORM, op);
            tabs.stream().filter(tab -> tab.open(source)).forEach(tab -> it.way(place, FORM, FORM + "/" + tab.id(), any -> {
                if (form == null) {
                    form = draft(op);
                    results = new FormDraft(session, form);
                }
                return new LineDraft.Become(ops, form, new FormDraft(results), tab);
            }));
        }

        // ------------------------------------------------------------------------------------------ a being
        private void living(Truth truth) {
            // what he wrote on its will says by itself that it is his
            boolean serves = recorded(SERVES);
            WILLS.forEach(path -> property(LineClass.WILL, path));
            each("will_forbid", entry -> fact("ban", NOTHING).back(entry, text("forbidden", option(entry))).tell());
            build();
            growth();
            time();
            property(LineClass.POSITION, "pos_anchor");
            property(LineClass.POSITION, "pos_pull");
            life();
            extra();
            property(LineClass.LIFE, "undying", Component.translatable("overwrite.rotp_twoh.op.rotp_twoh.undying.short"));
            property(LineClass.LIFE, "infuse");
            fire();
            bond(truth, serves);
            effects(truth);
            foe(truth);
            if (truth.stand() != null) {
                fact("stand", truth.stand()).way(LineClass.STAND, "recall_stand").tell();
            }
            corpse();
        }

        private void life() {
            double has = Health.now(session, target);
            if (!Double.isNaN(has)) {
                fact("life", Health.label(has)).usual(has >= Health.full(session, target))
                        .way(LineClass.LIFE, "set_health", op -> new Health(session, ops, draft(op), target))
                        .way(LineClass.LIFE, "restore_full").tell();
            }
        }

        private void extra() {
            double has = Extra.now(session, target);
            fact("extra", has > 0 ? Extra.label(has) : NOTHING)
                    .way(LineClass.LIFE, "set_absorption", op -> new Extra(session, ops, draft(op), target)).tell();
        }

        private void fire() {
            OpDef op = body != null && body.isOnFire() ? listed("set_fire") : null;
            if (op != null) {
                Component out = text("extinguish");
                fact("fire", NOTHING).way(new LinePlace(LineClass.STATUS, "set_fire", out), "set_fire", "set_fire", any -> {
                    PageDraft draft = draft(op);
                    draft.amount(0);
                    return new LineDraft.Plain(ops, draft, out);
                }).tell();
            }
        }

        /** Whose it is. What it was before he wrote that the client does not know. */
        private void bond(Truth truth, boolean serves) {
            if (truth.relations() == null) {
                return;
            }
            Somebody master = truth.relations().master();
            boolean his = RelationDraft.isHim(session, master);
            Component says = master == null ? NOTHING : his ? text("yours") : who("owner", RelationDraft.called(session, master));
            Telling bond = fact("bond", says).usual(his && serves).was(null).records(entry -> relates(entry, "owner."),
                    entry -> master == null ? who("owner", text("nobody")) : says);
            if (!his) {
                relation(bond, "yours", RelationDraft::yours);
            }
            relation(bond, "belongs", RelationDraft::belongsTo);
            if (master != null) {
                relation(bond, "nobody", RelationDraft::belongsToNobody);
            }
            bond.tell();
        }

        /** Whom it is after, unless that is all its kind ever does. */
        private void foe(Truth truth) {
            if (truth.relations() == null || !truth.relations().canFight()) {
                return;
            }
            Somebody foe = truth.relations().foe();
            boolean always = body instanceof Enemy && !(body instanceof NeutralMob);
            Component says = foe == null ? NOTHING : who("hostile", RelationDraft.called(session, foe));
            Telling it = fact("foe", says).usual(always && RelationDraft.isHim(session, foe)).was(null).records(
                    entry -> relates(entry, "grudge."), entry -> foe == null ? who("hostile", text("nobody")) : says);
            relation(it, "turns", RelationDraft::turnsOn);
            if (foe != null) {
                relation(it, "forgets", RelationDraft::forgets);
            }
            it.tell();
        }

        private static Component who(String key, Component somebody) {
            return text(key, LineWords.word(somebody));
        }

        /** One of the ways that stand in one row: whom it belongs to and whom it hates. */
        private void relation(Telling it, String way, RelationDraft.Setup setup) {
            OpDef op = listed(RELATION);
            if (op != null) {
                it.way(place(LineClass.RELATIONS, op), RELATION, RELATION + "/" + way,
                        any -> setup.on(session, op, target, realm()));
            }
        }

        private static boolean relates(Entry entry, String to) {
            return path(entry.op()).equals(RELATION) && entry.record().option().startsWith(to);
        }

        private void effects(Truth truth) {
            List<EffectView> others = new ArrayList<>(truth.effects());
            int before = facts.size();
            EFFECTS.forEach(path -> each(path, entry -> {
                EffectView now = others.stream().filter(effect -> effect.effect().toString().equals(entry.record().option()))
                        .findFirst().orElse(null);
                others.remove(now);
                Component name = now == null ? option(entry) : called(now);
                fact("effect", NOTHING).back(entry, entry.record().expiresAt() > 0 ? name : text("lasting", name)).tell();
            }));
            others.stream().limit(Math.max(0, NAMED_EFFECTS - (facts.size() - before)))
                    .forEach(effect -> fact("effect/" + effect.effect(), called(effect)).tell());
            if (!truth.effects().isEmpty()) {
                fact("effects", NOTHING).way(LineClass.STATUS, "cleanse").way(LineClass.STATUS, "purge").tell();
            }
        }

        /** As the game names it with its grade; empty for one that this client does not know. */
        private static Component called(EffectView effect) {
            MobEffect kind = BuiltInRegistries.MOB_EFFECT.get(effect.effect());
            return kind == null ? NOTHING : PastWords.effect(kind, effect.amplifier());
        }

        private void growth() {
            OpDef op = listed(AttrUi.GROWTH);
            if (op != null && body instanceof LivingEntity alive) {
                String now = alive.isBaby() ? "baby" : "adult";
                List<String> other = op.options().stream().map(OwModel.Option::id).filter(id -> !id.equals(now)).toList();
                if (!other.isEmpty()) {
                    fact("growth", PageFacts.option(op, now)).usual(true).way(LineClass.BODY, AttrUi.GROWTH,
                            any -> new LineDraft.Options(ops, draft(op), other, other.getFirst())).tell();
                }
            }
        }

        /** Only the server knows whether it holds a part of the Saint's Corpse at all: until then nothing is told of it. */
        private void corpse() {
            boolean holds = CORPSE.stream().anyMatch(path -> offered(listed(path)));
            if (holds) {
                fact("corpse", Component.translatable("overwrite.rotp_twoh.group.corpse")).tell();
            }
            if (holds || recorded(SUPPRESSED)) {
                CORPSE.forEach(path -> property(LineClass.CORPSE, path));
            }
        }

        private void time() {
            IndividualTimeStates.State now = session.timeOf(target.kind(), target.row());
            String path = IndividualTime.ID.getPath();
            Telling it = fact("time", Rate.label(now == null ? 1 : now.rate())).usual(true).was(Rate.label(1));
            if (now != null) {
                it.rewritten();
            }
            it.records(entry -> Rate.label(entry.record().amount()), path)
                    .way(LineClass.TIME, path, op -> new Rate(session, ops, draft(op), target)).tell();
        }

        /** What he wrote on its build, one attribute at a time. */
        private void build() {
            for (Entry entry : List.copyOf(records)) {
                OpDef op = entry.op();
                String path = path(op);
                boolean own = path.startsWith("attr/");
                if (!own && (op == null || !AttrUi.family(op))) {
                    continue;
                }
                records.remove(entry);
                double amount = entry.record().amount();
                String key = own ? path : entry.record().option();
                ResourceLocation id = own || !AttrUi.attribute(op) ? null : ResourceLocation.tryParse(key);
                Component name = id != null ? AttrText.name(id) : op.name();
                Telling it = fact("body", NOTHING);
                if (op.magnitude() == null || AttrUi.toggle(op) || AttrUi.slots(op)) {
                    it.back(entry, name);
                }
                else if (op.magnitude().unit().equals("percent") || op.magnitude().unit().equals(BodySize.UNIT)) {
                    it.was(times(key, name, 0)).back(entry, times(key, name, amount));
                }
                else if (id != null) {
                    double born = born(id);
                    it.was(Double.isNaN(born) ? null : set(name, AttrText.value(id, born)))
                            .back(entry, set(name, AttrText.value(id, amount)));
                }
                else {
                    it.back(entry, set(name, Component.literal((amount > 0 ? "+" : "") + MagnitudeText.whole(amount))));
                }
                it.tell();
            }
        }

        private static Component times(String key, Component name, double percent) {
            Component factor = LineWords.word(Component.literal(BodySize.text(percent).substring(1)));
            return key.endsWith(SIZE) ? text("size", factor) : key.endsWith(SPEED) ? text("speed", factor)
                    : Component.translatable(COUNTED, name, factor);
        }

        /** What its kind is born with of an attribute; NaN when nobody can say it. */
        private double born(ResourceLocation id) {
            Holder<Attribute> attribute = BuiltInRegistries.ATTRIBUTE.getHolder(id).orElse(null);
            AttributeSupplier natural = body instanceof LivingEntity ? supplier(body) : null;
            return attribute != null && natural != null && natural.hasAttribute(attribute) ? natural.getBaseValue(attribute)
                    : Double.NaN;
        }

        // ------------------------------------------------------------------------------------------ a block, a thing
        private void block(@Nullable BlockPos pos) {
            Level level = session.level();
            if (level == null || pos == null) {
                return;
            }
            BlockState state = level.getBlockState(pos);
            canBeOpened = opens(level.getBlockEntity(pos) instanceof MenuProvider) || recorded("block_lock");
            property("block_lock", canBeOpened);
            property("block_harden", state.getDestroySpeed(level, pos) >= 0);
            property("block_fireproof", state.isFlammable(level, pos, Direction.UP));
            property("block_no_fall", state.getBlock() instanceof Fallable);
            property("block_stasis", state.isRandomlyTicking());
        }

        /** What only some blocks can be kept from; {@code can}: this one by nature. */
        private void property(String path, boolean can) {
            if (can || recorded(path)) {
                property(LineClass.TRAITS, path);
            }
        }

        /** {@code window}: it has a window of its own, as this client sees it; of any other block the server knows whether it opens. */
        private boolean opens(boolean window) {
            OpDef seal = listed("block_lock");
            StateCode said = seal == null ? null : ops.word(seal, target.kind(), target.row());
            return said != null && (PageOps.offered(said) || said == StateCode.PART_OF_WHOLE)
                    || window && said != StateCode.WRONG_TARGET && said != StateCode.ALREADY_SO;
        }

        private void thing() {
            if (body instanceof ItemEntity dropped) {
                ItemStack stack = dropped.getItem();
                if (stack.isDamageableItem()) {
                    wear(stack.isDamaged() ? text("worn") : NOTHING);
                }
                curse(EnchantmentHelper.getEnchantmentsForCrafting(stack).keySet().stream(), text("cursed"));
            }
            if (body != null && body.getDeltaMovement().lengthSqr() > MOVING || recorded("proj_stasis")) {
                property(LineClass.POSITION, "proj_stasis");
                property(LineClass.POSITION, "proj_redirect");
            }
            time();
        }

        /** How far use has worn a thing: {@code says} is what is told of that. */
        void wear(Component says) {
            fact("wear", says).way(LineClass.TRAITS, "item_repair").way(LineClass.TRAITS, "item_unbreakable").tell();
        }

        /** A thing with these enchantments is cursed when one of them is a curse; {@code says} is what is told then. */
        void curse(Stream<? extends Holder<Enchantment>> enchantments, Component says) {
            if (enchantments.anyMatch(each -> each.is(EnchantmentTags.CURSE))) {
                fact("curse", says).way(LineClass.TRAITS, "item_uncurse").tell();
            }
        }

        private static Component option(Entry entry) {
            Component name = PageFacts.option(entry.op(), entry.record().option());
            return name == NOTHING ? entry.record().label() : name;
        }
    }

    /** The row of an operation by itself. */
    static LinePlace place(LineClass kind, OpDef op) {
        return new LinePlace(kind, op.id().getPath(), op.name());
    }

    @Nullable
    @SuppressWarnings("unchecked")
    private static AttributeSupplier supplier(Entity body) {
        return !DefaultAttributes.hasSupplier(body.getType()) ? null : DefaultAttributes.getSupplier(
                (EntityType<? extends LivingEntity>) body.getType());
    }

    // ---------------------------------------------------------------------------------------------- one fact
    /** A fact in the making: what is true of it by nature, until his newest record says something else. {@link #tell} adds it. */
    final class Telling {
        private final Look look;
        private final String id;
        private Component says;
        /** Its nature as it is struck out once it is rewritten; null when nobody knows it, or it had no words. */
        @Nullable
        private Component was;
        @Nullable
        private Component before;
        private boolean usual;
        private boolean untold;
        private boolean rewritten;
        /** Where its way back stands in the list; null where that is only at the fact itself. */
        @Nullable
        private LinePlace place;
        /** What tells it from the other facts of its kind, for one that is there only by a record. */
        private String which = "";
        private final List<Way> ways = new ArrayList<>();

        private Telling(Look look, String id, Component natural) {
            this.look = look;
            this.id = id;
            says = natural;
            was = natural == NOTHING ? null : natural;
        }

        /** Whether it is so by nature: then it is told only while he has rewritten it. */
        Telling usual(boolean ordinary) {
            usual = ordinary;
            return this;
        }

        /** It is over, or lies inside: also what he rewrote of it is told only in the list, where it has this place. */
        Telling untold(LinePlace in) {
            untold = true;
            place = in;
            return this;
        }

        /** Its nature, for the time it is rewritten; null when nobody knows what it was. */
        Telling was(@Nullable Component nature) {
            was = nature;
            return this;
        }

        /** Takes his records by these operations in, each with what it says: the newest is what is true now. */
        Telling records(Function<Entry, Component> label, String... paths) {
            return records(each -> Arrays.asList(paths).contains(path(each.op())), label);
        }

        /** The same for those of them that {@code which} takes. */
        Telling records(Predicate<Entry> which, Function<Entry, Component> label) {
            for (Iterator<Entry> it = look.records.iterator(); it.hasNext(); ) {
                Entry each = it.next();
                if (which.test(each)) {
                    it.remove();
                    take(each, label.apply(each), written, look.target);
                }
            }
            return this;
        }

        /** It says something else than it did, whoever made it so. */
        Telling rewritten() {
            before = was;
            rewritten = true;
            return this;
        }

        /** Takes in a record that stands on himself, for what is told of this target as well. */
        Telling ownRecord(int index) {
            Target self = new Target(TargetKind.SELF, -1);
            if (look.onHimself == null) {
                look.onHimself = himself.on(self.kind(), self.row());
            }
            look.onHimself.stream().filter(each -> each.record().recordIndex() == index).findFirst()
                    .ifPresent(each -> take(each, says, himself, self));
            return this;
        }

        /** A fact that is there only by this record of his. */
        Telling back(Entry only, Component label) {
            String option = only.record().option();
            which = "/" + (option.isEmpty() || untold || id.equals("record") ? only.record().recordIndex() : option);
            take(only, label, written, look.target);
            return this;
        }

        /** The older ones come to light again, one after the other, as the newest is taken back. */
        private void take(Entry each, Component label, WrittenStates among, Target on) {
            says = label;
            rewritten();
            ways.removeIf(way -> way.id().startsWith(UNDO));
            ways.addFirst(new Way(UNDO + each.record().recordIndex(), false, null, place,
                    () -> new LineDraft.Back(session, among, on, each)));
        }

        /** The one write that gives back what is not there as itself. */
        private Telling whole() {
            return way(place, "restore_truth", "restore_truth", op -> new LineDraft.Whole(ops, look.draft(op)));
        }

        /** An operation that is written as it stands, in a row of its own. */
        Telling way(LineClass kind, String path) {
            return way(kind, path, op -> new LineDraft.Plain(ops, look.draft(op), op.name()));
        }

        /** An operation that {@code set} sets up. Like every way of an operation it is there while the target can take that. */
        Telling way(LineClass kind, String path, Function<OpDef, LineDraft> set) {
            OpDef op = look.any(path);
            return op == null ? this : way(place(kind, op), path, path, set);
        }

        /** The same for one of several ways of an operation, with an id of its own, at this place in the list. */
        Telling way(@Nullable LinePlace at, String path, String way, Function<OpDef, LineDraft> set) {
            OpDef op = look.listed(path);
            if (op != null) {
                ways.add(new Way(way, true, op, at, () -> set.apply(op)));
            }
            return this;
        }

        /** A way that is written on another target, a cell of this one: what this one can take says nothing of it. */
        Telling elsewhere(@Nullable LinePlace at, String way, Supplier<LineDraft> set) {
            ways.add(new Way(way, true, null, at, set));
            return this;
        }

        /** Adds it to the facts, if there is anything to it. */
        void tell() {
            if (!ways.isEmpty() || !says.getString().isEmpty()) {
                look.facts.add(new Fact(id + which, says, untold || usual && !rewritten, before, ways));
            }
        }
    }

    // ---------------------------------------------------------------------------------------------- the amounts
    /** What the server sent of a being last; {@link Truth#NONE} for anything else. */
    private static Truth truth(PageSession session, Target target) {
        return target.kind() == TargetKind.SELF ? session.page().self()
                : target.kind() != TargetKind.MARK ? Truth.NONE
                : session.page().mark(target.row()).map(MarkRow::truth).orElse(Truth.NONE);
    }

    /** How much health it has left. */
    private static final class Health extends LineDraft.Measure {
        private final PageSession session;
        private final Target target;

        Health(PageSession session, OpList ops, PageDraft draft, Target target) {
            super(ops, draft);
            this.session = session;
            this.target = target;
            begin();
        }

        /** By its body where he can see it, else as the server sent it; NaN when it did not. */
        static double now(PageSession session, Target target) {
            return session.body(target.kind(), target.row()) instanceof LivingEntity alive ? alive.getHealth()
                    : truth(session, target).health();
        }

        static double full(PageSession session, Target target) {
            return session.body(target.kind(), target.row()) instanceof LivingEntity alive ? alive.getMaxHealth()
                    : truth(session, target).maxHealth();
        }

        static Component label(double amount) {
            return text("health", LineWords.word(Component.literal(MagnitudeText.whole(amount))));
        }

        private double full() {
            return full(session, target);
        }

        private double half() {
            AmountScale scale = draft.scale();
            return scale == null ? full() / 2 : scale.hold(full() / 2);
        }

        @Override
        void begin() {
            draft.amount(now());
        }

        @Override
        double now() {
            return now(session, target);
        }

        @Override
        Component word(double amount) {
            return amount == full() ? text("full") : amount == half() ? text("half") : amount == 1 ? text("one")
                    : super.word(amount);
        }

        @Override
        Component says(double amount) {
            return label(amount);
        }

        @Override
        List<Double> named() {
            return List.of(full(), half(), 1.0);
        }
    }

    /** Health on top of its own. */
    private static final class Extra extends LineDraft.Measure {
        private final PageSession session;
        private final Target target;

        Extra(PageSession session, OpList ops, PageDraft draft, Target target) {
            super(ops, draft);
            this.session = session;
            this.target = target;
        }

        /** By its body only for a player: the game keeps from a client what others have of it. NaN when nobody can say it. */
        static double now(PageSession session, Target target) {
            return session.body(target.kind(), target.row()) instanceof Player player ? player.getAbsorptionAmount()
                    : truth(session, target).absorption();
        }

        static Component label(double amount) {
            return text("absorption", LineWords.word(Component.literal(MagnitudeText.whole(amount))));
        }

        @Override
        double now() {
            return now(session, target);
        }

        @Override
        Component word(double amount) {
            return Component.literal("+" + MagnitudeText.whole(amount));
        }

        @Override
        Component says(double amount) {
            return label(amount);
        }

        @Override
        List<Double> named() {
            OwModel.Magnitude range = draft.op().magnitude();
            return range == null ? List.of() : List.of(range.max(), range.max() / 2, range.initial());
        }
    }

    /** How fast its own time runs. */
    private static final class Rate extends LineDraft.Measure {
        private final PageSession session;
        private final Target target;

        Rate(PageSession session, OpList ops, PageDraft draft, Target target) {
            super(ops, draft);
            this.session = session;
            this.target = target;
        }

        static Component label(double rate) {
            return rate <= 0 ? text("time.still")
                    : text("time", LineWords.word(Component.literal(TimeFlowText.amount((float) rate))));
        }

        @Override
        double now() {
            IndividualTimeStates.State now = session.timeOf(target.kind(), target.row());
            return now == null ? 1 : now.rate();
        }

        @Override
        Component word(double amount) {
            return amount <= 0 ? text("time.still") : IndividualTime.rate(amount);
        }

        @Override
        Component says(double amount) {
            return label(amount);
        }

        /** Every mark but the rate it has. */
        @Override
        List<Double> named() {
            AmountScale scale = draft.scale();
            return scale == null ? List.of() : Stream.concat(scale.marks().stream(), Stream.of(scale.range().min()))
                    .filter(rate -> rate != now()).sorted(Comparator.reverseOrder()).toList();
        }
    }
}
