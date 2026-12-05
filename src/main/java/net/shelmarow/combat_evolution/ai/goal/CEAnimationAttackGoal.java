package net.shelmarow.combat_evolution.ai.goal;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.shelmarow.combat_evolution.ai.CECombatBehaviors;
import net.shelmarow.combat_evolution.ai.iml.ILivingEntityData;
import net.shelmarow.combat_evolution.ai.util.CEPatchUtils;
import yesman.epicfight.world.capabilities.entitypatch.MobPatch;
import yesman.epicfight.world.damagesource.StunType;

public class CEAnimationAttackGoal<T extends MobPatch<?>> extends Goal {
    protected final T mobpatch;
    protected final CECombatBehaviors<T> combatBehaviors;
    protected boolean actionStoped = false;

    public CEAnimationAttackGoal(T mobpatch, CECombatBehaviors<T> combatBehaviors){
        this.mobpatch = mobpatch;
        this.combatBehaviors = combatBehaviors;
    }

    @Override
    public boolean canUse() {
        this.actionStoped = combatBehaviors.getCurrentBehavior() != null && !mobpatch.getEntityState().inaction();
        return this.checkTargetValid() || this.actionStoped;
    }

    public CECombatBehaviors<T> getCombatBehaviors(){
        return this.combatBehaviors;
    }

    public void interruptByStun(StunType stunType){
        CECombatBehaviors.Behavior<?> currentBehavior = combatBehaviors.getCurrentBehavior();
        if(currentBehavior != null && currentBehavior.stopByStun(stunType)){
            clearCurrentBehavior(currentBehavior);
        }
    }

    public void clearCurrentBehavior(CECombatBehaviors.Behavior<?> currentBehavior){
        currentBehavior.behaviorFinished();
        currentBehavior.resetAllCooldown();
        combatBehaviors.clearCurrentBehavior();
        ILivingEntityData entityData = (ILivingEntityData) mobpatch;
        CEPatchUtils.stopWander(mobpatch);
        entityData.combat_evolution$setGuard(false);
        entityData.combat_evolution$setInCounter(false);
    }

    @Override
    public void tick() {
        CECombatBehaviors.Behavior<?> currentBehavior = combatBehaviors.getCurrentBehavior();
        // 目标丢失、死亡或进入不可攻击状态时结束行为。
        if(!checkTargetValid()){
            if (currentBehavior != null) {
                clearCurrentBehavior(currentBehavior);
            }
        }
        else {
            this.combatBehaviors.tick(mobpatch);
        }
    }

    @Override
    public void stop() {
        CECombatBehaviors.Behavior<?> currentBehavior = combatBehaviors.getCurrentBehavior();
        if (currentBehavior != null) clearCurrentBehavior(currentBehavior);
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    protected boolean checkTargetValid() {
        LivingEntity livingentity = this.mobpatch.getTarget();
        if (livingentity == null) {
            return false;
        } else if (!livingentity.isAlive()) {
            return false;
        } else {
            if (livingentity instanceof Player player) {
                return !livingentity.isSpectator() && !player.isCreative();
            }
            return true;
        }
    }
}

