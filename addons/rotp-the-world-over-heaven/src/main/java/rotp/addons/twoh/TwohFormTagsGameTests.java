package rotp.addons.twoh;

import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohFormTagsGameTests {
    private TwohFormTagsGameTests() {}

    @GameTest(template = "empty", batch = "twohItems")
    public static void o20ShippedFormResultTagsDistinguishForbiddenAndOrdinaryValues(GameTestHelper helper) {
        var name = TheWorldOverHeavenAddon.id("overwrite/form_forbidden");
        var block = TagKey.create(Registries.BLOCK, name);
        var entity = TagKey.create(Registries.ENTITY_TYPE, name);
        helper.assertTrue(Blocks.COMMAND_BLOCK.defaultBlockState().is(block)
                && Blocks.END_PORTAL.defaultBlockState().is(block)
                && !Blocks.STONE.defaultBlockState().is(block), "O20 invalid shipped block result tag");
        helper.assertTrue(EntityType.PLAYER.is(entity) && !EntityType.ZOMBIE.is(entity),
                "O20 invalid shipped entity result tag");
        helper.assertTrue(Items.DEBUG_STICK.getDefaultInstance().is(ItemCreation.FORM_FORBIDDEN)
                && !Items.STICK.getDefaultInstance().is(ItemCreation.FORM_FORBIDDEN), "O20 invalid shipped item result tag");
        helper.succeed();
    }
}
