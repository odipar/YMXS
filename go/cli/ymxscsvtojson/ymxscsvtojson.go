// Package ymxscsvtojson is the tool ymxs-csv-to-json: it reads CSV on
// standard input and writes JSON on standard output (doc/json.md).
//
// cmd/ymxs-csv-to-json is the program of this package and wasm/ has it by
// name. Another module can call Main.
package ymxscsvtojson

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
	help.Of("ymxs-csv-to-json", os.Args[1:])
	t, _ := tool.Of("ymxs-csv-to-json", os.Args[1:])
	said := t.Text()
	multi, err := csv.Read(said)
	if err != nil {
		t.Wrong(tool.Wrong, err.Error())
	}
	multi = t.Heard(multi)
	json := text.Write(multi)
	t.Warnings(multi)
	t.Write(json)
	rows := 0
	for _, tune := range multi.Tunes {
		rows += len(ymxs.Rows(tune))
	}
	t.Report(fmt.Sprintf("%s, %s, %s in and %d out",
		tool.Count(len(multi.Tunes), "tune", "tunes"), tool.Count(rows, "row", "rows"),
		tool.Count(tool.Characters(said), "character", "characters"),
		tool.Characters(json)))
}
