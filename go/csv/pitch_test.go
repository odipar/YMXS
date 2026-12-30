package csv_test

import (
	"fmt"
	"reflect"
	"regexp"
	"strings"
	"testing"

	"github.com/odipar/ymxs/go/csv"
	"github.com/odipar/ymxs/go/internal/text"
	"github.com/odipar/ymxs/go/ymxs"
)

// sixteen is a tune of eight rows with both scales, three detunes and an
// effect on each pitch target. The Java CsvTest has the same tables.
const sixteen = `### multi
format,version,tunes
ymxs,16,1

### tune
title,composer,writer,rate,rows,repeat
pitches,,t,50,8,0

### source
name,repeat
triangle,0

### value
row,value
0,0
1,1
2,2
3,1

### source
name,repeat
buzzer,0

### value
row,value1,value2
0,0,8
1,1,8
2,2,8

### scale
target,period,octave
tone,268369920,512
buzzer,2147483647,16384

### detune
name
flat

### step
level,step
0,0
1,0
2,0

### detune
name
"down, up"

### step
level,step
0,-12
1,0
2,12

### detune
name
""

### step
level,step
0,-16383
1,-1
2,0

### registers
row,r0,r1,r2,r3,r4,r5,r6,r7,r8,r9,r10,r11,r12,r13
0,,,,,,,,56,,,,,,

### timerA
row,source,target,prescaler,count,timerReset,placeReset,deferred,mapping,first,last,note,detune,stop
0,1,31,4,100,1,1,,,,,700,1,
3,,,,90,,,,,,,712,,
4,,,,,,1,,,,,,2,
5,,,,,,,,,1,3,16383,3,
7,,,,,,,,,,,,,1

### timerB
row,source,target,prescaler,count,timerReset,placeReset,deferred,mapping,first,last,note,detune,stop
1,1,32,10,0,,,,,,,0,1,
2,,,,,,1,,,,,,,
4,1,,,,,,,,,,24,,
5,1,,,,,,,,,,,2,
6,1,,,,,,,,,,,,

### timerC
row,source,target,prescaler,count,timerReset,placeReset,deferred,mapping,first,last,note,detune,stop
0,,,,255,,,,,,,900,,
2,1,33,200,,,,,,,,,2,
4,,,,,1,1,,,1,3,901,,

### timerD
row,source,target,prescaler,count,timerReset,placeReset,deferred,mapping,first,last,note,detune,stop
0,2,34,50,60,1,1,,,,,5000,2,
3,,,,61,,,,,,,5100,,
7,,,,,,,,,,,,,1
`

// with returns the tables with each pair replaced once, and fails where the
// tables do not have it.
func with(t *testing.T, said string, pairs ...string) string {
	t.Helper()
	for at := 0; at < len(pairs); at += 2 {
		if !strings.Contains(said, pairs[at]) {
			t.Fatalf("the tables have no %q", pairs[at])
		}
		said = strings.Replace(said, pairs[at], pairs[at+1], 1)
	}
	return said
}

// wrong checks that the tables are an error with that line.
func wrong(t *testing.T, said, line string) {
	t.Helper()
	if _, err := csv.Read(said); err == nil || err.Error() != line {
		t.Errorf("reports %v, and csv.md 5.1 has %q", err, line)
	}
}

// readBack returns the multi of the tables.
func readBack(t *testing.T, said string) ymxs.Multi {
	t.Helper()
	multi, err := csv.Read(said)
	if err != nil {
		t.Fatal(err)
	}
	return multi
}

// writes returns the tables of the multi.
func writes(t *testing.T, multi ymxs.Multi) string {
	t.Helper()
	said, err := csv.Write(multi)
	if err != nil {
		t.Fatal(err)
	}
	return said
}

// The scales of a tune are in one block after the transformations. A detune is
// a detune block and a step block after it. note and detune are columns of a
// timer, between last and stop (csv.md 3.1, 3.9, 3.13 to 3.15).
func TestScalesDetunesAndPitchTargetsCrossTheTables(t *testing.T) {
	multi := readBack(t, sixteen)
	if said := writes(t, multi); said != sixteen {
		t.Errorf("the tables are written as\n%s", said)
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
	json := text.Write(multi)
	read, err := text.Read(json)
	if err != nil {
		t.Fatal(err)
	}
	if again := text.Write(readBack(t, writes(t, read))); again != json {
		t.Errorf("JSON to CSV and back is\n%s", again)
	}
	if text.Write(readBack(t, saved(sixteen))) != json {
		t.Error("the file that a spreadsheet has saved is another tune")
	}
}

// A timer has the column note where a row sets a note, and the column detune
// where a row sets a detune. Each is alone in the block of the other timer
// here, and claimRestore is after stop (csv.md 3.9, 6.2).
func TestANoteOrADetuneIsAColumnWhereARowSetsIt(t *testing.T) {
	tune := readBack(t, sixteen).Tunes[0]
	tune.BuzzerScale = nil
	nine, five, first := 9, 5, 1
	tune.Table = ymxs.Repeating([]ymxs.Row{{Claims: [4]bool{false, true, false, false},
		Operations: map[ymxs.Timer]ymxs.Operation{
			ymxs.TimerA: ymxs.Starting(1, ymxs.PitchTone{Voice: ymxs.VoiceA}, ymxs.By4, 0, true,
				true, false, nil, ymxs.Cut{First: 0, Last: 1}),
			ymxs.TimerB: ymxs.Change{Count: &nine, Note: &five},
			ymxs.TimerC: ymxs.Change{Count: &nine, Detune: &first},
		}}}, 0)
	said := writes(t, ymxs.Multi{Tunes: []ymxs.Tune{tune}})
	const columns = "row,source,target,prescaler,count,timerReset,placeReset,deferred," +
		"mapping,first,last,"
	for _, block := range []string{
		"### scale\ntarget,period,octave\ntone,268369920,512\n\n",
		"### timerA\n" + columns + "stop\n0,1,31,4,0,1,1,,,0,1,\n",
		"### timerB\n" + columns + "note,stop,claimRestore\n0,,,,9,,,,,,,5,,1\n",
		"### timerC\n" + columns + "detune,stop\n0,,,,9,,,,,,,1,\n",
	} {
		if !strings.Contains(said, block) {
			t.Errorf("the tables have no %q:\n%s", block, said)
		}
	}
}

// The blocks of a tune are in any order, as long as a step is after its
// detune. A second step block continues the same detune, and a second scale
// block has the other scale. The level cell is for people (csv.md 1.8, 3.2, 3.13
// to 3.15).
func TestTheBlocksOfScalesAndDetunesAreInAnyOrder(t *testing.T) {
	blocks := sixteen[strings.Index(sixteen, "### scale"):strings.Index(sixteen,
		"### registers")]
	other := with(t, blocks, "tone,268369920,512\nbuzzer,2147483647,16384\n",
		"buzzer,2147483647,16384\n\n### scale\noctave,period,x,target\n"+
			"512,268369920,7,tone\n",
		"0,-12\n1,0\n2,12\n", "7,-12\n\n### step\nstep\n0\n+12\n")
	if said := writes(t, readBack(t, with(t, sixteen, blocks, "")+"\n"+other)); said != sixteen {
		t.Errorf("the blocks in another order read as\n%s", said)
	}
	empty := with(t, sixteen, "### scale\n",
		"### scale\ntarget,period,octave\n\n### scale\n")
	if said := writes(t, readBack(t, empty)); said != sixteen {
		t.Errorf("a scale block without rows reads as\n%s", said)
	}
	wrong(t, with(t, sixteen, "### detune\nname\nflat\n\n", ""),
		"tune 1 opens steps before any detune")
}

// A multi without pitches is of version 15 (json.md 2.1). A file before version
// 16 has none, and the blocks scale, detune and step are unknown there. A
// column note or detune is an error of the form, after the columns for claims,
// and so is a target above 30 (csv.md 3.10, 5.1).
func TestAFileBeforeVersion16HasNoPitches(t *testing.T) {
	plain := writes(t, readBack(t, thirteen))
	if !strings.HasPrefix(plain, "### multi\nformat,version,tunes\nymxs,15,1\n") {
		t.Errorf("a multi without pitches is written as\n%s", plain)
	}
	if said := writes(t, readBack(t, with(t, plain, "ymxs,15,1", "ymxs,16,1"))); said != plain {
		t.Errorf("the same file of version 16 is written as\n%s", said)
	}
	scale := sixteen[strings.Index(sixteen, "### scale"):strings.Index(sixteen, "### detune")]
	const flat = "### detune\nname\nflat\n\n"
	for _, version := range []int{3, 6, 7, 12, 13, 14, 15} {
		said := with(t, sixteen, "ymxs,16,1", fmt.Sprintf("ymxs,%d,1", version))
		for block, in := range map[string]string{
			"scale": said, "detune": with(t, said, scale, ""),
			"step": with(t, said, scale, "", flat, ""),
		} {
			wrong(t, in, fmt.Sprintf("tune 1 opens a \"### %s\" table, which this form does"+
				" not have", block))
		}
	}
	const stop = "last,stop\n"
	for _, version := range []int{13, 14, 15} {
		said := with(t, thirteen, "ymxs,13,1", fmt.Sprintf("ymxs,%d,1", version))
		wrong(t, with(t, said, stop, "last,detune,note\n"),
			fmt.Sprintf("timerA note, and version %d has no notes", version))
		wrong(t, with(t, said, stop, "last,detune\n"),
			fmt.Sprintf("timerA detune, and version %d has no detunes", version))
		for _, target := range []int{31, 34, 35} {
			wrong(t, with(t, said, "0,1,8,50", fmt.Sprintf("0,1,%d,50", target)),
				fmt.Sprintf("target %d, and version %d reaches 0 to 30", target, version))
		}
	}
	wrong(t, with(t, thirteen, stop, "last,note,claim\n"),
		"timerA claim, and version 13 has no claims")
	for _, target := range []string{"35", "-1"} {
		wrong(t, with(t, sixteen, "0,1,31,4", "0,1,"+target+",4"),
			"no target "+target+": a tune reaches 0 to 34")
	}
}

// Each error of the form in a scale, a detune, or a cell of a note or a detune.
// A line of a scale is read in the order target, period, octave (csv.md 4.1,
// 5.1, 5.2). The lines are those of the Java CsvTest.
func TestEachErrorOfAScaleOrADetuneIsItsLine(t *testing.T) {
	const either = ", and this form requires tone or buzzer"
	const whole = ", and this form requires a whole number"
	const tone = "tone,268369920,512\n"
	const buzzer = "buzzer,2147483647,16384\n"
	const flat = "### detune\nname\nflat\n"
	for _, one := range []struct{ from, to, line string }{
		{tone, "noise,x,512\n", `target is "noise"` + either},
		{tone, " " + tone, `target is " tone"` + either},
		{"target,period,octave", "voice,period,octave", `target is ""` + either},
		{buzzer, "tone,x,512\n", "tune 1 sets the tone scale twice"},
		{flat, "### scale\ntarget,period,octave\n" + buzzer + "\n" + flat,
			"tune 1 sets the buzzer scale twice"},
		{tone, "tone,x,y\n", `period is "x"` + whole},
		{tone, "tone,268369920,1.5\n", `octave is "1.5"` + whole},
		{tone, "tone,268369920\n", `octave is ""` + whole},
		{"name\nflat\n", "name\n",
			"tune 1 opens a detune with 0 rows, and one row opens it"},
		{"name\nflat\n", "name\nflat\nsharp\n",
			"tune 1 opens a detune with 2 rows, and one row opens it"},
		{"1,-1\n2,0\n", "1,\n2,0\n", `step is ""` + whole},
		{"1,-1\n2,0\n", "1,-\n2,0\n", `step is "-"` + whole},
		{",5000,2,\n", ",C4,x,\n", `note is "C4"` + whole},
		{",5000,2,\n", ",5000,x,2\n", `detune is "x"` + whole},
	} {
		wrong(t, with(t, sixteen, one.from, one.to), one.line)
	}
	last := regexp.MustCompile(`7,{13}1\n$`)
	for column, line := range map[string]string{"note": "7,,,,,,,,,,,0,,1\n",
		"detune": "7,,,,,,,,,,,,1,1\n"} {
		wrong(t, last.ReplaceAllString(sixteen, line), "row 7 stops Timer D and sets "+column+
			", and a stop sets no field")
	}
}

// A detune of the empty name is a row with one empty cell, which is written as
// "" (csv.md 2.1, 2.5). A name with a line feed in it cannot be written (csv.md
// 5.4).
func TestADetuneNameIsWrittenAsATransformationNameIs(t *testing.T) {
	if !strings.Contains(sixteen, "### detune\nname\n\"\"\n\n### step\n") {
		t.Error("the tables have no detune of the empty name")
	}
	multi := readBack(t, sixteen)
	multi.Tunes[0].Detunes[1].Name = "two\nlines"
	if _, err := csv.Write(multi); err == nil || err.Error() != "a value with a line feed or a"+
		" carriage return in it, which this form cannot write: two\\nlines" {
		t.Errorf("a detune of a name of two lines is written with %v", err)
	}
}

// --------------- the level part and the shape part, version 17

// seventeen is a tune of six rows with an effect on pitchToneA and one on
// pitchBuzzer. The rows set a level part, a shape part, both with the part of
// R8, and a part of 0. The Java CsvTest has the same tables.
const seventeen = `### multi
format,version,tunes
ymxs,17,1

### tune
title,composer,writer,rate,rows,repeat
parts,,t,50,6,0

### source
name,repeat
triangle,0

### value
row,value
0,0
1,1
2,2
3,1

### source
name,repeat
buzzer,0

### value
row,value1,value2
0,0,0
1,1,1
2,2,0

### transformation
name
half

### entry
key,entry
0,0
1,0
2,1

### transformation
name
shapes

### entry
key,entry
0,8
1,10

### scale
target,period,octave
tone,268369920,512
buzzer,2147483647,16384

### detune
name
two

### step
level,step
0,0
1,12

### detune
name
three

### step
level,step
0,-1
1,0
2,1

### registers
row,r0,r1,r2,r3,r4,r5,r6,r7,r8,r9,r10,r11,r12,r13
0,,,,,,,,56,,,,,,

### timerA
row,source,target,prescaler,count,timerReset,placeReset,deferred,mapping,first,last,note,detune,stop
0,1,31,50,60,1,1,,level:1,,,700,1,
1,,,,,,,,r8:2 level:1 shape:2,,,,,
2,,,,,,,,level:0,,,,2,
4,,,,,,,,shape:0,,,,,
5,,,,,,,,,,,,,1

### timerD
row,source,target,prescaler,count,timerReset,placeReset,deferred,mapping,first,last,note,detune,stop
0,2,34,50,61,1,1,,shape:2,,,5000,2,
1,,,,,,,,level:1,,,,,
5,,,,,,,,,,,,,1
`

// The pairs level:k and shape:k come after those of the registers. A line with
// only one of the two is a change. A reader allows the pairs in any order
// (csv.md 3.10, 6.3).
func TestTheLevelPartAndTheShapePartCrossTheTables(t *testing.T) {
	multi := readBack(t, seventeen)
	if said := writes(t, multi); said != seventeen {
		t.Errorf("the tables are written as\n%s", said)
	}
	rows := multi.Tunes[0].Table.Rows
	of := func(number int) *int { return &number }
	for _, one := range []struct {
		row   int
		timer ymxs.Timer
		want  ymxs.Change
	}{
		{1, ymxs.TimerA, ymxs.Change{Mapping: map[ymxs.Register]int{ymxs.R8: 2},
			LevelPart: of(1), ShapePart: of(2)}},
		{1, ymxs.TimerD, ymxs.Change{LevelPart: of(1)}},
		{2, ymxs.TimerA, ymxs.Change{LevelPart: of(0), Detune: of(2)}},
		{4, ymxs.TimerA, ymxs.Change{ShapePart: of(0)}},
	} {
		if said := rows[one.row].Operations[one.timer]; !reflect.DeepEqual(said, one.want) {
			t.Errorf("row %d reads Timer %s as %#v", one.row, one.timer, said)
		}
	}
	json := text.Write(multi)
	read, err := text.Read(json)
	if err != nil {
		t.Fatal(err)
	}
	if !reflect.DeepEqual(read, multi) || writes(t, read) != seventeen {
		t.Errorf("the tune crosses to JSON as\n%s", json)
	}
	for named, said := range map[string]string{"a spreadsheet has saved the file": saved(seventeen),
		"the pairs are in another order": with(t, seventeen, "r8:2 level:1 shape:2",
			" shape:+2  level:1\tr8:2 ")} {
		if !reflect.DeepEqual(readBack(t, said), multi) {
			t.Errorf("%s, and it is another tune", named)
		}
	}
	if said := writes(t, readBack(t, with(t, sixteen, "ymxs,16,1", "ymxs,17,1"))); said != sixteen {
		t.Errorf("a file of version 17 without the two parts is written as\n%s", said)
	}
}

// Before version 17 a pair is rN:k, and level:k and shape:k are errors (csv.md
// 3.10, 5.1).
func TestAFileBeforeVersion17HasNoLevelPartAndNoShapePart(t *testing.T) {
	for version := 13; version <= 16; version++ {
		for _, cell := range []string{"level:0", "shape:0", "r8:0 level:0"} {
			wrong(t, with(t, thirteen, "ymxs,13,1", fmt.Sprintf("ymxs,%d,1", version),
				"1,,,,61,,,,,,,", "1,,,,61,,,,"+cell+",,,"),
				`mapping is "`+cell+`", and this form requires pairs rN:k`)
		}
	}
}

// Each error of the form in a cell with one of the two parts (csv.md 3.10,
// 5.1). A transformation that the tune does not have is an error of the
// structure (csv.md 5.3). The lines are those of the Java CsvTest.
func TestEachErrorOfALevelPartOrAShapePartIsItsLine(t *testing.T) {
	const mapped = "r8:2 level:1 shape:2"
	for _, cell := range []string{" ", "level", "level:", "level:x", "Level:1", "levels:1",
		"shape", "shape:1.5", "r8:2 shape", "r14:1", "note:1", ":1", "level:1:2"} {
		wrong(t, with(t, seventeen, mapped, `"`+cell+`"`), `mapping is "`+cell+
			`", and this form requires pairs rN:k, level:k or shape:k`)
	}
	for _, name := range []string{"r8", "level", "shape"} {
		cell := mapped + " " + name + ":0"
		wrong(t, with(t, seventeen, mapped, cell), `mapping is "`+cell+`", and it sets `+name+
			" twice")
	}
	wrong(t, with(t, seventeen, "5,,,,,,,,,,,,,1\n\n", "5,,,,,,,,shape:0,,,,,1\n\n"),
		"row 5 stops Timer A and sets mapping, and a stop sets no field")
	const most = ", and the tune has 2"
	wrong(t, with(t, seventeen, mapped, "level:3 shape:-1"),
		"tune 1: row 1: Timer A: a mapping through transformation 3"+most+
			"\ntune 1: row 1: Timer A: a mapping through transformation -1"+most)
}
