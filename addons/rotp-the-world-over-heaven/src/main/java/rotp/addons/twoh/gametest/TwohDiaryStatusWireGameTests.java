package rotp.addons.twoh.gametest;

import java.util.List;
import java.util.Optional;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohAscensionRequirements;
import rotp.addons.twoh.TwohAscensionRequirements.DiaryData;
import rotp.addons.twoh.TwohAscensionRequirements.Phrase;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.net.DiaryStatusPayload;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohDiaryStatusWireGameTests {
    private TwohDiaryStatusWireGameTests() {}

    @GameTest(template = "empty")
    public static void a56DiaryStatusRoundTripsOrderedPhrasesAndBothHands(GameTestHelper helper) {
        var hint = Component.translatable("diary.rotp_twoh.ascension.password_hint.soul");
        var first = new Phrase(ResourceLocation.parse("jojo_ripples:jojo/soul"), Component.literal("Soul"), true,
                Optional.of(hint));
        var second = new Phrase(ResourceLocation.parse("jojo_ripples:jojo/resolve"), Component.literal("Resolve"), false,
                Optional.empty());
        var offhand = new DiaryStatusPayload(InteractionHand.OFF_HAND,
                new DiaryData(true, Optional.of(Component.literal("Coco Jumbo")), false,
                        List.of(first, second), true, false, true), true);
        var mainHand = new DiaryStatusPayload(InteractionHand.MAIN_HAND,
                new DiaryData(false, Optional.empty(), true, List.of(second, first), false, true, false), false);
        for (var expected : List.of(offhand, mainHand)) {
            var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
            try {
                DiaryStatusPayload.STREAM_CODEC.encode(buffer, expected);
                helper.assertValueEqual(DiaryStatusPayload.STREAM_CODEC.decode(buffer), expected, "A56_DIARY_STATUS_WIRE");
                helper.assertFalse(buffer.isReadable(), "A56_DIARY_STATUS_WIRE: unexpected trailing bytes");
            } finally {
                buffer.release();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a56AscensionSettingsUseLiveServerSpec(GameTestHelper helper) {
        int range = TwohConfig.ASCENSION_FRIEND_RANGE.get();
        int hold = TwohConfig.ASCENSION_HOLD_TICKS.get();
        var advancements = TwohConfig.ASCENSION_ADVANCEMENTS.get();
        try {
            TwohConfig.ASCENSION_FRIEND_RANGE.set(17);
            TwohConfig.ASCENSION_HOLD_TICKS.set(211);
            String id = "jojo_ripples:jojo/get_stand";
            TwohConfig.ASCENSION_ADVANCEMENTS.set(List.of(id));
            helper.assertValueEqual(TwohAscensionRequirements.settings(),
                    new TwohAscensionRequirements.Settings(17, 211, List.of(ResourceLocation.parse(id))),
                    "A56_SERVER_CONFIG");
        } finally {
            TwohConfig.ASCENSION_FRIEND_RANGE.set(range);
            TwohConfig.ASCENSION_HOLD_TICKS.set(hold);
            TwohConfig.ASCENSION_ADVANCEMENTS.set(advancements);
        }
        helper.succeed();
    }
}
