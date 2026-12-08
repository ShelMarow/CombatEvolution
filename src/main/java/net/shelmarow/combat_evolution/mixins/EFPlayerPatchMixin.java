package net.shelmarow.combat_evolution.mixins;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;

@Mixin(value = PlayerPatch.class, remap = false)
public abstract class EFPlayerPatchMixin {
    @ModifyVariable(method = "serverTick", at = @At("STORE"), index = 4)
    private float combatEvolution$recoverStaminaAtReducedRate(float regeneration) {
        if (!(regeneration > 0.0F && regeneration < 1.0F)) {
            return regeneration;
        }

        PlayerPatch<?> patch = (PlayerPatch<?>) (Object) this;
        float stamina = patch.getStamina();
        float maximum = patch.getMaxStamina();
        if (patch.getStaminaRegenAwaitTicks() <= 0 && stamina < maximum) {
            float ratio = stamina / (maximum - stamina * 0.5F);
            float staminaFactor = 1.0F + (float) Math.pow(ratio, 2);
            patch.setStamina(stamina + maximum * 0.01F * staminaFactor * regeneration);
        }

        return 0.0F;
    }
}
