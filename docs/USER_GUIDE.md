# User guide

This page is for people running Nestlin for the first time or configuring an existing installation.

## What Nestlin is

Nestlin is a from-scratch Nintendo Entertainment System emulator written in Kotlin. It implements the 6502 CPU, 2C02 PPU, 2A03 APU, cartridge mappers, input, save states, battery-backed save RAM, and NTSC/PAL timing in this repository. It is a personal learning project, not a production compatibility promise.

The compatibility source of truth is [`MAPPER_SUPPORT.md`](../MAPPER_SUPPORT.md). A mapper being listed means that its cartridge logic exists; it does not mean every game using that board is fully playable. Mapper 5 is explicitly a stub, and game-level compatibility still needs a tested ROM and a reproducible result.

## Download a release

Download the portable bundle matching your OS and CPU from [GitHub Releases](https://github.com/alondero/nestlin/releases). Extract the complete archive, then open `Nestlin.exe` (Windows), `Nestlin/bin/Nestlin` (Linux), or `Nestlin.app` (macOS). Java is bundled; the separate JAR requires Java 21. Supply your own ROM. See [release validation and platform caveats](RELEASING.md).

## Requirements

- JDK 21. The Gradle toolchain is pinned to Java 21.
- A desktop display server for the JavaFX application.
- A legally obtained NES ROM in iNES or NES 2.0 format. Nestlin does not distribute commercial ROMs.
- Optional: a JInput-supported gamepad.

## Launching a game

From the repository root:

```bash
./gradlew run --args="path/to/game.nes"
```

Windows:

```bat
gradlew.bat run --args="path\\to\\game.nes"
```

The convenience wrappers `nestlin.sh` and `nestlin.bat` build and launch the emulator. A built fat JAR can also be run directly:

```bash
java -jar build/libs/nestlin-all.jar path/to/game.nes
```

Supported input files are `.nes` files with iNES or NES 2.0 headers and single-ROM `.7z` archives.

Useful launch flags:

| Flag | Effect |
| --- | --- |
| `--debug` | Print verbose CPU instruction logging. |
| `--region=ntsc` or `--region=pal` | Override automatic region detection. |
| `--no-audio` | Disable audio output. |

## Controls

| Action | Default |
| --- | --- |
| NES A / B | `Z` / `X` |
| Select / Start | `Space` / `Enter` |
| D-pad | Arrow keys |
| Quick save / load | `F5` / `F8` |
| Pause | `Ctrl+P` |
| Toggle 60 FPS throttle | `Ctrl+T` |
| Fast-forward while held | `Tab` |
| Rewind while held | `Backspace` |
| Screenshot | `S` |
| Fullscreen | `F11` |

Keyboard and gamepad bindings are stored in `~/.config/nestlin/input.json` and the default file is created on first run. The exact path follows the host user's home directory; do not commit this file.


## Movie recording and replay

The **Movie** menu records and plays text `.fm2` input logs. **Start Recording From Current State** embeds the current emulator snapshot in the FM2 `savestate` header, so the resulting movie can start near the bug being reproduced. **Start Recording From Power-On** reloads the game and records a conventional cold-boot movie without that header. **Play Movie...** honours the embedded snapshot when one is present; otherwise it starts from power-on.

The FM2 `savestate` payload is a Base64-encoded Nestlin `.nstl` snapshot, not an FCEUX savestate. It is intended for Nestlin-to-Nestlin bug reproduction and requires the same ROM dump named by the movie. Snapshot anchors include CPU, PPU, APU, input-device, cartridge RAM, and mapper state, but not RetroAchievements runtime progress. They can make `.fm2` files much larger than input-only movies. Movie playback is a read-only reproduction workflow for battery-backed save RAM: when playback stops, Nestlin restores the cartridge RAM that was present before the movie started.

## Saves and files

- Quick save states use `.nstl` files under `savestates/` by default.
- Battery-backed cartridge RAM uses `.sav` files under `saves/`.
- Screenshots are written under `screenshots/`.
- These generated files are ignored by Git. Copy them elsewhere before deleting a checkout.

Save states are emulator snapshots, not interchangeable with another emulator's save-state format. As of 2026-12-20, development builds write `.nstl` format version 15 and read versions 4 through 15; older Nestlin builds cannot necessarily read newer snapshots. Version 13 or older snapshots that were captured in the middle of the legacy incorrect `$D3`/`$E3` opcode microsequence are rejected rather than resumed at the wrong address; rejecting one leaves the running machine state unchanged. Battery-backed `.sav` behavior is intended to be compatible with common NES emulator layouts, but a backup is recommended before testing an unfamiliar dump.

## Cheats

After loading a game, open **Emulation > Cheats...**, paste one code per line,
and click **Apply**. Enable checkboxes and Remove controls manage the list;
Cancel discards edits. Nestlin accepts NES Game Genie, raw NES address/value,
Famicom Pro Action Rocky and the explicitly labelled legacy FCEUX NES Pro Action
Replay format. GameShark/Action Replay encodings for other consoles are unsupported.
The [cheat-code guide](CHEATS.md) lists exact formats and limitations.

Cheats are kept for the current game session, survive resets, and are cleared
when a game is loaded or Nestlin closes. They are not saved to disk or embedded
in save states. Changing codes clears rewind history. The editor pauses
emulation while open and is disabled during movie recording/playback.

**Hard Reset** boots the current game again and preserves its cheats. It also
works for ROMs loaded from bytes without an on-disk file. File-backed games are
reloaded from disk; byte-loaded games use the current cartridge image.

## RetroAchievements

RetroAchievements is optional, softcore-only, and disabled when its native capability is unavailable. The default build does not require a network connection; sign-in and achievement services are described in [`RA_INTEGRATION.md`](../RA_INTEGRATION.md). The native library may be built locally or fetched as a release asset when building an `uberJar`. The emulator falls back to a no-op service when that library is absent.

Do not include RetroAchievements credentials, tokens, or private account data in bug reports. For the manual acceptance flow, see [`docs/MANUAL_RA_ACCEPTANCE.md`](MANUAL_RA_ACCEPTANCE.md).

## ROM and support policy

Nestlin does not provide copyrighted ROMs, BIOS files, or download links. A useful compatibility report identifies the exact dump without uploading it: filename, mapper/submapper, region, CRC32 or another checksum, Nestlin version/commit, and the first reproducible symptom. See the [issue templates](../.github/ISSUE_TEMPLATE/) and [troubleshooting guide](TROUBLESHOOTING.md).
