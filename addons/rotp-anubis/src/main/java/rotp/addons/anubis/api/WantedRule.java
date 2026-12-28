package rotp.addons.anubis.api;

import net.minecraft.world.entity.Entity;

/** Whom a stroke cuts. Everybody else in its way is passed without harm. */
@FunctionalInterface
public interface WantedRule {
    /** Server: whether this wielder's stroke is meant for that being. */
    boolean wants(Wielder wielder, Entity candidate);
}
