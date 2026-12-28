package rotp.addons.anubis.dwelling;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import rotp.addons.anubis.api.AnubisServices;
import rotp.addons.anubis.api.Cue;
import rotp.addons.anubis.api.Dwelling;
import rotp.addons.anubis.api.EndReason;
import rotp.addons.anubis.api.SwordIdentity;
import rotp.addons.anubis.api.SwordPart;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.grip.Wielders;
import rotp.addons.anubis.ground.GroundKeeper;
import rotp.addons.anubis.host.Hosts;
import rotp.addons.anubis.ledger.Arrival;
import rotp.addons.anubis.ledger.Sighting;
import rotp.addons.anubis.ledger.SpiritLedger;
import rotp.addons.anubis.ledger.SpiritRecord;
import rotp.addons.anubis.sword.SwordSetup;

/**
 * Where the spirit goes into a sword and out of it: the only place that does either. The sword itself is never changed by it,
 * so what it leaves behind is what was there before. Server thread only, except where it says otherwise.
 */
public final class Dwellings {
    /** So often everything a player carries is looked through. */
    public static final int LOOK_EVERY_TICKS = 20;

    private Dwellings() {}

    // -- Coming into the world --------------------------------------------------------------------------------------------

    /** Both sides: a sword for the creative tab. Whether the spirit is really in it is found out by whoever has it first. */
    public static ItemStack unseen(ItemStack sword) {
        SwordStacks.write(sword, Dwelling.UNSEEN);
        return sword;
    }

    /**
     * The spirit comes into this world, in a new antique sword in its scabbard. Only while {@link SpiritLedger#mayAppear}; ask that
     * first. From now on it has been found, so put the sword into the world at once.
     */
    public static ItemStack bring(ServerLevel level, BlockPos place, Arrival.Way way) {
        return home(SpiritLedger.get(level.getServer()).arrive(arrival(level, place, way)));
    }

    /**
     * A creature sets out with the spirit in a new antique sword. Only while {@link SpiritLedger#mayAppear}; ask that first. Put the
     * sword into its hand with {@code Grips.takeUp}. The spirit counts as found only once somebody has met this creature
     * ({@link #creatureMet}); if it goes before that, say so ({@link SpiritLedger#creatureGone}).
     */
    public static ItemStack sendOut(Mob carrier) {
        return home(SpiritLedger.get(server(carrier)).sendOut(carrier.getUUID()));
    }

    /** Somebody has fought the creature that carries it, or slain it. Nothing for any other creature, and nothing twice. */
    public static void creatureMet(Mob carrier) {
        SpiritLedger.get(server(carrier)).creatureMet(carrier.getUUID(),
                arrival((ServerLevel) carrier.level(), carrier.blockPosition(), Arrival.Way.CREATURE),
                Sighting.of(carrier, carrier.getMainHandItem()));
    }

    private static ItemStack home(SwordIdentity identity) {
        ItemStack sword = SwordSetup.ANTIQUE_SWORD.toStack();
        inhabit(sword, identity);
        return sword;
    }

    private static Arrival arrival(ServerLevel level, BlockPos place, Arrival.Way way) {
        return new Arrival(way, GlobalPos.of(level.dimension(), place),
                level.getServer().overworld().getDayTime() / Level.TICKS_PER_DAY);
    }

    // -- Finding out ------------------------------------------------------------------------------------------------------

    /**
     * Finds out what a stack is that says the spirit lives in it. One the world has not seen yet brings it, if there is no other;
     * one that is not its home, or not any more, becomes the plain sword it was; and a broken blade that has been mended is all of
     * it again, wherever the other half may be.
     *
     * @param where whoever has the stack, or the thing it is on the ground
     * @return whether the spirit lives in it; also false for a sword that never said so
     */
    public static boolean settle(Entity where, ItemStack stack) {
        if (Dwelling.of(stack) == null) {
            return false;
        }
        SpiritLedger ledger = SpiritLedger.get(server(where));
        SwordIdentity identity = SwordStacks.identity(stack);
        SpiritLedger.Verdict verdict = couldBe(identity, stack) ? ledger.judge(identity) : SpiritLedger.Verdict.STEEL;
        switch (verdict) {
            case NEW -> inhabit(stack, ledger.arrive(arrival((ServerLevel) where.level(), where.blockPosition(), Arrival.Way.HAND)));
            case ADOPTED -> ledger.adopt(identity, arrival((ServerLevel) where.level(), where.blockPosition(), Arrival.Way.HAND));
            case HOME -> {}
            case STEEL -> leave(stack);
        }
        boolean home = verdict != SpiritLedger.Verdict.STEEL;
        if (home && identity != null && identity.part() != Hosts.partOf(stack)) {
            becomesWhole(where, stack, identity);
        }
        return home;
    }

    /** Whether it can live in this stack as the piece that this is said to be; null for one that the world has not seen yet. */
    private static boolean couldBe(@Nullable SwordIdentity identity, ItemStack stack) {
        SwordPart said = identity == null ? SwordPart.WHOLE : identity.part();
        SwordPart part = Hosts.partOf(stack);
        // Mended, the half with the grip is a whole sword and does not say so yet.
        return Hosts.canBeHome(stack) && (said == part || said == SwordPart.HILT && part == SwordPart.WHOLE);
    }

    /** All of it lives in this sword from now on, and a hold on whoever has it goes on. */
    private static void becomesWhole(Entity where, ItemStack stack, SwordIdentity half) {
        SwordIdentity whole = SpiritLedger.get(server(where)).moveIntoOne(half, SwordPart.WHOLE);
        inhabit(stack, whole);
        if (where instanceof LivingEntity being) {
            Grips.becomes(being, half, whole);
            AnubisServices.cues().send(being, Cue.MENDED);
        }
        GroundKeeper.findOutAll();
    }

    /** Once a second for every player: finds out about everything they carry, and tells the world where the spirit is. */
    static void look(ServerPlayer player) {
        Wielder wielder = Wielders.of(player);
        ItemStack awake = wielder == null ? ItemStack.EMPTY : wielder.sword();
        Set<SwordIdentity> homes = new HashSet<>();
        for (ItemStack stack : Wielders.storage(player)) {
            if (SwordStacks.isDisplay(stack)) {
                stack.setCount(0);
            } else if (settle(player, stack)) {
                SwordIdentity identity = SwordStacks.identity(stack);
                if (stack != awake && (identity.equals(SwordStacks.identity(awake)) || !homes.add(identity))) {
                    // Copied by a creative hand.
                    leave(stack);
                    continue;
                }
                Grips.refillUnlessLent(player, stack);
                SpiritLedger ledger = SpiritLedger.get(player.server);
                ledger.held(identity, Sighting.of(player, stack));
                if (player.onGround()) {
                    ledger.spirit().setLastPlace(identity.part(), GlobalPos.of(player.level().dimension(), player.blockPosition()));
                }
                Grips.tellWhatItKnows(player, ledger.spirit());
            }
        }
    }

    // -- Moving and leaving -----------------------------------------------------------------------------------------------

    /**
     * Whether this sword would keep what {@link #goOver} writes on it. If another mod wipes it off again, the spirit would live
     * nowhere, so this is asked first. Changes nothing: a copy of the sword is tried.
     */
    public static boolean keepsTheSpirit(ItemStack sword) {
        ItemStack trial = sword.copy();
        SwordIdentity identity = new SwordIdentity(Util.NIL_UUID, Hosts.partOf(trial), 0);
        inhabit(trial, identity);
        return identity.equals(SwordStacks.identity(trial)) && couldBe(identity, trial);
    }

    /**
     * The spirit leaves everything it lives in and has its home in this sword from now on. Only for {@code Grips}, which has
     * checked it all, and for whoever settles things after time was turned back; that one tells the hold ({@code Grips.becomes}).
     *
     * @param from its home so far, or the half of it that its holder has
     * @param to a sword it can live in ({@link Hosts#canHost}), or the broken one it lived in before; ask {@link #keepsTheSpirit} first
     */
    public static SwordIdentity goOver(MinecraftServer server, ItemStack from, ItemStack to) {
        SwordIdentity identity = SpiritLedger.get(server).moveIntoOne(SwordStacks.identity(from), Hosts.partOf(to));
        leave(from);
        inhabit(to, identity);
        GroundKeeper.findOutAll();
        return identity;
    }

    /**
     * The sword has broken, and the spirit lives on in both halves. Only for {@code Grips}, which has checked it all.
     *
     * @param hilt the stack that was the whole sword
     * @return what that one is from now on
     */
    public static SwordIdentity breakInTwo(MinecraftServer server, ItemStack hilt, ItemStack point) {
        SpiritRecord.Halves halves = SpiritLedger.get(server).breakInTwo();
        inhabit(hilt, halves.hilt());
        inhabit(point, halves.point());
        return halves.hilt();
    }

    /** Only for {@code Grips}, and after time was turned back: the stack says from now on what the ledger has given it. */
    public static void inhabit(ItemStack stack, SwordIdentity identity) {
        SwordStacks.write(stack, new Dwelling(Optional.of(identity), false));
    }

    /** Nothing of the spirit is left on the stack: it is the sword it was before, worn as it was then. */
    public static void leave(ItemStack stack) {
        SwordStacks.write(stack, null);
    }

    /**
     * The spirit leaves every sword and waits to be found again; it keeps what it has learnt. What cannot be reached now is found
     * out as soon as somebody meets it.
     *
     * @return false when it is nowhere already: nothing has happened
     */
    public static boolean goBack(MinecraftServer server) {
        SpiritLedger ledger = SpiritLedger.get(server);
        if (ledger.mayAppear()) {
            return false;
        }
        List<LivingEntity> carriers = new ArrayList<>(Grips.releaseAll(EndReason.WENT_BACK));
        carriers.addAll(server.getPlayerList().getPlayers());
        ledger.goBack();
        for (LivingEntity carrier : carriers) {
            Wielders.storage(carrier).forEach(stack -> settle(carrier, stack));
        }
        GroundKeeper.findOutAll();
        return true;
    }

    /** Both sides: another sword like this one, and nothing lives in it. */
    public static ItemStack plainCopyOf(ItemStack sword) {
        ItemStack copy = sword.copyWithCount(1);
        leave(copy);
        return copy;
    }

    /**
     * Both sides: the blade of a lent sword, to be asked what it does and never to be put anywhere. As long as a Stand has it, the
     * stack itself is an empty scabbard and answers for nothing.
     */
    public static ItemStack bladeOf(ItemStack lent) {
        ItemStack blade = plainCopyOf(lent);
        Hosts.kindOf(blade).setBare(blade, true);
        return blade;
    }

    /** What a Stand shows in its hand: the bare blade without the spirit, to be thrown away without loss. */
    public static ItemStack displayOf(ItemStack real) {
        ItemStack copy = real.copyWithCount(1);
        SwordStacks.makeDisplay(copy);
        Hosts.kindOf(copy).setBare(copy, true);
        return copy;
    }

    private static MinecraftServer server(Entity being) {
        MinecraftServer server = being.getServer();
        if (server == null || being.level().isClientSide()) {
            throw new IllegalStateException("The spirit comes and goes on the server only");
        }
        return server;
    }
}
