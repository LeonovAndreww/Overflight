# Changelog

## Unreleased (0.3.0)

Not released yet; the version number is still 0.2.0.

### Commands as an aircraft passes over

`/airspace spawn … run <command>` and `/airspace convoy <count> <type> <formation>
run <command>` run a command on the server once the aircraft is over the point it
was called to: a crate, a wreck, a function of your own map. `/airspace clear` calls
it off. On every version and loader.

### Trails under shader packs

Drawn with the sky, which is the default, trails were wrong under every shader pack
tried. On Minecraft 1.21.11 and later they did not show at all; on 1.17.1 to 1.21.1
Complementary made them glow orange or go black, and BSL made them dark; on 1.16.5
with Iris there were none. They are now white by day, take the evening light, can
just be made out by night and go behind the pack's clouds.

Photon, Solas and Bliss each need their own way, and get it. Under Solas and Bliss trails are
drawn in front of the pack's clouds, not behind them, and under Bliss and Photon black smoke
does not show.

The smoke of a burning aircraft is black under a pack too. It used to be missing on a
clear day and to shine white in rain.

### Trails cut off in the middle of the sky

Trails broke off or were missing right where you looked with a render distance of
seven chunks or less, and under a shader pack after the settings had been changed.

With `drawInSky` turned off, no trails showed on 1.21.1, where they were drawn in the
wrong part of the sky, nor on 26.1. Under a shader pack they lost their faint
parts on 1.21.11 and later: with BSL half of a trail was gone by day and most of it
at night.

### Rain hides the sky

Trails and aircraft used to be drawn over the rain clouds as if the sky were clear.
They now go out of sight as the rain sets in, together with the sun, moon and stars,
and return when it stops. Aircraft below about FL65 stay in view, under the cloud.

### Sunset at the right time

Trails lost the sun about 20 seconds before it set: they were already grey, as at
night, while it still stood well above the horizon, and orange while it was high.
They now follow the sun as the game draws it. They stay white, turn cream as it
gets low and orange or pink as it goes down, and fade to grey some fifteen seconds
after. Dense trails no longer lose most of their brightness in one step at dusk,
and aircraft put their lights on nearer sunset. Mornings are the same in reverse.

### A crash on Minecraft 26.3

The game no longer crashes when the first aircraft or trail appears in a sky that
was empty when you joined.

### Smooth flight in old worlds

The longer a world had been running, the coarser the time aircraft were drawn at.
After about ten days of play they moved in small jumps, and on a server a year old
they stood still for three seconds and then skipped the distance.

### Biomes count on Minecraft 1.12.2 and older (Forge)

Rainforests are meant to have more trails above them than deserts. On Forge 1.5.2,
1.6.3, 1.6.4, 1.7.10 and 1.12.2 the biome was never read, so it made no difference.

### The sky in a paused game

Clearing or changing the sky while the game is paused or its clock is frozen shows
at once, not when you next move. On Fabric 1.16.5 to 1.20.1 aircraft no longer
tremble behind the pause menu.

### Minecraft 1.7.5 (Legacy Fabric)

A Legacy Fabric 1.7.5 build: trails and aircraft are drawn right after
the vanilla sky, under the clouds; `/overflight` (status, spawn, clear, types, list,
probe, get, set, preset) is typed into chat and runs on the client, so it works on
any server. `/overflight config` opens the settings screen; settings live in
`config/overflight.json`. Tab completes the command and its arguments. With the mod
on the server as well, `/airspace spawn|convoy|clear` puts aircraft over everyone,
and a player who joins later gets the flights already ordered. Players without the
mod can still join. Needs no other mods.

### Minecraft 1.5.2, 1.6.3 and 1.6.4 (Forge)

Forge 1.5.2, 1.6.3 and 1.6.4 builds: trails and aircraft are drawn right after the
vanilla sky, settings come from `config/overflight.json` and the settings screen
(`/overflight config`). `/overflight` works on the client (on 1.5.2 and 1.6.3
through the chat screen, as those Forge builds have no client commands), `/airspace spawn|convoy|clear`
on the server for everyone, and a player who joins later gets the flights
already ordered. Both were run in a real install: a dedicated server and a client
joining it. Needs no other mods. The 1.6.3 jar is its own download: 1.6.3 and
1.6.4 name some game classes differently, so neither jar runs on the other.

### Minecraft 1.12.2 (Forge)

A first Forge 1.12.2 build (needs MixinBooter on the client): trails and aircraft
are drawn at the end of the sky pass, the `/overflight` client command
(status, spawn, clear, types, list, probe, get, set, preset) and a settings
screen work, and a dedicated server can run `/airspace spawn|convoy|clear` for
everyone. Shader packs have not been tried yet.

### Minecraft 1.7.10 (Forge)

Overflight now runs on Forge 1.7.10 (Java 8 code, UniMixins for the sky hook).
Trails are drawn with the fixed-function pipeline right after the sky.
`/overflight` (status, spawn, clear, types, list, probe, get, set, preset) works
on the client, `/airspace spawn|convoy|clear` on the server and over the
network to clients, and the mod settings screen opens from the mod list. The
dedicated server starts with the mod, and a client joins it. With Angelica,
trails show under the BSL and Complementary shader packs; Complementary squares
and ignores the vertex alpha, so there trails are blended additively with the
alpha folded into the brightness. Sildur's Vibrant Lite paints nothing in its
textured-sky program, so trails do not show under it.

### Minecraft 1.16.5

Overflight also builds for Fabric on 1.16.5 (Java 8+, bytecode 8, built with 17).
No core shaders there: trails are drawn through the fixed-function pipeline from
the `renderSky` tail (`RenderSystem` matrix stack, `Tesselator`). Fabric API
0.42, Cloth Config 4, log4j instead of slf4j.

There is a Forge 1.16.5 build too (`backends/forge-1.16.5`, its own Gradle project).
Forge 1.16.5 has no client command registry, so `/overflight` is answered from the
chat line before it reaches the server; `/airspace` works over the mod's channel.

With Oculus and the BSL shader pack (Forge 1.16.5, checked in game on CI), trails show
as light, semi-transparent ribbons, lighter than the sky and not black. They are
clearest when looking up; behind BSL's volumetric clouds they are covered by the
clouds as expected, though that was only seen on a few frames.

### Minecraft 1.17.1

Overflight also builds for Fabric on 1.17.1 (Java 16+), a copy of the 1.18.2
backend with the 1.17 `renderSky` signature (no `Camera`/`foggy` arguments), the
pre-`Holder` biome API and `Options.renderDistance`. Cloth Config 5. Depends on
the `fabric` mod id (Fabric API of that era has no `fabric-api` id).

### Minecraft 1.18.2

Overflight also builds for Fabric on 1.18.2 (Java 17), a copy of the 1.19.4
backend on the older client-command API (Fabric API v1), `TextComponent`, the
`com.mojang.math` matrix types and the pre-1.19.3 buffer upload. Cloth Config 6.

### Minecraft 1.19.4

Overflight also builds for Fabric on 1.19.4 (Java 17), a copy of the 1.20.1
backend with the older command-feedback call. Same limits as 1.20.1.

### Minecraft 1.20.1

Overflight also builds for Fabric on 1.20.1 (Java 17), with the same limits as
1.21.1: no shader-pack integration, and a few of the experimental render-type
choices (`breeze_*`) fall back to the ordinary one.

### Minecraft 1.21.1

Overflight now also builds for Fabric on 1.21.1. The sky and the ordinary draw
path both show trails in the game; the shader-pack integration is not available
there, and the sky-light colour is approximated from the sky colour.

### Late joiners see the same aircraft

Aircraft put up with `/airspace` are replayed to players who join afterwards,
on every backend: the server keeps the requests with the game tick they were
issued at, and the joining client builds the same flights from that tick. A
client of this version on an older server still works (the tick is optional on
the wire). On Fabric 1.21.1/26.x and NeoForge the channel is now
`overflight:airspace_v2`: there a payload is decoded with the packet, and a 0.2.0
client would have been disconnected for the extra bytes, so mixed 0.2.0/0.3.0
setups simply show no hand-placed aircraft there. Checked on CI with a client
joining a dedicated server: Fabric 1.20.1/1.21.1/26.2, Forge 1.16.5/1.12.2/1.7.10.

### Trails drawn with the sky

Trails can now be drawn right after the sun and moon, in the sky's own pass, so
terrain, far terrain from level-of-detail mods, clouds and a shader pack's
clouds cover them the way they cover the sun. With Iris the pack's program for
glowing eyes draws them; `/overflight skyprogram eyes|sky|textured` picks another
if a pack paints them in the wrong colour. If the game stops calling the sky
hook, trails fall back to the world's translucent pass on their own.
`graphics.drawInSky` (and `/overflight skyphase on|off`) switches between the
two.

### Ageing trails with sprites

Old trails are drawn as spreading cloud with fall streaks and coils rather than
as plain ribbons (`graphics.detailedTrails`). Where the young end of a trail has
no sprites yet, the builder skips it, which saves a little time per frame.

### Trails that look more like the real thing

Photographed against real trails: fresh trails get small beads of density
along them and a slightly uneven edge; old trails break into short fibres
across the trail ("cat tails"); the brightness grows unevenly along a trail;
trails far away (80-300 km) fade to about 40 %.

### Weather in your eyes

Trails fade out under water and in lava by real time rather than by frame, so
the fade takes the same moment at 30 and at 300 frames per second. Blindness
and darkness hide them too, as they hide the vanilla sky.

### Dusk and night colour

At dusk and at night, trails drawn without a shader pack are a cool pale grey-blue
instead of turning black or violet; brightness is kept. Checked in game at
ticks 11500, 12000, 12300, 13000 and 18000.

### Shader packs

By reading the packs' code (not tested in game): the clouds of Complementary
and BSL are blended over the picture the sky was drawn into, so they cover
trails. Notes per pack are in `docs/shaderpacks.md`.

### Speed

While the camera stands still, the last frame's trail quads are reused for up
to 40 ms instead of being rebuilt. Picking the nearest flights each frame is
several times cheaper, which matters with a long trail window.

Trails behind the camera and off to the sides are no longer built or drawn, and
parts that have already gone are passed over. With a full sky, putting it
together takes about a third less time and what is on screen looks the same.

The soft sprites of old trails take about a quarter less time to work out, and
look the same.

While the camera turns or moves, the trails are worked out ten times a second
rather than for every frame; only the end behind each aircraft keeps moving in
between. The more frames per second, the more this saves.

### Fixes

- Flights you placed by hand with `/overflight spawn` are forgotten when you
  leave a world or a server, so they no longer show up in the next one.
- `/airspace spawn <type>` without a flight level flies in the type's usual
  band, not always low at FL50.
- Bad numbers (NaN, infinity, huge values) in the config, in commands, in
  network requests or in the public API are rejected or clamped instead of
  hanging the game or blanking the trails.
- The config is written atomically, and an unreadable one is kept as `.bad`
  before the next save replaces it.

### Presets and settings

- `chemtrail` kept its own traffic density only by accident; it now does so on
  purpose.
- `realistic` and `fancy` put back the look settings `chemtrail` had changed
  (opacity, spread rate, detail). As a result, a hand-set `trailDetail` under
  those presets is overwritten on load: set `preset` to `custom` to keep it.
- Leaving `coldwar` removes the traffic mix it wrote, but leaves hand edits.
- More settings are clamped to sane ranges when the config loads: night
  visibility, alpha caps, wind, vortex, light range and the smallest aircraft
  size.

## 0.2.0

Minecraft 26.2, Fabric.

### Trails you can see without a shader pack

In 0.1.0 they came out grey, and the sky was only right with a pack installed.
Minecraft draws entities through a shader that does three things a contrail
cannot survive: it applies fog, so a trail beyond the fog line arrives painted
the colour of the sky it is meant to stand against; it discards anything fainter
than a cutoff, which is most of a contrail's soft edge; and it shades by surface
angle, which floors a white trail at grey. No vanilla pipeline is free of all
three.

The sky now has a pipeline of its own, running a copy of Minecraft's own entity
shader with exactly those three removed. Colour, fog and edges are correct
without a pack, and packs keep the path they already had.

### The sky after sunset

Trails are lit per aircraft, by how much sun reaches its own altitude rather
than by one figure for the whole sky. From ten kilometres up you can see three
degrees further round the earth, so a trail keeps the sun for minutes after the
ground has lost it: the sky empties from the bottom, the highest trails go out
last, and while they last they burn orange, because light arriving at that hour
has come the long way through the atmosphere and only the red end survives. In
the earth's shadow they fall back to moonlight, which is cooler and much fainter
— a dense trail is capped after dark, since at full daytime strength it reads as
a lit strip rather than as something the moon is catching.

### The sun where the pack put it

Shader packs usually lean the sun's daily path to one side rather than running
it overhead; Complementary Unbound tilts it by forty degrees, which drops the
noon sun to fifty. Trails were lit from where Minecraft keeps its sun, so the
bright half of the sky was the wrong half. The tilt is read from Iris now, which
knows it because it needs it for shadows, so every pack that declares one works
without the mod knowing anything about that pack.

### The ground reaches the sky

Humidity at cruise now depends on what is underneath, through circulation rather
than directly. Warm wet ground drives convection that carries moisture upward;
the sinking air that makes a subtropical desert leaves the air above it among
the driest on the planet. Rainforests trail readily, deserts barely. Sampled
over a spread of points and eased in over time, so a coastline does not put a
hard edge across the sky.

### A preset for watching, not measuring

A Minecraft day is twenty minutes, so this sky runs seventy-two times faster
than the real one, and a persistent contrail that really lasts forty minutes
lasts two Minecraft days here. `realistic` keeps that. The new `fancy` preset
winds it to seven minutes, which is long enough to watch one form, spread, fray
and disperse; over half the flights leave one, damp patches are smaller than
your view so the sky holds trails of several ages at once, and aircraft are
drawn larger than life so there is something to follow across the sky.

### Aircraft at the size they really are

`realistic` now draws them true to scale, which past sixty kilometres is under
half a pixel — what you see up there is the trail, not the aircraft, as in life.
A spyglass resolves them, because the sky is world geometry and zoom magnifies
it like anything else. Navigation lights fade with the square of distance
instead of burning at one strength to the horizon, so the sky is no longer a
field of stars that are not there.

### Shape

Old trails fray into strands that drift apart, sag and wander, which is most of
what makes old cirrus look like cirrus. The oldest end fades away and its
strands draw back together, so a short-lived trail reads as a spindle rather
than a ribbon cut off square. No two trails age alike: how fast one spreads is
drawn from the flight, so some stay sharp while others soften quickly.

### Fixed

- Trails no longer vanish whole. Flights over the on-screen limit were ranked by
  a measure that moved every frame, so one could drop past the limit between
  frames and take its entire trail with it.
- Trails no longer punch holes in clouds, flicker, or break into a crawling
  dashed line. They were writing depth, so anything drawn after them was
  discarded where they lay.
- The gap between an aircraft and its own trail was three fuselage lengths. The
  plume cools in a fraction of a second, not four wingspans.
- A dense trail no longer saturates to flat white. A contrail is optically thin:
  even a young one passes about a third of the light behind it.

### Configuration

A settings screen through Cloth Config and Mod Menu, holding the settings worth
reaching for and saying what each preset gives up rather than only naming it.
The config file remains the whole truth.

New commands: `/overflight shell` to find the depth the sky is drawn at by eye,
and `/overflight diagnostics`, which reveals three more for telling a rendering
fault apart from a sky that is empty because most aircraft really do leave
nothing behind. They stay hidden until asked for.

## 0.1.0

First release. Minecraft 26.2, Fabric.

### The sky

- Air traffic at real cruising altitudes, from FL180 for turboprops to FL600 and
  above for high-altitude reconnaissance, eastbound on odd levels and westbound
  on even ones as the semicircular rule requires.
- Eleven aircraft categories with independent weights, from narrowbody airliners
  to tankers. Fighters fly in groups of up to four and draw parallel trails.
- Aircraft are drawn as a plan view sized from the real wingspan and slant
  range — one overhead at FL350 subtends about a third of a degree — with red
  and green wingtip lights and a tail strobe after dark.

### The trails

- Formation is decided by the Schmidt-Appleman criterion against simulated
  temperature and pressure, so nothing trails below roughly FL300 and a
  turboprop at FL200 never does, whatever the weather.
- Persistence is a separate question answered by ice supersaturation. A trail
  either spreads for half an hour or sublimates in fifteen seconds.
- A trail outlives its aircraft: one left half an hour ago is still overhead
  after the aircraft that drew it went over the horizon.
- The details that make one recognisable: a gap of several wingspans before it
  begins, one ribbon per engine merging within seconds, the Crow instability
  bulging and breaking an ageing trail into puffs, and forward scattering that
  makes a trail towards the sun four times brighter than the same trail away
  from it.

### Working with other mods

- Geometry is submitted through vanilla render types with no custom GLSL, so
  shader packs light and fog it with their own programs.
- Everything is drawn on a fixed-radius shell around the camera rather than in
  world coordinates, and after terrain, which leaves level-of-detail mods free
  to write their depth first.
- No entities, so nothing ticks.

### Everyone sees the same sky

The traffic is a function of the dimension and the game clock, both of which
every client already agrees on. Two players standing together watch the same
aircraft cross the same patch of sky, on a vanilla server, without a packet
being sent.

### Control

- `config/overflight.json` with presets: `realistic`, `busy`, `quiet`,
  `chemtrail`, `coldwar`, `abandoned`, `custom`.
- `/overflight` — client-side, works on any server: `status`, `list`, `probe`,
  `spawn`, `convoy`, `preset`, `density`, `reload`, `clear`.
- `/airspace` — appears when the mod is on the server, and puts aircraft over
  every player: `spawn`, `convoy`, `clear`.
- `dev.overflight.api.Overflight` for other mods: read what is in the sky, put
  aircraft into it, ask whether a trail would form.

### Cost

Geometry built per frame, on one thread, before the GPU draws any of it:
`realistic` 0.25 ms and 750 quads, `busy` 0.43 ms, `chemtrail` 1.19 ms and 8 700
quads. Only `chemtrail` can be felt, and it says so in the README.
