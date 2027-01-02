package rotp.core.gametest;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.JojoModConfig;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Mode;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.power.PowerEffectImmunity.Verdict;
import rotp.core.core.JojoMod;
import rotp.core.customobjects.entity_projectile.DamagingEntity;
import rotp.core.impl.stands.hierophant.HGEmeraldEntity;
import rotp.core.impl.stands.magiciansred.MRFireballEntity;
import rotp.core.init.ModEntityTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.powerimmunity.PowerAbilityGuards;
import rotp.core.util.functions.DamageUtil;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PowerAbilityGuardGameTests {

	private static final ResourceLocation OWNER = JojoMod.resLoc("gametest_guard_provider");
	private static final ResourceLocation STAND_ABILITY = JojoMod.resLoc("gametest_unasked_stand");
	private static final ResourceLocation PLAYER_ABILITY = JojoMod.resLoc("gametest_unasked_player_power");
	private static final Vec3 MOTION = new Vec3(0.25, 0.125, 0.5);

	private PowerAbilityGuardGameTests() {}

	@GameTest(template = "empty")
	public static void foreignPowerScopesBlockUnaskedVanillaSinks(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			ServerPlayer holder = scene.player(1);
			StandEntity stand = scene.make(ModEntityTypes.STAR_PLATINUM_STAND.get(), 2);
			stand.setUserAndPower(holder, PowerClass.STAND.attachGet(holder));
			Cow mob = scene.make(EntityType.COW, 3);
			scene.protect(holder, stand, mob);
			long unaskedBefore = PowerAbilityGuards.unasked();
			for (PowerClass<?> powerClass : List.of(PowerClass.STAND, PowerClass.PLAYER_POWER)) {
				for (LivingEntity target : List.of(holder, stand, mob)) {
					scene.probeSinks(target, powerClass, true);
					scene.foreign(powerClass, () -> {
						target.kill();
						helper.assertTrue(target.isAlive(), "Unasked kill must leave the protected target alive");
						target.discard();
						target.remove(Entity.RemovalReason.DISCARDED);
						helper.assertTrue(!target.isRemoved(), "Unasked removal must leave the protected target present");
					});
				}
			}
			helper.assertTrue(PowerAbilityGuards.unasked() > unaskedBefore, "Denied sinks must be counted");
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void powerGuardKeepsHitKnockbackAndOwnNestedScope(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			ServerPlayer holder = scene.player(1);
			Vec3 destination = holder.position().add(0.5, 0.25, 0);
			scene.protect(holder);
			float health = holder.getHealth();
			var source = scene.level.damageSources().mobAttack(scene.attacker);
			RuntimeException deliberate = new IllegalStateException("fixture unwinds an ability scope");
			try {
				scene.foreign(PowerClass.STAND, () -> {
					holder.knockback(1.0, 1.0, 0.0);
					helper.assertTrue(holder.getDeltaMovement().equals(Vec3.ZERO), "Knockback without a hit must be refused");
					helper.assertTrue(holder.hurt(source, 2) && holder.getHealth() < health,
							"Ordinary damage from an ability scope must land");
					Vec3 hitMotion = holder.getDeltaMovement();
					helper.assertTrue(hitMotion.horizontalDistanceSqr() > 0, "Vanilla hurt must apply its own knockback");
					holder.knockback(1.0, 0.0, 1.0);
					helper.assertTrue(holder.getDeltaMovement().z() != hitMotion.z(),
							"A landed hit must admit knockback in its own scope and tick");
					Vec3 standMotion = holder.getDeltaMovement();
					DamageUtil.applyKnockbackStack(holder, 0.5F, 1.0, 0.0);
					helper.assertTrue(!holder.getDeltaMovement().equals(standMotion), "The core knockback stack must pass after a hit");
					Vec3 stackedMotion = holder.getDeltaMovement();
					DamageUtil.knockback3d(holder, 0.4F, 0, 0);
					Vec3 finalMotion = holder.getDeltaMovement();
					helper.assertTrue(!finalMotion.equals(stackedMotion), "The core 3D knockback must pass after a hit");
					holder.setDeltaMovement(MOTION);
					helper.assertTrue(holder.getDeltaMovement().equals(finalMotion), "A hit must not admit raw velocity writes");
					float damaged = holder.getHealth();
					holder.heal(1.0F);
					helper.assertTrue(holder.getHealth() > damaged, "A permitted RESTORE must reach vanilla's health write");

					scene.foreign(PowerClass.STAND, () -> {
						helper.assertTrue(!holder.hurt(source, 2), "An equal second hit must fail during the hurt cooldown");
						holder.knockback(2.0, 1.0, 0.0);
						helper.assertTrue(holder.getDeltaMovement().equals(finalMotion),
								"A nested invocation cannot reuse an earlier scope's hit or a failed hit");
					});
					PowerAbilityScope.run(holder, PowerClass.PLAYER_POWER, PLAYER_ABILITY,
							() -> holder.teleportTo(destination.x(), destination.y(), destination.z()));
					helper.assertTrue(holder.position().equals(destination), "The holder's own nested ability must move the holder");
					holder.setDeltaMovement(MOTION);
					helper.assertTrue(holder.getDeltaMovement().equals(finalMotion), "The foreign scope must resume after the nested scope");
					throw deliberate;
				});
				helper.fail("The scope must propagate the test exception");
			}
			catch (RuntimeException caught) {
				if (caught != deliberate) throw caught;
			}
			helper.assertTrue(PowerAbilityScope.current() == null, "An exception must close the outer ability scope");
			holder.teleportTo(destination.x() + 0.5, destination.y(), destination.z());
			holder.setDeltaMovement(MOTION);
			helper.assertTrue(holder.getX() == destination.x() + 0.5 && holder.getDeltaMovement().equals(MOTION),
					"Vanilla teleport and velocity must work after a throwing scope");
			helper.assertTrue(holder.addEffect(new MobEffectInstance(MobEffects.GLOWING, 20)),
					"A vanilla effect must land after the scope has closed");
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void powerGuardKeepsVanillaLootFromFatalHurt(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			ServerPlayer holder = scene.player(1);
			var source = scene.level.damageSources().mobAttack(scene.attacker);
			var keepInventory = scene.level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
			boolean previousKeepInventory = keepInventory.get();
			scene.protect(holder);
			holder.setHealth(2);
			holder.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 3));
			try {
				keepInventory.set(false, scene.level.getServer());
				scene.foreign(PowerClass.STAND, () -> helper.assertTrue(holder.hurt(source, 4), "The lethal ordinary hit must land"));
				List<ItemEntity> drops = scene.level.getEntitiesOfClass(ItemEntity.class, holder.getBoundingBox().inflate(1.5),
						drop -> drop.getItem().is(Items.DIAMOND) && drop.getItem().getCount() == 3);
				scene.entities.addAll(drops);
				helper.assertTrue(holder.isDeadOrDying() && holder.getInventory().getItem(0).isEmpty() && drops.size() == 1,
						"Ordinary death must drop the player's stack while hurt runs under a foreign scope");
			}
			finally {
				keepInventory.set(previousKeepInventory, scene.level.getServer());
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void unprotectedVanillaSinksMatchDisabledPowerGuard(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			ServerPlayer holder = scene.player(1);
			ServerPlayer bystander = scene.player(2);
			Cow cow = scene.make(EntityType.COW, 3);
			scene.protect(holder);
			long slowBefore = PowerAbilityGuards.guardSlowPath();
			int providerBefore = scene.providerCalls;
			scene.probeSinks(bystander, PowerClass.STAND, false);
			scene.probeSinks(cow, PowerClass.PLAYER_POWER, false);
			scene.foreign(PowerClass.STAND, bystander::discard);
			scene.foreign(PowerClass.PLAYER_POWER, cow::kill);
			helper.assertTrue(bystander.isRemoved() && cow.isDeadOrDying(), "Removal and kill must work for bystanders");
			helper.assertTrue(PowerAbilityGuards.guardSlowPath() == slowBefore && scene.providerCalls == providerBefore,
					"Unprotected entities must not enter the guard slow path or call the provider");

			scene.toggle.set(false);
			scene.probeSinks(holder, PowerClass.STAND, false);
			scene.foreign(PowerClass.STAND, holder::discard);
			helper.assertTrue(holder.isRemoved(), "Guard-off removal must work on a protected target");
			helper.assertTrue(PowerAbilityGuards.guardSlowPath() == slowBefore && scene.providerCalls == providerBefore,
					"The disabled guard must not reach its slow path or the provider");
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void removingNothingCostsNothing(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			ServerPlayer holder = scene.player(1);
			var inventory = holder.getInventory();
			ItemStack held = new ItemStack(Items.STONE, 4);
			inventory.setItem(1, held.copy());
			scene.protect(holder);
			long before = PowerAbilityGuards.unasked();
			int calls = scene.providerCalls;
			scene.foreign(PowerClass.STAND, () -> {
				for (int count : List.of(0, -1)) {
					helper.assertTrue(inventory.removeItem(1, count).isEmpty() && ItemStack.matches(inventory.getItem(1), held),
							"Removing " + count + " must leave the stack alone");
					helper.assertTrue(scene.providerCalls == calls && scene.commits == 0 && PowerAbilityGuards.unasked() == before,
							"Removing " + count + " committed " + scene.commits + " times and recorded "
									+ (PowerAbilityGuards.unasked() - before) + " refusals");
				}
			});
		}
		helper.succeed();
	}

	// Whoever turns a write away may pay for it: only what takes something may be asked about.
	@GameTest(template = "empty")
	public static void nobodyIsAskedAboutWhatTakesNothing(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			ServerPlayer holder = scene.player(1);
			Cow mob = scene.make(EntityType.COW, 3);
			List<LivingEntity> targets = List.of(holder, mob);
			for (LivingEntity target : targets) {
				target.setNoGravity(true);
				target.setInvisible(true);
				target.setRemainingFireTicks(100);
				target.setTicksFrozen(100);
				target.setDeltaMovement(MOTION);
				target.setHealth(3);
			}
			mob.setNoAi(true);
			mob.setTarget(scene.attacker);
			holder.getInventory().setItem(1, new ItemStack(Items.STONE, 4));
			helper.assertTrue(holder.startRiding(scene.attacker, true), "The attacker must carry the holder");
			scene.protect(holder, mob);
			scene.foreign(PowerClass.STAND, () -> {
				for (LivingEntity target : targets) {
					target.setPos(target.position());
					target.moveTo(target.position(), target.getYRot(), target.getXRot());
					target.setDeltaMovement(MOTION);
					target.push(0, 0, 0);
					target.knockback(0, 1, 0);
					target.stopUsingItem();
					target.setNoGravity(false);
					scene.check(false, !target.isNoGravity(), target, "setNoGravity(false)");
					target.setInvisible(false);
					scene.check(false, !target.isInvisible(), target, "setInvisible(false)");
					target.setRemainingFireTicks(100);
					target.clearFire();
					scene.check(false, target.getRemainingFireTicks() == 0, target, "clearFire");
					target.setTicksFrozen(100);
					target.setTicksFrozen(0);
					scene.check(false, target.getTicksFrozen() == 0, target, "thawing");
					target.setHealth(4);
					scene.check(false, target.getHealth() == 4, target, "setHealth upwards");
					target.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TORCH));
					scene.check(false, target.getOffhandItem().is(Items.TORCH), target, "a gift into an empty hand");
				}
				mob.setTarget(scene.attacker);
				mob.setNoAi(false);
				scene.check(false, !mob.isNoAi(), mob, "setNoAi(false)");
				holder.stopRiding();
				scene.check(false, !holder.isPassenger(), holder, "being let down by the carrier");
				holder.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
				holder.getInventory().removeItemNoUpdate(9);
				helper.assertTrue(holder.getInventory().add(new ItemStack(Items.DIAMOND, 3))
						&& holder.getInventory().contains(new ItemStack(Items.DIAMOND)), "A gift must reach the bag");
				holder.getInventory().setItem(1, new ItemStack(Items.STONE, 6));
				scene.check(false, holder.getInventory().getItem(1).getCount() == 6, holder, "more of the same");
				ItemEntity atTheirFeet = holder.drop(new ItemStack(Items.PAPER), false, false);
				helper.assertTrue(atTheirFeet != null, "A gift the bag has no room for must lie at the holder's feet");
				scene.entities.add(atTheirFeet);
			});
			helper.assertTrue(scene.commits == 0, "What took nothing was turned away " + scene.commits + " times");
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void aShotThatDidNoHarmIsNotTurnedAway(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			Cow target = scene.make(EntityType.COW, 3);
			target.setNoAi(true);
			target.setNoGravity(true);
			target.setInvulnerable(true);
			scene.protect(target);
			HGEmeraldEntity burning = new HGEmeraldEntity(scene.attacker, scene.level);
			burning.setRemainingFireTicks(200);
			for (DamagingEntity shot : List.of(new HGEmeraldEntity(scene.attacker, scene.level), burning,
					new MRFireballEntity(scene.attacker, scene.level))) {
				scene.shootAt(target, shot);
				helper.assertTrue(scene.commits == 0 && target.getRemainingFireTicks() <= 0,
						shot.getType() + " did no harm and was turned away " + scene.commits + " times");
			}
			target.setInvulnerable(false);
			float health = target.getHealth();
			scene.shootAt(target, new MRFireballEntity(scene.attacker, scene.level));
			helper.assertTrue(target.getHealth() < health && scene.commits > 0 && target.getRemainingFireTicks() <= 0,
					"The fire of a shot that landed must be turned away");
		}
		helper.succeed();
	}

	private static final class Scene implements AutoCloseable {
		final GameTestHelper helper;
		final ServerLevel level;
		final List<Entity> entities = new ArrayList<>();
		final List<Entity> protectedEntities = new ArrayList<>();
		final List<EmbeddedChannel> channels = new ArrayList<>();
		final ModConfigSpec.ConfigValue<Boolean> toggle = JojoModConfig.COMMON_SPEC.getValues().get(List.of("powerAbilityGuards"));
		final boolean previousToggle = toggle.get();
		final PowerEffectImmunity.Registration provider;
		final Cow attacker;
		final Minecart vehicle;
		int providerCalls;
		int commits;

		Scene(GameTestHelper helper) {
			this.helper = helper;
			level = helper.getLevel();
			attacker = make(EntityType.COW, 0);
			vehicle = make(EntityType.MINECART, 4);
			provider = PowerEffectImmunity.register(OWNER, 0, new PowerEffectImmunity.Provider() {
				@Override public Mode mode() { return Mode.VOID; }

				@Override public boolean protects(Entity entity) {
					providerCalls++;
					return protectedEntities.contains(entity);
				}

				@Override public Verdict test(Query query) { return query.kind() == Kind.RESTORE ? Verdict.PASS : Verdict.VOID; }

				@Override public Verdict commit(Query query) {
					commits++;
					return Verdict.VOID;
				}
			});
			toggle.set(true);
		}

		void protect(Entity... targets) {
			for (Entity target : targets) {
				protectedEntities.add(target);
				PowerEffectImmunity.protect(OWNER, target);
			}
		}

		void foreign(PowerClass<?> powerClass, Runnable run) {
			PowerAbilityScope.run(attacker, powerClass,
					powerClass == PowerClass.STAND ? STAND_ABILITY : PLAYER_ABILITY, run);
		}

		void shootAt(LivingEntity target, DamagingEntity shot) {
			shot.setPos(target.getBoundingBox().getCenter().add(0, 0, -2));
			shot.setDeltaMovement(0, 0, 2);
			helper.assertTrue(level.addFreshEntity(shot), "Could not add " + shot.getType());
			entities.add(shot);
			shot.tick();
			shot.discard();
		}

		<E extends Entity> E make(EntityType<E> type, int x) {
			E entity = type.create(level);
			place(entity, x);
			return entity;
		}

		ServerPlayer player(int x) {
			GameProfile profile = new GameProfile(UUID.randomUUID(), "guard-mock");
			ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
			Connection transport = new Connection(PacketFlow.SERVERBOUND);
			channels.add(new EmbeddedChannel(transport));
			player.connection = new ServerGamePacketListenerImpl(level.getServer(), transport, player,
					CommonListenerCookie.createInitial(profile, false)) {
				@Override public void send(Packet<?> packet, PacketSendListener listener) {}
			};
			player.setGameMode(GameType.SURVIVAL);
			try {
				Field invulnerability = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
				invulnerability.setAccessible(true);
				invulnerability.setInt(player, 0);
			}
			catch (ReflectiveOperationException error) {
				throw new AssertionError("Could not clear the fixture's join protection", error);
			}
			place(player, x);
			return player;
		}

		private void place(Entity entity, int x) {
			Vec3 pos = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(x, 2, 1)));
			entity.setPos(pos);
			helper.assertTrue(level.addFreshEntity(entity), "Could not add " + entity.getType());
			entities.add(entity);
		}

		void probeSinks(LivingEntity target, PowerClass<?> powerClass, boolean blocked) {
			Vec3 origin = target.position();
			Vec3 away = origin.add(0.5, 0.25, 0);
			target.setDeltaMovement(Vec3.ZERO);
			target.setTicksFrozen(0);
			target.setRemainingFireTicks(0);
			target.setInvisible(false);
			target.setNoGravity(false);
			target.setHealth(target.getMaxHealth());
			target.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.SHIELD));
			target.startUsingItem(InteractionHand.MAIN_HAND);
			helper.assertTrue(target.isUsingItem(), "The control probe needs an active held item");

			moveProbe(target, powerClass, () -> target.teleportTo(away.x(), away.y(), away.z()), blocked, "teleportTo");
			moveProbe(target, powerClass, () -> target.teleportTo(level, away.x(), away.y(), away.z(), Set.of(), 0, 0),
					blocked, "teleportTo with level and relative flags");
			moveProbe(target, powerClass, () -> target.changeDimension(
					new DimensionTransition(level, away, Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING)), blocked, "changeDimension");
			moveProbe(target, powerClass, () -> target.moveTo(away, 15, 5), blocked, "moveTo");
			moveProbe(target, powerClass, () -> target.absMoveTo(away.x(), away.y(), away.z(), 15, 5), blocked, "absMoveTo");
			moveProbe(target, powerClass, () -> target.setPos(away), blocked, "setPos");
			if (target instanceof ServerPlayer player) {
				moveProbe(player, powerClass, () -> player.teleportTo(level, away.x(), away.y(), away.z(), 0, 0),
						blocked, "ServerPlayer.teleportTo");
				moveProbe(player, powerClass, () -> player.connection.teleport(away.x(), away.y(), away.z(), 0, 0),
						blocked, "connection.teleport");
			}

			motionProbe(target, powerClass, () -> target.setDeltaMovement(MOTION), blocked, "setDeltaMovement");
			motionProbe(target, powerClass, () -> target.push(MOTION), blocked, "push");
			motionProbe(target, powerClass, () -> target.knockback(1.0, 1.0, 0.0), blocked, "bare knockback");

			foreign(powerClass, () -> {
				check(blocked, target.startRiding(vehicle, true), target, "startRiding");
				check(blocked, target.addEffect(new MobEffectInstance(MobEffects.GLOWING, 40)), target, "addEffect");
				target.forceAddEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 40), null);
				check(blocked, target.hasEffect(MobEffects.INVISIBILITY), target, "forceAddEffect");
				target.igniteForSeconds(2);
				check(blocked, target.getRemainingFireTicks() != 0, target, "igniteForSeconds");
				target.setTicksFrozen(10);
				check(blocked, target.getTicksFrozen() != 0, target, "setTicksFrozen");
				target.setNoGravity(true);
				check(blocked, target.isNoGravity(), target, "setNoGravity");
				target.setInvisible(true);
				check(blocked, target.isInvisible(), target, "setInvisible");
				target.setHealth(1);
				check(blocked, target.getHealth() == 1, target, "setHealth");
				target.stopUsingItem();
				check(blocked, !target.isUsingItem(), target, "stopUsingItem");
				target.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STICK));
				check(blocked, target.getMainHandItem().is(Items.STICK), target, "setItemSlot");
				if (target instanceof Cow cow) {
					cow.setTarget(attacker);
					check(blocked, cow.getTarget() == attacker, target, "setTarget");
					cow.setNoAi(true);
					check(blocked, cow.isNoAi(), target, "setNoAi");
				}
			});
			target.stopRiding();
			helper.assertTrue(target.startRiding(vehicle, true), "Vanilla mounting must work without a scope");
			foreign(powerClass, () -> {
				target.stopRiding();
				check(blocked, !target.isPassenger(), target, "stopRiding");
			});
			target.stopRiding();
			target.moveTo(origin);
			if (target instanceof ServerPlayer player) probeInventory(player, powerClass, blocked);
		}

		private void probeInventory(ServerPlayer target, PowerClass<?> powerClass, boolean blocked) {
			var inventory = target.getInventory();
			inventory.setItem(1, new ItemStack(Items.STONE, 4));
			inventory.setItem(2, new ItemStack(Items.STONE, 5));
			inventory.setItem(3, new ItemStack(Items.STONE, 6));
			inventory.setItem(inventory.selected, new ItemStack(Items.EMERALD));
			List<ItemEntity> drops = new ArrayList<>();
			target.captureDrops(drops);
			try {
				foreign(powerClass, () -> {
					inventory.setItem(1, new ItemStack(Items.STONE, 3));
					check(blocked, inventory.getItem(1).getCount() == 3, target, "Inventory.setItem");
					check(blocked, !inventory.removeItem(1, 1).isEmpty(), target, "Inventory.removeItem by index");
					inventory.removeItem(inventory.getItem(2));
					check(blocked, inventory.getItem(2).isEmpty(), target, "Inventory.removeItem by stack");
					check(blocked, !inventory.removeItemNoUpdate(3).isEmpty(), target, "Inventory.removeItemNoUpdate");
					check(blocked, target.drop(inventory.getItem(1), false, false) != null, target, "Player.drop of what they hold");
					check(blocked, target.drop(true), target, "ServerPlayer.drop of the selected slot");
					inventory.clearContent();
					check(blocked, inventory.isEmpty(), target, "Inventory.clearContent");
				});
			}
			finally {
				target.captureDrops(null);
				entities.addAll(level.getEntitiesOfClass(ItemEntity.class, target.getBoundingBox().inflate(1.5),
						drop -> drop.getItem().is(Items.EMERALD)));
			}
		}

		private void moveProbe(LivingEntity target, PowerClass<?> powerClass, Runnable call, boolean blocked, String sink) {
			Vec3 before = target.position();
			foreign(powerClass, call);
			check(blocked, !target.position().equals(before), target, sink);
			target.moveTo(before);
		}

		private void motionProbe(LivingEntity target, PowerClass<?> powerClass, Runnable call, boolean blocked, String sink) {
			target.setDeltaMovement(Vec3.ZERO);
			foreign(powerClass, call);
			check(blocked, target.getDeltaMovement().lengthSqr() > 0, target, sink);
		}

		private void check(boolean blocked, boolean changed, LivingEntity target, String sink) {
			helper.assertTrue(changed != blocked, sink + " on " + target.getType() + (blocked ? " must be refused" : " must land"));
		}

		@Override public void close() {
			toggle.set(previousToggle);
			protectedEntities.forEach(target -> PowerEffectImmunity.unprotect(OWNER, target));
			provider.close();
			entities.forEach(Entity::discard);
			channels.forEach(EmbeddedChannel::finishAndReleaseAll);
		}
	}
}
