package torcherino.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import torcherino.TorcherinoImpl;
import torcherino.api.TorcherinoAPI;
import torcherino.platform.PlatformUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;

public class Config {
    private static final Logger LOGGER = LogManager.getLogger("torcherino-config");
    private static final int MIN_RANDOM_TICK_RATE = 1;
    private static final int MAX_RANDOM_TICK_RATE = 4096;

    public static Config INSTANCE;

    // The options are described in createDefaultFile. None of them may be a final field with a constant value:
    // the compiler copies such a value into the code that reads it, and the file is then ignored.
    public int random_tick_rate = 4;
    public boolean log_placement = PlatformUtils.getInstance().isDedicatedServer();
    private ResourceLocation[] blacklisted_blocks = new ResourceLocation[]{};
    private ResourceLocation[] blacklisted_blockentities = new ResourceLocation[]{};
    private Tier[] tiers = new Tier[]{new Tier("normal", 4, 4, 1), new Tier("compressed", 36, 4, 1), new Tier("double_compressed", 324, 4, 1)};
    public String online_mode = "";

    public static void initialize() {
        Path file = PlatformUtils.getInstance().getConfigPath();
        if (Files.exists(file)) {
            INSTANCE = read(file);
        } else {
            INSTANCE = new Config();
            try {
                Files.createDirectories(file.getParent());
                Files.writeString(file, createDefaultFile(INSTANCE.log_placement), StandardOpenOption.CREATE_NEW);
            } catch (IOException e) {
                LOGGER.warn("Failed to save the default config to {}.", file, e);
            }
        }
        INSTANCE.onConfigLoaded();
    }

    /**
     * Stops the game if the file can't be used. Starting with the default tiers instead would drop the blocks of any
     * custom tier, and Minecraft would then delete them from the world.
     */
    private static Config read(Path file) {
        Gson gson = new GsonBuilder().registerTypeAdapter(ResourceLocation.class, new ResourceLocation.Serializer()).create();
        try (var reader = Files.newBufferedReader(file)) {
            Config config = gson.fromJson(reader, Config.class);
            if (config == null) {
                throw new IllegalArgumentException("the file is empty");
            }
            config.validate();
            return config;
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("TorchRedux can't use its config file " + file + ": " + e.getMessage()
                    + ". Fix that entry, or delete the file to get the default settings back. Deleting it also removes custom tiers.", e);
        }
    }

    private void validate() {
        if (blacklisted_blocks == null) {
            blacklisted_blocks = new ResourceLocation[]{};
        }
        if (blacklisted_blockentities == null) {
            blacklisted_blockentities = new ResourceLocation[]{};
        }
        if (tiers == null) {
            throw new IllegalArgumentException("tiers has no value");
        }
        for (Tier tier : tiers) {
            if (tier == null || tier.name == null || !ResourceLocation.isValidPath(tier.name)) {
                throw new IllegalArgumentException("every tier needs a name made of a-z, 0-9 and _");
            }
        }
    }

    private void onConfigLoaded() {
        int configuredRate = random_tick_rate;
        random_tick_rate = Mth.clamp(configuredRate, MIN_RANDOM_TICK_RATE, MAX_RANDOM_TICK_RATE);
        if (random_tick_rate != configuredRate) {
            LOGGER.warn("random_tick_rate is {}, but it must be from {} to {}. Using {}.",
                    configuredRate, MIN_RANDOM_TICK_RATE, MAX_RANDOM_TICK_RATE, random_tick_rate);
        }
        String configuredMode = online_mode == null ? "" : online_mode;
        online_mode = configuredMode.toUpperCase(Locale.ROOT);
        if (!(online_mode.equals("ONLINE") || online_mode.equals("RESTART"))) {
            if (!online_mode.isEmpty()) {
                LOGGER.warn("online_mode is \"{}\", but it must be \"ONLINE\", \"RESTART\" or \"\". Using \"\".", configuredMode);
            }
            online_mode = "";
        }
        for (Tier tier : tiers) {
            ((TorcherinoImpl) TorcherinoAPI.INSTANCE).registerTier(new ResourceLocation("torcherino", tier.name), tier.max_speed, tier.xz_range, tier.y_range);
        }
    }

    /** Call this once every mod has registered its blocks. Before that, only vanilla ids are known. */
    public void applyBlacklists() {
        for (ResourceLocation id : blacklisted_blocks) {
            TorcherinoAPI.INSTANCE.blacklistBlock(id);
        }
        for (ResourceLocation id : blacklisted_blockentities) {
            TorcherinoAPI.INSTANCE.blacklistBlockEntity(id);
        }
    }

    private static String createDefaultFile(boolean logPlacement) {
        return """
                // TorchRedux settings. Restart the game or server after changing them.
                {
                  // How strongly torches speed up crops, saplings and everything else that grows by random ticks.
                  // 1 to 4096. Higher is faster. Machines and furnaces are not affected.
                  "random_tick_rate": 4,

                  // Write a line to the log when someone places a torch: who, which one and where.
                  // Starts as true on a dedicated server and false in single player.
                  "log_placement": %s,

                  // Blocks that torches never speed up, for example ["minecraft:wheat", "minecraft:furnace"].
                  // Blocks from other mods work too.
                  "blacklisted_blocks": [],

                  // The same for block entities, for example ["minecraft:furnace", "minecraft:mob_spawner"].
                  "blacklisted_blockentities": [],

                  // The torch tiers. max_speed 4 means up to 400%%. xz_range 4 reaches 4 blocks to each side (9x9),
                  // y_range 1 reaches 1 block up and down.
                  // Removing or renaming a tier deletes its placed torches from the world.
                  "tiers": [
                    { "name": "normal", "max_speed": 4, "xz_range": 4, "y_range": 1 },
                    { "name": "compressed", "max_speed": 36, "xz_range": 4, "y_range": 1 },
                    { "name": "double_compressed", "max_speed": 324, "xz_range": 4, "y_range": 1 }
                  ],

                  // When torches run:
                  //   ""        always
                  //   "ONLINE"  only while the player who placed them is online
                  //   "RESTART" once that player has joined since the last server start
                  // Torches placed while this was "" have no owner, so they stop under the other two until placed again.
                  "online_mode": ""
                }
                """.formatted(logPlacement);
    }

    // todo: does gson support records?
    static class Tier {
        final String name;
        final int max_speed;
        final int xz_range;
        final int y_range;

        Tier(String name, int max_speed, int xz_range, int y_range) {
            this.name = name;
            this.max_speed = max_speed;
            this.xz_range = xz_range;
            this.y_range = y_range;
        }
    }
}
