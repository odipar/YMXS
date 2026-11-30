package check_test

import (
	"fmt"
	"strings"
	"testing"

	"github.com/odipar/ymxs/go/check"
	"github.com/odipar/ymxs/go/ymxs"
)

func tune(rows []ymxs.Row, rate int) ymxs.Tune {
	return ymxs.Tune{Title: "built", Writer: "check_test", Rate: rate,
		Table: ymxs.Repeating(rows, 0)}
}

// What is outside the two chips is a fault, and every fault is reported
// rather than the first alone.
func TestAStructureOutsideTheTwoChipsIsAFault(t *testing.T) {
	square := ymxs.RepeatingSource("square 12", []int{12, 0}, 0)
	rows := []ymxs.Row{
		{Registers: map[ymxs.Register]int{ymxs.R1: 99}, Operations: map[ymxs.Timer]ymxs.Operation{
			ymxs.TimerA: ymxs.NewStart(
				ymxs.OneConnection{Target: ymxs.Setting(ymxs.R8), Source: square},
				ymxs.Retune(ymxs.By4, 256, false, false), false, ymxs.Mapping{})}},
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
			ymxs.TimerA: ymxs.Struck(ymxs.Setting(ymxs.R8), square, ymxs.By4, 100)}},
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
			ymxs.TimerA: ymxs.Struck(ymxs.Setting(ymxs.R8), square, ymxs.By4, 100)}},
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
func slow(register ymxs.Register, source ymxs.Single) ymxs.Row {
	return ymxs.Row{Operations: map[ymxs.Timer]ymxs.Operation{
		ymxs.TimerA: ymxs.NewStart(
			ymxs.OneConnection{Target: ymxs.Setting(register), Source: source},
			ymxs.Retune(ymxs.By200, 200, true, true), false, ymxs.Mapping{})}}
}

// deferring is a deferred start of the source on the register on Timer A,
// at one frame for every source of fifteen rows or fewer.
func deferring(register ymxs.Register, source ymxs.Single) ymxs.Row {
	return ymxs.Row{Operations: map[ymxs.Timer]ymxs.Operation{
		ymxs.TimerA: ymxs.NewStart(
			ymxs.OneConnection{Target: ymxs.Setting(register), Source: source},
			ymxs.Retune(ymxs.By4, 100, true, true), true, ymxs.Mapping{})}}
}

func sets(register ymxs.Register) ymxs.Row {
	return ymxs.Row{Registers: map[ymxs.Register]int{register: 12}}
}

// A deferred start waits for the source it follows to play once: the square
// runs on R8 to row 3 by the reckoning, and the drum on R9 from there
// (SPEC.md 6.3, 6.4). Every pending start of the Java tree's CheckTest reads
// the same here.
func TestADeferredStartBeginsWhereTheEffectBeforeItRunsOut(t *testing.T) {
	square := ymxs.RepeatingSource("square", []int{15, 0}, 0)
	other := ymxs.RepeatingSource("other", []int{12, 0}, 0)
	longer := ymxs.RepeatingSource("longer", []int{15, 8, 0}, 0)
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
				ymxs.TimerB: ymxs.Struck(ymxs.Setting(ymxs.R8), square, ymxs.By4, 100)}},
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

// voice is a start on setVoiceA of a note of these rows, through the
// mapping.
func voice(rows []ymxs.Three, mapping ymxs.Mapping) ymxs.Start {
	return ymxs.NewStart(ymxs.ThreeConnection{
		Target: ymxs.SetVoice{Voice: ymxs.VoiceA},
		Source: ymxs.Triple{Name: "a note", Table: ymxs.Repeating(rows, 0)}},
		ymxs.Retune(ymxs.By50, 60, true, true), false, mapping)
}

func lines(t *testing.T, named string, said, want []string) {
	t.Helper()
	if strings.Join(said, "\n") != strings.Join(want, "\n") {
		t.Errorf("%s:\n%s\nand SPEC.md 1.12 reads\n%s", named, strings.Join(said, "\n"),
			strings.Join(want, "\n"))
	}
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
	id := []ymxs.Part{ymxs.Identity{}, ymxs.Identity{}}
	note := []ymxs.Three{{First: 1, Second: 1, Third: 15}}
	rows := []ymxs.Row{
		on(voice(note, ymxs.Mapped(append(id, outside)...))),
		on(ymxs.Remap(ymxs.Mapped(append(id, none)...))),
		on(ymxs.Remap(ymxs.Mapped(append(id, long)...))),
		on(ymxs.Remap(ymxs.Mapped(append(id, outside)...))),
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
// the line of 1.11 with that last key, and so does a remap against each
// start on its timer (1.12 items 2.4.2.3 and 2.4.2.4). A transformation of
// 0 or 257 entries has the line of its count, and a value through it has
// no key line, since that line rests on the count.
func TestAValueIsAKeyOfTheTransformationItIsReadThrough(t *testing.T) {
	id := []ymxs.Part{ymxs.Identity{}, ymxs.Identity{}}
	volumes := volume(15)
	one := ymxs.Transformation{Name: "one", Entries: []int{7}}
	sixteen := []ymxs.Three{{First: 1, Second: 1, Third: 15}, {First: 1, Second: 1,
		Third: 16}}
	for _, each := range []struct {
		named   string
		rows    []ymxs.Three
		through ymxs.Transformation
		want    []string
	}{
		{"16 entries", sixteen, volumes, []string{
			"a source on setVoiceA whose row 1 is 16, and a key is 0 to 15"}},
		{"one entry", []ymxs.Three{{First: 1, Second: 1, Third: 0}, {First: 1, Second: 1,
			Third: 1}}, one, []string{
			"a source on setVoiceA whose row 1 is 1, and a key is 0 to 0"}},
	} {
		lines(t, each.named, check.Operation(voice(each.rows, ymxs.Mapped(append(id,
			each.through)...))), each.want)
	}

	remapped := []ymxs.Row{
		on(voice(sixteen, ymxs.Mapping{})),
		on(ymxs.Remap(ymxs.Mapped(append(id, volumes)...))),
		on(ymxs.Remap(ymxs.Mapped(append(id, wide("V15", 15))...))),
	}
	lines(t, "a remap through 16 entries", check.Tune(tune(remapped, 50)), []string{
		"row 1: Timer A: start of row 0: a source on setVoiceA whose row 1 is 16, and a key" +
			" is 0 to 15"})

	none := ymxs.Transformation{Name: "none", Entries: []int{}}
	long := wide("long", 15)
	long.Entries = append(long.Entries, 0)
	high := []ymxs.Three{{First: 1, Second: 1, Third: 16}, {First: 1, Second: 1,
		Third: 300}}
	counted := []ymxs.Row{
		on(voice(high, ymxs.Mapped(append(id, long)...))),
		on(ymxs.Remap(ymxs.Mapped(append(id, none)...))),
		on(ymxs.Remap(ymxs.Mapped(append(id, long)...))),
		{Operations: map[ymxs.Timer]ymxs.Operation{
			ymxs.TimerB: voice(high, ymxs.Mapped(append(id, none)...))}},
	}
	lines(t, "0 and 257 entries", check.Tune(tune(counted, 50)), []string{
		"transformation 1, long: the transformation has 257 entries, and a transformation" +
			" has 1 to 256",
		"transformation 2, none: the transformation has 0 entries, and a transformation has" +
			" 1 to 256",
	})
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
	id := []ymxs.Part{ymxs.Identity{}, ymxs.Identity{}}
	rows := []ymxs.Row{
		on(voice([]ymxs.Three{{First: 1, Second: 1, Third: 15}},
			ymxs.Mapped(append(id, short)...))),
		on(ymxs.Remap(ymxs.Mapped(append(id, whole)...))),
		on(ymxs.Remap(ymxs.Mapped(append(id, volume(15))...))),
	}
	built := tune(rows, 50)
	listed := ymxs.Transformations(built)
	if len(listed) != 2 || len(listed[0].Entries) != 16 || len(listed[1].Entries) != 256 {
		t.Errorf("the tune maps through %d transformations, and SPEC.md 1.9 lists two: 16"+
			" entries, then 256", len(listed))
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
	rows := []ymxs.Three{{First: 300, Second: 16, Third: 15}, {First: 0, Second: 0,
		Third: 256}, {First: 1, Second: 1, Third: 12}}
	for _, one := range []struct {
		named   string
		mapping ymxs.Mapping
		want    []string
	}{
		{"the identity", ymxs.Mapping{}, []string{
			"a source on setVoiceA whose row 0 is 300, and the target is 0 to 255",
			"a source on setVoiceA whose row 0 is 16, and the target is 0 to 15",
			"a source on setVoiceA whose row 1 is 256, and the target is 0 to 31"}},
		{"a transformation of the volume",
			ymxs.Mapped(ymxs.Identity{}, ymxs.Identity{}, loud), []string{
				"a source on setVoiceA whose row 0 is 300, and the target is 0 to 255",
				"a source on setVoiceA whose row 0 is 16, and the target is 0 to 15",
				"a source on setVoiceA whose row 1 is 256, and a key is 0 to 255",
				"value 2 of row 0 maps to 40 on setVoiceA, and the target is 0 to 31",
				"value 2 of row 2 maps to 33 on setVoiceA, and the target is 0 to 31"}},
		{"a transformation of each value",
			ymxs.Mapped(wide("half", 7), wide("half", 7), loud), []string{
				"a source on setVoiceA whose row 0 is 300, and a key is 0 to 255",
				"a source on setVoiceA whose row 1 is 256, and a key is 0 to 255",
				"value 2 of row 0 maps to 40 on setVoiceA, and the target is 0 to 31",
				"value 2 of row 2 maps to 33 on setVoiceA, and the target is 0 to 31"}},
		{"a transformation with an error",
			ymxs.Mapped(ymxs.Identity{}, ymxs.Identity{}, broken), []string{
				"a source on setVoiceA whose row 0 is 300, and the target is 0 to 255",
				"a source on setVoiceA whose row 0 is 16, and the target is 0 to 15",
				"a source on setVoiceA whose row 1 is 256, and a key is 0 to 255",
				"value 2 of row 2 maps to 33 on setVoiceA, and the target is 0 to 31"}},
		{"two parts", ymxs.Mapped(ymxs.Identity{}, loud), []string{
			"a mapping of 2 parts on setVoiceA, which reads 3"}},
	} {
		lines(t, one.named, check.Operation(voice(rows, one.mapping)), one.want)
	}
}

// A remap checks every start on its timer, before or after it. Part
// counts are reported once per target in first-start order, then key
// and output errors once per connection, prefixed with its first start
// row. A timer without starts has no connections to check (SPEC.md
// 1.12).
func TestARemapIsReadAgainstEachStartOnItsTimer(t *testing.T) {
	loud := wide("loud", 15)
	loud.Entries[15] = 40
	quiet := []ymxs.Three{{First: 1, Second: 1, Third: 12}}
	high := []ymxs.Three{{First: 1, Second: 1, Third: 15}, {First: 1, Second: 1,
		Third: 256}}
	tone := ymxs.NewStart(ymxs.TwoConnection{
		Target: ymxs.SetTone{Voice: ymxs.VoiceA},
		Source: ymxs.Pair{Name: "a tone", Table: ymxs.Repeating([]ymxs.Two{
			{First: 200, Second: 15}}, 0)}},
		ymxs.Retune(ymxs.By50, 60, true, true), false, ymxs.Mapping{})
	through := ymxs.Mapped(ymxs.Identity{}, ymxs.Identity{}, loud)
	rows := []ymxs.Row{
		on(voice(quiet, ymxs.Mapping{})),
		on(ymxs.Remap(through)),
		on(tone),
		on(voice(high, ymxs.Mapped(ymxs.Identity{}, ymxs.Identity{},
			wide("V0", 0)))),
		on(ymxs.Remap(ymxs.Mapping{})),
		on(voice(quiet, ymxs.Mapping{})),
	}
	lines(t, "two remaps", check.Tune(tune(rows, 50)), []string{
		"row 1: Timer A: a mapping of 3 parts on setToneA, which reads 2",
		"row 1: Timer A: start of row 3: value 2 of row 0 maps to 40 on setVoiceA, and the" +
			" target is 0 to 31",
		"row 1: Timer A: start of row 3: a source on setVoiceA whose row 1 is 256, and a key" +
			" is 0 to 255",
		"row 3: Timer A: a source on setVoiceA whose row 1 is 256, and a key is 0 to 255",
		"row 4: Timer A: start of row 3: value 2 of row 1 maps to 256 on setVoiceA, and the" +
			" target is 0 to 31",
	})
	idle := []ymxs.Row{on(ymxs.Remap(ymxs.Mapped(loud))), {}}
	lines(t, "a remap of no start", check.Tune(tune(idle, 50)), nil)
}

// level is a start on setR8 on Timer A of a source of these values, one a
// row, through the mapping.
func level(named string, values []int, mapping ymxs.Mapping) ymxs.Start {
	return ymxs.NewStart(ymxs.OneConnection{Target: ymxs.Setting(ymxs.R8),
		Source: ymxs.RepeatingSource(named, values, 0)},
		ymxs.Retune(ymxs.By50, 60, true, true), false, mapping)
}

// Two sources of equal rows under two names are two sources (SPEC.md 1.9),
// so a remap reads each, the lines of each prefixed with the row of the
// first start that connects it (1.12 item 2.4.2.4); a later start of the
// first source is the same connection, read once.
func TestARemapReadsTwoSourcesOfEqualRowsUnderTheRowsOfTheirStarts(t *testing.T) {
	volumes := volume(15)
	rows := []ymxs.Row{
		on(level("a", []int{16}, ymxs.Mapping{})),
		on(level("b", []int{16}, ymxs.Mapping{})),
		on(ymxs.Remap(ymxs.Mapped(volumes))),
		on(level("a", []int{16}, ymxs.Mapping{})),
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

// The name of a source or of a transformation in a reported line has each
// line feed as the two characters \n and each carriage return as \r, so
// the line is one line (SPEC.md 1.12): in the prefix of a transformation,
// and in the lines of an unstarted source and an unused transformation
// (json.md 8.1, csv.md 5.1).
func TestANameInAReportedLineIsOneLine(t *testing.T) {
	for _, one := range []struct{ name, reported string }{
		{"a\nb", `a\nb`}, {"a\rb", `a\rb`}, {"\r\n", `\r\n`}, {`a\nb`, `a\nb`},
	} {
		none := ymxs.Transformation{Name: one.name, Entries: []int{}}
		built := tune([]ymxs.Row{on(level("s", []int{1}, ymxs.Mapped(none)))}, 50)
		lines(t, one.reported, check.Tune(built), []string{"transformation 1, " +
			one.reported + ": the transformation has 0 entries, and a transformation has 1" +
			" to 256"})
		source := ymxs.RepeatingSource(one.name, []int{1}, 0)
		lines(t, one.reported, check.Declared([]ymxs.Source{source}, built), []string{
			"source 1, " + one.reported + ", is started by no row, and a source a tune does" +
				" not run is dropped where this form is read"})
		unused := ymxs.Transformation{Name: one.name, Entries: []int{0}}
		lines(t, one.reported, check.Used([]ymxs.Transformation{none, unused}, built),
			[]string{"transformation 2, " + one.reported + ", is used by no row, and a" +
				" transformation a tune does not map through is dropped where this form is" +
				" read"})
		if ymxs.Reported(one.name) != one.reported {
			t.Errorf("%q is reported as %q", one.name, ymxs.Reported(one.name))
		}
	}
}

// An entry outside 0 to 255 leaves the other entries of its transformation
// read (SPEC.md 1.12): through 16 entries of which entry 1 is 300, key 0
// reaches entry 0, 40, above the most of R8, by a start and by a remap; key
// 1 is not read, and value 20 is above the last key, 15.
func TestAnEntryOutside0To255LeavesTheOtherEntriesRead(t *testing.T) {
	v := ymxs.Transformation{Name: "v", Entries: []int{40, 300, 0, 1, 2, 3, 4, 5, 6, 7,
		8, 9, 10, 11, 12, 13}}
	rows := []ymxs.Row{
		on(level("s", []int{0, 1, 20}, ymxs.Mapped(v))),
		on(ymxs.Remap(ymxs.Mapped(v))),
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
	for _, one := range []struct{ key, written int }{{0, 40}, {2, 0}, {15, 13}} {
		if written, read := ymxs.Through(v, one.key); !read || written != one.written {
			t.Errorf("key %d reaches %d, %v, and entry %d is %d", one.key, written, read,
				one.key, one.written)
		}
	}
	for _, key := range []int{-1, 1, 16} {
		if written, read := ymxs.Through(v, key); read {
			t.Errorf("key %d is read as %d", key, written)
		}
	}
}

// A change of the mapping leaves the effect running, its run and a pending
// start as they were, and at the repeat row it leaves the line of rule 1(d)
// to be reported (SPEC.md 6.3).
func TestAChangeOfTheMappingLeavesTheRunAsItWas(t *testing.T) {
	square := ymxs.RepeatingSource("square", []int{15, 0}, 0)
	drum := ymxs.OnceSource("drum", []int{8, 12, 15, 13})
	remap := on(ymxs.Remap(ymxs.Mapping{}))
	repeat := func(rows []ymxs.Row, at int) ymxs.Tune {
		return ymxs.Tune{Title: "built", Writer: "check_test", Rate: 50,
			Table: ymxs.Repeating(rows, at)}
	}
	for _, one := range []struct {
		named string
		tune  ymxs.Tune
		said  []string
	}{
		{"on a running effect", repeat([]ymxs.Row{slow(ymxs.R8, square), remap,
			sets(ymxs.R8), remap, sets(ymxs.R8)}, 1), []string{
			"rows 2 to 4: Timer A runs on R8 from row 0, and 2 of them set it",
			"the tune repeats to row 1, and Timer A runs on R8 when its last row has" +
				" played: the wrap resumes with the timer running from the pass before"}},
		{"with a start pending", repeat([]ymxs.Row{slow(ymxs.R8, square),
			deferring(ymxs.R9, drum), remap, sets(ymxs.R9), {}}, 0),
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
	square := ymxs.RepeatingSource("square", []int{15, 0}, 0)
	drum := ymxs.OnceSource("drum", []int{8, 12, 15, 13})
	starts := on(ymxs.Struck(ymxs.Setting(ymxs.R8), square, ymxs.By4, 100))
	struck := on(ymxs.Struck(ymxs.Setting(ymxs.R8), drum, ymxs.By4, 100))
	for _, change := range []ymxs.Row{on(ymxs.Bend(ymxs.By4, 90)),
		on(ymxs.Remap(ymxs.Mapping{})), recuts(0, 0)} {
		lines(t, "before the first start", check.Writing(tune([]ymxs.Row{change}, 50)), nil)
		lines(t, "after a stop", check.Writing(tune([]ymxs.Row{starts, on(ymxs.Stop{}),
			change}, 50)), nil)
		lines(t, "after its source has run out by the reckoning", check.Writing(tune(
			[]ymxs.Row{struck, {}, change}, 50)), nil)
	}
}

// Rule 1(d): a change at the repeat row with no prescaler, no count and the
// timer's reset clear leaves the effect running from the pass before, so its
// line is reported, where a change with any of them there writes the timer
// (SPEC.md 6.3 step 5). The tunes are those of the Java tree's CheckTest.
func TestAChangeAtTheRepeatRowLeavesTheWrapToTheRule(t *testing.T) {
	square := ymxs.RepeatingSource("square", []int{15, 0}, 0)
	starts := on(ymxs.Struck(ymxs.Setting(ymxs.R8), square, ymxs.By4, 100))
	wraps := []string{"the tune repeats to row 1, and Timer A runs on R8 when its last row" +
		" has played: the wrap resumes with the timer running from the pass before"}
	by10 := ymxs.By10
	for _, one := range []struct {
		named  string
		change ymxs.Change
		said   []string
	}{
		{"a change of the mapping", ymxs.Remap(ymxs.Mapping{}), wraps},
		{"a change of the cut", ymxs.Recut(ymxs.Cut{First: 1, Last: 1}), wraps},
		{"a change of the place's reset alone", ymxs.Change{PlaceReset: true}, wraps},
		{"a change of the timer's reset alone", ymxs.Change{TimerReset: true}, nil},
		{"a bend", ymxs.Bend(ymxs.By4, 90), nil},
		{"a change of the prescaler alone", ymxs.Change{Prescaler: &by10}, nil},
	} {
		lines(t, one.named, check.Writing(ymxs.Tune{Rate: 50, Table: ymxs.Repeating(
			[]ymxs.Row{starts, on(one.change)}, 1)}), one.said)
	}
}

// remapped is a tune of 12 rows with errors in remaps on Timers A, B and D:
// several targets and connections on each timer, a connection started at
// two rows, a remap before a later start, and equal mappings at several
// rows.
func remapped(t *testing.T) ymxs.Tune {
	t.Helper()
	lo := ymxs.RepeatingSource("lo", []int{3, 20}, 0)
	hi := ymxs.RepeatingSource("hi", []int{40, 5}, 0)
	tone := ymxs.Pair{Name: "tone", Table: ymxs.Repeating([]ymxs.Two{{First: 300,
		Second: 16}, {First: 10, Second: 2}}, 0)}
	note := ymxs.Triple{Name: "note", Table: ymxs.Repeating([]ymxs.Three{{First: 1,
		Second: 1, Third: 12}, {First: 1, Second: 1, Third: 20}}, 0)}
	envelope := ymxs.Pair{Name: "env", Table: ymxs.Repeating([]ymxs.Two{{First: 255}}, 0)}
	up := volume(15)
	up.Name = "up"
	for k := range up.Entries {
		up.Entries[k] += 20
	}
	v15, big := volume(15), wide("big", 15)
	start := func(target ymxs.Target, source ymxs.Source) ymxs.Start {
		start, err := ymxs.Starting(target, source, false, ymxs.Every(ymxs.By50, 60, true,
			true, ymxs.Mapping{}, ymxs.Whole(source)))
		if err != nil {
			t.Fatal(err)
		}
		return start
	}
	remap := func(parts ...ymxs.Part) ymxs.Change {
		return ymxs.Remap(ymxs.Mapped(parts...))
	}
	r8, r10 := ymxs.Setting(ymxs.R8), ymxs.Setting(ymxs.R10)
	i := ymxs.Identity{}
	plan := map[ymxs.Timer]map[int]ymxs.Operation{
		ymxs.TimerA: {0: start(r8, lo), 1: remap(up), 2: start(ymxs.SetTone{}, tone),
			3: remap(up), 5: remap(up), 6: remap(i, v15), 8: remap(up)},
		ymxs.TimerB: {0: start(ymxs.SetVoice{Voice: ymxs.VoiceB}, note),
			4: remap(i, i, v15), 7: start(r8, hi), 8: remap(big), 9: remap(i, i, v15),
			11: remap(big)},
		ymxs.TimerD: {0: start(r10, lo), 1: start(r8, lo), 2: ymxs.Remap(ymxs.Mapping{}),
			3: remap(up), 4: start(r10, lo), 5: remap(v15),
			6: start(ymxs.SetEnvelope{}, envelope), 7: remap(up), 10: remap(v15)},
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
// row: the part counts once a target, then each connection once, under the
// row of its first start, in source-row and value order (SPEC.md 1.12). A
// tune check reads each mapping once a timer, and its lines are those of
// Mapping called for the change alone; Row, without the tune, reports none.
func TestRemapsOnThreeTimersReadEveryTargetAndConnectionOnTheirTimer(t *testing.T) {
	key := func(row, value, last int, target string) string {
		return fmt.Sprintf("a source on %s whose row %d is %d, and a key is 0 to %d",
			target, row, value, last)
	}
	parts := func(n int, target string, reads int) string {
		return fmt.Sprintf("a mapping of %d parts on %s, which reads %d", n, target, reads)
	}
	toneA := parts(1, "setToneA", 2)
	envelope := parts(1, "setEnvelope", 2)
	a0 := "Timer A: start of row 0: " + key(1, 20, 15, "setR8")
	d0 := "Timer D: start of row 0: " + key(1, 20, 15, "setR10")
	d1 := "Timer D: start of row 1: " + key(1, 20, 15, "setR8")
	b0 := "Timer B: start of row 0: " + key(1, 20, 15, "setVoiceB")
	b7 := "Timer B: start of row 7: value 0 of row 0 maps to 40 on setR8, and the target" +
		" is 0 to 31"
	tune := remapped(t)
	lines(t, "remaps on three timers", check.Tune(tune), []string{
		"row 1: Timer A: " + toneA,
		"row 1: " + a0,
		"row 2: Timer A: a source on setToneA whose row 0 is 300, and the target is 0 to 255",
		"row 2: Timer A: a source on setToneA whose row 0 is 16, and the target is 0 to 15",
		"row 3: Timer A: " + toneA,
		"row 3: " + a0,
		"row 3: Timer D: " + envelope,
		"row 3: " + d0,
		"row 3: " + d1,
		"row 4: Timer B: " + parts(3, "setR8", 1),
		"row 4: " + b0,
		"row 5: Timer A: " + toneA,
		"row 5: " + a0,
		"row 5: Timer D: " + envelope,
		"row 5: " + d0,
		"row 5: " + d1,
		"row 6: Timer A: " + parts(2, "setR8", 1),
		"row 6: Timer A: start of row 2: value 0 of row 0 maps to 300 on setToneA, and the" +
			" target is 0 to 255",
		"row 6: Timer A: start of row 2: " + key(0, 16, 15, "setToneA"),
		"row 7: Timer B: a source on setR8 whose row 0 is 40, and the target is 0 to 31",
		"row 7: Timer D: " + envelope,
		"row 7: " + d0,
		"row 7: " + d1,
		"row 8: Timer A: " + toneA,
		"row 8: " + a0,
		"row 8: Timer B: " + parts(1, "setVoiceB", 3),
		"row 8: " + b7,
		"row 9: Timer B: " + parts(3, "setR8", 1),
		"row 9: " + b0,
		"row 10: Timer D: " + envelope,
		"row 10: " + d0,
		"row 10: " + d1,
		"row 11: Timer B: " + parts(1, "setVoiceB", 3),
		"row 11: " + b7,
	})
	var alone []string
	for at, row := range ymxs.Rows(tune) {
		for _, one := range ymxs.Operations(row) {
			said := check.Operation(one.Operation)
			if change, ok := one.Operation.(ymxs.Change); ok && change.Mapping != nil {
				said = check.Mapping(tune, one.Timer, *change.Mapping)
				without := ymxs.Row{Operations: map[ymxs.Timer]ymxs.Operation{one.Timer: change}}
				if len(check.Operation(change))+len(check.Row(without)) != 0 {
					t.Errorf("the change at row %d reports a line without the tune", at)
				}
			}
			for _, line := range said {
				alone = append(alone, fmt.Sprintf("row %d: Timer %s: %s", at, one.Timer, line))
			}
		}
	}
	lines(t, "Operation and Mapping of each operation", alone, check.Tune(tune))
}

// Mapping reads the starts on the timer it is called for, a timer outside A
// to D among them.
func TestMappingReadsTheTimerItIsCalledFor(t *testing.T) {
	timer := ymxs.Timer(5)
	rows := []ymxs.Row{{Operations: map[ymxs.Timer]ymxs.Operation{timer: ymxs.Start{
		Connection: ymxs.OneConnection{Target: ymxs.Setting(ymxs.R8),
			Source: ymxs.RepeatingSource("q", []int{20}, 0)}}}}}
	lines(t, "a change of the mapping on Timer 5", check.Mapping(tune(rows, 50), timer,
		ymxs.Mapped(volume(15))), []string{
		"start of row 0: a source on setR8 whose row 0 is 20, and a key is 0 to 15"})
}

// ------------------------------- the values a timer keeps, SPEC.md 1.7

// bare is a start on Timer A of the source on setR8 with the fields of the
// change.
func bare(source ymxs.Single, change ymxs.Change) ymxs.Row {
	return on(ymxs.Start{Connection: ymxs.OneConnection{Target: ymxs.Setting(ymxs.R8),
		Source: source}, Change: change})
}

// A start without a prescaler or a count has the one its timer keeps after
// its row, and where the timer keeps none it is an error: the prescaler
// line, then the count line, then the count of the start where it has one.
// A check reads the values a timer keeps in row order from row 0, so a
// change after the start is too late (SPEC.md 1.11, 1.12 item 2.4.2.1). The
// lines are those of the Java tree's CheckTest.
func TestAStartOfNoPrescalerOrNoCountWhereTheTimerKeepsNoneIsAnError(t *testing.T) {
	square := ymxs.RepeatingSource("square", []int{15, 0}, 0)
	other := ymxs.RepeatingSource("other", []int{12, 0}, 0)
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
		on(ymxs.Struck(ymxs.Setting(ymxs.R8), square, ymxs.By4, 100)), on(ymxs.Stop{}),
		bare(other, resets)), nil)
}

// A change sets one field at least or one reset: one of no field and no
// reset is an error, and one of a reset alone restarts the source (SPEC.md
// 1.11).
func TestAChangeOfNoFieldAndNoResetIsAnError(t *testing.T) {
	starts := on(ymxs.Struck(ymxs.Setting(ymxs.R8),
		ymxs.RepeatingSource("square", []int{15, 0}, 0), ymxs.By4, 100))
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
	square := ymxs.RepeatingSource("square", []int{15, 0}, 0)
	starts := on(ymxs.Struck(ymxs.Setting(ymxs.R8), square, ymxs.By4, 100))
	rate := "row 1: Timer A: a rate of 614400 ticks a second: a 68000 at 8 MHz enters an" +
		" interrupt and leaves it in 64 cycles, so 125000 a second is every cycle it has"
	by4, one := ymxs.By4, 1
	count := on(ymxs.Change{Count: &one})
	of := func(rows ...ymxs.Row) []string {
		return check.Tune(tune(rows, 50))
	}
	lines(t, "a change of the count alone, then a change of the mapping alone",
		of(starts, count, on(ymxs.Remap(ymxs.Mapping{}))), []string{rate})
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
	through := on(ymxs.Remap(ymxs.Mapped(volume(15))))
	start := bare(keys, ymxs.Retune(ymxs.By4, 100, true, true))
	lines(t, "a start after a change of the mapping", check.Tune(tune([]ymxs.Row{through,
		start}, 50)), []string{"row 0: Timer A: start of row 1: " + key,
		"row 1: Timer A: " + key})
	lines(t, "a start after a change of the mapping to the identity", check.Tune(tune(
		[]ymxs.Row{through, on(ymxs.Remap(ymxs.Mapping{})), start}, 50)), []string{
		"row 0: Timer A: start of row 2: " + key})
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
func cut(source ymxs.Single, under ymxs.Cut, by ymxs.Prescaler, count int) ymxs.Row {
	return on(ymxs.Start{
		Connection: ymxs.OneConnection{Target: ymxs.Setting(ymxs.R8), Source: source},
		Change:     ymxs.Every(by, count, true, true, ymxs.Mapping{}, under)})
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
	square := ymxs.RepeatingSource("square", []int{15, 0}, 0)
	longer := ymxs.RepeatingSource("longer", []int{15, 8, 0}, 0)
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
	square := cut(ymxs.RepeatingSource("square", []int{15, 0}, 0),
		ymxs.Cut{First: 0, Last: 1}, ymxs.By4, 100)
	longer := cut(ymxs.RepeatingSource("longer", []int{15, 8, 0}, 0),
		ymxs.Cut{First: 0, Last: 2}, ymxs.By4, 100)
	drum := cut(ymxs.OnceSource("drum", []int{8, 12, 15, 13}),
		ymxs.Cut{First: 0, Last: 3}, ymxs.By4, 100)
	lines(t, "a recut past one source", check.Tune(tune([]ymxs.Row{square, longer,
		recuts(1, 2), drum, square}, 50)), []string{
		"row 2: Timer A: start of row 0: the source has 2 rows and the cut ends at row 2"})
	lines(t, "a recut that ends before it begins", check.Tune(tune([]ymxs.Row{square,
		recuts(3, 2), longer}, 50)), []string{
		"row 1: Timer A: a cut of rows 3 to 2: a cut ends at or after the row it begins at",
		"row 1: Timer A: start of row 0: the source has 2 rows and the cut begins at row 3",
		"row 1: Timer A: start of row 0: the source has 2 rows and the cut ends at row 2",
		"row 1: Timer A: start of row 2: the source has 3 rows and the cut begins at row 3"})
	lines(t, "a recut on a timer of no start", check.Tune(tune([]ymxs.Row{recuts(4, 5)},
		50)), nil)
	lines(t, "Cut", check.Cut(tune([]ymxs.Row{square}, 50), ymxs.TimerA,
		ymxs.Cut{First: 0, Last: 2}), []string{
		"start of row 0: the source has 2 rows and the cut ends at row 2"})
}

// A change of the cut leaves the run of the effect, a pending start and the
// wrap of rule 1(d) as a change of the mapping does (SPEC.md 6.3).
func TestAChangeOfTheCutLeavesTheRunAsItWas(t *testing.T) {
	square := ymxs.RepeatingSource("square", []int{15, 0}, 0)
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
	wrap := ymxs.Tune{Title: "built", Writer: "check_test", Rate: 50,
		Table: ymxs.Repeating([]ymxs.Row{starts, recuts(1, 1)}, 1)}
	lines(t, "the wrap", check.Writing(wrap), []string{"the tune repeats to row 1, and" +
		" Timer A runs on R8 when its last row has played: the wrap resumes with the" +
		" timer running from the pass before"})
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
func copies(target ymxs.Target, mapping ymxs.Mapping, under ymxs.Cut) ymxs.Row {
	return on(ymxs.Copying(target, false, ymxs.Every(ymxs.By4, 100, true, true, mapping,
		under)))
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
	square := ymxs.RepeatingSource("square", []int{15, 0}, 0)
	frame := ymxs.CopyFromFrame{Target: ymxs.Setting(ymxs.R8)}
	struck := on(ymxs.Struck(ymxs.Setting(ymxs.R8), square, ymxs.By4, 100))
	built := tune([]ymxs.Row{setting(ymxs.R8, 12), copies(frame.Target, ymxs.Mapping{},
		ymxs.Cut{}), struck}, 50)
	sources := ymxs.Sources(built)
	if len(sources) != 1 || ymxs.ConnectionNumber(sources, frame) != 0 ||
		ymxs.ConnectionNumber(sources, ymxs.OneConnection{Target: ymxs.Setting(ymxs.R8),
			Source: square}) != 1 {
		t.Errorf("the sources are %v", sources)
	}
	if ymxs.ConnectionWhole(frame) != (ymxs.Cut{}) || !ymxs.ConnectionRepeats(frame) {
		t.Errorf("copy from frame is a source of one row that repeats")
	}
	lines(t, "a tune that copies from frame", check.Tune(built), nil)
}

// The rows set the registers copy from frame runs on, and rule 1 excludes
// them, at every row and at the wrap (rule 1(e)).
func TestTheRowsSetTheRegistersCopyFromFrameRunsOn(t *testing.T) {
	frame := copies(ymxs.Setting(ymxs.R8), ymxs.Mapping{}, ymxs.Cut{})
	twelve := setting(ymxs.R8, 12)
	lines(t, "copy from frame", check.Writing(tune([]ymxs.Row{twelve, frame, twelve,
		twelve}, 50)), nil)
	square := ymxs.RepeatingSource("square", []int{15, 0}, 0)
	struck := on(ymxs.Struck(ymxs.Setting(ymxs.R8), square, ymxs.By4, 100))
	lines(t, "a source on R8", check.Writing(tune([]ymxs.Row{twelve, struck, twelve,
		twelve}, 50)), []string{
		"rows 2 to 3: Timer A runs on R8 from row 1, and 2 of them set it",
		"the tune repeats to row 0, and Timer A runs on R8 when its last row has played:" +
			" the wrap resumes with the timer running from the pass before"})
}

// Rule 4: a start of copy from frame follows a row that sets each register
// its target writes, the start row or one before it; the lines come in the
// order of the target (SPEC.md 6.3 step 2(a)).
func TestAStartOfCopyFromFrameBeforeARowSetsItsRegisterIsSaid(t *testing.T) {
	voice := ymxs.SetVoice{Voice: ymxs.VoiceA}
	both := copies(voice, ymxs.Mapping{}, ymxs.Cut{})
	both.Registers = map[ymxs.Register]int{ymxs.R0: 200}
	before := "row 0: Timer A starts copy from frame on setVoiceA before a row sets "
	lines(t, "the start row sets R0", check.Writing(tune([]ymxs.Row{both}, 50)),
		[]string{before + "R1: its frame value is 0", before + "R8: its frame value is 0"})
	lines(t, "a row before sets R1 and R8", check.Writing(tune([]ymxs.Row{
		{Registers: map[ymxs.Register]int{ymxs.R1: 1, ymxs.R8: 15}}, both}, 50)), nil)
	unplaced := on(ymxs.Copying(ymxs.Setting(ymxs.R8), false, ymxs.Every(ymxs.By4, 100, true,
		false, ymxs.Mapping{}, ymxs.Cut{})))
	lines(t, "a start without the place's reset", check.Writing(tune([]ymxs.Row{unplaced},
		50)), []string{"row 0: Timer A starts copy from frame on setR8 before a row sets R8:" +
		" its frame value is 0"})
}

// Through a transformation a frame value is a key: a key above the last key
// and an entry above the most of the register are errors of the start and
// of a remap, reported at the row that sets the value, and a value outside
// its register is the error of its row alone (SPEC.md 1.11, 3.8.4).
func TestAFrameValueThroughATransformationIsAKey(t *testing.T) {
	half := ymxs.Transformation{Name: "half",
		Entries: []int{0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 40}}
	frame := copies(ymxs.Setting(ymxs.R8), ymxs.Mapped(half), ymxs.Cut{})
	lines(t, "a start through half", check.Tune(tune([]ymxs.Row{setting(ymxs.R8, 20), frame,
		setting(ymxs.R8, 15), setting(ymxs.R8, 40)}, 50)), []string{
		"row 1: Timer A: row 0 sets R8 to 20, which copy from frame on setR8 reads, and a" +
			" key is 0 to 15",
		"row 1: Timer A: row 2 sets R8 to 15, which maps to 40 on setR8, and the target" +
			" is 0 to 31",
		"row 3: R8 is 0 to 31, and this row sets it to 40"})
	lines(t, "a remap through half", check.Tune(tune([]ymxs.Row{setting(ymxs.R8, 20),
		copies(ymxs.Setting(ymxs.R8), ymxs.Mapping{}, ymxs.Cut{}),
		on(ymxs.Remap(ymxs.Mapped(half)))}, 50)), []string{
		"row 2: Timer A: start of row 1: row 0 sets R8 to 20, which copy from frame on" +
			" setR8 reads, and a key is 0 to 15"})
}

// Copy from frame is a source of one row: a cut of a start or a recut
// outside row 0 is an error (SPEC.md 1.11, 3.8.4).
func TestTheCutOfCopyFromFrameIsRow0(t *testing.T) {
	twelve := setting(ymxs.R8, 12)
	lines(t, "a cut of rows 0 to 1", check.Tune(tune([]ymxs.Row{twelve,
		copies(ymxs.Setting(ymxs.R8), ymxs.Mapping{}, ymxs.Cut{First: 0, Last: 1})}, 50)),
		[]string{"row 1: Timer A: the source has 1 rows and the cut ends at row 1"})
	square := ymxs.RepeatingSource("square", []int{15, 0}, 0)
	struck := on(ymxs.Struck(ymxs.Setting(ymxs.R8), square, ymxs.By4, 100))
	lines(t, "a recut of rows 1 to 1", check.Tune(tune([]ymxs.Row{twelve,
		copies(ymxs.Setting(ymxs.R8), ymxs.Mapping{}, ymxs.Cut{}), recuts(1, 1), struck},
		50)), []string{
		"row 2: Timer A: start of row 1: the source has 1 rows and the cut begins at row 1",
		"row 2: Timer A: start of row 1: the source has 1 rows and the cut ends at row 1"})
}

// Rule 1(f): a row that syncs a voice while an effect runs on a register of
// the voice's period at step 4 of its frame, copy from frame included,
// leaves the sync to the effect; the row that starts the effect is such a
// row, and a sync of another voice is within the rule (SPEC.md 3.9). The
// lines are those of the Java tree's CheckTest.
func TestASyncOfAVoiceAnEffectRunsOnIsLeftToTheEffect(t *testing.T) {
	sets := ymxs.Row{Registers: map[ymxs.Register]int{ymxs.R0: 100, ymxs.R1: 1}}
	tone := copies(ymxs.SetTone{Voice: ymxs.VoiceA}, ymxs.Mapping{}, ymxs.Cut{})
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
	sync := copies(ymxs.SyncTone{Voice: ymxs.VoiceA}, ymxs.Mapping{}, ymxs.Cut{})
	lines(t, "copy from frame on syncToneA", check.Writing(tune([]ymxs.Row{sets, sync, syncA},
		50)), []string{"row 2: Timer A runs on R0" + left})
}

// A sync length is 1 to 16 steps, and one outside that is an error of its row
// after the lines of its timers, in voice order; a voice left out has a sync
// length of 1, and a sync length without a sync is within every rule
// (SPEC.md 1.6, 1.11, 1.12). The lines are those of the Java tree's
// CheckTest.
func TestASyncLengthIsOneToSixteenSteps(t *testing.T) {
	top := ymxs.Row{Syncs: [3]bool{true, false, false}, SyncSteps: map[ymxs.Voice]int{
		ymxs.VoiceA: 16, ymxs.VoiceB: 1, ymxs.VoiceC: 2}}
	lines(t, "1, 2 and 16 steps", check.Tune(tune([]ymxs.Row{top}, 50)), nil)
	lines(t, "a sync length of a voice the row leaves alone",
		check.Writing(tune([]ymxs.Row{top, {}}, 50)), nil)
	if steps := ymxs.Steps(ymxs.Row{}, ymxs.VoiceB); steps != 1 {
		t.Errorf("a voice left out has a sync length of %d", steps)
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
}

// A target of a sync writes the registers of a tone target, and is
// numbered 25 to 27 (SPEC.md 3.1.2).
func TestTheTargetsOfASyncAre25To27(t *testing.T) {
	for _, voice := range ymxs.Voices {
		target, err := ymxs.TargetAt(25 + int(voice))
		if err != nil || target != (ymxs.SyncTone{Voice: voice}) ||
			ymxs.TargetName(target) != "syncTone"+voice.String() ||
			ymxs.TargetNumber(target) != 25+int(voice) ||
			fmt.Sprint(ymxs.TargetRegisters(target)) !=
				fmt.Sprint(ymxs.TargetRegisters(ymxs.SetTone{Voice: voice})) {
			t.Errorf("target %d is %v, %v", 25+int(voice), target, err)
		}
	}
	if _, err := ymxs.TargetAt(28); err == nil ||
		err.Error() != "no target 28: a tune reaches 0 to 27" {
		t.Errorf("target 28 reads %v", err)
	}
}
