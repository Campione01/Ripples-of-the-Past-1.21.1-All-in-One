package rotp.addons.heavensdoor.state;

import java.util.List;
import java.util.UUID;

import io.netty.buffer.Unpooled;
import net.minecraft.ChatFormatting;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.heavensdoor.HeavensDoorAddon;
import rotp.addons.heavensdoor.network.BookPlayerOption;
import rotp.addons.heavensdoor.network.OpenBookSnapshotPayload;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(HeavensDoorAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BookTargetNameGameTests {
    private BookTargetNameGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void snapshotPreservesTargetNameComponent(GameTestHelper helper) {
        Cow target = EntityType.COW.create(helper.getLevel());
        helper.assertTrue(target != null, "Could not create the book target");
        long expiresAt = helper.getLevel().getGameTime() + 200;
        BookState state = new BookState();
        state.mark(UUID.randomUUID(), target.getUUID(), helper.getLevel().dimension().location(), expiresAt, 0);
        var session = new BookCommandSessionService.IssuedSession(
                UUID.randomUUID(), 3, expiresAt, 1, List.of(new BookPlayerOption(2, "FixturePlayer")));
        try {
            Component defaultName = roundTripName(helper, target, state, session);
            helper.assertTrue(defaultName.getContents() instanceof TranslatableContents translation
                            && translation.getKey().equals(EntityType.COW.getDescriptionId()),
                    "Book snapshot lost the default entity translation key");

            Component translatedName = Component.translatable("chat.type.text",
                    Component.literal("Fixture").withStyle(ChatFormatting.ITALIC),
                    Component.translatable(EntityType.PIG.getDescriptionId()));
            target.setCustomName(translatedName);
            Component translatedResult = roundTripName(helper, target, state, session);
            helper.assertTrue(translatedResult.getContents().equals(translatedName.getContents()),
                    "Book snapshot lost a nested translation argument or its style");

            Component literalName = Component.literal(EntityType.COW.getDescriptionId())
                    .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
            target.setCustomName(literalName);
            Component literalResult = roundTripName(helper, target, state, session);
            helper.assertTrue(literalResult.getContents().equals(literalName.getContents())
                            && literalResult.getStyle().isBold()
                            && literalName.getStyle().getColor().equals(literalResult.getStyle().getColor()),
                    "Book snapshot altered the custom literal name or its style");

            target.setCustomName(Component.literal("x".repeat(4097)));
            Component oversizedResult = roundTripName(helper, target, state, session);
            helper.assertTrue(oversizedResult.equals(target.getType().getDescription()),
                    "Oversized book target name did not fall back to the translated entity type");
            helper.succeed();
        }
        finally {
            target.discard();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void thePageNamesEveryPower(GameTestHelper helper) {
        Cow target = EntityType.COW.create(helper.getLevel());
        helper.assertTrue(target != null, "Could not create the book target");
        long expiresAt = helper.getLevel().getGameTime() + 200;
        BookState state = new BookState();
        state.mark(UUID.randomUUID(), target.getUUID(), helper.getLevel().dimension().location(), expiresAt, 0);
        var session = new BookCommandSessionService.IssuedSession(UUID.randomUUID(), 3, expiresAt, 1, List.of());
        try {
            var power = PowerClass.PLAYER_POWER.attachGet(target);
            power.setPowerType(ModPlayerPowers.HAMON.get());
            String hamon = OpenBookSnapshotPayload.from(target, state, session).playerPowerId();
            power.setPowerType(ModPlayerPowers.VAMPIRISM.get());
            String both = OpenBookSnapshotPayload.from(target, state, session).playerPowerId();
            helper.assertTrue(hamon.equals(power.heldPower(ModPlayerPowers.HAMON.get()).getName().getString())
                            && both.equals(hamon + ", " + power.getName().getString()),
                    "The page of a vampire with Hamon says \"" + both + "\"");
            helper.succeed();
        }
        finally {
            target.discard();
        }
    }

    private static Component roundTripName(GameTestHelper helper, Cow target, BookState state,
            BookCommandSessionService.IssuedSession session) {
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        try {
            OpenBookSnapshotPayload.STREAM_CODEC.encode(buffer, OpenBookSnapshotPayload.from(target, state, session));
            OpenBookSnapshotPayload decoded = OpenBookSnapshotPayload.STREAM_CODEC.decode(buffer);
            helper.assertTrue(!buffer.isReadable() && decoded.entityId() == target.getId()
                            && decoded.sessionNonce().equals(session.nonce())
                            && decoded.sessionGeneration() == session.generation()
                            && decoded.sessionExpiresAt() == session.expiresAt()
                            && decoded.availableCommandMask() == session.commandMask()
                            && decoded.playerOptions().equals(session.playerOptions()),
                    "Book snapshot changed target identity or command session fields");
            Object name = decoded.name();
            helper.assertTrue(name instanceof Component,
                    "Book snapshot flattened the target name before client translation");
            return (Component) name;
        }
        finally {
            buffer.release();
        }
    }
}
