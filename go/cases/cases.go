// Package cases has the test cases for any build of ym-to-ymxs: an input and
// arguments, with the exit code, the output and the report that belong to
// them (README.md).
//
//	differences, err := cases.Check("path/to/ym-to-ymxs")
//
// check/ does the same from the command line.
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

// Case is one run of the tool, with the expected result.
type Case struct {
	Name   string
	Args   []string
	Input  []byte
	Exit   int
	Output []byte // standard output, empty for an error
	Report string // standard error, without its last line feed
}

// entry is a case in cases.json. Input is a file in input/. Output is a file
// in output/, the name of a help text, or empty.
type entry struct {
	Name   string   `json:"name"`
	Input  string   `json:"input"`
	Args   []string `json:"args"`
	Exit   int      `json:"exit"`
	Output string   `json:"output"`
	Report string   `json:"report"`
}

// entries returns the cases in cases.json.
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

// All returns every case, in the order of cases.json.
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

// Result is the exit code, output and report of a run.
type Result struct {
	Exit   int
	Output []byte
	Report []byte
}

// Run runs the command with the arguments and the input of the case. The
// command is a program and its first arguments. It returns an error where the
// program does not start.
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

// Compare returns a line for each difference with the case: in the exit code,
// the output and the report, byte for byte.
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

// first returns the first line that differs, of both texts.
func first(got, want string) string {
	one, other := strings.SplitAfter(got, "\n"), strings.SplitAfter(want, "\n")
	at := 0
	for at < len(one)-1 && at < len(other)-1 && one[at] == other[at] {
		at++
	}
	return fmt.Sprintf("line %d: %q, and the case has %q", at+1, one[at], other[at])
}

// Check runs every case with the command, four at a time, and returns the
// lines of Compare in the order of the cases. It returns an error where the
// command does not start.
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
