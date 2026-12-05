package net.shelmarow.combat_evolution.ai.util;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.shelmarow.combat_evolution.ai.StaminaStatus;
import net.shelmarow.combat_evolution.ai.iml.ILivingEntityData;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.capabilities.entitypatch.MobPatch;
import yesman.epicfight.world.entity.ai.attribute.EpicFightAttributes;

public class CEPatchUtils {

    public static void setPlaySpeed(LivingEntityPatch<?> entityPatch,float speed){
        ILivingEntityData entityData = (ILivingEntityData) entityPatch;
        entityData.combat_evolution$setCanModifySpeed(true);
        entityData.combat_evolution$setAttackSpeed(speed);
    }

    public static float getPlaySpeed(LivingEntityPatch<?> entityPatch){
        ILivingEntityData entityData = (ILivingEntityData) entityPatch;
        return entityData.combat_evolution$getAttackSpeed();
    }

    public static void setStamina(LivingEntityPatch<?> entityPatch,float stamina){
        ILivingEntityData entityData = (ILivingEntityData) entityPatch;
        entityData.combat_evolution$setStamina(stamina);
    }

    public static float getStamina(LivingEntityPatch<?> entityPatch){
        ILivingEntityData entityData = (ILivingEntityData) entityPatch;
        return entityData.combat_evolution$getStamina();
    }

    public static void addStamina(LivingEntityPatch<?> entityPatch,float stamina){
        setStamina(entityPatch,getStamina(entityPatch) + stamina);
    }

    public static float getMaxStamina(LivingEntityPatch<?> entityPatch){
        AttributeInstance instance = entityPatch.getOriginal().getAttribute(EpicFightAttributes.MAX_STAMINA.get());
        return instance != null ? (float) instance.getValue() : 15F;
    }

    public static float getStaminaPercent(LivingEntityPatch<?> entityPatch){
        float stamina = getStamina(entityPatch);
        float maxStamina = getMaxStamina(entityPatch);
        return Mth.clamp(stamina / maxStamina,0,1F);
    }

    public static void setPhase(LivingEntityPatch<?> entityPatch, int phase){
        ILivingEntityData entityData = (ILivingEntityData) entityPatch;
        entityData.combat_evolution$setPhase(phase);
    }

    public static int getPhase(LivingEntityPatch<?> entityPatch){
        ILivingEntityData entityData = (ILivingEntityData) entityPatch;
        return entityData.combat_evolution$getPhase();
    }

    public static void addPhase(LivingEntityPatch<?> entityPatch, int phase){
        setPhase(entityPatch, getPhase(entityPatch) + phase);
    }

    public static StaminaStatus getStaminaStatus(LivingEntityPatch<?> entityPatch){
        ILivingEntityData entityData = (ILivingEntityData) entityPatch;
        return entityData.combat_evolution$getStaminaStatus();
    }

    public static void setStaminaStatus(LivingEntityPatch<?> entityPatch,StaminaStatus staminaStatus){
        ILivingEntityData entityData = (ILivingEntityData) entityPatch;
        entityData.combat_evolution$setStaminaStatus(staminaStatus);
    }

    public static boolean isGuard(LivingEntityPatch<?> entityPatch){
        ILivingEntityData entityData = (ILivingEntityData) entityPatch;
        return entityData.combat_evolution$isGuard();
    }

    public static void setGuard(LivingEntityPatch<?> entityPatch, boolean guard){
        ILivingEntityData entityData = (ILivingEntityData) entityPatch;
        entityData.combat_evolution$setGuard(guard);
    }

    public static boolean isInCounter(LivingEntityPatch<?> entityPatch){
        ILivingEntityData entityData = (ILivingEntityData) entityPatch;
        return entityData.combat_evolution$isInCounter();
    }

    public static void setInCounter(LivingEntityPatch<?> entityPatch, boolean inCounter){
        ILivingEntityData entityData = (ILivingEntityData) entityPatch;
        entityData.combat_evolution$setInCounter(inCounter);
    }

    public static boolean isWander(LivingEntityPatch<?> entityPatch){
        ILivingEntityData entityData = (ILivingEntityData) entityPatch;
        return entityData.combat_evolution$isWander();
    }

    public static void setWander(LivingEntityPatch<?> entityPatch, boolean wander){
        ILivingEntityData entityData = (ILivingEntityData) entityPatch;
        entityData.combat_evolution$setWander(wander);
    }

    public static void stopWander(MobPatch<?> entityPatch) {
        setWander(entityPatch, false);
        Mob mob = entityPatch.getOriginal();
        MoveControl moveControl = mob.getMoveControl();
        // 不再排队执行 strafe(0, 0)，避免被同一 Tick 的寻路覆盖后遗留横向输入。
        if (moveControl.operation == MoveControl.Operation.STRAFE) {
            moveControl.operation = MoveControl.Operation.WAIT;
        }
        mob.setSpeed(0.0F);
        mob.setZza(0.0F);
        mob.setXxa(0.0F);
    }
}
