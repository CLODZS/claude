package com.clodzs.phone.mixin;

import com.clodzs.phone.mc.PhoneClient;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lets the wheel flip through Shorts before the game uses it for the hotbar. */
@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void pocketphone$scrollShorts(long window, double x, double y, CallbackInfo ci) {
        if (PhoneClient.scrollHeld(y)) ci.cancel();
    }
}
