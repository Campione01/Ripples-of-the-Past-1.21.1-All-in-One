package rotp.addons.kingcrimson.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.state.KingCrimsonCreatureErase;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalStateService;
import rotp.core.api.stand.WorldEffects;
import rotp.core.api.stand.WorldEffects.Entry;
import rotp.core.api.stand.WorldEffects.Type;

@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonWorldEffectsGameTests {
    private static final String ERASE = "kingcrimson_timeerase";

    private KingCrimsonWorldEffectsGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_world_erase_identity")
    public static void rowsFollowTheLiveOccurrenceAndStayInItsDimension(GameTestHelper helper) {
        var fixture = scene(helper);
        var first = fixture.player("kc-world-first", 2.5D, 2.0D, 2.5D);
        var second = fixture.player("kc-world-second", 10.5D, 2.0D, 6.5D);
        var firstPower = fixture.kingCrimson(first, 4);
        fixture.kingCrimson(second, 4);
        ServerLevel level = helper.getLevel();
        first.removeData(KingCrimsonAddon.TEMPORAL_STATE);
        WorldEffects.list(level);
        helper.assertTrue(!first.hasData(KingCrimsonAddon.TEMPORAL_STATE),
                "Listing world effects must leave a Stand user's absent temporal state absent");
        ServerLevel other = level.getServer().getLevel(level.dimension() == Level.NETHER ? Level.OVERWORLD : Level.NETHER);
        helper.assertTrue(other != null, "Setup: a second server dimension is required");
        var foreign = EntityType.PIG.create(other);
        helper.assertTrue(foreign != null, "Setup: a living operator in the other dimension is required");
        helper.runAfterDelay(2, () -> fixture.guarded(() -> helper.assertTrue(
                fixture.startFullErase(first).isActionSuccess && fixture.startFullErase(second).isActionSuccess,
                "Setup: a native erase key was refused")));
        helper.runAfterDelay(20, () -> fixture.guarded(() -> {
            Entry row = eraseRow(level, first);
            Entry untouched = eraseRow(level, second);
            double remaining = row.magnitude().value();
            helper.assertTrue(row.type() == Type.TIME_ERASE && row.owner() == first
                    && "ticks".equals(row.magnitude().unit()) && remaining > 0
                    && row.bounds().min() == 0 && row.bounds().max() == remaining
                    && !row.key().equals(untouched.key()),
                    "For each live erase the provider returns its owner, its own key and the current remaining bounds");
            helper.assertTrue(WorldEffects.find(level, row.key()).isPresent()
                    && WorldEffects.find(other, row.key()).isEmpty()
                    && !row.cancel(foreign) && !row.alter(foreign, 0),
                    "An erase row cannot be resolved or operated from another dimension");
            helper.assertTrue(row.alter(second, 0)
                    && KingCrimsonEraseFixture.state(first).isIdle() && fixture.decoys(first).isEmpty()
                    && firstPower.getAbilityCooldown(ERASE) > 0,
                    "Altering to zero immediately ends the selected erase through its native end");
            helper.assertTrue(WorldEffects.find(level, untouched.key()).isPresent(),
                    "Ending one erase leaves the other caster's erase active");

            fixture.release(first, KingCrimsonEraseFixture.ERASE_KEY);
            firstPower.setAbilityCooldown(ERASE, 0);
            helper.assertTrue(KingCrimsonTemporalStateService.beginTimeErase(first),
                    "Setup: the same player could not start a replacement erase");
            Entry replacement = eraseRow(level, first);
            helper.assertTrue(!replacement.key().equals(row.key())
                    && WorldEffects.find(level, row.key()).isEmpty() && !row.cancel(second) && !row.alter(second, 0)
                    && WorldEffects.find(level, replacement.key()).isPresent(),
                    "A stale row cannot operate on the same owner's replacement erase");
            helper.assertTrue(replacement.alter(second, 0), "The replacement erase must end through its own row");
            firstPower.setAbilityCooldown(ERASE, 0);
            helper.assertTrue(KingCrimsonTemporalStateService.beginTimeErase(first),
                    "Setup: the same player could not replace an erase within one world tick");
            Entry sameTick = eraseRow(level, first);
            helper.assertTrue(!sameTick.key().equals(replacement.key())
                    && WorldEffects.find(level, replacement.key()).isEmpty()
                    && !replacement.cancel(second) && !replacement.alter(second, 0)
                    && WorldEffects.find(level, sameTick.key()).isPresent(),
                    "Two segments started in the same world tick must still have distinct, independently checked keys");
            fixture.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_world_erase_cancel")
    public static void cancellationInterruptsNativePlayerAndCreatureErases(GameTestHelper helper) {
        var fixture = scene(helper);
        var player = fixture.player("kc-world-cancel", 2.5D, 2.0D, 2.5D);
        var operator = fixture.player("kc-world-by", 7.5D, 2.0D, 7.5D);
        var power = fixture.kingCrimson(player, 4);
        ServerLevel level = helper.getLevel();
        var creature = fixture.track(EntityType.ZOMBIE.create(level));
        helper.assertTrue(creature != null, "Setup: no zombie");
        Vec3 spawn = helper.absoluteVec(new Vec3(10.5D, 2.0D, 2.5D));
        creature.moveTo(spawn.x, spawn.y, spawn.z, 0.0F, 0.0F);
        creature.setNoAi(true);
        creature.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        helper.assertTrue(level.addFreshEntity(creature), "Setup: the zombie could not be added");
        var creaturePower = KingCrimsonCreatureEraseGameTests.kingCrimson(helper, fixture, creature);
        fixture.onClose(() -> KingCrimsonCreatureErase.end(creature));
        helper.runAfterDelay(2, () -> fixture.guarded(() -> helper.assertTrue(
                fixture.startFullErase(player).isActionSuccess && KingCrimsonCreatureErase.begin(creature),
                "Setup: the player's and creature's native erases must begin")));
        helper.runAfterDelay(20, () -> fixture.guarded(() -> {
            var row = eraseRow(level, player);
            var creatureRow = eraseRow(level, creature);
            var fake = KingCrimsonCreatureErase.fakeBodyOf(creature);
            helper.assertTrue(!fixture.decoys(player).isEmpty() && fake != null,
                    "Setup: both native erases must be projecting their decoys");
            float stamina = power.getStamina();
            float creatureStamina = creaturePower.getStamina();
            helper.assertTrue(row.cancel(operator), "The live player erase must accept cancellation");
            helper.assertTrue(KingCrimsonEraseFixture.state(player).isIdle() && fixture.decoys(player).isEmpty()
                    && !player.hasEffect(KingCrimsonAddon.TIME_ERASE)
                    && KingCrimsonEraseFixture.state(player).callsOffBlowBegunAt(level.getGameTime())
                    && power.getAbilityCooldown(ERASE) > 0 && power.getStamina() == stamina
                    && WorldEffects.find(level, row.key()).isEmpty(),
                    "Cancelling a player erase must interrupt its blows and clear the decoy and state with cooldown and no refund");
            helper.assertTrue(WorldEffects.find(level, creatureRow.key()).isPresent() && creatureRow.cancel(operator),
                    "The independent creature erase stays active until its own cancellation");
            helper.assertTrue(!KingCrimsonCreatureErase.isErasing(creature) && fake.isRemoved()
                    && creaturePower.getAbilityCooldown(ERASE) > 0 && creaturePower.getStamina() == creatureStamina
                    && WorldEffects.find(level, creatureRow.key()).isEmpty(),
                    "Cancelling a creature erase must discard its fake body and start cooldown without refund");
            fixture.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_world_erase_shorten")
    public static void shorteningOnlyAcceptsWholeTicksAndChangesNativeExpiry(GameTestHelper helper) {
        var fixture = scene(helper);
        var player = fixture.player("kc-world-short", 2.5D, 2.0D, 2.5D);
        var operator = fixture.player("kc-world-by", 7.5D, 2.0D, 7.5D);
        var power = fixture.kingCrimson(player, 4);
        ServerLevel level = helper.getLevel();
        helper.runAfterDelay(2, () -> fixture.guarded(() -> helper.assertTrue(fixture.startFullErase(player).isActionSuccess,
                "Setup: the native erase key was refused")));
        helper.runAfterDelay(20, () -> fixture.guarded(() -> {
            var row = eraseRow(level, player);
            double old = row.magnitude().value();
            helper.assertTrue(old > 6 && !row.alter(operator, -1) && !row.alter(operator, old + 1)
                    && !row.alter(operator, 3.5D) && !row.alter(operator, Double.NaN)
                    && eraseRow(level, player).magnitude().value() == old,
                    "Negative, increasing, fractional and nonfinite requests must leave the native duration alone");
            helper.assertTrue(row.alter(operator, 6) && KingCrimsonEraseFixture.erasing(player),
                    "A smaller integral duration shortens a running erase");
            var shortened = WorldEffects.find(level, row.key()).orElseThrow();
            helper.assertTrue(shortened.magnitude().value() == 6 && shortened.bounds().max() == 6
                    && !row.alter(operator, 7),
                    "The same row reflects the new bounds, and a previously selected row cannot bypass them");
            helper.runAfterDelay(3, () -> fixture.guarded(() -> helper.assertTrue(
                    KingCrimsonEraseFixture.erasing(player) && !fixture.decoys(player).isEmpty(),
                    "A positive duration leaves the native erase running until its new expiry")));
            helper.runAfterDelay(9, () -> fixture.guarded(() -> {
                helper.assertTrue(KingCrimsonEraseFixture.state(player).isIdle() && fixture.decoys(player).isEmpty()
                        && power.getAbilityCooldown(ERASE) > 0 && WorldEffects.find(level, row.key()).isEmpty(),
                        "The native erase must expire at the shortened deadline while its key is still held");
                fixture.succeed();
            }));
        }));
    }

    private static KingCrimsonEraseFixture scene(GameTestHelper helper) {
        var fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(14, 10);
        return fixture;
    }

    private static Entry eraseRow(ServerLevel level, LivingEntity owner) {
        return WorldEffects.list(level).stream()
                .filter(entry -> entry.key().modId().equals(KingCrimsonAddon.MOD_ID) && entry.owner() == owner
                        && entry.type() == Type.TIME_ERASE)
                .findFirst().orElseThrow(() -> new IllegalStateException("King Crimson time erase is missing from WorldEffects"));
    }
}
