package rotp.addons.anubis.api;

import javax.annotation.Nullable;

import net.minecraft.world.damagesource.DamageSource;
import rotp.addons.anubis.ledger.AttackSignature;
import rotp.addons.anubis.ledger.SpiritRecord;

/** What the sword has seen once it knows again. Server only. */
public interface AttackMemory {
    /** What the sword would call this attack, or null for harm nobody deals on purpose (a fall, hunger, fire). */
    @Nullable
    AttackSignature sign(DamageSource source);

    /**
     * The attack comes at the wielder: written down when it is new, answered when it is known. Asked once for a blow,
     * before armour and shields; the caller takes the damage that is left.
     *
     * @param amount health points as they come in
     */
    Reaction meet(Wielder wielder, AttackSignature signature, DamageSource source, float amount);

    /** Whether the sword has seen it often enough to answer it. */
    boolean knows(SpiritRecord record, AttackSignature signature);
}
