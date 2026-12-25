package team.shit.sandboxrollback.client;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class RollbackScreen extends Screen {
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("HH-mm-ss");

    public RollbackScreen() {
        super(Component.literal("Sandbox Rollback"));
    }

    @Override
    protected void init() {
        int center = this.width / 2;
        int y = Math.max(40, this.height / 2 - 110);
        String name = "save-" + LocalDateTime.now().format(STAMP);
        addButton("Save Checkpoint", center, y, btn -> ClientUi.sendCommand("rollback save " + name));
        addButton("Load Last Checkpoint", center, y + 28,
                btn -> ClientUi.sendCommand("rollback load latest force"));
        addButton("Rewind 30 Seconds", center, y + 56,
                btn -> ClientUi.sendCommand("rollback time 30s force"));
        addButton("Rewind Before Death (10s)", center, y + 84,
                btn -> ClientUi.sendCommand("rollback death 10 force"));
        addButton("Undo Last Rollback", center, y + 112,
                btn -> ClientUi.sendCommand("rollback undo"));
        addButton("Status", center, y + 140,
                btn -> ClientUi.sendCommand("rollback status"));
        addButton("Done", center, y + 176, btn -> ClientUi.openScreen(null));
    }

    private void addButton(String label, int center, int y, Button.OnPress action) {
        this.addRenderableWidget(Button.builder(Component.literal(label), action)
                .bounds(center - 110, y, 220, 22).build());
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return true;
    }
}
