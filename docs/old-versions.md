# Старые версии (1.7.10 и старше): разведка

Разведка 27.11.2026 (проход 66) по документации; каркас и проверка хука в игре — проход 67 (см. «Состояние»).

## Forge 1.7.10 (личная цель автора)
- Стандартная сборка — шаблон GTNH `ExampleMod1.7.10` на RetroFuturaGradle (RFG), Java 8 для кода (тулчейн сам берёт JDK 17+ для Gradle).
- Миксины: UniMixins (актуальная 1.7.10-0.2.1; GTNH Mixins устарел). Шаблон GTNH уже включает интеграцию.
- Точка вставки: `RenderGlobal.renderSky` (миксин в конец метода) или `IRenderHandler` измерения (`WorldProvider.setSkyRenderer`) — второй вариант заменяет всё небо, поэтому годится только миксин.
- Рендер — фиксированный конвейер: `Tessellator` + GL11, без шейдеров и буферов; квады и ленты ядра (`TrailMeshBuilder`) отдаются как есть, нужен лишь свой обход `SkyDraw`.
- Ядро `overflight-core` собирается с `--release 8`, так что подключается напрямую.
- Сеть: `SimpleNetworkWrapper` FML; команды — `CommandBase` на сервере; конфиг — `Configuration` Forge или собственный JSON ядра.
- Риск: шейдеры в 1.7.10 (Angelica/Shaders) подменяют небо — те же вопросы, что в T1.1.

## Legacy Fabric / Ornithe
- Legacy Fabric API выпускается для 1.7.10 (релизы июня 2026), нужен Legacy Fabric loader; Ornithe — отдельная экосистема со своими маппингами, моды между ними не взаимозаменяемы.
- Для 1.7.10 основная масса сборок — Forge, Fabric-вариант вторичен.

## Состояние (проход 67, 27.11.2026)
- `backends/forge-1.7.10` — отдельный Gradle-проект (шаблон GTNH, RFG, Gradle 9.7.1, JDK 25 для сборки, код Java 8 через Jabel); ядро подключено как исходники (`../../overflight-core/src/main/java`), общие ресурсы — из `common/resources` (без Fabric-овского `overflight.mixins.json`). Spotless GTNH отключён (табы ядра).
- Миксин `MixinRenderGlobal` на `RenderGlobal.renderSky` (TAIL) через UniMixins 0.3.1 — **проверено в игре на CI** (job `forge-1-7-10-client`, ручной): `Sky hook seen: true`, на кадре виден красный/розовый маркер-квад на небе, облака его закрывают (как и должны).
- Локально на сервере не собирается: скачивание Gradle 9.7.1 и зависимостей идёт часами — собирать только в CI (`forge-1-7-10`, `forge-1-7-10-client`).
- Подводные камни: LWJGL 2 вызывает консольный `xrandr` (пакет `x11-xserver-utils`), без него падает под Xvfb; окно без фокуса открывает меню паузы (`pauseOnLostFocus=false`); в `renderSky` включены туман и отсечение граней — своё рисуем с `GL_FOG`/`GL_CULL_FACE` выключенными.
- Проход 68: `SkyHook` вызывает `SkyRenderer.extract` (мир, камера, солнце, влажность — через API 1.7.10) и рисует три меши (`SkyDraw`, Tessellator, без тумана/глубины/отсечения, blend SRC_ALPHA/ONE_MINUS_SRC_ALPHA, всё в `glPushAttrib`). Конфиг — `config/overflight.json` (Gson). Проверено в игре на CI: два ручных рейса, след виден. Не сделано: команды, сеть, GUI, шейдеры.

## План
1. ~~Каркас, подключение core~~ — сделано.
2. ~~Миксин на `renderSky`, один квад~~ — сделано.
3. Перенести SkyRenderer.extract/SkyDraw под Tessellator.
4. Проверять в CI (как forge-client): Xvfb + llvmpipe, 1.7.10 работает на GL 2.x.
Тяжёлое на сервере не запускать (см. NOTES: одна JVM, `timeout`).

## Forge 1.5.2 (проход 201, 29.11.2026)
- Сборка — Voldeloom 2.4 (форк Loom 0.4 для древнего Forge, `repo.sleeping.town`), Gradle 7.6 на JDK 17, Forge 1.5.2-7.8.1.738, маппинги — из `src.zip` Forge. Игра в dev запускается на JDK 8 (Temurin; Gradle ищет его по `org.gradle.java.installations.paths`, на сервере `~/jdks/jdk8`).
- FML 1.5.2 читает классы ASM 4 — классы не новее Java 7. Ядро собирается с `--release 7` без правок (лямбд нет); `Math.floorMod` (Java 8) в бэкенде заменён своим.
- Gson в 1.5.2 нет — вшит Gson 2.2.4 (классы Java 5) без перемещения пакета.
- Миксинов нет. Хук: `WorldProvider.setSkyRenderer(SkyHook)`; `SkyHook.render` снимает себя, зовёт `RenderGlobal.renderSky` (ванильное небо) и рисует следы следом — то же место, что TAIL-миксин на 1.7.10. Ставится с клиентского тика на каждый новый мир; чужой рендерер неба не трогаем (предупреждение в лог).
- Текстуры — путь `/assets/overflight/textures/*.png` через `RenderEngine.bindTexture(String)`, `%blur%` вместо `.mcmeta`.
- Dev-клиент: сначала `./gradlew jar -PkeepDevShot`, потом отдельным вызовом `./gradlew runClient -PkeepDevShot` (флаг `run/overflight-autoshot`). Voldeloom собирает classpath `runClient` при конфигурации и выкидывает ещё не собранный jar мода — в одном вызове с чистым `build/` FML грузит 3 мода вместо 4, а автотест стоит в меню.
- `./gradlew runServer` у Voldeloom для 1.5.2 не стартует (`AnvilConverterException` клиентский, сервер из merged-jar его не находит) — от мода не зависит.
- Команды: в Forge 1.5.2 нет `ClientCommandHandler`, `Minecraft.handleClientCommand` — пустая заглушка. `/overflight` работает через `OverflightChat`: ванильный `GuiChat` (ровно этот класс) на следующем клиентском тике меняется на подкласс с тем же текстом; Enter по строке `/overflight …` выполняет команду на клиенте, Tab дополняет из `addTabCompletionOptions`. Чужие экраны чата не трогаются.
- Экран настроек — порт `ConfigScreen` с 1.7.10, открывается `/overflight config` (в списке модов FML 1.5.2 кнопки Config нет). Если команда открыла свой экран, чат его не закрывает. DevAutoShot открывает его через чат, снимает кадр, вводит `maxAircraft` 37 и жмёт Done.
- `/airspace` (сервер, уровень 2) и сеть: `Packet250CustomPayload` на канале `overflight` (DataOutputStream), клиентский `IPacketHandler`, повтор вошедшему позже — `IPlayerTracker.onPlayerLogin`. Ручные рейсы сбрасываются, когда клиентский мир становится null. У `CommandBase` из маппингов `compareTo(Object)` синтетический — javac его не засчитывает, в командах он объявлен явно.
- Настоящая установка (проход 202): серверный jar 1.5.2 + содержимое `forge-1.5.2-7.8.1.738-universal.zip` поверх (без META-INF, запуск `-cp minecraft_server.jar net.minecraft.server.MinecraftServer`), `lib/` из `run/lib` (FML сам не скачает — его сервер мёртв), release-jar в `mods/`. Клиент так же: client jar + universal, LWJGL 2.9.0/jinput на classpath, натив из кеша Voldeloom, `-Duser.home` для своего `.minecraft`, аргументы `Dev -`. `--server` у 1.5.2 нет — DevAutoShot (release-jar с `-PkeepDevShot`) подключается сам по флагу `<время> join host:port`.
- Проверено так 29.11.2026: release-jar грузится и на сервере, и на клиенте (4 мода), `/airspace spawn|convoy|clear` из консоли отвечают; клиент вошёл после `/airspace spawn` — сервер `Replayed 1`, клиент построил рейс от тика выдачи; живой `/airspace convoy 3` с клиента (op) дошёл всем (3 рейса); `/overflight spawn` через подменённый чат; на кадре следы. В одиночной игре dev-клиента то же: 2+1+3 = 6 рейсов.
- Клавиши чата DevAutoShot проверяет вызовом `keyTyped` самого экрана (тот же пакет): Tab дополняет `airliner_wide` → `airliner_widebody`, цифры печатаются, Enter выполняет и закрывает чат. Настоящий ввод с клавиатуры (LWJGL) не проверялся.

## Forge 1.6.4 (проход 203, 29.11.2026)
- `backends/forge-1.6.4` — копия 1.5.2 (пакет `dev.overflight.forge16`) на Forge 1.6.4-9.11.1.1345 (`universal` — jar, не zip). Voldeloom 2.4 сам накладывает binpatches и запускает launchwrapper; классы Java 7, как и в 1.5.2.
- Отличия API от 1.5.2: сообщения чата — `ChatMessageComponent.createFromText(…).setColor(…)`; текстуры — `ResourceLocation("overflight", "textures/…")` и `TextureManager.bindTexture`, размытие из `.mcmeta` (в 1.5.2 — префикс `%blur%`); проверка текстур — `getResourceManager().getResource`; `@Mod.EventHandler` вместо `@Mod.Init`/`@Mod.ServerStarting`. В jar нужен `pack.mcmeta`, иначе FML предупреждает.
- Gson 2.2.2 — библиотека самой игры с 1.6 (клиент — по version.json, сервер — внутри серверного jar), поэтому не вшивается.
- В Forge 1.6.4 есть `ClientCommandHandler`, ванильный `GuiChat` его вызывает (по байткоду: `Minecraft.handleClientCommand` и `autoComplete`), поэтому подмены чата, как на 1.5.2, нет — `/overflight` регистрируется обычной клиентской командой. Tab дополняет после ответа сервера (несколько тиков). `GuiChat` закрывается сразу после выполнения строки, поэтому `/overflight config` открывает экран на следующем клиентском тике (`ClientProxy.openNextTick`).
- Настоящая установка — `tools/forge16-install-test.sh` (третий аргумент — версия, по умолчанию 1.6.4): сервер — `java -jar forge-universal.jar` рядом с ванильным `minecraft_server.1.6.4.jar` и `libraries/` (launchwrapper 1.8, asm-all 4.1, lzma, jopt-simple 4.5, scala 2.10.2 — из кеша Gradle или Maven Central/libraries.minecraft.net); клиент — как лаунчер 1.6: `net.minecraft.launchwrapper.Launch --tweakClass cpw.mods.fml.common.launcher.FMLTweaker`, universal и библиотеки перед ванильным client jar.
- Подпись клиентского jar 2013 года (SHA-1) Java 8u514 не признаёт (`SHA1 denyAfter 2019-01-01`, jarsigner: «treated as unsigned»), и FML 1.6.4 отказывается стартовать. Нужен `-Dfml.ignoreInvalidMinecraftCertificates=true`. Prism передаёт его только при jar-модах (проверено по исходнику `MinecraftInstance::extraArguments`), так что на свежей Java 8 игроку, возможно, придётся добавить его самому — это не про наш мод.
- Проверено 29.11.2026 локально: dev-клиент под Xvfb (Java 8) — `Sky hook seen: true`, Tab `airliner_wide`→`airliner_widebody`, `/overflight spawn … 360`, `/airspace convoy 3`, 6 рейсов, экран настроек (кадр просмотрен, maxAircraft=37 сохраняется), на кадре два тонких следа у солнца; настоящая установка — сервер грузит мод, `Replayed 1`, клиент вошёл, 1 повтор + 1 своя + 2 DevAutoShot + 3 конвой = 7 рейсов, все текстуры найдены, release-jar (SRG) в обфусцированной игре.

## Forge 1.6.3 (проход 205, 30.11.2026)
- `backends/forge-1.6.3` — те же исходники, что у 1.6.4: Sync-задача `sharedSources` копирует `../forge-1.6.4/src/main/java` в `build/shared-src` (без `ClientProxy.java`) и правит строки: `acceptedMinecraftVersions = "[1.6.3]"`, `DevChat extends OverflightChat`; `mcmod.info` — фильтром в `processResources`. Свои файлы — только `ClientProxy` и `OverflightChat` (пакет тот же, `dev.overflight.forge16`). Правка в 1.6.4 автоматически попадает в 1.6.3.
- Почему отдельный jar: ванильные 1.6.3 и 1.6.4 обфусцированы по-разному (5 классов `b**` переименованы), Voldeloom переобфусцирует release-jar под свою версию; jar 1.6.4 на 1.6.3 не заработает и наоборот.
- Forge 1.6.3-9.11.0.878 (последняя сборка для 1.6.3) — ещё без `ClientCommandHandler` (появился в 9.11.1 для 1.6.4), поэтому `/overflight` — через подмену ванильного `GuiChat` на `OverflightChat`, как в 1.5.2; сообщения — `ChatMessageComponent`. Tab дополняет слово без пробела в конце (как ванильное дополнение 1.6.4).
- Сервер Forge 878 «из коробки» не стартует: Class-Path манифеста universal-jar указывает `libraries/net/minecraft/launchwrapper/1.3/launchwrapper-1.3.jar`, инсталлятор же кладёт 1.7 в `.../1.7/` (ClassNotFoundException: Launch), а сам launchwrapper 1.3 слишком стар (NoSuchFieldError: blackboard). `tools/forge16-install-test.sh … 1.6.3` кладёт jar 1.7 и по пути 1.3 — к моду это не относится.
- Проверено 30.11.2026 локально: dev-клиент (Xvfb, `runClient`): `Sky hook seen: true`, `/overflight spawn` через подменённый чат, `/airspace convoy 3`, экран настроек (кадр просмотрен), 6 рейсов, на кадре тонкие следы у солнца; настоящая установка (сервер + клиент как лаунчер 1.6, Java 8u514): мод активен на сервере, `Replayed 1`, клиент получил 1 и 3 рейса, 7 ручных рейсов, вход с первой попытки, на кадре тонкий след. Не проверено: подмена чата, открытого клавишей T (тот же код, что в 1.5.2, там проверено), Forge 1.6.3 старше 878.

## Legacy Fabric 1.7.5 (проход 206, 02.12.2026)
- Forge для 1.7.5 не существует, 1.7.5 есть только у Legacy Fabric (meta.legacyfabric.net: yarn `1.7.5+build.604`, intermediary 1.7.5). Legacy Fabric API для 1.7.5 нет (в maven только `+1.7.10`), поэтому всё через свои миксины.
- `backends/fabric-1.7.5` — отдельная сборка: плагин `legacy-looming` должен совпадать по версии с Loom, а у Legacy Fabric он есть только до 1.16.x, корень же на Loom 1.17. Gradle 9.5.1 (обёртка как в корне), Java 17 для сборки, `release = 8`. Loom 1.16 переводит миксины статически (`Fabric-Loom-Mixin-Remap-Type: static`, refmap не нужен) — в release-jar проверено javap: `method_1365`, `method_2954`, `method_1262`, `class_1653`.
- Исходники — порт `forge-1.7.10` на имена yarn (SkyRenderer, SkyHook, SkyDraw без ShaderCompat — Angelica на Fabric 1.7.5 нет, ConfigIo через `FabricLoader.getConfigDir`, ConfigOptions, API `dev.overflight.api.Overflight`). Сверка неочевидных имён по байткоду: `getLastUpdateTime` = total time, `getTimeOfDay` = время суток, `method_3631(Entity,float)` = цвет неба, `getBackgroundColor` = цвета заката, `method_6146` = взгляд, у Biome `isMutated` = getEnableSnow, `method_3830` = canSpawnLightningBolt, `method_6418` = температура.
- Миксины: `WorldRenderer.renderSky` TAIL — следы; `MinecraftClient.tick` TAIL — тик для DevAutoShot; `ControllablePlayerEntity.method_1262` (отправка строки чата) HEAD — `/overflight` выполняется на клиенте и не уходит на сервер (Tab-дополнения нет); `DefaultResourcePack` — пространство `overflight` в `getNamespaces` и чтение `/assets/overflight/…` из jar мода в `openClassLoader` (без этого 1.7.5 знает только `minecraft`, и следы рисовались фиолетовой «missing texture»).
- log4j 2.0-beta9 игры не читает конфиг Loom (INFO-строки терялись) — `loom.log4jConfigs.setFrom(file('log4j2-dev.xml'))`, только для dev-запуска.
- Проверено 02.12.2026 локально: dev-клиент под Xvfb (Java 17) — `Sky hook seen: true`, 9 команд через строку чата (в т.ч. ошибки `spawn nonsense`, `set maxAircraft many` — красным в чате), 3 рейса, ~8800 квадов; кадры 6000 (тонкие белые следы у солнца, облака закрывают) и 18000 (слабые следы у луны после автоконтраста, без чёрного/фиолетового) просмотрены. Настоящая установка: portablemc `legacyfabric:1.7.5:0.18.3`, Temurin 8, jar с `-PkeepDevShot` — то же самое, кадр просмотрен. Системная OpenJDK 8 из apt падает в LWJGL на `AWTError: Assistive Technology not found` (не наш мод) — брать Temurin.
- Не сделано: `/airspace` и сеть (нужен серверный мод на 1.7.5 — Fabric без API, свой канал `CustomPayload`), экран настроек, Tab-дополнение `/overflight`, шейдеры (на 1.7.5 только Optifine/Shaders Mod — не проверялось).

