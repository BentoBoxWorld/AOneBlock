package world.bentobox.aoneblock.dataobjects;

import java.util.HashSet;
import java.util.LinkedList;
import java.util.Set;
import java.util.List;
import java.util.Queue;
import java.util.stream.Collectors;

import org.bukkit.entity.EntityType;
import org.eclipse.jdt.annotation.NonNull;

import com.google.gson.annotations.Expose;

import world.bentobox.aoneblock.oneblocks.OneBlockObject;
import world.bentobox.aoneblock.oneblocks.OneBlockPhase;
import world.bentobox.aoneblock.oneblocks.customblock.MobCustomBlock;
import world.bentobox.bentobox.database.objects.DataObject;
import world.bentobox.bentobox.database.objects.Table;

/**
 * @author tastybento
 */
@Table(name = "OneBlockIslands")
public class OneBlockIslands implements DataObject {

    @Expose
    private String uniqueId;
    /**
     * The number of blocks broken in the current loop
     */
    @Expose
    private int blockNumber;
    /**
     * The lifetime number of blocks broken not including the current blockNumber.
     * This is unfortunately for backwards compatibility reasons.
     */
    @Expose
    private long lifetime;
    /**
     * Current phase number
     */
    @Expose
    private String phaseName = "";
    /**
     * Hologram text to show
     */
    @Expose
    private String hologram = "";

    /**
     * Timestamp of last phase change
     */
    @Expose
    private long lastPhaseChangeTime = 0;

    /**
     * Name of the phase whose finale boss must be defeated before the island can
     * move on. Empty if no finale is pending.
     */
    @Expose
    private String finalePending = "";
    /**
     * How many times in a row the pending finale has been lost.
     */
    @Expose
    private int finaleFails = 0;
    /**
     * Names of the phases whose finale this island has defeated at least once.
     */
    @Expose
    private Set<String> defeatedFinales = new HashSet<>();

    private Queue<OneBlockObject> queue = new LinkedList<>();

    /**
     * @return the phaseName
     */
    @NonNull
    public String getPhaseName() {
        return phaseName == null ? "" : phaseName;
    }

    /**
     * @param phaseName the phaseName to set
     */
    public void setPhaseName(String phaseName) {
        this.phaseName = phaseName;
    }

    /**
     * Phase names used to be stored with their color codes. Remove them so that they match the
     * names of the phases.
     */
    public void stripPhaseNameFormatting() {
        phaseName = OneBlockPhase.stripFormatting(phaseName);
        finalePending = OneBlockPhase.stripFormatting(finalePending);
        if (defeatedFinales != null) {
            defeatedFinales = defeatedFinales.stream().map(OneBlockPhase::stripFormatting)
                    .collect(Collectors.toCollection(HashSet::new));
        }
    }

    public OneBlockIslands(String uniqueId) {
        this.uniqueId = uniqueId;
    }

    /**
     * @return the blockNumber
     */
    public int getBlockNumber() {
        return blockNumber;
    }

    /**
     * @param blockNumber the blockNumber to set
     */
    public void setBlockNumber(int blockNumber) {
        this.blockNumber = blockNumber;
    }

    /**
     * Increments the block number
     */
    public void incrementBlockNumber() {
        // Ensure that lifetime is always at least blockNumber
        if (this.lifetime < this.blockNumber) {
            this.lifetime = this.blockNumber;
        }
        this.blockNumber++;
        this.lifetime++;
    }

    /**
     * @return the hologram Line
     */
    @NonNull
    public String getHologram() {
        return hologram == null ? "" : hologram;
    }

    /**
     * @param hologramLine Hologram line
     */
    public void setHologram(String hologramLine) {
        this.hologram = hologramLine;
    }

    /*
     * (non-Javadoc)
     * 
     * @see world.bentobox.bentobox.database.objects.DataObject#getUniqueId()
     */
    @Override
    public String getUniqueId() {
        return uniqueId;
    }

    /*
     * (non-Javadoc)
     * 
     * @see
     * world.bentobox.bentobox.database.objects.DataObject#setUniqueId(java.lang.
     * String)
     */
    @Override
    public void setUniqueId(String uniqueId) {
        this.uniqueId = uniqueId;
    }

    /**
     * @return the queue
     */
    public Queue<OneBlockObject> getQueue() {
        if (queue == null)
            queue = new LinkedList<>();
        return queue;
    }

    /**
     * Get a list of nearby upcoming mobs
     * 
     * @param i - look ahead value
     * @return list of upcoming mobs
     */
    public List<EntityType> getNearestMob(int i) {
        return getQueue().stream().limit(i).filter(obo ->
        // Include OneBlockObjects that are Entity, or custom block of type
        // MobCustomBlock
        obo.isEntity() || (obo.isCustomBlock() && obo.getCustomBlock() instanceof MobCustomBlock)).map(obo -> {
            if (obo.isCustomBlock() && obo.getCustomBlock() instanceof MobCustomBlock mb) {
                return mb.getMob();
            }

            return obo.getEntityType();
        }).toList();
    }

    /**
     * Adds a OneBlockObject to the queue
     * 
     * @param nextBlock the OneBlockObject to be added
     */
    public void add(OneBlockObject nextBlock) {
        getQueue().add(nextBlock);
    }

    /**
     * Retrieves and removes the head of the queue, or returns null if this queue is
     * empty. Inserts the specified element into the queue if it is possible to do
     * so immediately without violating capacity restrictions, and throwing an
     * {@code IllegalStateException} if no space is currently available.
     * 
     * @param toAdd OneBlockObject
     * @return OneBlockObject head of the queue, or returns null if this queue is
     *         empty.
     */
    public OneBlockObject pollAndAdd(OneBlockObject toAdd) {
        getQueue();
        OneBlockObject b = queue.poll();
        queue.add(toAdd);
        return b;
    }

    /**
     * Clear the look ahead queue
     */
    public void clearQueue() {
        getQueue().clear();
    }

    /**
     * @return the lifetime number of blocks broken not including the current block
     *         count
     */
    public long getLifetime() {
        // Ensure that lifetime is always at least blockNumber
        if (this.lifetime < this.blockNumber) {
            this.lifetime = this.blockNumber;
        }
        return lifetime;
    }

    /**
     * @param lifetime lifetime number of blocks broken to set
     */
    public void setLifetime(long lifetime) {
        this.lifetime = lifetime;
    }

    /**
     * @return Timestamp of last phase change
     */
    public long getLastPhaseChangeTime() {
        return this.lastPhaseChangeTime;
    }

    /**
     * @param lastPhaseChangeTime Timestamp of last phase change
     */
    public void setLastPhaseChangeTime(long lastPhaseChangeTime) {
        this.lastPhaseChangeTime = lastPhaseChangeTime;
    }

    /**
     * @return name of the phase whose finale is pending, or an empty string
     */
    public String getFinalePending() {
        return finalePending == null ? "" : finalePending;
    }

    /**
     * @param finalePending name of the phase whose finale is pending, or empty for none
     */
    public void setFinalePending(String finalePending) {
        this.finalePending = finalePending == null ? "" : finalePending;
    }

    /**
     * @return how many times in a row the pending finale has been lost
     */
    public int getFinaleFails() {
        return finaleFails;
    }

    /**
     * @param finaleFails how many times in a row the pending finale has been lost
     */
    public void setFinaleFails(int finaleFails) {
        this.finaleFails = finaleFails;
    }

    /**
     * @return names of the phases whose finale has been defeated at least once
     */
    public Set<String> getDefeatedFinales() {
        if (defeatedFinales == null) {
            defeatedFinales = new HashSet<>();
        }
        return defeatedFinales;
    }

    /**
     * @param defeatedFinales names of the phases whose finale has been defeated
     */
    public void setDefeatedFinales(Set<String> defeatedFinales) {
        this.defeatedFinales = defeatedFinales;
    }
}
