package net.shelmarow.combat_evolution.execution;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.Tags;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.event.entity.living.*;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import net.shelmarow.combat_evolution.CombatEvolution;
import net.shelmarow.combat_evolution.ai.CEHumanoidPatch;
import net.shelmarow.combat_evolution.ai.attribute.CEAttributes;
import net.shelmarow.combat_evolution.ai.iml.CustomExecuteEntity;
import net.shelmarow.combat_evolution.ai.util.BehaviorUtils;
import net.shelmarow.combat_evolution.api.event.OnExecutionStartEvent;
import net.shelmarow.combat_evolution.config.CECommonConfig;
import net.shelmarow.combat_evolution.damage_source.CEDamageTypeTags;
import net.shelmarow.combat_evolution.enchantment.CEEnchantments;
import net.shelmarow.combat_evolution.effect.CEMobEffects;
import net.shelmarow.combat_evolution.gameassets.CEEntityState;
import net.shelmarow.combat_evolution.mixins.GuardSkillInvoker;
import net.shelmarow.combat_evolution.tickTask.TickTaskManager;
import yesman.epicfight.api.animation.types.DynamicAnimation;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.forgeevent.EntityStunEvent;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.model.armature.HumanoidArmature;
import yesman.epicfight.skill.Skill;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.skill.SkillSlots;
import yesman.epicfight.skill.guard.GuardSkill;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.capabilities.item.Style;
import yesman.epicfight.world.capabilities.item.WeaponCategory;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;
import yesman.epicfight.world.damagesource.StunType;
import yesman.epicfight.world.item.GloveItem;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.Predicate;

@Mod.EventBusSubscriber(modid = CombatEvolution.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class ExecutionHandler {

    //Key：被处决的实体
    //value：处决者
    private static final Map<UUID, UUID> EXECUTION_TARGETS = new HashMap<>();
    public static final float EXECUTION_DISTANCE = 4F;
    public static final float ASSASSINATION_DISTANCE = 2F;
    public static final float ASSASSINATION_ANGLE = 15F;

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        EXECUTION_TARGETS.clear();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingAttack(LivingAttackEvent event) {
        LivingEntity target = event.getEntity();
        Entity source = event.getSource().getEntity();
        if(event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;

        //处决时，双方不受到外部伤害
        if (EXECUTION_TARGETS.containsKey(target.getUUID())) {
            //目标只受到处决来源的伤害
            UUID allowedAttacker = EXECUTION_TARGETS.get(target.getUUID());
            if (source == null || !source.getUUID().equals(allowedAttacker)) {
                event.setCanceled(true);
            }
        }
        else if (EXECUTION_TARGETS.containsValue(target.getUUID())) {
            event.setCanceled(true);
        }

        //处决者只会对目标造成伤害
        if (source instanceof LivingEntity livingEntity) {
            if (EXECUTION_TARGETS.containsValue(livingEntity.getUUID())) {
                if (!EXECUTION_TARGETS.containsKey(target.getUUID())){
                    event.setCanceled(true);
                }
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDamage(LivingDamageEvent event) {
        LivingEntity target = event.getEntity();
        DamageSource damageSource = event.getSource();
        float amount = event.getAmount();

        //根据附魔增加处决伤害
        if(damageSource.is(CEDamageTypeTags.EXECUTION) && damageSource.getEntity() instanceof LivingEntity livingEntity) {
            int level = EnchantmentHelper.getEnchantmentLevel(CEEnchantments.MASSACRE.get(), livingEntity);
            amount *= (1 + level * CECommonConfig.MASSACRE_ENCHANTMENT.get().floatValue());

            //根据属性调整处决伤害
            float damageMultiply = (float) livingEntity.getAttributeValue(CEAttributes.EXECUTION_DAMAGE_MULTIPLY.get());
            amount *= damageMultiply;
        }
        
        //如果处决目标是玩家，根据配置文件调整伤害倍率
        if(damageSource.is(CEDamageTypeTags.EXECUTION) && target instanceof Player){
            amount *= CECommonConfig.EXECUTION_DAMAGE_TO_PLAYER.get().floatValue();
        }

        //处决保护，如果不是最后一击，实体会锁血，防止提前击杀
        if(!damageSource.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && !damageSource.is(CEDamageTypeTags.EXECUTION_FINISHED) && EXECUTION_TARGETS.containsKey(target.getUUID())) {
            float health = target.getHealth();
            if(amount >= health){
                amount = health - 0.01F;
            }
        }

        event.setAmount(amount);

        if(EXECUTION_TARGETS.containsKey(target.getUUID())){
            //目标如果是CE实体则触发回调
            EpicFightCapabilities.getUnparameterizedEntityPatch(target, CEHumanoidPatch.class).ifPresent(targetPatch -> {
                targetPatch.onExecutionHurt(event.getSource() ,damageSource.is(CEDamageTypeTags.EXECUTION_FINISHED), event.getAmount());
            });
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event){
        DamageSource source = event.getSource();
        Entity killer = source.getEntity();
        LivingEntity target = event.getEntity();

        if(source.is(CEDamageTypeTags.EXECUTION_FINISHED) && killer instanceof LivingEntity livingKiller) {

            //玩家获取技能能量
            EpicFightCapabilities.getUnparameterizedEntityPatch(killer, ServerPlayerPatch.class).ifPresent(serverPlayerPatch -> {
                SkillContainer container = serverPlayerPatch.getSkill(SkillSlots.WEAPON_INNATE);
                if(container != null && container.hasSkill()){
                    container.getSkill().setStackSynchronize(container, container.getStack() + 1);
                }
            });

            //处决击杀敌人时，如果有威慑附魔，对周围的敌人施加负面效果
            int level = EnchantmentHelper.getEnchantmentLevel(CEEnchantments.INTIMIDATE.get(), livingKiller);
            if(level > 0){
                List<LivingEntity> targets = livingKiller.level().getEntitiesOfClass(LivingEntity.class, livingKiller.getBoundingBox().inflate(8), living -> {
                    return living.isAlive() &&
                            !living.equals(livingKiller) &&
                            !(living instanceof Player) &&
                            livingKiller.canAttack(living, TargetingConditions.forCombat()) &&
                            (living.getTeam() == null || living.getTeam() != livingKiller.getTeam()) &&
                            living.distanceTo(livingKiller) < 6 * 6;
                });

                for(LivingEntity living : targets){
                    living.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 80, 0));
                    living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 80, 5));
                    EpicFightCapabilities.getUnparameterizedEntityPatch(living, LivingEntityPatch.class).ifPresent(entityPatch -> {
                        EntityStunEvent entityStunEvent = new EntityStunEvent(new EpicFightDamageSource(source), entityPatch, StunType.HOLD);
                        if(!entityStunEvent.isCanceled()){
                            entityPatch.applyStun(StunType.HOLD, 1F);
                        }
                    });
                    Vec3 vec = living.position().subtract(killer.position()).normalize().scale(1.0);
                    living.addDeltaMovement(new Vec3(vec.x, 0, vec.z));
                }
            }
        }
    }

    @SubscribeEvent
    public static void onLivingHeal(LivingHealEvent event){
        //被处决的目标禁止回血
        if(EXECUTION_TARGETS.containsKey(event.getEntity().getUUID())){
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onKnockback(LivingKnockBackEvent event) {
        //取消处决击退
        Entity target = event.getEntity();
        if (EXECUTION_TARGETS.containsKey(target.getUUID())) {
            event.setStrength(0.0F);
        }
    }


    public static void addExecutingTarget(LivingEntity target, LivingEntity executor) {
        EXECUTION_TARGETS.put(target.getUUID(), executor.getUUID());
    }

    public static void removeExecutingTarget(LivingEntity target) {
        EXECUTION_TARGETS.remove(target.getUUID());
    }

    public static boolean isExecutingTarget(LivingEntity executor, LivingEntity target) {
        return EXECUTION_TARGETS.containsKey(target.getUUID()) || EXECUTION_TARGETS.containsKey(executor.getUUID());
    }


    public static boolean tryExecute(ServerPlayer player){
        if(!CECommonConfig.ENABLED_EXECUTION.get()) {
            return false;
        }

        //获取视线上的第一个实体
        LivingEntity target = getEntityLookedAt(player,EXECUTION_DISTANCE);

        if(target != null){

            ServerPlayerPatch playerPatch = EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
            LivingEntityPatch<?> targetPatch = EpicFightCapabilities.getEntityPatch(target, LivingEntityPatch.class);

            //检测是否满足处决的条件
            if(targetPatch != null && playerPatch != null && !playerPatch.getOriginal().isSpectator() && !targetPatch.getOriginal().isSpectator() && playerPatch.isEpicFightMode() && (playerPatch.getEntityState().canUseSkill() || playerPatch.getEntityState().canBasicAttack())) {

                //判断目标是否处于破防状态
                AssetAccessor<? extends StaticAnimation> currentAnimation = Objects.requireNonNull(targetPatch.getAnimator().getPlayerFor(null)).getRealAnimation();
                if (isTargetGuardBreak(currentAnimation, targetPatch) && targetIsInRange(player, target,0, EXECUTION_DISTANCE,180) && canExecute(player, playerPatch, target, targetPatch)) {
                    //获取处决类型
                    ExecutionTypeManager.Type executionType = getExecutionType(playerPatch,targetPatch);
                    //检查是否有足够的空间进行处决,一些处决位移不一样，需要额外调整
                    ExecutionTransform transform = calculateExecutionPosition(player.level(), player, target, executionType.offset());
                    if (transform != null) {
                        OnExecutionStartEvent event = new OnExecutionStartEvent(playerPatch, targetPatch, executionType);
                        if(!MinecraftForge.EVENT_BUS.post(event)){
                            target.setDeltaMovement(Vec3.ZERO);
                            BehaviorUtils.stopCurrentBehavior(target);
                            Vec3 executionPos = transform.position();
                            player.teleportTo(executionPos.x, executionPos.y, executionPos.z);
                            TickTaskManager.addTask(target.getUUID(), new ExecutionTask(player, target,executionType, transform, executionType.totalTick()));
                            return true;
                        }
                    }
                    else{
                        player.displayClientMessage(Component.translatable("text.combat_evolution.not_available_pos").withStyle(ChatFormatting.RED),true);
                    }
                }
            }
        }
        return false;
    }


    //刺杀
    public static boolean tryAssassinate(ServerPlayer player){
        return tryAssassinate(player, null);
    }

    public static boolean tryAssassinate(ServerPlayer player, @Nullable Integer aimedTargetId) {
        if(!CECommonConfig.ENABLED_ASSASSINATION.get()) {
            return false;
        }

        LivingEntity target = getAssassinationTarget(player);

        if (target != null && (aimedTargetId == null || target.getId() == aimedTargetId)) {

            ServerPlayerPatch playerPatch = EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
            LivingEntityPatch<?> targetPatch = EpicFightCapabilities.getEntityPatch(target, LivingEntityPatch.class);

            //检测是否满足处决的条件
            if(targetPatch != null && playerPatch != null && !playerPatch.getOriginal().isSpectator() &&
                    !targetPatch.getOriginal().isSpectator() && playerPatch.isEpicFightMode() &&
                    (playerPatch.getEntityState().canUseSkill() || playerPatch.getEntityState().canBasicAttack())) {

                //刺杀要求执行者位于目标背后，并在刺杀距离内
                if (isBehindTarget(player, target, ASSASSINATION_DISTANCE) && canAssassinate(playerPatch, targetPatch) && canExecute(player, playerPatch, target, targetPatch)) {
                    ExecutionTypeManager.Type executionType = ExecutionTypeManager.getAssassinationType(playerPatch, targetPatch);
                    //检查是否有足够的空间进行处决,一些处决位移不一样，需要额外调整
                    ExecutionTransform transform = calculateExecutionPosition(player.level(), player, target, executionType.offset());
                    if (transform != null) {
                        Vec3 awayFromExecutor = target.position().subtract(transform.position());
                        float targetYaw = (float) (Math.toDegrees(Mth.atan2(awayFromExecutor.z, awayFromExecutor.x)) - 90.0F);
                        transform = new ExecutionTransform(transform.position(), targetYaw);
                        OnExecutionStartEvent event = new OnExecutionStartEvent(playerPatch, targetPatch, executionType);
                        if(!MinecraftForge.EVENT_BUS.post(event)){
                            target.setDeltaMovement(Vec3.ZERO);
                            BehaviorUtils.stopCurrentBehavior(target);
                            Vec3 executionPos = transform.position();
                            player.teleportTo(executionPos.x, executionPos.y, executionPos.z);
                            TickTaskManager.addTask(target.getUUID(), new ExecutionTask(player, target,executionType, transform, executionType.totalTick()));
                            return true;
                        }
                    }
                    else{
                        player.displayClientMessage(Component.translatable("text.combat_evolution.not_available_pos").withStyle(ChatFormatting.RED),true);
                    }
                }
            }
        }
        return false;
    }

    //用于生物/玩家的指令强制执行
    public static boolean entityForceExecute(LivingEntity executor, LivingEntity target, boolean requireGuardBreak){
        if(executor != null && target != null){
            LivingEntityPatch<?> executorPatch = EpicFightCapabilities.getEntityPatch(executor, LivingEntityPatch.class);
            LivingEntityPatch<?> targetPatch = EpicFightCapabilities.getEntityPatch(target, LivingEntityPatch.class);

            if(targetPatch != null && executorPatch != null && !executorPatch.getOriginal().isSpectator() && !targetPatch.getOriginal().isSpectator()) {
                AssetAccessor<? extends StaticAnimation> currentAnimation = Objects.requireNonNull(targetPatch.getAnimator().getPlayerFor(null)).getRealAnimation();
                if ((!requireGuardBreak || isTargetGuardBreak(currentAnimation, targetPatch)) && canExecute(executor, executorPatch, target, targetPatch)) {
                    //获取处决类型
                    ExecutionTypeManager.Type executionType = getExecutionType(executorPatch,targetPatch);
                    //检查是否有足够的空间进行处决,一些处决位移不一样，需要额外调整
                    ExecutionTransform transform = calculateExecutionPosition(executor.level(), executor, target, executionType.offset());
                    if (transform != null) {
                        OnExecutionStartEvent event = new OnExecutionStartEvent(executorPatch, targetPatch, executionType);
                        if(!MinecraftForge.EVENT_BUS.post(event)){
                            //BehaviorUtils.stopCurrentBehavior(executor);
                            BehaviorUtils.stopCurrentBehavior(target);
                            executor.setDeltaMovement(Vec3.ZERO);
                            target.setDeltaMovement(Vec3.ZERO);
                            Vec3 executionPos = transform.position();
                            executor.teleportTo(executionPos.x, executionPos.y, executionPos.z);
                            TickTaskManager.addTask(target.getUUID(), new ExecutionTask(executor, target,executionType, transform, executionType.totalTick()));
                            return true;
                        }
                    }
                    else if(executor instanceof Player player) {
                        player.displayClientMessage(Component.translatable("text.combat_evolution.not_available_pos").withStyle(ChatFormatting.RED),true);
                    }
                }
            }
        }
        return false;
    }

    public static boolean entityForceExecute(LivingEntity executor, LivingEntity target, boolean requireGuardBreak, ExecutionTypeManager.Type executionType){
        if(executor != null && target != null){
            LivingEntityPatch<?> executorPatch = EpicFightCapabilities.getEntityPatch(executor, LivingEntityPatch.class);
            LivingEntityPatch<?> targetPatch = EpicFightCapabilities.getEntityPatch(target, LivingEntityPatch.class);

            if(targetPatch != null && executorPatch != null) {
                AssetAccessor<? extends StaticAnimation> currentAnimation = Objects.requireNonNull(targetPatch.getAnimator().getPlayerFor(null)).getRealAnimation();
                if ((!requireGuardBreak || isTargetGuardBreak(currentAnimation, targetPatch)) && canExecute(executor, executorPatch, target, targetPatch)) {
                    //检查是否有足够的空间进行处决,一些处决位移不一样，需要额外调整
                    ExecutionTransform transform = calculateExecutionPosition(executor.level(), executor, target, executionType.offset());
                    if (transform != null) {
                        OnExecutionStartEvent event = new OnExecutionStartEvent(executorPatch, targetPatch, executionType);
                        if(!MinecraftForge.EVENT_BUS.post(event)){
                            //BehaviorUtils.stopCurrentBehavior(executor);
                            BehaviorUtils.stopCurrentBehavior(target);
                            executor.setDeltaMovement(Vec3.ZERO);
                            target.setDeltaMovement(Vec3.ZERO);
                            Vec3 executionPos = transform.position();
                            executor.teleportTo(executionPos.x, executionPos.y, executionPos.z);
                            TickTaskManager.addTask(target.getUUID(), new ExecutionTask(executor, target,executionType, transform, executionType.totalTick()));
                            return true;
                        }
                    }
                    else if(executor instanceof Player player) {
                        player.displayClientMessage(Component.translatable("text.combat_evolution.not_available_pos").withStyle(ChatFormatting.RED),true);
                    }
                }
            }
        }
        return false;
    }


    public static boolean isTargetGuardBreak(AssetAccessor<? extends StaticAnimation> currentAnimation, LivingEntityPatch<?> targetPatch) {
        return currentAnimation != null && currentAnimation != Animations.EMPTY_ANIMATION &&
                (currentAnimation == targetPatch.getHitAnimation(StunType.NEUTRALIZE) || targetPatch instanceof PlayerPatch<?> targetPlayer && currentAnimation == playerGuardBreakAnimation(targetPlayer));
    }

    public static AssetAccessor<? extends DynamicAnimation> playerGuardBreakAnimation(PlayerPatch<?> playerPatch) {
        SkillContainer skillContainer = playerPatch.getSkill(SkillSlots.GUARD);
        CapabilityItem capabilityItem = playerPatch.getHoldingItemCapability(InteractionHand.MAIN_HAND);
        if(skillContainer != null){
            Skill skill = skillContainer.getSkill();
            if(skill instanceof GuardSkill guardSkill){
                return  ((GuardSkillInvoker) guardSkill).invokeGetGuardMotion(skillContainer,playerPatch,capabilityItem, GuardSkill.BlockType.GUARD_BREAK);
            }
        }
        return null;
    }

    public static ExecutionTypeManager.Type getExecutionType(LivingEntityPatch<?> executorPatch, LivingEntityPatch<?> targetPatch) {
        //寻找是否有对应武器的处决动画
        CapabilityItem capabilityItem = executorPatch.getHoldingItemCapability(InteractionHand.MAIN_HAND);
        Item item = executorPatch.getOriginal().getItemInHand(InteractionHand.MAIN_HAND).getItem();
        WeaponCategory weaponCategory = capabilityItem.getWeaponCategory();
        Style style = capabilityItem.getStyle(executorPatch);

        //寻找物品
        ExecutionTypeManager.Type executionType = ExecutionTypeManager.getExecutionTypeByItem(item, style, executorPatch, targetPatch);

        //如果没有再寻找武器类型
        if(executionType == null){
            executionType = ExecutionTypeManager.getExecutionTypeByCategory(weaponCategory, style, item, executorPatch, targetPatch);
        }

        //优先使用自定义处决实体的动画
        ExecutionTypeManager.Type executionTypeByEntity = ExecutionTypeManager.getExecutionTypeByEntity(targetPatch.getOriginal().getType(), item, style, executorPatch, targetPatch);
        if(executionTypeByEntity == null){
            executionTypeByEntity = ExecutionTypeManager.getExecutionTypeByDatapackEntity(targetPatch.getOriginal().getType());
        }

        if(executionTypeByEntity != null){
            return executionTypeByEntity;
        }
        else if (targetPatch instanceof CustomExecuteEntity customExecuteEntity && customExecuteEntity.canUseCustomType(executorPatch, executionType)) {
            ExecutionTypeManager.Type customType = customExecuteEntity.getExecutionType(executorPatch, executionType);
            if(customType != null){
                return customType;
            }
        }

        return executionType;
    }

    @Nullable
    public static LivingEntity getAssassinationTarget(Player player) {
        Vec3 eye = player.getEyePosition();
        Vec3 view = Vec3.directionFromRotation(player.getXRot(), player.getYRot());
        Vec3 end = eye.add(view.scale(ASSASSINATION_DISTANCE));
        BlockHitResult blockHit = player.level().clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        double closest = blockHit.getType() == HitResult.Type.MISS ? Double.POSITIVE_INFINITY : eye.distanceToSqr(blockHit.getLocation());
        Entity hitEntity = null;

        // 搜索范围仅用于筛选候选，射线必须实际进入命中箱。
        for (Entity entity : player.level().getEntities(player, new AABB(eye, end).inflate(1.0D),
                candidate -> candidate.isPickable() && !candidate.isSpectator())) {
            if (entity.getRootVehicle() == player.getRootVehicle() && !entity.canRiderInteract()) continue;
            Optional<Vec3> hit = entity.getBoundingBox().clip(eye, end);
            if (hit.isEmpty()) continue;

            double distance = eye.distanceToSqr(hit.get());
            if (distance < closest) {
                closest = distance;
                hitEntity = entity;
            }
        }

        Entity owner = hitEntity instanceof PartEntity<?> part ? part.getParent() : hitEntity;
        if (owner instanceof LivingEntity target && target != player && target.isAlive() && !target.isInvulnerable()
                && player.canAttack(target, TargetingConditions.forCombat())) {
            return target;
        }
        return null;
    }

    @Nullable
    public static LivingEntity getAssassinationTarget(Player player, @Nullable HitResult crosshairHit) {
        if (!(crosshairHit instanceof EntityHitResult entityHit)) return null;

        Entity aimedEntity = entityHit.getEntity();
        Entity aimedTarget = aimedEntity instanceof PartEntity<?> part ? part.getParent() : aimedEntity;
        LivingEntity target = getAssassinationTarget(player);
        return target == aimedTarget ? target : null;
    }

    public static LivingEntity getEntityLookedAt(Player player, double maxDistance) {
        Vec3 eyePos = player.getEyePosition(1.0F);
        Vec3 lookVec = player.getViewVector(1.0F);
        Vec3 reachVec = eyePos.add(lookVec.scale(maxDistance));

        AABB aabb = new AABB(eyePos, reachVec).inflate(1.0D);

        LivingEntityPatch<?> executorPatch = EpicFightCapabilities.getEntityPatch(player, LivingEntityPatch.class);
        double closest = maxDistance * maxDistance;
        EntityHitResult entityHit = null;
        Set<LivingEntity> checkedCustomTargets = new HashSet<>();

        //多部件实体使用父实体判断处决资格，但保留部件用于附近实体查询。
        for (Entity entity : player.level().getEntities(player, aabb)) {
            Entity owner = entity instanceof PartEntity<?> part ? part.getParent() : entity;
            if (!(owner instanceof LivingEntity target) || target == player ||
                    !player.canAttack(target, TargetingConditions.forCombat()) || target.isInvulnerable() || !target.isAlive()) {
                continue;
            }

            LivingEntityPatch<?> targetPatch = EpicFightCapabilities.getEntityPatch(target, LivingEntityPatch.class);
            Vec3 customPosition = executorPatch != null && targetPatch instanceof CustomExecuteEntity customTarget
                    ? customTarget.getExecutionPosition(executorPatch, targetPatch) : null;
            AABB targetBox;
            if (customPosition != null) {
                if (!checkedCustomTargets.add(target)) continue;
                //自定义位置作为选中区域的中心，沿用原有的一格视线容差。
                targetBox = new AABB(customPosition, customPosition).inflate(target.getPickRadius() + 1.0D);
            } else {
                targetBox = entity.getBoundingBox().inflate(entity.getPickRadius() + 1.0D);
            }

            Optional<Vec3> hit = targetBox.clip(eyePos, reachVec);
            boolean containsEye = targetBox.contains(eyePos);
            if (!containsEye && hit.isEmpty()) continue;

            Vec3 hitPos = hit.orElse(eyePos);
            double distance = containsEye ? 0.0D : eyePos.distanceToSqr(hitPos);
            if (distance >= closest && !containsEye) continue;
            if (target.getRootVehicle() == player.getRootVehicle() && !target.canRiderInteract() && !containsEye) continue;

            closest = distance;
            entityHit = new EntityHitResult(target, hitPos);
        }

        //如果存在实体
        if (entityHit != null) {
            return getEntityInView(player, eyePos, (LivingEntity) entityHit.getEntity());
        }

        return null;
    }

    @Nullable
    private static Vec3 getCustomExecutionPosition(LivingEntity executor, LivingEntity target) {
        LivingEntityPatch<?> executorPatch = EpicFightCapabilities.getEntityPatch(executor, LivingEntityPatch.class);
        LivingEntityPatch<?> targetPatch = EpicFightCapabilities.getEntityPatch(target, LivingEntityPatch.class);
        return executorPatch != null && targetPatch instanceof CustomExecuteEntity customTarget
                ? customTarget.getExecutionPosition(executorPatch, targetPatch) : null;
    }

    private static Vec3 getExecutionPosition(LivingEntity executor, LivingEntity target) {
        Vec3 customPosition = getCustomExecutionPosition(executor, target);
        return customPosition != null ? customPosition : target.position();
    }

    private static LivingEntity getEntityInView(LivingEntity executor, Vec3 startPos, LivingEntity target) {
        Vec3 customPosition = getCustomExecutionPosition(executor, target);
        Vec3 targetPos = customPosition != null ? customPosition : target.getEyePosition();
        //创建玩家到实体的向量，检测路径上是否存在遮挡
        BlockHitResult blockHit = executor.level().clip(new ClipContext(startPos, targetPos,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE, executor));
        //获取方块距离
        double blockDistanceSqr = blockHit.getType() != HitResult.Type.MISS ? startPos.distanceToSqr(blockHit.getLocation()) : Double.MAX_VALUE;
        //获取实体距离
        double entityDistanceSqr = startPos.distanceToSqr(targetPos);
        //如果实体距离比方块距离短，说明没有遮挡
        if (entityDistanceSqr < blockDistanceSqr && (customPosition != null || blockDistanceSqr - entityDistanceSqr > target.getBoundingBox().minX)) {
            //返回获取的第一个实体
            return target;
        }
        return null;
    }

    @Nullable
    public static EntityHitResult getEntityHitResult(Entity shooter, Vec3 start, Vec3 end, AABB region, Predicate<Entity> filter, double maxDistance, double expandRadius) {
        Level level = shooter.level();
        double closest = maxDistance;
        Entity hitEntity = null;
        Vec3 hitPos = null;

        for (Entity e : level.getEntities(shooter, region, filter)) {
            AABB aabb = e.getBoundingBox().inflate(e.getPickRadius() + expandRadius);

            Optional<Vec3> hit = aabb.clip(start, end);

            if (aabb.contains(start)) {
                if (closest >= 0.0D) {
                    hitEntity = e;
                    hitPos = hit.orElse(start);
                    closest = 0.0D;
                }
            } else if (hit.isPresent()) {
                Vec3 point = hit.get();
                double dist = start.distanceToSqr(point);

                if (dist < closest || closest == 0.0D) {
                    if (e.getRootVehicle() == shooter.getRootVehicle() && !e.canRiderInteract()) {
                        if (closest == 0.0D) {
                            hitEntity = e;
                            hitPos = point;
                        }
                    } else {
                        hitEntity = e;
                        hitPos = point;
                        closest = dist;
                    }
                }
            }
        }

        return hitEntity == null ? null : new EntityHitResult(hitEntity, hitPos);
    }

    public static boolean canExecute(LivingEntity executor, LivingEntityPatch<?> executorPatch, LivingEntity entity, LivingEntityPatch<?> targetPatch) {
        return executor.isAlive() && entity.isAlive() && !isExecutingTarget(executor, entity) && isTargetSupported(executorPatch, targetPatch) && isHoldingWeapon(executor);
    }

    public static boolean canPlayerAssassinate(ServerPlayer executor, LivingEntity target) {
        if (!CECommonConfig.ENABLED_ASSASSINATION.get() || target == null || getAssassinationTarget(executor) != target || target instanceof Player) {
            return false;
        }

        ServerPlayerPatch executorPatch = EpicFightCapabilities.getEntityPatch(executor, ServerPlayerPatch.class);
        LivingEntityPatch<?> targetPatch = EpicFightCapabilities.getEntityPatch(target, LivingEntityPatch.class);
        return executorPatch != null && targetPatch != null
                && !executor.isSpectator() && !target.isSpectator()
                && executorPatch.isEpicFightMode()
                && (executorPatch.getEntityState().canUseSkill() || executorPatch.getEntityState().canBasicAttack())
                && isBehindTarget(executor, target, ASSASSINATION_DISTANCE)
                && canAssassinate(executorPatch, targetPatch)
                && canExecute(executor, executorPatch, target, targetPatch);
    }

    public static boolean canAssassinate(LivingEntityPatch<?> executorPatch, LivingEntityPatch<?> targetPatch) {
        if (targetPatch.getOriginal().hasEffect(CEMobEffects.ASSASSINATION_PROTECTION.get())) {
            return false;
        }

        if(!targetPatch.getEntityState().getState(CEEntityState.CAN_ASSASSINATE)){
            return false;
        }

        if (targetPatch instanceof CustomExecuteEntity customExecuteEntity) {
            return customExecuteEntity.canBeAssassinate(executorPatch, targetPatch);
        }

        LivingEntity target = targetPatch.getOriginal();
        boolean hasNoTarget = !(target instanceof Mob mob) || mob.getTarget() == null;
        return hasNoTarget && !target.getType().is(Tags.EntityTypes.BOSSES);
    }

    public static boolean isHoldingWeapon(LivingEntity executor){
        ItemStack itemInHand = executor.getItemInHand(InteractionHand.MAIN_HAND);
        ResourceLocation itemsKey = ForgeRegistries.ITEMS.getKey(itemInHand.getItem());
        if(itemsKey != null && CECommonConfig.EXECUTION_ITEM_BLACKLIST.get().contains(itemsKey.toString())){
            return false;
        }
        CapabilityItem capabilityItem = EpicFightCapabilities.getItemStackCapability(itemInHand);
        return capabilityItem.getWeaponCategory() != CapabilityItem.WeaponCategories.NOT_WEAPON && (capabilityItem.getWeaponCategory() != CapabilityItem.WeaponCategories.FIST || itemInHand.getItem() instanceof GloveItem);
    }

    public static boolean isTargetSupported(LivingEntityPatch<?> executor, LivingEntityPatch<?> target) {
        if(target instanceof CustomExecuteEntity customExecuteEntity) {
            return customExecuteEntity.canBeExecuted(executor);
        }
        else {
            return target.getArmature() instanceof HumanoidArmature;
        }
    }

    public static boolean targetIsInRange(LivingEntity executor, LivingEntity target, double minDist, double maxDist, double maxAngleDegrees) {
        Vec3 targetPos = getExecutionPosition(executor, target);
        Vec3 playerPos = executor.position();

        double distance = playerPos.distanceTo(targetPos);
        if (distance < minDist || distance > maxDist) return false;

        float yaw = target.getYRot();
        double yawRad = Math.toRadians(yaw);
        Vec3 forward = new Vec3(-Math.sin(yawRad), 0, Math.cos(yawRad)).normalize();
        Vec3 toPlayer = playerPos.subtract(target.position()).normalize();

        double dot = forward.dot(toPlayer);
        double angle = Math.toDegrees(Math.acos(dot));

        return angle <= maxAngleDegrees;
    }

    public static boolean isBehindTarget(LivingEntity executor, LivingEntity target, double maxDistance) {
        Vec3 toExecutor = executor.position().subtract(target.position());
        double horizontalDistanceSqr = toExecutor.horizontalDistanceSqr();
        if (horizontalDistanceSqr == 0.0D || executor.position().distanceToSqr(getExecutionPosition(executor, target)) > maxDistance * maxDistance) {
            return false;
        }

        double yaw = Math.toRadians(target.getYHeadRot());
        double rearDot = (Math.sin(yaw) * toExecutor.x - Math.cos(yaw) * toExecutor.z) / Math.sqrt(horizontalDistanceSqr);
        return rearDot >= Math.cos(Math.toRadians(ASSASSINATION_ANGLE));
    }

    @Nullable
    public static ExecutionTransform calculateExecutionPosition(Level level, LivingEntity executor, LivingEntity target, Vec3 offset) {
        //先查询目标正前方是否可以直接站立
        float yaw = target.getYRot();
        ExecutionTransform executionTransform = findPosAround(level, executor, target, offset, yaw, 360F, 0.5F);

        //如果没找到
        //检测从目标朝向处决者的角度开始，周围360度是否存在可站立地面,先从Y轴相近的位置查询
        if(executionTransform == null) {
            Vec3 executorPos = executor.position();
            Vec3 targetPos = target.position();
            Vec3 deltaVec = executorPos.subtract(targetPos);
            float startAngle = (float) (Math.toDegrees(Mth.atan2(deltaVec.z, deltaVec.x)) - 90.0F);
            float allowedY = 0.5F;
            executionTransform = findPosAround(level, executor, target, offset, startAngle, 12F, allowedY);
            if(executionTransform == null) {
                //如果还是没找到，扩大Y轴范围再次搜索
                allowedY = 0.95F;
                executionTransform = findPosAround(level, executor, target, offset, startAngle, 12F, allowedY);
            }
        }

        return executionTransform;
    }

    @Nullable
    public static ExecutionTransform findPosAround(Level level, LivingEntity executor, LivingEntity target, Vec3 offset, float startAngle, float angleStep, float allowedY) {
        Vec3 executionOrigin = getExecutionPosition(executor, target);
        //部位高度用于选中和遮挡；落脚点以实体脚底高度搜索地面。
        Vec3 standOrigin = new Vec3(executionOrigin.x, target.getY(), executionOrigin.z);
        float yaw;
        double rad;
        double forwardX;
        double forwardZ;
        double rightX;
        double rightZ;
        double offsetX;
        double offsetY;
        double offsetZ;
        Vec3 testPos;
        for (float angleOffset = 0; angleOffset < 360F; angleOffset += angleStep) {
            //目标角度
            yaw = startAngle + angleOffset;
            rad = Math.toRadians(yaw);

            //朝向单位向量
            forwardX = -Math.sin(rad);
            forwardZ = Math.cos(rad);

            //右方单位向量
            rightX = Math.cos(rad);
            rightZ = Math.sin(rad);

            //组合偏移（x=前后, z=左右, y=上下）
            offsetX = forwardX * offset.x + rightX * offset.z;
            offsetY = offset.y;
            offsetZ = forwardZ * offset.x + rightZ * offset.z;

            testPos = standOrigin.add(offsetX, offsetY, offsetZ);
            Vec3 executionPos = canStandHere(level, testPos, executor, target, allowedY);
            //查询到直接返回
            if(executionPos != null) {
                return new ExecutionTransform(executionPos, yaw);
            }
        }
        return null;
    }

    @Nullable
    public static Vec3 canStandHere(Level level, Vec3 pos, LivingEntity executor, LivingEntity target, float allowedY) {

        //根据实体的碰撞箱在目标位置重新构建碰撞检测AABB
        AABB entityBox = executor.getBoundingBox();
        double width = entityBox.getXsize();
        double height = entityBox.getYsize();

        //检查脚下方块是否能够站立
        for (float i = allowedY; i > -allowedY; i -= 0.05F) {
            BlockPos blockPosBelow = BlockPos.containing(pos.x, pos.y + i, pos.z);
            BlockState stateBelow = level.getBlockState(blockPosBelow);
            VoxelShape shapeBelow = stateBelow.getCollisionShape(level, blockPosBelow);
            if(!shapeBelow.isEmpty()) {
                double offsetY = shapeBelow.max(Direction.Axis.Y);
                AABB checkBox = new AABB(
                        pos.x - width / 2.0, blockPosBelow.getY() + offsetY, pos.z - width / 2.0,
                        pos.x + width / 2.0,blockPosBelow.getY() + offsetY + height,pos.z + width / 2.0
                );

                //根据实体的碰撞箱检测是否有足够空间站立
                Vec3 standPos = new Vec3(pos.x, blockPosBelow.getY() + offsetY, pos.z);
                if(level.noCollision(checkBox) && getEntityInView(executor, new Vec3(standPos.x, executor.getEyePosition().y, standPos.z), target) != null){
                    return standPos;
                }
            }
        }

        return null;
    }

    public record ExecutionTransform(Vec3 position, float yaw){}
}
