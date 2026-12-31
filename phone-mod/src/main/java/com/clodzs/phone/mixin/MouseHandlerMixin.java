package com.clodzs.phone.mixin;

import com.clodzs.phone.mc.PhoneClient;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lets the wheel flip through Shorts right before the game would use it for the hotbar. Mods that handle the wheel
 * themselves, such as Litematica with its tool in hand, do so earlier and therefore still come first.
 */
@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
    @Inject(method = "onScroll", cancellable = true, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/ScrollWheelHandler;onMouseScroll(DD)Lorg/joml/Vector2i;"))
    private void pocketphone$scrollShorts(long window, double x, double y, CallbackInfo ci) {
        if (PhoneClient.scrollHeld(y)) ci.cancel();
    }
}
