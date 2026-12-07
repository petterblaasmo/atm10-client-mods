package no.atm10.updatecheck;

import java.io.IOException;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineLabel;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class UpdateScreen extends Screen {
    private static final int BUTTON_WIDTH = 150;
    private static final int BUTTON_HEIGHT = 20;
    private static final int BUTTON_GAP = 8;
    private static final int LINE_HEIGHT = 10;
    private static final int TEXT_MARGIN = 40;
    private static final int TITLE_COLOR = 0xFFFFFF;
    private static final int TEXT_COLOR = 0xD0D0D0;

    private final Screen parent;
    private final PendingUpdate update;
    private MultiLineLabel message = MultiLineLabel.EMPTY;
    private Component error;

    UpdateScreen(Screen parent, PendingUpdate update) {
        super(Component.literal("ATM10 server mods update"));
        this.parent = parent;
        this.update = update;
    }

    @Override
    protected void init() {
        message = MultiLineLabel.create(font, body(), width - 2 * TEXT_MARGIN);
        int buttonsY = textTop() + (message.getLineCount() + 2) * LINE_HEIGHT;
        int left = width / 2 - BUTTON_WIDTH - BUTTON_GAP / 2;
        addRenderableWidget(update.backgroundUpdaterInstalled()
                ? Button.builder(Component.literal("Quit & update"), button -> quitAndUpdate())
                        .bounds(left, buttonsY, BUTTON_WIDTH, BUTTON_HEIGHT).build()
                : Button.builder(Component.literal("Open download page"), button -> Util.getPlatform().openUri(ManifestCheck.RELEASE_PAGE))
                        .bounds(left, buttonsY, BUTTON_WIDTH, BUTTON_HEIGHT).build());
        addRenderableWidget(Button.builder(Component.literal("Later"), button -> onClose())
                .bounds(left + BUTTON_WIDTH + BUTTON_GAP, buttonsY, BUTTON_WIDTH, BUTTON_HEIGHT).build());
    }

    private Component body() {
        String changes = "The server has updated mods: %d to install, %d to remove. You need them to play on the server."
                .formatted(update.installs(), update.removals());
        String howTo = update.backgroundUpdaterInstalled()
                ? "Click Quit & update: the game closes, the ATM10 updater installs the mods within a minute and shows a notification. Then start the game again."
                : "Close the game and run the ATM10 updater (download it from the page below if you don't have it).";
        return Component.literal(changes + "\n\n" + howTo);
    }

    private void quitAndUpdate() {
        try {
            BackgroundUpdater.requestUpdate();
            minecraft.stop();
        } catch (IOException e) {
            UpdateCheck.LOGGER.warn("ATM10 update request failed", e);
            error = Component.literal("Could not start the ATM10 updater. Close the game and run it yourself.")
                    .withStyle(ChatFormatting.RED);
        }
    }

    private int textTop() {
        return height / 4 + 2 * LINE_HEIGHT;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, height / 4, TITLE_COLOR);
        message.renderCentered(graphics, width / 2, textTop(), LINE_HEIGHT, TEXT_COLOR);
        if (error != null) {
            int errorY = textTop() + (message.getLineCount() + 2) * LINE_HEIGHT + BUTTON_HEIGHT + LINE_HEIGHT;
            graphics.drawCenteredString(font, error, width / 2, errorY, TITLE_COLOR);
        }
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
