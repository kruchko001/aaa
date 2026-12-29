using System.Collections.Generic;
using System.Linq;
using Astra.Rules;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>
    /// The Encyclopedia: what each system is about, page by page. The question mark in the corner of a window opens it at the right place,
    /// and closing it brings that window back.
    /// </summary>
    internal sealed class Encyclopedia
    {
        private const float Cell = 168, Gap = 6, Title = 44;

        private readonly App app;
        private string topic = "", page = "";
        /// <summary>Where the row of topics was moved to; null for a window that has just been opened.</summary>
        private RectTransform strip;

        public Encyclopedia(App app) => this.app = app;

        private List<Content.TopicDef> Topics => app.Client.Content.encyclopedia;

        /// <summary>For the window that is being built: its question mark leads to this page, or to the beginning of the topic.</summary>
        public void Explains(string about, string first = "") => app.Windows.About(() => Open(about, first));

        /// <summary>Without a topic it opens where it was closed.</summary>
        public void Open(string about = "", string first = "")
        {
            if (about.Length > 0) (topic, page) = (about, first);
            strip = null;
            app.Windows.Over(Texts.Get("encyclopedia"), Show);
        }

        private void Turn(string to, string first)
        {
            (topic, page) = (to, first);
            app.Windows.Rebuild(false);
        }

        private void Show(RectTransform column)
        {
            int number = Mathf.Max(0, Topics.FindIndex(t => t.id == topic));
            Content.TopicDef about = Topics[number];
            int open = Mathf.Max(0, about.pages.FindIndex(p => p.id == page));
            Choice(number);
            if (about.era > app.Client.Rules.Era(app.Client.Shown)) TownWindows.Note(column, app.TownWindows.NeedsEra(about.era), Kit.Gold);
            for (int i = 0; i < about.pages.Count; i++)
            {
                Content.PageDef p = about.pages[i];
                if (i == open)
                {
                    RectTransform sheet = Kit.Plate(column, 100, 10, Kit.Paper);
                    app.Windows.Reveal(sheet);
                    RectTransform words = Kit.Size(Kit.Column(sheet, 6, TextAnchor.MiddleLeft), -1, -1, 1);
                    words.GetComponent<VerticalLayoutGroup>().childForceExpandWidth = true;
                    TownWindows.Named(words, p.name, 22);
                    Kit.Label(words, Words(p), 19, TextAnchor.MiddleLeft, Kit.Brown);
                    continue;
                }
                Key other = Kit.Size(Kit.Button(column, "", () => Turn(about.id, p.id), Kit.Shelf), -1, Title);
                other.name = "Button page " + p.id;
                Kit.Fill(Kit.OneLine(Kit.Label(other.Face, p.name, 19)).rectTransform, 16, 0, 16, 0);
            }
            RectTransform foot = app.Windows.Foot();
            Step(foot, "back", about, open - 1, true);
            Kit.Size(Kit.Over(foot, Texts.Get("encyclopedia.page", open + 1, about.pages.Count), 22, TextAnchor.MiddleCenter), 160, 60).fontStyle = FontStyle.Bold;
            Step(foot, "next", about, open + 1, false);
        }

        /// <summary>What a page says, with the numbers that hold now.</summary>
        private static string Words(Content.PageDef p) => string.Format(p.info, p.numbers.Select(n => (object)Texts.Number(n)).ToArray());

        /// <summary>An arrow to the page before this one, or to the one after it.</summary>
        private void Step(RectTransform foot, string name, Content.TopicDef about, int to, bool left)
        {
            Key b = Kit.Size(Kit.Button(foot, "", () => Turn(about.id, about.pages[to].id), Kit.Sand), 76, 66);
            b.name = "Button page " + name;
            b.interactable = to >= 0 && to < about.pages.Count;
            Kit.Fill(Kit.Whole(b.Face, Icons.Part("arrow")), 8, 7, 8, 7).localScale = new Vector3(left ? -1 : 1, 1, 1);
        }

        /// <summary>All topics side by side, over the pages.</summary>
        private void Choice(int chosen)
        {
            float at = strip != null ? strip.anchoredPosition.x : -Mathf.Clamp((chosen + 0.5f) * (Cell + Gap) - 406, 0, Topics.Count * (Cell + Gap) - Gap - 812);
            strip = Kit.Strip(Kit.Size(Kit.Box(app.Windows.Head(), "Topics"), 812, 52), Gap);
            for (int i = 0; i < Topics.Count; i++)
            {
                Content.TopicDef t = Topics[i];
                Key cell = Kit.Size(Kit.Button(strip, "", () => Turn(t.id, ""), Kit.Shelf), Cell, 52);
                if (i == chosen) Kit.Chosen(cell);
                cell.name = "Button topic " + t.id;
                Kit.Pin(Kit.Whole(cell.Face, Icons.Of(Picture(t.id), 3)), 0, 0.5f, 6, 0, 40, 40);
                Kit.Fill(Kit.Unbroken(Kit.Label(cell.Face, t.name, 15), Cell - 58).rectTransform, 52, 2, 6, 2);
            }
            strip.anchoredPosition = new Vector2(at, 0);
        }

        private static string Picture(string id) => id switch
        {
            "museum" => "sign/museum",
            "war" => "sign/war-conqueror",
            "events" => "sign/event",
            "laws" => "sign/law",
            "library" => "building/library",
            "season" => "sign/season",
            "council" => "sign/councilor",
            "drones" => "sign/drone",
            "manufactory" => "building/manufactory",
            "glory" => "sign/glory",
            "detachments" => "sign/detachment-1",
            "commanders" => "sign/commander",
            "strikes" => "sign/strike",
            _ => "sign/question", // a topic that came with new data
        };
    }
}
