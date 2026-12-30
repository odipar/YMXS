// Package ymxsjsontocsv is the tool ymxs-json-to-csv: it reads JSON on
// standard input and writes CSV on standard output (doc/csv.md).
//
// cmd/ymxs-json-to-csv is the program of this package and wasm/ has it by
// name. Another module can call Main.
package ymxsjsontocsv

import (
	"fmt"
	"os"

	"github.com/odipar/ymxs/go/csv"
	"github.com/odipar/ymxs/go/help"
	"github.com/odipar/ymxs/go/internal/text"
	"github.com/odipar/ymxs/go/tool"
	"github.com/odipar/ymxs/go/ymxs"
)

// Main runs the tool on os.Args and the standard streams, and exits with an
// exit code of doc/tools.md 3.6.
func Main() {
	help.Of("ymxs-json-to-csv", os.Args[1:])
	t, _ := tool.Of("ymxs-json-to-csv", os.Args[1:])
	said := t.Text()
	multi, err := text.Read(said)
	if err != nil {
		t.Wrong(tool.Wrong, err.Error())
	}
	multi = t.Heard(multi)
	written, err := csv.Write(multi)
	if err != nil {
		t.Wrong(tool.Wrong, err.Error())
	}
	t.Warnings(multi)
	t.Write(written)
	rows := 0
	for _, tune := range multi.Tunes {
		rows += len(ymxs.Rows(tune))
	}
	t.Report(fmt.Sprintf("%s, %s, %s in and %d out",
		tool.Count(len(multi.Tunes), "tune", "tunes"), tool.Count(rows, "row", "rows"),
		tool.Count(tool.Characters(said), "character", "characters"),
		tool.Characters(written)))
}
