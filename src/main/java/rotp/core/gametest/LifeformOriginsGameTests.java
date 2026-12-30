package rotp.core.gametest;

import java.util.List;
import java.util.UUID;

import rotp.core.api.history.MadeOf;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.core.JojoMod;
import rotp.core.gametest.AreaOwnersGameTests.Maker;
import rotp.core.impl.stands.goldexperience.GETransformationEntity;
import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LifeformOriginsGameTests {
	private static final String BATCH = "jojo_ripples_lifeform_origins_";
	private final WorldHistoryScene scene;
	private final Maker maker;
	private final ServerPlayer holder;
	private final AABB floor;
	private final int size;
	private WholeWorldSession mark;

	@GameTest(template = "empty", timeoutTicks = 200, batch = BATCH + "ground")
	public static void theWholeStackThrownDownAndGivenLifeComesBackOnce(GameTestHelper helper) {
		new LifeformOriginsGameTests(helper, true).play(false);
	}

	@GameTest(template = "empty", timeoutTicks = 200, batch = BATCH + "bag")
	public static void theMakerCannotGetBackTheDiamondTheHolderPickedUp(GameTestHelper helper) {
		new LifeformOriginsGameTests(helper, false).play(false);
	}

	@GameTest(template = "empty", timeoutTicks = 200, batch = BATCH + "record")
	public static void theLifeformRecordCannotReturnTheDiamondAgain(GameTestHelper helper) {
		new LifeformOriginsGameTests(helper, false).play(true);
	}

	private LifeformOriginsGameTests(GameTestHelper helper, boolean ground) {
		scene = new WorldHistoryScene(helper);
		scene.floor(2);
		floor = AABB.encapsulatingFullBlocks(scene.at(-1, 0, -1), scene.at(5, 5, 5)).inflate(1);
		maker = new Maker(scene, 0.5, 0.5);
		helper.onEachTick(maker::tick);
		holder = ground ? maker.player() : scene.player(4.5, 2, 4.5);
		holder.setGameMode(GameType.SURVIVAL);
		size = ground ? 64 : 1;
	}

	private void play(boolean during) {
		boolean ground = holder == maker.player();
		maker.player().setItemInHand(ground ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND,
				new ItemStack(Items.DIAMOND, size));
		if (ground) {
			scene.helper.assertTrue(holder.drop(true), "the stack must leave the bag");
			ItemEntity thrown = drops().getFirst();
			thrown.setDeltaMovement(Vec3.ZERO);
			thrown.setPos(scene.at(2, 2, 2).getBottomCenter());
		}
		count(ground ? size : 0, ground ? 0 : size, 0, 0);
		if (!during) mark = WorldHistorySquareGameTests.open(scene, ground ? "thrown" : "bag");
		scene.helper.runAfterDelay(2, () -> {
			ActionTarget target = ground ? new ActionTarget(drops().getFirst()) : ActionTarget.EMPTY;
			UUID bird = maker.giveLife(target, scene.at(2, 2, 2));
			scene.when(() -> scene.level.getEntity(bird) instanceof Chicken, 120, "the chicken is born", () -> {
				count(0, 0, 0, size);
				if (during) mark = WorldHistorySquareGameTests.open(scene, "chicken");
				scene.helper.runAfterDelay(2, () -> {
					maker.takeLifeBack(bird);
					scene.when(() -> !drops().isEmpty(), 50, "the diamonds return", this::pickUp);
				});
			});
		});
	}

	private void pickUp() {
		scene.helper.runAfterDelay(2, () -> {
			count(size, 0, 0, 0);
			ItemEntity item = drops().getFirst();
			holder.moveTo(item.position());
			item.playerTouch(holder);
			count(0, 0, size, 0);
			scene.helper.runAfterDelay(2, () -> {
				scene.rewind(mark, RewindRequest.EVERYTHING.leaving(holder.getUUID()).withoutWhatOthersGot());
				scene.helper.runAfterDelay(1, () -> {
					scene.rewound();
					count(0, 0, size, 0);
					scene.helper.succeed();
				});
			});
		});
	}

	private List<ItemEntity> drops() {
		return scene.level.getEntitiesOfClass(ItemEntity.class, floor, item -> item.isAlive() && item.getItem().is(Items.DIAMOND));
	}

	// Count at rest. A forming body shows just one diamond, even when it was made from a stack.
	private void count(int ground, int otherBag, int kept, int record) {
		List<GETransformationEntity> shells = scene.level.getEntitiesOfClass(GETransformationEntity.class, floor, Entity::isAlive);
		int held = 0;
		for (var effect : maker.work()) {
			MadeOf source = effect.targetMadeOf();
			if (source == null) continue;
			ItemStack stack = source.entity() == null ? source.item()
					: ItemStack.parseOptional(scene.level.registryAccess(), source.entity().getCompound("Item"));
			if (stack.is(Items.DIAMOND)) held += stack.getCount();
		}
		List<Integer> found = List.of(drops().stream().mapToInt(item -> item.getItem().getCount()).sum(),
				maker.player() == holder ? 0 : maker.player().getInventory().countItem(Items.DIAMOND),
				holder.getInventory().countItem(Items.DIAMOND), held, shells.size());
		List<Integer> expected = List.of(ground, otherBag, kept, record, 0);
		scene.helper.assertTrue(found.equals(expected), "ground, maker, holder, record, shells: " + found + ", expected " + expected);
	}
}
