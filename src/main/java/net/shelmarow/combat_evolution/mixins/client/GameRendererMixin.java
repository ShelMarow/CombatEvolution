package net.shelmarow.combat_evolution.mixins.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.shelmarow.combat_evolution.client.camera.CameraScreenEffects;
import net.shelmarow.combat_evolution.client.camera.ClientCameraPlayback;
import net.shelmarow.combat_evolution.client.shader.CEShaderManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = GameRenderer.class, priority = 900)
public class GameRendererMixin {
    @Inject(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/LevelRenderer;doEntityOutline()V",
                    ordinal = 0,
                    shift = At.Shift.BEFORE
            )
    )
    private void render(float partialTick, long finishTimeNano, boolean renderLevel, CallbackInfo ci) {
        CEShaderManager.render(Minecraft.getInstance().levelRenderer.getTicks(), partialTick);
    }

    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void combat_evolution$cameraFov(Camera camera, float partialTick, boolean configured, CallbackInfoReturnable<Double> ci) {
        if (!configured) return;
        double fov = ClientCameraPlayback.applyFov(ci.getReturnValue(), partialTick);
        if (fov != ci.getReturnValue()) ci.setReturnValue(fov);
    }

    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void combat_evolution$cutsceneHand(PoseStack pose, Camera camera, float partialTick, CallbackInfo ci) {
        if (ClientCameraPlayback.active()) ci.cancel();
    }

    @Inject(method = {"bobView", "bobHurt"}, at = @At("HEAD"), cancellable = true)
    private void combat_evolution$cutsceneBobbing(PoseStack pose, float partialTick, CallbackInfo ci) {
        if (ClientCameraPlayback.active()) ci.cancel();
    }

    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;getOverlay()Lnet/minecraft/client/gui/screens/Overlay;", ordinal = 0))
    private void combat_evolution$cameraEffects(float partialTick, long finishTime, boolean renderLevel, CallbackInfo ci) {
        if (renderLevel) CameraScreenEffects.render(partialTick);
    }

    @Inject(method = "renderLevel", at = @At("TAIL"))
    private void combat_evolution$finishCameraFrame(float partialTick, long finishTime, PoseStack pose, CallbackInfo ci) {
        ClientCameraPlayback.endFrame();
    }
}
