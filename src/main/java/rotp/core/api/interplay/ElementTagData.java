package rotp.core.api.interplay;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.data.event.GatherDataEvent;
import rotp.core.core.JojoMod;
import rotp.core.init.TagHelper;

@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class ElementTagData {
    private ElementTagData() {}

    @SubscribeEvent
    public static void gatherData(GatherDataEvent event) {
        var entities = new TagHelper<EntityType<?>>(JojoMod.MOD_ID, Registries.ENTITY_TYPE);
        entities.addToTag(ElementTags.entity(Element.FIRE), ResourceLocation.withDefaultNamespace("small_fireball"), true);
        entities.addToTag(ElementTags.entity(Element.FIRE), ResourceLocation.withDefaultNamespace("fireball"), true);
        entities.addToTag(ElementTags.entity(Element.FIRE), JojoMod.resLoc("magicians_red_stand"), true);
        event.getGenerator().addProvider(event.includeServer(), entities.makeTagsDatagenProvider(event));

        var effects = new TagHelper<MobEffect>(JojoMod.MOD_ID, Registries.MOB_EFFECT);
        effects.addToTag(ElementTags.effect(Element.COLD), JojoMod.resLoc("freeze"), true);
        event.getGenerator().addProvider(event.includeServer(), effects.makeTagsDatagenProvider(event));

        var blocks = new TagHelper<Block>(JojoMod.MOD_ID, Registries.BLOCK);
        blocks.addToTag(BlockTags.FIRE, JojoMod.resLoc("magicians_red_fire"), true);
        blocks.addToTag(ElementTags.block(Element.FIRE), ResourceLocation.withDefaultNamespace("lava"), true);
        blocks.include(ElementTags.block(Element.FIRE), BlockTags.FIRE);
        blocks.include(ElementTags.block(Element.FIRE), BlockTags.CAMPFIRES);
        blocks.addToTag(ElementTags.block(Element.WATER), ResourceLocation.withDefaultNamespace("water"), true);
        blocks.include(ElementTags.block(Element.COLD), BlockTags.ICE);
        blocks.include(ElementTags.block(Element.COLD), BlockTags.SNOW);
        for (String path : new String[]{"ice", "frosted_ice", "snow", "snow_block", "powder_snow"}) {
            blocks.addToTag(ElementTags.MELTS_BY_FIRE, ResourceLocation.withDefaultNamespace(path), true);
        }
        event.getGenerator().addProvider(event.includeServer(), blocks.makeTagsDatagenProvider(event));
    }
}
