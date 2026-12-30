package help

import (
	"os"
	"strings"
	"testing"
)

// Each command in go/cmd has a help text, and each text has a command. A text
// begins with the name of the tool and ends with the URL of tools.md.
func TestEachCommandHasAText(t *testing.T) {
	commands, err := os.ReadDir("../cmd")
	if err != nil {
		t.Fatal(err)
	}
	files, err := texts.ReadDir(".")
	if err != nil {
		t.Fatal(err)
	}
	if len(commands) != 5 || len(files) != len(commands)+1 {
		t.Fatalf("%d commands and %d texts, and tools.md 2 lists five tools",
			len(commands), len(files)-1)
	}
	for _, command := range commands {
		text := Text(command.Name())
		if !strings.HasPrefix(text, command.Name()+": ") {
			t.Errorf("%s: the text begins %q", command.Name(),
				strings.SplitN(text, "\n", 2)[0])
		}
		if !strings.HasSuffix(text, "/blob/v"+Version()+"/doc/tools.md\n") {
			t.Errorf("%s: the last line is the URL of tools.md", command.Name())
		}
		for _, line := range strings.Split(text, "\n") {
			if len(line) > 78 {
				t.Errorf("%s: a line runs to %d", command.Name(), len(line))
			}
		}
	}
}

// Each of the three names is the help flag, and each of the two names is that
// of the release, at any place among the arguments.
// An argument that only begins with one is another flag.
func TestAsked(t *testing.T) {
	for _, args := range [][]string{{"-help"}, {"-h"}, {"--help"}, {"-zz", "-h"},
		{"-r2", "--help"}, {"-version"}, {"-zz", "--version"}} {
		if !Asked(args) {
			t.Errorf("%v is a call for the help or the release", args)
		}
	}
	for _, args := range [][]string{{}, {"-hz"}, {"-helpful"}, {"-silent"}, {"help"}} {
		if Asked(args) {
			t.Errorf("%v is a call of the tool", args)
		}
	}
}
