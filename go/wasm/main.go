// Command wasm is the five tools in one program, for WebAssembly: its first
// argument is the name of a tool, and the arguments after it are the
// arguments of that tool. Built with GOOS=wasip1 GOARCH=wasm it is ymxs.wasm,
// a WASI command module that reads standard input, writes standard output and
// standard error, and exits with the code of the tool (doc/tools.md 13).
//
//	ymxs.wasm ymxs-check -silent < tune.ymxs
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

// tools is each tool by its name (doc/tools.md 2).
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
	// A tool reads its flags from os.Args[1:], so its name is os.Args[0], as
	// it is for the executable.
	os.Args = os.Args[1:]
	tools[os.Args[0]]()
}
