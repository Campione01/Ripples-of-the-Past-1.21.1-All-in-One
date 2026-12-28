package rotp.addons.twoh.client.overwrite.line;

import java.util.Objects;

import net.minecraft.network.chat.Component;

/**
 * Where a {@link LineWay} stands in the list of all that can be rewritten of a target.
 *
 * @param kind the class it belongs to
 * @param id   ways with the same one have one row between them, also when they are of different lines
 * @param name of that row, a few characters: the name of the operation
 */
public record LinePlace(LineClass kind, String id, Component name) {
    public LinePlace {
        Objects.requireNonNull(kind);
        Objects.requireNonNull(id);
        Objects.requireNonNull(name);
    }
}
