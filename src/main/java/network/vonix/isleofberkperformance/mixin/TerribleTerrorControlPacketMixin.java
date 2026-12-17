package network.vonix.isleofberkperformance.mixin;

import com.GACMD.isleofberk.entity.dragons.terrible_terror.TerribleTerror;
import net.minecraft.world.entity.Entity;
import network.vonix.isleofberkperformance.internal.ClientPacketGates;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Same unridden vehicle gate for TerribleTerror's own control-packet override. */
@Mixin(value = TerribleTerror.class, remap = true)
public abstract class TerribleTerrorControlPacketMixin {
    @Inject(method = "updateClientControls()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void vonix$gateUnriddenControlPackets(CallbackInfo ci) {
        if (!ClientPacketGates.isLocalPlayerVehicle((Entity) (Object) this)) {
            ci.cancel();
        }
    }
}
