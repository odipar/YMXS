// Package tool is the part that all tools share. A tool reads standard input,
// writes its result to standard output, and reports progress, warnings and
// errors on standard error. So tools can be connected in a pipe, and a file
// that the output is redirected to has only the result.
//
// With -silent a tool reports only warnings and errors.
//
// The exit codes:
//
//	0  the tool completed
//	1  the input has an error
//	2  the call is wrong, or a read or a write failed
package tool

import (
	"fmt"
	"io"
	"os"
	"slices"

	"github.com/odipar/ymxs/go/check"
	"github.com/odipar/ymxs/go/internal/text"
	"github.com/odipar/ymxs/go/ymxs"
)

// Done is the exit code of a tool that completed.
const Done = 0

// Wrong is the exit code for an error in the input.
const Wrong = 1

// Failed is the exit code for a wrong call, or a read or a write that failed.
const Failed = 2

// Silent is the flag to report only warnings and errors.
const Silent = "-silent"

// Unheard is the flag to leave out the periods of silent tones and noise. It
// is for the tools that read a structure (doc/tools.md 3.9).
const Unheard = "-unheard"

// Tool is the name of a tool, and whether it reports progress. filters is
// whether -unheard is set, and left the number of values it left out.
type Tool struct {
	named   string
	reports bool
	filters bool
	left    int
	in      io.Reader
	out     io.Writer
	err     io.Writer
	exit    func(int)
}

// Of returns a tool with this name, and its other arguments. The flags that
// every tool has are removed from args. flags are those that only this tool
// has. A tool without them reads a structure and has -unheard, and an
// argument that is left after that is a wrong call. Another tool has -unheard
// where it is one of flags.
func Of(named string, args []string, flags ...string) (*Tool, []string) {
	t := &Tool{named: named, reports: true,
		in: os.Stdin, out: os.Stdout, err: os.Stderr, exit: os.Exit}
	filters := len(flags) == 0 || slices.Contains(flags, Unheard)
	var rest []string
	for _, arg := range args {
		switch {
		case arg == Silent:
			t.reports = false
		case arg == Unheard && filters:
			t.filters = true
		default:
			rest = append(rest, arg)
		}
	}
	if len(flags) == 0 && len(rest) > 0 {
		t.Wrong(Failed, named+" reads its input on standard input and writes it on"+
			" standard output. Its flags are "+Unheard+", "+Silent+", -help and -version.")
	}
	return t, rest
}

// Text returns standard input as text. Input that is not UTF-8 is an error
// (doc/tools.md 1.7).
func (t *Tool) Text() string {
	said, err := text.Decoded(t.Bytes())
	if err != nil {
		t.Wrong(Wrong, err.Error())
	}
	return said
}

// Bytes returns standard input as bytes.
func (t *Tool) Bytes() []byte {
	read, err := io.ReadAll(t.in)
	if err != nil {
		t.Wrong(Failed, "cannot read standard input: "+err.Error())
	}
	return read
}

// Write writes the result to standard output.
func (t *Tool) Write(said string) {
	t.WriteBytes([]byte(said))
}

// WriteBytes writes a file to standard output.
func (t *Tool) WriteBytes(file []byte) {
	if _, err := t.out.Write(file); err != nil {
		t.Wrong(Failed, "cannot write standard output")
	}
}

// Characters returns the number of characters as the Java tools count them,
// in UTF-16 (tools.md 1.7). A character outside the Basic Multilingual Plane
// counts as two.
func Characters(said string) int {
	count := 0
	for _, one := range said {
		count++
		if one > 0xFFFF {
			count++
		}
	}
	return count
}

// Count returns a number with its noun, singular or plural: "1 row", "2
// rows".
func Count(count int, one, many string) string {
	if count == 1 {
		return fmt.Sprintf("%d %s", count, one)
	}
	return fmt.Sprintf("%d %s", count, many)
}

// Report reports progress on standard error, unless -silent is set.
func (t *Tool) Report(said string) {
	if t.reports {
		fmt.Fprintln(t.err, t.named+": "+said)
	}
}

// Note writes an indented line to standard error, with -silent too.
func (t *Tool) Note(said string) {
	fmt.Fprintln(t.err, "  "+said)
}

// Reports returns whether progress is reported.
func (t *Tool) Reports() bool {
	return t.reports
}

// Filters returns whether -unheard is set.
func (t *Tool) Filters() bool {
	return t.filters
}

// Heard returns the multi for the output. With -unheard its tunes leave out
// the periods of silent tones and noise.
func (t *Tool) Heard(multi ymxs.Multi) ymxs.Multi {
	if !t.filters {
		return multi
	}
	tunes := make([]ymxs.Tune, len(multi.Tunes))
	for at, tune := range multi.Tunes {
		var left int
		tunes[at], left = check.Unheard(tune)
		t.left += left
	}
	return ymxs.Multi{Tunes: tunes}
}

// Warnings reports the warnings of SPEC.md 6 for every tune, one on each
// line, and returns how many there are. With -unheard the number of values
// that Heard left out comes before them, as a progress line.
//
// Every tool that reads a tune does this, so that a writer sees them without
// a separate check. They are reported with -silent too, since they are about
// the tune and not about the progress of the tool.
func (t *Tool) Warnings(multi ymxs.Multi) int {
	if t.filters {
		t.Report(Count(t.left, "period value", "period values") +
			" of silent voices left out")
	}
	count := 0
	for at, tune := range multi.Tunes {
		for _, one := range check.Writing(tune) {
			named := ""
			if len(multi.Tunes) != 1 {
				named = fmt.Sprintf("tune %d: ", at+1)
			}
			fmt.Fprintln(t.err, t.named+": warning: "+named+one)
			count++
		}
	}
	return count
}

// Named returns the name of the tool.
func (t *Tool) Named() string {
	return t.named
}

// Wrong reports an error and exits with that code. It never returns.
func (t *Tool) Wrong(with int, said string) {
	fmt.Fprintln(t.err, t.named+": "+said)
	t.exit(with)
	panic(said) // os.Exit does not return
}

// Usage reports a wrong call, and exits with 2.
func (t *Tool) Usage(said string) {
	t.Wrong(Failed, said)
}
