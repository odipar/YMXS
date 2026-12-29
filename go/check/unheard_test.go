package check_test

import (
	"fmt"
	"maps"
	"math/rand"
	"reflect"
	"strings"
	"testing"

	"github.com/odipar/ymxs/go/check"
	"github.com/odipar/ymxs/go/ymxs"
)

// The filter for rule 5 of SPEC.md 6 (doc/tools.md 3.9). The cases are those
// of the Java UnheardTest.

// heard filters a tune and compares the registers of its rows, each written
// as "0:100 8:0". It also compares the number of values that were left out.
func heard(t *testing.T, named string, one ymxs.Tune, left int, want ...string) {
	t.Helper()
	lines(t, named+": the errors", check.Tune(one), nil)
	got, count := check.Unheard(one)
	lines(t, named, registers(got), want)
	if count != left {
		t.Errorf("%s: %d values left out, not %d", named, count, left)
	}
	again, more := check.Unheard(got)
	if more != 0 || !reflect.DeepEqual(registers(again), registers(got)) {
		t.Errorf("%s: a second run leaves %d more values out", named, more)
	}
}

// registers returns the registers of each row as text.
func registers(one ymxs.Tune) []string {
	var out []string
	for _, row := range one.Table.Rows {
		var said []string
		for _, value := range ymxs.Registered(row) {
			said = append(said, fmt.Sprintf("%d:%d", ymxs.Number(value.Register), value.Value))
		}
		out = append(out, strings.Join(said, " "))
	}
	return out
}

// loop returns a tune with these rows that repeats to row 0.
func loop(rows ...ymxs.Row) ymxs.Tune {
	return tune(rows, 50)
}

func TestTheRowAfterASilenceSetsThePeriod(t *testing.T) {
	heard(t, "volume 0", loop(row(0, 1, 1, 2, 7, 56, 8, 0), row(0, 100), row(0, 101, 1, 3),
		row(), row(8, 12), row(0, 90)), 3,
		"0:1 1:2 7:56 8:0", "", "", "", "0:101 1:3 8:12", "0:90")
	heard(t, "the tone off, from the row that turns it off",
		loop(row(2, 1, 3, 1, 7, 56, 9, 9), row(2, 5, 7, 58), row(2, 6), row(7, 56)), 2,
		"2:1 3:1 7:56 9:9", "7:58", "", "2:6 7:56")
	heard(t, "a row that sets the period itself",
		loop(row(4, 1, 7, 60), row(4, 2, 5, 3), row(4, 9, 7, 56)), 2,
		"4:1 7:60", "", "4:9 5:3 7:56")
	heard(t, "a period that comes back to the value from before the silence",
		loop(row(0, 1, 7, 57), row(0, 2), row(0, 1), row(7, 56)), 2,
		"0:1 7:57", "", "", "7:56")
	heard(t, "a row that sets the value from before the silence again",
		loop(row(0, 1, 7, 57), row(0, 2), row(0, 1, 7, 56), row(0, 1)), 2,
		"0:1 7:57", "", "7:56", "0:1")
	heard(t, "a period that no row has set before",
		loop(row(7, 57), row(0, 2), row(7, 56), row(0, 1)), 1,
		"7:57", "", "0:2 7:56", "0:1")
	heard(t, "no silence", loop(row(0, 1, 7, 56, 8, 5), row(0, 2)), 0,
		"0:1 7:56 8:5", "0:2")
}

func TestTheNoisePeriodIsLeftOutWhereNoVoiceHasNoise(t *testing.T) {
	heard(t, "voice A alone has noise", loop(row(6, 1, 7, 0b110111, 8, 12), row(6, 4),
		row(6, 5, 8, 0), row(6, 7), row(8, 3)), 2,
		"6:1 7:55 8:12", "6:4", "8:0", "", "6:7 8:3")
}

// The repeat row sets a value that the end of the tune left out, where the
// first pass has the same value there. Otherwise the last value stays.
func TestAPeriodAtTheRepeatRowIsRightInEachPass(t *testing.T) {
	heard(t, "the repeat row sets the period", loop(row(0, 1, 7, 56, 8, 9), row(0, 5, 8, 0),
		row(0, 6)), 2,
		"0:1 7:56 8:9", "8:0", "")
	heard(t, "both passes come to it with one value", repeating([]ymxs.Row{
		row(0, 6, 7, 56, 8, 9), row(8, 9), row(0, 5, 8, 0), row(0, 6)}, 50, 1), 2,
		"0:6 7:56 8:9", "8:9", "8:0", "")
	heard(t, "the last row leaves another value than the first pass has",
		repeating([]ymxs.Row{row(0, 1, 7, 56, 8, 9), row(8, 9), row(0, 5, 8, 0), row(0, 6)},
			50, 1), 1,
		"0:1 7:56 8:9", "8:9", "8:0", "0:6")
	heard(t, "a silence before the repeat row, and the same value at the end",
		repeating([]ymxs.Row{row(0, 1, 7, 57), row(0, 2), row(0, 6), row(7, 56), row(0, 5),
			row(0, 6)}, 50, 3), 2,
		"0:1 7:57", "", "", "0:6 7:56", "0:5", "0:6")
	heard(t, "a silence before the repeat row, and another value at the end",
		repeating([]ymxs.Row{row(0, 1, 7, 57), row(0, 2), row(0, 6), row(7, 56), row(0, 5)},
			50, 3), 1,
		"0:1 7:57", "", "0:6", "7:56", "0:5")
	heard(t, "after the repeat row the value can be that of the last row",
		repeating([]ymxs.Row{row(0, 1, 7, 56), row(7, 57), row(0, 2), row(0, 1), row(7, 56),
			row(0, 3)}, 50, 1), 2,
		"0:1 7:56", "7:57", "", "", "0:1 7:56", "0:3")
}

func TestTheLastRowOfATuneThatPlaysOnceKeepsItsValues(t *testing.T) {
	heard(t, "silent", playedOnce(row(0, 1, 7, 56, 8, 0), row(0, 2), row(1, 1)), 1,
		"0:1 7:56 8:0", "", "1:1")
	heard(t, "heard", playedOnce(row(0, 1, 7, 56, 8, 0), row(0, 2), row(8, 1)), 1,
		"0:1 7:56 8:0", "", "0:2 8:1")
}

// A sync has the period of its row (SPEC.md 3.9.3).
func TestARowThatSyncsTheVoiceKeepsItsPeriod(t *testing.T) {
	syncs := row(1, 4)
	syncs.Syncs = [3]bool{true, false, false}
	heard(t, "voice A", loop(row(0, 1, 7, 57), row(0, 2), syncs, row(0, 3)), 2,
		"0:1 7:57", "", "0:2 1:4", "")
}

// An effect on the period can read the value of the frame, so its rows keep
// their values. The last value before them stays too.
func TestThePeriodOfAnEffectStays(t *testing.T) {
	copying := copies(ymxs.Setting(ymxs.R0), nil, ymxs.Cut{})
	copying.Registers = map[ymxs.Register]int{ymxs.R0: 4}
	heard(t, "copy from frame", loop(row(0, 1, 7, 57), row(0, 2), row(0, 3), copying,
		row(0, 5), with(row(0, 6), ymxs.TimerA, ymxs.Stop{}), row(0, 7), row(7, 56)), 3,
		"0:1 7:57", "", "0:3", "0:4", "0:5", "", "", "0:7 7:56")
	copying.Registers = map[ymxs.Register]int{ymxs.R0: 4, ymxs.R7: 56}
	heard(t, "copy from frame, and the tone is heard", loop(row(0, 1, 7, 57), row(0, 2),
		row(0, 3), copying, with(row(), ymxs.TimerA, ymxs.Stop{})), 1,
		"0:1 7:57", "", "0:3", "0:4 7:56", "")
	heard(t, "a source, where its row does not set the period",
		loop(row(0, 1, 7, 57), row(0, 2), row(0, 3),
			with(row(), ymxs.TimerB, starting(ymxs.R0, low)),
			with(row(0, 6), ymxs.TimerB, ymxs.Stop{}), row(7, 56)), 2,
		"0:1 7:57", "", "0:3", "", "", "0:6 7:56")
	// The source on R9 has eight rows and one or two ticks a frame.
	long := ymxs.OnceSource("long", []int{1, 2, 3, 4, 5, 6, 7, 8})
	first := slow(ymxs.R9, long)
	first.Registers = map[ymxs.Register]int{ymxs.R0: 1, ymxs.R7: 57}
	waits := deferring(ymxs.R0, low)
	waits.Registers = map[ymxs.Register]int{ymxs.R0: 3}
	heard(t, "a start that waits", loop(first, row(0, 2), waits, row(0, 4),
		with(row(0, 5), ymxs.TimerA, ymxs.Stop{}), row(7, 56)), 2,
		"0:1 7:57", "", "0:3", "0:4", "", "0:5 7:56")
}

// An effect on the volume that no row stops goes on after the last row. In
// the next pass the voice is then heard in rows where it was silent before.
func TestAnEffectFromTheLastRowsIsHeardInTheNextPass(t *testing.T) {
	heard(t, "a square", loop(row(0, 1, 7, 56, 8, 0), row(0, 2),
		with(row(), ymxs.TimerA, starting(ymxs.R8, wave))), 0,
		"0:1 7:56 8:0", "0:2", "")
	heard(t, "a square that the repeat row stops", loop(
		with(row(0, 1, 7, 56, 8, 0), ymxs.TimerA, ymxs.Stop{}), row(0, 2),
		with(row(), ymxs.TimerA, starting(ymxs.R8, wave))), 1,
		"0:1 7:56 8:0", "", "0:2")
}

// The end of a source that plays once is estimated from the rate of its
// start. After a change it can come later, so the effect then counts as heard
// up to a stop.
func TestAChangedEffectIsHeardUpToItsStop(t *testing.T) {
	plays := func(second, third, fourth, sixth ymxs.Row) ymxs.Tune {
		first := slow(ymxs.R8, drum) // it ends before row 4
		first.Registers = map[ymxs.Register]int{ymxs.R0: 1, ymxs.R7: 56}
		return loop(first, second, third, fourth, row(8, 0, 0, 2), sixth, row(0, 4), row(8, 9))
	}
	slower := with(row(), ymxs.TimerA, ymxs.Retune(ymxs.By200, 0, false, false))
	waits := deferring(ymxs.R9, wave)
	heard(t, "no change", plays(row(), row(), row(), row(0, 3)), 3,
		"0:1 7:56", "", "", "", "8:0", "", "", "0:4 8:9")
	heard(t, "a start in row 2 that waits", plays(row(), waits, row(), row(0, 3)), 3,
		"0:1 7:56", "", "", "", "8:0", "", "", "0:4 8:9")
	heard(t, "a change in row 1", plays(slower, row(), row(), row(0, 3)), 0,
		"0:1 7:56", "", "", "", "0:2 8:0", "0:3", "0:4", "8:9")
	heard(t, "a change in row 1 and a start in row 2 that waits",
		plays(slower, waits, row(), row(0, 3)), 0,
		"0:1 7:56", "", "", "", "0:2 8:0", "0:3", "0:4", "8:9")
	heard(t, "a change in row 3, after the start that waits",
		plays(row(), waits, slower, row(0, 3)), 0,
		"0:1 7:56", "", "", "", "0:2 8:0", "0:3", "0:4", "8:9")
	heard(t, "a change in row 1, and a stop in row 5",
		plays(slower, row(), row(), with(row(0, 3, 8, 0), ymxs.TimerA, ymxs.Stop{})), 2,
		"0:1 7:56", "", "", "", "0:2 8:0", "8:0", "", "0:4 8:9")
}

// The first tick of a source can come after the row of its start, and a start
// that waits can begin before the estimate. The value of the source then stays
// in the chip, and the filter keeps the values of the rows after it.
func TestAPeriodStaysWhereASourceCanStillWriteIt(t *testing.T) {
	period := ymxs.OnceSource("period", []int{150})
	starts := func(one ymxs.Row, register ymxs.Register, source ymxs.Source, count int,
		reset, deferred bool) ymxs.Row {
		return with(one, ymxs.TimerA, start(ymxs.Setting(register), source,
			ymxs.Retune(ymxs.By200, count, reset, true), deferred, nil))
	}
	first := starts(row(0, 100, 7, 62, 8, 12, 9, 0), ymxs.R9, wave, 0, true, false)
	heard(t, "a start without timerReset", playedOnce(first,
		starts(row(), ymxs.R0, period, 1, false, false), row(0, 50), row(0, 50, 7, 63),
		row(7, 62), row(7, 63)), 0,
		"0:100 7:62 8:12 9:0", "", "0:50", "0:50 7:63", "7:62", "7:63")
	heard(t, "a start that waits, and one that replaces it", playedOnce(first, row(), row(),
		starts(row(), ymxs.R0, period, 0, true, true), row(),
		starts(row(0, 50), ymxs.R9, wave, 0, true, true), row(0, 50, 7, 63), row(7, 62),
		row(7, 63)), 0,
		"0:100 7:62 8:12 9:0", "", "", "", "", "0:50", "0:50 7:63", "7:62", "7:63")
}

func TestTheTuneOfTheCallerStaysTheSame(t *testing.T) {
	one := loop(row(0, 1, 7, 57), row(0, 2), row(7, 56))
	before := registers(one)
	check.Unheard(one)
	lines(t, "the tune", registers(one), before)
}

// chip follows the registers of a tune, to judge without the check which
// tones and noise are heard. A value is -1 where it is not known.
type chip struct {
	frame, value [11]int
	running      map[ymxs.Timer]ymxs.Target
	kept         map[ymxs.Timer]ymxs.Kept
}

func newChip() *chip {
	c := &chip{running: map[ymxs.Timer]ymxs.Target{}, kept: map[ymxs.Timer]ymxs.Kept{}}
	for at := range c.value {
		c.value[at] = -1
	}
	return c
}

// plays returns the registers that an effect runs on in this row, and updates
// the chip.
func (c *chip) plays(row ymxs.Row) [14]bool {
	for _, one := range ymxs.Operations(row) {
		c.kept[one.Timer] = c.kept[one.Timer].After(one.Operation)
		switch one.Operation.(type) {
		case ymxs.Start:
			c.running[one.Timer] = c.kept[one.Timer].Target
		case ymxs.Stop:
			delete(c.running, one.Timer)
		}
	}
	for _, one := range ymxs.Registered(row) {
		if at := ymxs.Number(one.Register); at < len(c.value) {
			c.frame[at], c.value[at] = one.Value, one.Value
		}
	}
	var on [14]bool
	for _, target := range c.running {
		for _, register := range ymxs.TargetRegisters(target) {
			on[ymxs.Number(register)] = true
			if at := ymxs.Number(register); at < len(c.value) {
				c.value[at] = -1
			}
		}
	}
	return on
}

// heard returns whether the tones of voices A to C and the noise are heard.
func (c *chip) heard() [4]bool {
	var out [4]bool
	for voice := range 3 {
		loud := c.value[8+voice] != 0
		out[voice] = loud && (c.value[7] < 0 || c.value[7]>>voice&1 == 0)
		out[noise] = out[noise] || loud && (c.value[7] < 0 || c.value[7]>>(3+voice)&1 == 0)
	}
	return out
}

const noise = 3

// Generated tunes: in three passes each row in which a tone or the noise is
// heard, a sync is performed or an effect runs on the period has the same
// period in both tunes. All other values and the effects are the same too.
func TestEachHeardRowHasTheSamePeriod(t *testing.T) {
	left, tunes := 0, 0
	for seed := range int64(4000) {
		one := generated(rand.New(rand.NewSource(seed)))
		if said := check.Tune(one); len(said) > 0 {
			t.Fatalf("seed %d: %v", seed, said)
		}
		got, count := check.Unheard(one)
		left += count
		if count > 0 {
			tunes++
		}
		a, b := newChip(), newChip()
		at, repeat := 0, ymxs.None
		if to, on := one.Table.Repeat(); on {
			repeat = to
		}
		for step := 0; step < 3*len(one.Table.Rows); step++ {
			x, y := one.Table.Rows[at], got.Table.Rows[at]
			on := a.plays(x)
			b.plays(y)
			if !reflect.DeepEqual(x.Operations, y.Operations) || x.Syncs != y.Syncs {
				t.Fatalf("seed %d row %d: another operation or sync", seed, at)
			}
			for r := 7; r < len(a.value); r++ {
				if a.frame[r] != b.frame[r] {
					t.Fatalf("seed %d row %d: R%d", seed, at, r)
				}
			}
			for period, is := range a.heard() {
				from, to := 2*period, 2*period+1
				if period == noise {
					from, to = 6, 6
				}
				uses := on[from] || on[to] || period < noise && x.Syncs[period]
				for r := from; r <= to; r++ {
					if (is || uses) && (a.value[r] != b.value[r] || uses &&
						a.frame[r] != b.frame[r]) {
						t.Fatalf("seed %d step %d row %d: R%d is %d, not %d\n%s\n%s", seed, step,
							at, r, b.value[r], a.value[r], strings.Join(registers(one), "\n"),
							strings.Join(registers(got), "\n"))
					}
				}
			}
			if at++; at == len(one.Table.Rows) {
				if repeat == ymxs.None {
					break
				}
				at = repeat
			}
		}
		again, more := check.Unheard(got)
		if more != 0 || !reflect.DeepEqual(registers(again), registers(got)) {
			t.Fatalf("seed %d: a second run leaves %d more values out\n%v\n%s\n\n%s\n\n%s",
				seed, more, one.Table, strings.Join(registers(one), "\n"),
				strings.Join(registers(got), "\n"), strings.Join(registers(again), "\n"))
		}
	}
	if left < 4000 || tunes < 1500 {
		t.Errorf("%d values left out in %d tunes: the generated tunes have too few", left, tunes)
	}
}

// generated returns a tune of 2 to 30 rows with random registers, syncs and
// effects, also on a pitch target. Its sources all repeat, so that an effect
// runs up to a row that stops it. Transformation 1 is for a level part, and 2
// for a shape part.
func generated(random *rand.Rand) ymxs.Tune {
	values := map[ymxs.Register][]int{ymxs.R7: {56, 57, 58, 7, 63, 0}, ymxs.R8: {0, 0, 9},
		ymxs.R9: {0, 0, 9}, ymxs.R10: {0, 0, 9}}
	targets := []ymxs.Target{ymxs.Setting(ymxs.R0), ymxs.Setting(ymxs.R3),
		ymxs.Setting(ymxs.R6), ymxs.Setting(ymxs.R7), ymxs.Setting(ymxs.R8),
		ymxs.Setting(ymxs.R8), ymxs.Setting(ymxs.R9), ymxs.SetTone{Voice: ymxs.VoiceA, Sync: true},
		ymxs.PitchTone{Voice: ymxs.VoiceB}, ymxs.PitchBuzzer{}}
	rows := make([]ymxs.Row, 2+random.Intn(29))
	for at := range rows {
		one := row()
		for register := ymxs.R0; register <= ymxs.R10; register++ {
			if random.Intn(4) > 0 {
				continue
			}
			if of, ok := values[register]; ok {
				one.Registers[register] = of[random.Intn(len(of))]
			} else {
				one.Registers[register] = random.Intn(3)
			}
		}
		one.Syncs[random.Intn(3)] = random.Intn(12) == 0
		if random.Intn(4) == 0 {
			timer := ymxs.Timers[random.Intn(2)]
			if random.Intn(2) == 0 {
				one = with(one, timer, ymxs.Stop{})
			} else {
				target := targets[random.Intn(len(targets))]
				if ymxs.IsPitch(target) {
					one = with(one, timer, randomPitch(random, target))
				} else if tone, ok := target.(ymxs.SetTone); ok {
					one.Operations = copies(tone, nil, ymxs.Cut{}).Operations
				} else if random.Intn(2) == 0 {
					one.Operations = copies(target, nil, ymxs.Cut{}).Operations
				} else {
					one = with(one, timer, struck(target, low, ymxs.By4, 100))
				}
			}
		}
		rows[at] = one
	}
	made := tune(rows, 50)
	made.ToneScale = &ymxs.Scale{Period: 250478592, Octave: 512}
	made.BuzzerScale = &ymxs.Scale{Period: 15654912, Octave: 512}
	made.Detunes = []ymxs.Detune{{Name: "a", Entries: []int{0, 0, 0}},
		{Name: "b", Entries: []int{-50, 0, 50}}}
	made.Transformations = []ymxs.Transformation{{Name: "down", Entries: []int{2, 1, 0}},
		{Name: "other shapes", Entries: []int{0, 1, 2, 3, 4, 5, 6, 7, 14, 12, 0}}}
	switch random.Intn(3) {
	case 0:
		made.Table = ymxs.Once(made.Table.Rows)
	case 1:
		made.Table = ymxs.Repeating(made.Table.Rows, random.Intn(len(rows)))
	}
	return made
}

// randomPitch returns a start on a pitch target, at random with a level part and
// a shape part. The levels are 0 to 2. A note is 100 to 16,099, so with each
// entry of a detune it is in the scale.
func randomPitch(random *rand.Rand, target ymxs.Target) ymxs.Start {
	plays := ymxs.RepeatingSource("levels", []int{0, 1, 2, 1}, 0)
	if _, ok := target.(ymxs.PitchBuzzer); ok {
		plays = ymxs.Source{Name: "shapes", Table: ymxs.Repeating([][]int{{0, 8}, {2, 10}}, 0)}
	}
	note, detune := 100+random.Intn(16000), 1+random.Intn(2)
	level, shape := random.Intn(2), 2*random.Intn(2)
	out := struck(target, plays, ymxs.By4, 100)
	out.Change.Note, out.Change.Detune = &note, &detune
	out.Change.LevelPart, out.Change.ShapePart = &level, &shape
	return out
}

// A tune without silent periods is the same tune after the filter.
func TestATuneWithinRuleFiveStaysTheSame(t *testing.T) {
	one := loop(row(0, 1, 7, 56, 8, 5), row(0, 2), row(8, 0), row(0, 3, 8, 4))
	got, left := check.Unheard(one)
	if left != 0 || !maps.EqualFunc(one.Table.Rows[3].Registers, got.Table.Rows[3].Registers,
		func(a, b int) bool { return a == b }) {
		t.Errorf("%d values left out", left)
	}
	lines(t, "the rows", registers(got), registers(one))
}
