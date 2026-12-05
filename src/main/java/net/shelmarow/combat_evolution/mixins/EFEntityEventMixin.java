package net.shelmarow.combat_evolution.mixins;

import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.shelmarow.combat_evolution.ai.iml.CustomExecuteEntity;
import net.shelmarow.combat_evolution.execution.ExecutionTask;
import net.shelmarow.combat_evolution.execution.ExecutionTypeManager;
import net.shelmarow.combat_evolution.tickTask.TickTask;
import net.shelmarow.combat_evolution.tickTask.TickTaskManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.events.EntityEvents;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

@Mixin(value = EntityEvents.class, remap = false)
public class EFEntityEventMixin {

    @Inject(method = "deathEvent", at = @At(value = "TAIL"))
    private static void onDeath(LivingDeathEvent event, CallbackInfo ci){
        if(event.getEntity().level().isClientSide()) return;

        TickTask task = TickTaskManager.getTask(event.getEntity().getUUID());
        if(task instanceof ExecutionTask executionTask){
            ExecutionTypeManager.Type executionType = executionTask.getExecutionType();
            EpicFightCapabilities.getUnparameterizedEntityPatch(event.getEntity(), LivingEntityPatch.class).ifPresent(livingEntityPatch -> {

                if(livingEntityPatch instanceof CustomExecuteEntity customExecuteEntity && customExecuteEntity.customExecutionDeath(executionType)){
                    livingEntityPatch.playAnimationSynchronized(customExecuteEntity.executionDeathAnimation(executionType),0);
                }
                else {
                    Armature armature = livingEntityPatch.getArmature();
                    AnimationManager.AnimationAccessor<? extends StaticAnimation> deathAnimation = executionType.getDeathAnimation(armature);
                    if(deathAnimation != null && deathAnimation != Animations.EMPTY_ANIMATION){
                        livingEntityPatch.playAnimationSynchronized(deathAnimation, 0F);
                    }
                }

            });
        }
    }
}
