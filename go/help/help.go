// Package help has the help of each tool, for -help, -h and --help, and the
// release, for -version and --version. The help is in the file <tool>.txt here
// and the release in version.txt. The Java build copies them too. The Java and
// Go tools therefore write the same text (doc/tools.md 3.8).
package help

import (
	"embed"
	"fmt"
	"os"
	"slices"
	"strings"
)

//go:embed *.txt
var texts embed.FS

// Flags has the three names of the flag for the help, and Versions the two of
// the flag for the release.
var (
	Flags    = []string{"-help", "-h", "--help"}
	Versions = []string{"-version", "--version"}
)

// release is the word in the link of a text that Text replaces with the
// release.
const release = "VERSION"

// has reports whether args has one of the names.
func has(args, names []string) bool {
	return slices.ContainsFunc(args, func(arg string) bool {
		return slices.Contains(names, arg)
	})
}

// Asked reports whether args has a flag for the help or the release. The tool
// then does no other work.
func Asked(args []string) bool {
	return has(args, Flags) || has(args, Versions)
}

// Version returns the release of the tools, such as 0.19.6.
func Version() string {
	return strings.TrimSpace(read("version"))
}

// Text returns the help of a tool. Its link is to the documents of the
// release.
func Text(tool string) string {
	return strings.ReplaceAll(read(tool), release, Version())
}

// read returns a file of this directory.
func read(name string) string {
	text, err := texts.ReadFile(name + ".txt")
	if err != nil {
		panic("no help for " + name)
	}
	return string(text)
}

// Of prints the help of a tool or its release, and exits with 0, if args has
// one of the flags. With both, it prints the help. This comes before the other
// arguments and standard input are read. If the text cannot be written, the
// exit code is 2, as for the output of a tool (doc/tools.md 3.5).
func Of(tool string, args []string) {
	if !Asked(args) {
		return
	}
	text := tool + " " + Version() + "\n"
	if has(args, Flags) {
		text = Text(tool)
	}
	if _, err := os.Stdout.WriteString(text); err != nil {
		fmt.Fprintln(os.Stderr, tool+": cannot write standard output")
		os.Exit(2)
	}
	os.Exit(0)
}
