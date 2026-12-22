# Check a build of ym-to-ymxs

**1.** Run the shared cases of [`ym-to-ymxs`](../../doc/tools.md#9-ym-to-ymxs)
through a command. From `go/`, for the Java tool of this repository:

```bash
go run ./cases/check ../bin/ym-to-ymxs
```

From any directory, use the [release tag](../../doc/RELEASES.md), 0.16.0 or
later, without the `go/` prefix of the Go tag:

```bash
go run github.com/odipar/ymxs/go/cases/check@v0.17.0 path/to/ym-to-ymxs
```

Arguments after the program come before those of a case, for example
`node ymxs-node.mjs ym-to-ymxs`.

| Exit code | Result |
|---|---|
| 0 | Every case passes |
| 1 | A line for each difference in exit code, output or report |
| 2 | No command, or a command that does not start |

**2. In a Go test,** `cases.Check` has the same lines, and none where the
command passes.

```go
lines, err := cases.Check("path/to/ym-to-ymxs")
```

**3. Files.** [cases.json](cases.json) lists the cases. All text is UTF-8.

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
| Effects | Square, buzzer, recordings, preemption, a recording cut at repeat, a sinus and a missing sample (ym.md 5 to 7) |
| Errors of a dump | Every line of ym.md 3 and 3.1 |

**5. Compatibility.** The cases differ from earlier releases in these
calls.

| Call | Releases | Their result | The cases |
|---|---|---|---|
| A YM5 or YM6 dump with a comment | Through 0.16.0 | A tune without `comments` | The comment as `comments` |
| A frame count above 1,048,576 | Through 0.17.0 | A tune, or an error of the bytes left | An error of the frame count |
| An `-lh5-` archive with a damaged code table | Through 0.17.0 | Exit 2 with a stack trace | Exit 1 with a line |
| An `-lh5-` archive that ends before its unpacked size | Through 0.17.0 | Zero bytes after the end, exit 0 | Exit 1 with a line |

**6. Maintenance.** `cases_test.go` builds each input from its fields and
compares the file. It writes a missing input or output and fails. Read a
new output against ym.md before the commit. A change of the version the
tools write changes every output: delete the files of `output/` and run
`go test ./cases` twice.
