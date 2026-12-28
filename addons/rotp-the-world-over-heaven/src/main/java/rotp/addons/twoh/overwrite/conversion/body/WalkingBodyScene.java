package rotp.addons.twoh.overwrite.conversion.body;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.FormAnswers;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** A floor, everything the test puts on it, and who turns it into blocks. Nothing of it outlives the test. */
final class WalkingBodyScene implements GameTestListener {
    static final Vec3 MIDDLE = new Vec3(2.5, 2, 2.5);
    /** Too little to be seen, and yet nobody who does it stands still. */
    private static final double SHUFFLE = 0.002;

    private final GameTestHelper helper;
    private final TwohMockPlayer author;
    private final List<UUID> records = new ArrayList<>();
    private final List<UUID> own = new ArrayList<>();
    @Nullable private WholeWorldSession history;

    WalkingBodyScene(GameTestHelper helper) {
        this.helper = helper;
        for (BlockPos pos : BlockPos.betweenClosed(0, 1, 0, 4, 1, 4)) helper.setBlock(pos, Blocks.OBSIDIAN);
        // The barriers of the small template stand in the middle of this.
        for (BlockPos pos : BlockPos.betweenClosed(-1, 2, -1, 4, 3, 4)) helper.setBlock(pos, Blocks.AIR);
        helper.testInfo.addListener(this);
        author = new TwohMockPlayer(helper);
    }

    <E extends Mob> E being(EntityType<E> type, Vec3 local) {
        E being = own(helper.spawnWithNoFreeWill(type, local));
        TwohTestIsolation.of(helper).guard(being);
        return being;
    }

    <E extends Entity> E own(E entity) {
        own.add(entity.getUUID());
        return entity;
    }

    /** A Stand out beside a user who stands at this point. */
    StandEntity stand(Vec3 local) {
        var user = new TwohMockPlayer(helper);
        user.setPos(helper.absoluteVec(local));
        helper.getLevel().addNewPlayer(user);
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(user);
        power.setStand(type);
        helper.assertTrue(type.summon(user, power), "Could not summon a Stand");
        return power.getSummonedStandEntity();
    }

    LivingEntity wear(LivingEntity being, Block block) {
        change(being, block, 0);
        return being;
    }

    /** The same for one that never stands still, and so never settles. */
    LivingEntity walking(LivingEntity being, Block block) {
        helper.onEachTick(() -> being.setPos(being.getX() + (helper.getTick() % 2 == 0 ? SHUFFLE : -SHUFFLE), being.getY(), being.getZ()));
        return wear(being, block);
    }

    /** @param seconds 0 = until it is undone */
    UUID change(LivingEntity being, Block block, int seconds) {
        UUID record = convert(being, block, new FormAnswers(seconds, true, false, false));
        helper.assertTrue(WalkingForms.of(being) != null, "It does not walk about as " + block);
        return record;
    }

    /** It lies in this block from now on, which stands where the being stood. */
    UUID enclose(LivingEntity being, Block block) {
        return convert(being, block, FormAnswers.NONE);
    }

    private UUID convert(LivingEntity being, Block block, FormAnswers answers) {
        var outcome = ConversionService.convert(author, being, ConversionResult.block(block.defaultBlockState()), answers, 0, null, () -> true);
        helper.assertTrue(outcome.success(), "Could not become " + block + ": " + outcome.code());
        records.add(outcome.recordId());
        return outcome.recordId();
    }

    ConversionService.Outcome undo(UUID record) {
        return ConversionService.restore(author, record, () -> true);
    }

    void closes(WholeWorldSession opened) {
        history = opened;
    }

    int dropped(Item item) {
        return items().stream().map(ItemEntity::getItem).filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    private List<ItemEntity> items() {
        Vec3 middle = helper.absoluteVec(MIDDLE);
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, AABB.ofSize(middle, 7, 7, 7));
    }

    private void close() {
        if (history != null) history.close();
        records.forEach(record -> ConversionService.restoreAsAdmin(helper.getLevel().getServer(), record));
        items().forEach(Entity::discard);
        for (UUID id : own) {
            Entity left = helper.getLevel().getEntity(id);
            if (left != null) left.discard();
        }
    }

    @Override public void testStructureLoaded(GameTestInfo test) {}
    @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
    @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
    @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
}
