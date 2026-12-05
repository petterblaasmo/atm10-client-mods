package no.atm10.ae2tweaks.mixin;

import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.me.crafting.CraftAmountScreen;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.widgets.AE2Button;
import appeng.menu.me.crafting.CraftAmountMenu;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import no.atm10.ae2tweaks.MaxCraftMenu;
import no.atm10.ae2tweaks.MaxCraftSearch;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** AE2Button uses AE2's own button sprites, so resource packs that restyle AE2 restyle this button too. */
@Mixin(value = CraftAmountScreen.class, remap = false)
public abstract class CraftAmountScreenMixin extends AEBaseScreen<CraftAmountMenu> {
    @Unique
    private static final Component ATM10$LABEL = Component.literal("Max");
    @Unique
    private static final long ATM10$RETRY_AFTER_MS = MaxCraftSearch.TIMEOUT_MS + 5_000;
    @Unique
    private static final int ATM10$LEFT = 118;
    @Unique
    private static final int ATM10$TOP = 4;
    @Unique
    private static final int ATM10$WIDTH = 30;
    @Unique
    private static final int ATM10$HEIGHT = 14;

    @Unique
    private AE2Button atm10$maxButton;
    @Unique
    private long atm10$requestedAt;

    protected CraftAmountScreenMixin(CraftAmountMenu menu, Inventory inventory, Component title, ScreenStyle style) {
        super(menu, inventory, title, style);
    }

    @Inject(method = "updateBeforeRender", at = @At("TAIL"))
    private void atm10$placeMaxButton(CallbackInfo ci) {
        if (atm10$maxButton == null) {
            atm10$maxButton = new AE2Button(0, 0, ATM10$WIDTH, ATM10$HEIGHT, ATM10$LABEL, button -> atm10$requestMax());
            atm10$maxButton.setTooltip(Tooltip.create(Component.literal("Craft as many as the network can afford")));
        }
        if (!children().contains(atm10$maxButton)) {
            addRenderableWidget(atm10$maxButton);
        }
        atm10$maxButton.setPosition(leftPos + ATM10$LEFT, topPos + ATM10$TOP);
        if (!atm10$maxButton.active && System.currentTimeMillis() - atm10$requestedAt > ATM10$RETRY_AFTER_MS) {
            atm10$maxButton.active = true;
            atm10$maxButton.setMessage(ATM10$LABEL);
        }
    }

    @Unique
    private void atm10$requestMax() {
        atm10$requestedAt = System.currentTimeMillis();
        atm10$maxButton.active = false;
        atm10$maxButton.setMessage(Component.literal("..."));
        ((MaxCraftMenu) menu).atm10$requestMax();
    }
}
