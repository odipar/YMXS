package check_test

import (
	"fmt"
	"slices"
	"strings"
	"testing"

	"github.com/odipar/ymxs/go/check"
	"github.com/odipar/ymxs/go/ymxs"
)

// registry has the sources and the transformations that the tests select by
// number, with one number for equal values. The function repeating makes the
// lists of a tune from it: those that the rows select, numbered from 1 in the
// order of first use. That order is by row, then Timers A to D, then the
// source of a start, then the parts of a mapping in the order of the
// registers. Copy from frame and the identity are always 0.
var registry struct {
	sources         []ymxs.Source
	transformations []ymxs.Transformation
}

// number returns the number of the value in the list, from 1 on. A value that
// is not in the list yet is added at the end.
func number[T any](list *[]T, value T, equal func(a, b T) bool) int {
	for at, one := range *list {
		if equal(one, value) {
			return at + 1
		}
	}
	*list = append(*list, value)
	return len(*list)
}

// source returns the number for the source in a start.
func source(one ymxs.Source) int {
	return number(&registry.sources, one, ymxs.SourceEqual)
}

// part returns the number for the transformation in a mapping.
func part(transformation ymxs.Transformation) int {
	return number(&registry.transformations, transformation, ymxs.TransformationEqual)
}

// through returns a mapping with this transformation for the register.
func through(register ymxs.Register, transformation ymxs.Transformation) map[ymxs.Register]int {
	return map[ymxs.Register]int{register: part(transformation)}
}

// identity returns the identity for every register of the target.
func identity(target ymxs.Target) map[ymxs.Register]int {
	out := map[ymxs.Register]int{}
	for _, register := range ymxs.TargetRegisters(target) {
		out[register] = ymxs.Identity
	}
	return out
}

// tune returns a tune with these rows and this rate, which repeats to row 0.
// Its lists are those of repeating.
func tune(rows []ymxs.Row, rate int) ymxs.Tune {
	return repeating(rows, rate, 0)
}

// repeating returns a tune with these rows and this rate, which repeats to
// row at. Its sources and transformations are those that the rows select,
// numbered in the order of first use.
func repeating(rows []ymxs.Row, rate, at int) ymxs.Tune {
	var sources []ymxs.Source
	var transformations []ymxs.Transformation
	numbered := func(change ymxs.Change) ymxs.Change {
		if len(change.Mapping) == 0 {
			return change
		}
		mapping := map[ymxs.Register]int{}
		for _, one := range ymxs.Ordered(change.Mapping) {
			mapping[one.Register] = ymxs.Identity
			if one.Value != ymxs.Identity {
				mapping[one.Register] = number(&transformations,
					registry.transformations[one.Value-1], ymxs.TransformationEqual)
			}
		}
		change.Mapping = mapping
		return change
	}
	out := make([]ymxs.Row, len(rows))
	for i, row := range rows {
		operations := map[ymxs.Timer]ymxs.Operation{}
		for _, one := range ymxs.Operations(row) {
			switch o := one.Operation.(type) {
			case ymxs.Start:
				if o.Source != ymxs.Frame {
					o.Source = number(&sources, registry.sources[o.Source-1],
						ymxs.SourceEqual)
				}
				o.Change = numbered(o.Change)
				operations[one.Timer] = o
			case ymxs.Change:
				operations[one.Timer] = numbered(o)
			default:
				operations[one.Timer] = o
			}
		}
		row.Operations = operations
		out[i] = row
	}
	return ymxs.Tune{Metadata: ymxs.Metadata{Title: "built", Writer: "check_test"}, Rate: rate,
		Sources:         sources,
		Transformations: transformations, Table: ymxs.Repeating(out, at)}
}

// start returns a start of the source on the target, with the prescaler, the
// count and the resets of rate, the mapping, and a cut of the whole source.
func start(target ymxs.Target, one ymxs.Source, rate ymxs.Change, deferred bool,
	mapping map[ymxs.Register]int) ymxs.Start {
	return ymxs.Starting(source(one), target, *rate.Prescaler, *rate.Count,
		rate.TimerReset, rate.PlaceReset, deferred, mapping, ymxs.Whole(one))
}

// struck returns a start that plays the source from its first row, with a
// full first period and a cut of the whole source. The timer keeps its
// mapping.
func struck(target ymxs.Target, one ymxs.Source, by ymxs.Prescaler, count int) ymxs.Start {
	return start(target, one, ymxs.Retune(by, count, true, true), false, nil)
}

// What the two chips cannot do is an error, and every error is reported, not
// only the first.
func TestAStructureOutsideTheTwoChipsIsAFault(t *testing.T) {
	square := ymxs.RepeatingSource("square 12", []int{12, 0}, 0)
	rows := []ymxs.Row{
		{Registers: map[ymxs.Register]int{ymxs.R1: 99}, Operations: map[ymxs.Timer]ymxs.Operation{
			ymxs.TimerA: start(ymxs.Setting(ymxs.R8), square,
				ymxs.Retune(ymxs.By4, 256, false, false), false, nil)}},
	}
	said := check.Tune(tune(rows, 50))
	if len(said) != 2 {
		t.Fatalf("%d faults, and two are in it: %s", len(said), strings.Join(said, "; "))
	}
	if !strings.Contains(said[0], "R1 is 0 to 15") {
		t.Errorf("the register is not read: %s", said[0])
	}
	if !strings.Contains(said[1], "a count of 256") {
		t.Errorf("the count is not read: %s", said[1])
	}
}

func TestAStructureTheChipsAllowIsNoFault(t *testing.T) {
	square := ymxs.RepeatingSource("square 12", []int{12, 0}, 0)
	rows := []ymxs.Row{
		{Registers: map[ymxs.Register]int{ymxs.R1: 15}, Operations: map[ymxs.Timer]ymxs.Operation{
			ymxs.TimerA: struck(ymxs.Setting(ymxs.R8), square, ymxs.By4, 100)}},
	}
	if said := check.Tune(tune(rows, 50)); len(said) != 0 {
		t.Errorf("a tune the chips allow is called wrong: %s", strings.Join(said, "; "))
	}
}

// Rule 1 of SPEC.md 6: a row does not set a register while an effect runs on
// it.
func TestARowThatSetsARegisterAnEffectRunsOnIsAWarning(t *testing.T) {
	square := ymxs.RepeatingSource("square 12", []int{12, 0}, 0)
	rows := []ymxs.Row{
		{Registers: map[ymxs.Register]int{}, Operations: map[ymxs.Timer]ymxs.Operation{
			ymxs.TimerA: struck(ymxs.Setting(ymxs.R8), square, ymxs.By4, 100)}},
		{Registers: map[ymxs.Register]int{ymxs.R8: 7}, Operations: map[ymxs.Timer]ymxs.Operation{}},
	}
	said := check.Writing(tune(rows, 50))
	if len(said) != 1 || !strings.Contains(said[0], "runs on R8, and this row sets it") {
		t.Errorf("rule 1 is not read: %v", said)
	}
}

// reckoned is the end of a warning that depends on an estimate of how long a
// source plays (SPEC.md 6.4).
const reckoned = ", which rests on how long a source that plays once runs, reckoned" +
	" from its rate"

// slow returns a start of the source on the register on Timer A, with one or
// two ticks a frame and both resets. A source of two rows therefore plays for
// about two frames (SPEC.md 6.4).
func slow(register ymxs.Register, one ymxs.Source) ymxs.Row {
	return ymxs.Row{Operations: map[ymxs.Timer]ymxs.Operation{
		ymxs.TimerA: start(ymxs.Setting(register), one,
			ymxs.Retune(ymxs.By200, 200, true, true), false, nil)}}
}

// deferring returns a deferred start of the source on the register on Timer
// A. A source of up to fifteen rows plays within one frame.
func deferring(register ymxs.Register, one ymxs.Source) ymxs.Row {
	return ymxs.Row{Operations: map[ymxs.Timer]ymxs.Operation{
		ymxs.TimerA: start(ymxs.Setting(register), one,
			ymxs.Retune(ymxs.By4, 100, true, true), true, nil)}}
}

func sets(register ymxs.Register) ymxs.Row {
	return ymxs.Row{Registers: map[ymxs.Register]int{register: 12}}
}

// A deferred start waits until the source before it has played once. The
// square runs on R8 until row 3, by the estimate, and the drum on R9 from
// there (SPEC.md 6.3, 6.4). The deferred starts of the Java CheckTest are all
// here too.
func TestADeferredStartBeginsWhereTheEffectBeforeItRunsOut(t *testing.T) {
	drum := ymxs.OnceSource("drum", []int{8, 12, 15, 13})
	stop := ymxs.Row{Operations: map[ymxs.Timer]ymxs.Operation{ymxs.TimerA: ymxs.Stop{}}}
	retune := ymxs.Row{Operations: map[ymxs.Timer]ymxs.Operation{
		ymxs.TimerA: ymxs.Bend(ymxs.By200, 190)}}
	both := ymxs.Row{Registers: map[ymxs.Register]int{ymxs.R9: 12, ymxs.R10: 12}}
	for _, one := range []struct {
		named string
		rows  []ymxs.Row
		said  []string
	}{
		{"the drum follows the square",
			[]ymxs.Row{slow(ymxs.R8, square), deferring(ymxs.R9, drum), sets(ymxs.R8),
				sets(ymxs.R9), {}},
			[]string{"row 2: Timer A runs on R8, and this row sets it" + reckoned,
				"row 3: Timer A runs on R9, and this row sets it" + reckoned}},
		{"an idle timer starts it at its row",
			[]ymxs.Row{deferring(ymxs.R8, square), sets(ymxs.R8)},
			[]string{"row 1: Timer A runs on R8, and this row sets it"}},
		{"a stop discards it",
			[]ymxs.Row{slow(ymxs.R8, square), deferring(ymxs.R9, drum), stop, sets(ymxs.R9)},
			nil},
		{"a start discards it",
			[]ymxs.Row{slow(ymxs.R8, square), deferring(ymxs.R9, longer), slow(ymxs.R10, drum),
				sets(ymxs.R9)},
			nil},
		{"a second replaces the first",
			[]ymxs.Row{slow(ymxs.R8, square), deferring(ymxs.R9, drum),
				deferring(ymxs.R10, drum), both, {}},
			[]string{"row 3: Timer A runs on R10, and this row sets it" + reckoned}},
		{"it meets another timer where it begins",
			[]ymxs.Row{{Operations: map[ymxs.Timer]ymxs.Operation{
				ymxs.TimerA: slow(ymxs.R9, other).Operations[ymxs.TimerA],
				ymxs.TimerB: struck(ymxs.Setting(ymxs.R8), square, ymxs.By4, 100)}},
				deferring(ymxs.R8, drum), {}, {}},
			[]string{"row 3: Timer A starts on R8, where Timer B runs: rule 2 leaves the" +
				" order of two timers writing one register to the writer" + reckoned}},
		{"a retune leaves it pending",
			[]ymxs.Row{slow(ymxs.R8, square), deferring(ymxs.R9, drum), retune, sets(ymxs.R9),
				{}},
			[]string{"row 3: Timer A runs on R9, and this row sets it" + reckoned}},
	} {
		said := check.Writing(tune(one.rows, 50))
		if strings.Join(said, "\n") != strings.Join(one.said, "\n") {
			t.Errorf("%s: %q, and SPEC.md 6.3 reads %q", one.named, said, one.said)
		}
	}
}

// volume returns the transformation Vn of SPEC.md 3.6.5: 16 entries, where
// entry k is k × n / 15.
func volume(n int) ymxs.Transformation {
	entries := make([]int, 16)
	for k := range entries {
		entries[k] = k * n / 15
	}
	return ymxs.Transformation{Name: fmt.Sprintf("V%d", n), Entries: entries}
}

// wide returns a transformation with this name and 256 entries, so that every
// byte is a key. Entry k is k × n / 15.
func wide(named string, n int) ymxs.Transformation {
	entries := make([]int, 256)
	for k := range entries {
		entries[k] = k * n / 15
	}
	return ymxs.Transformation{Name: named, Entries: entries}
}

// first returns the transformation with only its first e entries.
func first(transformation ymxs.Transformation, e int) ymxs.Transformation {
	transformation.Entries = transformation.Entries[:e]
	return transformation
}

// on returns a row with this operation on Timer A, and no registers.
func on(effect ymxs.Operation) ymxs.Row {
	return ymxs.Row{Registers: map[ymxs.Register]int{},
		Operations: map[ymxs.Timer]ymxs.Operation{ymxs.TimerA: effect}}
}

// voiceA is the target for the three registers of voice A.
var voiceA = ymxs.SetVoice{Voice: ymxs.VoiceA}

// voice returns a start on setVoiceA of a note with these rows and this
// mapping.
func voice(rows [][]int, mapping map[ymxs.Register]int) ymxs.Start {
	return start(voiceA, ymxs.Source{Name: "a note", Table: ymxs.Repeating(rows, 0)},
		ymxs.Retune(ymxs.By50, 60, true, true), false, mapping)
}

func lines(t *testing.T, named string, said, want []string) {
	t.Helper()
	if strings.Join(said, "\n") != strings.Join(want, "\n") {
		t.Errorf("%s:\n%s\nand SPEC.md 1.12 reads\n%s", named, strings.Join(said, "\n"),
			strings.Join(want, "\n"))
	}
}

// prefixed returns the lines, each with the prefix before it.
func prefixed(prefix string, said ...string) []string {
	out := make([]string, len(said))
	for at, line := range said {
		out[at] = prefix + line
	}
	return out
}

// The errors of a transformation come before those of the rows, in the order
// of the numbers, and each has the number and the name. The first is a wrong
// number of entries, and then each wrong entry, in the order of the keys
// (SPEC.md 1.9, 1.12, per tune, step 2).
func TestTheErrorsOfATransformationComeBeforeTheRows(t *testing.T) {
	none := ymxs.Transformation{Name: "none", Entries: []int{}}
	long := wide("long", 15)
	long.Entries = append(long.Entries, 300)
	outside := wide("wide", 15)
	outside.Entries[3], outside.Entries[1] = 256, -1
	note := [][]int{{1, 1, 15}}
	rows := []ymxs.Row{
		on(voice(note, through(ymxs.R8, outside))),
		on(ymxs.Remap(through(ymxs.R8, none))),
		on(ymxs.Remap(through(ymxs.R8, long))),
		on(ymxs.Remap(through(ymxs.R8, outside))),
	}
	rows[0].Registers[ymxs.R1] = 16
	lines(t, "three transformations", check.Tune(tune(rows, 50)), []string{
		"transformation 1, wide: entry 1 is -1, and an entry is 0 to 255",
		"transformation 1, wide: entry 3 is 256, and an entry is 0 to 255",
		"transformation 2, none: the transformation has 0 entries, and a transformation has" +
			" 1 to 256",
		"transformation 3, long: the transformation has 257 entries, and a transformation" +
			" has 1 to 256",
		"transformation 3, long: entry 256 is 300, and an entry is 0 to 255",
		"row 0: R1 is 0 to 15, and this row sets it to 16",
	})
	for _, e := range []int{1, 16, 255, 256} {
		if said := check.Transformation(first(wide("V15", 15), e)); len(said) != 0 {
			t.Errorf("V15 of %d entries is free of the errors: %v", e, said)
		}
	}
}

// With a transformation a source value is a key, from 0 to the last one
// (SPEC.md 3.6.1, 3.6.5). A larger value is an error of a start, and of a
// change of the mapping for each start on its timer (1.12, per timer). A
// transformation with 0 or 257 entries has an error for that number, and its
// keys are then not checked.
func TestAValueIsAKeyOfTheTransformationItIsReadThrough(t *testing.T) {
	volumes := volume(15)
	one := ymxs.Transformation{Name: "one", Entries: []int{7}}
	sixteen := [][]int{{1, 1, 15}, {1, 1, 16}}
	for _, each := range []struct {
		named   string
		rows    [][]int
		through ymxs.Transformation
		want    []string
	}{
		{"16 entries", sixteen, volumes, []string{
			"row 0: Timer A: a source on setVoiceA whose row 1 is 16, and a key is 0 to 15"}},
		{"one entry", [][]int{{1, 1, 0}, {1, 1, 1}}, one, []string{
			"row 0: Timer A: a source on setVoiceA whose row 1 is 1, and a key is 0 to 0"}},
	} {
		lines(t, each.named, check.Tune(tune([]ymxs.Row{on(voice(each.rows,
			through(ymxs.R8, each.through)))}, 50)), each.want)
	}

	remapped := []ymxs.Row{
		on(voice(sixteen, nil)),
		on(ymxs.Remap(through(ymxs.R8, volumes))),
		on(ymxs.Remap(through(ymxs.R8, wide("V15", 15)))),
	}
	lines(t, "a change through 16 entries", check.Tune(tune(remapped, 50)), []string{
		"row 1: Timer A: start of row 0: a source on setVoiceA whose row 1 is 16, and a key" +
			" is 0 to 15"})

	none := ymxs.Transformation{Name: "none", Entries: []int{}}
	long := wide("long", 15)
	long.Entries = append(long.Entries, 0)
	high := [][]int{{1, 1, 16}, {1, 1, 300}}
	counted := []ymxs.Row{
		on(voice(high, through(ymxs.R8, long))),
		on(ymxs.Remap(through(ymxs.R8, none))),
		on(ymxs.Remap(through(ymxs.R8, long))),
		{Operations: map[ymxs.Timer]ymxs.Operation{
			ymxs.TimerB: voice(high, through(ymxs.R8, none))}},
	}
	lines(t, "0 and 257 entries", check.Tune(tune(counted, 50)), []string{
		"transformation 1, long: the transformation has 257 entries, and a transformation" +
			" has 1 to 256",
		"transformation 2, none: the transformation has 0 entries, and a transformation has" +
			" 1 to 256",
	})
}

// A change of the mapping is checked against the start on its timer, both
// from a row before that start and from one after it. Entry k of up is k +
// 16, so value 1 becomes too large for R1, and value 2, which is 16, is past
// the last key of V10. The lines are in the order of the rows, then of the
// values, and begin with the row of the start (SPEC.md 1.12, per timer, step 6).
// The start sets the identity for every register of its target. A change
// before it therefore has no effect on the start, and the errors are those of
// the change. The lines are those of the Java CheckTest.
func TestAKeyAboveTheLastKeyOfATableOf16EntriesIsAnErrorOfAChange(t *testing.T) {
	up := volume(15)
	up.Name = "up"
	for k := range up.Entries {
		up.Entries[k] = k + 16
	}
	chord := ymxs.Source{Name: "chord", Table: ymxs.Repeating([][]int{{28, 1, 16},
		{28, 1, 12}}, 0)}
	starts := on(start(voiceA, chord, ymxs.Retune(ymxs.By200, 192, true, true), false,
		identity(voiceA)))
	remap := on(ymxs.Remap(map[ymxs.Register]int{ymxs.R0: ymxs.Identity, ymxs.R1: part(up),
		ymxs.R8: part(volume(10))}))
	said := []string{
		"value 1 of row 0 maps to 17 on setVoiceA, and the target is 0 to 15",
		"a source on setVoiceA whose row 0 is 16, and a key is 0 to 15",
		"value 1 of row 1 maps to 17 on setVoiceA, and the target is 0 to 15"}
	lines(t, "after the start", check.Tune(tune([]ymxs.Row{starts, remap}, 50)),
		prefixed("row 1: Timer A: start of row 0: ", said...))
	lines(t, "before the start", check.Tune(tune([]ymxs.Row{remap, starts}, 50)),
		prefixed("row 0: Timer A: start of row 1: ", said...))
}

// Two transformations are equal where they have the same name and the same
// entries (SPEC.md 3.6.1). A table of 16 entries and one of 256 with the same
// name are therefore two transformations, numbered in the order of first use
// (1.9).
func TestTablesOf16And256EntriesUnderOneNameAreTwoTransformations(t *testing.T) {
	short, whole := volume(15), wide("V15", 15)
	if ymxs.TransformationEqual(short, whole) {
		t.Error("V15 of 16 entries and V15 of 256 are one transformation")
	}
	rows := []ymxs.Row{
		on(voice([][]int{{1, 1, 15}}, through(ymxs.R8, short))),
		on(ymxs.Remap(through(ymxs.R8, whole))),
		on(ymxs.Remap(through(ymxs.R8, volume(15)))),
	}
	built := tune(rows, 50)
	listed := built.Transformations
	if len(listed) != 2 || len(listed[0].Entries) != 16 || len(listed[1].Entries) != 256 {
		t.Errorf("the tune maps through %d transformations, and SPEC.md 1.9 lists two: 16"+
			" entries, then 256", len(listed))
	}
	if change, ok := built.Table.Rows[1].Operations[ymxs.TimerA].(ymxs.Change); !ok ||
		fmt.Sprint(change.Mapping) != fmt.Sprint(map[ymxs.Register]int{ymxs.R8: 2}) {
		t.Errorf("the change of row 1 maps through %v", built.Table.Rows[1].Operations)
	}
	lines(t, "two tables of V15", check.Tune(built), nil)
}

// For a start, the values that are too large for their register with the
// identity, and the keys past the last entry, come first, in the order of the
// rows and values. The mapped values that are too large come after them. A
// value without an entry, or with a wrong entry, has no mapped value to
// check, and the other entries are still used (SPEC.md 1.12).
func TestTheSourceOfAStartIsReadThroughItsMapping(t *testing.T) {
	loud := wide("loud", 15)
	loud.Entries[15], loud.Entries[12] = 40, 33
	broken := wide("broken", 15)
	broken.Entries[15], broken.Entries[12] = 300, 33
	half := wide("half", 7)
	rows := [][]int{{300, 16, 15}, {0, 0, 256}, {1, 1, 12}}
	for _, one := range []struct {
		named   string
		mapping map[ymxs.Register]int
		want    []string
	}{
		{"the identity", nil, []string{
			"a source on setVoiceA whose row 0 is 300, and the target is 0 to 255",
			"a source on setVoiceA whose row 0 is 16, and the target is 0 to 15",
			"a source on setVoiceA whose row 1 is 256, and the target is 0 to 31"}},
		{"a transformation of the volume", through(ymxs.R8, loud), []string{
			"a source on setVoiceA whose row 0 is 300, and the target is 0 to 255",
			"a source on setVoiceA whose row 0 is 16, and the target is 0 to 15",
			"a source on setVoiceA whose row 1 is 256, and a key is 0 to 255",
			"value 2 of row 0 maps to 40 on setVoiceA, and the target is 0 to 31",
			"value 2 of row 2 maps to 33 on setVoiceA, and the target is 0 to 31"}},
		{"a transformation of each value", map[ymxs.Register]int{ymxs.R0: part(half),
			ymxs.R1: part(half), ymxs.R8: part(loud)}, []string{
			"a source on setVoiceA whose row 0 is 300, and a key is 0 to 255",
			"a source on setVoiceA whose row 1 is 256, and a key is 0 to 255",
			"value 2 of row 0 maps to 40 on setVoiceA, and the target is 0 to 31",
			"value 2 of row 2 maps to 33 on setVoiceA, and the target is 0 to 31"}},
	} {
		lines(t, one.named, check.Tune(tune([]ymxs.Row{on(voice(rows, one.mapping))}, 50)),
			prefixed("row 0: Timer A: ", one.want...))
	}
	lines(t, "a transformation with an error", check.Tune(tune([]ymxs.Row{on(voice(rows,
		through(ymxs.R8, broken)))}, 50)), append([]string{
		"transformation 1, broken: entry 15 is 300, and an entry is 0 to 255"},
		prefixed("row 0: Timer A: ",
			"a source on setVoiceA whose row 0 is 300, and the target is 0 to 255",
			"a source on setVoiceA whose row 0 is 16, and the target is 0 to 15",
			"a source on setVoiceA whose row 1 is 256, and a key is 0 to 255",
			"value 2 of row 2 maps to 33 on setVoiceA, and the target is 0 to 31")...))
}

// A change of the mapping is checked against every start on its timer, before
// or after it. A register that the change lists has its new part, and any
// other the part it has at that start. Each source is checked once for the
// same target and parts, with the row of its first start. On a timer without
// starts there is no check (SPEC.md 1.12).
func TestAChangeOfTheMappingIsReadAgainstEachStartOnItsTimer(t *testing.T) {
	loud := wide("loud", 15)
	loud.Entries[15] = 40
	quiet := [][]int{{1, 1, 12}}
	high := [][]int{{1, 1, 15}, {1, 1, 256}}
	tone := start(ymxs.SetTone{Voice: ymxs.VoiceA}, ymxs.Source{Name: "a tone",
		Table: ymxs.Repeating([][]int{{200, 15}}, 0)},
		ymxs.Retune(ymxs.By50, 60, true, true), false, nil)
	rows := []ymxs.Row{
		on(voice(quiet, nil)),
		on(ymxs.Remap(through(ymxs.R8, loud))),
		on(tone),
		on(voice(high, through(ymxs.R8, wide("V0", 0)))),
		on(ymxs.Remap(map[ymxs.Register]int{ymxs.R8: ymxs.Identity})),
		on(voice(quiet, nil)),
	}
	lines(t, "two changes", check.Tune(tune(rows, 50)), []string{
		"row 1: Timer A: start of row 3: value 2 of row 0 maps to 40 on setVoiceA, and the" +
			" target is 0 to 31",
		"row 1: Timer A: start of row 3: a source on setVoiceA whose row 1 is 256, and a key" +
			" is 0 to 255",
		"row 3: Timer A: a source on setVoiceA whose row 1 is 256, and a key is 0 to 255",
		"row 4: Timer A: start of row 3: value 2 of row 1 maps to 256 on setVoiceA, and the" +
			" target is 0 to 31",
	})
	idle := []ymxs.Row{on(ymxs.Remap(through(ymxs.R8, loud))), {}}
	lines(t, "a change of no start", check.Tune(tune(idle, 50)), nil)
}

// level returns a start on setR8 on Timer A of a source with these values,
// one a row. It sets the identity for R8.
func level(named string, values []int) ymxs.Start {
	return start(ymxs.Setting(ymxs.R8), ymxs.RepeatingSource(named, values, 0),
		ymxs.Retune(ymxs.By50, 60, true, true), false, identity(ymxs.Setting(ymxs.R8)))
}

// Two sources with equal rows and different names are two sources (SPEC.md
// 1.9). A change of the mapping is checked against each of them once, and the
// lines begin with the row of the first start of that source with that target
// and those parts (SPEC.md 1.12, per timer, step 6).
func TestAChangeAgainstTwoSourcesOfEqualRowsPrefixesTheRowOfEachStart(t *testing.T) {
	rows := []ymxs.Row{
		on(level("a", []int{16})),
		on(level("b", []int{16})),
		on(ymxs.Remap(through(ymxs.R8, volume(15)))),
		on(level("a", []int{16})),
	}
	lines(t, "two sources of 16", check.Tune(tune(rows, 50)), []string{
		"row 2: Timer A: start of row 0: a source on setR8 whose row 0 is 16, and a key is" +
			" 0 to 15",
		"row 2: Timer A: start of row 1: a source on setR8 whose row 0 is 16, and a key is" +
			" 0 to 15",
	})
	if said := check.Multi(ymxs.NewMulti(tune(rows, 50))); len(said) != 2 ||
		said[0] != "tune 1: row 2: Timer A: start of row 0: a source on setR8 whose row 0"+
			" is 16, and a key is 0 to 15" {
		t.Errorf("a multi reports %q", said)
	}
}

// A line feed or a carriage return in the name of a transformation is written
// as \n or \r, so that a message is always one line (SPEC.md 1.12).
func TestANameInAReportedLineIsOneLine(t *testing.T) {
	for _, one := range []struct{ name, reported string }{
		{"a\nb", `a\nb`}, {"a\rb", `a\rb`}, {"\r\n", `\r\n`}, {`a\nb`, `a\nb`},
	} {
		none := ymxs.Transformation{Name: one.name, Entries: []int{}}
		built := tune([]ymxs.Row{on(start(ymxs.Setting(ymxs.R8),
			ymxs.RepeatingSource("s", []int{1}, 0), ymxs.Retune(ymxs.By50, 60, true, true),
			false, through(ymxs.R8, none)))}, 50)
		lines(t, one.reported, check.Tune(built), []string{"transformation 1, " +
			one.reported + ": the transformation has 0 entries, and a transformation has 1" +
			" to 256"})
		if ymxs.Reported(one.name) != one.reported {
			t.Errorf("%q is reported as %q", one.name, ymxs.Reported(one.name))
		}
	}
	if said := ymxs.Reported("a \"b\" \\ c"); said != "a \"b\" \\ c" {
		t.Errorf("a quotation mark and a backslash are reported as %q", said)
	}
}

// A table with 16 entries of which entry 1 is 300. That entry is an error,
// and the source values are still checked: key 0 has the entry 40, which is
// too large for R8, key 1 is skipped because its entry is wrong, and 20 is
// past the last key. A start and a change have the same errors (SPEC.md
// 1.12).
func TestAnEntryOutside0To255LeavesTheOtherEntriesRead(t *testing.T) {
	v := ymxs.Transformation{Name: "v", Entries: []int{40, 300, 0, 1, 2, 3, 4, 5, 6, 7,
		8, 9, 10, 11, 12, 13}}
	rows := []ymxs.Row{
		on(start(ymxs.Setting(ymxs.R8), ymxs.RepeatingSource("s", []int{0, 1, 20}, 0),
			ymxs.Retune(ymxs.By50, 60, true, true), false, through(ymxs.R8, v))),
		on(ymxs.Remap(through(ymxs.R8, v))),
	}
	lines(t, "one entry of 300", check.Tune(tune(rows, 50)), []string{
		"transformation 1, v: entry 1 is 300, and an entry is 0 to 255",
		"row 0: Timer A: a source on setR8 whose row 2 is 20, and a key is 0 to 15",
		"row 0: Timer A: value 0 of row 0 maps to 40 on setR8, and the target is 0 to 31",
		"row 1: Timer A: start of row 0: value 0 of row 0 maps to 40 on setR8, and the" +
			" target is 0 to 31",
		"row 1: Timer A: start of row 0: a source on setR8 whose row 2 is 20, and a key is" +
			" 0 to 15",
	})
}

// The order of the errors (SPEC.md 1.12). Those of the transformations come
// before those of the rows. A start has first those of its source, its keys
// and its mapped values, and then those of the numbers in its mapping. A
// change has those of its numbers first, and then those of the values, for
// each start, with the row of that start. broken has a wrong number of
// entries, so its keys are not checked. A part without a transformation in
// the tune has no check of its values either. The lines are those of the Java
// CheckTest.
func TestTheErrorsOfTransformationsAndMappingsComeInTheOrderOfOneTwelve(t *testing.T) {
	broken := ymxs.Transformation{Name: "broken", Entries: make([]int, 257)}
	for k := range broken.Entries {
		broken.Entries[k] = k % 256
	}
	broken.Entries[3], broken.Entries[7] = 300, -1
	same := ymxs.Transformation{Name: "same", Entries: make([]int, 256)}
	for k := range same.Entries {
		same.Entries[k] = k
	}
	sixteen := first(same, 16)
	sixteen.Name = "sixteen"
	chord := ymxs.Source{Name: "chord", Table: ymxs.Repeating([][]int{{300, 1, 40},
		{10, 20, 20}}, 0)}
	sources := []ymxs.Source{chord, ymxs.RepeatingSource("loud", []int{5, 300}, 0),
		ymxs.RepeatingSource("under", []int{-3}, 0),
		ymxs.RepeatingSource("high", []int{40, 2}, 0),
		ymxs.RepeatingSource("keys", []int{16}, 0)}
	r8, r9, r10 := ymxs.Setting(ymxs.R8), ymxs.Setting(ymxs.R9), ymxs.Setting(ymxs.R10)
	by := ymxs.By200
	rows := []ymxs.Row{
		{Registers: map[ymxs.Register]int{ymxs.R8: 99}, Operations: map[ymxs.Timer]ymxs.Operation{
			ymxs.TimerA: ymxs.Starting(1, voiceA, by, 400, true, true, false,
				map[ymxs.Register]int{ymxs.R0: 0, ymxs.R1: 1, ymxs.R8: 1},
				ymxs.Cut{First: 0, Last: 1}),
			ymxs.TimerB: ymxs.Starting(2, r8, by, 192, true, true, false,
				map[ymxs.Register]int{ymxs.R8: 2}, ymxs.Cut{First: 0, Last: 1}),
			ymxs.TimerC: ymxs.Starting(3, r9, by, 192, true, true, false,
				map[ymxs.Register]int{ymxs.R9: 5}, ymxs.Cut{First: 0, Last: 0})}},
		{Operations: map[ymxs.Timer]ymxs.Operation{
			ymxs.TimerA: ymxs.Remap(map[ymxs.Register]int{ymxs.R0: 0, ymxs.R1: 0}),
			ymxs.TimerD: ymxs.Remap(map[ymxs.Register]int{ymxs.R0: 0})}},
		{Operations: map[ymxs.Timer]ymxs.Operation{
			ymxs.TimerA: ymxs.Starting(4, r10, by, 192, true, true, false,
				map[ymxs.Register]int{ymxs.R10: 0}, ymxs.Cut{First: 0, Last: 1}),
			ymxs.TimerB: ymxs.Starting(5, r9, by, 192, true, true, false,
				map[ymxs.Register]int{ymxs.R9: 3}, ymxs.Cut{First: 0, Last: 0})}},
		{Operations: map[ymxs.Timer]ymxs.Operation{
			ymxs.TimerA: ymxs.Remap(map[ymxs.Register]int{ymxs.R0: 0, ymxs.R1: 0,
				ymxs.R8: 3})}},
	}
	built := ymxs.Tune{Rate: 0, Sources: sources,
		Transformations: []ymxs.Transformation{same, broken, sixteen},
		Table:           ymxs.Repeating(rows, 0)}
	a0 := "Timer A: start of row 0: "
	lines(t, "the order of 1.12", check.Tune(built), []string{
		"a rate of 0: a player is called at least once a second",
		"transformation 2, broken: the transformation has 257 entries, and a" +
			" transformation has 1 to 256",
		"transformation 2, broken: entry 3 is 300, and an entry is 0 to 255",
		"transformation 2, broken: entry 7 is -1, and an entry is 0 to 255",
		"row 0: R8 is 0 to 31, and this row sets it to 99",
		"row 0: Timer A: a count of 400: a timer's data register is a byte, 0 to 255," +
			" and 0 counts 256",
		"row 0: Timer A: a source on setVoiceA whose row 0 is 300, and the target is 0" +
			" to 255",
		"row 0: Timer A: value 2 of row 0 maps to 40 on setVoiceA, and the target is 0" +
			" to 31",
		"row 0: Timer A: value 1 of row 1 maps to 20 on setVoiceA, and the target is 0" +
			" to 15",
		"row 0: Timer C: row 0 is -3, and a register is 0 upward",
		"row 0: Timer C: a mapping through transformation 5, and the tune has 3",
		"row 1: " + a0 + "value 0 of row 0 maps to 300 on setVoiceA, and the target is" +
			" 0 to 255",
		"row 1: " + a0 + "value 2 of row 0 maps to 40 on setVoiceA, and the target is" +
			" 0 to 31",
		"row 1: " + a0 + "value 1 of row 1 maps to 20 on setVoiceA, and the target is" +
			" 0 to 15",
		"row 1: Timer A: start of row 2: value 0 of row 0 maps to 40 on setR10, and the" +
			" target is 0 to 31",
		"row 2: Timer A: a source on setR10 whose row 0 is 40, and the target is 0 to" +
			" 31",
		"row 2: Timer B: a source on setR9 whose row 0 is 16, and a key is 0 to 15",
		"row 3: " + a0 + "value 0 of row 0 maps to 300 on setVoiceA, and the target is" +
			" 0 to 255",
		"row 3: " + a0 + "a source on setVoiceA whose row 0 is 40, and a key is 0 to" +
			" 15",
		"row 3: " + a0 + "value 1 of row 1 maps to 20 on setVoiceA, and the target is" +
			" 0 to 15",
		"row 3: " + a0 + "a source on setVoiceA whose row 1 is 20, and a key is 0 to" +
			" 15",
		"row 3: Timer A: start of row 2: value 0 of row 0 maps to 40 on setR10, and the" +
			" target is 0 to 31",
	})
}

// A change of the mapping does not affect the run of the effect or a pending
// start. At the repeat row, the warning of rule 1(d) is still reported
// (SPEC.md 6.3).
func TestAChangeOfTheMappingLeavesTheRunAsItWas(t *testing.T) {
	drum := ymxs.OnceSource("drum", []int{8, 12, 15, 13})
	remap := on(ymxs.Remap(map[ymxs.Register]int{ymxs.R8: ymxs.Identity}))
	for _, one := range []struct {
		named string
		tune  ymxs.Tune
		said  []string
	}{
		{"on a running effect", repeating([]ymxs.Row{slow(ymxs.R8, square), remap,
			sets(ymxs.R8), remap, sets(ymxs.R8)}, 50, 1), []string{
			"rows 2 to 4: Timer A runs on R8 from row 0, and 2 of them set it",
			"the tune repeats to row 1, and Timer A runs on R8 when its last row has" +
				" played: the wrap resumes with the timer running from the pass before"}},
		{"with a start pending", repeating([]ymxs.Row{slow(ymxs.R8, square),
			deferring(ymxs.R9, drum), remap, sets(ymxs.R9), {}}, 50, 0),
			[]string{"row 3: Timer A runs on R9, and this row sets it" + reckoned}},
	} {
		said := check.Writing(one.tune)
		if strings.Join(said, "\n") != strings.Join(one.said, "\n") {
			t.Errorf("%s: %q, and SPEC.md 6.3 reads %q", one.named, said, one.said)
		}
	}
}

// A change on an idle timer sets the values that the timer keeps, and the
// timer stays idle. It breaks no rule before the first start, after a stop,
// or after its source has ended by the estimate. This is the same for a
// count, a mapping and a cut (SPEC.md 1.7). The tunes are those of the Java
// CheckTest.
func TestAChangeOfAnIdleTimerIsWithinEveryRule(t *testing.T) {
	drum := ymxs.OnceSource("drum", []int{8, 12, 15, 13})
	starts := on(struck(ymxs.Setting(ymxs.R8), square, ymxs.By4, 100))
	drummed := on(struck(ymxs.Setting(ymxs.R8), drum, ymxs.By4, 100))
	for _, change := range []ymxs.Row{on(ymxs.Bend(ymxs.By4, 90)),
		on(ymxs.Remap(map[ymxs.Register]int{ymxs.R8: ymxs.Identity})), recuts(0, 0)} {
		lines(t, "before the first start", check.Writing(tune([]ymxs.Row{change}, 50)), nil)
		lines(t, "after a stop", check.Writing(tune([]ymxs.Row{starts, on(ymxs.Stop{}),
			change}, 50)), nil)
		lines(t, "after its source has run out by the reckoning", check.Writing(tune(
			[]ymxs.Row{drummed, {}, change}, 50)), nil)
	}
}

// Rule 1(d) at the repeat row. After a change there without a prescaler, a
// count or a reset of the timer, the effect of the last pass goes on, which
// is a warning. A change with one of these writes the timer, and has no
// warning (SPEC.md 6.3 step 5). The tunes are those of the Java CheckTest.
func TestAChangeAtTheRepeatRowLeavesTheWrapToTheRule(t *testing.T) {
	starts := on(struck(ymxs.Setting(ymxs.R8), square, ymxs.By4, 100))
	wraps := []string{"the tune repeats to row 1, and Timer A runs on R8 when its last row" +
		" has played: the wrap resumes with the timer running from the pass before"}
	by10 := ymxs.By10
	for _, one := range []struct {
		named  string
		change ymxs.Change
		said   []string
	}{
		{"a change of the mapping", ymxs.Remap(map[ymxs.Register]int{
			ymxs.R8: ymxs.Identity}), wraps},
		{"a change of the cut", ymxs.Recut(ymxs.Cut{First: 1, Last: 1}), wraps},
		{"a change of the place's reset alone", ymxs.Change{PlaceReset: true}, wraps},
		{"a change of the timer's reset alone", ymxs.Change{TimerReset: true}, nil},
		{"a bend", ymxs.Bend(ymxs.By4, 90), nil},
		{"a change of the prescaler alone", ymxs.Change{Prescaler: &by10}, nil},
	} {
		lines(t, one.named, check.Writing(repeating([]ymxs.Row{starts, on(one.change)}, 50,
			1)), one.said)
	}
}

// remapped returns a tune of 12 rows with errors in the changes of the
// mapping on Timers A, B and D. Each timer has several targets and sources.
// One source starts at two rows, a change comes before a later start, some
// rows have equal mappings, and one change is for a register that only one of
// the targets writes. Each start sets the identity for every register of its
// target. The Java CheckTest has the same tune.
func remapped() ymxs.Tune {
	lo := ymxs.RepeatingSource("lo", []int{3, 20}, 0)
	hi := ymxs.RepeatingSource("hi", []int{40, 5}, 0)
	tone := ymxs.Source{Name: "tone", Table: ymxs.Repeating([][]int{{300, 16}, {10, 2}}, 0)}
	note := ymxs.Source{Name: "note", Table: ymxs.Repeating([][]int{{1, 1, 12},
		{1, 1, 20}}, 0)}
	envelope := ymxs.Source{Name: "env", Table: ymxs.Repeating([][]int{{255, 0}}, 0)}
	up := volume(15)
	up.Name = "up"
	for k := range up.Entries {
		up.Entries[k] = k + 20
	}
	big := wide("big", 15)
	for k := range big.Entries {
		big.Entries[k] = k
	}
	starting := func(target ymxs.Target, one ymxs.Source) ymxs.Start {
		return ymxs.Starting(source(one), target, ymxs.By50, 60, true, true, false,
			identity(target), ymxs.Whole(one))
	}
	upA := ymxs.Remap(through(ymxs.R8, up))
	bigB := ymxs.Remap(through(ymxs.R8, big))
	voiceB := ymxs.Remap(through(ymxs.R9, volume(15)))
	upD := ymxs.Remap(map[ymxs.Register]int{ymxs.R10: part(up), ymxs.R8: part(up)})
	v15D := ymxs.Remap(map[ymxs.Register]int{ymxs.R10: part(volume(15)),
		ymxs.R8: part(volume(15))})
	r8, r10 := ymxs.Setting(ymxs.R8), ymxs.Setting(ymxs.R10)
	plan := map[ymxs.Timer]map[int]ymxs.Operation{
		ymxs.TimerA: {0: starting(r8, lo), 1: upA,
			2: starting(ymxs.SetTone{Voice: ymxs.VoiceA}, tone), 3: upA, 5: upA,
			6: ymxs.Remap(through(ymxs.R1, volume(15))), 8: upA},
		ymxs.TimerB: {0: starting(ymxs.SetVoice{Voice: ymxs.VoiceB}, note), 4: voiceB,
			7: starting(r8, hi), 8: bigB, 9: voiceB, 11: bigB},
		ymxs.TimerD: {0: starting(r10, lo), 1: starting(r8, lo),
			2: ymxs.Remap(map[ymxs.Register]int{ymxs.R10: 0, ymxs.R8: 0}), 3: upD,
			4: starting(r10, lo), 5: v15D,
			6: starting(ymxs.SetEnvelope{}, envelope), 7: upD, 10: v15D},
	}
	rows := make([]ymxs.Row, 12)
	for at := range rows {
		rows[at] = ymxs.Row{Registers: map[ymxs.Register]int{},
			Operations: map[ymxs.Timer]ymxs.Operation{}}
	}
	for timer, operations := range plan {
		for at, effect := range operations {
			rows[at].Operations[timer] = effect
		}
	}
	return tune(rows, 50)
}

// A change of the mapping must fit every start on its timer, at any row
// (SPEC.md 1.12). Each source is checked once with each target, at the row of
// its first start, in the order of the source rows and values. A register
// that the change lists has its new part, and any other the part it has at
// that start. Equal mappings on one timer are checked once. The lines are
// those of the Java CheckTest and ParityTest.
func TestChangesOnThreeTimersReadEveryStartOnTheirTimer(t *testing.T) {
	twenty := " whose row 1 is 20, and a key is 0 to 15"
	a := []string{"Timer A: start of row 0: a source on setR8" + twenty,
		"Timer A: start of row 2: value 0 of row 0 maps to 300 on setToneA, and the" +
			" target is 0 to 255",
		"Timer A: start of row 2: value 1 of row 0 maps to 16 on setToneA, and the" +
			" target is 0 to 15"}
	d := []string{"Timer D: start of row 0: a source on setR10" + twenty,
		"Timer D: start of row 1: a source on setR8" + twenty}
	b0 := "Timer B: start of row 0: a source on setVoiceB" + twenty
	b7 := "Timer B: start of row 7: value 0 of row 0 maps to 40 on setR8, and the target" +
		" is 0 to 31"
	var said []string
	said = append(said, prefixed("row 1: ", a...)...)
	said = append(said, "row 2: Timer A: a source on setToneA whose row 0 is 300, and the"+
		" target is 0 to 255", "row 2: Timer A: a source on setToneA whose row 0 is 16, and"+
		" the target is 0 to 15")
	said = append(said, prefixed("row 3: ", a...)...)
	said = append(said, prefixed("row 3: ", d...)...)
	said = append(said, "row 4: "+b0, "row 4: "+b7)
	said = append(said, prefixed("row 5: ", a...)...)
	said = append(said, prefixed("row 5: ", d...)...)
	said = append(said, "row 6: Timer A: start of row 2: value 0 of row 0 maps to 300 on"+
		" setToneA, and the target is 0 to 255", "row 6: Timer A: start of row 2: a source"+
		" on setToneA whose row 0 is 16, and a key is 0 to 15")
	said = append(said, "row 7: Timer B: a source on setR8 whose row 0 is 40, and the"+
		" target is 0 to 31")
	said = append(said, prefixed("row 7: ", d...)...)
	said = append(said, prefixed("row 8: ", a...)...)
	said = append(said, "row 8: "+b7, "row 9: "+b0, "row 9: "+b7)
	said = append(said, prefixed("row 10: ", d...)...)
	said = append(said, "row 11: "+b7)
	lines(t, "changes on three timers", check.Tune(remapped()), said)
}

// ------------------------------- the lists of a tune, SPEC.md 1.9, 1.11

// listed returns a tune with these lists and rows at 50 Hz, which repeats to
// row 0.
func listed(sources []ymxs.Source, transformations []ymxs.Transformation,
	rows ...ymxs.Row) ymxs.Tune {
	return ymxs.Tune{Rate: 50, Sources: sources, Transformations: transformations,
		Table: ymxs.Repeating(rows, 0)}
}

// onTimer returns a row with this operation on the timer.
func onTimer(timer ymxs.Timer, operation ymxs.Operation) ymxs.Row {
	return ymxs.Row{Operations: map[ymxs.Timer]ymxs.Operation{timer: operation}}
}

// numbered returns a start of the source with this number, with the mapping
// and the cut, at 4 and 100 and with both resets. A nil target is the target
// that the timer keeps.
func numbered(number int, target ymxs.Target, mapping map[ymxs.Register]int,
	cut ymxs.Cut) ymxs.Start {
	by, count := ymxs.By4, 100
	return ymxs.Start{Source: number, Target: target, Change: ymxs.Change{Prescaler: &by,
		Count: &count, Mapping: mapping, Cut: &cut, TimerReset: true, PlaceReset: true}}
}

// The sources of the tests for SPEC.md 6, as in the Java CheckTest.
var (
	square = ymxs.RepeatingSource("square", []int{15, 0}, 0)
	other  = ymxs.RepeatingSource("other", []int{12, 0}, 0)
	longer = ymxs.RepeatingSource("longer", []int{15, 8, 0}, 0)
)

// A source that no row starts and a transformation that no row uses are part
// of the tune, and are not reported. Two sources with one name are two
// sources (SPEC.md 1.9).
func TestASourceNoRowStartsAndATransformationNoPartSelectsAreInTheTune(t *testing.T) {
	twin := ymxs.RepeatingSource("square", []int{12, 0}, 0)
	built := listed([]ymxs.Source{square, other, twin}, []ymxs.Transformation{volume(15)},
		onTimer(ymxs.TimerA, numbered(1, ymxs.Setting(ymxs.R8), nil,
			ymxs.Cut{First: 0, Last: 1})))
	lines(t, "a tune of three sources", check.Tune(built), nil)
	if one, ok := ymxs.SourceAt(built, 1); !ok || !ymxs.SourceEqual(one, square) {
		t.Errorf("source 1 is %v", one)
	}
	if three, ok := ymxs.SourceAt(built, 3); !ok || !ymxs.SourceEqual(three, twin) {
		t.Errorf("source 3 is %v", three)
	}
	if _, ok := ymxs.SourceAt(built, 0); ok {
		t.Errorf("source 0 is a source of the list, and it is copy from frame")
	}
}

// A start with the number of a source that the tune does not have is an
// error. What depends on that source, such as its cut, is then not checked
// (SPEC.md 1.11, 1.12). A change of the cut is not checked against such a
// start.
func TestAStartOfASourceOutsideTheTuneIsAnError(t *testing.T) {
	r8 := ymxs.Setting(ymxs.R8)
	lines(t, "sources 2 and -1", check.Tune(listed([]ymxs.Source{square}, nil,
		onTimer(ymxs.TimerA, numbered(2, r8, nil, ymxs.Cut{First: 0, Last: 5})),
		onTimer(ymxs.TimerB, numbered(-1, r8, nil, ymxs.Cut{First: 0, Last: 0})),
		onTimer(ymxs.TimerA, ymxs.Recut(ymxs.Cut{First: 0, Last: 4})))), []string{
		"row 0: Timer A: a start of source 2, and the tune has 1",
		"row 1: Timer B: a start of source -1, and the tune has 1"})
	lines(t, "sources 0 and 1", check.Tune(listed([]ymxs.Source{square}, nil,
		onTimer(ymxs.TimerA, numbered(0, r8, nil, ymxs.Cut{First: 0, Last: 0})),
		onTimer(ymxs.TimerB, numbered(1, r8, nil, ymxs.Cut{First: 0, Last: 1})))), nil)
}

// A start without a target is an error where the timer does not keep one
// either. The line comes after that of the source, and before those of the
// prescaler and the count. After an earlier start on the timer such a start
// uses the target of that one (SPEC.md 1.7, 1.11).
func TestAStartOfNoTargetWhereTheTimerKeepsNoneIsAnError(t *testing.T) {
	none := "a start of no target, and this timer keeps none"
	lines(t, "the cut rests on a target", check.Tune(listed([]ymxs.Source{square}, nil,
		onTimer(ymxs.TimerA, numbered(1, nil, nil, ymxs.Cut{First: 0, Last: 5})))),
		[]string{"row 0: Timer A: " + none})
	lines(t, "a start of no field", check.Tune(listed([]ymxs.Source{square}, nil,
		onTimer(ymxs.TimerA, ymxs.Start{Source: 3, Change: ymxs.Change{TimerReset: true,
			PlaceReset: true}}))), []string{
		"row 0: Timer A: a start of source 3, and the tune has 1",
		"row 0: Timer A: " + none,
		"row 0: Timer A: a start of no prescaler, and this timer keeps none",
		"row 0: Timer A: a start of no count, and this timer keeps none"})
	kept := listed([]ymxs.Source{square, longer}, nil,
		onTimer(ymxs.TimerA, numbered(1, ymxs.Setting(ymxs.R8), nil,
			ymxs.Cut{First: 0, Last: 1})), onTimer(ymxs.TimerA, ymxs.Stop{}),
		onTimer(ymxs.TimerA, numbered(2, nil, nil, ymxs.Cut{First: 0, Last: 2})))
	lines(t, "the timer keeps setR8 through the stop", check.Tune(kept), nil)
	if target := ymxs.KeptAfter(ymxs.Rows(kept))[2][ymxs.TimerA].Target; target !=
		ymxs.Setting(ymxs.R8) {
		t.Errorf("the timer keeps %v after row 2", target)
	}
}

// The rows of a source have one, two or three values, all the same number,
// and the target of a start needs that number. Each error is a line for the
// source of the start. It comes after the errors of its table and before
// those of a value below 0, and the mapped values are then not checked. Copy
// from frame always has the number that its target needs. A change of the
// mapping is only checked against starts whose source and target agree
// (SPEC.md 1.11, 1.12). The lines are those of the Java CheckTest.
func TestASourceOfAnotherWidthThanItsTargetIsAnError(t *testing.T) {
	pair := ymxs.Source{Name: "pair", Table: ymxs.Repeating([][]int{{1, -2}, {300, 4}}, 0)}
	four := ymxs.Source{Name: "wide", Table: ymxs.Repeating([][]int{{1, 2, 3, 4}}, 0)}
	mixed := ymxs.Source{Name: "mixed", Table: ymxs.Repeating([][]int{{1, 2}, {1, 2, 3},
		{1}}, 0)}
	hollow := ymxs.Source{Name: "hollow", Table: ymxs.Repeating([][]int{{}}, 0)}
	built := listed([]ymxs.Source{pair, four, mixed, hollow}, nil,
		onTimer(ymxs.TimerA, numbered(1, ymxs.Setting(ymxs.R8), nil,
			ymxs.Cut{First: 0, Last: 1})),
		onTimer(ymxs.TimerB, numbered(2, voiceA, nil, ymxs.Cut{First: 0, Last: 0})),
		onTimer(ymxs.TimerC, numbered(3, ymxs.SetTone{Voice: ymxs.VoiceB}, nil,
			ymxs.Cut{First: 0, Last: 2})),
		onTimer(ymxs.TimerD, numbered(4, ymxs.Setting(ymxs.R9), nil,
			ymxs.Cut{First: 0, Last: 0})),
		onTimer(ymxs.TimerA, ymxs.Remap(map[ymxs.Register]int{ymxs.R8: 0})))
	lines(t, "300 on setR8 rests on the width", check.Tune(built), []string{
		"row 0: Timer A: a source of 2 values a row on setR8, which reads 1",
		"row 0: Timer A: row 0 is -2, and a register is 0 upward",
		"row 1: Timer B: row 0 has 4 values, and a row of a source has 1 to 3",
		"row 1: Timer B: a source of 4 values a row on setVoiceA, which reads 3",
		"row 2: Timer C: the source has rows of 2 and of 3 values, and a source has one" +
			" width",
		"row 3: Timer D: row 0 has 0 values, and a row of a source has 1 to 3",
		"row 3: Timer D: a source of 0 values a row on setR9, which reads 1"})
	lines(t, "a source of 4 values a row", check.Source(four), []string{
		"row 0 has 4 values, and a row of a source has 1 to 3"})
	lines(t, "copy from frame on a target of three registers", check.Tune(listed(nil, nil,
		ymxs.Row{Registers: map[ymxs.Register]int{ymxs.R0: 1, ymxs.R1: 1, ymxs.R8: 1}},
		onTimer(ymxs.TimerA, numbered(0, voiceA, nil, ymxs.Cut{First: 0, Last: 0})))), nil)
}

// A part that is not a transformation of the tune is an error of a start or a
// change, with a line for each part, in the order of the registers. For a
// start it comes after the errors of the source, and for a change before
// those of the values. The values of such a part are not checked. A part of a
// register that the target does not write is kept, and not checked (SPEC.md
// 1.11, 1.12). The lines are those of the Java CheckTest.
func TestAPartOutsideTheTransformationsOfTheTuneIsAnError(t *testing.T) {
	keys := ymxs.RepeatingSource("keys", []int{99, 0}, 0)
	volumes := []ymxs.Transformation{volume(15)}
	lines(t, "parts -1, 2 and 3", check.Tune(listed([]ymxs.Source{keys}, volumes,
		onTimer(ymxs.TimerA, numbered(1, ymxs.Setting(ymxs.R8),
			map[ymxs.Register]int{ymxs.R8: 2, ymxs.R0: -1}, ymxs.Cut{First: 0, Last: 2})),
		onTimer(ymxs.TimerA, ymxs.Remap(map[ymxs.Register]int{ymxs.R10: 3})),
		onTimer(ymxs.TimerA, ymxs.Remap(map[ymxs.Register]int{ymxs.R8: 1})))), []string{
		"row 0: Timer A: the source has 2 rows and the cut ends at row 2",
		"row 0: Timer A: a mapping through transformation -1, and the tune has 1",
		"row 0: Timer A: a mapping through transformation 2, and the tune has 1",
		"row 1: Timer A: a mapping through transformation 3, and the tune has 1",
		"row 2: Timer A: start of row 0: a source on setR8 whose row 0 is 99, and a key is" +
			" 0 to 15"})
	elsewhere := listed([]ymxs.Source{square}, volumes,
		onTimer(ymxs.TimerA, numbered(1, ymxs.Setting(ymxs.R8), nil,
			ymxs.Cut{First: 0, Last: 1})),
		onTimer(ymxs.TimerA, ymxs.Remap(map[ymxs.Register]int{ymxs.R10: 1})))
	lines(t, "setR8 leaves R10 alone", check.Tune(elsewhere), nil)
	if kept := ymxs.KeptAfter(ymxs.Rows(elsewhere))[1][ymxs.TimerA]; kept.Part(ymxs.R10) != 1 {
		t.Errorf("the timer keeps part %d for R10", kept.Part(ymxs.R10))
	}
}

// Two fades of the volume of voice A have no errors and no warnings: the one
// of SPEC.md 3.6.6, which goes from V15 to V0 with a change in each frame,
// and a start of setVoiceA with a transformation for only the volume. The
// tunes are those of the Java class Fade.
func TestAFadeKeepsEveryConditionAndEveryRule(t *testing.T) {
	note := ymxs.Source{Name: "note", Table: ymxs.Repeating([][]int{{28, 1, 15}}, 0)}
	chord := ymxs.Source{Name: "chord", Table: ymxs.Repeating([][]int{{28, 1, 15},
		{214, 0, 12}}, 0)}
	rate := ymxs.Retune(ymxs.By200, 192, true, true)
	rows := []ymxs.Row{{Registers: map[ymxs.Register]int{ymxs.R7: 62},
		Operations: map[ymxs.Timer]ymxs.Operation{
			ymxs.TimerA: start(voiceA, note, rate, false, nil)}}}
	for n := 15; n >= 0; n-- {
		rows = append(rows, on(ymxs.Remap(through(ymxs.R8, volume(n)))))
	}
	for len(rows) < 22 {
		rows = append(rows, ymxs.Row{})
	}
	rows = append(rows, ymxs.Row{Registers: map[ymxs.Register]int{ymxs.R8: 0},
		Operations: map[ymxs.Timer]ymxs.Operation{ymxs.TimerA: ymxs.Stop{}}})
	fade := tune(rows, 50)
	fade.Table = ymxs.Once(fade.Table.Rows)
	quieter := tune([]ymxs.Row{{Registers: map[ymxs.Register]int{ymxs.R7: 62},
		Operations: map[ymxs.Timer]ymxs.Operation{ymxs.TimerA: start(voiceA, chord, rate,
			false, through(ymxs.R8, volume(5)))}}, {}}, 50)
	for _, one := range []ymxs.Tune{fade, quieter} {
		lines(t, "the structure", check.Tune(one), nil)
		lines(t, "the rules", check.Writing(one), nil)
	}
}

// ------------------------------- the values a timer keeps, SPEC.md 1.7

// bare returns a start of the source on setR8 on Timer A with the fields of
// the change.
func bare(one ymxs.Source, change ymxs.Change) ymxs.Row {
	return on(ymxs.Start{Source: source(one), Target: ymxs.Setting(ymxs.R8),
		Change: change})
}

// A start without a prescaler or a count uses those that its timer keeps. It
// is an error where the timer does not keep one. The line of the prescaler
// comes first, then that of the count. The values of a timer are read in row
// order from row 0, so a change after the start is too late (SPEC.md 1.11,
// 1.12, per timer). The lines are those of the Java CheckTest.
func TestAStartOfNoPrescalerOrNoCountWhereTheTimerKeepsNoneIsAnError(t *testing.T) {
	prescaler := "row 0: Timer A: a start of no prescaler, and this timer keeps none"
	count := "row 0: Timer A: a start of no count, and this timer keeps none"
	resets := ymxs.Change{TimerReset: true, PlaceReset: true}
	by4, above := ymxs.By4, 400
	of := func(rows ...ymxs.Row) []string {
		return check.Tune(tune(rows, 50))
	}
	lines(t, "a start of neither", of(bare(square, resets)), []string{prescaler, count})
	lines(t, "a start of a count", of(bare(square, ymxs.Change{Count: &above,
		TimerReset: true, PlaceReset: true})), []string{prescaler, "row 0: Timer A: a count" +
		" of 400: a timer's data register is a byte, 0 to 255, and 0 counts 256"})
	lines(t, "a start of a prescaler", of(bare(square, ymxs.Change{Prescaler: &by4,
		TimerReset: true, PlaceReset: true})), []string{count})
	lines(t, "a change before the start", of(on(ymxs.Bend(ymxs.By4, 100)),
		bare(square, resets)), nil)
	lines(t, "a change after the start", of(bare(square, resets),
		on(ymxs.Bend(ymxs.By4, 100))), []string{prescaler, count})
	lines(t, "a stop leaves the values the timer keeps", of(
		on(struck(ymxs.Setting(ymxs.R8), square, ymxs.By4, 100)), on(ymxs.Stop{}),
		bare(other, resets)), nil)
}

// A change sets a field or a reset. Without either it is an error, and with
// only a reset it restarts the source (SPEC.md 1.11).
func TestAChangeOfNoFieldAndNoResetIsAnError(t *testing.T) {
	starts := on(struck(ymxs.Setting(ymxs.R8), square, ymxs.By4, 100))
	of := func(change ymxs.Change) []string {
		return check.Tune(tune([]ymxs.Row{starts, on(change)}, 50))
	}
	lines(t, "no field and no reset", of(ymxs.Change{}), []string{"row 1: Timer A: a change" +
		" of no field and no reset: a change sets one at least"})
	lines(t, "the place's reset", of(ymxs.Change{PlaceReset: true}), nil)
	lines(t, "the timer's reset", of(ymxs.Change{TimerReset: true}), nil)
}

// The rate of a change comes from the prescaler and the count that the timer
// has after it. A change of only the count, to 1 with a prescaler of 4, makes
// 614,400 ticks a second, which is an error. A later change of only the
// mapping does not repeat that error. A count outside 0 to 255 is an error of
// the count only (SPEC.md 1.11, 1.12, per timer).
func TestTheRateOfAChangeIsTheRateItsTimerKeeps(t *testing.T) {
	starts := on(struck(ymxs.Setting(ymxs.R8), square, ymxs.By4, 100))
	rate := "row 1: Timer A: a rate of 614400 ticks a second: a 68000 at 8 MHz enters an" +
		" interrupt and leaves it in 64 cycles, so 125000 a second is every cycle it has"
	by4, one := ymxs.By4, 1
	count := on(ymxs.Change{Count: &one})
	of := func(rows ...ymxs.Row) []string {
		return check.Tune(tune(rows, 50))
	}
	lines(t, "a change of the count alone, then a change of the mapping alone",
		of(starts, count, on(ymxs.Remap(map[ymxs.Register]int{ymxs.R8: ymxs.Identity}))),
		[]string{rate})
	lines(t, "a count of 300", of(starts, on(ymxs.Bend(ymxs.By4, 300))), []string{
		"row 1: Timer A: a count of 300: a timer's data register is a byte, 0 to 255, and" +
			" 0 counts 256"})
	lines(t, "the rate of a start", of(count, bare(square, ymxs.Change{Prescaler: &by4,
		TimerReset: true, PlaceReset: true})), []string{rate})
}

// A start without a mapping uses the one that its timer keeps. Here a change
// on an idle timer sets V15, and then a source starts whose first value is
// 16. The key is an error at the start, and at the change with the row of the
// start (SPEC.md 1.11).
func TestTheMappingOfAStartWithoutOneIsTheMappingItsTimerKeeps(t *testing.T) {
	keys := ymxs.RepeatingSource("keys", []int{16}, 0)
	key := "a source on setR8 whose row 0 is 16, and a key is 0 to 15"
	changes := on(ymxs.Remap(through(ymxs.R8, volume(15))))
	starts := bare(keys, ymxs.Retune(ymxs.By4, 100, true, true))
	lines(t, "a start after a change of the mapping", check.Tune(tune([]ymxs.Row{changes,
		starts}, 50)), []string{"row 0: Timer A: start of row 1: " + key,
		"row 1: Timer A: " + key})
	lines(t, "a start after a change of the mapping to the identity", check.Tune(tune(
		[]ymxs.Row{changes, on(ymxs.Remap(map[ymxs.Register]int{ymxs.R8: ymxs.Identity})),
			starts}, 50)), []string{"row 0: Timer A: start of row 2: " + key})
}

// The estimate of how long a source plays uses the prescaler and the count
// that the timer keeps. The drum of four rows at 200 x 200 plays for four
// frames at 50 Hz, also where the start sets neither (SPEC.md 6.4).
func TestTheReckoningReadsTheRateTheTimerKeeps(t *testing.T) {
	drum := ymxs.OnceSource("drum", []int{8, 12, 15, 13})
	lines(t, "a drum after a bend", check.Writing(tune([]ymxs.Row{
		on(ymxs.Bend(ymxs.By200, 200)), bare(drum, ymxs.Change{TimerReset: true,
			PlaceReset: true}), sets(ymxs.R8), sets(ymxs.R8), {}, {}, sets(ymxs.R8)}, 50)),
		[]string{"rows 2 to 3: Timer A runs on R8 from row 1, and 2 of them set it" + reckoned})
}

// follows returns a start of the source on Timer A with the fields of the
// change, and with the target that the timer keeps.
func follows(one ymxs.Source, change ymxs.Change) ymxs.Row {
	return on(ymxs.Start{Source: source(one), Change: change})
}

// After the wrap a row that leaves a field out has the value that a later row
// of the loop has set. The rows of the loop are therefore checked again, with
// the values kept across the wrap. An error there has the row of the tune and
// "after the wrap" (SPEC.md 1.11, 1.12). The tunes and the lines are those of
// the Java CheckTest.
func TestTheRowsOfTheLoopAreCheckedWithTheValuesKeptAcrossTheWrap(t *testing.T) {
	low := ymxs.RepeatingSource("low", []int{3, 0}, 0)
	pair := ymxs.Source{Name: "pair", Table: ymxs.Repeating([][]int{{1, 2}, {3, 4}}, 0)}
	four := ymxs.Transformation{Name: "four", Entries: []int{0, 5, 10, 15}}
	unmapped := map[ymxs.Register]int{ymxs.R9: ymxs.Identity}
	resets := ymxs.Change{TimerReset: true, PlaceReset: true}
	by200, one := ymxs.By200, 1
	started := bare(square, ymxs.Retune(ymxs.By200, 100, true, true))
	rate := []ymxs.Row{bare(square, ymxs.Retune(ymxs.By200, 1, true, true)),
		on(ymxs.Change{Count: &one}), on(ymxs.Bend(ymxs.By4, 100))}
	// the last row sets the prescaler back, so row 1 has 200 in the loop too
	back := append(rate[:3:3], on(ymxs.Change{Prescaler: &by200}))
	width := []ymxs.Row{started, follows(square, resets),
		on(ymxs.Start{Source: source(pair), Target: ymxs.SetTone{Voice: ymxs.VoiceA},
			Change: resets})}
	key := []ymxs.Row{started, follows(square, resets), follows(low, ymxs.Change{
		Mapping: through(ymxs.R8, four), TimerReset: true, PlaceReset: true})}
	change := []ymxs.Row{started, follows(square, resets),
		on(ymxs.Remap(through(ymxs.R9, four))),
		on(ymxs.Start{Source: source(low), Target: ymxs.Setting(ymxs.R9), Change: resets}),
		on(ymxs.Remap(unmapped))}
	fast := "row 1, after the wrap: Timer A: a rate of 614400 ticks a second: a 68000 at 8" +
		" MHz enters an interrupt and leaves it in 64 cycles, so 125000 a second is every" +
		" cycle it has"
	for _, each := range []struct {
		named string
		rows  []ymxs.Row
		want  []string
	}{
		{"the rate of a change", rate, []string{fast}},
		{"the target of a start", width, []string{"row 1, after the wrap: Timer A: a source" +
			" of 1 values a row on setToneA, which reads 2"}},
		{"the mapping of a start", key, []string{"row 1, after the wrap: Timer A: a source" +
			" on setR8 whose row 0 is 15, and a key is 0 to 3"}},
		{"the start that a change is checked against", change, []string{"row 2, after the" +
			" wrap: Timer A: start of row 1: a source on setR9 whose row 0 is 15, and a key" +
			" is 0 to 3"}},
		{"a loop that sets the prescaler back", back, nil},
	} {
		lines(t, each.named, check.Tune(repeating(each.rows, 50, 1)), each.want)
		once := repeating(each.rows, 50, 1)
		once.Table = ymxs.Once(once.Table.Rows)
		lines(t, each.named+", played once", check.Tune(once), nil)
	}

	// a claim in the loop, which has a line about the owner after the others
	claims := repeating(rate, 50, 1)
	claims.Table.Rows[2].Claims[ymxs.TimerD] = true
	owner := "the tune has Timer D after the last row, and the host before the repeat row"
	lines(t, "a claim in the loop", check.Tune(claims), []string{fast, owner})
	// with an error in the first pass the loop is not checked
	claims.Table.Rows[2].Registers[ymxs.R8] = 40
	lines(t, "an error in the first pass", check.Tune(claims), []string{
		"row 2: R8 is 0 to 31, and this row sets it to 40", owner})
}

// begins returns a row that starts the source on Timer A with every field and
// both resets.
func begins(register ymxs.Register, one ymxs.Source, by ymxs.Prescaler, count int,
	deferred bool) ymxs.Row {
	return on(start(ymxs.Setting(register), one, ymxs.Retune(by, count, true, true),
		deferred, nil))
}

// counts returns a row that changes the count on Timer A alone.
func counts(count int) ymxs.Row {
	return on(ymxs.Change{Count: &count})
}

// After a deferred start the effect before it has the earlier values up to the
// switch, and the switch sets those of the start. The row of the switch is an
// estimate, so the rate of a change is the highest one that these values have
// (SPEC.md 1.11). The tunes and the lines are those of the Java CheckTest.
func TestTheRateOfAChangeAfterADeferredStartIsTheHighestOne(t *testing.T) {
	const fast = "Timer A: a rate of 614400 ticks a second: a 68000 at 8 MHz enters an" +
		" interrupt and leaves it in 64 cycles, so 125000 a second is every cycle it has"
	long := ymxs.RepeatingSource("long", slices.Repeat([]int{1}, 1000), 0)
	stop, by4 := on(ymxs.Stop{}), ymxs.By4
	first := begins(ymxs.R8, long, ymxs.By4, 100, false)
	second := begins(ymxs.R8, wave, ymxs.By200, 100, true)
	again := begins(ymxs.R8, wave, ymxs.By200, 100, false)
	for _, one := range []struct {
		named string
		rows  []ymxs.Row
		want  []string
	}{
		{"the prescaler of the running effect", []ymxs.Row{first, second, counts(1), stop},
			[]string{"row 2: " + fast}},
		{"the prescaler that the timer keeps", []ymxs.Row{
			begins(ymxs.R8, long, ymxs.By200, 100, false),
			begins(ymxs.R8, wave, ymxs.By4, 100, true), counts(1), stop},
			[]string{"row 2: " + fast}},
		{"the count that the switch sets", []ymxs.Row{
			begins(ymxs.R8, long, ymxs.By200, 100, false),
			begins(ymxs.R8, wave, ymxs.By200, 1, true), counts(100), {},
			on(ymxs.Change{Prescaler: &by4}), stop}, []string{"row 4: " + fast}},
		{"a start that is not deferred", []ymxs.Row{first, second, again, counts(1), stop},
			nil},
		{"a stop, and a deferred start on an idle timer",
			[]ymxs.Row{first, second, stop, second, counts(1), stop}, nil},
		{"a restore", []ymxs.Row{claiming(first, []ymxs.Timer{ymxs.TimerA}, nil),
			claiming(second, nil, []ymxs.Timer{ymxs.TimerA}),
			claiming(second, []ymxs.Timer{ymxs.TimerA}, nil), counts(1), stop}, nil},
	} {
		lines(t, one.named, check.Tune(playedOnce(one.rows...)), one.want)
	}
	// the deferred start of the last row can wait in the loop too
	lines(t, "the loop", check.Tune(repeating([]ymxs.Row{again, counts(1),
		on(ymxs.Bend(ymxs.By4, 100)), second}, 50, 1)),
		[]string{"row 1, after the wrap: " + fast})
}

// Rule 4 is about the start row of an effect, which is the first row after the
// switch for a deferred start (SPEC.md 6.2(e)).
func TestADeferredCopyFromFrameIsCheckedAtTheSwitch(t *testing.T) {
	long := ymxs.RepeatingSource("wave", slices.Repeat([]int{15, 0}, 8), 0)
	rows := make([]ymxs.Row, 12)
	rows[0] = begins(ymxs.R9, long, ymxs.By200, 100, false)
	rows[1] = on(ymxs.Starting(ymxs.Frame, ymxs.Setting(ymxs.R8), ymxs.By200, 100, true, true,
		true, nil, ymxs.Cut{}))
	lines(t, "no row sets R8", check.Writing(playedOnce(rows...)), []string{
		"row 8: Timer A starts copy from frame on setR8 before a row sets R8: its frame" +
			" value is 0" + reckoned})
	rows[3] = setting(ymxs.R8, 12)
	lines(t, "a row before the switch sets R8", check.Writing(playedOnce(rows...)), nil)
}

// The estimate for a deferred start uses the rate kept after the row of the
// start, and not after the switch (SPEC.md 6.4).
func TestTheReckoningOfADeferredStartReadsTheRateOfItsRow(t *testing.T) {
	rows := make([]ymxs.Row, 12)
	rows[0] = begins(ymxs.R9, wave, ymxs.By200, 250, false)
	rows[1] = begins(ymxs.R8, ymxs.OnceSource("once", slices.Repeat([]int{15}, 20)),
		ymxs.By200, 250, true)
	rows[2] = counts(20)
	rows[9] = setting(ymxs.R8, 12)
	lines(t, "a change after the start", check.Writing(playedOnce(rows...)), []string{
		"row 9: Timer A runs on R8, and this row sets it" + reckoned})
}

// An effect that goes on across the wrap can break rule 1(a), 1(f) or 2 on a
// row of the loop that the first pass reaches without it. The warning has the
// row of the tune and "after the wrap" (SPEC.md 6.3 step 7). The tunes and the
// lines are those of the Java CheckTest.
func TestTheLoopIsReadOnceMoreForTheEffectsThatGoOnInIt(t *testing.T) {
	late := begins(ymxs.R8, wave, ymxs.By200, 100, false)
	// the change on the repeat row satisfies rule 1(d)
	change := counts(99)
	pair := ymxs.Source{Name: "pair", Table: ymxs.Repeating([][]int{{1, 2}, {3, 4}}, 0)}
	tone := on(start(ymxs.SetTone{Voice: ymxs.VoiceA}, pair,
		ymxs.Retune(ymxs.By200, 100, true, true), false, nil))
	syncA := ymxs.Row{Syncs: [3]bool{true, false, false}}
	rate, begin := change.Operations[ymxs.TimerA], late.Operations[ymxs.TimerA]
	two := func(a ymxs.Operation, timer ymxs.Timer, other ymxs.Operation) ymxs.Row {
		return ymxs.Row{Operations: map[ymxs.Timer]ymxs.Operation{ymxs.TimerA: a,
			timer: other}}
	}
	for _, one := range []struct {
		named string
		rows  []ymxs.Row
		want  string
	}{
		{"rule 1(a)", []ymxs.Row{{}, change, sets(ymxs.R8), late},
			"row 2, after the wrap: Timer A runs on R8, and this row sets it"},
		{"two rows of one effect", []ymxs.Row{{}, change, sets(ymxs.R8), sets(ymxs.R8), late},
			"rows 2 to 3, after the wrap: Timer A runs on R8 from row 4, and 2 of them set it"},
		{"rule 1(f)", []ymxs.Row{{}, change, syncA, tone},
			"row 2, after the wrap: Timer A runs on R0, and this row syncs voice A: the frame" +
				" leaves the sync to the effect"},
		{"rule 2", []ymxs.Row{{}, two(rate, ymxs.TimerB, begin),
			onTimer(ymxs.TimerB, ymxs.Stop{}), late},
			"row 1, after the wrap: Timer B starts on R8, where Timer A runs: rule 2 leaves" +
				" the order of two timers writing one register to the writer"},
		// these have no warning, or no other one than in the first pass
		{"the repeat row ends the effect on the other timer", []ymxs.Row{{},
			two(begin, ymxs.TimerC, ymxs.Stop{}), two(ymxs.Stop{}, ymxs.TimerC, begin)}, ""},
		{"a row that breaks the rule in both passes",
			[]ymxs.Row{{}, late, sets(ymxs.R8), on(ymxs.Stop{})},
			"row 2: Timer A runs on R8, and this row sets it"},
		{"an effect with a warning of rule 1(d)", []ymxs.Row{{}, sets(ymxs.R8), late},
			"the tune repeats to row 1, and Timer A runs on R8 when its last row has played:" +
				" the wrap resumes with the timer running from the pass before"},
	} {
		var want []string
		if one.want != "" {
			want = []string{one.want}
		}
		lines(t, one.named, check.Writing(repeating(one.rows, 50, 1)), want)
	}
}

// ----------------------------------------------------- cuts, SPEC.md 3.7

// cut returns a start of the source on setR8 on Timer A with this cut,
// prescaler and count, and both resets.
func cut(one ymxs.Source, under ymxs.Cut, by ymxs.Prescaler, count int) ymxs.Row {
	return on(ymxs.Starting(source(one), ymxs.Setting(ymxs.R8), by, count, true, true,
		false, nil, under))
}

// recuts returns a row that changes the cut on Timer A to the rows first to
// last.
func recuts(first, last int) ymxs.Row {
	return on(ymxs.Recut(ymxs.Cut{First: first, Last: last}))
}

// The first and last row of a cut are rows of the source, and the last is not
// before the first. Each error is a line, after those of the source and its
// mapping. A source without rows has only the error of its table (SPEC.md
// 1.11, 1.12). The lines are those of the Java CheckTest.
func TestACutOutsideItsSourceIsAnErrorOfAStart(t *testing.T) {
	loud := ymxs.RepeatingSource("loud", []int{40, 0}, 0)
	none := ymxs.OnceSource("none", nil)
	of := func(rows ...ymxs.Row) []string {
		return check.Tune(tune(rows, 50))
	}
	lines(t, "a cut of the rows of the source",
		of(cut(longer, ymxs.Cut{First: 1, Last: 2}, ymxs.By4, 100)), nil)
	lines(t, "a cut past the source", of(cut(square, ymxs.Cut{First: 2, Last: 5},
		ymxs.By4, 100)), []string{
		"row 0: Timer A: the source has 2 rows and the cut begins at row 2",
		"row 0: Timer A: the source has 2 rows and the cut ends at row 5"})
	lines(t, "a cut before the source", of(cut(square, ymxs.Cut{First: -1, Last: 1},
		ymxs.By4, 100)), []string{
		"row 0: Timer A: the source has 2 rows and the cut begins at row -1"})
	lines(t, "a cut that ends before it begins", of(cut(square, ymxs.Cut{First: 1,
		Last: 0}, ymxs.By4, 100)), []string{
		"row 0: Timer A: a cut of rows 1 to 0: a cut ends at or after the row it begins at"})
	lines(t, "a source above its register", of(cut(loud, ymxs.Cut{First: 0, Last: 2},
		ymxs.By4, 100)), []string{
		"row 0: Timer A: a source on setR8 whose row 0 is 40, and the target is 0 to 31",
		"row 0: Timer A: the source has 2 rows and the cut ends at row 2"})
	if whole := ymxs.Whole(none); whole != (ymxs.Cut{First: 0, Last: -1}) {
		t.Errorf("the whole table of no rows is %v", whole)
	}
	lines(t, "a source of no rows", of(cut(none, ymxs.Whole(none), ymxs.By4, 100)),
		[]string{"row 0: Timer A: the source has no rows: a clock reads one"})
}

// A change of the cut must fit the source of every start on its timer, at any
// row. Each source is checked once, in the order of the first starts, and the
// line has the row of that start. A last row before the first is one line,
// before the others (SPEC.md 1.11, 1.12).
func TestARecutIsReadAgainstTheSourceOfEachStartOnItsTimer(t *testing.T) {
	squared := cut(square, ymxs.Cut{First: 0, Last: 1}, ymxs.By4, 100)
	longest := cut(longer, ymxs.Cut{First: 0, Last: 2}, ymxs.By4, 100)
	drum := cut(ymxs.OnceSource("drum", []int{8, 12, 15, 13}),
		ymxs.Cut{First: 0, Last: 3}, ymxs.By4, 100)
	lines(t, "a recut past one source", check.Tune(tune([]ymxs.Row{squared, longest,
		recuts(1, 2), drum, squared}, 50)), []string{
		"row 2: Timer A: start of row 0: the source has 2 rows and the cut ends at row 2"})
	lines(t, "a recut that ends before it begins", check.Tune(tune([]ymxs.Row{squared,
		recuts(3, 2), longest}, 50)), []string{
		"row 1: Timer A: a cut of rows 3 to 2: a cut ends at or after the row it begins at",
		"row 1: Timer A: start of row 0: the source has 2 rows and the cut begins at row 3",
		"row 1: Timer A: start of row 0: the source has 2 rows and the cut ends at row 2",
		"row 1: Timer A: start of row 2: the source has 3 rows and the cut begins at row 3"})
	lines(t, "a recut on a timer of no start", check.Tune(tune([]ymxs.Row{recuts(4, 5)},
		50)), nil)
	lines(t, "a recut from below row 0 on a timer of no start", check.Tune(tune(
		[]ymxs.Row{recuts(-5, -3), recuts(-1, -2)}, 50)), []string{
		"row 0: Timer A: a cut of rows -5 to -3: a cut begins at row 0 or after it",
		"row 1: Timer A: a cut of rows -1 to -2: a cut begins at row 0 or after it",
		"row 1: Timer A: a cut of rows -1 to -2: a cut ends at or after the row it begins at"})
}

// A change of the cut does not affect the run of the effect or a pending
// start, and at the repeat row the warning of rule 1(d) is still reported, as
// with a change of the mapping (SPEC.md 6.3).
func TestAChangeOfTheCutLeavesTheRunAsItWas(t *testing.T) {
	drum := ymxs.OnceSource("drum", []int{8, 12, 15, 13})
	starts := cut(square, ymxs.Cut{First: 0, Last: 1}, ymxs.By4, 100)
	writing := func(rows ...ymxs.Row) []string {
		return check.Writing(tune(rows, 50))
	}
	lines(t, "the run as it was", writing(starts, sets(ymxs.R8), recuts(0, 0),
		sets(ymxs.R8)), []string{
		"rows 1 to 3: Timer A runs on R8 from row 0, and 2 of them set it"})
	lines(t, "the pending start", writing(slow(ymxs.R8, square), deferring(ymxs.R9, drum),
		recuts(1, 1), sets(ymxs.R9), ymxs.Row{}), []string{
		"row 3: Timer A runs on R9, and this row sets it" + reckoned})
	lines(t, "the wrap", check.Writing(repeating([]ymxs.Row{starts, recuts(1, 1)}, 50, 1)),
		[]string{"the tune repeats to row 1, and Timer A runs on R8 when its last row has" +
			" played: the wrap resumes with the timer running from the pass before"})
}

// The estimate is at most 2^30 frames, so that it fits in its number for each
// rate and each source (SPEC.md 1.3, 6.4).
func TestTheReckoningFitsInItsNumberForEachRate(t *testing.T) {
	const most = 1<<31 - 1
	for _, one := range []struct{ rows, rate, frames int }{
		{1024, 50331600, 1073740801}, {1024, 50331648, 1 << 30}, {most, most, 1 << 30}} {
		if frames := ymxs.Frames(one.rows, ymxs.By200, 0, one.rate); frames != one.frames {
			t.Errorf("%d rows at a rate of %d play %d frames", one.rows, one.rate, frames)
		}
	}
	for _, rows := range []int{47, 48, 83886, 83887} {
		drum := ymxs.OnceSource("drum", slices.Repeat([]int{1}, rows))
		said := check.Writing(tune([]ymxs.Row{cut(drum, ymxs.Whole(drum), ymxs.By200, 0),
			sets(ymxs.R8)}, most))
		if len(said) != 1 {
			t.Errorf("%d rows: %q", rows, said)
		}
	}
}

// The estimate of how long a source plays uses the cut of its start. A later
// change of the cut does not change the estimate (SPEC.md 6.4).
func TestTheReckoningReadsTheRowsOfTheCutOfTheStart(t *testing.T) {
	drum := ymxs.OnceSource("drum", []int{8, 12, 15, 13})
	if frames := ymxs.Frames(ymxs.CutSize(ymxs.Cut{First: 0, Last: 1}), ymxs.By200, 200,
		50); frames != 2 {
		t.Errorf("a cut of two rows at 200 x 200 runs %d frames of 50 Hz", frames)
	}
	lines(t, "a cut of two rows", check.Writing(tune([]ymxs.Row{cut(drum,
		ymxs.Cut{First: 0, Last: 1}, ymxs.By200, 200), sets(ymxs.R8), sets(ymxs.R8)}, 50)),
		[]string{"row 1: Timer A runs on R8, and this row sets it" + reckoned})
	lines(t, "a recut", check.Writing(tune([]ymxs.Row{cut(drum, ymxs.Whole(drum),
		ymxs.By200, 200), sets(ymxs.R8), recuts(0, 1), sets(ymxs.R8)}, 50)),
		[]string{"rows 1 to 3: Timer A runs on R8 from row 0, and 2 of them set it" +
			reckoned})
}

// ------------------------------------------ copy from frame, SPEC.md 3.8

// copies returns a start of copy from frame on the target on Timer A with the
// mapping and the cut, at 4 and 100 and with both resets.
func copies(target ymxs.Target, mapping map[ymxs.Register]int, under ymxs.Cut) ymxs.Row {
	return on(ymxs.Starting(ymxs.Frame, target, ymxs.By4, 100, true, true, false, mapping,
		under))
}

// setting returns a row that only sets the register to the value.
func setting(register ymxs.Register, value int) ymxs.Row {
	return ymxs.Row{Registers: map[ymxs.Register]int{register: value}}
}

// Copy from frame is a source of one row that repeats to row 0. It is not in
// the list of the tune, and a file has it as source 0 (SPEC.md 1.9, 3.8.2,
// 7.4). The lines are those of the Java CheckTest.
func TestCopyFromFrameIsOutsideTheSourcesOfTheTune(t *testing.T) {
	built := tune([]ymxs.Row{setting(ymxs.R8, 12), copies(ymxs.Setting(ymxs.R8), nil,
		ymxs.Cut{}), on(struck(ymxs.Setting(ymxs.R8), square, ymxs.By4, 100))}, 50)
	if len(built.Sources) != 1 || !ymxs.SourceEqual(built.Sources[0], square) {
		t.Errorf("the sources are %v", built.Sources)
	}
	copied, _ := built.Table.Rows[1].Operations[ymxs.TimerA].(ymxs.Start)
	started, _ := built.Table.Rows[2].Operations[ymxs.TimerA].(ymxs.Start)
	if copied.Source != ymxs.Frame || started.Source != 1 {
		t.Errorf("copy from frame is source %d and the square %d", copied.Source,
			started.Source)
	}
	if ymxs.SizeOf(built, ymxs.Frame) != 1 || !ymxs.RepeatsOf(built, ymxs.Frame) ||
		ymxs.StartCut(built, ymxs.Start{Source: ymxs.Frame}) != (ymxs.Cut{}) {
		t.Errorf("copy from frame is a source of one row that repeats")
	}
	lines(t, "a tune that copies from frame", check.Tune(built), nil)
}

// With copy from frame the rows set the registers that the effect runs on.
// Rule 1 allows that, at every row and at the repeat (rule 1(e)).
func TestTheRowsSetTheRegistersCopyFromFrameRunsOn(t *testing.T) {
	frame := copies(ymxs.Setting(ymxs.R8), nil, ymxs.Cut{})
	twelve := setting(ymxs.R8, 12)
	lines(t, "copy from frame", check.Writing(tune([]ymxs.Row{twelve, frame, twelve,
		twelve}, 50)), nil)
	starts := on(struck(ymxs.Setting(ymxs.R8), square, ymxs.By4, 100))
	lines(t, "a source on R8", check.Writing(tune([]ymxs.Row{twelve, starts, twelve,
		twelve}, 50)), []string{
		"rows 2 to 3: Timer A runs on R8 from row 1, and 2 of them set it",
		"the tune repeats to row 0, and Timer A runs on R8 when its last row has played:" +
			" the wrap resumes with the timer running from the pass before"})
}

// Rule 4: before copy from frame starts, or in the same row, the rows must
// set each register of its target. The lines are in the order of the target
// (SPEC.md 6.3 step 2(a)).
func TestAStartOfCopyFromFrameBeforeARowSetsItsRegisterIsSaid(t *testing.T) {
	both := copies(voiceA, nil, ymxs.Cut{})
	both.Registers = map[ymxs.Register]int{ymxs.R0: 200}
	before := "row 0: Timer A starts copy from frame on setVoiceA before a row sets "
	lines(t, "the start row sets R0", check.Writing(tune([]ymxs.Row{both}, 50)),
		[]string{before + "R1: its frame value is 0", before + "R8: its frame value is 0"})
	lines(t, "a row before sets R1 and R8", check.Writing(tune([]ymxs.Row{
		{Registers: map[ymxs.Register]int{ymxs.R1: 1, ymxs.R8: 15}}, both}, 50)), nil)
	unplaced := on(ymxs.Starting(ymxs.Frame, ymxs.Setting(ymxs.R8), ymxs.By4, 100, true,
		false, false, nil, ymxs.Cut{}))
	lines(t, "a start without the place's reset", check.Writing(tune([]ymxs.Row{unplaced},
		50)), []string{"row 0: Timer A starts copy from frame on setR8 before a row sets R8:" +
		" its frame value is 0"})
}

// With a transformation the value that a row sets is a key. A key past the
// last one, and an entry that is too large for the register, are errors of
// the start and of a change of the mapping, at the row that sets the value. A
// value that does not fit its register is only an error of its row (SPEC.md
// 1.11, 3.8.4).
func TestAFrameValueThroughATransformationIsAKey(t *testing.T) {
	half := ymxs.Transformation{Name: "half",
		Entries: []int{0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 40}}
	frame := copies(ymxs.Setting(ymxs.R8), through(ymxs.R8, half), ymxs.Cut{})
	lines(t, "a start through half", check.Tune(tune([]ymxs.Row{setting(ymxs.R8, 20), frame,
		setting(ymxs.R8, 15), setting(ymxs.R8, 40)}, 50)), []string{
		"row 1: Timer A: row 0 sets R8 to 20, which copy from frame on setR8 reads, and a" +
			" key is 0 to 15",
		"row 1: Timer A: row 2 sets R8 to 15, which maps to 40 on setR8, and the target" +
			" is 0 to 31",
		"row 3: R8 is 0 to 31, and this row sets it to 40"})
	lines(t, "a change through half", check.Tune(tune([]ymxs.Row{setting(ymxs.R8, 20),
		copies(ymxs.Setting(ymxs.R8), nil, ymxs.Cut{}),
		on(ymxs.Remap(through(ymxs.R8, half)))}, 50)), []string{
		"row 2: Timer A: start of row 1: row 0 sets R8 to 20, which copy from frame on" +
			" setR8 reads, and a key is 0 to 15"})
}

// Copy from frame has only row 0, so a cut with another row is an error, for
// a start and for a change (SPEC.md 1.11, 3.8.4).
func TestTheCutOfCopyFromFrameIsRow0(t *testing.T) {
	twelve := setting(ymxs.R8, 12)
	lines(t, "a cut of rows 0 to 1", check.Tune(tune([]ymxs.Row{twelve,
		copies(ymxs.Setting(ymxs.R8), nil, ymxs.Cut{First: 0, Last: 1})}, 50)),
		[]string{"row 1: Timer A: the source has 1 rows and the cut ends at row 1"})
	starts := on(struck(ymxs.Setting(ymxs.R8), square, ymxs.By4, 100))
	lines(t, "a recut of rows 1 to 1", check.Tune(tune([]ymxs.Row{twelve,
		copies(ymxs.Setting(ymxs.R8), nil, ymxs.Cut{}), recuts(1, 1), starts},
		50)), []string{
		"row 2: Timer A: start of row 1: the source has 1 rows and the cut begins at row 1",
		"row 2: Timer A: start of row 1: the source has 1 rows and the cut ends at row 1"})
}

// Rule 1(f): a row should not sync a voice while an effect runs on the period
// of that voice. This includes copy from frame, a target with Sync set, and
// the row that starts the effect. A sync of another voice is allowed (SPEC.md
// 3.9.3). The lines are those of the Java CheckTest.
func TestASyncOfAVoiceAnEffectRunsOnIsLeftToTheEffect(t *testing.T) {
	sets := ymxs.Row{Registers: map[ymxs.Register]int{ymxs.R0: 100, ymxs.R1: 1}}
	tone := copies(ymxs.SetTone{Voice: ymxs.VoiceA}, nil, ymxs.Cut{})
	syncA := ymxs.Row{Syncs: [3]bool{true, false, false}}
	syncB := ymxs.Row{Syncs: [3]bool{false, true, false}}
	left := ", and this row syncs voice A: the frame leaves the sync to the effect"
	lines(t, "copy from frame on setToneA", check.Writing(tune([]ymxs.Row{sets, tone, syncA,
		syncB}, 50)), []string{"row 2: Timer A runs on R0" + left})
	both := tone
	both.Syncs = syncA.Syncs
	lines(t, "the row that starts the effect", check.Writing(tune([]ymxs.Row{sets, both}, 50)),
		[]string{"row 1: Timer A runs on R0" + left})
	lines(t, "no effect on voice A", check.Writing(tune([]ymxs.Row{sets, syncA, syncB}, 50)),
		nil)
	sync := copies(ymxs.SetTone{Voice: ymxs.VoiceA, Sync: true}, nil, ymxs.Cut{})
	lines(t, "copy from frame on syncToneA", check.Writing(tune([]ymxs.Row{sets, sync, syncA},
		50)), []string{"row 2: Timer A runs on R0" + left})
	syncVoiceA := ymxs.SetVoice{Voice: ymxs.VoiceA, Sync: true}
	loud := ymxs.Row{Registers: map[ymxs.Register]int{ymxs.R0: 100, ymxs.R1: 1, ymxs.R8: 15}}
	lines(t, "copy from frame on syncVoiceA", check.Writing(tune([]ymxs.Row{loud,
		copies(syncVoiceA, nil, ymxs.Cut{}), syncA, syncB}, 50)),
		[]string{"row 2: Timer A runs on R0" + left})
	notes := ymxs.Source{Name: "notes", Table: ymxs.Repeating([][]int{{100, 1, 15},
		{90, 1, 12}}, 0)}
	level := ymxs.Row{Registers: map[ymxs.Register]int{ymxs.R8: 15},
		Syncs: [3]bool{true, false, false}}
	lines(t, "a source on syncVoiceA, which writes R8 as setVoiceA does",
		check.Writing(tune([]ymxs.Row{sets, on(struck(syncVoiceA, notes, ymxs.By4, 100)),
			level, on(ymxs.Stop{})}, 50)), []string{"row 2: Timer A runs on R0" + left,
			"row 2: Timer A runs on R0, and this row sets it"})
}

// A sync length is 1 to 16. Another value is an error of the row that sets
// it, after the errors of its timers, in the order of the voices. The rows
// after it keep that length and have no error. A row can set a length without
// a sync (SPEC.md 1.6, 1.11, 1.12). The lines are those of the Java
// CheckTest.
func TestASyncLengthIsOneToSixteenSteps(t *testing.T) {
	top := ymxs.Row{Syncs: [3]bool{true, false, false}, SyncSteps: map[ymxs.Voice]int{
		ymxs.VoiceA: 16, ymxs.VoiceB: 1, ymxs.VoiceC: 2}}
	lines(t, "1, 2 and 16 steps", check.Tune(tune([]ymxs.Row{top}, 50)), nil)
	lines(t, "a sync length of a voice the row leaves alone",
		check.Writing(tune([]ymxs.Row{top, {}}, 50)), nil)
	if steps := ymxs.Steps(ymxs.Row{}, ymxs.VoiceB, 5); steps != 5 {
		t.Errorf("a voice left out keeps a sync length of %d", steps)
	}
	if steps := ymxs.Steps(top, ymxs.VoiceA, 5); steps != 16 {
		t.Errorf("a voice the row sets has a sync length of %d", steps)
	}
	wrong := ymxs.Row{Registers: map[ymxs.Register]int{ymxs.R8: 99},
		Operations: map[ymxs.Timer]ymxs.Operation{ymxs.TimerA: ymxs.Bend(ymxs.By4, 400)},
		SyncSteps:  map[ymxs.Voice]int{ymxs.VoiceC: 0, ymxs.VoiceA: 17}}
	lines(t, "a sync length outside 1 to 16", check.Tune(tune([]ymxs.Row{wrong}, 50)),
		[]string{
			"row 0: R8 is 0 to 31, and this row sets it to 99",
			"row 0: Timer A: a count of 400: a timer's data register is a byte, 0 to 255," +
				" and 0 counts 256",
			"row 0: a sync length of 17 for voice A: a sync is 1 to 16 steps",
			"row 0: a sync length of 0 for voice C: a sync is 1 to 16 steps"})
	sets := ymxs.Row{SyncSteps: map[ymxs.Voice]int{ymxs.VoiceA: 17}}
	synced := ymxs.Row{Syncs: [3]bool{true, false, false}}
	lines(t, "the row that sets the length, and none of the rows that keep it",
		check.Tune(tune([]ymxs.Row{{}, sets, synced, {}}, 50)),
		[]string{"row 1: a sync length of 17 for voice A: a sync is 1 to 16 steps"})
}

// The targets with Sync set are syncToneA to syncToneC, 25 to 27, and
// syncVoiceA to syncVoiceC, 28 to 30. Each writes the same registers as the
// target with Sync clear (SPEC.md 3.1.1, 3.1.2).
func TestTheTargetsOfASyncAre25To30(t *testing.T) {
	for _, voice := range ymxs.Voices {
		tone, err := ymxs.TargetAt(25 + int(voice))
		if err != nil || tone != (ymxs.SetTone{Voice: voice, Sync: true}) ||
			ymxs.TargetName(tone) != "syncTone"+voice.String() ||
			ymxs.TargetNumber(tone) != 25+int(voice) ||
			fmt.Sprint(ymxs.TargetRegisters(tone)) !=
				fmt.Sprint(ymxs.TargetRegisters(ymxs.SetTone{Voice: voice})) {
			t.Errorf("target %d is %v, %v", 25+int(voice), tone, err)
		}
		sync, err := ymxs.TargetAt(28 + int(voice))
		if err != nil || sync != (ymxs.SetVoice{Voice: voice, Sync: true}) ||
			ymxs.TargetName(sync) != "syncVoice"+voice.String() ||
			ymxs.TargetNumber(sync) != 28+int(voice) ||
			fmt.Sprint(ymxs.TargetRegisters(sync)) !=
				fmt.Sprint(ymxs.TargetRegisters(ymxs.SetVoice{Voice: voice})) ||
			ymxs.TargetColumns(sync) != 3 {
			t.Errorf("target %d is %v, %v", 28+int(voice), sync, err)
		}
	}
	for _, number := range []int{35, -1} {
		if _, err := ymxs.TargetAt(number); err == nil || err.Error() !=
			fmt.Sprintf("no target %d: a tune reaches 0 to 34", number) {
			t.Errorf("target %d reads %v", number, err)
		}
	}
}

// claiming returns the row with these claims and restores.
func claiming(row ymxs.Row, claims, restores []ymxs.Timer) ymxs.Row {
	row.Claims, row.Restores = [4]bool{}, [4]bool{}
	for _, timer := range claims {
		row.Claims[timer] = true
	}
	for _, timer := range restores {
		row.Restores[timer] = true
	}
	return row
}

// onTimers returns a row with this operation on the timer.
func onTimers(timer ymxs.Timer, operation ymxs.Operation) ymxs.Row {
	return ymxs.Row{Operations: map[ymxs.Timer]ymxs.Operation{timer: operation}}
}

var (
	timerA = []ymxs.Timer{ymxs.TimerA}
	timerC = []ymxs.Timer{ymxs.TimerC}
	timerD = []ymxs.Timer{ymxs.TimerD}
)

// The timers of a tune are those with a start and those that a row claims or
// restores. The latter are the explicit ones. A timer with only changes is
// neither (SPEC.md 1.10).
func TestATimerSomeRowClaimsOrRestoresIsExplicit(t *testing.T) {
	built := tune([]ymxs.Row{{Operations: map[ymxs.Timer]ymxs.Operation{
		ymxs.TimerA: struck(ymxs.Setting(ymxs.R8), square, ymxs.By4, 100)}},
		onTimers(ymxs.TimerB, ymxs.Bend(ymxs.By4, 90)), claiming(ymxs.Row{}, timerD, nil),
		claiming(ymxs.Row{}, nil, timerD)}, 50)
	if said := fmt.Sprint(ymxs.TimersOf(built)); said != fmt.Sprint([]ymxs.Timer{ymxs.TimerA,
		ymxs.TimerD}) {
		t.Errorf("the timers of the tune are %s", said)
	}
	if said := fmt.Sprint(ymxs.Explicit(built)); said != fmt.Sprint(timerD) {
		t.Errorf("the explicit timers are %s", said)
	}
	lines(t, "a claim and a restore of Timer D", check.Tune(built), nil)
	lines(t, "the rules", check.Writing(built), nil)
}

// A start, a change or a stop on an explicit timer is an error while the host
// has the timer. So is a claim of a timer that the tune has, and a restore of
// one that the host has. These errors come after those of the sync lengths of
// the row, for one timer at a time, and those of the repeat after the last
// row (SPEC.md 1.11, 1.12). The lines are those of the Java CheckTest.
func TestTheErrorsOfClaimsAreTheLinesOfTheJavaTree(t *testing.T) {
	struckC := onTimers(ymxs.TimerC, struck(ymxs.Setting(ymxs.R8), square, ymxs.By4, 100))
	lines(t, "operations on a timer the host has", check.Tune(tune([]ymxs.Row{struckC,
		claiming(struckC, timerC, timerC), onTimers(ymxs.TimerC, ymxs.Bend(ymxs.By4, 90)),
		onTimers(ymxs.TimerC, ymxs.Stop{})}, 50)), []string{
		"row 0: Timer C: a start on a timer the host has",
		"row 2: Timer C: a change on a timer the host has",
		"row 3: Timer C: a stop on a timer the host has"})
	wrong := claiming(ymxs.Row{Registers: map[ymxs.Register]int{ymxs.R8: 99},
		Operations: map[ymxs.Timer]ymxs.Operation{ymxs.TimerC: ymxs.Bend(ymxs.By4, 400),
			ymxs.TimerD: ymxs.Stop{}},
		SyncSteps: map[ymxs.Voice]int{ymxs.VoiceA: 17}}, timerC, timerD)
	lines(t, "the order of the lines", check.Tune(tune([]ymxs.Row{
		claiming(ymxs.Row{}, timerC, nil), wrong}, 50)), []string{
		"row 1: R8 is 0 to 31, and this row sets it to 99",
		"row 1: Timer C: a count of 400: a timer's data register is a byte, 0 to 255," +
			" and 0 counts 256",
		"row 1: a sync length of 17 for voice A: a sync is 1 to 16 steps",
		"row 1: Timer C: a claim of a timer the tune has already",
		"row 1: Timer D: a stop on a timer the host has",
		"row 1: Timer D: a restore of a timer the host has already",
		"the tune has Timer C after the last row, and the host before the repeat row"})
}

// At the repeat, the tune or the host must have a timer both after the last
// row and before the repeat row. A tune that plays once can end with either
// (SPEC.md 1.10, 1.11).
func TestTheWrapReadsTheTimersAsTheRepeatRowFindsThem(t *testing.T) {
	claimed := []ymxs.Row{claiming(ymxs.Row{}, timerC, nil), {}}
	restored := []ymxs.Row{claiming(ymxs.Row{}, timerC, nil),
		claiming(ymxs.Row{}, nil, timerC)}
	once := tune(claimed, 50)
	once.Table = ymxs.Once(claimed)
	for _, one := range []struct {
		named string
		tune  ymxs.Tune
		said  []string
	}{
		{"claimed, to row 0", repeating(claimed, 50, 0), []string{"the tune has Timer C" +
			" after the last row, and the host before the repeat row"}},
		{"claimed, to row 1", repeating(claimed, 50, 1), nil},
		{"claimed, once", once, nil},
		{"restored, to row 0", repeating(restored, 50, 0), nil},
		{"restored, to row 1", repeating(restored, 50, 1), []string{"the host has Timer C" +
			" after the last row, and the tune before the repeat row"}},
		{"a claim at the last row, and a restore at the repeat row", repeating(append(
			restored, claiming(ymxs.Row{}, timerC, nil)), 50, 1), nil},
	} {
		lines(t, one.named, check.Tune(one.tune), one.said)
	}
}

// A restore ends the effect, after the registers of its row are written, and
// drops a pending start. A stop after it breaks rule 3 (SPEC.md 4.7, 6.2,
// 6.3, rule 3(c)).
func TestARestoreEndsTheEffectAfterTheRegistersOfItsRow(t *testing.T) {
	drum := ymxs.OnceSource("drum", []int{8, 12, 15, 13})
	started := claiming(onTimers(ymxs.TimerA, struck(ymxs.Setting(ymxs.R8), square,
		ymxs.By4, 100)), timerA, nil)
	restore := claiming(ymxs.Row{}, nil, timerA)
	for _, one := range []struct {
		named string
		rows  []ymxs.Row
		said  []string
	}{
		{"the row of the restore", []ymxs.Row{started, claiming(sets(ymxs.R8), nil, timerA),
			sets(ymxs.R8)}, []string{"row 1: Timer A runs on R8, and this row sets it"}},
		{"a claim, a start and a restore on one row", []ymxs.Row{
			claiming(started, timerA, timerA), sets(ymxs.R8)}, nil},
		{"the drum never begins", []ymxs.Row{claiming(slow(ymxs.R8, square), timerA, nil),
			deferring(ymxs.R9, drum), restore, sets(ymxs.R9)}, nil},
		{"a stop after a restore", []ymxs.Row{started, restore,
			claiming(onTimers(ymxs.TimerA, ymxs.Stop{}), timerA, timerA)},
			[]string{"row 2: Timer A stops an effect this timer has not started"}},
	} {
		built := tune(one.rows, 50)
		lines(t, one.named+", the structure", check.Tune(built), nil)
		lines(t, one.named, check.Writing(built), one.said)
	}
}

// SPEC.md limits the rows of a tune, and not those of a source.
func TestASourceCanHaveMoreRowsThanATune(t *testing.T) {
	long := ymxs.OnceSource("long", slices.Repeat([]int{8}, ymxs.MostRows+1))
	lines(t, "a source of 1048577 rows", check.Source(long), nil)
}

// A tune has 1 to 1,048,576 rows (SPEC.md 1.4, 1.11).
func TestATuneOfMoreRowsThanTheMostIsAnError(t *testing.T) {
	rows := make([]ymxs.Row, ymxs.MostRows+1)
	lines(t, "1048576 rows", check.Tune(tune(rows[1:], 50)), nil)
	lines(t, "1048577 rows", check.Tune(tune(rows, 50)), []string{
		"the tune has 1048577 rows, and a tune has 1 to 1048576"})
}
