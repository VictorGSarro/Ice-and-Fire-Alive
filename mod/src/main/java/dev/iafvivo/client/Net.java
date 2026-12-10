package dev.iafvivo.client;

import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.PacketDistributor;

/** to the server, only while connected (leaving or joining a world there is no connection: nothing is sent) */
public final class Net {
    private Net() {}
    public static void toServer(CustomPacketPayload p) {
        if (Minecraft.getInstance().getConnection() != null) PacketDistributor.sendToServer(p);
    }
}
