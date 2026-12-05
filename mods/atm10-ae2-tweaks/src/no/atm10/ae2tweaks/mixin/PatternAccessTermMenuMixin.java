package no.atm10.ae2tweaks.mixin;

import appeng.api.implementations.blockentities.PatternContainerGroup;
import appeng.api.stacks.AEItemKey;
import appeng.core.definitions.AEBlocks;
import appeng.menu.implementations.PatternAccessTermMenu;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ItemLike;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Shift-clicking a crafting pattern in AE2's (and ae2wtlib's wireless) pattern access terminal only targets
 * providers grouped under a plain Molecular Assembler, and gives up when several groups match. ExtendedAE's own
 * terminal also accepts its Assembler Matrix and Extended Molecular Assembler and fills the first free slot;
 * this applies the same rules to the base terminal.
 */
@Mixin(value = PatternAccessTermMenu.class, remap = false)
public abstract class PatternAccessTermMenuMixin {
    @Unique
    private static final Logger ATM10$LOG = LoggerFactory.getLogger("atm10_ae2tweaks");
    @Unique
    private static final Set<ResourceLocation> ATM10$EXTRA_ASSEMBLERS = Set.of(
            ResourceLocation.fromNamespaceAndPath("extendedae", "assembler_matrix_pattern"),
            ResourceLocation.fromNamespaceAndPath("extendedae", "ex_molecular_assembler"));

    @Inject(method = "quickMovePattern", at = @At("HEAD"))
    private void atm10$logQuickMove(ServerPlayer player, int clickedSlot, List<Long> targets, CallbackInfo ci) {
        ATM10$LOG.info("Pattern shift-click by {} in {}: slot {}, {} visible containers",
                player.getGameProfile().getName(), getClass().getSimpleName(), clickedSlot, targets.size());
    }

    @Redirect(method = "quickMovePattern",
            at = @At(value = "INVOKE", target = "Lappeng/api/stacks/AEItemKey;is(Lnet/minecraft/world/level/ItemLike;)Z"))
    private boolean atm10$isAssemblerIcon(AEItemKey icon, ItemLike molecularAssembler) {
        return icon.is(molecularAssembler) || atm10$isExtraAssembler(icon);
    }

    /** Crafting patterns work the same in every assembler group, so only ambiguity among processing groups blocks the move. */
    @Redirect(method = "quickMovePattern", at = @At(value = "INVOKE", target = "Ljava/util/stream/Stream;count()J"))
    private long atm10$countDistinctGroups(Stream<PatternContainerGroup> distinctGroups) {
        List<PatternContainerGroup> groups = distinctGroups.toList();
        boolean allAssemblers = !groups.isEmpty() && groups.stream().allMatch(PatternAccessTermMenuMixin::atm10$isAssemblerGroup);
        ATM10$LOG.info("Pattern shift-click candidate groups: {} -> {}",
                groups.stream().map(group -> group.icon() == null ? "none" : group.icon().getId().toString()).toList(),
                groups.isEmpty() ? "no matching provider" : allAssemblers || groups.size() == 1 ? "insert" : "ambiguous, not moved");
        return allAssemblers ? 1 : groups.size();
    }

    @Unique
    private static boolean atm10$isAssemblerGroup(PatternContainerGroup group) {
        AEItemKey icon = group.icon();
        return icon != null && (icon.is(AEBlocks.MOLECULAR_ASSEMBLER) || atm10$isExtraAssembler(icon));
    }

    @Unique
    private static boolean atm10$isExtraAssembler(AEItemKey icon) {
        return ATM10$EXTRA_ASSEMBLERS.contains(icon.getId());
    }
}
