package torcherino.network;

import com.mojang.logging.LogUtils;
import net.neoforged.neoforge.network.handling.PlayPayloadContext;
import org.slf4j.Logger;
import torcherino.Torcherino;
import torcherino.block.entity.TorcherinoBlockEntity;
import torcherino.platform.NetworkUtilsImpl;

public class ServerPayloadHandler {
    private static final ServerPayloadHandler INSTANCE = new ServerPayloadHandler();
    private static final Logger LOGGER = LogUtils.getLogger();

    public static ServerPayloadHandler getInstance() {
        return INSTANCE;
    }

    public static void handleValueUpdate(final ValueUpdateMessage message, PlayPayloadContext context) {
        context.player().ifPresent(player -> context.workHandler().execute(() -> {
            if (!NetworkUtilsImpl.getInstance().mayEdit(player, message.pos())) {
                LOGGER.debug("Ignored torch settings from {} for {}, which they have not opened or cannot reach.", player.getName().getString(), message.pos());
                return;
            }
            if (player.level().getBlockEntity(message.pos()) instanceof TorcherinoBlockEntity blockEntity
                    && !blockEntity.readClientData(message.xRange(), message.zRange(), message.yRange(), message.speed(), message.redstoneMode())) {
                LOGGER.error("Data received from {} ({}) is invalid.", player.getName().getString(), player.getStringUUID());
            }
        }));
    }
}
