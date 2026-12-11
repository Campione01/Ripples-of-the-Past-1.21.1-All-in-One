package rotp.addons.scarymonsters.gametest;

import java.lang.reflect.Proxy;

import com.mojang.logging.LogUtils;
import io.netty.buffer.Unpooled;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.scarymonsters.ScaryInfections;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.state.ScaryInfectionData;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;

@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryInfectionInputGameTests {
    private static final short KEY = 89;
    private static final String ABILITY = ScaryInfections.DINOSAURIFY;

    private ScaryInfectionInputGameTests() {}

    @GameTest(template = "empty", batch = "scary_infection_input",
            timeoutTicks = GameTestChunkTickets.WAIT_TICKS + 520)
    public static void heldDinosaurifyInfectsAnAimedPlayerUntilAnAppleIsEaten(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "InfectionOwner");
            var victim = f.player("InfectionVictim", f.at(0.0D, 0.0D, 2.25D));
            f.power.setResolveLevel(0);
            ScaryInfectionData infections = ScaryInfectionData.get(f.level);
            int holdStarts = 79;
            int strike = holdStarts + 8;
            int windowEnd = holdStarts + ScaryMonstersConfig.ARMED_WINDOW_TICKS.get();
            int cooldown = ScaryMonstersConfig.INFECTION_COOLDOWN_TICKS.get();
            ItemStack apples = new ItemStack(Items.GOLDEN_APPLE, 2);
            int useTicks = apples.getUseDuration(victim);

            // Wait out the online player's spawn protection before using a PvP attack packet.
            h.runAfterDelay(65, () -> charge(f, 1));
            h.runAfterDelay(67, () -> {
                h.assertTrue(phase(f) == ActionPhase.BUTTON_CHARGE, "Dinosaurify fired before five held ticks");
                send(f, ClAbilityInputPacket.releaseHold(KEY, 1));
            });
            h.runAfterDelay(holdStarts, () -> {
                h.assertTrue(phase(f) == null && ScaryInfections.canArm(f.owner),
                        "Early Dinosaurify release left an active action, an armed window or a cooldown");
                charge(f, 2);
            });

            h.runAfterDelay(strike, () -> {
                send(f, ClAbilityInputPacket.releaseHold(KEY, 2));
                h.assertTrue(infections.get(victim.getUUID()) == null && !f.power.isAbilityOnCooldown(ABILITY),
                        "Dinosaurify infected the unhit player or put the armed window on cooldown");
                attackLookedAt(f, victim);
                var record = infections.get(victim.getUUID());
                h.assertTrue(record != null && f.owner.getUUID().equals(record.owner())
                                && victim.hasEffect(ScaryMonstersAddon.DINOSAUR_INFECTION),
                        "The aimed vanilla melee hit did not infect the player for the Dinosaurify user");

                victim.setItemInHand(InteractionHand.MAIN_HAND, apples);
                victim.connection.handleUseItem(new ServerboundUseItemPacket(
                        InteractionHand.MAIN_HAND, 1, victim.getYRot(), victim.getXRot()));
                h.assertTrue(victim.isUsingItem() && victim.getUseItemRemainingTicks() == useTicks,
                        "The vanilla use packet did not start eating the golden apple");
            });
            // The fixture's embedded connection is outside ServerConnectionListener's tick list.
            // Run the same player tick its packet listener would call, once per server tick of the meal.
            for (int tick = 1; tick <= useTicks; tick++) {
                int elapsed = tick;
                h.runAfterDelay(strike + elapsed, () -> {
                    victim.doTick();
                    if (elapsed == useTicks - 1) {
                        h.assertTrue(victim.isUsingItem() && victim.getUseItemRemainingTicks() == 1
                                        && victim.getMainHandItem().getCount() == 2
                                        && infections.get(victim.getUUID()) != null,
                                "The golden apple use skipped its ticks or cleared infection before consumption");
                    }
                });
            }
            h.runAfterDelay(strike + useTicks + 1, () -> {
                h.assertTrue(!victim.isUsingItem() && victim.getMainHandItem().is(Items.GOLDEN_APPLE)
                                && victim.getMainHandItem().getCount() == 1 && victim.hasEffect(MobEffects.ABSORPTION),
                        "The normal player use ticks did not consume one golden apple");
                h.assertTrue(infections.get(victim.getUUID()) == null
                                && !victim.hasEffect(ScaryMonstersAddon.DINOSAUR_INFECTION),
                        "Finishing the golden apple did not clear saved infection and its countdown");
            });

            h.runAfterDelay(windowEnd - 4, () -> h.assertTrue(!f.power.isAbilityOnCooldown(ABILITY),
                    "Dinosaurify entered cooldown before its armed window closed"));
            h.runAfterDelay(windowEnd + 10, () -> {
                int remaining = f.power.getAbilityCooldown(ABILITY);
                h.assertTrue(remaining > 0 && remaining >= cooldown - 11 && remaining <= cooldown,
                        "Closing the armed window did not start the configured Dinosaurify cooldown: " + remaining);
                press(f, 3);
                h.assertTrue(phase(f) == null, "A new hold started Dinosaurify during cooldown");
                send(f, ClAbilityInputPacket.releaseHold(KEY, 3));
                var cow = f.mob(EntityType.COW, f.at(2.25D, 0.0D, 0.0D));
                attackLookedAt(f, cow);
                h.assertTrue(infections.get(cow.getUUID()) == null, "A melee hit during cooldown infected a new target");
            });
            h.runAfterDelay(windowEnd + cooldown + 12, () -> {
                h.assertTrue(!f.power.isAbilityOnCooldown(ABILITY), "Dinosaurify cooldown did not expire");
                charge(f, 4);
                send(f, ClAbilityInputPacket.releaseHold(KEY, 4));
                LogUtils.getLogger().info("R773_SCARY_INFECTION_INPUT_PASS: held Dinosaurify, melee, apple and cooldown");
                h.succeed();
            });
        });
    }

    private static void attackLookedAt(Fixture f, LivingEntity target) {
        var attacker = f.owner;
        attacker.lookAt(EntityAnchorArgument.Anchor.EYES, target.getBoundingBox().getCenter());
        Vec3 eyes = attacker.getEyePosition(1.0F);
        double reach = attacker.entityInteractionRange();
        Vec3 end = attacker.pick(reach, 1.0F, false).getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(attacker, eyes, end,
                attacker.getBoundingBox().expandTowards(end.subtract(eyes)).inflate(1.0D),
                entity -> entity != f.stand && !entity.isSpectator() && entity.isPickable(), eyes.distanceToSqr(end));
        f.helper.assertTrue(hit != null && hit.getEntity() == target && hit.getLocation().closerThan(eyes, reach),
                "The crosshair did not select the intended melee target: " + target);

        float health = target.getHealth();
        var server = f.level.getServer();
        boolean pvp = server.isPvpAllowed();
        server.setPvpAllowed(true);
        try {
            attacker.connection.handleInteract(ServerboundInteractPacket.createAttackPacket(hit.getEntity(), false));
        } finally {
            server.setPvpAllowed(pvp);
        }
        f.helper.assertTrue(target.isAlive() && target.getHealth() < health,
                "The aimed attack packet did not land a nonlethal hit: " + target);
    }

    private static ActionPhase phase(Fixture f) {
        var action = LivingComponentAction.getComponent(f.stand).getAction();
        return action == null ? null : action.getPhase();
    }

    private static void charge(Fixture f, long generation) {
        press(f, generation);
        f.helper.assertTrue(phase(f) == ActionPhase.BUTTON_CHARGE, "Dinosaurify PRESS_HOLD did not start its charge");
    }

    private static void press(Fixture f, long generation) {
        send(f, ClAbilityInputPacket.keyPress(KEY, generation, f.owner, f.power.getAbility(ABILITY),
                InputEventType.PRESS_HOLD, 0));
    }

    static void send(Fixture f, ClAbilityInputPacket packet) {
        var handler = new ClAbilityInputPacket.Handler(packet.type().id());
        IPayloadContext context = (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
                new Class<?>[] { IPayloadContext.class }, (proxy, method, args) -> {
                    if (method.getName().equals("player")) return f.owner;
                    throw new UnsupportedOperationException(method.getName());
                });
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), f.level.registryAccess());
        try {
            handler.encode(packet, buffer);
            handler.handle(handler.decode(buffer), context);
        } finally {
            buffer.release();
        }
    }
}
