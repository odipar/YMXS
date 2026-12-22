// Command wasm is the five tools in one program, for WebAssembly
// (doc/tools.md 13). The first argument is the name of a tool, and the others
// are the arguments of that tool:
//
//	ymxs.wasm ymxs-check -silent < tune.ymxs
//
// Build it with GOOS=wasip1 GOARCH=wasm. It is then a WASI program that uses
// standard input, standard output, standard error and the exit code, as the
// tools do.
package main

import (
	"fmt"
	"maps"
	"os"
	"slices"
	"strings"

	"github.com/odipar/ymxs/go/cli/ymtoymxs"
	"github.com/odipar/ymxs/go/cli/ymxscheck"
	"github.com/odipar/ymxs/go/cli/ymxscsvtojson"
	"github.com/odipar/ymxs/go/cli/ymxsjsontocsv"
	"github.com/odipar/ymxs/go/cli/ymxsmerge"
)

// tools has each tool by its name (doc/tools.md 2).
var tools = map[string]func(){
	"ym-to-ymxs":       ymtoymxs.Main,
	"ymxs-check":       ymxscheck.Main,
	"ymxs-csv-to-json": ymxscsvtojson.Main,
	"ymxs-json-to-csv": ymxsjsontocsv.Main,
	"ymxs-merge":       ymxsmerge.Main,
}

func main() {
	if len(os.Args) < 2 || tools[os.Args[1]] == nil {
		fmt.Fprintln(os.Stderr, "ymxs: the first argument is the name of a tool: "+
			strings.Join(slices.Sorted(maps.Keys(tools)), ", "))
		os.Exit(2)
	}
	// A tool reads its flags from os.Args[1:], so its name has to be
	// os.Args[0].
	os.Args = os.Args[1:]
	tools[os.Args[0]]()
}
