package rotp.addons.d4c;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.d4c.network.SaintCorpseXrayGlowPayload;
import rotp.core.api.creature.OwnerCombatMemory;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseMaliceGameTests {
    private D4CCorpseMaliceGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20 + GameTestChunkTickets.WAIT_TICKS, batch = "d4c_malice_rear")
    public static void onlyTheHolderHearsAPursuerBehindThem(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, D4CCorpseMaliceGameTests::pursuer);
    }

    private static void pursuer(GameTestHelper helper) {
        Vec3 at = helper.absoluteVec(new Vec3(3.5D, 2.0D, 3.5D));
        try (var holder = new D4CRecordingServerPlayer(helper, "MaliceHolder", at);
                var witness = new D4CRecordingServerPlayer(helper, "MaliceWitness", at.add(2, 0, 0))) {
            var player = holder.player;
            player.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
            var cow = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 2);
            var husk = helper.spawnWithNoFreeWill(EntityType.HUSK, 3, 2, 1);
            try {
                cow.setPos(at.add(0, 0, -1));
                cow.setDeltaMovement(0, 0, 0.1D);
                husk.setPos(at.add(0, 0, -2));
                husk.setDeltaMovement(0, 0, 0.1D);
                husk.setTarget(player);
                holder.clear();
                witness.clear();
                D4CCorpseService.tickPlayer(player);
                silent(helper, holder, "A player without the ears heard the pursuer");

                player.getInventory().setItem(0, new ItemStack(D4CAddon.SAINT_CORPSE_EARS.get()));
                husk.setTarget(witness.player);
                D4CCorpseService.tickPlayer(player);
                silent(helper, holder, "A peaceful cow or a husk after somebody else caused a warning");
                husk.setTarget(player);
                husk.setPos(at.add(0, 0, 2));
                husk.setDeltaMovement(0, 0, -0.1D);
                D4CCorpseService.tickPlayer(player);
                silent(helper, holder, "A visible attacker in front caused a warning");
                husk.setPos(at.add(0, 0, -2));
                D4CCorpseService.tickPlayer(player);
                silent(helper, holder, "An attacker moving away caused a warning");
                husk.setPos(at.add(0, 16, -2));
                husk.setInvisible(true);
                D4CCorpseService.tickPlayer(player);
                silent(helper, holder, "An invisible attacker outside the sixteen-block radius caused a warning");
                husk.setInvisible(false);
                husk.setPos(at.add(0, 0, -2));
                husk.setDeltaMovement(0, 0, 0.1D);
                D4CCorpseService.tickPlayer(player);
                heard(helper, holder, husk);
                silent(helper, witness, "A witness received the holder's warning");
            } finally {
                cow.discard();
                husk.discard();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 140 + GameTestChunkTickets.WAIT_TICKS, batch = "d4c_malice_hidden")
    public static void invisibleStandUserRequiresARecentFightAndOneCooldown(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, D4CCorpseMaliceGameTests::hidden);
    }

    private static void hidden(GameTestHelper helper) {
        Vec3 at = helper.absoluteVec(new Vec3(2.5D, 2.0D, 2.5D));
        var holder = new D4CRecordingServerPlayer(helper, "MaliceEars", at);
        var enemy = new D4CRecordingServerPlayer(helper, "MaliceEnemy", at.add(0, 0, 3));
        helper.testInfo.addListener(new Players(holder, enemy));
        var player = holder.player;
        var other = enemy.player;
        player.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        D4CSaintCorpse.setAbsorbed(player, Set.of(D4CAddon.SAINT_CORPSE_EARS.getId()));
        PowerClass.STAND.attachGet(other).setStand(D4CAddon.D4C.get());
        other.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 240, 0, false, false, false));
        long now = helper.getLevel().getGameTime();
        holder.clear();
        enemy.clear();
        OwnerCombatMemory.markFight(other.getUUID(), player.getUUID(), now - 200);
        D4CCorpseService.tickPlayer(player);
        silent(helper, holder, "A fight ten seconds ago still counted");
        // The second warning will fall on the last tick of this fight.
        OwnerCombatMemory.markFight(other.getUUID(), player.getUUID(), now - 79);
        var scoreboard = helper.getLevel().getScoreboard();
        var team = scoreboard.addPlayerTeam("malice_" + UUID.randomUUID().toString().substring(0, 8));
        try {
            scoreboard.addPlayerToTeam(player.getScoreboardName(), team);
            scoreboard.addPlayerToTeam(other.getScoreboardName(), team);
            D4CCorpseService.tickPlayer(player);
            silent(helper, holder, "An invisible teammate caused a warning");
        } finally {
            scoreboard.removePlayerTeam(team);
        }
        D4CCorpseService.tickPlayer(player);
        heard(helper, holder, other);
        silent(helper, enemy, "The invisible opponent received the holder's warning");
        holder.clear();
        D4CCorpseService.tickPlayer(player);
        silent(helper, holder, "A second warning arrived in the same tick");
        helper.runAfterDelay(119, () -> {
            other.removeEffect(MobEffects.INVISIBILITY);
            other.setInvisible(false);
            other.setPos(at.add(0, 0, -2));
            other.setKnownMovement(new Vec3(0, 0, 0.1D));
            D4CCorpseService.tickPlayer(player);
            silent(helper, holder, "The ears warned again before six seconds");
        });
        helper.runAfterDelay(120, () -> {
            other.setKnownMovement(new Vec3(0, 0, 0.1D));
            D4CCorpseService.tickPlayer(player);
            heard(helper, holder, other);
            silent(helper, enemy, "The renewed warning was not private");
            helper.succeed();
        });
    }

    private static List<ClientboundSoundPacket> heartbeats(D4CRecordingServerPlayer listener) {
        return listener.packets(ClientboundSoundPacket.class).stream()
                .filter(packet -> packet.getSound().value() == SoundEvents.WARDEN_HEARTBEAT).toList();
    }

    private static void silent(GameTestHelper helper, D4CRecordingServerPlayer listener, String reason) {
        helper.assertTrue(listener.payloads(SaintCorpseXrayGlowPayload.class).isEmpty()
                && heartbeats(listener).isEmpty(), reason);
    }

    private static void heard(GameTestHelper helper, D4CRecordingServerPlayer holder, LivingEntity target) {
        var expected = new SaintCorpseXrayGlowPayload(List.of(target.getId()), true);
        helper.assertTrue(holder.payloads(SaintCorpseXrayGlowPayload.class).equals(List.of(expected))
                        && !target.isCurrentlyGlowing() && holder.actionBarMessages().isEmpty(),
                "The holder must get just the attacker's outline, without a global glow or message");
        var sounds = heartbeats(holder);
        helper.assertTrue(sounds.size() == 1, "Expected one heartbeat, got " + sounds.size());
        var sound = sounds.getFirst();
        // The packet keeps its place in floats, which are a block apart where the test server may lay its field.
        var there = new ClientboundSoundPacket(sound.getSound(), sound.getSource(), target.getX(), target.getY(), target.getZ(),
                0.3F, 1.0F, 0L);
        helper.assertTrue(sound.getX() == there.getX() && sound.getY() == there.getY()
                        && sound.getZ() == there.getZ() && sound.getVolume() == 0.3F,
                "The quiet heartbeat must come from the attacker");
    }

    private record Players(D4CRecordingServerPlayer holder, D4CRecordingServerPlayer enemy) implements GameTestListener {
        private void close() {
            enemy.close();
            holder.close();
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { close(); }
    }
}
