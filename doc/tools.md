# YMXS command guide

Choose a command below. Send input to standard input and redirect
standard output to a file. Diagnostics go to standard error. Use
`-silent` to hide progress while retaining errors and warnings.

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

**1.3** A *line* on standard error ends with a line feed and begins with
the tool's name and `: `, except the second and later lines of an error
of several lines (4.1) and the lines of `bin/run` (11.2), which begin
`run: `.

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

---|---|
| 0 | completed: the output is written, and every warning found is reported |
| 1 | ended with an error of the input: the error is reported, and standard output is empty |
| 2 | ended with a wrong call, or with a failed read or write |

**3.7 The order.** The output is one write; each tool's section defines
which lines it writes before that write and which after.

---

## 4. The errors

**4.1 The report.** A tool that finds an error writes its name, `: `, the
text of the error and a line feed, and exits with the code of 3.6. An error
of the structure (4.3), or of an unstarted source or an unused
transformation (4.4, 4.5), is one text of one or more lines, each ending in
a line feed, the name before the first alone:

    ymxs-check: tune 1: the tune has 4 rows and repeats to row 4
    tune 1: row 0: Timer A: the source has 2 rows and repeats to row 2

**4.2 Errors of the form.** A tool that reads JSON reports the errors of
json.md 8.1, each by its line there; a tool that reads CSV those of
csv.md 5.1. The reading ends at the first error found.

**4.2.1 JSON.** The reading performs the steps of json.md 7.1 in order, so
the first error found is the first in that order: the root's `format`,
`version` and `tunes`; for each tune, its `rows`, `sources`,
`transformations`, `registers`, `timerA` to `timerD`, then `title`,
`composer`, `writer`, `rate` and `repeat`, then the unstarted sources and
the unused transformations (4.4, 4.5); after the last tune, the structure
(4.3).

**4.2.2 CSV.** The reading performs the steps of csv.md 4.1 in order: the
text split into blocks; the `multi` block; for each `tune` block, every
block after it other than a timer block, in file order, then the timer
blocks in file order, then the tune's `rate` and `repeat`, then the
unstarted sources and the unused transformations (4.4, 4.5); after the last
tune, the structure (4.3).

**4.3 Errors of the structure.** After the form is read, the structure
is checked as json.md 8.3 and csv.md 5.3 define: every condition of
SPEC.md 1.11 present is one line of one error, in the order of SPEC.md
1.12, every line of a tune prefixed `tune N: `, N the tune number from
1.

**4.4 An unstarted source.** A source listed in JSON `sources` or a CSV
`source` block must be started by a tune row. Otherwise, reading the tune
produces an error of the form before the structure check: one line per
source in list order, using the line of json.md 8.1 or csv.md 5.1 for a
source no row starts.

**4.5 An unused transformation.** Transformation lookups are optional.
A tune using only identity has an empty JSON `transformations` array
and omits CSV `transformation` blocks. Each declared transformation must
be used by a start or remap. Otherwise, report one error line per unused
transformation in file order, after unstarted sources (4.4) and before
structure validation. Use the unused-transformation line of json.md 8.1
or csv.md 5.1.

---

## 5. The warnings

**5.1 The line.** `ymxs-check`, `ymxs-json-to-csv`, `ymxs-csv-to-json` and
`ymxs-merge` run the check of 5.2 on every tune of the multi read, in tune
order, and write one line a finding on standard error, with `-silent` as
before (3.3); where the multi has more than one tune, `tune N: ` comes
between `warning: ` and the finding. `ym-to-ymxs` omits the check (9.5).

    <tool>: warning: <finding>

**5.2 The check** is that of SPEC.md 6.3, performed on a structure free of
the errors of 4.3; a finding is one line of SPEC.md 6.5, the lines in the
order of SPEC.md 6.3.

**5.3** `doc/tunes/warnings.json` is the tune of SPEC.md 6.6, and its
six lines begin:

```
ymxs-check: warning: row 2: Timer B starts on R8, where Timer A runs: rule 2 leaves the order of two timers writing one register to the writer
ymxs-check: warning: row 6: Timer C stops an effect this timer has not started
```

---

## 6. ymxs-check

**6.1** The input is JSON, read as json.md defines and checked (4.3).

**6.2** The output is the text read (1.7), encoded as UTF-8; the reading
ends at the end of the first JSON value, and the text after it is skipped
and written with the rest.

**6.3** After the output, on standard error in this order: the progress
line of 6.4, the warning lines of section 5, the count line of 6.5.

**6.4** The progress line is `N tunes, R rows, S sources`, N the number of
tunes, R the sum of their row counts, S the sum of the counts of the
sources their rows start.

**6.5** The count line is a second progress line: `every rule of SPEC.md 6
is satisfied` where the check found zero warnings, and `W warnings`
otherwise.

For `doc/tunes/two-tunes.json`:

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

**7.1** `ymxs-json-to-csv` reads JSON, checks the structure (4.3), and
writes the multi as CSV as csv.md defines the writing;
`ymxs-csv-to-json` reads CSV, checks the structure, and writes the multi
as JSON as json.md defines the writing.

**7.2** On standard error, in this order: the warning lines of section
5, then, after the output, the progress line `N tunes, R rows, C
characters in and D out`, N and R as in 6.4, C the character count of
the input text and D that of the output. For `doc/tunes/example.json`
and `doc/tunes/example.csv`:

```
ymxs-json-to-csv: 1 tune, 4 rows, 821 characters in and 511 out
ymxs-csv-to-json: 1 tune, 4 rows, 511 characters in and 821 out
```

**7.3** The multi `ymxs-json-to-csv` writes, read by `ymxs-csv-to-json`,
equals the multi read, and the same with the two exchanged. A JSON text
one of these tools wrote is written back byte for byte through the two
in that order, and a CSV text through the two in the other order.

**7.4** A multi whose title, composer, writer, source name or
transformation name has a line feed or a carriage return in it is an error
of `ymxs-json-to-csv`, found after the reading and before any warning line,
exit 1, standard output empty:

    ymxs-json-to-csv: a value with a line feed or a carriage return in it, which this form cannot write: <value>

`<value>` is the text, each line feed in it written as the two characters
`\n` and each carriage return as `\r`, so the report is one line (csv.md
5.4).

---

## 8. ymxs-merge

**8.1** The input is a sequence of JSON values, with optional white space
between them, each a multi as json.md defines it, read and checked as
`ymxs-check` reads one, with one difference: where a value fails to parse as
JSON, the Java tree's `this is not JSON: ` line (json.md 8.1) has a second
line, beginning ` at [Source: ` and ending `; line: L, column: C]`, L and C
where the parser stopped, which `ymxs-check` omits (11.5). The reading ends
at the first error found.

**8.2** The output is one multi as JSON, its tunes the tunes of the
input multis in input order, each as read.

**8.3** For an input in which zero values were read, the tool writes `no
tune to merge: a multi is one tune at least` and exits with 1. An input
value whose multi is empty is an error of the structure (4.3).

**8.4** On standard error, in this order: the warning lines of section 5
for the merged multi, with `tune N: ` where the input had more than one
tune in total; then, after the output, the progress line `N files with T
tunes`, N the number of values read and T the number of tunes written.

```
ymxs-merge: 2 files with 2 tunes
```

**8.5** Text after a multi that fails to parse as JSON ends the reading
with the `this is not JSON: ` error of 8.1, exit 1, standard output empty.

---

## 9. ym-to-ymxs

**9.1** The input is a YM3!, YM3b, YM5! or YM6! register dump, in an LHA
archive or bare, and the output is JSON of a multi of one tune, of version
13 (json.md 2.4), every start with the mapping of no parts (SPEC.md 3.6.3)
and each operation without the fields its timer keeps already (ym.md 8.4).
[ym.md](ym.md) defines the reading and the errors of a dump.

**9.2 The flags.** `-r`, `-rROW` and `-silent`. `-r` writes a tune that
plays once. `-rROW`, ROW a decimal integer with an optional `-` or `+`,
writes a tune that repeats to row ROW, the last ROW where several are passed;
with both `-r` and `-rROW`, in either order, the tune repeats to ROW. With
both flags absent, the tune repeats to the row of ym.md 8.3. A call is
wrong, exit 2, before standard input is read, where an argument begins
`-r` and the rest is other than a decimal integer from 0 that fits 32
bits, or where an argument is outside the three flags, X the
argument:

    ym-to-ymxs: X is not a row number
    ym-to-ymxs: ym-to-ymxs reads a dump on standard input and writes JSON on standard output. Its flags are -rROW, -r and -silent, and "X" is none of them.

**9.3 The range of ROW.** Every decimal integer from 0 that fits 32 bits
is accepted, and ROW below 0 is a wrong call (9.2): rows are numbered from
0 (SPEC.md 1.4). ROW at or above the row count is written as the tune's
`repeat`, exit 0, and a tool reading the output reports the line of
SPEC.md 1.11 for the repeat row.

**9.4 The progress line**, written after the output:

    <format> "<name>" by "<author>", <R> rows at <H> Hz, <S> sources, timers [<timers>]

`<format>` is `YM3!`, `YM3b`, `YM5!` or `YM6!`; `<name>` and `<author>` the
dump's name and author as they are, each empty for a YM3 dump (ym.md 2.6);
R the row count, H the rate, S the number of sources the rows start,
`<timers>` the timers some row starts a source on, A to D, separated by
`, `, `[]` where empty. Three clauses follow, each where its figure is
above 0, in this order: `, N slots this does not read`, `, N frames a
recording kept a square wave off its voice`, `, N recordings cut at the
row the tune repeats to` (ym.md 9).

```
ym-to-ymxs: YM5! "Circus Attractions #2" by "Mad Max", 4 rows at 50 Hz, 0 sources, timers []
```

**9.5** The tool writes the tune before any check, the check of 4.3 and of
section 5 being the reading tools'; a dump whose slot rate is above 125,000
ticks a second (SPEC.md 3.3.4) is written, and `ymxs-check` reports the
error on reading it.

---

## 10. The pipe

**10.1** The output of one tool is the input of the next:

```bash
bin/ym-to-ymxs < tune.ym | bin/ymxs-check | bin/ymxs-json-to-csv > tune.csv
```

**10.2** A tool that ends with an error of the input leaves standard
output empty, so the next tool reads an empty input and reports its error:
`ymxs-check` and `ymxs-json-to-csv` `this is not JSON: EOF`,
`ymxs-csv-to-json` `the first table is not "### multi"`, `ymxs-merge` `no
tune to merge: a multi is one tune at least`, `ym-to-ymxs` `a header field
declares 4 bytes and 0 are left`. The exit code of a pipe is the shell's.

**10.3** Several JSON files concatenated are one input of `ymxs-merge`
(8.1):

```bash
{ bin/ym-to-ymxs < one.ym; bin/ym-to-ymxs < two.ym; } | bin/ymxs-merge > both.json
```

---

## 11. The two trees

**11.1** The tools are written in Java under `src/main/java/org/ymxs/`
and in Go under `go/`. json.md and csv.md define the reading; 11.5 lists
each input on which a tree departs from them.

**11.2 A Java tool** is the script `bin/<tool>`, whose one command runs
`bin/run` with the class of 2.1 and the arguments:

```sh
#!/bin/sh
# The errors of a tune, and the rules of SPEC.md 6 it breaks. doc/tools.md.
exec "$(dirname -- "$0")/run" org.ymxs.tool.Checking "$@"
```

`bin/run` builds the tree where `target/classes/.built` or
`target/classpath.txt` is absent or a file under `src/main/java` or
`pom.xml` is newer than `target/classes/.built`: `mvn -q compile`, then
the classpath written to `target/classpath.txt`, under the lock
`target/.building`, a directory one process creates and the others wait
for, one second at a time, up to 180 seconds, after which a waiting
process writes `run: a build has held <lock> for three minutes` and
exits with 2. Then it runs the class with `java -ea` on the classpath of
`target/classes` and `target/classpath.txt`.

**11.3 A Go tool** is one executable, built from `go/` by `go build
./cmd/...`, and runs by itself.

**11.4 Parity.** `ParityTest` runs the two trees on one input and
requires the same exit code, the same bytes on standard output and the
same text on standard error. It skips where Go is absent, so
`.github/workflows/test.yml`, which runs `bin/suite` (11.6) on a GitHub
runner where a caller starts it, puts Go on the path:

| input | tools |
|---|---|
| `src/test/resources/packed.ym` | `ym-to-ymxs` with no flag, with `-r`, and with `-r2` |
| `src/test/resources/packed.ym` | `ym-to-ymxs` with `-r -r2`, `-r2 -r`, `-r1 -r2`, `-r2 -r -r1` and `-r2147483647`, each repeating to the last ROW; with `-r2147483648` and `-r99999999999`, exit 2 and `-rROW is not a row number` (9.2) |
| each JSON file of `doc/tunes` | `ymxs-json-to-csv`; `ymxs-csv-to-json` on that output; `ymxs-check` |
| `doc/tunes/circus.json` and `doc/tunes/digidrum.json` concatenated | `ymxs-merge` |
| `doc/conformance/tunes/one-row.json`, a tune of one row | `ymxs-check`; `ymxs-json-to-csv`; `ymxs-csv-to-json` on that output; each report reads `1 row` (1.4) |
| a YM3! dump of one frame | `ym-to-ymxs`, whose report reads `1 row` |
| a tune of version 3 in CSV and in JSON | `ymxs-csv-to-json` on the CSV; `ymxs-check` and `ymxs-json-to-csv` on the JSON |
| that tune with a row of several values, and with a target above 13, in CSV and in JSON | `ymxs-csv-to-json` on the CSV; `ymxs-check` on the JSON; exit 1 and the line of csv.md 5.1 or json.md 8.1 |
| `doc/tunes/example.json` with a source value of `"x"`, of `1.5`, and of `"x"` inside a row of two | `ymxs-check`; exit 1 and the line of json.md 8.1 for an element of `values` |
| `doc/tunes/example.csv` with a `value` cell of `x`, empty, and of 2147483648 | `ymxs-csv-to-json`; exit 1 and the whole-number line of csv.md 5.1 |
| a tune of version 4 in CSV and in JSON with a target of 30 | `ymxs-csv-to-json` on the CSV; `ymxs-check` on the JSON; exit 1 and `target 30, and version 4 reaches 0 to 24` |
| `doc/tunes/example.json` and `doc/tunes/example.csv`, each with a byte order mark at its start (json.md 1.3, csv.md 1.2) | `ymxs-check`, which writes the text read (6.2); `ymxs-json-to-csv`, `ymxs-csv-to-json` and `ymxs-merge`, each writing the output of the file without the mark |
| `doc/tunes/example.csv` as a spreadsheet saves it: a byte order mark, two commas after each line, and a carriage return before each line feed (csv.md 1.2 to 1.4); and the same with an unnamed source that plays once, its row line commas alone (csv.md 2.1) | `ymxs-csv-to-json`, writing the output of the file before it was saved |
| `###,,` and `a,`, each a line that ends in a carriage return and a line feed | `ymxs-csv-to-json`; exit 1 and the line of csv.md 5.1, its LINE without the carriage return |
| the text `not a file of any of these` | each of the five: the Java tree exits with 1, the Go tree with the same code, and both write the same bytes; standard error is not compared |
| `doc/tunes/example.json` and `doc/tunes/example.csv` with `rows` of -1 and of -2,147,483,648, and a tune of no columns with `rows` of -1 in each form | `ymxs-check` on the JSON, `ymxs-csv-to-json` on the CSV; exit 1 and the line 8.1 or 5.1 reports for R as read, or `the tune has no rows: a clock reads one` |
| `doc/tunes/example.json` with a `version`, `rows`, `rate`, tune `repeat` or source `repeat` outside 32 bits, and a tune or source `repeat` of -1 | `ymxs-check`; exit 1 and the line of json.md 8.1 or SPEC.md 1.11 |
| `doc/tunes/example.csv` with a `timerReset` cell of `x` or a `placeReset` cell of 0 on its start, and a `timerReset` cell of `yes` on its change | `ymxs-csv-to-json`; exit 1 and the line of csv.md 5.1 of a cell other than 1 and empty |
| `doc/tunes/example.json` with a line feed in its writer | `ymxs-json-to-csv`; exit 1 and the line of 7.4 |
| `doc/tunes/deferred.json` with R8 set at rows 5 and 6 | `ymxs-check`; the two rule 1 lines that rest on the reckoning, of the square to row 6 and of the deferred start from there (SPEC.md 6.3) |
| `doc/tunes/deferred.json` as version 4, and without its `deferred` column, in JSON and in CSV | `ymxs-check` on the JSON, `ymxs-csv-to-json` on the CSV; version 4 reads, and version 10 without the column exits with 1 and the line of json.md 8.1 or csv.md 5.1 |
| `doc/tunes/example.json` followed by `xyz` | `ymxs-merge`; exit 1, standard output empty, and `this is not JSON: ` in both, the parser's message after it compared in neither |
| a YM3! dump of one frame as a stored LHA member, its unpacked size that of the dump and 14 bytes above it | `ym-to-ymxs`; the second exits with 1 and `LHA member is truncated` (ym.md 3.1) |
| `src/test/resources/packed.ym` | `ym-to-ymxs -r-1` and `-r-2147483648`: exit 2 and `-rROW is not a row number` (9.2) |
| `doc/tunes/example.json` with a start of source 5 and no `target` column, and a root, tune or source that is a number, an array, `null` or a text | `ymxs-check`; exit 1 and the line of the first value read (json.md 7.1 step 8, 8.2) |
| `doc/tunes/example.csv` with a `repeat` cell of `x` before a `value` cell of `y`, a `count` cell with a `"`, a `\` or a control character in it, and timer tables named with them | `ymxs-csv-to-json`; exit 1 and the line of csv.md 5.1, the cell or name as read |
| `doc/tunes/example.json` with a title of a character outside the Basic Multilingual Plane | `ymxs-json-to-csv`, then `ymxs-csv-to-json` on that output; the character counted as two (1.7) |
| a YM6! dump whose name has a `"`, a `\` and a control character in it and whose author has bytes above 127, and 12 bytes opening with `a"\` and a control character | `ym-to-ymxs`; the name and the author as they are (9.4), and the opening bytes as ym.md 3 defines |
| `doc/tunes/fade.json` and `doc/conformance/tunes/transformations.json`, tunes through transformations | `ymxs-check`; `ymxs-json-to-csv`; `ymxs-csv-to-json` on that output, equal to `ymxs-merge` on the file and to `fade.json` byte for byte; the two concatenated through `ymxs-merge` |
| a tune of version 7 with a transformation of the empty name | `ymxs-json-to-csv`, the name a row line of `""` (csv.md 2.5); `ymxs-csv-to-json` and `ymxs-json-to-csv` on that output, the CSV byte for byte |
| a tune of version 7 in JSON with each condition version 7 adds to json.md 8.1, numbers of X written `1e1`, `1.50` and `-0`, and a transformation name with a line feed, and with a carriage return | `ymxs-check`, and `ymxs-json-to-csv` for the two names; exit 1 and the line of json.md 8.1, X with each number as written in the file, or of 7.4, the name written as 7.4 defines |
| that tune in JSON as version 6 without its remap (json.md 6.8), with an entry of `"x"` and a `mapping` column of `"x"` | `ymxs-check`; exit 0, the `transformations` key and the `mapping` column skipped (json.md 2.4) |
| that tune in CSV with each condition version 7 adds to csv.md 5.1, a `mapping` cell of an Arabic-Indic digit, and a `value` cell of Arabic-Indic digits | `ymxs-csv-to-json`; exit 1 and the line of csv.md 5.1 (csv.md 1.7) |
| that tune in CSV with a `mapping` cell of `1`, U+00A0 and `1` | `ymxs-csv-to-json`; exit 1 and the line of SPEC.md 1.11 of a mapping of 2 parts on `setR8` (csv.md 1.3, 3.10) |
| that tune in CSV with a `value` cell ending in U+00A0 | `ymxs-csv-to-json`; exit 0 (csv.md 1.3, 1.7) |
| that tune in CSV with an `entry` block of 16 row lines | `ymxs-csv-to-json`; exit 0 |
| that tune in CSV with an `entry` block of 257 row lines, and with the block absent | `ymxs-csv-to-json`; exit 1 and the line `the transformation has E entries` of SPEC.md 1.11, E 257 or 0 (csv.md 3.12) |
| that tune in CSV with an `entry` block of 16 row lines and a `value` cell of 16 | `ymxs-csv-to-json`; exit 1 and the line of SPEC.md 1.11 of a key above 15 |
| that tune in CSV as version 6 and as version 4 with its `transformation` and `entry` blocks, with each of the two alone, the `entry` block alone also with an `entry` cell of `x`, and with the `entry` block first | `ymxs-csv-to-json`; exit 1 and the line of csv.md 5.1 of a block of any other name for the first of the two in file order, the line of the tools of 0.6.0 (csv.md 3.10, 4.1 step 5) |
| that tune in CSV as version 6 without the two blocks and its remap, with a `mapping` cell of `x` | `ymxs-csv-to-json`; exit 0, the `mapping` column skipped (csv.md 3.10) |
| that tune in CSV as version 6 without the two blocks, its remap kept | `ymxs-csv-to-json`; exit 1 and the line of csv.md 5.1 of a `shape` cell of 3 in a file of version 6 or before |
| that tune in JSON with each condition version 7 adds to SPEC.md 1.11, a change of the mapping read against the `Start` after it included, through transformations of 0, 1, 16, 255, 256 and 257 entries | `ymxs-check`; exit 1 and the lines of SPEC.md 1.11 in the order of 1.12; for 0 and 257 entries the line `the transformation has E entries` and the lines of its entries, with no line of a value through it |
| that tune in JSON through a transformation of 255 entries, each 0 to 255 | `ymxs-check`; exit 0 |
| that tune in JSON through a table of 16 entries and one of 256, both named `half` | `ymxs-check`, exit 0; `ymxs-merge`, which writes two transformations (SPEC.md 3.6.2) |
| that tune in JSON through two transformations listed in the other order than json.md 6.9 numbers them, an entry of 300 in one, and an entry above 255 in each | `ymxs-check`; exit 1 and the lines of the entries, prefixed `transformation F, NAME: `, F the number of json.md 6.9, in that number order (SPEC.md 1.12) |
| that tune in JSON with a source of 0, 1 and 20 at the `Start` and at the change through a table of 16 entries, entry 0 of 40 and entry 1 of 300 | `ymxs-check`; exit 1, the line of entry 1, then at the `Start` the line of a key of 20 above 15 and the line of 0 mapped to 40, and at the change the two in row order (SPEC.md 1.12) |
| a tune of version 7 in JSON with two sources of one row of 16 under two names, started on R8 at rows 0 and 1, a remap at row 2 through 16 entries, and the first started again at row 3 | `ymxs-check`; exit 1 and the line of a key above 15 for each source, prefixed `start of row 0: ` and `start of row 1: ` (SPEC.md 1.12) |
| a tune of version 7 in JSON with a source or a transformation named with a line feed, and named with a carriage return, the name in a line prefixed `transformation F, NAME: ` or in a line of json.md 8.1 | `ymxs-check`, and `ymxs-json-to-csv` for the line prefixed `transformation F, NAME: `; exit 1 and that line as one line, the two characters `\n` in place of the line feed and `\r` in place of the carriage return (SPEC.md 1.12, json.md 8.1) |
| a tune of version 7 in CSV with a source or a transformation named with a carriage return, the name in a line prefixed `transformation F, NAME: ` or in a line of csv.md 5.1, and a tune of version 3 in CSV with a source so named and a row of several values | `ymxs-csv-to-json`; exit 1 and that line as one line, the two characters `\r` in place of the carriage return (SPEC.md 1.12, csv.md 5.1) |
| a tune of version 7 in JSON and in CSV with a source of one value a row started on a target of two registers, and of two values on a target of one, the row of the start setting a register above its most | `ymxs-check` on the JSON, `ymxs-csv-to-json` on the CSV; exit 1 and the one line `a source of W values a row on setRn, which reads U` of json.md 8.1 or csv.md 5.1, the line of the register unreported (SPEC.md 3.2.1) |
| that tune in JSON and in CSV with the start of a source of one value a row on a target of two registers mapping through transformation 2, and the start of a source of two values on a target of one with a `count` of `x` | `ymxs-check` on the JSON, `ymxs-csv-to-json` on the CSV; exit 1 and the line of json.md 8.1 or csv.md 5.1 of the `mapping` or of the `count`, since a reader verifies the values a row after the columns of a start (json.md 7.1 step 8, csv.md 4.1 step 6) |
| a tune of version 7 with a source of no rows started on a target of two registers: in JSON an empty `values`, and in CSV no `value` block and a `value` block of no row line | `ymxs-check` on the JSON, `ymxs-csv-to-json` on the CSV; exit 1 and the line `a source of 1 values a row on setNoiseB, which reads 2` of json.md 8.1 or csv.md 5.1 (json.md 4.2, csv.md 3.6) |
| `doc/tunes/cut.json` with the cut of its start ending past its source, a change of the cut that ends before it begins, and a change of the cut ending past the source, in JSON and in CSV | `ymxs-check` on the JSON, `ymxs-csv-to-json` on the CSV; exit 1 and the lines of SPEC.md 1.11 in the order of 1.12, the last prefixed `start of row 0: ` |
| `doc/tunes/cut.json` with a `Stop` before its last change of the cut | `ymxs-check`; one warning, the rule 3 line of the second `Stop`: a change on an idle timer leaves it idle and is within the rules (SPEC.md 4.3, 6.5) |

**11.5 Where the trees differ.** Each row is one input on which the two
trees differ, read off invocations of both.

| input | the Java tree | the Go tree |
|---|---|---|
| an input that is not JSON | `this is not JSON: ` and the message of the Java parser | `this is not JSON: ` and the message of the Go parser |
| an input that is not JSON, through `ymxs-merge` | the line above and a second line with the parser's location (8.1) | one line |
| a JSON text with an unpaired surrogate escape, such as `\ud800` | the character written as `?`, on standard error and in the output of `ymxs-json-to-csv` and `ymxs-merge` | the character written as U+FFFD, on standard error and in the output of `ymxs-json-to-csv` and `ymxs-merge` |

The three rows come from the two JSON parsers: the messages of the two
differ, and the Java parser reads an unpaired surrogate escape as a lone
UTF-16 surrogate, which the UTF-8 encoder of the output writes as `?`, where
the Go parser reads it as U+FFFD.

**11.6 The whole suite.** `bin/suite [maven argument ...]` runs the Java
suite as `.github/workflows/test.yml` runs it. It writes
`target/classpath.txt`, which `PipeTest` and `ParityTest` read and the
test phase alone leaves unwritten, runs `mvn test`, and reads the count of
skipped tests off the run. A skipped test is a check that did not run, so
a count above 0 ends the script with exit 1 and the lines that report it,
and go absent from the path ends it with exit 2 before the suite starts. A
bare `mvn test` skips every test of `PipeTest` and `ParityTest` and
reports a green run.

---

## 12. A release

**12.1** `release/publish.sh` builds the five tools from the Go tree for
`win-x64`, `win-arm64`, `osx-x64`, `osx-arm64`, `linux-x64` and
`linux-arm64`, one zip a platform in `dist/release`, named
`ymxs-tools-<platform>-v<version>.zip`, each of the five executables, the
Windows ones with `.exe`, each running by itself.

**12.2** The version is the script's one argument, or the first
`<version>` of `pom.xml`.

**12.3** `TARGETS`, a space-separated list of platforms of 12.1, limits
the build to those; a platform outside 12.1 ends the script with
`publish: <target> is not a platform this builds` and exit 1. `OUT`, a
directory, replaces `dist`.

**12.4** After the zips, `release/manifest.sh` writes
`dist/release/MANIFEST.txt`: each zip's name, size and sha256, what it
contains, and the source commit. Where the host is macOS or Linux on x64
or arm64 and its platform was built, the script runs the host's
executables from a directory outside the repository,
`src/test/resources/packed.ym` through `ym-to-ymxs`, `ymxs-check`,
`ymxs-json-to-csv` and `ymxs-csv-to-json`, and reports the byte count of
the JSON.

**12.5** [RELEASES.md](RELEASES.md) lists the releases. The Go tree is the
module `github.com/odipar/ymxs/go`, a version of it a tag of that
directory, `go/v0.14.1` beside `v0.14.1`.
