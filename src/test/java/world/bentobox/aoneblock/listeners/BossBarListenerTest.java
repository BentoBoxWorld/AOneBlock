package world.bentobox.aoneblock.listeners;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.boss.BossBar;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import world.bentobox.aoneblock.events.PhaseFinaleEndEvent;
import world.bentobox.aoneblock.events.PhaseFinaleStartEvent;
import world.bentobox.bentobox.util.Util;
import world.bentobox.aoneblock.oneblocks.PhaseFinale;
import world.bentobox.aoneblock.oneblocks.OneBlockPhase;
import world.bentobox.aoneblock.AOneBlock;
import world.bentobox.aoneblock.CommonTestSetup;
import world.bentobox.aoneblock.Settings;
import world.bentobox.aoneblock.dataobjects.OneBlockIslands;
import world.bentobox.aoneblock.events.MagicBlockEvent;
import world.bentobox.aoneblock.oneblocks.OneBlocksManager;

/**
 * Tests the display of the boss bar and action bar, and in particular that the
 * config.yml settings turn them off (https://github.com/BentoBoxWorld/AOneBlock/issues/537).
 * @author tastybento
 */
public class BossBarListenerTest extends CommonTestSetup {

    private AOneBlock addon;
    private Settings settings;
    private BossBarListener bbl;
    @Mock
    private OneBlocksManager obm;
    @Mock
    private OneBlockIslands obi;
    @Mock
    private BossBar bossBar;
    @Mock
    private Block block;

    /**
     */
    @Override
    @BeforeEach
    public void setUp() throws Exception {
        super.setUp();

        addon = spy(new AOneBlock());
        settings = new Settings();
        addon.setSettings(settings);
        doNothing().when(addon).logError(anyString());
        doReturn(obm).when(addon).getOneBlockManager();
        doReturn(obi).when(addon).getOneBlocksIsland(any());

        // Phase progress
        when(obi.getPhaseName()).thenReturn("Plains");
        when(obm.getNextPhaseBlocks(obi)).thenReturn(100);
        when(obm.getPhaseBlocks(obi)).thenReturn(500);
        when(obm.getPercentageDone(obi)).thenReturn(80D);

        // Bukkit
        mockedBukkit.when(() -> Bukkit.getPlayer(uuid)).thenReturn(mockPlayer);
        mockedBukkit.when(() -> Bukkit.createBossBar(anyString(), any(), any())).thenReturn(bossBar);
        when(bossBar.getPlayers()).thenReturn(Collections.emptyList());

        bbl = new BossBarListener(addon);
    }

    /**
     */
    @Override
    @AfterEach
    public void tearDown() throws Exception {
        super.tearDown();
    }

    private void fireMagicBlockEvent() {
        bbl.onBreakBlockEvent(new MagicBlockEvent(island, uuid, null, block, Material.STONE));
    }

    /**
     * Test that the action bar is shown when enabled in the config and allowed on the island.
     */
    @Test
    void testActionBarShownWhenEnabled() {
        when(island.isAllowed(addon.ONEBLOCK_ACTIONBAR)).thenReturn(true);
        fireMagicBlockEvent();
        verify(mockPlayer).sendActionBar(any(Component.class));
    }

    /**
     * Test for https://github.com/BentoBoxWorld/AOneBlock/issues/537 - the action bar
     * must not be shown when disabled in config.yml, even though the boss bar flag has
     * registered the listener.
     */
    @Test
    void testActionBarNotShownWhenDisabledInConfig() {
        settings.setActionBar(false);
        when(island.isAllowed(addon.ONEBLOCK_ACTIONBAR)).thenReturn(true);
        fireMagicBlockEvent();
        verify(mockPlayer, never()).sendActionBar(any(Component.class));
    }

    /**
     * Test that the action bar is not shown when the island flag denies it.
     */
    @Test
    void testActionBarNotShownWhenFlagDenied() {
        // island.isAllowed is false by default in CommonTestSetup
        fireMagicBlockEvent();
        verify(mockPlayer, never()).sendActionBar(any(Component.class));
    }

    /**
     * Test that the boss bar is shown when enabled in the config and allowed on the island.
     */
    @Test
    void testBossBarShownWhenEnabled() {
        when(island.isAllowed(addon.ONEBLOCK_BOSSBAR)).thenReturn(true);
        fireMagicBlockEvent();
        verify(bossBar).addPlayer(mockPlayer);
    }

    /**
     * The action bar shows the colors of the phase name
     */
    @Test
    void testActionBarColoredPhaseName() {
        when(lm.get(any(), eq("aoneblock.actionbar.status"))).thenReturn("[phase-name]");
        when(obm.getPhaseDisplayName(obi)).thenReturn("<green>Plains");
        when(island.isAllowed(addon.ONEBLOCK_ACTIONBAR)).thenReturn(true);
        fireMagicBlockEvent();
        ArgumentCaptor<Component> captor = ArgumentCaptor.forClass(Component.class);
        verify(mockPlayer).sendActionBar(captor.capture());
        assertEquals("§aPlains", legacy(captor.getValue()));
    }

    /**
     * The boss bar shows the colors of the phase name
     */
    @Test
    void testBossBarColoredPhaseName() {
        when(lm.get(any(), eq("aoneblock.bossbar.status"))).thenReturn("[phase-name]");
        when(obm.getPhaseDisplayName(obi)).thenReturn("<green>Plains");
        when(island.isAllowed(addon.ONEBLOCK_BOSSBAR)).thenReturn(true);
        fireMagicBlockEvent();
        verify(bossBar).setTitle("§aPlains");
    }

    /**
     * A reset in the phase name must not leave closing tags of the translation as text
     */
    @Test
    void testPhaseNameWithReset() {
        when(island.isAllowed(addon.ONEBLOCK_ACTIONBAR)).thenReturn(true);
        OneBlockPhase phase = new OneBlockPhase("0");
        for (String name : List.of("&a&lPlains&r", "<reset>Plains", "<green>Plains<reset>", "&aPlains")) {
            phase.setDisplayName(name);
            when(obm.getPhaseDisplayName(obi)).thenReturn(phase.getTranslationName());
            for (String text : List.of("<aqua>[phase-name]</aqua><green>!</green>",
                    "<white><bold>[phase-name]</bold></white><green>!</green>")) {
                when(lm.get(any(), eq("aoneblock.actionbar.status"))).thenReturn(text);
                fireMagicBlockEvent();
            }
        }
        ArgumentCaptor<Component> captor = ArgumentCaptor.forClass(Component.class);
        verify(mockPlayer, times(8)).sendActionBar(captor.capture());
        for (Component c : captor.getAllValues()) {
            assertEquals("Plains!", PlainTextComponentSerializer.plainText().serialize(c));
        }
    }

    /**
     * Test that the boss bar is not shown when disabled in config.yml.
     */
    @Test
    void testBossBarNotShownWhenDisabledInConfig() {
        settings.setBossBar(false);
        when(island.isAllowed(addon.ONEBLOCK_BOSSBAR)).thenReturn(true);
        fireMagicBlockEvent();
        mockedBukkit.verify(() -> Bukkit.createBossBar(anyString(), any(), any()), never());
        verify(bossBar, never()).addPlayer(any());
    }

    /**
     * Serializes to legacy section codes so a test can assert on the formatting that actually
     * comes out, without depending on how the component tree happens to be nested.
     */
    private static String legacy(Component c) {
        return LegacyComponentSerializer.legacySection().serialize(c);
    }

    /**
     * MiniMessage tags used to be rendered as literal text because the serializer only understood
     * legacy codes.
     */
    @Test
    void testBukkitToAdventureParsesMiniMessage() {
        String result = legacy(BossBarListener.bukkitToAdventure("<green><bold>Plains</bold></green>"));
        assertEquals("Plains", PlainTextComponentSerializer.plainText()
                .serialize(BossBarListener.bukkitToAdventure("<green><bold>Plains</bold></green>")));
        assertTrue(result.contains("\u00a7a"), "expected green in " + result);
        assertTrue(result.contains("\u00a7l"), "expected bold in " + result);
    }

    /**
     * MiniMessage gradients, which legacy codes cannot express at all.
     */
    @Test
    void testBukkitToAdventureParsesGradient() {
        Component c = BossBarListener.bukkitToAdventure("<gradient:#55FF55:#00AA00>Plains</gradient>");
        assertEquals("Plains", PlainTextComponentSerializer.plainText().serialize(c));
    }

    /**
     * Translations reach this method already converted to section codes by BentoBox, so a
     * serializer bound to '&' would leave them in the output as literal text.
     */
    @Test
    void testBukkitToAdventureParsesSectionCodes() {
        Component c = BossBarListener.bukkitToAdventure("§aPlains");
        assertEquals("Plains", PlainTextComponentSerializer.plainText().serialize(c));
    }

    /**
     * Legacy '&' codes must keep working - every existing locale file uses them.
     */
    @Test
    void testBukkitToAdventureParsesLegacyAmpersand() {
        Component c = BossBarListener.bukkitToAdventure("&aPlains");
        assertEquals("Plains", PlainTextComponentSerializer.plainText().serialize(c));
        assertTrue(legacy(c).contains("\u00a7a"), "expected green in " + legacy(c));
    }

    /**
     * Hex colours, which the previous serializer supported here and must not regress.
     */
    @Test
    void testBukkitToAdventureParsesHex() {
        Component c = BossBarListener.bukkitToAdventure("&#55FF55Plains");
        assertEquals("Plains", PlainTextComponentSerializer.plainText().serialize(c));
        assertEquals(TextColor.fromHexString("#55FF55"), c.color());
    }

    @Test
    void testBukkitToAdventureNullIsEmpty() {
        assertEquals(Component.empty(), BossBarListener.bukkitToAdventure(null));
    }

    /**
     * Test for https://github.com/BentoBoxWorld/AOneBlock/issues/557 - NPC/minion breaks
     * fire MagicBlockEvent with a null playerUUID; the listener must not throw.
     */
    @Test
    void testNullPlayerUUIDDoesNotThrow() {
        when(island.isAllowed(addon.ONEBLOCK_BOSSBAR)).thenReturn(true);
        when(island.isAllowed(addon.ONEBLOCK_ACTIONBAR)).thenReturn(true);
        bbl.onBreakBlockEvent(new MagicBlockEvent(island, null, null, block, Material.STONE));
        verify(mockPlayer, never()).sendActionBar(any(Component.class));
        verify(bossBar, never()).addPlayer(any());
    }

    /**
     * While a phase boss is still to be defeated the bar names the boss instead of
     * showing the next phase's progress.
     */
    @Test
    void testBossBarShowsPendingBoss() {
        OneBlockPhase phase = new OneBlockPhase("0");
        phase.setFinale(new PhaseFinale(org.bukkit.entity.EntityType.ZOMBIE, "Colossus", 100, 1,
                0, 0, true, 20, java.util.Map.of(), java.util.Map.of(), java.util.List.of(), java.util.List.of()));
        when(obi.getFinalePending()).thenReturn("Plains");
        when(obm.getPhase("Plains")).thenReturn(java.util.Optional.of(phase));
        mockedUtil.when(() -> Util.parseMiniMessageOrLegacy(anyString()))
                .thenAnswer(a -> Component.text(a.getArgument(0, String.class)));
        when(island.isAllowed(addon.ONEBLOCK_BOSSBAR)).thenReturn(true);
        fireMagicBlockEvent();
        verify(bossBar).setProgress(1D);
        verify(bossBar, never()).setProgress(0.8D);
        verify(bossBar).addPlayer(mockPlayer);
    }

    /**
     * The phase bar steps aside when the boss spawns and comes straight back when
     * the fight ends, without waiting for the next block break.
     */
    @Test
    void testBossBarRefreshedAroundFinale() {
        when(island.isAllowed(addon.ONEBLOCK_BOSSBAR)).thenReturn(true);
        when(island.getWorld()).thenReturn(world);
        when(island.onIsland(any())).thenReturn(true);
        when(world.getPlayers()).thenReturn(java.util.List.of(mockPlayer));
        when(mockPlayer.getUniqueId()).thenReturn(uuid);
        fireMagicBlockEvent();
        verify(bossBar, times(1)).addPlayer(mockPlayer);

        PhaseFinale finale = new PhaseFinale(org.bukkit.entity.EntityType.ZOMBIE, "Colossus", 100, 1, 0, 0, true, 20,
                java.util.Map.of(), java.util.Map.of(), java.util.List.of(), java.util.List.of());
        bbl.onFinaleStart(new PhaseFinaleStartEvent(island, uuid, block, "Plains", finale));
        verify(bossBar).removeAll();

        bbl.onFinaleEnd(new PhaseFinaleEndEvent(island, uuid, block, "Plains", true, true));
        verify(bossBar, times(2)).addPlayer(mockPlayer);
    }
}
