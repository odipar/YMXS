// Package ymxscheck is the tool ymxs-check: it checks the tunes on standard
// input, and copies the same text to standard output, so that it can be part
// of a pipe (tools.md 6).
//
// With an error, in the file or in a tune, a player cannot play the tune. The
// output is then empty and the exit code 1, so that the rest of the pipe does
// not go on with it.
//
// With a warning a tune breaks a rule of SPEC.md 6. It plays, but may sound
// different from what its writer meant. Only the writer can judge that, so
// the text is copied and the exit code is 0. With -unheard the tool writes
// the tunes itself, without the periods that rule 5 reports.
//
// cmd/ymxs-check is the program of this package and wasm/ has it by name.
// Another module can call Main.
package ymxscheck

import (
	"os"

	"github.com/odipar/ymxs/go/help"
	"github.com/odipar/ymxs/go/internal/text"
	"github.com/odipar/ymxs/go/tool"
	"github.com/odipar/ymxs/go/ymxs"
)

// Main runs the tool on os.Args and the standard streams, and exits with an
// exit code of doc/tools.md 3.6.
func Main() {
	help.Of("ymxs-check", os.Args[1:])
	t, _ := tool.Of("ymxs-check", os.Args[1:])
	said := t.Text()
	multi, err := text.Read(said)
	if err != nil {
		t.Wrong(tool.Wrong, err.Error())
	}
	if t.Filters() {
		multi = t.Heard(multi)
		said = text.Write(multi)
	}
	t.Write(said)
	rows := 0
	sources := 0
	for _, tune := range multi.Tunes {
		rows += len(ymxs.Rows(tune))
		sources += len(tune.Sources)
	}
	t.Report(tool.Count(len(multi.Tunes), "tune", "tunes") + ", " +
		tool.Count(rows, "row", "rows") + ", " + tool.Count(sources, "source", "sources"))
	warnings := t.Warnings(multi)
	if warnings == 0 {
		t.Report("every rule of SPEC.md 6 is satisfied")
	} else {
		t.Report(tool.Count(warnings, "warning", "warnings"))
	}
}
