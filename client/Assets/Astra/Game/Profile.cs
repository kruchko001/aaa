using Astra.Net;
using Astra.Rules;
using UnityEngine;

namespace Astra.Game
{
    /// <summary>Who somebody is and what they have done: the player, or whoever is visited.</summary>
    internal sealed class Profile
    {
        private readonly App app;

        public Profile(App app) => this.app = app;

        private GameClient Client => app.Client;

        public void Mine()
        {
            Village v = Client.Shown;
            Of(new Home
            {
                name = Client.Name, nation = v.nation, era = Client.Rules.Era(v), rating = Client.Rating, placed = Client.Placed, alliance = Client.Membership?.name ?? "", deeds = Client.Rules.achievements.Deeds(v),
            });
        }

        public void Of(Home h) => app.Windows.Open(Texts.Get("profile"), column =>
        {
            Content all = Client.Content;
            Content.BuildingDef center = all.Building("towncenter");
            Content.LeagueDef league = all.League(h.rating);
            RectTransform head = TownWindows.Shelf(column, Icons.Of(Pictures.Book.Role("building/" + center.id, h.nation), h.era, center.size), 150);
            RectTransform words = Kit.Size(Kit.Column(head, 2, TextAnchor.MiddleLeft), -1, -1, 1);
            Kit.Label(words, h.name, 26, TextAnchor.MiddleLeft, Kit.Gold);
            Kit.Label(words, Texts.Age(all, h.era), 19);
            Kit.Label(words, all.Nation(h.nation)?.name ?? Texts.Get("nation.none"), 19);
            Kit.Label(words, string.IsNullOrEmpty(h.alliance) ? Texts.Get("profile.alone") : h.alliance, 19);
            RectTransform rank = Kit.Size(Kit.Column(head, 2, TextAnchor.MiddleCenter), 190);
            Kit.Size(Kit.Picture(rank, Icons.Of(h.placed ? "sign/league-" + league.id : "sign/laurel")), 76, 76);
            Kit.Size(Kit.Label(rank, h.placed ? league.name : Texts.Get("league.none"), 17, TextAnchor.MiddleCenter), 190, 24);
            Kit.Size(Kit.Label(rank, Texts.Get("medals", Texts.Number(h.rating)), 17, TextAnchor.MiddleCenter, Kit.Dim), 190, 24);
            Deed(column, "sign/raid", Texts.Get("profile.attacks"), h.deeds.Or("raidsWon", 0));
            Deed(column, "sign/shield", Texts.Get("profile.defenses"), h.deeds.Or("defensesWon", 0));
            Deed(column, "building/alliancegate", Texts.Get("profile.donated"), h.deeds.Or("sent", 0));
            Deed(column, "building/barracks", Texts.Get("profile.received"), h.deeds.Or("received", 0));
            Deed(column, "sign/star", Texts.Get("profile.achievements"), h.deeds.Or("tiers", 0));
        });

        private static void Deed(RectTransform column, string sign, string name, long number)
        {
            RectTransform row = TownWindows.Shelf(column, Icons.Of(sign, 3, 3), 54);
            Kit.Size(Kit.Label(row, name, 20), -1, 40, 1);
            Kit.Size(Kit.Label(row, Texts.Number(number), 22, TextAnchor.MiddleRight, Kit.Gold), 170, 40);
        }
    }
}
