package rotp.addons.twoh.overwrite.past;

import java.util.Optional;

import net.minecraft.resources.ResourceLocation;

/**
 * Something that can be said to have happened instead.
 *
 * @param subject the line that an order names for it, which can be another one than the line it is offered on
 * @param says what the past says then; whoever still has to be chosen is missing in it
 * @param together whether there are others that can be taken in as well
 * @param through the overwrite beside the past that does it, with its own price and rules; empty when the past itself does
 */
public record PastChoice(PastSubject subject, PastOption option, PastFact says, boolean together, Optional<ResourceLocation> through) {}
