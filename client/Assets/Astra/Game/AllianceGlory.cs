using System;
using System.Collections.Generic;
using System.Linq;
using Astra.Net;
using Astra.Rules;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>The Tournament of Glory: where the alliance stands, what the gauntlet still brings, and what is lost by waiting.</summary>
    internal sealed partial class AllianceWindows
    {
        /// <summary>So long before glory is lost the leaders are told.</summary>
        private const long WarnMs = 3 * 24 * 3_600_000L;

        /// <summary>"Renowned 3": the division, and the star in it.</summary>
        public static string Division(Content content, int glory) => Place(content, new Glory(content).Star(glory));

        /// <summary>The badge of a division, and a laurel for an alliance that is not in the tournament yet.</summary>
        public static Pic Badge(Content content, int glory)
        {
            Glory ladder = new(content);
            int star = ladder.Star(glory);
            return Icons.Of(star == 0 ? "sign/laurel" : "sign/glory-" + (ladder.Division(star) + 1));
        }

        private static string Place(Content content, int star)
        {
            if (star == 0) return Texts.Get("glory.none");
            Glory ladder = new(content);
            return Texts.Get("glory.place", content.alliances.divisions[ladder.Division(star)].name, ladder.StarsIn(star));
        }

        private void GloryTab(RectTransform column)
        {
            Glory ladder = new(Content);
            Gauntlet g = hall.glory;
            Content.TournamentDef rules = Alliances.tournament;
            int glory = hall.row.glory, star = ladder.Star(glory), division = ladder.Division(star);

            RectTransform head = Shelf(column, 136, Kit.Night);
            Kit.Size(Kit.Picture(head, Badge(Content, glory)), 120, 120);
            RectTransform words = Words(head, Texts.Get("glory"), "");
            Kit.Label(words, star == 0 ? Texts.Get("glory.none") : Alliances.divisions[division].name, 26, TextAnchor.MiddleLeft, Kit.Gold);
            RectTransform stars = Kit.Size(Kit.Row(words, 4), -1, 34);
            for (int i = 1; i <= rules.stars; i++) Kit.Size(Kit.Picture(stars, Icons.Of(i <= ladder.StarsIn(star) ? "sign/star" : "sign/star-off")), 32, 32);
            Kit.Label(words, star == 0 ? Texts.Get("glory.first") : star == ladder.Last() ? Texts.Get("glory.last", Texts.Number(glory)) : Texts.Get("glory.next", Texts.Number(glory), Texts.Number(ladder.From(star + 1) - glory)), 17, TextAnchor.MiddleLeft, Kit.Dim);
            Text ends = Kit.Size(Kit.Label(head, "", 19, TextAnchor.MiddleCenter, Kit.Gold), 190, 100);
            app.Windows.Live(() => ends.text = Texts.Get("glory.ends", Texts.Time(g.until - Client.Now)));

            RectTransform prizes = Shelf(column, 72, Kit.Plain);
            int ready = Client.Membership.stars;
            Text left = Words(prizes, Texts.Get("glory.rewards"), Texts.Get("glory.rewards.how")).GetComponentsInChildren<Text>()[1];
            if (ready > 0) app.Windows.Live(() => left.text = Texts.Get("glory.rewards.claim", Texts.Time(g.until - Client.Now)));
            IEnumerable<Content.RewardDef> Waiting() => Enumerable.Range(g.claimed + 1, Math.Max(0, g.best - g.claimed)).Select(i => ladder.Reward(i, Rules.Era(Village)));
            Button claim = Kit.Size(Kit.Button(prizes, Texts.Get("claim") + (ready > 0 ? " (" + ready + ")" : ""), () => app.MindAll(Waiting(), () => app.Run(async () =>
            {
                Bag got = await Client.ClaimGlory();
                await Afterwards(Load);
                app.Windows.Rebuild();
                app.Received(got);
            })), Kit.Go), 150, 54);
            claim.interactable = ready > 0;

            Words(Shelf(column, 62), Texts.Get("glory.streak", g.streak), Texts.Get("glory.streak.how", rules.streak));
            RectTransform decay = Words(Shelf(column, 62), Texts.Get("glory.decay"), Texts.Get("glory.decay.how", rules.idleDays));
            Text next = decay.GetComponentInChildren<Text>();
            app.Windows.Live(() => next.text = g.fadesAt == 0 ? Texts.Get("glory.decay") : Texts.Get("glory.decay.next", Texts.Time(g.fadesAt - Client.Now)));

            for (int i = Alliances.divisions.Count - 1; i >= 0; i--)
            {
                bool here = i == division && star > 0;
                RectTransform row = Shelf(column, 60, here ? Kit.Go : null);
                Kit.Size(Kit.Picture(row, Icons.Of("sign/glory-" + (i + 1))), 50, 50);
                Words(row, Alliances.divisions[i].name, Texts.Get("glory.from", Texts.Number(Alliances.divisions[i].stars[0])), here ? Kit.Gold : Kit.Ink);
                int which = i;
                Kit.Size(Kit.Button(row, Texts.Get("glory.rewards"), () => Stars(which), Kit.Plain, null, 16), 190, 44).name = "Button stars " + (i + 1);
            }
            Note(column, Texts.Get("glory.how", rules.fall), 50);
            Note(column, Texts.Get("glory.rewards.lapse"));
        }

        /// <summary>The stars of a division: the Glory at which each begins, and what it brings to a town of this age.</summary>
        private void Stars(int division) => app.Windows.Over(Alliances.divisions[division].name, column =>
        {
            Glory ladder = new(Content);
            for (int i = 0; i < Alliances.tournament.stars; i++)
            {
                RectTransform row = Shelf(column, 72);
                Kit.Size(Kit.Label(row, (i + 1).ToString(), 24, TextAnchor.MiddleRight, Kit.Gold), 26, 40);
                Kit.Size(Kit.Picture(row, Icons.Of("sign/star")), 34, 34);
                Kit.Size(Kit.Label(row, Texts.Get("glory.from", Texts.Number(Alliances.divisions[division].stars[i])), 17), 170, 40);
                Loot.Row(row, Content, Loot.Of(Rules, ladder.Reward(division * Alliances.tournament.stars + i + 1, Rules.Era(Village)), Rules.Era(Village)), 34, null, 430);
            }
        });

        /// <summary>Whoever can begin a war is told in time that waiting costs glory.</summary>
        private void Warn(RectTransform column)
        {
            Gauntlet g = hall.glory;
            if (!Needs(CoLeader) || g.fadesAt == 0 || g.fadesAt - Client.Now > WarnMs) return;
            RectTransform row = Shelf(column, 60, Kit.Warn);
            Text words = Kit.Size(Kit.Label(row, "", 18), -1, 46, 1);
            app.Windows.Live(() => words.text = Texts.Get("glory.warn", Texts.Time(Math.Max(0, g.fadesAt - Client.Now))));
            Kit.Size(Kit.Button(row, Texts.Get("membership.tab.war"), () =>
            {
                Turn("war");
                app.Windows.Rebuild(false);
            }), 150, 46);
        }
    }
}
