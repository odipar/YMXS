# YMXS command guide

Read standard input and redirect output to a file. Diagnostics use
standard error. `-silent` hides progress but retains errors and warnings.

| Task | Command |
|---|---|
| Import a dump | [ym-to-ymxs](#9-ym-to-ymxs) |
| Check a tune | [ymxs-check](#6-ymxs-check) |
| Edit in a spreadsheet | [JSON and CSV converters](#7-ymxs-json-to-csv-and-ymxs-csv-to-json) |
| Combine files | [ymxs-merge](#8-ymxs-merge) |
| Connect the commands | [Pipeline example](#10-the-pipe) |

See [SPEC.md](SPEC.md) for the structure, [json.md](json.md) and
[csv.md](csv.md) for file formats, section 11 for Java and Go, and
section 12 for releases.

---

## 1. Definitions

**1.1** Each *tool* reads one input and writes one output using
the standard streams above.

**1.2** An *invocation* runs a tool once with arguments and input.
It returns an exit code (3.6).

**1.3** Each standard error *line* ends in a line feed. Prefix it with the
tool name and `: `. Omit the prefix on error continuations (4.1).
`bin/run` uses `run: ` (11.2).

**1.4** A *progress line* reports counts (sections 6 to 9).
Use the singular only for 1, as in `1 row`, `0 rows`, `2 rows`.

**1.5** An *error* ends the invocation. Input errors leave standard
output empty. Invalid arguments and failed reads or writes are also
errors.

**1.6** A *warning* reports a breach of a writer rule (SPEC.md 6).
Processing continues with the same output (section 5).

**1.7** Decode input *text* and encode output text as UTF-8. Count
characters in UTF-16 code units. A character outside the Basic
Multilingual Plane counts as two.

---

## 2. The five tools

| tool | reads | writes | flags |
|---|---|---|---|
| `ym-to-ymxs` | a YM3!, YM3b, YM5! or YM6! register dump, in an LHA archive or not ([ym.md](ym.md)) | JSON, a multi of one tune | `-r`, `-rROW`, `-silent` |
| `ymxs-check` | JSON | the text read | `-silent` |
| `ymxs-json-to-csv` | JSON | CSV | `-silent` |
| `ymxs-csv-to-json` | CSV | JSON | `-silent` |
| `ymxs-merge` | several multis as JSON, one after another | JSON, one multi | `-silent` |

**2.1** Each tool has a Java script, `bin/<tool>`, that runs the class
below, and a Go executable built from the command directory (section 11).

| tool | Java class | Go command |
|---|---|---|
| `ym-to-ymxs` | `org.ymxs.ym.Main` | `go/cmd/ym-to-ymxs` |
| `ymxs-check` | `org.ymxs.tool.Checking` | `go/cmd/ymxs-check` |
| `ymxs-json-to-csv` | `org.ymxs.tool.ToCsv` | `go/cmd/ymxs-json-to-csv` |
| `ymxs-csv-to-json` | `org.ymxs.tool.ToJson` | `go/cmd/ymxs-csv-to-json` |
| `ymxs-merge` | `org.ymxs.tool.Merge` | `go/cmd/ymxs-merge` |

---

## 3. An invocation

**3.1 The arguments.** Remove `-silent` wherever it occurs. Every
remaining argument must be a flag of the tool (9.2 for `ym-to-ymxs`).

**3.2 A wrong call.** An invocation of `ymxs-check`, `ymxs-json-to-csv`,
`ymxs-csv-to-json` or `ymxs-merge` with an argument other than `-silent`
writes this line and exits with 2 before reading standard input; 9.2
defines a wrong call of `ym-to-ymxs`:

    <tool>: <tool> reads its input on standard input and writes it on standard output. Its one flag is -silent.

**3.3 `-silent`.** Omit progress lines. Retain errors and warnings.

**3.4 Reading.** For a valid call, read all input before writing to
either stream. On failure report `cannot read standard input: ` and
the failure message. Exit with 2.

**3.5 Writing.** If the output write fails, report
`cannot write standard output` and exit with 2.

**3.6 The exit code.**

| Code | Result |
|---|---|
| 0 | Output written and any warnings reported |
| 1 | Input error reported with empty standard output |
| 2 | Invalid call or failed read or write |

**3.7 The order.** Write the output once. Each command section lists
the diagnostics before and after that write.

---

## 4. The errors

**4.1 The report.** A tool that finds an error writes its name, `: `, the
text of the error and a line feed, and exits with the code of 3.6. An error
of the structure (4.3), or of an unstarted source or an unused
transformation (4.4, 4.5), is one text of one or more lines, each ending in
a line feed, the name before the first alone:

    ymxs-check: tune 1: the tune has 4 rows and repeats to row 4
    tune 1: row 0: Timer A: the source has 2 rows and repeats to row 2

**4.2 Errors of the form.** Stop at the first form error. Use the
messages in json.md 8.1 or csv.md 5.1.

**4.2.1 JSON.** Follow json.md 7.1. Check `format`, `version` and
`tunes`. For each tune check row count, sources, transformations,
register and sync columns, timers A to D, then title, composer, writer,
rate and repeat. Apply 4.4 and 4.5 to older files.

**4.2.2 CSV.** Follow csv.md 4.1. Split into blocks and check `multi`.
For each tune read other blocks before timer blocks, preserving file
order within each group. Read the tune metadata, rate and repeat. Apply
4.4 and 4.5 to older files.

**4.3 Errors of the structure.** After all tunes, check the structure
(json.md 8.3, csv.md 5.3). Report all conditions from SPEC.md 1.11 as
one error in SPEC.md 1.12 order. Prefix each tune line with `tune N: `,
numbering from 1.

**4.4 An unstarted source.** Through version 12, report each unused JSON
`sources` entry or CSV `source` block in list order before the structure
check (json.md 8.1, csv.md 5.1). Versions 13 and 14 retain unused
sources.

**4.5 An unused transformation.** In versions 7 to 12, each listed
transformation must appear in a start or remap. Report unused entries in
file order after 4.4 and before 4.3 (json.md 8.1, csv.md 5.1). Versions
13 and 14 retain unused transformations. For an empty list emit
`"transformations": []` in JSON and omit CSV `transformation` blocks.

---

## 5. The warnings

**5.1 The line.** Except for `ym-to-ymxs` (9.5), report one warning per
finding on standard error in tune order, even with `-silent`. For
multiple tunes insert `tune N: ` after `warning: `.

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

**6.1** Check the first JSON value (json.md, 4.3).

**6.2** Emit the complete input text as UTF-8 (1.7), including
unparsed text after that value.

**6.3** After output, write progress (6.4), warnings (5) and the
count (6.5) to standard error in that order.

**6.4** Report `N tunes, R rows, S sources`. Sum rows and started
source counts across all N tunes.

**6.5** Report `W warnings` or `every rule of SPEC.md 6 is satisfied`
for zero. Both reports are progress lines.

For `doc/tunes/two-tunes.json`

```
ymxs-check: 2 tunes, 2098 rows, 4 sources
ymxs-check: every rule of SPEC.md 6 is satisfied
```

For `doc/conformance/tunes/one-row.json`, the tune of one row in the
conformance kit:

```
ymxs-check: 1 tune, 1 row, 0 sources
ymxs-check: every rule of SPEC.md 6 is satisfied
```

---

## 7. ymxs-json-to-csv and ymxs-csv-to-json

**7.1** Validate the input (4.3) and convert the multi in the direction
indicated by the command (json.md, csv.md).

**7.2** Report warnings (5) before output, then progress after output.
Use `N tunes, R rows, C characters in and D out` on standard error,
with N and R as in 6.4 and C and D counting input and output characters.

For `doc/tunes/example.json` and `doc/tunes/example.csv`

```
ymxs-json-to-csv: 1 tune, 4 rows, 821 characters in and 511 out
ymxs-csv-to-json: 1 tune, 4 rows, 511 characters in and 821 out
```

**7.3** A round trip in either direction preserves the multi. For
tool-generated input it also preserves the exact bytes.

**7.4** Before warnings, reject a line feed or carriage return in a
title, composer, writer, source name or transformation name. Exit 1
with empty standard output.

    ymxs-json-to-csv: a value with a line feed or a carriage return in it, which this form cannot write: <value>

Escape `<value>` as in csv.md 5.4.

---

## 8. ymxs-merge

**8.1** Read successive JSON multis separated by optional white space.
Check each as for `ymxs-check`. Stop at the first error. On a parse
failure Java appends a second line to `this is not JSON: ` (json.md
8.1). It starts with ` at [Source: ` and ends with `; line: L, column:
C]` at the parser position. `ymxs-check` omits it (11.5).

**8.2** Emit one JSON multi with all tunes in input order.

**8.3** For zero input values, report `no tune to merge: a multi is one
tune at least` and exit 1. An empty multi is a structure error (4.3).

**8.4** On standard error report warnings for the merged multi (5).
Include `tune N: ` for multiple tunes. After output, report `N files
with T tunes`, counting JSON values as files and output tunes as T.

```
ymxs-merge: 2 files with 2 tunes
```

**8.5** Text after a multi that fails to parse as JSON ends the reading
with the `this is not JSON: ` error of 8.1, exit 1, standard output empty.

---

## 9. ym-to-ymxs

**9.1** Convert a bare or LHA-compressed YM3!, YM3b, YM5! or YM6!
dump to a one-tune JSON multi (current writer version in json.md 2.4).
Start with empty mappings (SPEC.md 3.6.3) and omit fields the timer
already retains (ym.md 8.4). See [ym.md](ym.md) for import errors.

**9.2 The flags.** Accept `-r`, `-rROW` and `-silent`. Choose the repeat
point in this order.

1. If any `-rROW` occurs, use the last ROW, even if `-r` follows it.
2. With `-r` alone, play once.
3. Otherwise use the repeat row from ym.md 8.3.

Parse ROW as signed 32-bit decimal (optional `+` or `-`). Require 0 to
2,147,483,647. Before reading input, exit 2 with the first line below
for an invalid row or the second for an unknown flag. X is the argument.

    ym-to-ymxs: X is not a row number
    ym-to-ymxs: ym-to-ymxs reads a dump on standard input and writes JSON on standard output. Its flags are -rROW, -r and -silent, and "X" is none of them.

**9.3 The range of ROW.** Rows start at 0 (SPEC.md 1.4). Negative row
numbers fail at argument validation (9.2). A ROW at or above the row count
passes that check. The converter writes ROW as `repeat` and exits 0. The
next tool to read the tune reports the repeat error in SPEC.md 1.11.

**9.4 The progress line**, written after the output:

    <format> "<name>" by "<author>", <R> rows at <H> Hz, <S> sources, timers [<timers>]

| Field | Value |
|---|---|
| `<format>` | `YM3!`, `YM3b`, `YM5!` or `YM6!` |
| `<name>`, `<author>` | Unchanged dump metadata, both empty for YM3 (ym.md 2.6) |
| R | Row count |
| H | Frame rate |
| S | Number of sources started by the rows |
| `<timers>` | Timers that start sources, in A to D order, separated by `, `. An empty list appears as `[]`. |

Append these clauses in order only for positive counts N (ym.md 9).

- `, N slots this does not read`
- `, N frames a recording kept a square wave off its voice`
- `, N recordings cut at the row the tune repeats to`

```
ym-to-ymxs: YM5! "Circus Attractions #2" by "Mad Max", 4 rows at 50 Hz, 0 sources, timers []
```

**9.5** Import skips validation (4.3) and warnings (5). For example,
import writes a rate above 125,000 ticks per second (SPEC.md 3.3.4).
`ymxs-check` reports the error.

---

## 10. The pipe

**10.1** The output of one tool is the input of the next:

```bash
bin/ym-to-ymxs < tune.ym | bin/ymxs-check | bin/ymxs-json-to-csv > tune.csv
```

**10.2** On an input error the tool writes zero bytes to standard output.
The next tool in the pipeline reports an empty input. The shell determines
the pipeline's exit code.

- `ymxs-check` and `ymxs-json-to-csv` report `this is not JSON: EOF`.
- `ymxs-csv-to-json` reports `the first table is not "### multi"`.
- `ymxs-merge` reports `no tune to merge: a multi is one tune at least`.
- `ym-to-ymxs` reports `a header field declares 4 bytes and 0 are left`.

**10.3** Several JSON files concatenated are one input of `ymxs-merge`
(8.1):

```bash
{ bin/ym-to-ymxs < one.ym; bin/ym-to-ymxs < two.ym; } | bin/ymxs-merge > both.json
```

---

## 11. The two trees

**11.1** Java sources are under `src/main/java/org/ymxs/` and Go
sources under `go/`. For exceptions to json.md and csv.md see 11.5.

**11.2 Java.** Each `bin/<tool>` passes its class (2.1) and arguments
to `bin/run`. For `ymxs-check` the script is

```sh
#!/bin/sh
# The errors of a tune, and the rules of SPEC.md 6 it breaks. doc/tools.md.
exec "$(dirname -- "$0")/run" org.ymxs.tool.Checking "$@"
```

Rebuild if `target/classes/.built` or `target/classpath.txt` is absent
or if `pom.xml` or any Java source is newer than `.built`.

1. Create `target/.building` to lock the build. Retry each second for
   180 seconds, then exit 2 with
   `run: a build has held <lock> for three minutes`.
2. Recheck under the lock. If needed, run `mvn -q compile`, write
   `target/classpath.txt` and update `.built`. Release the lock.
3. Run `java -ea` with `target/classes` and the saved classpath.

**11.3 Go.** From `go/`, `go build ./cmd/...` builds the commands.
Each executable runs independently.

**11.4 Parity.** `ParityTest` compares Java and Go exit codes, output
bytes and standard error for each input below. It skips without Go.
The manual workflow `.github/workflows/test.yml` installs Go and runs
`bin/suite` (11.6).

### YM import

Run `ym-to-ymxs` on `src/test/resources/packed.ym`.

- Try no flags, `-r` and `-r2` separately.
- The last numeric row wins for `-r -r2`, `-r2 -r`, `-r1 -r2`,
  `-r2 -r -r1` and `-r2147483647`.
- For `-r2147483648`, `-r99999999999`, `-r-1` and `-r-2147483648`,
  exit 2 with `-rROW is not a row number` (9.2).

A one-frame YM3! dump reports `1 row`. For a stored LHA member, try the
true size and 14 bytes more. The latter exits 1 with `LHA member is
truncated` (ym.md 3.1).

Preserve a YM6! name containing `"`, `\` and a control character, and
author bytes above 127 (9.4). For 12 bytes beginning with `a"\` and a
control character, report the opening bytes per ym.md 3.

### Files and round trips

Examples are in `doc/tunes/` and kit files in `doc/conformance/tunes/`.
Check JSON with `ymxs-check`. A round trip converts JSON to CSV and back
with `ymxs-json-to-csv` and `ymxs-csv-to-json`.

- Check and round-trip every JSON example, kit `one-row.json` (each
  report uses `1 row`) and a version 3 tune.
- Merge concatenated `circus.json` and `digidrum.json` with `ymxs-merge`.
- Check and round-trip `fade.json` and kit `transformations.json`.
  Compare each result with a single-file merge and `fade.json` with its
  original bytes. Also merge the pair.
- Add a byte order mark to `example.json` and `example.csv`. Checking
  preserves the mark. Conversion in either direction and merging
  produce the original unmarked output (json.md 1.3, csv.md 1.2).
- Save `example.csv` with that mark, two extra commas per line and CRLF.
  Repeat with a comma-only row for an unnamed source that plays once.
  Both imports match their originals (csv.md 1.2 to 1.4, 2.1).
- Round-trip a title with a character outside the Basic Multilingual
  Plane. Count two code units (1.7).
- Set R8 on rows 5 and 6 of `deferred.json`. Check both rule 1 warnings,
  for the square until row 6 and the deferred start from row 6 (SPEC.md
  6.3). In both forms version 4 skips `deferred`. Versions 10 and 12
  require it for a start (json.md 6.8). Check omission in version 12.
- Check `cut.json` with a `Stop` before the final cut change. Only the
  second `Stop` warns under rule 3. Changing an idle timer leaves it idle
  (SPEC.md 4.3, 6.5).

### Invalid input

Unless specified, expect exit 1. Check JSON against json.md 8.1 and
convert CSV to JSON against csv.md 5.1. Use `example.json` or
`example.csv` for individual field changes.

- All five tools reject `not a file of any of these`. Compare output
  bytes and exit codes only. Merge JSON followed by `xyz`. Require
  empty output and the prefix `this is not JSON: ` in both trees.
- In both forms try a version 3 multi-value row, a version 3 target above
  13 and a version 4 target of 30 (`target 30, and version 4 reaches 0
  to 24`).
- Set `rows` to -1 or -2,147,483,648 in both forms. Also try -1 without
  columns. Report the original R or `the tune has no rows: a clock reads
  one`.
- In both forms extend the initial cut in `cut.json` past the source.
  Test changes ending before the first row or beyond the source.
  Report SPEC.md 1.11 errors in 1.12 order, the last prefixed
  `start of row 0: `.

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

Use version 7 unless specified. The same tools and error conventions
apply. Include every new json.md 8.1, csv.md 5.1 and SPEC.md 1.11
error, including a mapping change checked against a later `Start`.

**JSON**

- Preserve X as `1e1`, `1.50` or `-0`. Convert transformation names
  containing LF or CR to CSV and check escaping (7.4).
- Version 6 without a remap (json.md 6.8) ignores an entry and a
  `mapping` column both set to `"x"`. Exit 0 (json.md 2.4).
- Try 0, 1, 16, 255, 256 and 257 entries. For 0 and 257 report `the
  transformation has E entries` and entry errors. Skip mapped-value
  checks. Accept 255 entries in 0 to 255. Accept tables of 16 and 256
  both named `half`. Merging preserves both (SPEC.md 3.6.2).
- Reverse transformation order relative to json.md 6.9. Try 300 in one
  and values above 255 in both. Report in number order with prefix
  `transformation F, NAME: ` (SPEC.md 1.12).
- Map 0, 1, 20 through 16 entries at a start and a change. Set entry 0
  to 40 and 1 to 300. Report entry 1 first. At the start report key 20
  above 15 before 0 mapped to 40. At the change use row order.
- Start two named one-row sources of value 16 on R8 at rows 0 and 1.
  Remap through 16 entries at row 2. Restart the first at row 3. Report
  key above 15 once per source with `start of row 0: ` and
  `start of row 1: ` (SPEC.md 1.12).

**CSV**

- Round-trip an empty transformation name as `""` and convert back to
  identical CSV (csv.md 2.5).
- Reject Arabic-Indic digits in `mapping` or `value` (csv.md 1.7).
  Accept U+00A0 after a value. Between two `1` digits in `mapping` it
  produces two parts, invalid on `setR8` (csv.md 1.3, 3.10).
- Accept 16 `entry` rows. With `value` = 16 report a key above 15.
  For 257 rows or an absent block report `the transformation has E
  entries` with E = 257 or 0 (csv.md 3.12, SPEC.md 1.11).
- In versions 6 and 4 try `transformation` and `entry` alone and in
  either order. Also try `entry` alone with `x`. Report the first unknown
  block as in 0.6.0 (csv.md 3.10, 4.1 step 5, 5.1).
- Without these blocks, version 6 ignores `mapping` = `x` and exits 0
  without a remap. A remap fails on `shape` = 3 (csv.md 5.1).

**Both forms**

- In `transformation F, NAME: ` and format errors, escape CR as `\r`
  in source and transformation names. For JSON also escape LF as `\n`
  and check the prefix during CSV export. Keep each error on one line.
  Repeat CSV with version 3, that source name and a multi-value row.
- Start a one-value source on two registers or the reverse. Set an
  invalid register on that row. Report only `a source of W values a row
  on setRn, which reads U` (SPEC.md 3.2.1). With transformation 2 on
  the first source or `count` = `x` on the second, report the mapping
  or count error first (json.md 7.1 step 8, csv.md 4.1 step 6).
- Start an empty source on `setNoiseB`. Try empty JSON `values` and an
  absent or empty CSV `value` block. Report `a source of 1 values a row
  on setNoiseB, which reads 2` (json.md 4.2, csv.md 3.6).

**11.5 Parser differences.** Invalid JSON produces `this is not JSON: `
and the parser message. For `ymxs-merge`, Java adds a location line.
Go prints one line (8.1).

An unpaired escape such as `\ud800` becomes a lone UTF-16 surrogate
in Java, encoded as `?` in UTF-8. Go reads U+FFFD. This affects standard
error and output from `ymxs-json-to-csv` and `ymxs-merge`.

**11.6 Full suite.** `bin/suite [maven argument ...]` requires Go on
the path (exit 2). It writes `target/classpath.txt`, runs `mvn test`
and reports skipped tests (exit 1 for any skips). Bare `mvn test` can
pass with `PipeTest` and `ParityTest` skipped for lack of that file.

---

## 12. A release

**12.1** `release/publish.sh` packages the five Go executables
(`.exe` on Windows) in `dist/release/ymxs-tools-<platform>-v<version>.zip`
for `win-x64`, `win-arm64`, `osx-x64`, `osx-arm64`, `linux-x64` and
`linux-arm64`.

**12.2** Pass the version as the sole argument. The default is the
first `<version>` in `pom.xml`.

**12.3** `OUT` replaces `dist`. `TARGETS` limits platforms to a
space-separated list. An unknown platform causes exit 1 with
`publish: <target> is not a platform this builds`.

**12.4** `release/manifest.sh` writes each archive name, size, SHA256,
contents and source commit to `dist/release/MANIFEST.txt`. For a matching
macOS or Linux build (x64 or arm64), run the packaged tools outside the
repository on `src/test/resources/packed.ym`. Import, check, convert to
CSV and back, then report JSON bytes.

**12.5** See [release and Go module tags](RELEASES.md).
