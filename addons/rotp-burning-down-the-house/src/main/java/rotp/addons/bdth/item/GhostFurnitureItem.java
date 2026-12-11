package rotp.addons.bdth.item;

import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.UseOnContext;
import rotp.addons.bdth.ghost.GhostObjectType;

public class GhostFurnitureItem extends GhostItem {
    public GhostFurnitureItem(GhostObjectType type, Properties properties) {
        super(type, properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        return placeInWorld(context);
    }
}
