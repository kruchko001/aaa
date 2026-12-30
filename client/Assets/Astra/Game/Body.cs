using System.Collections.Generic;
using Astra.Art;
using Astra.Rules;
using UnityEngine;

namespace Astra.Game
{
    /// <summary>
    /// Anything that stands in the world, known by its role: painted if the ArtBook has a picture, otherwise the
    /// generated model. Call Sort after moving it: what stands further away is drawn first.
    /// In a large battle hundreds of them move in every picture, so what the screen shows already is not set again.
    /// </summary>
    internal sealed class Body : MonoBehaviour
    {
        // drawing orders, from the ground up
        public const int Turf = -21000, Floor = -20000, Road = -19000, OnFloor = -10000, Above = 15000, Bars = 20000;

        private ArtBook.Look look;
        private int size;
        private Transform place;
        private SpriteRenderer main, ground, top;
        private readonly List<SpriteRenderer> arms = new();
        /// <summary>A bastion is drawn strip by strip instead of main, and each has its own place in the order.</summary>
        private readonly List<(SpriteRenderer strip, int order, int place, int picture)> strips = new();
        private Renderer model;
        private float turn;
        private string move = "idle";
        private float since;
        private bool again = true, flashing, open, along, foe;
        // what is on the screen
        private int shown = -1, aimed = 6, order = int.MinValue, lifted;
        private bool mirrored, faced, turned = true;
        private Color painted = Color.white;
        private ArtBook.Clip clip;
        private string clipMove, clipSide;

        /// <summary>From the ground to the top.</summary>
        public float Height { get; private set; }
        /// <summary>The same in one of its movements: what flies is drawn on the ground when it rests, and high above it when it moves.</summary>
        public float HeightIn(string move) => look?.clips != null && look.clips.TryGetValue(move + "_se", out ArtBook.Clip c) ? Pictures.Height(c.frames[0]) * main.transform.localScale.y : Height;
        /// <summary>Added to the order, for what is held in the hand or belongs in front of its neighbour.</summary>
        public int Lift { get; set; }
        /// <summary>The movement it falls back to.</summary>
        public string Rest { get; set; } = "idle";

        /// <summary>Whoever belongs to the other side of a battle wears its colour.</summary>
        public static Body Put(string role, int level, int size, Transform parent, Vector3 at, bool foe = false)
        {
            role = Pictures.Book.Shown(role, size);
            Body b = new GameObject(role).AddComponent<Body>();
            b.place = b.transform;
            b.place.SetParent(parent, false);
            b.place.localPosition = at;
            b.look = Pictures.Book.Of(role, level);
            (b.size, b.foe) = (size, foe);
            if (b.look == null)
            {
                GameObject o = Solids.Put(role, level, size, b.transform, Vector3.zero, true);
                b.model = o.GetComponent<Renderer>();
                b.Height = o.GetComponent<MeshFilter>().sharedMesh.bounds.max.y;
            }
            else b.Paint(size);
            b.Sort();
            return b;
        }

        private void Paint(int size)
        {
            int first = look.clips != null ? look.clips["idle_se"].frames[0] : look.body;
            float grow = look.scale > 0 ? look.scale * size : 1;
            main = Piece(Pictures.Of(first), 0);
            shown = first;
            main.transform.localScale = Vector3.one * grow;
            Height = Pictures.Height(first) * grow;
            if (look.ground >= 0) ground = Piece(Pictures.Of(look.ground), Floor);
            if (look.top == null) return;
            top = Piece(Pictures.Of(look.top[6]), 0);
            Height = Mathf.Max(Height, Pictures.Height(look.top[6]));
        }

        private SpriteRenderer Piece(Sprite picture, int place)
        {
            SpriteRenderer r = Pictures.Put(picture, transform, place);
            r.color = Pictures.Worn(painted, foe);
            return r;
        }

        /// <summary>
        /// Shows itself in another role or on another level, for example a bastion from its other side, or a worker in other clothes.
        /// Whoever moves goes on with the same movement.
        /// </summary>
        public void Become(string other, int level)
        {
            other = Pictures.Book.Shown(other, size);
            if (main == null || Pictures.Book.Of(other, level) is not { } l || l == look) return;
            (look, gameObject.name, clipMove) = (l, other, null);
            if (l.clips == null) Show(l.body); // otherwise the next picture is one of the new ones
            if (ground != null && l.ground >= 0) ground.sprite = Pictures.Of(l.ground);
        }

        /// <summary>
        /// A bastion lies around its courtyard, and who stands in there is drawn between its far and its near side. So both are cut into
        /// strips, and each takes its place in the order from the middle of the wall it shows.
        /// </summary>
        public void Settle(Content.BuildingDef def, int turned)
        {
            if (main == null || look.behind < 0) return;
            foreach ((SpriteRenderer old, int _, int _, int _) in strips) Destroy(old.gameObject);
            strips.Clear();
            main.enabled = false;
            Stand(look.behind, true);
            Stand(look.body, false);
            Rearrange();

            void Stand(int picture, bool far)
            {
                foreach ((int at, Sprite sprite) in Pictures.Strips(picture))
                {
                    strips.Add((Piece(sprite, 0), Mathf.RoundToInt((size - Middle(def, turned, at, far)) * 100), at, picture));
                }
            }
        }

        /// <summary>How far into the square, counted x + y from its nearest corner, the wall stands that this strip shows.</summary>
        private static float Middle(Content.BuildingDef def, int turned, int place, bool far)
        {
            const float Step = 0.1f;
            float across = Mathf.Clamp(place, -def.size, def.size - 1) + 0.5f, edge = Mathf.Abs(across), from = -1, to = def.size;
            bool on = false;
            for (float along = edge + Step / 2; along < 2 * def.size - edge; along += Step)
            {
                bool wall = def.Covers(turned, (int)((along + across) / 2), (int)((along - across) / 2));
                if (wall && !on)
                {
                    if (from >= 0 && !far) break;
                    from = along;
                }
                if (wall) to = along;
                on = wall;
            }
            return from < 0 ? def.size : (from + to) / 2;
        }

        /// <summary>Every piece of road shows the neighbours it leads to.</summary>
        public static void JoinRoads(Dictionary<(int x, int y), Body> roads)
        {
            foreach (((int x, int y), Body b) in roads)
                b.Join((roads.ContainsKey((x + 1, y)) ? ArtBook.RightAbove : 0) + (roads.ContainsKey((x, y + 1)) ? ArtBook.LeftAbove : 0)
                    + (roads.ContainsKey((x, y - 1)) ? ArtBook.RightBelow : 0) + (roads.ContainsKey((x - 1, y)) ? ArtBook.LeftBelow : 0));
        }

        /// <summary>A piece of road: which one follows from the neighbours it joins, a sum of ArtBook's four sides.</summary>
        public void Join(int joins)
        {
            if (main == null || look.road == null) return;
            Show(look.road[ArtBook.Road(joins, out bool mirror)]);
            Mirror(mirror);
        }

        /// <summary>A tree hangs full of fruit, or a mine is worth a visit again.</summary>
        public void Ripen(bool now)
        {
            if (main != null && look.ripe >= 0) Show(now ? look.ripe : look.body);
        }

        /// <summary>Between what stands and what lies under it, for something held in the hand.</summary>
        public int UnderFoot => Depth(transform.position) + Lift - 1;

        public static int Depth(Vector3 at) => 10000 - Mathf.RoundToInt((at.x + at.z) * 100);

        public void Sort() => Arrange(Depth(place.position) + Lift);

        /// <summary>Moves it and gives it its new place in the order.</summary>
        public void Go(Vector3 at)
        {
            place.position = at;
            Arrange(Depth(at) + Lift);
        }

        /// <summary>It has got other parts, or they were told otherwise.</summary>
        private void Rearrange()
        {
            order = int.MinValue;
            Sort();
        }

        private void Arrange(int now)
        {
            if (now == order && Lift == lifted) return;
            (order, lifted) = (now, Lift);
            if (look?.road != null)
            {
                main.sortingOrder = Lift > 0 ? order : Road + order / 100; // it lies flat; only its tufts of grass overlap
                return;
            }
            foreach ((SpriteRenderer strip, int more, int _, int _) in strips) strip.sortingOrder = order + more;
            if (model != null) model.sortingOrder = order;
            if (main != null) main.sortingOrder = order;
            if (top != null) top.sortingOrder = order + 1;
            if (ground != null) ground.sortingOrder = Lift > 0 ? order - 2 : Floor;
            foreach (SpriteRenderer arm in arms) arm.sortingOrder = order - 1; // behind the bastion itself
        }

        /// <summary>For what lies flat: grass, the remains of a building.</summary>
        public void LieDown(float strength = 1)
        {
            if (main == null) return;
            main.sortingOrder = Turf;
            painted = new Color(1, 1, 1, strength);
            main.color = Pictures.Worn(painted, foe);
            order = int.MinValue;
        }

        /// <summary>Degrees like Unity's: 0 looks along z.</summary>
        public void Face(float degrees)
        {
            if (degrees == turn && faced) return;
            (turn, faced, turned) = (degrees, true, true);
            if (model is not null) place.rotation = Quaternion.Euler(0, turn, 0);
            if (top is null) return;
            aimed = ArtBook.Aim(turn, out bool mirror);
            top.sprite = Pictures.Of(look.top[aimed]);
            top.flipX = mirror;
        }

        /// <summary>
        /// The place in the drawing order of what it shows at a point that lies so far to the right of where it stands and above it: see CameraRig.Beside. The smallest number if it shows nothing there;
        /// so does what lies flat, there its ground counts.
        /// </summary>
        public int Front(Vector2 beside)
        {
            if (model != null) return Mathf.Abs(beside.x) < size * 0.6f && beside.y > size * -0.4f && beside.y < Height * 0.7f ? order : int.MinValue;
            if (look?.road != null || main == null) return int.MinValue;
            ArtBook book = Pictures.Book;
            Vector2 p = beside * book.pixelsPerUnit;
            if (top != null && book.Hits(look.top[aimed], top.flipX ? -p.x : p.x, p.y)) return order + 1;
            int front = int.MinValue;
            foreach ((SpriteRenderer _, int more, int place, int picture) in strips)
                if (order + more > front && place == Mathf.FloorToInt(p.x / Pictures.HalfTile) && book.Hits(picture, p.x, p.y)) front = order + more;
            if (strips.Count > 0) return front;
            p /= main.transform.localScale.x;
            return book.Hits(shown, mirrored ? -p.x : p.x, p.y) ? order : int.MinValue;
        }

        /// <summary>Starts a movement at a moment of the caller's clock. "attack" and "die" run once, the others go round unless they are told not to.</summary>
        public void Move(string name, float clock, bool once = false)
        {
            if (name == move && again && !once) return;
            move = name;
            since = clock;
            again = !once && name is not ("attack" or "die");
        }

        /// <summary>Shows the picture for this moment. Which clock runs is the caller's business: a battle has its own.</summary>
        public void Animate(float clock)
        {
            if (look?.clips == null) return;
            Choose();
            if (!again && move != "die" && clock - since >= clip.Seconds)
            {
                again = true;
                move = Rest;
                Choose();
            }
            Show(clip.At(clock - since, again));
        }

        /// <summary>The pictures of this movement from this side. Whoever is not painted from every side is seen from the front.</summary>
        private void Choose()
        {
            bool same = (object)move == clipMove;
            if (same && !turned) return;
            turned = false;
            string side = ArtBook.Side(turn, out bool mirror);
            Mirror(mirror);
            if (same && (object)side == clipSide) return;
            (clipMove, clipSide) = (move, side);
            clip = look.clips.TryGetValue(move + side, out ArtBook.Clip c) ? c : look.clips[move + "_se"];
        }

        private void Show(int frame)
        {
            if (frame == shown) return;
            shown = frame;
            main.sprite = Pictures.Of(frame);
        }

        private void Mirror(bool now)
        {
            if (now != mirrored) main.flipX = mirrored = now;
        }

        public bool Striking => !again;

        private bool IsGate => look != null && look.leftOpen >= 0;

        /// <summary>Notes a piece of a wall on every tile it covers, or takes it away again.</summary>
        public static void Enter(Dictionary<(int x, int y), Body> walls, Content.BuildingDef def, int turned, int x, int y, Body piece)
        {
            for (int i = 0; i < def.size * def.size; i++)
            {
                if (!def.Covers(turned, i % def.size, i / def.size)) continue;
                if (piece == null) walls.Remove((x + i % def.size, y + i / def.size));
                else walls[(x + i % def.size, y + i / def.size)] = piece;
            }
        }

        /// <summary>Takes back what others lent it: it is on its way to another place.</summary>
        public void Part()
        {
            foreach (SpriteRenderer arm in arms) Destroy(arm.gameObject);
            arms.Clear();
        }

        /// <summary>
        /// Joins every piece of a wall to its neighbours behind it, tile by tile. A gate stands between its own tile and the next one.
        /// A bastion covers several tiles and has no arms of its own: the wall behind it lends them.
        /// </summary>
        public static void JoinAll(Dictionary<(int x, int y), Body> walls)
        {
            foreach (Body b in walls.Values) b.Part();
            foreach (((int x, int y), Body b) in walls)
            {
                if (b.main == null) continue;
                bool left = walls.TryGetValue((x, y + 1), out Body l), right = walls.TryGetValue((x + 1, y), out Body r);
                if (b.IsGate)
                {
                    b.along = (left || walls.ContainsKey((x, y - 1))) && !(right || walls.ContainsKey((x - 1, y)));
                    b.ShowGate();
                }
                else if (b.look.corner >= 0) b.Show(left && right ? b.look.corner : left ? b.look.left : right ? b.look.right : b.look.body);
                else
                {
                    if (left && l != b && l.look?.corner >= 0) b.Reach(x, y, l.look.left);
                    if (right && r != b && r.look?.corner >= 0) b.Reach(x, y, r.look.right);
                }
            }
        }

        private void Reach(int x, int y, int picture)
        {
            SpriteRenderer arm = Piece(Pictures.Of(picture), 0);
            arm.transform.position = new Vector3(x + 0.5f, 0, y + 0.5f);
            arms.Add(arm);
            Rearrange();
        }

        private void ShowGate() => Show(along ? open ? look.leftOpen : look.left : open ? look.rightOpen : look.right);

        /// <summary>Opens or closes a gate; nothing else minds.</summary>
        public void Open(bool now)
        {
            if (!IsGate || main == null || open == now) return;
            open = now;
            ShowGate();
        }

        /// <summary>Leaves what is left of it where it stood. False if it has no picture of that.</summary>
        public bool Remain()
        {
            if (main == null || look.rest < 0) return false;
            SpriteRenderer r = Pictures.Put(Pictures.Of(look.rest), transform.parent, Floor + 1);
            r.transform.position = transform.position;
            r.color = Pictures.Worn(Color.white, foe);
            return true;
        }

        public void Spring()
        {
            if (main != null && look.sprung >= 0) Show(look.sprung);
        }

        /// <summary>Colours it and mixes in white: a hit.</summary>
        public void Tint(Color c, float flash = 0)
        {
            bool lights = flash > 0 || flashing;
            if (!lights && c == painted) return;
            (painted, flashing) = (c, flash > 0);
            if (model is not null) Solids.Tint(model.gameObject, c, flash);
            if (main is null) return;
            c = Pictures.Worn(c, foe);
            main.color = c;
            if (top is not null) top.color = c;
            foreach ((SpriteRenderer strip, int _, int _, int _) in strips) strip.color = c;
            if (!lights) return;
            Pictures.Flash(main, flash);
            if (top is not null) Pictures.Flash(top, flash);
            foreach ((SpriteRenderer strip, int _, int _, int _) in strips) Pictures.Flash(strip, flash);
        }
    }
}
