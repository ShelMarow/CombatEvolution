package net.shelmarow.combat_evolution.api.camera;

import java.util.Objects;

/**
 * 可复用的不可变晃动参数；时长以游戏刻计，强度以角度计，频率以每秒次数计。
 * 淡入、淡出可以重叠；淡出为零时在结束刻立即停止。
 */
public record ScreenShakeEffect(ScreenShakeMode mode, int durationTicks, float strength, float frequency,
                                int fadeInTicks, int fadeOutTicks) {
    public static final int MAX_DURATION_TICKS = 1200;
    public static final float MAX_STRENGTH = 30.0F;
    public static final float MAX_FREQUENCY = 20.0F;

    public ScreenShakeEffect {
        Objects.requireNonNull(mode, "晃动模式不能为空");
        if (durationTicks < 1 || durationTicks > MAX_DURATION_TICKS) {
            throw new IllegalArgumentException("晃动时长必须在 1 到 1200 刻之间");
        }
        if (!Float.isFinite(strength) || strength < 0.0F || strength > MAX_STRENGTH) {
            throw new IllegalArgumentException("晃动强度必须在 0 到 30 度之间");
        }
        if (!Float.isFinite(frequency) || frequency <= 0.0F || frequency > MAX_FREQUENCY) {
            throw new IllegalArgumentException("晃动频率必须大于 0 且不超过每秒 20 次");
        }
        if (fadeInTicks < 0 || fadeInTicks > durationTicks || fadeOutTicks < 0 || fadeOutTicks > durationTicks) {
            throw new IllegalArgumentException("淡入和淡出时长必须在 0 到晃动总时长之间");
        }
    }

    /** 创建立即开始、全程逐渐淡出的晃动，默认频率为每秒 8 次。 */
    public static ScreenShakeEffect of(ScreenShakeMode mode, float strength, int durationTicks) {
        return new ScreenShakeEffect(mode, durationTicks, strength, 8.0F, 0, durationTicks);
    }

    /** 返回修改频率后的副本。 */
    public ScreenShakeEffect withFrequency(float frequency) {
        return new ScreenShakeEffect(mode, durationTicks, strength, frequency, fadeInTicks, fadeOutTicks);
    }

    /** 返回修改淡入、淡出时长后的副本。 */
    public ScreenShakeEffect withFade(int fadeInTicks, int fadeOutTicks) {
        return new ScreenShakeEffect(mode, durationTicks, strength, frequency, fadeInTicks, fadeOutTicks);
    }

    /** 只允许衰减强度，范围晃动据此生成各玩家独立的参数副本。 */
    public ScreenShakeEffect attenuate(double factor) {
        if (!Double.isFinite(factor) || factor < 0.0D || factor > 1.0D) {
            throw new IllegalArgumentException("强度衰减系数必须在 0 到 1 之间");
        }
        return new ScreenShakeEffect(mode, durationTicks, (float) (strength * factor), frequency, fadeInTicks, fadeOutTicks);
    }

    /** 根据触发时的距离线性衰减；范围外和无效距离均不产生晃动。 */
    public static double distanceAttenuation(double distance, double radius) {
        if (!Double.isFinite(distance) || distance < 0.0D || !Double.isFinite(radius) || radius <= 0.0D) {
            return 0.0D;
        }
        return Math.max(0.0D, 1.0D - distance / radius);
    }

    /** 按连续的游戏刻时间采样包络，确保相邻渲染帧之间平滑过渡。 */
    public double envelope(double ageTicks) {
        if (!Double.isFinite(ageTicks) || ageTicks < 0.0D || ageTicks >= durationTicks) return 0.0D;
        double fadeIn = fadeInTicks == 0 ? 1.0D : Math.min(1.0D, ageTicks / fadeInTicks);
        double fadeOut = fadeOutTicks == 0 ? 1.0D : Math.min(1.0D, (durationTicks - ageTicks) / fadeOutTicks);
        return smoothStep(fadeIn) * smoothStep(fadeOut);
    }

    private static double smoothStep(double value) {
        return value * value * (3.0D - 2.0D * value);
    }
}
