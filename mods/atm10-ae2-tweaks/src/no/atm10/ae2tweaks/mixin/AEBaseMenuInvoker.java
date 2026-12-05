package no.atm10.ae2tweaks.mixin;

import appeng.api.networking.security.IActionHost;
import appeng.menu.AEBaseMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = AEBaseMenu.class, remap = false)
public interface AEBaseMenuInvoker {
    @Invoker("registerClientAction")
    void atm10$registerClientAction(String name, Runnable callback);

    @Invoker("sendClientAction")
    void atm10$sendClientAction(String name);

    @Invoker("getActionHost")
    IActionHost atm10$getActionHost();
}
