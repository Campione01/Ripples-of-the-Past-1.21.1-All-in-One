package rotp.addons.twoh.overwrite.past;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.ReturnPlaces;
import rotp.addons.twoh.overwrite.ValueOverwrites;
import rotp.addons.twoh.overwrite.past.PastRefusal.Why;
import rotp.core.api.overwrite.Refusal.Code;
import rotp.core.api.soul.SoulDescent;
import rotp.core.subsystems.history.items.ItemWatcher;

/**
 * Changes the present for one rewrite. Each change is noted with its way back as it happens, so what was done before a
 * refusal or an error can be taken back, and what was done in full can be undone later. Server thread, for one write.
 */
final class PastActs {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** What is left before the blow that takes the life, so that no protection by share of the health can stop it. */
    private static final float LAST_BREATH = 0.01F;
    /** As long as the game keeps a fox from what it has just let go of. */
    private static final int LET_GO_TICKS = 40;

    private final ServerPlayer writer;
    private final long now;
    private final List<PastBack> back = new ArrayList<>();
    private final Map<LivingEntity, LivingEntity> bodies = new IdentityHashMap<>();
    private final List<BlockPos> filled = new ArrayList<>();
    private final List<Runnable> itemMoves = new ArrayList<>();
    private boolean settled;

    PastActs(ServerPlayer writer, long now) {
        this.writer = writer;
        this.now = now;
    }

    ServerPlayer writer() {
        return writer;
    }

    /** In the order in which it has to be undone. */
    List<PastBack> back() {
        var last = new ArrayList<>(back);
        Collections.reverse(last);
        return last;
    }

    /** The health it gave and took. */
    List<PastBack.Health> moved() {
        return back.stream().filter(PastBack.Health.class::isInstance).map(PastBack.Health.class::cast).toList();
    }

    /** Whether it stands for good: a player lost their life by it and has a new one, or it is in the bag of another player. */
    boolean isSettled() {
        return settled;
    }

    void settle() {
        settled = true;
    }

    /** The places that hold again what they held before the deed. */
    List<BlockPos> filled() {
        return filled;
    }

    /** A refused write puts everything back, so only a finished write tells the rewind. */
    void tellItemMoves() {
        itemMoves.forEach(Runnable::run);
    }

    /** The body that this one has now. A creature that came into another world got a new one. */
    LivingEntity body(LivingEntity being) {
        return bodies.getOrDefault(being, being);
    }

    void takeBack(PastScene scene) {
        undo(back(), scene);
        back.clear();
    }

    /**
     * Takes back what it can, piece by piece: one that fails is told in the log and does not keep the others from it. What was
     * exchanged goes first: when that does not go back by hand, nothing does.
     */
    static List<PastBack.Answer> undo(List<PastBack> back, PastScene scene) {
        var answers = new ArrayList<PastBack.Answer>();
        for (PastBack piece : back.stream().sorted(Comparator.comparing(PastBack::isExchange, Comparator.reverseOrder())).toList()) {
            PastBack.Answer answer;
            try {
                answer = scene.written().contains(piece.being()) ? PastBack.Answer.KEPT : piece.undo(scene);
            } catch (RuntimeException broken) {
                LOGGER.error("A piece of a past could not be taken back: {}", piece, broken);
                answer = PastBack.Answer.KEPT;
            }
            answers.add(answer);
            if (answer == PastBack.Answer.KEPT && piece.isExchange() && scene.byHand()) break;
        }
        return answers;
    }

    /** All that this takes and gives is one exchange, see {@link PastExchange}. */
    void exchange(PastPlan.Act act) throws PastRefusal {
        int from = back.size();
        act.write(this);
        PastBack all = PastExchange.of(writer.getUUID(), List.copyOf(back.subList(from, back.size())));
        back.subList(from, back.size()).clear();
        back.add(all);
    }

    /** What this takes and gives is exchanged for the blocks that have just come into these places or gone from them. */
    void exchange(List<BlockPos> places, PastPlan.Act act) throws PastRefusal {
        int from = back.size();
        act.write(this);
        var pieces = List.copyOf(back.subList(from, back.size()));
        if (pieces.isEmpty()) return;
        back.subList(from, back.size()).clear();
        int last = from - 1;
        while (!(back.get(last) instanceof PastBack.Cells)) last--;
        back.set(last, ((PastBack.Cells) back.get(last)).with(new PastBack.Tie(places, pieces)));
    }

    /** Never takes the last of the health. */
    void health(LivingEntity being, double health, double golden) {
        if (health == 0 && golden == 0) return;
        back.add(PastBack.Health.change(being, health, golden));
    }

    <T> void set(LivingEntity being, PastFacet<T> facet, T value) {
        T was = facet.read(being);
        try {
            facet.write(being, value);
        } finally {
            T left = facet.read(being);
            if (!left.equals(was)) back.add(new PastBack.Facet<>(being.getUUID(), facet, was, left, now));
        }
    }

    /** What it has in this place falls to the ground. */
    void shed(LivingEntity being, int slot) {
        ItemStack stack = PastPockets.take(being, slot, Integer.MAX_VALUE);
        if (!stack.isEmpty()) drop(being, slot, stack, being);
    }

    void shed(LivingEntity being, EquipmentSlot slot) {
        shed(being, PastPockets.number(slot));
    }

    /** What it has in this place was never there. */
    void vanish(LivingEntity being, EquipmentSlot slot) {
        int number = PastPockets.number(slot);
        ItemStack stack = PastPockets.take(being, number, Integer.MAX_VALUE);
        if (!stack.isEmpty()) back.add(new PastBack.Vanished(being.getUUID(), number, stack));
    }

    /**
     * What it has of this lies at somebody's feet, up to that many.
     *
     * @param whole see {@link PastPockets#isSame}
     */
    void handOver(LivingEntity being, ItemStack wanted, boolean whole, LivingEntity to) {
        int left = wanted.getCount();
        for (int slot : PastPockets.holding(being, wanted, whole)) {
            ItemStack stack = left > 0 ? PastPockets.take(being, slot, left) : ItemStack.EMPTY;
            if (stack.isEmpty()) continue;
            left -= stack.getCount();
            ItemEntity item = drop(being, slot, stack, to);
            if (item != null && to == being) item.setPickUpDelay(LET_GO_TICKS);
            else if (item != null) itemMoves.add(() -> ItemWatcher.returned(item, being));
        }
    }

    /**
     * This comes into somebody's bag, or to their feet where that is full.
     *
     * @param from where it lay until now; empty for what is made
     * @return how many went into the bag
     */
    int give(Player player, ItemStack stack, Optional<PastLying> from) throws PastRefusal {
        PastPockets.Handed handed = PastPockets.give(player, stack);
        if (handed == null) throw new PastRefusal(Why.NO_ROOM);
        ItemEntity rest = handed.rest();
        int below = rest == null ? 0 : rest.getItem().getCount();
        int kept = stack.getCount() - below;
        if (kept > 0) {
            back.add(new PastBack.Given(player.getUUID(), stack.copyWithCount(kept), Optional.empty(), from));
        }
        if (rest != null) back.add(new PastBack.Given(player.getUUID(), rest.getItem().copy(), Optional.of(PastLying.of(rest)), from));
        return kept;
    }

    /** So many of what lies there are in somebody's bag now. */
    void fetch(Player player, ItemEntity lying, int count) throws PastRefusal {
        PastLying was = PastLying.before(lying, count);
        ItemStack original = lying.getItem().copy();
        int kept = give(player, original.copyWithCount(count), Optional.of(was));
        PastPockets.take(lying, count);
        if (kept > 0) itemMoves.add(() -> ItemWatcher.took(player, lying, kept, original));
    }

    /** So many of what lies there were never there. */
    void remove(LivingEntity whose, ItemEntity lying, int count) {
        PastLying was = PastLying.before(lying, count);
        back.add(new PastBack.Taken(whose.getUUID(), PastPockets.take(lying, count), Optional.of(was)));
    }

    /** So many of these were never in their bag. */
    void remove(Player player, ItemStack wanted, boolean whole) {
        for (ItemStack stack : PastPockets.take(player, wanted, wanted.getCount(), whole)) {
            back.add(new PastBack.Taken(player.getUUID(), stack, Optional.empty()));
        }
    }

    /** What is left of a block that goes, on the ground where it stood. */
    void leave(LivingEntity whose, ItemStack stack, BlockPos place) {
        ItemEntity item = new ItemEntity(whose.level(), place.getX() + 0.5, place.getY(), place.getZ() + 0.5, stack.copy(), 0, 0, 0);
        item.setDefaultPickUpDelay();
        if (whose.level().addFreshEntity(item)) {
            back.add(PastBack.Given.onTheGround(whose.getUUID(), stack, PastLying.of(item)));
        }
    }

    /** Less than nothing for a player who gets hungrier. */
    void food(Player player, int food, float saturation) {
        back.add(PastBack.Food.change(player, food, saturation));
    }

    /** Its lead falls to the ground. */
    void untie(Mob being) {
        PastLeash was = PastLeash.of(being);
        ItemEntity lead = being.spawnAtLocation(new ItemStack(Items.LEAD));
        if (lead == null) return;
        PastLeash.NONE.put(being);
        back.add(new PastBack.Untied(being.getUUID(), was, PastLying.of(lead)));
    }

    @Nullable
    private ItemEntity drop(LivingEntity being, int slot, ItemStack stack, LivingEntity at) {
        ItemEntity item = at.spawnAtLocation(stack.copy());
        if (item != null) back.add(new PastBack.Shed(being.getUUID(), slot, stack, PastLying.of(item)));
        return item;
    }

    /** @param instead null takes the effect away */
    void effect(LivingEntity being, Holder<MobEffect> effect, @Nullable MobEffectInstance instead) throws PastRefusal {
        Optional<MobEffectInstance> was = Optional.ofNullable(being.getEffect(effect)).map(MobEffectInstance::new);
        if (was.isPresent() && !being.removeEffect(effect)) throw new PastRefusal(Code.PROTECTED);
        if (instead != null) being.addEffect(new MobEffectInstance(instead), writer);
        Optional<MobEffectInstance> left = Optional.ofNullable(being.getEffect(effect)).map(MobEffectInstance::new);
        if (was.isPresent() || left.isPresent()) back.add(new PastBack.Effect(being.getUUID(), was, left, now));
        if (left.isPresent() != (instead != null)) throw new PastRefusal(Code.IMMUNE);
    }

    /** @param change what it thinks more of this, or less */
    void opinion(Villager villager, UUID about, GossipType gossip, int change) {
        int before = opinion(villager, about, gossip);
        villager.getGossips().add(about, gossip, Math.max(-before, change));
        int moved = opinion(villager, about, gossip) - before;
        if (moved != 0) back.add(new PastBack.Opinion(villager.getUUID(), about, gossip, moved));
    }

    static int opinion(Villager villager, UUID about, GossipType gossip) {
        var held = villager.getGossips().getGossipEntries().get(about);
        return held == null ? 0 : held.getInt(gossip);
    }

    /** It gets its life back for so many souls, in the writer's world. It goes again when this is undone. */
    LivingEntity revive(PastBody body, Vec3 place, double souls) throws PastRefusal {
        LivingEntity being = PastBodies.enter(writer.serverLevel(), body, place, PastBodies.revivedHealth(body), true, writer.getUUID());
        if (being == null) throw new PastRefusal(Why.NO_ROOM);
        back.add(new PastBack.Leaves(being.getUUID()));
        TwohSoulEnergy.markRevival(being, writer, PastPrice.paid(souls));
        OverwriteMarks.carry(writer, being);
        SoulDescent.begin(being, PastProvider.HANDLER);
        return being;
    }

    /** It gets this shape. The body it had is out of the world, so nothing after this may touch that. */
    void turn(Mob being, PastShape shape) throws PastRefusal {
        PastShape was = PastShape.of(being);
        if (PastShapes.turn(being, shape, writer.getUUID()) == null) throw new PastRefusal(Why.NO_ROOM);
        back.add(new PastBack.Turned(being.getUUID(), was, shape.type()));
    }

    /** It goes out of the world without a death. */
    void takeOut(Mob being) throws PastRefusal {
        PastBack.Returns body = PastBack.Returns.of(being, PastBody.of(being).orElseThrow(() -> new PastRefusal(Code.SPECIAL)), false);
        if (!PastBodies.leave(being)) throw new PastRefusal(Why.CORPSE_PART);
        back.add(body);
    }

    /** It stands there now, see {@link PastTravel#put}. */
    void move(LivingEntity being, ServerLevel level, Vec3 place, float yaw, float pitch) throws PastRefusal {
        PastSpot was = PastSpot.of(being);
        LivingEntity there = PastTravel.put(being, level, place, yaw, pitch);
        if (there == null) throw new PastRefusal(Code.PROTECTED);
        if (there != being) bodies.put(being, there);
        back.add(new PastBack.Moved(there.getUUID(), was, PastSpot.of(there)));
    }

    /**
     * What was in these places comes back, but not over what others have built there since. Whoever stands there is lifted onto
     * it, which nobody has to undo: they have walked on by then.
     *
     * @param chests what goes into which of them from the ground, see {@link PastStores#fill}. All of these have to come
     * @return the other way round what has come
     */
    PastCells restore(LivingEntity whose, PastCells cells, Map<BlockPos, List<PastPlan.Act>> chests) throws PastRefusal {
        ServerLevel level = writer.serverLevel();
        PastBlocks.Put put = PastBlocks.restore(level, cells, writer.getUUID());
        if (put.back().count() == 0) throw new PastRefusal(put.loose() > 0 ? Why.NO_ROOM : Why.MOVED);
        back.add(new PastBack.Cells(whose.getUUID(), put.back()));
        filled.addAll(put.back().filled());
        for (var chest : chests.entrySet()) {
            BlockPos place = put.place(chest.getKey());
            if (place == null) throw new PastRefusal(Why.NO_ROOM);
            exchange(List.of(place), all -> {
                for (PastPlan.Act goes : chest.getValue()) goes.write(all);
            });
        }
        for (LivingEntity buried : PastBlocks.buried(level, put.back())) {
            Vec3 above = ReturnPlaces.landing(level, buried.position(), PastTravel.bounds(buried), buried.getType(), buried);
            if (above == null || PastTravel.put(buried, level, above, buried.getYRot(), buried.getXRot()) == null) throw new PastRefusal(Why.NO_ROOM);
        }
        return put.back();
    }

    /** All these blocks, or none. */
    void build(LivingEntity whose, PastCells cells) throws PastRefusal {
        PastBlocks.Put put = PastBlocks.put((ServerLevel) whose.level(), cells, writer.getUUID());
        if (put.back().count() > 0) back.add(new PastBack.Cells(whose.getUUID(), put.back()));
        if (put.kept() > 0) throw new PastRefusal(Why.NO_ROOM);
    }

    /** The blow of a rewrite: golden hearts first, then health, and the life with it when that is all there was. */
    void strike(LivingEntity being, double points) throws PastRefusal {
        ServerLevel level = (ServerLevel) being.level();
        DamageSource source = new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(ValueOverwrites.HARM_DAMAGE), writer);
        double golden = Math.min(points, being.getAbsorptionAmount());
        if (points - golden < being.getHealth()) {
            health(being, golden - points, -golden);
            level.broadcastDamageEvent(being, source);
        } else {
            kill(being, source);
        }
    }

    static boolean isDeadly(LivingEntity being, double points) {
        return points >= being.getHealth() + being.getAbsorptionAmount();
    }

    private void kill(LivingEntity being, DamageSource source) throws PastRefusal {
        Optional<PastBack.Returns> body = PastBody.of(being).map(last -> PastBack.Returns.of(being, last, true));
        if (body.isEmpty() && !(being instanceof Player)) throw new PastRefusal(Code.SPECIAL);
        float health = being.getHealth();
        float golden = being.getAbsorptionAmount();
        being.setAbsorptionAmount(0);
        being.setHealth(Math.min(health, LAST_BREATH));
        being.invulnerableTime = 0;
        if (being instanceof EnderDragon dragon) dragon.hurt(dragon.head, source, health);
        else being.hurt(source, health);
        if (being.isDeadOrDying()) {
            if (body.isPresent()) back.add(body.get());
            else settled = true;
            return;
        }
        // A totem spent itself for it. If nothing happened at all, something protects this body.
        back.add(new PastBack.Health(being.getUUID(), being.getHealth() - health, being.getAbsorptionAmount() - golden));
        if (being.getHealth() <= LAST_BREATH) throw new PastRefusal(Code.PROTECTED);
    }
}
