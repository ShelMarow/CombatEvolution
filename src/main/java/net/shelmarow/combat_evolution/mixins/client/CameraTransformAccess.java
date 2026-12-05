package net.shelmarow.combat_evolution.mixins.client;

import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Camera.class)
public interface CameraTransformAccess {
    @Invoker("setPosition") void combat_evolution$setPosition(Vec3 position);
    @Accessor("detached") void combat_evolution$setDetached(boolean detached);
}
