package rotp.core.gametest;

import java.util.List;
import java.util.UUID;

import rotp.core.api.creature.LifeformCopies;
import rotp.core.api.creature.LifeformGenes;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.gametest.AreaOwnersGameTests.Maker;
import rotp.core.impl.stands.goldexperience.GETransformationEntity;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;

final class GeneMaterialScene {
	private static final int SIZE = 4;
	private final WorldHistoryScene scene;
	private final AABB floor;
	private final Maker maker;
	private final ServerPlayer holder;
	private final UUID gene;
	private final WholeWorldSession mark;

	static void play(GameTestHelper helper) {
		GeneMaterialScene test = new GeneMaterialScene(helper);
		helper.onEachTick(test.maker::tick);
		helper.runAfterDelay(2, test::create);
	}

	private GeneMaterialScene(GameTestHelper helper) {
		scene = new WorldHistoryScene(helper);
		scene.floor(2);
		floor = AABB.encapsulatingFullBlocks(scene.at(-1, 0, -1), scene.at(5, 5, 5)).inflate(1);
		maker = new Maker(scene, 0.5, 0.5);
		holder = scene.player(4.5, 2, 4.5);
		holder.setGameMode(GameType.SURVIVAL);
		StandPower power = StandPower.get(maker.player());
		power.setResolveLevel(power.getMaxResolveLevel());
		gene = LifeformGenes.extract(maker.player(), EntityType.CHICKEN.create(scene.level)).orElseThrow().id();
		helper.assertTrue(GoldExperienceLifeformState.get(maker.player()).selectGene(gene), "the chicken gene must be selected");
		maker.player().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.DIAMOND, SIZE));
		count(SIZE, 0, 0, 0);
		mark = WorldHistorySquareGameTests.open(scene, "gene_material");
	}

	private void create() {
		UUID bird = maker.giveLife(ActionTarget.EMPTY, scene.at(2, 2, 2));
		scene.when(() -> scene.level.getEntity(bird) instanceof Chicken, 120, "the gene copy is born", () -> {
			count(0, 0, 0, 1);
			maker.takeLifeBack(bird);
			scene.when(() -> drops().stream().anyMatch(item -> !item.hasPickUpDelay()), 50,
					"the returned material can be picked up", this::pickUp);
		});
	}

	private void pickUp() {
		count(0, 0, SIZE, 0);
		ItemEntity item = drops().getFirst();
		holder.moveTo(item.position());
		item.playerTouch(holder);
		count(0, SIZE, 0, 0);
		scene.helper.runAfterDelay(2, () -> {
			scene.rewind(mark, RewindRequest.EVERYTHING.leaving(holder.getUUID()).withoutWhatOthersGot());
			scene.helper.runAfterDelay(1, () -> {
				scene.rewound();
				count(0, SIZE, 0, 0);
				scene.helper.succeed();
			});
		});
	}

	private List<ItemEntity> drops() {
		return scene.level.getEntitiesOfClass(ItemEntity.class, floor, item -> item.isAlive() && item.getItem().is(Items.DIAMOND));
	}

	private void count(int otherBag, int kept, int ground, int copies) {
		var work = maker.work();
		List<Integer> found = List.of(maker.player().getInventory().countItem(Items.DIAMOND),
				holder.getInventory().countItem(Items.DIAMOND),
				drops().stream().mapToInt(item -> item.getItem().getCount()).sum(), work.size(),
				scene.level.getEntitiesOfClass(Chicken.class, floor, LifeformCopies::isCopy).size(),
				scene.level.getEntitiesOfClass(GETransformationEntity.class, floor, Entity::isAlive).size());
		List<Integer> expected = List.of(otherBag, kept, ground, copies, copies, 0);
		scene.helper.assertTrue(found.equals(expected),
				"maker, holder, ground, records, copies, shells: " + found + ", expected " + expected);
		for (var effect : work) {
			scene.helper.assertTrue(gene.equals(effect.geneCopyId())
					&& ItemStack.matches(effect.getItemView(), new ItemStack(Items.DIAMOND, SIZE)),
					"the copy record must hold the whole offhand stack");
		}
	}
}
