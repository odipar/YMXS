package ymxs_test

import (
	"reflect"
	"testing"

	"github.com/odipar/ymxs/go/ymxs"
)

// The cases of LeanTest: a field an operation sets to the value its timer
// keeps in every pass is left out, and the values every timer keeps after
// each row are those of the tune before (SPEC.md 1.7).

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
	return ymxs.Tune{Title: "a tune", Writer: "a test", Rate: 50,
		Sources: []ymxs.Source{leanSquare, leanFour}, Table: ymxs.Repeating(rows, repeat)}
}

// leanPasses is the rows of the first pass, then those of the loop.
func leanPasses(tune ymxs.Tune) []ymxs.Row {
	repeat, _ := tune.Table.Repeat()
	rows := append([]ymxs.Row{}, tune.Table.Rows...)
	return append(rows, tune.Table.Rows[repeat:]...)
}

// sameKept reports whether two timers keep the same values: the target,
// the prescaler, the count and the part of every register.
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
