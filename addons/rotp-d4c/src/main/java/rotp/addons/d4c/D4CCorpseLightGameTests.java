package rotp.addons.d4c;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseLightGameTests {
    private static final Vec3 ORIGIN = new Vec3(1.5D, 2.0D, 1.5D);

    private D4CCorpseLightGameTests() {}

    @GameTest(template = "empty", batch = "d4c_corpse_light_without_twoh")
    public static void corpseLightWithoutTwohLeavesTheHolderUnchanged(GameTestHelper helper) {
        if (ModList.get().isLoaded("rotp_twoh")) {
            helper.succeed();
            return;
        }
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var holder = D4CCorpseTestPlayers.silent(helper, "CorpseLightAbsent", ORIGIN);
            var part = new ItemStack(D4CAddon.SAINT_CORPSE_LEFT_ARM.get());
            helper.assertTrue(registry.allocateFromExternal(part, holder), "Fixture must have a genuine Corpse Part");
            var token = part.get(D4CSaintCorpse.TOKEN.get());
            holder.getInventory().setItem(0, part);
            holder.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100));

            helper.assertTrue(!D4CCorpseLight.trigger(holder)
                            && token.equals(holder.getInventory().getItem(0).get(D4CSaintCorpse.TOKEN.get()))
                            && holder.getEffect(MobEffects.WEAKNESS).getDuration() == 100
                            && !holder.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                                    .contains(D4CCorpseLight.READY_AT),
                    "Using the Corpse Light without TWOH must leave the holder and cooldown alone");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_corpse_light_targets")
    public static void corpseLightReachesSelfAndNearbyAlliesAndKeepsOneCooldown(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var holder = D4CCorpseTestPlayers.silent(helper, "CorpseLightHolder", ORIGIN);
            var near = helper.spawn(EntityType.WOLF, new BlockPos(3, 2, 1));
            var far = helper.spawn(EntityType.WOLF, new BlockPos(11, 2, 1));
            var other = helper.spawn(EntityType.ZOMBIE, new BlockPos(4, 2, 1));
            near.tame(holder);
            far.tame(holder);
            try {
                var part = new ItemStack(D4CAddon.SAINT_CORPSE_LEFT_ARM.get());
                helper.assertTrue(D4CCorpseEvents.absorb(holder, part).isEmpty(),
                        "Fixture must hold one absorbed part and no carried parts");
                Set<UUID> seen = new LinkedHashSet<>();
                helper.assertTrue(D4CCorpseLight.pulse(holder, (actor, target) -> {
                    if (actor == holder) seen.add(target.getUUID());
                    return target == near;
                }) && seen.contains(holder.getUUID()) && seen.contains(near.getUUID())
                                && !seen.contains(far.getUUID()) && !seen.contains(other.getUUID()),
                        "One absorbed part must let the pulse offer the holder and allies within eight blocks");
                long now = holder.serverLevel().getGameTime();
                helper.assertTrue(holder.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                                .getLong(D4CCorpseLight.READY_AT) == now + 1200
                                && !D4CCorpseLight.pulse(holder, (actor, target) -> {
                                    throw new AssertionError("Recovery must block a second pulse");
                                }),
                        "A successful single-part pulse must start the shared 60-second cooldown");

                registry.resetForTest();
                var completeHolder = D4CCorpseTestPlayers.silent(helper, "CorpseLightComplete", ORIGIN);
                var complete = new ItemStack(D4CAddon.COMPLETE_SAINT_CORPSE.get());
                helper.assertTrue(registry.allocateFromExternal(complete, completeHolder),
                        "Fixture must have a genuine Complete Corpse");
                completeHolder.getInventory().setItem(0, complete);
                helper.assertTrue(D4CCorpseLight.pulse(completeHolder, (actor, target) -> target == actor)
                                && completeHolder.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                                        .getLong(D4CCorpseLight.READY_AT) == now + 600,
                        "The Complete Corpse must use the 30-second cooldown");
            } finally {
                near.discard();
                far.discard();
                other.discard();
            }
        });
        helper.succeed();
    }
}
