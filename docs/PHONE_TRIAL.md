# The trial on real phones

The research asks for it before army sizes and pictures are final (chapter C12). It answers what no computer here can: is Astra
fast enough on a phone, does it stay so for an hour, and does a battle end on a phone exactly as on the server (V-1)?

## Phones

The research gives five profiles. The models are our choice: they fit the profiles, are common, and can be bought used.

| Tier | Profile in the research | Model | Class in Astra |
|---|---|---|---|
| L1, the weak phone | 2 GB, Adreno 506 or Mali-G52, Android 10 or 11 | Xiaomi Redmi 7, **2 GB** (Snapdragon 632, Adreno 506, updated to Android 10) | weak, 30 pictures a second |
| L2 | 3 GB, Adreno 610 or Mali-G57 | Xiaomi Redmi Note 8, **3 GB** (Snapdragon 665, Adreno 610) | weak, 30 |
| M, the middle phone | 4 to 6 GB, Adreno 618 to 642 | Samsung Galaxy A52 4G, 6 GB (Snapdragon 720G, Adreno 618) | normal, 60 |
| H | 8 GB or more, current flagship | whichever is at hand | normal, 60 |
| X, the other graphics vendor | Mali at L2 or M | Samsung Galaxy A13 4G, 4 GB (Exynos 850, Mali-G52) | normal, 60 |

With only two phones, take L1 and M. Memory differs between versions of the same model: check it before buying. Astra needs a
64-bit Android, and some cheap phones run a 32-bit one on a 64-bit chip: `adb shell getprop ro.product.cpu.abilist64` must not be empty.

A phone with up to 3 GB counts as weak (`Measures.IsWeak`). It aims at 30 pictures a second and shows fewer people walking about.
Battles are the same on every phone.

## How

1. Install the development build and its OBB file: `tools/install-phone.sh` ([README](../README.md#on-a-phone)). No server is needed.
2. Charge the phone, unplug it, turn the sound on, close other apps, fix the brightness.
3. On the first screen, or under More, choose **Phone trial**, then **Quick** (about 5 minutes) or **Full** (about 90).
   The app closes. Open it again: the trial begins by itself, because it also measures the start.
4. Do not touch the screen until the results appear. Press **Copy the results**, or take the file from
   `Android/data/com.Astra.Astra/files/trial-*.txt`.
5. Three quick runs and one full run per phone. Listen during a full run: gaps in the sound can only be judged by ear.

## What is judged

| | Measures | Limit |
|---|---|---|
| T1 | time per picture | at 60: 95 % within 16.7 ms, 99 % within 33.3. At 30: 33.3 and 50. One stall over 100 ms a minute. 1 ms is allowed for the display's jitter |
| T2 | main thread | 95 % within 70 % of the time for one picture. In brackets stands what a battle takes of it, as the middle value and the 95th percentile |
| T3 | crowd | T1 holds up to the largest army, 545 people, **on L1**: every hall full, whoever rides in a carrier among them, all growth that makes room, donated troops, coalitions, a Stronghold, a War Academy and a Mercenary Camp full of armies, two commanders and a general |
| T4 | memory, 30 rounds of town and battle | growth surely under 0.1 MB a round; after each battle within 5 % of round 1 |
| T5 | waiting | cold start 15 s, to and from battle 2 s, without the network |
| T6 | sound | the output keeps running. Gaps and delay: by ear |
| T7 | same result | every step of the 43 recorded battles equals the Java server |
| T8 | heat, 20 minutes of battle | at most 10 % fewer pictures, no heat warning from the system |

Not covered: how much memory a phone lets an app keep (T4: open another app for 30 seconds and see whether Astra survives), and the
delay between a hit and its sound (T6: film it).

## If something fails

- **T7** on any phone: stop. The result names the battle and the first step that differs. Nothing may be released before it is solved.
- **T3** on L1: lower the army size in `content/build_content.py` (capacity of the halls and of the Stronghold, and the lesson and the nation that add to it), or draw people more cheaply.
- **T1 or T2** elsewhere: the numbers name the scene. In a battle T2 also says what takes the time: *steps* is the battle itself (every 130 ms), *showing them* is the part of it that
  makes shots, flashes and new people, and *moving everybody* comes with every picture. If all three are small and T1 still fails, the phone cannot draw that much.
  Then look at the number of draw calls beside it. A town in the widest view needs about 270 (until 2026-12-30 the trial's town owned no land, so bushes stood all over it and made it 320 to 410), a battle with 10 to 150 people 130 to 300: a new one begins wherever two neighbours lie on different sheets of pictures. Fewer
  trees, fewer effects or both sides' people on common sheets make them fewer.
- **T4**: find what stays in memory with Unity's Memory Profiler.

## State

On a computer the trial runs through, up to the largest army, and T7 passes in Unity's own runtime. With battle version 9 it passed again in the emulator on 2026-12-29: 43 battles, 38,901 steps. **No phone has run it yet.**

The app as it is compiled for phones (IL2CPP) has run the quick trial in an emulator with Android 16 on the same computer (2026-12-26). T7 passes there too, and T5 and T6. T1 and T3 fail and say
nothing: the emulator draws without a graphics chip, more than 100 ms for each picture. The app's own work (T2) stays below 20 ms, up to the largest army. The emulator needs the machine language of
a PC (`AstraBuild.AndroidEmulator`).

**The version for phones (ARM64) has run too**, on the same day and still not on a phone: Google's emulator image of Android 14 translates ARM programs for a PC. T7 passes there, so the ARM code
computes all 41 battles like the server. It also signed in, founded a town and fought a battle on which the server agreed. Two things were different from what a store gets: the trial was compiled in, and in Unity's own library two waiting instructions (`sevl`, `wfe`) were
replaced by "do nothing", because that translator does not know them. Every 64-bit ARM processor does. Astra's own code contains neither and ran unchanged. A development build stops there at once
for the same reason, which says nothing about phones.

Also seen in the emulator with Android 16: updating the app keeps the town, and so does removing and installing it again when Android's backup is on; two fingers at once; the on-screen keyboard; a cut-out on
either side; reminders, also late ones; and a lost connection in the town, during a battle and at its end. A battle simply goes on without a network. Where an answer is needed the player is told
what is wrong, after about ten seconds. No step was lost in these trials.

The rules for lost connections (`ARCHITECTURE.md`, "When the connection is lost") were tried there on 2026-12-27, with a line that is dead and with one that is refused: 5 seconds, 17 seconds and more than
two minutes; "Try again" without and with a network; steps the server refuses afterwards; the app closed with unsent steps; another device taking over; two minutes in the background; and a battle whose end
reaches the server in time, and too late. Not tried: a real mobile network, and a phone that changes between Wi-Fi and mobile data.

The game was played there from end to end on the same day: the guide of a new town; eleven towns between the second and the eighteenth age, by tapping at random through the windows and by following the goals;
raids, missions, Strikes, an attack in a World War and a friendly challenge; and a town whose connection kept breaking. The app never crashed or hung, and the server agreed with the phone on all 12 battles
that were reported. A raid during which the app was closed was settled by the server alone. The small errors found this way are corrected. The tour steps for this are `goals`, `crawl` and `fight` (`Game/Crawl.cs`,
development builds only).

That computer has no graphics chip, so its picture speeds mean nothing. Without any drawing (`-batchmode -nographics`) it still shows how much work the app itself has. (The largest army had 726 people then; with the numbers of the research it has 561.) With 726 people on one core
of a busy Ryzen 3700X, in milliseconds, middle value / 95th percentile:

| | Before | After the work on speed (2026-12-26) | With projectiles, fire, smoke and all sounds |
|---|---|---|---|
| a step of the battle, with showing it | 4.3 / 7.1 | 1.5 / 3.1 | 2.1 / 4.4 |
| of which showing it | 2.2 / 4.4 | 0.5 / 0.8 | 1.1 / 2.9 |
| moving everybody, in every picture | 2.8 / 4.9 | 0.9 / 1.6 | 0.8 / 1.9 |
| the whole main thread | 9.6 (95th) | 4.7 (95th) | 5.5 (95th) |

The last column is the middle of seven runs, which differ by up to 0.8 ms in the last line because other programs were busy too. Started as a weak phone (`-astra-weak`: fewer effects, 30 pictures
a second) the main thread needs 5.3 ms with 350 people and 6.2 ms with 726 (two runs), more than above because every picture has more of the battle to show. A quiet town needs 0.9 ms on average.

L1 is four to five times slower on one core, by our estimate, and may use 23 ms for each picture (T2). So 350 people (21 to 27 ms) are about the limit there, and the largest army is beyond it: some
pictures would then come late, and the battle itself stays the same. That was measured with the runtime of the desktop version (Mono); the phone version is compiled
(IL2CPP), which is usually faster. What drawing costs on top, only the phone can tell.
