package com.astra.sim;

import java.util.Arrays;

/**
 * Who stands on which cell, and the way finder. A* over eight neighbours with whole-number
 * costs; ties are broken by the order of insertion, so every platform finds the same way.
 */
public final class Grid {
    public static final int TILE = 1000;
    private static final int STRAIGHT = 10;
    private static final int DIAGONAL = 14;
    /** Added for every cell of the building one wants to reach: nobody walks through a house if there is a way around it. */
    private static final int INDOORS = 40;
    /** What a tile costs with a building that has to go first, where walls have a price of their own: so many times the usual. */
    private static final int THROUGH = 10;
    /** Whoever is made to break walls hardly minds one. */
    public static final int RAM = 1;
    private static final int RAMMED = 5;
    /** How somebody deals with walls: breaks them, gets over all of them, only uses the gates, or uses gates and breaks walls. */
    public static final int BREAKS = 0;
    public static final int CLIMBS = 1;
    public static final int GATES = 2;
    public static final int SLIPS = 3;
    private static final int[] DX = {1, 0, -1, 0, 1, -1, -1, 1};
    private static final int[] DY = {0, 1, 0, -1, 1, 1, -1, -1};

    public final int size;
    /** 0 = free, otherwise structure index + 1. */
    private final int[] blocks;
    private final int[] walls;
    /** Walls that open for the town's own people. */
    private final boolean[] gates;
    /** Ground on which every step costs twice as much. */
    private final boolean[] rough;
    private final int wallCost;
    private final int climbCost;

    private final int[] cost;
    private final int[] from;
    /** In which search a cell was reached, and in which one it was done with. So nothing has to be wiped between two searches. */
    private final int[] reached;
    private final int[] closed;
    private int search;
    /** Only where walls have a price of their own: what it is made of, the level of each wall, how many have chosen it, and which ones do not get cheaper by that. */
    private int least;
    private int most;
    private int[] levels = new int[0];
    private int[] crowd = new int[0];
    private boolean[] firm = new boolean[0];
    /** What the distance to the target makes of the price, in thousandths, for the search that runs. */
    private int push;
    /** Cells to look at next, in rows of equal cost. In every row they go in the order in which they came. */
    private int[] cells = new int[1024];
    /** Who comes after this one in the same row, -1 for nobody. */
    private int[] after = new int[1024];
    private int count;
    private int left;
    /** The first and the last of every row; first is -1 where a row is empty. */
    private int[] first = new int[1024];
    private int[] last = new int[1024];
    private int lowest;
    private int highest;

    /** A prime number, so that questions which are alike do not end up in the same place. */
    private static final int REMEMBERED = 509;
    private static final int[] NO_WAY = new int[0];
    /** Ways that were found since the town last changed: a crowd that wants to go to the same place asks for the same way again and again. */
    private final long[] asked = new long[REMEMBERED];
    private final int[][] answers = new int[REMEMBERED][];

    /** wallCost: what an attacker asks for a wall that has to be broken. climbCost: what a defender asks for one without a gate. */
    public Grid(int size, int wallCost, int climbCost) {
        this.size = size;
        this.wallCost = wallCost;
        this.climbCost = climbCost;
        int cells = size * size;
        blocks = new int[cells];
        walls = new int[cells];
        gates = new boolean[cells];
        rough = new boolean[cells];
        cost = new int[cells];
        from = new int[cells];
        reached = new int[cells];
        closed = new int[cells];
        Arrays.fill(first, -1);
    }

    /** From now on a wall costs between so many times what a tile costs, and what its level adds. */
    public void price(int least, int most, int structures) {
        this.least = least;
        this.most = most;
        levels = new int[structures];
        crowd = new int[structures];
        firm = new boolean[structures];
    }

    public void roughen(int cell) {
        rough[cell] = true;
    }

    /** A wall that is firm costs the same however many work on it. */
    public void level(int wall, int level, boolean isFirm) {
        levels[wall] = level;
        firm[wall] = isFirm;
    }

    /** Somebody has chosen this wall, or has been called away from it. */
    public void choose(int wall, int by) {
        crowd[wall] = Math.max(0, crowd[wall] + by);
        forget();
    }

    public int crowd(int wall) {
        return crowd.length == 0 ? 0 : crowd[wall];
    }

    /** {@code court}: the tiles of the square that stay free, one bit for each. */
    public void block(int x, int y, int footprint, int court, int index, boolean wall, boolean opens) {
        forget();
        for (int j = y; j < y + footprint; j++) {
            for (int i = x; i < x + footprint; i++) {
                if ((court >> ((j - y) * footprint + i - x) & 1) != 0) {
                    continue;
                }
                if (wall) {
                    walls[j * size + i] = index + 1;
                    gates[j * size + i] = opens;
                } else {
                    blocks[j * size + i] = index + 1;
                }
            }
        }
    }

    /** What stands in the court of a building stays. */
    public void clear(int x, int y, int footprint, int index) {
        forget();
        for (int j = y; j < y + footprint; j++) {
            for (int i = x; i < x + footprint; i++) {
                int cell = j * size + i;
                blocks[cell] = blocks[cell] == index + 1 ? 0 : blocks[cell];
                walls[cell] = walls[cell] == index + 1 ? 0 : walls[cell];
            }
        }
    }

    public int cellAt(int px, int py) {
        int cx = Math.min(size - 1, Math.max(0, px / TILE));
        int cy = Math.min(size - 1, Math.max(0, py / TILE));
        return cy * size + cx;
    }

    public int centreX(int cell) {
        return cell % size * TILE + TILE / 2;
    }

    public int centreY(int cell) {
        return cell / size * TILE + TILE / 2;
    }

    /** Structure index of the wall on this cell, or -1. */
    public int wallOn(int cell) {
        return walls[cell] - 1;
    }

    public boolean gateOn(int cell) {
        return walls[cell] != 0 && gates[cell];
    }

    /** Structure index of the building on this cell, or -1. */
    public int buildingOn(int cell) {
        return blocks[cell] - 1;
    }

    /** Neither a building nor a wall, and not outside. */
    public boolean open(int cx, int cy) {
        return cx >= 0 && cy >= 0 && cx < size && cy < size && blocks[cy * size + cx] == 0 && walls[cy * size + cx] == 0;
    }

    private void forget() {
        for (int i = 0; i < REMEMBERED; i++) {
            answers[i] = null;
        }
    }

    private boolean solid(int cell, int goal) {
        return blocks[cell] != 0 && blocks[cell] != goal + 1;
    }

    /**
     * Cells from start (exclusive) to the target cell. {@code goal} is the structure that may be
     * entered (-1 for none). {@code manner}: what walls are to whoever asks. Null when there is no way. {@code breaking} asks for the way
     * there would be if buildings could be crossed like walls: it shows what is in the way. {@code stride}: how much whoever asks would rather go around a wall, see
     * Battle; RAM for whoever is made to break them, and 0 where every wall costs the same.
     */
    public int[] path(int start, int target, int goal, int manner, boolean breaking, int stride) {
        int cells = size * size;
        push = stride > RAM ? push(start, target, stride) : -stride;
        long question = (((stride * 8192L + goal + 1L) * 8 + manner * 2 + (breaking ? 1 : 0)) * cells + target) * cells + start;
        int place = (int) (question % REMEMBERED);
        if (answers[place] == null || asked[place] != question) {
            int[] way = seek(start, target, goal, manner, breaking);
            asked[place] = question;
            answers[place] = way == null ? NO_WAY : way;
        }
        return answers[place] == NO_WAY ? null : answers[place];
    }

    private int[] seek(int start, int target, int goal, int manner, boolean breaking) {
        search++;
        for (int i = 0; i <= highest; i++) {
            first[i] = -1;
        }
        count = 0;
        left = 0;
        lowest = Integer.MAX_VALUE;
        highest = 0;
        int tx = target % size;
        int ty = target / size;
        cost[start] = 0;
        reached[start] = search;
        from[start] = -1;
        push(estimate(start % size, start / size, tx, ty), start);
        while (left > 0) {
            int cell = pop();
            if (closed[cell] == search) {
                continue;
            }
            if (cell == target) {
                return trace(cell);
            }
            closed[cell] = search;
            int cx = cell % size;
            int cy = cell / size;
            for (int d = 0; d < 8; d++) {
                int nx = cx + DX[d];
                int ny = cy + DY[d];
                if (nx < 0 || ny < 0 || nx >= size || ny >= size) {
                    continue;
                }
                int next = ny * size + nx;
                if (closed[next] == search) {
                    continue;
                }
                boolean building = solid(next, goal);
                if (building && !breaking) {
                    continue;
                }
                boolean open = walls[next] == 0 || manner == CLIMBS || (manner != BREAKS && gates[next]);
                if (!open && manner == GATES) {
                    continue;
                }
                if (d >= 4) { // no cutting of corners, and walls are met head-on
                    if (building || !open) {
                        continue;
                    }
                    int a = cy * size + nx;
                    int b = ny * size + cx;
                    if (solid(a, goal) || solid(b, goal) || (manner != CLIMBS && (walls[a] != 0 || walls[b] != 0))) {
                        continue;
                    }
                }
                int step = d < 4 ? STRAIGHT : DIAGONAL;
                if (building || !open) {
                    step = most == 0 ? step + wallCost : building ? STRAIGHT * THROUGH : STRAIGHT * toll(walls[next] - 1);
                } else if (walls[next] != 0 && !gates[next]) {
                    step += climbCost;
                } else if (blocks[next] != 0) {
                    step += INDOORS;
                }
                step = rough[next] ? 2 * step : step;
                int total = cost[cell] + step;
                if (reached[next] != search || total < cost[next]) {
                    reached[next] = search;
                    cost[next] = total;
                    from[next] = cell;
                    push(total + estimate(nx, ny, tx, ty), next);
                }
            }
        }
        return null;
    }

    /** Three quarters of a power of the distance and half of one of the speed, in thousandths; both are in the stride already as far as they do not depend on the way. */
    private int push(int start, int target, int stride) {
        long dx = start % size - target % size;
        long dy = start / size - target / size;
        long far = Battle.root((dx * dx + dy * dy) * TILE * TILE);
        return Battle.root(far * Battle.root(far * TILE) / TILE * stride);
    }

    /** How many times the usual price a tile with this wall costs. */
    private int toll(int wall) {
        int others = firm[wall] ? 1 : crowd[wall] + 1;
        if (push == -RAM) {
            return Math.max(1, RAMMED / others);
        }
        int price = Math.max(least * TILE, Math.min(most * TILE, push / others)) + levels[wall] * TILE / 3 - 3 * TILE;
        return Math.max(1, price / TILE);
    }

    private static int estimate(int ax, int ay, int bx, int by) {
        int dx = Math.abs(ax - bx);
        int dy = Math.abs(ay - by);
        return STRAIGHT * Math.max(dx, dy) + (DIAGONAL - STRAIGHT) * Math.min(dx, dy);
    }

    private int[] trace(int cell) {
        int n = 0;
        for (int c = cell; from[c] >= 0; c = from[c]) {
            n++;
        }
        int[] way = new int[n];
        for (int c = cell; from[c] >= 0; c = from[c]) {
            way[--n] = c;
        }
        return way;
    }

    private void push(int row, int cell) {
        if (count == cells.length) {
            cells = Arrays.copyOf(cells, count * 2);
            after = Arrays.copyOf(after, count * 2);
        }
        if (row >= first.length) {
            int from = first.length;
            first = Arrays.copyOf(first, row * 2);
            last = Arrays.copyOf(last, row * 2);
            for (int i = from; i < first.length; i++) {
                first[i] = -1;
            }
        }
        cells[count] = cell;
        after[count] = -1;
        if (first[row] < 0) {
            first[row] = count;
        } else {
            after[last[row]] = count;
        }
        last[row] = count;
        count++;
        left++;
        lowest = Math.min(lowest, row);
        highest = Math.max(highest, row);
    }

    private int pop() {
        while (first[lowest] < 0) {
            lowest++;
        }
        int entry = first[lowest];
        first[lowest] = after[entry];
        left--;
        return cells[entry];
    }
}
