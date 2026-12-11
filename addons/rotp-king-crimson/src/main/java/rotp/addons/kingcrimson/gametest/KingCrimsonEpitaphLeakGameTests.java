package rotp.addons.kingcrimson.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Unit;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.epitaph.EpitaphEnd;
import rotp.addons.kingcrimson.epitaph.EpitaphSession;
import rotp.addons.kingcrimson.epitaph.record.ActorKey;
import rotp.addons.kingcrimson.epitaph.record.EpitaphRecord;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp;
import rotp.addons.kingcrimson.epitaph.replay.OpExecutor;
import rotp.addons.kingcrimson.epitaph.sandbox.EpitaphSandbox;
import rotp.addons.kingcrimson.epitaph.sandbox.PhantomFactory;
import rotp.core.api.simulation.EntitySimulations;

/**
 * Stop 33c, the leak detector of the room: each kind of leak is logged once with whose code it was; a task deferred to
 * the server and data attached to something real are caught while a room is sealed; and a full-form replay that takes
 * a body, or an effect of it, with no death or hit of the room behind it is warned of and carried out all the same. Stop 34:
 * a copy counts as simulated from before it reads its saved data.
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonEpitaphLeakGameTests {
    private static final String OWNER = KingCrimsonEpitaphLeakGameTests.class.getName();

    private KingCrimsonEpitaphLeakGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 100, batch = "kc_s33c_leak_kinds")
    public static void eachKindOfLeakIsLoggedOnceWithWhoseCodeItWas(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-s33c-kinds", 2, 12, 6);
        fixture.userKeepsControl();
        ServerLevel level = fixture.level;
        Zombie zombie = fixture.mob(EntityType.ZOMBIE, 8.5D, 2.5D);
        zombie.setNoAi(true);
        helper.runAfterDelay(5, () -> fixture.guarded(() -> {
            EpitaphSession session = fixture.predict(zombie);
            SavedData sequences = level.getRandomSequences();
            SavedData raids = level.getRaids();
            boolean sequencesDirty = sequences.isDirty();
            boolean raidsDirty = raids.isDirty();
            int before = EpitaphSandbox.leaks();
            List<String> known = EpitaphSandbox.leakKinds();
            EpitaphSandbox.enter(session.room(), EpitaphSandbox.Mode.SEALED);
            try {
                sequences.setDirty();
                sequences.setDirty();
                raids.setDirty();
            }
            finally {
                EpitaphSandbox.exit();
                sequences.setDirty(sequencesDirty);
                raids.setDirty(raidsDirty);
            }
            session.end(EpitaphEnd.CANCELLED);
            List<String> kinds = new ArrayList<>(EpitaphSandbox.leakKinds());
            kinds.removeAll(known);
            fixture.rule(EpitaphSandbox.leaks() - before == 3, "three dirty marks of room code counted as "
                    + (EpitaphSandbox.leaks() - before) + " leaks");
            fixture.rule(kinds.size() == 2 && kinds.stream().anyMatch(kind -> kind.contains(".RandomSequences"))
                    && kinds.stream().anyMatch(kind -> kind.contains(".Raids"))
                    && kinds.stream().allMatch(kind -> kind.endsWith("(by " + OWNER + ")")),
                    "two kinds of leak, one of them twice, were logged as " + kinds);
            fixture.finish("Each kind of leak is logged once, with whose code it was");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "kc_s33c_tell_attach")
    public static void aDeferredTaskAndDataAttachedToTheRealAreCaught(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-s33c-tell", 2, 12, 6);
        fixture.userKeepsControl();
        // The room keeps just ahead of the bodies: the copies are still in it when the test writes on them.
        fixture.budget(0);
        ServerLevel level = fixture.level;
        MinecraftServer server = level.getServer();
        AttachmentType<Unit> retired = KingCrimsonAddon.RETIRED_EPITAPH_STATE.get();
        Zombie zombie = fixture.mob(EntityType.ZOMBIE, 8.5D, 2.5D);
        zombie.setNoAi(true);
        fixture.base.onClose(() -> {
            zombie.removeData(retired);
            level.removeData(retired);
        });
        int[] ran = new int[1];
        int[] caught = new int[1];
        List<String> kinds = new ArrayList<>();
        helper.runAfterDelay(5, () -> fixture.guarded(() -> {
            EpitaphSession session = fixture.predict(zombie);
            Entity copy = session.room().phantom(zombie.getId());
            helper.assertTrue(copy != null && copy != zombie, "Setup: the zombie has no copy in the room");
            int before = EpitaphSandbox.leaks();
            List<String> known = EpitaphSandbox.leakKinds();
            EpitaphSandbox.enter(session.room(), EpitaphSandbox.Mode.SEALED);
            try {
                server.tell(new TickTask(server.getTickCount(), () -> ran[0]++));
                copy.setData(retired, Unit.INSTANCE);
                copy.removeData(retired);
                zombie.setData(retired, Unit.INSTANCE);
                level.setData(retired, Unit.INSTANCE);
            }
            finally {
                EpitaphSandbox.exit();
            }
            zombie.removeData(retired);
            level.removeData(retired);
            server.tell(new TickTask(server.getTickCount(), () -> ran[0]++));
            session.end(EpitaphEnd.CANCELLED);
            caught[0] = EpitaphSandbox.leaks() - before;
            kinds.addAll(EpitaphSandbox.leakKinds());
            kinds.removeAll(known);
        }));
        helper.runAfterDelay(15, () -> fixture.guarded(() -> {
            String type = " " + NeoForgeRegistries.ATTACHMENT_TYPES.getKey(retired) + " (by " + OWNER + ")";
            fixture.rule(caught[0] == 3, "a task deferred and two writes on the real, in a room, and a copy's own data and a task"
                    + " outside it, counted as " + caught[0] + " leaks: " + kinds);
            fixture.rule(Set.copyOf(kinds).equals(Set.of("room code deferred a task to the server (by " + OWNER + ")",
                    "room code set data attached to a real minecraft:zombie:" + type,
                    "room code set data attached to the level:" + type)), "the kinds logged were " + kinds);
            fixture.rule(ran[0] == 2, "the two tasks are counted and left as they were, and " + ran[0] + " of them ran");
            fixture.finish("A deferred task and data attached to the real are caught in a sealed room");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 120, batch = "kc_s33c_uncaused")
    public static void aReplayedRemovalWithNoCauseInTheRoomIsWarnedAndCarriedOut(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-s33c-uncaused", 2, 16, 6);
        fixture.userKeepsControl();
        ServerLevel level = fixture.level;
        Chicken hen = still(fixture.mob(EntityType.CHICKEN, 6.5D, 2.5D));
        Cow cow = still(fixture.mob(EntityType.COW, 8.5D, 2.5D));
        Zombie zombie = still(fixture.mob(EntityType.ZOMBIE, 10.5D, 2.5D));
        Husk husk = still(fixture.mob(EntityType.HUSK, 12.5D, 2.5D));
        zombie.addEffect(new MobEffectInstance(MobEffects.GLOWING, 2000));
        husk.addEffect(new MobEffectInstance(MobEffects.GLOWING, 2000));
        EpitaphSession[] running = new EpitaphSession[1];
        int[] at = new int[1];
        helper.runAfterDelay(5, () -> fixture.guarded(() -> {
            OpExecutor.resetUncaused();
            EpitaphSession session = fixture.predict(hen, cow, zombie, husk);
            session.foreseeAll();
            helper.assertTrue(!session.room().clipForm() && session.record().foresight() > session.passed() + 10,
                    "Setup: no full-form prediction with ticks ahead of it");
            at[0] = session.passed() + 4;
            EpitaphRecord record = session.record();
            DamageSource poke = level.damageSources().generic();
            // As a copy that acted on a stale record leaves it: gone, or without its effect, and nothing in the room did it.
            record.add(at[0], new RecordedOp.Remove(ActorKey.of(hen), ActorKey.of(hen), Entity.RemovalReason.DISCARDED));
            record.add(at[0], new RecordedOp.EffectRemoved(ActorKey.of(zombie), ActorKey.of(zombie), MobEffects.GLOWING));
            // The same with a hit of the room on them at that tick.
            record.add(at[0], new RecordedOp.Damage(ActorKey.NONE, ActorKey.of(cow), poke, 1.0F, cow.getHealth() - 1.0F));
            record.add(at[0], new RecordedOp.Remove(ActorKey.of(cow), ActorKey.of(cow), Entity.RemovalReason.DISCARDED));
            record.add(at[0], new RecordedOp.Damage(ActorKey.NONE, ActorKey.of(husk), poke, 1.0F, husk.getHealth() - 1.0F));
            record.add(at[0], new RecordedOp.EffectRemoved(ActorKey.of(husk), ActorKey.of(husk), MobEffects.GLOWING));
            running[0] = session;
        }));
        helper.onEachTick(() -> fixture.guarded(() -> {
            EpitaphSession session = running[0];
            if (session == null || session.passed() < at[0] && !session.ended()) {
                return;
            }
            running[0] = null;
            fixture.rule(session.passed() >= at[0], "the prediction ended at " + session.passed() + " before the ops at " + at[0]);
            fixture.rule(Set.copyOf(OpExecutor.uncausedKinds()).equals(Set.of("removal of a real minecraft:chicken",
                    "taking off of minecraft:glowing of a real minecraft:zombie")) && OpExecutor.uncaused() == 2,
                    OpExecutor.uncaused() + " replayed ops were warned of as having no cause: " + OpExecutor.uncausedKinds());
            fixture.rule(hen.isRemoved() && cow.isRemoved() && !zombie.hasEffect(MobEffects.GLOWING)
                    && !husk.hasEffect(MobEffects.GLOWING), "a warned op was not carried out as foreseen: hen gone " + hen.isRemoved()
                    + ", cow gone " + cow.isRemoved() + ", zombie glows " + zombie.hasEffect(MobEffects.GLOWING) + ", husk glows "
                    + husk.hasEffect(MobEffects.GLOWING));
            if (!session.ended()) {
                session.end(EpitaphEnd.CANCELLED);
            }
            fixture.finish("A replayed removal with no cause in the room is warned of and carried out");
        }));
    }

    // Stop 34: what an add-on checks as a copy reads its saved data (Lonesome Me's rope arm discards itself on any load
    // that is not of a copy) already sees a copy; the bodies are never simulated, and the copy no more once it is let go.
    @GameTest(template = "empty", timeoutTicks = 100, batch = "kc_s34_simulated_at_load")
    public static void aCopyIsSimulatedAsItReadsItsSavedData(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-s34-load", 2, 12, 6);
        fixture.userKeepsControl();
        fixture.budget(0);
        Zombie zombie = still(fixture.mob(EntityType.ZOMBIE, 8.5D, 2.5D));
        Chicken hen = still(fixture.mob(EntityType.CHICKEN, 6.5D, 4.5D));
        fixture.base.onClose(() -> PhantomFactory.beforeLoad = null);
        helper.runAfterDelay(5, () -> fixture.guarded(() -> {
            List<String> loads = new ArrayList<>();
            PhantomFactory.beforeLoad = copy -> loads.add(copy.getType().toShortString() + " "
                    + (EntitySimulations.isSimulated(copy) ? "simulated" : "real"));
            EpitaphSession session;
            try {
                session = fixture.predict(zombie, hen);
            }
            finally {
                PhantomFactory.beforeLoad = null;
            }
            Entity copy = session.room().phantom(zombie.getId());
            fixture.rule(loads.size() == 3 && loads.stream().noneMatch(load -> load.endsWith(" real")),
                    "as they read their saved data the copies of the zombie, the hen and the user were " + loads);
            fixture.rule(copy != null && EntitySimulations.isSimulated(copy), "the zombie's copy in the room is not simulated");
            fixture.rule(!EntitySimulations.isSimulated(zombie) && !EntitySimulations.isSimulated(hen)
                    && !EntitySimulations.isSimulated(fixture.user), "a body counts as simulated");
            session.end(EpitaphEnd.CANCELLED);
            fixture.rule(copy == null || !EntitySimulations.isSimulated(copy), "the copy is still simulated after its prediction ended");
            fixture.finish("A copy is simulated as it reads its saved data");
        }));
    }

    private static <T extends net.minecraft.world.entity.Mob> T still(T mob) {
        mob.setNoAi(true);
        return mob;
    }
}
