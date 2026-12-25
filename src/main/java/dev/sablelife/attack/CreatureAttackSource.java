package dev.sablelife.attack;

/** Authoritative core identity, independent of cosmetic names and entities. */
public interface CreatureAttackSource {
    java.util.UUID creatureOwner();
    default java.util.UUID creatureModule(){return null;}
    default String playerOwner(){return "";}
    default java.util.UUID playerOwnerId(){return null;}
}
