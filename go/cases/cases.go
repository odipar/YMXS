// Package cases is the shared cases of ym-to-ymxs: a dump and the
// arguments of a run, and the exit code, the output and the report of that
// run (README.md). A distribution of the tool runs its command through
// Check, which has the import rules in files rather than in code:
//
//	differences, err := cases.Check("path/to/ym-to-ymxs")
//
// check/ is the same as a command, for a tool of another language.
package cases

import (
	"bytes"
	"embed"
	"encoding/json"
	"errors"
	"fmt"
	"os/exec"
	"strings"
	"sync"

	"github.com/odipar/ymxs/go/help"
)

//go:embed cases.json input output
var files embed.FS

// Case is one run of the tool and what it comes to.
type Case struct {
	Name   string
	Args   []string
	Input  []byte
	Exit   int
	Output []byte // standard output, empty where the run is an error
	Report string // standard error, without its last line feed
}

// entry is a case as cases.json has it: Input is a file of input/, and
// Output one of output/, the name of a help text, or empty.
type entry struct {
	Name   string   `json:"name"`
	Input  string   `json:"input"`
	Args   []string `json:"args"`
	Exit   int      `json:"exit"`
	Output string   `json:"output"`
	Report string   `json:"report"`
}

// entries is the list of cases.json.
func entries() []entry {
	list, err := files.ReadFile("cases.json")
	if err != nil {
		panic(err)
	}
	var out []entry
	if err := json.Unmarshal(list, &out); err != nil {
		panic("cases.json: " + err.Error())
	}
	return out
}

// All is every case, in the order of cases.json.
func All() []Case {
	var out []Case
	for _, one := range entries() {
		input, err := files.ReadFile("input/" + one.Input)
		if err != nil {
			panic(err)
		}
		var output []byte
		if tool, isHelp := strings.CutPrefix(one.Output, "help:"); isHelp {
			output = []byte(help.Text(tool))
		} else if one.Output != "" {
			if output, err = files.ReadFile("output/" + one.Output); err != nil {
				panic(err)
			}
		}
		out = append(out, Case{Name: one.Name, Args: one.Args, Input: input,
			Exit: one.Exit, Output: output, Report: one.Report})
	}
	return out
}

// Result is the exit code, the output and the report of a run.
type Result struct {
	Exit   int
	Output []byte
	Report []byte
}

// Run runs command, a program and its first arguments, with the arguments
// and the input of the case. The error is a program that does not start.
func (c Case) Run(command ...string) (Result, error) {
	if len(command) == 0 {
		return Result{}, errors.New("no command to run")
	}
	var output, report bytes.Buffer
	run := exec.Command(command[0], append(command[1:len(command):len(command)],
		c.Args...)...)
	run.Stdin, run.Stdout, run.Stderr = bytes.NewReader(c.Input), &output, &report
	err := run.Run()
	var exit *exec.ExitError
	if err != nil && !errors.As(err, &exit) {
		return Result{}, err
	}
	return Result{Exit: run.ProcessState.ExitCode(), Output: output.Bytes(),
		Report: report.Bytes()}, nil
}

// Compare is a line for each part of the result that differs from the
// case: the exit code, the output and the report, byte for byte.
func (c Case) Compare(got Result) []string {
	var out []string
	if got.Exit != c.Exit {
		out = append(out, fmt.Sprintf("%s: exit %d, and the case has %d", c.Name, got.Exit,
			c.Exit))
	}
	report := c.Report
	if report != "" {
		report += "\n"
	}
	for _, part := range []struct{ name, got, want string }{
		{"output", string(got.Output), string(c.Output)},
		{"report", string(got.Report), report},
	} {
		if part.got != part.want {
			out = append(out, c.Name+": the "+part.name+" differs at "+
				first(part.got, part.want))
		}
	}
	return out
}

// first is the first line two texts differ at, of both.
func first(got, want string) string {
	one, other := strings.SplitAfter(got, "\n"), strings.SplitAfter(want, "\n")
	at := 0
	for at < len(one)-1 && at < len(other)-1 && one[at] == other[at] {
		at++
	}
	return fmt.Sprintf("line %d: %q, and the case has %q", at+1, one[at], other[at])
}

// Check runs every case through command, four at a time, and is the lines
// of Compare in the order of the cases: none where the tool passes. The
// error is a command that does not start.
func Check(command ...string) ([]string, error) {
	all := All()
	lines := make([][]string, len(all))
	failed := make([]error, len(all))
	places := make(chan struct{}, 4)
	var runs sync.WaitGroup
	for at, one := range all {
		runs.Go(func() {
			places <- struct{}{}
			defer func() { <-places }()
			got, err := one.Run(command...)
			if err != nil {
				failed[at] = err
				return
			}
			lines[at] = one.Compare(got)
		})
	}
	runs.Wait()
	var out []string
	for at, each := range lines {
		if failed[at] != nil {
			return nil, failed[at]
		}
		out = append(out, each...)
	}
	return out, nil
}
