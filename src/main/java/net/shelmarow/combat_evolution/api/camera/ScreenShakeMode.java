package net.shelmarow.combat_evolution.api.camera;

/** 屏幕晃动的运动模式，均只影响渲染镜头。 */
public enum ScreenShakeMode {
    /** 快速冲击并回弹，适合命中、重击和落地。 */
    IMPACT,
    /** 连续的平滑随机晃动，适合爆炸和地震。 */
    RANDOM,
    /** 水平往复晃动。 */
    HORIZONTAL,
    /** 垂直往复晃动。 */
    VERTICAL,
    /** 绕视线翻滚。 */
    ROLL,
    /** 水平和垂直组合成环绕运动。 */
    CIRCULAR
}
