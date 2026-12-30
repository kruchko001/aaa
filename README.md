# Astra

A town-building strategy game: lead a town from the Dawn Age to the Robotics Age, choose a nation, train an army, play the campaign, attack other
towns, join an alliance, pass laws and fight World Wars. The climb through the 18 ages has an end, but it takes years; around it run wars, rankings, events and
daily goals that never stop. In English, German, French and Spanish. Unity client, Java server, MySQL.

| Folder | What it is |
|---|---|
| `client/` | Unity project (6000.3.31f1). `Assets/Astra/Core` and `Art` are free of the engine, `Game` is what needs Unity |
| `server/` | Java 21, Spring Boot. `core` holds the rules and the battle, `app` holds HTTP and the WebSocket beside it, MySQL and matchmaking |
| `content/` | All names and numbers of the game: `build_content.py`, `campaign.py` for the campaign, `agequests.py` for the quests of each age, `library.py`, `university.py`, `council.py`, `museum.py` and `manufactory.py` for the ladders of the same names, `land.py` for the land between the buildings, `systems.py` for laws, expeditions, daily goals, events and seasons, `encyclopedia.py` for what the app explains, `preview.py` to see which events come when, and `words/` with the names in other languages |
| `golden/` | Recorded battles, town actions and changes of documents which Java and C# must both reproduce exactly |
| `tools/` | Test scripts, .NET projects that test the client without Unity, the art importer, and `twin.py`, which writes the C# copy of the rules |
| `docs/ARCHITECTURE.md` | How it works, and why |
| `docs/PHONE_TRIAL.md` | How to measure Astra on real phones |
| `docs/SECURITY_HANDOVER.md` | For the person who will protect the server |

**The pictures and sounds of the game are not in this repository.** Without them the server runs and the code can be tested, but the complete app cannot be built.

## Start the server

With Docker:

    cp .env.example .env          # and choose two passwords
    docker compose up --build

Or run only the database in Docker and the server directly:

    docker compose up -d db
    cd server && mvn package
    ASTRA_DB_PASSWORD=... java -jar app/target/astra-server.jar

The server listens on http://127.0.0.1:8090 and creates its tables itself. `/actuator/health` tells whether it is up.

Settings for trying things out, all optional:

| Variable | Meaning | Default |
|---|---|---|
| `ASTRA_WAR_PLANNING_MS` | length of Planning Day | 82800000 (23 h) |
| `ASTRA_WAR_BATTLE_MS` | length of War Day | 86400000 (24 h) |
| `ASTRA_WAR_FALLBACK_MS` | after this, barbarians take the other side | 900000 (15 min) |
| `ASTRA_PACE_CHECK` | refuse orders that are ahead of the battle's clock. Leave it on in public | true |
| `ASTRA_LIMIT_PER_SECOND` | how many requests a second an account may make; 0 means no limit | 5 |
| `ASTRA_LIMIT_BURST` | how many it may make at once after a rest | 60 |
| `ASTRA_TOWN_MEMORY_MB` | memory for the towns players have on their screens, so that only changes are sent. About 6 KB each, two for every player | 128 |
| `ASTRA_ROW_MEMORY_MB` | memory for towns as they lie in the database, so that it need not send them again. About 5 KB each; 0 means none | 128 |
| `ASTRA_GATHER_MS` | so many milliseconds a question to the database waits for others that go with it; -1 means each goes alone | 5 |
| `ASTRA_WAR_SMALLER` | further sizes of a World War, such as `1,2`, to try one out with few people | none |
| `ASTRA_CONTENT` | newer game data than the server was built with, see [New events and ages](#new-events-and-ages) | the data in the server |

With `docker compose` they must be added under `environment` of the server. `ASTRA_CONTENT` is there already and names `content/astra-content.json`.

## Many players

The game has no limit for them. It is laid out for **1,000,000 towns and 12,000 players at the same time**, with one MySQL and one server:

| | Processor cores | Memory | Disk |
|---|---|---|---|
| MySQL | 4 | 12 GB, `ASTRA_DB_MEMORY=8G` | 500 GB SSD |
| Astra's server | 4 | 6 GB, `ASTRA_JAVA_OPTIONS=-Xmx4g` | 20 GB |

A second server behind the entrance is worth it, so that one can stop. The disk is mostly for battles and their replays; `ASTRA_KEEP_DAYS` says how long they stay. How this was measured and calculated:
[ARCHITECTURE.md](docs/ARCHITECTURE.md#a-million-towns).

Settings in `.env`:

| Variable | Meaning | Default |
|---|---|---|
| `ASTRA_DB_MEMORY` | memory of MySQL. On a computer of its own, about two thirds of what it has | 1G |
| `ASTRA_DB_POOL` | lines from one server to the database | 32 |
| `ASTRA_DB_CONNECTIONS` | lines the database accepts. More than servers times `ASTRA_DB_POOL` | 600 |
| `ASTRA_DB_LOG_SECONDS` | MySQL keeps its binary log for so long. Copies for a moment between two backups need it | 259200 (3 days) |
| `ASTRA_LINE` | `false` turns the WebSocket off: the apps then ask every 30 to 90 seconds and hear of news later ([how](docs/ARCHITECTURE.md#the-line-lines-bell-socketline)) | true |
| `ASTRA_KEEP_DAYS` | battles with their replays, World Wars and bookings leave so many days after they were over, 7 at least | 30 |
| `ASTRA_TOWN_MEMORY_MB` | memory of one server for the towns of the players who are there: 12 KB for each player | 192 |
| `ASTRA_JAVA_OPTIONS` | options for Java, for example `-Xmx4g`. Without it the server may take 70 % of the memory | |
| `ASTRA_SERVERS` | how many servers `docker-compose.many.yml` starts | 2 |

Without Docker, `ASTRA_CONNECTIONS` (100000) says how many connections one server keeps open, two for every player who is there: the line, and one for HTTP. The system must allow as many open files (`ulimit -n`).

Several servers behind one entrance, on one database. The clocks of their computers have to be right (NTP): the game follows the one that is furthest ahead, and
[its time never goes back](docs/ARCHITECTURE.md#saving-c14).

    ASTRA_SERVERS=4 docker compose -f docker-compose.yml -f docker-compose.many.yml up --build

If one of them stops, the others take over its players. What was measured, and where the limit is, stands in [ARCHITECTURE.md](docs/ARCHITECTURE.md#many-players-at-once). To measure it yourself, on a
**test server only**, with `ASTRA_LIMIT_PER_SECOND=0`:

    java tools/load/Load.java found 127.0.0.1:8090 players.txt 2000        # founds 2,000 towns
    java tools/load/Load.java play  127.0.0.1:8090 players.txt 2000 60     # plays with them for a minute

### A second database

If the only MySQL breaks, the game stands still, and whatever came after the last backup is lost. A second one on another computer holds the same at every moment and can take over. It needs as much memory and disk as the first.

1. On both computers the same `ASTRA_DB_ROOT_PASSWORD`, `ASTRA_DB_PASSWORD` and `ASTRA_DB_COPY_PASSWORD` in `.env`, and the address in your **private network** as `ASTRA_DB_BIND`. On the second one `ASTRA_DB_ID=2`.
   Then on each: `docker compose up -d db`. Nobody outside may reach these ports.
2. In `.env`, `ASTRA_DB_MAIN` and `ASTRA_DB_STANDBY` are the addresses with their ports, for example `10.0.0.5:3316` and `10.0.0.6:3316`.
3. `tools/standby.sh begin` copies everything. The game goes on meanwhile.

| | |
|---|---|
| `tools/standby.sh status` | is the second one up to date? Ends with 1 if not. [`tools/watch.sh`](#be-told-when-something-breaks) asks this for you |
| `tools/standby.sh takeover` | the second one becomes the main database. After a failure, or on purpose, to work on the first one |

After `takeover` start Astra's servers anew with the new address in `ASTRA_DB_URL`; the script says how. Players stay signed in, and what they did meanwhile waits on their phones.
**It does not happen by itself:** somebody has to be told and has to decide. **If the first one failed, make sure that it stays off** until `tools/standby.sh begin --replace` has made it the new standby.

A standby is no backup: what is deleted by mistake is deleted in both. Make backups from the standby, so that the game does not notice:

    tools/standby.sh backup

writes everything into a folder of its own, in the volume `backups` of the standby (6 seconds for a million towns without old battles; with many battles as long as the disk needs to copy them). Take it to another
place and delete old ones by hand. To play from such a folder:

1. Let its files belong to the user `mysql` (999 in the image) and start a MySQL on it as its data folder, with the options in `docker-compose.yml` **and `--skip-replica-start`**.
2. Before anything else: `RESET REPLICA ALL`. Otherwise it still thinks it is a standby and may look for the old main database.
3. Start Astra's server with its address. Everything that happened after the backup is lost.

`mysqldump --single-transaction --routines --triggers --set-gtid-purged=OFF astra | gzip` works too and fits other versions of MySQL, but takes much longer: 1.5 minutes to write and 4 to read for a million towns without
old battles, and hours with a month of them. To read such a file in, stop Astra's server and **empty the database first** (`DROP DATABASE astra; CREATE DATABASE astra;`): a file from before an update does not know the tables that
came with it, they would stay there, and the next start of the server would fail on them.

### Be told when something breaks

`tools/watch.sh` asks the servers, the second database and the disks every 30 seconds. When something is wrong twice in a row, when it is well again, and every hour in between, it gives a line of text to the command in
`ASTRA_ALERT`. In `.env`:

    ASTRA_WATCH_SERVERS=http://10.0.0.10:8090 http://10.0.0.11:8090
    ASTRA_WATCH_DISKS=/
    ASTRA_ALERT=mail -s Astra you@example.org

`tools/watch.sh once` looks once and shows everything. Try `ASTRA_ALERT` before you rely on it: when it starts, the watcher sends a first line. Run it on a computer that is neither the server nor a database, because nobody
is told when that computer itself stops. It sees only disks of its own computer, so run a second one with `ASTRA_WATCH_DISKS` where the databases are. So that it starts again by itself, for example `/etc/systemd/system/astra-watch.service`:

    [Service]
    ExecStart=/opt/astra/tools/watch.sh
    Restart=always
    [Install]
    WantedBy=multi-user.target

### Many units

For 1,000,000 towns and 12,000 players at once **this is not needed**. One database carries only so many players. For many more the game runs in several units, each with a MySQL and servers of its own. Players notice nothing of it. How it works, what was measured and how many computers it takes:
[ARCHITECTURE.md](docs/ARCHITECTURE.md#many-units).

Two units on one computer, to try it out. `.env` needs `ASTRA_INSIDE_KEY`, for example from `openssl rand -hex 24`:

    docker compose -f docker-compose.yml -f docker-compose.units.yml up --build

For real:

1. Write the list of all units, one in a line: its number and the addresses of its servers. **Unit 0 always exists.** A game that runs already is unit 0 and keeps its database.

       0 http://10.0.0.10:8090 http://10.0.0.11:8090
       1 http://10.0.1.10:8090 http://10.0.1.11:8090

2. Start the servers of each unit on an empty database of its own, with these settings:

   | Variable | Meaning |
   |---|---|
   | `ASTRA_UNIT` | the number of the unit |
   | `ASTRA_UNITS` | the path of the list. It is read again when it changes, so a new unit needs no restart |
   | `ASTRA_INSIDE_KEY` | the key by which servers know each other, 32 letters or more, the same everywhere |
   | `ASTRA_UNIT_PLAYERS` | with so many players at once a unit is full, and new towns are founded in the next one (20,000) |

3. Write the configuration of the entrance and start as many of them as needed: `python3 tools/units.py units.txt > entrance.conf`.

The servers must reach each other, and nobody else may reach them except through the entrance. When updating, stop and start one unit after the other; meanwhile nobody can move between units of different versions.

**Looking after several units:** a number divided by 1,000,000,000,000 is the unit a town was founded in. If `account.away` is set there, it lives in that unit now. Maintenance and letters to everybody have to be written into every database. Write the same
words and the same `from_at` everywhere: then somebody who moves does not get the gift twice. Live events come from unit 0, by themselves.

**Update server and app together**: an app with an older protocol is asked to update. The first start of a server from 2026-12-27 or later packs every town in the database, so make a backup before. The first start from 2026-12-29 on rewrites bookings and battles: with a million towns it took 2.5 minutes.

## Look after the game

The server decides everything itself and writes down what our own app would not do, and what went wrong in the app. Nobody is punished by it: people have to look.
There is no tool for it yet, only MySQL:

    SELECT * FROM suspect ORDER BY weight DESC LIMIT 20;                        -- whom to look at first
    SELECT * FROM watch WHERE account_id = 123 ORDER BY day, kind;              -- why
    SELECT * FROM watch WHERE kind IN ('stopped', 'replay') ORDER BY last_at DESC LIMIT 50;   -- errors of our app, as devices report them

    UPDATE account SET closed_until = UNIX_TIMESTAMP(NOW() + INTERVAL 3 DAY) * 1000 WHERE id = 123;     -- close a town for three days
    UPDATE account SET closed_until = 0 WHERE id = 123;                                                 -- open it again

Towns are packed since then. To read one as it was when it was last written whole:
`SELECT CONVERT(UNCOMPRESS(state) USING utf8mb4) FROM village WHERE account_id = 123;`, and what has changed since: `SELECT CONVERT(UNCOMPRESS(changed) USING utf8mb4) FROM step WHERE account_id = 123;`
Whoever writes one by hand also raises its revision, or servers go on with the one they remember: `UPDATE village SET state = COMPRESS('…'), revision = revision + 1 WHERE account_id = 123;`

What the kinds mean is in [ARCHITECTURE.md](docs/ARCHITECTURE.md#what-the-server-notices-watch). Whoever is in a closed town learns so with the next request, after one and a half minutes at the latest.

**Maintenance**: between these two times nobody gets in, and the app says how long it still takes. Battles that have begun are fought to their end, so wait four minutes before you stop the
server. While it is down, let the proxy in front answer everything with status 503 and `{"code": "MAINTENANCE"}`. A letter some days before tells the players in time.

    UPDATE pause SET from_at = UNIX_TIMESTAMP(NOW() + INTERVAL 10 MINUTE) * 1000, until_at = UNIX_TIMESTAMP(NOW() + INTERVAL 70 MINUTE) * 1000;
    UPDATE pause SET from_at = 0, until_at = 0;                                                         -- open again at once

**What members write to each other** can be reported. Look at it every day; nobody is punished by itself:

    SELECT * FROM complaint ORDER BY last_at DESC LIMIT 50;
    DELETE FROM alliance_news WHERE id = 456 AND kind = 'chat';                                         -- news_id; whoever has read it keeps it until the next start
    UPDATE account SET muted_until = UNIX_TIMESTAMP(NOW() + INTERVAL 7 DAY) * 1000 WHERE id = 123;      -- cannot write for a week

**Regions where the game is not offered**: `ASTRA_BLOCKED_REGIONS=AA,BB` and `ASTRA_REGION_HEADER=` with the name of the header in which the proxy in front writes the region. The proxy must
overwrite what the device sends in it. Without both, the game is open to all.

**A letter to the players**, with or without a gift, is a row too. It is in the inbox half a minute later:

    INSERT INTO letter (reader, words, gift, newcomers, from_at, until_at) VALUES (
      'all',                                                             -- or 'town:123' for one player, or 'alliance:45'
      '{"en": ["We were away", "Astra could not be reached last night. Here is something for the wait."],
        "de": ["Wir waren weg", "Astra war letzte Nacht nicht erreichbar. Hier ist etwas für das Warten."]}',
      '{"loot": {"crowns": 20}, "items": {"s-any-60": 2}}',              -- or NULL
      FALSE,                                                             -- TRUE: also for towns that begin later
      UNIX_TIMESTAMP() * 1000, UNIX_TIMESTAMP(NOW() + INTERVAL 14 DAY) * 1000);

`words` must hold English; whoever plays in a language that is missing reads that. A gift is written like the rewards in `content/systems.py`: `loot` for resources and
Crowns, `goods` for so many trade goods, `items` for things in the inventory, `share` for food and gold in percent of what fits the age. A letter with a mistake in it is left out and
noted in the server's log, so look at it once in a town of your own (`'town:…'`) before you send it to all.

**A player who has lost the only device** gets the town back when the phone's own backup is put on the new phone. They should then press "Unlink the others" there (Settings, Link Device, Old
Device), or the lost phone keeps the town as well. Without a backup there is no way back alone. You can give their town a code by hand, and they enter it under Settings, Link Device, New
Device. Ten letters or digits without I, O, 0 and 1, and a new one for every player:

    INSERT INTO link_code (account_id, code_hash, until_at) VALUES (123, UNHEX(SHA2('K7WQ3MXD9B', 256)), UNIX_TIMESTAMP(NOW() + INTERVAL 1 DAY) * 1000)
      AS new ON DUPLICATE KEY UPDATE code_hash = new.code_hash, until_at = new.until_at;
    UPDATE account_key SET created_at = 0 WHERE account_id = 123;         -- once they are back: now they can shut out the lost device themselves

Whoever has the code has the town. So ask for things only the owner can know before you send it.

## New events and ages

Events, goals, rewards, seasons and further ages are data. They reach the players' devices without a new app:

1. Edit the files in `content/`.
2. Run `python3 content/build_content.py`. It checks everything and writes `content/astra-content.json` with a version of its own.
3. Translate the new names: `python3 content/languages.py` says which ones are missing in which language, and explains how to file them. Until then they appear in English. Run
   `build_content.py` again.
4. Look ahead: `python3 content/preview.py` lists the events, seasons and visits of Marco Polo of the next 60 days. Its first lines say how to ask for other
   days, or for a server on which events are running.
5. Restart the server: `docker compose restart server`, or start the jar with `ASTRA_CONTENT` set to that file. The names in other languages are read from the
   `words-*.json` beside it.

Every app fetches the new data by itself, also in the middle of a session. The server does not start with data that would take something from the towns, and
says what is missing.

**Taking it back:** start the server with the former file. Prices, times, goals and rewards are then as they were, and every app fetches that file again. Buildings,
troops, levels or ages that towns may already have cannot be taken back.

Two examples:

**An event for one weekend.** Add an entry to the list in `events()` in `content/systems.py`. `lane` 2 lets it run beside the others:

    event("newyear", "New Year's Raid", "Three days, and every star counts.", 2, 3, [
        ("Stage 1", 0, goals("Stars won against other towns: {0}", "stars", (1, 2, 4, 6, 9), 300))], starts="2027-01-01", once=True)

Leave it in the file until its rewards can no longer be claimed, 36 hours after the end.

**A 19th age.** Its name in `AGES` and one more rank in `LAST` for the names of its troops, both in `content/build_content.py`, and one more value in every list of
`content/research.py`. Loot, technologies, barbarian towns and the quest for it follow by themselves. It looks like the 18th until a new version of the app
brings its pictures. An age cannot be taken back once the server has run with it.

Before new data go to real players, regenerate the golden files and run all tests; see below.

## Start the client

1. Open `client/` in Unity 6000.3.31f1.
2. On first load `Astra > Set up project` runs by itself: it sets the player settings and creates the start scene.
   If it asks for a restart of the editor, do that once.
3. Press Play. The game starts in any scene.

The server address is in `client/Assets/Astra/Resources/astra-server.txt`. A development build also takes
`-astra-server http://...`. To play on a phone, set `ASTRA_BIND=0.0.0.0` in `.env`, and put your computer's address in
that file. Plain http works in the editor and in development builds only; a release needs https.

Builds: menu `Astra > Build`, or
`Unity -batchmode -quit -projectPath client -buildTarget Android -executeMethod Astra.EditorTools.AstraBuild.Android`.
`AstraBuild.AndroidEmulator` makes the same app for the Android emulator of a PC, and `AstraBuild.AndroidTest` one for testers that runs on both, with one OBB file. All three are development builds.

### On a phone

A build for Android is two files, and both belong on the phone:

| File in `client/Builds/Android` | Holds | About |
|---|---|---|
| `Astra.apk` | the program | 30 MB |
| `main.1.com.Astra.Astra.obb` | all pictures, sounds and texts. The 1 is the Bundle Version Code, then comes the app's id | 195 MB |

With the phone on USB and USB debugging switched on, `tools/install-phone.sh` installs both. By hand:

    adb install -r client/Builds/Android/Astra.apk
    adb shell mkdir -p /sdcard/Android/obb/com.Astra.Astra
    adb push client/Builds/Android/main.1.com.Astra.Astra.obb /sdcard/Android/obb/com.Astra.Astra/

The two have to come from the same build. If the OBB file is missing or from another build, the game says so and names the file. The server never sends pictures or sounds: whoever changes one
builds and installs both files again.

## Release for Android

1. Put the https address of your server into `client/Assets/Astra/Resources/astra-server.txt`.
2. Before the very first upload, decide on the app's id: Player Settings, Android, Package Name. If you leave it alone, Unity makes
   `com.Astra.Astra` of the company's and the product's name. A store never lets you change it later.
3. Raise the Bundle Version Code in the same place before every upload. A store takes each number only once.
4. Make a key, once, and keep it outside of the project. Without it nobody can update the app any more:
   `keytool -genkeypair -keystore astra.keystore -alias astra -keyalg RSA -keysize 4096 -validity 10000`
5. Set `ASTRA_KEYSTORE` (the file), `ASTRA_KEY` (the alias), `ASTRA_KEYSTORE_PASSWORD` and `ASTRA_KEY_PASSWORD`, and run one of these like the builds above:

| | Result in `client/Builds/AndroidRelease` | For |
|---|---|---|
| `AstraBuild.AndroidRelease` | `Astra.apk` and its OBB file | stores and installers that take an APK with an OBB file |
| `AstraBuild.AndroidBundle` | `Astra.aab` | Google Play |

**Google Play takes no OBB files from new apps.** Since August 2021 it wants a bundle, and [bundles do not support OBB files](https://developer.android.com/google/play/expansion-files). In ours the
pictures and sounds are a part of their own that the store installs together with the app, so here too nothing comes later or from our server. Whoever hands out the APK in another way has to see to it that the
OBB file gets to its place: since Android 11 most file managers cannot write there, so players cannot be asked to copy it by hand.

Both are without the phone trial and the tour. The app's icon is drawn by `tools/art/icon.py`.

This was tried on 2026-12-26 with a key made only for that: the bundle is signed, passes Google's `bundletool validate`, holds no development tools, and its libraries fit phones with 16 KB
memory pages. The same release, compiled for the emulator, played there over https. It keeps the town of an earlier version, computes a battle like the server, ignores start options, and does
not connect to a server whose certificate the phone does not trust. The release with its OBB file was installed there afresh and started a town over https without asking for anything. It has not been
uploaded to any store, and nobody has installed it on a real phone yet.

At that time the app had 23 MB, its OBB file 152 MB and the bundle 176 MB, most of it pictures. Since 2026-12-27 the pictures lie in bundles, and since 2026-12-29 buildings and windows have
pictures twice as fine: the OBB file has 195 MB now. The release has not been built again since. Google's pages name 200 MB as the most for an app like this in one place and 500 MB in another, so look at
[their page on app sizes](https://support.google.com/googleplay/android-developer/answer/9859372) before you add many pictures.

What else has to be settled before a public release is in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md), under "Originality".

## Watch the game play itself

A development build plays a script of touches and takes pictures. The steps are described in `client/Assets/Astra/Game/Tour.cs`:

    Astra.x86_64 -astra-server http://127.0.0.1:8090 -astra-tour steps.txt -astra-shots folder

What moves is best seen as a film: `pace 0.1` lets a tenth of a second pass from one picture to the next, however slow the computer draws, and `film name 20` keeps twenty of them.
Set the pace before the tap whose effect you want to see. `meet talk 4` waits until two citizens talk and looks at them. `store` writes into the log
which bundles of pictures are open and how much memory these take.

Four steps find their own way (`Crawl.cs`, `Wild.cs`), and tell in the log what went wrong:

| Step | Does | Look in the log for |
|---|---|---|
| `goals` | follows "Show me" of every open quest and daily goal | `NOWHERE`: it leads to no place |
| `guide 520` | plays the guide of a new town to its end, in at most so many seconds. It takes about 10 minutes | `GUIDE STUCK`, `GUIDE is done` |
| `crawl 170 7` | presses whatever it has pressed least, for so many seconds; the second number decides about chance | `CRAWL ERROR`, `STUCK`, `NOTHING`, `COVERED`, and `SAID !` for what was refused |
| `wild 100 7` | does what nobody should do: presses anything several times at once and with two fingers, goes back in the middle, drags, writes odd words, throws troops anywhere. Now and then it stops and checks that the app came to rest. `wild 100 7 rooms` keeps opening what lies deeper: the rooms of houses, the tabs of the alliance, old battles, new buildings | `Exception`, `WILD STUCK`, `WILD LEFT`, `WILD BELOW`, and `WILD SAID !` for what was refused |
| `nation rome` | shows the town as that nation would have it, only on this device and until the server answers again; `troop` opens its own unit, `nations` the window for choosing | |
| `parade 300 -300 special` | puts the unique units of all nations on every level beside the map, or `soldier`, `folk`, `market` and so on; `replay file.json` plays a recorded battle; `photo name` keeps a picture | `CRAWL PHOTO` |

They spend what the town has, so let them play in a town that nobody needs.
`-astra-weak` shows on a computer what a weak phone shows: fewer effects and voices, 30 pictures a second.
`-astra-language de` starts in another language. With every picture the log tells which texts did not fit ("FITS"), so take the same walk in every language after changing a window.

## Measure a phone

The development build contains a trial of speed, memory, heat and equal battle results: see `docs/PHONE_TRIAL.md`.

## Test

    tools/test-all.sh

It needs JDK 21, Maven, .NET SDK 8, Python 3 and Docker, and takes two to three minutes. Parts of it:

| Command | Checks |
|---|---|
| `cd server && mvn package` | rules, battle, nonsense requests, the server against a real MySQL, and finding opponents among 20,000 towns |
| `dotnet test tools/dotnet/Astra.Core.Tests` | C# against the golden files, the client on a bad network and with damaged files, missing pictures, sounds and texts |
| `python3 content/languages.py` | every language is complete, and every text has the same gaps for numbers and names as the English one |
| `tools/e2e.sh` | the real client core plays the first minutes against the real server and MySQL |
| `tools/check-unity.sh` | compiles the Unity code against Unity's assemblies, without the editor. Skipped if they are not there; see the script |
| `dotnet run --project tools/dotnet/Astra.ArtPreview -- art.png` | draws every generated model on one sheet |

## Change something

- **A number or a name** (cost, damage, time, a building's name): edit the files in `content/`, run `python3 content/build_content.py`, then regenerate the
  golden files. The id of a mercenary is made from its English name: a new name also needs a new key in `tools/art/looks.py`, and once a version with
  the old name is out, saved towns need the change in `OldNames`.
- **Prices, times, citizens, income, stores, how many of each building**: `content/research.py`. It reads `content/tables.json` and `content/figures.json`, which `tools/research_tables.py` and
  `tools/research_figures.py` make from the research: never write a number of your own over one of theirs. `python3 content/build_content.py --pace`
  prints how long every age takes and how prices compare with stores and loot.
- **The campaign**: `content/campaign.py`.
- **A nation**: `nation(...)` in `content/build_content.py`, its look in `NATIONS` in `tools/art/looks.py`. Then compare it with the others:
  `cd server && mvn -q -pl core test -Dtest=BattleTest#noNationRunsAway -Dbalance=true`.
- **Growth**: `content/library.py` and `content/university.py` for technologies and skills, the part `growth` in `content/build_content.py` for wonders and generals. Then see whether
  attack and defense still match: `cd server && mvn -q -pl core test -Dtest=BattleTest#growthOnBothSidesKeepsTheBalance -Dbalance=true`. What a level can give at all is listed in
  `content/effects.py`; `EffectsTest` fails for a kind that changes nothing.
- **The Manufactory** (Materials, Components, Munitions): `content/manufactory.py`. `python3 content/build_content.py --manufactory` prints what everything costs in time. Then the same comparison with
  `BattleTest#munitionsOnBothSidesKeepTheBalance`.
- **The quests of an age**: `TABLE` and `TEXT` in `content/agequests.py`. Put a new one at the end of its age, never in between: its number in the list is its name in the towns.
- **The Encyclopedia**: `content/encyclopedia.py`. Write no number into a text, let it come from the content as `{0}`. A window gets its question mark with `app.Encyclopedia.Explains("topic", "page")`.
- **The Council Chambers** (councilors, Committees, fusion, the collection): `content/council.py`. `python3 content/build_content.py --council` prints how much of each kind a
  full chamber can add up. Then the same comparison with `BattleTest#councilsOnBothSidesKeepTheBalance`. A new councilor also needs a portrait: `PORTRAITS` in `tools/art/looks.py`.
- **The Museum** (artifacts, their benefits, exhibits, what stars and levels ask for): `content/museum.py`. `python3 content/build_content.py --museum` prints what every benefit is worth and
  where it can come from. Then the same comparison with `BattleTest#museumsOnBothSidesKeepTheBalance`. A new artifact also needs a picture: an entry in `tools/art/artifacts.py`.
- **Laws, help, expeditions, coalitions, Marco Polo, daily goals, Strikes, the league boat, Glory, events, the season**: `content/systems.py`. The events of a
  lane follow each other in the order of the list.
- **A rule of the town**: change the Java class in `server/core/src/main/java/com/astra/rules`, then run `python3 tools/twin.py`. It writes the C# files that name
  it in their first line; never edit those by hand.
- **A rule of the battle**: the same with the classes in `com/astra/sim`. If a battle can now end differently, raise `SIM_VERSION` in `BattleRecord`. If battles saved before
  shall still be watched, keep the old rule for their version, as with `KEEPS_WAY`, and put some of the old golden battles aside; otherwise raise `OLDEST` too. Then regenerate the golden files
  and run all tests.
- **What lives and grows on the land, roads and their tolls**: `content/land.py`.
- **Regenerate the golden files**: `cd server && mvn -q -pl core test -Dgolden.write=true`
  (add `-Dbalance=true` for tables of how hard each age, mission, town and War Base is; that takes about three minutes).
  `golden/changes.json` belongs to the server: `mvn -q -pl app -am test -Dtest=ChangeTest -Dgolden.write=true -Dsurefire.failIfNoSpecifiedTests=false`.
- **A picture or a sound**: everything has a role, such as `building/house` or `bow`. `tools/art/looks.py` says which file of
  `ccc-assets` plays which role, for every level and nation. Edit it and run `tools/art/import_art.py` (two to three minutes; needs numpy, Pillow and ffmpeg). It reads the
  pack, `RESEARCH-1229-ASSETS.zip` and `RESEARCH-1229-HD.zip` next to `astra/` and writes the sheets and sounds to `client/Assets/Astra/Bundled` and the list of them to `Resources/art.json`. The next build puts them into
  [bundles](docs/ARCHITECTURE.md#from-the-rules-to-the-screen) by itself, but only from the menu Astra/Build or from the command line, not from Unity's own build window. A role without a painted picture falls back to a
  generated model in `Art/Catalogue.cs`.
- **A button, a frame or a background of the windows**: `PARTS` and `BACKS` in `tools/art/windows.py`. Run that file by itself; it takes a few seconds and leaves everything else alone.
- **Where a finger hits a building**: `import_art.py` notes in `art.json` (`edges`) in which cells of a coarse grid each picture shows something. `import_art.py --outlines` only does that, in half a minute.
- **How somebody fights** (weapon, what flies, what is heard): `FIGHTERS`, `GUARDS` and `WEAPONS` in `tools/art/looks.py`, then `tools/art/import_art.py --fights`. That takes a few seconds,
  for it leaves the pictures alone.
- **A text**: `client/Assets/Astra/Resources/texts-en.txt`, and the same key in the files of the other languages. Names and descriptions of game objects are in the
  content; if an English one changes, change it in front of the "=" in `content/words/*.txt` too.
- **Another language**: Italian, Portuguese, Russian, Turkish, Japanese, Korean and Chinese (`it pt ru tr ja ko zh`) are prepared.
  `python3 content/languages.py it todo.txt` writes everything there is to translate, `python3 content/languages.py it todo.txt done.txt` files the answers. The app offers the
  language as soon as `texts-it.txt` is there.
