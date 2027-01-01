package world.bentobox.aoneblock.listeners;

import world.bentobox.aoneblock.events.PhaseFinaleEndEvent;
import world.bentobox.aoneblock.events.PhaseFinaleStartEvent;
import world.bentobox.aoneblock.oneblocks.OneBlockPhase;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.eclipse.jdt.annotation.NonNull;

import net.kyori.adventure.text.Component;
import world.bentobox.aoneblock.AOneBlock;
import world.bentobox.aoneblock.dataobjects.OneBlockIslands;
import world.bentobox.aoneblock.events.MagicBlockEvent;
import world.bentobox.bentobox.api.events.flags.FlagSettingChangeEvent;
import world.bentobox.bentobox.api.events.island.IslandEnterEvent;
import world.bentobox.bentobox.api.events.island.IslandExitEvent;
import world.bentobox.bentobox.api.metadata.MetaDataValue;
import world.bentobox.bentobox.api.user.User;
import world.bentobox.bentobox.util.Util;
import world.bentobox.bentobox.database.objects.Island;

public class BossBarListener implements Listener {

    private static final String AONEBLOCK_BOSSBAR = "aoneblock.bossbar";
    public static final String AONEBLOCK_ACTIONBAR = "aoneblock.actionbar";

    public BossBarListener(AOneBlock addon) {
        super();
        this.addon = addon;
    }

    private final AOneBlock addon;

    // Store a boss bar for each player (using their UUID)
    private final Map<Island, BossBar> islandBossBars = new HashMap<>();

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onBreakBlockEvent(MagicBlockEvent e) {
        if (e.getPlayerUUID() == null) {
            return;
        }
        // Update boss bar
        tryToShowBossBar(e.getPlayerUUID(), e.getIsland());
        tryToShowActionBar(e.getPlayerUUID(), e.getIsland());
    }

    /**
     * The boss has its own health bar, so the phase bar steps aside for the fight.
     * @param e event
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFinaleStart(PhaseFinaleStartEvent e) {
        BossBar bar = islandBossBars.remove(e.getIsland());
        if (bar != null) {
            bar.removeAll();
        }
    }

    /**
     * Bring the phase bar back as soon as the fight is over, whichever way it went.
     * @param e event
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onFinaleEnd(PhaseFinaleEndEvent e) {
        Island island = e.getIsland();
        if (island.getWorld() == null) {
            return;
        }
        island.getWorld().getPlayers().stream().filter(p -> island.onIsland(p.getLocation())).forEach(p -> {
            tryToShowActionBar(p.getUniqueId(), island);
            tryToShowBossBar(p.getUniqueId(), island);
        });
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onEnterIsland(IslandEnterEvent event) {
        if (addon.inWorld(event.getIsland().getWorld())) {
            tryToShowBossBar(event.getPlayerUUID(), event.getIsland());
            tryToShowActionBar(event.getPlayerUUID(), event.getIsland());
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onFlagChange(FlagSettingChangeEvent e) {
        if (e.getEditedFlag() == addon.ONEBLOCK_BOSSBAR) {
            // Show to players on island. If it isn't allowed then this will clean up the boss bar too
            e.getIsland().getPlayersOnIsland().stream().map(Player::getUniqueId)
            .forEach(uuid -> {
                tryToShowBossBar(uuid, e.getIsland());
                tryToShowActionBar(uuid, e.getIsland());
            });
        }
    }

    /**
     * Converts a formatted string into an Adventure Component.
     * <p>
     * Accepts MiniMessage tags, {@code &} or {@code §} legacy codes, hex ({@code &#RRGGBB}), or a
     * mixture of them. Handling {@code §} matters here because translations arrive already
     * converted to {@code §} codes by BentoBox - a serializer bound to {@code &} would leave those
     * in the output as literal text.
     *
     * @param text The string with color and format codes.
     * @return The resulting Adventure Component.
     */
    public static Component bukkitToAdventure(String text) {
        if (text == null) {
            return Component.empty();
        }
        return Util.parseMiniMessageOrLegacy(text);
    }

    /**
     * @param obi island data
     * @return the plain name of the phase boss this island still has to defeat, or
     *         null if there is none
     */
    private String pendingBoss(OneBlockIslands obi) {
        String pending = obi.getFinalePending();
        if (pending == null || pending.isEmpty() || !addon.getSettings().isPhaseFinales()) {
            return null;
        }
        return addon.getOneBlockManager().getPhase(pending).map(OneBlockPhase::getFinale)
                .map(f -> PlainTextComponentSerializer.plainText()
                        .serialize(Util.parseMiniMessageOrLegacy(f.name())))
                .orElse(null);
    }

    /**
     * @param island island
     * @return true if the phase boss is alive on this island right now
     */
    private boolean isFighting(Island island) {
        FinaleListener finales = addon.getFinaleListener();
        return finales != null && finales.isActive(island);
    }

    /**
     * While a phase boss is still to be defeated, the block count is already in the
     * next phase, so the bar names the boss instead of showing that phase's progress.
     * While the boss is alive it has its own health bar and this one steps aside.
     *
     * @return true if the bar was handled here
     */
    private boolean showPendingBoss(BossBar bar, User user, UUID uuid, Island island, OneBlockIslands obi) {
        String boss = pendingBoss(obi);
        if (boss == null) {
            return false;
        }
        if (isFighting(island)) {
            islandBossBars.remove(island);
            bar.removeAll();
            return true;
        }
        bar.setProgress(1D);
        bar.setTitle(user.getTranslationOrNothing("aoneblock.finale.pending", "[name]", boss));
        Player player = Bukkit.getPlayer(uuid);
        if (!bar.getPlayers().contains(player)) {
            bar.addPlayer(player);
        }
        islandBossBars.put(island, bar);
        return true;
    }

    private void tryToShowActionBar(UUID uuid, Island island) {
        // The listener is registered whenever either the boss bar or action bar flag is
        // registered, so the global setting must be checked here as well as the flag
        if (!addon.getSettings().isActionBar()) {
            return;
        }
        User user = User.getInstance(uuid);
        Player player = Bukkit.getPlayer(uuid);

        // Only show if enabled for island
        if (!island.isAllowed(addon.ONEBLOCK_ACTIONBAR)) {
            return;
        }
        // Default to showing action bar unless it is explicitly turned off
        if (!user.getMetaData(AONEBLOCK_ACTIONBAR).map(MetaDataValue::asBoolean).orElse(true)) {
            // Do not show an action bar
            return;
        }        
        // Get the progress
        @NonNull
        OneBlockIslands obi = addon.getOneBlocksIsland(island);

        // A boss stands between this island and the next phase
        String boss = pendingBoss(obi);
        if (boss != null && isFighting(island)) {
            // The boss has its own health bar
            return;
        }
        if (boss != null) {
            player.sendActionBar(
                    bukkitToAdventure(user.getTranslation("aoneblock.finale.pending", "[name]", boss)));
            return;
        }
        // --- Create the Action Bar Component ---
        int numBlocksToGo = addon.getOneBlockManager().getNextPhaseBlocks(obi);
        int phaseBlocks = addon.getOneBlockManager().getPhaseBlocks(obi);
        int done = phaseBlocks - numBlocksToGo;
        String translation = user.getTranslation("aoneblock.actionbar.status", "[togo]",
                String.valueOf(numBlocksToGo), "[total]", String.valueOf(phaseBlocks), "[done]", String.valueOf(done),
                "[phase-name]", addon.getOneBlockManager().getPhaseDisplayName(obi), "[percent-done]",
                Math.round(addon.getOneBlockManager().getPercentageDone(obi)) + "%");
        // Send
        Component comp = bukkitToAdventure(translation);
        player.sendActionBar(comp);
    }
    /**
     * Try to show the bossbar to the player
     * @param uuid player's UUID
     * @param island island they are on
     */
    private void tryToShowBossBar(UUID uuid, Island island) {
        // The listener is registered whenever either the boss bar or action bar flag is
        // registered, so the global setting must be checked here as well as the flag
        if (!addon.getSettings().isBossBar()) {
            return;
        }
        User user = User.getInstance(uuid);

        // Only show if enabled for island
        if (!island.isAllowed(addon.ONEBLOCK_BOSSBAR)) {
            BossBar removed = islandBossBars.remove(island);
            if (removed != null) {
                // Remove all players from the boss bar
                removed.removeAll();
            }
            return;
        }
        // Default to showing boss bar unless it is explicitly turned off
        if (!user.getMetaData(AONEBLOCK_BOSSBAR).map(MetaDataValue::asBoolean).orElse(true)) {
            // Remove any boss bar from user if they are in the world
            removeBar(user, island);
            // Do not show a boss bar
            return;
        }
        // Prepare boss bar
        String title = user.getTranslationOrNothing("aoneblock.bossbar.title");
        BarColor c;
        try {
            c = BarColor.valueOf(user.getTranslation("aoneblock.bossbar.color").toUpperCase(Locale.ENGLISH));
        } catch (Exception e) {
            c = BarColor.RED;
            addon.logError("Bossbar color unknown. Pick from RED, WHITE, PINK, BLUE, GREEN, YELLOW, or PURPLE");
        }
        BarStyle s = BarStyle.SOLID;
        try {
            s = BarStyle.valueOf(user.getTranslation("aoneblock.bossbar.style").toUpperCase(Locale.ENGLISH));
        } catch (Exception e) {
            s = BarStyle.SOLID;
            addon.logError(
                    "Bossbar style unknow. Pick from SOLID, SEGMENTED_6,  SEGMENTED_10, SEGMENTED_12, SEGMENTED_20");
        }
        // Get it or make it
        BossBar bar = this.islandBossBars.getOrDefault(island,
                Bukkit.createBossBar(title, c, s));
        // Get the progress
        @NonNull
        OneBlockIslands obi = addon.getOneBlocksIsland(island);

        if (showPendingBoss(bar, user, uuid, island, obi)) {
            return;
        }
        // Set progress
        bar.setProgress(addon.getOneBlockManager().getPercentageDone(obi) / 100);
        int numBlocksToGo = addon.getOneBlockManager().getNextPhaseBlocks(obi);
        int phaseBlocks = addon.getOneBlockManager().getPhaseBlocks(obi);
        int done = phaseBlocks - numBlocksToGo;
        String translation = user.getTranslationOrNothing("aoneblock.bossbar.status", "[togo]",
                String.valueOf(numBlocksToGo), "[total]", String.valueOf(phaseBlocks), "[done]", String.valueOf(done),
                "[phase-name]", addon.getOneBlockManager().getPhaseDisplayName(obi), "[percent-done]",
                Math.round(addon.getOneBlockManager().getPercentageDone(obi)) + "%");
        bar.setTitle(translation);
        // Add to user if they don't have it already
        Player player = Bukkit.getPlayer(uuid);
        if (!bar.getPlayers().contains(player)) {
            bar.addPlayer(player);
        }
        // Save the boss bar for later reference (e.g., when updating or removing)
        islandBossBars.put(island, bar);
    }

    private void removeBar(User user, Island island) {
        if (!addon.inWorld(island.getWorld()) || !user.isPlayer() || !user.isOnline()) {
            return;
        }
        BossBar bossBar = islandBossBars.get(island);
        if (bossBar != null) {
            bossBar.removePlayer(user.getPlayer());
            if (bossBar.getPlayers().isEmpty()) {
                // Clean up
                islandBossBars.remove(island);
            }
        }

    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onExitIsland(IslandExitEvent event) {
        User user = User.getInstance(event.getPlayerUUID());
        removeBar(user, event.getIsland());
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onJoin(PlayerJoinEvent e) {
        // If the player is on an island then show the bar
        Location playerLoc = e.getPlayer().getLocation();
        if (playerLoc == null || !addon.inWorld(playerLoc)) {
            return;
        }
        addon.getIslands().getIslandAt(playerLoc)
        .ifPresent(is -> this.tryToShowBossBar(e.getPlayer().getUniqueId(), is));
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onQuit(PlayerQuitEvent e) {
        // Clean up boss bars
        islandBossBars.values().forEach(bb -> bb.removePlayer(e.getPlayer()));
        islandBossBars.values().removeIf(bb -> bb.getPlayers().isEmpty());
    }

    /**
     * User-level boss bar control.
     * @param user user to toggle
     */
    public void toggleUser(User user) {
        boolean newState = !user.getMetaData(AONEBLOCK_BOSSBAR).map(MetaDataValue::asBoolean).orElse(true);
        user.putMetaData(AONEBLOCK_BOSSBAR, new MetaDataValue(newState));
        if (newState) {
            // If the player is on an island then show the bar
            addon.getIslands().getIslandAt(user.getLocation()).filter(is -> addon.inWorld(is.getWorld()))
            .ifPresent(is -> this.tryToShowBossBar(user.getUniqueId(), is));
            user.sendMessage("aoneblock.commands.island.bossbar.status_on");
        } else {
            // Remove player from any boss bars. Adding happens automatically
            islandBossBars.forEach((k, v) -> v.removePlayer(user.getPlayer()));
            user.sendMessage("aoneblock.commands.island.bossbar.status_off");
        }
    }

}
