package com.astra.sim;

/** What a finished battle came to. Fixed at the step the battle stops. */
public final class BattleResult {
    public int ticks;
    public int percent;
    public int stars;
    public boolean coreFelled;
    /** The star for a quick victory is among them. */
    public boolean quick;
    public boolean defencesDown;
    /** food, gold, oil. */
    public long[] loot = new long[3];
    /** So many trade goods, the first ones of the record. */
    public int wares;
    /** Per army slot: never deployed, plus the living if every defence fell. */
    public int[] returning = new int[0];
    public int[] tacticsLeft = new int[0];
    /** Per army slot: the share of hitpoints a general has left, in percent. 100 for all others, and for a general who never came onto the field. */
    public int[] leaders = new int[0];
    /** The attacker's drone has been sent somewhere. */
    public boolean flown;
    /** The same for the only general there was in battles of older versions. */
    public int general = 100;
    /** State hash of the last step, as 16 hex digits. */
    public String hash = "";
}
