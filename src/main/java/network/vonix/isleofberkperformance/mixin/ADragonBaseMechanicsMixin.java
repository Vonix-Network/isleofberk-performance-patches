package network.vonix.isleofberkperformance.mixin;

import com.GACMD.isleofberk.entity.base.dragon.ADragonBase;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Material;
import network.vonix.isleofberkperformance.internal.DragonGroundChecks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces the per-tick block scan loops with the exact last-iteration evaluation.
 *
 * <p>Upstream loops every iteration and overwrites the same synced flag, so only the final
 * iteration's four (or three) lookups are observable. {@link DragonGroundChecks} reproduces
 * the upstream boolean expression for that final iteration.
 */
@Mixin(value = ADragonBase.class, remap = true)
public abstract class ADragonBaseMechanicsMixin {
    @Shadow(remap = false)
    protected abstract boolean groundDragon();

    @Inject(method = "airSpaceMechanics()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void vonix$airSpaceMechanicsLastIteration(CallbackInfo ci) {
        ADragonBase self = (ADragonBase) (Object) this;
        double x = self.getX();
        double y = self.getY();
        double z = self.getZ();
        Material m1 = stateAt(self, x + 1.0, y + 1.0, z + 1.0).getMaterial();
        Material m2 = stateAt(self, x - 1.0, y + 1.0, z + 1.0).getMaterial();
        Material m3 = stateAt(self, x + 1.0, y + 2.0, z + 1.0).getMaterial();
        Material m4 = stateAt(self, x - 1.0, y + 2.0, z + 1.0).getMaterial();
        self.setIsDragonOnAirspaceClear(DragonGroundChecks.airSpaceClear(
                m1.blocksMotion(), m2.blocksMotion(), m3.blocksMotion(), m4.blocksMotion()));
        ci.cancel();
    }

    @Inject(method = "onGroundMechanics()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void vonix$onGroundMechanicsSinglePass(CallbackInfo ci) {
        ADragonBase self = (ADragonBase) (Object) this;
        double x = self.getX();
        double y = self.getY();
        double z = self.getZ();
        Material m1 = stateAt(self, x, y - 1.0, z).getMaterial();
        Material m2 = stateAt(self, x, y - 2.0, z).getMaterial();
        Material m3 = stateAt(self, x, y - 3.0, z).getMaterial();
        self.setIsDragonOnGround(DragonGroundChecks.onGroundBase(
                m1.isSolid(),
                m2.isSolid(),
                m3.isSolid(),
                m1.isLiquid(),
                m2.isLiquid(),
                m3.isLiquid(),
                this.groundDragon()));
        ci.cancel();
    }

    private static BlockState stateAt(ADragonBase dragon, double x, double y, double z) {
        return dragon.level.getBlockState(new BlockPos(x, y, z));
    }
}
