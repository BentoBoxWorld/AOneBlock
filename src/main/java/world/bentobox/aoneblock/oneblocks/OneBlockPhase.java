package world.bentobox.aoneblock.oneblocks;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.bukkit.Material;
import org.bukkit.World.Environment;
import org.bukkit.block.Biome;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.ItemStack;
import org.eclipse.jdt.annotation.Nullable;

import net.kyori.adventure.text.minimessage.MiniMessage;
import world.bentobox.aoneblock.AOneBlock;
import world.bentobox.aoneblock.oneblocks.OneBlockObject.Rarity;
import world.bentobox.bentobox.util.Util;

public class OneBlockPhase {
    protected static final SortedMap<Double, Rarity> CHEST_CHANCES = new TreeMap<>();

    static {
        CHEST_CHANCES.put(0.62D, Rarity.COMMON);
        CHEST_CHANCES.put(0.87D, Rarity.UNCOMMON);
        CHEST_CHANCES.put(0.96D, Rarity.RARE);
        CHEST_CHANCES.put(1D, Rarity.EPIC);
    }

    /**
     * Strict, because otherwise the last tags are not closed
     */
    private static final MiniMessage CLOSED_TAGS = MiniMessage.builder().strict(true).build();

    /**
     * Tree map of all materials and their probabilities as a ratio to the sum of
     * all probabilities
     */
    private final TreeMap<Integer, OneBlockObject> probMap = new TreeMap<>();
    /**
     * Sum of all probabilities
     */
    private int total = 0;
    private String phaseName;
    private String displayName;
    private String translationName;
    private Biome phaseBiome;
    private Environment environment;
    private OneBlockObject firstBlock;
    private ItemStack iconBlock;
    private final Map<Rarity, List<OneBlockObject>> chests = new EnumMap<>(Rarity.class);
    private final Random blockRandom;
    private final Random chestRandom;
    private final String blockNumber;
    private Integer gotoBlock;
    private String requiredMinecraftVersion;
    private PhaseIndexEntry indexEntry;
    private int blockTotal = 0;
    private int entityTotal = 0;
    private List<String> startCommands;
    private List<String> endCommands;
    private List<String> firstTimeEndCommands;
    private List<Requirement> requirements;
    private PhaseFinale finale;
    private Map<Integer, OneBlockObject> fixedBlocks;
    private Map<Integer, String> holograms;

    /**
     * Construct a phase that starts at blockNumber. Phase continues forever until
     * another phase starts.
     *
     * @param blockNumber - starting block number
     */
    public OneBlockPhase(String blockNumber) {
        this.blockNumber = blockNumber;
        startCommands = new ArrayList<>();
        endCommands = new ArrayList<>();
        firstTimeEndCommands = new ArrayList<>();
        requirements = new ArrayList<>();
        fixedBlocks = new HashMap<>();
        holograms = new HashMap<>();

        // Separate chest and block random.
        // May be expose random to users?
        blockRandom = new Random();
        chestRandom = new Random();
    }

    /**
     * @return the blockNumber
     */
    public String getBlockNumber() {
        return blockNumber;
    }

    /**
     * Get the block number as an integer
     *
     * @return the integer value of the blockNumber
     */
    public int getBlockNumberValue() {
        return Integer.parseInt(blockNumber);
    }

    /**
     * @return the hologramLine
     */
    @Nullable
    public String getHologramLine(Integer block) {
        return holograms.getOrDefault(block, null);
    }

    /**
     * @return the hologramLines
     */
    public Map<Integer, String> getHologramLines() {
        return holograms;
    }

    /**
     * Get the name without any color or format codes. This is what identifies the phase.
     *
     * @return the phaseName or null if it is not set yet
     */
    @Nullable
    public String getPhaseName() {
        return phaseName;
    }

    /**
     * @param phaseName the phaseName to set
     */
    public void setPhaseName(String phaseName) {
        this.phaseName = phaseName;
    }

    /**
     * @return the name as written in the phase file, which can have MiniMessage tags or legacy color
     *         codes, or null if it is not set yet
     */
    @Nullable
    public String getDisplayName() {
        return displayName == null ? phaseName : displayName;
    }

    /**
     * @param displayName the name to show to players
     */
    public void setDisplayName(String displayName) {
        this.displayName = displayName;
        this.translationName = displayName == null ? null
                : CLOSED_TAGS.serialize(Util.parseMiniMessageOrLegacy(displayName));
    }

    /**
     * @return the display name with only MiniMessage tags that are all closed, so that it does not
     *         affect the tags around it in a translation, or null if the name is not set yet
     */
    @Nullable
    public String getTranslationName() {
        return translationName == null ? phaseName : translationName;
    }

    /**
     * Remove MiniMessage tags and legacy color codes from a phase name
     *
     * @param name phase name
     * @return plain name, or the name unchanged if there would be nothing left
     */
    @Nullable
    public static String stripFormatting(@Nullable String name) {
        if (name == null || name.isEmpty()) {
            return name;
        }
        String plain = Util.componentToPlainText(Util.parseMiniMessageOrLegacy(name)).trim();
        return plain.isEmpty() ? name : plain;
    }

    /**
     * @return the phaseBiome
     */
    @Nullable
    public Biome getPhaseBiome() {
        return phaseBiome;
    }

    /**
     * @param phaseBiome the phaseBiome to set
     */
    public void setPhaseBiome(Biome phaseBiome) {
        this.phaseBiome = phaseBiome;
    }

    /**
     * Adds a material and associated probability
     *
     * @param material - Material
     * @param prob     - probability
     */
    public void addBlock(Material material, int prob) {
        total += prob;
        blockTotal += prob;
        probMap.put(total, new OneBlockObject(material, prob));
    }

    /**
     * Adds a custom block and associated probability
     *
     * @param customBlock - custom block
     * @param prob        - probability
     */
    public void addCustomBlock(OneBlockCustomBlock customBlock, int prob) {
        total += prob;
        blockTotal += prob;
        probMap.put(total, new OneBlockObject(customBlock, prob));
    }

    /**
     * Adds an entity type and associated probability
     *
     * @param entityType - entityType
     * @param prob       - probability
     */
    public void addMob(EntityType entityType, int prob) {
        total += prob;
        entityTotal += prob;
        probMap.put(total, new OneBlockObject(entityType, prob));
    }

    public void addChest(Map<Integer, ItemStack> items, Rarity rarity) {
        chests.computeIfAbsent(rarity, k -> new ArrayList<>()).add(new OneBlockObject(items, rarity));
    }

    /**
     * This picks a random object
     *
     * @param addon       AOneBlock
     * @param blockNumber the block number in the phase requested
     * @return OneBlockObject selected
     */

    public OneBlockObject getNextBlock(AOneBlock addon, int blockNumber) {
        if (total < 1) {
            addon.logError("Phase " + this.getPhaseName()
                    + " has zero probability of generating blocks. Check config file. Is the block section missing?");
            return this.getFirstBlock() != null ? getFirstBlock() : new OneBlockObject(Material.GRASS_BLOCK, 1);
        }
        if (blockNumber == 0 && this.getFirstBlock() != null) {
            return getResult(this.getFirstBlock());
        }
        // Supply the fixed blocks
        if (this.getFixedBlocks().containsKey(blockNumber)) {
            return getResult(this.getFixedBlocks().get(blockNumber));
        }
        OneBlockObject block = getRandomBlock(probMap, total);
        if (block.isEntity()) {
            return block;
        }
        return getResult(block);
    }

    private OneBlockObject getResult(OneBlockObject block) {
        if (block.isMaterial()) {
            return block.getMaterial().equals(Material.CHEST) && !chests.isEmpty() ? getRandomChest() : block;
        }
        return block;
    }

    private OneBlockObject getRandomChest() {
        // Get the right type of chest
        Rarity r = CHEST_CHANCES.getOrDefault(((TreeMap<Double, Rarity>) CHEST_CHANCES).ceilingKey(this.chestRandom.nextDouble()),
                Rarity.COMMON);
        // If the chest lists have no common fallback, then return empty chest
        if (!this.chests.containsKey(r) && !this.chests.containsKey(Rarity.COMMON)) {
            return new OneBlockObject(Material.CHEST, 0);
        }
        // Get the rare chest or worse case the common one
        List<OneBlockObject> list = this.chests.containsKey(r) ? this.chests.get(r) : this.chests.get(Rarity.COMMON);
        // Pick one from the list or return an empty chest. Note list.get() can return
        // nothing
        return list.isEmpty() ? new OneBlockObject(Material.CHEST, 0) : list.get(this.chestRandom.nextInt(list.size()));
    }

    private OneBlockObject getRandomBlock(TreeMap<Integer, OneBlockObject> probMap2, int total2) {
        // Use +1 on the bound because the random choice is exclusive
        int randomValue = this.blockRandom.nextInt(total2 + 1);

        OneBlockObject temp = probMap2.get(randomValue);
        if (temp == null) {
            temp = probMap2.ceilingEntry(randomValue).getValue();
        }
        if (temp == null) {
            temp = probMap2.firstEntry().getValue();
        }

        return new OneBlockObject(temp);
    }

    /**
     * @return the environment
     */
    public Environment getEnvironment() {
        return environment;
    }

    /**
     * @param environment the environment to set
     */
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    /**
     * @return the firstBlock
     */
    @Nullable
    public OneBlockObject getFirstBlock() {
        return firstBlock;
    }

    /**
     * @return the iconBlock
     */
    @Nullable
    public ItemStack getIconBlock() {
        return iconBlock;
    }

    /**
     * @param firstBlock the firstBlock to set
     */
    public void setFirstBlock(OneBlockObject firstBlock) {
        this.firstBlock = firstBlock;
    }

    /**
     * @param iconBlock the iconBlock to set
     */
    public void setIconBlock(ItemStack iconBlock) {
        this.iconBlock = iconBlock;
    }

    /**
     * Get all the chests in this phase
     *
     * @return collection of all the chests
     */
    public Collection<OneBlockObject> getChests() {
        return chests.values().stream().flatMap(List::stream).toList();
    }

    /**
     * @return the chest map
     */
    public Map<Rarity, List<OneBlockObject>> getChestsMap() {
        return chests;
    }

    /**
     * Get the mobs that are in this phase
     *
     * @return map of mob type and its relative probability
     */
    public Map<EntityType, Integer> getMobs() {
        return probMap.values().stream().filter(OneBlockObject::isEntity)
                .collect(Collectors.toMap(OneBlockObject::getEntityType, OneBlockObject::getProb, Integer::sum));
    }

    /**
     * Get the block materials in this phase
     *
     * @return map of materials and relative probabilities
     */
    public Map<Material, Integer> getBlocks() {
        return probMap.values().stream().filter(OneBlockObject::isMaterial)
                .collect(Collectors.toMap(OneBlockObject::getMaterial, OneBlockObject::getProb, Integer::sum));
    }

    /**
     * @return the gotoBlock
     */
    public Integer getGotoBlock() {
        return gotoBlock;
    }

    /**
     * @param gotoBlock the gotoBlock to set
     */
    public void setGotoBlock(Integer gotoBlock) {
        this.gotoBlock = gotoBlock;
    }

    /**
     * @return the phase index entry this phase was loaded from, or null when the
     *         phase was loaded without an index
     */
    public PhaseIndexEntry getIndexEntry() {
        return indexEntry;
    }

    /**
     * @param indexEntry the phase index entry this phase was loaded from
     */
    public void setIndexEntry(PhaseIndexEntry indexEntry) {
        this.indexEntry = indexEntry;
    }

    /**
     * @return the minimum Minecraft version this phase needs, or null if it can run
     *         on any version
     */
    public String getRequiredMinecraftVersion() {
        return requiredMinecraftVersion;
    }

    /**
     * @param requiredMinecraftVersion the minimum Minecraft version this phase
     *                                 needs, e.g. "26.2"
     */
    public void setRequiredMinecraftVersion(String requiredMinecraftVersion) {
        this.requiredMinecraftVersion = requiredMinecraftVersion;
    }

    /**
     * @return the total
     */
    public int getTotal() {
        return total;
    }

    /**
     * @return the blockTotal
     */
    public int getBlockTotal() {
        return blockTotal;
    }

    /**
     * @return the entityTotal
     */
    public int getEntityTotal() {
        return entityTotal;
    }

    /**
     * @return true if phase is a goto phase
     */
    public boolean isGotoPhase() {
        return gotoBlock != null;
    }

    /**
     * @return the commands
     */
    public List<String> getStartCommands() {
        return startCommands;
    }

    /**
     * @param commands the commands to set
     */
    public void setStartCommands(List<String> commands) {
        this.startCommands = commands;
    }

    /**
     * @return the requirements
     */
    public List<Requirement> getRequirements() {
        return requirements;
    }

    /**
     * @param requirements the requirements to set
     */
    public void setRequirements(List<Requirement> requirements) {
        this.requirements = requirements;
    }

    /**
     * @return the boss finale that ends this phase, or null if there is none
     */
    public PhaseFinale getFinale() {
        return finale;
    }

    /**
     * @param finale the boss finale that ends this phase, or null for none
     */
    public void setFinale(PhaseFinale finale) {
        this.finale = finale;
    }

    /**
     * @return the endCommands
     */
    public List<String> getEndCommands() {
        return endCommands;
    }

    /**
     * @param endCommands the endCommands to set
     */
    public void setEndCommands(List<String> endCommands) {
        this.endCommands = endCommands;
    }

    /**
     * @return the firstTimeEndCommands
     */
    public List<String> getFirstTimeEndCommands() {
        return firstTimeEndCommands;
    }

    /**
     * @param firstTimeEndCommands the firstTimeEndCommands to set
     */
    public void setFirstTimeEndCommands(List<String> firstTimeEndCommands) {
        this.firstTimeEndCommands = firstTimeEndCommands;
    }

    /**
     * @return the fixedBlocks
     */
    public Map<Integer, OneBlockObject> getFixedBlocks() {
        return fixedBlocks;
    }

    /**
     * @param fixedBlocks the fixedBlocks to set
     */
    public void setFixedBlocks(Map<Integer, OneBlockObject> fixedBlocks) {
        this.fixedBlocks = fixedBlocks;
    }

    /**
     * @param hologramLines the hologramLines to set
     */
    public void setHologramLines(Map<Integer, String> hologramLines) {
        this.holograms = hologramLines;
    }

    @Override
    public String toString() {
        return "OneBlockPhase [" + (phaseName != null ? "phaseName=" + phaseName + ", " : "")
                + (phaseBiome != null ? "phaseBiome=" + phaseBiome + ", " : "")
                + (environment != null ? "environment=" + environment + ", " : "")
                + (firstBlock != null ? "firstBlock=" + firstBlock + ", " : "")
                + (iconBlock != null ? "iconBlock=" + iconBlock + ", " : "")
                + (gotoBlock != null ? "gotoBlock=" + gotoBlock + ", " : "") + "blockTotal=" + blockTotal
                + ", entityTotal=" + entityTotal + ", "
                + (startCommands != null ? "startCommands=" + startCommands + ", " : "")
                + (endCommands != null ? "endCommands=" + endCommands + ", " : "")
                + (requirements != null ? "requirements=" + requirements + ", " : "")
                + (fixedBlocks != null ? "fixedBlocks=" + fixedBlocks + ", " : "")
                + (holograms != null ? "holograms=" + holograms : "") + "]";
    }


}