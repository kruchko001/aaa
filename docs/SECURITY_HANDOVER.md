# Handover: server protection and fair play

For the security engineer who joins before the interfaces are final. You need no knowledge of the project.

The research behind Astra left this subject out on purpose and asks for a specialist (chapter C20). What exists was built by
general good practice. **Nobody qualified has reviewed it.** Nothing here should go public before you have.

## The system

A Unity app talks JSON over HTTP, and over a WebSocket beside it, to a Java service (Spring Boot), which owns a MySQL database. The service can run several times behind an nginx entrance (`server/entrance.conf`, `docker-compose.many.yml`). No other service, no payments, and
accounts are anonymous guests with generated names. There are two free texts: the name of an alliance (up to 24 characters), which everybody can see, and since 2026-12-27 the
**chat inside an alliance** (up to 160 characters). Players may write personal data into it. It can be deleted, reported and hidden, and a writer can be muted, but **nobody moderates
either unless somebody is named for it**, and there is no filter for words. Messages are deleted after 30 days, complaints after 90. Crowns are a currency of the game that is only won; nothing can be bought for money.

| Where | What |
|---|---|
| `server/app/.../Web.java` | all routes, and the gate that checks session, protocol and content version |
| `server/app/.../Lines.java`, `Bell.java` | the WebSocket `/v1/line`: actions, looks and orders over it pass the same gate as over HTTP, and the server says when to look |
| `server/app/.../Accounts.java` | guest accounts, sign-in, sessions |
| `server/app/.../Links.java` | Link Device: codes, and the keys of further devices |
| `server/app/.../Towns.java` | town actions: numbered, repeatable, applied by the server's own rules |
| `server/app/.../Slim.java`, `Change.java` | towns are sent only as far as they have changed. The memory for it belongs to the signed-in account: nobody gets a change of somebody else's town |
| `server/app/.../Battles.java` | offer, start, orders, finish, replay |
| `server/app/.../Watch.java`, `Limits.java` | what the server notices about devices, and how many requests an account may make |
| `server/app/.../Alliances.java` | members, ranks, donated troops, chat with complaints |
| `server/app/.../Doors.java` | maintenance, and regions where the game is not offered. The region comes from a header that the proxy in front **must overwrite** |
| `server/app/.../Parliament.java` | alliance laws and help with waiting times |
| `server/app/.../Wars.java` | search, planning, War Bases, attacks, tally, war loot |
| `server/app/.../Live.java`, `Seasons.java`, `Prizes.java` | events, the season, and handing out their rewards |
| `server/app/.../Tournament.java` | the Tournament of Glory: what World Wars bring and what time takes away |
| `server/app/.../Neighbours.java` | visits to other towns, Friendly Challenges, battles shown to the alliance |
| `server/app/.../Letters.java`, `Recruits.java` | letters with gifts, and Recruit Codes with their rewards |
| `server/app/.../Units.java`, `Abroad.java`, `Inside.java`, `Moves.java`, `Crowd.java` | several units, each with a database: what they ask each other, and how a town moves |
| `server/app/.../GameData.java` | the game data with its names in every language, and the check that they take nothing from the towns |
| `server/core` | rules and battle, without I/O |

## Who decides what

| Value | Decided by |
|---|---|
| prices, building, training, study, rewards | server. The app shows a prediction, which the server confirms or takes back |
| time | server. The device's clock is never used |
| who may be attacked, and what an attack can bring and cost in Medals | server. Settled with the offer; one attacker at a time |
| Glory, Alliance Medals, places in every ranking | server |
| battle result, loot, Medals, Peace Treaty | server. It computes the battle from the player's orders and a frozen record |
| orders in a battle | **player**. Checked: place, stock, order, and that no order lies ahead of the battle's clock |
| chance in a battle | seed from the server, frozen in the record. The device receives it when the battle has begun |
| chance in councilors, artifacts, destinations and chests | server, from one secret number per town (`luck`). It is taken out of every answer; `chanceNeverLeavesTheServer` tests it |
| daily goals, Strikes, the league boat | server, by its own clock and from battles it has computed itself |
| the opponent of a Strike | server, by lot among the towns of the same age. The attacked town is copied and does not change |
| what can be stolen, how long there is peace afterwards, a defender's award | server (`Raids`) |
| what comes on the land of a town | both, from a number that the device knows. A changed app can see beforehand where the next animal will stand; it cannot make one come |
| gifts in letters, rewards for recruited friends | server. A letter is a row that somebody has written with SQL |
| the multiplier of a contribution to a law | server, drawn anew each time |
| who defends a War Base, and how strong | server. Frozen when War Day begins |
| how long work takes after help | server. A request knows when the work ends that it was made for, so it can never shorten something else |
| points, places and rewards of events and seasons | server, counted from battles it has computed itself |

The app sends a hash of its own result. It decides nothing. A difference is stored as `battle.client_agreed = 0` and noted in `watch`; many of them mean a bug
or a changed client.

## What exists

- Account secret: 256 random bits. Session token: 128, because it goes along with every request and ends with the next sign-in. Both are stored only as SHA-256.
- Whose a session is is asked of the database with every request. For `POST /v1/actions` and the orders of a battle the server remembers it, and the question that reads the town or the battle proves it: a
  session that has ended, or a closed town, is refused with the same request.
- Requests may come packed (`Wire`). The server unpacks 512 KB at most and refuses the rest.
- The protocol and the game data version are checked at the sign-in, written into the session, and compared from there at every request.
- One session per account. A new sign-in ends the old one.
- **Link Device** gives a town to a second device. The first one shows a code of ten letters and digits (50 random bits), which holds for ten minutes, works once and is void as soon as a new one is
  made. The new device sees the name, nation, age, Crowns and Medals of the town, and gets a secret of its own when the player agrees. Only the hashes of codes and secrets are stored. Up to
  five devices can be linked beside the first. Any device can shut out all the others, but a linked one only after three days: whoever was talked out of a code has that long to
  notice it, and does so at once if both play. A wrong code is noted in `watch` as `refused`. `LinkTest` shows all of it.
- Whoever shuts out the others gets **a new secret**, so that copies of the old one open nothing either: the backup of a phone takes the secret along to other phones. The device thinks
  of the new one itself and writes it down before it asks, so a lost answer locks nobody out (`GameClient.Unlink`).
- Every action carries an id; a repeat gets the first answer and changes nothing.
- A step may say how long before the newest one it was done (`ago`). The server believes 3 minutes at most, and nothing before the last time the town was written. A changed app can gain nothing by it that it
  would not have had by sending each step at once (`StepTest.noStepIsOlderThanItCanBe`).
- All SQL is parameterised. Sizes of batches and orders are limited.
- An account can make 5 requests a second, and up to 60 at once after a rest (`ASTRA_LIMIT_PER_SECOND`, `ASTRA_LIMIT_BURST`). Beyond that the answer is 429.
- An offer shows what scouts see. Hidden traps, guards and the seed follow when the battle has begun and can no longer be declined.
- What our own app would not do is written down in the table `watch`; the view `suspect` adds it up. What the kinds and weights mean is in
  [ARCHITECTURE.md](ARCHITECTURE.md#what-the-server-notices-watch). Nothing follows from it by itself.
- A town can be closed for a time with one line of SQL, see the [README](../README.md#look-after-the-game). From then on every request from it is refused.
- `NonsenseTest` sends 90,000 actions with random content to the rules of the town: each gets an answer, and a refused one changes nothing.
- `StrangeTest` fights battles that nobody would plan: every kind of troop, building, wonder, bonus and order thrown together by chance. Each has to end, with the same result however the buildings are sorted, and six of
  them are in `golden/battles.json`, so that the phone plays them too. More of them: `-Dstrange.count=2000 -Dstrange.from=5000`.
- The service listens on 127.0.0.1 unless told otherwise. Release builds of the app refuse plain HTTP. They also ignore every start option: another app could otherwise start Astra
  with another server's address and learn the secret.
- On Android the app asks for the network and for notifications. Unity adds one more to a version with an OBB file, `READ_EXTERNAL_STORAGE` (since Android 13 it means nothing for an app like this), and Google's
  library adds two to the bundle for Google Play, for work that goes on in the background (`FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`). Its receiver for reminders is not open to other apps. Neither the secret nor the session token stands in
  the phone's log (searched for in a development build).

## Known gaps

1. **No limits by address.** Creating accounts and signing in are unlimited, because there is no account yet that could be counted. Each server counts for
   itself, in memory. Put a limit by address in front of the service; `server/entrance.conf` is the place for it and has none yet. With several servers
   the limit for an account holds on each of them. The entrance sends an account to the same one as long as it runs.
2. **No TLS in the service**, nor in `server/entrance.conf` as it is. Something in front has to end TLS.
3. **Once a battle has begun, the device knows everything in it**, because it computes the battle too: hidden traps, guards and the seed. A changed client can show them.
   The record of a replay holds the traps too. In a World War a base is attacked more than once, so a changed client can read them after the first attack.
4. **It can also try out orders on a copy** and send the best ones. It can no longer do so before it has decided to attack. The clock of the battle limits it: orders cannot
   lie ahead of it. Orders that were held back and then sent all at once are noted in `watch` as `held`. A phone that loses its connection does the same, so this alone
   proves nothing.
5. **Bots and second accounts are hardly noticed.** A day with 20 active hours is noted, and that is all. No rule keeps one person from attacking their own second account
   to move loot, Triumph or event points, or from filling an alliance or both sides of a war with their own accounts. Donated troops, help and contributions to
   laws make such accounts more useful, and so does **Recruit a Friend**: somebody can enter their own code in a second account. The rewards are small, come with the ages
   that account reaches, and end at ten friends at a time.
6. **Sessions do not expire** until the next sign-in.
7. **The secret lies in the app's private folder**, not in the system's key store. On Android that is `files/astra/account.json`, which other apps cannot read; somebody with root can.
8. **Recovery needs a second device or the phone's own backup.** Android's backup takes the secret along: in an emulator the same town was there again after the app had been removed and
   installed once more. That only helps players whose phone makes backups, and the last one may be some days old. The lost phone keeps the town too until the player presses "Unlink the
   others" on the new one; whoever does so first keeps it. Everybody else has to ask the people who run the game. They can make a code by hand
   ([README](../README.md#look-after-the-game)), and nothing in the system helps them to find out whether the right person is asking.
9. **No tools** for people who run the game, only SQL: to look at, close or delete an account. A player has no way to ask for deletion.
10. No monitoring and no alarms. Somebody has to look at `suspect`. Its weights are judged and were never compared with real players.
11. **A device can report anything.** `POST /v1/report` takes the text of an error, up to 400 characters are kept for 30 days. It has no weight in `suspect`. Show
    it only as plain text: a player may have written it.
12. **Whoever can write the file behind `ASTRA_CONTENT` decides every price and reward.** The server checks that the file takes nothing from the towns, not that
    its numbers are sensible. Protect it like the server itself. The file is public by design: `/v1/content/...` hands it out without a session, and `/v1/words/...` the
    names in other languages.
13. **Every town can be looked at.** Account numbers are counted up, and with a session one can visit a town by its number: buildings, levels, Medals, without traps and guards.
    Somebody could read all towns one after the other; only the limit of requests slows that down.
14. **The OBB file is not signed.** It holds pictures, sounds, texts and the game data the app was built with. Before Android 11 another app with access to the shared storage may be able to change it, and
    the game compares a mark and holds every bundle against a checksum. That finds damage, not intent: the checksums lie in the same file. The game data in it are used only if the server names the same checksum at the sign-in. The server's address and the program are in the signed app; prices and results are decided by the server. What is left is false pictures or texts,
    and whatever a damaged file can do to Unity when it reads it.
15. **A gift to everybody is one SQL statement**, and it cannot be taken back once it was claimed. Decide who may write letters.
16. **Revenge tells whether somebody is there.** It is refused if the other player was there within the last three minutes, and the app says so. Whoever was attacked by a player can so find out when that one plays.

17. **Servers of different units trust each other** (`Units.java`, `Inside.java`, `Moves.java`; only with `ASTRA_UNITS`). Whoever has `ASTRA_INSIDE_KEY` and reaches a server can put any town into the game, with the
    hashes of its keys. The key and the packages go over plain HTTP: the servers need a private network, or TLS between them. The entrance refuses `/inside/` and removes the headers `Hops` and `Inside-Key`
    (`tools/units.py`). There is one key for all units, and changing it takes a restart of all.
18. **Notes about a player stay partly behind when a town moves**: `watch` goes along, complaints about the chat and the ledger stay in the old database.
19. **An open line outlives its session until the next message.** After another sign-in the old device can still notice that something has happened (one byte: town, board or war), but gets nothing: every message
    is proven like a request, and with the refusal the line is taken from the bell. A line takes the key only in the header, which no web page can set. Each message counts for the limit of the account; how many
    lines one address opens has to be limited in front, like everything else by address.

## Questions the research leaves to you

1. Which values must the server compute, and which is it enough to limit? Today it computes all of them.
2. Does every battle need the second computation? It takes 12 ms of processor time in the median, 44 ms at the 95th percentile and 64 ms at worst (the 41 recorded
   battles from all ages, one core of a Ryzen 3700X that was busy with other work as well). We suggest: yes, all.
3. How is an honest player told that an action was refused?
4. Account recovery, reporting, blocking and deletion: which way? Linking works with codes, as in the research. Is that enough, or does it take a sign-in service too? Are ten minutes,
   five devices and three days the right numbers?
5. Gaps 3 and 4: is it enough that traps, guards and seed come only when the battle has begun? Hiding them longer means that the device can no longer compute the
   battle by itself.
6. When may a town be closed, for how long, and who decides? The server only keeps it closed. Real money is not at stake, but years of play are.

## Start here

`README.md` starts the server in a minute. `ServerTest.java` shows every route in use, including forged results, repeated and
simultaneous requests, and abandoned battles.
