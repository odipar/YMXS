// Package help has the help of each tool, for -help, -h and --help. It is in
// the file <tool>.txt here, which the Java build copies too. The Java and Go
// tools therefore write the same text (doc/tools.md 3.8).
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

// Asked reports whether args has one of these flags.
func Asked(args []string) bool {
	return slices.ContainsFunc(args, func(arg string) bool {
		return slices.Contains(Flags, arg)
	})
}

// Text returns the help of a tool.
func Text(tool string) string {
	text, err := texts.ReadFile(tool + ".txt")
	if err != nil {
		panic("no help for " + tool)
	}
	return string(text)
}

// Of writes the help and exits with 0 where args has one of these flags, and
// otherwise returns. This comes before any other argument or the input is
// read. The exit code is 2 where the write fails (doc/tools.md 3.5).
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
