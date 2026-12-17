package network.vonix.isleofberkperformance.internal;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/**
 * Client-side send gates for Isle of Berk control packets.
 *
 * <p>Isle of Berk 1.2.0 sends rider-control packets from every client-side dragon every tick.
 * The server handlers already require the sending player's vehicle to be that dragon, so
 * gating the send side on the same condition is server-visible equivalent while removing
 * traffic for unridden dragons.
 */
public final class ClientPacketGates {
    private ClientPacketGates() {}

    public static boolean isLocalPlayerVehicle(Entity entity) {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player != null && minecraft.player.getVehicle() == entity;
    }
}
