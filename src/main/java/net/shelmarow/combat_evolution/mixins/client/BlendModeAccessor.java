package net.shelmarow.combat_evolution.mixins.client;

import com.mojang.blaze3d.shaders.BlendMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 同步原版混合模式缓存与手动恢复的渲染状态。 */
@Mixin(BlendMode.class)
public interface BlendModeAccessor {
    @Accessor("lastApplied")
    static void combatEvolution$setLastApplied(BlendMode mode) {
        throw new AssertionError("混合模式访问器尚未应用");
    }
}
