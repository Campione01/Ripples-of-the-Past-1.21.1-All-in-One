# Stand and vanilla interactions

The fire contact on candles and campfires was inspired by Roundabout's PowersMagiciansRed. Ordinary water is explicit. Call `ElementBlocks.applyWater(level, pos, user)` to douse fire or lit devices, wet a sponge, start filling an empty cauldron or hydrate farmland. A projectile that is spent on the block it strikes calls `ElementBlocks.strike(level, pos, element, projectile)`, which is counted apart from what others sweep over in the same tick. `Interplay.field(source, bottomCenter, radius, Element.WATER, ticks, height)` separately publishes an upright cylinder. Renewing it on the same source replaces its location and expiry. Call `Interplay.clearField(source, Element.WATER)` for immediate recall. The field itself does not place blocks or apply damage.

## Stand interactions with vanilla blocks and mobs

A landed Stand barrage interrupts a creeper's fuse for 20 of the creeper's ticks. The hit refreshes the existing core fuse suppression window through its own provider. This design was inspired by Roundabout's `mixin/barrage/DazeCreeperIgnite.java` (lines 14–19). The implementation uses Ripples of the Past's own provider registry, barrage hit result and server tick timing.

A Stand launch can ring a bell, play a note block, ignite its target on magma for 60 ticks, impale it on pointed dripstone for 2 damage, prick it on a berry bush for 1 damage or add up to 40 frozen ticks on contact with powder snow. The chill stops one tick short of full freezing. Scaffolding can collapse when the attacker's block breaking permissions and mining rules allow it. Each reaction occurs at most once per launch. Wall contact uses vanilla movement limits, including entry into passable blocks. The separate glass, cactus and landing rules retain the port's 1.16 behavior.

A summoned Stand with the FIRE entity type tag can light a furnace, blast furnace or smoker with a main-hand click. The 12,000-tick burn and interaction behavior come from the 1.16 Magician's Red furnace interaction. Its original ability and sound remain independent of the extra rule. Roundabout's `mixin/magicians_red/MagiciansRedAbstractFurnaceBlockEntityMixin.java` (lines 17–21) is a further design reference. No Roundabout code or assets were copied.

The core's Stand device interactions adapt the 1.16 Next Album 0.1.13 revolver behavior carried by the Sex Pistols port's `RevolverRedstone`. Roundabout's `TWAndSPSharedPowers` (lines 249–258) provided a design reference for using devices at Stand reach. The Sex Pistols add-on keeps its own shot trajectories and delegates device effects to the core.

