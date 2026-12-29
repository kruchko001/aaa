package com.astra.rules;

/** One thing a player does in the town. Unused fields stay at their defaults. */
public final class Action {
    /** Chosen by the client. A repeat of an answered id changes nothing. */
    public String id = "";
    public long seq;
    public String type = "";
    public String target = "";
    public int building;
    public int x;
    public int y;
    public int count = 1;
    /** How often a building is turned. */
    public int turn;
    /** Something that is used up with it: a speed-up, or whom a manual is for. */
    public String item = "";
    /** Whatever is missing for the price is bought with Crowns. */
    public boolean crowns;
    /** So many milliseconds before the newest step on that device it was done. */
    public int ago;
}
