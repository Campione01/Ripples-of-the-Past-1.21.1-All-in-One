package rotp.addons.anubis.ground;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.Dwelling;
import rotp.addons.anubis.api.Outcome;
import rotp.addons.anubis.api.SwordIdentity;
import rotp.addons.anubis.api.SwordPart;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.dwelling.Dwellings;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.grip.Wielders;
import rotp.addons.anubis.ledger.Sighting;
import rotp.addons.anubis.ledger.SpiritLedger;
import rotp.addons.anubis.ledger.SpiritRecord;
import rotp.addons.anubis.sword.SwordSetup;
import rotp.core.api.simulation.EntitySimulations;

/**
 * The swords that are in nobody's hands: brings them into the world as {@link LooseBlade}s however they get there, gives them to
 * whoever takes them up, and tells the ledger where the spirit is. Server thread only.
 */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID)
public final class GroundKeeper {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, AnubisAddon.MOD_ID);
    /** As small as an item, so that it falls through the same gaps. */
    public static final DeferredHolder<EntityType<?>, EntityType<LooseBlade>> LOOSE_BLADE = TYPES.register(LooseBlade.NAME,
            () -> EntityType.Builder.<LooseBlade>of(LooseBlade::new, MobCategory.MISC).sized(0.25F, 0.25F).eyeHeight(0.2125F).fireImmune()
                    .clientTrackingRange(6).updateInterval(20).build(AnubisAddon.id(LooseBlade.NAME).toString()));
    /** Farther away nobody would see where it flies. */
    private static final double SEEN_FLYING_WITHIN_BLOCKS = 32;
    /** Where it could not even be for so long, something would take it away again and again. */
    private static final int COMES_BACK_THERE_FROM_TICKS = 20;
    private static final String PICKUP_DELAY_KEY = "PickupDelay";

    /** Every loaded one that the spirit lives in. */
    private static final Set<LooseBlade> LYING = Collections.newSetFromMap(new IdentityHashMap<>());
    /** The item whose sword has come into the level last, until somebody has asked for it. */
    @Nullable
    private static ItemEntity setDownLast;

    private GroundKeeper() {}

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }

    // -- For those who bring it or take it ---------------------------------------------------------------------------------

    /**
     * Sets a sword down so that it stands there, or leans there in its scabbard, until somebody takes it up.
     *
     * @param at where its lower end is
     * @param yawDegrees where its hilt leans to
     * @param sword the stack itself, no copy of it
     * @param out whether its blade is out; only asked of a sword whose own mod gives it a scabbard
     * @return the thing itself. If another mod has kept it out of the level ({@link LooseBlade#isAddedToLevel}), whoever calls this
     *         still has the sword
     */
    public static LooseBlade setDown(ServerLevel level, Vec3 at, float yawDegrees, ItemStack sword, boolean out) {
        LooseBlade blade = new LooseBlade(level, at, sword, out);
        blade.lean(yawDegrees);
        level.addFreshEntity(blade);
        return blade;
    }

    /**
     * It goes from the ground into this being's main hand, which has to be empty: {@link Grips#takeUp} says what comes of it. How
     * far away they are is for whoever calls this to ask.
     */
    public static Outcome takeUp(LivingEntity being, LooseBlade blade) {
        if (!blade.isAlive()) {
            return Outcome.OUT_OF_REACH;
        }
        Outcome outcome = Grips.checkTakeUp(being, InteractionHand.MAIN_HAND, blade.sword());
        if (!outcome.done()) {
            return outcome;
        }
        boolean bare = blade.isBare();
        // Off the ground first: whatever goes wrong from here on, the sword is not there twice.
        ItemStack sword = flyTo(being, blade);
        Item item = sword.getItem();
        outcome = Grips.takeUp(being, InteractionHand.MAIN_HAND, sword, bare);
        if (!outcome.done()) {
            // Somebody who saw it leave the ground has given them something else to hold.
            bringBack(asItWas(blade, sword, bare));
        } else if (being instanceof ServerPlayer player) {
            player.awardStat(Stats.ITEM_PICKED_UP.get(item), 1);
        }
        return outcome;
    }

    /**
     * It is gone from the ground, and everybody near sees it fly to this being.
     *
     * @return the sword, which nobody else has any more
     */
    public static ItemStack flyTo(LivingEntity being, LooseBlade blade) {
        if (being.level() == blade.level() && being.closerThan(blade, SEEN_FLYING_WITHIN_BLOCKS)) {
            ((ServerLevel) blade.level()).getChunkSource().broadcast(blade,
                    new ClientboundTakeItemEntityPacket(blade.getId(), being.getId(), 1));
        }
        return blade.takeOut();
    }

    /** Where this piece of the spirit's sword lies or stands, if it does so in a loaded place. */
    @Nullable
    public static LooseBlade lying(SwordPart part) {
        for (LooseBlade blade : LYING) {
            SwordIdentity identity = SwordStacks.identity(blade.sword());
            if (blade.isAlive() && identity != null && identity.part() == part) {
                return blade;
            }
        }
        return null;
    }

    /** Whether somebody or something loaded has this very piece already: the ground, a hold, or what a player carries. */
    public static boolean isThere(MinecraftServer server, SwordIdentity identity) {
        return LYING.stream().anyMatch(blade -> blade.isAlive() && identity.equals(SwordStacks.identity(blade.sword())))
                || Grips.isHeld(identity)
                || server.getPlayerList().getPlayers().stream().flatMap(player -> Wielders.storage(player).stream())
                        .anyMatch(stack -> identity.equals(SwordStacks.identity(stack)));
    }

    /** The spirit has left a sword, wherever that may be: those that lie about and are not its home any more are plain now. */
    public static void findOutAll() {
        List.copyOf(LYING).forEach(GroundKeeper::findOut);
    }

    /**
     * After time was turned back: what lies or stands here is this sword from now on, and the spirit is in this one.
     *
     * @param blade with the spirit's sword so far
     * @param sword one it can live in, plain; the stack itself, no copy of it
     */
    public static void goOverWhereItLies(LooseBlade blade, ItemStack sword) {
        ItemStack before = blade.sword();
        // In its place first: the next step finds out about everything that lies about.
        blade.put(sword, blade.isBare());
        Dwellings.goOver(blade.getServer(), before, sword);
    }

    // -- What lies there --------------------------------------------------------------------------------------------------

    /**
     * One the world has not seen yet waits for whoever takes it up: the give command first shows a mere picture of its gift. And a
     * copy in which somebody only foresees what will become of a sword does not lie there at all.
     */
    static void comes(LooseBlade blade) {
        if (SwordStacks.identity(blade.sword()) != null && !EntitySimulations.isSimulated(blade)) {
            findOut(blade);
        }
    }

    static void goes(LooseBlade blade) {
        LYING.remove(blade);
    }

    /** Whether the spirit lives in it. A foreign sword that is plain now goes on as an item with its own next tick. */
    private static void findOut(LooseBlade blade) {
        // A copy, because the clients are told only of another stack.
        ItemStack sword = blade.sword().copy();
        boolean home = Dwellings.settle(blade, sword);
        if (home) {
            SwordStacks.setLent(sword, false);
        }
        if (!ItemStack.matches(sword, blade.sword())) {
            blade.setSword(sword);
        }
        if (home) {
            LYING.add(blade);
            SpiritLedger.get(blade.getServer()).alone(SwordStacks.identity(sword), Sighting.of(blade, sword));
        } else {
            LYING.remove(blade);
        }
    }

    /** A pull can move it away from where it was set down without anybody taking it up. */
    static void follow(LooseBlade blade) {
        SwordIdentity identity = SwordStacks.identity(blade.sword());
        if (identity == null) {
            return;
        }
        SpiritLedger ledger = SpiritLedger.get(blade.getServer());
        Sighting seen = ledger.sighting(identity.part());
        if (seen != null && seen.carrier().isEmpty() && (!seen.place().pos().equals(blade.blockPosition())
                || !seen.place().dimension().equals(blade.level().dimension()))) {
            ledger.alone(identity, Sighting.of(blade, blade.sword()));
        }
    }

    /** It lies there. As long as nobody has carried it anywhere, that is the ground it comes back to. */
    static void rests(LooseBlade blade) {
        SwordIdentity identity = SwordStacks.identity(blade.sword());
        SpiritRecord record = identity == null ? null : SpiritLedger.get(blade.getServer()).spirit();
        if (record != null) {
            record.setFirstPlace(identity.part(), GlobalPos.of(blade.level().dimension(), blade.blockPosition()));
        }
    }

    /**
     * It is lost: something has taken it out of the world that has not got the sword. In the next task, for the old one is only
     * just leaving, it is back as it was; or, if it has fallen out of the world or could not stay where it was, on the last firm
     * ground.
     *
     * @param lost what it was until now, a {@link LooseBlade} or a blade in the air
     * @param sword the spirit's home, a stack that nothing else has any more
     * @param bare whether its blade was out
     */
    public static void comeBack(Entity lost, ItemStack sword, boolean bare) {
        if (EntitySimulations.isSimulated(lost)) {
            // Somebody has only foreseen that: the sword itself is where it was.
            return;
        }
        MinecraftServer server = lost.getServer();
        server.tell(new TickTask(server.getTickCount(), () -> {
            SwordIdentity identity = SwordStacks.identity(sword);
            if (identity == null || isThere(server, identity)) {
                return;
            }
            boolean couldStay = lost.tickCount >= COMES_BACK_THERE_FROM_TICKS && lost.getY() >= lost.level().getMinBuildHeight();
            bringBack(couldStay ? asItWas(lost, sword, bare) : onFirmGround(server, identity.part(), sword, bare));
        }));
    }

    /** Where it was until now, and if it lay or stood there, just as it did. */
    private static LooseBlade asItWas(Entity before, ItemStack sword, boolean bare) {
        LooseBlade back = new LooseBlade((ServerLevel) before.level(), before.position(), sword, bare);
        if (before instanceof LooseBlade blade) {
            back.takesThePlaceOf(blade);
        }
        return back;
    }

    private static LooseBlade onFirmGround(MinecraftServer server, SwordPart part, ItemStack sword, boolean bare) {
        SpiritRecord record = SpiritLedger.get(server).spirit();
        GlobalPos firm = record == null ? null : record.takeLastPlace(part);
        ServerLevel there = firm == null ? null : server.getLevel(firm.dimension());
        ServerLevel level = there == null ? server.overworld() : there;
        return new LooseBlade(level, Vec3.atBottomCenterOf(there == null ? level.getSharedSpawnPos() : firm.pos()), sword, bare);
    }

    private static void bringBack(LooseBlade back) {
        ServerLevel level = (ServerLevel) back.level();
        Entity there = level.addFreshEntity(back) ? back : leaveAsItem(level, back.position(), back.sword());
        if (there != null) {
            there.placePortalTicket(there.blockPosition());
        }
    }

    /**
     * Another mod keeps the thing itself out of the level: as an item the sword is not lost at least.
     *
     * @param sword the stack itself, no copy of it
     * @return the item, or null if that has been kept out as well: then the sword is gone, and the log says so
     */
    @Nullable
    public static ItemEntity leaveAsItem(ServerLevel level, Vec3 at, ItemStack sword) {
        ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, sword, 0, 0, 0);
        if (level.addFreshEntity(item)) {
            return item;
        }
        LOGGER.warn("{} is lost: something keeps it from coming to the ground at {} in {}", sword, at, level.dimension().location());
        return null;
    }

    // -- However it comes into the world ----------------------------------------------------------------------------------

    /** Before anybody else sees an item, and before the game asks the sword's own mod for an entity of its own. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof ItemEntity item)) {
            return;
        }
        ItemStack sword = item.getItem();
        if (SwordStacks.isDisplay(sword)) {
            event.setCanceled(true);
            return;
        }
        if (!SwordSetup.isOurs(sword) && Dwelling.of(sword) == null || isMerePicture(item)) {
            return;
        }
        // Lets go of whoever still holds it: they must not keep a hold through a sword on the ground.
        boolean out = !event.loadedFromDisk() && Grips.fallsAwake(level.getServer(), sword);
        LooseBlade blade = new LooseBlade(level, item.position(), sword, out);
        Vec3 way = item.getDeltaMovement();
        blade.setDeltaMovement(way);
        blade.setYRot(blade.isBare() && way.horizontalDistanceSqr() > 0 ? towards(way.reverse()) : item.getYRot());
        if (!level.addFreshEntity(blade)) {
            // Another mod will not have it here: then it stays an item like any other.
            return;
        }
        // Never the stack itself: whoever has made the item may go on using that.
        item.setItem(ItemStack.EMPTY);
        setDownLast = item;
        event.setCanceled(true);
        level.getServer().tell(new TickTask(level.getServer().getTickCount(), () -> {
            if (isMerePicture(item)) {
                blade.takeOut();
            }
        }));
    }

    /**
     * Whether the sword of this item has just come into the level as a {@link LooseBlade}, in place of the item itself. To be asked by
     * whoever has tried to add it, right after that; the answer is yes only once.
     */
    public static boolean hasSetDown(Entity item) {
        boolean itsSwordIsThere = item == setDownLast;
        if (itsSwordIsThere) {
            setDownLast = null;
        }
        return itsSwordIsThere;
    }

    private static float towards(Vec3 way) {
        return (float) Math.toDegrees(Math.atan2(-way.x, way.z));
    }

    /** What a command shows flying to somebody who has the thing itself already: the game says so only after it has put it into the level. */
    private static boolean isMerePicture(ItemEntity item) {
        CompoundTag saved = new CompoundTag();
        item.addAdditionalSaveData(saved);
        return saved.getShort(PICKUP_DELAY_KEY) == Short.MAX_VALUE;
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        LYING.clear();
        setDownLast = null;
    }
}
