package check_test

import (
	"fmt"
	"strings"
	"testing"

	"github.com/odipar/ymxs/go/check"
	"github.com/odipar/ymxs/go/ymxs"
)

// registry is the sources and the transformations the tests here select by
// number, one number for equal values. repeating lists those the rows of a
// tune select and numbers them from 1 in first-use order (SPEC.md 1.9):
// rows in order, timers A to D, the source of a start, then the parts of a
// mapping in register order. Copy from frame and the identity are 0
// throughout.
var registry struct {
	sources         []ymxs.Source
	transformations []ymxs.Transformation
}

// number is the number of the value in the list, 1 upward, the value added
// at its end where the list has none equal to it.
func number[T any](list *[]T, value T, equal func(a, b T) bool) int {
	for at, one := range *list {
		if equal(one, value) {
			return at + 1
		}
	}
	*list = append(*list, value)
	return len(*list)
}

// source is the number a start of a test selects the source by.
func source(one ymxs.Source) int {
	return number(&registry.sources, one, ymxs.SourceEqual)
}

// part is the number a mapping of a test selects the transformation by.
func part(transformation ymxs.Transformation) int {
	return number(&registry.transformations, transformation, ymxs.TransformationEqual)
}

// through is the part of the register through the transformation.
func through(register ymxs.Register, transformation ymxs.Transformation) map[ymxs.Register]int {
	return map[ymxs.Register]int{register: part(transformation)}
}

// identity is the identity for every register of the target.
func identity(target ymxs.Target) map[ymxs.Register]int {
	out := map[ymxs.Register]int{}
	for _, register := range ymxs.TargetRegisters(target) {
		out[register] = ymxs.Identity
	}
	return out
}

// tune is a tune of these rows at the rate, repeating to row 0, its sources
// and its transformations those the rows select, numbered in first-use
// order.
func tune(rows []ymxs.Row, rate int) ymxs.Tune {
	return repeating(rows, rate, 0)
}

// repeating is a tune of these rows at the rate, repeating to row at, its
// sources and its transformations those the rows select, numbered in
// first-use order.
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
	return ymxs.Tune{Title: "built", Writer: "check_test", Rate: rate, Sources: sources,
		Transformations: transformations, Table: ymxs.Repeating(out, at)}
}

// start is a start of the source on the target at the prescaler, the count
// and the resets of rate, through the mapping, under the whole table of the
// source.
func start(target ymxs.Target, one ymxs.Source, rate ymxs.Change, deferred bool,
	mapping map[ymxs.Register]int) ymxs.Start {
	return ymxs.Starting(source(one), target, *rate.Prescaler, *rate.Count,
		rate.TimerReset, rate.PlaceReset, deferred, mapping, ymxs.Whole(one))
}

// struck is a struck note: the source from its first row, the timer from a
// whole period, at the row, under the whole table, the timer keeping its
// parts.
func struck(target ymxs.Target, one ymxs.Source, by ymxs.Prescaler, count int) ymxs.Start {
	return start(target, one, ymxs.Retune(by, count, true, true), false, nil)
}

// What is outside the two chips is a fault, and every fault is reported
// rather than the first alone.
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

// Rule 1 of SPEC.md 6: while an effect runs on a register, a row does not
// set that register.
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

// reckoned is the suffix of a line that rests on the reckoning (SPEC.md 6.4).
const reckoned = ", which rests on how long a source that plays once runs, reckoned" +
	" from its rate"

// slow is a start of the source on the register on Timer A, at 2 ticks a
// frame and both resets set: a source of two rows runs out in two frames
// by the reckoning (SPEC.md 6.4).
func slow(register ymxs.Register, one ymxs.Source) ymxs.Row {
	return ymxs.Row{Operations: map[ymxs.Timer]ymxs.Operation{
		ymxs.TimerA: start(ymxs.Setting(register), one,
			ymxs.Retune(ymxs.By200, 200, true, true), false, nil)}}
}

// deferring is a deferred start of the source on the register on Timer A,
// at one frame for every source of fifteen rows or fewer.
func deferring(register ymxs.Register, one ymxs.Source) ymxs.Row {
	return ymxs.Row{Operations: map[ymxs.Timer]ymxs.Operation{
		ymxs.TimerA: start(ymxs.Setting(register), one,
			ymxs.Retune(ymxs.By4, 100, true, true), true, nil)}}
}

func sets(register ymxs.Register) ymxs.Row {
	return ymxs.Row{Registers: map[ymxs.Register]int{register: 12}}
}

// A deferred start waits for the source it follows to play once: the square
// runs on R8 to row 3 by the reckoning, and the drum on R9 from there
// (SPEC.md 6.3, 6.4). Every pending start of the Java tree's CheckTest reads
// the same here.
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

// volume is the transformation Vn of SPEC.md 3.6.5: 16 entries, entry k is
// k × n divided by 15, for the keys 0 to 15.
func volume(n int) ymxs.Transformation {
	entries := make([]int, 16)
	for k := range entries {
		entries[k] = k * n / 15
	}
	return ymxs.Transformation{Name: fmt.Sprintf("V%d", n), Entries: entries}
}

// wide is a transformation of 256 entries under a name, a key for each
// value of a byte: entry k is k × n divided by 15.
func wide(named string, n int) ymxs.Transformation {
	entries := make([]int, 256)
	for k := range entries {
		entries[k] = k * n / 15
	}
	return ymxs.Transformation{Name: named, Entries: entries}
}

// first is the transformation cut to its first E entries, keys 0 to E - 1.
func first(transformation ymxs.Transformation, e int) ymxs.Transformation {
	transformation.Entries = transformation.Entries[:e]
	return transformation
}

// on is a row of one operation on Timer A, and of no register.
func on(effect ymxs.Operation) ymxs.Row {
	return ymxs.Row{Registers: map[ymxs.Register]int{},
		Operations: map[ymxs.Timer]ymxs.Operation{ymxs.TimerA: effect}}
}

// voiceA is the target of the three registers of voice A.
var voiceA = ymxs.SetVoice{Voice: ymxs.VoiceA}

// voice is a start on setVoiceA of a note of these rows, through the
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

// prefixed is each line with the prefix before it.
func prefixed(prefix string, said ...string) []string {
	out := make([]string, len(said))
	for at, line := range said {
		out[at] = prefix + line
	}
	return out
}

// The errors of a transformation are reported under its number in the
// order the rows first map through it and its name (SPEC.md 1.9, 1.12 item
// 2.3): the number of its entries where it is outside 1 to 256, then each
// entry outside 0 to 255 in key order, before the lines of the rows.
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

// A value through a transformation of E entries, E from 1 to 256, is a key,
// 0 to its last key E - 1 (SPEC.md 3.6.1, 3.6.5): above it, a start reports
// the line of 1.11 with that last key, and so does a change of the mapping
// against each start on its timer (1.12 item 2.4.2). A transformation of 0
// or 257 entries has the line of its count, and a value through it has no
// key line, since that line rests on the count.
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

// A change of the mapping through tables of 16 entries against the start on
// its timer, at a row before it and at a row after it: value 1 through up,
// entry k k + 16, maps above the 15 of R1, and value 2, 16, is above the
// last key of V10. The lines come in row order and within a row in value
// order, prefixed with the row of the start (SPEC.md 1.12 item 2.4.2). The
// start sets the identity for every register of its target, so the parts
// the change sets before it are left to the change. The lines are those of
// the Java tree's CheckTest.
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

// Two transformations are one where their names are equal and their entries
// equal in number and order (SPEC.md 3.6.2): a table of 16 entries and one of
// 256 under one name are two transformations of the tune, numbered in the
// order the rows first map through them (1.9).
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

// A start reports identity values above register limits and lookup keys
// above the last entry, in row and value order. It then reports mapped
// values above register limits. Missing keys and selected entries
// outside the byte range skip dependent output checks; other entries
// remain usable (SPEC.md 1.12).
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

// A change of the mapping checks every start on its timer, before or after
// it, through the part it sets and the parts the timer keeps at each start
// for the others: key and output errors once a source, target and parts,
// prefixed with the row of its first start. A timer without starts has none
// to check (SPEC.md 1.12).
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

// level is a start on setR8 on Timer A of a source of these values, one a
// row, that sets the identity for R8.
func level(named string, values []int) ymxs.Start {
	return start(ymxs.Setting(ymxs.R8), ymxs.RepeatingSource(named, values, 0),
		ymxs.Retune(ymxs.By50, 60, true, true), false, identity(ymxs.Setting(ymxs.R8)))
}

// Two sources of equal rows under two names are two sources (SPEC.md 1.9),
// so a change reads its mapping against each, and the lines of each are
// prefixed with the row of the first start that runs it on that target
// through those parts (1.12 item 2.4.2). Each is read once, at that first
// start.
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

// The name of a transformation in a reported line has each line feed as the
// two characters \n and each carriage return as \r, so the line is one line
// (SPEC.md 1.12): in the prefix of a transformation.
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

// An entry outside 0 to 255 leaves the other entries of its transformation
// read (SPEC.md 1.12): through 16 entries of which entry 1 is 300, key 0
// reaches entry 0, 40, above the most of R8, by a start and by a change of
// the mapping; key 1 is left unread, and value 20 is above the last key, 15.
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

// Checks report order (SPEC.md 1.12): transformation errors before row
// errors; within a start the source, its keys and its mapped values, then
// the numbers of its mapping; a change's numbers before its values against
// each start, which have the start-row prefix. The invalid entry count of
// broken suppresses dependent key checks, and a part outside the
// transformations of the tune suppresses the values through it. The lines
// are those of the Java tree's CheckTest.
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

// A change of the mapping leaves the effect running, its run and a pending
// start as they were, and at the repeat row it leaves the line of rule 1(d)
// to be reported (SPEC.md 6.3).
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

// A change on an idle timer sets the values the timer keeps and leaves it
// idle, a change of the count, of the mapping or of the cut alike: before the
// first start, after a stop, and after its source has run out by the
// reckoning, every rule is satisfied (SPEC.md 1.7). The tunes are those of
// the Java tree's CheckTest.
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

// Rule 1(d): a change at the repeat row with no prescaler, no count and the
// timer's reset clear leaves the effect running from the pass before, so its
// line is reported, where a change with any of them there writes the timer
// (SPEC.md 6.3 step 5). The tunes are those of the Java tree's CheckTest.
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

// remapped is a tune of 12 rows with errors in changes of the mapping on
// Timers A, B and D: several targets and sources on each timer, a source
// started at two rows, a change before a later start, a change of a register
// one target writes and another leaves, and equal mappings at several rows.
// Each start sets the identity for every register of its target. The tune
// is the one of the Java tree's CheckTest.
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

// A change of the mapping is read against every start on its timer at any
// row: each source on its target through its parts once, under the row of
// its first start, in source-row and value order, a register the change
// lists through its part and every other through the part the timer keeps
// at that start (SPEC.md 1.12). A tune check reads each mapping once a
// timer. The lines are those of the Java tree's CheckTest and ParityTest.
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

// listed is a tune of these lists and rows at 50 Hz, repeating to row 0.
func listed(sources []ymxs.Source, transformations []ymxs.Transformation,
	rows ...ymxs.Row) ymxs.Tune {
	return ymxs.Tune{Rate: 50, Sources: sources, Transformations: transformations,
		Table: ymxs.Repeating(rows, 0)}
}

// onTimer is a row of the operation on the timer.
func onTimer(timer ymxs.Timer, operation ymxs.Operation) ymxs.Row {
	return ymxs.Row{Operations: map[ymxs.Timer]ymxs.Operation{timer: operation}}
}

// numbered is a start of source number on the target, nil for the target the
// timer keeps, at 4 and 100, both resets set, through the mapping under the
// cut.
func numbered(number int, target ymxs.Target, mapping map[ymxs.Register]int,
	cut ymxs.Cut) ymxs.Start {
	by, count := ymxs.By4, 100
	return ymxs.Start{Source: number, Target: target, Change: ymxs.Change{Prescaler: &by,
		Count: &count, Mapping: mapping, Cut: &cut, TimerReset: true, PlaceReset: true}}
}

// The sources of the tests of SPEC.md 6, of the Java tree's CheckTest.
var (
	square = ymxs.RepeatingSource("square", []int{15, 0}, 0)
	other  = ymxs.RepeatingSource("other", []int{12, 0}, 0)
	longer = ymxs.RepeatingSource("longer", []int{15, 8, 0}, 0)
)

// A source no row starts and a transformation no part selects are in the
// tune, and a check reports no line for them; two sources of one name are
// two (SPEC.md 1.9).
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

// A start of a source outside 0 to the sources of the tune is an error, and
// the lines of its source, its cut among them, rest on it (SPEC.md 1.11,
// 1.12). A change of the cut reads no start of a source outside the tune.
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

// A start of no target where the timer keeps none after its row is an
// error, after the line of its source and before those of its prescaler and
// its count; a start of no target after a start on the timer runs on the
// target the timer keeps (SPEC.md 1.7, 1.11).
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

// A row of a source is one, two or three values, the rows of a source are of
// one width, and a start runs a source on a target that writes as many
// values a row: each is a line of the source of a start, after its table
// and before its values below 0, and the values through the parts rest on
// them. Copy from frame has the values its target writes, and a change reads
// its mapping against a start of the target's width alone (SPEC.md 1.11,
// 1.12). The lines are those of the Java tree's CheckTest.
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

// A part of a mapping outside 0 to the transformations of the tune is an
// error of a start and of a change, one line a part in register order, after
// the lines of the source of a start and before the values of a change
// against each start; a value through it is left unread. A part of a
// register the target leaves alone is kept and skipped (SPEC.md 1.11, 1.12).
// The lines are those of the Java tree's CheckTest.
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

// The fade of SPEC.md 3.6.5, a change of the part of the volume of voice A a
// frame through V15 to V0, and the start that maps the volume of setVoiceA
// alone keep every condition and every rule. The tunes are those of the Java
// tree's Fade.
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

// bare is a start on Timer A of the source on setR8 with the fields of the
// change.
func bare(one ymxs.Source, change ymxs.Change) ymxs.Row {
	return on(ymxs.Start{Source: source(one), Target: ymxs.Setting(ymxs.R8),
		Change: change})
}

// A start without a prescaler or a count has the one its timer keeps after
// its row, and where the timer keeps none it is an error: the prescaler
// line, then the count line, then the count of the start where it has one.
// A check reads the values a timer keeps in row order from row 0, so a
// change after the start is too late (SPEC.md 1.11, 1.12 item 2.4.2.1). The
// lines are those of the Java tree's CheckTest.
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

// A change sets one field at least or one reset: one of no field and no
// reset is an error, and one of a reset alone restarts the source (SPEC.md
// 1.11).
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

// The rate of a change with a prescaler or a count is that of the prescaler
// and the count its timer keeps after its row: a change of the count alone to
// 1 at a prescaler of 4 comes to 614,400 ticks a second. A later change of
// the mapping alone leaves the rate as it was and reports no rate line. A
// count outside 0 to 255 is the line of the count alone (SPEC.md 1.11, 1.12
// item 2.4.2).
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

// The mapping of a start without one is the mapping its timer keeps after
// its row: a change of the mapping through V15 on an idle timer, then a start
// of a source whose row 0 is 16, reports the key at the start and at the
// change, read against the start (SPEC.md 1.11).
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

// The reckoning of a start reads the prescaler and the count its timer keeps
// after its row: the drum of four rows at 200 x 200 runs four frames of a 50
// Hz tune where the start has neither (SPEC.md 6.4).
func TestTheReckoningReadsTheRateTheTimerKeeps(t *testing.T) {
	drum := ymxs.OnceSource("drum", []int{8, 12, 15, 13})
	lines(t, "a drum after a bend", check.Writing(tune([]ymxs.Row{
		on(ymxs.Bend(ymxs.By200, 200)), bare(drum, ymxs.Change{TimerReset: true,
			PlaceReset: true}), sets(ymxs.R8), sets(ymxs.R8), {}, {}, sets(ymxs.R8)}, 50)),
		[]string{"rows 2 to 3: Timer A runs on R8 from row 1, and 2 of them set it" + reckoned})
}

// ----------------------------------------------------- cuts, SPEC.md 3.7

// cut is a start on Timer A of the source on setR8 under the cut, at the
// prescaler and the count, both resets set.
func cut(one ymxs.Source, under ymxs.Cut, by ymxs.Prescaler, count int) ymxs.Row {
	return on(ymxs.Starting(source(one), ymxs.Setting(ymxs.R8), by, count, true, true,
		false, nil, under))
}

// recuts is a change of the cut of Timer A to the rows first to last.
func recuts(first, last int) ymxs.Row {
	return on(ymxs.Recut(ymxs.Cut{First: first, Last: last}))
}

// The first row and the last row of a cut are rows of the source of its
// start, the last at or above the first: each outside is a line, after the
// lines of the source and its mapping, and a source of no rows has the line
// of its table alone (SPEC.md 1.11, 1.12). The lines are those of the Java
// tree's CheckTest.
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

// A change of the cut is read against the source of each start on its timer,
// at any row, each source once in first-start order with the row of its
// first start; a last row below the first is one line, before them (SPEC.md
// 1.11, 1.12).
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

// A change of the cut leaves the run of the effect, a pending start and the
// wrap of rule 1(d) as a change of the mapping does (SPEC.md 6.3).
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

// The reckoning of a source that plays once reads the rows of the cut of
// its start, and a change of the cut leaves it as it was (SPEC.md 6.4).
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

// copies is a start on Timer A of copy from frame on the target through the
// mapping under the cut, at 4 and 100, both resets set.
func copies(target ymxs.Target, mapping map[ymxs.Register]int, under ymxs.Cut) ymxs.Row {
	return on(ymxs.Starting(ymxs.Frame, target, ymxs.By4, 100, true, true, false, mapping,
		under))
}

// setting is a row that sets the register to the value and leaves every
// timer alone.
func setting(register ymxs.Register, value int) ymxs.Row {
	return ymxs.Row{Registers: map[ymxs.Register]int{register: value}}
}

// Copy from frame is a source of one row that repeats to row 0, outside the
// sources of the tune, and a form writes it as source 0 (SPEC.md 1.9,
// 3.8.2, 7.4). The lines are those of the Java tree's CheckTest.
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

// The rows set the registers copy from frame runs on, and rule 1 excludes
// them, at every row and at the wrap (rule 1(e)).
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

// Rule 4: a start of copy from frame follows a row that sets each register
// its target writes, the start row or one before it; the lines come in the
// order of the target (SPEC.md 6.3 step 2(a)).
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

// Through a transformation a frame value is a key: a key above the last key
// and an entry above the most of the register are errors of the start and
// of a change of the mapping, reported at the row that sets the value, and a
// value outside its register is the error of its row alone (SPEC.md 1.11,
// 3.8.4).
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

// Copy from frame is a source of one row: a cut of a start or a recut
// outside row 0 is an error (SPEC.md 1.11, 3.8.4).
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

// Rule 1(f): a row that syncs a voice while an effect runs on a register of
// the voice's period at step 4 of its frame, copy from frame included,
// leaves the sync to the effect; the row that starts the effect is such a
// row, a sync of another voice is within the rule, and an effect on a tone
// target or a voice target with Sync set runs on the period (SPEC.md
// 3.9.3). The lines are those of the Java tree's CheckTest.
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

// A sync length a row sets is 1 to 16 steps, and one outside that is an
// error of the row that sets it, after the lines of its timers, in voice
// order; a voice the row leaves keeps its length, so a row after it has no
// line, and a sync length without a sync is within every rule (SPEC.md 1.6,
// 1.11, 1.12). The lines are those of the Java tree's CheckTest.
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

// A tone target and a voice target with Sync set are the targets of a sync,
// numbered 25 to 27 and 28 to 30, named syncToneA to syncVoiceC, and each
// writes the registers of the target with Sync clear (SPEC.md 3.1.1,
// 3.1.2).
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
	for _, number := range []int{31, -1} {
		if _, err := ymxs.TargetAt(number); err == nil || err.Error() !=
			fmt.Sprintf("no target %d: a tune reaches 0 to 30", number) {
			t.Errorf("target %d reads %v", number, err)
		}
	}
}

// claiming is the row with the timers it claims and those it restores.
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

// onTimers is a row of one operation on the timer.
func onTimers(timer ymxs.Timer, operation ymxs.Operation) ymxs.Row {
	return ymxs.Row{Operations: map[ymxs.Timer]ymxs.Operation{timer: operation}}
}

var (
	timerA = []ymxs.Timer{ymxs.TimerA}
	timerC = []ymxs.Timer{ymxs.TimerC}
	timerD = []ymxs.Timer{ymxs.TimerD}
)

// The timers of a tune are those of a start and those some row claims or
// restores, and the second are explicit; a timer of changes alone is
// outside both (SPEC.md 1.10).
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

// A start, a change and a stop on an explicit timer the host has are errors
// of their row; then a claim of a timer the tune has, an operation on a
// timer the host has and a restore of a timer the host has come after the
// sync lengths of the row, a timer at a time, and the wrap after the last
// row (SPEC.md 1.11, 1.12). The lines are those of the Java tree's
// CheckTest.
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

// The one of the two that has a timer after the last row has it before the
// repeat row, and a tune that plays once ends with it as it is (SPEC.md
// 1.10, 1.11).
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

// A restore ends the effect after the registers of its row and discards the
// start pending on it, and a stop after it breaks rule 3 (SPEC.md 4.7, 6.2,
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

// A tune has 1 to 1,048,576 rows (SPEC.md 1.4, 1.11).
func TestATuneOfMoreRowsThanTheMostIsAnError(t *testing.T) {
	rows := make([]ymxs.Row, ymxs.MostRows+1)
	lines(t, "1048576 rows", check.Tune(tune(rows[1:], 50)), nil)
	lines(t, "1048577 rows", check.Tune(tune(rows, 50)), []string{
		"the tune has 1048577 rows, and a tune has 1 to 1048576"})
}
