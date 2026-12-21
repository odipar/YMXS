// Package help is the text each tool writes for -help, -h or --help: one
// file a tool, <tool>.txt in this directory. The Java build copies the same
// files onto its class path, so both trees write the same bytes
// (doc/tools.md 3.8).
package help

import (
	"embed"
	"fmt"
	"os"
	"slices"
)

//go:embed *.txt
var texts embed.FS

// Flags is the three names of the flag.
var Flags = []string{"-help", "-h", "--help"}

// Asked is whether args has one of the three names.
func Asked(args []string) bool {
	return slices.ContainsFunc(args, func(arg string) bool {
		return slices.Contains(Flags, arg)
	})
}

// Text is the help of the tool named, as the file has it.
func Text(tool string) string {
	text, err := texts.ReadFile(tool + ".txt")
	if err != nil {
		panic("no help for " + tool)
	}
	return string(text)
}

// Of writes the help of the tool named on standard output and exits with 0
// where args has one of the three names, before any other argument or
// standard input is read; otherwise it returns. A write that fails exits
// with 2, as for the output of a tool (doc/tools.md 3.5).
func Of(tool string, args []string) {
	if !Asked(args) {
		return
	}
	if _, err := os.Stdout.WriteString(Text(tool)); err != nil {
		fmt.Fprintln(os.Stderr, tool+": cannot write standard output")
		os.Exit(2)
	}
	os.Exit(0)
}
