package rotp.addons.frosttraveler.gametest;

import java.util.Optional;
import java.util.UUID;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.Unpooled;

import rotp.addons.frosttraveler.FrostTravelerAddon;
import rotp.addons.frosttraveler.item.DisguiseData;
import rotp.addons.frosttraveler.item.MeatMaskItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(FrostTravelerAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MeatMaskProfileGameTests {
    // Opaque data fixtures: these tests never resolve or render a skin.
    private static final String TEXTURE_VALUE = "mask-profile-texture-fixture";
    private static final String TEXTURE_SIGNATURE = "mask-profile-signature-fixture";

    private MeatMaskProfileGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void maskCapturePreservesStructuredDisplayName(GameTestHelper helper) {
        try (Fixture fixture = fixture(helper, InteractionHand.MAIN_HAND)) {
            var scoreboard = helper.getLevel().getScoreboard();
            var team = scoreboard.addPlayerTeam("mask_name");
            try {
                team.setPlayerPrefix(Component.translatable("entity.minecraft.cow")
                        .withStyle(ChatFormatting.GOLD));
                scoreboard.addPlayerToTeam(fixture.target().getScoreboardName(), team);
                Component name = team.getFormattedName(fixture.target().getName());
                DisguiseData player = capturePlayer(helper, fixture);
                JsonObject stored = DisguiseData.CODEC.encodeStart(JsonOps.INSTANCE, player)
                        .getOrThrow().getAsJsonObject();
                helper.assertTrue(stored.has("target_display_name"),
                        "Captured player mask did not persist its structured name tag");
                helper.assertTrue(stored.has("player_name")
                                && stored.get("player_name").getAsString().equals("MaskTarget"),
                        "Mask lost its separate literal player identity name");
                assertDisplayNameRoundTrips(helper, player, stored, name);
            } finally {
                scoreboard.removePlayerTeam(team);
            }

            Cow cow = EntityType.COW.create(helper.getLevel());
            helper.assertTrue(cow != null, "Could not create the cow capture target");
            try {
                Component name = Component.translatable("chat.type.text",
                                Component.translatable("entity.minecraft.cow"),
                                Component.literal("MaskName"))
                        .withStyle(ChatFormatting.GOLD)
                        .append(Component.translatable("entity.minecraft.pig"));
                cow.setCustomName(name);
                helper.assertTrue(maskItem(fixture.mask()).interactLivingEntity(
                                fixture.mask().copy(), fixture.owner(), cow, fixture.hand())
                                == InteractionResult.CONSUME,
                        "Production callback refused the named mob");

                DisguiseData captured = data(fixture.mask());
                JsonObject stored = DisguiseData.CODEC.encodeStart(JsonOps.INSTANCE, captured)
                        .getOrThrow().getAsJsonObject();
                helper.assertTrue(stored.has("target_display_name"),
                        "Captured meat mask did not persist its structured display name");
                helper.assertTrue(!stored.has("player_name") && !stored.has("target_name"),
                        "Mob display name leaked into player identity or the legacy field");
                assertDisplayNameRoundTrips(helper, captured, stored, name);

                JsonObject legacy = stored.deepCopy();
                legacy.remove("target_display_name");
                legacy.addProperty("target_name", "entity.minecraft.cow");
                JsonObject migrated = DisguiseData.CODEC.encodeStart(JsonOps.INSTANCE,
                                DisguiseData.CODEC.parse(JsonOps.INSTANCE, legacy).getOrThrow())
                        .getOrThrow().getAsJsonObject();
                assertStoredDisplayName(helper, migrated, Component.literal("entity.minecraft.cow"));

                cow.setCustomName(Component.literal("a".repeat(5000)));
                helper.assertTrue(maskItem(fixture.mask()).interactLivingEntity(
                                fixture.mask().copy(), fixture.owner(), cow, fixture.hand())
                                == InteractionResult.CONSUME,
                        "Production callback refused a mob with an oversized name");
                JsonObject bounded = DisguiseData.CODEC.encodeStart(JsonOps.INSTANCE, data(fixture.mask()))
                        .getOrThrow().getAsJsonObject();
                assertStoredDisplayName(helper, bounded, EntityType.COW.getDescription());

                helper.succeed();
            } finally {
                if (cow != null) {
                    cow.discard();
                }
            }
        }
    }

    private static void assertDisplayNameRoundTrips(GameTestHelper helper,
            DisguiseData captured, JsonObject stored, Component expected) {
        assertStoredDisplayName(helper, stored, expected);
        DisguiseData persisted = DisguiseData.CODEC.parse(JsonOps.INSTANCE, stored).getOrThrow();
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(
                Unpooled.buffer(), helper.getLevel().registryAccess());
        try {
            DisguiseData.STREAM_CODEC.encode(buffer, persisted);
            DisguiseData decoded = DisguiseData.STREAM_CODEC.decode(buffer);
            JsonObject synced = DisguiseData.CODEC.encodeStart(JsonOps.INSTANCE, decoded)
                    .getOrThrow().getAsJsonObject();
            assertStoredDisplayName(helper, synced, expected);
            helper.assertTrue(buffer.readableBytes() == 0 && captured.equals(decoded),
                    "Mask name sync changed disguise data or left unread bytes");
        } finally {
            buffer.release();
        }
    }

    private static void assertStoredDisplayName(
            GameTestHelper helper, JsonObject stored, Component expected) {
        // Vanilla canonicalizes unstyled literal translation arguments to strings.
        JsonElement encodedExpected = ComponentSerialization.CODEC
                .encodeStart(JsonOps.INSTANCE, expected).getOrThrow();
        helper.assertTrue(encodedExpected.equals(stored.get("target_display_name")),
                "Mask display name lost its translation key, arguments, siblings, or style");
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void capturedPlayerProfileRoundTrips(GameTestHelper helper) {
        try (Fixture fixture = fixture(helper, InteractionHand.MAIN_HAND)) {
            DisguiseData captured = capturePlayer(helper, fixture);
            assertPlayerSnapshot(helper, captured, fixture);

            fixture.target().getGameProfile().getProperties().clear();
            fixture.target().getGameProfile().getProperties().put(
                    "textures", new Property("textures", "changed-after-capture"));
            assertPlayerSnapshot(helper, captured, fixture);

            JsonElement encoded = DisguiseData.CODEC
                    .encodeStart(JsonOps.INSTANCE, captured).getOrThrow();
            helper.assertTrue(encoded.getAsJsonObject().has("captured_profile"),
                    "Captured profile was absent from persistent data");
            DisguiseData persisted = DisguiseData.CODEC
                    .parse(JsonOps.INSTANCE, encoded).getOrThrow();
            assertPlayerSnapshot(helper, persisted, fixture);
            helper.assertTrue(captured.equals(persisted),
                    "Persistent round trip changed the mask snapshot");

            RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(
                    Unpooled.buffer(), helper.getLevel().registryAccess());
            try {
                DisguiseData.STREAM_CODEC.encode(buffer, captured);
                DisguiseData decoded = DisguiseData.STREAM_CODEC.decode(buffer);
                assertPlayerSnapshot(helper, decoded, fixture);
                helper.assertTrue(captured.equals(decoded) && buffer.readableBytes() == 0,
                        "Stream round trip changed data or left unread bytes");
            } finally {
                buffer.release();
            }
            assertMaskCount(helper, fixture.mask());
            helper.succeed();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void legacyProfileAbsentAndMobRecapture(GameTestHelper helper) {
        try (Fixture fixture = fixture(helper, InteractionHand.OFF_HAND)) {
            DisguiseData captured = capturePlayer(helper, fixture);
            JsonObject legacy = DisguiseData.CODEC
                    .encodeStart(JsonOps.INSTANCE, captured).getOrThrow()
                    .getAsJsonObject().deepCopy();
            legacy.remove("captured_profile");
            legacy.remove("player_name");
            legacy.remove("target_display_name");
            legacy.addProperty("target_name", "MaskTarget");
            DisguiseData decoded = DisguiseData.CODEC
                    .parse(JsonOps.INSTANCE, legacy).getOrThrow();
            helper.assertTrue(decoded.ownerUuid().equals(captured.ownerUuid())
                            && decoded.targetType().equals(captured.targetType())
                            && decoded.targetUuid().equals(captured.targetUuid())
                            && decoded.hostile() == captured.hostile()
                            && decoded.capturedProfile().isEmpty(),
                    "Legacy mask failed to preserve its profile-absent data");
            assertSnapshotName(helper, decoded, Component.literal("MaskTarget"), "MaskTarget");

            Cow cow = EntityType.COW.create(helper.getLevel());
            helper.assertTrue(cow != null, "Could not create the cow capture target");
            try {
                InteractionResult result = maskItem(fixture.mask()).interactLivingEntity(
                        fixture.mask().copy(), fixture.owner(), cow, fixture.hand());
                helper.assertTrue(result == InteractionResult.CONSUME,
                        "Production callback refused mob recapture");
                DisguiseData recaptured = data(fixture.mask());
                helper.assertTrue(recaptured.ownerUuid().equals(fixture.owner().getUUID())
                                && recaptured.targetType().equals(Optional.of(
                                        BuiltInRegistries.ENTITY_TYPE.getKey(cow.getType())))
                                && recaptured.targetUuid().isEmpty()
                                && recaptured.capturedProfile().isEmpty()
                                && !recaptured.hostile(),
                        "Mob recapture retained player identity or profile data");
                assertSnapshotName(helper, recaptured, cow.getName(), "");
                assertMaskCount(helper, fixture.mask());
            } finally {
                if (cow != null) {
                    cow.discard();
                }
            }
            helper.succeed();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void maskCaptureRetainsOwnerAndSelfGuards(GameTestHelper helper) {
        try (Fixture fixture = fixture(helper, InteractionHand.MAIN_HAND)) {
            DisguiseData blank = data(fixture.mask());
            InteractionResult self = maskItem(fixture.mask()).interactLivingEntity(
                    fixture.mask().copy(), fixture.owner(), fixture.owner(), fixture.hand());
            helper.assertTrue(self == InteractionResult.FAIL
                            && data(fixture.mask()).equals(blank),
                    "Production callback captured its own wearer");

            fixture.owner().setItemInHand(fixture.hand(), ItemStack.EMPTY);
            fixture.target().setItemInHand(InteractionHand.OFF_HAND, fixture.mask());
            InteractionResult foreignOwner = maskItem(fixture.mask()).interactLivingEntity(
                    fixture.mask().copy(), fixture.target(), fixture.owner(),
                    InteractionHand.OFF_HAND);
            helper.assertTrue(foreignOwner == InteractionResult.FAIL
                            && data(fixture.mask()).equals(blank),
                    "Production callback allowed another owner to capture");
            assertMaskCount(helper, fixture.mask());
            helper.succeed();
        }
    }

    private static Fixture fixture(GameTestHelper helper, InteractionHand hand) {
        GameProfile targetProfile = new GameProfile(UUID.randomUUID(), "MaskTarget");
        targetProfile.getProperties().put("textures",
                new Property("textures", TEXTURE_VALUE, TEXTURE_SIGNATURE));
        targetProfile.getProperties().put("fixture",
                new Property("fixture", "mask-extra-property", "mask-extra-signature"));
        PropertyMap expectedProperties = new PropertyMap();
        expectedProperties.putAll(targetProfile.getProperties());

        ServerPlayer owner = FakePlayerFactory.get(helper.getLevel(),
                new GameProfile(UUID.randomUUID(), "MaskOwner"));
        ServerPlayer target = null;
        try {
            target = FakePlayerFactory.get(helper.getLevel(), targetProfile);
            ItemStack mask = new ItemStack(FrostTravelerAddon.MEAT_DGS_ITEM.get());
            mask.set(FrostTravelerAddon.DISGUISE_DATA,
                    DisguiseData.blank(owner.getUUID()));
            owner.setItemInHand(hand, mask);
            return new Fixture(owner, target, mask, hand, expectedProperties);
        } catch (RuntimeException | Error error) {
            owner.discard();
            if (target != null) {
                target.discard();
            }
            throw error;
        }
    }

    private static DisguiseData capturePlayer(GameTestHelper helper, Fixture fixture) {
        ItemStack suppliedCopy = fixture.mask().copy();
        DisguiseData before = data(suppliedCopy);
        InteractionResult result = maskItem(fixture.mask()).interactLivingEntity(
                suppliedCopy, fixture.owner(), fixture.target(), fixture.hand());
        helper.assertTrue(result == InteractionResult.CONSUME,
                "Production callback refused player capture");
        helper.assertTrue(data(suppliedCopy).equals(before)
                        && fixture.owner().getItemInHand(fixture.hand()) == fixture.mask(),
                "Production callback did not use the actual hand stack");
        assertMaskCount(helper, fixture.mask());
        return data(fixture.mask());
    }

    private static void assertPlayerSnapshot(
            GameTestHelper helper, DisguiseData data, Fixture fixture) {
        helper.assertTrue(data.ownerUuid().equals(fixture.owner().getUUID())
                        && data.targetUuid().equals(Optional.of(fixture.target().getUUID()))
                        && data.targetType().isEmpty()
                        && !data.hostile(),
                "Player capture changed identity, ownership, or hostility");
        assertSnapshotName(helper, data, Component.literal("MaskTarget"), "MaskTarget");
        helper.assertTrue(data.capturedProfile().isPresent(),
                "Player capture omitted its profile snapshot");
        ResolvableProfile profile = data.capturedProfile().orElseThrow();
        helper.assertTrue(profile.id().equals(Optional.of(fixture.target().getUUID()))
                        && profile.name().equals(Optional.of("MaskTarget"))
                        && profile.properties().equals(fixture.expectedProperties())
                        && profile.gameProfile().getId().equals(fixture.target().getUUID())
                        && profile.gameProfile().getName().equals("MaskTarget")
                        && profile.gameProfile().getProperties()
                                .equals(fixture.expectedProperties()),
                "Captured profile lost its name, UUID, or property snapshot");
        Property textures = profile.properties().get("textures").iterator().next();
        helper.assertTrue(TEXTURE_VALUE.equals(textures.value())
                        && TEXTURE_SIGNATURE.equals(textures.signature()),
                "Captured texture property lost its value or signature");
    }

    private static void assertSnapshotName(GameTestHelper helper, DisguiseData data,
            Component expected, String playerName) {
        JsonObject saved = DisguiseData.CODEC.encodeStart(JsonOps.INSTANCE, data)
                .getOrThrow().getAsJsonObject();
        if (saved.has("target_name")) {
            helper.assertTrue(saved.get("target_name").getAsString().equals(expected.getString()),
                    "Legacy mask changed its stored name");
            return;
        }
        assertStoredDisplayName(helper, saved, expected);
        JsonElement storedPlayerName = saved.get("player_name");
        helper.assertTrue(playerName.isEmpty() ? storedPlayerName == null
                        : storedPlayerName != null && storedPlayerName.getAsString().equals(playerName),
                "Mask changed its separate player identity name");
    }

    private static MeatMaskItem maskItem(ItemStack stack) {
        return (MeatMaskItem) stack.getItem();
    }

    private static DisguiseData data(ItemStack stack) {
        DisguiseData data = stack.get(FrostTravelerAddon.DISGUISE_DATA);
        if (data == null) {
            throw new IllegalStateException("Mask lost its disguise data");
        }
        return data;
    }

    private static void assertMaskCount(GameTestHelper helper, ItemStack stack) {
        helper.assertTrue(stack.getCount() == 1,
                "Capture consumed or duplicated the mask");
    }

    private record Fixture(
            ServerPlayer owner,
            ServerPlayer target,
            ItemStack mask,
            InteractionHand hand,
            PropertyMap expectedProperties) implements AutoCloseable {
        @Override
        public void close() {
            owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            owner.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            target.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            target.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            owner.discard();
            target.discard();
        }
    }
}
