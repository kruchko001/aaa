// Written by tools/twin.py from server/core/src/main/java/com/astra/sim/Grid.java. Change that file, not this one.
using System;
using System.Collections.Generic;

namespace Astra.Sim
{
    /// <summary>Who stands on which cell, and the way finder. A* over eight neighbours with whole-number
    /// costs; ties are broken by the order of insertion, so every platform finds the same way.</summary>
    public sealed class Grid {
        public const int TILE = 1000;
        private const int STRAIGHT = 10;
        private const int DIAGONAL = 14;
        /// <summary>Added for every cell of the building one wants to reach: nobody walks through a house if there is a way around it.</summary>
        private const int INDOORS = 40;
        /// <summary>What a tile costs with a building that has to go first, where walls have a price of their own: so many times the usual.</summary>
        private const int THROUGH = 10;
        /// <summary>Whoever is made to break walls hardly minds one.</summary>
        public const int RAM = 1;
        private const int RAMMED = 5;
        /// <summary>How somebody deals with walls: breaks them, gets over all of them, only uses the gates, or uses gates and breaks walls.</summary>
        public const int BREAKS = 0;
        public const int CLIMBS = 1;
        public const int GATES = 2;
        public const int SLIPS = 3;
        private static readonly int[] DX = {1, 0, -1, 0, 1, -1, -1, 1};
        private static readonly int[] DY = {0, 1, 0, -1, 1, 1, -1, -1};

        public readonly int size;
        /// <summary>0 = free, otherwise structure index + 1.</summary>
        private readonly int[] blocks;
        private readonly int[] walls;
        /// <summary>Walls that open for the town's own people.</summary>
        private readonly bool[] gates;
        /// <summary>Ground on which every step costs twice as much.</summary>
        private readonly bool[] rough;
        private readonly int wallCost;
        private readonly int climbCost;

        private readonly int[] cost;
        private readonly int[] from;
        /// <summary>In which search a cell was reached, and in which one it was done with. So nothing has to be wiped between two searches.</summary>
        private readonly int[] reached;
        private readonly int[] closed;
        private int search;
        /// <summary>Only where walls have a price of their own: what it is made of, the level of each wall, how many have chosen it, and which ones do not get cheaper by that.</summary>
        private int least;
        private int most;
        private int[] levels = new int[0];
        private int[] crowd = new int[0];
        private bool[] firm = new bool[0];
        /// <summary>What the distance to the target makes of the price, in thousandths, for the search that runs.</summary>
        private int push;
        /// <summary>Cells to look at next, in rows of equal cost. In every row they go in the order in which they came.</summary>
        private int[] cells = new int[1024];
        /// <summary>Who comes after this one in the same row, -1 for nobody.</summary>
        private int[] after = new int[1024];
        private int count;
        private int left;
        /// <summary>The first and the last of every row; first is -1 where a row is empty.</summary>
        private int[] first = new int[1024];
        private int[] last = new int[1024];
        private int lowest;
        private int highest;

        /// <summary>A prime number, so that questions which are alike do not end up in the same place.</summary>
        private const int REMEMBERED = 509;
        private static readonly int[] NO_WAY = new int[0];
        /// <summary>Ways that were found since the town last changed: a crowd that wants to go to the same place asks for the same way again and again.</summary>
        private readonly long[] asked = new long[REMEMBERED];
        private readonly int[][] answers = new int[REMEMBERED][];

        /// <summary>wallCost: what an attacker asks for a wall that has to be broken. climbCost: what a defender asks for one without a gate.</summary>
        public Grid(int size, int wallCost, int climbCost) {
            this.size = size;
            this.wallCost = wallCost;
            this.climbCost = climbCost;
            int cells = size * size;
            blocks = new int[cells];
            walls = new int[cells];
            gates = new bool[cells];
            rough = new bool[cells];
            cost = new int[cells];
            from = new int[cells];
            reached = new int[cells];
            closed = new int[cells];
            Arrays.fill(first, -1);
        }

        /// <summary>From now on a wall costs between so many times what a tile costs, and what its level adds.</summary>
        public void Price(int least, int most, int structures) {
            this.least = least;
            this.most = most;
            levels = new int[structures];
            crowd = new int[structures];
            firm = new bool[structures];
        }

        public void Roughen(int cell) {
            rough[cell] = true;
        }

        /// <summary>A wall that is firm costs the same however many work on it.</summary>
        public void Level(int wall, int level, bool isFirm) {
            levels[wall] = level;
            firm[wall] = isFirm;
        }

        /// <summary>Somebody has chosen this wall, or has been called away from it.</summary>
        public void Choose(int wall, int by) {
            crowd[wall] = Math.Max(0, crowd[wall] + by);
            Forget();
        }

        public int Crowd(int wall) {
            return crowd.Length == 0 ? 0 : crowd[wall];
        }

        /// <summary>court: the tiles of the square that stay free, one bit for each.</summary>
        public void Block(int x, int y, int footprint, int court, int index, bool wall, bool opens) {
            Forget();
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

        /// <summary>What stands in the court of a building stays.</summary>
        public void Clear(int x, int y, int footprint, int index) {
            Forget();
            for (int j = y; j < y + footprint; j++) {
                for (int i = x; i < x + footprint; i++) {
                    int cell = j * size + i;
                    blocks[cell] = blocks[cell] == index + 1 ? 0 : blocks[cell];
                    walls[cell] = walls[cell] == index + 1 ? 0 : walls[cell];
                }
            }
        }

        public int CellAt(int px, int py) {
            int cx = Math.Min(size - 1, Math.Max(0, px / TILE));
            int cy = Math.Min(size - 1, Math.Max(0, py / TILE));
            return cy * size + cx;
        }

        public int CentreX(int cell) {
            return cell % size * TILE + TILE / 2;
        }

        public int CentreY(int cell) {
            return cell / size * TILE + TILE / 2;
        }

        /// <summary>Structure index of the wall on this cell, or -1.</summary>
        public int WallOn(int cell) {
            return walls[cell] - 1;
        }

        public bool GateOn(int cell) {
            return walls[cell] != 0 && gates[cell];
        }

        /// <summary>Structure index of the building on this cell, or -1.</summary>
        public int BuildingOn(int cell) {
            return blocks[cell] - 1;
        }

        /// <summary>Neither a building nor a wall, and not outside.</summary>
        public bool Open(int cx, int cy) {
            return cx >= 0 && cy >= 0 && cx < size && cy < size && blocks[cy * size + cx] == 0 && walls[cy * size + cx] == 0;
        }

        private void Forget() {
            for (int i = 0; i < REMEMBERED; i++) {
                answers[i] = null;
            }
        }

        private bool Solid(int cell, int goal) {
            return blocks[cell] != 0 && blocks[cell] != goal + 1;
        }

        /// <summary>Cells from start (exclusive) to the target cell. goal is the structure that may be
        /// entered (-1 for none). manner: what walls are to whoever asks. Null when there is no way. breaking asks for the way
        /// there would be if buildings could be crossed like walls: it shows what is in the way. stride: how much whoever asks would rather go around a wall, see
        /// Battle; RAM for whoever is made to break them, and 0 where every wall costs the same.</summary>
        public int[] Path(int start, int target, int goal, int manner, bool breaking, int stride) {
            int cells = size * size;
            push = stride > RAM ? Push(start, target, stride) : -stride;
            long question = (((stride * 8192L + goal + 1L) * 8 + manner * 2 + (breaking ? 1 : 0)) * cells + target) * cells + start;
            int place = (int)(question % REMEMBERED);
            if (answers[place] == null || asked[place] != question) {
                int[] way = Seek(start, target, goal, manner, breaking);
                asked[place] = question;
                answers[place] = way == null ? NO_WAY : way;
            }
            return answers[place] == NO_WAY ? null : answers[place];
        }

        private int[] Seek(int start, int target, int goal, int manner, bool breaking) {
            search++;
            for (int i = 0; i <= highest; i++) {
                first[i] = -1;
            }
            count = 0;
            left = 0;
            lowest = int.MaxValue;
            highest = 0;
            int tx = target % size;
            int ty = target / size;
            cost[start] = 0;
            reached[start] = search;
            from[start] = -1;
            Push(Estimate(start % size, start / size, tx, ty), start);
            while (left > 0) {
                int cell = Pop();
                if (closed[cell] == search) {
                    continue;
                }
                if (cell == target) {
                    return Trace(cell);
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
                    bool building = Solid(next, goal);
                    if (building && !breaking) {
                        continue;
                    }
                    bool open = walls[next] == 0 || manner == CLIMBS || (manner != BREAKS && gates[next]);
                    if (!open && manner == GATES) {
                        continue;
                    }
                    if (d >= 4) { // no cutting of corners, and walls are met head-on
                        if (building || !open) {
                            continue;
                        }
                        int a = cy * size + nx;
                        int b = ny * size + cx;
                        if (Solid(a, goal) || Solid(b, goal) || (manner != CLIMBS && (walls[a] != 0 || walls[b] != 0))) {
                            continue;
                        }
                    }
                    int step = d < 4 ? STRAIGHT : DIAGONAL;
                    if (building || !open) {
                        step = most == 0 ? step + wallCost : building ? STRAIGHT * THROUGH : STRAIGHT * Toll(walls[next] - 1);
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
                        Push(total + Estimate(nx, ny, tx, ty), next);
                    }
                }
            }
            return null;
        }

        /// <summary>Three quarters of a power of the distance and half of one of the speed, in thousandths; both are in the stride already as far as they do not depend on the way.</summary>
        private int Push(int start, int target, int stride) {
            long dx = start % size - target % size;
            long dy = start / size - target / size;
            long far = Battle.Root((dx * dx + dy * dy) * TILE * TILE);
            return Battle.Root(far * Battle.Root(far * TILE) / TILE * stride);
        }

        /// <summary>How many times the usual price a tile with this wall costs.</summary>
        private int Toll(int wall) {
            int others = firm[wall] ? 1 : crowd[wall] + 1;
            if (push == -RAM) {
                return Math.Max(1, RAMMED / others);
            }
            int price = Math.Max(least * TILE, Math.Min(most * TILE, push / others)) + levels[wall] * TILE / 3 - 3 * TILE;
            return Math.Max(1, price / TILE);
        }

        private static int Estimate(int ax, int ay, int bx, int by) {
            int dx = Math.Abs(ax - bx);
            int dy = Math.Abs(ay - by);
            return STRAIGHT * Math.Max(dx, dy) + (DIAGONAL - STRAIGHT) * Math.Min(dx, dy);
        }

        private int[] Trace(int cell) {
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

        private void Push(int row, int cell) {
            if (count == cells.Length) {
                cells = Arrays.copyOf(cells, count * 2);
                after = Arrays.copyOf(after, count * 2);
            }
            if (row >= first.Length) {
                int from = first.Length;
                first = Arrays.copyOf(first, row * 2);
                last = Arrays.copyOf(last, row * 2);
                for (int i = from; i < first.Length; i++) {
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
            lowest = Math.Min(lowest, row);
            highest = Math.Max(highest, row);
        }

        private int Pop() {
            while (first[lowest] < 0) {
                lowest++;
            }
            int entry = first[lowest];
            first[lowest] = after[entry];
            left--;
            return cells[entry];
        }
    }
}
