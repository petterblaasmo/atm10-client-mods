package no.atm10.perf.mixin;

import appeng.api.config.Actionable;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * AE2 asks every storage bus "do you already hold this item?" (a simulated extract of 1) for each item type it
 * inserts, and the item-handler facade answers by scanning every slot. On large inventories such as Functional
 * Storage controllers this dominates the tick during bulk transfers.
 *
 * <p>Simulated extracts on large handlers now only visit slots indexed for the requested item. The index is rebuilt
 * once per server tick and extended when this facade inserts into a slot. Every candidate slot is still verified by
 * AE2's own extractFromHandler, so the index can only miss slots changed by other mods within the same tick, never
 * report items that are not there. Real (MODULATE) extracts keep AE2's full scan.
 */
@Mixin(targets = "appeng.me.storage.ExternalStorageFacade$ItemHandlerFacade", remap = false)
public abstract class ItemHandlerFacadeMixin {

    @Unique
    private static final int ATM10PERF_MIN_INDEXED_SLOTS = 64;

    @Shadow
    @Final
    private IItemHandler handler;

    @Unique
    private final Map<Item, IntList> atm10perf$slotsByItem = new IdentityHashMap<>();

    @Unique
    private int atm10perf$indexedTick = -1;

    @Unique
    private int atm10perf$indexedSlotCount = -1;

    @Shadow
    private static int extractFromHandler(IItemHandler handler, int slot, AEItemKey itemKey, int maxExtract,
            Actionable actionable) {
        throw new AssertionError();
    }

    @Inject(method = "extractExternal", at = @At("HEAD"), cancellable = true, require = 0)
    private void atm10perf$indexedSimulatedExtract(AEKey what, int amount, Actionable mode,
            CallbackInfoReturnable<Integer> cir) {
        if (mode != Actionable.SIMULATE || !(what instanceof AEItemKey itemKey)) {
            return;
        }
        int slotCount = handler.getSlots();
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (slotCount < ATM10PERF_MIN_INDEXED_SLOTS || server == null) {
            return;
        }
        int tick = server.getTickCount();
        if (tick != atm10perf$indexedTick || slotCount != atm10perf$indexedSlotCount) {
            atm10perf$rebuildIndex(slotCount, tick);
        }

        IntList candidates = atm10perf$slotsByItem.get(itemKey.getItem());
        int extracted = 0;
        if (candidates != null) {
            for (int i = 0; i < candidates.size() && extracted < amount; i++) {
                extracted += extractFromHandler(handler, candidates.getInt(i), itemKey, amount - extracted, mode);
            }
        }
        cir.setReturnValue(extracted);
    }

    @Redirect(
            method = "insertExternal",
            at = @At(value = "INVOKE",
                    target = "Lnet/neoforged/neoforge/items/IItemHandler;insertItem(ILnet/minecraft/world/item/ItemStack;Z)Lnet/minecraft/world/item/ItemStack;"),
            require = 0)
    private ItemStack atm10perf$recordInsertedSlot(IItemHandler target, int slot, ItemStack stack, boolean simulate) {
        ItemStack remaining = target.insertItem(slot, stack, simulate);
        if (!simulate && atm10perf$indexedTick != -1 && remaining.getCount() < stack.getCount()) {
            IntList slots = atm10perf$slotsByItem.computeIfAbsent(stack.getItem(), item -> new IntArrayList());
            if (!slots.contains(slot)) {
                slots.add(slot);
            }
        }
        return remaining;
    }

    @Unique
    private void atm10perf$rebuildIndex(int slotCount, int tick) {
        atm10perf$slotsByItem.clear();
        for (int slot = 0; slot < slotCount; slot++) {
            ItemStack stack = handler.getStackInSlot(slot);
            if (!stack.isEmpty()) {
                atm10perf$slotsByItem.computeIfAbsent(stack.getItem(), item -> new IntArrayList()).add(slot);
            }
        }
        atm10perf$indexedTick = tick;
        atm10perf$indexedSlotCount = slotCount;
    }
}
