package rotp.addons.twoh.overwrite.past;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodConstants;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.overwrite.ReturnPlaces;
import rotp.addons.twoh.overwrite.past.PastClaims.Found;
import rotp.addons.twoh.realm.RealmRecovery.ReturnPoint;
import rotp.addons.twoh.realm.RealmService;
import rotp.addons.twoh.realm.RealmService.ArrivalSite;
import rotp.core.api.history.ItemWatch.Kind;
import rotp.core.powersystem.playerpower.PassiveEffects;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.items.ItemWatcher;
import rotp.core.subsystems.history.items.MoveList.Side;

/** One piece of what a rewrite changed, with what it takes to change it back. A rewrite's record is a list of these. */
sealed interface PastBack {
    Codec<PastBack> CODEC = Type.CODEC.dispatch("back", PastBack::type, Type::codec);

    enum Answer {
        DONE,
        /** Some of it was changed since and stays, the rest is taken back. */
        PARTLY,
        /** Somebody or something has changed it since, so it stays as it is. */
        KEPT,
        /** Whatever it was about is no longer there. */
        MISSING
    }

    enum Type implements StringRepresentable {
        HEALTH(() -> Health.CODEC),
        FACET(() -> Facet.CODEC),
        EFFECT(() -> Effect.CODEC),
        OPINION(() -> Opinion.CODEC),
        SHED(() -> Shed.CODEC),
        UNTIED(() -> Untied.CODEC),
        LEAVES(() -> Leaves.CODEC),
        RETURNS(() -> Returns.CODEC),
        TURNED(() -> Turned.CODEC),
        VANISHED(() -> Vanished.CODEC),
        CELLS(() -> Cells.CODEC),
        FOOD(() -> Food.CODEC),
        GIVEN(() -> Given.CODEC),
        TAKEN(() -> Taken.CODEC),
        DEAL(() -> Deal.CODEC),
        MOVED(() -> Moved.CODEC);

        static final Codec<Type> CODEC = StringRepresentable.fromEnum(Type::values);

        // The records initialise this interface, and with it this enum, before their own codecs exist.
        private final Supplier<MapCodec<? extends PastBack>> codec;
        private final String name = name().toLowerCase(Locale.ROOT);

        Type(Supplier<MapCodec<? extends PastBack>> codec) {
            this.codec = codec;
        }

        MapCodec<? extends PastBack> codec() {
            return codec.get();
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    Type type();

    /** Whom it is about. */
    UUID being();

    /** Whether it has to wait: somebody is away, or the place is not loaded. */
    boolean waits(PastScene scene);

    Answer undo(PastScene scene);

    /** Whether things or blocks were exchanged in it, see {@link PastExchange}. */
    default boolean isExchange() {
        return false;
    }

    /** Whether this body, which the game has made of the one that it is about, has what it takes back. */
    default boolean isFor(LivingEntity body) {
        return true;
    }

    /** @param health what it gained by the rewrite, in points; less than nothing for what it lost */
    record Health(UUID being, float health, float golden) implements PastBack {
        static final MapCodec<Health> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("being").forGetter(Health::being),
                Codec.FLOAT.fieldOf("health").forGetter(Health::health),
                Codec.FLOAT.optionalFieldOf("golden", 0F).forGetter(Health::golden)
        ).apply(instance, Health::new));

        @Override
        public Type type() {
            return Type.HEALTH;
        }

        @Override
        public boolean waits(PastScene scene) {
            return scene.waitsFor(being);
        }

        @Override
        public Answer undo(PastScene scene) {
            LivingEntity found = scene.find(being);
            if (found == null) return Answer.MISSING;
            change(found, -health, -golden);
            return Answer.DONE;
        }

        /** It takes no life: at least one point is left of what there was. */
        static Health change(LivingEntity being, double health, double golden) {
            float before = being.getHealth();
            float goldenBefore = being.getAbsorptionAmount();
            if (health != 0) being.setHealth((float) Math.max(Math.min(1, before), before + health));
            if (golden != 0) being.setAbsorptionAmount((float) Math.max(0, goldenBefore + golden));
            return new Health(being.getUUID(), being.getHealth() - before, being.getAbsorptionAmount() - goldenBefore);
        }

        Health plus(Health other) {
            return new Health(being, health + other.health, golden + other.golden);
        }
    }

    record Facet<T>(UUID being, PastFacet<T> facet, T was, T left, long gameTime) implements PastBack {
        static final MapCodec<Facet<?>> CODEC = PastFacets.CODEC.dispatchMap("facet", Facet::facet, Facet::codec);

        private static <T> MapCodec<Facet<T>> codec(PastFacet<T> facet) {
            return RecordCodecBuilder.mapCodec(instance -> instance.group(
                    UUIDUtil.CODEC.fieldOf("being").forGetter(Facet::being),
                    facet.values.fieldOf("was").forGetter(Facet::was),
                    facet.values.fieldOf("left").forGetter(Facet::left),
                    Codec.LONG.fieldOf("game_time").forGetter(Facet::gameTime)
            ).apply(instance, (being, was, left, gameTime) -> new Facet<>(being, facet, was, left, gameTime)));
        }

        @Override
        public Type type() {
            return Type.FACET;
        }

        @Override
        public boolean waits(PastScene scene) {
            return scene.waitsFor(being);
        }

        @Override
        public Answer undo(PastScene scene) {
            LivingEntity found = scene.find(being);
            if (found == null) return Answer.MISSING;
            if (!isFor(found)) return Answer.KEPT;
            long elapsed = scene.now() - gameTime;
            T present = facet.read(found);
            if (facet.afterwards(was, elapsed).equals(present)) return Answer.DONE;
            if (!facet.isStill(left, present)) return Answer.KEPT;
            facet.takeBack(found, was, left, elapsed);
            return Answer.DONE;
        }

        /** Whether it is as the rewrite left it. */
        boolean isStill(PastScene scene) {
            LivingEntity found = scene.find(being);
            return found != null && isFor(found) && facet.isStill(left, facet.read(found));
        }

        /** Whether it is as it was before the rewrite, without anybody taking that back. */
        boolean isBack(PastScene scene) {
            LivingEntity found = scene.find(being);
            return found != null && isFor(found) && facet.afterwards(was, scene.now() - gameTime).equals(facet.read(found));
        }

        @Override
        public boolean isFor(LivingEntity body) {
            return facet.isFor(body);
        }
    }

    /** At least one of the two is there, and they are of the same effect. */
    record Effect(UUID being, Optional<MobEffectInstance> was, Optional<MobEffectInstance> left, long gameTime) implements PastBack {
        static final MapCodec<Effect> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("being").forGetter(Effect::being),
                MobEffectInstance.CODEC.optionalFieldOf("was").forGetter(Effect::was),
                MobEffectInstance.CODEC.optionalFieldOf("left").forGetter(Effect::left),
                Codec.LONG.fieldOf("game_time").forGetter(Effect::gameTime)
        ).apply(instance, Effect::new));

        @Override
        public Type type() {
            return Type.EFFECT;
        }

        @Override
        public boolean waits(PastScene scene) {
            return scene.waitsFor(being);
        }

        @Override
        public Answer undo(PastScene scene) {
            LivingEntity found = scene.find(being);
            if (found == null) return Answer.MISSING;
            Holder<MobEffect> effect = was.or(() -> left).orElseThrow().getEffect();
            MobEffectInstance present = found.getEffect(effect);
            if (present != null && (left.filter(given -> isWhatIsLeftOf(given, present)).isEmpty() || !found.removeEffect(effect))) {
                return Answer.KEPT;
            }
            long elapsed = scene.now() - gameTime;
            was.filter(had -> had.isInfiniteDuration() || had.getDuration() > elapsed).ifPresent(had -> found.addEffect(
                    lasting(had, had.isInfiniteDuration() ? had.getDuration() : (int) (had.getDuration() - elapsed))));
            PassiveEffects.settle(found, effect);
            return Answer.DONE;
        }

        private static boolean isWhatIsLeftOf(MobEffectInstance given, MobEffectInstance present) {
            return present.getAmplifier() == given.getAmplifier() && present.isInfiniteDuration() == given.isInfiniteDuration()
                    && present.getDuration() <= given.getDuration();
        }

        static MobEffectInstance lasting(MobEffectInstance effect, int ticks) {
            return new MobEffectInstance(effect.getEffect(), ticks, effect.getAmplifier(), effect.isAmbient(), effect.isVisible(),
                    effect.showIcon());
        }
    }

    /** What a villager thinks of somebody, by how much it moved. */
    record Opinion(UUID being, UUID about, GossipType gossip, int change) implements PastBack {
        static final MapCodec<Opinion> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("being").forGetter(Opinion::being),
                UUIDUtil.CODEC.fieldOf("about").forGetter(Opinion::about),
                GossipType.CODEC.fieldOf("gossip").forGetter(Opinion::gossip),
                Codec.INT.fieldOf("change").forGetter(Opinion::change)
        ).apply(instance, Opinion::new));

        @Override
        public Type type() {
            return Type.OPINION;
        }

        @Override
        public boolean waits(PastScene scene) {
            return scene.waitsFor(being);
        }

        @Override
        public Answer undo(PastScene scene) {
            LivingEntity found = scene.find(being);
            if (!(found instanceof Villager villager)) return found == null ? Answer.MISSING : Answer.KEPT;
            villager.getGossips().add(about, gossip, -change);
            return Answer.DONE;
        }

        @Override
        public boolean isFor(LivingEntity body) {
            return body instanceof Villager;
        }
    }

    /**
     * Something that it wore fell to the ground by the rewrite. It goes back on while it can be found.
     *
     * @param slot where it was, as the game numbers the places of a being
     */
    record Shed(UUID being, int slot, ItemStack stack, PastLying item) implements PastBack {
        static final MapCodec<Shed> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("being").forGetter(Shed::being),
                Codec.INT.fieldOf("slot").forGetter(Shed::slot),
                ItemStack.CODEC.fieldOf("stack").forGetter(Shed::stack),
                PastLying.CODEC.fieldOf("item").forGetter(Shed::item)
        ).apply(instance, Shed::new));

        @Override
        public Type type() {
            return Type.SHED;
        }

        @Override
        public boolean waits(PastScene scene) {
            return scene.waitsFor(being) || item.waits(scene);
        }

        @Override
        public Answer undo(PastScene scene) {
            LivingEntity found = scene.find(being);
            if (found == null) return Answer.MISSING;
            var goes = new ArrayList<Found>();
            if (Given.onTheGround(being, stack, item).find(scene, goes::add) > 0) return scene.notThere();
            if (!PastPockets.put(found, slot, stack)) return Answer.KEPT;
            goes.forEach(part -> {
                part.take().run();
                if (scene.byHand() && part.holder() != null && part.holder() != found) putBack(scene, item, part.holder(), part.stack());
            });
            if (scene.byHand() && !(found instanceof Player)) putBack(scene, item, found, stack);
            return Answer.DONE;
        }
    }

    /** A creature gets its stack back from the ground. A player undoing a fetch gives it back to the ground. */
    private static void putBack(PastScene scene, PastLying item, LivingEntity being, ItemStack stack) {
        if (!HistoryRuntime.anySquare) return;
        var loose = new Side(Kind.ITEM, item.item(), GlobalPos.of(item.spot().dimension(), BlockPos.containing(item.spot().place())));
        boolean player = being instanceof Player;
        var owner = new Side(player ? Kind.PLAYER : Kind.BEING, being.getUUID(),
                GlobalPos.of(being.level().dimension(), being.blockPosition()));
        HistoryRuntime.of(scene.server()).items.moves.putBack(player ? owner : loose, player ? loose : owner,
                stack, being.registryAccess(), scene.now());
    }

    /** It was on a lead that fell to the ground by the rewrite. That holds it again while whoever or whatever held it is near. */
    record Untied(UUID being, PastLeash was, PastLying lead) implements PastBack {
        static final MapCodec<Untied> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("being").forGetter(Untied::being),
                PastLeash.CODEC.fieldOf("was").forGetter(Untied::was),
                PastLying.CODEC.fieldOf("lead").forGetter(Untied::lead)
        ).apply(instance, Untied::new));

        @Override
        public Type type() {
            return Type.UNTIED;
        }

        @Override
        public boolean waits(PastScene scene) {
            return scene.waitsFor(being) || lead.waits(scene);
        }

        @Override
        public Answer undo(PastScene scene) {
            if (!(scene.find(being) instanceof Mob found)) return Answer.MISSING;
            if (!PastLeash.of(found).isNone()) return Answer.KEPT;
            var goes = new ArrayList<Found>();
            if (Given.onTheGround(being, new ItemStack(Items.LEAD), lead).find(scene, goes::add) > 0) return scene.notThere();
            was.put(found);
            if (!found.isLeashed()) return scene.notThere();
            goes.forEach(part -> part.take().run());
            return Answer.DONE;
        }
    }

    /** This body came back by the rewrite and goes again. */
    record Leaves(UUID being) implements PastBack {
        static final MapCodec<Leaves> CODEC = UUIDUtil.CODEC.fieldOf("being").xmap(Leaves::new, Leaves::being);

        @Override
        public Type type() {
            return Type.LEAVES;
        }

        @Override
        public boolean waits(PastScene scene) {
            return scene.waitsFor(being);
        }

        @Override
        public Answer undo(PastScene scene) {
            LivingEntity found = scene.find(being);
            return found == null ? Answer.MISSING : PastBodies.leave(found) ? Answer.DONE : Answer.KEPT;
        }
    }

    /**
     * This body went by the rewrite and comes back.
     *
     * @param died false for one that went without a death
     * @param exit the way out of the arena in which it stood
     */
    record Returns(PastBody body, float health, boolean died, Optional<ReturnPoint> exit) implements PastBack {
        static final MapCodec<Returns> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                PastBody.CODEC.fieldOf(PastBody.FIELD).forGetter(Returns::body),
                Codec.FLOAT.fieldOf("health").forGetter(Returns::health),
                Codec.BOOL.optionalFieldOf("died", true).forGetter(Returns::died),
                ReturnPoint.CODEC.optionalFieldOf("exit").forGetter(Returns::exit)
        ).apply(instance, Returns::new));

        /** As long as the being is still there. */
        static Returns of(LivingEntity being, PastBody body, boolean died) {
            return new Returns(body, being.getHealth(), died,
                    Optional.ofNullable(RealmService.wayOut((ServerLevel) being.level(), being.position(), being)));
        }

        @Override
        public Type type() {
            return Type.RETURNS;
        }

        @Override
        public UUID being() {
            return body.id();
        }

        /** Where it stood, or at home when nobody ever comes there again. */
        private ArrivalSite site(MinecraftServer server) {
            ServerLevel level = PastScene.world(server, body.dimension(), body.place());
            return level == null ? RealmService.home(server, exit.orElse(null)) : new ArrivalSite(level, body.place());
        }

        @Override
        public boolean waits(PastScene scene) {
            ArrivalSite site = site(scene.server());
            return scene.waitsFor(site.level().dimension(), site.position());
        }

        @Override
        public Answer undo(PastScene scene) {
            ArrivalSite site = site(scene.server());
            if (!PastBodies.isReady(site.level(), BlockPos.containing(site.position()))) return Answer.MISSING;
            if (scene.find(body.id()) != null) return Answer.KEPT;
            LivingEntity back = PastBodies.enter(site.level(), body, site.position(), health, died, null);
            if (back == null) return Answer.KEPT;
            RealmService.cameHome(back);
            // This life cost its author nothing, so it is worth nothing to them when they take it once more.
            if (died && scene.find(scene.author()) instanceof ServerPlayer author) TwohSoulEnergy.markRevival(back, author, 0);
            return Answer.DONE;
        }
    }

    /**
     * It has another shape by the rewrite and gets its own again.
     *
     * @param left the kind that the rewrite made of it
     */
    record Turned(UUID being, PastShape was, ResourceLocation left) implements PastBack {
        static final MapCodec<Turned> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("being").forGetter(Turned::being),
                PastShape.CODEC.fieldOf("was").forGetter(Turned::was),
                ResourceLocation.CODEC.fieldOf("left").forGetter(Turned::left)
        ).apply(instance, Turned::new));

        @Override
        public Type type() {
            return Type.TURNED;
        }

        @Override
        public boolean waits(PastScene scene) {
            return scene.waitsFor(being);
        }

        @Override
        public Answer undo(PastScene scene) {
            if (!(scene.find(being) instanceof Mob found)) return Answer.MISSING;
            return isFor(found) && PastShapes.turn(found, was, null) != null ? Answer.DONE : Answer.KEPT;
        }

        @Override
        public boolean isFor(LivingEntity body) {
            return PastShape.typeOf(body).equals(left);
        }
    }

    /** Something that it wore was never there by the rewrite. It goes back on while the place is empty. */
    record Vanished(UUID being, int slot, ItemStack stack) implements PastBack {
        static final MapCodec<Vanished> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("being").forGetter(Vanished::being),
                Codec.INT.fieldOf("slot").forGetter(Vanished::slot),
                ItemStack.CODEC.fieldOf("stack").forGetter(Vanished::stack)
        ).apply(instance, Vanished::new));

        @Override
        public Type type() {
            return Type.VANISHED;
        }

        @Override
        public boolean waits(PastScene scene) {
            return scene.waitsFor(being);
        }

        @Override
        public Answer undo(PastScene scene) {
            LivingEntity found = scene.find(being);
            if (found == null) return Answer.MISSING;
            return PastPockets.put(found, slot, stack) ? Answer.DONE : Answer.KEPT;
        }
    }

    /** What was exchanged for the blocks in these places: the ones go back with the other, or neither. */
    record Tie(List<BlockPos> places, List<PastBack> pieces) {
        private static final Codec<Tie> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                BlockPos.CODEC.listOf().fieldOf("places").forGetter(Tie::places),
                Codec.lazyInitialized(() -> PastBack.CODEC).listOf().fieldOf("pieces").forGetter(Tie::pieces)
        ).apply(instance, Tie::new));

        <T extends PastBack> List<T> only(Class<T> kind) {
            return pieces.stream().filter(kind::isInstance).map(kind::cast).toList();
        }
    }

    /** Blocks that came or went by the rewrite. */
    record Cells(UUID being, PastCells cells, List<Tie> ties) implements PastBack {
        static final MapCodec<Cells> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("being").forGetter(Cells::being),
                PastCells.CODEC.fieldOf("cells").forGetter(Cells::cells),
                Tie.CODEC.listOf().optionalFieldOf("ties", List.of()).forGetter(Cells::ties)
        ).apply(instance, Cells::new));

        Cells(UUID being, PastCells cells) {
            this(being, cells, List.of());
        }

        Cells with(Tie tie) {
            var all = new ArrayList<>(ties);
            all.add(tie);
            return new Cells(being, cells, List.copyOf(all));
        }

        @Override
        public Type type() {
            return Type.CELLS;
        }

        @Override
        public boolean isExchange() {
            return !ties.isEmpty();
        }

        /** What of this kind was exchanged for any of them. */
        <T extends PastBack> List<T> only(Class<T> kind) {
            return ties.stream().flatMap(tie -> tie.only(kind).stream()).toList();
        }

        /** The world that they are in; null when nobody ever comes to any of these places again. */
        @Nullable
        ServerLevel world(MinecraftServer server) {
            return cells.cells().stream().map(cell -> PastScene.world(server, cells.dimension(), Vec3.atCenterOf(cell.pos())))
                    .filter(Objects::nonNull).findFirst().orElse(null);
        }

        @Override
        public boolean waits(PastScene scene) {
            ServerLevel level = world(scene.server());
            if (level == null) return only(Returns.class).stream().anyMatch(body -> body.waits(scene));
            var away = cells.cells().stream().map(PastCells.Cell::pos).filter(pos -> !PastBlocks.isReady(level, pos)).toList();
            away.forEach(pos -> scene.load(level, pos));
            return !away.isEmpty() || ties.stream().flatMap(tie -> tie.pieces().stream()).anyMatch(piece -> piece.waits(scene));
        }

        @Override
        public Answer undo(PastScene scene) {
            return PastExchange.undo(this, scene);
        }
    }

    /** How much less hungry a player is by the rewrite; less than nothing for one who is hungrier. */
    record Food(UUID being, int food, float saturation) implements PastBack {
        static final MapCodec<Food> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("being").forGetter(Food::being),
                Codec.INT.fieldOf("food").forGetter(Food::food),
                Codec.FLOAT.fieldOf("saturation").forGetter(Food::saturation)
        ).apply(instance, Food::new));

        @Override
        public Type type() {
            return Type.FOOD;
        }

        @Override
        public boolean waits(PastScene scene) {
            return scene.waitsFor(being);
        }

        @Override
        public Answer undo(PastScene scene) {
            if (!(scene.find(being) instanceof Player player)) return Answer.MISSING;
            change(player, -food, -saturation);
            return Answer.DONE;
        }

        static Food change(Player player, int food, float saturation) {
            FoodData data = player.getFoodData();
            int before = data.getFoodLevel();
            float saturationBefore = data.getSaturationLevel();
            data.setFoodLevel(Math.clamp(before + food, 0, FoodConstants.MAX_FOOD));
            data.setSaturation(Math.clamp(saturationBefore + saturation, 0, data.getFoodLevel()));
            return new Food(player.getUUID(), data.getFoodLevel() - before, data.getSaturationLevel() - saturationBefore);
        }
    }

    /**
     * Something that came by the rewrite, into somebody's bag or onto the ground, and goes again as far as it is still there.
     *
     * @param item what lies on the ground; empty for what came into a bag
     * @param from where it lay before and lies again then; empty for what was made
     */
    record Given(UUID being, ItemStack stack, Optional<PastLying> item, Optional<PastLying> from) implements PastBack {
        static final MapCodec<Given> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("being").forGetter(Given::being),
                ItemStack.CODEC.fieldOf("stack").forGetter(Given::stack),
                PastLying.CODEC.optionalFieldOf("item").forGetter(Given::item),
                PastLying.CODEC.optionalFieldOf("from").forGetter(Given::from)
        ).apply(instance, Given::new));

        static Given onTheGround(UUID being, ItemStack stack, PastLying item) {
            return new Given(being, stack, Optional.of(item), Optional.empty());
        }

        @Override
        public Type type() {
            return Type.GIVEN;
        }

        @Override
        public boolean waits(PastScene scene) {
            return scene.waitsFor(being) || item.isPresent() && item.get().waits(scene);
        }

        @Override
        public Answer undo(PastScene scene) {
            var found = new ArrayList<Found>();
            int missing = find(scene, found::add);
            if (found.isEmpty()) return scene.notThere();
            int kept = 0;
            for (Found part : found) {
                // What may not lie there again stays where it is.
                ItemEntity laid = from.isPresent() ? from.get().lay(scene.server(), part.stack(), scene.find(being)) : null;
                if (from.isPresent() && laid == null) {
                    kept++;
                    continue;
                }
                part.take().run();
                if (scene.byHand() && laid != null && part.holder() != null) returned(scene, laid, part);
            }
            return kept == found.size() ? Answer.KEPT : kept > 0 || missing > 0 ? Answer.PARTLY : Answer.DONE;
        }

        private static void returned(PastScene scene, ItemEntity laid, Found part) {
            // A merged heap includes items that did not come from this pocket.
            boolean merged = laid.getItem().getCount() != part.stack().getCount();
            ItemWatcher.returned(laid, merged ? null : part.holder());
            if (merged) putBack(scene, PastLying.of(laid), part.holder(), part.stack());
        }

        private int find(PastScene scene, Consumer<Found> use) {
            return find(scene, new PastClaims(), heaps(List.of(this), scene.server()), stack.getCount(), use);
        }

        /**
         * Looks for so many of it where they can be by now, without moving them yet.
         *
         * @return how many are missing
         */
        int find(PastScene scene, PastClaims claims, List<ItemEntity> heaps, int count, Consumer<Found> use) {
            int missing = item.isEmpty() ? count : claims.lying(heaps, stack, count, true,
                    (heap, some) -> use.accept(new Found(null, heap.getItem().copyWithCount(some), () -> PastPockets.take(heap, some))));
            // What lay on the ground can be in the bag of another player by now, and stays theirs.
            return scene.find(item.isEmpty() ? being : scene.author()) instanceof Player holder ? claims.held(holder, stack, missing, use) : missing;
        }

        /** What on the ground can be these: the things themselves, and then what they may have become one with. */
        static List<ItemEntity> heaps(List<Given> pieces, MinecraftServer server) {
            var heaps = new LinkedHashSet<ItemEntity>();
            for (Given piece : pieces) piece.item.map(item -> item.find(server)).ifPresent(heaps::add);
            for (Given piece : pieces) piece.item.ifPresent(item -> heaps.addAll(item.around(server, piece.stack)));
            return List.copyOf(heaps);
        }
    }

    /** @param from where it lay and lies again; empty for what was in somebody's bag */
    record Taken(UUID being, ItemStack stack, Optional<PastLying> from) implements PastBack {
        static final MapCodec<Taken> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("being").forGetter(Taken::being),
                ItemStack.CODEC.fieldOf("stack").forGetter(Taken::stack),
                PastLying.CODEC.optionalFieldOf("from").forGetter(Taken::from)
        ).apply(instance, Taken::new));

        @Override
        public Type type() {
            return Type.TAKEN;
        }

        @Override
        public boolean waits(PastScene scene) {
            return scene.waitsFor(being) || from.isPresent() && scene.waitsFor(from.get().spot());
        }

        @Override
        public Answer undo(PastScene scene) {
            return !hasPlace(scene) ? Answer.MISSING : comesBack(scene) != null ? Answer.DONE : Answer.KEPT;
        }

        /** Who has it when it does not lie anywhere: whoever had it, or the author for what lay there. */
        @Nullable
        private Player holder(PastScene scene) {
            return scene.find(from.isPresent() ? scene.author() : being) instanceof Player player ? player : null;
        }

        /** Whether it can lie there again, or somebody is here who can have it. */
        boolean hasPlace(PastScene scene) {
            return holder(scene) != null || from.isPresent() && from.get().canHold(scene.server(), scene.find(being));
        }

        /** It is there again. @return what takes it away once more; null when it could not come, and then nothing has moved */
        @Nullable
        Runnable comesBack(PastScene scene) {
            ItemEntity heap = from.isPresent() ? from.get().lay(scene.server(), stack, scene.find(being)) : null;
            if (heap != null) return () -> PastPockets.take(heap, stack.getCount());
            Player holder = holder(scene);
            PastPockets.Handed handed = holder == null ? null : PastPockets.give(holder, stack);
            return handed == null ? null : handed.back();
        }
    }

    /**
     * Things that were exchanged for one another.
     *
     * @param being through whose bag they went
     * @param came what goes again
     * @param went what comes back for it
     */
    record Deal(UUID being, List<Given> came, List<Taken> went) implements PastBack {
        static final MapCodec<Deal> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("being").forGetter(Deal::being),
                Given.CODEC.codec().listOf().fieldOf("came").forGetter(Deal::came),
                Taken.CODEC.codec().listOf().fieldOf("went").forGetter(Deal::went)
        ).apply(instance, Deal::new));

        @Override
        public Type type() {
            return Type.DEAL;
        }

        @Override
        public boolean isExchange() {
            return true;
        }

        /** Without their bag nobody knows what is still there. */
        @Override
        public boolean waits(PastScene scene) {
            return scene.find(being) == null || came.stream().anyMatch(piece -> piece.waits(scene))
                    || went.stream().anyMatch(piece -> piece.waits(scene));
        }

        @Override
        public Answer undo(PastScene scene) {
            return PastExchange.undo(this, scene);
        }
    }

    /** It was brought somewhere by the rewrite and goes back, unless it has left that place since. */
    record Moved(UUID being, PastSpot was, PastSpot left) implements PastBack {
        static final MapCodec<Moved> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("being").forGetter(Moved::being),
                PastSpot.CODEC.fieldOf("was").forGetter(Moved::was),
                PastSpot.CODEC.fieldOf("left").forGetter(Moved::left)
        ).apply(instance, Moved::new));

        @Override
        public Type type() {
            return Type.MOVED;
        }

        @Override
        public boolean waits(PastScene scene) {
            if (!scene.waitsFor(being)) return false;
            // Nobody else may ever come by the place where it was left.
            ServerLevel level = scene.server().getLevel(left.dimension());
            if (level != null) scene.load(level, BlockPos.containing(left.place()));
            return true;
        }

        @Override
        public Answer undo(PastScene scene) {
            LivingEntity found = scene.find(being);
            if (found == null) return Answer.MISSING;
            ServerLevel level = scene.server().getLevel(was.dimension());
            if (level == null || found.isVehicle() || PastTravel.carriesAway(found, level, scene.author())
                    || !left.isNear(found, PastRules.current().reach().undoBlocks())) return Answer.KEPT;
            Vec3 place = ReturnPlaces.landing(level, was.place(), PastTravel.bounds(found), found.getType(), found);
            return place != null && PastTravel.put(found, level, place, was.yaw(), was.pitch()) != null ? Answer.DONE : Answer.KEPT;
        }
    }
}
