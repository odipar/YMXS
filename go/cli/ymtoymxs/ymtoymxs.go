// Package ymtoymxs is the tool ym-to-ymxs: it reads a YM dump on standard
// input, packed or not, and writes it as JSON on standard output (tools.md
// 9).
//
// With -rROW the tune repeats to that row, and with -r it plays once.
// Otherwise it repeats to the loop frame of the dump, or to row 0 where that
// is past the last row.
//
// cmd/ym-to-ymxs is the program of this package and wasm/ has it by name.
// Another module can call Main.
package ymtoymxs

import (
	"fmt"
	"os"
	"strconv"
	"strings"

	"github.com/odipar/ymxs/go/help"
	"github.com/odipar/ymxs/go/internal/text"
	"github.com/odipar/ymxs/go/tool"
	"github.com/odipar/ymxs/go/ym"
	"github.com/odipar/ymxs/go/ymxs"
)

// Main runs the tool on os.Args and the standard streams, and exits with an
// exit code of doc/tools.md 3.6.
func Main() {
	help.Of("ym-to-ymxs", os.Args[1:])
	t, rest := tool.Of("ym-to-ymxs", os.Args[1:], "-r")
	// -r or -rROW, and only one of them (tools.md 9.2).
	repeat := 0
	repeats := false
	chosen := ""
	for _, arg := range rest {
		switch {
		case arg == "-r":
		case strings.HasPrefix(arg, "-r"):
			at, err := strconv.ParseInt(arg[2:], 10, 32)
			// the first row is 0 (SPEC.md 1.4)
			if err != nil || at < 0 {
				t.Usage(arg + " is not a row number")
			}
			repeat, repeats = int(at), true
		default:
			t.Usage("ym-to-ymxs reads a dump on standard input and writes JSON on" +
				" standard output. Its flags are -rROW, -r, -silent, -help" +
				" and -version, and \"" +
				arg + "\" is none of them.")
		}
		if chosen != "" {
			t.Usage(chosen + " and " + arg + " are two repeat options, and one is the most")
		}
		chosen = arg
	}
	song, err := ym.Read(t.Bytes())
	if err != nil {
		t.Wrong(tool.Wrong, err.Error())
	}
	if chosen == "" {
		repeat, repeats = ym.Row(song), true
	}
	reading, err := ym.AtRow(song, "ym-to-ymxs", repeat, repeats)
	if err != nil {
		t.Usage(err.Error())
	}
	written := text.Write(ymxs.NewMulti(reading.Tune))
	t.Write(written)
	said(t, song, reading, chosen == "")
}

// said writes the progress line on standard error. looped is whether the tune
// repeats to the loop frame of the dump.
func said(t *tool.Tool, song ym.Song, reading ym.Reading, looped bool) {
	if !t.Reports() {
		return
	}
	tune := reading.Tune
	var timers []string
	for _, timer := range ymxs.TimersOf(tune) {
		timers = append(timers, timer.String())
	}
	out := fmt.Sprintf("%s \"%s\" by \"%s\", %s at %d Hz, %s, timers [%s]",
		song.Format, song.Name, song.Author, tool.Count(len(ymxs.Rows(tune)), "row", "rows"),
		tune.Rate, tool.Count(len(tune.Sources), "source", "sources"),
		strings.Join(timers, ", "))
	if reading.Said.Dropped() > 0 {
		out += ", " + tool.Count(reading.Said.Dropped(), "slot", "slots") +
			" this does not read"
	}
	if reading.Said.Preempted > 0 {
		out += ", " + tool.Count(reading.Said.Preempted, "frame", "frames") +
			" a recording kept a square wave off its voice"
	}
	if reading.Said.CutAtRepeat > 0 {
		out += ", " + tool.Count(reading.Said.CutAtRepeat, "recording", "recordings") +
			" cut at the row the tune repeats to"
	}
	if looped && int64(ym.Row(song)) != song.LoopFrame {
		out += fmt.Sprintf(", loop frame %d is past the last row and the tune repeats"+
			" to row %d", song.LoopFrame, ym.Row(song))
	}
	if song.Clock != ym.Clock {
		out += fmt.Sprintf(", a clock of %d Hz: the pitch is not that of the dump",
			song.Clock)
	}
	t.Report(out)
}
