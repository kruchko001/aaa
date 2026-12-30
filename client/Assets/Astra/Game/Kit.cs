using System;
using System.Linq;
using System.Text.RegularExpressions;
using UnityEngine;
using UnityEngine.EventSystems;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>The few parts every screen is made of. Sizes are in units of a 1280 x 720 screen.</summary>
    internal static class Kit
    {
        /// <summary>Words in a dark well: what counts, what explains it, a name or a goal, a gain, and what is missing. And on the light slab: brown, a paler brown, and what is missing.</summary>
        public static readonly Color Ink = new(1, 0.99f, 0.84f), Dim = new(0.85f, 0.72f, 0.52f), Gold = new(1, 0.82f, 0.2f), Good = new(0.36f, 0.97f, 0.36f), Bad = new(1, 0.45f, 0.36f),
            Brown = new(0.35f, 0.26f, 0.19f), Faded = new(0.5f, 0.42f, 0.33f), Rust = new(0.66f, 0.12f, 0.04f);
        /// <summary>A name on paper.</summary>
        public static readonly Color Slate = new(0.12f, 0.27f, 0.41f);
        /// <summary>Buttons: what goes on, what is paid with Crowns, what stops or destroys, everything else, and what only leads on. The first ones colour plates as well.</summary>
        public static readonly Skin Go = new("go", new Color(0.2f, 0.42f, 0.1f, 0.85f), Ink, new Color(0.09f, 0.21f, 0.08f, 0.6f)), Crowns = new("crowns", new Color(0.05f, 0.3f, 0.42f, 0.85f), Ink, new Color(0, 0.13f, 0.39f, 0.6f)),
            Warn = new("warn", new Color(0.5f, 0.12f, 0.06f, 0.85f), Ink, new Color(0.35f, 0.05f, 0, 0.6f)), Plain = new("plain", new Color(0.2f, 0.24f, 0.5f, 0.8f), Ink, new Color(0.05f, 0.07f, 0.28f, 0.6f)),
            Sand = new("sand", new Color(0.45f, 0.36f, 0.24f, 0.8f), Brown, Color.clear);
        /// <summary>Plates: a row in a well, something darker in it, and a thing that is shut. As buttons they stay flat.</summary>
        /// <summary>For words that lie on the town or the field, without a window around them.</summary>
        public static readonly Color Cover = new(0, 0, 0, 0.62f);
        public static readonly Skin Shelf = new(new Color(0, 0, 0, 0.75f)), Night = new(new Color(0, 0, 0, 0.93f)), Shut = new(new Color(0.2f, 0.18f, 0.16f, 0.8f));
        /// <summary>A strip of paper for what is written down: a goal, a battle, a letter. And one that is done with.</summary>
        public static readonly Skin Paper = new("paper", Color.white, Brown), Spent = new("paper", new Color(0.62f, 0.59f, 0.54f), Brown);
        /// <summary>The card of somebody who can be sent into battle, the one of a whole detachment, and a button of which nothing is seen but what lies on it.</summary>
        public static readonly Skin Clay = new("card", "card-off", new Color(1, 0.42f, 0.72f)), Steel = new("steel", "card-off", Color.white), Bare = new(Color.clear);
        /// <summary>Pictures that say by themselves what they do.</summary>
        public static readonly Skin Cross = new("close", "close-down", "close", 0), Plus = new("add", "add-down", "add", 0), Minus = new("less", "less-down", "less", 0), Ask = new("info", "info-down", "info", 0),
            Disc = new("disc", "disc-down", "disc-off", 0.14f), Flap = new("flap", "flap-down", "flap", 0);

        private static Font font;
        private static Sprite tile;

        private static Font Font
        {
            get
            {
                if (font == null) font = Resources.GetBuiltinResource<Font>("LegacyRuntime.ttf");
                return font;
            }
        }

        /// <summary>A white tile with round corners, stretched from its middle.</summary>
        private static Sprite Tile
        {
            get
            {
                if (tile != null) return tile;
                const int N = 48, R = 16;
                Texture2D t = new(N, N, TextureFormat.RGBA32, false) { wrapMode = TextureWrapMode.Clamp };
                for (int y = 0; y < N; y++)
                    for (int x = 0; x < N; x++)
                    {
                        float dx = Mathf.Max(R - x - 0.5f, x + 0.5f - (N - R), 0), dy = Mathf.Max(R - y - 0.5f, y + 0.5f - (N - R), 0);
                        t.SetPixel(x, y, new Color(1, 1, 1, Mathf.Clamp01(R - Mathf.Sqrt(dx * dx + dy * dy) + 0.5f)));
                    }
                t.Apply();
                return tile = Sprite.Create(t, new Rect(0, 0, N, N), new Vector2(0.5f, 0.5f), 100, 0, SpriteMeshType.FullRect, new Vector4(R, R, R, R));
            }
        }

        /// <summary>So many units the screen is wide, without what a camera or a round corner takes.</summary>
        public static float Wide => Screen.safeArea.width / Mathf.Min(Screen.width / 1280f, Screen.height / 720f);

        public static RectTransform Canvas(string name, int order, bool touchable)
        {
            GameObject o = new(name);
            Canvas c = o.AddComponent<Canvas>();
            c.renderMode = RenderMode.ScreenSpaceOverlay;
            c.sortingOrder = order;
            CanvasScaler s = o.AddComponent<CanvasScaler>();
            s.uiScaleMode = CanvasScaler.ScaleMode.ScaleWithScreenSize;
            s.referenceResolution = new Vector2(1280, 720);
            s.screenMatchMode = CanvasScaler.ScreenMatchMode.Expand; // never less than that either way: an unfolded phone shows more, and does not cut the windows off
            if (Screen.width > 0 && Screen.height > 0) c.scaleFactor = Mathf.Min(Screen.width / 1280f, Screen.height / 720f); // the scaler says so only with the next frame, and words are fitted into their places before that
            if (touchable) o.AddComponent<GraphicRaycaster>();
            return (RectTransform)o.transform;
        }

        /// <summary>Gives a picture a part of the window sheet, stretched from its middle if it has corners.</summary>
        public static void Dress(Image i, string part)
        {
            Sprite s = Pictures.Part(part);
            if (i.sprite == s) return;
            i.sprite = s;
            i.type = s.border == Vector4.zero ? Image.Type.Simple : Image.Type.Sliced;
        }

        /// <summary>A part of a window.</summary>
        public static Image Part(Transform parent, string part, bool touchable = false)
        {
            Image i = Box(parent, part).gameObject.AddComponent<Image>();
            Dress(i, part);
            i.raycastTarget = touchable;
            return i;
        }

        /// <summary>Room for a picture behind everything. It covers the whole screen and keeps its shape.</summary>
        public static RawImage Ground(Transform parent)
        {
            RawImage i = Box(parent, "Ground").gameObject.AddComponent<RawImage>();
            AspectRatioFitter cover = i.gameObject.AddComponent<AspectRatioFitter>();
            cover.aspectMode = AspectRatioFitter.AspectMode.EnvelopeParent;
            cover.aspectRatio = 16 / 9f;
            return i;
        }

        /// <summary>The part of the screen without notches and rounded corners.</summary>
        /// <summary>What the screen loses at its upper and its lower edge to a camera or to the bar for gestures, in the units of Wide.</summary>
        public static float Notch => (Screen.height - Screen.safeArea.yMax) / Mathf.Min(Screen.width / 1280f, Screen.height / 720f);
        public static float Below => Screen.safeArea.yMin / Mathf.Min(Screen.width / 1280f, Screen.height / 720f);

        public static RectTransform SafeArea(RectTransform canvas)
        {
            RectTransform r = Box(canvas, "Safe area");
            r.gameObject.AddComponent<SafeArea>();
            return r;
        }

        public static void EventSystem()
        {
            GameObject o = new("Event system");
            o.AddComponent<EventSystem>();
            o.AddComponent<StandaloneInputModule>();
        }

        public static RectTransform Box(Transform parent, string name)
        {
            RectTransform r = new GameObject(name, typeof(RectTransform)).GetComponent<RectTransform>();
            r.SetParent(parent, false);
            return Fill(r);
        }

        public static RectTransform Fill(RectTransform r, float left = 0, float bottom = 0, float right = 0, float top = 0)
        {
            r.anchorMin = Vector2.zero;
            r.anchorMax = Vector2.one;
            r.offsetMin = new Vector2(left, bottom);
            r.offsetMax = new Vector2(-right, -top);
            return r;
        }

        /// <summary>Fixes a part to a corner, side or the middle: 0,0 is bottom left and 1,1 top right.</summary>
        public static T Pin<T>(T part, float ax, float ay, float x, float y, float w, float h) where T : Component
        {
            RectTransform r = (RectTransform)part.transform;
            r.anchorMin = r.anchorMax = r.pivot = new Vector2(ax, ay);
            r.anchoredPosition = new Vector2(x, y);
            r.sizeDelta = new Vector2(w, h);
            Suit(part as Button, w, h);
            return part;
        }

        public static Image Panel(Transform parent, Color c, bool touchable = true)
        {
            Image i = Box(parent, "Panel").gameObject.AddComponent<Image>();
            i.sprite = Tile;
            i.type = Image.Type.Sliced;
            i.color = c;
            i.raycastTarget = touchable;
            return i;
        }

        /// <summary>A plate: a row in a well, or something to write on over the town.</summary>
        public static Image Panel(Transform parent, Skin skin, bool touchable = true)
        {
            Image i = Part(parent, skin.plate, touchable);
            i.color = skin.shade;
            return i;
        }

        public static Text Label(Transform parent, string text, int size = 22, TextAnchor align = TextAnchor.MiddleLeft, Color? c = null)
        {
            Text t = Box(parent, "Text").gameObject.AddComponent<Text>();
            t.font = Font;
            t.fontSize = size;
            t.alignment = align;
            t.color = c ?? Ink;
            t.text = text;
            t.raycastTarget = false;
            t.supportRichText = false; // names come from other players
            t.horizontalOverflow = HorizontalWrapMode.Wrap;
            t.verticalOverflow = VerticalWrapMode.Overflow;
            return t;
        }

        /// <summary>A thin rim, for words that lie on a picture.</summary>
        public static Outline Rim(Text t, Color? c = null)
        {
            Outline o = t.gameObject.AddComponent<Outline>();
            o.effectColor = c ?? new Color(0.12f, 0.08f, 0.05f, 0.85f);
            o.effectDistance = new Vector2(1, -1);
            return o;
        }

        /// <summary>Keeps a number on its one line: where there is too little room it gets smaller.</summary>
        public static Text OneLine(Text t)
        {
            t.resizeTextMaxSize = t.fontSize;
            t.resizeTextMinSize = 10;
            t.resizeTextForBestFit = true;
            t.verticalOverflow = VerticalWrapMode.Truncate;
            return t;
        }

        /// <summary>
        /// No word gets broken but after its hyphen: the letters are made smaller until the longest one fits into this width. Only a word that would
        /// need much smaller ones gets a hyphen where two words have grown together.
        /// </summary>
        public static Text Unbroken(Text t, float width)
        {
            const float Much = 1.2f;
            float Wide(string word) => t.cachedTextGeneratorForLayout.GetPreferredWidth(word, t.GetGenerationSettings(Vector2.zero)) / t.pixelsPerUnit;
            string Lines(string word)
            {
                if (Wide(word) <= width) return word;
                string lines = "", line = "";
                foreach (string piece in Regex.Split(word, "(?<=-)"))
                {
                    if (line.Length > 0 && Wide(line + piece) > width) (lines, line) = (lines + line + "\n", "");
                    line += Wide(piece) <= width * Much ? piece : Texts.Apart(piece, part => Wide(part) <= width);
                }
                return lines + line;
            }
            t.text = string.Join(" ", t.text.Split(' ').Select(Lines));
            float need = t.text.Split(' ', '\n').Max(Wide);
            if (need > width) t.fontSize = Mathf.Max(11, Mathf.FloorToInt(t.fontSize * width / need));
            return t;
        }

        /// <summary>How high a text is when it is this wide.</summary>
        public static float High(Text t, float width) =>
            t.cachedTextGeneratorForLayout.GetPreferredHeight(t.text, t.GetGenerationSettings(new Vector2(width, 0))) / t.pixelsPerUnit;

        public static RawImage Picture(Transform parent, Pic p)
        {
            RawImage i = Box(parent, "Picture").gameObject.AddComponent<RawImage>();
            i.raycastTarget = false;
            Show(i, p);
            return i;
        }

        public static void Show(RawImage i, Pic p)
        {
            i.texture = p.texture;
            i.uvRect = p.part;
        }

        /// <summary>A picture as large as its proportions allow, in the middle of the room it gets.</summary>
        public static RectTransform Whole(Transform parent, Pic p)
        {
            RectTransform room = Box(parent, "Room");
            AspectRatioFitter fit = Picture(room, p).gameObject.AddComponent<AspectRatioFitter>();
            fit.aspectMode = AspectRatioFitter.AspectMode.FitInParent;
            fit.aspectRatio = p.Shape;
            return room;
        }

        /// <summary>Somebody is typing.</summary>
        public static bool Writing
        {
            get
            {
                GameObject o = UnityEngine.EventSystems.EventSystem.current?.currentSelectedGameObject;
                return o != null && o.TryGetComponent(out InputField f) && f.isFocused;
            }
        }

        /// <summary>A line to write in.</summary>
        public static InputField Input(Transform parent, string hint, string text, int limit, Action<string> changed)
        {
            Image back = Part(parent, "counter", true);
            back.gameObject.name = "Input";
            Text words = Label(back.transform, "", 20), ghost = OneLine(Label(back.transform, hint, 20, TextAnchor.MiddleLeft, Dim));
            Fill(words.rectTransform, 14, 4, 14, 4);
            Fill(ghost.rectTransform, 14, 9, 14, 9); // no room for a second line
            words.horizontalOverflow = HorizontalWrapMode.Overflow;
            InputField f = back.gameObject.AddComponent<InputField>();
            f.textComponent = words;
            f.placeholder = ghost;
            f.characterLimit = limit;
            f.onValidateInput = (_, _, c) => char.IsSurrogate(c) || c == '\uFE0F' ? '\0' : c; // the font has no emoji: nobody would see them
            f.text = text;
            f.onValueChanged.AddListener(s => changed(s));
            return f;
        }

        /// <summary>A button in its skin. With a picture the words stand below it, without words the picture gives it its name.</summary>
        public static Key Button(Transform parent, string text, Action click, Skin skin = null, Pic icon = null, int size = 20)
        {
            skin ??= Plain;
            Image back = Box(parent, "Button " + (string.IsNullOrWhiteSpace(text) && icon != null ? icon.name : text)).gameObject.AddComponent<Image>();
            Key b = back.gameObject.AddComponent<Key>().Make(skin);
            b.onClick.AddListener(() => App.Sound.Play("tap"));
            if (click != null) b.onClick.AddListener(() => click());
            bool only = string.IsNullOrEmpty(text);
            if (icon != null) Fill(Whole(b.Face, icon), 5, only ? 3 : 20, 5, 2);
            if (only) return b;
            Text t = b.Say(text, icon == null ? size : Mathf.Min(size, 16), icon == null ? TextAnchor.MiddleCenter : TextAnchor.LowerCenter);
            if (icon != null) Fill(t.rectTransform, 2, 1, 2, 0);
            else Fill(t.rectTransform, Margin(skin), 0, Margin(skin), 0);
            return b;
        }

        /// <summary>So much stays free on both sides of the words on a button.</summary>
        private static float Margin(Skin skin) => skin is { Flat: false } ? 9 : 5;

        /// <summary>A button that is a picture by itself: a cross, a plus, a minus or a question mark.</summary>
        public static Key Sign(Transform parent, string name, Action click, Skin skin)
        {
            Key b = Button(parent, "", click, skin);
            b.name = "Button " + name;
            b.image.preserveAspect = true;
            b.reaches = true;
            return b;
        }

        /// <summary>A fingertip covers so much, about 7 mm on a small phone. A sign that is smaller takes touches from beside it as well, up to so much.</summary>
        private const float Fingertip = 75, Beside = 16;

        /// <summary>How high a round button is for its width: its rim is part of it.</summary>
        public const float Tall = 1.085f;

        /// <summary>A round button with a picture that reaches a little over its rim, and with words on its lower edge that may be so much wider on both sides. Some pictures are a round button themselves: they need no plate.</summary>
        public static Key Round(Transform parent, string name, Action click, Pic icon, float wide, string words = null, int size = 15, bool plate = true, float over = 11)
        {
            Key b = Size(Sign(parent, name, click, plate ? Disc : Bare), wide, wide * Tall);
            ((RectTransform)b.transform).sizeDelta = new Vector2(wide, wide * Tall);
            RectTransform look = Whole(b.Face, icon);
            if (plate) Fill(look, wide * 0.07f, wide * 0.05f, wide * 0.07f, -wide * 0.05f);
            if (words == null) return b;
            Text t = b.Say(words, size, TextAnchor.LowerCenter);
            t.fontStyle = FontStyle.Bold;
            Fill(t.rectTransform, -over, -8, -over, 0);
            Unbroken(t, wide + 2 * over);
            return b;
        }

        /// <summary>Words that lie on the town itself. Their rim keeps them readable on anything.</summary>
        public static Text Over(Transform parent, string text, int size, TextAnchor align = TextAnchor.UpperLeft, Color? c = null)
        {
            Text t = Label(parent, text, size, align, c);
            Rim(t);
            return t;
        }

        /// <summary>The one of several flat fields that is open or taken: it gets a golden rim, and lies behind what it shows.</summary>
        public static void Chosen(Key field)
        {
            Image rim = Fill(Part(field.transform, "slot").rectTransform).GetComponent<Image>();
            rim.transform.SetAsFirstSibling();
        }

        /// <summary>The light round a card. It lies behind it, so it has to be there first.</summary>
        public static GameObject Glow(Transform cell)
        {
            Image glow = Part(cell, "glow");
            Fill(glow.rectTransform, -17, -17, -17, -15);
            glow.pixelsPerUnitMultiplier = 1.4f;
            return glow.gameObject;
        }

        /// <summary>A box, ticked or not.</summary>
        public static void Tick(Transform parent, bool on, float ax, float ay, float x, float y, float wide)
        {
            Image box = Pin(Part(parent, "box"), ax, ay, x, y, wide, wide * Pictures.High("box") / 34);
            if (on) Fill(Part(box.transform, "tick").rectTransform);
        }

        /// <summary>The red dot in a corner of a button: so much waits there. over: how far it stands out; what is scrolled cuts off everything that does.</summary>
        public static Text Badge(Transform on, string number, string part = "badge", float side = 1, float up = 1, float over = 8)
        {
            Image dot = Pin(Part(on, part), side, up, side > 0.5f ? over : -over, up > 0.5f ? over : -over, 30, 30);
            Text t = OneLine(Label(dot.transform, number, 17, TextAnchor.MiddleCenter));
            t.fontStyle = FontStyle.Bold;
            Fill(t.rectTransform, 4, 5, 4, 3);
            return t;
        }

        /// <summary>The same with a number that changes. Without anything that waits there is no dot.</summary>
        public static void Tell(Text badge, int waits, string says = null)
        {
            badge.transform.parent.gameObject.SetActive(waits > 0);
            badge.text = says ?? (waits < 100 ? waits.ToString() : "99+");
        }

        public static RectTransform Row(Transform parent, float gap = 10, TextAnchor align = TextAnchor.MiddleLeft) =>
            Line<HorizontalLayoutGroup>(parent, gap, align);

        public static RectTransform Column(Transform parent, float gap = 10, TextAnchor align = TextAnchor.UpperLeft) =>
            Line<VerticalLayoutGroup>(parent, gap, align);

        /// <summary>A row on a plate of its own across a column: at least this high, and higher if its words need more.</summary>
        public static RectTransform Plate(Transform column, float height, float gap = 10, Skin skin = null)
        {
            skin ??= Shelf;
            RectTransform plate = Size(Panel(column, skin, false), -1, height).rectTransform;
            plate.GetComponent<LayoutElement>().preferredHeight = -1;
            Flow<HorizontalLayoutGroup>(plate, gap, TextAnchor.MiddleLeft).GetComponent<HorizontalLayoutGroup>().padding = skin.floor > 0 ? new RectOffset(16, 14, 6, 15) : new RectOffset(12, 12, 5, 5);
            return plate;
        }

        private static RectTransform Line<T>(Transform parent, float gap, TextAnchor align) where T : HorizontalOrVerticalLayoutGroup =>
            Flow<T>(Box(parent, "Line"), gap, align);

        private static RectTransform Flow<T>(RectTransform r, float gap, TextAnchor align) where T : HorizontalOrVerticalLayoutGroup
        {
            T g = r.gameObject.AddComponent<T>();
            g.spacing = gap;
            g.childAlignment = align;
            g.childForceExpandWidth = g.childForceExpandHeight = false;
            g.childControlWidth = g.childControlHeight = true;
            return r;
        }

        /// <summary>The size a part takes in a row or column; grow shares out what is left.</summary>
        public static T Size<T>(T part, float w = -1, float h = -1, float grow = 0) where T : Component
        {
            LayoutElement e = part.GetComponent<LayoutElement>();
            if (e == null) e = part.gameObject.AddComponent<LayoutElement>();
            e.minWidth = e.preferredWidth = w;
            e.minHeight = e.preferredHeight = h;
            e.flexibleWidth = grow;
            Suit(part as Button, w, h);
            return part;
        }

        /// <summary>Makes the words of a button of this width as small as it takes for every one of them to stay whole: a word in German may be twice as long as in English.</summary>
        public static void Suit(Button b, float w, float h)
        {
            if (b is Key { reaches: true } && w > 0 && h > 0)
            {
                float x = Mathf.Clamp((Fingertip - w) / 2, 0, Beside), y = Mathf.Clamp((Fingertip - h) / 2, 0, Beside);
                b.image.raycastPadding = new Vector4(-x, -y, -x, -y);
            }
            Text t = b == null || w <= 0 ? null : b.GetComponentInChildren<Text>();
            if (t == null || string.IsNullOrWhiteSpace(t.text) || t.horizontalOverflow == HorizontalWrapMode.Overflow) return;
            TextGenerator g = t.cachedTextGeneratorForLayout;
            Skin skin = (b as Key)?.Skin;
            RectTransform own = t.rectTransform;
            float room = own.anchorMin.x < own.anchorMax.x ? w + own.sizeDelta.x : w - 2 * Margin(skin), high = h <= 0 || t.alignment == TextAnchor.LowerCenter ? float.MaxValue : h * (skin == null ? 1 : skin.roof - skin.floor) - 1;
            bool Fits() => t.text.Split(' ', '\n').All(word => g.GetPreferredWidth(word, t.GetGenerationSettings(Vector2.zero)) / t.pixelsPerUnit <= room)
                && g.GetPreferredHeight(t.text, t.GetGenerationSettings(new Vector2(room, 0))) / t.pixelsPerUnit <= high;
            while (t.fontSize > 10 && !Fits()) t.fontSize--;
        }

        /// <summary>A column that scrolls when it is too long. Returns the column.</summary>
        public static RectTransform Scroll(Transform parent, float gap = 10)
        {
            RectTransform view = Box(parent, "Scroll");
            view.gameObject.AddComponent<RectMask2D>();
            Image touch = view.gameObject.AddComponent<Image>();
            touch.color = Color.clear;
            RectTransform column = Column(view, gap);
            column.anchorMin = new Vector2(0, 1);
            column.anchorMax = column.pivot = new Vector2(1, 1);
            column.offsetMin = column.offsetMax = Vector2.zero;
            column.GetComponent<VerticalLayoutGroup>().childForceExpandWidth = true;
            column.gameObject.AddComponent<ContentSizeFitter>().verticalFit = ContentSizeFitter.FitMode.PreferredSize;
            ScrollRect s = view.gameObject.AddComponent<ScrollRect>();
            s.viewport = view;
            s.content = column;
            s.horizontal = false;
            s.scrollSensitivity = 30;
            return column;
        }

        /// <summary>The thin bar that shows how much more there is: to the right of what scrolls, or below it. It is there only when there is more.</summary>
        public static void Thumb(ScrollRect s, bool sideways)
        {
            Color track = new(0.13f, 0.11f, 0.1f, 0.9f), thumb = new(0.5f, 0.42f, 0.33f);
            Image back = Part(s.transform.parent, "thumb", true);
            back.color = track;
            RectTransform r = back.rectTransform;
            (r.anchorMin, r.anchorMax) = sideways ? (Vector2.zero, new Vector2(1, 0)) : (new Vector2(1, 0), Vector2.one);
            (r.offsetMin, r.offsetMax) = sideways ? (new Vector2(0, -8), new Vector2(0, 0)) : (new Vector2(8, 0), new Vector2(16, 0));
            Image part = Part(back.transform, "thumb");
            part.color = thumb;
            Scrollbar bar = back.gameObject.AddComponent<Scrollbar>();
            (bar.handleRect, bar.targetGraphic, bar.transition) = (part.rectTransform, part, Selectable.Transition.None);
            bar.direction = sideways ? Scrollbar.Direction.LeftToRight : Scrollbar.Direction.BottomToTop;
            if (sideways) (s.horizontalScrollbar, s.horizontalScrollbarVisibility) = (bar, ScrollRect.ScrollbarVisibility.AutoHide);
            else (s.verticalScrollbar, s.verticalScrollbarVisibility) = (bar, ScrollRect.ScrollbarVisibility.AutoHide);
        }

        /// <summary>A row that scrolls sideways when it is too long. Returns the row.</summary>
        public static RectTransform Strip(Transform parent, float gap = 6)
        {
            RectTransform view = Box(parent, "Strip");
            view.gameObject.AddComponent<RectMask2D>();
            view.gameObject.AddComponent<Image>().color = Color.clear;
            RectTransform row = Row(view, gap);
            row.anchorMin = Vector2.zero;
            row.anchorMax = new Vector2(0, 1);
            row.pivot = new Vector2(0, 0.5f);
            row.offsetMin = row.offsetMax = Vector2.zero;
            row.gameObject.AddComponent<ContentSizeFitter>().horizontalFit = ContentSizeFitter.FitMode.PreferredSize;
            ScrollRect s = view.gameObject.AddComponent<ScrollRect>();
            s.viewport = view;
            s.content = row;
            s.vertical = false;
            s.scrollSensitivity = 30;
            return row;
        }

        /// <summary>The dark trough of a bar, with its golden rim.</summary>
        public static Image Track(Transform parent) => Part(parent, "counter");

        /// <summary>A share, drawn as a bar in its trough. Returns the part to stretch with Share.</summary>
        public static RectTransform Meter(Transform track, Color c)
        {
            RectTransform inside = Box(track, "Inside");
            (inside.anchorMin, inside.anchorMax) = (new Vector2(0, 0.24f), new Vector2(1, 0.84f)); // the rim of the trough is part of its picture, and so is its shadow
            (inside.offsetMin, inside.offsetMax) = (new Vector2(3.5f, 0), new Vector2(-3.5f, 0));
            Image fill = Part(inside, "meter-fill");
            fill.color = c;
            fill.pixelsPerUnitMultiplier = 3; // small corners: a bar is thin
            return fill.rectTransform;
        }

        /// <summary>A thin bar with a rim of bronze, for the edge of the screen. Returns the part to stretch with Share.</summary>
        public static RectTransform Bar(Transform parent, Color c)
        {
            Image fill = Part(Part(parent, "bar").transform, "bar-fill");
            fill.color = c;
            return fill.rectTransform;
        }

        public static void Share(RectTransform fill, float share)
        {
            fill.gameObject.SetActive(share > 0.01f);
            fill.anchorMin = Vector2.zero;
            fill.anchorMax = new Vector2(Mathf.Clamp01(share), 1);
            fill.offsetMin = fill.offsetMax = Vector2.zero;
        }
    }

    internal sealed class SafeArea : MonoBehaviour
    {
        private Rect shown;

        private void OnEnable() => Fit(); // the first picture has to be right already

        private void Update() => Fit();

        private void Fit()
        {
            Rect safe = Screen.safeArea;
            if (safe == shown || Screen.width == 0 || Screen.height == 0) return;
            shown = safe;
            RectTransform r = (RectTransform)transform;
            r.anchorMin = new Vector2(safe.xMin / Screen.width, safe.yMin / Screen.height);
            r.anchorMax = new Vector2(safe.xMax / Screen.width, safe.yMax / Screen.height);
            r.offsetMin = r.offsetMax = Vector2.zero;
        }
    }
}
