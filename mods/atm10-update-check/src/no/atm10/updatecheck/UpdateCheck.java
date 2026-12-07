package no.atm10.updatecheck;

import com.mojang.logging.LogUtils;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

@Mod(value = UpdateCheck.MOD_ID, dist = Dist.CLIENT)
public final class UpdateCheck {
    public static final String MOD_ID = "atm10_updatecheck";
    static final Logger LOGGER = LogUtils.getLogger();

    private final CompletableFuture<Optional<PendingUpdate>> check =
            CompletableFuture.supplyAsync(UpdateCheck::findPendingUpdate);
    private boolean prompted;

    public UpdateCheck() {
        NeoForge.EVENT_BUS.addListener(this::onClientTick);
    }

    private static Optional<PendingUpdate> findPendingUpdate() {
        try {
            Optional<PendingUpdate> pending = ManifestCheck.findPendingUpdate(FMLPaths.GAMEDIR.get());
            LOGGER.info("ATM10 server mods: {}", pending.map(PendingUpdate::describe).orElse("up to date"));
            return pending;
        } catch (Exception | LinkageError e) {
            LOGGER.warn("ATM10 update check failed", e);
            return Optional.empty();
        }
    }

    private void onClientTick(ClientTickEvent.Post event) {
        if (prompted || !check.isDone()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof TitleScreen titleScreen) {
            prompted = true;
            check.join().ifPresent(pending -> minecraft.setScreen(new UpdateScreen(titleScreen, pending)));
        }
    }
}
