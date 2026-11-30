package ymxs_test

import (
	"testing"

	"github.com/odipar/ymxs/go/ymxs"
)

// A start selects source n of the tune's list from 1 and copy from frame by
// 0; copy from frame is a source of one row that repeats (SPEC.md 1.9,
// 3.8.2), and a number outside 0 to the sources of the tune selects none.
func TestAStartSelectsASourceByItsNumber(t *testing.T) {
	once := ymxs.OnceSource("once", []int{1, 2, 3})
	tune := ymxs.Tune{Sources: []ymxs.Source{once}}
	if source, ok := ymxs.SourceAt(tune, 1); !ok || source.Name != "once" ||
		ymxs.SizeOf(tune, 1) != 3 || ymxs.RepeatsOf(tune, 1) {
		t.Errorf("source 1 is %v, %v, of %d rows", source, ok, ymxs.SizeOf(tune, 1))
	}
	if _, ok := ymxs.SourceAt(tune, ymxs.Frame); ok || ymxs.SizeOf(tune, ymxs.Frame) != 1 ||
		!ymxs.RepeatsOf(tune, ymxs.Frame) {
		t.Errorf("copy from frame is a source of the list, or of %d rows",
			ymxs.SizeOf(tune, ymxs.Frame))
	}
	for number, selects := range map[int]bool{-1: false, 0: true, 1: true, 2: false} {
		if ymxs.Selects(tune, number) != selects {
			t.Errorf("number %d selects %v", number, !selects)
		}
	}
	defer func() {
		if recover() == nil {
			t.Errorf("source 2 of a tune of one source is read")
		}
	}()
	ymxs.SourceAt(tune, 2)
}

// A start sets the target it has and a start without one leaves the target
// the timer keeps; a change sets the part of each register its mapping
// lists, and every other register keeps its part, the identity before the
// first frame (SPEC.md 1.7).
func TestATimerKeepsATargetAndAPartARegister(t *testing.T) {
	voice := ymxs.SetVoice{Voice: ymxs.VoiceA}
	rows := []ymxs.Row{
		{Operations: map[ymxs.Timer]ymxs.Operation{ymxs.TimerA: ymxs.Starting(1, voice,
			ymxs.By50, 60, true, true, false, map[ymxs.Register]int{ymxs.R0: 2}, ymxs.Cut{})}},
		{Operations: map[ymxs.Timer]ymxs.Operation{ymxs.TimerA: ymxs.Remap(
			map[ymxs.Register]int{ymxs.R8: 3})}},
		{Operations: map[ymxs.Timer]ymxs.Operation{ymxs.TimerA: ymxs.Start{Source: 1}}},
	}
	kept := ymxs.KeptAfter(rows)
	if kept[0][ymxs.TimerB].Target != nil || kept[0][ymxs.TimerB].Part(ymxs.R0) != 0 {
		t.Errorf("Timer B keeps %v", kept[0][ymxs.TimerB])
	}
	for at, want := range [][]int{{2, 0, 0}, {2, 0, 3}, {2, 0, 3}} {
		got := kept[at][ymxs.TimerA]
		if got.Target != voice || len(got.PartsOf(voice)) != 3 ||
			got.PartsOf(voice)[0] != want[0] || got.PartsOf(voice)[2] != want[2] {
			t.Errorf("after row %d Timer A keeps %v through %v, and the parts are %v", at,
				got.Target, got.PartsOf(voice), want)
		}
	}
	if *kept[2][ymxs.TimerA].Count != 60 {
		t.Errorf("a start without a count leaves the count, and it is %d",
			*kept[2][ymxs.TimerA].Count)
	}
}
