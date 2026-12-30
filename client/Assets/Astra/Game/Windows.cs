using System;
using System.Collections.Generic;
using System.Linq;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>
    /// One window at a time. A window is a function that builds its content from the current state; when the
    /// state changes it is built again, so no window can show something old. The content also says, while it is
    /// built, which frame it stands in: without a word it is a slab with a title and a well.
    /// </summary>
    internal sealed class Windows : MonoBehaviour
    {
        private enum Frame { Slab, Note, Hall, Field, Tray, Veil }

        /// <summary>How far the upper side of a slab and its lower edge lie inside its picture, and how far everything stays away from them.</summary>
        private const float Side = 15, Roof = 14, Lip = 33, Edge = 10;
        private const float TitleHigh = 58, FootHigh = 66, HeaderHigh = 76, TabHigh = 104, TabSeen = 48, SideTab = 148;
        /// <summary>The column of a window is always as wide as this, so that its rows are laid out for one width only.</summary>
        public const float Column = 812;

        private static readonly Skin Front = new("tab", "tab", "tab", 0.56f, Kit.Brown), Back = new("tab-off", "tab-off", "tab-off", 0.56f, Kit.Faded),
            SideFront = new("side", "side", "side", 0.06f, Kit.Brown), SideBack = new("side-off", "side-off", "side-off", 0.06f, Kit.Faded),
            Plaque = new("plaque", "plaque", "plaque", 0.2f);

        private readonly List<Action> live = new();
        private RectTransform root, safe, behind, front, body, header;
        private RawImage ground;
        private Image shade, top, slab, strip, well, trough, gilt;
        private Button outside;
        private Text title, more;
        private ScrollRect scroll;
        private Action<RectTransform> build;
        private Action closed, told;
        private Key about, cross, fold;
        private RectTransform first;
        private Frame frame;
        private string back = "", stone = "";
        private bool dirty, tabbed, footed, across, bare, whole;
        /// <summary>Where the sheet of a hall begins, how much of its width something beside it takes, and the room it was laid out for.</summary>
        private float sheet, beside;
        private RectTransform aside;
        private Vector2 room;
        /// <summary>How much of the room above and below is taken up by strips that stay where they are.</summary>
        private float over, under;
        /// <summary>How high a note is.</summary>
        private float tall;
        private float nextLive;

        public bool IsOpen => build != null;
        /// <summary>So many were closed since somebody has tidied up after them.</summary>
        public int Shut { get; set; }
        /// <summary>The music of this window. Its content says so while it is built; without a word there is none, and the music goes on.</summary>
        public string Theme { get; set; } = "";
        /// <summary>News waits until this window is closed. Its content says so while it is built.</summary>
        public bool Alone { get; set; }

        public static Windows Make()
        {
            RectTransform canvas = Kit.Canvas("Windows", 30, true);
            Windows w = canvas.gameObject.AddComponent<Windows>();
            w.root = Kit.Box(canvas, "Window");
            // beside the slab, not around it: a click that nobody takes climbs to the parents
            w.shade = Kit.Part(w.root, "shade", true);
            w.outside = w.shade.gameObject.AddComponent<Button>();
            w.outside.transition = Selectable.Transition.None;
            w.outside.onClick.AddListener(w.Close);
            w.ground = Kit.Ground(w.root);
            w.top = Kit.Part(w.root, "stone", true);
            w.top.type = Image.Type.Tiled;
            w.safe = Kit.SafeArea(w.root);
            w.behind = Kit.Box(w.safe, "Tabs behind");
            w.fold = Kit.Sign(w.safe, "fold", w.Close, Kit.Flap); // it lies a little under the edge of the slab
            w.fold.transform.localScale = new Vector3(-1, 1, 1);
            Kit.Pin(Kit.Part(w.fold.Face, "flap-arrow"), 0.5f, 0.5f, 0, 2, 18, 34);
            w.slab = Kit.Part(w.safe, "slab", true);
            w.front = Kit.Box(w.safe, "Tab in front");
            w.strip = Kit.Part(w.safe, "title");
            w.well = Kit.Part(w.safe, "well");
            w.trough = Kit.Part(w.safe, "trough");
            w.aside = Kit.Box(w.safe, "Aside");
            w.header = Kit.Row(w.safe, 10);
            w.gilt = Kit.Part(w.safe, "sign");
            w.title = Kit.OneLine(Kit.Label(w.safe, "", 32, TextAnchor.MiddleCenter));
            Kit.Rim(w.title);
            w.more = Kit.OneLine(Kit.Label(w.safe, "", 18, TextAnchor.MiddleCenter, Kit.Faded));
            w.more.fontStyle = FontStyle.Italic;
            w.about = Kit.Sign(w.safe, "about", () => w.told?.Invoke(), Kit.Ask);
            w.cross = Kit.Sign(w.safe, "X", w.Close, Kit.Cross);
            w.body = Kit.Box(w.safe, "Body");
            w.root.gameObject.SetActive(false);
            return w;
        }

        public void Open(string name, Action<RectTransform> content, Action onClose = null) => Show(name, content, onClose, null);

        /// <summary>A window over the one that is open: whatever closes it brings that one back, just as it was.</summary>
        public void Over(string name, Action<RectTransform> content)
        {
            Action<RectTransform> before = build;
            Action after = closed;
            string was = title.text;
            float place = scroll == null ? 0 : Place;
            Open(name, content, before == null ? null : () => Show(was, before, after, place));
        }

        private void Show(string name, Action<RectTransform> content, Action onClose, float? place)
        {
            build = content;
            closed = onClose;
            title.text = name;
            root.gameObject.SetActive(true);
            Build(place);
        }

        public void Close()
        {
            if (build == null) return;
            Shut++;
            Action after = closed;
            build = null;
            closed = null;
            Theme = "";
            Alone = false;
            live.Clear();
            Empty();
            root.gameObject.SetActive(false);
            after?.Invoke();
        }

        /// <summary>Closes without what was planned for closing.</summary>
        public void Forget()
        {
            closed = null;
            Close();
        }

        public void MarkDirty() => dirty = true;

        public void Rebuild(bool keepPlace = true) => Build(keepPlace && scroll != null ? Place : null);

        /// <summary>How far the content has been moved: up, or to the left if it is a row of cards.</summary>
        private float Place => across ? -scroll.content.anchoredPosition.x : scroll.content.anchoredPosition.y;

        /// <summary>The entries of a list to which new ones come at its beginning, like a chat: whoever reads further down goes on seeing the same ones.</summary>
        private readonly List<(long id, RectTransform row)> entries = new();

        public void Entry(long id, RectTransform row) => entries.Add((id, row));

        private static float Top(RectTransform row) => -row.anchoredPosition.y - row.rect.height * (1 - row.pivot.y);

        /// <summary>The player sees the beginning of the content, or its end or nearly: what comes next can be laid out.</summary>
        public bool AtStart => scroll != null && Place < 1;
        public bool AtEnd => scroll != null && !across && scroll.content.rect.height - Place < 1.5f * scroll.viewport.rect.height;

        /// <summary>The place is counted from the beginning: what is loaded later makes a window longer, and it has to stay where it was. Without one it opens there, or at what Reveal says.</summary>
        private void Build(float? place)
        {
            if (build == null) return;
            (long id, float top) read = place > 1 && !across ? entries.Select(e => (e.id, top: Top(e.row))).FirstOrDefault(e => e.top >= place - 1) : default;
            entries.Clear();
            dirty = false;
            first = null;
            told = null;
            Theme = "";
            Alone = false;
            live.Clear();
            Empty();
            (frame, back, stone, more.text) = (Frame.Slab, "", "", "");
            tabbed = footed = across = bare = whole = false;
            over = under = beside = 0;
            Lay();
            RectTransform column = Kit.Scroll(body);
            scroll = body.GetComponentInChildren<ScrollRect>();
            Kit.Thumb(scroll, false);
            Action<RectTransform> mine = build;
            mine(column);
            if (build != mine) return; // the content closed the window, or opened another one
            about.gameObject.SetActive(told != null);
            if (Wide) Entitle();
            else title.enabled = frame != Frame.Veil;
            LayoutRebuilder.ForceRebuildLayoutImmediate(scroll.content);
            RectTransform all = scroll.content, seen = scroll.viewport;
            if (read.id != 0 && entries.Find(e => e.id == read.id).row is { } still) place += Top(still) - read.top;
            if (across) all.anchoredPosition = new Vector2(-Mathf.Clamp(place ?? (first == null ? 0 : first.anchoredPosition.x - first.rect.width), 0, Mathf.Max(0, all.rect.width - seen.rect.width)), 0);
            else all.anchoredPosition = new Vector2(all.anchoredPosition.x, Mathf.Clamp(place ?? (first == null ? 0 : -first.anchoredPosition.y - first.rect.height * 1.5f), 0, Mathf.Max(0, all.rect.height - seen.rect.height)));
            RunLive();
        }

        // ---------------------------------------------------------------- the frame

        /// <summary>
        /// The whole screen: a background, a header of stone or wood, and in the middle a well on a sheet of parchment that lets the background show on both sides.
        /// whole: the sheet takes up all the room beside its tabs.
        /// </summary>
        public void Hall(string background, string header = "stone", bool whole = false)
        {
            (frame, back, stone, this.whole) = (Frame.Hall, background, header, whole);
            Lay();
        }

        /// <summary>
        /// The whole screen without a sheet: what this window shows stands on the background itself. Its title hangs over that on a cloth, or it has the header of a hall.
        /// Returns the room below.
        /// </summary>
        public RectTransform Field(string background, string header = "cloth")
        {
            (frame, back, stone) = (Frame.Field, background, header);
            Lay();
            return body;
        }

        /// <summary>It takes the whole screen, with a background of its own.</summary>
        private bool Wide => frame is Frame.Hall or Frame.Field;

        /// <summary>Room beside the sheet of a hall, on the background itself, that stays where it is. The column gets as much narrower.</summary>
        public RectTransform Aside(float wide)
        {
            beside = wide;
            Lay();
            return aside;
        }

        /// <summary>A slab that comes from the right and leaves the town in sight. What this window shows stands on the slab itself.</summary>
        public void Tray()
        {
            frame = Frame.Tray;
            Lay();
        }

        /// <summary>A small slab for one thing: its title in brown, a line under it if there is one, and no cross.</summary>
        public void Note(float high = 440, string line = "")
        {
            (frame, tall, more.text) = (Frame.Note, high, line);
            Lay();
        }

        /// <summary>No slab at all: it gets dark, and what this window shows stands on the darkness. Returns the whole of the screen. Only its own buttons close it.</summary>
        public RectTransform Veil()
        {
            frame = Frame.Veil;
            Lay();
            return body;
        }

        /// <summary>No well: what this window shows stands on the slab itself, with wells of its own. It has a little more room there.</summary>
        public void Bare()
        {
            bare = true;
            Lay();
        }

        /// <summary>The colour of words that stand in the body by themselves: brown on the slab, light in a well.</summary>
        public Color Word => bare || frame == Frame.Tray ? Kit.Brown : Kit.Ink;

        /// <summary>Another title: what it is about has changed.</summary>
        public void Name(string name) => title.text = name;

        public string Title => title.text;

        /// <summary>What a hall shows in its header, from the left on.</summary>
        public RectTransform Header => header;

        /// <summary>Everything of the frame at its place. A slab is 912 wide, and as high as the screen allows; its tabs stick out above it.</summary>
        private void Lay()
        {
            bool hall = Wide, field = frame == Frame.Field, note = frame == Frame.Note, tray = frame == Frame.Tray, veil = frame == Frame.Veil, wood = stone == "wood";
            ground.gameObject.SetActive(hall);
            top.gameObject.SetActive(hall);
            header.gameObject.SetActive(hall);
            aside.gameObject.SetActive(beside > 0);
            gilt.gameObject.SetActive(false);
            shade.enabled = !hall;
            shade.color = tray ? new Color(1, 1, 1, 0.25f) : Color.white;
            outside.enabled = !veil;
            slab.gameObject.SetActive(!veil && !field);
            strip.gameObject.SetActive(!hall && !note && !veil);
            fold.gameObject.SetActive(tray);
            well.gameObject.SetActive(!tray && !bare && !veil && !field);
            trough.gameObject.SetActive(footed && !hall && !note);
            more.gameObject.SetActive(more.text.Length > 0);
            title.color = note ? Kit.Brown : Kit.Ink;
            title.GetComponent<Outline>().enabled = !note;
            title.fontStyle = note ? FontStyle.BoldAndItalic : FontStyle.Bold;
            title.fontSize = title.resizeTextMaxSize = note ? 36 : 32;
            Kit.Dress(slab, hall ? "parchment" : "slab");
            slab.pixelsPerUnitMultiplier = hall ? 0.83f : 1; // the parchment is kept a little smaller than it is meant to be
            float foot = footed ? FootHigh + 8 : 0;
            room = safe.rect.size;
            body.localScale = Vector3.one;
            if (veil)
            {
                Kit.Fill(body);
                cross.gameObject.SetActive(false);
                return;
            }
            if (hall)
            {
                const float Rims = 76; // so much of a sheet lies beside what stands on it
                ground.texture = Pictures.Back(back);
                Kit.Dress(top, stone);
                top.type = stone == "cloth" ? Image.Type.Sliced : Image.Type.Tiled;
                Upper(top.rectTransform, 0, 0, 0, Pictures.High(stone)); // no higher than its picture, or that begins again
                Upper(header, 14, 6, 90, HeaderHigh - 20);
                Kit.Pin(cross, 1, 1, -10, -5, 60, 60);
                Kit.Pin(about, 1, 1, -76, -12, 44, 48);
                if (field)
                {
                    Kit.Fill(body, 14, 8, 14, HeaderHigh + 8);
                    return;
                }
                float left = tabbed && !wood ? SideTab - 24 : 10, have = room.x - left - 10, all = whole ? have : Mathf.Min(have, Column + Rims), high = room.y - HeaderHigh;
                float small = whole ? 1 : Mathf.Min(1, (all - Rims) / Column), wide = all - beside * small; // on a narrow screen a column is made smaller, and stays what it is
                sheet = left + (have - all) / 2;
                Corner(slab.rectTransform, 0, sheet, HeaderHigh + 2, wide, high - 8);
                Corner(well.rectTransform, 0, sheet + 14, HeaderHigh + 16, wide - 38, high - 36 - foot);
                body.pivot = aside.pivot = new Vector2(0, 1);
                Corner(body, 0, sheet + 30, HeaderHigh + 30, (wide - Rims) / small, (high - 62 - foot) / small);
                Corner(aside, 0, sheet + wide, HeaderHigh + 16, beside, (high - 36) / small);
                body.localScale = aside.localScale = new Vector3(small, small, 1);
                return;
            }
            RectTransform s = slab.rectTransform;
            if (tray)
            {
                (s.anchorMin, s.anchorMax, s.pivot) = (new Vector2(1, 0), Vector2.one, new Vector2(1, 0.5f));
                (s.offsetMin, s.offsetMax) = (new Vector2(-600, -28), new Vector2(240, 12)); // on over the edge: a phone may have a notch there
                Kit.Pin(cross, 1, 1, -12, -10, 60, 60);
                Kit.Pin(about, 1, 1, -76, -16, 44, 48);
                Kit.Pin(fold, 1, 0.5f, -608, 0, 56, 130).GetComponent<RectTransform>().pivot = new Vector2(0.5f, 0.5f); // turned round about its middle
                Corner(strip.rectTransform, 1, -576, 10, 496, TitleHigh);
                Corner(title.rectTransform, 1, -570, 10, 484, TitleHigh);
                (body.anchorMin, body.anchorMax) = (new Vector2(1, 0), Vector2.one);
                (body.offsetMin, body.offsetMax) = (new Vector2(-562, 24), new Vector2(-24, -86));
                return;
            }
            if (!note) tall = tabbed ? 668 : 700;
            float broad = note ? 746 : Column + 100, from = tabbed ? -316 : -tall / 2; // from: the upper edge, seen from the middle of the screen
            Middle(s, from, 0, broad, 0, tall);
            float inside = Side + Edge;
            Middle(strip.rectTransform, from, inside, broad - 68, Roof + Edge, TitleHigh, broad);
            Middle(title.rectTransform, from, inside + 12, note ? broad - inside - 12 : broad - 80, note ? Roof + 12 : Roof + Edge, TitleHigh, broad);
            Middle((RectTransform)cross.transform, from, broad - inside - 62, broad - inside, Roof + 6, 64, broad);
            Middle((RectTransform)about.transform, from, broad - inside - 122, broad - inside - 78, Roof + Edge + 5, 48, broad);
            cross.gameObject.SetActive(!note);
            float line = more.text.Length > 0 ? 26 : 0, down = Roof + TitleHigh + (note ? 22 : 18) + line, low = Lip + Edge + (note ? 84 : foot);
            Middle(more.rectTransform, from, inside, broad - inside, Roof + TitleHigh + 8, line, broad);
            Middle(well.rectTransform, from, inside, broad - inside, down, tall - down - low, broad);
            if (bare) Middle(body, from, inside + 2, broad - inside - 2, down, tall - down - low + 6, broad);
            else Middle(body, from, inside * 2, broad - inside * 2, down + 12, tall - down - low - 24, broad);
            Middle(trough.rectTransform, from, inside, broad - inside, tall - Lip - 6 - FootHigh, FootHigh, broad);
        }

        /// <summary>The title of a hall takes the room that its header has left. Where that is too little, or where the tabs are up there, it is left out.</summary>
        private void Entitle()
        {
            if (stone == "cloth") // as wide as its words, in the middle of the room between the notches
            {
                title.enabled = true;
                title.fontSize = title.resizeTextMaxSize = 30;
                float broad = Mathf.Min(Mathf.Max(396, title.preferredWidth + 110), room.x - 280);
                Vector2 at = root.InverseTransformPoint(safe.TransformPoint(new Vector2(safe.rect.center.x, safe.rect.yMax)));
                Kit.Pin(top, 0.5f, 1, at.x, at.y - root.rect.yMax, broad, 83); // below a camera at the upper edge, as the words are
                Kit.Pin(title, 0.5f, 1, 0, -10, broad - 70, 48);
                return;
            }
            LayoutRebuilder.ForceRebuildLayoutImmediate(header);
            float taken = header.childCount == 0 ? 0 : 14 + LayoutUtility.GetPreferredWidth(header) + 20, end = told == null ? 90 : 130;
            title.enabled = !(tabbed && stone == "wood") && room.x - taken - end > 260;
            title.fontSize = title.resizeTextMaxSize = taken == 0 ? 32 : 26;
            float from = taken == 0 ? end : taken;
            Upper(title.rectTransform, from, 4, end, HeaderHigh - 12);
            gilt.gameObject.SetActive(title.enabled && stone == "wood");
            if (gilt.gameObject.activeSelf) Gild(gilt, new Vector2(0, 1), (from + room.x - end) / 2, 36, title.preferredWidth + 96, 54);
        }

        /// <summary>A dark oval with a golden rim, for what stands on wood.</summary>
        private static void Gild(Image i, Vector2 corner, float x, float down, float wide, float high)
        {
            RectTransform r = i.rectTransform;
            r.anchorMin = r.anchorMax = corner;
            (r.offsetMin, r.offsetMax) = (new Vector2(x - wide / 2, -down - high / 2), new Vector2(x + wide / 2, -down + high / 2));
            i.pixelsPerUnitMultiplier = Pictures.High("sign") / high; // its ends keep their shape
        }

        /// <summary>A strip along the upper edge.</summary>
        private static void Upper(RectTransform r, float left, float down, float right, float high)
        {
            (r.anchorMin, r.anchorMax) = (new Vector2(0, 1), Vector2.one);
            (r.offsetMin, r.offsetMax) = (new Vector2(left, -down - high), new Vector2(-right, -down));
        }

        private static void Corner(RectTransform r, float side, float x, float down, float wide, float high)
        {
            (r.anchorMin, r.anchorMax) = (new Vector2(side, 1), new Vector2(side, 1));
            (r.offsetMin, r.offsetMax) = (new Vector2(x, -down - high), new Vector2(x + wide, -down));
        }

        /// <summary>A part of the slab, by its place on it: from left to right and from its upper edge down.</summary>
        private static void Middle(RectTransform r, float from, float left, float right, float down, float high, float wide = 0)
        {
            if (wide == 0) wide = right;
            r.anchorMin = r.anchorMax = new Vector2(0.5f, 0.5f);
            r.offsetMin = new Vector2(left - wide / 2, -from - down - high);
            r.offsetMax = new Vector2(right - wide / 2, -from - down);
        }

        /// <summary>Tabs, of which one is open: along the upper edge of a slab, down the left side of a hall, or in its header if that is of wood. A hall shows a picture on each. Returns the buttons.</summary>
        public List<Key> Tabs(IEnumerable<string> all, string now, Func<string, string> name, Action<string> choose, Func<string, string> picture = null)
        {
            tabbed = true;
            Lay();
            List<string> each = new(all);
            List<Key> keys = new();
            bool hall = frame == Frame.Hall, wood = hall && stone == "wood";
            float signs = told == null ? 84 : 132, wide = wood ? Mathf.Min(230, (room.x - 10 - signs) / each.Count) : Mathf.Min(158, (Column + 50) / each.Count), high = Mathf.Min(120, (room.y - HeaderHigh - 12) / each.Count);
            for (int i = 0; i < each.Count; i++)
            {
                string t = each[i];
                bool open = t == now;
                Key k = Kit.Button(open || wood ? front : behind, name(t), () => choose(t), wood ? Plaque : hall ? open ? SideFront : SideBack : open ? Front : Back, null, hall && !wood ? 18 : 22);
                RectTransform r = (RectTransform)k.transform;
                Text words = k.GetComponentInChildren<Text>();
                words.fontStyle = FontStyle.Bold;
                if (wood)
                {
                    r.anchorMin = r.anchorMax = new Vector2(0.5f, 1);
                    float x = (i - (each.Count - 1) / 2f) * wide + (each.Count * wide > room.x - 2 * signs ? 5 - signs / 2 : 0); // the cross takes the right end, and the question mark
                    (r.offsetMin, r.offsetMax) = (new Vector2(x - wide / 2 + 3, -HeaderHigh + 2), new Vector2(x + wide / 2 - 3, -4));
                    words.color = open ? Kit.Gold : Kit.Dim;
                    bool leaves = wide > 190; // on a narrow one they would lie over its words
                    float rim = open && leaves ? 34 : 14;
                    Kit.Fill(words.rectTransform, rim, 0, rim, 0);
                    Kit.Suit(k, wide - 6, 47); // two lines still lie inside the golden rim
                    if (open) Gilded(k, wide - 18, leaves);
                }
                else if (hall)
                {
                    r.anchorMin = r.anchorMax = new Vector2(0, 1);
                    float down = HeaderHigh + 8 + i * high, x = sheet - SideTab + 24;
                    (r.offsetMin, r.offsetMax) = (new Vector2(x - (open ? 4 : 0), -down - high - (open ? 6 : 0)), new Vector2(x + SideTab + (open ? 4 : 0), -down));
                    words.alignment = picture == null ? TextAnchor.MiddleCenter : TextAnchor.LowerCenter;
                    const float Shade = 38, Room = SideTab - 6 - Shade; // the sheet throws its shadow on the right end
                    Kit.Fill(words.rectTransform, 6, 2, Shade, 2);
                    Kit.Suit(k, SideTab, high);
                    if (picture != null) // it gets the room that the name leaves
                    {
                        if (Kit.High(words, Room) > 30) words.fontSize = Mathf.Min(words.fontSize, 15);
                        Kit.Fill(Kit.Whole(k.Face, Icons.Part("tab-" + picture(t))), 14, Kit.High(words, Room) + 4, Shade + 6, 6);
                    }
                }
                else
                {
                    r.anchorMin = r.anchorMax = new Vector2(0.5f, 0.5f);
                    float left = -Column / 2 - 25 + i * wide, up = 316 - Roof + TabSeen + (open ? 5 : 0);
                    (r.offsetMin, r.offsetMax) = (new Vector2(left, up - TabHigh), new Vector2(left + wide - 2, up));
                    Kit.Suit(k, wide - 2, TabHigh);
                }
                keys.Add(k);
            }
            return keys;
        }

        /// <summary>The open one of the wooden tabs, between two golden leaves if it has room for them.</summary>
        private static void Gilded(Key tab, float wide, bool leaves)
        {
            Image sign = Kit.Part(tab.Face, "sign");
            sign.transform.SetAsFirstSibling();
            Gild(sign, new Vector2(0.5f, 0.5f), 0, 1, wide, 52);
            if (!leaves) return;
            foreach (int side in new[] { -1, 1 })
            {
                Image leaf = Kit.Pin(Kit.Part(tab.Face, "leaf"), 0.5f, 0.5f, side * (wide / 2 - 8), 0, 34, 40);
                leaf.transform.localScale = new Vector3(side, 1, 1);
            }
        }

        /// <summary>Cards in rows that go on to the right, instead of a column. Returns where they belong.</summary>
        public RectTransform Cards(int rows, float wide, float high)
        {
            scroll.gameObject.SetActive(false);
            scroll.verticalScrollbar.gameObject.SetActive(false);
            across = true;
            RectTransform view = Kit.Box(body, "Cards");
            view.gameObject.AddComponent<RectMask2D>().padding = new Vector4(-8, -8, -8, -8);
            view.gameObject.AddComponent<Image>().color = Color.clear;
            RectTransform all = Kit.Box(view, "All");
            (all.anchorMin, all.anchorMax, all.pivot) = (Vector2.zero, new Vector2(0, 1), new Vector2(0, 0.5f));
            GridLayoutGroup grid = all.gameObject.AddComponent<GridLayoutGroup>();
            (grid.cellSize, grid.spacing) = (new Vector2(wide, high), new Vector2(4, 4));
            (grid.startAxis, grid.constraint, grid.constraintCount) = (GridLayoutGroup.Axis.Vertical, GridLayoutGroup.Constraint.FixedRowCount, rows);
            all.gameObject.AddComponent<ContentSizeFitter>().horizontalFit = ContentSizeFitter.FitMode.PreferredSize;
            scroll = view.gameObject.AddComponent<ScrollRect>();
            (scroll.viewport, scroll.content, scroll.vertical, scroll.scrollSensitivity) = (view, all, false, -30);
            Kit.Thumb(scroll, true);
            Seen();
            return all;
        }

        /// <summary>A strip over what scrolls, or under it, that stays where it is. A further one lies inside the one before.</summary>
        public RectTransform Band(bool above, float high, float gap = 8)
        {
            RectTransform band = Kit.Box(body, "Band");
            (band.anchorMin, band.anchorMax) = above ? (new Vector2(0, 1), Vector2.one) : (Vector2.zero, new Vector2(1, 0));
            (band.offsetMin, band.offsetMax) = above ? (new Vector2(0, -over - high), new Vector2(0, -over)) : (new Vector2(0, under), new Vector2(0, under + high));
            if (above) over += high + gap;
            else under += high + gap;
            Seen();
            return band;
        }

        /// <summary>What scrolls takes the room between the strips.</summary>
        private void Seen()
        {
            RectTransform view = (RectTransform)scroll.transform;
            (view.offsetMin, view.offsetMax) = (new Vector2(0, under), new Vector2(0, -over));
            Scrollbar bar = across ? scroll.horizontalScrollbar : scroll.verticalScrollbar;
            RectTransform thumb = (RectTransform)bar.transform;
            if (across) (thumb.offsetMin, thumb.offsetMax) = (new Vector2(0, under - 10), new Vector2(0, under - 2));
            else (thumb.offsetMin, thumb.offsetMax) = (new Vector2(8, under), new Vector2(16, -over));
        }

        /// <summary>The question mark in the corner tells more. A window has it only if its content asks for it.</summary>
        public void About(Action tell) => told = tell;

        /// <summary>The window opens with this row of the column in sight, and the one before it.</summary>
        public void Reveal(RectTransform row) => first = row;

        /// <summary>A row over the content that never scrolls out of sight: for the choice of what is shown.</summary>
        public RectTransform Head() => Kit.Column(Band(true, 52, 10), 0);

        /// <summary>A row under the content that never scrolls out of sight: for what the player does next.</summary>
        public RectTransform Foot()
        {
            footed = true;
            Lay();
            RectTransform foot = Kit.Fill(Kit.Row(body, 24, TextAnchor.MiddleCenter));
            foot.anchorMax = new Vector2(1, 0);
            float down = frame == Frame.Tray ? 0 : frame == Frame.Hall ? -92 : frame == Frame.Note ? -95 : 6 - Edge - (FootHigh + 8) - 12;
            (foot.offsetMin, foot.offsetMax) = (new Vector2(0, down), new Vector2(0, down + FootHigh));
            return foot;
        }

        /// <summary>Something that changes by itself, such as time left. Refreshed several times a second without a rebuild.</summary>
        public void Live(Action refresh) => live.Add(refresh);

        /// <summary>A question before something that cannot be undone. back brings the window that asked, if the answer is no.</summary>
        public void Ask(string name, string question, string yes, Action doIt, Action back = null) => Open(name, column =>
        {
            Note();
            Text words = Kit.Label(column, question, 22, TextAnchor.MiddleCenter);
            Kit.Size(words, -1, Mathf.Max(body.rect.height, Kit.High(words, body.rect.width)));
            RectTransform row = Foot();
            Kit.Size(Kit.Button(row, Texts.Get("no"), Close, Kit.Warn, null, 26), 290, 74);
            Kit.Size(Kit.Button(row, yes, () =>
            {
                Forget();
                doIt();
            }, Kit.Go, null, 26), 290, 74);
        }, back);

        /// <summary>The same over the window that is open, which comes back after either answer.</summary>
        public void Doubt(string name, string question, string yes, Action doIt)
        {
            Action<RectTransform> before = build;
            Action after = closed;
            string was = title.text;
            float place = scroll == null ? 0 : Place;
            void Back()
            {
                if (before != null) Show(was, before, after, place);
            }
            Ask(name, question, yes, () =>
            {
                Back();
                doIt();
            }, Back);
        }

        /// <summary>Something to look at, and then back to the window that was open.</summary>
        public void Tell(string name, Action<RectTransform> content) => Over(name, column =>
        {
            content(column);
            Kit.Size(Kit.Button(Foot(), Texts.Get("ok"), Close, Kit.Go), 220, 60);
        });

        private void Empty()
        {
            foreach (RectTransform r in new[] { body, aside, header, front, behind })
                for (int i = r.childCount - 1; i >= 0; i--)
                {
                    GameObject old = r.GetChild(i).gameObject;
                    old.transform.SetParent(null, false);
                    Destroy(old);
                }
        }

        private void LateUpdate()
        {
            if (build == null) return;
            if ((dirty || Wide && safe.rect.size != room) && !Pointer.Down && !Kit.Writing) Rebuild(); // never under a finger or a keyboard
            if (Time.unscaledTime >= nextLive) RunLive();
        }

        private void RunLive()
        {
            nextLive = Time.unscaledTime + 0.25f;
            for (int i = 0; i < live.Count; i++) live[i]();
        }
    }
}
