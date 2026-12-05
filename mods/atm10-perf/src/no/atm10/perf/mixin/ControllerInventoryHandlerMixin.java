package no.atm10.perf.mixin;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Functional Storage validates every controller slot access with a linear List.contains over all
 * connected drawers, which makes a full slot scan (as done by AE2 storage buses) O(n^2).
 * ConnectedDrawers replaces its handler list on every rebuild and only appends to it while
 * rebuilding, so an identity set keyed on the list instance and its size is an exact substitute.
 */
@Mixin(targets = "com.buuz135.functionalstorage.inventory.ControllerInventoryHandler", remap = false)
public abstract class ControllerInventoryHandlerMixin {

    @Unique
    private List<?> atm10perf$indexedHandlers;

    @Unique
    private int atm10perf$indexedSize = -1;

    @Unique
    private Set<Object> atm10perf$handlerIndex = Collections.emptySet();

    @Redirect(
            method = {"getStackInSlot", "insertItem", "extractItem"},
            at = @At(value = "INVOKE", target = "Ljava/util/List;contains(Ljava/lang/Object;)Z"),
            require = 0)
    private boolean atm10perf$containsHandler(List<?> handlers, Object handler) {
        if (handlers != atm10perf$indexedHandlers || handlers.size() != atm10perf$indexedSize) {
            Set<Object> index = Collections.newSetFromMap(new IdentityHashMap<>(handlers.size() * 2));
            index.addAll(handlers);
            atm10perf$handlerIndex = index;
            atm10perf$indexedHandlers = handlers;
            atm10perf$indexedSize = handlers.size();
        }
        return atm10perf$handlerIndex.contains(handler);
    }
}
