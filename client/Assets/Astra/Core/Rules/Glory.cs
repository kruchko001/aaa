// Written by tools/twin.py from server/core/src/main/java/com/astra/rules/Glory.java. Change that file, not this one.
using System;
using System.Collections.Generic;
using static Astra.Rules.Content;

namespace Astra.Rules
{
    /// <summary>The Tournament of Glory. Glory puts an alliance into a division and gives it some stars there; stars are counted here through
    /// all divisions, from 1 on; an alliance that has not won a World War yet stands before the first one and has none. Only a World War brings
    /// glory. It falls again at the end of every gauntlet and while no war is fought.</summary>
    public sealed class Glory {
        /// <summary>So much more or less glory on the other side is worth one percent more or less in a war, up to a limit.</summary>
        private const int APART = 100;
        private const int MOST_MORE = 80;
        private const int MOST_LESS = 50;

        private readonly AllianceDef def;
        private readonly TournamentDef rules;

        public Glory(Content content) {
            this.def = content.alliances;
            this.rules = def.tournament;
        }

        /// <summary>Counted from 0.</summary>
        public int Division(int star) {
            return (star - 1) / rules.stars;
        }

        /// <summary>One to five.</summary>
        public int StarsIn(int star) {
            return (star - 1) % rules.stars + 1;
        }

        /// <summary>The very last star there is.</summary>
        public int Last() {
            return def.divisions.Count * rules.stars;
        }

        /// <summary>The glory at which a star begins.</summary>
        public int From(int star) {
            return def.divisions[Division(star)].stars[StarsIn(star) - 1];
        }

        /// <summary>What an alliance has before its first win: one less than the first star asks for.</summary>
        public int Before() {
            return From(1) - 1;
        }

        /// <summary>Whoever is in the tournament stays in it.</summary>
        private int Least(int glory) {
            return Math.Min(glory, From(1));
        }

        /// <summary>0 before the first win.</summary>
        public int Star(int glory) {
            if (glory < From(1)) {
                return 0;
            }
            int star = 1;
            while (star < Last() && From(star + 1) <= glory) {
                star++;
            }
            return star;
        }

        /// <summary>What is left when a gauntlet ends. wars is how many World Wars were begun in it: without any an alliance starts anew. won is how many new stars it has reached: with too
        /// few it goes down a division. Otherwise it stays in its own and falls by two stars, or to a little above the first one; in the last division everybody does that.</summary>
        public int Fallen(int glory, int wars, int won) {
            int star = Star(glory);
            if (star == 0 || wars == 0) {
                return Math.Min(glory, Before());
            }
            int division = Division(star);
            if (won < rules.leastStars && division > 0) {
                return Low(division - 1);
            }
            bool high = StarsIn(star) > rules.low && division < def.divisions.Count - 1;
            return high ? From(star - rules.fall) : Math.Min(glory, Low(division));
        }

        /// <summary>A little above the beginning of a division.</summary>
        private int Low(int division) {
            return From(division * rules.stars + 1) + rules.above;
        }

        /// <summary>What is left after too many days without a World War.</summary>
        public int Faded(int glory) {
            int star = Star(glory);
            return star == 0 ? glory : Division(star) == 0 ? Before() : Math.Min(glory, Low(Division(star)));
        }

        /// <summary>What a war is about: more the more members fight in it, and the more advanced they are. people are those of both sides, eras the sum of their ages.</summary>
        public int Stake(int people, int eras) {
            return (people * def.gloryMember + eras) / 2;
        }

        /// <summary>What a war brings or takes, for an even one the whole stake or a part of it. Beating somebody with more glory is worth more, losing to them costs less. wins is how many wins
        /// in a row this one makes; from the second on a win counts twice, but for the part that is the same for every win. A draw changes nothing.</summary>
        public int Worth(string result, int stake, int mine, int theirs, int wins) {
            int usual = stake * def.glory.Get(result) / 100;
            int apart = Math.Max(-MOST_LESS, Math.Min(MOST_MORE, (theirs - mine) / APART));
            if (result == "win") {
                return rules.always + usual * (100 + apart) / 100 * (wins >= rules.streak ? 2 : 1);
            }
            return result == "draw" ? usual : Math.Max(Least(mine) - mine, Math.Min(-1, usual * (100 - apart) / 100));
        }

        /// <summary>What reaching this star brings to a member whose town is of this age, once in a gauntlet.</summary>
        public RewardDef Reward(int star, int era) {
            return Goods.Tier(rules.rewards[Division(star)][StarsIn(star) - 1], era);
        }

        /// <summary>Seasons are numbered through; so are gauntlets, each of which is some seasons long.</summary>
        public int Gauntlet(int season) {
            return season / rules.gauntlet;
        }

        /// <summary>The first season of the next gauntlet.</summary>
        public int NextFrom(int season) {
            return (Gauntlet(season) + 1) * rules.gauntlet;
        }
    }
}
