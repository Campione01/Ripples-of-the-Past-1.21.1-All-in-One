package rotp.addons.anubis.api;

import net.minecraft.resources.ResourceLocation;

/**
 * One kind of stroke, measured against the wielder's own profile.
 *
 * @param move its id, {@code rotp_anubis:anubis/<name>}: damage scope, clip and sound go by it
 * @param extraReachBlocks added to the profile's reach
 * @param arcDegrees how wide it sweeps, centred on where the body looks
 * @param damageScale times the profile's damage
 * @param passesMatter whether it goes through walls, shields and whatever it does not want
 */
public record SlashShape(ResourceLocation move, double extraReachBlocks, float arcDegrees, float damageScale,
        boolean passesMatter) {}
