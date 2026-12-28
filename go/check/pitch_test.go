package check_test

import (
	"fmt"
	"math"
	"slices"
	"strings"
	"testing"

	"github.com/odipar/ymxs/go/check"
	"github.com/odipar/ymxs/go/ymxs"
)

// The errors and the warnings of the pitch targets, the scales and the
// detunes (SPEC.md 1.11, 1.12, 3.10, 6). The tunes and the lines are those of
// the Java PitchCheckTest.

var (
	pitchTone   = ymxs.PitchTone{Voice: ymxs.VoiceA}
	pitchBuzzer = ymxs.PitchBuzzer{}
	tones       = &ymxs.Scale{Period: 250478592, Octave: 512}
	buzzes      = &ymxs.Scale{Period: 15654912, Octave: 512}
)

// The sources of each tune here, with their numbers. The triangle has levels 0
// to 2 and the stairs 0 to 5.
const (
	triangle = 1 + iota
	stairs
	shapes
)

var pitchSources = []ymxs.Source{
	ymxs.RepeatingSource("triangle", []int{0, 1, 2, 1}, 0),
	ymxs.RepeatingSource("stairs", []int{5, 4, 3, 2, 1, 0}, 0),
	pairs([]int{0, 8}, []int{1, 10}),
}

// The detunes of each tune here, with their numbers.
const (
	flat = 1 + iota
	apart
	down
	deep
)

var pitchDetunes = []ymxs.Detune{
	{Name: "flat", Entries: []int{0, 0, 0}},
	{Name: "wide", Entries: []int{0, 20, 40}},
	{Name: "down", Entries: []int{0, -1, -2, -3, -4, -5}},
	{Name: "low", Entries: []int{-250, -250, -250, -250, -250, -250}},
}

// ofScale is the end of a line about an entry.
const ofScale = " of the scale, and a scale has entries 0 to 16383"

// pairs returns a source with a level and a shape in each row.
func pairs(rows ...[]int) ymxs.Source {
	return ymxs.Source{Name: "shapes", Table: ymxs.Repeating(rows, 0)}
}

// pitched returns a tune with both scales, and with the sources and the
// detunes above.
func pitched(table ymxs.Table[ymxs.Row]) ymxs.Tune {
	return ymxs.Tune{Rate: 50, Sources: pitchSources, Table: table, ToneScale: tones,
		BuzzerScale: buzzes, Detunes: pitchDetunes}
}

// plays returns a tune with each operation on Timer A in one row, which repeats
// to row 0.
func plays(operations ...ymxs.Operation) ymxs.Tune {
	return pitched(ymxs.Repeating(each(operations...), 0))
}

// each returns a row for each operation, on Timer A.
func each(operations ...ymxs.Operation) []ymxs.Row {
	var rows []ymxs.Row
	for _, one := range operations {
		rows = append(rows, ymxs.Row{Operations: map[ymxs.Timer]ymxs.Operation{
			ymxs.TimerA: one}})
	}
	return rows
}

func noteOf(note int) ymxs.Change {
	return ymxs.Change{Note: &note}
}

func detuneOf(detune int) ymxs.Change {
	return ymxs.Change{Detune: &detune}
}

func bothOf(note, detune int) ymxs.Change {
	return ymxs.Change{Note: &note, Detune: &detune}
}

// startOf returns a start at 819 ticks a second with both resets, and with the
// note, the detune and the parts of the change.
func startOf(source int, target ymxs.Target, change ymxs.Change) ymxs.Start {
	by, count := ymxs.By50, 60
	change.Prescaler, change.Count = &by, &count
	change.TimerReset, change.PlaceReset = true, true
	return ymxs.Start{Source: source, Target: target, Change: change}
}

func toneOf(source, note, detune int) ymxs.Start {
	return startOf(source, pitchTone, bothOf(note, detune))
}

func deferred(start ymxs.Start) ymxs.Start {
	start.Deferred = true
	return start
}

// reports compares the errors of a tune with the lines.
func reports(t *testing.T, named string, tune ymxs.Tune, want ...string) {
	t.Helper()
	lines(t, named, check.Tune(tune), want)
}

// ------------------------------------------------- the scales and the detunes

// A scale has a period and an octave in their ranges, also where no start uses
// it. The highest period of a tone scale has entry 0 at 4,095, the most of the
// two registers (SPEC.md 3.10.2).
func TestAScaleHasAPeriodAndAnOctaveInRange(t *testing.T) {
	scales := func(tone, buzzer ymxs.Scale) ymxs.Tune {
		return ymxs.Tune{Rate: 50, Table: ymxs.Once([]ymxs.Row{{}}), ToneScale: &tone,
			BuzzerScale: &buzzer}
	}
	octave := " entries: it has 128, 256, 512, 1024, 2048, 4096, 8192 or 16384"
	reports(t, "both scales", scales(ymxs.Scale{Period: 0, Octave: 768},
		ymxs.Scale{Period: -1, Octave: 0}),
		"tone scale: a period of 0 for entry 0: a tone scale has 1 to 268402687, which is"+
			" 65536 times the period",
		"tone scale: an octave of 768"+octave,
		"buzzer scale: a period of -1 for entry 0: a buzzer scale has 1 to 2147483647, which"+
			" is 65536 times the period",
		"buzzer scale: an octave of 0"+octave)
	reports(t, "a tone scale above the registers", scales(
		ymxs.Scale{Period: 268402688, Octave: 32768}, ymxs.Scale{Period: 1, Octave: 64}),
		"tone scale: a period of 268402688 for entry 0: a tone scale has 1 to 268402687,"+
			" which is 65536 times the period",
		"tone scale: an octave of 32768"+octave,
		"buzzer scale: an octave of 64"+octave)
	// a number of Java has 32 bits, and one of Go can be larger
	reports(t, "a buzzer scale above 32 bits", scales(ymxs.Scale{Period: 1, Octave: 128},
		ymxs.Scale{Period: math.MaxInt32 + 1, Octave: 128}),
		"buzzer scale: a period of 2147483648 for entry 0: a buzzer scale has 1 to"+
			" 2147483647, which is 65536 times the period")
	for entries := 128; entries <= 16384; entries *= 2 {
		reports(t, fmt.Sprintf("an octave of %d", entries), scales(
			ymxs.Scale{Period: 268402687, Octave: entries},
			ymxs.Scale{Period: math.MaxInt32, Octave: entries}))
	}
	for period, want := range map[int]int{268402687: 4095, 268402688: 4096,
		math.MaxInt32: 32768} {
		if got := ymxs.Periods(ymxs.Scale{Period: period, Octave: 128}, 1)[0]; got != want {
			t.Errorf("entry 0 of %d is %d, not %d", period, got, want)
		}
	}
}

// The scales come after the table of the tune, and the detunes after the
// transformations and before the rows (SPEC.md 1.12). A detune has 1 to 16
// entries, with any number in each.
func TestTheScalesAndTheDetunesComeBeforeTheRows(t *testing.T) {
	zero := &ymxs.Scale{Period: 0, Octave: 128}
	reports(t, "the order", ymxs.Tune{
		Transformations: []ymxs.Transformation{{Name: "short"}},
		Table: ymxs.Repeating([]ymxs.Row{{
			Registers: map[ymxs.Register]int{ymxs.R1: 16}}}, 1),
		ToneScale: zero, BuzzerScale: zero, Detunes: []ymxs.Detune{
			{Name: "lo\nng", Entries: make([]int, 17)},
			{Name: "one", Entries: []int{math.MinInt32}},
			{Name: "all", Entries: slices.Repeat([]int{math.MaxInt32}, 16)},
			{Name: "no\rne"}}},
		"a rate of 0: a player is called at least once a second",
		"the tune has 1 rows and repeats to row 1",
		"tone scale: a period of 0 for entry 0: a tone scale has 1 to 268402687, which is"+
			" 65536 times the period",
		"buzzer scale: a period of 0 for entry 0: a buzzer scale has 1 to 2147483647, which"+
			" is 65536 times the period",
		"transformation 1, short: the transformation has 0 entries, and a transformation has"+
			" 1 to 256",
		"detune 1, lo\\nng: the detune has 17 entries, and a detune has 1 to 16",
		"detune 4, no\\rne: the detune has 0 entries, and a detune has 1 to 16",
		"row 0: R1 is 0 to 15, and this row sets it to 16")
	lines(t, "a detune alone", check.Detune(ymxs.Detune{Name: "none"}),
		[]string{"the detune has 0 entries, and a detune has 1 to 16"})
}

// ----------------------------------------------------------------- the starts

// A start on a pitch target needs a note, a detune and a scale, and a source
// with levels (SPEC.md 1.12, per timer, step 1). A start on another target
// needs none of them.
func TestAStartOnAPitchTargetNeedsANoteADetuneAndAScale(t *testing.T) {
	keeps := ymxs.Change{TimerReset: true, PlaceReset: true}
	reports(t, "no fields", ymxs.Tune{Rate: 50, Sources: pitchSources,
		Table: ymxs.Repeating([]ymxs.Row{{Operations: map[ymxs.Timer]ymxs.Operation{
			ymxs.TimerA: ymxs.Start{Source: ymxs.Frame, Target: pitchTone, Change: keeps},
			ymxs.TimerB: ymxs.Start{Source: 9, Target: pitchBuzzer, Change: keeps},
			ymxs.TimerC: startOf(triangle, ymxs.Setting(ymxs.R8), keeps)}}}, 0)},
		"row 0: Timer A: a start of no prescaler, and this timer keeps none",
		"row 0: Timer A: a start of no count, and this timer keeps none",
		"row 0: Timer A: a start of no note, and this timer keeps none",
		"row 0: Timer A: a start of no detune, and this timer keeps none",
		"row 0: Timer A: a start on pitchToneA, and the tune has no tone scale",
		"row 0: Timer A: copy from frame on pitchToneA, which reads levels and not the values"+
			" of a frame",
		"row 0: Timer B: a start of source 9, and the tune has 3",
		"row 0: Timer B: a start of no prescaler, and this timer keeps none",
		"row 0: Timer B: a start of no count, and this timer keeps none",
		"row 0: Timer B: a start of no note, and this timer keeps none",
		"row 0: Timer B: a start of no detune, and this timer keeps none",
		"row 0: Timer B: a start on pitchBuzzer, and the tune has no buzzer scale")
	reports(t, "the values of an earlier row", plays(bothOf(100, apart),
		startOf(triangle, pitchTone, keeps), ymxs.Stop{}, startOf(shapes, pitchBuzzer, keeps)))
	copying := bothOf(0, deep)
	copying.Cut = &ymxs.Cut{First: 3, Last: 2}
	reports(t, "copy from frame has no other line", plays(
		startOf(ymxs.Frame, pitchTone, copying), bothOf(1, deep),
		ymxs.Change{Cut: &ymxs.Cut{First: 0, Last: 9}}),
		"row 0: Timer A: copy from frame on pitchToneA, which reads levels and not the values"+
			" of a frame")
}

// The note and the detune that a row supplies come after its count and before
// the rate, on any target and on an idle timer (SPEC.md 1.12, per timer, steps
// 2 and 3).
func TestTheNoteAndTheDetuneOfARowAreInRange(t *testing.T) {
	const count = ": a timer's data register is a byte, 0 to 255, and 0 counts 256"
	const note = ": a note is an entry of a scale, 0 to 16383"
	const fast = "a rate of 614400 ticks a second: a 68000 at 8 MHz enters an interrupt and" +
		" leaves it in 64 cycles, so 125000 a second is every cycle it has"
	rated := func(start ymxs.Start, count int) ymxs.Start {
		by := ymxs.By4
		start.Change.Prescaler, start.Change.Count = &by, &count
		return start
	}
	one := 1
	change := bothOf(16383, 9)
	change.Count = &one
	rows := append([]ymxs.Row{{Operations: map[ymxs.Timer]ymxs.Operation{
		ymxs.TimerA: rated(toneOf(triangle, 16384, 5), 256),
		ymxs.TimerB: rated(startOf(triangle, ymxs.Setting(ymxs.R8), bothOf(-1, 0)), 1),
		ymxs.TimerC: bothOf(20000, -1)}}},
		each(change, startOf(triangle, pitchTone, detuneOf(flat)))...)
	reports(t, "each supplied value", pitched(ymxs.Repeating(rows, 0)),
		"row 0: Timer A: a count of 256"+count,
		"row 0: Timer A: a note of 16384"+note,
		"row 0: Timer A: a detune of 5, and the tune has 4",
		"row 0: Timer B: a note of -1"+note,
		"row 0: Timer B: a detune of 0, and the tune has 4",
		"row 0: Timer B: "+fast,
		"row 0: Timer C: a note of 20000"+note,
		"row 0: Timer C: a detune of -1, and the tune has 4",
		"row 1: Timer A: a detune of 9, and the tune has 4",
		"row 1: Timer A: "+fast)
}

// The values of a source on a pitch target, in the order of SPEC.md 1.12,
// source checks: below 0, a level or a shape above 15, a level that the detune
// does not have, and an entry outside the scale. A value has the first of
// these lines alone. The entry of a level is reported once.
func TestTheLevelsOfASourceAreCheckedWithTheNoteAndTheDetune(t *testing.T) {
	const at = "row 0: Timer A: "
	const tone = at + "a source on pitchToneA whose row "
	wrong := func(operations ...ymxs.Operation) ymxs.Tune {
		tune := plays(operations...)
		tune.Sources = []ymxs.Source{
			ymxs.RepeatingSource("wrong", []int{16, 5, -1, 2, 5, 1, 2}, 0),
			pairs([]int{16, 17}, []int{-1, 15}, []int{1, 16}),
			ymxs.OnceSource("empty", nil)}
		return tune
	}
	under := bothOf(16370, apart)
	under.Cut = &ymxs.Cut{First: 0, Last: 7}
	reports(t, "a tone", wrong(startOf(1, pitchTone, under)),
		at+"row 2 is -1, and a register is 0 upward",
		tone+"0 is 16, and a level is 0 to 15",
		tone+"1 is 5, and the detune has levels 0 to 2",
		tone+"4 is 5, and the detune has levels 0 to 2",
		at+"level 2 of the source is entry 16410"+ofScale,
		at+"level 1 of the source is entry 16390"+ofScale,
		at+"the source has 7 rows and the cut ends at row 7")
	reports(t, "the buzzer", wrong(startOf(2, pitchBuzzer, bothOf(5, down)),
		startOf(2, pitchBuzzer, bothOf(200, deep))),
		at+"row 1 is -1, and a register is 0 upward",
		at+"a source on pitchBuzzer whose row 0 is 16, and a level is 0 to 15",
		at+"a source on pitchBuzzer whose row 0 is 17, and the target is 0 to 15",
		at+"a source on pitchBuzzer whose row 2 is 16, and the target is 0 to 15",
		"row 1: Timer A: row 1 is -1, and a register is 0 upward",
		"row 1: Timer A: a source on pitchBuzzer whose row 0 is 16, and a level is 0 to 15",
		"row 1: Timer A: a source on pitchBuzzer whose row 0 is 17, and the target is 0 to 15",
		"row 1: Timer A: a source on pitchBuzzer whose row 2 is 16, and the target is 0 to 15",
		"row 1: Timer A: level 1 of the source is entry -50"+ofScale)
	reports(t, "another width, and no rows", wrong(startOf(1, pitchBuzzer, bothOf(0, deep)),
		startOf(2, pitchTone, bothOf(0, deep)), startOf(3, pitchTone, bothOf(0, deep))),
		at+"a source of 1 values a row on pitchBuzzer, which reads 2",
		at+"row 2 is -1, and a register is 0 upward",
		"row 1: Timer A: a source of 2 values a row on pitchToneA, which reads 1",
		"row 1: Timer A: row 1 is -1, and a register is 0 upward",
		"row 2: Timer A: the source has no rows: a clock reads one")
	far := plays(toneOf(triangle, 16383, 1))
	far.Detunes = []ymxs.Detune{{Name: "far", Entries: []int{-16383, math.MaxInt32,
		math.MinInt32}}}
	reports(t, "the largest entry of a detune", far,
		at+"level 1 of the source is entry 2147500030"+ofScale,
		at+"level 2 of the source is entry -2147467265"+ofScale)
}

// A note or a detune with an error, and a detune with a wrong number of
// entries, are not used for the levels.
func TestANoteOrADetuneWithAnErrorIsReportedOnce(t *testing.T) {
	const at = "row 0: Timer A: "
	reports(t, "a note", plays(toneOf(stairs, -1, apart), noteOf(-2)),
		at+"a note of -1: a note is an entry of a scale, 0 to 16383",
		at+"a source on pitchToneA whose row 0 is 5, and the detune has levels 0 to 2",
		at+"a source on pitchToneA whose row 1 is 4, and the detune has levels 0 to 2",
		at+"a source on pitchToneA whose row 2 is 3, and the detune has levels 0 to 2",
		"row 1: Timer A: a note of -2: a note is an entry of a scale, 0 to 16383")
	reports(t, "a detune", plays(toneOf(stairs, 0, 5), noteOf(1), detuneOf(-1)),
		at+"a detune of 5, and the tune has 4",
		"row 2: Timer A: a detune of -1, and the tune has 4")
	long := plays(toneOf(stairs, 0, 1), detuneOf(2))
	long.Detunes = []ymxs.Detune{{Name: "long", Entries: slices.Repeat([]int{-1}, 17)},
		{Name: "none"}}
	reports(t, "a detune of 17 entries", long,
		"detune 1, long: the detune has 17 entries, and a detune has 1 to 16",
		"detune 2, none: the detune has 0 entries, and a detune has 1 to 16")
}

// A pitch target leaves out the parts of its registers (SPEC.md 3.10.4), so its
// levels are not keys of them. The number of a part is checked as for any
// target.
func TestTheLevelsAreNotReadThroughThePartsOfTheRegisters(t *testing.T) {
	mapped := bothOf(100, down)
	mapped.Mapping = map[ymxs.Register]int{ymxs.R0: 1}
	tune := plays(startOf(stairs, pitchTone, mapped),
		ymxs.Remap(map[ymxs.Register]int{ymxs.R0: 1, ymxs.R1: 1}),
		ymxs.Remap(map[ymxs.Register]int{ymxs.R1: 2}))
	tune.Transformations = []ymxs.Transformation{{Name: "two", Entries: []int{0, 99}}}
	reports(t, "a mapping", tune,
		"row 2: Timer A: a mapping through transformation 2, and the tune has 1")
}

// ---------------------------------------------------------------- the changes

// A change needs a field or a reset, and a note or a detune is one.
func TestANoteOrADetuneIsAFieldOfAChange(t *testing.T) {
	reports(t, "no field", plays(ymxs.Change{}, noteOf(1), detuneOf(1)),
		"row 0: Timer A: a change of no field and no reset: a change sets one at least")
}

// A change of the note or the detune is checked with the effect that runs,
// where a field that it leaves out has the value of the effect. The line
// begins with the row of the start (SPEC.md 1.12, per timer, step 7).
func TestAChangeIsCheckedAgainstTheEffectThatRuns(t *testing.T) {
	const at = "Timer A: start of row 0: "
	const tone = at + "a source on pitchToneA whose row "
	reports(t, "a note, a detune and both", plays(toneOf(stairs, 100, down), noteOf(4),
		noteOf(16383), bothOf(200, deep), detuneOf(apart), noteOf(16350), noteOf(0),
		detuneOf(down)),
		"row 1: "+at+"level 5 of the source is entry -1"+ofScale,
		"row 3: "+at+"level 5 of the source is entry -50"+ofScale,
		"row 3: "+at+"level 4 of the source is entry -50"+ofScale,
		"row 3: "+at+"level 3 of the source is entry -50"+ofScale,
		"row 3: "+at+"level 2 of the source is entry -50"+ofScale,
		"row 3: "+at+"level 1 of the source is entry -50"+ofScale,
		"row 3: "+at+"level 0 of the source is entry -50"+ofScale,
		"row 4: "+tone+"0 is 5, and the detune has levels 0 to 2",
		"row 4: "+tone+"1 is 4, and the detune has levels 0 to 2",
		"row 4: "+tone+"2 is 3, and the detune has levels 0 to 2",
		"row 5: "+at+"level 2 of the source is entry 16390"+ofScale,
		"row 7: "+at+"level 5 of the source is entry -5"+ofScale,
		"row 7: "+at+"level 4 of the source is entry -4"+ofScale,
		"row 7: "+at+"level 3 of the source is entry -3"+ofScale,
		"row 7: "+at+"level 2 of the source is entry -2"+ofScale,
		"row 7: "+at+"level 1 of the source is entry -1"+ofScale)
	all := noteOf(4)
	all.Mapping = map[ymxs.Register]int{ymxs.R0: 1}
	all.Cut = &ymxs.Cut{First: 0, Last: 6}
	reports(t, "after the mapping, and before the cut", plays(toneOf(stairs, 100, down), all),
		"row 1: Timer A: a mapping through transformation 1, and the tune has 0",
		"row 1: "+at+"level 5 of the source is entry -1"+ofScale,
		"row 1: "+at+"the source has 6 rows and the cut ends at row 6")
}

// A stop, a restore and a start that is not deferred end the effect. A change
// after them is not checked against it, and one on an idle timer or under
// another target has the checks of its values alone.
func TestAnEffectThatHasEndedIsNotChecked(t *testing.T) {
	wrong := bothOf(0, deep)
	reports(t, "a stop", plays(toneOf(stairs, 100, down), ymxs.Stop{}, wrong))
	reports(t, "another target", plays(toneOf(stairs, 100, down),
		startOf(triangle, ymxs.Setting(ymxs.R8), noteOf(1)), wrong))
	reports(t, "a timer without a start", plays(wrong))
	timer := []ymxs.Timer{ymxs.TimerA}
	reports(t, "a restore", pitched(ymxs.Repeating([]ymxs.Row{
		claiming(onTimers(ymxs.TimerA, toneOf(stairs, 100, down)), timer, nil),
		claiming(ymxs.Row{}, nil, timer),
		claiming(onTimers(ymxs.TimerA, wrong), timer, timer)}, 0)))
}

// A detune is only as long as the levels of the source that runs. A check of
// each change against every start on the timer, as for a mapping, would report
// this tune: the stairs have six levels, and the last two detunes three.
func TestAShortDetuneIsRightForASourceWithFewLevels(t *testing.T) {
	reports(t, "a source with more levels before and after it", plays(
		toneOf(stairs, 3000, down), noteOf(3010), toneOf(triangle, 3020, apart),
		detuneOf(flat), bothOf(16383, flat), toneOf(stairs, 4000, down), noteOf(5)))
}

// After a deferred start a change is checked against the effect before it too,
// since the row of the switch is not known (SPEC.md 3.5). A change before the
// switch leaves the start as it is, so the start can also have the values of
// its row, up to the next deferred start.
func TestAChangeIsCheckedAgainstTheDeferredStartsToo(t *testing.T) {
	const tone = "a source on pitchToneA whose row "
	reports(t, "the last start, and the deferred one after it", plays(
		toneOf(triangle, 100, apart), deferred(toneOf(stairs, 200, down)), noteOf(16383),
		detuneOf(flat)),
		"row 2: Timer A: start of row 0: level 1 of the source is entry 16403"+ofScale,
		"row 2: Timer A: start of row 0: level 2 of the source is entry 16423"+ofScale,
		"row 3: Timer A: start of row 1: "+tone+"0 is 5, and the detune has levels 0 to 2",
		"row 3: Timer A: start of row 1: "+tone+"1 is 4, and the detune has levels 0 to 2",
		"row 3: Timer A: start of row 1: "+tone+"2 is 3, and the detune has levels 0 to 2")
	reports(t, "the note of its row, with a later detune", plays(toneOf(triangle, 100, apart),
		deferred(toneOf(triangle, 200, apart)), noteOf(300), detuneOf(deep)),
		"row 3: Timer A: start of row 1: level 0 of the source is entry -50"+ofScale,
		"row 3: Timer A: start of row 1: level 1 of the source is entry -50"+ofScale,
		"row 3: Timer A: start of row 1: level 2 of the source is entry -50"+ofScale)
	reports(t, "up to the next deferred start", plays(toneOf(triangle, 100, apart),
		deferred(toneOf(triangle, 200, apart)), noteOf(300), deferred(toneOf(stairs, 400, down)),
		detuneOf(down), bothOf(500, down), detuneOf(deep), bothOf(400, deep)))
	reports(t, "a deferred start on an idle timer begins at its row", plays(
		deferred(toneOf(triangle, 200, apart)), noteOf(300), detuneOf(deep), ymxs.Stop{},
		deferred(toneOf(triangle, 200, apart)), noteOf(300), detuneOf(deep), ymxs.Stop{}))
	reports(t, "a deferred start on another target", plays(toneOf(triangle, 100, apart),
		deferred(startOf(triangle, ymxs.Setting(ymxs.R8), noteOf(200))), noteOf(90),
		detuneOf(down), noteOf(0)),
		"row 4: Timer A: start of row 0: level 1 of the source is entry -1"+ofScale,
		"row 4: Timer A: start of row 0: level 2 of the source is entry -2"+ofScale)
}

// ------------------------------------------- the level part and the shape part

// The transformations of the tunes with these parts, and their numbers. The
// first one maps the six levels of the stairs to 0, 1 and 2.
const (
	small = 1 + iota
	two
	high
	others
	large
)

var pitchParts = []ymxs.Transformation{
	{Name: "small", Entries: []int{0, 1, 2, 2, 1, 0}},
	{Name: "two", Entries: []int{1, 0}},
	{Name: "high", Entries: []int{0, 3, 1, 7, 2, 2}},
	{Name: "other shapes", Entries: []int{0, 1, 2, 3, 4, 5, 6, 7, 12, 9, 14}},
	{Name: "large", Entries: []int{0, 1, 2, 3, 4, 5, 6, 7, 16, 9, 200}},
}

// mapped returns the tune of plays with these transformations.
func mapped(operations ...ymxs.Operation) ymxs.Tune {
	return transformed(pitchParts, plays(operations...))
}

func transformed(transformations []ymxs.Transformation, tune ymxs.Tune) ymxs.Tune {
	tune.Transformations = transformations
	return tune
}

func levelOf(part int) ymxs.Change {
	return ymxs.Change{LevelPart: &part}
}

func shapeOf(part int) ymxs.Change {
	return ymxs.Change{ShapePart: &part}
}

// parted returns the change with this level part and this shape part.
func parted(change ymxs.Change, level, shape int) ymxs.Change {
	change.LevelPart, change.ShapePart = &level, &shape
	return change
}

// A source with more levels than the detune plays through a level part, and the
// shape part maps the shapes. A tone leaves out the shape part, and every other
// target leaves out both (SPEC.md 3.10.4).
func TestASourcePlaysThroughTheLevelPartAndTheShapePart(t *testing.T) {
	reports(t, "six levels and a detune of three", mapped(
		startOf(stairs, pitchTone, parted(bothOf(3000, apart), small, 0)), noteOf(3010),
		detuneOf(flat), startOf(shapes, pitchBuzzer, parted(bothOf(100, apart), two, others)),
		shapeOf(0), levelOf(0)))
	reports(t, "a part that the target leaves out", mapped(
		startOf(triangle, pitchTone, parted(bothOf(100, apart), 0, two)), shapeOf(large),
		startOf(stairs, ymxs.Setting(ymxs.R8), parted(noteOf(1), two, two)), levelOf(high),
		shapeOf(large)))
	const tone = "row 0: Timer A: a source on pitchToneA whose row "
	reports(t, "a level part of 0", mapped(startOf(stairs, pitchTone,
		parted(bothOf(100, apart), 0, 0))),
		tone+"0 is 5, and the detune has levels 0 to 2",
		tone+"1 is 4, and the detune has levels 0 to 2",
		tone+"2 is 3, and the detune has levels 0 to 2")
}

// The order of the errors with both parts (SPEC.md 1.12, source checks): levels
// and shapes above 15 or above the last key, levels that the detune does not
// have, shapes above 15 after the shape part, and entries outside the scale. A
// level that maps to one with a wrong entry is reported with its number in the
// source.
func TestTheLevelsAndTheShapesOfASourceAreKeysOfTheParts(t *testing.T) {
	const at = "row 0: Timer A: "
	const tone = at + "a source on pitchToneA whose row "
	wrong := func(start ymxs.Start) ymxs.Tune {
		tune := mapped(start)
		tune.Sources = []ymxs.Source{
			ymxs.RepeatingSource("wrong", []int{16, 5, -1, 2, 5, 1, 2}, 0),
			pairs([]int{16, 17}, []int{-1, 15}, []int{1, 16}, []int{3, 10}, []int{2, 8},
				[]int{1, 11})}
		return tune
	}
	reports(t, "levels above the last key", wrong(startOf(1, pitchTone,
		parted(bothOf(16370, apart), two, 0))),
		at+"row 2 is -1, and a register is 0 upward",
		tone+"0 is 16, and a level is 0 to 15",
		tone+"1 is 5, and a key is 0 to 1",
		tone+"3 is 2, and a key is 0 to 1",
		tone+"4 is 5, and a key is 0 to 1",
		tone+"6 is 2, and a key is 0 to 1")
	reports(t, "levels that the detune does not have", wrong(startOf(1, pitchTone,
		parted(bothOf(16370, apart), high, 0))),
		at+"row 2 is -1, and a register is 0 upward",
		tone+"0 is 16, and a level is 0 to 15",
		at+"value 0 of row 5 maps to 3 on pitchToneA, and the detune has levels 0 to 2",
		at+"level 5 of the source is entry 16410"+ofScale,
		at+"level 2 of the source is entry 16390"+ofScale)
	const buzzer = at + "a source on pitchBuzzer whose row "
	reports(t, "levels and shapes", wrong(startOf(2, pitchBuzzer,
		parted(bothOf(100, deep), two, large))),
		at+"row 1 is -1, and a register is 0 upward",
		buzzer+"0 is 16, and a level is 0 to 15",
		buzzer+"0 is 17, and the target is 0 to 15",
		buzzer+"1 is 15, and a key is 0 to 10",
		buzzer+"2 is 16, and the target is 0 to 15",
		buzzer+"3 is 3, and a key is 0 to 1",
		buzzer+"4 is 2, and a key is 0 to 1",
		buzzer+"5 is 11, and a key is 0 to 10",
		at+"value 1 of row 3 maps to 200 on pitchBuzzer, and the target is 0 to 15",
		at+"value 1 of row 4 maps to 16 on pitchBuzzer, and the target is 0 to 15",
		at+"level 1 of the source is entry -150"+ofScale)
}

// The number of each part is checked in the row that sets it, those of the
// registers first. A part with an error is not used for the levels and the
// shapes, and neither is a key with a wrong entry.
func TestAPartWithAnErrorIsReportedOnce(t *testing.T) {
	const most = ", and the tune has 5"
	all := parted(ymxs.Remap(map[ymxs.Register]int{ymxs.R0: -1}), -2, 8)
	reports(t, "the number of a part", mapped(
		startOf(stairs, pitchTone, parted(bothOf(100, apart), 6, 7)), all,
		toneOf(stairs, 100, apart), startOf(shapes, pitchBuzzer, bothOf(100, apart))),
		"row 0: Timer A: a mapping through transformation 6"+most,
		"row 0: Timer A: a mapping through transformation 7"+most,
		"row 1: Timer A: a mapping through transformation -1"+most,
		"row 1: Timer A: a mapping through transformation -2"+most,
		"row 1: Timer A: a mapping through transformation 8"+most)
	bytes := ymxs.Transformation{Name: "bytes", Entries: []int{0, 300, -1}}
	reports(t, "a transformation with an error", transformed([]ymxs.Transformation{{Name: "none"},
		bytes}, plays(startOf(triangle, pitchTone, parted(bothOf(0, deep), 1, 0)), noteOf(300),
		levelOf(2), startOf(shapes, pitchBuzzer, parted(bothOf(300, deep), 0, 1)), shapeOf(0),
		shapeOf(1))),
		"transformation 1, none: the transformation has 0 entries, and a transformation has 1"+
			" to 256",
		"transformation 2, bytes: entry 1 is 300, and an entry is 0 to 255",
		"transformation 2, bytes: entry 2 is -1, and an entry is 0 to 255")
	reports(t, "a key with a wrong entry", transformed([]ymxs.Transformation{bytes}, plays(
		startOf(triangle, pitchTone, parted(bothOf(0, deep), 1, 0)))),
		"transformation 1, bytes: entry 1 is 300, and an entry is 0 to 255",
		"transformation 1, bytes: entry 2 is -1, and an entry is 0 to 255",
		"row 0: Timer A: level 0 of the source is entry -250"+ofScale)
}

// A change of the level part or the shape part is checked with the effect that
// runs, and so is a new note or detune with the parts of the effect (SPEC.md
// 1.12, per timer, step 7). Each of the two parts is a field of a change.
func TestAChangeOfAPartIsCheckedAgainstTheEffectThatRuns(t *testing.T) {
	const at = "Timer A: start of row 0: "
	const tone = at + "a source on pitchToneA whose row "
	reports(t, "the level part", mapped(toneOf(stairs, 100, down), levelOf(two), levelOf(high),
		noteOf(2), detuneOf(apart), levelOf(small), levelOf(0), shapeOf(two)),
		"row 1: "+tone+"0 is 5, and a key is 0 to 1",
		"row 1: "+tone+"1 is 4, and a key is 0 to 1",
		"row 1: "+tone+"2 is 3, and a key is 0 to 1",
		"row 1: "+tone+"3 is 2, and a key is 0 to 1",
		"row 2: "+at+"value 0 of row 2 maps to 7 on pitchToneA, and the detune has levels 0 to 5",
		"row 3: "+at+"level 1 of the source is entry -1"+ofScale,
		"row 4: "+at+"value 0 of row 2 maps to 7 on pitchToneA, and the detune has levels 0 to 2",
		"row 4: "+at+"value 0 of row 4 maps to 3 on pitchToneA, and the detune has levels 0 to 2",
		"row 6: "+tone+"0 is 5, and the detune has levels 0 to 2",
		"row 6: "+tone+"1 is 4, and the detune has levels 0 to 2",
		"row 6: "+tone+"2 is 3, and the detune has levels 0 to 2")
	const buzzer = at + "a source on pitchBuzzer whose row "
	const first = at + "value 1 of row 0 maps to 16 on pitchBuzzer, and the target is 0 to 15"
	const second = at + "value 1 of row 1 maps to 200 on pitchBuzzer, and the target is 0 to 15"
	reports(t, "the shape part", mapped(startOf(shapes, pitchBuzzer, bothOf(100, apart)),
		shapeOf(two), shapeOf(large), shapeOf(others), noteOf(110),
		parted(bothOf(16380, apart), two, large), noteOf(200)),
		"row 1: "+buzzer+"0 is 8, and a key is 0 to 1",
		"row 1: "+buzzer+"1 is 10, and a key is 0 to 1",
		"row 2: "+first, "row 2: "+second,
		"row 5: "+first, "row 5: "+second,
		"row 5: "+at+"level 0 of the source is entry 16400"+ofScale)
	all := levelOf(two)
	all.Mapping = map[ymxs.Register]int{ymxs.R0: 9}
	all.Cut = &ymxs.Cut{First: 0, Last: 6}
	reports(t, "after the mapping, and before the cut", mapped(toneOf(triangle, 100, apart), all),
		"row 1: Timer A: a mapping through transformation 9, and the tune has 5",
		"row 1: "+tone+"2 is 2, and a key is 0 to 1",
		"row 1: "+at+"the source has 4 rows and the cut ends at row 6")
	reports(t, "an effect that has ended, and an idle timer", mapped(levelOf(two), shapeOf(large),
		startOf(stairs, pitchTone, parted(bothOf(100, down), 0, 0)), ymxs.Stop{}, levelOf(two),
		startOf(stairs, ymxs.Setting(ymxs.R8), noteOf(1)), levelOf(high)))
}

// The effects that a deferred start leaves in doubt can have different parts
// (SPEC.md 3.5, 3.10.7). A shape part does not make two effects of one on a
// tone.
func TestAChangeOfAPartIsCheckedAgainstTheDeferredStartsToo(t *testing.T) {
	const second = "Timer A: start of row 1: "
	const tone = second + "a source on pitchToneA whose row "
	reports(t, "another part and another detune", mapped(toneOf(stairs, 100, down),
		deferred(startOf(stairs, pitchTone, parted(bothOf(100, apart), small, 0))), levelOf(0),
		noteOf(3)),
		"row 2: "+tone+"0 is 5, and the detune has levels 0 to 2",
		"row 2: "+tone+"1 is 4, and the detune has levels 0 to 2",
		"row 2: "+tone+"2 is 3, and the detune has levels 0 to 2",
		"row 3: Timer A: start of row 0: level 5 of the source is entry -2"+ofScale,
		"row 3: Timer A: start of row 0: level 4 of the source is entry -1"+ofScale)
	reports(t, "the part of its row, with a later note", mapped(toneOf(triangle, 100, down),
		deferred(startOf(triangle, pitchTone, parted(bothOf(100, down), small, 0))),
		levelOf(others), noteOf(1)),
		"row 3: Timer A: start of row 0: level 2 of the source is entry -1"+ofScale,
		"row 3: "+second+"level 2 of the source is entry -1"+ofScale)
	reports(t, "another shape part", mapped(startOf(shapes, pitchBuzzer, bothOf(100, apart)),
		deferred(startOf(shapes, pitchBuzzer, parted(bothOf(100, apart), 0, others))),
		shapeOf(large), noteOf(16370)),
		"row 2: Timer A: start of row 0: value 1 of row 0 maps to 16 on pitchBuzzer, and the"+
			" target is 0 to 15",
		"row 2: Timer A: start of row 0: value 1 of row 1 maps to 200 on pitchBuzzer, and the"+
			" target is 0 to 15",
		"row 3: Timer A: start of row 0: level 1 of the source is entry 16390"+ofScale)
	reports(t, "the shape part of a tone", mapped(toneOf(triangle, 100, apart),
		deferred(startOf(triangle, pitchTone, parted(bothOf(100, apart), 0, others))),
		shapeOf(large), noteOf(16370)),
		"row 3: Timer A: start of row 0: level 1 of the source is entry 16390"+ofScale,
		"row 3: Timer A: start of row 0: level 2 of the source is entry 16410"+ofScale)
}

// A timer keeps both parts across the wrap, and so does an effect that goes on
// (SPEC.md 1.7, 1.12).
func TestThePartsAreKeptAcrossTheWrap(t *testing.T) {
	const wrap = "row 1, after the wrap: Timer A: "
	const tone = "a source on pitchToneA whose row "
	loops := func(operations ...ymxs.Operation) ymxs.Tune {
		return transformed(pitchParts, pitched(ymxs.Repeating(each(operations...), 1)))
	}
	reports(t, "a start with the level part of the last row", loops(levelOf(small),
		toneOf(stairs, 100, apart), ymxs.Stop{}, levelOf(0)),
		wrap+tone+"0 is 5, and the detune has levels 0 to 2",
		wrap+tone+"1 is 4, and the detune has levels 0 to 2",
		wrap+tone+"2 is 3, and the detune has levels 0 to 2")
	reports(t, "a start with the shape part of the last row", loops(shapeOf(others),
		startOf(shapes, pitchBuzzer, bothOf(100, apart)), ymxs.Stop{}, shapeOf(two)),
		wrap+"a source on pitchBuzzer whose row 0 is 8, and a key is 0 to 1",
		wrap+"a source on pitchBuzzer whose row 1 is 10, and a key is 0 to 1")
	reports(t, "an effect that goes on", loops(toneOf(triangle, 100, apart), levelOf(0),
		startOf(stairs, pitchTone, parted(bothOf(100, apart), small, 0))),
		wrap+"start of row 2: "+tone+"0 is 5, and the detune has levels 0 to 2",
		wrap+"start of row 2: "+tone+"1 is 4, and the detune has levels 0 to 2",
		wrap+"start of row 2: "+tone+"2 is 3, and the detune has levels 0 to 2")
	reports(t, "the part of a deferred start that waits across the wrap", loops(
		toneOf(triangle, 100, flat), noteOf(16350), noteOf(100), levelOf(small),
		deferred(startOf(stairs, pitchTone, parted(bothOf(100, apart), small, 0)))),
		wrap+"start of row 4: level 3 of the source is entry 16390"+ofScale,
		wrap+"start of row 4: level 2 of the source is entry 16390"+ofScale)
}

// ------------------------------------------------------------------- the loop

// An effect goes on across the wrap, and a timer keeps its note and detune. The
// rows of the loop are checked with both (SPEC.md 1.12, per tune, step 4).
func TestTheRowsOfTheLoopAreCheckedWithTheEffectsOfTheLastRow(t *testing.T) {
	const wrap = ", after the wrap: Timer A: "
	const tone = "a source on pitchToneA whose row "
	goesOn := each(toneOf(triangle, 100, apart), detuneOf(flat), noteOf(16383),
		toneOf(stairs, 200, down))
	reports(t, "an effect that goes on", pitched(ymxs.Repeating(goesOn, 1)),
		"row 1"+wrap+"start of row 3: "+tone+"0 is 5, and the detune has levels 0 to 2",
		"row 1"+wrap+"start of row 3: "+tone+"1 is 4, and the detune has levels 0 to 2",
		"row 1"+wrap+"start of row 3: "+tone+"2 is 3, and the detune has levels 0 to 2")
	reports(t, "no loop", pitched(ymxs.Once(goesOn)))
	reports(t, "the repeat row starts another one", pitched(ymxs.Repeating(goesOn, 0)))
	reports(t, "the last row stops it", pitched(ymxs.Repeating(
		slices.Concat(goesOn, each(ymxs.Stop{})), 1)))
	reports(t, "a start with the note of the last row", pitched(ymxs.Repeating(each(
		noteOf(100), startOf(triangle, pitchTone, detuneOf(apart)), bothOf(16383, flat)), 1)),
		"row 1"+wrap+"level 1 of the source is entry 16403"+ofScale,
		"row 1"+wrap+"level 2 of the source is entry 16423"+ofScale)
	reports(t, "a start with the detune of the last row", pitched(ymxs.Repeating(each(
		detuneOf(down), startOf(stairs, pitchTone, noteOf(100)), ymxs.Stop{},
		detuneOf(flat)), 1)),
		"row 1"+wrap+tone+"0 is 5, and the detune has levels 0 to 2",
		"row 1"+wrap+tone+"1 is 4, and the detune has levels 0 to 2",
		"row 1"+wrap+tone+"2 is 3, and the detune has levels 0 to 2")
	reports(t, "a deferred start that waits across the wrap", pitched(ymxs.Repeating(each(
		toneOf(triangle, 400, apart), detuneOf(deep), noteOf(300),
		deferred(toneOf(triangle, 200, apart))), 1)),
		"row 1"+wrap+"start of row 3: level 0 of the source is entry -50"+ofScale,
		"row 1"+wrap+"start of row 3: level 1 of the source is entry -50"+ofScale,
		"row 1"+wrap+"start of row 3: level 2 of the source is entry -50"+ofScale)
	reports(t, "the detune of a deferred start, found in the third pass", pitched(
		ymxs.Repeating(each(toneOf(triangle, 100, flat), noteOf(16363), noteOf(100),
			deferred(startOf(triangle, pitchTone, ymxs.Change{})),
			deferred(startOf(shapes, pitchBuzzer, detuneOf(apart)))), 1)),
		"row 1"+wrap+"start of row 3: level 2 of the source is entry 16403"+ofScale)
	reports(t, "a deferred start that waits in the loop alone", plays(
		deferred(toneOf(triangle, 200, apart)), noteOf(300), detuneOf(deep)),
		"row 2"+wrap+"start of row 0: level 0 of the source is entry -50"+ofScale,
		"row 2"+wrap+"start of row 0: level 1 of the source is entry -50"+ofScale,
		"row 2"+wrap+"start of row 0: level 2 of the source is entry -50"+ofScale)
}

// --------------------------------------------------------------- the warnings

// warns compares the warnings of a tune without errors with the lines.
func warns(t *testing.T, named string, tune ymxs.Tune, want ...string) {
	t.Helper()
	reports(t, named, tune)
	lines(t, named, check.Writing(tune), want)
}

// An effect on a pitch target runs on each register of its target, also where
// a row of its source has fewer values (SPEC.md 6.2(b)).
func TestTheRulesOfAWriterReadTheRegistersOfAPitchTarget(t *testing.T) {
	tone := onTimers(ymxs.TimerA, toneOf(triangle, 100, apart))
	buzzer := onTimers(ymxs.TimerA, startOf(shapes, pitchBuzzer, bothOf(100, apart)))
	looping := func(at int, rows ...ymxs.Row) ymxs.Tune {
		return pitched(ymxs.Repeating(rows, at))
	}
	const played = " when its last row has played: the wrap resumes with the timer running" +
		" from the pass before"
	const order = ": rule 2 leaves the order of two timers writing one register to the writer"
	warns(t, "rule 1 on the high bits of a tone", looping(0, tone, row(1, 2)),
		"row 1: Timer A runs on R0, and this row sets it")
	warns(t, "rule 1 on the high byte of the envelope", looping(0, buzzer, row(12, 2),
		row(11, 2, 13, 8)),
		"rows 1 to 2: Timer A runs on R11 from row 0, and 2 of them set it")
	warns(t, "rule 1(c), the shape", looping(0, buzzer, row(13, 8)))
	warns(t, "rule 1(d), with a note on the repeat row",
		looping(1, tone, onTimers(ymxs.TimerA, noteOf(120)), ymxs.Row{}),
		"the tune repeats to row 1, and Timer A runs on R0"+played)
	reset := noteOf(120)
	reset.TimerReset, reset.PlaceReset = true, true
	warns(t, "rule 1(d), with a reset on the repeat row",
		looping(1, tone, onTimers(ymxs.TimerA, reset)))
	warns(t, "rule 1(f)", looping(0, tone, ymxs.Row{Syncs: [3]bool{true, true, false}}),
		"row 1: Timer A runs on R0, and this row syncs voice A: the frame leaves the sync to"+
			" the effect")
	warns(t, "rule 2", looping(0, ymxs.Row{Operations: map[ymxs.Timer]ymxs.Operation{
		ymxs.TimerA: toneOf(triangle, 100, apart),
		ymxs.TimerB: startOf(triangle, ymxs.Setting(ymxs.R1), noteOf(1)),
		ymxs.TimerC: startOf(triangle, ymxs.PitchTone{Voice: ymxs.VoiceB}, bothOf(1, flat)),
		ymxs.TimerD: startOf(triangle, ymxs.Setting(ymxs.R13), noteOf(1))}},
		onTimers(ymxs.TimerC, startOf(shapes, pitchBuzzer, bothOf(100, apart)))),
		"row 0: Timer B starts on R1, where Timer A runs"+order,
		"row 1: Timer C starts on R13, where Timer D runs"+order)
	warns(t, "rule 5(d)", looping(0, row(7, 57), tone, ymxs.Row{},
		onTimers(ymxs.TimerA, ymxs.Stop{})),
		"rows 1 to 2: Timer A runs on R0 in 2 of them while voice A has volume 0 or its tone"+
			" off")
}

// The filter of rule 5 leaves the last period before a pitch target in its
// row, as for every other effect on the period, and keeps the scales and the
// detunes.
func TestTheFilterKeepsThePeriodBeforeAPitchTarget(t *testing.T) {
	start := onTimers(ymxs.TimerB, toneOf(triangle, 100, apart))
	change := onTimers(ymxs.TimerB, noteOf(9))
	stop := onTimers(ymxs.TimerB, ymxs.Stop{})
	tune := pitched(ymxs.Repeating([]ymxs.Row{row(0, 1, 7, 57), row(0, 2), row(0, 3), start,
		change, with(row(0, 6), ymxs.TimerB, ymxs.Stop{}), row(7, 56)}, 0))
	reports(t, "no errors", tune)
	got, left := check.Unheard(tune)
	want := pitched(ymxs.Repeating([]ymxs.Row{row(0, 1, 7, 57), row(), row(0, 3), start, change,
		stop, row(0, 6, 7, 56)}, 0))
	if left != 2 || strings.Join(registers(got), "|") != strings.Join(registers(want), "|") ||
		got.ToneScale != tones || got.BuzzerScale != buzzes ||
		len(got.Detunes) != len(pitchDetunes) {
		t.Errorf("%d values left out, and the rows are %q", left, registers(got))
	}
}
