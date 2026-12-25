package check_test

import (
	"slices"
	"testing"

	"github.com/odipar/ymxs/go/check"
	"github.com/odipar/ymxs/go/ymxs"
)

// Rule 5 of SPEC.md 6: a row leaves the period of a silent tone alone. The
// cases are those of the Java SilentTest. In most of them R7 is 56, which has
// the three tones on and the noise off.

var (
	wave = ymxs.RepeatingSource("square", []int{15, 0}, 0)
	drum = ymxs.OnceSource("drum", []int{8, 12, 15, 13})
	low  = ymxs.RepeatingSource("low", []int{1, 2}, 0)
)

const (
	toneA    = " the tone period of voice A while it has volume 0 or its tone off"
	noiseOff = " the noise period while each voice has volume 0 or its noise off"
)

// writing returns the warnings of a tune with these rows that repeats to row
// 0.
func writing(t *testing.T, rows ...ymxs.Row) []string {
	return warnings(t, tune(rows, 50))
}

// warnings returns the warnings of a tune without errors.
func warnings(t *testing.T, one ymxs.Tune) []string {
	t.Helper()
	lines(t, "the errors", check.Tune(one), nil)
	return check.Writing(one)
}

// playedOnce returns a tune with these rows that plays once.
func playedOnce(rows ...ymxs.Row) ymxs.Tune {
	one := tune(rows, 50)
	one.Table = ymxs.Once(one.Table.Rows)
	return one
}

// row returns a row that sets registers. The arguments are pairs of a number
// and a value.
func row(pairs ...int) ymxs.Row {
	out := ymxs.Row{Registers: map[ymxs.Register]int{}}
	for at := 0; at < len(pairs); at += 2 {
		out.Registers[ymxs.Register(pairs[at])] = pairs[at+1]
	}
	return out
}

// with returns this row with an operation on a timer.
func with(one ymxs.Row, timer ymxs.Timer, operation ymxs.Operation) ymxs.Row {
	one.Operations = map[ymxs.Timer]ymxs.Operation{timer: operation}
	return one
}

// starting returns a start of the source on the register. The timer has more
// than a hundred ticks a frame.
func starting(register ymxs.Register, one ymxs.Source) ymxs.Start {
	return struck(ymxs.Setting(register), one, ymxs.By4, 100)
}

func TestASilentToneIsOneLineForAllItsRows(t *testing.T) {
	lines(t, "R8 is 0 until row 4", writing(t, row(7, 56, 8, 0), row(0, 100), row(),
		row(1, 2), row(8, 12, 0, 90), row(0, 91)),
		[]string{"rows 1 to 3: 2 of them set" + toneA})
	lines(t, "R7 has the tone of voice C off, from the row that sets both",
		writing(t, row(10, 12), row(7, 60, 5, 1), row(7, 56, 4, 1)),
		[]string{"row 1: this row sets the tone period of voice C while it has volume 0 or" +
			" its tone off"})
	lines(t, "the level of the envelope", writing(t, row(7, 56, 8, 16), row(0, 100)), nil)
}

// The noise is silent only where it is so for all three voices.
func TestTheNoiseIsSilentWhereNoVoiceHasIt(t *testing.T) {
	lines(t, "voice A alone has noise, and its volume is 0 in rows 2 to 4",
		writing(t, row(7, 0b110111, 8, 12), row(6, 4), row(8, 0, 6, 5),
			with(row(), ymxs.TimerB, starting(ymxs.R6, low)), row(),
			with(row(8, 9), ymxs.TimerB, ymxs.Stop{})),
		[]string{"row 2: this row sets" + noiseOff,
			"rows 3 to 4: Timer B runs on R6 in 2 of them while each voice has volume 0 or" +
				" its noise off"})
	lines(t, "voice C has noise",
		writing(t, row(7, 0b000111, 8, 0, 9, 0, 10, 1), row(6, 4)), nil)
}

// A register that no row has set yet counts as heard, from row 0 and again
// from the repeat row (rule 5(c)).
func TestAnUnknownValueCountsAsHeard(t *testing.T) {
	lines(t, "no value", writing(t, row(), row(0, 100, 6, 3)), nil)
	lines(t, "R7 alone", writing(t, row(7, 63), row(0, 100, 6, 3)),
		[]string{"row 1: this row sets" + toneA, "row 1: this row sets" + noiseOff})
	lines(t, "the repeat row is row 1", warnings(t, repeating([]ymxs.Row{row(7, 63, 8, 0),
		row(), row(0, 1), row(8, 0), row(0, 2)}, 50, 1)),
		[]string{"row 4: this row sets" + toneA})
}

// An effect on the volume is heard, copy from frame included. After it the
// volume is unknown until a row sets it.
func TestAnEffectOnTheVolumeCountsAsHeard(t *testing.T) {
	quiet := row(7, 56, 8, 0)
	lines(t, "a square", writing(t, quiet,
		with(row(0, 1), ymxs.TimerA, starting(ymxs.R8, wave)), row(0, 2),
		with(row(0, 3), ymxs.TimerA, ymxs.Stop{}), row(0, 4), row(8, 0, 0, 5)),
		[]string{"row 5: this row sets" + toneA})
	lines(t, "copy from frame", writing(t, quiet,
		copies(ymxs.Setting(ymxs.R8), nil, ymxs.Cut{}), row(0, 1),
		with(row(), ymxs.TimerA, ymxs.Stop{})), nil)
}

// A pending start can begin before the next row, so its register counts as
// heard while it waits.
func TestAPendingStartCountsAsHeard(t *testing.T) {
	first := slow(ymxs.R8, wave)
	first.Registers = map[ymxs.Register]int{ymxs.R7: 56, ymxs.R9: 0}
	second := deferring(ymxs.R9, wave)
	second.Registers = map[ymxs.Register]int{ymxs.R2: 1}
	lines(t, "a start on R9 after an effect without end", writing(t, first, second, row(2, 2),
		with(row(2, 3), ymxs.TimerA, ymxs.Stop{})), nil)
}

// A volume that a row sets where a source has run out by the estimate is
// known by that estimate alone (SPEC.md 6.4).
func TestASourceThatRunsOutIsAnEstimate(t *testing.T) {
	drums := with(row(7, 56), ymxs.TimerA, starting(ymxs.R8, drum))
	lines(t, "two rows after the drum", writing(t, drums, row(8, 0, 0, 1), row(0, 2)),
		[]string{"rows 1 to 2: 2 of them set" + toneA + reckoned})
	lines(t, "R7 has the tone off too, and that is certain", writing(t,
		with(row(7, 57), ymxs.TimerA, starting(ymxs.R8, drum)), row(8, 0, 0, 1)),
		[]string{"row 1: this row sets" + toneA})
	lines(t, "the drum has a stop", writing(t, drums,
		with(row(8, 0), ymxs.TimerA, ymxs.Stop{}), row(0, 2)),
		[]string{"row 2: this row sets" + toneA})
}

// An effect on the period of a silent tone breaks the rule too, with one line
// for each timer (rule 5(d)).
func TestAnEffectOnTheTonePeriodIsOneLine(t *testing.T) {
	lines(t, "a source that repeats", writing(t, row(7, 56, 8, 0),
		with(row(), ymxs.TimerB, starting(ymxs.R0, low)), row(),
		with(row(), ymxs.TimerB, ymxs.Stop{})),
		[]string{"rows 1 to 2: Timer B runs on R0 in 2 of them while voice A has volume 0 or" +
			" its tone off"})
	lines(t, "a source that plays once", writing(t, row(7, 56, 9, 0),
		with(row(), ymxs.TimerC, starting(ymxs.R3, ymxs.OnceSource("one", []int{1}))), row()),
		[]string{"row 1: Timer C runs on R3 while voice B has volume 0 or its tone off" +
			reckoned})
}

// Row 0, the repeat row, the last row of a tune that plays once, and a row
// that syncs the voice are exempt (rule 5(e)).
func TestTheRowsThatSetUpTheChipAreExempt(t *testing.T) {
	all := row(0, 1, 6, 2, 7, 63, 8, 0)
	lines(t, "row 0", writing(t, all, row()), nil)
	lines(t, "the repeat row", warnings(t, repeating([]ymxs.Row{row(), all, row()}, 50, 1)),
		nil)
	lines(t, "the last row of a tune that plays once", warnings(t, playedOnce(row(), row(),
		all)), nil)
	lines(t, "the last row of a tune that repeats", writing(t, row(), all),
		[]string{"row 1: this row sets" + toneA, "row 1: this row sets" + noiseOff})
	syncs := row(0, 1, 6, 2)
	syncs.Syncs = [3]bool{true, false, false}
	lines(t, "a sync is of the tone alone", writing(t, all, syncs),
		[]string{"row 1: this row sets" + noiseOff})
}

// A deferred start begins at a switch that is an estimate. The effect before
// it can still run on the volume, so the value that a row sets there is an
// estimate too (SPEC.md 6.3).
func TestTheVolumeOfAnEffectThatADeferredStartReplacesIsAnEstimate(t *testing.T) {
	long := ymxs.RepeatingSource("wave", slices.Repeat([]int{15, 0}, 8), 0)
	once := ymxs.OnceSource("once", slices.Repeat([]int{15}, 20))
	after := begins(ymxs.R9, wave, ymxs.By50, 255, true)
	for _, one := range []struct {
		named  string
		first  ymxs.Row
		at     int
		second ymxs.Row
		end    string
	}{
		{"a source that repeats", begins(ymxs.R8, long, ymxs.By50, 255, false), 1, after,
			reckoned},
		{"a source that has run out by the estimate", begins(ymxs.R8, once, ymxs.By50, 100,
			false), 5, after, reckoned},
		{"a start that is not deferred", begins(ymxs.R8, long, ymxs.By50, 255, false), 1,
			begins(ymxs.R9, wave, ymxs.By50, 255, false), ""},
	} {
		rows := make([]ymxs.Row, 16)
		rows[0] = one.first
		rows[0].Registers = map[ymxs.Register]int{ymxs.R7: 62}
		rows[2] = on(ymxs.Bend(ymxs.By200, 0))
		rows[one.at] = one.second
		rows[7], rows[8] = row(8, 0), row(0, 100)
		lines(t, one.named, warnings(t, playedOnce(rows...)),
			[]string{"row 8: this row sets" + toneA + one.end})
	}
}
