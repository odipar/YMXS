package text_test

import (
	"fmt"
	"maps"
	"os"
	"path/filepath"
	"reflect"
	"regexp"
	"strconv"
	"strings"
	"testing"

	"github.com/odipar/ymxs/go/check"
	"github.com/odipar/ymxs/go/text"
	"github.com/odipar/ymxs/go/ymxs"
)

func read(t *testing.T, named string) string {
	t.Helper()
	said, err := os.ReadFile("../../doc/tunes/" + named + ".json")
	if err != nil {
		t.Fatal(err)
	}
	return string(said)
}

// A tune written as text and read back is the text it was, for every file of
// doc/tunes: the mapping loses no part of a tune, and the layout is one text.
func TestTheTextATuneWasWrittenAsReadsBackToThatText(t *testing.T) {
	files, err := filepath.Glob("../../doc/tunes/*.json")
	if err != nil {
		t.Fatal(err)
	}
	if len(files) < 4 {
		t.Fatalf("only %d tunes read; the check is asleep", len(files))
	}
	for _, file := range files {
		said, err := os.ReadFile(file)
		if err != nil {
			t.Fatal(err)
		}
		multi, err := text.Read(string(said))
		if err != nil {
			t.Fatalf("%s: %v", file, err)
		}
		if back := text.Write(multi); back != string(said) {
			t.Errorf("%s: the text moved: %d characters in, %d out", file, len(said),
				len(back))
		}
	}
}

// example is the tune of json.md 10, the example as the document has it.
func example(t *testing.T) string {
	t.Helper()
	said, err := os.ReadFile("../../doc/json.md")
	if err != nil {
		t.Fatal(err)
	}
	found := regexp.MustCompile("(?s)\\*\\*10\\.1\\*\\*.*?```json\n(.*?)```").
		FindStringSubmatch(string(said))
	if found == nil {
		t.Fatal("json.md has no example under 10.1")
	}
	return found[1]
}

// The example of json.md 10 is the text this writes for it: version 15, an
// empty transformations array, a column a field some row sets, the mapping an
// object of one key a line, the cut of the whole table of its source after
// the mapping, and the stop last.
func TestTheExampleOfTheDocumentIsTheTextThisWrites(t *testing.T) {
	said := example(t)
	for _, each := range []string{`"version": 15,`, `"transformations": [],`,
		"\"mapping\": {\n          \"r8\": [0,-3]\n        },",
		`"first": [0,-3],`, `"last": [1,-3],`, `"stop": [-3,1]`} {
		if !strings.Contains(said, each) {
			t.Fatalf("the example has no %s", each)
		}
	}
	multi, err := text.Read(said)
	if err != nil {
		t.Fatal(err)
	}
	if back := text.Write(multi); back != said {
		t.Errorf("the example moved:\n%s", back)
	}
}

// volume is the transformation Vn of SPEC.md 3.6.5: 16 entries, entry k is
// k × n divided by 15, for the keys 0 to 15.
func volume(n int) ymxs.Transformation {
	entries := make([]int, 16)
	for k := range entries {
		entries[k] = k * n / 15
	}
	return ymxs.Transformation{Name: fmt.Sprintf("V%02d", n), Entries: entries}
}

// on is a row that leaves the registers as they are, and the operation on
// Timer A.
func on(operation ymxs.Operation) ymxs.Row {
	return ymxs.Row{Registers: map[ymxs.Register]int{},
		Operations: map[ymxs.Timer]ymxs.Operation{ymxs.TimerA: operation}}
}

// fade is a note on setVoiceA, the timer keeping the identity for every
// register, then two changes of the part of its volume, R8 through V05 then
// V10, then a stop: the fade of SPEC.md 3.6.5. Its sources and its
// transformations are lists of the tune, V05 transformation 1 and V10
// transformation 2.
func fade() ymxs.Tune {
	note := ymxs.Source{Name: "a note", Table: ymxs.Repeating([][]int{{163, 2, 15},
		{142, 12, 12}}, 0)}
	start := ymxs.Starting(1, ymxs.SetVoice{Voice: ymxs.VoiceA}, ymxs.By50, 60, true, true,
		false, nil, ymxs.Cut{First: 0, Last: 1})
	rows := []ymxs.Row{
		{Registers: map[ymxs.Register]int{ymxs.R7: 56},
			Operations: map[ymxs.Timer]ymxs.Operation{ymxs.TimerA: start}},
		on(ymxs.Remap(map[ymxs.Register]int{ymxs.R8: 1})),
		on(ymxs.Remap(map[ymxs.Register]int{ymxs.R8: 2})),
		on(ymxs.Stop{}),
	}
	return ymxs.Tune{Title: "a fade", Writer: "by hand", Rate: 50,
		Sources:         []ymxs.Source{note},
		Transformations: []ymxs.Transformation{volume(5), volume(10)},
		Table:           ymxs.Repeating(rows, 0)}
}

// faded is the mapping object of the fade as this writes it: the part of R8
// at each change of the mapping, and -1 at the start and at the stop.
const faded = "\"mapping\": {\n          \"r8\": [-1,1,2,-1]\n        },\n"

// A tune through transformations is written as json.md 3.7, 6.7 and 9.3
// define: the transformations in the order of the tune's list, name then
// entries; the mapping an object of a column a register some row sets a part
// of, one key a line, -1 where a row leaves the part. It reads back to the
// text it was.
func TestATuneThroughTransformationsIsWrittenAsTheFormDefines(t *testing.T) {
	said := text.Write(ymxs.NewMulti(fade()))
	for _, each := range []string{
		"      \"transformations\": [\n        {\"name\": \"V05\", \"entries\": " +
			"[0,0,0,1,1,1,2,2,2,3,3,3,4,4,4,5]},\n",
		"        {\"name\": \"V10\", \"entries\": [0,0,1,2,2,3,4,4,5,6,6,7,8,8,9,10]}\n" +
			"      ],\n      \"registers\": {",
		"        \"placeReset\": [1,-3],\n        " + faded +
			"        \"first\": [0,-3],\n        \"last\": [1,-3],\n" +
			"        \"stop\": [-3,1]\n",
		"        \"source\": [1,-3],\n        \"target\": [17,-3],\n",
		"        \"prescaler\": [50,-3],\n",
	} {
		if !strings.Contains(said, each) {
			t.Errorf("the text has no %q:\n%s", each, said)
		}
	}
	multi, err := text.Read(said)
	if err != nil {
		t.Fatal(err)
	}
	if back := text.Write(multi); back != said {
		t.Errorf("the tune moved:\n%s", back)
	}
	tune := multi.Tunes[0]
	change, ok := tune.Table.Rows[1].Operations[ymxs.TimerA].(ymxs.Change)
	if !ok || !maps.Equal(change.Mapping, map[ymxs.Register]int{ymxs.R8: 1}) {
		t.Errorf("row 1 reads as %#v", tune.Table.Rows[1].Operations[ymxs.TimerA])
	}
	if len(tune.Transformations) != 2 ||
		!ymxs.TransformationEqual(tune.Transformations[0], volume(5)) {
		t.Errorf("the transformations read as %v", tune.Transformations)
	}
	start := tune.Table.Rows[0].Operations[ymxs.TimerA].(ymxs.Start)
	if start.Source != 1 || start.Target != (ymxs.SetVoice{Voice: ymxs.VoiceA}) ||
		len(start.Change.Mapping) != 0 {
		t.Errorf("row 0 reads as %#v", start)
	}
}

// The entries of a transformation are 20 values a line, each line after
// the first at the indent of depth 6 (json.md 9.6): 256 entries are 13
// lines, the last of 16 values. They read back to the text they were.
func TestTheEntriesOfATransformationAre20ValuesALine(t *testing.T) {
	tune := fade()
	levels := ymxs.Transformation{Name: "levels", Entries: make([]int, 256)}
	for k := range levels.Entries {
		levels.Entries[k] = k / 16
	}
	tune.Transformations[0] = levels
	said := text.Write(ymxs.NewMulti(tune))
	first := "        {\"name\": \"levels\", \"entries\": [0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0," +
		"1,1,1,1,\n            1,1,1,1,1,1,1,1,1,1,1,1,2,2,2,2,2,2,2,2,\n"
	last := "\n            " + strings.Repeat("15,", 15) + "15]},\n"
	from, to := strings.Index(said, first), strings.Index(said, last)
	if from < 0 || to < from {
		t.Fatalf("the entries are not 20 a line:\n%s", said)
	}
	if lines := strings.Count(said[from:to+len(last)], "\n"); lines != 13 {
		t.Errorf("256 entries are %d lines:\n%s", lines, said)
	}
	multi, err := text.Read(said)
	if err != nil {
		t.Fatal(err)
	}
	if back := text.Write(multi); back != said {
		t.Errorf("the tune moved:\n%s", back)
	}
}

// The mapping object of a fade of sixteen changes of the part of R8 through
// V15 to V00 over 21 rows is one key a line, and its column one line of 18
// elements, the four rows after the last change one run (json.md 1.9, 9.3,
// 9.6).
func TestTheMappingOfAFadeIsOneKeyALine(t *testing.T) {
	tune := fade()
	rows := []ymxs.Row{tune.Table.Rows[0]}
	for n := 1; n <= 16; n++ {
		rows = append(rows, on(ymxs.Remap(map[ymxs.Register]int{ymxs.R8: n})))
	}
	for len(rows) < 20 {
		rows = append(rows, ymxs.NewRow(map[ymxs.Register]int{}))
	}
	rows = append(rows, on(ymxs.Stop{}))
	tune.Transformations = nil
	for n := 15; n >= 0; n-- {
		tune.Transformations = append(tune.Transformations, volume(n))
	}
	tune.Table = ymxs.Once(rows)
	said := text.Write(ymxs.NewMulti(tune))
	mapping := "\"mapping\": {\n          \"r8\": [-1,1,2,3,4,5,6,7,8,9,10,11,12,13,14,15," +
		"16,-4]\n        },\n"
	if !strings.Contains(said, mapping) {
		t.Errorf("the text has no %q:\n%s", mapping, said)
	}
	multi, err := text.Read(said)
	if err != nil {
		t.Fatal(err)
	}
	if back := text.Write(multi); back != said {
		t.Errorf("the tune moved:\n%s", back)
	}
}

// A reader reads a transformation of any number of entries, 0 included,
// and a count outside 1 to 256 is an error of the structure: the line the
// check reports after the reading, under the number of the transformation
// (json.md 3.7, SPEC.md 1.11, 1.12 item 2.3).
func TestAReaderReadsATransformationOfAnyNumberOfEntries(t *testing.T) {
	for _, e := range []int{0, 16, 256, 257} {
		tune := fade()
		zeros := ymxs.Transformation{Name: "zeros", Entries: make([]int, e)}
		tune.Transformations[0] = zeros
		multi, err := text.Read(text.Write(ymxs.NewMulti(tune)))
		if len(multi.Tunes) != 1 {
			t.Fatalf("%d entries report %v", e, err)
		}
		if read := multi.Tunes[0].Transformations[0]; !ymxs.TransformationEqual(read,
			zeros) {
			t.Errorf("%d entries read as %d", e, len(read.Entries))
		}
		want := ""
		if e == 0 || e == 257 {
			want = fmt.Sprintf("tune 1: transformation 1, zeros: the transformation has"+
				" %d entries, and a transformation has 1 to 256", e)
		}
		said := ""
		if err != nil {
			said = err.Error()
		}
		if said != want {
			t.Errorf("%d entries report %q, and SPEC.md 1.11 reads %q", e, said, want)
		}
	}
}

// The numbers of the transformations in a file are its order (json.md 3.8),
// and the list of the tune is that order: a file whose transformations come
// in another order than the rows first map through them reads into a tune
// of that list, and is written back as it reads.
func TestTheTransformationsOfAFileAreTheListOfTheTune(t *testing.T) {
	said := text.Write(ymxs.NewMulti(fade()))
	five := regexp.MustCompile(`(?s)        \{"name": "V05".*?\]\},\n`).FindString(said)
	ten := regexp.MustCompile(`(?s)        \{"name": "V10".*?\]\}\n`).FindString(said)
	if five == "" || ten == "" {
		t.Fatal("the fade has V05 and V10")
	}
	swapped := strings.Replace(said, five+ten, strings.TrimSuffix(ten, "\n")+",\n"+
		strings.TrimSuffix(five, ",\n")+"\n", 1)
	swapped = strings.Replace(swapped, `"r8": [-1,1,2,-1]`, `"r8": [-1,2,1,-1]`, 1)
	if swapped == said {
		t.Fatal("the swap moved no line")
	}
	multi, err := text.Read(swapped)
	if err != nil {
		t.Fatal(err)
	}
	if back := text.Write(multi); back != swapped {
		t.Errorf("the file read as another tune:\n%s", back)
	}
	if names := multi.Tunes[0].Transformations; names[0].Name != "V10" ||
		names[1].Name != "V05" {
		t.Errorf("the transformations read as %v", names)
	}
}

// A part of the identity is a part a row sets, written 0 in the column of
// its register and read back as 0 (json.md 6.7).
func TestAPartOfTheIdentityIsWritten0(t *testing.T) {
	tune := fade()
	tune.Table.Rows[1] = on(ymxs.Remap(map[ymxs.Register]int{ymxs.R8: ymxs.Identity}))
	said := text.Write(ymxs.NewMulti(tune))
	if !strings.Contains(said, `"r8": [-1,0,2,-1]`) {
		t.Fatalf("the part of the identity is not 0:\n%s", said)
	}
	multi, err := text.Read(said)
	if err != nil {
		t.Fatal(err)
	}
	mapping := multi.Tunes[0].Table.Rows[1].Operations[ymxs.TimerA].(ymxs.Change).Mapping
	if !maps.Equal(mapping, map[ymxs.Register]int{ymxs.R8: ymxs.Identity}) {
		t.Errorf("0 reads as %v", mapping)
	}
}

// A byte order mark at the start of a file is skipped (json.md 1.3), one
// mark alone.
func TestAByteOrderMarkAtTheStartIsSkipped(t *testing.T) {
	want, err := text.Read(three)
	if err != nil {
		t.Fatal(err)
	}
	if got, err := text.Read("\uFEFF" + three); err != nil || !reflect.DeepEqual(got, want) {
		t.Errorf("the marked text reads as %v, %v", got, err)
	}
	all, err := text.ReadAll("\uFEFF" + three)
	if err != nil || len(all) != 1 || !reflect.DeepEqual(all[0], want) {
		t.Errorf("the marked text reads as %v, %v", all, err)
	}
	if _, err := text.Read("\uFEFF\uFEFF" + three); err == nil {
		t.Error("a text of two marks reads as a multi")
	}
}

func TestATextThatIsNotThisFormIsRefused(t *testing.T) {
	for _, said := range []string{"", "nope", "{}", `{"format":"nope","version":1}`,
		`{"format":"ymxs","version":2,"tunes":[]}`} {
		if _, err := text.Read(said); err == nil {
			t.Errorf("%q reads as a multi", said)
		}
	}
}

// three is a file of version 3, one value a row and R8 its target.
const three = `{"format":"ymxs","version":3,"tunes":[{"title":"","composer":"",
		"writer":"t","rate":50,"rows":2,"repeat":0,
		"sources":[{"name":"a tone","repeat":0,"values":[13,0]}],
		"timerA":{"shape":[0,-1],"target":[8,-1],"source":[1,-1],
		"prescaler":[50,-1],"count":[60,-1],"timerReset":[1,-1],"placeReset":[1,-1]}}]}`

// A file of version 3 reaches the targets 0 to 13 (json.md 2.4): such a
// file reads, and a target above 13 in one is an error of the form, one
// line of json.md 8.1.
func TestAFileOfTheVersionBeforeThisOneReachesTargets0To13(t *testing.T) {
	if _, err := text.Read(three); err != nil {
		t.Fatalf("a file of version 3 reads: %v", err)
	}
	line := "target 14, and version 3 reaches 0 to 13"
	_, err := text.Read(strings.Replace(three, `"target":[8,-1]`, `"target":[14,-1]`, 1))
	if err == nil || err.Error() != line {
		t.Errorf("a target of 14 in version 3 reports %v, and json.md 8.1 has %q", err,
			line)
	}
}

// A source whose width differs from its target's registers is an error of
// the form in a file of version 12 or before, one unprefixed line raised as
// the start is read, and an error of the structure in a file of this version
// (json.md 8.1, SPEC.md 1.11).
func TestASourceOfAnotherWidthThanItsTargetIsItsLine(t *testing.T) {
	wide := `{"format":"ymxs","version":4,"tunes":[{"title":"","composer":"",
		"writer":"t","rate":50,"rows":1,"repeat":0,
		"sources":[{"name":"pair","repeat":0,"values":[[12,1]]}],
		"registers":{"r7":[56]},
		"timerA":{"shape":[0],"target":[17],"source":[1],
		"prescaler":[50],"count":[60],"timerReset":[1],"placeReset":[1]}}]}`
	line := "a source of 2 values a row on setVoiceA, which reads 3"
	if _, err := text.Read(wide); err == nil || err.Error() != line {
		t.Errorf("a pair on setVoiceA of version 4 reports %v, and json.md 8.1 has %q",
			err, line)
	}
	line = "tune 1: row 0: Timer A: a source of 2 values a row on setR8, which reads 1"
	pairs := strings.Replace(thirteen, `"values":[13,0]`, `"values":[[13,1],[0,1]]`, 1)
	if _, err := text.Read(pairs); err == nil || err.Error() != line {
		t.Errorf("a pair on setR8 of version 13 reports %v, and SPEC.md 1.11 has %q", err,
			line)
	}
}

// In a file of version 6 or before a reader skips a mapping column and a
// transformations key, and reads every start with the identity for every
// register of its target; shape 3 there is an error of the form (json.md
// 2.4).
func TestAFileOfVersion6ReadsEveryStartWithTheIdentity(t *testing.T) {
	six := strings.Replace(three, `"version":3`, `"version":6`, 1)
	skipped := strings.Replace(six, `"placeReset":[1,-1]`,
		`"placeReset":[1,-1],"deferred":[0,-1],"mapping":[[9,9],"x"]`, 1)
	skipped = strings.Replace(skipped, `"sources":`, `"transformations":5,"sources":`, 1)
	multi, err := text.Read(skipped)
	if err != nil {
		t.Fatalf("a file of version 6 with a mapping column reads: %v", err)
	}
	start := multi.Tunes[0].Table.Rows[0].Operations[ymxs.TimerA].(ymxs.Start)
	if !maps.Equal(start.Change.Mapping, map[ymxs.Register]int{ymxs.R8: ymxs.Identity}) {
		t.Errorf("the start reads with the mapping %v", start.Change.Mapping)
	}
	if len(multi.Tunes[0].Transformations) != 0 {
		t.Errorf("the tune reads with the transformations %v",
			multi.Tunes[0].Transformations)
	}
	written := text.Write(multi)
	if !strings.Contains(written, `"version": 15,`) || !strings.Contains(written,
		"\"mapping\": {\n          \"r8\": [0,-1]\n        },") {
		t.Errorf("a file of version 6 is written as version 15:\n%s", written)
	}
	line := "row 1 sets shape 3 on Timer A, and a shape is -1, 0, 1 or 2"
	_, err = text.Read(strings.Replace(skipped, `"shape":[0,-1]`, `"shape":[0,3]`, 1))
	if err == nil || err.Error() != line {
		t.Errorf("shape 3 in version 6 reports %v, and json.md 8.1 has %q", err, line)
	}
}

// fadeText is the fade as a file of this version.
func fadeText(t *testing.T) string {
	t.Helper()
	return text.Write(ymxs.NewMulti(fade()))
}

// twelve is the fade as a file of version 12, the shape layout: a start, two
// remaps and a stop.
const twelve = `{"format":"ymxs","version":12,"tunes":[{"title":"a fade","composer":"",
	"writer":"by hand","rate":50,"rows":4,"repeat":0,
	"sources":[{"name":"a note","repeat":0,"values":[[163,2,15],[142,12,12]]}],
	"transformations":[{"name":"V05","entries":[0,0,0,1,1,1,2,2,2,3,3,3,4,4,4,5]},
	{"name":"V10","entries":[0,0,1,2,2,3,4,4,5,6,6,7,8,8,9,10]}],
	"registers":{"r7":[56,-1,-1,-1]},
	"timerA":{"shape":[0,3,3,2],"target":[17,-1,-1,-1],"source":[1,-1,-1,-1],
	"prescaler":[50,-1,-1,-1],"count":[60,-1,-1,-1],"timerReset":[1,-1,-1,-1],
	"placeReset":[1,-1,-1,-1],"deferred":[0,-1,-1,-1],
	"mapping":[0,[0,0,1],[0,0,2],-1],"first":[0,-1,-1,-1],"last":[1,-1,-1,-1]}}]}`

// A file of version 12 reads into the structure of this version: a start
// sets every field, its target and the part of every register of its
// target, part i of its mapping for register i and the identity for the
// mapping 0, and a remap is a change of the part i of register i of the
// target of each start on its timer, both resets clear (json.md 2.4). Its
// errors of a shape are its lines: a mapping of -1 at a remap, a remap
// without a mapping column, and a shape outside 0 to 4.
func TestAFileOfVersion12ReadsItsShapes(t *testing.T) {
	multi, err := text.Read(twelve)
	if err != nil {
		t.Fatal(err)
	}
	rows := multi.Tunes[0].Table.Rows
	voice := func(volume int) map[ymxs.Register]int {
		return map[ymxs.Register]int{ymxs.R0: 0, ymxs.R1: 0, ymxs.R8: volume}
	}
	start, ok := rows[0].Operations[ymxs.TimerA].(ymxs.Start)
	if !ok || start.Source != 1 || start.Target != (ymxs.SetVoice{Voice: ymxs.VoiceA}) ||
		!maps.Equal(start.Change.Mapping, voice(0)) {
		t.Errorf("the start of version 12 reads as %#v", rows[0].Operations[ymxs.TimerA])
	}
	for at, part := range []int{1, 2} {
		change, ok := rows[at+1].Operations[ymxs.TimerA].(ymxs.Change)
		if !ok || !maps.Equal(change.Mapping, voice(part)) || change.Prescaler != nil ||
			change.Count != nil || change.Cut != nil || change.TimerReset ||
			change.PlaceReset {
			t.Errorf("the remap of row %d reads as %#v", at+1,
				rows[at+1].Operations[ymxs.TimerA])
		}
	}
	converted := "\"mapping\": {\n          \"r0\": [0,0,0,-1],\n          \"r1\": [0,0,0,-1]," +
		"\n          \"r8\": [0,1,2,-1]\n        },\n"
	if written := text.Write(multi); written != strings.Replace(fadeText(t), faded,
		converted, 1) {
		t.Errorf("the fade of version 12 is written as\n%s", written)
	}
	requires := ", and this form requires 0 or an array of whole numbers"
	for _, one := range []struct{ from, to, line string }{
		{`"mapping":[0,[0,0,1],`, `"mapping":[0,-1,`, "Timer A's mapping at row 1 is -1" +
			requires},
		{`"mapping":[0,[0,0,1],[0,0,2],-1],`, ``, `Timer A has no "mapping" column`},
		{`"shape":[0,3,3,2]`, `"shape":[0,3,5,2]`, "row 2 sets shape 5 on Timer A, and a" +
			" shape is -1, 0, 1, 2, 3 or 4"},
	} {
		if !strings.Contains(twelve, one.from) {
			t.Fatalf("the fade of version 12 has no %q", one.from)
		}
		_, err := text.Read(strings.Replace(twelve, one.from, one.to, 1))
		if err == nil || err.Error() != one.line {
			t.Errorf("%q reports %v, and json.md 8.1 has %q", one.to, err, one.line)
		}
	}
}

// listed is a file of version 12 whose lists are in another order than the
// rows start and map through them: sources b, a, a copy of a and a pair p,
// and transformations t2, t1 and a copy of t1. Timer A starts a, the copy of
// a and b, through the copy of t1, t1 and t2; Timer B starts p on setToneA,
// remaps it through t2 and the identity, and starts it on setNoiseA.
const listed = `{"format":"ymxs","version":12,"tunes":[{"title":"lists","composer":"",
	"writer":"t","rate":50,"rows":3,"repeat":0,
	"sources":[{"name":"b","repeat":0,"values":[1,0]},
	{"name":"a","repeat":0,"values":[13,0]},{"name":"a","repeat":0,"values":[13,0]},
	{"name":"p","repeat":0,"values":[[1,2],[3,4]]}],
	"transformations":[{"name":"t2","entries":[0,0,1,1,2,2,3,3,4,4,5,5,6,6,7,7]},
	{"name":"t1","entries":[0,1,2,3,4,5,6,7,8,9,10,11,12,13,14,15]},
	{"name":"t1","entries":[0,1,2,3,4,5,6,7,8,9,10,11,12,13,14,15]}],
	"registers":{"r7":[56,-1,-1]},
	"timerA":{"shape":[0,0,0],"target":[8,8,9],"source":[2,3,1],
	"prescaler":[50,50,50],"count":[60,60,60],"timerReset":[1,1,1],
	"placeReset":[1,1,1],"deferred":[0,0,0],"mapping":[[3],[2],[1]],
	"first":[0,0,0],"last":[1,1,1]},
	"timerB":{"shape":[0,3,0],"target":[14,-1,22],"source":[4,-1,4],
	"prescaler":[50,-1,50],"count":[60,-1,60],"timerReset":[1,-1,1],
	"placeReset":[1,-1,1],"deferred":[0,-1,0],"mapping":[0,[1,0],0],
	"first":[0,-1,0],"last":[1,-1,1]}}]}`

// A file of version 12 has the lists of SPEC.md 1.9 of version 12: the
// sources in first-start order, two equal sources one, and the
// transformations in first-use order, rows, then timers A to D, then parts
// from part 0, two equal transformations one; a source or a transformation
// of the file equal to one a row selects is no error of the form. A remap
// sets part i for register i of the target of each start on its timer, in
// first-start order (json.md 2.4).
func TestAFileOfVersion12ListsItsSourcesAndTransformationsAsVersion12Did(t *testing.T) {
	multi, err := text.Read(listed)
	if err != nil {
		t.Fatal(err)
	}
	tune := multi.Tunes[0]
	var sources, transformations []string
	for _, source := range tune.Sources {
		sources = append(sources, source.Name)
	}
	for _, transformation := range tune.Transformations {
		transformations = append(transformations, transformation.Name+
			fmt.Sprint(transformation.Entries[15]))
	}
	if fmt.Sprint(sources) != "[a p b]" || fmt.Sprint(transformations) != "[t115 t27]" {
		t.Errorf("the lists read as %v and %v", sources, transformations)
	}
	rows := tune.Table.Rows
	for at, want := range []struct {
		source  int
		mapping map[ymxs.Register]int
	}{{1, map[ymxs.Register]int{ymxs.R8: 1}}, {1, map[ymxs.Register]int{ymxs.R8: 1}},
		{3, map[ymxs.Register]int{ymxs.R9: 2}}} {
		start, ok := rows[at].Operations[ymxs.TimerA].(ymxs.Start)
		if !ok || start.Source != want.source || !maps.Equal(start.Change.Mapping,
			want.mapping) {
			t.Errorf("row %d of Timer A reads as %#v", at, rows[at].Operations[ymxs.TimerA])
		}
	}
	remap := ymxs.Remap(map[ymxs.Register]int{ymxs.R0: 2, ymxs.R1: 0, ymxs.R6: 2, ymxs.R8: 0})
	if !reflect.DeepEqual(rows[1].Operations[ymxs.TimerB], remap) {
		t.Errorf("the remap of Timer B reads as %#v", rows[1].Operations[ymxs.TimerB])
	}
	if start := rows[2].Operations[ymxs.TimerB].(ymxs.Start); start.Source != 2 ||
		!maps.Equal(start.Change.Mapping, map[ymxs.Register]int{ymxs.R6: 0, ymxs.R8: 0}) {
		t.Errorf("row 2 of Timer B reads as %#v", start)
	}
}

// seven is a file of version 7: a start on setR8 through transformation 1
// and a remap of the mapping of no parts.
var seven = `{"format":"ymxs","version":7,"tunes":[{"title":"","composer":"",
	"writer":"t","rate":50,"rows":2,"repeat":0,
	"sources":[{"name":"square","repeat":0,"values":[13,0]}],
	"transformations":[{"name":"half","entries":` + half() + `}],
	"registers":{"r7":[56,-1]},
	"timerA":{"shape":[0,3],"target":[8,-1],"source":[1,-1],
	"prescaler":[50,-1],"count":[60,-1],"timerReset":[1,-1],
	"placeReset":[1,-1],"deferred":[0,-1],"mapping":[[1],0]}}]}`

// half is 256 entries of key divided by 2, as a JSON array.
func half() string {
	entries := make([]string, 256)
	for key := range entries {
		entries[key] = fmt.Sprint(key / 2)
	}
	return "[" + strings.Join(entries, ",") + "]"
}

// A start of a file of version 7 sets the part of every register of its
// target, part i of its mapping for register i, the identity where its
// mapping is 0; a remap sets part i for register i of the target of each
// start on its timer, and a remap on a timer no row starts a source on sets
// no part, and the row leaves that timer (json.md 2.4). A mapping of another
// number of parts than a target of its timer reads is the one line of the
// first, in row order (json.md 8.1).
func TestATuneOfVersion7ReadsItsMappings(t *testing.T) {
	multi, err := text.Read(seven)
	if err != nil {
		t.Fatal(err)
	}
	tune := multi.Tunes[0]
	if len(tune.Transformations) != 1 || tune.Transformations[0].Name != "half" {
		t.Errorf("the transformations read as %v", tune.Transformations)
	}
	start := tune.Table.Rows[0].Operations[ymxs.TimerA].(ymxs.Start)
	if !maps.Equal(start.Change.Mapping, map[ymxs.Register]int{ymxs.R8: 1}) {
		t.Errorf("the start maps through %v", start.Change.Mapping)
	}
	remap := ymxs.Remap(map[ymxs.Register]int{ymxs.R8: ymxs.Identity})
	if !reflect.DeepEqual(tune.Table.Rows[1].Operations[ymxs.TimerA], remap) {
		t.Errorf("the remap reads as %#v", tune.Table.Rows[1].Operations[ymxs.TimerA])
	}
	timerB := strings.Replace(seven, "}}]}", `},"timerB":{"shape":[0,3],`+
		`"target":[9,-1],"source":[1,-1],"prescaler":[50,-1],`+
		`"count":[60,-1],"timerReset":[1,-1],"placeReset":[1,-1],`+
		`"deferred":[0,-1],"mapping":[0,[1]]}}]}`, 1)
	read, err := text.Read(timerB)
	if err != nil {
		t.Fatal(err)
	}
	if on := read.Tunes[0].Table.Rows[1].Operations[ymxs.TimerB]; !reflect.DeepEqual(on,
		ymxs.Remap(map[ymxs.Register]int{ymxs.R9: 1})) {
		t.Errorf("a remap on setR9 reads as %#v", on)
	}
	idle := strings.Replace(seven, "}}]}", `},"timerB":{"shape":[-1,3],`+
		`"mapping":[-1,[1]]}}]}`, 1)
	read, err = text.Read(idle)
	if err != nil {
		t.Fatal(err)
	}
	if on, set := read.Tunes[0].Table.Rows[1].Operations[ymxs.TimerB]; set {
		t.Errorf("a remap on a timer of no start reads as %#v", on)
	}
	for _, one := range []struct{ to, line string }{
		{"[[1],[1,1]]", "row 1: Timer A: a mapping of 2 parts on setR8, which reads 1"},
		{"[[1,0,0],[1,1]]", "row 0: Timer A: a mapping of 3 parts on setR8, which reads 1"},
	} {
		if _, err := text.Read(strings.Replace(seven, "[[1],0]", one.to, 1)); err == nil ||
			err.Error() != one.line {
			t.Errorf("%s reports %v, and json.md 8.1 has %q", one.to, err, one.line)
		}
	}
}

// Each error of the form of a transformation and a mapping of a file of
// version 7 to 12 is its line of json.md 8.1, read in the order of json.md
// 7.1: the mapping verified as 0 or an array of whole numbers, then an
// element other than 0 among them, then each element 0 to M; the X of a line
// the value as JSON text with no white space, each number as the file writes
// it and the members of an object in file order.
func TestAnErrorOfTheFormOfAMappingIsItsLine(t *testing.T) {
	said := twelve
	column := `"mapping":[0,[0,0,1],[0,0,2],-1]`
	entries := `"name":"V05","entries":[0,0,0,1,1,1,2,2,2,3,3,3,4,4,4,5]`
	if !strings.Contains(said, column) || !strings.Contains(said, entries) {
		t.Fatal("the fade has a mapping column and V05")
	}
	with := func(mapping string) string {
		return strings.Replace(said, column, `"mapping":`+mapping, 1)
	}
	requires := ", and this form requires 0 or an array of whole numbers"
	identity := ", and a mapping of the identity in every part is 0"
	for _, one := range []struct{ in, line string }{
		{with(`[0,5,[0,0,2],-1]`), "Timer A's mapping at row 1 is 5" + requires},
		{with(`[0,-2,[0,0,2],-1]`), "Timer A's mapping at row 1 is -2" + requires},
		{with(`[0,"x",[0,0,2],-1]`), `Timer A's mapping at row 1 is "x"` + requires},
		{with(`[0, [0, 1.50, 1], [0,0,2], -1]`),
			"Timer A's mapping at row 1 is [0,1.50,1]" + requires},
		{with(`[0,[0,0,4294967296],[0,0,2],-1]`),
			"Timer A's mapping at row 1 is [0,0,4294967296]" + requires},
		{with(`[0,{"b": [1, 2e1], "a": "\u0001\n", "b": null},[0,0,2],-1]`),
			`Timer A's mapping at row 1 is {"b":null,"a":"\u0001\n"}` + requires},
		{with(`[0,[0,0,"y"],[0,0,9],-1]`), `Timer A's mapping at row 1 is [0,0,"y"]` + requires},
		{with(`[null,[0,0,1],[0,0,2],-1]`), "Timer A's mapping at row 0 is null" + requires},
		{with(`[0,[0,0],[0,0,2],-1]`), "Timer A's mapping at row 1 is [0,0]" + identity},
		{with(`[[],[0,0,1],[0,0,2],-1]`), "Timer A's mapping at row 0 is []" + identity},
		{with(`[0,[0,0,3],[0,0,2],-1]`), "row 1 maps through transformation 3, and the" +
			" tune has 2"},
		{with(`[0,[0,-1,9],[0,0,2],-1]`), "row 1 maps through transformation -1, and the" +
			" tune has 2"},
		{with(`[0,[0,0,1],[0,0,2]]`), "Timer A's mapping is 3 values long, and the tune" +
			" has 4 rows"},
		{with(`{"a": 1}`), `Timer A's mapping is {"a":1}, and this form requires a column`},
		{strings.Replace(said, entries, `"name": "V05", "entries": [0, "z"]`, 1),
			`V05 at entry 1 is "z", and this form requires a whole number`},
		{strings.Replace(said, entries, `"name": "V05", "entries": [0, [1]]`, 1),
			`V05 at entry 1 is [1], and this form requires a whole number`},
		{strings.Replace(said, entries, `"name": "V05", "entries": {"k": 1}`, 1),
			`entries is {"k":1}, and this form requires an array`},
		{strings.Replace(said, entries, `"name": 5, "entries": [0]`, 1),
			`name is 5, and this form requires a text`},
		{strings.Replace(said, `{`+entries, `7, {`+entries, 1),
			"entries is null, and this form requires an array"},
		{strings.Replace(said, `"transformations":[`, `"transformationz":[`, 1),
			"transformations is null, and this form requires an array"},
	} {
		_, err := text.Read(one.in)
		if err == nil || err.Error() != one.line {
			t.Errorf("reports %v, and json.md 8.1 has %q", err, one.line)
		}
	}
}

// unused is the fade of version 12 with a source x no row starts before its
// note, and a transformation V01 no row maps through before V05.
func unused(source, transformation string) string {
	in := strings.Replace(twelve, `"transformations":[`, `"transformations":[{"name": "`+
		transformation+`", "entries": [0]}, `, 1)
	in = strings.Replace(in, `"mapping":[0,[0,0,1],[0,0,2],-1]`,
		`"mapping":[0,[0,0,2],[0,0,3],-1]`, 1)
	in = strings.Replace(in, `"sources":[`, `"sources":[{"name": "`+source+
		`", "values": [1]}, `, 1)
	return strings.Replace(in, `"source":[1,-1,-1,-1]`, `"source":[2,-1,-1,-1]`, 1)
}

// In a file of version 7 to 12 a transformation no row maps through is an
// error of the form, a line for each, after the lines of the unstarted
// sources (json.md 8.1, tools.md 4.5); a mapping of another number of parts
// than its target reads is the one line before them.
func TestATransformationNoRowUsesIsAnErrorOfTheForm(t *testing.T) {
	in := unused("x", "V01")
	line := "source 1, x, is started by no row, and a source a tune does not run is" +
		" dropped where this form is read\ntransformation 1, V01, is used by no row, and" +
		" a transformation a tune does not map through is dropped where this form is read"
	if _, err := text.Read(in); err == nil || err.Error() != line {
		t.Errorf("reports %v, and json.md 8.1 has %q", err, line)
	}
	line = "row 2: Timer A: a mapping of 2 parts on setVoiceA, which reads 3"
	if _, err := text.Read(strings.Replace(in, "[0,0,3]", "[0,3]", 1)); err == nil ||
		err.Error() != line {
		t.Errorf("reports %v, and json.md 8.1 has %q", err, line)
	}
	note := `{"name": "a note", "repeat": 0, "values": [[163,2,15],[142,12,12]]}`
	idle := strings.Replace(fadeText(t), note, note+`, {"name": "x", "values": [1]}`, 1)
	if _, err := text.Read(idle); idle == fadeText(t) || err != nil {
		t.Errorf("a file of version 13 with a source no row starts reports %v", err)
	}
}

// The name of a source or of a transformation in a reported line has each
// line feed as the two characters \n and each carriage return as \r, so
// the line is one line (SPEC.md 1.12, json.md 8.1): in the prefix of a
// transformation, in the lines of an unstarted source and an unused
// transformation, and in each line of the form that writes a name.
func TestANameInAReportedLineIsOneLine(t *testing.T) {
	said := fadeText(t)
	entries := `"name": "V05", "entries": [0,0,0,1,1,1,2,2,2,3,3,3,4,4,4,5]`
	note := `{"name": "a note", "repeat": 0, "values": [[163,2,15],[142,12,12]]}`
	if !strings.Contains(said, entries) || !strings.Contains(said, note) {
		t.Fatal("the fade has V05 and a note")
	}
	for _, one := range []struct{ in, line string }{
		{strings.Replace(said, entries, `"name": "V\n05", "entries": []`, 1),
			`tune 1: transformation 1, V\n05: the transformation has 0 entries, and a` +
				` transformation has 1 to 256`},
		{strings.Replace(said, entries, strings.Replace(strings.Replace(entries, "V05",
			`V\r05`, 1), "[0,", "[300,", 1), 1),
			`tune 1: transformation 1, V\r05: entry 0 is 300, and an entry is 0 to 255`},
		{unused(`x\ry\nz`, `V\r\n01`), `source 1, x\ry\nz, is started by no row, and a` +
			" source a tune does not run is dropped where this form is read\n" +
			`transformation 1, V\r\n01, is used by no row, and a transformation a tune` +
			` does not map through is dropped where this form is read`},
		{strings.Replace(said, entries, `"name": "V\n05", "entries": [0, "z"]`, 1),
			`V\n05 at entry 1 is "z", and this form requires a whole number`},
		{strings.Replace(said, note, `{"name": "a\rnote", "values": [[163,2,"z"]]}`, 1),
			`a\rnote at row 0 is "z", and this form requires a whole number`},
		{strings.Replace(said, note, `{"name": "a\nnote", "values": [[163,2,15,1]]}`, 1),
			`a row of 4 values in source a\nnote, and a row is a number or two or three` +
				` values`},
		{strings.Replace(said, note, `{"name": "a\r\nnote", "values": [[163,2],[1,2,3]]}`, 1),
			`source a\r\nnote has rows of 2 and of 3 values, and a source has one shape`},
		{strings.Replace(three, `"name":"a tone","repeat":0,"values":[13,0]`,
			`"name":"a\ntone","repeat":0,"values":[[13,1],0]`, 1),
			`source a\ntone has a row of several values, and version 3 has one value a row`},
	} {
		if one.in == said || one.in == three || one.in == twelve {
			t.Fatalf("the replacement moved no text for %q", one.line)
		}
		_, err := text.Read(one.in)
		if err == nil || err.Error() != one.line {
			t.Errorf("reports %q, and json.md 8.1 has %q", err, one.line)
		}
	}
}

// The X of a line of json.md 8.1 is the value as JSON text: a text as
// json.md 9.7 escapes it, and an array or an object in place of "an
// array" and "an object", except where registers or a timer object is an
// array.
func TestTheValueOfALineIsTheValueAsJSONText(t *testing.T) {
	said := example(t)
	for _, one := range []struct{ from, to, line string }{
		{`"format": "ymxs"`, `"format": [1, {"a": true}]`,
			`format is [1,{"a":true}], and this form requires a text`},
		{`"title": "Four rows, one square"`, `"title": ["a\u0007\"\\"]`,
			`title is ["a\u0007\"\\"], and this form requires a text`},
		{`"registers": {`, `"registers": [1], "x": {`,
			"registers is an array, and this form requires a column a register"},
		{`"timerA": {`, `"timerA": [], "x": {`,
			"timerA is an array, and this form requires a column a part of an effect"},
		{`"timerA": {`, `"timerA": "a", "x": {`,
			`timerA is "a", and this form requires a column a part of an effect`},
		{`"r1": [2,12,4,2]`, `"r1": {"x": -0.0}`,
			`r1 is {"x":-0.0}, and this form requires a column`},
	} {
		_, err := text.Read(strings.Replace(said, one.from, one.to, 1))
		if err == nil || err.Error() != one.line {
			t.Errorf("reports %v, and json.md 8.1 has %q", err, one.line)
		}
	}
}

// cuts is a tune of a start of a wave of six rows under the cut of rows 1
// to 3, a change of the cut to rows 2 to 5, and a stop: the tune of the Java
// tree's TextTest.cuts.
func cuts() ymxs.Multi {
	wave := ymxs.RepeatingSource("wave", []int{0, 5, 10, 15, 10, 5}, 0)
	rows := []ymxs.Row{
		on(ymxs.Starting(1, ymxs.Setting(ymxs.R8), ymxs.By4, 100, true, true, false, nil,
			ymxs.Cut{First: 1, Last: 3})),
		on(ymxs.Recut(ymxs.Cut{First: 2, Last: 5})),
		on(ymxs.Stop{}),
	}
	return ymxs.NewMulti(ymxs.Tune{Title: "cut", Writer: "a test", Rate: 50,
		Sources: []ymxs.Source{wave}, Table: ymxs.Once(rows)})
}

// The cut of a start and of a change are the columns first and last, -1
// where the row leaves the cut, and a cut is the two together (json.md 6.1,
// 6.2).
func TestACutAndARecutCrossTheForm(t *testing.T) {
	said := text.Write(cuts())
	for _, each := range []string{"\"timerReset\": [1,-2],", "\"placeReset\": [1,-2],\n" +
		"        \"first\": [1,2,-1],\n        \"last\": [3,5,-1],\n" +
		"        \"stop\": [-2,1]\n"} {
		if !strings.Contains(said, each) {
			t.Errorf("the text has no %q:\n%s", each, said)
		}
	}
	back, err := text.Read(said)
	if err != nil {
		t.Fatal(err)
	}
	if text.Write(back) != said {
		t.Errorf("the text moved reading back:\n%s", text.Write(back))
	}
	for _, one := range []struct{ from, to, line string }{
		{",\n        \"first\": [1,2,-1]", "", "row 0 sets last on Timer A without first," +
			" and a cut is the two together"},
		{"\"last\": [3,5,-1]", "\"last\": [3,-1,-1]", "row 1 sets first on Timer A" +
			" without last, and a cut is the two together"},
	} {
		if _, err := text.Read(strings.Replace(said, one.from, one.to, 1)); err == nil ||
			err.Error() != one.line {
			t.Errorf("%q reports %v, and json.md 8.1 has %q", one.to, err, one.line)
		}
	}
}

// exampleSeven is doc/tunes/example.json in a file of version 7, the shape
// layout without a cut: a start, a retune and a stop.
const exampleSeven = `{"format":"ymxs","version":7,"tunes":[{"title":"Four rows, one square",
	"composer":"","writer":"by hand","rate":50,"rows":4,"repeat":0,
	"sources":[{"name":"square 13","repeat":0,"values":[13,0]}],
	"transformations":[],"registers":{"r0":[163,142,251,89],"r1":[2,12,4,2],
	"r2":[238,-1,-1,-1],"r7":[56,49,-1,56],"r8":[-1,-1,-1,12]},
	"timerA":{"shape":[0,1,-1,2],"target":[8,-1,-1,-1],"source":[1,-1,-1,-1],
	"prescaler":[50,50,-1,-1],"count":[60,61,-1,-1],"timerReset":[1,0,-1,-1],
	"placeReset":[1,0,-1,-1],"deferred":[0,-1,-1,-1],
	"mapping":[0,-1,-1,-1]}}]}`

// A file of version 7 has no cut: a reader reads every start under the
// whole table of its source, a start sets every field, the identity for the
// register of its target among them, a retune is a change of the prescaler
// and the count, and a shape of 4 is an error of the form (json.md 2.4, 8.1).
func TestAFileOfVersion7ReadsEveryStartUnderTheWholeTable(t *testing.T) {
	multi, err := text.Read(exampleSeven)
	if err != nil {
		t.Fatal(err)
	}
	tune := multi.Tunes[0]
	start := tune.Table.Rows[0].Operations[ymxs.TimerA].(ymxs.Start)
	if cut := ymxs.StartCut(tune, start); cut != (ymxs.Cut{First: 0, Last: 1}) {
		t.Errorf("the start of version 7 reads under %v", cut)
	}
	change, ok := tune.Table.Rows[1].Operations[ymxs.TimerA].(ymxs.Change)
	if !ok || change.Prescaler == nil || *change.Prescaler != ymxs.By50 ||
		change.Count == nil || *change.Count != 61 || len(change.Mapping) != 0 ||
		change.Cut != nil || change.TimerReset || change.PlaceReset {
		t.Errorf("the retune of version 7 reads as %#v",
			tune.Table.Rows[1].Operations[ymxs.TimerA])
	}
	if text.Write(multi) != read(t, "example") {
		t.Errorf("the tune of version 7 is written as\n%s", text.Write(multi))
	}
	line := "row 1 sets shape 4 on Timer A, and a shape is -1, 0, 1, 2 or 3"
	four := strings.Replace(exampleSeven, `"shape":[0,1,-1,2]`, `"shape":[0,4,-1,2]`, 1)
	if _, err := text.Read(four); err == nil || err.Error() != line {
		t.Errorf("shape 4 in version 7 reports %v, and json.md 8.1 has %q", err, line)
	}
	line = "row 1 sets shape 5 on Timer A, and a shape is -1, 0, 1, 2, 3 or 4"
	five := strings.Replace(strings.Replace(strings.Replace(exampleSeven, `"version":7`,
		`"version":12`, 1), `"shape":[0,1,-1,2]`, `"shape":[0,5,-1,2]`, 1),
		`"mapping":[0,-1,-1,-1]`,
		`"mapping":[0,-1,-1,-1],"first":[0,-1,-1,-1],"last":[1,-1,-1,-1]`, 1)
	if _, err := text.Read(five); err == nil || err.Error() != line {
		t.Errorf("shape 5 in version 12 reports %v, and json.md 8.1 has %q", err, line)
	}
}

// thirteen is a tune of version 13: a start of a square on R8 at row 0, a
// change of the count at row 1, and a stop at row 2, each timer column a
// field: the tune of the Java tree's TextTest.
const thirteen = `{"format":"ymxs","version":13,"tunes":[{"title":"","composer":"",
	"writer":"t","rate":50,"rows":3,"repeat":0,
	"sources":[{"name":"square","repeat":0,"values":[13,0]}],
	"transformations":[],"registers":{"r7":[56,-1,-1]},
	"timerA":{"source":[1,-1,-1],"target":[8,-1,-1],"prescaler":[50,-1,-1],
	"count":[60,61,-1],"timerReset":[1,-1,-1],"placeReset":[1,-1,-1],
	"stop":[-1,-1,1]}}]}`

// A row of version 13 starts where source is other than -1, stops where stop
// is 1, changes where another column is other than -1, and leaves the timer
// where every column is -1; an absent column is -1 at every row, and shape
// is a key a reader skips (json.md 2.2, 6.1, 6.2).
func TestARowOfVersion13StartsChangesStopsOrLeavesTheTimer(t *testing.T) {
	multi, err := text.Read(thirteen)
	if err != nil {
		t.Fatal(err)
	}
	rows := multi.Tunes[0].Table.Rows
	start, started := rows[0].Operations[ymxs.TimerA].(ymxs.Start)
	change, changed := rows[1].Operations[ymxs.TimerA].(ymxs.Change)
	_, stopped := rows[2].Operations[ymxs.TimerA].(ymxs.Stop)
	if !started || start.Source != 1 || start.Target != ymxs.Setting(ymxs.R8) ||
		start.Change.Prescaler == nil || *start.Change.Prescaler != ymxs.By50 ||
		start.Change.Count == nil || *start.Change.Count != 60 ||
		len(start.Change.Mapping) != 0 || start.Change.Cut != nil || start.Deferred ||
		!start.Change.TimerReset || !start.Change.PlaceReset {
		t.Errorf("row 0 reads as %#v", rows[0].Operations[ymxs.TimerA])
	}
	if !changed || change.Prescaler != nil || change.Count == nil || *change.Count != 61 ||
		len(change.Mapping) != 0 || change.Cut != nil || change.TimerReset ||
		change.PlaceReset {
		t.Errorf("row 1 reads as %#v", rows[1].Operations[ymxs.TimerA])
	}
	if !stopped {
		t.Errorf("row 2 reads as %#v", rows[2].Operations[ymxs.TimerA])
	}
	runs := strings.NewReplacer(",-1,-1]", ",-2]", "[-1,-1,1]", "[-2,1]",
		`"version":13`, `"version":15`)
	if written := text.Write(multi); squeezed(written) != runs.Replace(squeezed(thirteen)) {
		t.Errorf("an emitter emits the columns some row sets, a run of two cells of -1 as"+
			" -2:\n%s", written)
	}
	if skipped, err := text.Read(strings.Replace(thirteen, `"stop"`,
		`"shape":[7,"x",null],"stop"`, 1)); err != nil || text.Write(skipped) !=
		text.Write(multi) {
		t.Errorf("a reader skips shape: %v", err)
	}
	left, err := text.Read(strings.Replace(thirteen, "[60,61,-1]", "[60,-1,-1]", 1))
	if err != nil || len(left.Tunes[0].Table.Rows[1].Operations) != 0 {
		t.Errorf("a row of -1 in every column reads as %v, %v", left, err)
	}
	mapped, err := text.Read(strings.Replace(strings.Replace(thirteen, "[60,61,-1]",
		"[60,-1,-1]", 1), `"placeReset":[1,-1,-1]`,
		`"placeReset":[1,1,-1],"mapping":{"r8":[-1,0,-1]}`, 1))
	if err != nil {
		t.Fatal(err)
	}
	change, changed = mapped.Tunes[0].Table.Rows[1].Operations[ymxs.TimerA].(ymxs.Change)
	if !changed || !maps.Equal(change.Mapping, map[ymxs.Register]int{ymxs.R8: 0}) ||
		!change.PlaceReset || change.TimerReset || change.Count != nil {
		t.Errorf("a change of the part of R8 and the place's reset reads as %#v", change)
	}
	deferred, err := text.Read(strings.Replace(thirteen, `"stop"`,
		`"deferred":[1,-1,-1],"stop"`, 1))
	if err != nil || !strings.Contains(text.Write(deferred), `"deferred": [1,-2],`) {
		t.Errorf("a deferred start reads as %v", err)
	}
	if strings.Contains(text.Write(multi), "deferred") {
		t.Error("a column no row sets is absent")
	}
}

// Each error of the form of a timer object of version 13 is its line, the
// columns read in the order of json.md 6.1, then the row (json.md 6.2, 8.1).
// The lines are those of the Java tree's TextTest.
func TestEachErrorOfARowOfVersion13IsItsLine(t *testing.T) {
	with := func(pairs ...string) string {
		said := thirteen
		for at := 0; at < len(pairs); at += 2 {
			if !strings.Contains(said, pairs[at]) {
				t.Fatalf("the tune has no %q", pairs[at])
			}
			said = strings.Replace(said, pairs[at], pairs[at+1], 1)
		}
		return said
	}
	for _, one := range []struct{ in, line string }{
		{with(`"timerReset":[1,-1,-1]`, `"timerReset":[1,0,-1]`),
			"timerA timerReset at row 1 is 0, and timerReset is 1 or -1"},
		{with(`"stop"`, `"deferred":[0,-1,-1],"stop"`),
			"timerA deferred at row 0 is 0, and deferred is 1 or -1"},
		{with("[-1,-1,1]", "[-1,-1,2]"), "timerA stop at row 2 is 2, and stop is 1 or -1"},
		{with(`"placeReset":[1,-1,-1]`, `"placeReset":[2,-1,-1]`, "[-1,-1,1]", "[-1,-1,2]"),
			"timerA placeReset at row 0 is 2, and placeReset is 1 or -1"},
		{with("[60,61,-1]", "[60,61,5]"),
			"row 2 stops Timer A and sets count, and a stop sets no field"},
		{with("[60,61,-1]", "[60,61,5]", "[50,-1,-1]", "[50,-1,4]"),
			"row 2 stops Timer A and sets prescaler, and a stop sets no field"},
		{with("[8,-1,-1]", "[8,9,-1]"), "row 1 sets target on Timer A without a source, and" +
			" target is a field of a start"},
		{with(`"stop"`, `"deferred":[-1,1,-1],"stop"`), "row 1 sets deferred on Timer A" +
			" without a source, and deferred is a field of a start"},
		{with(`"stop"`, `"first":[0,-1,-1],"stop"`), "row 0 sets first on Timer A without" +
			" last, and a cut is the two together"},
		{with(`"stop"`, `"last":[1,-1,-1],"stop"`), "row 0 sets last on Timer A without" +
			" first, and a cut is the two together"},
		{with("[8,-1,-1]", "[31,-1,-1]"), "no target 31: a tune reaches 0 to 30"},
		{with("[8,-1,-1]", "[28,-1,-1]"), "tune 1: row 0: Timer A: a source of 1 values a" +
			" row on syncVoiceA, which reads 3"},
		{with("[50,-1,-1]", "[50,3,-1]"),
			"no prescaler divides by 3: a timer's are 4, 10, 16, 50, 64, 100 and 200"},
		{with(`"stop"`, `"mapping":[-1,5,-1],"stop"`), "Timer A's mapping is an array, and" +
			" this form requires a column a register"},
		{with("[60,61,-1]", "[60,61]"),
			"Timer A's count is 2 values long, and the tune has 3 rows"},
		{with("[-1,-1,1]", `[-1,-1,"x"]`), `Timer A's stop at row 2 is "x", and this form` +
			" requires a whole number"},
		{with("[60,61,-1]", "[-1,61,-1]"),
			"tune 1: row 0: Timer A: a start of no count, and this timer keeps none"},
	} {
		if _, err := text.Read(one.in); err == nil || err.Error() != one.line {
			t.Errorf("reports %v, and json.md 8.1 has %q", err, one.line)
		}
	}
	none, err := text.Read(strings.Replace(strings.Replace(thirteen, `"timerReset":[1,-1,-1]`,
		`"timerReset":[1,1,-1]`, 1), "[60,61,-1]", "[60,-1,-1]", 1))
	if err != nil {
		t.Fatal(err)
	}
	change := none.Tunes[0].Table.Rows[1].Operations[ymxs.TimerA].(ymxs.Change)
	if change.Prescaler != nil || change.Count != nil || len(change.Mapping) != 0 ||
		change.Cut != nil || !change.TimerReset || change.PlaceReset {
		t.Errorf("a change of the timer's reset alone reads as %#v", change)
	}
}

// A file of this version lists its sources and its transformations as the
// tune does, in file order: a source no row starts and a transformation no
// part selects are read into the tune and written back, and a start and a
// part select them by number; a source outside the list is an error of the
// structure (SPEC.md 1.9, json.md 3.4).
func TestTheListsOfAFileOfVersion13AreTheListsOfTheTune(t *testing.T) {
	listed := strings.Replace(strings.Replace(strings.Replace(thirteen, `"sources":[`,
		`"sources":[{"name":"idle","values":[1]},`, 1), `"transformations":[]`,
		`"transformations":[{"name":"spare","entries":[0]},{"name":"one","entries":[1]}]`,
		1), `"source":[1,-1,-1]`, `"source":[2,-1,-1]`, 1)
	multi, err := text.Read(listed)
	if err != nil {
		t.Fatal(err)
	}
	tune := multi.Tunes[0]
	if len(tune.Sources) != 2 || tune.Sources[0].Name != "idle" ||
		tune.Sources[1].Name != "square" {
		t.Errorf("the sources read as %v", tune.Sources)
	}
	if len(tune.Transformations) != 2 || tune.Transformations[0].Name != "spare" ||
		tune.Transformations[1].Name != "one" {
		t.Errorf("the transformations read as %v", tune.Transformations)
	}
	if start := tune.Table.Rows[0].Operations[ymxs.TimerA].(ymxs.Start); start.Source != 2 {
		t.Errorf("the start reads as source %d", start.Source)
	}
	said := text.Write(multi)
	back, err := text.Read(said)
	if err != nil || text.Write(back) != said {
		t.Errorf("the lists write back as\n%s, %v", text.Write(back), err)
	}
	if each := `{"name": "idle", "repeat": null, "values": [1]},`; !strings.Contains(said,
		each) {
		t.Errorf("the text has no %q:\n%s", each, said)
	}
	for _, one := range []struct{ to, line string }{
		{`"source":[3,-1,-1]`, "tune 1: row 0: Timer A: a start of source 3, and the tune" +
			" has 2"},
		{`"source":[-2,-1,-1]`, "Timer A's source is 4 values long, and the tune has 3 rows"},
	} {
		if _, err := text.Read(strings.Replace(listed, `"source":[2,-1,-1]`, one.to,
			1)); err == nil || err.Error() != one.line {
			t.Errorf("%s reports %v, and SPEC.md 1.11 has %q", one.to, err, one.line)
		}
	}
}

// A start whose target is -1 runs on the target its timer keeps, and where
// the timer keeps none it is an error of the structure; an emitter writes -1
// for a start of no target (SPEC.md 1.7, json.md 6.2).
func TestAStartOfTarget1RunsOnTheTargetItsTimerKeeps(t *testing.T) {
	again := strings.Replace(strings.Replace(thirteen, `"source":[1,-1,-1]`,
		`"source":[1,1,-1]`, 1), "[60,61,-1]", "[60,-1,-1]", 1)
	multi, err := text.Read(again)
	if err != nil {
		t.Fatal(err)
	}
	tune := multi.Tunes[0]
	if start := tune.Table.Rows[1].Operations[ymxs.TimerA].(ymxs.Start); start.Target != nil {
		t.Errorf("the start of row 1 reads with the target %v", start.Target)
	}
	if said := check.Tune(tune); len(said) != 0 {
		t.Errorf("the timer keeps setR8, and the check reports %q", said)
	}
	if said := text.Write(multi); !strings.Contains(said, `"target": [8,-2],`) {
		t.Errorf("the start of no target is written as\n%s", said)
	}
	line := "tune 1: row 0: Timer A: a start of no target, and this timer keeps none"
	if _, err := text.Read(strings.Replace(thirteen, "[8,-1,-1]", "[-1,-1,-1]", 1)); err ==
		nil || err.Error() != line {
		t.Errorf("a start of no target reports %v, and SPEC.md 1.11 has %q", err, line)
	}
}

// The mapping of a timer object of this version is an object of a column a
// register, r0 to r13, each the number of the part a row sets and -1 where
// it leaves it, read in register order between deferred and first; a key
// other than those is skipped, and a part outside the transformations of the
// tune is an error of the structure (json.md 6.7, 8.1).
func TestTheMappingIsAnObjectOfAColumnARegister(t *testing.T) {
	mapped := strings.Replace(strings.Replace(thirteen, `"transformations":[]`,
		`"transformations":[{"name":"half","entries":`+half()+`}]`, 1), `"stop"`,
		`"mapping":{"r8":[1,0,-1],"r10":[-1,1,-1]},"stop"`, 1)
	multi, err := text.Read(mapped)
	if err != nil {
		t.Fatal(err)
	}
	rows := multi.Tunes[0].Table.Rows
	if start := rows[0].Operations[ymxs.TimerA].(ymxs.Start); !maps.Equal(
		start.Change.Mapping, map[ymxs.Register]int{ymxs.R8: 1}) {
		t.Errorf("the start maps through %v", start.Change.Mapping)
	}
	change := rows[1].Operations[ymxs.TimerA].(ymxs.Change)
	if change.Count == nil || *change.Count != 61 || change.Prescaler != nil ||
		!maps.Equal(change.Mapping, map[ymxs.Register]int{ymxs.R8: 0, ymxs.R10: 1}) {
		t.Errorf("row 1 reads as %#v", change)
	}
	said := text.Write(multi)
	if each := "        \"mapping\": {\n          \"r8\": [1,0,-1],\n" +
		"          \"r10\": [-1,1,-1]\n        },\n        \"stop\""; !strings.Contains(said,
		each) {
		t.Errorf("the text has no %q:\n%s", each, said)
	}
	same := func(a, b string) bool {
		one, err := text.Read(a)
		if err != nil {
			t.Fatal(err)
		}
		two, err := text.Read(b)
		if err != nil {
			t.Fatal(err)
		}
		return reflect.DeepEqual(one, two)
	}
	if !same(mapped, strings.Replace(mapped, `"r10"`, `"r14":["x"],"r10"`, 1)) {
		t.Error("a reader skips r14")
	}
	if !same(strings.Replace(mapped, `"mapping":{"r8":[1,0,-1],"r10":[-1,1,-1]},`,
		`"mapping":{"r8":[1,-1,-1]},`, 1), strings.Replace(strings.Replace(mapped,
		"[-1,1,-1]", "[-1,-1,-1]", 1), "[1,0,-1]", "[1,-1,-1]", 1)) {
		t.Error("a column of -1 at a row sets no part there")
	}
	for _, one := range []struct {
		pairs []string
		line  string
	}{
		{[]string{`{"r8":[1,0,-1],"r10":[-1,1,-1]}`, "5"},
			"Timer A's mapping is 5, and this form requires a column a register"},
		{[]string{"[1,0,-1]", "5"},
			"Timer A's mapping r8 is 5, and this form requires a column"},
		{[]string{"[1,0,-1]", "[1,0]"},
			"Timer A's mapping r8 is 2 values long, and the tune has 3 rows"},
		{[]string{"[-1,1,-1]", `[-1,"x",-1]`},
			`Timer A's mapping r10 at row 1 is "x", and this form requires a whole number`},
		{[]string{"[1,0,-1]", "[1.5,0,-1]", "[-1,1,-1]", `[-1,"x",-1]`},
			"Timer A's mapping r8 at row 0 is 1.5, and this form requires a whole number"},
		{[]string{"[1,0,-1]", "[1.5,0,-1]", `"mapping"`, `"deferred":[0,-1,-1],"mapping"`},
			"timerA deferred at row 0 is 0, and deferred is 1 or -1"},
		{[]string{"[-1,1,-1]", "[-1,2,-1]"}, "tune 1: row 1: Timer A: a mapping through" +
			" transformation 2, and the tune has 1"},
		{[]string{"[1,0,-1]", "[-2,0,-1]"},
			"Timer A's mapping r8 is 4 values long, and the tune has 3 rows"},
		{[]string{"[-1,1,-1]", "[-1,1,0]"},
			"row 2 stops Timer A and sets mapping, and a stop sets no field"},
	} {
		in := mapped
		for at := 0; at < len(one.pairs); at += 2 {
			if !strings.Contains(in, one.pairs[at]) {
				t.Fatalf("the tune has no %q", one.pairs[at])
			}
			in = strings.Replace(in, one.pairs[at], one.pairs[at+1], 1)
		}
		if _, err := text.Read(in); err == nil || err.Error() != one.line {
			t.Errorf("reports %v, and json.md 8.1 has %q", err, one.line)
		}
	}
}

// runs is a tune of version 15 of six rows with a run in every kind of
// column of runs: a register, a sync length, each column of a timer object
// and a column of its mapping. Timer A starts at row 0, changes its
// prescaler and its count at row 2 and its mapping at row 3, starts again,
// deferred, at row 4 and stops at row 5; the column of syncs is 0 and 1
// without runs. The tune of the Java tree's TextTest.RUNS.
const runs = `{"format":"ymxs","version":15,"tunes":[{"title":"runs","composer":"",
	"writer":"TextTest","rate":50,"rows":6,"repeat":0,
	"sources":[{"name":"square","repeat":0,"values":[13,0]}],
	"transformations":[{"name":"half",
	"entries":[0,0,1,1,2,2,3,3,4,4,5,5,6,6,7,7]}],
	"registers":{"r7":[56,-4,62],"r8":[-5,12]},
	"syncs":{"a":[1,0,0,0,0,1]},"syncSteps":{"a":[-2,4,-3]},
	"timerA":{"source":[1,-3,1,-1],"target":[8,-5],"prescaler":[50,-1,100,-3],
	"count":[60,-1,61,-1,62,-1],"timerReset":[1,-3,1,-1],"placeReset":[1,-5],
	"deferred":[-4,1,-1],"mapping":{"r8":[1,-2,0,-2]},"first":[0,-5],
	"last":[1,-5],"stop":[-5,1]}}]}`

// readRuns is the multi of the text, which reads.
func readRuns(t *testing.T, said string) ymxs.Multi {
	t.Helper()
	multi, err := text.Read(said)
	if err != nil {
		t.Fatal(err)
	}
	return multi
}

// An element -n of a column of registers, of syncSteps, of a timer object
// and of its mapping is n cells of -1, and an emitter emits each run of cells
// of -1 as one element, so the tune read from its runs or from its cells
// writes the one text (json.md 1.9).
func TestARunIsReadAndWrittenInEveryColumnOfRuns(t *testing.T) {
	read := readRuns(t, runs)
	if !reflect.DeepEqual(read, readRuns(t, expanded(runs))) {
		t.Error("the runs read as other than their cells")
	}
	said := text.Write(read)
	if squeezed(said) != squeezed(runs) {
		t.Errorf("each run writes as one element:\n%s", said)
	}
	if text.Write(readRuns(t, expanded(runs))) != said {
		t.Error("the cells write as other than runs")
	}
	if text.Write(readRuns(t, said)) != said {
		t.Error("the text writes back as another")
	}
	beside := strings.NewReplacer("[56,-4,62]", "[56,-2,-2,62]", "[8,-5]", "[8,-1,-3,-1]")
	if !reflect.DeepEqual(read, readRuns(t, beside.Replace(runs))) {
		t.Error("two runs side by side read as other than one run")
	}
	rows := read.Tunes[0].Table.Rows
	if !maps.Equal(rows[5].Registers, map[ymxs.Register]int{ymxs.R7: 62, ymxs.R8: 12}) {
		t.Errorf("row 5 sets %v", rows[5].Registers)
	}
	if !maps.Equal(rows[2].SyncSteps, map[ymxs.Voice]int{ymxs.VoiceA: 4}) {
		t.Errorf("row 2 sets the sync lengths %v", rows[2].SyncSteps)
	}
	if change, ok := rows[2].Operations[ymxs.TimerA].(ymxs.Change); !ok ||
		change.Prescaler == nil || *change.Prescaler != ymxs.By100 || change.Count == nil ||
		*change.Count != 61 || len(change.Mapping) != 0 || change.Cut != nil ||
		change.TimerReset || change.PlaceReset {
		t.Errorf("row 2 reads as %#v", rows[2].Operations[ymxs.TimerA])
	}
	if change, ok := rows[3].Operations[ymxs.TimerA].(ymxs.Change); !ok ||
		change.Prescaler != nil || change.Count != nil || !maps.Equal(change.Mapping,
		map[ymxs.Register]int{ymxs.R8: 0}) || change.TimerReset || change.PlaceReset {
		t.Errorf("row 3 reads as %#v", rows[3].Operations[ymxs.TimerA])
	}
	if start, ok := rows[4].Operations[ymxs.TimerA].(ymxs.Start); !ok || !start.Deferred ||
		start.Target != nil {
		t.Errorf("row 4 reads as %#v", rows[4].Operations[ymxs.TimerA])
	}
	if _, ok := rows[5].Operations[ymxs.TimerA].(ymxs.Stop); !ok {
		t.Errorf("row 5 reads as %#v", rows[5].Operations[ymxs.TimerA])
	}
	if len(rows[1].Registers) != 0 || len(rows[1].Operations) != 0 ||
		len(rows[1].SyncSteps) != 0 || rows[1].Syncs != [3]bool{} {
		t.Errorf("row 1 reads as %#v", rows[1])
	}
}

// A column of runs alone is a column of -1, as an absent column is, and an
// emitter leaves it out (json.md 1.9, 5.2, 5.5, 6.1).
func TestAColumnOfRunsAloneIsAnAbsentColumn(t *testing.T) {
	alone := strings.NewReplacer(`"r8":[-5,12]`, `"r8":[-5,12],"r9":[-6]`,
		`"syncSteps":{"a":[-2,4,-3]}`, `"syncSteps":{"a":[-2,4,-3],"b":[-6]}`,
		`"r8":[1,-2,0,-2]}`, `"r8":[1,-2,0,-2],"r9":[-6]}`,
		"}}]}", `},"timerB":{"source":[-6],"stop":[-6]}}]}`).Replace(runs)
	if !reflect.DeepEqual(readRuns(t, runs), readRuns(t, alone)) {
		t.Error("a column of runs alone reads as other than an absent column")
	}
	if text.Write(readRuns(t, alone)) != text.Write(readRuns(t, runs)) {
		t.Error("a column of runs alone is written")
	}
}

// The cells of a column, its runs read, are R in number: a run past the last
// row, or a column of fewer cells, is the line of its length, L the cells
// once its runs are read, and an element that is not a whole number is the
// line of the row of its cell (json.md 1.9, 8.1). The lines are those of the
// Java tree's TextTest.
func TestARunPastTheLastRowIsTheLineOfItsLength(t *testing.T) {
	for _, one := range []struct{ from, to, line string }{
		{"[56,-4,62]", "[56,-5,62]", "r7 is 7 values long, and the tune has 6 rows"},
		{"[-5,12]", "[-4,12]", "r8 is 5 values long, and the tune has 6 rows"},
		{"[56,-4,62]", "[56,-2147483648]",
			"r7 is 2147483649 values long, and the tune has 6 rows"},
		{"[-2,4,-3]", "[-2,4,-4]", "syncSteps a is 7 values long, and the tune has 6 rows"},
		{"[60,-1,61,-1,62,-1]", "[60,-1,61,-1,62,-2]",
			"Timer A's count is 7 values long, and the tune has 6 rows"},
		{"[-5,1]", "[-6,1]", "Timer A's stop is 7 values long, and the tune has 6 rows"},
		{"[1,-2,0,-2]", "[1,-2,0,-3]",
			"Timer A's mapping r8 is 7 values long, and the tune has 6 rows"},
		{"[56,-4,62]", `[56,-4,"x"]`,
			`r7 at row 5 is "x", and this form requires a whole number`},
		{"[-2,4,-3]", "[-2,4,2.5,-2]",
			"syncSteps a at row 3 is 2.5, and this form requires a whole number"},
		{"[50,-1,100,-3]", `[50,-1,100,-2,"x"]`,
			`Timer A's prescaler at row 5 is "x", and this form requires a whole number`},
		{"[1,-2,0,-2]", "[1,-2,0,1.5,-1]",
			"Timer A's mapping r8 at row 4 is 1.5, and this form requires a whole number"},
		{"[56,-4,62]", "[56,3000000000,-3,62]",
			"r7 at row 1 is 3000000000, and this form requires a whole number"},
		{"[56,-4,62]", "[56,-4,-3000000000]",
			"r7 at row 5 is -3000000000, and this form requires a whole number"},
	} {
		if !strings.Contains(runs, one.from) {
			t.Fatalf("the tune has no %q", one.from)
		}
		if _, err := text.Read(strings.Replace(runs, one.from, one.to, 1)); err == nil ||
			err.Error() != one.line {
			t.Errorf("%s reports %v, and json.md 8.1 has %q", one.to, err, one.line)
		}
	}
}

// A column of syncs is 0 and 1 without runs, and a column of a file of
// version 12 or before has an element a cell: there a value below -1 is read
// as that version reads it (json.md 1.9, 5.3, 5.4).
func TestARunIsOfAColumnOfRunsOfVersion13Alone(t *testing.T) {
	for _, one := range []struct{ in, line string }{
		{strings.Replace(runs, "[1,0,0,0,0,1]", "[1,0,-2,0,0,1]", 1),
			"syncs a at row 2 is -2, and a sync is 0 or 1"},
		{strings.Replace(runs, "[1,0,0,0,0,1]", "[1,-4,1]", 1),
			"syncs a is 3 values long, and the tune has 6 rows"},
		{strings.Replace(twelveSteps, "[56,-1,-1,-1]", "[56,-2,-1,-1]", 1),
			"tune 1: row 1: R7 is 0 to 63, and this row sets it to -2"},
		{strings.Replace(twelveSteps, "[56,-1,-1,-1]", "[56,-3]", 1),
			"r7 is 2 values long, and the tune has 4 rows"},
	} {
		if _, err := text.Read(one.in); err == nil || err.Error() != one.line {
			t.Errorf("reports %v, and json.md 8.1 has %q", err, one.line)
		}
	}
}

// A run is one element of the layout of json.md 9.6: a column wraps after
// every twentieth element.
func TestARunIsOneElementOfALine(t *testing.T) {
	rows := make([]ymxs.Row, 33)
	for at := range rows {
		rows[at] = ymxs.NewRow(map[ymxs.Register]int{})
		if at%3 == 0 {
			rows[at] = ymxs.NewRow(map[ymxs.Register]int{ymxs.R0: at})
		}
	}
	said := text.Write(ymxs.NewMulti(ymxs.Tune{Writer: "t", Rate: 50,
		Table: ymxs.Repeating(rows, 0)}))
	column := "\"r0\": [0,-2,3,-2,6,-2,9,-2,12,-2,15,-2,18,-2,21,-2,24,-2,27,-2,\n" +
		"          30,-2]"
	if !strings.Contains(said, column) {
		t.Errorf("the text has no %q:\n%s", column, said)
	}
	if text.Write(readRuns(t, said)) != said {
		t.Errorf("the text writes back as another")
	}
}

// squeezed is the text without its white space.
func squeezed(said string) string {
	return strings.Join(strings.Fields(said), "")
}

// expanded is the text with each element -n below -1 of an array written as
// n elements of -1, the cells of its runs (json.md 1.9).
func expanded(said string) string {
	var b strings.Builder
	last := 0
	for _, at := range regexp.MustCompile(`[\[,]\s*-(\d+)`).FindAllStringSubmatchIndex(said,
		-1) {
		if at[1] < len(said) && strings.ContainsRune(".eE", rune(said[at[1]])) {
			continue
		}
		cells, _ := strconv.Atoi(said[at[2]:at[3]])
		if cells < 2 {
			continue
		}
		b.WriteString(said[last : at[2]-1])
		b.WriteString(strings.TrimSuffix(strings.Repeat("-1,", cells), ","))
		last = at[1]
	}
	b.WriteString(said[last:])
	return b.String()
}

// before is the text before the first member named, or the whole text.
func before(said, named string) string {
	if at := strings.Index(said, `"`+named+`"`); at >= 0 {
		return said[:at]
	}
	return said
}

// A row's syncs are syncs, a column of 0 and 1 for each voice some row
// syncs, and the targets syncToneA to syncToneC are 25 to 27; in a file of
// version 9 or before syncs is an error of the form (json.md 2.4, 5.4). The
// kit's tune of them, of version 10, writes back as it reads at this
// writer's version, its timer objects of a column a field.
func TestASyncCrossesTheForm(t *testing.T) {
	said, err := os.ReadFile("../../doc/conformance/tunes/sync.json")
	if err != nil {
		t.Fatal(err)
	}
	read, err := text.Read(string(said))
	if err != nil {
		t.Fatal(err)
	}
	same := strings.Replace(string(said), `"version": 10,`,
		fmt.Sprintf(`"version": %d,`, text.Version), 1)
	if written := text.Write(read); squeezed(expanded(before(written, "timerA"))) !=
		squeezed(before(same, "timerA")) || !strings.Contains(written,
		"\"source\": [-1,0,-6],\n        \"target\": [-1,25,-6],") {
		t.Errorf("the kit's sync tune writes back as\n%s", written)
	}
	rows := read.Tunes[0].Table.Rows
	if rows[0].Syncs != [3]bool{true, true, true} || rows[5].Syncs != [3]bool{true, false,
		false} || rows[1].Syncs != [3]bool{} {
		t.Errorf("the syncs read as %v, %v and %v", rows[0].Syncs, rows[5].Syncs,
			rows[1].Syncs)
	}
	nine := strings.Replace(string(said), `"version": 10`, `"version": 9`, 1)
	if _, err := text.Read(nine); err == nil ||
		err.Error() != "syncs, and version 9 has no syncs" {
		t.Errorf("a file of version 9 with syncs reads as %v", err)
	}
}

// The sync lengths a row sets are syncSteps, a column for each voice some row
// sets a length of, -1 where the row leaves it; a row that sets a length of 1
// has 1. In a file of version 11 or before it is an error of the form, and a
// value outside 1 to 16 an error of the structure (json.md 2.4, 5.5). The
// kit's tune of them, of version 12, reads as the lengths its rows set and
// writes back at this writer's version.
func TestASyncLengthCrossesTheForm(t *testing.T) {
	said, err := os.ReadFile("../../doc/conformance/tunes/sync-steps.json")
	if err != nil {
		t.Fatal(err)
	}
	read, err := text.Read(string(said))
	if err != nil {
		t.Fatal(err)
	}
	twelve := "\"syncSteps\": {\n" +
		"        \"a\": [1,2,8,1,3,1,1,1],\n" +
		"        \"b\": [3,1,1,1,16,1,1,1],\n" +
		"        \"c\": [1,1,1,1,1,2,1,1]\n"
	thirteen := "\"syncSteps\": {\n" +
		"        \"a\": [-1,2,8,1,3,1,-1,-1],\n" +
		"        \"b\": [3,1,-1,-1,16,1,-1,-1],\n" +
		"        \"c\": [-1,-1,-1,-1,-1,2,1,-1]\n"
	if !strings.Contains(string(said), twelve) {
		t.Fatalf("the kit's tune has no %s", twelve)
	}
	same := strings.Replace(strings.Replace(string(said), `"version": 12,`,
		fmt.Sprintf(`"version": %d,`, text.Version), 1), twelve, thirteen, 1)
	written := text.Write(read)
	if squeezed(expanded(before(written, "timerA"))) != squeezed(before(same, "timerA")) {
		t.Errorf("the kit's tune of sync lengths writes back as\n%s", written)
	}
	rows := read.Tunes[0].Table.Rows
	for at, sets := range []map[ymxs.Voice]int{{ymxs.VoiceB: 3},
		{ymxs.VoiceA: 2, ymxs.VoiceB: 1}, {ymxs.VoiceA: 8}, {ymxs.VoiceA: 1},
		{ymxs.VoiceA: 3, ymxs.VoiceB: 16}, {ymxs.VoiceA: 1, ymxs.VoiceB: 1, ymxs.VoiceC: 2},
		{ymxs.VoiceC: 1}, {}} {
		if !maps.Equal(rows[at].SyncSteps, sets) {
			t.Errorf("row %d sets the sync lengths %v", at, rows[at].SyncSteps)
		}
	}
	if steps := ymxs.Steps(rows[7], ymxs.VoiceA, 1); steps != 1 {
		t.Errorf("a voice the row leaves has a sync length of %d", steps)
	}
	back, err := text.Read(written)
	if err != nil || text.Write(back) != written {
		t.Errorf("the text of this version reads back as %v", err)
	}
	one := strings.Replace(written, `"a": [-1,2,8,1,3,1,-2],`, `"a": [1,2,8,1,3,1,-2],`, 1)
	ones, err := text.Read(one)
	if err != nil || ones.Tunes[0].Table.Rows[0].SyncSteps[ymxs.VoiceA] != 1 ||
		text.Write(ones) != one {
		t.Errorf("a row that sets a sync length of 1 reads as %v", err)
	}
	eleven := strings.Replace(string(said), `"version": 12`, `"version": 11`, 1)
	if _, err := text.Read(eleven); err == nil ||
		err.Error() != "syncSteps, and version 11 has no sync lengths" {
		t.Errorf("a file of version 11 with sync lengths reads as %v", err)
	}
	a := `"a": [1,2,8,1,3,1,1,1],`
	half := strings.Replace(string(said), a, `"a": [1,2.5,8,1,3,1,1,1],`, 1)
	if _, err := text.Read(half); err == nil || err.Error() !=
		"syncSteps a at row 1 is 2.5, and this form requires a whole number" {
		t.Errorf("a sync length of 2.5 reads as %v", err)
	}
	outside := strings.Replace(string(said), a, `"a": [0,17,8,1,3,1,1,1],`, 1)
	if _, err := text.Read(outside); err == nil || err.Error() !=
		"tune 1: row 0: a sync length of 0 for voice A: a sync is 1 to 16 steps\n"+
			"tune 1: row 1: a sync length of 17 for voice A: a sync is 1 to 16 steps" {
		t.Errorf("sync lengths of 0 and 17 read as %v", err)
	}
	last := strings.Replace(written, `"a": [-1,2,8,1,3,1,-2],`, `"a": [-1,2,8,1,3,1,-1,17],`,
		1)
	if _, err := text.Read(last); err == nil || err.Error() !=
		"tune 1: row 7: a sync length of 17 for voice A: a sync is 1 to 16 steps" {
		t.Errorf("a sync length of 17 at row 7 reads as %v", err)
	}
}

// twelveSteps is a tune of version 12 of four rows repeating to row 1, with
// the sync lengths of voice A at its rows 2, 2, 2 and 3 and of voice C 1, 1,
// 1 and 5 (json.md 5.5).
const twelveSteps = `{"format":"ymxs","version":12,"tunes":[{"title":"t","composer":"",
	"writer":"TextTest","rate":50,"rows":4,"repeat":1,"sources":[],
	"transformations":[],"registers":{"r7":[56,-1,-1,-1]},
	"syncSteps":{"a":[2,2,2,3],"c":[1,1,1,5]}}]}`

// A file of version 12 has the sync length of each voice at each row, and
// reads as the lengths the rows set, so each frame has the length of its row
// in every pass: each row sets the length of a voice where it differs from
// its length at the row before, row 0 from 1, and the repeat row also where
// it differs from its length at the last row, voice C's 1 there (json.md
// 5.5).
func TestASyncLengthOfVersionTwelveReadsAsTheLengthsTheRowsSet(t *testing.T) {
	read, err := text.Read(twelveSteps)
	if err != nil {
		t.Fatal(err)
	}
	rows := read.Tunes[0].Table.Rows
	for at, sets := range []map[ymxs.Voice]int{{ymxs.VoiceA: 2},
		{ymxs.VoiceA: 2, ymxs.VoiceC: 1}, {}, {ymxs.VoiceA: 3, ymxs.VoiceC: 5}} {
		if !maps.Equal(rows[at].SyncSteps, sets) {
			t.Errorf("row %d sets the sync lengths %v", at, rows[at].SyncSteps)
		}
	}
	if repeat, repeats := read.Tunes[0].Table.Repeat(); !repeats || repeat != 1 {
		t.Errorf("the tune repeats to %d, %v", repeat, repeats)
	}
	written := text.Write(read)
	if !strings.Contains(written, `"a": [2,2,-1,3],`) ||
		!strings.Contains(written, `"c": [-1,1,-1,5]`) {
		t.Errorf("the tune of version 12 writes as\n%s", written)
	}
	wrong := strings.Replace(twelveSteps, "[2,2,2,3]", "[17,17,17,3]", 1)
	if _, err := text.Read(wrong); err == nil || err.Error() !=
		"tune 1: row 0: a sync length of 17 for voice A: a sync is 1 to 16 steps\n"+
			"tune 1: row 1: a sync length of 17 for voice A: a sync is 1 to 16 steps" {
		t.Errorf("a length outside 1 to 16 is the line of each row that sets it, row 0"+
			" and the repeat row, and reads as %v", err)
	}
}

// A file of version 11 has a row's even syncs as evenSyncs, a column of 0
// and 1 for each voice, each 1 a sync length of 2 at the row, read as a file
// of version 12 is; in a file of another version it is an error of the form
// (json.md 2.4, 5.5). The kit's tune of them writes back at this writer's
// version with the sync lengths its rows set.
func TestAnEvenSyncOfVersionElevenReadsAsTwoSteps(t *testing.T) {
	said, err := os.ReadFile("../../doc/conformance/tunes/even-syncs.json")
	if err != nil {
		t.Fatal(err)
	}
	read, err := text.Read(string(said))
	if err != nil {
		t.Fatal(err)
	}
	written := text.Write(read)
	if !strings.Contains(written, "\"syncSteps\": {\n"+
		"        \"a\": [-2,2,-1,1,-3],\n"+
		"        \"b\": [-4,2,1,-2],\n"+
		"        \"c\": [-6,2,1]\n") ||
		strings.Contains(written, "evenSyncs") {
		t.Errorf("the kit's tune of even syncs writes back as\n%s", written)
	}
	rows := read.Tunes[0].Table.Rows
	for at, sets := range []map[ymxs.Voice]int{{}, {}, {ymxs.VoiceA: 2}, {},
		{ymxs.VoiceA: 1, ymxs.VoiceB: 2}, {ymxs.VoiceB: 1}, {ymxs.VoiceC: 2},
		{ymxs.VoiceC: 1}} {
		if !maps.Equal(rows[at].SyncSteps, sets) {
			t.Errorf("row %d sets the sync lengths %v", at, rows[at].SyncSteps)
		}
	}
	for _, version := range []int{10, text.Version} {
		other := strings.Replace(string(said), `"version": 11`,
			fmt.Sprintf(`"version": %d`, version), 1)
		if _, err := text.Read(other); err == nil || err.Error() !=
			fmt.Sprintf("evenSyncs, and version %d has no even syncs", version) {
			t.Errorf("a file of version %d with even syncs reads as %v", version, err)
		}
	}
	two := strings.Replace(string(said), `"a": [0,0,1,1,0,0,0,0],`, `"a": [0,0,2,1,0,0,0,0],`, 1)
	if _, err := text.Read(two); err == nil ||
		err.Error() != "evenSyncs a at row 2 is 2, and an even sync is 0 or 1" {
		t.Errorf("an even sync of 2 reads as %v", err)
	}
}

// syncVoice is a start of a whole period on syncVoiceA: a source of three
// values a row on Timer A from row 0 with timerReset set, so step 3 starts a
// whole period and step 5 syncs voice A, at the length 4 row 0 sets (SPEC.md
// 3.9.5, 4.3); row 1 changes the count and leaves the length, and row 2 sets
// it to 1 and stops the timer.
func syncVoice() ymxs.Tune {
	notes := ymxs.Source{Name: "notes", Table: ymxs.Repeating([][]int{{100, 1, 15},
		{90, 1, 12}}, 0)}
	start := ymxs.Starting(1, ymxs.SetVoice{Voice: ymxs.VoiceA, Sync: true}, ymxs.By4, 100,
		true, true, false, nil, ymxs.Whole(notes))
	rows := []ymxs.Row{
		{Registers: map[ymxs.Register]int{ymxs.R7: 62},
			Operations: map[ymxs.Timer]ymxs.Operation{ymxs.TimerA: start},
			SyncSteps:  map[ymxs.Voice]int{ymxs.VoiceA: 4}},
		on(ymxs.Bend(ymxs.By4, 90)),
		{Operations: map[ymxs.Timer]ymxs.Operation{ymxs.TimerA: ymxs.Stop{}},
			SyncSteps: map[ymxs.Voice]int{ymxs.VoiceA: 1}},
	}
	return ymxs.Tune{Title: "sync voice", Writer: "TextTest", Rate: 50,
		Sources: []ymxs.Source{notes}, Table: ymxs.Repeating(rows, 0)}
}

// The targets of a voice's period and its volume after a sync are 28 to 30,
// and a file of version 12 or before reaches 0 to 27 (json.md 2.4, 6.6).
func TestASyncVoiceTargetCrossesTheForm(t *testing.T) {
	written := text.Write(ymxs.Multi{Tunes: []ymxs.Tune{syncVoice()}})
	if !strings.Contains(written, `"target": [28,-2],`) ||
		!strings.Contains(written, `"a": [4,-1,1]`) {
		t.Errorf("the tune on syncVoiceA writes as\n%s", written)
	}
	back, err := text.Read(written)
	if err != nil {
		t.Fatal(err)
	}
	start := back.Tunes[0].Table.Rows[0].Operations[ymxs.TimerA].(ymxs.Start)
	if text.Write(back) != written ||
		start.Target != (ymxs.SetVoice{Voice: ymxs.VoiceA, Sync: true}) {
		t.Errorf("the text reads back as\n%s", text.Write(back))
	}
	if said := check.Writing(syncVoice()); len(said) != 0 {
		t.Errorf("a start of a whole period on syncVoiceA reports %q", said)
	}
	twelve := `{"format":"ymxs","version":12,"tunes":[{"title":"t","composer":"",
		"writer":"TextTest","rate":50,"rows":1,"repeat":0,"sources":[],
		"transformations":[],"registers":{},
		"timerA":{"shape":[0],"target":[28],"source":[0],"prescaler":[4],
		"count":[100],"timerReset":[1],"placeReset":[1],"deferred":[0],
		"mapping":[0],"first":[0],"last":[0]}}]}`
	for _, version := range []int{10, 11, 12} {
		for _, target := range []int{28, 30} {
			in := strings.Replace(strings.Replace(twelve, `"version":12`,
				fmt.Sprintf(`"version":%d`, version), 1), "[28]", fmt.Sprintf("[%d]", target), 1)
			line := fmt.Sprintf("target %d, and version %d reaches 0 to 27", target, version)
			if _, err := text.Read(in); err == nil || err.Error() != line {
				t.Errorf("reports %v, and json.md 8.1 has %q", err, line)
			}
		}
	}
	tone, err := text.Read(strings.Replace(twelve, "[28]", "[27]", 1))
	if err != nil {
		t.Fatal(err)
	}
	if start := tone.Tunes[0].Table.Rows[0].Operations[ymxs.TimerA].(ymxs.Start); start.Target !=
		(ymxs.SetTone{Voice: ymxs.VoiceC, Sync: true}) {
		t.Errorf("a target of 27 in a file of version 12 reads as %v", start.Target)
	}
}

// fourteen is thirteen at version 14, with a claim of Timer A at row 0 and
// its restore at row 2, and a claim and a restore of Timer D at row 1, a
// timer of no operation: the tune of the Java tree's TextTest.
const fourteen = `{"format":"ymxs","version":14,"tunes":[{"title":"","composer":"",
	"writer":"t","rate":50,"rows":3,"repeat":0,
	"sources":[{"name":"square","repeat":0,"values":[13,0]}],
	"transformations":[],"registers":{"r7":[56,-1,-1]},
	"timerA":{"source":[1,-1,-1],"target":[8,-1,-1],"prescaler":[50,-1,-1],
	"count":[60,61,-1],"timerReset":[1,-1,-1],"placeReset":[1,-1,-1],
	"stop":[-1,-1,1],"claim":[1,-1,-1],"restore":[-1,-1,1]},
	"timerD":{"claim":[-1,1,-1],"restore":[-1,1,-1]}}]}`

// fifteen is the tune of fourteen at version 15, its claims and its restores
// in one column a timer.
var fifteen = strings.NewReplacer(`"version":14`, `"version":15`,
	`"claim":[1,-1,-1],"restore":[-1,-1,1]`, `"claimRestore":[1,-1,2]`,
	`"claim":[-1,1,-1],"restore":[-1,1,-1]`, `"claimRestore":[-1,3,-1]`).Replace(fourteen)

// with is said with each pair replaced once, a pair said has.
func with(t *testing.T, said string, pairs ...string) string {
	t.Helper()
	for at := 0; at < len(pairs); at += 2 {
		if !strings.Contains(said, pairs[at]) {
			t.Fatalf("the tune has no %q", pairs[at])
		}
		said = strings.Replace(said, pairs[at], pairs[at+1], 1)
	}
	return said
}

// A row's claims and restores are the column claimRestore of a timer object,
// after stop, 1 for a claim plus 2 for a restore, emitted where some row
// claims or restores the timer (json.md 6.1, 6.3).
func TestAClaimAndARestoreCrossTheForm(t *testing.T) {
	multi, err := text.Read(fifteen)
	if err != nil {
		t.Fatal(err)
	}
	rows := multi.Tunes[0].Table.Rows
	d := [4]bool{false, false, false, true}
	if rows[0].Claims != [4]bool{true} || rows[0].Restores != [4]bool{} ||
		rows[1].Claims != d || rows[1].Restores != d ||
		rows[2].Claims != [4]bool{} || rows[2].Restores != [4]bool{true} {
		t.Errorf("the claims and the restores read as %+v", rows)
	}
	runs := strings.NewReplacer(",-1,-1]", ",-2]", "[-1,-1,1]", "[-2,1]")
	if written := text.Write(multi); squeezed(written) != runs.Replace(squeezed(fifteen)) {
		t.Errorf("an emitter emits claimRestore after stop:\n%s", written)
	}
	if said := check.Tune(multi.Tunes[0]); len(said) != 0 {
		t.Errorf("the tune is checked as %v", said)
	}
	if plain, err := text.Read(thirteen); err != nil ||
		strings.Contains(text.Write(plain), "claim") {
		t.Errorf("a tune whose rows claim no timer has a claim column: %v", err)
	}
	stopped, err := text.Read(with(t, fifteen, "[1,-1,2]", "[1,2,3]"))
	if err != nil {
		t.Fatal(err)
	}
	last := stopped.Tunes[0].Table.Rows[2]
	if _, ok := last.Operations[ymxs.TimerA].(ymxs.Stop); !ok || !last.Claims[ymxs.TimerA] ||
		!last.Restores[ymxs.TimerA] {
		t.Errorf("a row that claims a timer, stops it and restores it reads as %+v", last)
	}
}

// A file of version 14 has the claims and the restores of a timer in two
// columns, claim and restore, each 1 at a row that sets it, and reads as the
// tune of version 15 (json.md 2.4, 6.1).
func TestAFileOfVersion14HasTheClaimsAndTheRestoresInTwoColumns(t *testing.T) {
	for _, pair := range [][2]string{
		{fourteen, fifteen},
		{with(t, fourteen, `"claim":[1,-1,-1]`, `"claim":[1,-1,1]`, `"restore":[-1,-1,1]`,
			`"restore":[-1,1,1]`), with(t, fifteen, "[1,-1,2]", "[1,2,3]")},
	} {
		old, err := text.Read(pair[0])
		if err != nil {
			t.Fatal(err)
		}
		now, err := text.Read(pair[1])
		if err != nil {
			t.Fatal(err)
		}
		if text.Write(old) != text.Write(now) {
			t.Errorf("a file of version 14 reads as\n%s\nand of version 15 as\n%s",
				text.Write(old), text.Write(now))
		}
	}
}

// A claim or a restore column of another version is an error of the form,
// claim, then restore, then claimRestore, and a cell of claimRestore is 1, 2,
// 3 or -1, verified after the stop of its row (json.md 2.4, 6.4, 7.1, 8.1).
// The lines are those of the Java tree's TextTest.
func TestAClaimColumnOfAnotherVersionIsAnError(t *testing.T) {
	const both = `"claimRestore":[1,-1,2],"restore":[-1,-1,1]`
	for _, one := range []struct{ in, line string }{
		{with(t, fourteen, `"version":14`, `"version":13`),
			"timerA claim, and version 13 has no claims"},
		{with(t, fourteen, `"version":14`, `"version":13`, `,"claim":[1,-1,-1]`, ""),
			"timerA restore, and version 13 has no restores"},
		{with(t, fourteen, `"version":14`, `"version":13`,
			`,"claim":[1,-1,-1],"restore":[-1,-1,1]`, ""),
			"timerD claim, and version 13 has no claims"},
		{with(t, fifteen, `"version":15`, `"version":13`),
			"timerA claimRestore, and version 13 has no claims"},
		{with(t, fifteen, `"version":15`, `"version":3`),
			"timerA claimRestore, and version 3 has no claims"},
		{with(t, fifteen, `"version":15`, `"version":12`, `"claimRestore":[1,-1,2]`, both),
			"timerA restore, and version 12 has no restores"},
		{with(t, fifteen, `"version":15`, `"version":14`),
			"timerA claimRestore, and version 14 has claim and restore"},
		{with(t, fourteen, `"restore":[-1,-1,1]`, both),
			"timerA claimRestore, and version 14 has claim and restore"},
		{with(t, fourteen, `"version":14`, `"version":15`),
			"timerA claim, and version 15 has claimRestore"},
		{with(t, fifteen, `"claimRestore":[1,-1,2]`, both),
			"timerA restore, and version 15 has claimRestore"},
		{with(t, fourteen, `"claim":[1,-1,-1]`, `"claim":[2,-1,-1]`),
			"timerA claim at row 0 is 2, and claim is 1 or -1"},
		{with(t, fourteen, `"restore":[-1,1,-1]`, `"restore":[-1,0,-1]`),
			"timerD restore at row 1 is 0, and restore is 1 or -1"},
		{with(t, fifteen, "[1,-1,2]", "[1,-1,0]"),
			"timerA claimRestore at row 2 is 0, and claimRestore is 1, 2, 3 or -1"},
		{with(t, fifteen, "[1,-1,2]", "[1,-1,4]"),
			"timerA claimRestore at row 2 is 4, and claimRestore is 1, 2, 3 or -1"},
		{with(t, fifteen, "[1,-1,2]", `[1,-1,"2"]`),
			`Timer A's claimRestore at row 2 is "2", and this form requires a whole number`},
		{with(t, fifteen, "[1,-1,2]", "[1,-2,2]"),
			"Timer A's claimRestore is 4 values long, and the tune has 3 rows"},
		{with(t, fifteen, "[1,-1,2]", "1"),
			"Timer A's claimRestore is 1, and this form requires a column"},
		{with(t, fifteen, `"stop":[-1,-1,1]`, `"stop":[-1,-1,2]`, "[1,-1,2]", "[1,-1,4]"),
			"timerA stop at row 2 is 2, and stop is 1 or -1"},
		{with(t, fourteen, `"timerD":{"claim":[-1,1,-1]`, `"timerD":{"claim":[1,1,-1]`),
			"tune 1: row 1: Timer D: a claim of a timer the tune has already"},
		{with(t, fifteen, "[-1,3,-1]", "[1,3,-1]"),
			"tune 1: row 1: Timer D: a claim of a timer the tune has already"},
	} {
		if _, err := text.Read(one.in); err == nil || err.Error() != one.line {
			t.Errorf("%q reads as %v", one.line, err)
		}
	}
}

// An author and comments are optional texts: a file without them reads
// them empty, a file of any version reads them, and a value other than a
// text is an error of the form (json.md 3.1, 3.2, 8.1).
func TestAnAuthorAndCommentsAreOptionalTexts(t *testing.T) {
	credited := strings.Replace(exampleSeven, `"composer":""`,
		`"author":"Steen","composer":"","comments":"one\ntwo"`, 1)
	multi, err := text.Read(credited)
	if err != nil {
		t.Fatal(err)
	}
	if tune := multi.Tunes[0]; tune.Author != "Steen" || tune.Comments != "one\ntwo" {
		t.Errorf("version 7 reads the author %q and the comments %q", tune.Author,
			tune.Comments)
	}
	plain, err := text.Read(exampleSeven)
	if err != nil {
		t.Fatal(err)
	}
	if tune := plain.Tunes[0]; tune.Author != "" || tune.Comments != "" {
		t.Errorf("a file without them reads %q and %q", tune.Author, tune.Comments)
	}
	for key, line := range map[string]string{
		`"author":3,"composer":""`:      "author is 3, and this form requires a text",
		`"composer":"","comments":null`: "comments is null, and this form requires a text",
	} {
		said := strings.Replace(exampleSeven, `"composer":""`, key, 1)
		if _, err := text.Read(said); err == nil || !strings.Contains(err.Error(), line) {
			t.Errorf("%s reads with %v, and json.md 8.1 has %q", key, err, line)
		}
	}
}
