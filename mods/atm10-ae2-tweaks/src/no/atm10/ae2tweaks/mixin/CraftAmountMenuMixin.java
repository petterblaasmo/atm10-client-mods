package no.atm10.ae2tweaks.mixin;

import appeng.api.networking.IGridNode;
import appeng.api.networking.security.IActionHost;
import appeng.api.stacks.AEKey;
import appeng.menu.AEBaseMenu;
import appeng.menu.me.crafting.CraftAmountMenu;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import no.atm10.ae2tweaks.MaxCraftMenu;
import no.atm10.ae2tweaks.MaxCraftSearch;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = CraftAmountMenu.class, remap = false)
public abstract class CraftAmountMenuMixin implements MaxCraftMenu {
    @Unique
    private static final String ATM10$MAX_ACTION = "atm10_max";

    @Shadow
    private AEKey whatToCraft;

    @Shadow
    public abstract void confirm(int amount, boolean first, boolean second);

    @Inject(method = "<init>", at = @At("TAIL"))
    private void atm10$registerMaxAction(CallbackInfo ci) {
        atm10$invoker().atm10$registerClientAction(ATM10$MAX_ACTION, this::atm10$requestMax);
    }

    @Override
    public void atm10$requestMax() {
        AEBaseMenu menu = (AEBaseMenu) (Object) this;
        if (menu.isClientSide()) {
            atm10$invoker().atm10$sendClientAction(ATM10$MAX_ACTION);
            return;
        }
        if (!(menu.getPlayer() instanceof ServerPlayer player) || whatToCraft == null) {
            return;
        }
        IActionHost host = atm10$invoker().atm10$getActionHost();
        IGridNode node = host == null ? null : host.getActionableNode();
        if (node == null || !node.isActive()) {
            player.displayClientMessage(Component.literal("Max: the terminal is not connected to an active network."), true);
            return;
        }
        var grid = node.getGrid();
        MaxCraftSearch.start(player, grid.getCraftingService(), grid.getStorageService(), menu.getActionSource(),
                whatToCraft, result -> atm10$finish(player, menu, result));
    }

    @Unique
    private void atm10$finish(ServerPlayer player, AEBaseMenu menu, MaxCraftSearch.Result result) {
        if (player.containerMenu != menu) {
            return;
        }
        if (result.amount() > 0) {
            confirm((int) result.amount(), false, false);
        }
        if (!result.complete()) {
            player.displayClientMessage(Component.literal(result.amount() > 0
                    ? "Max: calculation took too long; showing the largest amount verified."
                    : "Max: calculation took too long."), true);
        } else if (result.amount() == 0) {
            player.displayClientMessage(Component.literal("Max: not enough resources to craft any."), true);
        } else if (result.amount() >= MaxCraftSearch.MAX_AMOUNT) {
            player.displayClientMessage(Component.literal("Max: capped at " + MaxCraftSearch.MAX_AMOUNT + "."), true);
        }
    }

    @Unique
    private AEBaseMenuInvoker atm10$invoker() {
        return (AEBaseMenuInvoker) (Object) this;
    }
}
