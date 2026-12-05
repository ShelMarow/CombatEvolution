package net.shelmarow.combat_evolution.ai;

import com.google.common.collect.Maps;
import com.mojang.datafixers.util.Pair;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.shelmarow.combat_evolution.ai.event.*;
import net.shelmarow.combat_evolution.ai.goal.CEAnimationAttackGoal;
import net.shelmarow.combat_evolution.ai.goal.CommonChasingGoal;
import net.shelmarow.combat_evolution.ai.iml.IDamageSourceData;
import net.shelmarow.combat_evolution.ai.iml.ILivingEntityData;
import net.shelmarow.combat_evolution.ai.util.BehaviorUtils;
import net.shelmarow.combat_evolution.ai.util.CEPatchUtils;
import net.shelmarow.combat_evolution.damage_source.CEDamageTypeTags;
import net.shelmarow.combat_evolution.effect.CEMobEffects;
import net.shelmarow.combat_evolution.gameassets.ShieldCounterAnimations;
import org.checkerframework.checker.nullness.qual.Nullable;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.Animator;
import yesman.epicfight.api.animation.LivingMotion;
import yesman.epicfight.api.animation.LivingMotions;
import yesman.epicfight.api.animation.types.DynamicAnimation;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.client.animation.Layer;
import yesman.epicfight.api.forgeevent.EntityStunEvent;
import yesman.epicfight.api.utils.AttackResult;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.gameasset.EpicFightSounds;
import yesman.epicfight.model.armature.HumanoidArmature;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.server.SPChangeLivingMotion;
import yesman.epicfight.particle.EpicFightParticles;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.Factions;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.capabilities.entitypatch.MobPatch;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.capabilities.item.Style;
import yesman.epicfight.world.capabilities.item.WeaponCategory;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;
import yesman.epicfight.world.damagesource.EpicFightDamageTypeTags;
import yesman.epicfight.world.damagesource.StunType;
import yesman.epicfight.world.entity.ai.attribute.EpicFightAttributes;
import yesman.epicfight.world.entity.ai.goal.AnimatedAttackGoal;
import yesman.epicfight.world.entity.ai.goal.TargetChasingGoal;

import java.util.*;

public abstract class CEHumanoidPatch<T extends Mob> extends MobPatch<T> {
    protected final Map<WeaponCategory, Map<Style, Set<Pair<LivingMotion, AnimationManager.AnimationAccessor<? extends StaticAnimation>>>>> weaponLivingMotions = new HashMap<>();
    protected final Map<WeaponCategory, Map<Style, List<AnimationManager.AnimationAccessor<? extends StaticAnimation>>>> guardHitMotions = new HashMap<>();
    protected final Map<WeaponCategory, Map<Style, CECombatBehaviors.Builder<MobPatch<?>>>> weaponAttackMotions = new HashMap<>();

    protected int breakTime = 40;
    protected int recoverTime = 60;
    protected int recoverTickCount = 0;

    // Patch 的基础防御消耗系数，行为倍率不修改此值。
    protected float guardHitCost = 1F;
    // 当前行为的独立倍率，未配置时不改变基础消耗。
    protected float behaviorGuardCost = 1F;

    protected int lastActionTime = 0;
    protected int staminaRegenDelay = 60;

    protected int attackRadius = 1;
    protected double chasingSpeed = 1.3F;

    public CEHumanoidPatch(Factions factions) {
        super(factions);
        this.setWeaponMotions();
    }

    @Override
    public void initAI(){
        super.initAI();
        setAIAsInfantry();
    }

    @Override
    protected void selectGoalToRemove(Set<Goal> toRemove) {
        for(WrappedGoal wrappedGoal : this.original.goalSelector.getAvailableGoals()) {
            Goal goal = wrappedGoal.getGoal();
            if (goal instanceof MeleeAttackGoal || goal instanceof AnimatedAttackGoal ||
                    goal instanceof CEAnimationAttackGoal<?> || goal instanceof RangedAttackGoal ||
                    goal instanceof TargetChasingGoal || goal instanceof CommonChasingGoal) {
                toRemove.add(goal);
            }
        }
    }

    @Override
    public void onAddedToWorld(){
        CEPatchUtils.setStamina(this,CEPatchUtils.getMaxStamina(this));
    }

    @Override
    public void onStartTracking(ServerPlayer trackingPlayer) {
        this.modifyLivingMotionByCurrentItem(true);
    }

    @Override
    public void initAnimator(Animator animator) {
        super.initAnimator(animator);
        initLivingMotions(animator);
    }

    public void initLivingMotions(Animator animator){
        animator.addLivingAnimation(LivingMotions.IDLE, Animations.BIPED_IDLE);
        animator.addLivingAnimation(LivingMotions.WALK, Animations.BIPED_WALK);
        animator.addLivingAnimation(LivingMotions.RUN, Animations.BIPED_RUN);
        animator.addLivingAnimation(LivingMotions.CHASE, Animations.BIPED_RUN);
        animator.addLivingAnimation(LivingMotions.FALL, Animations.BIPED_FALL);
        animator.addLivingAnimation(LivingMotions.MOUNT, Animations.BIPED_MOUNT);
        animator.addLivingAnimation(LivingMotions.DEATH, Animations.BIPED_DEATH);
    }

    @Override
    public void onDeath(LivingDeathEvent event) {
        if(!isLogicalClient()){
            playAnimationSynchronized(animator.getLivingAnimation(LivingMotions.DEATH, Animations.EMPTY_ANIMATION), 0F);
        }
        this.currentLivingMotion = LivingMotions.DEATH;
    }


    @Override
    public void tick(LivingEvent.LivingTickEvent event) {
        super.tick(event);

        if(this instanceof ILivingEntityData entityData){
            //处理耐力状态
            float maxStamina = CEPatchUtils.getMaxStamina(this);
            float currentStamina = CEPatchUtils.getStamina(this);
            StaminaStatus staminaStatus = CEPatchUtils.getStaminaStatus(this);


            boolean isGuard = entityData.combat_evolution$isGuard();
            if(staminaStatus == StaminaStatus.COMMON){
                //普通状态下重置计时器
                if(recoverTickCount != 0) {
                    recoverTickCount = 0;
                }
                //如果耐力归零，切换至破防状态
                if(currentStamina <= 0){
                    CEPatchUtils.setStaminaStatus(this, StaminaStatus.BREAK);
                }
                //如果有耐力回复属性，则在一段时间未行动时回复耐力
                else if(original.getAttribute(EpicFightAttributes.STAMINA_REGEN.get()) != null){
                    if(state.inaction() || isGuard){
                        lastActionTime = original.tickCount;
                    }
                    else if(original.tickCount - lastActionTime > staminaRegenDelay && currentStamina < maxStamina){
                        float regenSpeed = (float) original.getAttributeValue(EpicFightAttributes.STAMINA_REGEN.get());
                        CEPatchUtils.setStamina(this, currentStamina + maxStamina * 0.01F * regenSpeed);
                    }
                }
            }
            else {
                //非普通状态下持续计时
                recoverTickCount++;
                //破防状态下，等待一段时间，然后切换至恢复状态
                if(staminaStatus == StaminaStatus.BREAK){
                    if(recoverTickCount >= breakTime){
                        CEPatchUtils.setStaminaStatus(this, StaminaStatus.RECOVER);
                    }
                }
                //恢复状态下，持续恢复耐力值，恢复满后切换至普通状态
                else if (staminaStatus == StaminaStatus.RECOVER) {
                    original.addEffect(new MobEffectInstance(CEMobEffects.FULL_STUN_IMMUNITY.get(), 5, 0, false, false, false));
                    float progress = Mth.clamp((float) (recoverTickCount - breakTime) / recoverTime,0F,1F);
                    currentStamina = Mth.lerp(progress,0,maxStamina);
                    entityData.combat_evolution$setStamina(currentStamina);
                    if(progress == 1F){
                        CEPatchUtils.setStaminaStatus(this, StaminaStatus.COMMON);
                    }
                }
            }

            //防御状态下，移动速度降低
            AttributeInstance instance = original.getAttribute(Attributes.MOVEMENT_SPEED);
            AttributeModifier modifier = new AttributeModifier(UUID.fromString("086f00c3-2763-463e-a64e-b19c8959d4bd"),"guard_move_speed",-0.45D, AttributeModifier.Operation.MULTIPLY_TOTAL);
            if (instance != null) {
                if (isGuard) {
                    if (!instance.hasModifier(modifier)) {
                        instance.addPermanentModifier(modifier);
                    }
                }
                else if(instance.hasModifier(modifier)){
                    instance.removeModifier(modifier);
                }
            }
        }

        //眩晕时触发连段打断
        this.original.goalSelector.getAvailableGoals().stream().filter(g -> g.getGoal() instanceof CEAnimationAttackGoal<?>).forEach(g->{
            CEAnimationAttackGoal<?> goal = (CEAnimationAttackGoal<?>) g.getGoal();
            AssetAccessor<? extends DynamicAnimation> animation = Objects.requireNonNull(getAnimator().getPlayerFor(null)).getAnimation();
            if(animation != null && animation != Animations.EMPTY_ANIMATION){
                for(StunType stunType : StunType.values()){
                    if(stunType != StunType.NONE && getHitAnimation(stunType) == animation){
                        goal.interruptByStun(stunType);
                    }
                }
            }
        });
    }

    public StaminaStatus getStaminaStatus() {
        return CEPatchUtils.getStaminaStatus(this);
    }


    public boolean shouldDisplayHealthBar(){
        return true;
    }

    @Override
    public AttackResult tryHurt(DamageSource damageSource, float amount) {
        AttackResult result = super.tryHurt(damageSource, amount);

        if(!damageSource.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && !damageSource.is(CEDamageTypeTags.EXECUTION)) {
            CECombatBehaviors<?> combatBehavior = BehaviorUtils.getCECombatBehaviors(this);
            if (combatBehavior != null) {
                CECombatBehaviors.Behavior<?> current = combatBehavior.getCurrentBehavior();
                if (current == null) {
                    CEAnimationAttackGoal<?> ceAnimationAttackGoal = BehaviorUtils.getCEAnimationAttackGoal(original);
                    if (ceAnimationAttackGoal != null && ceAnimationAttackGoal.canUse()) {
                        result = combatBehavior.executeNoBehaviorOnHurt(this, damageSource, result);
                    }
                } else {
                    AttackResult attackResult = current.executeEventAndReturn(OnHurtEvent.class, new OnHurtEvent.EventParams(this, damageSource, result));
                    if(attackResult != null){
                        result = attackResult;
                    }
                }
            }
        }

        if(damageSource.getDirectEntity() != null && result.resultType == AttackResult.ResultType.SUCCESS) {
            //防御受击
            if(CEPatchUtils.isGuard(this) && isBlockableSource(damageSource) && !isStunned()){
                if(!CEPatchUtils.isInCounter(this)) {
                    onGuardHit(damageSource);
                }
                Entity target = damageSource.getDirectEntity() == null ? (damageSource.getEntity() == null ? null : damageSource.getEntity()) : damageSource.getDirectEntity();
                LivingEntityPatch<?> targetPatch = EpicFightCapabilities.getEntityPatch(target, LivingEntityPatch.class);
                if(targetPatch != null){
                    targetPatch.onAttackBlocked(damageSource, this);
                    if(targetPatch instanceof CEHumanoidPatch<?> ceHumanoidPatch){
                        ceHumanoidPatch.onAttackParried(damageSource, this);
                    }
                }
                return AttackResult.blocked(0);
            }
            //正常受伤
            onCommonHurt(damageSource);
        }

        return result;
    }

    @Override
    public AttackResult attack(EpicFightDamageSource damageSource, Entity target, InteractionHand hand) {
        AttackResult attackResult = super.attack(damageSource, target, hand);
        int phase = damageSource instanceof IDamageSourceData sourceData ? sourceData.getSourcePhaseIndex() : -1;
        CECombatBehaviors.Behavior<?> current = BehaviorUtils.getCurrentBehavior(this);
        if (current != null && current.shouldExecuteHitEvent()) {
            current.executeEvent(HitEvent.class, new HitEvent.EventParams(phase, attackResult.resultType, this, target));
        }
        return attackResult;
    }

    public boolean isBlockableSource(DamageSource damageSource){
        return !damageSource.is(DamageTypeTags.BYPASSES_INVULNERABILITY) &&
                !damageSource.is(EpicFightDamageTypeTags.UNBLOCKALBE) &&
                !damageSource.is(EpicFightDamageTypeTags.GUARD_PUNCTURE);
    }

    public void onCommonHurt(DamageSource damageSource) {
        EpicFightDamageSource efSource = damageSource instanceof EpicFightDamageSource ? (EpicFightDamageSource) damageSource : null;

        if (!original.hasEffect(CEMobEffects.FULL_STUN_IMMUNITY.get())) {
            //普通受击削减耐力
            float hurtImpactPercent = getHurtImpactPercent(damageSource);
            float impact = 0.5F * hurtImpactPercent;
            if (efSource != null) {
                impact = efSource.calculateImpact() * hurtImpactPercent;
            }
            dealStaminaDamage(damageSource,impact);
        }
    }

    public void onGuardHit(DamageSource damageSource){
        EpicFightDamageSource efSource = damageSource instanceof EpicFightDamageSource ? (EpicFightDamageSource) damageSource : null;

        float impact = 0.5F;
        if (efSource != null) {
            impact = efSource.calculateImpact();
        }
        impact *= getGuardHitImpactPercent(damageSource);

        if(!dealStaminaDamage(damageSource,impact)){
            if (damageSource.getDirectEntity() != null) {
                knockBackEntity(damageSource.getDirectEntity().position(), 0.15F);
            }

            //是否能进行反击
            boolean canCounter = BehaviorUtils.onGuardHit(this);
            boolean cancelHitAnimation = false;
            CECombatBehaviors.Behavior<?> current = BehaviorUtils.getCurrentBehavior(this);
            if (current != null) {
                if (canCounter) {
                    Object object = current.executeEventAndReturn(BeforeCounterEvent.class, this);
                    if(object instanceof Boolean result){
                        cancelHitAnimation = result;
                    }
                }
                else {
                    current.executeEvent(GuardHitEvent.class,new GuardHitEvent.EventParams(this, damageSource));
                }
            }

            if(!cancelHitAnimation){
                playGuardHitAnimation(damageSource,canCounter);
            }
        }
    }

    /** 最终防御消耗倍率，子类覆写后由子类自行决定计算方式。 */
    public float getGuardHitImpactPercent(DamageSource damageSource){
        return getGuardHitCost() * getBehaviorGuardCost();
    }

    public float getBehaviorGuardCost() {
        CECombatBehaviors.Behavior<?> current = BehaviorUtils.getCurrentBehavior(this);
        // 行为结束或被清除后，不再使用上一次防御遗留的倍率。
        return current != null && !current.isFinished() ? behaviorGuardCost : 1F;
    }

    public void setBehaviorGuardCost(float behaviorGuardCost) {
        this.behaviorGuardCost = behaviorGuardCost;
    }


    public float getGuardHitCost() {
        return guardHitCost;
    }

    public void setGuardHitCost(float guardHitCost) {
        this.guardHitCost = guardHitCost;
    }

    public void playGuardHitAnimation(DamageSource damageSource, boolean canCounter){
        //播放防御动画和生成粒子
        if(original.level() instanceof ServerLevel serverLevel){
            Vec3 pos = original.getEyePosition().add(original.getLookAngle().normalize().scale(1.25));
            serverLevel.sendParticles(EpicFightParticles.HIT_BLUNT.get(), pos.x, pos.y, pos.z,1,0,0,0,1);
        }
        AnimationManager.AnimationAccessor<? extends StaticAnimation> guardHit = getGuardHitAnimation(damageSource);
        this.playAnimationSynchronized(guardHit,0F);
        playGuardHitSound();
    }

    public boolean dealStaminaDamage(@Nullable DamageSource damageSource, float amount){
        //只有在正常状态下能造成耐力伤害
        if(CEPatchUtils.getStaminaStatus(this) == StaminaStatus.COMMON){
            float stamina = CEPatchUtils.getStamina(this);
            CEPatchUtils.setStamina(this,stamina - amount);
            if (amount >= stamina) {
                onBreak(damageSource);
                CEPatchUtils.setStaminaStatus(this, StaminaStatus.BREAK);
                return true;
            }
        }
        return false;
    }


    public void onBreak(@Nullable DamageSource damageSource){
        EpicFightDamageSource efSource = damageSource instanceof EpicFightDamageSource ? (EpicFightDamageSource) damageSource : null;
        if (efSource != null) {
            efSource.setStunType(StunType.NONE);
            efSource.addRuntimeTag(EpicFightDamageTypeTags.NO_STUN);
        }

        //切换状态，并进入硬直
        original.removeEffect(CEMobEffects.FULL_STUN_IMMUNITY.get());
        if(this.applyStun(StunType.NEUTRALIZE, 0F)){
            if(damageSource != null){
                Vec3 sourcePosition = damageSource.getSourcePosition();
                if (sourcePosition != null) {
                    original.lookAt(EntityAnchorArgument.Anchor.FEET, sourcePosition);
                }
            }
            original.forceAddEffect(new MobEffectInstance(CEMobEffects.FULL_STUN_IMMUNITY.get(), 100), original);
            Vec3 eyePosition = this.original.getEyePosition();
            Vec3 viewVec = this.original.getLookAngle().scale(2.0F);
            Vec3 pos = new Vec3(eyePosition.x + viewVec.x, eyePosition.y + viewVec.y, eyePosition.z + viewVec.z);
            this.getOriginal().level().addParticle(EpicFightParticles.NEUTRALIZE.get(), pos.x, pos.y, pos.z, 0, 0, 0);
            playGuardBreakSound();
        }
    }



    @Override
    public void onAttackBlocked(DamageSource damageSource, LivingEntityPatch<?> blocker) {
        int phase = (damageSource instanceof IDamageSourceData sourceData) ? sourceData.getSourcePhaseIndex() : -1;
        CECombatBehaviors.Behavior<?> current = BehaviorUtils.getCurrentBehavior(this);
        if(current != null){
            current.executeEvent(BlockedEvent.class, new BlockedEvent.EventParams(phase, this, blocker, false));
        }
    }

    public void onAttackParried(DamageSource damageSource, LivingEntityPatch<?> blocker) {
        int phase = (damageSource instanceof IDamageSourceData sourceData) ? sourceData.getSourcePhaseIndex() : -1;
        CECombatBehaviors.Behavior<?> current = BehaviorUtils.getCurrentBehavior(this);
        if(current != null){
            current.executeEvent(BlockedEvent.class,new BlockedEvent.EventParams(phase, this, blocker, true));
        }
    }

    public void onAttackCountered(DamageSource damageSource, float staminaDamage) {
        if(!dealStaminaDamage(null, staminaDamage)){
            EntityStunEvent entityStunEvent = new EntityStunEvent(null, this, StunType.HOLD);
            if (!MinecraftForge.EVENT_BUS.post(entityStunEvent)) {
                BehaviorUtils.stopCurrentBehavior(getOriginal());
                playCounteredAnimation();
            }
        }
    }

    public void onExecutionHurt(DamageSource damageSource , boolean isLastHit, float amount){

    }

    private void playCounteredAnimation() {
        if(getArmature() instanceof HumanoidArmature){
            playAnimationSynchronized(ShieldCounterAnimations.COUNTERED,0F);
        }
    }

    public void playGuardBreakSound(){
        this.playSound(EpicFightSounds.NEUTRALIZE_MOBS.get(), 1.0F,1.0F);
    }

    public void playGuardHitSound(){
        this.playSound(EpicFightSounds.CLASH.get(),1.0F,1.0F);
    }

    public float getHurtImpactPercent(DamageSource damageSource){
        return 0.35F;
    }

    public AnimationManager.AnimationAccessor<? extends StaticAnimation> getGuardHitAnimation(DamageSource damageSource){
        //获取随机防御受击动画
        CapabilityItem capabilityItem = this.getHoldingItemCapability(InteractionHand.MAIN_HAND);
        WeaponCategory category = capabilityItem.getWeaponCategory();
        Style style = capabilityItem.getStyle(this);

        if(this.guardHitMotions.containsKey(category)){
            Map<Style, List<AnimationManager.AnimationAccessor<? extends StaticAnimation>>> styleListMap = this.guardHitMotions.get(category);
            if(styleListMap.containsKey(style) || styleListMap.containsKey(CapabilityItem.Styles.COMMON)){
                List<AnimationManager.AnimationAccessor<? extends StaticAnimation>> list = styleListMap.getOrDefault(style, styleListMap.get(CapabilityItem.Styles.COMMON));
                int index = original.getRandom().nextInt(0, list.size());
                return list.get(index);
            }
        }

        return Animations.EMPTY_ANIMATION;
    }

    protected abstract void setWeaponMotions();

    protected CECombatBehaviors.Builder<MobPatch<?>> getCustomWeaponMotionBuilder() {
        CapabilityItem itemCap = this.getHoldingItemCapability(InteractionHand.MAIN_HAND);
        if (this.weaponAttackMotions.containsKey(itemCap.getWeaponCategory())) {
            Map<Style, CECombatBehaviors.Builder<MobPatch<?>>> motionByStyle = this.weaponAttackMotions.get(itemCap.getWeaponCategory());
            Style style = itemCap.getStyle(this);
            if (motionByStyle.containsKey(style) || motionByStyle.containsKey(CapabilityItem.Styles.COMMON)) {
                return motionByStyle.getOrDefault(style, motionByStyle.get(CapabilityItem.Styles.COMMON));
            }
        }
        return (original instanceof RangedAttackMob && isHoldingRangedWeapon(original)) ? null : DefaultCombatBehavior.FIST;
    }


    private boolean isHoldingRangedWeapon(Mob mob) {
        return isRangedWeapon(mob.getMainHandItem()) || isRangedWeapon(mob.getOffhandItem());
    }

    private static boolean isRangedWeapon(ItemStack stack) {
        return stack.getItem() instanceof ProjectileWeaponItem;
    }

    protected void setAIAsInfantry() {
        CECombatBehaviors.Builder<MobPatch<?>> builder = this.getCustomWeaponMotionBuilder();
        if(builder != null) {
            this.original.goalSelector.addGoal(0, new CEAnimationAttackGoal<>(this, builder.build()));
            this.original.goalSelector.addGoal(1, new CommonChasingGoal(this, attackRadius, this.chasingSpeed));
        }

    }

    @Override
    public void updateMotion(boolean considerInaction) {
        if (this.original.getHealth() <= 0.0F) {
            this.currentLivingMotion = LivingMotions.DEATH;
        }
        else if (this.state.inaction() && considerInaction) {
            this.currentLivingMotion = LivingMotions.IDLE;
        }
        else if (this.original.getVehicle() != null) {
            this.currentLivingMotion = LivingMotions.MOUNT;
        }
        else if (!(this.original.getDeltaMovement().y < -0.55) && !this.isAirborneState()) {
            if (this.original.walkAnimation.speed() > 0.08F && this.original.walkAnimation.speed() <= 0.55) {
                this.currentLivingMotion = LivingMotions.WALK;
            }
            else if (this.original.walkAnimation.speed() > 0.55) {
                if (this.original.isAggressive()) {
                    this.currentLivingMotion = LivingMotions.CHASE;
                }
                else {
                    this.currentLivingMotion = LivingMotions.RUN;
                }
            }
            else {
                this.currentLivingMotion = LivingMotions.IDLE;
            }
        }
        else {
            this.currentLivingMotion = LivingMotions.FALL;
        }

        UseAnim useAction = this.original.getItemInHand(this.original.getUsedItemHand()).getUseAnimation();
        if (this.getClientAnimator().getCompositeLayer(Layer.Priority.MIDDLE).animationPlayer.getRealAnimation().get().isReboundAnimation()) {
            this.currentLivingMotion = LivingMotions.SHOT;
        }
        else if (this.original.isUsingItem()) {
            if (useAction == UseAnim.CROSSBOW){
                this.currentLivingMotion = LivingMotions.RELOAD;
            }
            else {
                this.currentLivingMotion = LivingMotions.AIM;
            }
        } else {
            if (CrossbowItem.isCharged(this.original.getMainHandItem())){
                this.currentLivingMotion = LivingMotions.AIM;
            }
        }

        this.currentCompositeMotion = this.currentLivingMotion;
    }

    @Override
    public void updateHeldItem(CapabilityItem fromCap, CapabilityItem toCap, ItemStack from, ItemStack to, InteractionHand hand) {
        if(fromCap.getWeaponCategory() != toCap.getWeaponCategory()) {
            this.initAI();
        }
        this.modifyLivingMotionByCurrentItem(false);

        if (hand == InteractionHand.OFF_HAND) {
            if (!from.isEmpty()) {
                from.getAttributeModifiers(EquipmentSlot.MAINHAND).get(Attributes.ATTACK_SPEED).forEach(attributeModifier -> {
                    AttributeInstance instance = this.original.getAttribute(EpicFightAttributes.OFFHAND_ATTACK_SPEED.get());
                    if (instance != null && attributeModifier != null) {
                        instance.removeModifier(attributeModifier);
                    }
                });
            }

            if (!fromCap.isEmpty()) {
                fromCap.getAttributeModifiers(EquipmentSlot.MAINHAND, this).get(Attributes.ATTACK_SPEED).forEach(mod -> {
                    AttributeInstance atkSpeed = this.original.getAttribute(EpicFightAttributes.OFFHAND_ATTACK_SPEED.get());
                    if (atkSpeed != null && mod != null) {
                        atkSpeed.removeModifier(mod);
                    }
                });

                fromCap.getAttributeModifiers(EquipmentSlot.MAINHAND, this).get(EpicFightAttributes.ARMOR_NEGATION.get()).forEach(mod -> {
                    AttributeInstance armorNeg = this.original.getAttribute(EpicFightAttributes.OFFHAND_ARMOR_NEGATION.get());
                    if (armorNeg != null && mod != null) {
                        armorNeg.removeModifier(mod);
                    }
                });

                fromCap.getAttributeModifiers(EquipmentSlot.MAINHAND, this).get(EpicFightAttributes.IMPACT.get()).forEach(mod -> {
                    AttributeInstance impact = this.original.getAttribute(EpicFightAttributes.OFFHAND_IMPACT.get());
                    if (impact != null && mod != null) {
                        impact.removeModifier(mod);
                    }
                });

                fromCap.getAttributeModifiers(EquipmentSlot.MAINHAND, this).get(EpicFightAttributes.MAX_STRIKES.get()).forEach(mod -> {
                    AttributeInstance maxStrikes = this.original.getAttribute(EpicFightAttributes.OFFHAND_MAX_STRIKES.get());
                    if (maxStrikes != null && mod != null) {
                        maxStrikes.removeModifier(mod);
                    }
                });
            }

            if (!to.isEmpty()) {
                to.getAttributeModifiers(EquipmentSlot.MAINHAND).get(Attributes.ATTACK_SPEED).forEach(mod -> {
                    AttributeInstance atkSpeed = this.original.getAttribute(EpicFightAttributes.OFFHAND_ATTACK_SPEED.get());
                    if (atkSpeed != null && mod != null) {
                        atkSpeed.addTransientModifier(mod);
                    }
                });
            }

            if (!toCap.isEmpty()) {
                toCap.getAttributeModifiers(EquipmentSlot.MAINHAND, this).get(Attributes.ATTACK_SPEED).forEach(mod -> {
                    AttributeInstance atkSpeed = this.original.getAttribute(EpicFightAttributes.OFFHAND_ATTACK_SPEED.get());
                    if (atkSpeed != null && mod != null) {
                        atkSpeed.addTransientModifier(mod);
                    }
                });

                toCap.getAttributeModifiers(EquipmentSlot.MAINHAND, this).get(EpicFightAttributes.ARMOR_NEGATION.get()).forEach(mod -> {
                    AttributeInstance armorNeg = this.original.getAttribute(EpicFightAttributes.OFFHAND_ARMOR_NEGATION.get());
                    if (armorNeg != null && mod != null) {
                        armorNeg.addTransientModifier(mod);
                    }
                });

                toCap.getAttributeModifiers(EquipmentSlot.MAINHAND, this).get(EpicFightAttributes.IMPACT.get()).forEach(mod -> {
                    AttributeInstance impact = this.original.getAttribute(EpicFightAttributes.OFFHAND_IMPACT.get());
                    if (impact != null && mod != null) {
                        impact.addTransientModifier(mod);
                    }
                });

                toCap.getAttributeModifiers(EquipmentSlot.MAINHAND, this).get(EpicFightAttributes.MAX_STRIKES.get()).forEach(mod -> {
                    AttributeInstance maxStrikes = this.original.getAttribute(EpicFightAttributes.OFFHAND_MAX_STRIKES.get());
                    if (maxStrikes != null && mod != null) {
                        maxStrikes.addTransientModifier(mod);
                    }
                });
            }
        }
    }

    public void modifyLivingMotionByCurrentItem() {
        modifyLivingMotionByCurrentItem(true);
    }

    public void modifyLivingMotionByCurrentItem(boolean forceChange) {
        Map<LivingMotion, AssetAccessor<? extends StaticAnimation>> oldLivingAnimations = this.getAnimator().getLivingAnimations();
        Map<LivingMotion, AssetAccessor<? extends StaticAnimation>> newLivingAnimations = Maps.newHashMap();

        original.getItemInHand(InteractionHand.MAIN_HAND);
        CapabilityItem mainHandCap = this.getHoldingItemCapability(InteractionHand.MAIN_HAND);
        CapabilityItem offHandCap = this.getAdvancedHoldingItemCapability(InteractionHand.OFF_HAND);

        Map<LivingMotion, AssetAccessor<? extends StaticAnimation>> livingMotionModifiers = new HashMap<>(mainHandCap.getLivingMotionModifier(this, InteractionHand.MAIN_HAND));
        livingMotionModifiers.putAll(offHandCap.getLivingMotionModifier(this, InteractionHand.OFF_HAND));

        boolean hasChange = false;

        for (Map.Entry<LivingMotion, AssetAccessor<? extends StaticAnimation>> entry : livingMotionModifiers.entrySet()) {
            AssetAccessor<? extends StaticAnimation> animation = entry.getValue();

            if (!oldLivingAnimations.containsKey(entry.getKey())) {
                hasChange = true;
            } else if (oldLivingAnimations.get(entry.getKey()) != animation) {
                hasChange = true;
            }

            newLivingAnimations.put(entry.getKey(), animation);
        }

        if (this.weaponLivingMotions.containsKey(mainHandCap.getWeaponCategory())) {
            Map<Style, Set<Pair<LivingMotion, AnimationManager.AnimationAccessor<? extends StaticAnimation>>>> byStyle = this.weaponLivingMotions.get(mainHandCap.getWeaponCategory());
            Style style = mainHandCap.getStyle(this);

            if (byStyle.containsKey(style) || byStyle.containsKey(CapabilityItem.Styles.COMMON)) {
                Set<Pair<LivingMotion, AnimationManager.AnimationAccessor<? extends StaticAnimation>>> animModifierSet = byStyle.getOrDefault(style, byStyle.get(CapabilityItem.Styles.COMMON));

                for (Pair<LivingMotion, AnimationManager.AnimationAccessor<? extends StaticAnimation>> pair : animModifierSet) {
                    newLivingAnimations.put(pair.getFirst(), pair.getSecond());
                }
            }
        }

        if (!hasChange) {
            for (LivingMotion oldLivingMotion : oldLivingAnimations.keySet()) {
                if (!newLivingAnimations.containsKey(oldLivingMotion)) {
                    hasChange = true;
                    break;
                }
            }
        }

        if (hasChange || forceChange) {
            this.getAnimator().resetLivingAnimations();
            oldLivingAnimations.forEach(this.getAnimator()::addLivingAnimation);
            newLivingAnimations.forEach(this.getAnimator()::addLivingAnimation);
            if(!isLogicalClient()) {
                SPChangeLivingMotion msg = new SPChangeLivingMotion(this.original.getId());
                msg.putEntries(newLivingAnimations.entrySet());
                EpicFightNetworkManager.sendToAllPlayerTrackingThisEntity(msg, this.original);
            }
        }

    }


    @Override
    public boolean applyStun(StunType stunType, float stunTime) {
        if(CEPatchUtils.getStaminaStatus(this) == StaminaStatus.RECOVER){
            return false;
        }
        if (stunType == StunType.NEUTRALIZE && (CEPatchUtils.getStamina(this) != 0 || CEPatchUtils.getStaminaStatus(this) != StaminaStatus.COMMON)) {
            stunType = StunType.LONG;
        }
        boolean applied = super.applyStun(stunType, stunTime);
        if (applied) {
            CECombatBehaviors<?> combatBehaviors = BehaviorUtils.getCECombatBehaviors(this);
            if(combatBehaviors != null){
                combatBehaviors.executeGlobeStunEvent(this, stunType);

                CEAnimationAttackGoal<?> goal = BehaviorUtils.getCEAnimationAttackGoal(this.original);
                if(goal != null){
                    if(stunType != StunType.NONE){
                        goal.interruptByStun(stunType);
                    }
                }
            }
        }
        return applied;
    }



    public static boolean canStun(LivingEntity original, StunType stunType) {
        if(original.hasEffect(CEMobEffects.FULL_STUN_IMMUNITY.get())){
            return false;
        }
        else if(original.hasEffect(CEMobEffects.HIGH_STUN_IMMUNITY.get()) && stunType != StunType.NEUTRALIZE){
            return false;
        }
        else if(original.hasEffect(CEMobEffects.MIDDLE_STUN_IMMUNITY.get()) &&
                stunType != StunType.NEUTRALIZE && stunType != StunType.FALL){
            return false;
        }
        else if(original.hasEffect(CEMobEffects.NORMAL_STUN_IMMUNITY.get()) &&
                stunType != StunType.NEUTRALIZE && stunType != StunType.KNOCKDOWN && stunType != StunType.FALL){
            return false;
        }
        return true;
    }

    @Override
    public AnimationManager.AnimationAccessor<? extends StaticAnimation> getHitAnimation(StunType stunType) {
        switch (stunType) {
            case LONG -> {
                return Animations.BIPED_HIT_LONG;
            }
            case SHORT, HOLD -> {
                return Animations.BIPED_HIT_SHORT;
            }
            case KNOCKDOWN -> {
                return Animations.BIPED_KNOCKDOWN;
            }
            case FALL -> {
                return Animations.BIPED_LANDING;
            }
            case NEUTRALIZE -> {
                return Animations.BIPED_COMMON_NEUTRALIZED;
            }
            default -> {
                return null;
            }
        }
    }
}
