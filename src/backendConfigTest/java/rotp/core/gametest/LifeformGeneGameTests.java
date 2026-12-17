package rotp.core.gametest;

import java.util.List;
import java.util.UUID;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.LifeformBudgets;
import rotp.core.api.creature.LifeformCopies;
import rotp.core.api.creature.LifeformGene;
import rotp.core.api.creature.LifeformGenes;
import rotp.core.api.creature.LifeformPoints;
import rotp.core.api.creature.LifeformTier;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GETransformationEntity;
import rotp.core.impl.stands.goldexperience.GoldExperienceCreateLifeformAbility;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeforms;
import rotp.core.impl.stands.goldexperience.GoldExperienceOrders;
import rotp.core.impl.stands.goldexperience.LifeformBudgetConfig;
import rotp.core.init.ModEntityAttributes;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModItems;
import rotp.core.init.power.ModStands;
import rotp.core.mrpresident.MrPresidentRoomStateOwner;
import rotp.core.network.s2c.TrGELifeformGenesPacket;
import rotp.core.network.s2c.TrGELifeformStatePacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.uniqueness.PlayerStandRegistry;
import rotp.core.subsystems.uniqueness.StandUniqueness;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LifeformGeneGameTests {
	private static final String BATCH = "ge_genes";
	private static final String UNDEAD_BATCH = "ge_undead_option";
	private static final String CAPACITY_BATCH = "ge_undead_gene_capacity";
	private static final String ZOMBIE = "minecraft:zombie";
	private static final ResourceLocation REQUIEM = JojoMod.resLoc("silver_chariot");

	private LifeformGeneGameTests() {}

	@GameTest(template = "empty", batch = CAPACITY_BATCH)
	public static void hiddenUndeadGenesFreeSlotsAndReturnAsOverflow(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 286);
		var owner = scene.player("HiddenGeneSlots", scene.at(0, 0));
		var power = scene.goldExperience(owner, false);
		power.setResolveLevel(power.getMaxResolveLevel());
		var state = GoldExperienceLifeformState.get(owner);
		var zombie = scene.mob(EntityType.ZOMBIE, scene.at(2, 1), false);
		var pig = scene.mob(EntityType.PIG, scene.at(2, 2), false);
		var option = LifeformBudgetConfig.get().lifeformAllowUndead;
		boolean previous = option.get();
		try {
			useGeneCap(5);
			option.set(true);
			var firstZombie = LifeformGenes.extract(owner, zombie).orElseThrow();
			var secondZombie = LifeformGenes.extract(owner, zombie).orElseThrow();
			var firstPig = LifeformGenes.extract(owner, pig).orElseThrow();
			LifeformGenes.extract(owner, pig).orElseThrow();
			LifeformGenes.extract(owner, pig).orElseThrow();
			option.set(false);
			helper.assertTrue(LifeformGenes.refusal(owner, pig) == null,
					"Hidden undead genes still occupied extraction slots");
			owner.recordPackets();
			state.openRoster(owner);
			var hidden = owner.sent(TrGELifeformGenesPacket.class).getLast();
			helper.assertTrue(hidden.cap() == 5 && hidden.genes().size() == 3 && hidden.hiddenCount() == 2,
					"Roster did not show three visible and two hidden genes");
			var wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), scene.level.registryAccess());
			try {
				TrGELifeformGenesPacket.Handler.STREAM_CODEC.encode(wire, hidden);
				var decoded = TrGELifeformGenesPacket.Handler.STREAM_CODEC.decode(wire);
				var receiver = scene.player("HiddenGeneWire", scene.at(4, 0));
				var received = GoldExperienceLifeformState.get(receiver);
				received.applyGeneSync(decoded);
				helper.assertTrue(decoded.equals(hidden) && !wire.isReadable() && received.hiddenGeneCountFromSync() == 2,
						"The hidden gene count did not survive the wire and receiver");
			}
			finally {
				wire.release();
			}
			LifeformGenes.extract(owner, pig).orElseThrow();
			LifeformGenes.extract(owner, pig).orElseThrow();
			helper.assertTrue("ge_gene_library_full".equals(LifeformGenes.refusal(owner, pig)),
					"Visible genes could exceed their cap while undead were disabled");
			option.set(true);
			state.syncToPlayer(owner);
			var overflow = owner.sent(TrGELifeformGenesPacket.class).getLast();
			helper.assertTrue(overflow.cap() == 5 && overflow.genes().size() == 7 && overflow.hiddenCount() == 0,
					"Re-enabling lost the saved genes or concealed the overflow");
			helper.assertTrue("ge_gene_library_full".equals(LifeformGenes.refusal(owner, pig)),
					"Overflow after re-enabling did not block new extraction");
			helper.assertTrue(state.forgetGene(firstZombie.id()) && state.forgetGene(secondZombie.id()), "Returned genes could not be deleted");
			helper.assertTrue("ge_gene_library_full".equals(LifeformGenes.refusal(owner, pig)), "Exactly at cap could still extract");
			helper.assertTrue(state.forgetGene(firstPig.id()) && LifeformGenes.extract(owner, pig).isPresent(),
					"Extraction did not resume below the cap");
		}
		finally {
			option.set(previous);
			LifeformCopies.forgetProfile(ModStands.GOLD_EXPERIENCE.getId());
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = CAPACITY_BATCH)
	public static void fullHiddenLibraryRoundTripsWithASecondFullLibrary(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 287);
		var owner = scene.player("FullHiddenGenes", scene.at(0, 0));
		var power = scene.goldExperience(owner, false);
		power.setResolveLevel(power.getMaxResolveLevel());
		var state = GoldExperienceLifeformState.get(owner);
		var zombie = scene.mob(EntityType.ZOMBIE, scene.at(2, 1), false);
		var pig = scene.mob(EntityType.PIG, scene.at(2, 2), false);
		var option = LifeformBudgetConfig.get().lifeformAllowUndead;
		boolean previous = option.get();
		int cap = LifeformGenes.MAX_GENES;
		try {
			useGeneCap(cap);
			option.set(true);
			for (int i = 0; i < cap; i++) LifeformGenes.extract(owner, zombie).orElseThrow();
			option.set(false);
			for (int i = 0; i < cap; i++) {
				helper.assertTrue(LifeformGenes.extract(owner, pig).isPresent(),
						"Full hidden library prevented a visible gene from being extracted");
			}
			helper.assertTrue(LifeformGenes.library(owner).size() == 2 * cap, "New genes beyond the old storage cap were dropped");
			state.deserializeNBT(scene.level.registryAccess(), state.serializeNBT(scene.level.registryAccess()));
			helper.assertTrue(LifeformGenes.library(owner).size() == 2 * cap, "Loading truncated the combined library");
			option.set(true);
			owner.recordPackets();
			state.openRoster(owner);
			var sent = owner.sent(TrGELifeformGenesPacket.class).getLast();
			helper.assertTrue(sent.genes().size() == 2 * cap && sent.cap() == cap && sent.hiddenCount() == 0,
					"The combined library did not fit the displayed overflow");
		}
		finally {
			option.set(previous);
			LifeformCopies.forgetProfile(ModStands.GOLD_EXPERIENCE.getId());
		}
		helper.succeed();
	}

	private static void useGeneCap(int cap) {
		LifeformCopies.registerProfile(ModStands.GOLD_EXPERIENCE.getId(),
				power -> new LifeformCopies.Profile(false, cap, 60, 0.5, 0.5, 0.6, 0.25, 0.5, 0.5));
	}

	@GameTest(template = "empty", batch = UNDEAD_BATCH)
	public static void geUndeadObservationSurvivesCreationSetting(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 283);
		var owner = scene.player("UndeadRoster", scene.at(0, 0));
		var power = scene.goldExperience(owner, false);
		power.setResolveLevel(power.getMaxResolveLevel());
		owner.recordPackets();
		var state = GoldExperienceLifeformState.get(owner);
		var zombie = scene.mob(EntityType.ZOMBIE, scene.at(2, 1), false);
		var rabbit = scene.mob(EntityType.RABBIT, scene.at(2, 2), false);
		var option = LifeformBudgetConfig.get().lifeformAllowUndead;
		boolean previous = option.get();
		helper.assertFalse(option.getDefault(), "Undead creation must default to off");
		try {
			option.set(false);
			helper.assertTrue(state.learnLifeformsForEntity(zombie, scene.level) && state.hasMetLifeform(ZOMBIE),
					"Encounter did not record the zombie with creation off");
			helper.assertFalse(GoldExperienceCreateLifeformAbility.creationCondition(owner, ZOMBIE).isPositive(),
					"Zombie creation was allowed with the setting off");
			state.learnLifeformsForEntity(rabbit, scene.level);
			state.setSelected("minecraft:rabbit");
			state.setSelected(ZOMBIE);
			state.openRoster(owner);
			var off = owner.sent(TrGELifeformStatePacket.class).getLast();
			helper.assertTrue(!off.lifeformAllowUndead() && "minecraft:rabbit".equals(off.selectedLifeformId())
					&& !off.metLifeformIds().contains(ZOMBIE),
					"Disabled zombie was sent in the roster or accepted as a selection");

			option.set(true);
			state.syncToPlayer(owner);
			var on = owner.sent(TrGELifeformStatePacket.class).getLast();
			int row = on.metLifeformIds().indexOf(ZOMBIE);
			var kind = GoldExperienceLifeforms.subtypeFromId(ZOMBIE).orElseThrow();
			helper.assertTrue(on.lifeformAllowUndead() && row >= 0 && on.kindCosts().get(row).points() == LifeformPoints.of(kind, scene.level),
					"Enabled zombie did not appear at its normal point cost without another encounter");
			state.setSelected(ZOMBIE);
			helper.assertTrue(ZOMBIE.equals(state.selectedLifeformId()), "Enabled zombie could not be selected");
			Entity created = GoldExperienceCreateLifeformAbility.createSelectedLifeformEntity(scene.level, owner);
			helper.assertTrue(created != null && created.getType() == EntityType.ZOMBIE, "Enabled zombie could not be created");
			created.discard();

			option.set(false);
			state.deserializeNBT(scene.level.registryAccess(), state.serializeNBT(scene.level.registryAccess()));
			state.syncToPlayer(owner);
			var disabledAgain = owner.sent(TrGELifeformStatePacket.class).getLast();
			helper.assertTrue(state.hasMetLifeform(ZOMBIE) && !disabledAgain.lifeformAllowUndead() && !disabledAgain.metLifeformIds().contains(ZOMBIE)
					&& "minecraft:rabbit".equals(disabledAgain.selectedLifeformId())
					&& !GoldExperienceCreateLifeformAbility.creationCondition(owner, ZOMBIE).isPositive(),
					"Disabling again lost history or kept the zombie eligible");
		}
		finally {
			option.set(previous);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = UNDEAD_BATCH)
	public static void geUndeadGenesFollowCreationSetting(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 284);
		var owner = scene.player("UndeadGene", scene.at(0, 0));
		var power = scene.goldExperience(owner, false);
		power.setResolveLevel(power.getMaxResolveLevel());
		owner.recordPackets();
		var state = GoldExperienceLifeformState.get(owner);
		var zombie = scene.mob(EntityType.ZOMBIE, scene.at(2, 1), false);
		PowerClass.STAND.attachGet(zombie).setStand(ModStands.STAR_PLATINUM.get());
		var option = LifeformBudgetConfig.get().lifeformAllowUndead;
		boolean previous = option.get();
		try {
			option.set(false);
			helper.assertTrue(LifeformGenes.extract(owner, zombie).isEmpty(), "Disabled undead yielded a gene");
			option.set(true);
			helper.assertTrue(LifeformGenes.refusal(owner, zombie) == null, "Enabled undead Stand user was refused");
			var gene = LifeformGenes.extract(owner, zombie).orElseThrow();
			var copy = LifeformCopies.plan(power, gene).orElseThrow();
			helper.assertTrue(ModStands.STAR_PLATINUM.getId().equals(gene.standId())
					&& copy.points() == LifeformPoints.copyPoints(LifeformPoints.of(copy.kind(), scene.level), true)
					&& LifeformCopies.creationCondition(power, copy).isPositive(), "Enabled undead copy was refused or mispriced");
			state.openRoster(owner);
			helper.assertTrue(state.selectGene(gene.id()), "Enabled undead gene could not be selected");
			option.set(false);
			state.syncToPlayer(owner);
			helper.assertTrue(state.gene(gene.id()) != null && !state.selectGene(gene.id())
					&& !LifeformCopies.creationCondition(power, copy).isPositive()
					&& owner.sent(TrGELifeformGenesPacket.class).getLast().genes().isEmpty()
					&& owner.sent(TrGELifeformStatePacket.class).getLast().selectedGeneId() == null,
					"Disabled undead gene was lost, selectable, visible, or remained selected");
			option.set(true);
			state.syncToPlayer(owner);
			helper.assertTrue(owner.sent(TrGELifeformGenesPacket.class).getLast().genes().stream()
					.anyMatch(row -> row.gene().id().equals(gene.id())), "Re-enabling did not restore the saved gene row");
		}
		finally {
			option.set(previous);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = UNDEAD_BATCH)
	public static void gerUndeadBossRetainsItsGeneException(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 285);
		var owner = scene.player("UndeadBoss", scene.at(0, 0));
		var geOwner = scene.player("UndeadBossGE", scene.at(0, 2));
		var power = mockRequiem(scene, owner);
		var ge = scene.goldExperience(geOwner, false);
		ge.setResolveLevel(ge.getMaxResolveLevel());
		var wither = EntityType.WITHER.create(scene.level);
		var poweredWither = EntityType.WITHER.create(scene.level);
		var dragon = EntityType.ENDER_DRAGON.create(scene.level);
		PowerClass.STAND.attachGet(poweredWither).setStand(ModStands.STAR_PLATINUM.get());
		var option = LifeformBudgetConfig.get().lifeformAllowUndead;
		boolean previous = option.get();
		try {
			for (boolean allowUndead : new boolean[] {false, true}) {
				option.set(allowUndead);
				var state = GoldExperienceLifeformState.get(owner);
				helper.assertFalse(state.learnLifeformsForEntity(wither, scene.level)
						|| state.learnLifeformsForEntity(dragon, scene.level)
						|| GoldExperienceLifeforms.isValidLifeformId("minecraft:wither", scene.level)
						|| GoldExperienceLifeforms.isValidLifeformId("minecraft:ender_dragon", scene.level),
						"Setting changed ordinary admission for a boss");
				for (var boss : List.of(wither, dragon)) {
					helper.assertTrue(LifeformGenes.refusal(owner, boss) == null,
							"Requiem lost the gene exception for " + boss.getType() + " with the setting " + allowUndead);
					var gene = LifeformGenes.extract(owner, boss).orElseThrow();
					var copy = LifeformCopies.plan(power, gene).orElseThrow();
					helper.assertTrue(copy.boss() && copy.points() == LifeformTier.of(power).pointCap()
							&& LifeformCopies.creationCondition(power, copy).isPositive(), "Boss copy exception or full-budget cost changed");
				}
				helper.assertTrue("ge_gene_boss".equals(LifeformGenes.refusal(geOwner, wither))
						&& "ge_gene_boss".equals(LifeformGenes.refusal(geOwner, dragon)), "GE gained access to a boss gene");
				helper.assertTrue("ge_gene_undead".equals(LifeformGenes.refusal(owner, poweredWither)),
						"An undead boss with a Stand yielded a gene");
				var saved = new LifeformGene(UUID.randomUUID(), "minecraft:wither", poweredWither.getName(),
						ModStands.STAR_PLATINUM.getId(), 0, new CompoundTag(), 0);
				var rejectedCopy = LifeformCopies.plan(power, saved).orElseThrow();
				helper.assertFalse(LifeformCopies.creationCondition(power, rejectedCopy).isPositive(),
						"An undead boss gene with a Stand was accepted");
			}
		}
		finally {
			option.set(previous);
			wither.discard();
			poweredWither.discard();
			dragon.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void extractionRequiresResolveAndRejectsUndeadAndCopies(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 260);
		var owner = scene.player("GeneExtractor", scene.at(0, 0));
		StandPower power = scene.goldExperience(owner, false);
		power.setResolveLevel(0);
		var pig = scene.mob(EntityType.PIG, scene.at(2, 1), false);
		helper.assertTrue(LifeformGenes.extract(owner, pig).isEmpty(), "A GE user below full Resolve extracted a gene");
		power.setResolveLevel(power.getMaxResolveLevel());
		var zombie = scene.mob(EntityType.ZOMBIE, scene.at(2, 2), false);
		PowerClass.STAND.attachGet(zombie).setStand(ModStands.STAR_PLATINUM.get());
		helper.assertTrue("ge_gene_undead".equals(LifeformGenes.refusal(owner, zombie)), "Undead Stand user was allowed");
		var dragon = EntityType.ENDER_DRAGON.create(scene.level);
		helper.assertTrue("ge_gene_boss".equals(LifeformGenes.refusal(owner, dragon)), "GE could extract from a boss");
		dragon.discard();
		pig.getPersistentData().putBoolean(GECreatedLifeformEffect.GENE_COPY_TAG, true);
		helper.assertTrue(LifeformGenes.extract(owner, pig).isEmpty(), "A manufactured lifeform yielded genes");
		pig.getPersistentData().remove(GECreatedLifeformEffect.GENE_COPY_TAG);
		helper.assertTrue(LifeformGenes.extract(owner, pig).isPresent() && GoldExperienceLifeformState.get(owner).hasMetLifeform("minecraft:pig"),
				"Extraction did not record the observed kind");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 90)
	public static void extractionLosingAimDoesNotSpendStaminaOrStartCooldown(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 267);
		var owner = scene.player("GeneAim", scene.at(0, 0));
		var power = scene.goldExperience(owner, true);
		owner.getAbilities().instabuild = false;
		power.setResolveLevel(power.getMaxResolveLevel());
		power.setStamina(power.getMaxStamina());
		var pig = scene.mob(EntityType.PIG, scene.at(2, 1), false);
		var cow = scene.mob(EntityType.COW, scene.at(3, 2), false);
		var component = LivingComponentAction.getComponent(owner);
		component.entityAim.setTarget(new ActionTarget(pig));
		pressExtraction(owner, power, (short) 167);
		helper.startSequence().thenWaitUntil(() -> {
			var action = power.getSummonedStandEntity().getCurStandAction();
			helper.assertTrue(action != null && action.getPhase() == ActionPhase.PERFORM && action.getPhaseTick() >= 1,
					"Extraction has not reached its perform phase");
		}).thenExecute(() -> component.entityAim.setTarget(new ActionTarget(cow)))
				.thenExecuteAfter(2, () -> component.entityAim.setTarget(new ActionTarget(pig)))
				.thenExecuteAfter(16, () -> {
					helper.assertTrue(LifeformGenes.library(owner).isEmpty() && power.getAbilityCooldown("gene_extract") == 0
									&& power.getStamina() == power.getMaxStamina(),
							"Leaving the target during extraction spent stamina or started a cooldown");
					pressExtraction(owner, power, (short) 168);
				}).thenExecuteAfter(20, () -> {
					helper.assertTrue(LifeformGenes.library(owner).size() == 1 && power.getAbilityCooldown("gene_extract") > 0,
							"A completed ten-tick extraction did not save and start its cooldown");
				}).thenSucceed();
	}

	private static void pressExtraction(CreatureScene.TestPlayer owner, StandPower power, short key) {
		var ability = power.getAbility("gene_extract");
		AbilityInput.keyPress(key, ability, owner, null, InputMethod.CLICK, 0, BufferingState.clickOnly(), ability.getAbilityId());
		AbilityInput.keyRelease(key, owner);
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void geneLibraryRetainsOnlyAppearanceAndStandAcrossClone(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 261);
		var owner = scene.player("GeneLibrary", scene.at(0, 0));
		var power = scene.goldExperience(owner, false);
		power.setResolveLevel(power.getMaxResolveLevel());
		var villager = scene.mob(EntityType.VILLAGER, scene.at(2, 1), false);
		villager.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 4));
		villager.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.EMERALD, 3));
		villager.setCustomName(Component.literal("Library fixture"));
		var powerOfVillager = PowerClass.STAND.attachGet(villager);
		powerOfVillager.setStand(ModStands.STAR_PLATINUM.get());
		powerOfVillager.setResolveLevel(2);
		for (int i = 0; i < 16; i++) helper.assertTrue(LifeformGenes.extract(owner, villager).isPresent(), "Gene library filled too early");
		helper.assertTrue(LifeformGenes.extract(owner, villager).isEmpty(), "GE accepted more than 16 genes");
		var source = GoldExperienceLifeformState.get(owner);
		var gene = source.genes().getFirst();
		helper.assertTrue("minecraft:villager".equals(gene.subtypeId()) && "Library fixture".equals(gene.name().getString())
				&& ModStands.STAR_PLATINUM.getId().equals(gene.standId()) && gene.standResolveLevel() == 2,
				"Gene lost the kind, name or Stand");
		String encoded = gene.save(scene.level.registryAccess()).toString();
		helper.assertTrue(!encoded.contains("diamond") && !encoded.contains("emerald"), "Gene copied inventory or equipment");

		var respawn = scene.player("LibraryRespawn", scene.at(0, 3));
		source.onPlayerClone(respawn, true);
		var saved = source.serializeNBT(scene.level.registryAccess());
		var restored = GoldExperienceLifeformState.get(respawn);
		helper.assertTrue(restored.genes().size() == 16, "Death did not keep the genes");
		restored.deserializeNBT(scene.level.registryAccess(), saved);
		helper.assertTrue(restored.genes().equals(source.genes()), "Saved genes did not round-trip");
		mockRequiem(scene, respawn);
		helper.assertTrue(restored.genes().size() == 16 && LifeformGenes.extract(respawn, villager).isPresent(), "Requiem did not keep or extend the library");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void geneCreationReservesPointsAndRestoresTheWholeItemStack(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 262);
		var owner = scene.player("CopyOwner", scene.at(0, 0));
		var power = scene.goldExperience(owner, false);
		power.setResolveLevel(power.getMaxResolveLevel());
		var wolf = scene.mob(EntityType.WOLF, scene.at(3, 1), false);
		var wolfPower = PowerClass.STAND.attachGet(wolf);
		wolfPower.setStand(ModStands.STAR_PLATINUM.get());
		wolfPower.setResolveLevel(2);
		var gene = LifeformGenes.extract(owner, wolf).orElseThrow();
		var state = GoldExperienceLifeformState.get(owner);
		helper.assertTrue(state.selectGene(gene.id()), "The recorded gene was not selectable");
		var source = new ItemStack(Items.COBBLESTONE, 4);
		owner.setItemSlot(EquipmentSlot.OFFHAND, source.copy());
		((GoldExperienceCreateLifeformAbility) power.getAbility("create_lifeform")).onClick(scene.level, owner, null);
		helper.assertTrue(owner.getOffhandItem().isEmpty() && LifeformBudgets.of(power).used() == 3,
				"Gene source or the 1.5 Stand multiplier was wrong");
		var record = power.userStandEffects.getEffectsOfType(rotp.core.init.power.ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get()).findFirst().orElseThrow();
		helper.assertTrue(record.isGeneCopy() && record.weakened() && record.removedOnUserLogout(), "Copy lifetime was not recorded");
		helper.assertTrue(record.countsTowardLimit(scene.level.getGameTime() + GECreatedLifeformEffect.COUNTED_TICKS + 1),
				"A copy reached ordinary permanence while its record was active");
		GETransformationEntity forming = (GETransformationEntity) record.getTarget();
		var copy = (Mob) forming.getTransformationTarget();
		helper.assertTrue(LifeformCopies.isCopy(copy) && Math.abs(copy.getMaxHealth() - wolf.getMaxHealth() * 0.5) < 1.0E-4,
				"GE did not weaken the copy's health");
		helper.assertTrue(StandPower.get(copy).getResolveLevel() == 0 && copy.getAttribute(ModEntityAttributes.STAND_STRENGTH)
				.hasModifier(JojoMod.resLoc("lifeform_copy")), "GE did not weaken the copied Stand");
		forming.tickCount = forming.getDuration();
		forming.tick();
		var at = copy.getBoundingBox().inflate(3);
		record.setGeneCopy(gene.id(), scene.level.getGameTime(), true, gene.standId(), 0);
		power.userStandEffects.tick();
		helper.assertTrue(record.isStopped() && LifeformBudgets.of(power).used() == 0 && copy.isRemoved(), "Expiry did not remove the copy and free points");
		helper.assertTrue(scene.level.getEntitiesOfClass(ItemEntity.class, at, drop -> ItemStack.matches(drop.getItem(), source)).size() == 1,
				"Expiry did not restore the exact original stack once");
		helper.assertTrue(scene.level.getEntitiesOfClass(ItemEntity.class, at, drop -> drop.getItem().is(ModItems.STAND_DISC.get())).isEmpty(),
				"The copy produced a Stand disc on expiry");
		helper.assertFalse(StandPower.get(copy).hasPower(), "The temporary Stand survived expiry");
		scene.onClose(() -> scene.level.getEntitiesOfClass(ItemEntity.class, at).forEach(Entity::discard));
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void requiemHumanoidsAreJoblessAndBossCopiesUseTheEntireBudget(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 263);
		var owner = scene.player("RequiemOwner", scene.at(0, 0));
		var power = mockRequiem(scene, owner);
		var kind = GoldExperienceLifeforms.subtypeFromId("budget_fixture:working_villager").orElseThrow();
		var entity = GoldExperienceLifeforms.createEntity(kind, scene.level, owner);
		helper.assertTrue(entity instanceof net.minecraft.world.entity.npc.Villager villager
				&& villager.getVillagerData().getProfession() == net.minecraft.world.entity.npc.VillagerProfession.NONE
				&& villager.getVillagerData().getLevel() == 1 && villager.getVillagerXp() == 0 && villager.getOffers().isEmpty(),
				"Requiem creature's birth profession or trades were not reset");
		entity.discard();

		var boss = EntityType.ENDER_DRAGON.create(scene.level);
		var gene = LifeformGenes.extract(owner, boss).orElseThrow();
		var plan = LifeformCopies.plan(power, gene).orElseThrow();
		int expectedTicks = 20 * (int) Math.round(Math.clamp(60 * power.getMaxStamina() / 1000.0 * Math.sqrt(4.0 / 36) * 0.5, 10, 300));
		helper.assertTrue(plan.ticks() == expectedTicks, "Boss duration did not halve before applying the time bounds");
		helper.assertTrue(plan.boss() && plan.points() == 90 && plan.weakening().health() == 0.25 && plan.weakening().attack() == 0.5,
				"Requiem boss profile has wrong cost or multipliers");
		var pig = scene.mob(EntityType.PIG, scene.at(2, 1), false);
		var record = scene.lifeform(power, pig);
		helper.assertFalse(LifeformCopies.creationCondition(power, plan).isPositive(), "Boss copy accepted a nonempty point budget");
		record.remove();
		helper.assertTrue(LifeformCopies.creationCondition(power, plan).isPositive(), "Boss copy refused the exact empty budget");
		boss.discard();
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "ge_gene_weights")
	public static void copyTimeUsesMaxStaminaAndTheMobStandWeight(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 264);
		var owner = scene.player("GeneClock", scene.at(0, 0));
		var power = scene.goldExperience(owner, false);
		owner.getAbilities().instabuild = false;
		power.setResolveLevel(power.getMaxResolveLevel());
		power.setStamina(power.getMaxStamina());
		var gene = new LifeformGene(new UUID(6, 4), "jojo_ripples:coco_jumbo_turtle", Component.literal("Clock turtle"),
				ModStands.MR_PRESIDENT.getId(), 0, new CompoundTag(), 0);
		try {
			LifeformCopies.registerMobStandWeights(stand -> 0);
			int rare = LifeformCopies.timeLimit(power, gene);
			var plan = LifeformCopies.plan(power, gene).orElseThrow();
			helper.assertTrue(plan.points() == 9 && rare == 400,
					"The actual turtle has two armor and costs nine with its Stand; expected 20 seconds, got " + plan);
			power.setStamina(1);
			helper.assertTrue(power.getStamina() == 1 && power.getMaxStamina() > 1, "Fixture has infinite stamina");
			helper.assertTrue(LifeformCopies.timeLimit(power, gene) == rare, "Current stamina changed the gene duration");
			LifeformCopies.registerMobStandWeights(stand -> 10);
			int common = LifeformCopies.timeLimit(power, gene);
			helper.assertTrue(common == 1160, "A weight of ten should yield 58 seconds");
			LifeformCopies.registerMobStandWeights(null);
			helper.assertTrue(LifeformCopies.timeLimit(power, gene) == common, "Core draw weight two should yield the same duration");

			LifeformCopies.registerProfile(ModStands.GOLD_EXPERIENCE.getId(),
					user -> new LifeformCopies.Profile(false, 16, 1, 0.5, 0.5, 0.6, 0.25, 0.5, 0.5));
			helper.assertTrue(LifeformCopies.timeLimit(power, gene) == 200, "Copy duration should bottom out at ten seconds");
			LifeformCopies.registerProfile(ModStands.GOLD_EXPERIENCE.getId(),
					user -> new LifeformCopies.Profile(false, 16, 600, 0.5, 0.5, 0.6, 0.25, 0.5, 0.5));
			helper.assertTrue(LifeformCopies.timeLimit(power, gene) == 6000, "Copy duration should cap at 300 seconds");
		}
		finally {
			LifeformCopies.registerMobStandWeights(null);
			LifeformCopies.forgetProfile(ModStands.GOLD_EXPERIENCE.getId());
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void copyStandCannotBeRemovedOrReplacedAndDoesNotChangeHoldings(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 265);
		var owner = scene.player("CopyProtection", scene.at(0, 0));
		var power = scene.goldExperience(owner, false);
		power.setResolveLevel(power.getMaxResolveLevel());
		var copy = scene.mob(EntityType.PIG, scene.at(2, 1), false);
		var gene = new LifeformGene(new UUID(5, 9), "minecraft:pig", Component.literal("Protected copy"), ModStands.STAR_PLATINUM.getId(), 2,
				new CompoundTag(), scene.level.getGameTime());
		var registry = PlayerStandRegistry.get(scene.level.getServer());
		UUID held = new UUID(776, 556);
		registry.seedFrom(java.util.Map.of(held, gene.standId()), id -> true, System.currentTimeMillis());
		scene.onClose(() -> StandUniqueness.releaseAll(scene.level.getServer(), held));
		helper.assertFalse(StandUniquenessApi.canMobGain(scene.level.getServer(), gene.standId(), StandUniquenessApi.MobStandSource.SPAWN),
				"Mock player holding did not constrain the ordinary mob pool");
		var before = registry.save(new CompoundTag(), scene.level.registryAccess());
		helper.assertTrue(LifeformCopies.apply(copy, LifeformCopies.plan(power, gene).orElseThrow()), "Copy could not receive its Stand");
		StandPower temporary = StandPower.get(copy);
		var context = new StandPowerTransitions.TransitionContext(JojoMod.resLoc("budget_fixture_disc"), owner);
		helper.assertTrue(!StandPowerTransitions.clear(temporary, context).applied()
				&& !StandPowerTransitions.replace(temporary, gene.standId(), new StandInstance(ModStands.CRAZY_DIAMOND.get()), context).applied(),
				"A temporary Stand escaped the transition veto");
		LifeformCopies.clearStand(copy);
		helper.assertTrue(!temporary.hasPower() && StandUniquenessApi.isLifeformCopy(copy)
				&& registry.save(new CompoundTag(), scene.level.registryAccess()).equals(before), "Copy removal affected registered holdings");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 300)
	public static void presidentRoomOrderHoldsAndReleasesItsTarget(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 266);
		var owner = scene.player("RoomOwner", scene.at(0, 0));
		var power = scene.goldExperience(owner, false);
		var turtle = scene.mob(ModEntityTypes.COCO_JUMBO_TURTLE.get(), scene.at(2, 1), false);
		PowerClass.STAND.attachGet(turtle).setStand(ModStands.MR_PRESIDENT.get());
		var record = scene.lifeform(power, turtle);
		var victim = scene.mob(EntityType.PIG, scene.at(3, 1), false);
		var second = scene.mob(EntityType.PIG, scene.at(3, 2), false);
		var friend = scene.mob(EntityType.WOLF, scene.at(2, 2), false);
		friend.setOwnerUUID(owner.getUUID());
		rotp.core.api.creature.CreatureBonds.invalidate(friend);
		helper.assertTrue("president_room_friendly".equals(new rotp.core.impl.stands.goldexperience.orders.PresidentRoomOrder()
				.refusal(owner, turtle, OrderParam.entity(friend))), "The room order accepted a friend");
		// the game test server has no room dimension: the turtle's room is reserved in another one, as for the kidnaps
		var fixture = MrPresidentRoomFixture.reserved(helper, turtle.getUUID(), victim.getUUID(), 4).retiring();
		scene.onClose(() -> {
			try {
				fixture.close();
			}
			catch (GameTestAssertException failed) {
				// the test has failed already; the fixture gave the server its rooms back before it found this
			}
		});
		var rooms = MrPresidentRoomStateOwner.get(scene.level.getServer());
		var order = CreatureOrders.impose(turtle, GoldExperienceOrders.PRESIDENT_ROOM.get(), OrderParam.entity(victim), owner.getUUID(),
				GoldExperienceOrders.PROFILE, 200, false, false);
		helper.assertTrue(order != null, "Mr. President room order was not issued");
		helper.runAfterDelay(10, () -> {
			var room = rooms.findRoomByEntity(victim.getUUID());
			helper.assertTrue(room != null && room.turtleUuid().equals(turtle.getUUID()), "The designated entity was not taken to the room");
			helper.assertTrue(CreatureOrders.cancel(owner, turtle, GoldExperienceOrders.PRESIDENT_ROOM.getId()), "The room order could not be cancelled");
			helper.assertTrue(rooms.findRoomByEntity(victim.getUUID()) == null, "Cancellation left the target in the room");
			turtle.getPersistentData().putBoolean(GECreatedLifeformEffect.GENE_COPY_TAG, true);
			record.setGeneCopy(new UUID(7, 1), scene.level.getGameTime() + 100, true, ModStands.MR_PRESIDENT.getId(), 0);
			CreatureOrders.impose(turtle, GoldExperienceOrders.PRESIDENT_ROOM.get(), OrderParam.entity(second), owner.getUUID(),
					GoldExperienceOrders.PROFILE, 200, false, false);
			helper.runAfterDelay(10, () -> {
				helper.assertTrue(rooms.findRoomByEntity(second.getUUID()) != null, "Second target was not captured");
				record.remove();
				power.userStandEffects.tick();
				// the server tick retires the copy's room once its chunks are ready, not the call that ended the copy
				awaitRetiredRoom(helper, fixture, rooms, turtle.getUUID(), second.getUUID(), 250);
			});
		});
	}

	private static void awaitRetiredRoom(GameTestHelper helper, MrPresidentRoomFixture fixture, MrPresidentRoomStateOwner rooms,
			UUID turtle, UUID guest, int ticksLeft) {
		if (rooms.getForTurtle(turtle) == null && rooms.findRoomByEntity(guest) == null) {
			fixture.close();
			helper.succeed();
		}
		else if (ticksLeft <= 0) {
			helper.fail("Copy ended without emptying and removing its room");
		}
		else {
			helper.runAfterDelay(1, () -> awaitRetiredRoom(helper, fixture, rooms, turtle, guest, ticksLeft - 1));
		}
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void geneCopiesBlockOrdinaryInteraction(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 268);
		var other = scene.player("CopyInteractor", scene.at(0, 0));
		var villager = scene.mob(EntityType.VILLAGER, scene.at(2, 1), false);
		villager.getPersistentData().putBoolean(GECreatedLifeformEffect.GENE_COPY_TAG, true);
		var click = new PlayerInteractEvent.EntityInteract(other, InteractionHand.MAIN_HAND, villager);
		rotp.core.impl.stands.goldexperience.LifeformCopyReturns.onInteract(click);
		helper.assertTrue(click.isCanceled(), "Copy allowed ordinary trading or interaction");
		helper.succeed();
	}

	private static StandPower mockRequiem(CreatureScene scene, CreatureScene.TestPlayer owner) {
		LifeformTier.register(REQUIEM, power -> new LifeformTier(90, LifeformTier.NO_LEASH, 1, 0.5F, 1.5F, 12, 0, 1, 1, true));
		LifeformCopies.registerProfile(REQUIEM, power -> new LifeformCopies.Profile(true, 32, 60, 1, 1, 1, 0.25, 0.5, 0.5));
		scene.onClose(() -> {
			LifeformTier.forget(REQUIEM);
			LifeformCopies.forgetProfile(REQUIEM);
		});
		return scene.stand(owner, REQUIEM, false);
	}
}
