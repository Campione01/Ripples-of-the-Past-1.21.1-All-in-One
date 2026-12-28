package rotp.addons.scarymonsters.client;

import java.util.EnumSet;
import java.util.Set;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.core.api.client.render.ScopedPlayerModelVisibility;
import rotp.core.api.client.render.ScopedPlayerModelVisibility.Part;
import rotp.core.api.entity.PlayerForms;
import rotp.core.mechanics.clothes.itemdata.ClothesSlotType;

/** How the Scary Monsters user looks and is seen: the skin's outer layer under the suit, the camera in the full form. */
@EventBusSubscriber(modid = ScaryMonstersAddon.MOD_ID, value = Dist.CLIENT)
public final class ScaryPlayerView {
    private static final Set<Part> OUTER_BODY =
            EnumSet.of(Part.JACKET, Part.LEFT_SLEEVE, Part.RIGHT_SLEEVE, Part.LEFT_PANTS, Part.RIGHT_PANTS);

    private ScaryPlayerView() {}

    /**
     * 1.16 SkinLayerEvents: the skin's outer layer sits outside the suit (jacket 0.25 and hat 0.5 against the suit's 0.2),
     * so it is hidden on the body while the suit is drawn, and on the head too under the block and dragon suits, whose
     * textures cover it, and while the dragon retexture is drawn.
     */
    static Set<Part> hiddenSkin(boolean suit, boolean suitCoversHead, boolean dragon) {
        EnumSet<Part> parts = EnumSet.noneOf(Part.class);
        if (suit || dragon) parts.addAll(OUTER_BODY);
        if (suit && suitCoversHead || dragon) parts.add(Part.HAT);
        return parts;
    }

    /**
     * The block and dragon suits are painted on the whole body, the plain one on forearms, shins and feet alone: only the
     * shoes lie wholly under that one. A dragon suit that is still fading in covers nothing yet.
     */
    static Set<ClothesSlotType> coveredClothes(LivingEntity wearer, boolean firstPerson) {
        ScaryMonstersSuitLayer.Look suit = wearer instanceof AbstractClientPlayer player && !player.isInvisible()
                ? ScaryMonstersSuitLayer.resolve(player, player.getSkin().model() == PlayerSkin.Model.SLIM, false) : null;
        if (suit == null || suit.alpha() < 1.0F) return Set.of();
        return suit.coversHead() ? EnumSet.allOf(ClothesSlotType.class) : EnumSet.of(ClothesSlotType.FEET);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void hideSkinUnderSuit(RenderPlayerEvent.Pre event) {
        if (!(event.getEntity() instanceof AbstractClientPlayer player) || player.isInvisible()) return;
        ScaryMonstersSuitLayer.Look suit =
                ScaryMonstersSuitLayer.resolve(player, player.getSkin().model() == PlayerSkin.Model.SLIM, false);
        Set<Part> parts = hiddenSkin(suit != null, suit != null && suit.coversHead(), DragonPlayerLayer.draws(player));
        if (!parts.isEmpty()) {
            ScopedPlayerModelVisibility.hidePartsForCurrentRender(player, event.getRenderer().getModel(),
                    parts.toArray(Part[]::new));
        }
    }

    @SubscribeEvent
    public static void backOffFromTheForm(CalculateDetachedCameraDistanceEvent event) {
        Entity viewed = event.getCamera().getEntity();
        boolean form = viewed instanceof Player player && PlayerForms.form(player)
                .filter(shown -> shown.source().equals(ScaryMonstersAddon.DINOSAUR_FORM_SOURCE)).isPresent();
        event.setDistance(DinosaurPresentation.formCameraDistance(event.getDistance(), form, event.isCameraFlipped()));
    }
}
