package world.bentobox.aoneblock.listeners;

import java.util.HashMap;
import java.util.Map;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Display.Billboard;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;
import org.eclipse.jdt.annotation.NonNull;

import world.bentobox.aoneblock.AOneBlock;
import world.bentobox.bentobox.util.Util;
import world.bentobox.aoneblock.dataobjects.OneBlockIslands;
import world.bentobox.aoneblock.oneblocks.OneBlockPhase;
import world.bentobox.bentobox.api.events.island.IslandDeleteEvent;
import world.bentobox.bentobox.api.user.User;
import world.bentobox.bentobox.database.objects.Island;

/**
 * Handles Holographic elements
 */
public class HoloListener implements Listener {
    private final AOneBlock addon;
    /**
     * Hologram locations that are currently meant to be showing, mapped to a token that identifies
     * the hologram that was put there. A scheduled removal only fires if the token still matches,
     * so an old timer can't remove a newer hologram early.
     */
    private final Map<Location, Integer> activeHolograms;
    private int nextToken;
    private static final Vector DEFAULT_OFFSET = new Vector(0.5, 1.1, 0.5);
    /**
     * Marks text displays made by this listener so stale ones can be recognised after a restart.
     */
    static final NamespacedKey HOLOGRAM_KEY = NamespacedKey.fromString("aoneblock:hologram");

    /**
     * @param addon - OneBlock
     */
    public HoloListener(@NonNull AOneBlock addon) {
        this.addon = addon;
        this.activeHolograms = new HashMap<>();
    }

    /**
     * Handles the event when an island is deleted.
     * Removes the associated hologram.
     *
     * @param e the IslandDeleteEvent
     */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onDeletedIsland(IslandDeleteEvent e) {
        removeHologramAt(e.getIsland());
    }

    /**
     * Clears all cached holograms and removes their entities.
     * Called when disabling
     */
    public void onDisable() {
        Map.copyOf(activeHolograms).keySet().forEach(this::cleanupHologram);
        activeHolograms.clear();
    }

    /**
     * Sets up the hologram for a specific island.
     * If it's a new island, sets the starting hologram line.
     *
     * @param island the island to set up
     * @param is the OneBlockIslands data object
     * @param newIsland whether this is a new island
     */
    protected void setUp(@NonNull Island island, @NonNull OneBlockIslands is, boolean newIsland) {
        if (!addon.getSettings().isUseHolograms() || island.getOwner() == null) {
            return;
        }

        if (newIsland) {
            String startingText = User.getInstance(island.getOwner())
                .getTranslation("aoneblock.island.starting-hologram");
            is.setHologram(startingText == null ? "" : startingText);
        }
        updateHologram(island, is.getHologram());
    }

    /**
     * Processes the phase change for an island and updates its hologram.
     *
     * @param i the island
     * @param is the OneBlockIslands data object
     * @param phase the current OneBlockPhase
     */
    protected void process(@NonNull Island i, @NonNull OneBlockIslands is, @NonNull OneBlockPhase phase) {
        String holoText = phase.getHologramLine(is.getBlockNumber());
        is.setHologram(holoText == null ? "" : holoText);
        if (is.getHologram().isBlank()) {
            removeStaleHologram(i);
        } else {
            updateHologram(i, is.getHologram());
        }
    }

    /**
     * Removes a hologram that should have expired but is still there. The scheduled removal can
     * fail: if the chunk was unloaded when it ran, its entities may not have been loaded yet, and
     * if the server stopped before it ran, it never runs at all. As the hologram is persistent it
     * would then stay forever. This is called whenever the magic block is broken, when the chunk
     * and its entities are certainly loaded, so any leftover is cleared then.
     *
     * @param island the island
     */
    private void removeStaleHologram(@NonNull Island island) {
        if (!addon.getSettings().isUseHolograms() || addon.getSettings().getHologramDuration() <= 0
                || island.getWorld() == null) {
            // With no duration, holograms are meant to stay until replaced
            return;
        }
        Location pos = getHologramLocation(island);
        if (!activeHolograms.containsKey(pos)) {
            cleanupHologram(pos);
        }
    }

    /**
     * Removes holograms that were left behind when their chunk loads again, e.g. after a restart.
     * Only holograms made by this addon are touched, and only if they are not meant to be showing.
     *
     * @param e the EntitiesLoadEvent
     */
    @EventHandler(priority = EventPriority.NORMAL)
    public void onEntitiesLoad(EntitiesLoadEvent e) {
        if (!addon.getSettings().isUseHolograms() || addon.getSettings().getHologramDuration() <= 0
                || !addon.inWorld(e.getWorld())) {
            return;
        }
        e.getEntities().stream().filter(en -> en.getType() == EntityType.TEXT_DISPLAY)
        .filter(en -> en.getPersistentDataContainer().has(HOLOGRAM_KEY, PersistentDataType.BYTE))
        .filter(en -> addon.getIslands().getIslandAt(en.getLocation())
                .map(this::getHologramLocation)
                .filter(activeHolograms::containsKey)
                .isEmpty())
        .forEach(Entity::remove);
    }

    /**
     * Updates the hologram lines for the given island.
     * Handles creation, updating, and scheduled deletion of holograms.
     *
     * @param island the island to update
     * @param text the text to display
     */
    private void updateHologram(Island island, String text) {
        if (!addon.getSettings().isUseHolograms() || text.isBlank()) {
            return;
        }
        removeHologramAt(island);
        Location pos = getHologramLocation(island);
        int token = createHologram(pos, text);

        // Set up auto delete if duration is set
        if (addon.getSettings().getHologramDuration() > 0) {
            Bukkit.getScheduler().runTaskLater(addon.getPlugin(), () -> {
                // Only remove the hologram this timer was set for, not a newer one
                Integer current = activeHolograms.get(pos);
                if (current != null && current == token) {
                    cleanupHologram(pos);
                }
            }, addon.getSettings().getHologramDuration() * 20L);
        }
    }

    /**
     * Gets the location for the hologram based on the island's center and the configured offset.
     *
     * @param island the island
     * @return the location for the hologram
     */
    private Location getHologramLocation(Island island) {
        Vector offset = parseVector(addon.getSettings().getOffset());
        return island.getCenter().clone().add(offset);
    }

    /**
     * Creates a new hologram (TextDisplay) at the given location.
     * Caches the hologram for future reference.
     * <p>
     * The text may use MiniMessage tags, {@code &} or {@code §} legacy codes, hex
     * ({@code &#RRGGBB}), or a mixture. Phase file hologram lines are read straight from YAML and
     * never see BentoBox's translation, so this is the only place their formatting is resolved.
     *
     * @param pos the location to create the hologram at
     * @param text the text to display
     * @return token identifying this hologram
     */
    private int createHologram(Location pos, String text) {
        TextDisplay display = pos.getWorld().spawn(pos, TextDisplay.class);
        display.setAlignment(TextDisplay.TextAlignment.CENTER);
        display.setBillboard(Billboard.CENTER);
        display.setPersistent(true);
        display.text(Util.parseMiniMessageOrLegacy(text));
        display.getPersistentDataContainer().set(HOLOGRAM_KEY, PersistentDataType.BYTE, (byte) 1);
        int token = nextToken++;
        activeHolograms.put(pos, token);
        return token;
    }

    /**
     * Deletes the hologram for the given island and removes any residual holograms nearby.
     *
     * @param island the island whose hologram should be deleted
     */
    private void removeHologramAt(@NonNull Island island) {
        if (island.getWorld() == null) {
            return;
        }
        cleanupHologram(getHologramLocation(island));
    }

    /**
     * Removes any holograms at this location
     * @param pos location
     */
    private void cleanupHologram(Location pos) {
        activeHolograms.remove(pos);
        // Chunks have to be loaded for the entity to exist to be deleted
        Util.getChunkAtAsync(pos).thenRun(() -> 
            pos.getWorld().getNearbyEntities(pos, 1, 1, 1).stream()
                .filter(e -> e.getType() == EntityType.TEXT_DISPLAY)
                .forEach(Entity::remove));
    }

    /**
     * Parses a string in the format "x,y,z" into a Vector.
     * If parsing fails, returns a default vector.
     *
     * @param str the string to parse
     * @return the parsed Vector
     */
    private static Vector parseVector(String str) {
        if (str == null) {
            return DEFAULT_OFFSET;
        }
        try {
            String[] parts = str.split(",");
            return parts.length == 3 
                ? new Vector(
                    Double.parseDouble(parts[0].trim()),
                    Double.parseDouble(parts[1].trim()),
                    Double.parseDouble(parts[2].trim()))
                : DEFAULT_OFFSET;
        } catch (NumberFormatException e) {
            return DEFAULT_OFFSET;
        }
    }
}
