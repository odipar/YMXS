# YMXS command guide

See [the spreadsheet example](../README.md#change-where-the-music-loops).
For command details see [checking](#6-ymxs-check),
[CSV conversion](#7-ymxs-json-to-csv-and-ymxs-csv-to-json),
[merging](#8-ymxs-merge), [YM import](#9-ym-to-ymxs) and
[pipes](#10-the-pipe). See section 11 for Java and Go, 12 for releases,
13 for WebAssembly.

---

## 1. Definitions

**1.1** Each *tool* reads standard input, writes standard output
and sends diagnostics to standard error.

**1.2** An *invocation* runs one tool with arguments and input and
returns an exit code (3.6).

**1.3** End each diagnostic *line* with LF. Prefix it with the tool
name and `: `, except error continuations (4.1). `bin/run` uses
`run: ` (11.2).

**1.4** A *progress line* reports counts (6 to 9). Use singular
only for 1 (`0 rows`, `1 row`, `2 rows`).

**1.5** An *error* ends the invocation (3.6).

**1.6** A *warning* reports a writer rule violation ([SPEC.md](SPEC.md)
6) without changing output.

**1.7** Read and write *text* as UTF-8 in every locale. Input that is
not UTF-8 is an error (json.md 8.1, csv.md 5.1). For a CSV file from a
spreadsheet choose the UTF-8 format on saving. Count UTF-16 code units,
two per character outside the Basic Multilingual Plane.

---

## 2. The five tools

**2.1** For each tool, `bin/<tool>` runs the Java class below.
Build the Go executable from `go/cmd/<tool>` (11.3).

| Tool | Input | Output | Java class |
|---|---|---|---|
| `ym-to-ymxs` | [YM dump](ym.md), bare or LHA | Single-tune [JSON](json.md) multi | `org.ymxs.ym.Main` |
| `ymxs-check` | JSON | Original text | `org.ymxs.tool.Checking` |
| `ymxs-json-to-csv` | JSON | [CSV](csv.md) | `org.ymxs.tool.ToCsv` |
| `ymxs-csv-to-json` | CSV | JSON | `org.ymxs.tool.ToJson` |
| `ymxs-merge` | Consecutive JSON multis | One JSON multi | `org.ymxs.tool.Merge` |

**2.2** Another Go program can run a tool. Remove the dashes from its
name for the package under `go/cli` (`ymxsmerge` for `ymxs-merge`).
`Main()` reads `os.Args` and the standard streams and ends the program
with the exit code (3.6).

---

## 3. An invocation

The [YMXR package][ymxr] includes the same five tools.

[ymxr]: https://github.com/odipar/YMXR/blob/main/doc/tools.md#ymxs-tools

**3.1 Arguments.** Check for help first (3.8). Then remove every
`-silent`. Only `ym-to-ymxs` accepts other flags (`-r`, `-rROW`, 9.2).

**3.2 Invalid arguments.** Before reading input, exit 2 with the
diagnostic in 9.2 for `ym-to-ymxs` or this line for any other tool.

    <tool>: <tool> reads its input on standard input and writes it on standard output. Its flags are -silent and -help.

**3.3 `-silent`.** Suppress progress. Keep warnings and errors.

**3.4 Read** all input before writing to either stream. On failure
report `cannot read standard input: ` followed by the failure message.

**3.5 Write** output once. On failure report
`cannot write standard output`.

**3.6 Exit codes.**

| Code | Result |
|---|---|
| 0 | Output written and any warnings reported |
| 1 | Input error reported with empty standard output |
| 2 | Invalid call or failed read or write |

**3.7 Order.** Sections 6 to 9 specify when to report diagnostics
relative to output.

**3.8 `-help`.** If any argument is `-help`, `-h` or `--help`, write
`go/help/<tool>.txt` to standard output and exit 0. Leave standard
input and the other arguments unread.

---

## 4. The errors

**4.1 Report.** Follow 1.3 and 3.6. For 4.3 to 4.5, combine all
applicable lines of the error and prefix only the first.

    ymxs-check: tune 1: the tune has 4 rows and repeats to row 4
    tune 1: row 0: Timer A: the source has 2 rows and repeats to row 2

**4.2 Form.** Stop at the first form error (json.md 8.1, csv.md 5.1).
Apply 4.4 and 4.5 to older files before checking the structure.

**4.2.1 JSON** (json.md 7.1). Check `format`, `version`, `tunes`.
Per tune check row count, sources, transformations, register and sync
columns, timers A to D, title, composer, writer, author, comments, rate
and repeat.

**4.2.2 CSV** (csv.md 4.1). Split blocks and check `multi`. Per tune,
read non-timer blocks then timer blocks in file order within each
group, then tune metadata, rate and repeat.

**4.3 Structure.** After all tunes report every SPEC.md 1.11 error
in 1.12 order (json.md 8.3, csv.md 5.3). Prefix tune lines with
`tune N: ` starting at 1.

**4.4 Unstarted sources.** Through version 12 report unused JSON
`sources` entries or CSV `source` blocks in file order. Skip entries
equal to a used source (json.md 6.9).

**4.5 Unused transformations.** In versions 7 to 12, after 4.4 report
transformations absent from all starts and remaps in file order.
Skip entries equal to a used transformation (json.md 6.9).
Versions 13 to 15 retain unused sources and transformations. Emit
an empty list as `"transformations": []` in JSON and omit CSV
`transformation` blocks.

---

## 5. The warnings

**5.1 Report.** Except on import (9.5), report one line per finding
in tune order, even with `-silent`. For multiple tunes insert
`tune N: ` after `warning: `.

    <tool>: warning: <finding>

**5.2 The check.** After validation (4.3), use the order in SPEC.md 6.3
and messages in 6.5.

**5.3** First two of six warnings for `doc/tunes/warnings.json`
(SPEC.md 6.6)

```
ymxs-check: warning: row 2: Timer B starts on R8, where Timer A runs: rule 2 leaves the order of two timers writing one register to the writer
ymxs-check: warning: row 6: Timer C stops an effect this timer has not started
```

---

## 6. ymxs-check

**6.1** Validate the first JSON value (json.md 7.1, section 4 above).

**6.2** Emit the complete input text (1.7), including unparsed suffixes.
For consecutive JSON values use [`ymxs-merge`](#8-ymxs-merge) to
check every multi.

**6.3** After output report totals (6.4), warnings (5), then the
warning count (6.5).

**6.4** Progress line `N tunes, R rows, S sources`. Sum rows and
listed sources across tunes, including unused sources in versions
13 to 15.

**6.5** Final progress line `W warnings` or, for zero,
`every rule of SPEC.md 6 is satisfied`.

For `doc/tunes/two-tunes.json`

```
ymxs-check: 2 tunes, 2098 rows, 4 sources
ymxs-check: every rule of SPEC.md 6 is satisfied
```

For `doc/conformance/tunes/one-row.json`

```
ymxs-check: 1 tune, 1 row, 0 sources
ymxs-check: every rule of SPEC.md 6 is satisfied
```

---

## 7. ymxs-json-to-csv and ymxs-csv-to-json

**7.1** Validate (4.3), then convert the multi (section 2).

**7.2** Report warnings before output and progress afterwards.
In `N tunes, R rows, C characters in and D out`, use 6.4 for N and R
and 1.7 for input length C and output length D.

For `doc/tunes/example.json` and `doc/tunes/example.csv`

```
ymxs-json-to-csv: 1 tune, 4 rows, 821 characters in and 511 out
ymxs-csv-to-json: 1 tune, 4 rows, 511 characters in and 821 out
```

**7.3** A round trip preserves the decoded multi. For files emitted
by the same converter pair it also preserves the bytes (csv.md 7.2).
With the [0.17.0 tools][release], the version 13 RhYMe export of
[*Hydrophobic Sealant*](tunes/hydrophobic.ymxs) becomes version 15
on the first conversion to CSV. It stays at 15 on return to JSON.

[release]: https://github.com/odipar/YMXS/releases/tag/v0.17.0

**7.4** Before warnings, reject LF or CR in title, author, composer,
writer, source name or transformation name, and CR in the comments
(exit 1, empty output).

    ymxs-json-to-csv: a value with a line feed or a carriage return in it, which this form cannot write: <value>

Escape `<value>` as in csv.md 5.4.

---

## 8. ymxs-merge

**8.1** Check each successive JSON multi as in `ymxs-check`. Allow
optional whitespace between values. Stop at the first error. On parse
failure Java adds a location line (11.5) from ` at [Source: ` to
`; line: L, column: C]` at the parser position. `ymxs-check` omits it.

**8.2** Emit one JSON multi in input tune order.

**8.3** For zero values exit 1 with `no tune to merge: a multi is one
tune at least`. An empty multi is a structure error (4.3).

**8.4** Report warnings for the merged multi (5) before output, then
`N files with T tunes` after output. Count each JSON value as a file.

```
ymxs-merge: 2 files with 2 tunes
```

**8.5** Invalid trailing JSON triggers `this is not JSON: ` (8.1),
exit 1 and empty output.

---

## 9. ym-to-ymxs

**9.1** Import YM3!, YM3b, YM5! or YM6! using the
[JSON write version](SPEC.md#the-ymxs-format) (json.md 2.4).
Start with empty mappings (SPEC.md 3.6.3). Omit retained timer
fields (ym.md 8.4). See [import errors][errors].

[errors]: ym.md#3-what-is-an-error-of-a-dump

**9.2 Repeat flags.** Use `-r` to play once or `-rROW` to repeat at a
row in the dump. With neither, use the repeat row from ym.md 8.3. An
option overrides the loop frame of the dump, valid or not.

Parse ROW as signed 32-bit decimal (optional `+` or `-`, then digits
`0` to `9`). Require 0 to 2,147,483,647. Before reading input, check the
arguments in order and exit 2 at the first error, with one of these
lines.

- An invalid row X.
- A repeat option Y after the repeat option X, equal or not.
- An unknown flag X.

    ym-to-ymxs: X is not a row number
    ym-to-ymxs: X and Y are two repeat options, and one is the most
    ym-to-ymxs: ym-to-ymxs reads a dump on standard input and writes JSON on standard output. Its flags are -rROW, -r, -silent and -help, and "X" is none of them.

**9.3 ROW bounds.** Rows start at 0 (SPEC.md 1.4). Negative numbers
fail 9.2. For F frames, `-r` writes `"repeat": null`. After reading the
dump, a ROW ≥ F is an invalid call. Exit 2 with empty standard output.
An error of the dump (ym.md 3) comes first.

    ym-to-ymxs: row <ROW> is outside the dump, whose rows are 0 to <F - 1>

**9.4 Progress after output.**

    <format> "<name>" by "<author>", <R> rows at <H> Hz, <S> sources, timers [<timers>]

| Field | Value |
|---|---|
| `<format>` | `YM3!`, `YM3b`, `YM5!` or `YM6!` |
| `<name>`, `<author>` | Unchanged dump metadata, both empty for YM3 (ym.md 2.6) |
| R | Row count |
| H | Frame rate |
| S | Number of sources started by the rows |
| `<timers>` | Timers that start sources, in A to D order, separated by `, `. An empty list appears as `[]`. |

Append these clauses in order, the first three only for positive counts
N (ym.md 9), the last only without a repeat option and for a loop frame
L past the last row (ym.md 8.3).

- `, N slots this does not read`
- `, N frames a recording kept a square wave off its voice`
- `, N recordings cut at the row the tune repeats to`
- `, loop frame L is past the last row and the tune repeats to row 0`

```
ym-to-ymxs: YM5! "Circus Attractions #2" by "Mad Max", 4 rows at 50 Hz, 0 sources, timers []
```

**9.5** Import skips validation and warnings. For example, it emits
rates above 125,000 ticks per second. `ymxs-check` rejects them
(SPEC.md 3.3.4).

---

## 10. The pipe

**10.1** Pipe standard output to the next tool. From the repository
root, check Steen's [*Hydrophobic Sealant*](tunes/hydrophobic.ymxs)
and convert the original JSON to CSV. Diagnostics go to the terminal.

```bash
bin/ymxs-check < doc/tunes/hydrophobic.ymxs | bin/ymxs-json-to-csv > tune.csv
```

**10.2** On input error, the next tool receives zero bytes. The shell
sets pipeline status. For empty input the diagnostics are

- `ymxs-check` and `ymxs-json-to-csv` report `this is not JSON: EOF`.
- `ymxs-csv-to-json` reports `the first table is not "### multi"`.
- `ymxs-merge` reports `no tune to merge: a multi is one tune at least`.
- `ym-to-ymxs` reports `a header field declares 4 bytes and 0 are left`.

**10.3** To save both versions in one YMXS file after
[editing the loop](../README.md#change-where-the-music-loops),
concatenate the inputs in playback order (8.1).

```bash
cat doc/tunes/hydrophobic.ymxs loop.ymxs | bin/ymxs-merge > set.ymxs
```

---

## 11. The two trees

**11.1** Java sources are in
[`src/main/java/org/ymxs/`](../src/main/java/org/ymxs)
and Go sources in [`go/`](../go). See 11.5 for exceptions to json.md
and csv.md.

**11.2 Java.** Use Maven and Java 23 ([pom.xml](../pom.xml)).
Each `bin/<tool>` passes its class (2.1) and arguments to
[`bin/run`](../bin/run). For example, [`bin/ymxs-check`](../bin/ymxs-check)
runs `org.ymxs.tool.Checking` with all supplied arguments.

Rebuild if `target/classes/.built` or `target/classpath.txt` is absent
or if `pom.xml`, any Java source or any help text (3.8) is newer than
`.built`.

1. Create `target/.building` to lock the build. Retry each second for
   180 seconds, then exit 2 with
   `run: a build has held <lock> for three minutes`.
2. Recheck under the lock. If needed, run `mvn -q compile`, write
   `target/classpath.txt` and update `.built`. Release the lock.
3. Run `java -ea` with `target/classes` and the saved classpath.

**11.3 Go.** Use the version in [go.mod](../go/go.mod). From `go/`,
`go build ./cmd/...` checks that all commands compile. Add
`-o ../dist/` before `./cmd/...` to save the standalone executables
([build example](../README.md#building)).

**11.4 Parity.** `ParityTest` compares Java and Go exit codes, output
bytes and standard error for each input below. It skips without Go.
The manual workflow `.github/workflows/test.yml` installs Go and runs
`bin/suite` (11.6).

### YM import

The [shared cases](../go/cases) of `ym-to-ymxs` pass in both trees and in
the module (13). They are in the Go module of a release, for another
distribution of the tool.

`ym-to-ymxs` cases for a dump of eight frames with loop frame 3 (9.2,
9.3).

| Flags | Result |
|---|---|
| None | Repeat at 3 |
| `-r` | Play once |
| `-r0`, `-r+2`, `-r7` | Repeat at ROW |
| `-r8`, `-r9`, `-r2147483647` | Exit 2, outside the dump |
| `-r2 -r`, `-r -r2`, `-r -r`, `-r2 -r2` | Exit 2, two repeat options |
| `-rx`, `-r -rx`, `-r2147483648`, `-r99999999999`, `-r-1`, `-r-2147483648` | Exit 2, not a row number |

- A loop frame of 4294967295 repeats at 0 and appears in the progress
  line. With `-r0` or `-r` the line leaves it out.
- One-frame YM3! reports `1 row`. A stored LHA member with its true
  size imports. Adding 14 to the size causes exit 1 and `LHA member
  is truncated` (ym.md 3.1).
- YM6! preserves `"`, `\` and a control character in the name, and
  author bytes above 127 (9.4). For 12 bytes starting with `a"\`
  and a control character, see the opening-byte report in ym.md 3.

### Help and unknown flags

For each tool compare `-help`, `-h` and `-zz --help` with the help text
(3.8), and `-helpful` with the line in 3.2 or 9.2.

### Files and round trips

Examples are in `doc/tunes/` and kit files in `doc/conformance/tunes/`.
Check with `ymxs-check`. A round trip uses `ymxs-json-to-csv` then
`ymxs-csv-to-json`. Merge with `ymxs-merge`.

| Case | Comparison |
|---|---|
| All JSON examples, kit `one-row.json`, version 3 tune | Check and round trip. One-row reports use `1 row`. |
| Concatenated `circus.json` and `digidrum.json` | Merge |
| `fade.json` and kit `transformations.json` | Check and compare each round trip with a single-file merge. Compare `fade.json` with original bytes. Also merge the pair. |
| Initial byte order mark on `example.json` or `example.csv` | Checking preserves the mark. Conversion and merging reproduce unmarked output (json.md 1.3, csv.md 1.2). |
| `example.csv` with mark, two extra commas per line and CRLF | Import matches original, also with a comma-only row for an unnamed play-once source (csv.md 1.2 to 1.4, 2.1). |
| Title with a character outside the Basic Multilingual Plane | Round trip counts two code units for that character (1.7). |
| `deferred.json`, R8 set on rows 5 and 6 | Rule 1 warns for the square until row 6 and the deferred start from row 6 (SPEC.md 6.3). |
| `deferred` in either form | Version 4 skips it. Versions 10 and 12 require it on starts. Omission fails in 12 (json.md 6.8). |
| `cut.json`, extra `Stop` before final cut change | Only the second `Stop` warns under rule 3. The timer remains idle after `Change` (SPEC.md 4.3, 6.5). |

### Invalid input

Default exit is 1. Field cases use `example.json` with `ymxs-check`
(json.md 8.1) or `example.csv` with `ymxs-csv-to-json` (csv.md 5.1).

| Input | Result |
|---|---|
| `not a file of any of these` | All five tools fail. Compare only output bytes and exit codes. |
| Merge JSON followed by `xyz` | Empty output, prefix `this is not JSON: ` |
| Either form, version 3 | Reject multi-value rows and targets above 13. |
| Either form, version 4 | `target 30, and version 4 reaches 0 to 24` |
| Title with the byte E9 alone | `this is not UTF-8: line L has the byte E9` from the four tools that read text |
| `rows` = 1,048,577 or 2,147,483,647 | `the tune has R rows, and a tune has 1 to 1048576` |
| `rows` = -1 or -2,147,483,648, also -1 without columns | Original R or `the tune has no rows: a clock reads one` |
| `cut.json` in either form | Initial cut past end, change ending before first or past end. SPEC.md 1.11 errors follow 1.12 order. Last case uses `start of row 0: `. |

| JSON input | Check |
|---|---|
| Source value `"x"`, `1.5` or `"x"` in a pair | `values` element |
| `version`, `rows`, `rate` or either `repeat` outside 32 bits, or either `repeat` = -1 | json.md 8.1 or SPEC.md 1.11 |
| Start source 5 without `target` | First field read (json.md 7.1 step 8, 8.2) |
| Root, tune or source replaced by number, array, `null` or text | First value read (json.md 8.2) |
| Writer containing LF | Convert to CSV and check 7.4 |

| CSV input | Check |
|---|---|
| `###,,` or `a,` with CRLF | LINE excludes CR |
| `value` = `x`, empty or 2147483648 | Whole-number error |
| Start with `timerReset` = `x` or `placeReset` = 0, change with `timerReset` = `yes` | Only 1 or empty allowed |
| `repeat` = `x` before `value` = `y` | Report the first bad cell |
| `count` or timer table name containing `"`, `\` or a control character | Preserve the cell or name |

### Transformations and widths

Version 7 unless marked. Coverage includes json.md 8.1, csv.md 5.1
and SPEC.md 1.11, including mapping changes checked against a later `Start`.

| JSON case | Result |
|---|---|
| `1e1`, `1.50`, `-0` | Preserve X verbatim. |
| Transformation name with LF or CR | CSV export escapes the name (7.4). |
| Version 6 without remap (6.8 in json.md) | Ignore `"x"` in an entry and `mapping`. Exit 0 (json.md 2.4). |
| 0 or 257 entries | `the transformation has E entries` plus entry errors. Skip mapped-value checks. |
| 1, 16, 255 or 256 entries | Valid sizes, values 0 to 255. Merging preserves two `half` tables of 16 and 256 entries (SPEC.md 3.6.2). |
| Reverse order from json.md 6.9, 300 in one table or values above 255 in both | Number order, prefix `transformation F, NAME: ` (SPEC.md 1.12) |
| Keys 0, 1, 20 in 16 entries, entry 0 = 40 and 1 = 300 | Entry 1 first. At start report key 20 above 15 before 0 mapped to 40. At change use row order. |
| Two named one-row sources of value 16 on R8 at rows 0 and 1, remap through 16 entries at row 2, restart first at row 3 | Key above 15 once per source. Prefixes `start of row 0: ` and `start of row 1: ` (SPEC.md 1.12). |

| CSV case | Result |
|---|---|
| Empty transformation name | `""`, byte-identical round trip (csv.md 2.5) |
| Arabic-Indic digits in `mapping` or `value` | Invalid (csv.md 1.7) |
| U+00A0 | Valid after a value. Between two `1` digits in `mapping` it separates two parts, invalid on `setR8` (csv.md 1.3, 3.10). |
| 16 `entry` rows | Valid, but `value` = 16 exceeds key 15. |
| 257 rows or absent block | `the transformation has E entries`, E = 257 or 0 (csv.md 3.12, SPEC.md 1.11) |
| Versions 6 and 4, `transformation` and `entry` alone or in either order, also `entry` alone with `x` | First unknown block as in 0.6.0 (csv.md 3.10, 4.1 step 5, 5.1) |
| Version 6 without either block | Ignore `mapping` = `x`. Exit 0 without remap. Remap fails on `shape` = 3 (csv.md 5.1). |

**Both forms**

- In `transformation F, NAME: ` and format errors, escape CR as `\r`
  in source and transformation names. JSON also escapes LF as `\n`,
  including the CSV export prefix. Each error occupies one line.
  CSV includes version 3 with that source name and a multi-value row.
- A one-value source on two registers or the reverse, with an invalid
  register on that row, reports only `a source of W values a row on
  setRn, which reads U` (SPEC.md 3.2.1). Transformation 2 on the first
  source or `count` = `x` on the second fails first (json.md 7.1 step 8,
  csv.md 4.1 step 6).
- Empty JSON `values` and absent or empty CSV `value` blocks on
  `setNoiseB` report `a source of 1 values a row on setNoiseB, which
  reads 2` (json.md 4.2, csv.md 3.6).

**11.5 Parser differences.** Invalid JSON produces `this is not JSON: `
and the parser message. For `ymxs-merge`, Java adds a location line.
Go prints one line (8.1).

An unpaired escape such as `\ud800` becomes a lone UTF-16 surrogate
in Java, encoded as `?` in UTF-8. Go reads U+FFFD. This affects standard
error and output from `ymxs-json-to-csv` and `ymxs-merge`.

**11.6 Full suite.** `bin/suite [maven argument ...]` requires Go and
Node on the path (exit 2). It writes `target/classpath.txt`, runs
`mvn test` and reports skipped tests (exit 1 for any skips). Bare
`mvn test` can pass with `PipeTest` and `ParityTest` skipped for lack of
that file, and `WasmTest` for lack of Go or Node.

---

## 12. A release

**12.1** `release/publish.sh` packages the five Go executables
(`.exe` on Windows) in `dist/release/ymxs-tools-<platform>-v<version>.zip`
for `win-x64`, `win-arm64`, `osx-x64`, `osx-arm64`, `linux-x64` and
`linux-arm64`. The seventh target, `wasm`, packages the module and the
files of `wasm/` (13).

**12.2** Pass the version as the sole argument. The default is the
first `<version>` in `pom.xml`.

**12.3** `OUT` replaces `dist`. `TARGETS` limits the targets to a
space-separated list. An unknown target causes exit 1 with
`publish: <target> is not a platform this builds`.

**12.4** [`release/manifest.sh`](../release/manifest.sh) writes archive
names, sizes, SHA256 hashes, contents and the source commit to
`dist/release/MANIFEST.txt`. For a matching macOS or Linux build
(x64 or arm64), run the packaged tools outside the repository on
`src/test/resources/packed.ym`. Import, check, convert to CSV and
back, then report JSON bytes. For a `wasm` build with Node on the path,
import and check with the module and report JSON bytes.

**12.5** See [release and Go module tags](RELEASES.md).

---

## 13. WebAssembly

**13.1 The module.** `ymxs.wasm` is `go/wasm` built with `GOOS=wasip1
GOARCH=wasm`, a WASI preview 1 command with the five tools. The first
argument is the name of the tool, and the rest are its arguments (3).
For any other first argument, or none, exit 2 with this line.

    ymxs: the first argument is the name of a tool: ym-to-ymxs, ymxs-check, ymxs-csv-to-json, ymxs-json-to-csv, ymxs-merge

**13.2 The files.** [`wasm/`](../wasm) has these files, and each script
reads the module from its directory.

| File | Use |
|---|---|
| `ymxs.js` | The library, an ES module for a page or Node (13.3) |
| `ymxs-worker.js` | The Web Worker `ymxs.js` starts in a page |
| `ymxs-wasi.js` | The WASI functions the module imports |
| `ymxs-node.mjs` | A command line under Node with the streams and exit code of the process |
| `package.json` | The name `ymxs`, for `npm install <directory>` |

**13.3 The library.** `run(tool, flags, input, options)` runs a tool
once. `input` is a string, a `Uint8Array`, an `ArrayBuffer` or an array
of byte values. Calls run one at a time in the order they are made. The
result is a `Promise` of these fields.

| Field | Value |
|---|---|
| `exitCode` | The exit code (3.6) |
| `output` | Standard output, a `Uint8Array` |
| `report` | Standard error, a string |

| Option | Use |
|---|---|
| `onReport` | Called with each line of standard error as the tool writes it |
| `signal` | An `AbortSignal`. The `Promise` rejects with an `AbortError`. A page stops the run in progress. Node stops a run before its start. |

**13.4 Parity.** `WasmTest` compares exit codes, output bytes and
standard error of the module under Node with those of the Go
executables. It covers the tunes in `doc/tunes`, `packed.ym`, help,
invalid input and invalid arguments. `src/test/js/ymxs.test.mjs` runs the
library as Node loads it, and as a page does with a thread for the Web
Worker.
