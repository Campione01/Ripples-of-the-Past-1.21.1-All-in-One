package rotp.addons.thefool.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/** Temporary sand of walls and prisons: hardness 0.8, resistance 3, sand sound, no loot, pistons cannot move it. */
public final class SandConstructBlock extends Block {
    public SandConstructBlock(Properties properties) {
        super(properties);
    }

    public static Properties defaultProperties() {
        return Properties.of().mapColor(MapColor.SAND).strength(0.8F, 3.0F).sound(SoundType.SAND).noLootTable()
                .pushReaction(PushReaction.BLOCK);
    }
}
