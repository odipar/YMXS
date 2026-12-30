package ymxs_test

import (
	"reflect"
	"testing"

	"github.com/odipar/ymxs/go/ymxs"
)

// The cases of the Java LeanTest. Lean leaves out a field that its timer has
// already in every pass, and after each row the timers must keep the same
// values as before (SPEC.md 1.7).

var (
	leanSquare = ymxs.RepeatingSource("square", []int{12, 0}, 0)
	leanFour   = ymxs.RepeatingSource("four", []int{1, 2, 3, 4}, 0)
)

func leanStart(source int, on ymxs.Register, count int, cut ymxs.Cut,
	mapping map[ymxs.Register]int) ymxs.Start {
	return ymxs.Starting(source, ymxs.Setting(on), ymxs.By4, count, false, false, false,
		mapping, cut)
}

func leanRow(operation ymxs.Operation) ymxs.Row {
	return ymxs.Row{Operations: map[ymxs.Timer]ymxs.Operation{ymxs.TimerA: operation}}
}

func leanTune(repeat int, rows ...ymxs.Row) ymxs.Tune {
	return ymxs.Tune{Metadata: ymxs.Metadata{Title: "a tune", Writer: "a test"}, Rate: 50,
		Sources: []ymxs.Source{leanSquare, leanFour}, Table: ymxs.Repeating(rows, repeat)}
}

// leanPasses returns the rows of the first pass, and then those of the loop.
func leanPasses(tune ymxs.Tune) []ymxs.Row {
	repeat, _ := tune.Table.Repeat()
	rows := append([]ymxs.Row{}, tune.Table.Rows...)
	return append(rows, tune.Table.Rows[repeat:]...)
}

// sameKept reports whether two timers keep the same target, prescaler, count
// and parts.
func sameKept(a, b ymxs.Kept) bool {
	if a.Target != b.Target || (a.Prescaler == nil) != (b.Prescaler == nil) ||
		(a.Count == nil) != (b.Count == nil) {
		return false
	}
	if a.Prescaler != nil && *a.Prescaler != *b.Prescaler ||
		a.Count != nil && *a.Count != *b.Count {
		return false
	}
	for _, register := range ymxs.Registers {
		if a.Part(register) != b.Part(register) {
			return false
		}
	}
	return true
}

func TestTheValuesKeptAfterEveryRowAreThoseOfTheTune(t *testing.T) {
	full := leanTune(2,
		leanRow(leanStart(1, ymxs.R8, 100, ymxs.Whole(leanSquare), nil)),
		leanRow(ymxs.Retune(ymxs.By4, 100, false, false)),
		leanRow(ymxs.Retune(ymxs.By4, 90, false, false)),
		leanRow(leanStart(2, ymxs.R8, 90, ymxs.Whole(leanFour),
			map[ymxs.Register]int{ymxs.R8: 0})),
		leanRow(leanStart(2, ymxs.R9, 90, ymxs.Cut{First: 1, Last: 2}, nil)),
		leanRow(ymxs.Retune(ymxs.By10, 90, false, false)))
	lean := ymxs.Lean(full)
	want, got := ymxs.KeptAfter(leanPasses(full)), ymxs.KeptAfter(leanPasses(lean))
	for at := range want {
		if !sameKept(want[at][ymxs.TimerA], got[at][ymxs.TimerA]) {
			t.Errorf("row %d of the passes keeps %v, not %v", at, got[at][ymxs.TimerA],
				want[at][ymxs.TimerA])
		}
	}
	if len(lean.Table.Rows[1].Operations) != 0 {
		t.Errorf("a change of the values the timer keeps leaves the timer as it is: %v",
			lean.Table.Rows[1].Operations)
	}
	four := lean.Table.Rows[3].Operations[ymxs.TimerA].(ymxs.Start)
	if four.Target != ymxs.Setting(ymxs.R8) {
		t.Errorf("the loop reaches row 3 on the target R9 of row 4: %v", four.Target)
	}
	if four.Change.Prescaler != nil || four.Change.Count != nil ||
		len(four.Change.Mapping) != 0 || four.Change.Cut != nil {
		t.Errorf("the start at row 3 is %+v", four.Change)
	}
	moved := lean.Table.Rows[4].Operations[ymxs.TimerA].(ymxs.Start)
	if moved.Target != ymxs.Setting(ymxs.R9) || moved.Change.Cut == nil ||
		*moved.Change.Cut != (ymxs.Cut{First: 1, Last: 2}) {
		t.Errorf("the start at row 4 is %+v", moved)
	}
}

func TestAValueTheLoopEntersWithAnotherStays(t *testing.T) {
	lean := ymxs.Lean(leanTune(1,
		leanRow(leanStart(1, ymxs.R8, 100, ymxs.Whole(leanSquare), nil)),
		ymxs.Row{},
		leanRow(leanStart(1, ymxs.R8, 100, ymxs.Whole(leanSquare), nil)),
		leanRow(ymxs.Retune(ymxs.By4, 80, false, false))))
	again := lean.Table.Rows[2].Operations[ymxs.TimerA].(ymxs.Start)
	if again.Target != nil || again.Change.Prescaler != nil || again.Change.Count == nil ||
		*again.Change.Count != 100 {
		t.Errorf("the loop reaches row 2 at the count 80 of row 3: %+v", again)
	}
	bend := lean.Table.Rows[3].Operations[ymxs.TimerA].(ymxs.Change)
	if bend.Prescaler != nil || bend.Count == nil || *bend.Count != 80 {
		t.Errorf("the change at row 3 is %+v", bend)
	}
}

func TestAChangeAtTheRepeatRowKeepsItsRate(t *testing.T) {
	same := ymxs.Retune(ymxs.By4, 100, false, false)
	lean := ymxs.Lean(leanTune(2,
		leanRow(leanStart(1, ymxs.R8, 100, ymxs.Whole(leanSquare), nil)),
		ymxs.Row{},
		leanRow(same),
		ymxs.Row{}))
	if got := lean.Table.Rows[2].Operations[ymxs.TimerA]; !reflect.DeepEqual(got, same) {
		t.Errorf("rule 1(d) reads a change of the rate there: %+v", got)
	}
}

// leanDeferred returns a deferred start of the square, with the values of a
// full start.
func leanDeferred(count int, mapping map[ymxs.Register]int) ymxs.Start {
	return ymxs.Starting(1, ymxs.Setting(ymxs.R8), ymxs.By4, count, true, true, true,
		mapping, ymxs.Whole(leanSquare))
}

// The timer keeps the values of the deferred start, and the effect that still
// runs has those of the start before it (SPEC.md 3.5.5).
func TestAChangeAfterADeferredStartStays(t *testing.T) {
	count := ymxs.Retune(ymxs.By4, 50, false, false)
	mapping := ymxs.Remap(map[ymxs.Register]int{ymxs.R8: 1})
	tune := leanTune(0,
		leanRow(leanStart(2, ymxs.R8, 250, ymxs.Whole(leanFour), nil)),
		leanRow(leanDeferred(50, map[ymxs.Register]int{ymxs.R8: 1})),
		leanRow(count),
		leanRow(mapping),
		leanRow(ymxs.Stop{}),
		leanRow(leanStart(2, ymxs.R8, 50, ymxs.Whole(leanFour), nil)),
		leanRow(count))
	tune.Transformations = []ymxs.Transformation{{Name: "half",
		Entries: []int{0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7}}}
	tune.Table = ymxs.Once(tune.Table.Rows)
	rows := ymxs.Lean(tune).Table.Rows
	if got := rows[2].Operations[ymxs.TimerA]; !reflect.DeepEqual(got, count) {
		t.Errorf("the change of the count is %+v", got)
	}
	if got := rows[3].Operations[ymxs.TimerA]; !reflect.DeepEqual(got, mapping) {
		t.Errorf("the change of the mapping is %+v", got)
	}
	if got := rows[6].Operations; len(got) != 0 {
		t.Errorf("the start of row 5 is not deferred, so the timer keeps the values it"+
			" has: %+v", got)
	}
}

// The deferred start of the last row can wait in the loop too.
func TestAChangeInTheLoopAfterADeferredStartStays(t *testing.T) {
	same := ymxs.Retune(ymxs.By4, 50, false, false)
	lean := ymxs.Lean(leanTune(1,
		leanRow(leanStart(1, ymxs.R8, 50, ymxs.Whole(leanSquare), nil)),
		ymxs.Row{},
		leanRow(same),
		leanRow(ymxs.Retune(ymxs.By4, 60, false, false)),
		leanRow(leanDeferred(50, nil))))
	if got := lean.Table.Rows[2].Operations[ymxs.TimerA]; !reflect.DeepEqual(got, same) {
		t.Errorf("the loop reaches row 2 with the count 60 of row 3: %+v", got)
	}
}
