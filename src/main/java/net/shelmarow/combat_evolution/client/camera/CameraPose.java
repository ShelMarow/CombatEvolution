package net.shelmarow.combat_evolution.client.camera;

import net.minecraft.world.phys.Vec3;

public record CameraPose(Vec3 position, float yaw, float pitch, float roll, float fov,
                         float fade, float letterbox) {
    public CameraPose blend(CameraPose other, double amount) {
        return new CameraPose(position.lerp(other.position, amount),
                CameraSampler.angle(yaw, other.yaw, amount, true),
                CameraSampler.mix(pitch, other.pitch, amount),
                CameraSampler.angle(roll, other.roll, amount, true),
                CameraSampler.mix(fov, other.fov, amount), CameraSampler.mix(fade, other.fade, amount),
                CameraSampler.mix(letterbox, other.letterbox, amount));
    }
}
