package rotp.addons.echoes;

import java.util.List;
import java.util.UUID;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.echoes.block.EchoesOnomatopoeiaMarkBlockEntity;
import rotp.addons.echoes.block.EchoesSoundMarkBlockEntity;
import rotp.addons.echoes.entity.EchoesOnomatopoeiaWordEntity;
import rotp.addons.echoes.entity.EchoesTailNeedleEntity;
import rotp.addons.echoes.init.EchoesAttachments;
import rotp.addons.echoes.init.EchoesDataComponents;
import rotp.addons.echoes.init.EchoesMobEffects;
import rotp.addons.echoes.state.EchoesFreezeState;
import rotp.addons.echoes.state.EchoesGravityService;
import rotp.addons.echoes.state.EchoesOnomatopoeia;
import rotp.addons.echoes.state.EchoesOnomatopoeiaMark;
import rotp.addons.echoes.state.EchoesOnomatopoeiaService;
import rotp.addons.echoes.state.EchoesSoundService;
import rotp.addons.echoes.state.GravityInfusion;
import rotp.addons.echoes.state.GravityMarkSavedData;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Echoes' rows of the Disabler table (R773), on the core's Stand nullification (Gold Experience Requiem's Disabler). What
 * another user keeps up ends by the path its own keys use:
 * <ul>
 * <li>EC1: a freeze on a creature in range, with the gravity and flight it took and the three 255 effects; the creature
 * lands softly.</li>
 * <li>EC2 and EC4: a word on a creature in range, and every state a word gives.</li>
 * <li>EC3: marks of words and sounds on blocks in range, and the word things and tail needles in flight.</li>
 * <li>EC5: block marks of Gravity Infuse in range, and the gravity on items on the ground and carried by creatures in
 * range.</li>
 * <li>Another user's ongoing ACT1 sound grants on affected targets stop.</li>
 * </ul>
 * The caster's own (his id as owner) stays. A user's Self Freeze is his own effects on himself, which the core clears from
 * a player.
 */
@EventBusSubscriber(modid = RotpEchoes.MOD_ID)
public final class EchoesNullification {
    private EchoesNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        EchoesSoundService.nullifyGives(event);
        for (LivingEntity creature : level.getEntitiesOfClass(LivingEntity.class, event.getRegion())) {
            endFreeze(event, creature);
            endWord(event, creature);
            EchoesMobEffects.removeWordEffects(creature);
            stripCarriedInfusions(event, creature);
        }
        endWordThings(event, level);
        endBlockMarks(event, level);
        GravityMarkSavedData.get(level).removeIf(mark -> !event.isCaster(mark.owner()) && event.isInRange(mark.position()));
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, event.getRegion(), ItemEntity::isAlive)) {
            stripInfusion(event, item.getItem());
        }
    }

    private static void endFreeze(StandNullificationEvent event, LivingEntity creature) {
        if (!creature.hasData(EchoesAttachments.FREEZE_STATE)) {
            return;
        }
        EchoesFreezeState state = RotpEchoes.freezeState(creature);
        if (!state.active() || event.isCaster(state.owner())) {
            return;
        }
        EchoesGravityService.releaseFrozenTarget(creature);
        event.protectLanding(creature);
    }

    private static void endWord(StandNullificationEvent.Others event, LivingEntity creature) {
        EchoesOnomatopoeiaMark mark = EchoesOnomatopoeiaService.markOf(creature);
        if (mark != null && !event.isCaster(mark.owner()) && (!event.sparesHelp()
                || mark.word() != EchoesOnomatopoeia.RUANMIANMIAN && mark.word() != EchoesOnomatopoeia.NUANNUAN)) {
            EchoesOnomatopoeiaService.removeMark(creature);
        }
    }

    private static void stripCarriedInfusions(StandNullificationEvent event, LivingEntity creature) {
        if (creature instanceof Player player) {
            for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
                stripInfusion(event, player.getInventory().getItem(slot));
            }
            return;
        }
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            stripInfusion(event, creature.getItemBySlot(slot));
        }
    }

    private static void stripInfusion(StandNullificationEvent event, ItemStack stack) {
        GravityInfusion infusion = stack.isEmpty() ? null : stack.get(EchoesDataComponents.GRAVITY_INFUSION);
        if (infusion != null && !event.isCaster(infusion.owner())) {
            EchoesGravityService.clearInfusion(stack);
        }
    }

    private static void endWordThings(StandNullificationEvent event, ServerLevel level) {
        for (EchoesOnomatopoeiaWordEntity thing : level.getEntitiesOfClass(EchoesOnomatopoeiaWordEntity.class,
                event.getRegion(), thing -> thing.isAlive() && !event.isCaster(thing.owner()))) {
            thing.discard();
        }
        // the needle's own end gives its owner's tail back
        for (EchoesTailNeedleEntity needle : level.getEntitiesOfClass(EchoesTailNeedleEntity.class,
                event.getRegion(), needle -> needle.isAlive() && !event.isCastersOwn(needle))) {
            needle.releaseTail();
        }
    }

    private static void endBlockMarks(StandNullificationEvent event, ServerLevel level) {
        AABB box = event.getRegion();
        for (int cx = SectionPos.blockToSectionCoord(box.minX); cx <= SectionPos.blockToSectionCoord(box.maxX); cx++) {
            for (int cz = SectionPos.blockToSectionCoord(box.minZ); cz <= SectionPos.blockToSectionCoord(box.maxZ); cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) {
                    continue;
                }
                for (BlockEntity entity : List.copyOf(chunk.getBlockEntities().values())) {
                    if (!event.isInRange(entity.getBlockPos())) {
                        continue;
                    }
                    if (entity instanceof EchoesOnomatopoeiaMarkBlockEntity mark && !event.isCaster(mark.owner())) {
                        mark.takeOff();
                    }
                    else if (entity instanceof EchoesSoundMarkBlockEntity mark && !event.isCaster(mark.owner())) {
                        UUID owner = mark.owner();
                        EchoesSoundService.takeOff(mark);
                        ServerPlayer user = owner != null ? level.getServer().getPlayerList().getPlayer(owner) : null;
                        if (user != null) {
                            EchoesSoundService.sync(user);
                        }
                    }
                }
            }
        }
    }
}
