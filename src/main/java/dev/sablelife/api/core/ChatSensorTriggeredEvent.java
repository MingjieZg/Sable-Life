package dev.sablelife.api.core;

import java.util.UUID;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.Event;

/** Read-only notification. Channel zero means event only. Posting it never grants ownership. */
public final class ChatSensorTriggeredEvent extends Event {
    private final ResourceKey<Level> dimension;
    private final UUID creatureId, moduleId, ruleId, playerId, eventId;
    private final long tick;
    private final int channel, strength;

    public ChatSensorTriggeredEvent(ResourceKey<Level> dimension, UUID creatureId, UUID moduleId,
                                    UUID ruleId, UUID playerId, long tick, int channel, int strength) {
        this.dimension=dimension;
        this.creatureId=creatureId;
        this.moduleId=moduleId;
        this.ruleId=ruleId;
        this.playerId=playerId;
        this.eventId=UUID.randomUUID();
        this.tick=tick;
        this.channel=channel;
        this.strength=strength;
    }
    public ResourceKey<Level> dimension(){return dimension;}
    public UUID creatureId(){return creatureId;}
    public UUID moduleId(){return moduleId;}
    public UUID ruleId(){return ruleId;}
    public UUID playerId(){return playerId;}
    public UUID eventId(){return eventId;}
    public long tick(){return tick;}
    public int channel(){return channel;}
    public int strength(){return strength;}
}
