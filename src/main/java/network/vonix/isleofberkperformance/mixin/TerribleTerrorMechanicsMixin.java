package network.vonix.isleofberkperformance.mixin;

import com.GACMD.isleofberk.entity.dragons.terrible_terror.TerribleTerror;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.material.Material;
import network.vonix.isleofberkperformance.internal.DragonGroundChecks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Replaces the TerribleTerror ground loop with its exact final-iteration evaluation. */
@Mixin(value = TerribleTerror.class, remap = true)
public abstract class TerribleTerrorMechanicsMixin {
    @Inject(method = "onGroundMechanics()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void vonix$onGroundMechanicsLastIteration(CallbackInfo ci) {
        TerribleTerror self = (TerribleTerror) (Object) this;
        double x = self.getX();
        double y = self.getY();
        double z = self.getZ();
        Material m1 = self.level.getBlockState(new BlockPos(x + 1.0, y - 1.0, z + 1.0)).getMaterial();
        Material m2 = self.level.getBlockState(new BlockPos(x - 1.0, y - 1.0, z + 1.0)).getMaterial();
        self.setIsDragonOnGround(DragonGroundChecks.onGroundTerribleTerror(
                m1.blocksMotion(), m2.blocksMotion()));
        ci.cancel();
    }
}
