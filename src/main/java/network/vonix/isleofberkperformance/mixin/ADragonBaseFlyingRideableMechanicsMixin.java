package network.vonix.isleofberkperformance.mixin;

import com.GACMD.isleofberk.entity.base.dragon.ADragonBaseFlyingRideable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.material.Material;
import network.vonix.isleofberkperformance.internal.DragonGroundChecks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Replaces the 7x7 flying ground loop with its exact final-iteration evaluation. */
@Mixin(value = ADragonBaseFlyingRideable.class, remap = true)
public abstract class ADragonBaseFlyingRideableMechanicsMixin {
    @Inject(method = "onGroundMechanics()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void vonix$onGroundMechanicsLastIteration(CallbackInfo ci) {
        ADragonBaseFlyingRideable self = (ADragonBaseFlyingRideable) (Object) this;
        double x = self.getX();
        double y = self.getY();
        double z = self.getZ();
        Material m1 = self.level.getBlockState(new BlockPos(x + 3.0, y - 1.0, z + 3.0)).getMaterial();
        Material m2 = self.level.getBlockState(new BlockPos(x - 3.0, y - 1.0, z + 3.0)).getMaterial();
        Material m3 = self.level.getBlockState(new BlockPos(x + 3.0, y - 2.0, z + 3.0)).getMaterial();
        Material m4 = self.level.getBlockState(new BlockPos(x - 3.0, y - 2.0, z + 3.0)).getMaterial();
        self.setIsDragonOnGround(DragonGroundChecks.onGroundFlying(
                m1.blocksMotion(), m2.blocksMotion(), m3.blocksMotion(), m4.blocksMotion()));
        ci.cancel();
    }
}
