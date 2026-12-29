# Overflight
[![Minecraft](https://img.shields.io/badge/Minecraft-1.16.5%20%7C1.17.1%20%7C%201.18.2%20%7C%201.19.4%20%7C%201.20.1%20%7C%201.21.1%20%7C%201.21.11%20%7C%2026.1%20%7C%2026.2%20%7C%2026.3-62B47A?style=flat&logo=minecraft&logoColor=white)](https://www.minecraft.net/)
[![Fabric](https://img.shields.io/badge/Loader-Fabric-DBD0B4?style=flat)](https://fabricmc.net/)
[![Environment](https://img.shields.io/badge/Environment-Client--side-blue?style=flat)](#)
[![License](https://img.shields.io/github/license/LeonovAndreww/Overflight)](LICENSE)

Airliners at their real cruising altitudes, leaving condensation trails that
appear, spread or fail to form depending on what the air up there is actually
doing.

Client-side and purely cosmetic. Nothing is an entity, nothing can be flown,
collided with or shot down. Installing it on a server is optional and adds one
thing: an operator can put an aircraft over everybody at once.

## What it does

Look up on a cold clear day and the sky is crosshatched with trails that spread
into a haze. Look up the next day and it is empty, with the same traffic
overhead. Overflight reproduces that, rather than spawning decorative smoke on a
timer.

- **Trails form only when they physically can.** A trail needs the exhaust plume
  to reach water saturation as it mixes with ambient air, which in practice
  means colder than about −40 °C. Turboprops cruising at FL200 never leave one,
  no matter the weather.
- **Whether a trail lasts is a separate question.** It survives and spreads only
  where the air is supersaturated with respect to ice. Otherwise it sublimates
  within seconds, leaving the short stub behind the aircraft and nothing more.
- **Trails outlive their aircraft.** One left half an hour ago is still overhead
  long after the aircraft that drew it went over the horizon.
- **Aircraft fly where they really fly.** Cruise levels from FL180 for
  turboprops to FL600+ for high-altitude reconnaissance, eastbound on odd levels
  and westbound on even ones.
- **Rain is an overcast sky.** Everything above the cloud goes out of sight with
  the sun, and comes back with it. Only what flies below about FL65 stays.
- **The traffic mix is yours.** Eleven categories with independent weights, from
  narrowbody airliners to tankers, so the sky over a survival world and the sky
  over a Cold War roleplay server can differ.
- **Navigation lights at night.** Red and green wingtips, white strobes.

Detail that is easy to miss and does most of the work: the trail starts a few
wingspans behind the aircraft rather than at the nozzle, one ribbon per engine
merges into one within seconds, the vortex pair drags it down a couple of
hundred metres before it levels off, and a trail seen towards the sun is four
times brighter than the same trail in the opposite half of the sky.

An old trail is not a ruled line and not a flat ribbon either. Close to the
aircraft the line twists like a corkscrew as the wingtip vortices wind it up;
within a minute or two it knots into uneven beads. After that one edge stays a
fairly clean line while the other spreads into fibrous cloud, ice heavy enough
to fall hangs off it in streaks that lean back with the wind, and as it
dissolves it breaks into pieces, leaving short remnants hanging on their own.
The line is a ribbon; everything it turns into is drawn with soft sprites, each
tied to the moment its exhaust left the engine so that nothing crawls or boils.

Over a round planet the far end of a long trail drops away towards the horizon,
which is what gives trails their slight arc; the sky is drawn with that
curvature.

Nor is it uniform. The air is not
uniform, so neighbouring stretches spread at different rates and get pushed
sideways by different amounts, and both differences accumulate. A fresh trail is
straight and even; a quarter of an hour later the same trail wanders across
several kilometres and swells from 800 metres wide to 3 000 and back. Fine
structure fades as it goes, the way diffusion really does erase it.

## Everyone sees the same sky

The traffic is not stored anywhere. It is a function of the dimension and the
game clock, both of which every client already agrees on, so two players
standing together watch the same aircraft cross the same patch of sky — on a
vanilla server, with nothing installed on it, and without a single packet being
sent.

## Compatibility

Aircraft and trails are drawn on a fixed-radius shell around the camera rather
than in world coordinates — FL350 is 10 668 m, far above the Y=320 build limit.
Angular sizes stay correct, nothing ever reaches the far clip plane, and there
are no entities to tick.

The sky is drawn right after the sun and moon, so terrain, clouds and far terrain
from level-of-detail mods cover it as they cover the sun. Under a shader pack the
pack's own program for glowing eyes draws it, which is why most packs need nothing
written for this mod. That program only adds light, so for black smoke and
aircraft it first takes away the light of the sky behind them.

## Commands

Two roots, because they answer for different people.

`/overflight` is client-side and works anywhere, vanilla servers included. It
answers for you alone: what your client believes is up there, and aircraft only
you can see.

| | |
|---|---|
| `/overflight status` | what the last frame contained, and a guess at why if it was empty |
| `/overflight list` | every aircraft in range with bearing, elevation, level, humidity, and whether it is trailing |
| `/overflight probe [fl]` | temperature, pressure and humidity overhead, and what an airliner would leave there |
| `/overflight spawn <type> [fl] [smoking\|burning]` | put one aircraft over your head |
| `/overflight convoy <count> <type> [line\|vee\|echelon]` | put up a formation |
| `/overflight preset <name>` | switch preset and save |
| `/overflight density <value>` | change traffic density without editing the file |
| `/overflight shell <blocks>` | move the sky shell without a restart, to find what sits in front of what |
| `/overflight diagnostics` | show the commands below, for when the sky is empty and you cannot tell whether that is correct |
| `/overflight skyphase <on\|off>` | draw trails with the sky (on) or with the world's translucent geometry (off), to compare the two |
| `/overflight skyprogram <eyes\|sky\|textured>` | which shader pack program draws trails when drawn with the sky (Fabric 26.2 only) |
| `/overflight debug` | paint every quad solid magenta: missing geometry, or geometry too faint to see? |
| `/overflight rendertype <name>` | force a different render type (Fabric 26.2 only) |
| `/overflight depth <off\|test\|write>` | change how the sky treats the depth buffer (Fabric 26.2 only) |
| `/overflight reload` | re-read the config |
| `/overflight clear` | remove everything spawned by hand |

An empty sky is the one failure that looks exactly like correct behaviour, since
most aircraft really do leave nothing behind. `status` tells the cases apart: no
aircraft in range, aircraft but air too dry, trails above the rain clouds, or
trails that produced no geometry — which would be a bug, and says so.

`/airspace` appears when the mod is on the server too, and puts aircraft over
everybody. Gamemaster permission, the same bar as `/time` or `/weather`.

| | |
|---|---|
| `/airspace spawn <type> [fl] [heading] [smoking\|burning]` | one aircraft, for every player |
| `/airspace convoy <count> <type> [line\|vee\|echelon]` | a formation, for every player |
| `/airspace … run <command>` | after any `spawn`, or after a `convoy` with its formation named: run a command as the aircraft passes over |
| `/airspace clear` | remove hand-placed aircraft everywhere, and the commands waiting for them |

The request travels, not the aircraft: a type, a place and a heading, from which
each client builds the same flight with the same code. Positions are never sent
and nothing is streamed. Players without the mod are skipped, and the command
says so if that turns out to be everyone.

`run` is how an aircraft gets to mean something on the ground. The command runs
once, on the server, when the aircraft — the leader, in a formation — is over
the point it was called to, about fifty seconds after the order. `~ ~ ~` is that
point, so with `/execute positioned` the aircraft can be sent anywhere:

```
/airspace spawn military_transport 280 90 smoking run summon chest_minecart ~ ~40 ~
/execute positioned 1200 80 -300 run airspace spawn cargo run function mymap:airdrop
```

In rain an aircraft called up at cruise level passes unseen above the cloud,
though its command still runs. Send it in low, at level 60 say, for it to be seen.

A command that cannot run is refused when it is given, and no aircraft is sent.
It has the permissions of whoever gave it, and as with any command the point has
to be in loaded chunks when it runs. Waiting commands are not saved: a server
restart forgets them.

Before 1.13 there is no `/execute positioned`: the point is where the player, or
the command block, stands when giving the order. There a command cannot be
checked beyond its name and your permission to use it, and one that acts on a
player has to name them (`give @p`, not `gamemode 1`).

The server remembers the requests it sent (the last 256, each until its aircraft
have landed and their trails have had six hours to fade) and replays them to a
player who joins later. Each request carries the game tick it was issued at, so
the late joiner builds the same flights, in the same places, as everyone who saw
it live. `/airspace clear` and a server restart forget them.

## Configuration

`config/overflight.json`, written on first launch. With Mod Menu and Cloth
Config installed the same settings are on a screen, in three tabs; both are
optional and their absence only means the screen is not offered.

Two independent settings. `preset` decides how the sky looks and how fast it
ages; `traffic.preset` decides who is flying. They are separate questions, so
`fancy` traffic-free skies and `realistic` cold-war skies both make sense.

| `preset` | |
|---|---|
| `realistic` | Physics as measured. Default. |
| `fancy` | The same physics at a pace you can sit and watch. |
| `chemtrail` | Persistent trails forced on, deliberate crosshatching. The look rather than the physics, and the one that also forces traffic, since a crosshatched sky needs aircraft to crosshatch it. |
| `custom` | Leave the trail and graphics settings exactly as written. |

| `traffic.preset` | |
|---|---|
| `modern` | Today's mix at roughly the world average density. Default. |
| `busy` | Traffic density of European airspace. |
| `quiet` | Remote ocean traffic levels. |
| `coldwar` | Military-heavy mix on low-bypass engines. |
| `abandoned` | Nothing flying at all, for post-apocalyptic worlds. |
| `custom` | Leave the density and mix exactly as written. |

A Minecraft day is twenty minutes, so this sky runs seventy-two times faster
than the real one. That is the whole difference between the two main presets: a
persistent contrail really does last about forty minutes, which here is two
Minecraft days.

**`realistic`** — the sky as measured. Trails last forty minutes, so they build
up over a session and change slowly; about one flight in five leaves one.
Aircraft are drawn at their true angular size, which past sixty kilometres is
under half a pixel, so what you see is the trail and not the aircraft. Damp air
comes in patches wider than your view, so the sky is often all trails or none,
for days at a time.

**`fancy`** — the same physics with the sky made generous. Damp air is three
times as common and comes in patches far smaller than your view, so there is
nearly always somewhere in sight for trails to last, and a single glance holds
trails of several ages instead of an all-or-nothing sky. Aircraft
are drawn larger than life and their lights carry further, so there is something
to follow across the sky as well as something to look at. Not what an instrument
would record.

| | `realistic` | `fancy` |
|---|---|---|
| Persistent trail lasts, at most | 40 min | 40 min |
| Air damp enough to keep one | 22% | 60% |
| Damp patches across | 180 km | 30 km |
| Sky trails may cover, at most | 4% | 6% |
| Aircraft drawn at | true size | 2.6x life at 300 km |
| Navigation lights carry to | 14 km | 60 km |

How long a trail lasts follows how far the air is over ice saturation: air only
just over the line keeps one a minute or two, and only air well over it keeps
one the full span. That gives a sky with trails of every age at once. Anything
between the two presets is a matter of editing `trails.persistenceMultiplier`,
where 1.0 is forty minutes.

When trails would cover more of the sky than `trails.maxSkyCover` allows, the
oldest fade first, so a busy damp sky keeps its young and middle-aged trails
instead of being paved with old ones.

A preset overwrites the sections it covers every time the config loads, so set
`preset` to `custom` before hand-editing anything you want to keep.

Worth knowing about:

- `traffic.mix` — weights per category. Anything omitted keeps its default; zero
  removes a category from the sky.
- Trail persistence scales the survival time, up to 6×. Ambient density
  is capped at 700 departures per hour per million square kilometres and
  collection never scans more than four hours of trail history. Very long,
  dense windows share a fixed generation budget; ordinary presets including
  Busy are unchanged at their normal trail lifetime.
- `trails.spreadVariation` — how unevenly a trail spreads along its length. 0
  gives a ribbon of constant width.
- `trails.shearVariationMs` — how much an ageing trail meanders. 0 keeps it
  straight.
- `trails.nightVisibility` — how visible trails stay after dark, scaled by the
  phase of the moon. 0 hides them at night. Under a shader pack, whose night sky is
  lighter, this and `trails.nightAlphaCap` (how opaque they may be then) count twice.
- `graphics.detailedTrails` — draw ageing trails with sprites: spreading cloud,
  fall streaks, breaking up. Off draws every trail as a plain ribbon, which is
  cheaper and much less convincing.
- `graphics.drawInSky` — draw trails with the sky, right after the sun and moon,
  so that terrain, far terrain from level-of-detail mods, clouds and a shader
  pack's clouds and atmosphere all cover them as they cover the sun. With Iris,
  the pack's program for glowing eyes draws them. Off draws them with the world's
  translucent geometry, as before 0.3.0, where a pack's clouds cannot cover them.
  Two packs leave no choice: under Solas and Bliss trails are always drawn that way,
  since what is drawn in their sky is lost, and under Photon always with the sky.
- `graphics.shellRadius` — how far out the sky is drawn. Angular sizes are right
  whatever it is, but it is the depth the rest of the pipeline sees, so it
  decides what the sky ends up in front of and behind. Raise it if trails appear
  in front of far terrain drawn by Voxy or Distant Horizons. It goes no
  further than three render distances, one and a half under a shader pack, so that
  the game does not cut it off.
- `graphics.keepInsideVanillaFog` — without a shader pack the shell is pulled in
  to stay inside Minecraft's fog, which otherwise paints trails its own grey.
  Turn it off if you run a level-of-detail mod without shaders and would rather
  far terrain hid the sky properly.
- `graphics.trailDetail` — samples along one trail, 8 to 1024. The one setting
  that really costs frames.
- `trails.crowInstability` — the bulging and breaking of an ageing trail. Cheap,
  but the first thing to turn off if you are counting.

### What each preset costs

Geometry built per frame, measured over 970 samples on one thread with trails
drawn as plain ribbons, and with the thinner traffic the presets had before
0.3.0; today's put several times as many aircraft up, up to the limit of 64. The time is the mod's own share of a frame, before the
GPU draws any of it. Detailed trails add sprites for each old trail on screen:
about 0.07 ms per trail, a few hundred to a couple of thousand quads each.

| Preset | Aircraft | Trails | Quads | ms/frame |
|---|---|---|---|---|
| `realistic` | 10.5 | 8.8 | 1 280 | 0.39 |
| `busy` | 26.3 | 22.2 | 3 740 | 0.75 |
| `chemtrail` | 49.7 | 43.0 | 14 400 | 2.34 |
| `coldwar` | 8.6 | 4.9 | 690 | 0.15 |
| `quiet` | 1.5 | 1.4 | 160 | 0.04 |

Everything but `chemtrail` is free. `chemtrail` is the one that can be felt: it
is deliberately a sky nobody would call subtle, and 14 000 translucent quads
have to be sorted and blended. If it costs you frames, lower `graphics.trailDetail`
before anything else.

## API

Other mods can read the sky and put aircraft in it. The mod itself only ever
draws — it spawns no entities and drops no loot, so what an aircraft overhead
means is left to whoever asks for one.

```java
import dev.overflight.api.Overflight;
import dev.overflight.core.traffic.Flight;

// What is up there, and where it will be in two minutes
for (Flight flight : Overflight.flightsNear(playerX, playerZ, 60_000)) {
    double x = flight.xAt(nowSeconds + 120);
    double z = flight.zAt(nowSeconds + 120);
}

// Something is wrong with this one
Overflight.spawn("military_transport", playerX, playerZ, 280, 90.0,
        Flight.Condition.BURNING);

// Would a trail even form up there right now?
boolean persists = Overflight.airAt(playerX, playerZ, 350).contrailPersists();
```

A `Flight` is a function of time rather than a snapshot: ask it for a position at
any moment, past or future, and it will answer.

`Overflight.API_VERSION` (currently 1) is raised only when something that already
exists changes meaning or disappears; additions do not move it. A mod that depends on
the API can compare it and fail loudly instead of subtly. Every method returns an empty
result (or `null`) rather than throwing before the client has finished starting. The API
class ships in the Fabric 1.18.2–26.2, Forge 1.20.1, NeoForge 1.21.1 and Forge 1.7.10 jars.

## Building

| Minecraft | Loader | Gradle project |
| --- | --- | --- |
| 26.3 | Fabric | `backends:fabric-26.3` |
| 26.2 | Fabric | `backends:fabric-26.2` |
| 26.1.x | Fabric | `backends:fabric-26.1` |
| 1.21.11 | Fabric | `backends:fabric-1.21.11` |
| 1.21.1 | Fabric | `backends:fabric-1.21.1` |
| 1.20.1 | Fabric | `backends:fabric-1.20.1` |
| 1.19.4 | Fabric | `backends:fabric-1.19.4` |
| 1.18.2 | Fabric | `backends:fabric-1.18.2` |
| 1.16.5 | Fabric | `backends:fabric-1.16.5` (Java 8+; fixed-function drawing; sky hook and thin trails checked in game) |
| 1.16.5 | Forge | `backends/forge-1.16.5` (a separate Gradle project: ForgeGradle 5 on Gradle 7.6, Java 8; CI jobs `forge-1-16-5`, `forge-1-16-5-client`, `forge-1-16-5-release`; in game on CI: sky hook, trails, `/overflight` through the chat, `/airspace` over the channel; release jar loads in a real Forge 36.2 install) |
| 1.17.1 | Fabric | `backends:fabric-1.17.1` (Java 16+; sky hook and trails checked in game) |
| 1.20.1 | Forge | `backends:forge-1.20.1` (built with `gradle -PwithForge` on Gradle 8, see CI; runs in game on CI: sky hook, trails, commands and network checked) |
| 1.21.1 | NeoForge | `backends:neoforge-1.21.1` (built with `-PwithNeoForge`, see CI; runs in game on CI: sky hook, trails, commands and network checked) |
| 1.7.10 | Forge | `backends/forge-1.7.10` (a separate Gradle project, RetroFuturaGradle, built by the CI job `forge-1-7-10`; needs UniMixins; runs in game on CI: trails, `/overflight` and `/airspace` commands, settings screen, dedicated server and a client joining it; draws under Angelica with the BSL and Complementary shader packs) |
| 1.12.2 | Forge | `backends/forge-1.12.2` (a separate Gradle project, RetroFuturaGradle, CI jobs `forge-1-12-2`, `forge-1-12-2-client` and `forge-1-12-2-server`; needs MixinBooter; trails, aircraft, `/overflight`, the settings screen and the server `/airspace` command run on CI, a dedicated server starts; a client joining a dedicated server and shader packs untried) |
| 1.5.2 | Forge | `backends/forge-1.5.2` (a separate Gradle project: Voldeloom 2.4 on Gradle 7.6, Java 7 class files, Gson bundled; CI jobs `forge-1-5-2`, `forge-1-5-2-client`, `forge-1-5-2-install`; no mixins: the hook is the dimension's sky renderer, which draws the vanilla sky and then the trails; a sky some other mod replaced is left alone. `/overflight` through the chat screen, `/overflight config` opens the settings screen, `/airspace` on the server and over the network; the release jar runs in a real Forge 1.5.2 server and client) |
| 1.6.4 | Forge | `backends/forge-1.6.4` (the same setup as 1.5.2 on Forge 9.11.1.1345; Gson from the game; `/overflight` is a Forge client command; CI jobs `forge-1-6-4`, `forge-1-6-4-client`, `forge-1-6-4-install`; the release jar runs in a real Forge 1.6.4 server and a launcher-style client. Not about the mod: Java 8 updates that carry `SHA1 denyAfter 2019-01-01` in `jdk.jar.disabledAlgorithms` (8u514 does) treat the 2013 client jar as unsigned, and FML 1.6.4 then refuses to start unless `-Dfml.ignoreInvalidMinecraftCertificates=true` is passed) |
| 1.6.3 | Forge | `backends/forge-1.6.3` (the 1.6.4 sources built against Forge 9.11.0.878: that Forge has no client commands, so `/overflight` goes through the chat screen as on 1.5.2; a separate jar, as 1.6.3 and 1.6.4 obfuscate some classes differently; CI jobs `forge-1-6-3`, `forge-1-6-3-client`, `forge-1-6-3-install`; the release jar runs in a real Forge 1.6.3 server and a launcher-style client) |
| 1.7.5 | Legacy Fabric | `backends/fabric-1.7.5` (a separate Gradle project: Loom 1.16 with legacy-looming, Java 8 class files; no Legacy Fabric API exists for 1.7.5, so the sky, the client tick, `/overflight` typed in chat, its Tab completion, the server's `/airspace`, the channel it travels on and the mod's textures each come in through a mixin; CI jobs `fabric-1-7-5`, `fabric-1-7-5-client`, `fabric-1-7-5-install`, `fabric-1-7-5-remote`; the release jar runs in a real Legacy Fabric 1.7.5 server and client on Java 8. `/overflight config` opens the settings screen) |

Quilt loads Fabric mods as they are. The Fabric 1.20.1 jar was started on Quilt
Loader 0.30.2 with Quilted Fabric API 7.7.0 (CI job `quilt-client`): the mod loads, its
init line is logged and no mixin or entrypoint errors appear. A world was created and
joined on Quilt, the sky hook fired and a screenshot shows a thin faint trail in the sky. Older Quilt Loader (0.24) does not work: it
exposes an old `fabricloader` that fails the mod's `>=0.16.0` dependency.

Building everything needs both JDK 25, which 26.x mandates, and JDK 21 for
1.21.11 and 1.21.1, and JDK 17 for 1.20.1, 1.19.4 and 1.18.2; each backend on its own needs only its own.

```bash
git clone https://github.com/LeonovAndreww/Overflight.git
cd overflight
./gradlew build
```

The jars land in `backends/*/build/libs/`.

The physics has tests, and they are the point of keeping the core free of
Minecraft: vapour pressure is checked against published figures, the standard
atmosphere against its table, and the humidity field against the fraction of the
sky it is supposed to leave supersaturated. Two of them guard bugs that shipped —
widths jumping between neighbouring samples, and a pattern hung on a trail's age
rather than on when it was emitted, which makes it crawl along the trail.

```bash
./gradlew :overflight-core:test
```

The repository is split into a version-agnostic core and per-version render
backends. The core is plain Java 8 with no dependencies and holds the
atmosphere, the trail physics and the traffic generation; backends compile those
sources themselves at their own language level.

Every backend compiles `fabric-26.2`'s Java rather than copying it, and differs
from it only where the game does.

Where two versions genuinely diverge they do it in a handful of files. `Compat`
holds the names that moved -- the day clock, the command builder, the payload registry --
and `SkyRenderHooks` holds the join to the renderer, which is where 1.21.11 and
26.x actually differ: both split extraction from drawing, but one collects
geometry for the renderer to schedule and the other writes to an open buffer.
`SkyPipeline` builds the pipeline trails are drawn through, whose builder
changed between 1.21.11, 26.1 and 26.2, and whose package moved in 26.3. And the
contrail shaders exist in three forms: 1.21.11 has no lightmap include to
import, and 26.3 compiles each shader stage separately, which needs `#include`
and explicit locations. Everything else, physics and geometry alike, is the same
source on every version. A backend that needs its own copy of a file excludes
the shared one rather than shadowing it, since javac compiles every source root it is given and
has no notion of one overriding another.

Textures and the icon are generated from source in `tools/` rather than
committed as opaque images, so the shape of a falloff can be argued with:

```bash
java tools/GenerateTrailTexture.java
java tools/GenerateAircraftTexture.java
java tools/GenerateIcon.java
```

## Contact

Issues and feature requests are tracked via GitHub Issues:
- [Create new issue](https://github.com/LeonovAndreww/Overflight/issues)
