using System;
using System.Collections.Generic;

namespace Astra.Rules
{
    /// <summary>One thing a player does in the town. Unused fields stay at their defaults.</summary>
    public sealed class PlayerAction {
        /// <summary>Chosen by the client. A repeat of an answered id changes nothing.</summary>
        public string id = "";
        public long seq;
        public string type = "";
        public string target = "";
        /// <summary>Below zero, here and wherever else a thing is named: something this device has made in a step that has not been answered yet, and the number it has given to it.</summary>
        public int building;
        public int x;
        public int y;
        public int count = 1;
        /// <summary>How often a building is turned.</summary>
        public int turn;
        /// <summary>Something that is used up with it: a speed-up, or whom a manual is for. Or the numbers of all other walls that are raised with this one, by its price or by manuals, with commas between them.</summary>
        public string item = "";
        /// <summary>Whatever is missing for the price is bought with Crowns.</summary>
        public bool crowns;
        /// <summary>So many Crowns for it the player has said yes to. 0 from an app that does not say so.</summary>
        public long agreed;
        /// <summary>So many milliseconds before the newest step on this device it was done.</summary>
        public int ago;
        /// <summary>The number this device has given to the first thing this has made. The player may have gone on with it already, so it counts.</summary>
        public int made;
        /// <summary>So many more things it has made, with the numbers after that.</summary>
        public int more;

        /// <summary>The same step with other numbers for the things it names.</summary>
        public PlayerAction Named(Func<int, int> to) {
            PlayerAction a = (PlayerAction)MemberwiseClone();
            if (VillageRules.Names(this)) a.building = to(building);
            if (VillageRules.NamesThree(this)) (a.x, a.y) = (to(x), to(y));
            if ((type == "upgrade" || type == "use" && building != 0) && item != "") a.item = string.Join(",", System.Array.ConvertAll(item.Split(','), n => to(int.Parse(n)))); // the other walls that are raised with it
            return a;
        }

        /// <summary>The same step, told so much later.</summary>
        public PlayerAction Older(int ms, int most) {
            PlayerAction a = (PlayerAction)MemberwiseClone();
            a.ago = System.Math.Min(most, ago + ms);
            return a;
        }
    }
}
