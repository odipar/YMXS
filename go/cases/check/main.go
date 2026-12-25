// Command check runs the test cases with a build of ym-to-ymxs, and writes a
// line for each difference (cases/README.md):
//
//	go run github.com/odipar/ymxs/go/cases/check path/to/ym-to-ymxs
//
// The command can have arguments, as in check node ymxs-node.mjs ym-to-ymxs.
// Those of a case come after them.
//
// The exit code is 0 where every case passes, 1 where one differs, and 2
// where the command does not start. go run exits with 1 in place of 2.
package main

import (
	"fmt"
	"os"

	"github.com/odipar/ymxs/go/cases"
)

func main() {
	if len(os.Args) < 2 {
		fmt.Fprintln(os.Stderr, "check: check COMMAND [ARGUMENT ...] runs the shared"+
			" cases of ym-to-ymxs through COMMAND")
		os.Exit(2)
	}
	lines, err := cases.Check(os.Args[1:]...)
	if err != nil {
		fmt.Fprintln(os.Stderr, "check:", err)
		os.Exit(2)
	}
	for _, line := range lines {
		fmt.Println(line)
	}
	if len(lines) > 0 {
		fmt.Printf("check: %d differences in %d cases\n", len(lines), len(cases.All()))
		os.Exit(1)
	}
	fmt.Printf("check: %d cases pass\n", len(cases.All()))
}
