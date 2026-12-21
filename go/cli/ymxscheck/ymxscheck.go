// Package ymxscheck is the tool ymxs-check: cmd/ymxs-check runs it as an
// executable, wasm/ runs it by name, and another module can call Main.
//
// The tool reads a tune on standard input, writes the same text on standard
// output, and puts the faults on standard error. It runs in a pipe and
// leaves what passes through it unchanged.
//
// It separates two kinds of fault.
//
// An error is a tune no player plays: text outside this form, or a
// structure outside the two chips. Standard output stays empty and the
// exit is 1, so the pipe stops rather than passing broken data on.
//
// A warning is a tune that plays, but not as written: it breaks a rule of
// doc/SPEC.md 6. The tune passes through and the exit is 0, since a player
// plays it and only the writer can judge the result.
package ymxscheck

import (
	"os"

	"github.com/odipar/ymxs/go/help"
	"github.com/odipar/ymxs/go/text"
	"github.com/odipar/ymxs/go/tool"
	"github.com/odipar/ymxs/go/ymxs"
)

// Main runs the tool on os.Args and the standard streams, and exits with
// the code of doc/tools.md 3.6.
func Main() {
	help.Of("ymxs-check", os.Args[1:])
	t, _ := tool.Of("ymxs-check", os.Args[1:])
	said := t.Text()
	multi, err := text.Read(said)
	if err != nil {
		t.Wrong(tool.Wrong, err.Error())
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
