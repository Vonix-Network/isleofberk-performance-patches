package network.vonix.isleofberkperformance.mixin;

import com.GACMD.isleofberk.entity.dragons.stinger.Stinger;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.network.simple.SimpleChannel;
import network.vonix.isleofberkperformance.internal.ClientPacketGates;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Skips the per-tick Stinger ram-state packet unless the local player is riding that Stinger.
 * The server handler additionally requires an owned Stinger; this client gate is a superset of
 * the server acceptance predicate, so no packet the server would accept is dropped.
 */
@Mixin(value = Stinger.class, remap = true)
public abstract class StingerPacketGateMixin {
    @Redirect(
            method = "tick()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraftforge/network/simple/SimpleChannel;sendToServer(Ljava/lang/Object;)V"
            ),
            require = 1
    )
    private void vonix$gateUnriddenRamPacket(SimpleChannel channel, Object message) {
        if (ClientPacketGates.isLocalPlayerVehicle((Entity) (Object) this)) {
            channel.sendToServer(message);
        }
    }
}
