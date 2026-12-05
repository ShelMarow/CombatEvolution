package net.shelmarow.combat_evolution.client.camera;

import net.minecraft.world.phys.Vec3;

public record CameraTransform(Vec3 center, float yaw) {
    public CameraTransform {
        CameraKeyframe.vector(center, "center", 30_000_000);
        CameraKeyframe.number(yaw, "reference yaw", -360_000, 360_000);
    }

    public Vec3 toWorld(Vec3 local) { return rotate(local, yaw).add(center); }
    public Vec3 toLocal(Vec3 world) { return rotate(world.subtract(center), -yaw); }

    public static Vec3 rotate(Vec3 point, double degrees) {
        double angle = Math.toRadians(degrees), c = Math.cos(angle), s = Math.sin(angle);
        return new Vec3(point.x * c - point.z * s, point.y, point.x * s + point.z * c);
    }
}
