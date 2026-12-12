package rotp.addons.twoh;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohCorpseLightGameTests {
    private TwohCorpseLightGameTests() {}

    @GameTest(template = "empty", batch = "twohCorpseInterventions")
    public static void oneAuthenticPartWeakensAndClearsOnlyHostileAllowedWrites(GameTestHelper helper)
            throws Throwable {
        if (!ModList.get().isLoaded("rotp_d4c")) {
            helper.succeed();
            return;
        }
        var writer = new TwohMockPlayer(helper);
        PowerClass.STAND.attachGet(writer).setStand(TheWorldOverHeavenAddon.TWOH.get());
        var holder = new TwohMockPlayer(helper);
        var registryType = Class.forName("rotp.addons.d4c.D4CCorpseRegistry");
        var registry = registryType.getMethod("get", MinecraftServer.class).invoke(null, holder.server);
        var enable = MethodHandles.privateLookupIn(registryType, MethodHandles.lookup())
                .findStatic(registryType, "setTestEnforcement", MethodType.methodType(void.class, boolean.class));
        var previous = (boolean) registryType.getMethod("enforced", MinecraftServer.class).invoke(null, holder.server);
        enable.invokeExact(true);
        // Fire on another player is a hostile write, which the server allows only where players can be harmed.
        boolean pvp = holder.server.isPvpAllowed();
        boolean hostile = TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.get();
        holder.server.setPvpAllowed(true);
        TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.set(true);
        var part = new ItemStack(BuiltInRegistries.ITEM.get(CorpsePower.RIGHT_EYE));
        try {
            var issue = registryType.getMethod("allocateFromExternal", ItemStack.class, ServerPlayer.class);
            helper.assertTrue((boolean) issue.invoke(registry, part, holder), "Could not issue one original");
            holder.getInventory().setItem(0, part);
            var events = Class.forName("rotp.addons.d4c.D4CCorpseEvents");
            events.getMethod("reconcileGivenCorpse", ServerPlayer.class).invoke(null, holder);

            var fire = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("set_fire"));
            helper.assertTrue(LivingOverwriteHandlers.apply(writer, holder, fire, "", 10, null, 12),
                    "Hostile fire write failed");
            helper.assertValueEqual(holder.getRemainingFireTicks(), 100, "One part must halve a hostile duration");

            var follower = helper.spawn(EntityType.WOLF, 1, 1, 1);
            follower.tame(holder);
            var will = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("will_pacify"));
            helper.assertTrue(LivingOverwriteHandlers.apply(writer, follower, will, "", 0, null, 7),
                    "Could not write the follower's will");
            UUID record = OverwriteStates.records(follower).getFirst().id();
            var speed = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("effect_beneficial"));
            helper.assertTrue(LivingOverwriteHandlers.apply(writer, follower, speed, "minecraft:speed", 1, null, 17),
                    "Could not write a beneficial effect");
            UUID blessing = OverwriteStates.records(follower).getLast().id();
            long souls = TwohSoulEnergy.get(writer);
            helper.assertTrue(TwohOverwriteRuntime.clearCorpseLight(holder, holder) && !holder.isOnFire(),
                    "The light must clear written fire");
            helper.assertTrue(TwohOverwriteRuntime.clearCorpseLight(holder, follower)
                            && OverwriteStates.find(follower, record) == null && TwohSoulEnergy.get(writer) == souls
                            && OverwriteStates.find(follower, blessing) != null,
                    "The light must restore a follower's hostile will without removing the blessing or paying a refund");
            helper.assertFalse(LivingOverwriteHandlers.apply(writer, follower, will, "", 0, null, 7),
                    "The light must protect the follower's will for ten seconds");
            holder.setRemainingFireTicks(80);
            helper.assertFalse(TwohOverwriteRuntime.clearCorpseLight(holder, holder), "The light must leave ordinary fire alone");
            helper.assertValueEqual(holder.getRemainingFireTicks(), 80, "Ordinary fire was removed");
        } finally {
            holder.getInventory().clearContent();
            TwohD4CCorpseGameTests.releaseIssuedCorpse(holder, part);
            enable.invokeExact(previous);
            holder.server.setPvpAllowed(pvp);
            TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.set(hostile);
        }
        helper.succeed();
    }
}
