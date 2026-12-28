package text

import (
	"encoding/json"
	"strings"
	"testing"

	"github.com/odipar/ymxs/go/ymxs"
)

// A row can set the note alone, the detune alone or both, without another
// field. That is a change, and not a row without an operation (json.md 6.2).
// This reads the tune without the check of the structure.
func TestANoteOrADetuneAloneIsAChange(t *testing.T) {
	decoder := json.NewDecoder(strings.NewReader(`{"title":"","composer":"","writer":"t",
		"rate":50,"rows":4,"repeat":0,"sources":[],"transformations":[],
		"timerA":{"note":[700,-1,712,-1],"detune":[-1,2,3,-1]}}`))
	decoder.UseNumber()
	tree, err := parse(decoder)
	if err != nil {
		t.Fatal(err)
	}
	tune, err := tuneOf(tree, Version)
	if err != nil {
		t.Fatal(err)
	}
	for at, want := range [][2]int{{700, None}, {None, 2}, {712, 3}} {
		change, ok := tune.Table.Rows[at].Operations[ymxs.TimerA].(ymxs.Change)
		note, detune := None, None
		if change.Note != nil {
			note = *change.Note
		}
		if change.Detune != nil {
			detune = *change.Detune
		}
		if !ok || [2]int{note, detune} != want || change.Prescaler != nil ||
			change.Count != nil || change.Mapping != nil || change.Cut != nil ||
			change.TimerReset || change.PlaceReset {
			t.Errorf("row %d reads as %+v", at, tune.Table.Rows[at].Operations)
		}
	}
	if operations := tune.Table.Rows[3].Operations; len(operations) != 0 {
		t.Errorf("a row of -1 in both columns reads as %v", operations)
	}
}
