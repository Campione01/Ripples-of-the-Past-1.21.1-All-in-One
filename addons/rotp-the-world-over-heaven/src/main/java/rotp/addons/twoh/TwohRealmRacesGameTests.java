package rotp.addons.twoh;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.TwohRealmFormsGameTests.Arena;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.net.RaceOverwritePayloads.Action;
import rotp.addons.twoh.net.RaceOverwritePayloads.Phase;
import rotp.addons.twoh.net.RaceOverwritePayloads.Request;
import rotp.addons.twoh.net.RaceOverwritePayloads.Status;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.race.ArenaBound;
import rotp.addons.twoh.overwrite.race.RaceArchives;
import rotp.addons.twoh.overwrite.race.RaceArchives.Rewrite;
import rotp.addons.twoh.overwrite.race.RaceChange;
import rotp.addons.twoh.overwrite.race.RaceJobs;
import rotp.addons.twoh.overwrite.race.RaceOverwrites.Code;
import rotp.addons.twoh.overwrite.race.RaceWeaknesses;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteAct;
import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.api.playerpower.PlayerPowerTransitions;
import rotp.core.api.stand.ZeroingEvent;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.mechanics.CoreWeaknesses;
import rotp.core.powersystem.PowerClass;

/** Another race and a weakness taken away in his own Dark Dimension cost a tenth and end with it, unless he wants them to last. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohRealmRacesGameTests {
    private static final ResourceLocation HUMAN = RaceChange.HUMAN;
    private static final ResourceLocation VAMPIRE = ResourceLocation.parse("jojo_ripples:vampirism");
    private static final ResourceLocation PILLAR = ResourceLocation.parse("jojo_ripples:pillarman");
    private static final RaceJobs.Edit RACE_BACK = new RaceJobs.RestoreRace();
    private static final RaceJobs.Edit WEAKNESS_BACK = new RaceJobs.RestoreWeakness(CoreWeaknesses.HAMON);

    private TwohRealmRacesGameTests() {}

    @GameTest(template = "empty", batch = "twoh_realm_races", timeoutTicks = 300)
    public static void whatHeWritesOnARaceInHisDarkDimensionEndsWithIt(GameTestHelper helper) throws IOException {
        var arena = new Arena(helper);
        var page = new Page(helper, arena);
        var author = arena.author();
        var once = arena.being(EntityType.VILLAGER, 2);
        var covered = arena.being(EntityType.VILLAGER, 3);
        var lasting = arena.being(EntityType.VILLAGER, 4);
        var hidden = arena.being(EntityType.VILLAGER, 5);
        page.write(once, race(HUMAN, VAMPIRE), false);
        page.write(covered, race(HUMAN, VAMPIRE), true);
        page.write(covered, race(VAMPIRE, PILLAR), false);
        page.write(lasting, race(HUMAN, VAMPIRE), false);
        page.write(lasting, race(VAMPIRE, PILLAR), true);
        page.write(hidden, race(HUMAN, VAMPIRE), false);

        var weakOnce = arena.being(EntityType.ZOMBIE, 6);
        var weakCovered = arena.being(EntityType.ZOMBIE, 7);
        var weakLasting = arena.being(EntityType.ZOMBIE, 8);
        page.write(weakOnce, weakness(CoreWeaknesses.FULL), false);
        page.write(weakCovered, weakness(CoreWeaknesses.HALF), true);
        page.write(weakCovered, weakness(CoreWeaknesses.FULL), false);
        page.write(weakLasting, weakness(CoreWeaknesses.HALF), false);
        page.write(weakLasting, weakness(CoreWeaknesses.FULL), true);

        // What he makes of himself he speaks first.
        var himself = race(HUMAN, VAMPIRE).apply(false);
        long price = page.price(author, himself);
        long souls = TwohSoulEnergy.get(author);
        page.send(author, Action.ARM, himself, price);
        helper.runAfterDelay(SelfOverwriteAct.LONG.chargeTicks() + 1, () -> {
            page.ended(arena.owner.drain(Status.class));
            helper.assertValueEqual(souls - TwohSoulEnergy.get(author), price, "What he paid for his own race");
            page.race(author, VAMPIRE, true);
            var blocker = PlayerPowerTransitions.registerExchangeBlocker(TheWorldOverHeavenAddon.id("test_realm_race"),
                    being -> being.getUUID().equals(hidden.getUUID()));
            arena.closed(() -> {
                page.race(author, HUMAN, false);
                page.race(once, HUMAN, false);
                page.race(covered, VAMPIRE, true);
                page.race(lasting, PILLAR, true);
                page.race(hidden, VAMPIRE, true);
                page.weaknesses(weakOnce, Map.of(), false);
                page.weaknesses(weakCovered, Map.of(CoreWeaknesses.HAMON, CoreWeaknesses.HALF), true);
                page.weaknesses(weakLasting, Map.of(CoreWeaknesses.HAMON, CoreWeaknesses.FULL), true);
                blocker.close();
                for (var kept : List.of(covered, lasting)) {
                    page.undo(kept, RACE_BACK);
                    page.race(kept, HUMAN, false);
                }
                for (var kept : List.of(weakCovered, weakLasting)) {
                    page.undo(kept, WEAKNESS_BACK);
                    page.weaknesses(kept, Map.of(), false);
                }
            }).thenWaitUntil(() -> page.race(hidden, HUMAN, false)).thenSucceed();
        });
    }

    /**
     * A guest has changed a race for good and the owner of the arena has changed it once more until the arena closes. Each of the three
     * comes home with both on him, because his race could not be given back at the close, and returns to zero with one part of the Corpse.
     */
    @GameTest(template = "empty", batch = "twoh_realm_races_zeroing", timeoutTicks = 300)
    public static void aReturnToZeroAsksTheWriterOfEachChange(GameTestHelper helper) throws IOException {
        var arena = new Arena(helper);
        var page = new Page(helper, arena);
        var guest = new TwohMockPlayer(helper);
        PowerClass.STAND.attachGet(guest).setStand(TheWorldOverHeavenAddon.TWOH.get());
        TwohMaterialAreaRuntimeGameTests.giveFullCorpse(guest);
        TwohSoulEnergy.set(guest, 1_000_000);
        guest.setServerLevel(arena.realm);
        guest.setPos(arena.author().position());
        var strongGuest = arena.being(EntityType.VILLAGER, 2);
        var strongOwner = arena.being(EntityType.VILLAGER, 3);
        var bothWeak = arena.being(EntityType.VILLAGER, 4);
        var beings = List.of(strongGuest, strongOwner, bothWeak);
        var guestsChanges = new HashMap<LivingEntity, Optional<Rewrite>>();
        for (var being : beings) {
            var order = new RaceChange.Order(HUMAN, VAMPIRE);
            helper.assertTrue(OverwriteMarks.contact(guest, being), "The guest could not mark " + being);
            helper.assertValueEqual(RaceChange.release(guest, being, order, RaceChange.preview(guest, being, order)), Code.OK,
                    "The guest's change");
            guestsChanges.put(being, page.written(being));
        }
        guest.setServerLevel(arena.level);
        arena.level.addNewPlayer(guest);

        // Later than the guest: each change has its own moment.
        helper.runAfterDelay(2, () -> {
            beings.forEach(being -> page.write(being, race(VAMPIRE, PILLAR), false));
            var held = beings.stream().map(Entity::getUUID).toList();
            var blocker = PlayerPowerTransitions.registerExchangeBlocker(TheWorldOverHeavenAddon.id("test_realm_race_zeroing"),
                    being -> held.contains(being.getUUID()));
            arena.closed(() -> {
                blocker.close();
                beings.forEach(being -> page.race(being, PILLAR, true));

                page.returnToZero(strongGuest, guest, 2, 0);
                page.race(strongGuest, VAMPIRE, false);
                helper.assertValueEqual(page.written(strongGuest), guestsChanges.get(strongGuest), "Of the guest's change when the owner's fell");

                page.returnToZero(strongOwner, guest, 0, 2);
                page.race(strongOwner, PILLAR, true);
                helper.assertValueEqual(page.written(strongOwner).flatMap(Rewrite::arena).flatMap(ArenaBound::covered),
                        guestsChanges.get(strongOwner), "Of the guest's change under the owner's");

                page.returnToZero(bothWeak, guest, 0, 0);
                page.race(bothWeak, HUMAN, false);
                helper.assertValueEqual(page.written(bothWeak), Optional.empty(), "What is left of the two changes");
            }).thenWaitUntil(() -> page.race(strongOwner, VAMPIRE, false)).thenExecute(() -> {
                helper.assertValueEqual(page.written(strongOwner), guestsChanges.get(strongOwner), "Of the guest's change when the owner's was over");
                page.returnToZero(strongOwner, guest, 0, 2);
                page.race(strongOwner, HUMAN, false);
            }).thenSucceed();
        });
    }

    /** The change with his answer: whether it is to last. */
    private static Function<Boolean, RaceJobs.Edit> race(ResourceLocation from, ResourceLocation to) {
        return lasting -> new RaceJobs.Swap(new RaceChange.Order(from, to, false, 1, PillarmanMode.NONE, lasting));
    }

    private static Function<Boolean, RaceJobs.Edit> weakness(ResourceLocation grade) {
        return lasting -> new RaceJobs.Suppress(new RaceWeaknesses.Order(CoreWeaknesses.HAMON, grade, lasting));
    }

    /** His page, asked and pressed as his client does it. */
    private record Page(GameTestHelper helper, Arena arena) {
        /** He pays what he is shown: the whole price, a tenth of it if the change ends with the arena. */
        void write(LivingEntity target, Function<Boolean, RaceJobs.Edit> change, boolean lasting) {
            long whole = price(target, change.apply(true));
            long shown = price(target, change.apply(lasting));
            helper.assertTrue(whole > 10 && shown == (lasting ? whole : (whole + 9) / 10),
                    change.apply(lasting) + " costs " + shown + " of " + whole + " souls");
            long souls = TwohSoulEnergy.get(arena.author());
            ended(send(target, Action.ARM, change.apply(lasting), shown));
            helper.assertValueEqual(souls - TwohSoulEnergy.get(arena.author()), shown, "What he paid for " + change.apply(lasting));
        }

        void undo(LivingEntity target, RaceJobs.Edit restore) {
            ended(send(now(target), Action.ARM, restore, 0));
        }

        long price(LivingEntity target, RaceJobs.Edit edit) {
            var told = send(target, Action.PREVIEW, edit, -1);
            helper.assertTrue(told.size() == 1 && told.getFirst().code() == Code.OK, "The price of " + edit + ": " + told);
            return told.getFirst().souls();
        }

        private void ended(List<Status> told) {
            helper.assertTrue(told.size() == 1 && told.getFirst().phase() == Phase.END && told.getFirst().code() == Code.OK, "The answer: " + told);
        }

        List<Status> send(LivingEntity target, Action action, RaceJobs.Edit edit, long shown) {
            var author = arena.author();
            helper.assertTrue(target == author || OverwriteMarks.contact(author, target), "Could not mark " + target);
            var page = arena.page();
            var row = target == author ? new TargetRef(TargetKind.SELF, -1) : new TargetRef(TargetKind.MARK, page.marks().stream()
                    .filter(mark -> mark.entityId() == target.getId()).findFirst().orElseThrow().row());
            var state = TwohOverwriteRuntime.state(author);
            state.acceptedRequests.clear();
            state.acceptedQuestions.clear();
            var bytes = new FriendlyByteBuf(Unpooled.buffer());
            try {
                Request.STREAM_CODEC.encode(bytes, new Request(page.nonce(), row, action, edit, null, shown));
                NetworkRegistry.handleModdedPayload(author.connection, new ServerboundCustomPayloadPacket(Request.STREAM_CODEC.decode(bytes)));
            } finally {
                bytes.release();
            }
            return arena.owner.drain(Status.class);
        }

        /** The body it has now; at home that is another object. */
        private LivingEntity now(LivingEntity being) {
            if (arena.author().getUUID().equals(being.getUUID())) return arena.author();
            helper.assertTrue(arena.author().serverLevel().getEntity(being.getUUID()) instanceof LivingEntity, "It is not where he is: " + being);
            return (LivingEntity) arena.author().serverLevel().getEntity(being.getUUID());
        }

        /** With one part of the Corpse against so many of the guest's and of the owner's. */
        void returnToZero(LivingEntity being, ServerPlayer guest, int guestsParts, int ownersParts) {
            TwohMockPlayer.holdParts(guest, guestsParts);
            TwohMockPlayer.holdParts(arena.author(), ownersParts);
            TwohMockPlayer.holdParts(now(being), 1);
            ZeroingEvent.post(now(being), arena.level, now(being).getBoundingBox(), false);
        }

        Optional<Rewrite> written(LivingEntity being) {
            return RaceArchives.get(arena.server).view(being.getUUID()).rewrite();
        }

        void race(LivingEntity being, ResourceLocation race, boolean undoable) {
            var view = RaceJobs.view(arena.author(), now(being));
            helper.assertValueEqual(view.current(), race, "The race of " + being);
            helper.assertValueEqual(view.restores(), undoable ? List.of(RACE_BACK) : List.of(), "What he can undo on " + being);
        }

        void weaknesses(LivingEntity being, Map<ResourceLocation, ResourceLocation> taken, boolean undoable) {
            helper.assertValueEqual(EntityWeaknesses.recorded(now(being)), taken, "The weaknesses taken from " + being);
            helper.assertValueEqual(RaceJobs.view(arena.author(), now(being)).restores(), undoable ? List.of(WEAKNESS_BACK) : List.of(),
                    "What he can undo on " + being);
        }
    }
}
