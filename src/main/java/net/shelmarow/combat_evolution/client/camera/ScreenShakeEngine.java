package net.shelmarow.combat_evolution.client.camera;

import net.shelmarow.combat_evolution.api.camera.ScreenShakeEffect;

import java.util.ArrayDeque;
import java.util.Deque;

/** 独立于渲染环境的晃动计算，时间只由游戏刻推进，采样本身不改变状态。 */
final class ScreenShakeEngine {
    static final int MAX_EFFECTS = 32;
    static final double MAX_OFFSET_DEGREES = 15.0D;
    private final Deque<Instance> effects = new ArrayDeque<>();

    void add(ScreenShakeEffect effect, long seed) {
        if (effect.strength() == 0.0F) return;
        // 高频连击时淘汰最早的效果，避免活动实例无限增长。
        if (effects.size() == MAX_EFFECTS) effects.removeFirst();
        effects.addLast(new Instance(effect, seed));
    }

    void tick() {
        effects.removeIf(instance -> ++instance.ageTicks >= instance.effect.durationTicks());
    }

    void clear() {
        effects.clear();
    }

    int size() {
        return effects.size();
    }

    Offset sample(double partialTick, double strengthScale) {
        if (!Double.isFinite(partialTick) || !Double.isFinite(strengthScale) || strengthScale <= 0.0D) return Offset.ZERO;
        double pitch = 0.0D;
        double yaw = 0.0D;
        double roll = 0.0D;
        double partial = Math.max(0.0D, Math.min(1.0D, partialTick));
        for (Instance instance : effects) {
            ScreenShakeEffect effect = instance.effect;
            double age = instance.ageTicks + partial;
            double amplitude = effect.strength() * effect.envelope(age);
            double cycles = age * effect.frequency() / 20.0D;
            double phase = cycles * Math.PI * 2.0D;
            switch (effect.mode()) {
                case IMPACT -> {
                    double decay = 1.0D - age / effect.durationTicks();
                    pitch += amplitude * Math.cos(phase) * decay;
                    yaw += amplitude * Math.cos(phase * 0.83D) * 0.35D * decay;
                    roll += amplitude * Math.cos(phase * 1.13D) * 0.2D * decay;
                }
                case RANDOM -> {
                    pitch += amplitude * noise(instance.seed, cycles);
                    yaw += amplitude * noise(instance.seed + 31L, cycles);
                    roll += amplitude * noise(instance.seed + 71L, cycles) * 0.5D;
                }
                case HORIZONTAL -> yaw += amplitude * Math.cos(phase);
                case VERTICAL -> pitch += amplitude * Math.cos(phase);
                case ROLL -> roll += amplitude * Math.cos(phase);
                case CIRCULAR -> {
                    pitch += amplitude * Math.sin(phase);
                    yaw += amplitude * Math.cos(phase);
                }
            }
        }
        return new Offset(clamp(pitch * strengthScale), clamp(yaw * strengthScale), clamp(roll * strengthScale));
    }

    /** 每个噪声区间使用固定种子和平滑插值，避免帧率改变随机轨迹。 */
    private static double noise(long seed, double time) {
        long step = (long) Math.floor(time);
        double fraction = time - step;
        double blend = fraction * fraction * (3.0D - 2.0D * fraction);
        return randomValue(seed, step) * (1.0D - blend) + randomValue(seed, step + 1L) * blend;
    }

    private static double randomValue(long seed, long step) {
        long value = seed + step * 0x9E3779B97F4A7C15L;
        value = (value ^ (value >>> 30)) * 0xBF58476D1CE4E5B9L;
        value = (value ^ (value >>> 27)) * 0x94D049BB133111EBL;
        value ^= value >>> 31;
        return (value >>> 11) * 0x1.0p-53 * 2.0D - 1.0D;
    }

    private static double clamp(double value) {
        return Math.max(-MAX_OFFSET_DEGREES, Math.min(MAX_OFFSET_DEGREES, value));
    }

    record Offset(double pitch, double yaw, double roll) {
        static final Offset ZERO = new Offset(0.0D, 0.0D, 0.0D);
    }

    private static final class Instance {
        private final ScreenShakeEffect effect;
        private final long seed;
        private int ageTicks;

        private Instance(ScreenShakeEffect effect, long seed) {
            this.effect = effect;
            this.seed = seed;
        }
    }
}
