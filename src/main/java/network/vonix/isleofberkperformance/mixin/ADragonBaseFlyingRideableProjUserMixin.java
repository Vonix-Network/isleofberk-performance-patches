package network.vonix.isleofberkperformance.mixin;

import com.GACMD.isleofberk.entity.base.dragon.ADragonBase;
import com.GACMD.isleofberk.entity.base.dragon.ADragonBaseFlyingRideableProjUser;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Skips the unconditional per-tick throat position computation when no player is controlling
 * the dragon. The only use of that value is inside the rider branch, which requires a player
 * controlling passenger; the later AI projectile path calls getThroatPos itself (ordinal 1,
 * untouched).
 */
@Mixin(value = ADragonBaseFlyingRideableProjUser.class, remap = true)
public abstract class ADragonBaseFlyingRideableProjUserMixin {
    @Redirect(
            method = "tick()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/GACMD/isleofberk/entity/base/dragon/ADragonBaseFlyingRideableProjUser;getThroatPos(Lcom/GACMD/isleofberk/entity/base/dragon/ADragonBase;)Lnet/minecraft/world/phys/Vec3;",
                    ordinal = 0
            ),
            require = 1
    )
    private Vec3 vonix$lazyRiderThroat(ADragonBaseFlyingRideableProjUser self, ADragonBase argument) {
        Entity rider = self.getControllingPassenger();
        if (!(rider instanceof Player)) {
            return null;
        }
        return self.getThroatPos(argument);
    }
}
