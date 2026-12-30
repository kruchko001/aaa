using System;
using System.Collections.Generic;
using System.Linq;
using System.Threading.Tasks;
using Astra.Net;
using Astra.Rules;
using Astra.Sim;
using UnityEngine;
using UnityEngine.SceneManagement;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>
    /// Starts by itself in any scene, owns every part once, and decides which scene is shown: the town or a battle.
    /// After an error nobody has thought of it stops, and begins anew with the town of the server.
    /// </summary>
    internal sealed class App : MonoBehaviour
    {
        private const float RetrySeconds = 6;
        /// <summary>A hiccup is not worth a word. After so long the game says that it has no connection, and after so long it stops: too much of what is done now might be refused later.</summary>
        public const long QuietMs = 10_000;
        private const long StopMs = 120_000;
        /// <summary>So long nobody has touched the phone, and the game stops asking the server for news.</summary>
        private static readonly float IdleSeconds = float.TryParse(Argument("-astra-idle"), out float seconds) ? seconds : 1200;
        /// <summary>So long nobody has touched the phone, and the game asks less often.</summary>
        private const float QuietSeconds = 60;
        private const string NoReminders = "no-reminders", AskedToRemind = "asked-to-remind";
        private const string Unknown = RequestFailed.UnknownAccount;
        /// <summary>The kinds of battle that have a window of their own, as the server calls them.</summary>
        public const string War = "war", Strike = "strike", Friendly = "friendly";
        private Pointer pointer;
        private GameObject stage;
        private TownHud hud;
        /// <summary>What is shown instead of the town: a battle, or a look at another town.</summary>
        private MonoBehaviour away;
        /// <summary>Opens the window from which the player went away; null leads to the town.</summary>
        private Action wayBack;
        private Image veil, gate;
        private Text veilText, gateText;
        /// <summary>The town was being attacked a moment ago, and the first steps of a beginner are being shown.</summary>
        private bool wasRaided, guided;
        private string waitsFor = "";
        private Button gateButton;
        private Text gateButtonText;
#if UNITY_EDITOR || DEVELOPMENT_BUILD
        /// <summary>For whoever builds the game: what the error was.</summary>
        private Text gateWhy;
#endif
        private bool busy, dirty, rested, connecting;
        private string refusal;
        /// <summary>A battle that was cut off, and of which the player does not know yet how it ended.</summary>
        private long cutOff;
        private float busySince, patience, nextSettle, nextTry;
        /// <summary>When the player last asked for a try, 0 if not since the connection was lost.</summary>
        private float tried;
        /// <summary>There was no connection for a while: when everything is sent, the player is told what has become of it.</summary>
        private bool mending;
        private bool networked = true;
        private readonly List<string> unsaved = new();
        /// <summary>The player has been told of so many attacks suffered.</summary>
        private int toldOfRaids;
        /// <summary>The first error nobody has thought of. Those after it may only have come of it.</summary>
        private string broken;
        private bool putAway;
        /// <summary>One world is being put away, and the next one is not there yet. How dark the screen is over that, from 0 to 1.</summary>
        private bool changing;
        private float dark;
        /// <summary>The phone runs short of memory.</summary>
        private bool cramped;
        /// <summary>After so many windows what they have shown is given back.</summary>
        private const int ManyWindows = 9;
        private bool asleep;
        private float lastTouch;

        public static Sound Sound { get; private set; }
        public GameClient Client { get; private set; }
        public CameraRig Rig { get; private set; }
        public Effects Effects { get; private set; }
        public Overlay Overlay { get; private set; }
        public Windows Windows { get; private set; }
        public TownView Town { get; private set; }
        public TownWindows TownWindows { get; private set; }
        public QuestWindows Quests { get; private set; }
        public StrikeWindow Strikes { get; private set; }
        public NationWindow Nation { get; private set; }
        public GrowthWindows Growth { get; private set; }
        public Chambers Chambers { get; private set; }
        public Exhibits Exhibits { get; private set; }
        public Foundry Foundry { get; private set; }
        public Troops Troops { get; private set; }
        public Schools Schools { get; private set; }
        public HasteWindows Haste { get; private set; }
        public AdvisorWindow Advisor { get; private set; }
        public DepotWindows Depot { get; private set; }
        public Detachments Detachments { get; private set; }
        public AllianceWindows Alliance { get; private set; }
        public TradeWindows Trade { get; private set; }
        public EventWindows Events { get; private set; }
        public BattleWindows BattleWindows { get; private set; }
        public Aftermath Aftermath { get; private set; }
        public Reports Reports { get; private set; }
        public Encyclopedia Encyclopedia { get; private set; }
        public LinkWindow Link { get; private set; }
        public SettingsWindow Settings { get; private set; }
        public Profile Profile { get; private set; }
        public NewAge Age { get; private set; }

        [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.AfterSceneLoad)]
        private static void Begin()
        {
            foreach (Camera other in Camera.allCameras) other.gameObject.SetActive(false); // the game brings its own
            GameObject o = new("Astra");
            DontDestroyOnLoad(o);
            o.AddComponent<App>();
        }

        private void Awake()
        {
            Application.logMessageReceived += Heard;
            Application.targetFrameRate = Device.PicturesPerSecond;
            QualitySettings.globalTextureMipmapLimit = Device.Weak ? 1 : 0; // half the size of everything in the world, a quarter of its memory: see AstraImport
            Application.lowMemory += Cramped;
            Screen.sleepTimeout = SleepTimeout.NeverSleep;
            lastTouch = Time.unscaledTime;
            Phone.Forget();
            if (!Obb.Here)
            {
                Obb.Say(); // and nothing else can be done
                enabled = false;
                return;
            }
            Texts.Load(Argument("-astra-language"));
            Kit.EventSystem();
            Sound = Sound.Make();
            Sound.Music("jingle");
            Rig = CameraRig.Make();
            Effects = Effects.Make();
            pointer = Pointer.Make(Rig);
            Overlay = Overlay.Make(Rig);
            Windows = Windows.Make();
            TownWindows = new TownWindows(this);
            Quests = new QuestWindows(this);
            Strikes = new StrikeWindow(this);
            Nation = new NationWindow(this);
            Growth = new GrowthWindows(this);
            Chambers = new Chambers(this);
            Exhibits = new Exhibits(this);
            Foundry = new Foundry(this);
            Troops = new Troops(this);
            Schools = new Schools(this);
            Haste = new HasteWindows(this);
            Advisor = new AdvisorWindow(this);
            Depot = new DepotWindows(this);
            Detachments = new Detachments(this);
            BattleWindows = new BattleWindows(this);
            Aftermath = new Aftermath(this);
            Reports = new Reports(this);
            Encyclopedia = new Encyclopedia(this);
            Link = new LinkWindow(this);
            Settings = new SettingsWindow(this);
            Profile = new Profile(this);
            Age = new NewAge(this);
            Alliance = new AllianceWindows(this);
            Trade = new TradeWindows(this);
            Events = new EventWindows(this);
            Client = NewClient();
            Client.Changed += () => dirty = true;
            Client.Learned += c => Pictures.Book.ages = PaintedAges.Of(c);
            Client.TakenBack += (action, code) =>
            {
                string what = Texts.Get("takenBack", Texts.Get("action." + action.type), Texts.Reason(code));
                if (mending) unsaved.Add(what); // told together, when everything is sent
                else Overlay.Notice(what, true);
            };
            Client.CutOff += id => cutOff = id;
            LayCovers();
#if UNITY_EDITOR || DEVELOPMENT_BUILD
            Tour.Begin(this, pointer);
            PhoneTrial.Begin(this);
#endif
            Connect();
        }

        private static GameClient NewClient()
        {
#if UNITY_EDITOR || DEVELOPMENT_BUILD
            PhoneTrial.Look();
            if (PhoneTrial.Mode != null) return new GameClient(new PhoneTrial.Stage(), new PhoneTrial.Slate(), new SteadyClock());
#endif
            string server = ServerAddress();
            return new GameClient(new WebTransport(server), new FileStore(), new SteadyClock(), Texts.Language, Aboard, new SocketLine(server));
        }

        /// <summary>
        /// What follows this word on the command line, or null. A released app knows no such words: on a phone every other app can start this one and
        /// hand it a command line, and with another server's address it would learn the player's secret.
        /// </summary>
        private static string Argument(string name)
        {
#if UNITY_EDITOR || DEVELOPMENT_BUILD
            string[] args = Environment.GetCommandLineArgs();
            int i = Array.IndexOf(args, name);
            return i >= 0 && i + 1 < args.Length ? args[i + 1] : null;
#else
            return null;
#endif
        }

        /// <summary>
        /// Resources/astra-server.txt, or in a development build the command line: -astra-server http://... On Android that file lies in the OBB file, which others
        /// may have changed, so what counts there is the copy that AstraBuild has put into the app.
        /// </summary>
        private static string ServerAddress() => Argument("-astra-server") ??
#if UNITY_ANDROID && !UNITY_EDITOR
            Phone.Written("com.astra.server");
#else
            Resources.Load<TextAsset>("astra-server").text.Trim();
#endif

        /// <summary>A text that came with the app, or null.</summary>
        private static string Aboard(string name)
        {
            TextAsset file = Resources.Load<TextAsset>(name);
            if (file == null) return null;
            string text = file.text;
            Resources.UnloadAsset(file);
            return text;
        }

        private void LayCovers()
        {
            RectTransform canvas = Kit.Canvas("Covers", 80, true);
            veil = Kit.Box(canvas, "Veil").gameObject.AddComponent<Image>();
            veilText = Kit.Label(veil.transform, "", 26, TextAnchor.MiddleCenter);
            veilText.gameObject.AddComponent<Outline>().effectDistance = new Vector2(2, -2);
            gate = Kit.Box(canvas, "Gate").gameObject.AddComponent<Image>();
            gate.color = Color.black;
            Kit.Ground(gate.transform).texture = Pictures.Back("desk");
            const float Cloth = 134;
            Image cloth = Kit.Pin(Kit.Part(gate.transform, "cloth"), 0.5f, 1, 0, 0, 560, Cloth);
            cloth.pixelsPerUnitMultiplier = Pictures.High("cloth") / Cloth;
            Kit.Pin(Kit.Over(cloth.transform, Texts.Get("title"), 66, TextAnchor.MiddleCenter), 0.5f, 1, 0, -16, 480, 84).fontStyle = FontStyle.Bold;
            Kit.Pin(Kit.Part(gate.transform, "veil"), 0.5f, 0.5f, 0, 0, 900, 150);
            gateText = Kit.Pin(Kit.Label(gate.transform, "", 24, TextAnchor.MiddleCenter), 0.5f, 0.5f, 0, 0, 800, 130);
            gateButton = Kit.Pin(Kit.Button(gate.transform, " ", () =>
            {
                if (Client.State == Connection.Stopped || asleep) StartAnew();
                else if (Lost)
                {
                    tried = Time.unscaledTime;
                    Client.TryNow();
                }
                else Connect();
            }, Kit.Go, null, 24), 0.5f, 0.5f, 0, -130, 280, 70);
            gateButtonText = gateButton.GetComponentInChildren<Text>();
#if UNITY_EDITOR || DEVELOPMENT_BUILD
            Kit.Pin(Kit.Button(gate.transform, Texts.Get("trial"), () => PhoneTrial.Ask(this)), 1, 0, -16, 16, 230, 48);
            gateWhy = Kit.Pin(Kit.Label(gate.transform, "", 15, TextAnchor.UpperCenter, Kit.Bad), 0.5f, 0.5f, 0, -230, 900, 60);
#endif
            ShowCovers();
        }

        // ---------------------------------------------------------------- serious errors

        /// <summary>Unity tells every error here that nobody has caught. What is shown can no longer be trusted then.</summary>
        private void Heard(string what, string where, LogType type)
        {
            if (type == LogType.Exception) broken ??= (what + "\n" + where).Replace(Application.persistentDataPath, "~");
        }

        private void Cramped() => cramped = true;

        private void OnDestroy()
        {
            Application.logMessageReceived -= Heard;
            Application.lowMemory -= Cramped;
        }

        /// <summary>Nothing of what was there is to be seen any more, can be touched, or can make another error.</summary>
        private void PutAway()
        {
            putAway = true;
            Windows.Forget();
            if (stage != null) stage.SetActive(false);
            if (Town != null) Town.gameObject.SetActive(false);
            if (hud != null) hud.gameObject.SetActive(false);
            if (away != null) away.gameObject.SetActive(false);
            Overlay.ClearWorld();
        }

        /// <summary>Like closing the app and opening it again. Only the player begins it, so an error at the start cannot turn in circles.</summary>
        public void StartAnew()
        {
            SceneManager.sceneLoaded += Loaded;
            Destroy(gameObject);
            SceneManager.LoadScene(SceneManager.GetActiveScene().name);
        }

        private static void Loaded(Scene scene, LoadSceneMode mode)
        {
            SceneManager.sceneLoaded -= Loaded;
            Begin();
        }

        // ---------------------------------------------------------------- doing things

        /// <summary>
        /// Does something in the town at once, or says why not. Where only food, gold and the like are missing, the player is asked whether
        /// Crowns shall make up for it, and it may be done after all: what comes next then belongs into "then".
        /// </summary>
        public bool Try(PlayerAction a, Action then = null)
        {
            string code = Client.Do(a);
            if (code == VillageRules.OK)
            {
                then?.Invoke();
                return true;
            }
            Sound.Play("no");
            if (code == VillageRules.NOT_ENOUGH && Haste.Offer(a, then)) return false;
            Overlay.Notice(Texts.Reason(code), true);
            return false;
        }

        /// <summary>Something waits for the server.</summary>
        public bool Busy => busy;

        /// <summary>Whatever waited for a quiet moment is looked at again.</summary>
        public void Look() => dirty = true;

        /// <summary>The player is at home, and nothing is open, in hand or under way.</summary>
        public bool Resting => Town != null && away == null && !changing && !busy && !connecting && !Windows.IsOpen && Town.Placing == null;

        /// <summary>Does something of which only the server knows what it brings, and says what it was: a chest is shown with it, or somebody else does the telling.</summary>
        public void Bring(PlayerAction a, Content.ItemDef chest = null, Action tell = null)
        {
            if (!Try(a)) return;
            Run(async () =>
            {
                bool refused = false;
                void Watch(PlayerAction other, string code) => refused |= other == a;
                Client.TakenBack += Watch;
                try
                {
                    await Client.SendEverything();
                }
                finally
                {
                    Client.TakenBack -= Watch;
                }
                if (this == null || refused) return;
                if (tell != null) tell();
                else Received(Client.Shown.cargo, null, chest);
            });
        }

        /// <summary>Two or three things are a message, more are a window with pictures, and so is all that was in a chest. The note is what else there is to know.</summary>
        public void Received(Bag what, string note = null, Content.ItemDef chest = null)
        {
            Sound.Play("claim");
            if (what.Count <= 3 && chest == null)
            {
                Overlay.Notice(Texts.Get("quest.claimed", Texts.Amounts(Client.Content, what)));
                if (note != null) Overlay.Notice(note, true);
                return;
            }
            Windows.Tell(chest?.name ?? Texts.Get("received"), column =>
            {
                if (chest != null) Kit.Size(Kit.Picture(Kit.Size(Kit.Row(column, 0, TextAnchor.MiddleCenter), -1, 150), Loot.Picture(Client.Content, chest.id)), 144, 144);
                Loot.Table(column, Client.Content, what, 3, 262);
                if (note != null) Kit.Size(Kit.Label(column, note, 18, TextAnchor.MiddleCenter, Kit.Gold), -1, 60);
            });
        }

        /// <summary>
        /// Runs something that waits for the server. One at a time: the screen takes no other touch meanwhile,
        /// so a second tap cannot start it twice. What it says is seen only after a little patience: quick answers do not flicker.
        /// </summary>
        public async void Run(Func<Task> work, Action<string> failed = null, string says = "wait", float patience = 0.4f)
        {
            if (busy) return;
            busy = true;
            busySince = Time.unscaledTime;
            this.patience = patience;
            waitsFor = Texts.Get(says);
            string problem = null;
            long millis = 0;
            try
            {
                await work();
            }
            catch (RequestFailed e)
            {
                (problem, millis) = (e.code, e.millis);
            }
            catch (Exception e)
            {
                Debug.LogException(e);
                problem = "SERVER_ERROR";
            }
            busy = false;
            if (problem == null || this == null) return;
            if (failed != null) failed(problem);
            else Overlay.Notice(Texts.Reason(problem, millis), true);
        }

        private async void Connect()
        {
            if (connecting) return;
            connecting = true;
            if (refusal == Unknown) Client.ForgetAccount(); // the button said so
            refusal = null;
            try
            {
                await Client.Connect();
                if (this == null || Client.State == Connection.Stopped) return;
                mending |= Client.UnsentCount > 0; // from the last time
                if (stage == null) SetUp();
                GoHome();
            }
            catch (RequestFailed e)
            {
                refusal = e.code; // the gate says what is wrong
                nextTry = Time.unscaledTime + RetrySeconds;
            }
            catch (Exception e)
            {
                Debug.LogException(e);
                nextTry = Time.unscaledTime + RetrySeconds;
            }
            finally
            {
                connecting = false;
            }
        }

        private void SetUp()
        {
            stage = Stage.Make(Client.Content.rules.gridSize, null);
            Town = TownView.Make(this);
            hud = TownHud.Make(this);
        }

        // ---------------------------------------------------------------- scenes

#if UNITY_EDITOR || DEVELOPMENT_BUILD
        /// <summary>Which other world is shown: a battle, a visit, a replay or the Layout Editor.</summary>
        internal string World => away != null ? away.GetType().Name : "";

        /// <summary>The town and another world are never shown together.</summary>
        internal bool Doubled => !changing && Town != null && Town.gameObject.activeSelf == (away != null);
#endif

        /// <summary>On the way from one world to another.</summary>
        public bool Changing => changing;

        /// <summary>What the world shows that the player leaves is given back before the town is built again.</summary>
        public async void GoHome()
        {
            bool wasAway = away != null;
            if (away != null) Destroy(away.gameObject);
            away = null;
            wayBack = null;
            Overlay.ClearWorld();
            Windows.Forget();
            Town.gameObject.SetActive(true);
            hud.Show(true);
            pointer.User = Town;
            Effects.Clear();
            if (wasAway || Town.Selected == 0) Rig.Arrive(Stage.Middle, 11);
            dirty = true;
            if (!wasAway) return;
            changing = true;
            try
            {
                await Store.Tidy();
            }
            finally
            {
                changing = false;
            }
        }

        /// <summary>Home from a battle, and back into the window from which battles of this kind begin.</summary>
        public void Return(string from)
        {
            GoHome();
            Reopen(from);
        }

        public void Reopen(string from)
        {
            if (from == War) Alliance.Open("war");
            if (from == Friendly) Alliance.Open("board");
            if (from == Strike) Strikes.Open();
        }

        /// <summary>Out of a replay, somebody else's town or the Layout Editor, to where the player came from.</summary>
        public void Leave()
        {
            Action to = wayBack;
            GoHome();
            to?.Invoke();
        }

        /// <summary>
        /// Into another world: first the one that is shown is taken down and what only it needed is given back, then the next one is built. So a phone never has to
        /// hold both. back opens the window again from which the player came; again is the same world once more, which needs the same pictures.
        /// </summary>
        private async Task Enter<T>(Func<T> make, Action back = null, bool again = false) where T : MonoBehaviour, IPointerUser
        {
            changing = true;
            try
            {
                Town.TakeDown();
                if (away != null) Destroy(away.gameObject);
                away = null;
                wayBack = back;
                Overlay.ClearWorld();
                Windows.Forget();
                Town.gameObject.SetActive(false);
                hud.Show(false);
                pointer.User = null;
                Effects.Clear();
                ShowCovers();
                if (!again) await Store.Tidy();
                if (this == null) return;
                if (Town.gameObject.activeSelf) // the line came back meanwhile, and that leads home
                {
                    Windows.Forget();
                    Town.gameObject.SetActive(false);
                    hud.Show(false);
                    wayBack = back;
                }
                T scene = make();
                away = scene;
                pointer.User = scene;
            }
            finally
            {
                changing = false;
                if (this != null && away == null) GoHome(); // it could not be built
            }
        }

        /// <summary>
        /// The music belongs to what is on the screen. An open window may have a piece of its own, and so have a battle and the look around before it.
        /// News waits for a window that wants to be alone, and for a celebration.
        /// </summary>
        private void Tune()
        {
            Overlay.Holds = Windows.Alone || away == null && Town != null && Town.Celebrates;
            Overlay.OverWindow = Windows.IsOpen;
            if (Windows.Theme.Length > 0) Sound.Music(Windows.Theme);
            else if (away is BattleScene b) Sound.Music(b.Begun ? "music-battle" : "music-before");
            else if (Town != null) Sound.Music(guided ? "music-guide" : "music-home");
        }

        /// <summary>The way to another player's town begins with a look at one's own army.</summary>
        public void FindRaid()
        {
            int era = Client.Content.rules.raid.era;
            if (Client.Rules.Era(Client.Shown) < era) Overlay.Notice(TownWindows.NeedsEra(era), true);
            else BattleWindows.Prepare();
        }

        /// <summary>Looks for an opponent, and for the next one.</summary>
        public void Search() => OutOfPeace("treaty.end.search", peace => Find(new BattleRequest { breakTreaty = peace }, true, "battle.searching"), BattleWindows.Prepare);

        public void StartMission(string id) => Find(new BattleRequest { mission = id });

        public void FindWar(int place) => Find(new BattleRequest { warPlace = place });

        public void Revenge(long battleId) => OutOfPeace("treaty.end.revenge", peace => Find(new BattleRequest { revenge = battleId, breakTreaty = peace }), Reports.Open);

        public void FindStrike() => Find(new BattleRequest { strike = true });

        public void TakeUp(long challenge) => Find(new BattleRequest { challenge = challenge });

        /// <summary>An attack on another player ends one's own Peace Treaty, so the player is asked first.</summary>
        private void OutOfPeace(string question, Action<bool> go, Action back)
        {
            long left = Client.ShieldUntil - Client.Now;
            if (left <= 0) go(false);
            else Windows.Ask(Texts.Get("treaty"), Texts.Get(question, Texts.Time(left), Client.Content.rules.raid.Broken(left)), Texts.Get("yes"), () => go(true), back);
        }

        private void Find(BattleRequest what, bool more = false, string says = "wait") => Run(async () =>
        {
            Offer o = await Client.FindBattle(what);
            if (this == null) return;
            BattleRunner runner = new(o.record); // throws for a record this version cannot compute, while the player still is where they were
            await Enter(() => BattleScene.Scout(this, runner, o, more), () => Reopen(o.kind));
        }, null, says, more ? 0 : 0.4f);

        /// <summary>A walk through a War Base of the other side.</summary>
        public void Visit(int place, bool mayAttack) => Run(async () =>
        {
            Scouted s = await Client.ScoutWar(place);
            if (this != null) await Enter(() => Game.Visit.Make(this, place + ". " + s.name, "", s.nation, s.layout, s.generals, true, mayAttack ? () => FindWar(place) : null,
                s.spied == null ? null : new SpyWindow(this, s).Open), () => Reopen(War));
        });

        public void VisitAlly(int place) => Run(async () =>
        {
            Ally a = await Client.VisitAlly(place);
            if (this != null) await Enter(() => Game.Visit.Make(this, place + ". " + a.name, "", a.nation, a.layout, new Tally(), false), () => Reopen(War));
        });

        /// <summary>A walk through somebody else's town, or through their War Base. back is where the player came from.</summary>
        public void VisitTown(long account, bool war, Action back) => Run(async () =>
        {
            Home h = await Client.VisitTown(account, war);
            if (this == null) return;
            string about = Texts.Age(Client.Content, h.era) + "   " + Texts.Get("medals", Texts.Number(h.rating)) + (h.alliance.Length > 0 ? "\n" + h.alliance : "");
            await Enter(() => Game.Visit.Make(this, h.name + (war ? "   " + Texts.Get("plan.war") : ""), about, h.nation, h.layout, h.generals, false, null, null, () => Profile.Of(h)), back);
        });

        /// <summary>The Layout Editor, for the town or for the War Base; the way back leads home or into the window of the war.</summary>
        public void EditBase(bool forWar, bool toWar = false) => Run(() => Enter(() => PlanView.Make(this, forWar), toWar ? () => Reopen(War) : null));

        public void WatchReplay(long battleId, Action back) => Run(async () =>
        {
            Replay r = await Client.LoadReplay(battleId);
            if (this != null) await Play(r, back);
        });

        /// <summary>From its start once more; the way back stays the same.</summary>
        public void Rewind(Replay r) => Run(() => Play(r, wayBack, true));

        public void ShowReplay(Replay r) => Run(() => Play(r, null));

        private Task Play(Replay r, Action back, bool again = false)
        {
            BattleRunner runner;
            try
            {
                runner = new BattleRunner(r.record, r.orders);
            }
            catch (ArgumentException)
            {
                Overlay.Notice(Texts.Reason("REPLAY_TOO_OLD"), true);
                return Task.CompletedTask;
            }
            return Enter(() => BattleScene.Watch(this, runner, r), back, again);
        }

        // ---------------------------------------------------------------- every frame

        private bool Fighting => away is BattleScene b && b.Live;

        /// <summary>States in which only the player can do something about it.</summary>
        private static bool Closed(Connection s) => s is Connection.SignedInElsewhere or Connection.UpdateRequired or Connection.TownClosed or Connection.Maintenance or Connection.RegionBlocked or Connection.Stopped;

        private void Update()
        {
            // a battle is brought to its end first: its orders are saved, and what is wrong with the pictures does not decide it
            if (broken != null && !(away is BattleScene b && b.GoesOn)) Client.Stop(broken);
            if (Client.State == Connection.Stopped)
            {
                ShowCovers();
                if (!putAway) PutAway();
                return;
            }
            if (asleep)
            {
                ShowCovers();
                return;
            }
            if (Input.touchCount > 0 || Input.anyKey || busy || Fighting || Client.Shown == null) lastTouch = Time.unscaledTime;
            else if (Time.unscaledTime - lastTouch > IdleSeconds) FallAsleep();
            Client.Quiet = Time.unscaledTime - lastTouch > QuietSeconds;
            if (Client.Shown != null && !Fighting)
            {
                Client.Tick();
                if (Time.unscaledTime >= nextSettle)
                {
                    nextSettle = Time.unscaledTime + 1;
                    Client.Settle();
                }
            }
            bool unreached = Client.State == Connection.Offline || (Town == null && !Closed(Client.State));
            if (unreached && refusal != Unknown && !connecting && Time.unscaledTime >= nextTry || !connecting && Client.LookAgain) Connect();
            bool resting = Resting;
            dirty |= resting && !rested; // whatever waited for a quiet moment has its turn now
            rested = resting;
            if (Store.Lost != null && !Fighting && !changing) // the battle is brought to its end first
            {
                PutAway();
                Obb.Say();
                enabled = false;
                return;
            }
            if (cramped && !changing || Windows.Shut >= ManyWindows && Resting)
            {
                (cramped, Windows.Shut) = (false, 0);
                _ = Store.Tidy(); // while the game goes on: what is on the screen stays
            }
            if (dirty && !changing && Client.Shown != null && Town != null)
            {
                dirty = false;
                guided = Quests.Guide() != null;
                if (away == null)
                {
                    Town.Sync();
                    hud.Refresh();
                    Quests.Watch();
                    Age.Watch();
                    Nation.AskOnce();
                    if (Client.NewRaids > toldOfRaids && !Raided) Overlay.Notice(Texts.Get("raided.away", Client.NewRaids), true);
                    toldOfRaids = Raided ? toldOfRaids : Client.NewRaids;
                    AskToRemind();
                }
                else if (away is PlanView plan) plan.Sync();
                Windows.MarkDirty();
            }
            Mend();
            if (cutOff != 0 && Resting) TellOfCutOff();
            Alliance.Invite(Resting);
            if (Input.GetKeyDown(KeyCode.Escape) && !busy) Back();
            Tune();
            ShowCovers();
        }

        // ---------------------------------------------------------------- while nobody looks

        /// <summary>Nobody has touched the phone for a long time. Everything is saved, nothing more is asked, and the phone may switch its screen off.</summary>
        private void FallAsleep()
        {
#if UNITY_EDITOR || DEVELOPMENT_BUILD
            if (PhoneTrial.Mode != null) return; // it runs by itself
#endif
            asleep = true;
            _ = Client.Rest();
            Remind();
            Screen.sleepTimeout = SleepTimeout.SystemSetting;
            PutAway();
        }

        /// <summary>Whether the player is told of what happens in the town: they have not said no, and the phone allows it. Only this device knows.</summary>
        public static bool Reminds => PlayerPrefs.GetInt(NoReminders, 0) == 0 && Phone.MayRemind;

        /// <summary>The player's switch. If the phone says no, it is the phone's settings where that can be changed.</summary>
        public void LetRemind(bool wanted)
        {
            PlayerPrefs.SetInt(NoReminders, wanted ? 0 : 1);
            if (wanted) Phone.AskToRemind(allowed =>
            {
                if (!allowed) Overlay.Notice(Texts.Get("settings.reminders.refused"), true);
                Windows.MarkDirty();
            });
        }

        /// <summary>The phone's own question comes once, when there is something worth waiting for.</summary>
        private void AskToRemind()
        {
            const long Worth = 5 * 60_000;
            if (Reminds || PlayerPrefs.GetInt(NoReminders, 0) > 0 || PlayerPrefs.GetInt(AskedToRemind, 0) > 0 || !Client.Shown.buildings.Exists(b => b.job != null && b.job.endsAt - Client.Now > Worth)) return;
            PlayerPrefs.SetInt(AskedToRemind, 1);
            Phone.AskToRemind();
        }

        /// <summary>The phone tells the player what becomes of the town: a few things at most, and never what others do to it.</summary>
        private void Remind()
        {
            if (!Reminds) return;
            string Name(string id) => id == "" ? "" : Client.Content.Building(id)?.name ?? Client.Content.Unit(id)?.name ?? Loot.Name(Client.Content, id);
            Phone.Reminder Told(Reminders.Reminder r) => new()
            {
                inMs = r.at - Client.Now, text = Texts.Get("remind." + r.text, Name(r.about)), untilMs = r.until - Client.Now, later = r.until > 0 ? Texts.Get("remind.peace.over") : "",
            };
            List<Reminders.Reminder> all = Reminders.All(Client.Content, Client.Rules, Client.Shown, Client.ShieldUntil, Client.Now);
            Phone.Remind(Reminders.Chosen(all, Client.Now, n => UnityEngine.Random.Range(0, n)).ConvertAll(Told));
        }

        /// <summary>The server has been silent for so long that the town is closed until it answers. Nothing is lost by it, and a battle goes on.</summary>
        private bool Lost => away == null && !asleep && Client.OutFor >= StopMs;

        /// <summary>After a time without a connection, or a start with steps left over from the last time: says whether everything was saved, and if not, what.</summary>
        private void Mend()
        {
            mending |= Client.OutFor >= QuietMs;
            bool network = Application.internetReachability != NetworkReachability.NotReachable;
            if (network && !networked) Client.TryNow(); // the phone knows it first
            networked = network;
            if (Client.State == Connection.SignedInElsewhere) // the gate has said what is lost
            {
                mending = false;
                unsaved.Clear();
            }
            if (!mending || Client.State != Connection.Online || Client.UnsentCount > 0 || Client.Asking || !Resting) return;
            mending = false;
            if (unsaved.Count == 0) Overlay.Notice(Texts.Get("link.saved"));
            else if (unsaved.Count == 1) Overlay.Notice(unsaved[0], true);
            else
            {
                List<string> lines = unsaved.GroupBy(u => u).Select(u => u.Count() > 1 ? u.Count() + " x " + u.Key : u.Key).ToList();
                Windows.Open(Texts.Get("link.unsaved"), column =>
                {
                    TownWindows.Note(column, Texts.Get("link.unsaved.how"), null, 60, TextAnchor.MiddleCenter);
                    foreach (string line in lines) TownWindows.Note(column, line, Kit.Ink, 46, TextAnchor.MiddleLeft);
                });
            }
            unsaved.Clear();
        }

        /// <summary>What became of a battle that was cut off is shown like the end of any other.</summary>
        private void TellOfCutOff()
        {
            long id = cutOff;
            cutOff = 0;
            Run(async () =>
            {
                Replay r = await Client.LoadReplay(id);
                if (this != null) Aftermath.Open(r.outcome, r.opponent, r.record, id, r.kind, true);
            }, _ => { }); // the Battle Log has it too
        }

        /// <summary>Somebody scouts or attacks the town just now: its gates stay shut until that is over.</summary>
        private bool Raided => (away == null || away is PlanView) && Client.RaidedUntil > Client.Now;

        /// <summary>The back button of a phone: one step out, never out of a running battle.</summary>
        internal void Back()
        {
            if (Windows.IsOpen) Windows.Close();
            else if (away != null && !Fighting) Leave();
            else if (Town != null && Town.Placing != null) Town.DropCarry();
            else if (Town != null && Town.Selected != 0) Town.Select(0);
        }

        private void ShowCovers()
        {
            Connection s = Client.State;
            bool lost = Lost, trying = lost && (Client.Asking || Time.unscaledTime < tried + 1) && tried > 0;
            bool closed = Town == null || lost || s == Connection.Offline || Closed(s) || asleep || s == Connection.Connecting && gate.gameObject.activeSelf; // it opens only on the town
#if UNITY_EDITOR || DEVELOPMENT_BUILD
            closed &= !PhoneTrial.Asking || s == Connection.Stopped; // its window lies under the gate
#endif
            bool raided = !closed && Raided;
            if (raided != wasRaided) Sound.Play((wasRaided = raided) ? "raid" : "raid-over");
            if (gate.gameObject.activeSelf != (closed || raided)) gate.gameObject.SetActive(closed || raided);
            if (raided)
            {
                gateText.text = Texts.Get(Client.Scouted ? "gate.scouted" : "gate.raided", Texts.Time(Client.RaidedUntil - Client.Now));
                gateButton.gameObject.SetActive(false);
            }
            if (closed)
            {
                gateText.text = Texts.Get(refusal == Unknown ? "gate.unknown" : trying ? "link.trying" : lost ? "gate.lost" : asleep && s != Connection.Stopped ? "gate.idle" : s == Connection.Maintenance && Client.OpensIn > 0 ? "gate.Maintenance.until" : "gate." + s, Texts.Time(Client.OpensIn));
                if (s == Connection.SignedInElsewhere && Client.GivenUp > 0) gateText.text += "\n" + Texts.Get("gate.givenUp", Client.GivenUp);
                if (!lost) tried = 0;
#if UNITY_EDITOR || DEVELOPMENT_BUILD
                gateWhy.text = s == Connection.Stopped ? Client.Broken.Split('\n')[0] : "";
#endif
                bool button = s == Connection.Stopped || asleep || lost && !trying || !connecting && s is Connection.Offline or Connection.SignedInElsewhere or Connection.TownClosed or Connection.Maintenance or Connection.RegionBlocked;
                if (gateButton.gameObject.activeSelf != button) gateButton.gameObject.SetActive(button);
                gateButtonText.text = Texts.Get(refusal == Unknown ? "gate.anew" : s == Connection.SignedInElsewhere ? "gate.here" : s == Connection.Stopped || asleep ? "gate.reload" : "again");
                gateButton.name = "Button " + gateButtonText.text;
            }
            bool waiting = busy || changing || (connecting && !closed);
            dark = changing ? 1 : Mathf.MoveTowards(dark, 0, Mathf.Min(0.1f, Time.unscaledDeltaTime) * 4); // the next world comes out of the dark
            if (veil.gameObject.activeSelf != (waiting || dark > 0)) veil.gameObject.SetActive(waiting || dark > 0);
            if (veil.raycastTarget != waiting) veil.raycastTarget = waiting;
            bool slow = busy && !changing && Time.unscaledTime - busySince > patience;
            veil.color = new Color(0.05f, 0.06f, 0.14f, Mathf.Max(dark, slow ? 0.55f : 0));
            veilText.gameObject.SetActive(slow);
            veilText.text = Client.Unanswered ? Texts.Reason(RequestFailed.NoAnswer) : waitsFor;
        }

        /// <summary>Going away: send what is unsent, and leave word when to come back. Coming back: ask for the time and the news.</summary>
        /// <summary>What is unsent is kept in any case. A phone puts an app aside before it closes it, so this is only for the few that do not.</summary>
        private void OnApplicationQuit()
        {
            if (Client?.Shown != null) _ = Client.Rest();
        }

        private void OnApplicationPause(bool paused)
        {
            lastTouch = Time.unscaledTime;
            if (Client?.Shown == null || asleep || Client.State == Connection.Stopped) return;
            if (paused) Remind();
            else Phone.Forget();
            if (Fighting)
            {
                if (paused) Client.HangUp();
                return;
            }
            if (Client.State == Connection.Online || Client.State == Connection.Retrying) _ = paused ? Client.Rest() : Client.Flush();
        }
    }
}
