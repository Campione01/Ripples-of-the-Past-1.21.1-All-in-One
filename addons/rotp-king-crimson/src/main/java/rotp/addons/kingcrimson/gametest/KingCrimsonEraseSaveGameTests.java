package rotp.addons.kingcrimson.gametest;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonGameEvents;
import rotp.addons.kingcrimson.effect.KingCrimsonTimeEraseEffect;
import rotp.addons.kingcrimson.entity.KingCrimsonTimeEraseDecoyEntity;
import rotp.addons.kingcrimson.network.TimeEraseTransitionPayload;
import rotp.addons.kingcrimson.state.KingCrimsonEraseReach;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalStateService;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalState.Mode;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Stop 35, a player's report that Time Erase breaks saves: what of an erase is written when the world is saved, the
 * player logs out or the game stops in the middle of it, and what the next load makes of that. A player is saved and
 * read back as PlayerList saves and loads one (saveWithoutId, then load before he is in the level); a crash is a load of
 * the last save with nothing of the running erase left in memory.
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonEraseSaveGameTests {
    // His own effects before the press: a potion of invisibility, which the erase takes over, and a poison it suspends.
    private static final int POTION_TICKS = 400;
    private static final int POISON_TICKS = 600;
    private static final String MODE = "Mode";

    private KingCrimsonEraseSaveGameTests() {}

    // After a crash the last autosave is all there is: it was written in the erase, and the login ends that erase.
    @GameTest(template = "empty", timeoutTicks = 100, batch = "kc_s35_crash_restore")
    public static void aPlayerSavedInHisEraseComesBackFromACrashWithNothingOfIt(GameTestHelper helper) {
        Scene scene = new Scene(helper, "kc-s35-crash");
        helper.runAfterDelay(5, scene::begin);
        helper.runAfterDelay(15, () -> scene.fixture.guarded(() -> {
            ServerPlayer player = scene.player;
            CompoundTag saved = player.saveWithoutId(new CompoundTag());
            scene.premise(temporalMode(saved) == 1, "the autosave does not hold the running erase (mode " + temporalMode(saved) + ")");
            scene.crash();
            ServerPlayer back = scene.fixture.restore(saved, "kc-s35-crash");
            scene.premise(KingCrimsonEraseFixture.state(back).mode() == Mode.TIME_ERASE && back.hasEffect(KingCrimsonAddon.TIME_ERASE),
                    "the saved erase was not read back with him");
            KingCrimsonGameEvents.onPlayerLogin(new PlayerEvent.PlayerLoggedInEvent(back));
            scene.clean(back, "after a crash and a login");
            // Stop 36: the erase ended when he left; the login neither sounds nor shows its end.
            int sounds = endSounds(back);
            int flashes = KingCrimsonEraseFixture.listener(back).payloads(TimeEraseTransitionPayload.class).size();
            scene.rule(sounds == 0 && flashes == 0, "the login of a player read back in his erase played its end: "
                    + sounds + " end sounds and " + flashes + " red flashes");
            CompoundTag again = back.saveWithoutId(new CompoundTag());
            scene.rule(temporalMode(again) == 0, "his next save still holds an erase (mode " + temporalMode(again) + ")");
            scene.finish("A player saved in his erase comes back from a crash with nothing of it");
        }));
    }

    // PlayerList.remove fires the logout before it saves him: what is written has no erase in it, login or no login.
    @GameTest(template = "empty", timeoutTicks = 100, batch = "kc_s35_logout")
    public static void aPlayerWhoLogsOutInHisEraseIsSavedWithoutIt(GameTestHelper helper) {
        Scene scene = new Scene(helper, "kc-s35-logout");
        helper.runAfterDelay(5, scene::begin);
        helper.runAfterDelay(15, () -> scene.fixture.guarded(() -> {
            ServerPlayer player = scene.player;
            KingCrimsonGameEvents.onPlayerLogout(new PlayerEvent.PlayerLoggedOutEvent(player));
            CompoundTag saved = player.saveWithoutId(new CompoundTag());
            scene.rule(temporalMode(saved) == 0, "the save at his logout holds an erase (mode " + temporalMode(saved) + ")");
            scene.rule(scene.fixture.decoys(player).isEmpty(), "his decoy is still in the world after his logout");
            scene.crash();
            ServerPlayer back = scene.fixture.restore(saved, "kc-s35-logout");
            scene.clean(back, "read back from the save at his logout, before any login");
            scene.finish("A player who logs out in his erase is saved without it");
        }));
    }

    // An autosave in an erase: it writes neither the decoy nor its seat on his mount, and the erase goes on as before.
    @GameTest(template = "empty", timeoutTicks = 100, batch = "kc_s35_autosave")
    public static void anAutosaveInAnEraseWritesNoDecoyAndLeavesTheEraseRunning(GameTestHelper helper) {
        Scene scene = new Scene(helper, "kc-s35-autosave");
        Horse horse = scene.fixture.track(EntityType.HORSE.create(helper.getLevel()));
        Vec3 at = scene.player.position();
        horse.moveTo(at.x, at.y, at.z, -90.0F, 0.0F);
        horse.setTamed(true);
        helper.assertTrue(helper.getLevel().addFreshEntity(horse), "Setup: the horse was not added");
        helper.runAfterDelay(3, () -> scene.fixture.guarded(() ->
                helper.assertTrue(scene.player.startRiding(horse, true), "Setup: he does not sit on the horse")));
        helper.runAfterDelay(5, scene::begin);
        helper.runAfterDelay(15, () -> scene.fixture.guarded(() -> {
            ServerPlayer player = scene.player;
            List<KingCrimsonTimeEraseDecoyEntity> decoys = scene.fixture.decoys(player);
            KingCrimsonTimeEraseDecoyEntity decoy = decoys.size() == 1 ? decoys.get(0) : null;
            scene.premise(decoy != null && decoy.getVehicle() == horse, "the decoy did not take his seat on the horse");
            CompoundTag saved = player.saveWithoutId(new CompoundTag());
            CompoundTag decoyTag = new CompoundTag();
            boolean decoyWritten = decoy.save(decoyTag);
            CompoundTag horseTag = new CompoundTag();
            boolean horseWritten = horse.save(horseTag);
            scene.rule(!decoyWritten, "the decoy is written with its chunk");
            scene.rule(horseWritten && !horseTag.contains("Passengers"), "the horse is written "
                    + (horseWritten ? "with " + horseTag.getList("Passengers", 10).size() + " riders" : "not at all"));
            scene.rule(!saved.contains("RootVehicle"), "he is written as one who still sits on the horse");
            Entity read = EntityType.loadEntityRecursive(horseTag, helper.getLevel(), entity -> entity);
            scene.rule(read instanceof Horse && read.getPassengers().isEmpty(),
                    "the horse read back from its chunk carries " + (read == null ? "nothing, it is not read" : read.getPassengers()));
            scene.rule(KingCrimsonEraseFixture.erasing(player) && !decoy.isRemoved() && decoy.getVehicle() == horse,
                    "the save changed the running erase: erasing " + KingCrimsonEraseFixture.erasing(player) + ", the decoy "
                            + (decoy.isRemoved() ? "is gone" : decoy.getVehicle() == horse ? "rides" : "left the horse"));
            KingCrimsonTemporalStateService.terminate(player);
            scene.clean(player, "after the erase that was saved ended");
            scene.rule(decoy.isRemoved() && horse.getPassengers().isEmpty(), "after the erase the decoy "
                    + (decoy.isRemoved() ? "is gone" : "is still there") + " and the horse carries " + horse.getPassengers());
            scene.finish("An autosave in an erase");
        }));
    }

    // An erase ended inside the game's walk over his effects (/effect clear, a cleanse, an expiry) gives his own effects
    // back at the end of the server tick. A logout handled before that, in the same tick, saves him with them.
    @GameTest(template = "empty", timeoutTicks = 100, batch = "kc_s35_walk_logout")
    public static void anEraseClearedAwayJustBeforeALogoutIsSavedWithHisOwnEffects(GameTestHelper helper) {
        Scene scene = new Scene(helper, "kc-s35-walk-logout");
        helper.runAfterDelay(5, scene::begin);
        helper.runAfterDelay(15, () -> scene.fixture.guarded(() -> {
            ServerPlayer player = scene.player;
            scene.clearAway();
            KingCrimsonGameEvents.onPlayerLogout(new PlayerEvent.PlayerLoggedOutEvent(player));
            CompoundTag saved = player.saveWithoutId(new CompoundTag());
            scene.crash();
            ServerPlayer back = scene.fixture.restore(saved, "kc-s35-walk-logout");
            scene.clean(back, "logged out in the tick his erase was cleared away, read back before any login");
            KingCrimsonGameEvents.onPlayerLogin(new PlayerEvent.PlayerLoggedInEvent(back));
            scene.clean(back, "logged out in the tick his erase was cleared away, and back");
            scene.finish("An erase cleared away just before a logout");
        }));
    }

    // The same tick's autosave comes before that end of the tick too: a crash then leaves that save, and the login reads it.
    @GameTest(template = "empty", timeoutTicks = 100, batch = "kc_s35_walk_autosave")
    public static void anEraseClearedAwayJustBeforeAnAutosaveComesBackWithHisOwnEffectsAfterACrash(GameTestHelper helper) {
        Scene scene = new Scene(helper, "kc-s35-walk-save");
        helper.runAfterDelay(5, scene::begin);
        helper.runAfterDelay(15, () -> scene.fixture.guarded(() -> {
            scene.clearAway();
            CompoundTag saved = scene.player.saveWithoutId(new CompoundTag());
            scene.crash();
            ServerPlayer back = scene.fixture.restore(saved, "kc-s35-walk-save");
            KingCrimsonGameEvents.onPlayerLogin(new PlayerEvent.PlayerLoggedInEvent(back));
            scene.clean(back, "saved in the tick his erase was cleared away, after a crash and a login");
            scene.finish("An erase cleared away just before an autosave");
        }));
    }

    // MIH-COSMOS's lead: a save read back after the world went on past the erase's end, with nothing of its server side
    // left (no session, no decoy, no tick count). The login ends it once: his effects come back once, nothing hangs on.
    @GameTest(template = "empty", timeoutTicks = 200, batch = "kc_s35_late_restore")
    public static void aSaveReadBackLongAfterItsEraseRanOutLeavesNothingOfIt(GameTestHelper helper) {
        Scene scene = new Scene(helper, "kc-s35-late");
        int longest = rotp.addons.kingcrimson.KingCrimsonConfig.TIME_ERASE_MAX_SECONDS.get();
        rotp.addons.kingcrimson.KingCrimsonConfig.TIME_ERASE_MAX_SECONDS.set(2);
        scene.fixture.onClose(() -> rotp.addons.kingcrimson.KingCrimsonConfig.TIME_ERASE_MAX_SECONDS.set(longest));
        CompoundTag[] saved = new CompoundTag[1];
        long[] began = new long[1];
        helper.runAfterDelay(5, () -> {
            began[0] = helper.getLevel().getGameTime();
            scene.begin();
        });
        helper.runAfterDelay(15, () -> scene.fixture.guarded(() -> {
            saved[0] = scene.player.saveWithoutId(new CompoundTag());
            scene.premise(temporalMode(saved[0]) == 1, "the save does not hold the running erase");
            scene.crash();
        }));
        helper.runAfterDelay(95, () -> scene.fixture.guarded(() -> {
            ServerPlayer back = scene.fixture.restore(saved[0], "kc-s35-late");
            long gone = helper.getLevel().getGameTime() - began[0];
            scene.premise(gone > 40 && KingCrimsonEraseFixture.state(back).mode() == Mode.TIME_ERASE,
                    "he is not read back in an erase that ran out " + (gone - 40) + " ticks ago");
            KingCrimsonGameEvents.onPlayerLogin(new PlayerEvent.PlayerLoggedInEvent(back));
            scene.clean(back, "read back " + gone + " ticks after an erase of 40 began, and logged in", (int) gone + 5);
            // Once: a second end (the login again, or his tick) gives nothing back twice and lengthens nothing.
            MobEffectInstance poison = back.getEffect(MobEffects.POISON);
            int left = poison != null ? poison.getDuration() : -1;
            KingCrimsonGameEvents.onPlayerLogin(new PlayerEvent.PlayerLoggedInEvent(back));
            KingCrimsonTemporalStateService.tick(back);
            MobEffectInstance after = back.getEffect(MobEffects.POISON);
            scene.rule(after != null && after.getDuration() == left && after.getAmplifier() == 0,
                    "a second end gave the poison back again: " + left + " ticks became " + after);
            scene.finish("A save read back long after its erase ran out");
        }));
    }

    // Stop 36: what the erase kept off him is around him again when it ends at his logout. He is saved where it began.
    @GameTest(template = "empty", timeoutTicks = 100, batch = "kc_s36_logout_lava")
    public static void aPlayerWhoLogsOutInLavaInHisEraseIsSavedWhereItBegan(GameTestHelper helper) {
        Scene scene = new Scene(helper, "kc-s36-lava");
        helper.runAfterDelay(5, scene::begin);
        helper.runAfterDelay(15, () -> scene.fixture.guarded(() -> {
            helper.setBlock(new BlockPos(6, 2, 3), Blocks.LAVA);
            scene.put(new Vec3(6.5D, 2.0D, 3.5D));
            scene.logOutAndBack("logged out standing in lava in his erase", scene.start);
            scene.finish("A player who logs out in lava in his erase");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "kc_s36_logout_fall")
    public static void aPlayerWhoLogsOutHighOverTheGroundInHisEraseIsSavedWhereItBegan(GameTestHelper helper) {
        Scene scene = new Scene(helper, "kc-s36-fall");
        helper.runAfterDelay(5, scene::begin);
        helper.runAfterDelay(15, () -> scene.fixture.guarded(() -> {
            // Sixty blocks over the stone: a fall of 57 hearts' halves, and he has 20.
            scene.put(new Vec3(6.5D, 62.0D, 3.5D));
            scene.logOutAndBack("logged out sixty blocks over the ground in his erase", scene.start);
            scene.finish("A player who logs out high over the ground in his erase");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "kc_s36_logout_water")
    public static void aPlayerWhoLogsOutUnderWaterWithNoAirInHisEraseIsSavedWhereItBegan(GameTestHelper helper) {
        Scene scene = new Scene(helper, "kc-s36-water");
        helper.runAfterDelay(5, scene::begin);
        helper.runAfterDelay(15, () -> scene.fixture.guarded(() -> {
            helper.setBlock(new BlockPos(6, 2, 3), Blocks.WATER);
            helper.setBlock(new BlockPos(6, 3, 3), Blocks.WATER);
            helper.setBlock(new BlockPos(6, 4, 3), Blocks.STONE);
            scene.put(new Vec3(6.5D, 2.0D, 3.5D));
            scene.logOutAndBack("logged out in water under stone in his erase", scene.start);
            scene.finish("A player who logs out under water with no air in his erase");
        }));
    }

    // Where he chose to stand in his erase, if it is safe, he stays: a logout there saves him there.
    @GameTest(template = "empty", timeoutTicks = 100, batch = "kc_s36_logout_safe")
    public static void aPlayerWhoLogsOutOnSafeGroundInHisEraseIsSavedWhereHeStands(GameTestHelper helper) {
        Scene scene = new Scene(helper, "kc-s36-safe");
        helper.runAfterDelay(5, scene::begin);
        helper.runAfterDelay(15, () -> scene.fixture.guarded(() -> {
            Vec3 there = scene.put(new Vec3(6.5D, 2.0D, 2.5D));
            scene.logOutAndBack("logged out on the stone floor away from where his erase began", there);
            scene.finish("A player who logs out on safe ground in his erase");
        }));
    }

    // A crash: the last save holds him in his erase below the void line, where it kept him. The login puts him back.
    @GameTest(template = "empty", timeoutTicks = 100, batch = "kc_s36_crash_void")
    public static void aPlayerSavedInTheVoidInHisEraseComesBackFromACrashWhereItBegan(GameTestHelper helper) {
        Scene scene = new Scene(helper, "kc-s36-void");
        helper.runAfterDelay(5, scene::begin);
        helper.runAfterDelay(15, () -> scene.fixture.guarded(() -> {
            CompoundTag saved = scene.player.saveWithoutId(new CompoundTag());
            Vec3 start = scene.start;
            ListTag pos = new ListTag();
            pos.add(DoubleTag.valueOf(start.x));
            pos.add(DoubleTag.valueOf(helper.getLevel().getMinBuildHeight() - 20.0D));
            pos.add(DoubleTag.valueOf(start.z));
            saved.put("Pos", pos);
            scene.crash();
            ServerPlayer back = scene.fixture.restore(saved, "kc-s36-void");
            scene.premise(back.getY() < helper.getLevel().getMinBuildHeight() && KingCrimsonEraseFixture.state(back).mode() == Mode.TIME_ERASE,
                    "he is not read back below the void line in his erase");
            KingCrimsonGameEvents.onPlayerLogin(new PlayerEvent.PlayerLoggedInEvent(back));
            scene.rule(back.position().distanceTo(start) < 1.0E-3D, "after a crash in the void and a login he is "
                    + back.position().subtract(start) + " from where his erase began");
            scene.clean(back, "after a crash in the void and a login");
            scene.finish("A player saved in the void in his erase");
        }));
    }

    // A crash, and his place is inside blocks now: where the erase began is too, so he stands on the nearest free ground.
    @GameTest(template = "empty", timeoutTicks = 100, batch = "kc_s36_crash_block")
    public static void aPlayerSavedWhereBlocksNowStandComesBackOnTheNearestFreeGround(GameTestHelper helper) {
        Scene scene = new Scene(helper, "kc-s36-block");
        helper.runAfterDelay(5, scene::begin);
        helper.runAfterDelay(15, () -> scene.fixture.guarded(() -> {
            CompoundTag saved = scene.player.saveWithoutId(new CompoundTag());
            scene.crash();
            helper.setBlock(new BlockPos(3, 2, 3), Blocks.STONE);
            helper.setBlock(new BlockPos(3, 3, 3), Blocks.STONE);
            ServerPlayer back = scene.fixture.restore(saved, "kc-s36-block");
            KingCrimsonGameEvents.onPlayerLogin(new PlayerEvent.PlayerLoggedInEvent(back));
            BlockPos ground = BlockPos.containing(back.position()).below();
            double moved = back.position().distanceTo(scene.start);
            scene.rule(moved > 0.5D && moved < 1.5D && helper.getLevel().noCollision(back)
                            && helper.getLevel().getBlockState(ground).isFaceSturdy(helper.getLevel(), ground, Direction.UP),
                    "after a crash where blocks now stand he is " + back.position().subtract(scene.start) + " from his place, "
                            + (helper.getLevel().noCollision(back) ? "free" : "inside a block") + ", over "
                            + helper.getLevel().getBlockState(ground));
            scene.clean(back, "after a crash where blocks now stand and a login");
            scene.finish("A player saved where blocks now stand");
        }));
    }

    // The end sounds of an erase sent to this player.
    private static int endSounds(ServerPlayer player) {
        int count = 0;
        for (var packet : KingCrimsonEraseFixture.listener(player).sentSince(0)) {
            if (packet instanceof ClientboundSoundPacket sound && sound.getSound().value() == KingCrimsonAddon.TIME_ERASE_END.get()) {
                count++;
            }
        }
        return count;
    }

    // In the "mode" key of his King Crimson state: 0 for none, 1 for an erase, -1 when there is no state.
    private static int temporalMode(CompoundTag saved) {
        CompoundTag attachments = saved.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY);
        String key = KingCrimsonAddon.id("temporal_state").toString();
        return attachments.contains(key) ? attachments.getCompound(key).getInt(MODE) : -1;
    }

    private static final class Scene {
        private final GameTestHelper helper;
        private final KingCrimsonEraseFixture fixture;
        private final ServerPlayer player;
        private final StandPower power;
        private final List<String> broken = new ArrayList<>();
        // Where his erase began.
        private Vec3 start;

        private Scene(GameTestHelper helper, String name) {
            this.helper = helper;
            fixture = new KingCrimsonEraseFixture(helper);
            fixture.floor(8, 6);
            player = fixture.player(name, 3.5D, 2.0D, 3.5D);
            power = fixture.kingCrimson(player, 4);
        }

        private void begin() {
            fixture.guarded(() -> {
                player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, POTION_TICKS));
                player.addEffect(new MobEffectInstance(MobEffects.POISON, POISON_TICKS));
                start = player.position();
                helper.assertTrue(KingCrimsonTemporalStateService.beginTimeErase(player), "Setup: the erase did not begin");
                helper.assertTrue(!player.hasEffect(MobEffects.POISON) && player.getEffect(MobEffects.INVISIBILITY) != null
                        && !player.getEffect(MobEffects.INVISIBILITY).isVisible(), "Setup: the erase did not take his effects over");
            });
        }

        // Puts him here in his erase, a place in the test's frame; returns it in the level's.
        private Vec3 put(Vec3 local) {
            Vec3 at = helper.absoluteVec(local);
            player.setPos(at.x, at.y, at.z);
            premise(KingCrimsonEraseFixture.erasing(player), "he no longer erases time where he was put");
            return at;
        }

        // The logout, the save PlayerList writes then, and a login from that save: he is saved and comes back here.
        private void logOutAndBack(String when, Vec3 expected) {
            KingCrimsonGameEvents.onPlayerLogout(new PlayerEvent.PlayerLoggedOutEvent(player));
            Vec3 left = player.position();
            CompoundTag saved = player.saveWithoutId(new CompoundTag());
            crash();
            ServerPlayer back = fixture.restore(saved, player.getGameProfile().getName());
            KingCrimsonGameEvents.onPlayerLogin(new PlayerEvent.PlayerLoggedInEvent(back));
            rule(left.distanceTo(expected) < 1.0E-3D && back.position().distanceTo(expected) < 1.0E-3D, when + ", he was saved "
                    + left.subtract(expected) + " and came back " + back.position().subtract(expected) + " from " + expected);
            clean(back, when + ", and back");
        }

        // As /effect clear does: the erase ends inside the walk, and what is his comes back at the end of the server tick.
        private void clearAway() {
            player.removeAllEffects();
            premise(KingCrimsonEraseFixture.state(player).isIdle() && !player.hasEffect(MobEffects.POISON),
                    "clearing his effects away did not end the erase, or gave the poison back at once");
        }

        // What a crash loses: the running erase in memory, its decoy and his Stand, none of which a save holds.
        private void crash() {
            for (KingCrimsonTimeEraseDecoyEntity decoy : fixture.decoys(player)) {
                decoy.discard();
            }
            StandEntity stand = power.getSummonedStandEntity();
            if (stand != null) {
                stand.discard();
            }
            helper.getLevel().removePlayerImmediately(player, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
        }

        private void clean(ServerPlayer back, String when) {
            clean(back, when, 40);
        }

        // slack: how many ticks of their time the effects he gets back may have lost since the press.
        private void clean(ServerPlayer back, String when, int slack) {
            MobEffectInstance potion = back.getEffect(MobEffects.INVISIBILITY);
            MobEffectInstance poison = back.getEffect(MobEffects.POISON);
            rule(KingCrimsonEraseFixture.state(back).isIdle() && !KingCrimsonEraseFixture.erasing(back),
                    when + " he still erases time (" + KingCrimsonEraseFixture.state(back).mode() + ")");
            rule(!back.hasEffect(KingCrimsonAddon.TIME_ERASE) && !back.hasEffect(ModStatusEffects.FULL_INVISIBILITY),
                    when + " he still has the erase's effects: " + back.getActiveEffects());
            rule(back.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(KingCrimsonTimeEraseEffect.MOVEMENT_SPEED_ID) == null,
                    when + " he keeps the erase's speed: " + back.getAttribute(Attributes.MOVEMENT_SPEED).getModifiers());
            rule(potion != null && potion.isVisible() && potion.getDuration() > POTION_TICKS - slack
                            && potion.getDuration() <= POTION_TICKS,
                    when + " his own invisibility is " + potion + ", not what is left of his potion of " + POTION_TICKS + " ticks");
            rule(poison != null && poison.getDuration() > POISON_TICKS - slack && poison.getDuration() <= POISON_TICKS,
                    when + " the poison the erase held is " + poison + ", not what is left of its " + POISON_TICKS + " ticks");
            rule(!KingCrimsonEraseReach.isOutOfReach(back), when + " he is out of the world's reach");
        }

        private void premise(boolean holds, String broke) {
            fixture.guarded(() -> helper.assertTrue(holds, "Setup: " + broke));
        }

        private void rule(boolean holds, String broke) {
            if (!holds) {
                broken.add(broke);
            }
        }

        private void finish(String title) {
            String rules = String.join("; ", broken.subList(0, Math.min(5, broken.size())));
            fixture.guarded(() -> helper.assertTrue(broken.isEmpty(),
                    title + ": " + (rules.length() > 900 ? rules.substring(0, 900) + "..." : rules)));
            fixture.succeed();
        }
    }
}
