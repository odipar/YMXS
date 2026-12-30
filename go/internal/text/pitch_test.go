package text_test

import (
	"fmt"
	"reflect"
	"strings"
	"testing"

	"github.com/odipar/ymxs/go/internal/text"
	"github.com/odipar/ymxs/go/ymxs"
)

// sixteen is a tune of eight rows with both scales, three detunes and an
// effect on each pitch target. Its starts set a note, a detune, both or
// neither. A run of empty cells is as long as it can be, as a writer has it.
// The Java TextTest has the same tune.
const sixteen = `{"format":"ymxs","version":16,"tunes":[{"title":"pitches","composer":"",
	"writer":"t","rate":50,"rows":8,"repeat":0,
	"sources":[{"name":"triangle","repeat":0,"values":[0,1,2,1]},
	{"name":"buzzer","repeat":0,"values":[[0,8],[1,8],[2,8]]}],
	"transformations":[],
	"toneScale":{"period":268369920,"octave":512},
	"buzzerScale":{"period":2147483647,"octave":16384},
	"detunes":[{"name":"flat","entries":[0,0,0]},
	{"name":"down, up","entries":[-12,0,12]},
	{"name":"","entries":[-16383,-1,0]}],
	"registers":{"r7":[56,-7]},
	"timerA":{"source":[1,-7],"target":[31,-7],"prescaler":[4,-7],
	"count":[100,-2,90,-4],"timerReset":[1,-7],"placeReset":[1,-3,1,-3],
	"first":[-5,1,-2],"last":[-5,3,-2],"note":[700,-2,712,-1,16383,-2],
	"detune":[1,-3,2,3,-2],"stop":[-7,1]},
	"timerB":{"source":[-1,1,-2,1,1,1,-1],"target":[-1,32,-6],
	"prescaler":[-1,10,-6],"count":[-1,0,-6],"placeReset":[-2,1,-5],
	"note":[-1,0,-2,24,-3],"detune":[-1,1,-3,2,-2]},
	"timerC":{"source":[-2,1,-5],"target":[-2,33,-5],
	"prescaler":[-2,200,-5],"count":[255,-7],"timerReset":[-4,1,-3],
	"placeReset":[-4,1,-3],"first":[-4,1,-3],"last":[-4,3,-3],
	"note":[900,-3,901,-3],"detune":[-2,2,-5]},
	"timerD":{"source":[2,-7],"target":[34,-7],"prescaler":[50,-7],
	"count":[60,-2,61,-4],"timerReset":[1,-7],"placeReset":[1,-7],
	"note":[5000,-2,5100,-4],"detune":[2,-7],"stop":[-7,1]}}]}`

// The scales and the detunes come after the transformations, and note and
// detune between last and stop. A negative entry of a detune is one entry and
// no run (json.md 1.9, 3.9, 3.10, 6.1, 9.2).
func TestScalesDetunesAndPitchTargetsCrossTheForm(t *testing.T) {
	multi, err := text.Read(sixteen)
	if err != nil {
		t.Fatal(err)
	}
	tune := multi.Tunes[0]
	if tune.ToneScale == nil || *tune.ToneScale != (ymxs.Scale{Period: 268369920, Octave: 512}) ||
		tune.BuzzerScale == nil ||
		*tune.BuzzerScale != (ymxs.Scale{Period: 2147483647, Octave: 16384}) {
		t.Errorf("the scales read as %v and %v", tune.ToneScale, tune.BuzzerScale)
	}
	if !reflect.DeepEqual(tune.Detunes, []ymxs.Detune{{Name: "flat", Entries: []int{0, 0, 0}},
		{Name: "down, up", Entries: []int{-12, 0, 12}},
		{Name: "", Entries: []int{-16383, -1, 0}}}) {
		t.Errorf("the detunes read as %v", tune.Detunes)
	}
	const none = text.None
	for _, one := range []struct {
		row          int
		timer        ymxs.Timer
		target       ymxs.Target // nil for a start that leaves it out, and for a change
		note, detune int
	}{
		{0, ymxs.TimerA, ymxs.PitchTone{Voice: ymxs.VoiceA}, 700, 1},
		{0, ymxs.TimerC, nil, 900, none},
		{0, ymxs.TimerD, ymxs.PitchBuzzer{}, 5000, 2},
		{1, ymxs.TimerB, ymxs.PitchTone{Voice: ymxs.VoiceB}, 0, 1},
		{2, ymxs.TimerB, nil, none, none},
		{2, ymxs.TimerC, ymxs.PitchTone{Voice: ymxs.VoiceC}, none, 2},
		{3, ymxs.TimerA, nil, 712, none},
		{4, ymxs.TimerA, nil, none, 2},
		{4, ymxs.TimerB, nil, 24, none},
		{5, ymxs.TimerA, nil, 16383, 3},
		{5, ymxs.TimerB, nil, none, 2},
		{6, ymxs.TimerB, nil, none, none},
	} {
		operation := tune.Table.Rows[one.row].Operations[one.timer]
		change, _ := operation.(ymxs.Change)
		var target ymxs.Target
		if start, ok := operation.(ymxs.Start); ok {
			change, target = start.Change, start.Target
		}
		if target != one.target || valueOf(change.Note) != one.note ||
			valueOf(change.Detune) != one.detune {
			t.Errorf("row %d reads Timer %s as %#v", one.row, one.timer, operation)
		}
	}
	written := text.Write(multi)
	if squeezed(written) != squeezed(sixteen) {
		t.Errorf("the tune is written as\n%s", written)
	}
	if again, err := text.Read(written); err != nil || text.Write(again) != written {
		t.Errorf("the text reads back as %v, %v", again, err)
	}
	if !strings.Contains(written, `
      "transformations": [],
      "toneScale": {
        "period": 268369920,
        "octave": 512
      },
      "buzzerScale": {
        "period": 2147483647,
        "octave": 16384
      },
      "detunes": [
        {"name": "flat", "entries": [0,0,0]},
        {"name": "down, up", "entries": [-12,0,12]},
        {"name": "", "entries": [-16383,-1,0]}
      ],
      "registers": {
`) {
		t.Errorf("the scales and the detunes are written as\n%s", written)
	}
}

// valueOf returns the value of an optional field, or -1.
func valueOf(field *int) int {
	if field == nil {
		return text.None
	}
	return *field
}

// A multi is of version 16 where a tune has a scale, a detune, a note or a
// pitch target, and otherwise of version 15 (json.md 2.1). A file of version
// 16 without these reads as the same file of version 15.
func TestOnlyAMultiWithPitchesIsOfVersion16(t *testing.T) {
	multi, err := text.Read(fifteen)
	if err != nil {
		t.Fatal(err)
	}
	later, err := text.Read(with(t, fifteen, `"version":15`, `"version":16`))
	if err != nil || text.Write(later) != text.Write(multi) ||
		!strings.Contains(text.Write(multi), `"version": 15,`) ||
		text.VersionOf(multi) != text.OneColumn {
		t.Errorf("a multi without pitches is written as\n%s\n%v", text.Write(later), err)
	}
	plain := multi.Tunes[0]
	number := 1
	scale := ymxs.Scale{Period: 65536, Octave: 128}
	tone, buzzer, detunes := plain, plain, plain
	tone.ToneScale, buzzer.BuzzerScale = &scale, &scale
	detunes.Detunes = []ymxs.Detune{{Entries: []int{0}}}
	tunes := []ymxs.Tune{tone, buzzer, detunes}
	for _, operation := range []ymxs.Operation{ymxs.Change{Note: &number},
		ymxs.Change{Detune: &number}, ymxs.Start{Source: 1, Target: ymxs.PitchBuzzer{}}} {
		one := plain
		one.Table = ymxs.Once([]ymxs.Row{{Operations: map[ymxs.Timer]ymxs.Operation{
			ymxs.TimerD: operation}}})
		tunes = append(tunes, one)
	}
	for at, one := range tunes {
		both := ymxs.Multi{Tunes: []ymxs.Tune{plain, one}}
		if text.VersionOf(both) != text.Pitches ||
			!strings.Contains(text.Write(both), `"version": 16,`) {
			t.Errorf("tune %d of the list is written as\n%s", at, text.Write(both))
		}
	}
}

// A file before version 16 has no pitches. The keys of the scales and the
// detunes are skipped there, as each unknown key is. A column note or detune is
// an error of the form, after the columns for claims, and so is a target above
// 30 (json.md 2.2, 2.4, 7.1, 8.1).
func TestAFileBeforeVersion16HasNoPitches(t *testing.T) {
	const keys = `"toneScale":7,"buzzerScale":null,"detunes":{},"registers"`
	for _, said := range []string{seven, thirteen, with(t, thirteen, `"version":13`,
		`"version":14`), with(t, thirteen, `"version":13`, `"version":15`)} {
		plain, err := text.Read(said)
		if err != nil {
			t.Fatal(err)
		}
		skipped, err := text.Read(with(t, said, `"registers"`, keys))
		if err != nil || text.Write(skipped) != text.Write(plain) {
			t.Errorf("a file with the keys of version 16 reads as %v, %v", skipped, err)
		}
	}
	wrong(t, with(t, seven, `"deferred"`, `"detune":[1,1],"note":[1,1],"deferred"`),
		"timerA note, and version 7 has no notes")
	wrong(t, with(t, fourteen, `"version":14`, `"version":13`, `"stop"`, `"note":[-3],"stop"`),
		"timerA claim, and version 13 has no claims")
	for version := 13; version <= 15; version++ {
		said := with(t, thirteen, `"version":13`, fmt.Sprintf(`"version":%d`, version))
		for _, column := range []string{"note", "detune"} {
			wrong(t, with(t, said, `"stop"`, `"`+column+`":[-3],"stop"`), fmt.Sprintf(
				"timerA %s, and version %d has no %ss", column, version, column))
		}
		for _, target := range []int{31, 34, 35} {
			wrong(t, with(t, said, "[8,-1,-1]", fmt.Sprintf("[%d,-1,-1]", target)),
				fmt.Sprintf("target %d, and version %d reaches 0 to 30", target, version))
		}
	}
	wrong(t, with(t, sixteen, "[31,-7]", "[35,-7]"), "no target 35: a tune reaches 0 to 34")
}

// wrong checks that the text is an error with that line.
func wrong(t *testing.T, said, line string) {
	t.Helper()
	if _, err := text.Read(said); err == nil || err.Error() != line {
		t.Errorf("reports %v, and json.md 8.1 has %q", err, line)
	}
}

// Each error of the form in a scale, a detune, or a column of a note or a
// detune, in the order in which they are read: the tone scale, the buzzer
// scale, the detunes and then the registers (json.md 7.1, 8.1, 8.2). The lines
// are those of the Java TextTest.
func TestEachErrorOfAScaleOrADetuneIsItsLine(t *testing.T) {
	const tone = `{"period":268369920,"octave":512}`
	const buzzer = `{"period":2147483647,"octave":16384}`
	const pair = ", and this form requires a period and an octave"
	const whole = ", and this form requires a whole number"
	const array = ", and this form requires an array"
	for _, one := range []struct {
		pairs []string
		line  string
	}{
		{[]string{tone, "null"}, "toneScale is null" + pair},
		{[]string{tone, "[1,128]", buzzer, "2"}, "toneScale is an array" + pair},
		{[]string{buzzer, `"2"`, `"detunes":[`, `"detunes":2,"x":[`},
			`buzzerScale is "2"` + pair},
		{[]string{tone, "{}"}, "period is null" + whole},
		{[]string{buzzer, `{"octave":"x","period":1.5}`}, "period is 1.5" + whole},
		{[]string{`,"octave":512`, ""}, "octave is null" + whole},
		{[]string{"16384", `"x"`}, `octave is "x"` + whole},
		{[]string{`"detunes":[`, `"detunes":null,"x":[`, `"registers":{`, `"registers":3,"y":{`},
			"detunes is null" + array},
		{[]string{`"detunes":[`, `"detunes":{"name": "x"},"x":[`},
			`detunes is {"name":"x"}` + array},
		{[]string{`{"name":"flat","entries":[0,0,0]}`, "4"}, "entries is null" + array},
		{[]string{"[0,0,0]", "0"}, "entries is 0" + array},
		{[]string{`"down, up"`, "5", "[-12,0,12]", `["x"]`},
			"name is 5, and this form requires a text"},
		{[]string{"down, up", `a\nb`, "[-12,0,12]", "[-12,null,1.5]"},
			`a\nb at entry 1 is null` + whole},
		{[]string{`[5000,-2,5100,-4],"detune":[2,-7],"stop":[-7,1]`,
			`[1.5,-7],"detune":[1.5,-7],"stop":[2,-7]`}, "Timer D's note at row 0 is 1.5" + whole},
	} {
		wrong(t, with(t, sixteen, one.pairs...), one.line)
	}
	for column, cells := range map[string]string{"note": "[5000,-2,5100,-4]", "detune": "[2,-7]"} {
		key := `"` + column + `":`
		for to, line := range map[string]string{
			"1":          "Timer D's %s is 1, and this form requires a column",
			"[2,-6]":     "Timer D's %s is 7 values long, and the tune has 8 rows",
			`[2,-6,"x"]`: `Timer D's %s at row 7 is "x"` + whole,
			"[2,-6,0]":   "row 7 stops Timer D and sets %s, and a stop sets no field",
		} {
			wrong(t, with(t, sixteen, key+cells, key+to), fmt.Sprintf(line, column))
		}
	}
}

// --------------- the level part and the shape part, version 17

// seventeen is a tune of six rows with an effect on pitchToneA and one on
// pitchBuzzer. The rows set a level part, a shape part, both with the part of
// R8, and a part of 0. The Java TextTest has the same tune.
const seventeen = `{"format":"ymxs","version":17,"tunes":[{"title":"parts","composer":"",
	"writer":"t","rate":50,"rows":6,"repeat":0,
	"sources":[{"name":"triangle","repeat":0,"values":[0,1,2,1]},
	{"name":"buzzer","repeat":0,"values":[[0,0],[1,1],[2,0]]}],
	"transformations":[{"name":"half","entries":[0,0,1]},
	{"name":"shapes","entries":[8,10]}],
	"toneScale":{"period":268369920,"octave":512},
	"buzzerScale":{"period":2147483647,"octave":16384},
	"detunes":[{"name":"two","entries":[0,12]},
	{"name":"three","entries":[-1,0,1]}],
	"registers":{"r7":[56,-5]},
	"timerA":{"source":[1,-5],"target":[31,-5],"prescaler":[50,-5],
	"count":[60,-5],"timerReset":[1,-5],"placeReset":[1,-5],
	"mapping":{"r8":[-1,2,-4],"level":[1,1,0,-3],"shape":[-1,2,-2,0,-1]},
	"note":[700,-5],"detune":[1,-1,2,-3],"stop":[-5,1]},
	"timerD":{"source":[2,-5],"target":[34,-5],"prescaler":[50,-5],
	"count":[61,-5],"timerReset":[1,-5],"placeReset":[1,-5],
	"mapping":{"level":[-1,1,-4],"shape":[2,-5]},
	"note":[5000,-5],"detune":[2,-5],"stop":[-5,1]}}]}`

// The columns level and shape of mapping come after those of the registers. A
// row that sets only one of the two is a change (json.md 6.2, 6.7).
func TestTheLevelPartAndTheShapePartCrossTheForm(t *testing.T) {
	multi, err := text.Read(seventeen)
	if err != nil {
		t.Fatal(err)
	}
	const none = text.None
	for _, one := range []struct {
		row              int
		timer            ymxs.Timer
		r8, level, shape int
	}{
		{0, ymxs.TimerA, none, 1, none},
		{0, ymxs.TimerD, none, none, 2},
		{1, ymxs.TimerA, 2, 1, 2},
		{1, ymxs.TimerD, none, 1, none},
		{2, ymxs.TimerA, none, 0, none},
		{4, ymxs.TimerA, none, none, 0},
	} {
		operation := multi.Tunes[0].Table.Rows[one.row].Operations[one.timer]
		change, _ := operation.(ymxs.Change)
		if start, ok := operation.(ymxs.Start); ok {
			change = start.Change
		}
		r8, set := change.Mapping[ymxs.R8]
		if !set {
			r8 = none
		}
		if operation == nil || r8 != one.r8 || valueOf(change.LevelPart) != one.level ||
			valueOf(change.ShapePart) != one.shape {
			t.Errorf("row %d reads Timer %s as %#v", one.row, one.timer, operation)
		}
	}
	if operations := multi.Tunes[0].Table.Rows[3].Operations; len(operations) != 0 {
		t.Errorf("row 3 reads as %v", operations)
	}
	written := text.Write(multi)
	if squeezed(written) != squeezed(seventeen) {
		t.Errorf("the tune is written as\n%s", written)
	}
	if again, err := text.Read(written); err != nil || !reflect.DeepEqual(again, multi) ||
		text.Write(again) != written {
		t.Errorf("the text reads back as %v, %v", again, err)
	}
	if !strings.Contains(written, `
        "mapping": {
          "r8": [-1,2,-4],
          "level": [1,1,0,-3],
          "shape": [-1,2,-2,0,-1]
        },
`) {
		t.Errorf("the mapping is written as\n%s", written)
	}
}

// A multi is of version 17 where a row sets a level part or a shape part, also
// to 0, and otherwise of version 15 or 16 (json.md 2.1). A file of version 17
// without these reads as the same file of that version.
func TestOnlyAMultiWithALevelPartOrAShapePartIsOfVersion17(t *testing.T) {
	read := func(said string) ymxs.Multi {
		multi, err := text.Read(said)
		if err != nil {
			t.Fatal(err)
		}
		return multi
	}
	claims, pitches := read(fifteen), read(sixteen)
	if text.Write(read(with(t, fifteen, `"version":15`, `"version":17`))) != text.Write(claims) ||
		text.Write(read(with(t, sixteen, `"version":16`, `"version":17`))) !=
			text.Write(pitches) {
		t.Error("a file of version 17 without the two parts is written as another file")
	}
	alone := func(operation ymxs.Operation) ymxs.Tune {
		tune := claims.Tunes[0]
		tune.Table = ymxs.Once([]ymxs.Row{{Operations: map[ymxs.Timer]ymxs.Operation{
			ymxs.TimerD: operation}}})
		return tune
	}
	versionOf := func(tunes ...ymxs.Tune) int {
		return text.VersionOf(ymxs.Multi{Tunes: tunes})
	}
	mapped := alone(ymxs.Remap(map[ymxs.Register]int{ymxs.R8: 0}))
	if version := versionOf(mapped); version != text.OneColumn {
		t.Errorf("a multi with a part of a register is of version %d", version)
	}
	if version := versionOf(mapped, pitches.Tunes[0]); version != text.Pitches {
		t.Errorf("a multi with a pitch target too is of version %d", version)
	}
	identity := 0
	level, shape := ymxs.Change{LevelPart: &identity}, ymxs.Change{ShapePart: &identity}
	for _, one := range []ymxs.Operation{level, shape,
		ymxs.Start{Source: 1, Target: ymxs.Setting(ymxs.R8), Change: level},
		ymxs.Start{Source: 1, Target: ymxs.PitchBuzzer{}, Change: shape}} {
		multi := ymxs.Multi{Tunes: []ymxs.Tune{pitches.Tunes[0], alone(one), mapped}}
		if text.VersionOf(multi) != text.PitchParts ||
			!strings.Contains(text.Write(multi), `"version": 17,`) {
			t.Errorf("a multi with %#v is written as\n%s", one, text.Write(multi))
		}
	}
}

// Before version 17 level and shape are unknown columns of mapping. A reader
// skips them there, as each unknown key (json.md 2.2, 2.4).
func TestAFileBeforeVersion17HasNoLevelPartAndNoShapePart(t *testing.T) {
	const mapping = `"mapping":{"r8":[0,-2]},"stop"`
	const parts = `"mapping":{"level":7,"r8":[0,-2],"shape":{}},"stop"`
	for version := 13; version <= 17; version++ {
		said := with(t, thirteen, `"version":13`, fmt.Sprintf(`"version":%d`, version))
		plain, err := text.Read(with(t, said, `"stop"`, mapping))
		if err != nil {
			t.Fatal(err)
		}
		if version == 17 {
			wrong(t, with(t, said, `"stop"`, parts),
				"Timer A's mapping level is 7, and this form requires a column")
			continue
		}
		skipped, err := text.Read(with(t, said, `"stop"`, parts))
		if err != nil || !reflect.DeepEqual(skipped, plain) {
			t.Errorf("version %d reads the two parts as %v, %v", version, skipped, err)
		}
	}
}

// Each error of the form in a column level or shape. In a row they are read
// after the registers, and in this order (json.md 6.7, 7.1, 8.1). A
// transformation that the tune does not have is an error of the structure
// (json.md 8.3). The lines are those of the Java TextTest.
func TestEachErrorOfALevelPartOrAShapePartIsItsLine(t *testing.T) {
	const whole = ", and this form requires a whole number"
	for column, cells := range map[string]string{"level": "[1,1,0,-3]",
		"shape": "[-1,2,-2,0,-1]"} {
		key, named := `"`+column+`":`, "Timer A's mapping "+column
		for to, line := range map[string]string{
			"1":          named + " is 1, and this form requires a column",
			"[2,-4]":     named + " is 5 values long, and the tune has 6 rows",
			`[2,-4,"x"]`: named + ` at row 5 is "x"` + whole,
			"[2,-4,0]":   "row 5 stops Timer A and sets mapping, and a stop sets no field",
			"[1,-1,0,3,0,-1]": "tune 1: row 3: Timer A: a mapping through transformation 3, and" +
				" the tune has 2",
		} {
			wrong(t, with(t, seventeen, key+cells, key+to), line)
		}
	}
	const parts = `"r8":[-1,2,-4],"level":[1,1,0,-3],"shape":[-1,2,-2,0,-1]`
	const row = "Timer A's mapping %s at row 1 is 1.5" + whole
	wrong(t, with(t, seventeen, parts,
		`"shape":[-1,1.5,-4],"level":[-1,1.5,-4],"r8":[-1,1.5,-4]`), fmt.Sprintf(row, "r8"))
	wrong(t, with(t, seventeen, parts, `"shape":[-1,1.5,-4],"level":[-1,1.5,-4]`),
		fmt.Sprintf(row, "level"))
	wrong(t, with(t, seventeen, parts, `"shape":[-1,1.5,-4]`, `"note":[700,-5]`,
		`"note":[-1,1.5,-4]`), fmt.Sprintf(row, "shape"))
}
