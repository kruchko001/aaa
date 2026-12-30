package com.astra.rules;

/** One thing a player does in the town. Unused fields stay at their defaults. */
public final class Action {
    /** Chosen by the client. A repeat of an answered id changes nothing. */
    public String id = "";
    public long seq;
    public String type = "";
    public String target = "";
    /** Below zero, here and wherever else a thing is named: something this device has made in a step that has not been answered yet, and the number it has given to it. */
    public int building;
    public int x;
    public int y;
    public int count = 1;
    /** How often a building is turned. */
    public int turn;
    /** Something that is used up with it: a speed-up, or whom a manual is for. Or the numbers of all other walls that are upgraded with this one, with commas between them. */
    public String item = "";
    /** Whatever is missing for the price is bought with Crowns. */
    public boolean crowns;
    /** So many Crowns for it the player has said yes to. 0 from an app that does not say so. */
    public long agreed;
    /** So many milliseconds before the newest step on that device it was done. */
    public int ago;
    /** The number the device has given to the first thing this has made. The player may have gone on with it already, so it counts. */
    public int made;
    /** So many more things it has made, with the numbers after that. */
    public int more;
}
