package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwriteWire.FormKind;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.ConversionService.RecordView;
import rotp.addons.twoh.overwrite.conversion.FormAnswers;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.stand.StandOverwriteMarks;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.util.functions.DamageUtil;

/** An author with every power, whoever he writes on, and what he writes on. It sets server rules: a test with it needs its own batch. */
class TwohAuthorScene implements GameTestListener {
    static final BlockPos TARGET = new BlockPos(3, 2, 3);
    static final BlockPos OTHER = new BlockPos(5, 2, 2);
    /** Where the author stands. */
    static final BlockPos AUTHOR = new BlockPos(1, 2, 1);

    final GameTestHelper helper;
    final ServerLevel level;
    final MinecraftServer server;
    final TwohOnlinePlayer owner;
    private final List<Entity> bodies = new ArrayList<>();
    private final List<Runnable> cleanups = new ArrayList<>();
    private final boolean pvp;
    private final boolean hostile;
    private final int autoEnd;

    TwohAuthorScene(GameTestHelper helper) {
        this.helper = helper;
        level = helper.getLevel();
        server = level.getServer();
        pvp = server.isPvpAllowed();
        hostile = TwohConfig.overwriteHostileOnPlayers();
        autoEnd = TwohConfig.playerStateAutoEndSeconds();
        helper.testInfo.addListener(this);
        server.setPvpAllowed(true);
        TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.set(true);
        for (BlockPos floor : BlockPos.betweenClosed(new BlockPos(1, 1, 1), new BlockPos(6, 1, 6))) helper.setBlock(floor, Blocks.STONE);
        owner = new TwohOnlinePlayer(helper, AUTHOR);
        var stand = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(author());
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(stand)).applied()
                        && stand.summon(author(), power) && TwohSoulEnergy.grantAscension(author()),
                "Could not summon TWOH and complete Ascension");
        if (TwohCorpseLimits.restrictionsEnabled()) TwohMaterialAreaRuntimeGameTests.giveFullCorpse(author());
        TwohSoulEnergy.set(author(), 10_000_000);
        TwohOwnedItems.add(author(), Items.STICK);
    }

    ServerPlayer author() {
        return owner.player();
    }

    void onEnd(Runnable cleanup) {
        cleanups.add(cleanup);
    }

    TwohOnlinePlayer victim(BlockPos at) {
        return new TwohOnlinePlayer(helper, at);
    }

    Cow cow(BlockPos at) {
        return creature(EntityType.COW, at);
    }

    <T extends Mob> T creature(EntityType<T> kind, BlockPos at) {
        T creature = helper.spawnWithNoFreeWill(kind, at);
        creature.setNoGravity(true);
        TwohTestIsolation.of(helper).guard(creature);
        bodies.add(creature);
        return creature;
    }

    Arrow arrow(BlockPos at) {
        var arrow = helper.spawn(EntityType.ARROW, at);
        arrow.setNoGravity(true);
        arrow.setDeltaMovement(Vec3.ZERO);
        bodies.add(arrow);
        return arrow;
    }

    BlockPos block(BlockPos at) {
        helper.setBlock(at, Blocks.DIRT);
        return helper.absolutePos(at);
    }

    @Nullable Entity loaded(UUID id) {
        return level.getEntity(id);
    }

    List<ItemEntity> items() {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(TARGET)).inflate(6), Entity::isAlive);
    }

    static TwohOverwriteOrder order(String operation) {
        return order(operation, 0);
    }

    static TwohOverwriteOrder order(String operation, double magnitude) {
        return new TwohOverwriteOrder(TheWorldOverHeavenAddon.id(operation), TargetMode.CROSSHAIR, magnitude, "", "", false, null);
    }

    static TwohOverwriteOrder form(FormKind kind, ResourceLocation id) {
        return form(kind, id, 0);
    }

    static TwohOverwriteOrder form(FormKind kind, ResourceLocation id, int seconds) {
        return new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("form"), TargetMode.CROSSHAIR, 0, "", "", false, null,
                new TwohOverwriteOrder.ResultSelection(kind, id, 1, FormAnswers.NONE.withSeconds(seconds)));
    }

    void write(LivingEntity target, TwohOverwriteOrder order) {
        helper.assertTrue(OverwriteMarks.contact(author(), target), "Could not mark " + target);
        write(new TwohOverwriteRuntime.Bound(TargetKind.MARK, target.getUUID(), false), order);
    }

    void write(TwohOverwriteRuntime.Bound target, TwohOverwriteOrder order) {
        int row = switch (target.kind()) {
            case MARK, DEAD, CELL -> 0;
            default -> -1;
        };
        var result = TwohOverwriteWrites.write(author(), target, new TargetRef(target.kind(), row), order);
        helper.assertValueEqual(result.code(), ResultCode.SUCCESS, "The result of " + order.id());
    }

    OverwritePagePayload page() {
        helper.assertTrue(new TwohOverwriteRuntime().openPage(author()), "The page did not open");
        var state = TwohOverwriteRuntime.state(author());
        return state.session.open(author(), state);
    }

    void press(OverwritePagePayload page, TargetRef row, TwohOverwriteOrder order) {
        TwohOverwriteWrites.arm(author(), new OverwriteClientPayloads.Arm(page.nonce(), row, order.wire(-1), -1));
    }

    @Nullable RecordView form(UUID being) {
        return ConversionService.recordsFor(author()).stream().filter(form -> form.subject().equals(being)).findFirst().orElse(null);
    }

    void giveStand(ServerPlayer user) {
        PowerClass.STAND.attachGet(user).setStand(ModStands.THE_WORLD.get());
    }

    void eraseStand(ServerPlayer user) {
        orderStandErased(user);
        helper.assertTrue(!StandPower.get(user).hasPower() && StandOverwrites.records(user).size() == 1, "The Stand was not erased");
    }

    /** His Stand comes, is touched and chosen on the page for the erasing, whatever comes of that. */
    void orderStandErased(ServerPlayer user) {
        orderOnStand(user, "stand_erase");
    }

    /** The same for another operation on a Stand, and for a creature that has one. */
    void orderOnStand(LivingEntity user, String operation) {
        var power = StandPower.get(user);
        var written = power.getPowerType();
        helper.assertTrue(written.summon(user, power), "The victim's Stand did not come");
        var blow = DamageUtil.make(level, ModDamageTypes.STAND_ATTACK, StandPower.get(author()).getSummonedStandEntity());
        helper.assertTrue(StandOverwriteMarks.record(author(), power.getSummonedStandEntity(), blow), "Could not mark the Stand");
        var page = page();
        var row = page.stands().stream().filter(stand -> stand.standId().equals(written.getId())).findFirst().orElse(null);
        helper.assertTrue(row != null, "The page does not show the Stand");
        press(page, new TargetRef(TargetKind.STAND, row.row()), order(operation));
    }

    void hold(Arrow arrow) {
        helper.assertTrue(TwohProjectileStasis.freeze(author(), arrow, TheWorldOverHeavenAddon.id("proj_stasis"), 10, Optional.empty()),
                "Could not hold the arrow");
    }

    void harden(BlockPos at) {
        var stand = StandPower.get(author()).getSummonedStandEntity();
        stand.setManuallyControlled(true);
        stand.setPos(Vec3.atBottomCenterOf(at).add(0, 1, 0));
        var target = new BlockOverwrites.Target(level.dimension(), at, level.getBlockState(at).getBlock());
        var definition = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("block_harden"));
        var quote = BlockOverwrites.quote(author(), stand, target, definition, "single", 1, 1);
        helper.assertTrue(quote.plan() != null && BlockOverwrites.apply(author(), stand, quote.plan(), quote.souls()),
                "Could not harden the block: " + quote.code());
    }

    List<BlockOverwrites.ListedWrite> hardened() {
        return BlockOverwrites.list(level, owner.id(), null);
    }

    void assertBack(LivingEntity creature) {
        helper.assertTrue(loaded(creature.getUUID()) instanceof LivingEntity back && back.isAlive() && back.getType() == creature.getType(),
                "The creature must be there again as it was");
    }

    void assertFree(TwohOnlinePlayer victim) {
        for (int tick = 0; tick < 5; tick++) victim.tick();
        var player = victim.player();
        helper.assertTrue(player.isAlive() && !player.isSpectator() && !PlayerVessels.isBound(player) && form(player.getUUID()) == null,
                "The player must have his own body and mode: spectator=" + player.isSpectator() + " bound=" + PlayerVessels.isBound(player));
    }

    void close() {
        cleanups.forEach(Runnable::run);
        if (author() == null) owner.login();
        for (RecordView form : ConversionService.recordsFor(author())) {
            var undone = ConversionService.restore(author(), form.id(), () -> true);
            while (undone.success() && undone.recordId() != null) {
                undone = ConversionService.restore(author(), undone.recordId(), () -> true);
            }
        }
        for (var row : StandOverwrites.authored(author())) StandOverwrites.restore(author(), row.id());
        for (var row : hardened()) BlockOverwrites.revoke(server, row.id());
        for (Entity body : bodies) {
            var present = loaded(body.getUUID());
            if (present != null) present.discard();
        }
        items().forEach(Entity::discard);
        server.setPvpAllowed(pvp);
        TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.set(hostile);
        TwohConfig.PLAYER_STATE_AUTO_END_SECONDS.set(autoEnd);
    }

    @Override public void testStructureLoaded(GameTestInfo test) {}
    @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
    @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
    @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
}
