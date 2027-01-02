package rotp.addons.milagroman;

import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Unit;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;

/** What the curse does. Everything that changes whose the money is goes through here and is written into the {@link Ledger}. */
public final class Curse {
    /** How long money lies where the host has left it before it is back. */
    static final int LIES_TICKS = 60 * SharedConstants.TICKS_PER_SECOND;
    /** How long somebody else can keep it without destroying it. */
    static final int TAKEN_TICKS = 3 * MilagromanConfig.DAY_TICKS;
    /** A host who has been away for so long is free. */
    static final long AWAY_MILLIS = TimeUnit.DAYS.toMillis(7);
    static final double VILLAGER_RANGE_BLOCKS = 48.0;

    private static final int EFFECT_TICKS = 40;
    private static final int CRUSH_SOUND_TICKS = 40;
    private static final int SHOW_AGAIN_TICKS = 50;
    private static final String PLAYER_FILE_ENDING = ".dat";
    private static final Logger LOGGER = LogUtils.getLogger();

    private static long lastShown = -SHOW_AGAIN_TICKS;

    private Curse() {}

    static boolean isReal(ServerPlayer player) {
        return !(player instanceof FakePlayer) && !EntitySimulations.isSimulated(player);
    }

    /**
     * Whether another power keeps the curse from this player. It has no user, so nobody is answered or told anything.
     *
     * @param strikes true when it would come over them this very moment, which some powers have to pay for
     */
    static boolean isProof(ServerPlayer player, boolean strikes) {
        var query = new PowerEffectImmunity.Query(player, null, PowerClass.STAND, MilagromanAddon.id("curse"),
                PowerEffectImmunity.Kind.STATE, PowerEffectImmunity.Intent.HARMFUL, false, null);
        return (strikes ? PowerEffectImmunity.resolve(query) : PowerEffectImmunity.test(query)) != PowerEffectImmunity.Verdict.PASS;
    }

    @Nullable
    private static ServerPlayer online(MinecraftServer server, @Nullable UUID id) {
        return id == null ? null : server.getPlayerList().getPlayer(id);
    }

    // -- Who the host is -----------------------------------------------------------------------------------------------------

    /**
     * Makes this player the host. Whoever was it before is free at once.
     *
     * @param villager the cursed villager they have it from, if it was one
     * @param before   the hosts before them, the last one at the end
     */
    static void begin(ServerPlayer player, @Nullable UUID villager, List<UUID> before) {
        MinecraftServer server = player.server;
        List<UUID> chain = List.copyOf(before);
        release(server);
        Ledger ledger = Ledger.get(server);
        ledger.begin(player.getUUID(), player.getGameProfile().getName(), Ledger.time(server), villager, chain, player.getRandom());
        giveCopy(player, ledger);
        Traces.nothingLeft();
        sound(player, Content.CURSE_TRANSFER.get(), 1.0F, 0.8F);
        player.displayClientMessage(Component.translatable("message.milagroman.cursed"), false);
    }

    /** Ends the curse on whoever has it, and on a villager. All their money is gone. */
    static void release(MinecraftServer server) {
        Ledger ledger = Ledger.get(server);
        ServerPlayer host = online(server, ledger.host());
        long serial = ledger.serial();
        var outs = List.copyOf(ledger.outs);
        Villager villager = findVillager(server, ledger.villager);
        ledger.end();
        for (Ledger.Out out : outs) clear(server, new MoneyMark(serial, out.note), out);
        if (villager != null) villager.removeData(Content.CURSED_VILLAGER);
        if (host != null) setFree(host);
    }

    /**
     * A Stand nullification lifts the curse off the host it reaches, whoever nullifies, the host too, and off the cursed
     * villager. Nobody owns this curse, so nobody's side is asked for.
     */
    static void nullified(StandNullificationEvent.Others event) {
        MinecraftServer server = event.getLevel().getServer();
        Ledger ledger = Ledger.get(server);
        ServerPlayer host = online(server, ledger.host());
        if (isReachedBy(event, host)) release(server);
        Villager villager = findVillager(server, ledger.villager);
        if (isReachedBy(event, villager)) {
            ledger.villager = null;
            ledger.changed();
            villager.removeData(Content.CURSED_VILLAGER);
        }
    }

    private static boolean isReachedBy(StandNullificationEvent event, @Nullable LivingEntity body) {
        if (body == null || event.isContact() && !event.getContactBodies().contains(body)) return false;
        boolean freed = body == event.getCaster() || body == event.getTarget();
        return event.isInRange(body) && (freed || !event.isCaster(body));
    }

    /** What is left of the curse on a player who is not the host any more. */
    static void setFree(ServerPlayer player) {
        Hands.strip(player, mark -> true);
        player.removeData(Content.HOST_COPY);
        player.removeData(Content.BURIED_SINCE);
        player.displayClientMessage(Component.translatable("message.milagroman.lifted"), false);
    }

    static void giveCopy(ServerPlayer host, Ledger ledger) {
        host.setData(Content.HOST_COPY, ledger.copyForHost());
    }

    private static void clear(MinecraftServer server, MoneyMark mark, Ledger.Out out) {
        for (Place place : out.places) place.clear(server, mark);
        ServerPlayer taker = online(server, out.taker);
        if (taker != null) Hands.strip(taker, mark::equals);
    }

    /** The money passes from the host to whoever has destroyed it, and buries them. */
    private static void passDown(ServerPlayer taker, Ledger ledger) {
        var before = new ArrayList<>(ledger.above);
        before.add(ledger.host());
        int transfers = ledger.transfers;
        begin(taker, null, before);
        ledger.transfers = transfers + 1;
        Hands.strip(taker, mark -> true);
        burst(taker, ledger);
    }

    /** The host before has the money again. */
    private static void passUp(ServerPlayer former, Ledger ledger) {
        int[] inHand = new int[Money.KINDS];
        Hands.eachMoney(former, held -> {
            Money kind = Money.of(held.stack());
            if (ledger.isGood(Money.mark(held.stack()), kind)) inHand[kind.ordinal()] += held.stack().getCount();
            held.clear();
        });
        int transfers = ledger.transfers;
        begin(former, null, ledger.above.subList(0, ledger.above.size() - 1));
        ledger.transfers = transfers + 1;
        for (Money kind : Money.values()) putInBag(former, ledger, kind, inHand[kind.ordinal()]);
        ledger.changed();
    }

    /** The one way out for somebody who has nobody to pass the money to: a villager takes all of it, wherever it is, and has the curse. */
    static void passToVillager(ServerPlayer host, Villager villager) {
        release(host.server);
        Traces.nothingLeft();
        curseVillager(host.server, villager);
        sound(host, Content.CURSE_TRANSFER.get(), 1.0F, 0.8F);
    }

    /**
     * Whether nobody but this player has ever been in this world. The game keeps a file of everybody who was, also of guests
     * over the local network and in worlds from before this rule. Files under a name the world's own host had before are theirs.
     */
    static boolean hasNeverHadASecondPlayer(MinecraftServer server, UUID player) {
        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            if (isReal(other) && !other.getUUID().equals(player)) return false;
        }
        Path folder = server.getWorldPath(LevelResource.PLAYER_DATA_DIR);
        if (!Files.isDirectory(folder)) return true;
        var own = new HashSet<String>();
        own.add(player + PLAYER_FILE_ENDING);
        Ledger.get(server).formerIds().forEach(id -> own.add(id + PLAYER_FILE_ENDING));
        try (var files = Files.newDirectoryStream(folder, "*" + PLAYER_FILE_ENDING)) {
            for (Path file : files) {
                if (!own.contains(file.getFileName().toString())) return false;
            }
            return true;
        } catch (IOException | DirectoryIteratorException unreadable) {
            LOGGER.warn("Milagro Man cannot tell who has been in this world; the curse stays with its host", unreadable);
            return false;
        }
    }

    // -- Every tick of the host ----------------------------------------------------------------------------------------------

    static void tick(ServerPlayer player) {
        Ledger ledger = Ledger.get(player.server);
        if (!ledger.isHost(player.getUUID()) || !player.isAlive() || !isReal(player)) return;
        count(player, ledger);
        if (isProof(player, false)) {
            player.removeData(Content.BURIED_SINCE);
        } else if (!player.serverLevel().getData(ModDataAttachmentTypes.TIME_STOP.get()).isTimeStopped(player)) {
            long now = Ledger.time(player.server);
            comeBack(player, ledger, now);
            // Looking for the money can have found it with the one before, who has the curse again then.
            if (!ledger.isHost(player.getUUID())) return;
            grow(player, ledger, now);
            bury(player, ledger);
        }
        if (ledger.copyIsOld) giveCopy(player, ledger);
    }

    /**
     * Counts the money in the host's hands against the ledger. What is missing has gone somewhere, no matter how: it becomes
     * an {@link Ledger.Out} under the number the bag had, and the bag gets a new one. What is too much was copied and goes.
     */
    static void count(ServerPlayer host, Ledger ledger) {
        count(host, ledger, false);
    }

    /** @param blownUp whether what is missing was blown up in their hands and has not gone anywhere */
    private static void count(ServerPlayer host, Ledger ledger, boolean blownUp) {
        int[] have = new int[Money.KINDS];
        boolean[] changed = {false};
        Hands.eachMoney(host, held -> {
            ItemStack stack = held.stack();
            MoneyMark mark = Money.mark(stack);
            Money kind = Money.of(stack);
            if (kind == null) {
                // Something else has the mark, by a command or another mod: it keeps what it is.
                stack.remove(Content.MARK);
                return;
            }
            if (mark.isOwnerless()) {
                ledger.bag[kind.ordinal()] += stack.getCount();
                stack.set(Content.MARK, ledger.bagMark());
                changed[0] = true;
            } else if (mark.serial() != ledger.serial()) {
                held.clear();
                return;
            } else if (mark.note() != ledger.bagNote) {
                Ledger.Out out = ledger.out(mark.note(), kind);
                if (out == null) {
                    held.clear();
                    return;
                }
                int back = Math.min(stack.getCount(), out.count);
                ledger.take(out, back);
                ledger.bag[kind.ordinal()] += back;
                stack.setCount(back);
                stack.set(Content.MARK, ledger.bagMark());
                changed[0] = true;
            }
            have[kind.ordinal()] += stack.getCount();
        });

        boolean missing = false;
        for (Money kind : Money.values()) {
            int surplus = have[kind.ordinal()] - ledger.bag[kind.ordinal()];
            if (surplus > 0) {
                trim(host, ledger, kind, surplus);
                have[kind.ordinal()] -= surplus;
            }
            missing |= surplus < 0;
        }
        if (missing) {
            boolean destroyed = blownUp && !Traces.hasLoose() && host.containerMenu == host.inventoryMenu;
            leave(host, ledger, have, destroyed);
            if (destroyed) burst(host, ledger);
        } else {
            Traces.nothingLeft();
        }
        if (changed[0] || missing) ledger.changed();
    }

    private static void leave(ServerPlayer host, Ledger ledger, int[] have, boolean destroyed) {
        int note = ledger.bagNote;
        MoneyMark old = ledger.bagMark();
        ledger.bagNote = ledger.nextNote();
        Hands.eachMoney(host, held -> {
            if (old.equals(Money.mark(held.stack()))) held.stack().set(Content.MARK, ledger.bagMark());
        });
        List<Place> places = Traces.gather(host);
        long due = Ledger.time(host.server) + LIES_TICKS;
        for (Money kind : Money.values()) {
            int gone = ledger.bag[kind.ordinal()] - have[kind.ordinal()];
            if (gone > 0 && !destroyed) ledger.outs.add(new Ledger.Out(note, kind, gone, due, true, null, places));
        }
        ledger.bag = have;
    }

    private static void trim(ServerPlayer host, Ledger ledger, Money kind, int surplus) {
        int[] left = {surplus};
        Hands.eachMoney(host, held -> {
            ItemStack stack = held.stack();
            if (left[0] <= 0 || Money.of(stack) != kind || !ledger.bagMark().equals(Money.mark(stack))) return;
            int off = Math.min(left[0], stack.getCount());
            left[0] -= off;
            if (off == stack.getCount()) held.clear();
            else stack.shrink(off);
        });
    }

    private static void comeBack(ServerPlayer host, Ledger ledger, long now) {
        if (ledger.outs.stream().noneMatch(out -> out.due <= now)) return;
        // Some Stands put a thing straight into a bag and nobody picks it up: that is found here, before it is fetched back.
        for (ServerPlayer other : List.copyOf(host.server.getPlayerList().getPlayers())) claim(other);
        if (!ledger.isHost(host.getUUID())) return;
        int[] sums = new int[Money.KINDS];
        int[] growing = new int[Money.KINDS];
        boolean any = false;
        for (Ledger.Out out : List.copyOf(ledger.outs)) {
            if (out.due > now) continue;
            ledger.outs.remove(out);
            clear(host.server, new MoneyMark(ledger.serial(), out.note), out);
            sums[out.kind.ordinal()] += out.count;
            if (out.grows) growing[out.kind.ordinal()] += out.count;
            any = true;
        }
        if (!any) return;
        int[] interest = Money.interestOn(growing);
        boolean came = false;
        for (Money kind : Money.values()) {
            int sum = sums[kind.ordinal()] + interest[kind.ordinal()];
            int left = putInBag(host, ledger, kind, sum);
            came |= left < sum;
            if (left > 0) ledger.outs.add(new Ledger.Out(ledger.nextNote(), kind, left, now + LIES_TICKS, false, null, List.of()));
        }
        if (came) sound(host, Content.MONEY_RETURN.get(), 0.8F, 1.0F);
        ledger.changed();
    }

    /** @return what has found no room */
    static int putInBag(ServerPlayer host, Ledger ledger, Money kind, int count) {
        if (count <= 0) return 0;
        var inventory = host.getInventory();
        ItemStack pattern = kind.stack(1, ledger.bagMark());
        int left = count;
        for (int i = 0; i < inventory.getContainerSize() && left > 0; i++) {
            ItemStack there = inventory.getItem(i);
            if (ItemStack.isSameItemSameComponents(there, pattern)) {
                int more = Math.min(left, there.getMaxStackSize() - there.getCount());
                there.grow(more);
                left -= more;
            }
        }
        for (int i = 0; i < inventory.items.size() && left > 0; i++) {
            if (inventory.getItem(i).isEmpty()) {
                int more = Math.min(left, kind.maxStack());
                inventory.setItem(i, pattern.copyWithCount(more));
                left -= more;
            }
        }
        ledger.bag[kind.ordinal()] += count - left;
        return left;
    }

    // -- Growing and bursting -------------------------------------------------------------------------------------------------

    /** The money of the place the player is in. */
    static Money localKind(Level level) {
        return level.dimension() == Level.NETHER ? Money.INGOT : Money.EMERALD;
    }

    private static void grow(ServerPlayer host, Ledger ledger, long now) {
        if (now - ledger.lastGrowth < MilagromanConfig.dupeIntervalTicks()) return;
        ledger.lastGrowth = now;
        ledger.changed();
        growNow(host, ledger);
    }

    /** One or two full stacks into free places. @return how many */
    static int growNow(ServerPlayer host, Ledger ledger) {
        var free = freePlaces(host);
        int stacks = Math.min(free.size(), 1 + host.getRandom().nextInt(2));
        for (int i = 0; i < stacks; i++) {
            fill(host, ledger, free.remove(host.getRandom().nextInt(free.size())));
        }
        if (stacks > 0) {
            ledger.changed();
            sound(host, Content.MONEY_APPEAR.get(), 0.8F, 0.9F + host.getRandom().nextFloat() * 0.2F);
            show(host);
        }
        return stacks;
    }

    /** Destroyed money is back at once, as a full stack in every free place. */
    private static void burst(ServerPlayer host, Ledger ledger) {
        for (int place : freePlaces(host)) fill(host, ledger, place);
        ledger.changed();
        sound(host, Content.MONEY_TEAR.get(), 1.0F, 1.0F);
        long now = Ledger.time(host.server);
        if (now - lastShown >= SHOW_AGAIN_TICKS || now < lastShown) show(host);
    }

    private static List<Integer> freePlaces(ServerPlayer player) {
        var free = new ArrayList<Integer>();
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (inventory.getItem(i).isEmpty()) free.add(i);
        }
        return free;
    }

    private static void fill(ServerPlayer host, Ledger ledger, int place) {
        Money kind = localKind(host.level());
        host.getInventory().setItem(place, kind.stack(kind.maxStack(), ledger.bagMark()));
        ledger.bag[kind.ordinal()] += kind.maxStack();
    }

    static void show(ServerPlayer host) {
        lastShown = Ledger.time(host.server);
        PacketDistributor.sendToPlayer(host, ShowPayload.INSTANCE);
        MilagroSpirit.appearBeside(host);
    }

    // -- Buried ---------------------------------------------------------------------------------------------------------------

    private static void bury(ServerPlayer host, Ledger ledger) {
        boolean buried = isBuried(host, ledger);
        if (buried != host.hasData(Content.BURIED_SINCE)) {
            if (buried) host.setData(Content.BURIED_SINCE, host.level().getGameTime());
            else host.removeData(Content.BURIED_SINCE);
        }
        if (!buried || host.tickCount % SharedConstants.TICKS_PER_SECOND != 0) return;
        host.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, EFFECT_TICKS, 1, false, false, true));
        host.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, EFFECT_TICKS, 1, false, false, true));
        host.hurt(host.damageSources().source(Content.BURIAL), MilagromanConfig.BURIAL_DAMAGE.get().floatValue());
        if (host.tickCount % CRUSH_SOUND_TICKS == 0) sound(host, Content.MONEY_CRUSH.get(), 0.6F, 0.7F);
    }

    private static boolean isBuried(ServerPlayer host, Ledger ledger) {
        boolean hasMoney = false;
        for (int count : ledger.bag) hasMoney |= count > 0;
        if (!hasMoney || host.isSpectator()) return false;
        var inventory = host.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (inventory.getItem(i).isEmpty()) return false;
        }
        return true;
    }

    // -- Destroying -----------------------------------------------------------------------------------------------------------

    /**
     * Cursed money was used up in any way that is not a trade, or burnt. It multiplies on whoever had it last.
     *
     * @param by who has done it with their own hands, null if it was fire or something of the kind
     */
    public static void destroyed(MinecraftServer server, ItemStack money, @Nullable ServerPlayer by) {
        Ledger ledger = Ledger.get(server);
        MoneyMark mark = Money.mark(money);
        Money kind = Money.of(money);
        if (!ledger.isGood(mark, kind)) return;
        boolean fromBag = mark.note() == ledger.bagNote;
        Ledger.Out out = fromBag ? null : ledger.out(mark.note(), kind);
        UUID last = by != null ? by.getUUID() : out != null && out.taker != null ? out.taker : ledger.host();
        ServerPlayer player = online(server, last);
        // Whoever has left cannot be buried. The money is not gone then, it only comes back.
        if (player == null || !isReal(player)) return;
        boolean hosts = ledger.isHost(last);
        if (!hosts && !MilagromanConfig.PASSES_TO_PLAYERS.get() || isProof(player, !hosts)) {
            // What the host themself has destroyed is found missing at the next count and comes back later.
            if (out != null) hasten(ledger, out);
            return;
        }
        if (fromBag) ledger.bag[kind.ordinal()] -= Math.min(money.getCount(), ledger.bag[kind.ordinal()]);
        else ledger.take(out, money.getCount());
        if (hosts) burst(player, ledger);
        else passDown(player, ledger);
    }

    /**
     * An explosion has begun exactly where this player stands, as Killer Queen's do when the bomb is a thing they carry. She
     * takes the thing out of their hands first, so what is missing at this moment was the bomb.
     */
    static void explosionAt(ServerPlayer carrier) {
        Ledger ledger = Ledger.get(carrier.server);
        if (ledger.host() == null || !carrier.isAlive() || !isReal(carrier)) return;
        if (ledger.isHost(carrier.getUUID())) {
            count(carrier, ledger, !isProof(carrier, false));
            return;
        }
        if (carrier.containerMenu != carrier.inventoryMenu) return;
        for (Ledger.Out out : List.copyOf(ledger.outs)) {
            // With a place noted they have put some of it down themselves, and what is missing may lie there.
            if (!carrier.getUUID().equals(out.taker) || !out.places.isEmpty()) continue;
            var mark = new MoneyMark(ledger.serial(), out.note);
            int[] missing = {out.count};
            Hands.eachMoney(carrier, held -> {
                if (mark.equals(Money.mark(held.stack())) && Money.of(held.stack()) == out.kind) missing[0] -= held.stack().getCount();
            });
            if (missing[0] > 0) {
                destroyed(carrier.server, out.kind.stack(missing[0], mark), carrier);
                return;
            }
        }
    }

    private static void hasten(Ledger ledger, Ledger.Out out) {
        ledger.outs.remove(out);
        ledger.outs.add(out.dueAt(0));
        ledger.changed();
    }

    // -- Other people's hands -------------------------------------------------------------------------------------------------

    /** Looks at what cursed money somebody who is not the host has now, and writes down that they have it. */
    static void claim(ServerPlayer player) {
        Ledger ledger = Ledger.get(player.server);
        if (!ledger.knowsMoney() || ledger.isHost(player.getUUID()) || !isReal(player)) return;
        boolean[] has = {false};
        Hands.eachMoney(player, held -> has[0] = true);
        if (!has[0]) return;
        // What the host has put down in this very tick is not written down yet.
        ServerPlayer host = online(player.server, ledger.host());
        if (host != null) count(host, ledger);

        boolean former = !ledger.above.isEmpty() && ledger.above.getLast().equals(player.getUUID())
                && MilagromanConfig.PASSES_TO_PLAYERS.get() && !isProof(player, true);
        boolean[] good = {false};
        long due = Ledger.time(player.server) + TAKEN_TICKS;
        Hands.eachMoney(player, held -> {
            ItemStack stack = held.stack();
            MoneyMark mark = Money.mark(stack);
            Money kind = Money.of(stack);
            Ledger.Out out = kind == null || mark.serial() != ledger.serial() ? null : ledger.out(mark.note(), kind);
            if (ledger.host() == null || out == null) {
                held.clear();
                return;
            }
            good[0] = true;
            if (former || player.getUUID().equals(out.taker)) return;
            int taken = Math.min(stack.getCount(), out.count);
            ledger.take(out, taken);
            Ledger.Out theirs = ledger.outs.stream().filter(o -> player.getUUID().equals(o.taker) && o.kind == kind).findFirst().orElse(null);
            if (theirs == null) {
                theirs = new Ledger.Out(ledger.nextNote(), kind, taken, due, true, player.getUUID(), List.of());
                ledger.outs.add(theirs);
            } else {
                theirs.count += taken;
            }
            stack.setCount(taken);
            stack.set(Content.MARK, new MoneyMark(ledger.serial(), theirs.note));
        });
        if (!good[0]) return;
        ledger.changed();
        if (former) passUp(player, ledger);
    }

    /** They have died or left: what they had taken goes back to the host. */
    static void letGo(ServerPlayer player) {
        Ledger ledger = Ledger.get(player.server);
        if (!ledger.knowsMoney() || ledger.isHost(player.getUUID())) return;
        Hands.strip(player, mark -> true);
        for (Ledger.Out out : List.copyOf(ledger.outs)) {
            if (player.getUUID().equals(out.taker)) hasten(ledger, out);
        }
    }

    /** The host is dead: the money falls apart, one piece of it stays behind and the curse with them. */
    static void died(ServerPlayer host, Ledger ledger, Consumer<ItemEntity> drops) {
        Money first = Money.of(Hands.strip(host, mark -> true));
        Money kind = first != null ? first : localKind(host.level());
        ledger.bag = new int[Money.KINDS];
        Traces.nothingLeft();
        var out = new Ledger.Out(ledger.nextNote(), kind, 1, Ledger.time(host.server) + LIES_TICKS, true, null, List.of());
        ledger.outs.add(out);
        ledger.changed();
        host.removeData(Content.BURIED_SINCE);
        giveCopy(host, ledger);
        var piece = new ItemEntity(host.level(), host.getX(), host.getY(), host.getZ(),
                kind.stack(1, new MoneyMark(ledger.serial(), out.note)));
        piece.setPickUpDelay(SharedConstants.TICKS_PER_SECOND);
        drops.accept(piece);
    }

    // -- The cursed villager and the clock --------------------------------------------------------------------------------------

    /** Once a minute, for the whole server. */
    static void everyMinute(MinecraftServer server) {
        Ledger ledger = Ledger.get(server);
        if (ledger.host() != null) {
            long now = System.currentTimeMillis();
            if (online(server, ledger.host()) != null) {
                ledger.lastSeenMillis = now;
                ledger.setDirty();
            } else if (now - ledger.lastSeenMillis >= AWAY_MILLIS) {
                release(server);
            }
            return;
        }
        if (server.overworld().getRandom().nextInt(100) < MilagromanConfig.VILLAGER_CURSE_PERCENT.get()) curseVillagerNearSomebody(server);
    }

    static void curseVillagerNearSomebody(MinecraftServer server) {
        Ledger ledger = Ledger.get(server);
        if (findVillager(server, ledger.villager) != null) return;
        var near = new ArrayList<Villager>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.isSpectator() || !isReal(player)) continue;
            for (Villager villager : player.level().getEntitiesOfClass(Villager.class,
                    player.getBoundingBox().inflate(VILLAGER_RANGE_BLOCKS), Curse::canBeCursed)) {
                if (!near.contains(villager)) near.add(villager);
            }
        }
        if (!near.isEmpty()) curseVillager(server, near.get(server.overworld().getRandom().nextInt(near.size())));
    }

    static boolean canBeCursed(Villager villager) {
        VillagerProfession profession = villager.getVillagerData().getProfession();
        return villager.isAlive() && !villager.isBaby() && profession != VillagerProfession.NONE && profession != VillagerProfession.NITWIT;
    }

    /** This villager is the cursed one now, and no other. */
    static void curseVillager(MinecraftServer server, Villager villager) {
        Ledger ledger = Ledger.get(server);
        Villager before = findVillager(server, ledger.villager);
        if (before != null) before.removeData(Content.CURSED_VILLAGER);
        ledger.villager = villager.getUUID();
        ledger.changed();
        villager.setData(Content.CURSED_VILLAGER, Unit.INSTANCE);
    }

    @Nullable
    static Villager findVillager(MinecraftServer server, @Nullable UUID id) {
        if (id == null) return null;
        for (ServerLevel level : server.getAllLevels()) {
            Entity found = level.getEntity(id);
            if (found instanceof Villager villager) return villager;
        }
        return null;
    }

    static void sound(ServerPlayer at, SoundEvent sound, float volume, float pitch) {
        at.level().playSound(null, at.getX(), at.getY(), at.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
    }

    static void forgetServer() {
        lastShown = -SHOW_AGAIN_TICKS;
        Traces.forgetAll();
        MilagromanConfig.setCommandInterval(0);
    }
}
