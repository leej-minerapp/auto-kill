package com.autokill.mixin;

import com.autokill.AutoKillMod;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Connection.class)
public class ClientConnectionMixin {
    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;)V", at = @At("HEAD"), cancellable = true)
    private void autokill$onSendPacket(Packet<?> packet, CallbackInfo ci) {
        if (AutoKillMod.getCriticalsHandler() != null && AutoKillMod.getCriticalsHandler().onSendPacket(packet)) {
            ci.cancel();
        }
    }
}
