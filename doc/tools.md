# YMXS command guide

Five command line tools import, check, convert and merge YMXS files.

| Task | Tool | Section |
|---|---|---|
| Import a YM dump | `ym-to-ymxs` | [9](#9-ym-to-ymxs) |
| Check a tune | `ymxs-check` | [6](#6-ymxs-check) |
| [Edit a tune in a spreadsheet](../README.md#change-where-the-music-loops) | `ymxs-json-to-csv`, `ymxs-csv-to-json` | [7](#7-ymxs-json-to-csv-and-ymxs-csv-to-json) |
| Put several tunes in one file | `ymxs-merge` | [8](#8-ymxs-merge) |
| Run one tool after another | All five | [10](#10-the-pipe) |
| Run the tools in a web page | `ymxs.wasm` | [13](#13-webassembly) |

Sections 1 to 5 describe what the tools have in common: their arguments,
exit codes, errors and warnings. Sections 11 and 12 are for building and
releasing the tools.

---

## 1. Definitions

**1.1** A *tool* reads standard input, writes its result to standard
output, and reports on standard error.

**1.2** An *invocation* is one run of a tool, with its arguments and its
input. It returns an exit code (3.6).

**1.3** A *line* on standard error starts with the name of the tool and
`: `, and ends with LF. In an error of several lines only the first has
the name (4.1). `bin/run` reports under the name `run` (11.2). The name
and the author of a dump can have line feeds, and the progress line has
them unchanged (9.4).

**1.4** A *progress line* reports counts of what the tool read and wrote
(6 to 9). Only a count of 1 is singular: `0 rows`, `1 row`, `2 rows`.

**1.5** An *error* ends the invocation (3.6).

**1.6** A *warning* reports a tune that is valid, but breaks a rule for
writers ([SPEC.md](SPEC.md) 6). The output is the same as without the
warning.

**1.7** *Text* is UTF-8, in every locale. Input that is not UTF-8 is an
error (json.md 8.1, csv.md 5.1), so choose the UTF-8 format when you save
a CSV file in a spreadsheet. The length of a text is counted in UTF-16
code units: two for a character outside the Basic Multilingual Plane, one
for any other.

---

## 2. The five tools

**2.1** `bin/<tool>` runs the Java class in this table. The same tool in
Go is built from `go/cmd/<tool>` (11.3).

| Tool | Input | Output | Java class |
|---|---|---|---|
| `ym-to-ymxs` | [YM dump](ym.md), bare or LHA | Single-tune [JSON](json.md) multi | `org.ymxs.ym.Main` |
| `ymxs-check` | JSON | Original text, or with `-unheard` the filtered JSON | `org.ymxs.tool.Checking` |
| `ymxs-json-to-csv` | JSON | [CSV](csv.md) | `org.ymxs.tool.ToCsv` |
| `ymxs-csv-to-json` | CSV | JSON | `org.ymxs.tool.ToJson` |
| `ymxs-merge` | Consecutive JSON multis | One JSON multi | `org.ymxs.tool.Merge` |

A *multi* is a file of one or more tunes. The [YMXR package][ymxr]
includes the same five tools.

[ymxr]: https://github.com/odipar/YMXR/blob/main/doc/tools.md#ymxs-tools

**2.2** Another Go program can run a tool too. The package is the name of
the tool without its dashes, under `go/cli`: `ymxsmerge` for
`ymxs-merge`. Its `Main()` reads `os.Args` and the standard streams, and
ends the program with the exit code (3.6).

---

## 3. An invocation

**3.1 Arguments.** Every tool has the flags `-help` and `-version` (3.8)
and `-silent` (3.3). `ym-to-ymxs` also has `-r` and `-rROW` (9.2), and
the other four have `-unheard` (3.9).

**3.2 Invalid arguments.** For any other argument a tool exits with 2
before it reads its input. `ym-to-ymxs` reports one of the lines in 9.2,
and each other tool reports this line.

    <tool>: <tool> reads its input on standard input and writes it on standard output. Its flags are -unheard, -silent, -help and -version.

**3.3 `-silent`** leaves out the progress lines. Warnings and errors are
still reported.

**3.4 Reading.** A tool reads all of its input before it writes to either
stream. Where that fails, it reports `cannot read standard input: ` and
the message of the failure.

**3.5 Writing.** A tool writes its output in one piece. Where that fails,
it reports `cannot write standard output`.

**3.6 Exit codes.**

| Code | Result |
|---|---|
| 0 | The output is written, and any warnings are reported |
| 1 | The input has an error, which is reported. Standard output is empty |
| 2 | An argument is invalid, or reading or writing failed |

**3.7 Order.** Sections 6 to 9 describe which lines a tool reports before
its output and which after it.

**3.8 `-help`.** With `-help`, `-h` or `--help` among its arguments, a
tool writes `go/help/<tool>.txt` to standard output and exits with 0. It
ignores its other arguments and its input. The word `VERSION` in the link
of the file is replaced by the release, so the link is to this document in
that release.

With `-version` or `--version` it writes its name and the release in
`go/help/version.txt`, such as `ymxs-check 1.0.0`, in the same way. With
both flags it writes the help.

**3.9 `-unheard`** leaves out the periods that rows set while the tone or
the noise is silent (SPEC.md 6.2, rule 5). The first row after a silence
sets the period, where it has changed. So each row in which the tone or
the noise is heard has the same period as before, in every pass of the
tune. The import of a dump leaves these periods out without a flag (ym.md
6.6).

The tool filters the tunes after the check for errors (4). Its output,
totals and warnings are those of the filtered tunes. A progress line
before the warnings has the number of values that it left out.

    <tool>: N period values of silent voices left out

Some values stay, and the check can still report them.

- The filter changes rows and leaves effects as they are (rule 5(d)).
- The last value of a silence stays where an effect runs on the period
  after it. With copy from frame it stays also where the next row sets the
  period, because the first tick comes after that row (SPEC.md 3.8.3). It
  also stays before the repeat row, where the first pass reaches that row
  with another period than the later ones.
- An effect with a `Change` counts as heard up to its `Stop` or the next
  start, because its end can come after the estimate (SPEC.md 6.4). So does
  an effect that starts without `timerReset` where no `Stop` ended the
  effect before it.
- A deferred start that another one replaces can have begun before that
  row. Both of them, and the effect before them, count as heard up to the
  `Stop` or the next start that is not deferred.

---

## 4. The errors

**4.1 Report.** A tool reports an error and exits with 1 (1.3, 3.6). The
errors of 4.3 are reported together, one a line, and so are those of 4.4
and 4.5 in one tune. Only the first line has the name of the tool.

    ymxs-check: tune 1: the tune has 4 rows and repeats to row 4
    tune 1: row 0: Timer A: the source has 2 rows and repeats to row 2

**4.2 Form.** An error in the JSON or the CSV itself (json.md 8.1, csv.md
5.1) ends the check, so only the first is reported. In an older file each
tune is also checked for 4.4 and 4.5 before the next tune is read, and the
first tune with such an error ends the check.

**4.2.1 JSON** is checked in this order (json.md 7.1): `format`,
`version`, `tunes`. Then for each tune: the row count, the sources, the
transformations, the scales, the detunes, the register and sync columns,
timers A to D, the title, composer, writer, author and comments, the rate
and the repeat row.

**4.2.2 CSV** is checked in this order (csv.md 4.1): the split into
blocks, then `multi`. Then for each tune: the blocks other than timer
blocks, the timer blocks, both in file order, and then the metadata, the
rate and the repeat row.

**4.3 Structure.** Once every tune is read, the tool reports every error
of SPEC.md 1.11, in the order of SPEC.md 1.12 (json.md 8.3, csv.md 5.3).
The line of an error in a tune starts with `tune N: `, and the first tune
is 1.

**4.4 Unstarted sources.** Up to version 12, a source in the JSON
`sources` list or in a CSV `source` block that no row starts is an error.
The errors are in file order. A source equal to one that is started is
allowed (json.md 6.9).

**4.5 Unused transformations.** In versions 7 to 12, a transformation
that no start and no remap uses is an error too, reported after those of
4.4 and in file order. A transformation equal to a used one is allowed
(json.md 6.9). From version 13 on, unused sources and transformations are
valid and are kept, and so are unused detunes. An empty list of
transformations is `"transformations": []` in JSON, and in CSV its blocks
are left out.

---

## 5. The warnings

**5.1 Report.** Each warning is one line, in the order of the tunes, and
`-silent` keeps them. With several tunes, `tune N: ` comes after
`warning: `. The import of a dump reports no warnings (9.5).

    <tool>: warning: <finding>

**5.2 The check** comes after the errors (4.3). SPEC.md 6.3 defines the
order of the warnings, and SPEC.md 6.5 their messages.

**5.3** For example, these are the first two of the seven warnings for
`doc/tunes/warnings.json` (SPEC.md 6.6).

```
ymxs-check: warning: row 2: Timer B starts on R8, where Timer A runs: rule 2 leaves the order of two timers writing one register to the writer
ymxs-check: warning: row 6: Timer C stops an effect this timer has not started
```

---

## 6. ymxs-check

**6.1** `ymxs-check` checks a JSON multi for errors (4) and warnings (5),
and writes its input on unchanged. With `-unheard` (3.9) it writes the
filtered multi, in the version of json.md 2.1.

**6.2** It checks the first JSON value of the input only. Text after that
value is written on unread, so check a file of several multis with
[`ymxs-merge`](#8-ymxs-merge). With `-unheard` the output is the first
value alone.

**6.3** After the output it reports the totals (6.4), the warnings (5) and
the number of warnings (6.5).

**6.4** The totals are `N tunes, R rows, S sources`, for all tunes
together. S counts the sources in the lists, and so includes the unused
sources of versions 13 to 17.

**6.5** The last line is `W warnings`, or `every rule of SPEC.md 6 is
satisfied` where there are none.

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

**7.1** These two tools check a multi for errors (4) and convert it to the
other form.

**7.2** They report warnings before the output and one progress line after
it: `N tunes, R rows, C characters in and D out`. N and R are the totals
of 6.4, and C and D the lengths of the input and the output (1.7).

For `doc/tunes/example.json` and `doc/tunes/example.csv`

```
ymxs-json-to-csv: 1 tune, 4 rows, 821 characters in and 511 out
ymxs-csv-to-json: 1 tune, 4 rows, 511 characters in and 821 out
```

**7.3 Does a round trip change a file?** Its tunes stay the same. The
bytes stay the same too for a file that these tools wrote (csv.md 7.2). A
file of an older version gets a later one (json.md 2.1): with the [0.19.4
tools][release], the version 13 [RhYMe](https://rhyme.st/) export of
[*Hydrophobic Sealant*](tunes/hydrophobic.ymxs) becomes version 15 on the
way to CSV, and stays at 15 on the way back.

[release]: https://github.com/odipar/YMXS/releases/tag/v0.19.4

**7.4** CSV cannot encode every line break. An LF or CR in the title,
author, composer, writer or the name of a source, transformation or detune
is an error, and so is a CR in the comments. It is reported before any
warning.

    ymxs-json-to-csv: a value with a line feed or a carriage return in it, which this form cannot write: <value>

`<value>` is escaped as in csv.md 5.4.

---

## 8. ymxs-merge

**8.1** `ymxs-merge` reads JSON multis one after another, with or without
whitespace between them, and checks each as `ymxs-check` does. Each multi
can start with a byte order mark (json.md 1.3). The tool stops at the
first with an error. Where the text is not JSON, the Java tool adds a line
with the position, from ` at [Source: ` to `; line: L, column: C]` (11.5).
L and C count from the start of the JSON value with the error.
`ymxs-check` leaves that line out.

**8.2** The output is one JSON multi, with the tunes in the order of the
input.

**8.3** Input without a multi is an error, `no tune to merge: a multi is
one tune at least`. A multi without tunes is an error of the structure
(4.3).

**8.4** The warnings of the merged multi (5) come before the output, and
`N files with T tunes` after it. Each JSON value counts as a file.

```
ymxs-merge: 2 files with 2 tunes
```

**8.5** Text after the last multi that is not JSON is an error too,
`this is not JSON: ` (8.1).

---

## 9. ym-to-ymxs

**9.1** `ym-to-ymxs` converts a YM3!, YM3b, YM5! or YM6! dump to JSON, in
the [version the tools write](SPEC.md#the-ymxs-format) (json.md 2.1).
Every start in the output has an empty mapping (SPEC.md 3.6.3). A timer
field is left out where the timer already keeps its value (ym.md 8.4).
A dump can also have [errors][errors].

[errors]: ym.md#3-what-is-an-error-of-a-dump

**9.2 Where does the tune repeat?** At the loop frame of the dump (ym.md
8.3), unless a flag replaces it, also where that loop frame is invalid.

| Flag | The tune |
|---|---|
| `-r` | Plays once |
| `-rROW` | Repeats at row ROW of the dump |

ROW is a decimal number from 0 to 2,147,483,647: digits `0` to `9`, with
an optional `+` or `-` before them. The tool checks its arguments in order
before it reads the dump. At the first error it exits with 2 and one of
these lines, in this order: for a row X that is not such a number, for a
second repeat flag Y after X, equal or not, and for an unknown flag X.

    ym-to-ymxs: X is not a row number
    ym-to-ymxs: X and Y are two repeat options, and one is the most
    ym-to-ymxs: ym-to-ymxs reads a dump on standard input and writes JSON on standard output. Its flags are -rROW, -r, -silent, -help and -version, and "X" is none of them.

**9.3** The first row is 0 (SPEC.md 1.4). In a dump of F frames the last
is F - 1, and a higher ROW is an invalid argument: the tool exits with 2,
and standard output is empty. An error of the dump (ym.md 3) comes first.
With `-r` the output has `"repeat": null`.

    ym-to-ymxs: row <ROW> is outside the dump, whose rows are 0 to <F - 1>

**9.4** The progress line comes after the output.

    <format> "<name>" by "<author>", <R> rows at <H> Hz, <S> sources, timers [<timers>]

| Field | Value |
|---|---|
| `<format>` | `YM3!`, `YM3b`, `YM5!` or `YM6!` |
| `<name>`, `<author>` | Unchanged dump metadata, both empty for YM3 (ym.md 2.6) |
| R | Row count |
| H | Frame rate |
| S | Number of sources started by the rows |
| `<timers>` | Timers that start sources, in A to D order, separated by `, `. An empty list appears as `[]`. |

These parts follow, in this order. The first three appear only for a count
N above 0 (ym.md 9). The fourth appears for a loop frame L past the last
row (ym.md 8.3), unless a repeat flag replaces it. The last appears for a
master clock C other than 2,000,000 Hz (ym.md 2.1).

- `, N slots this does not read`
- `, N frames a recording kept a square wave off its voice`
- `, N recordings cut at the row the tune repeats to`
- `, loop frame L is past the last row and the tune repeats to row 0`
- `, a clock of C Hz: the pitch is not that of the dump`

```
ym-to-ymxs: YM5! "Circus Attractions #2" by "Mad Max", 4 rows at 50 Hz, 0 sources, timers []
```

**9.5** The import does not check the tune it writes, and so reports no
warnings. Check the output with `ymxs-check`: a dump can have a timer
faster than 125,000 ticks per second, for example, which is an error in a
tune (SPEC.md 3.3.4).

---

## 10. The pipe

**10.1** A tool can read the output of the tool before it. This command,
from the root of the repository, checks Steen's
[*Hydrophobic Sealant*](tunes/hydrophobic.ymxs) and converts it to CSV.
What the tools report goes to the terminal.

```bash
bin/ymxs-check < doc/tunes/hydrophobic.ymxs | bin/ymxs-json-to-csv > tune.csv
```

**10.2** Where a tool has an error, its output is empty, and the next tool
reports an error about its empty input. The first error in the terminal is
the one to correct. The shell defines the exit code of the whole pipe.
These are the errors for empty input.

- `ymxs-check` and `ymxs-json-to-csv` report `this is not JSON: EOF`.
- `ymxs-csv-to-json` reports `the first table is not "### multi"`.
- `ymxs-merge` reports `no tune to merge: a multi is one tune at least`.
- `ym-to-ymxs` reports `a header field declares 4 bytes and 0 are left`.

**10.3** After [editing the loop](../README.md#change-where-the-music-loops)
you have two versions of a tune. This command puts both in one YMXS file,
in the order they are listed.

```bash
cat doc/tunes/hydrophobic.ymxs loop.ymxs | bin/ymxs-merge > set.ymxs
```

---

## 11. The two trees

**11.1** The tools exist twice, in Java
([`src/main/java/org/ymxs/`](../src/main/java/org/ymxs)) and in Go
([`go/`](../go)). Both write the same bytes and report the same lines,
except as in 11.5.

**11.2 Java.** The Java tools need Maven and Java 23
([pom.xml](../pom.xml)). Each `bin/<tool>` starts [`bin/run`](../bin/run)
with its class (2.1) and its arguments, and `bin/run` builds the tools
first where that is needed: where `target/classes/.built` or
`target/classpath.txt` is missing, or where `pom.xml`, a Java source or a
help text (3.8) is newer than `.built`.

1. It creates `target/.building`, a lock against a second build at the
   same time. Where another build has the lock, it tries again each second
   for 180 seconds, and then exits with 2 and
   `run: a build has held <lock> for three minutes`.
2. With the lock it looks again whether a build is needed. If so, it runs
   `mvn -q compile`, writes `target/classpath.txt` and updates `.built`.
   It then releases the lock. Where the build fails, it prints the errors
   of Maven and `run: the build failed`, and exits with 2.
3. It runs `java -ea` with `target/classes` and the saved classpath.

**11.3 Go.** The Go tools need the Go version in
[go.mod](../go/go.mod). In `go/`, `go build ./cmd/...` compiles every
tool, and `go build -o ../dist/ ./cmd/...` also saves the executables
([example](../README.md#building)).

**11.4 How do the two stay the same?** `ParityTest` runs the Java and the
Go tools on the same inputs, and compares their exit codes, output bytes
and standard error. The test needs Go, and is skipped without it. The
workflow `.github/workflows/test.yml`, started by hand, installs Go and
runs `bin/suite` (11.6).

<details>
<summary>Most of the inputs that ParityTest compares</summary>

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
| Tune of version 16 with both scales, three detunes and the four pitch targets | Check and round trip. Merged after `example.json` it makes a multi of version 16. `example.json` marked as version 16 is written in version 15 (json.md 2.1). |
| Tune of version 17 with a level part and a shape part on two timers, kit `pitch-mapping.json` | Check and round trip. Merged after `example.json` and the tune of version 16 it makes a multi of version 17. The tune of version 16 marked as version 17 is written in version 16. Version 16 of JSON skips the columns `level` and `shape` of `mapping` (json.md 2.1, 2.4). |
| 400 generated tunes, some with pitch targets, level parts and shape parts, `hydrophobic.ymxs` and `two-tunes.json` in one multi, with `-unheard` | Checking, merging and importing write one filtered multi, and the export writes its CSV (3.9). A second filter leaves out 0 values. |

### Invalid input

Default exit is 1. Field cases use `example.json` with `ymxs-check`
(json.md 8.1) or `example.csv` with `ymxs-csv-to-json` (csv.md 5.1).

| Input | Result |
|---|---|
| `not a file of any of these` | All five tools fail. Compare only output bytes and exit codes. |
| Merge JSON followed by `xyz` | Empty output, prefix `this is not JSON: ` |
| Merge an array with one multi, alone or before another multi | `format is null, and this form requires a text` |
| Merge a multi that starts with a byte order mark, after another one | The same output |
| Arrays 1,000 and 1,001 levels deep, the root included | The first is read. For the second only the prefix `this is not JSON: ` is compared |
| `format` with a line feed | `a tree of one\ntwo, and this reads ymxs`, on one line |
| Either form, version 3 | Reject multi-value rows and targets above 13. |
| Either form, version 4 | `target 30, and version 4 reaches 0 to 24` |
| Either form, version 15 | `target 31, and version 15 reaches 0 to 30` |
| Title with the byte E9 alone | `this is not UTF-8: line L has the byte E9` from the four tools that read text |
| `rows` = 1,048,577 or 2,147,483,647 | `the tune has R rows, and a tune has 1 to 1048576` |
| `rows` = -1 or -2,147,483,648, also -1 without columns | Original R or `the tune has no rows: a clock reads one` |
| `cut.json` in either form | Initial cut past end, change ending before first or past end. SPEC.md 1.11 errors follow 1.12 order. Last case uses `start of row 0: `. |

| JSON input | Check |
|---|---|
| Source value `"x"`, `1.5` or `"x"` in a pair | `values` element |
| `version`, `rows`, `rate` or either `repeat` outside 32 bits, or either `repeat` = -1 | json.md 8.1 or SPEC.md 1.11 |
| Start source 5 without `target` | First field read (json.md 7.1 step 8, 8.2) |
| Row of the loop without a prescaler, target or mapping part that a later row sets, also in CSV | Error with the value kept across the wrap, prefix `row N, after the wrap: ` (SPEC.md 1.12) |
| Effect that goes on in the loop, where a row sets its register, syncs its voice or starts another timer on it | One warning, `row N, after the wrap: ` (SPEC.md 6.3 step 7) |
| Root, tune or source replaced by number, array, `null` or text | First value read (json.md 8.2) |
| Writer containing LF | Convert to CSV and check 7.4 |

| CSV input | Check |
|---|---|
| `###,,` or `a,` with CRLF | LINE excludes CR |
| `example.csv` with `;` in place of `,`, also with `;;;;` after the first heading | Error about the separator (csv.md 2.3) |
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
| 1, 16, 255 or 256 entries | Valid sizes, values 0 to 255. Merging preserves two `half` tables of 16 and 256 entries (SPEC.md 3.6.1). |
| Reverse order from json.md 6.9, 300 in one table or values above 255 in both | Number order, prefix `transformation P, NAME: ` (SPEC.md 1.12) |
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

### Scales, detunes and pitch targets

The cases are changes of the tune of version 16 above, unless marked.
Coverage includes json.md 8.1, csv.md 5.1 and SPEC.md 1.11.

| JSON case | Result |
|---|---|
| `toneScale` = `null`, `buzzerScale` = `[1, 2]` | Error about the period and the octave |
| Scale without `period`, `octave` = `1.50` | Whole-number error, X = `null` and `1.50` |
| `detunes` is an object, a detune is `7`, `name` = `null`, one entry is `"x"` | First value read (json.md 8.2) |
| `note` is a number, `note` is one cell short, `detune` ends in `null` | Error of the column |
| `note` or `detune` in the row of a stop | `a stop sets no field` |
| Target 35 | `no target 35: a tune reaches 0 to 34` |
| Version 15, then without `note`, then without `detune` too | Error of `note`, of `detune` and of target 31 |
| Other tune of version 15, `toneScale` = `7`, `buzzerScale` = `null`, `detunes` = `{}` | Skipped. Exit 0 (json.md 2.4). |
| Scale, detune, note, level or entry outside its range, or missing at a start | Each error of SPEC.md 1.11 with its prefixes. A shorter detune and a lower note are wrong for a start before the change, the note in the loop alone (SPEC.md 3.10.7). |

| CSV case | Result |
|---|---|
| Scale with `target` = `noise`, two rows with `tone` | Error of the `target` cell |
| `period` is empty, `octave` = `1 2`, `step` = `x`, `note` = `5.0`, an Arabic-Indic digit in `detune` | Whole-number error |
| `detune` block without a row, `step` block without a `detune` block | Error of the block |
| `note` in the row of a stop | `a stop sets no field` |
| Target -1 | `no target -1: a tune reaches 0 to 34` |
| Version 15, then without `scale`, then without `detune` too | The first unknown block |
| Version 15 without the three blocks, then without `note`, then without `detune` too | As in JSON |

### Level parts and shape parts

The cases are changes of the tune of version 17 above. Coverage includes
json.md 8.1, csv.md 5.1 and SPEC.md 1.11.

| JSON case | Result |
|---|---|
| `level` = 1, `shape` one cell short, `level` ends in `null` | Error of the column |
| `shape` = 0 in the row of a stop | `a stop sets no field` |
| At a start: a level or a shape that is no key of its part, a level that maps to one that the detune does not have, a shape that maps to 16, an entry outside the scale, a part 3 of 2 | Each error of SPEC.md 1.11. A row that sets the same level part again has the line of the detune or of the scale once more, prefix `start of row 0: `. |
| A change of the level part to 0, a change of the shape part | Error for the start before the change (SPEC.md 3.10.7) |
| A level part that an idle timer keeps | Error of the start in the loop alone, prefix `row 0, after the wrap: ` |

| CSV case | Result |
|---|---|
| `mapping` = `levels:1`, `shape:x` or a second `level:1` | Error of the cell |
| `level:0` in the row of a stop | `a stop sets no field` |
| Version 16 | `level:1` is an error of the cell |

**Both forms**

- In `transformation P, NAME: ` and format errors, escape CR as `\r`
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

</details>

**11.5 Where do the two differ?** In five places, all in reading the input.

- **Invalid JSON.** After `this is not JSON: ` comes the message of the
  JSON parser, which is another one in each language. For `ymxs-merge`
  Java adds a line with the position (8.1).
- **A failed read** (3.4). The message of the failure is another one in
  each language, and Go has `read /dev/stdin: ` before it. `ymxs-node.mjs`
  reports `read /dev/stdin: I/O error` for every failure.
- **An unpaired escape**, such as `\ud800`. Java reads a lone UTF-16
  surrogate and writes it as `?`. Go reads U+FFFD. The difference shows on
  standard error, and in the output of `ymxs-json-to-csv` and
  `ymxs-merge`.
- **Text directly after a value at the root.** After a number this is any
  character other than white space, as in `123abc`. After `true`, `false`
  or `null` it is a letter, a digit or `_`, as in `nullabc`. Java reports
  invalid JSON. Go reads the value and reports the format (json.md 8.2).
- **Long tokens.** Java reads a number of at most 1,000 digits, a key of
  50,000 characters and a text of 20,000,000. Go reads longer ones.

**11.6 Full suite.** `bin/suite [maven argument ...]` runs `go vet` and
`go test` in `go/`, and then the Java tests. It needs Go and Node on the
path, and exits with 2 without them. It writes `target/classpath.txt` and
`target/classes/.built`, runs `mvn test`, and exits with 1 if any test was
skipped. Use it rather than `mvn test`, which can pass while it skips
`PipeTest` and `ParityTest` for lack of these files, and `WasmTest` for
lack of Go or Node.

---

## 12. A release

**12.1** `release/publish.sh [version]` writes one archive for each
target, `dist/release/ymxs-tools-<target>-v<version>.zip`. Six targets
have the five Go executables (`.exe` on Windows): `win-x64`, `win-arm64`,
`osx-x64`, `osx-arm64`, `linux-x64` and `linux-arm64`. The seventh,
`wasm`, has the module and the files of `wasm/` (13). Each archive also
has the licence, `LICENSE.txt`.

**12.2** Without an argument the version is the first `<version>` in
`pom.xml`.

**12.3** Two environment variables change a run. `OUT` is the directory in
place of `dist`, and `TARGETS` a list of targets separated by spaces. For
an unknown target the script exits with 1 and
`publish: <target> is not a platform this builds`, or
`publish: <target> does not name an architecture`.

**12.4** [`release/manifest.sh`](../release/manifest.sh) writes
`dist/release/MANIFEST.txt`: the name, size, SHA256 hash and contents of
each archive, and the source commit. `release/publish.sh` then tries the
files that it packed, from `dist/<target>`.

- On macOS or Linux it runs the packaged tools for that machine, outside
  the repository, on `src/test/resources/packed.ym`: import, check, and
  the conversion to CSV and back. It reports the length of the JSON.
- With Node on the path it imports and checks the same dump with the
  `wasm` module, and reports the length of the JSON.

**12.5** [RELEASES.md](RELEASES.md) has the releases and the tags of the
Go module.

---

## 13. WebAssembly

**13.1 The module.** `ymxs.wasm` has the five tools in one WASI preview 1
command, built from `go/wasm` with `GOOS=wasip1 GOARCH=wasm`. Its first
argument is the name of a tool, and the rest are the arguments of that
tool (3). Where the first argument is missing or is another word, the
module exits with 2 and this line.

    ymxs: the first argument is the name of a tool: ym-to-ymxs, ymxs-check, ymxs-csv-to-json, ymxs-json-to-csv, ymxs-merge

**13.2 The files.** These files are in [`wasm/`](../wasm). `ymxs.js` and
`ymxs-node.mjs` read the module from the directory they are in.

| File | Use |
|---|---|
| `ymxs.js` | The library, an ES module for a page or Node (13.3) |
| `ymxs-worker.js` | The Web Worker `ymxs.js` starts in a page |
| `ymxs-wasi.js` | The WASI functions the module imports |
| `ymxs-node.mjs` | A command line under Node with the streams and exit code of the process |
| `package.json` | The name `ymxs`, for `npm install <directory>` |

**13.3 The library.** `run(tool, flags, input, options)` runs a tool
once. `input` is a string, a `Uint8Array`, an `ArrayBuffer` or an array
of byte values. The call copies it, so the caller can use the buffer
again at once. Calls run one at a time in the order they are made. The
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

**13.4 Tests.** `WasmTest` compares the module under Node with the Go
executables: exit codes, output bytes and standard error, for the tunes in
`doc/tunes`, `packed.ym`, help, invalid input and invalid arguments.
`src/test/js/ymxs.test.mjs` tests the library twice, as Node loads it and
as a page does, with a thread in place of the Web Worker.
