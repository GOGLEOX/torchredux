package torcherino.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import torcherino.Torcherino;
import torcherino.api.TorcherinoAPI;
import torcherino.config.Config;
import torcherino.network.OpenScreenMessage;
import torcherino.network.S2CTierSyncMessage;
import torcherino.network.ValueUpdateMessage;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;

public final class NetworkUtilsImpl implements NetworkUtils {
    private static final double EXTRA_REACH = 4.0;
    private final HashSet<String> allowedUuids = new HashSet<>();
    private final Map<UUID, GlobalPos> openedTorches = new HashMap<>();

    public static NetworkUtilsImpl getInstance() {
        // The game uses the service instance, so logins have to be recorded on that one too.
        return (NetworkUtilsImpl) Services.NETWORK;
    }

    public void initialize() {
        NeoForge.EVENT_BUS.addListener(this::playerLoggedIn);
        NeoForge.EVENT_BUS.addListener(this::playerLoggedOut);
        NeoForge.EVENT_BUS.addListener(this::serverStopped);
    }

    private void playerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            allowedUuids.add(player.getStringUUID());
            S2CTierSyncMessage message = new S2CTierSyncMessage(TorcherinoAPI.INSTANCE.getTiers());
            PacketDistributor.PLAYER.with(player).send(message);
        }
    }

    private void playerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            openedTorches.remove(player.getUUID());
            if (Config.INSTANCE.online_mode.equals("ONLINE")) {
                allowedUuids.remove(player.getStringUUID());
            }
        }
    }

    private void serverStopped(ServerStoppedEvent event) {
        allowedUuids.clear();
        openedTorches.clear();
    }

    /**
     * A client can send any position it likes. Only the torch this player last opened counts, because opening it
     * went through the normal right-click that claim and protection mods can refuse.
     */
    public boolean mayEdit(Player player, BlockPos pos) {
        return !player.isSpectator()
                && GlobalPos.of(player.level().dimension(), pos).equals(openedTorches.get(player.getUUID()))
                && player.canReach(pos, EXTRA_REACH);
    }

    @Override
    public void c2s_updateTorcherinoValues(BlockPos pos, int xRange, int zRange, int yRange, int speed, int redstoneMode) {
        ValueUpdateMessage message = new ValueUpdateMessage(pos, xRange, zRange, yRange, speed, redstoneMode);
        PacketDistributor.SERVER.noArg().send(message);
    }

    @Override
    public void s2c_openTorcherinoScreen(ServerPlayer player, BlockPos pos, Component name, int xRange, int zRange, int yRange, int speed, int redstoneMode) {
        openedTorches.put(player.getUUID(), GlobalPos.of(player.level().dimension(), pos.immutable()));
        PacketDistributor.PLAYER.with(player).send(new OpenScreenMessage(pos, name.getString(), xRange, zRange, yRange, speed, redstoneMode));
    }

    @Override
    public boolean s_isPlayerOnline(String uuid) {
        return allowedUuids.contains(uuid);
    }
}
