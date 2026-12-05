package no.atm10.ae2tweaks.mixin;

import appeng.api.networking.crafting.CalculationStrategy;
import appeng.api.networking.crafting.CraftingSubmitErrorCode;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingRequester;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.crafting.ICraftingSubmitResult;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.menu.me.crafting.CraftConfirmMenu;
import java.util.concurrent.Future;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A craft plan is a snapshot of the network. When automation uses some of a planned ingredient before
 * Start is pressed, AE2 fails with "Some ingredients could not be extracted from the network" and players
 * have to spam Start. Instead, plan the same amount again from the current stock and start it as soon as
 * it is ready. If the full amount can no longer be made, AE2 shows the new plan with its missing items.
 */
@Mixin(value = CraftConfirmMenu.class, remap = false)
public abstract class CraftConfirmMenuMixin {
    @Unique
    private static final int ATM10$MAX_REPLANS = 3;

    @Unique
    private int atm10$replans;

    @Unique
    private boolean atm10$startWhenPlanned;

    @Unique
    private boolean atm10$startedByReplan;

    @Unique
    private ICraftingSubmitResult atm10$lastSubmit;

    @Shadow
    private AEKey whatToCraft;

    @Shadow
    private int amount;

    @Shadow
    private Future<ICraftingPlan> job;

    @Shadow
    public abstract boolean planJob(AEKey what, int amount, CalculationStrategy strategy);

    @Shadow
    public abstract void setAutoStart(boolean autoStart);

    @Inject(method = "planJob", at = @At("HEAD"))
    private void atm10$forgetPendingStart(AEKey what, int amount, CalculationStrategy strategy, CallbackInfoReturnable<Boolean> cir) {
        atm10$startWhenPlanned = false;
    }

    @Inject(method = "broadcastChanges", at = @At("HEAD"))
    private void atm10$startReplannedJob(CallbackInfo ci) {
        if (!atm10$startWhenPlanned || job == null || !job.isDone()) {
            return;
        }
        atm10$startWhenPlanned = false;
        try {
            if (!job.get().simulation()) {
                atm10$startedByReplan = true;
                setAutoStart(true);
            }
        } catch (Exception e) {
            // AE2 reads the same future right after this and reports the failure itself.
        }
    }

    @Inject(method = "startJob", at = @At("HEAD"))
    private void atm10$trackStart(CallbackInfo ci) {
        atm10$lastSubmit = null;
        if (!atm10$startedByReplan) {
            atm10$replans = 0;
        }
        atm10$startedByReplan = false;
    }

    @Redirect(method = "startJob", at = @At(value = "INVOKE",
            target = "Lappeng/api/networking/crafting/ICraftingService;submitJob(Lappeng/api/networking/crafting/ICraftingPlan;Lappeng/api/networking/crafting/ICraftingRequester;Lappeng/api/networking/crafting/ICraftingCPU;ZLappeng/api/networking/security/IActionSource;)Lappeng/api/networking/crafting/ICraftingSubmitResult;"))
    private ICraftingSubmitResult atm10$captureSubmit(ICraftingService service, ICraftingPlan plan, ICraftingRequester requester,
            ICraftingCPU cpu, boolean prioritizePower, IActionSource src) {
        atm10$lastSubmit = service.submitJob(plan, requester, cpu, prioritizePower, src);
        return atm10$lastSubmit;
    }

    @Inject(method = "startJob", at = @At("TAIL"))
    private void atm10$replanOnMissingIngredient(CallbackInfo ci) {
        ICraftingSubmitResult result = atm10$lastSubmit;
        atm10$lastSubmit = null;
        if (result == null || result.successful() || result.errorCode() != CraftingSubmitErrorCode.MISSING_INGREDIENT
                || whatToCraft == null || atm10$replans >= ATM10$MAX_REPLANS) {
            return;
        }
        atm10$replans++;
        if (planJob(whatToCraft, amount, CalculationStrategy.REPORT_MISSING_ITEMS)) {
            atm10$startWhenPlanned = true;
        }
    }
}
