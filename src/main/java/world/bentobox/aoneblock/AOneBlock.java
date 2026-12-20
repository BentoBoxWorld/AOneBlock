package world.bentobox.aoneblock;

import java.io.IOException;
import java.util.Optional;
import java.util.Objects;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.World.Environment;
import org.bukkit.WorldCreator;
import org.bukkit.entity.SpawnCategory;
import org.bukkit.generator.ChunkGenerator;
import org.eclipse.jdt.annotation.NonNull;
import org.eclipse.jdt.annotation.Nullable;

import world.bentobox.aoneblock.commands.admin.AdminCommand;
import world.bentobox.aoneblock.commands.island.PlayerCommand;
import world.bentobox.aoneblock.dataobjects.OneBlockIslands;
import world.bentobox.aoneblock.generators.ChunkGeneratorWorld;
import world.bentobox.aoneblock.listeners.BlockListener;
import world.bentobox.aoneblock.listeners.FinaleListener;
import world.bentobox.aoneblock.listeners.BlockProtect;
import world.bentobox.aoneblock.listeners.BossBarListener;
import world.bentobox.aoneblock.listeners.HoloListener;
import world.bentobox.aoneblock.listeners.InfoListener;
import world.bentobox.aoneblock.listeners.CraftEngineListener;
import world.bentobox.aoneblock.listeners.ItemsAdderListener;
import world.bentobox.aoneblock.listeners.JoinLeaveListener;
import world.bentobox.aoneblock.listeners.NexoListener;
import world.bentobox.aoneblock.listeners.NoBlockHandler;
import world.bentobox.aoneblock.listeners.StartSafetyListener;
import world.bentobox.aoneblock.oneblocks.OneBlockCustomBlockCreator;
import world.bentobox.aoneblock.oneblocks.OneBlocksManager;
import world.bentobox.aoneblock.oneblocks.customblock.CraftEngineCustomBlock;
import world.bentobox.aoneblock.oneblocks.customblock.ItemsAdderCustomBlock;
import world.bentobox.aoneblock.oneblocks.customblock.NexoCustomBlock;
import world.bentobox.aoneblock.requests.IslandStatsHandler;
import world.bentobox.aoneblock.requests.LocationStatsHandler;
import world.bentobox.bentobox.api.addons.GameModeAddon;
import world.bentobox.bentobox.api.configuration.Config;
import world.bentobox.bentobox.api.configuration.WorldSettings;
import world.bentobox.bentobox.api.flags.Flag;
import world.bentobox.bentobox.api.flags.Flag.Mode;
import world.bentobox.bentobox.api.flags.Flag.Type;
import world.bentobox.bentobox.database.objects.Island;
import world.bentobox.bentobox.managers.RanksManager;

/**
 * Main OneBlock class - provides an island minigame in the sky
 *
 * @author tastybento
 */
public class AOneBlock extends GameModeAddon {

    /** Suffix for the nether world */
    private static final String NETHER = "_nether";
    /** Suffix for the end world */
    private static final String THE_END = "_the_end";
    /** Whether ItemsAdder is present on the server */
    private boolean hasItemsAdder = false;
    /** Whether Nexo is present on the server */
    private boolean hasNexo = false;
    /** Whether CraftEngine is present on the server */
    private boolean hasCraftEngine = false;

    /** The addon settings */
    private Settings settings;
    /** The custom chunk generator for OneBlock worlds */
    private ChunkGeneratorWorld chunkGenerator;
    /** The configuration object for settings */
    private final Config<Settings> configObject = new Config<>(this, Settings.class);
    /** The listener for block-related events */
    private BlockListener blockListener;
    /** The manager for OneBlock phases and blocks */
    private OneBlocksManager oneBlockManager;
    /** The placeholder manager for AOneBlock */
    private AOneBlockPlaceholders phManager;
    /** The listener for hologram-related events */
    private HoloListener holoListener;

    /**
     * Flag to enable or disable start safety for players.
     */
    public final Flag START_SAFETY = new Flag.Builder("START_SAFETY", Material.BAMBOO_BLOCK)
            .mode(Mode.BASIC)
            .type(Type.WORLD_SETTING)
            .listener(new StartSafetyListener(this))
            .defaultSetting(false)
            .setGameMode(this)
            .build();
    /** The listener for the boss bar */
    private final BossBarListener bossBar = new BossBarListener(this);
    /**
     * Flag to enable or disable the OneBlock boss bar.
     */
    public final Flag ONEBLOCK_BOSSBAR = new Flag.Builder("ONEBLOCK_BOSSBAR", Material.DRAGON_HEAD)
            .mode(Mode.BASIC)
            .type(Type.SETTING)
            .listener(bossBar)
            .defaultSetting(true)
            .setGameMode(this)
            .build();
    /**
     * Flag to enable or disable the OneBlock action bar.
     */
    public final Flag ONEBLOCK_ACTIONBAR = new Flag.Builder("ONEBLOCK_ACTIONBAR", Material.IRON_BARS)
            .mode(Mode.BASIC)
            .type(Type.SETTING)
            .listener(bossBar)
            .defaultSetting(true)
            .setGameMode(this)
            .build();
    /**
     * Flag to set who can break the magic block. It applies instead of BREAK_BLOCKS, see
     * {@link #getBreakFlag(Location)}.
     */
    public final Flag MAGIC_BLOCK = new Flag.Builder("MAGIC_BLOCK", Material.GRASS_BLOCK)
            .mode(Mode.BASIC)
            .type(Type.PROTECTION)
            .defaultRank(RanksManager.COOP_RANK)
            .setGameMode(this)
            .build();

    /**
     * Tells BentoBox that the magic block has a flag of its own, so that ranks that cannot
     * break other blocks can still be allowed to break it.
     * <p>
     * This overrides a method of GameModeAddon that BentoBox has from 3.26.1. There is no
     * Override annotation so that the addon still builds and runs with earlier versions,
     * where players need BREAK_BLOCKS as well.
     *
     * @param location location of the block
     * @return MAGIC_BLOCK for a magic block, otherwise empty
     */
    public Optional<Flag> getBreakFlag(@NonNull Location location) {
        if (!inWorld(location)) {
            return Optional.empty();
        }
        return getIslands().getIslandAt(location).filter(i -> location.equals(i.getCenter())).map(i -> MAGIC_BLOCK);
    }

    @Override
    public void onLoad() {
        // Check if ItemsAdder exists, if yes register listener
        if (Bukkit.getPluginManager().getPlugin("ItemsAdder") != null) {
            registerListener(new ItemsAdderListener(this));
            OneBlockCustomBlockCreator.register(ItemsAdderCustomBlock::fromId);
            OneBlockCustomBlockCreator.register("itemsadder", ItemsAdderCustomBlock::fromMap);
            hasItemsAdder = true;
        }
        // Check if Nexo exists, if yes register listener
        if (Bukkit.getPluginManager().getPlugin("Nexo") != null) {
            registerListener(new NexoListener(this));
            OneBlockCustomBlockCreator.register(NexoCustomBlock::fromId);
            OneBlockCustomBlockCreator.register("nexo", NexoCustomBlock::fromMap);
            hasNexo = true;
        }
        // Check if CraftEngine exists, if yes register listener
        if (Bukkit.getPluginManager().getPlugin("CraftEngine") != null) {
            registerListener(new CraftEngineListener(this));
            OneBlockCustomBlockCreator.register(CraftEngineCustomBlock::fromId);
            OneBlockCustomBlockCreator.register("craftengine", CraftEngineCustomBlock::fromMap);
            hasCraftEngine = true;
        }
        // Save the default config from config.yml
        saveDefaultConfig();
        // Load settings from config.yml. This will check if there are any issues with
        // it too.
        if (loadSettings()) {
            // Chunk generator
            chunkGenerator = settings.isUseOwnGenerator() ? null : new ChunkGeneratorWorld(this);
            // Register commands
            playerCommand = new PlayerCommand(this);
            adminCommand = new AdminCommand(this);
            // Register flag with BentoBox
            // Register protection flag with BentoBox
            getPlugin().getFlagsManager().registerFlag(this, START_SAFETY);
            // Bossbar
            if (getSettings().isBossBar()) {
                getPlugin().getFlagsManager().registerFlag(this, this.ONEBLOCK_BOSSBAR);
            }
            // Actionbar
            if (getSettings().isActionBar()) {
                getPlugin().getFlagsManager().registerFlag(this, this.ONEBLOCK_ACTIONBAR);
            }
            // Magic Block protection
            getPlugin().getFlagsManager().registerFlag(this, this.MAGIC_BLOCK);
        }
    }

    /**
     * Loads the settings from the config file.
     * @return true if settings were loaded successfully, false otherwise.
     */
    private boolean loadSettings() {
        // Load settings again to get worlds
        settings = configObject.loadConfigObject();
        if (settings == null) {
            // Disable
            logError("AOneBlock settings could not load! Addon disabled.");
            setState(State.DISABLED);
            return false;
        } else {
            // Save the settings
            configObject.saveConfigObject(settings);
        }
        return true;
    }

    @Override
    public void onEnable() {
        // Initialize the OneBlock manager
        oneBlockManager = new OneBlocksManager(this);
        // Load phase data
        if (loadData()) {
            // Failed to load - don't register anything
            return;
        }
        // Initialize and register listeners
        blockListener = new BlockListener(this);
        registerListener(blockListener);
        registerListener(blockListener.getFinaleListener());
        registerListener(new NoBlockHandler(this));
        registerListener(new BlockProtect(this));
        registerListener(new JoinLeaveListener(this));
        registerListener(new InfoListener(this));
        // Note: bossBar is registered as a listener by the FlagsManager when the
        // ONEBLOCK_BOSSBAR or ONEBLOCK_ACTIONBAR flag is registered in onLoad, so it
        // must not be registered here too or events would be handled twice
        // Register placeholders
        phManager = new AOneBlockPlaceholders(this, getPlugin().getPlaceholdersManager());

        // Register request handlers
        registerRequestHandler(new IslandStatsHandler(this));
        registerRequestHandler(new LocationStatsHandler(this));

        // Register Holograms
        holoListener = new HoloListener(this);
        registerListener(holoListener);
    }

    /**
     * Load phase data from oneblock.yml.
     * @return true if there was an error, false otherwise.
     */
    public boolean loadData() {
        if (oneBlockManager == null) {
            // oneBlockManager is not yet initialized (addon not fully enabled)
            return false;
        }
        try {
            oneBlockManager.loadPhases();
        } catch (IOException e) {
            // Disable the addon if phase data cannot be loaded
            logError("AOneBlock settings could not load (oneblock.yml error)! Addon disabled.");
            logError(e.getMessage());
            setState(State.DISABLED);
            return true;
        }
        return false;
    }

    @Override
    public void onDisable() {
        // Save cache. This must be a direct write, not a queued one: the server disables this
        // Pladdon before BentoBox, so anything queued here depends on BentoBox draining it later.
        if (blockListener != null) {
            blockListener.saveCacheNow();
        }

        // Remove any bosses
        if (blockListener != null) {
            blockListener.getFinaleListener().onDisable();
        }

        // Clear holograms
        if (holoListener != null) {
            holoListener.onDisable();
        }
    }

    @Override
    public void onReload() {
        // save cache
        blockListener.saveCache();
        // Reload settings and phase data
        if (loadSettings()) {
            log("Reloaded AOneBlock settings");
            loadData();
        }
    }

    /**
     * @return the settings
     */
    public Settings getSettings() {
        return settings;
    }

    @Override
    public void createWorlds() {
        String worldName = settings.getWorldName().toLowerCase();
        if (getServer().getWorld(worldName) == null) {
            log("Creating AOneBlock world ...");
        }

        // Create the world if it does not exist
        islandWorld = getWorld(worldName, World.Environment.NORMAL, chunkGenerator);
        // Make the nether if it does not exist
        if (settings.isNetherGenerate()) {
            if (getServer().getWorld(worldName + NETHER) == null) {
                log("Creating AOneBlock's Nether...");
            }
            netherWorld = settings.isNetherIslands() ? getWorld(worldName, World.Environment.NETHER, chunkGenerator)
                    : getWorld(worldName, World.Environment.NETHER, null);
        }
        // Make the end if it does not exist
        if (settings.isEndGenerate()) {
            if (getServer().getWorld(worldName + THE_END) == null) {
                log("Creating AOneBlock's End World...");
            }
            endWorld = settings.isEndIslands() ? getWorld(worldName, World.Environment.THE_END, chunkGenerator)
                    : getWorld(worldName, World.Environment.THE_END, null);
        }
    }

    /**
     * Gets a world or generates a new world if it does not exist
     *
     * @param worldName2      - the overworld name
     * @param env             - the environment
     * @param chunkGenerator2 - the chunk generator. If <tt>null</tt> then the
     *                        generator will not be specified
     * @return world loaded or generated
     */
    private World getWorld(String worldName2, Environment env, ChunkGeneratorWorld chunkGenerator2) {
        // Set world name
        worldName2 = env.equals(World.Environment.NETHER) ? worldName2 + NETHER : worldName2;
        worldName2 = env.equals(World.Environment.THE_END) ? worldName2 + THE_END : worldName2;
        WorldCreator wc = WorldCreator.name(worldName2).environment(env);
        // Use custom generator if configured, otherwise default
        World w = settings.isUseOwnGenerator() ? wc.createWorld() : wc.generator(chunkGenerator2).createWorld();
        // Set spawn rates
        if (w != null) {
            setSpawnRates(w);
        }
        return w;

    }

    /**
     * Sets the spawn rates for a given world based on the addon's settings.
     * @param w The world to set spawn rates for.
     */
    private void setSpawnRates(World w) {
        if (getSettings().getSpawnLimitMonsters() > 0) {
            w.setSpawnLimit(SpawnCategory.MONSTER, getSettings().getSpawnLimitMonsters());
        }
        if (getSettings().getSpawnLimitAmbient() > 0) {
            w.setSpawnLimit(SpawnCategory.AMBIENT, getSettings().getSpawnLimitAmbient());
        }
        if (getSettings().getSpawnLimitAnimals() > 0) {
            w.setSpawnLimit(SpawnCategory.ANIMAL, getSettings().getSpawnLimitAnimals());
        }
        if (getSettings().getSpawnLimitWaterAnimals() > 0) {
            w.setSpawnLimit(SpawnCategory.WATER_ANIMAL, getSettings().getSpawnLimitWaterAnimals());
        }
        if (getSettings().getTicksPerAnimalSpawns() > 0) {
            w.setTicksPerSpawns(SpawnCategory.ANIMAL, getSettings().getTicksPerAnimalSpawns());
        }
        if (getSettings().getTicksPerMonsterSpawns() > 0) {
            w.setTicksPerSpawns(SpawnCategory.MONSTER, getSettings().getTicksPerMonsterSpawns());
        }

    }

    @Override
    public WorldSettings getWorldSettings() {
        return getSettings();
    }

    @Override
    public @Nullable ChunkGenerator getDefaultWorldGenerator(String worldName, String id) {
        return chunkGenerator;
    }

    @Override
    public void saveWorldSettings() {
        if (settings != null) {
            configObject.saveConfigObject(settings);
        }
    }

    @Override
    public void saveDefaultConfig() {
        super.saveDefaultConfig();
        // Save default phases panel
        this.saveResource("panels/phases_panel.yml", false);
    }

    /*
     * (non-Javadoc)
     * 
     * @see world.bentobox.bentobox.api.addons.Addon#allLoaded()
     */
    @Override
    public void allLoaded() {
        // save settings. This will occur after all addons have loaded
        this.saveWorldSettings();
    }

    /**
     * @param i - island
     * @return one block island data
     */
    @NonNull
    public OneBlockIslands getOneBlocksIsland(@NonNull Island i) {
        return blockListener.getIsland(Objects.requireNonNull(i));
    }

    /**
     * @return The OneBlock manager.
     */
    public OneBlocksManager getOneBlockManager() {
        return oneBlockManager;
    }

    /**
     * @return the blockListener
     */
    public BlockListener getBlockListener() {
        return blockListener;
    }

    /**
     * @return the listener that runs phase finales
     */
    public FinaleListener getFinaleListener() {
        return blockListener == null ? null : blockListener.getFinaleListener();
    }

    /**
     * Get the placeholder manager
     *
     * @return the phManager
     */
    public AOneBlockPlaceholders getPlaceholdersManager() {
        return phManager;
    }

    /**
     * @return the holoListener
     */
    public HoloListener getHoloListener() {
        return holoListener;
    }

    /**
     * @return true if ItemsAdder is on the server
     */
    public boolean hasItemsAdder() {
        return hasItemsAdder;
    }

    /**
     * @return true if Nexo is on the server
     */
    public boolean hasNexo() {
        return hasNexo;
    }

    /**
     * @return true if CraftEngine is on the server
     */
    public boolean hasCraftEngine() {
        return hasCraftEngine;
    }

    /**
     * Set the addon's world. Used only for testing.
     * @param world world
     */
    public void setIslandWorld(World world) {
        this.islandWorld = world;

    }

    /**
     * Sets the addon's settings. Used only for testing.
     * @param settings The settings to set.
     */
    public void setSettings(Settings settings) {
        this.settings = settings;
    }

    /**
     * @return the bossBar
     */
    public BossBarListener getBossBar() {
        return bossBar;
    }

}
