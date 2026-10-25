package net.shelmarow.combat_evolution.ai.iml;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.shelmarow.combat_evolution.execution.ExecutionTypeManager;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

import javax.annotation.Nullable;

public interface CustomExecuteEntity {
    boolean canBeExecuted(LivingEntityPatch<?> executorPatch);
    boolean canUseCustomType(LivingEntityPatch<?> executorPatch, ExecutionTypeManager.Type originalType);
    ExecutionTypeManager.Type getExecutionType(LivingEntityPatch<?> executorPatch, ExecutionTypeManager.Type originalType);

    default boolean canBeAssassinate(LivingEntityPatch<?> executorPatch, LivingEntityPatch<?> targetPatch){
        LivingEntity target = targetPatch.getOriginal();
        boolean hasNoTarget = target instanceof Mob mob && mob.getTarget() == null;
        return hasNoTarget && !target.getType().is(Tags.EntityTypes.BOSSES);
    }

    /**
     * Returns the execution part's world position, or null to use the entity's default position.
     * Standing positions use this point's X/Z and search for ground near the entity's feet.
     * This does not override the execution's rotation alignment.
     */
    @Nullable
    default Vec3 getExecutionPosition(LivingEntityPatch<?> executorPatch, LivingEntityPatch<?> targetPatch) {
        return null;
    }
}
