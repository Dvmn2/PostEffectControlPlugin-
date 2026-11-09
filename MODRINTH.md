# PostEffectControlPlugin

Paper plugin that applies screen effects (freeze, blur, glitch, vignette and more) to individual players for a set time, from commands or other plugins.

## Features
- 12 built-in effects, such as freeze, blur, grayscale, vignette, wobble, glitch and heartbeat
- Presets: several effects under one name, defined in `config.yml`
- Effects from resource packs, with their own shaders and parameters
- Per-grant intensity, color, fade-in, fade-out and effect parameters
- Duration up to 31 days, or forever; effects survive restarts
- Layer priorities that decide which effect is drawn on top
- Optional automatic delivery of resource packs through ResourceControlPlugin
- Optional kick for players without the client mod
- Messages in Russian and English
- API for other plugins

## Requirements
- Paper 1.21.11, Java 21
- Players need the `PostEffectControl` client mod to see effects (see "Companion mod")
- Optional: ResourceControlPlugin 2.0.0 or newer

## Installation
1. Put `PostEffectControlPlugin-<version>.jar` into the `plugins` folder.
2. Start the server; `plugins/PostEffectControlPlugin/config.yml` is created.
3. Give an effect: `/posteffectcontrol give <player> freeze 30s`.

## Commands
The root command is `/posteffectcontrol` (aliases `/posteffect` and `/postfx`). `<players>` is a player name or selector, `<effect>` is a built-in effect, a preset, or a resource pack effect as `namespace:path`.

| Command | Permission | Description |
|---|---|---|
| `/posteffectcontrol give <players> <effect> [duration] [options]` | `posteffectcontrol.give` | Give an effect or preset; giving the same one again replaces it |
| `/posteffectcontrol remove <players> <effect>` | `posteffectcontrol.give` | Remove an effect |
| `/posteffectcontrol clear <players>` | `posteffectcontrol.give` | Remove all effects |
| `/posteffectcontrol get <player>` | `posteffectcontrol.view` | Show a player's effects and the state reported by their client |
| `/posteffectcontrol list` | `posteffectcontrol.view` | List built-in effects, presets and effects reported by online clients |
| `/posteffectcontrol info <effect>` | `posteffectcontrol.view` | Show parameters, flags and priority of an effect |
| `/posteffectcontrol reload` | `posteffectcontrol.reload` | Reload `config.yml` and `effects.yml` |

Duration examples: `30`, `30s`, `5m`, `1h30m`, `500ms`, `inf`. Without a duration `settings.default-duration-seconds` is used.

Options for `give`, separated by spaces:

| Option | Example | Description |
|---|---|---|
| `intensity=` (`i=`) | `intensity=0.8` | Overall strength, `0..1` |
| `color=` (`c=`) | `color=#66ccff` | Color as `#rrggbb` |
| `fadein=` (`fi=`) | `fadein=1s` | Fade-in time, up to 60 seconds |
| `fadeout=` (`fo=`) | `fadeout=2s` | Fade-out time, up to 60 seconds |
| `fade=` | `fade=1s` | Both fades at once |
| `p0=` .. `p7=` | `p0=0.5` | Effect parameter by number |
| `<name>=` | `radius=8` | Effect parameter by name (see `info`) |

## Permissions
| Permission | Default | Description |
|---|---|---|
| `posteffectcontrol.give` | op | Give and remove effects |
| `posteffectcontrol.view` | op | Inspect effects and players |
| `posteffectcontrol.reload` | op | Use `/posteffectcontrol reload` |
| `posteffectcontrol.admin` | op | All of the above |
| `posteffectcontrol.bypass` | nobody | Never kicked for missing the client mod |

## Configuration
File: `plugins/PostEffectControlPlugin/config.yml`

| Key | Type | Default | Range | Description |
|---|---|---|---|---|
| `settings.language` | string | `auto` | `ru`, `en`, `auto` | Message language; `auto` follows the player's client language, the console is always English |
| `settings.require-client-mod` | boolean | `false` | `true`, `false` | Kick players without the client mod |
| `settings.mod-check-timeout-seconds` | int | `10` | `1..600` | Seconds after joining before the mod check |
| `settings.default-duration-seconds` | int | `30` | `0..2678400` | Duration when a command gives none; `0` means forever |
| `settings.default-fade-in-ms` | int | `600` | `0..60000` | Default fade-in, milliseconds |
| `settings.default-fade-out-ms` | int | `800` | `0..60000` | Default fade-out, milliseconds |
| `settings.allow-pack-effects` | boolean | `true` | `true`, `false` | Allow effects from resource packs; players must also allow them in the client mod |
| `settings.resourcecontrol-integration` | boolean | `true` | `true`, `false` | Give packs listed in `resource-packs` through ResourceControlPlugin |
| `settings.max-layers-per-player` | int | `12` | `1..64` | Most effect layers at once on one player |
| `resource-packs` | list | empty | n/a | Entries with `id` (a namespace or a full effect id) and `pack` (a ResourceControlPlugin pack name) |
| `priorities.<effect>` | int | `0` | `-1000..1000` | Layer priority; a higher number is drawn later, on top |
| `presets.<name>` | section | two examples | n/a | `display-name` and `layers` (`effect`, `intensity`, `color`, `params`) |

```yaml
settings:
  language: auto
  default-duration-seconds: 60

resource-packs:
  - id: myshaders
    pack: my-shaders-pack

priorities:
  vignette: 100
  blur: -10

presets:
  nightmare:
    display-name: Nightmare
    layers:
      - effect: vignette
        intensity: 0.9
        color: "#7a0000"
      - effect: chromatic
        intensity: 0.6
```

Built-in effects (parameters: name, default, range):

| Effect | Parameters |
|---|---|
| `freeze` | `coverage` 0.7 (0..1), `blur` 0.4 (0..1), `tint` 0.5 (0..1) |
| `blur` | `radius` 6 (0..24) |
| `grayscale`, `sepia`, `invert` | none |
| `pixelate` | `size` 10 (1..64) |
| `vignette` | `radius` 0.35 (0..1), `softness` 0.6 (0.05..1) |
| `wobble` | `amplitude` 0.012 (0..0.1), `frequency` 14 (1..60), `speed` 2 (0..10) |
| `chromatic` | `offset` 0.012 (0..0.1) |
| `glitch` | `amount` 1 (0..2); flashing |
| `crt` | `scanlines` 0.8 (0..1) |
| `heartbeat` | `bpm` 80 (30..200) |

## Data
Files in `plugins/PostEffectControlPlugin/`:

| File | Content |
|---|---|
| `config.yml` | settings, bindings, priorities, presets |
| `effects.yml` | effects currently given to players, including offline ones |

- Backup: copy both files. They are written atomically, so copying a running server is safe.
- Reset: stop the server, delete `effects.yml`, start the server.
- Data written by plugin 1.x is not read by 2.0.0: effects given before the update are lost.

## Companion mod
The `PostEffectControl` client mod draws the effects. It contains the built-in effects itself; effects from resource packs must already be in the player's resources (installed by hand or delivered by ResourceControlPlugin). Players can switch effects off, cap their strength and hide flashing effects at any time, and the server cannot override this. By default the mod does not report the effects from a player's own resource packs; the player has to allow it.

Without the mod nothing is drawn, but the plugin still stores the effects and applies them when the player joins with the mod. Related settings: `settings.require-client-mod`, `settings.mod-check-timeout-seconds`, `settings.allow-pack-effects`. The mod needs version 2.0.0 or newer.

## Troubleshooting
| Problem | Solution |
|---|---|
| A player sees nothing | `/posteffectcontrol get <player>`: if the mod is not detected, the player must install it; if the state shows an error, the text says why. The player may also have switched effects off |
| A resource pack effect is not applied | The player must have the pack and must allow pack effects in the mod. Bind a pack in `resource-packs` to have it delivered through ResourceControlPlugin |
| `give` says the effect is not available for the player | The client did not report that effect; check the pack and that pack effects are allowed |
| An effect is too weak or hidden | The player may have set a lower maximum strength or hidden flashing effects such as `glitch` |
| Nothing changes after editing a file by hand | Run `/posteffectcontrol reload` |
| Players are not kicked without the mod | `settings.require-client-mod` is `false` by default; set it to `true` |
| Mod and plugin do not work together | Plugin 2.x needs mod 2.x; install matching versions |

## License
All rights reserved.

## Русский
Paper-плагин, который на заданное время накладывает на экран отдельных игроков эффекты (заморозка, размытие, глитч, виньетка и другие) командами или из других плагинов.

### Возможности
- 12 встроенных эффектов: freeze, blur, grayscale, vignette, wobble, glitch, heartbeat и другие
- Пресеты: несколько эффектов под одним именем (в `config.yml`)
- Эффекты из ресурспаков со своими шейдерами и параметрами
- Интенсивность, цвет, плавное появление и затухание, параметры эффекта для каждой выдачи
- Длительность до 31 дня или навсегда; эффекты переживают перезапуск
- Приоритеты слоёв определяют, какой эффект рисуется сверху
- Необязательная автоматическая выдача ресурспаков через ResourceControlPlugin
- Необязательный кик игроков без клиентского мода
- Сообщения на русском и английском, API для других плагинов

### Требования и установка
Paper 1.21.11, Java 21. Чтобы видеть эффекты, игрокам нужен клиентский мод `PostEffectControl`. Положите `PostEffectControlPlugin-<версия>.jar` в `plugins`, запустите сервер и выдайте эффект: `/posteffectcontrol give <игрок> freeze 30s`.

### Команды и права
Корневая команда `/posteffectcontrol` (алиасы `/posteffect`, `/postfx`). Названия команд, прав и ключей конфига не переводятся.
- `posteffectcontrol.give`: `give`, `remove`, `clear`;
- `posteffectcontrol.view`: `get`, `list`, `info`;
- `posteffectcontrol.reload`: `reload`;
- `posteffectcontrol.admin`: всё перечисленное, по умолчанию у операторов;
- `posteffectcontrol.bypass`: игрока не кикают за отсутствие мода.

Длительность: `30`, `30s`, `5m`, `1h30m`, `500ms`, `inf`. Опции `give`: `intensity=`, `color=`, `fadein=`, `fadeout=`, `fade=`, `p0=`..`p7=` и параметры по имени (см. `info`).

### Настройки
Значения по умолчанию: `settings.language: auto`, `settings.require-client-mod: false`, `settings.mod-check-timeout-seconds: 10`, `settings.default-duration-seconds: 30` (0 — навсегда), `settings.default-fade-in-ms: 600`, `settings.default-fade-out-ms: 800`, `settings.allow-pack-effects: true`, `settings.resourcecontrol-integration: true`, `settings.max-layers-per-player: 12`. Приоритеты слоёв (`priorities`) — от -1000 до 1000, большее число рисуется позже, то есть выше. Привязки паков (`resource-packs`) и пресеты (`presets`) описаны в таблице и примере выше.

### Данные
В `plugins/PostEffectControlPlugin/` лежат `config.yml` и `effects.yml` (выданные эффекты, включая офлайн-игроков). Для резервной копии скопируйте файлы: они пишутся атомарно. Для сброса остановите сервер, удалите `effects.yml` и запустите сервер. Данные версии 1.x не читаются, выданные до обновления эффекты будут потеряны.

### Парный мод
Клиентский мод `PostEffectControl` рисует эффекты. Встроенные эффекты уже в моде; эффекты из ресурспаков должны быть в ресурсах игрока (установлены вручную или доставлены через ResourceControlPlugin). Игрок в любой момент может выключить эффекты, ограничить их силу и скрыть мигающие, сервер этого обойти не может. По умолчанию мод не сообщает серверу эффекты из ресурспаков игрока: игрок должен разрешить это сам. Нужен мод версии 2.0.0 или новее.

### Решение проблем
- Игрок ничего не видит: `/posteffectcontrol get <игрок>`. Мод может быть не установлен или выключен игроком, текст ошибки в статусе подскажет причину.
- Эффект из ресурспака не применяется: у игрока должен быть пак, и он должен разрешить эффекты из паков в моде. Привяжите пак в `resource-packs`, чтобы он выдавался через ResourceControlPlugin.
- Правки файлов вручную применяются командой `/posteffectcontrol reload`.
- Кик без мода выключен по умолчанию: включите `settings.require-client-mod: true`.
