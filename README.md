<a id="ymxs---atari-st-tune-data"></a>

# YMXS - edit Atari ST music

YMXS is a file format for Atari ST music, with tools to check, convert and
merge its files. The **[RhYMe](https://rhyme.st/)** tracker exports it,
and you can edit a tune in a spreadsheet. This page makes a loop for a
title screen that way.

**AI wrote most of YMXS.** See [attribution](#attribution) and
[LICENSE](LICENSE).

## Getting started

The tools are part of [YMXR][all], which also makes the program for the
ST. If you have that, you have them already. For editing alone, unzip
[YMXS][tools] and add its folder to your `PATH`.

macOS blocks tools that a browser downloaded, because they are not signed
by a registered developer. Allow them once, in Terminal, with
`xattr -dr com.apple.quarantine FOLDER`, in which FOLDER is the folder of
the tools.

[player]: https://github.com/odipar/YMXR#converting-and-playing
[all]: https://github.com/odipar/YMXR/releases
[tools]: https://github.com/odipar/YMXS/releases
[song]: <https://raw.githubusercontent.com/odipar/YMXS/main/doc/tunes/hydrophobic.ymxs>

<a id="edit-loop"></a>

## Change where the music loops

1. Download Steen's [*Hydrophobic Sealant*][song] (`hydrophobic.ymxs`), a
   [RhYMe](https://rhyme.st/) export, and open a terminal in its folder.
   On Windows, use Command Prompt.
2. Convert the tune to CSV.

```bash
ymxs-json-to-csv < hydrophobic.ymxs > tune.csv
```

3. Open `tune.csv` in a spreadsheet and edit two cells under `### tune`.
   - Set `title` to `Sealant loop`, so that you can tell the two versions
     apart on the ST.
   - Enter `0` in the empty `repeat` cell to loop from the beginning. To
     skip an intro, enter the number of the row where the main theme
     starts. YMXR cannot pack every such loop. If it reports an effect
     that `runs in one pass and is idle in the other`, enter another row.
     In this tune 768 and 4032 work, for example.
4. Leave the headings and the other blocks as they are. Save as
   comma-separated text, in UTF-8. The separator must be a comma.
   LibreOffice has it in its export dialog, and Excel uses the list
   separator of the system.
5. Convert back to YMXS.

```bash
ymxs-csv-to-json < tune.csv | ymxs-check > loop.ymxs
```

For this tune the check reports seven warnings, which you can ignore. For
your music, read
[what they mean](doc/SPEC.md#6-the-rules-a-writer-satisfies). Then
[put both versions in one program, `SET.PRG`][player].

<a id="reading-and-playback"></a>

## How a tune works

The player reads one row of the tune in each **frame**, 50 times a second
in *Hydrophobic Sealant*. A row sets registers of the sound chip, and
starts or stops effects on the timers.

An effect writes to the chip between two frames. In the `timerA` block of
`tune.csv`, for example, row 1 starts source 1 (`square 15`) on the volume
register of voice A. From then on each interrupt of the timer, a **tick**,
writes 15 and 0 in turn. Row 3 switches to source 2.
[Why is row 2 missing?](doc/csv.md#8-the-example)

<details>
<summary>More examples and playback rules</summary>

<a id="writing-a-tune"></a>

| Task | Example | Rule |
|---|---|---|
| Play a sample after a square wave | [Drum](doc/tunes/digidrum.json) | [Sources](doc/SPEC.md#32-the-sources) |
| Wait for a source to finish | [Deferred start](doc/tunes/deferred.json) | [Deferred start](doc/SPEC.md#35-a-deferred-start) |
| Change volume without restarting | [Fade](doc/tunes/fade.json) | [Mappings](doc/SPEC.md#36-transformations-and-mappings) |
| Change pitch without restarting | [Vibrato](doc/tunes/vibrato.json) | [Notes and detunes](doc/json.md#10-the-example) |
| Loop part of a source | [Moving cut](doc/tunes/cut.json) | [Cuts](doc/cuts.md) |
| Read register values from the frame | [Copy](doc/conformance/tunes/copy-from-frame.json) | [Copy from frame](doc/SPEC.md#38-copy-from-frame) |
| Restart a square wave | [Sync](doc/conformance/tunes/sync.json) | [Square sync](doc/square-sync.md) |
| Share a timer with the host | [Claims](doc/conformance/tunes/claims.json) | [Frames](doc/SPEC.md#4-what-a-frame-does) |

The [command guide](doc/tools.md) has every tool. For a YM5 or YM6 file,
see [how its effects are converted](doc/ym.md) and
[where it loops](doc/tools.md#9-ym-to-ymxs).

</details>

<a id="implementing-a-player-or-a-reader"></a>

<details>
<summary>Implementing a reader or player</summary>

The [specification](doc/SPEC.md) defines a tune and its playback:
[what a frame does](doc/SPEC.md#4-what-a-frame-does) and
[what a tick does](doc/SPEC.md#5-what-a-tick-does). A tune is in a
[JSON](doc/json.md) or a [CSV](doc/csv.md) file, and a player can have a
binary format of another layout.

To test a player, write a
[record of each frame](doc/SPEC.md#7-what-a-recorder-reports) and compare
it with the [conformance kit](doc/conformance). The ticks are not in a
record, so test them separately.

</details>

<a id="building"></a>

<details>
<summary>Building the tools from source</summary>

The tools exist in Java and in Go, and both write the same files.

The [Java tools](src/main/java/org/ymxs) need Maven and the Java release
in [pom.xml](pom.xml). Run [`bin/suite`](doc/tools.md#11-the-two-trees) for
every test. `mvn test` alone skips the tests that compare the two.

The [Go tools](go), which are the released ones, need the Go version in
[go.mod](go/go.mod). This tests them, and builds them in `dist/`.

```bash
(cd go && go test ./... && go build -o ../dist/ ./cmd/...)
```

For a web page or Node there is a [WebAssembly module](wasm/README.md).
Another Go project can use the packages, at the
[release tag](doc/RELEASES.md) of the tools you have:

```bash
go get github.com/odipar/ymxs/go@v0.19.3
```

Which files a release reads is under
[file compatibility](doc/RELEASES.md#file-compatibility).

</details>

## License

You may implement [SPEC.md](doc/SPEC.md) independently or use the
structure, tools and tests in `src/`, `go/` and `wasm/` on any platform,
including in commercial releases. Your project can have a copy of the
[conformance kit](doc/conformance). In each case, acknowledge YMXS in your
documentation (condition 2). See [LICENSE](LICENSE) for the full terms and
the notices of the LHA depacker and the Go runtime.

## Attribution

YMXS, its specification, its tools and its tests are © 2026 Robbert van
Dalen. Claude (Anthropic's Claude Code) wrote the structure, the two
trees of tools, the tests and most of the documents, under Robbert van
Dalen's direction: he requested, read and merged every change.

The YM3, YM5 and YM6 register-dump formats are by Arnaud Carré
(Leonard/Oxygene); `ym-to-ymxs` reads them, and its LHA depacker is a
port of the LZH code of his ST-Sound library, itself based on LZH code by
Haruhiko Okumura (1991) and Kerwin F. Medina (1996).
