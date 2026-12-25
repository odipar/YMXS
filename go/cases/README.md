# Check a build of ym-to-ymxs

There is more than one build of
[`ym-to-ymxs`](../../doc/tools.md#9-ym-to-ymxs), and all must have the
same output. These cases check any of them: each has an input, and the
output, report and exit code that belong to it.

**1. From the command line.** This checks the Java tool of this
repository. Run it from `go/`.

```bash
go run ./cases/check ../bin/ym-to-ymxs
```

This checks a tool from any directory. The version is a
[release tag](../../doc/RELEASES.md) of 0.16.0 or later, without the `go/`
before it.

```bash
go run github.com/odipar/ymxs/go/cases/check@v0.19.2 path/to/ym-to-ymxs
```

The command can have arguments, for example
`node ymxs-node.mjs ym-to-ymxs`. Those of a case come after them.

| Exit code | Result |
|---|---|
| 0 | Every case passes |
| 1 | A line for each difference in exit code, output or report |
| 2 | No command, or a command that does not start |

With `go run` the exit code is 1 in place of 2. For the exact code, build
the program in `go/`: `go build -o check ./cases/check`.

**2. In a Go test.** `cases.Check` returns the same lines. The list is
empty where every case passes.

```go
lines, err := cases.Check("path/to/ym-to-ymxs")
```

**3. Files.** [cases.json](cases.json) lists the cases, in UTF-8, with
these fields.

| Field | Value |
|---|---|
| `name` | A name of one case |
| `input` | Standard input, a file of [input](input) |
| `args` | The arguments |
| `exit` | The exit code (tools.md 3.6) |
| `output` | Standard output, a file of [output](output). `help:<tool>` is the text of [help](../help), and an empty name is empty output. |
| `report` | Standard error without its last line feed |

**4. Coverage.**

| Subject | Cases |
|---|---|
| Formats | YM3!, YM3b, YM5! and YM6!, bare and in an archive (ym.md 2) |
| Loop frame | Inside the dump, at the last row, at the row count and above it (ym.md 8.3) |
| `-r`, `-rROW` | Each valid form, rows past the last, invalid numbers, two options (tools.md 9.2, 9.3) |
| Other flags | `-silent` with and without an error, help, unknown arguments (tools.md 3) |
| Texts | Outer spaces, a quote, a backslash, a control character, a byte above 127 |
| Samples | Levels, and each of the 256 bytes of linear sound (ym.md 2.2) |
| Effects | Square, buzzer, recordings, preemption, a recording cut at repeat, a sinus and a missing sample, two effects on one register, a recording across the last row (ym.md 5 to 7) |
| Silent periods | By the volume and by R7, under an effect, at the repeat row, and that of the noise (ym.md 6.6) |
| Errors of a dump | Every line of ym.md 3 and 3.1 |

**5. Earlier releases.** They fail some of the cases, because the tool
has changed since.

| Call | Releases | Their result | The cases |
|---|---|---|---|
| A YM5 or YM6 dump with a comment | Through 0.16.0 | A tune without `comments` | The comment as `comments` |
| A frame count above 1,048,576 | Through 0.17.0 | A tune, or an error of the bytes left | An error of the frame count |
| An `-lh5-` archive with a damaged code table | Through 0.17.0 | Exit 2 with a stack trace | Exit 1 with a line |
| An `-lh5-` archive that ends before its unpacked size | Through 0.17.0 | Zero bytes after the end, exit 0 | Exit 1 with a line |
| A dump with a silent tone or silent noise, as most cases have | Through 0.18.0 | Rows that set its period | Rows without it (ym.md 6.6) |
| A YM5 or YM6 dump with samples of linear sound | Through 0.19.1 | The high four bits of each byte as its level | The nearest level (ym.md 2.2) |
| A YM3b dump with a loop frame above 0 | Through 0.19.1 | Repeat at row 0, and a remark with a wrong loop frame | Repeat at the loop frame (ym.md 2.6) |
| An archive with a wrong CRC-16 | Through 0.19.2 | A wrong tune, or an error of the format | Exit 1 with a line |
| An `-lh5-` archive that ends in a code table | Through 0.19.2 | `LHA code table is damaged` | `LHA member is truncated` |
| An archive with a byte above 127 in its method | Through 0.19.2 | The byte itself in the message, from the Go tool | U+FFFD (ym.md 3.1) |
| A YM5 or YM6 dump with a master clock other than 2 MHz | Through 0.19.2 | No remark | A remark about the pitch (tools.md 9.4) |
| An `-lh5-` archive with a block of 0 codes | Through 0.19.2 | A wrong tune, or an error of the format | Exit 1 with a line |
| An `-lh5-` archive that declares 2 GB | Through 0.19.2 | Up to 2 GB unpacked, and an error of the format or the memory | Exit 1 with a line |
| A dump with two effects on one register | Through 0.19.2 | Two timers that write it in turn | One timer (ym.md 7.3) |
| A recording across the last row | Through 0.19.2 | No count of the cut | The count (ym.md 7.6) |

**6. Maintenance.** `cases_test.go` builds each input from its fields and
compares it with the file. Where an input or output file is missing, the
test writes it and fails, so that the next run passes. Compare a new
output with ym.md before you commit it. A new structure version changes
every output: delete the files in `output/` but `ym3.json`, and run
`go test ./cases` twice. Then delete `ym3.json` and run it twice again. The
package does not compile while `output/` is empty.
