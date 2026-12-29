package ymxs

import (
	"math"
	"reflect"
	"testing"
)

// TestPeriods compares every entry of a few scales with the curve, and their
// sum with that of the Java function (PitchTest.periods).
func TestPeriods(t *testing.T) {
	for _, one := range []struct {
		scale Scale
		sum   int
	}{
		{Scale{Period: 268369920, Octave: 128}, 1742851929},
		{Scale{Period: 250478592, Octave: 512}, 392114824},
		{Scale{Period: 268402687, Octave: 2048}, 1706162516},
		{Scale{Period: 2147483647, Octave: 16384}, 584237537},
		{Scale{Period: 1, Octave: 256}, 0},
	} {
		periods := Periods(one.scale, LastNote+1)
		sum := 0
		for k, period := range periods {
			sum = (31*sum + period) & 0x7FFFFFFF
			curve := float64(one.scale.Period) / 65536 *
				math.Pow(2, -float64(k)/float64(one.scale.Octave))
			if math.Abs(float64(period)-curve) > 0.8 {
				t.Fatalf("entry %d of %v is %d, and the curve is at %.3f", k, one.scale,
					period, curve)
			}
		}
		if sum != one.sum {
			t.Errorf("the entries of %v have the sum %d, not %d", one.scale, sum, one.sum)
		}
		if short := Periods(one.scale, 100); !reflect.DeepEqual(short, periods[:100]) {
			t.Errorf("the first 100 entries of %v are other ones alone", one.scale)
		}
	}
}

// TestPitchTargets checks the width, the limits and the registers of the pitch
// targets.
func TestPitchTargets(t *testing.T) {
	for number, want := range map[int]struct {
		name      string
		mosts     []int
		registers []Register
	}{
		31: {"pitchToneA", []int{15}, []Register{R0, R1}},
		32: {"pitchToneB", []int{15}, []Register{R2, R3}},
		33: {"pitchToneC", []int{15}, []Register{R4, R5}},
		34: {"pitchBuzzer", []int{15, 15}, []Register{R11, R12, R13}},
	} {
		target, err := TargetAt(number)
		if err != nil {
			t.Fatal(err)
		}
		if TargetNumber(target) != number || TargetName(target) != want.name ||
			!reflect.DeepEqual(TargetMosts(target), want.mosts) ||
			TargetColumns(target) != len(want.mosts) ||
			!reflect.DeepEqual(TargetRegisters(target), want.registers) || !IsPitch(target) {
			t.Errorf("target %d is %v", number, target)
		}
	}
	if IsPitch(SetTone{}) || IsPitch(nil) {
		t.Error("setToneA is a pitch target")
	}
}

// TestPitchFields follows the note and the detune of a timer through a start,
// two changes and a stop, and leaves out the ones that it has already.
func TestPitchFields(t *testing.T) {
	number := func(value int) *int { return &value }
	fast := By4
	start := Start{Source: 1, Target: PitchTone{Voice: VoiceB}, Change: Change{
		Prescaler: &fast, Count: number(100), Note: number(700), Detune: number(2),
		PlaceReset: true}}
	rows := []Row{
		{Operations: map[Timer]Operation{TimerA: start}},
		{Operations: map[Timer]Operation{TimerA: Change{Note: number(710), Detune: number(2)}}},
		{Operations: map[Timer]Operation{TimerA: Change{Note: number(710), Detune: number(2)}}},
		{Operations: map[Timer]Operation{TimerA: Stop{}}},
	}
	tune := Tune{Rate: 50, Sources: []Source{{Name: "triangle", Table: Repeating(
		[][]int{{0}, {1}, {2}, {1}}, 0)}}, ToneScale: &Scale{Period: 250478592, Octave: 512},
		Detunes: []Detune{{Name: "flat", Entries: []int{0, 0, 0}},
			{Name: "up", Entries: []int{0, 20, 40}}},
		Table: Repeating(rows, 0)}
	kept := KeptAfter(rows)[3][TimerA]
	if *kept.Note != 710 || *kept.Detune != 2 {
		t.Errorf("the timer keeps note %d and detune %d", *kept.Note, *kept.Detune)
	}
	lean := Lean(tune).Table.Rows
	if one := lean[1].Operations[TimerA].(Change); *one.Note != 710 || one.Detune != nil {
		t.Errorf("row 1 has %v", one)
	}
	if one, ok := lean[2].Operations[TimerA]; ok {
		t.Errorf("row 2 changes a field that the timer has already: %v", one)
	}
	if !Pitches(tune) || Pitches(Tune{Table: Once([]Row{rows[3]})}) ||
		!Pitches(Tune{Table: Once([]Row{rows[1]})}) {
		t.Error("only a tune with a pitch target, a scale, a detune or a note has pitches")
	}
}

// TestPitchParts follows the level part and the shape part of a timer through a
// start, three changes and a stop, and leaves out the ones that it has already.
// Both are the identity before a row sets them.
func TestPitchParts(t *testing.T) {
	number := func(value int) *int { return &value }
	fast := By4
	start := Start{Source: 1, Target: PitchBuzzer{}, Change: Change{Prescaler: &fast,
		Count: number(100), Note: number(700), Detune: number(1), LevelPart: number(0),
		ShapePart: number(2), PlaceReset: true}}
	var rows []Row
	for _, one := range []Operation{start, Change{LevelPart: number(1)},
		Change{LevelPart: number(1), ShapePart: number(2)}, Change{LevelPart: number(0)},
		Stop{}} {
		rows = append(rows, Row{Operations: map[Timer]Operation{TimerA: one}})
	}
	tune := Tune{Rate: 50, Sources: []Source{{Name: "buzzer", Table: Repeating(
		[][]int{{0, 1}}, 0)}}, Transformations: []Transformation{
		{Name: "down", Entries: []int{2, 1, 0}}, {Name: "other", Entries: []int{8, 10}}},
		BuzzerScale: &Scale{Period: 15654912, Octave: 512},
		Detunes:     []Detune{{Name: "up", Entries: []int{0, 20, 40}}},
		Table:       Repeating(rows, 0)}
	var levels, shapes []int
	for _, kept := range KeptAfter(rows) {
		levels = append(levels, LevelOf(tune, kept[TimerA], []int{0, 1}))
		shapes = append(shapes, ShapeOf(tune, kept[TimerA], []int{0, 1}))
	}
	if !reflect.DeepEqual(levels, []int{0, 2, 2, 0, 0}) {
		t.Errorf("level 0 is %v through the parts 0, 1, 1, 0 and 0", levels)
	}
	if !reflect.DeepEqual(shapes, []int{10, 10, 10, 10, 10}) {
		t.Errorf("shape 1 is %v through part 2", shapes)
	}
	if shape := ShapeOf(tune, KeptNone, []int{0, 1}); shape != 1 {
		t.Errorf("shape 1 is %d before a row sets a part", shape)
	}
	lean := Lean(tune).Table.Rows
	if one := lean[0].Operations[TimerA].(Start).Change; one.LevelPart != nil ||
		PartOf(one.ShapePart) != 2 {
		t.Errorf("row 0 has %v", one)
	}
	for _, at := range []int{1, 3} {
		if !reflect.DeepEqual(lean[at].Operations, rows[at].Operations) {
			t.Errorf("row %d has %v", at, lean[at].Operations)
		}
	}
	if one, ok := lean[2].Operations[TimerA]; ok {
		t.Errorf("row 2 sets two parts that the timer has already: %v", one)
	}
	zero, note := Tune{Table: Once(rows[3:4])}, Tune{Table: Once([]Row{{
		Operations: map[Timer]Operation{TimerA: Change{Note: number(710)}}}})}
	if !MapsPitches(tune) || !MapsPitches(zero) || !Pitches(zero) || MapsPitches(note) {
		t.Error("only a tune with a level part or a shape part, also of 0, maps pitches")
	}
}
