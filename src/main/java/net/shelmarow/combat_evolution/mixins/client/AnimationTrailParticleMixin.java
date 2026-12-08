package net.shelmarow.combat_evolution.mixins.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.shelmarow.combat_evolution.ai.CEHumanoidPatch;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import yesman.epicfight.api.animation.AnimationPlayer;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.client.animation.property.TrailInfo;
import yesman.epicfight.client.particle.AbstractTrailParticle;
import yesman.epicfight.client.particle.AnimationTrailParticle;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

@Mixin(value = AnimationTrailParticle.class, remap = false)
public abstract class AnimationTrailParticleMixin extends AbstractTrailParticle<LivingEntityPatch<?>> {
    @Shadow @Final
    protected AssetAccessor<? extends StaticAnimation> animation;

    protected AnimationTrailParticleMixin(ClientLevel level, LivingEntityPatch<?> owner, TrailInfo trailInfo) {
        super(level, owner, trailInfo);
    }

    @Redirect(
            method = {"canContinue", "canCreateNextCurve"},
            at = @At(value = "INVOKE", target = "Lyesman/epicfight/api/animation/AnimationPlayer;getElapsedTime()F"),
            require = 2
    )
    private float combatEvolution$getTrailElapsedTime(AnimationPlayer player) {
        if (player.getRealAnimation() == this.animation && player.getAnimation().get().isLinkAnimation()) {
            return 0.0F;
        }
        return player.getElapsedTime();
    }
}
