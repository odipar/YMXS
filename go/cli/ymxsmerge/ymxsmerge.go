// Package ymxsmerge is the tool ymxs-merge: it reads several files on
// standard input, one after another, and writes one with all their tunes, in
// the same order (tools.md 8).
//
//	cat one.json two.json | ymxs-merge > both.json
//
// cmd/ymxs-merge is the program of this package and wasm/ has it by name.
// Another module can call Main.
package ymxsmerge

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
	help.Of("ymxs-merge", os.Args[1:])
	t, _ := tool.Of("ymxs-merge", os.Args[1:])
	read, err := text.ReadAll(t.Text())
	if err != nil {
		t.Wrong(tool.Wrong, err.Error())
	}
	var tunes []ymxs.Tune
	for _, one := range read {
		tunes = append(tunes, one.Tunes...)
	}
	if len(tunes) == 0 {
		t.Wrong(tool.Wrong, "no tune to merge: a multi is one tune at least")
	}
	multi := t.Heard(ymxs.Multi{Tunes: tunes})
	t.Warnings(multi)
	t.Write(text.Write(multi))
	t.Report(tool.Count(len(read), "file", "files") + " with " +
		tool.Count(len(tunes), "tune", "tunes"))
}
