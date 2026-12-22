package csv_test

import (
	"fmt"
	"maps"
	"os"
	"reflect"
	"regexp"
	"slices"
	"strconv"
	"strings"
	"testing"

	"github.com/odipar/ymxs/go/csv"
	"github.com/odipar/ymxs/go/text"
	"github.com/odipar/ymxs/go/ymxs"
)

var tunes = []string{"circus", "digidrum", "example", "retrigger", "turrican-2", "two-tunes"}

// The two forms write the same tune, so a tune that crosses to the tables
// and back is the JSON it was.
func TestATuneCrossesToTheTablesAndBack(t *testing.T) {
	for _, named := range tunes {
		said, err := os.ReadFile("../../doc/tunes/" + named + ".json")
		if err != nil {
			t.Fatal(err)
		}
		multi, err := text.Read(string(said))
		if err != nil {
			t.Fatalf("%s: %v", named, err)
		}
		written, err := csv.Write(multi)
		if err != nil {
			t.Fatalf("%s: %v", named, err)
		}
		back, err := csv.Read(written)
		if err != nil {
			t.Fatalf("%s: %v", named, err)
		}
		again := text.Write(back)
		if again != string(said) {
			t.Errorf("%s: the tune moved crossing to the tables and back", named)
		}
	}
}

// saved is the file as a spreadsheet saves it (csv.md 1.2 to 1.4): a byte
// order mark, each line filled with commas to the cells of the longest, and
// a carriage return before each line feed.
func saved(said string) string {
	lines := strings.Split(strings.TrimSuffix(said, "\n"), "\n")
	most := 0
	for _, line := range lines {
		most = max(most, len(csv.Cells(line)))
	}
	out := "\uFEFF"
	for _, line := range lines {
		fill := strings.Repeat(",", most-len(csv.Cells(line)))
		if line == `""` {
			line = ""
		}
		out += line + fill + "\r\n"
	}
	return out
}

// Each tune reads as it was from the file a spreadsheet saved, and an
// unnamed transformation and an unnamed source that plays once, each a row
// of empty cells, are rows of it (csv.md 2.1).
func TestAFileASpreadsheetSavedReadsAsTheFileItOpened(t *testing.T) {
	unnamed := fade()
	unnamed.Tunes[0].Transformations[0].Name = ""
	said, err := csv.Write(unnamed)
	if err != nil || !strings.Contains(said, "\n\"\"\n") {
		t.Fatalf("the unnamed transformation writes as %s, %v", said, err)
	}
	files := []string{said}
	for _, name := range tunes {
		file, err := os.ReadFile("../../doc/tunes/" + name + ".json")
		if err != nil {
			t.Fatal(err)
		}
		multi, err := text.Read(string(file))
		if err != nil {
			t.Fatal(err)
		}
		if said, err = csv.Write(multi); err != nil {
			t.Fatal(err)
		}
		files = append(files, said)
	}
	for _, said := range files {
		want, err := csv.Read(said)
		if err != nil {
			t.Fatal(err)
		}
		got, err := csv.Read(saved(said))
		if err != nil || !reflect.DeepEqual(got, want) {
			t.Errorf("the saved file reads as %v, %v, and its file as %v", got, err, want)
		}
	}
}

// A byte order mark at the start of a file is skipped (csv.md 1.2), one
// mark alone.
func TestAByteOrderMarkAtTheStartIsSkipped(t *testing.T) {
	said, err := csv.Write(fade())
	if err != nil {
		t.Fatal(err)
	}
	want, err := csv.Read(said)
	if err != nil {
		t.Fatal(err)
	}
	if got, err := csv.Read("\uFEFF" + said); err != nil || !reflect.DeepEqual(got, want) {
		t.Errorf("the marked text reads as %v, %v", got, err)
	}
	if _, err := csv.Read("\uFEFF\uFEFF" + said); err == nil {
		t.Error("a text of two marks reads as a multi")
	}
}

// The tables of doc/tunes/circus.csv are the tables this writes.
func TestTheDocumentsTablesAreTheTablesThisWrites(t *testing.T) {
	said, err := os.ReadFile("../../doc/tunes/circus.json")
	if err != nil {
		t.Fatal(err)
	}
	tables, err := os.ReadFile("../../doc/tunes/circus.csv")
	if err != nil {
		t.Fatal(err)
	}
	multi, err := text.Read(string(said))
	if err != nil {
		t.Fatal(err)
	}
	written, err := csv.Write(multi)
	if err != nil {
		t.Fatal(err)
	}
	if written != string(tables) {
		t.Errorf("the tables moved:\n%s", written)
	}
}

func TestALineOfCellsReadsBackTheCellsItHasInIt(t *testing.T) {
	for _, one := range []struct {
		line  string
		cells []string
	}{
		{"a,b,c", []string{"a", "b", "c"}},
		{`a,"b,c",d`, []string{"a", "b,c", "d"}},
		{`"he said ""no"""`, []string{`he said "no"`}},
		{"a,,c", []string{"a", "", "c"}},
	} {
		cells := csv.Cells(one.line)
		if len(cells) != len(one.cells) {
			t.Errorf("%s reads as %d cells, and %d are in it", one.line, len(cells),
				len(one.cells))
			continue
		}
		for at, said := range one.cells {
			if cells[at] != said {
				t.Errorf("%s: cell %d is %q, and %q is in it", one.line, at,
					cells[at], said)
			}
		}
	}
}

// A heading line names the table alone, and the line after it names the
// columns, so a column name is over the cells it names.
func TestAHeadingNamesTheTableAndTheLineAfterItTheColumns(t *testing.T) {
	tables, err := os.ReadFile("../../doc/tunes/circus.csv")
	if err != nil {
		t.Fatal(err)
	}
	lines := strings.Split(strings.TrimRight(string(tables), "\n"), "\n")
	opened := 0
	for at, line := range lines {
		if !strings.HasPrefix(line, "###") {
			continue
		}
		opened++
		named := strings.TrimSpace(line[3:])
		if strings.Contains(named, ",") {
			t.Errorf("the heading %q names more than the table", line)
			continue
		}
		columns := len(csv.Cells(lines[at+1]))
		for row := at + 2; row < len(lines) && strings.TrimSpace(lines[row]) != ""; row++ {
			if cells := len(csv.Cells(lines[row])); cells != columns {
				t.Errorf("%s: row %d has %d cells under %d columns", named, row,
					cells, columns)
			}
		}
	}
	if opened != 4 {
		t.Errorf("circus is rows and a comment, so it opens 4 tables and %d were read",
			opened)
	}
}

// A file of the form this replaced, and a table whose name is its last
// line, are both named rather than read as something else.
func TestAHeadingThisDoesNotReadIsNamed(t *testing.T) {
	for _, one := range []struct {
		said string
		of   string
	}{
		{"### multi,format,version,tunes\nymxs,1,1\n", "has a comma in it"},
		{"### multi\n", "names no columns"},
		{"### multi\nformat,version,tunes\nymxs,1,1\n\n### tune\n", "names no columns"},
	} {
		_, err := csv.Read(one.said)
		if err == nil {
			t.Errorf("%q reads, and it is not this form", one.said)
			continue
		}
		if !strings.Contains(err.Error(), one.of) {
			t.Errorf("%q reports %q, and the fault is %q", one.said,
				err, one.of)
		}
	}
}

// TestASourceOfSeveralValuesCrossesTheForms is a tune with a source of
// three values a row: it crosses to the tables and back, and the value
// block names value1, value2 and value3 (csv.md 3.6).
func TestASourceOfSeveralValuesCrossesTheForms(t *testing.T) {
	said := `{"format":"ymxs","version":4,"tunes":[{"title":"","composer":"",
		"writer":"t","rate":50,"rows":2,"repeat":0,
		"sources":[{"name":"a sweep","repeat":0,"values":[[46,1,15],[32,1,13]]}],
		"registers":{"r7":[56,-1]},
		"timerA":{"shape":[0,-1],"target":[17,-1],"source":[1,-1],
		"prescaler":[50,-1],"count":[60,-1],"timerReset":[1,-1],"placeReset":[1,-1]}}]}`
	multi, err := text.Read(said)
	if err != nil {
		t.Fatal(err)
	}
	made, err := csv.Write(multi)
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(made, "row,value1,value2,value3") {
		t.Errorf("the block names the cells it has:\n%s", made)
	}
	if !strings.Contains(made, "0,46,1,15") {
		t.Errorf("and the row is its values:\n%s", made)
	}
	back, err := csv.Read(made)
	if err != nil {
		t.Fatal(err)
	}
	if text.Write(back) != text.Write(multi) {
		t.Errorf("the tune moved crossing to the tables and back:\n%s\n%s",
			text.Write(multi), text.Write(back))
	}
}

// A file of version 3 has one value a row in every source and a target of
// 0 to 13 (json.md 2.4): such a file reads, and a row of several values or
// a target above 13 in one is an error of the form, one line of csv.md 5.1.
func TestAFileOfTheVersionBeforeThisOneReadsItsShapes(t *testing.T) {
	three := `### multi
format,version,tunes
ymxs,3,1

### tune
title,composer,writer,rate,rows,repeat
,,t,50,2,0

### source
name,repeat
a tone,0

### value
row,value
0,13
1,0

### timerA
row,shape,source,target,prescaler,count,timerReset,placeReset
0,0,1,8,50,60,1,1
`
	if _, err := csv.Read(three); err != nil {
		t.Fatalf("a file of version 3 reads: %v", err)
	}
	for _, one := range []struct{ from, to, line string }{
		{"row,value\n0,13\n1,0", "row,value1,value2\n0,13,1\n1,0,1",
			"source a tone has a row of several values, and version 3 has one value a row"},
		{"0,0,1,8,", "0,0,1,14,", "target 14, and version 3 reaches 0 to 13"},
		{"a tone,0\n\n### value\nrow,value\n0,13\n1,0",
			"a\rtone,0\n\n### value\nrow,value1,value2\n0,13,1\n1,0,1",
			`source a\rtone has a row of several values, and version 3 has one value a row`},
	} {
		_, err := csv.Read(strings.Replace(three, one.from, one.to, 1))
		if err == nil || err.Error() != one.line {
			t.Errorf("%q reports %v, and csv.md 5.1 has %q", one.to, err, one.line)
		}
	}
}

// A text with a line feed or a carriage return in it is an error of the
// writing, and the error is the one line of tools.md 7.4: the text with
// each line feed as the two characters \n and each carriage return as \r.
func TestATextWithALineFeedIsAnErrorOfTheWriting(t *testing.T) {
	said, err := os.ReadFile("../../doc/tunes/example.json")
	if err != nil {
		t.Fatal(err)
	}
	multi, err := text.Read(string(said))
	if err != nil {
		t.Fatal(err)
	}
	for _, one := range []struct{ title, reported string }{
		{"a\nb", `a\nb`}, {"a\rb", `a\rb`}, {"a\r\nb", `a\r\nb`},
	} {
		multi.Tunes[0].Title = one.title
		written, err := csv.Write(multi)
		line := "a value with a line feed or a carriage return in it, which this form " +
			"cannot write: " + one.reported
		if err == nil || err.Error() != line || written != "" {
			t.Errorf("a title of %q writes %q and reports %v, and tools.md 7.4 has %q",
				one.title, written, err, line)
		}
	}
}

// example is a block of a document under its clause, after the fence that
// opens it.
func example(t *testing.T, named, clause, fence string) string {
	t.Helper()
	said, err := os.ReadFile("../../doc/" + named)
	if err != nil {
		t.Fatal(err)
	}
	found := regexp.MustCompile("(?s)\\*\\*" + regexp.QuoteMeta(clause) + "\\*\\*.*?" +
		regexp.QuoteMeta(fence) + "\n(.*?)```").FindStringSubmatch(string(said))
	if found == nil {
		t.Fatalf("%s has no example under %s", named, clause)
	}
	return found[1]
}

// The example of csv.md 8 is the tables this writes for the example of
// json.md 10, of version 15, and they read back to that JSON.
func TestTheExampleOfTheDocumentIsTheTablesThisWrites(t *testing.T) {
	json := example(t, "json.md", "10.1", "```json")
	tables := example(t, "csv.md", "8.1", "```")
	if !strings.Contains(tables, "ymxs,15,1") || !strings.Contains(tables,
		",deferred,mapping,first,last,stop\n0,1,8,50,60,1,1,,r8:0,0,1,\n1,,,50,61,,,,,,,\n"+
			"3,,,,,,,,,,,1\n") {
		t.Fatalf("the example is of version 15 with a mapping cell and a cut:\n%s", tables)
	}
	multi, err := text.Read(json)
	if err != nil {
		t.Fatal(err)
	}
	written, err := csv.Write(multi)
	if err != nil {
		t.Fatal(err)
	}
	if written != tables {
		t.Errorf("the tables moved:\n%s", written)
	}
	back, err := csv.Read(tables)
	if err != nil {
		t.Fatal(err)
	}
	if text.Write(back) != json {
		t.Errorf("the tables read as another tune:\n%s", text.Write(back))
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

// fade is a deferred start of a note on setVoiceA, its volume R8 through
// V15, then a bend, two changes of the part of its volume, V05 then the
// identity, then a stop. The tune lists the note, V15 and V05.
func fade() ymxs.Multi {
	note := ymxs.Source{Name: "a note", Table: ymxs.Repeating([][]int{{163, 2, 15},
		{142, 12, 12}}, 0)}
	effect := func(effect ymxs.Operation) ymxs.Row {
		return ymxs.Row{Registers: map[ymxs.Register]int{},
			Operations: map[ymxs.Timer]ymxs.Operation{ymxs.TimerB: effect}}
	}
	rows := []ymxs.Row{
		effect(ymxs.Starting(1, ymxs.SetVoice{Voice: ymxs.VoiceA}, ymxs.By50, 60, true, true,
			true, map[ymxs.Register]int{ymxs.R8: 1}, ymxs.Whole(note))),
		effect(ymxs.Bend(ymxs.By50, 61)),
		effect(ymxs.Remap(map[ymxs.Register]int{ymxs.R8: 2})),
		effect(ymxs.Remap(map[ymxs.Register]int{ymxs.R8: ymxs.Identity})),
		effect(ymxs.Stop{}),
	}
	return ymxs.NewMulti(ymxs.Tune{Title: "a fade", Writer: "by hand", Rate: 50,
		Sources: []ymxs.Source{note}, Transformations: []ymxs.Transformation{volume(15),
			volume(5)}, Table: ymxs.Repeating(rows, 0)})
}

// A tune through transformations crosses to the tables and back: a
// transformation block and an entry block of a row line an entry for each
// transformation, 16 for each volume here, in number order after the
// sources; the mapping cell a pair rN:k for each part the row sets, and
// empty at a change of the count and a stop (csv.md 3.1, 3.9, 6.3).
func TestATuneThroughTransformationsCrossesToTheTablesAndBack(t *testing.T) {
	multi := fade()
	written, err := csv.Write(multi)
	if err != nil {
		t.Fatal(err)
	}
	for _, each := range []string{
		"\n### value\nrow,value1,value2,value3\n0,163,2,15\n1,142,12,12\n\n" +
			"### transformation\nname\nV15\n\n### entry\nkey,entry\n0,0\n1,1\n",
		"\n15,15\n\n### transformation\nname\nV05\n\n### entry\nkey,entry\n0,0\n",
		"\n15,5\n\n### registers\n",
		"### timerB\nrow,source,target,prescaler,count,timerReset,placeReset,deferred," +
			"mapping,first,last,stop\n0,1,17,50,60,1,1,1,r8:1,0,1,\n" +
			"1,,,50,61,,,,,,,\n2,,,,,,,,r8:2,,,\n3,,,,,,,,r8:0,,,\n4,,,,,,,,,,,1\n",
	} {
		if !strings.Contains(written, each) {
			t.Errorf("the tables have no %q:\n%s", each, written)
		}
	}
	back, err := csv.Read(written)
	if err != nil {
		t.Fatal(err)
	}
	if text.Write(back) != text.Write(multi) {
		t.Errorf("the tune moved crossing to the tables and back:\n%s", text.Write(back))
	}
	again, err := csv.Write(back)
	if err != nil || again != written {
		t.Errorf("the tables moved: %v", err)
	}
}

// A reader reads a transformation of any number of entries, 0 included:
// an entry block of E row lines is E entries, and a count outside 1 to 256
// is an error of the structure, the line the check reports after the
// reading, under the number of the transformation (csv.md 3.12, SPEC.md
// 1.11, 1.12 item 2.3).
func TestAReaderReadsATransformationOfAnyNumberOfEntries(t *testing.T) {
	for _, e := range []int{0, 16, 256, 257} {
		multi := fade()
		zeros := ymxs.Transformation{Name: "zeros", Entries: make([]int, e)}
		multi.Tunes[0].Transformations[1] = zeros
		written, err := csv.Write(multi)
		if err != nil {
			t.Fatal(err)
		}
		multi, err = csv.Read(written)
		if len(multi.Tunes) != 1 {
			t.Fatalf("%d entries report %v", e, err)
		}
		change := multi.Tunes[0].Table.Rows[2].Operations[ymxs.TimerB].(ymxs.Change)
		read := multi.Tunes[0].Transformations[1]
		if change.Mapping[ymxs.R8] != 2 || !ymxs.TransformationEqual(read, zeros) {
			t.Errorf("%d entries read as %d", e, len(read.Entries))
		}
		want := ""
		if e == 0 || e == 257 {
			want = fmt.Sprintf("tune 1: transformation 2, zeros: the transformation has"+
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

// In a file of version 6 or before a reader skips a mapping column and
// reads every start with the identity for every register of its target; a
// transformation or an
// entry block there is a block of any other name, its cells unread, and
// shape 3 is an error of the form (csv.md 3.10, 4.1 step 5, 5.1).
func TestAFileOfVersion6SkipsTheMappingAndHasNoTransformationBlock(t *testing.T) {
	written, err := csv.Write(fade())
	if err != nil {
		t.Fatal(err)
	}
	six := shapes(written, 6)
	from := strings.Index(six, "### transformation\n")
	to := strings.Index(six, "### registers\n")
	if from < 0 || to < from {
		t.Fatal("the tables have transformation blocks before the registers")
	}
	// the blocks of the transformations cut, then an entry block in their place
	cut := six[:from] + six[to:]
	entry := six[:from] + "### entry\nkey,entry\n0,x\n\n" + six[to:]
	remapless := strings.Replace(cut, "2,3,,,,,,,,0 0 2,,\n3,3,,,,,,,,0,,\n", "", 1)
	if remapless == cut {
		t.Fatal("the tables have no remaps")
	}
	multi, err := csv.Read(remapless)
	if err != nil {
		t.Fatalf("a file of version 6 reads: %v", err)
	}
	start := multi.Tunes[0].Table.Rows[0].Operations[ymxs.TimerB].(ymxs.Start)
	if mapping := start.Change.Mapping; !maps.Equal(mapping, map[ymxs.Register]int{
		ymxs.R0: 0, ymxs.R1: 0, ymxs.R8: 0}) {
		t.Errorf("the start reads with the mapping %v", mapping)
	}
	if len(multi.Tunes[0].Transformations) != 0 {
		t.Errorf("the tune lists %v", multi.Tunes[0].Transformations)
	}
	for _, one := range []struct{ named, tables, line string }{
		{"a transformation block", six, "tune 1 opens a \"### transformation\" table, which" +
			" this form does not have"},
		{"an entry block", entry, "tune 1 opens a \"### entry\" table, which this form" +
			" does not have"},
		{"shape 3", cut, "row 2 sets shape 3 of an effect, and a shape is 0, 1 or 2"},
	} {
		_, err := csv.Read(one.tables)
		if err == nil || err.Error() != one.line {
			t.Errorf("%s in version 6 reports %v, and csv.md 5.1 has %q", one.named, err,
				one.line)
		}
	}
}

// Each error of the form of a transformation and a mapping is its line of
// csv.md 5.1: a mapping cell verified as whole numbers, one or more, then
// of several a number other than 0 among them, then each 0 to M; CELL the
// cell as read; then, after the cells, the first mapping of another number
// of parts than a target of its timer reads, before the unused
// transformations. The tables are of version 12, where a remap is shape 3.
func TestAnErrorOfTheFormOfAMappingIsItsLine(t *testing.T) {
	tables, err := csv.Write(fade())
	if err != nil {
		t.Fatal(err)
	}
	written := shapes(tables, 12)
	remap := "2,3,,,,,,,,0 0 2,,\n"
	whole := ", and this form requires a whole number a part"
	identity := ", and a mapping of the identity in every part is 0"
	for _, one := range []struct{ from, to, line string }{
		{remap, "2,3,,,,,,,,0 0 3,,\n", "row 2 maps through transformation 3, and the tune" +
			" has 2"},
		{remap, "2,3,,,,,,,,0 -1 x,,\n", `mapping is "0 -1 x"` + whole},
		{remap, "2,3,,,,,,,,0 -1 1,,\n", "row 2 maps through transformation -1, and the" +
			" tune has 2"},
		{remap, "2,3,,,,,,,, \t ,,\n", `mapping is " ` + "\t" + ` "` + whole},
		{remap, "2,3,,,,,,,,,,\n", `mapping is ""` + whole},
		{remap, "2,3,,,,,,,,0 2147483648 1,,\n", `mapping is "0 2147483648 1"` + whole},
		{remap, "2,3,,,,,,,,\" 0  +0 \",,\n", `mapping is " 0  +0 "` + identity},
		{remap, "2,3,,,,,,,,\" 0 +2 0 \",,\n", ""},
		{remap, "2,3,,,,,,,,5,,\n", "row 2 maps through transformation 5, and the tune has 2"},
		{remap, "2,3,,,,,,,,0 2,,\n", "row 2: Timer B: a mapping of 2 parts on setVoiceA," +
			" which reads 3"},
		{remap, "2,3,,,,,,,,1 2 1 2,,\n", "row 2: Timer B: a mapping of 4 parts on" +
			" setVoiceA, which reads 3"},
		{"\n0,0,17,1,50,60,1,1,1,0 0 1,", "\n0,0,17,1,50,60,1,1,1,1,", "row 0: Timer B: a" +
			" mapping of 1 parts on setVoiceA, which reads 3"},
		{remap, "2,5,,,,,,,,0,,\n", "row 2 sets shape 5 of an effect, and a shape is 0, 1, 2," +
			" 3 or 4"},
		{remap, "2,-1,,,,,,,,0,,\n", "row 2 sets shape -1 of an effect, and a shape is 0, 1," +
			" 2, 3 or 4"},
		{remap, "2,4,,,,,,,,0,,\n", `first is "", and this form requires a whole number`},
		{",deferred,mapping,first,last\n", ",deferred,first,last\n", `mapping is ""` + whole},
		{"### transformation\nname\nV05\n", "### transformation\nname\nV05\nV06\n",
			"tune 1 opens a transformation with 2 rows, and one row opens it"},
		{"### transformation\nname\nV15\n\n", "### entry\nkey,entry\n0,1\n\n" +
			"### transformation\nname\nV15\n\n",
			"tune 1 opens entries before any transformation"},
		{"key,entry\n0,0\n1,1\n", "key,entry\n0,0\n1,one\n",
			`entry is "one", and this form requires a whole number`},
		{"key,entry\n0,0\n1,1\n", "key\n0,0\n1,1\n",
			`entry is "", and this form requires a whole number`},
		{"### registers", "### transformation\nname\nV01\n\n### entry\nkey,entry\n" +
			"0,0\n\n### registers", "transformation 3, V01, is used by no row, and a" +
			" transformation a tune does not map through is dropped where this form is read"},
		{"### registers", "### transformations\nname\n", "tune 1 opens a" +
			" \"### transformations\" table, which this form does not have"},
	} {
		if !strings.Contains(written, one.from) {
			t.Fatalf("the tables have no %q", one.from)
		}
		_, err := csv.Read(strings.Replace(written, one.from, one.to, 1))
		if one.line == "" {
			if err != nil {
				t.Errorf("%q reports %v", one.to, err)
			}
			continue
		}
		if err == nil || err.Error() != one.line {
			t.Errorf("%q reports %v, and csv.md 5.1 has %q", one.to, err, one.line)
		}
	}
}

// A transformation name with a line feed in it is an error of the
// writing, as a source name is (tools.md 7.4).
func TestATransformationNameWithALineFeedIsAnErrorOfTheWriting(t *testing.T) {
	multi := fade()
	multi.Tunes[0].Transformations[0].Name = "V\n15"
	line := "a value with a line feed or a carriage return in it, which this form " +
		`cannot write: V\n15`
	if written, err := csv.Write(multi); err == nil || err.Error() != line || written != "" {
		t.Errorf("writes %q and reports %v, and tools.md 7.4 has %q", written, err, line)
	}
}

// A transformation of the empty name is a row line of "", since a reader
// skips a blank line, and crosses back (csv.md 2.5, 6.4).
func TestATransformationOfTheEmptyNameCrossesBack(t *testing.T) {
	multi := fade()
	multi.Tunes[0].Transformations[0].Name = ""
	written, err := csv.Write(multi)
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(written, "### transformation\nname\n\"\"\n") {
		t.Errorf("the empty name is no row line of \"\":\n%s", written)
	}
	back, err := csv.Read(written)
	if err != nil {
		t.Fatalf("the tables read: %v", err)
	}
	if again, err := csv.Write(back); err != nil || again != written {
		t.Errorf("the tables moved: %v", err)
	}
}

// The name of a source or of a transformation in a reported line has each
// carriage return as the two characters \r, so the line is one line
// (SPEC.md 1.12, csv.md 5.1): in the prefix of a transformation, in the
// lines of an unstarted source and an unused transformation of a file of
// version 12, and in the line of a source of two shapes. A line feed ends a
// line of this form (csv.md 1.2), so a name read from one has none in it.
func TestANameInAReportedLineIsOneLine(t *testing.T) {
	written, err := csv.Write(fade())
	if err != nil {
		t.Fatal(err)
	}
	unused := strings.Replace(shapes(written, 12), "\n\n### transformation\nname\nV15\n",
		"\n\n### source\nname,repeat\nx\ry,0\n\n### value\nrow,value\n0,1\n\n"+
			"### transformation\nname\nV15\n", 1)
	unused = strings.Replace(unused, "### registers", "### transformation\nname\nV\r01\n\n"+
		"### entry\nkey,entry\n0,0\n\n### registers", 1)
	for _, one := range []struct{ in, line string }{
		{strings.Replace(written, "name\nV05\n\n### entry\nkey,entry\n0,0\n",
			"name\nV\r05\n\n### entry\nkey,entry\n0,300\n", 1),
			`tune 1: transformation 2, V\r05: entry 0 is 300, and an entry is 0 to 255`},
		{unused, `source 2, x\ry, is started by no row, and a source a tune does not run` +
			" is dropped where this form is read\n" + `transformation 3, V\r01, is used by` +
			` no row, and a transformation a tune does not map through is dropped where` +
			` this form is read`},
		{strings.Replace(strings.Replace(written, "a note,0", "a\r\rnote,0", 1),
			"0,163,2,15\n", "0,163,2\n", 1),
			`source a\r\rnote has rows of 2 and of 3 values, and a source has one shape`},
	} {
		if one.in == written {
			t.Fatalf("the replacement moved no text for %q", one.line)
		}
		_, err := csv.Read(one.in)
		if err == nil || err.Error() != one.line {
			t.Errorf("reports %q, and csv.md 5.1 has %q", err, one.line)
		}
	}
}

// White space is the Unicode property White_Space (csv.md 1.3), and a
// whole number is of the digits 0 to 9 (1.7).
func TestWhiteSpaceIsThePropertyWhiteSpaceAndADigitIs0To9(t *testing.T) {
	written, err := csv.Write(fade())
	if err != nil {
		t.Fatal(err)
	}
	value := "\n0,163,2,15\n"
	for _, white := range []string{" ", "\u0085", " ", " ", "　"} {
		if _, err := csv.Read(strings.Replace(written, value, "\n0,163"+white+",2,15\n",
			1)); err != nil {
			t.Errorf("U+%04X is white space: %v", []rune(white)[0], err)
		}
	}
	for _, one := range []struct{ to, line string }{
		{"\n0,163\u001c,2,15\n", "value1 is \"163\u001c\", and this form requires a" +
			" whole number"},
		{"\n0,١٦٣,2,15\n", "value1 is \"١٦٣\", and this" +
			" form requires a whole number"},
	} {
		_, err := csv.Read(strings.Replace(written, value, one.to, 1))
		if err == nil || err.Error() != one.line {
			t.Errorf("%q reports %v, and csv.md 5.1 has %q", one.to, err, one.line)
		}
	}
}

// cuts is a tune of a start of a wave of six rows under the cut of rows 1
// to 3, a change of the cut to rows 2 to 5, and a stop: the tune of the Java
// tree's TextTest.cuts.
func cuts() ymxs.Multi {
	wave := ymxs.RepeatingSource("wave", []int{0, 5, 10, 15, 10, 5}, 0)
	rows := []ymxs.Row{
		{Operations: map[ymxs.Timer]ymxs.Operation{ymxs.TimerA: ymxs.Starting(1,
			ymxs.Setting(ymxs.R8), ymxs.By4, 100, true, true, false, nil,
			ymxs.Cut{First: 1, Last: 3})}},
		{Operations: map[ymxs.Timer]ymxs.Operation{ymxs.TimerA: ymxs.Recut(
			ymxs.Cut{First: 2, Last: 5})}},
		{Operations: map[ymxs.Timer]ymxs.Operation{ymxs.TimerA: ymxs.Stop{}}},
	}
	return ymxs.NewMulti(ymxs.Tune{Title: "cut", Writer: "a test", Rate: 50,
		Sources: []ymxs.Source{wave}, Table: ymxs.Once(rows)})
}

// The cut of a start and of a change are the cells first and last, empty
// where the row leaves the cut (csv.md 3.9); a file of version 7 has no cut,
// and a reader reads every start under the whole table of its source and a
// shape of 4 as an error of the form, where a file of version 8 reads the
// cells (csv.md 3.10, 5.1).
func TestACutAndARecutCrossTheTables(t *testing.T) {
	written, err := csv.Write(cuts())
	if err != nil {
		t.Fatal(err)
	}
	cells := "first,last,stop\n0,1,8,4,100,1,1,,,1,3,\n1,,,,,,,,,2,5,\n2,,,,,,,,,,,1\n"
	if !strings.Contains(written, cells) {
		t.Errorf("the tables have no %q:\n%s", cells, written)
	}
	back, err := csv.Read(written)
	if err != nil {
		t.Fatal(err)
	}
	if text.Write(back) != text.Write(cuts()) {
		t.Errorf("the tune moved crossing to the tables and back:\n%s", text.Write(back))
	}
	example, err := os.ReadFile("../../doc/tunes/example.csv")
	if err != nil {
		t.Fatal(err)
	}
	seven := shapes(string(example), 7)
	start := "0,0,8,1,50,60,1,1,0,0,0,1"
	if !strings.Contains(seven, "ymxs,7,1") || !strings.Contains(seven, start) {
		t.Fatalf("the example of version 7 is\n%s", seven)
	}
	multi, err := csv.Read(seven)
	if err != nil {
		t.Fatal(err)
	}
	thirteen, err := csv.Read(string(example))
	if err != nil {
		t.Fatal(err)
	}
	if text.Write(multi) != text.Write(thirteen) {
		t.Errorf("the tune of version 7 reads as\n%s", text.Write(multi))
	}
	of := func(multi ymxs.Multi) ymxs.Cut {
		return ymxs.StartCut(multi.Tunes[0],
			multi.Tunes[0].Table.Rows[0].Operations[ymxs.TimerA].(ymxs.Start))
	}
	if cut := of(multi); cut != (ymxs.Cut{First: 0, Last: 1}) {
		t.Errorf("the start of version 7 reads under %v", cut)
	}
	eight, err := csv.Read(strings.Replace(strings.Replace(seven, "ymxs,7,1", "ymxs,8,1", 1),
		start, "0,0,8,1,50,60,1,1,0,0,1,1", 1))
	if err != nil || of(eight) != (ymxs.Cut{First: 1, Last: 1}) {
		t.Errorf("a file of version 8 reads the cells: %v", err)
	}
	line := "row 1 sets shape 4 of an effect, and a shape is 0, 1, 2 or 3"
	four := strings.Replace(seven, "1,1,,,50,61,0,0,,,,", "1,4,,,,,,,,,0,0", 1)
	if _, err := csv.Read(four); err == nil || err.Error() != line {
		t.Errorf("shape 4 in version 7 reports %v, and csv.md 5.1 has %q", err, line)
	}
}

// thirteen is a tune of version 13 in this form: a start of a square on R8 at
// row 0, a change of the count at row 1, and a stop at row 2, the tune of the
// Java tree's CsvTest.
const thirteen = `### multi
format,version,tunes
ymxs,13,1

### tune
title,composer,writer,rate,rows,repeat
,,t,50,3,0

### source
name,repeat
square,0

### value
row,value
0,13
1,0

### registers
row,r7
0,56

### timerA
row,source,target,prescaler,count,timerReset,placeReset,deferred,mapping,first,last,stop
0,1,8,50,60,1,1,,,,,
1,,,,61,,,,,,,
2,,,,,,,,,,,1
`

// A row line of version 13 starts where source is filled, stops where stop is
// 1, changes where another cell is filled, and leaves the timer where every
// cell is empty, replacing an earlier row line of that row; an absent column
// is an empty cell in every row line, and a shape column is one a reader
// skips (csv.md 3.9, 3.10). A timer block has every column.
func TestARowLineOfVersion13StartsChangesStopsOrLeavesTheTimer(t *testing.T) {
	read, err := csv.Read(thirteen)
	if err != nil {
		t.Fatal(err)
	}
	change, ok := read.Tunes[0].Table.Rows[1].Operations[ymxs.TimerA].(ymxs.Change)
	if !ok || change.Count == nil || *change.Count != 61 || change.Prescaler != nil ||
		len(change.Mapping) != 0 || change.Cut != nil || change.TimerReset ||
		change.PlaceReset {
		t.Errorf("row 1 reads as %#v", read.Tunes[0].Table.Rows[1].Operations[ymxs.TimerA])
	}
	json := text.Write(read)
	if back, err := text.Read(json); err != nil || text.Write(back) != json {
		t.Errorf("the tune crosses to JSON: %v", err)
	}
	for _, one := range []struct{ named, tables string }{
		{"a reader skips shape", strings.NewReplacer("row,source,", "row,shape,source,",
			"0,1,8,", "0,7,1,8,", "1,,,,61,", "1,x,,,,61,",
			"2,,,,,,,,,,,1", "2,,,,,,,,,,,,1").Replace(thirteen)},
		{"absent columns are empty cells", strings.NewReplacer(",mapping,first,last,stop",
			",stop", "0,1,8,50,60,1,1,,,,,", "0,1,8,50,60,1,1,,",
			"1,,,,61,,,,,,,", "1,,,,61,,,,", "2,,,,,,,,,,,1", "2,,,,,,,,1").Replace(thirteen)},
		{"a later row line of a row replaces the one before it", strings.Replace(thirteen,
			"1,,,,61,,,,,,,\n", "1,,,,62,,,,,,,\n1,,,,61,,,,,,,\n", 1)},
	} {
		same, err := csv.Read(one.tables)
		if err != nil || text.Write(same) != json {
			t.Errorf("%s: %v", one.named, err)
		}
	}
	left, err := csv.Read(strings.Replace(thirteen, "1,,,,61,,,,,,,", "1,,,,,,,,,,,", 1))
	if err != nil || len(left.Tunes[0].Table.Rows[1].Operations) != 0 {
		t.Errorf("a row line of empty cells reads as %v, %v", left, err)
	}
	replaced, err := csv.Read(strings.Replace(thirteen, "1,,,,61,,,,,,,\n",
		"1,,,,61,,,,,,,\n1,,,,,,,,,,,\n", 1))
	if err != nil || len(replaced.Tunes[0].Table.Rows[1].Operations) != 0 {
		t.Errorf("a row line of empty cells after another reads as %v, %v", replaced, err)
	}
	written, err := csv.Write(read)
	if err != nil || !strings.Contains(written, "### timerA\nrow,source,target,prescaler,"+
		"count,timerReset,placeReset,deferred,mapping,first,last,stop\n"+
		"0,1,8,50,60,1,1,,,,,\n1,,,,61,,,,,,,\n2,,,,,,,,,,,1\n") {
		t.Errorf("the tables are written as\n%s", written)
	}
}

// Each error of the form of a row line of version 13 is its line, the cells
// read in the order of csv.md 3.9, then the row line (csv.md 3.10, 5.1). A
// start of an empty target cell runs on the target its timer keeps, and a
// source and a part are read into the structure as they are, so one outside
// the lists of the tune is an error of the structure (SPEC.md 1.11). The
// lines are those of the Java tree's CsvTest.
func TestEachErrorOfARowLineOfVersion13IsItsLine(t *testing.T) {
	pairs := ", and this form requires pairs rN:k"
	cases := []struct{ from, to, line string }{
		{"0,1,8,50,60,1,1,", "0,1,8,50,60,0,1,",
			"timerA timerReset at row 0 is 0, and timerReset is 1 or empty"},
		{"0,1,8,50,60,1,1,,", "0,1,8,50,60,1,1,-1,",
			"timerA deferred at row 0 is -1, and deferred is 1 or empty"},
		{"2,,,,,,,,,,,1", "2,,,,,,,,,,,2", "timerA stop at row 2 is 2, and stop is 1 or empty"},
		{"2,,,,,,,,,,,1", "2,,,,5,,,,,,,1",
			"row 2 stops Timer A and sets count, and a stop sets no field"},
		{"2,,,,,,,,,,,1", "2,,,,,,1,,,,,1",
			"row 2 stops Timer A and sets placeReset, and a stop sets no field"},
		{"1,,,,61,", "1,,9,,61,", "row 1 sets target on Timer A without a source, and" +
			" target is a field of a start"},
		{"1,,,,61,,,,,,,", "1,,,,61,,,1,,,,", "row 1 sets deferred on Timer A without a" +
			" source, and deferred is a field of a start"},
		{"1,,,,61,,,,,,,", "1,,,,61,,,,,0,,", "row 1 sets first on Timer A without last," +
			" and a cut is the two together"},
		{"1,,,,61,,,,,,,", "1,,,,61,,,,,,1,", "row 1 sets last on Timer A without first," +
			" and a cut is the two together"},
		{"0,1,8,", "0,1,,",
			"tune 1: row 0: Timer A: a start of no target, and this timer keeps none"},
		{"0,1,8,", "0,2,8,", "tune 1: row 0: Timer A: a start of source 2, and the tune has 1"},
		{"1,,,,61,", "1,,,,x,", `count is "x", and this form requires a whole number`},
		{"1,,,,61,,,,,,,", "1,,,,61,,,,r8:0 r10:0 r8:0,,,",
			`mapping is "r8:0 r10:0 r8:0", and it sets r8 twice`},
		{"1,,,,61,,,,,,,", "1,,,,61,,,,r8:+1,,,", "tune 1: row 1: Timer A: a mapping" +
			" through transformation 1, and the tune has 0"},
		{"0,1,8,50,60,", "0,1,8,50,,",
			"tune 1: row 0: Timer A: a start of no count, and this timer keeps none"},
		{"0,1,8,50,60,1,1,", "0,1,8,50,60, 1,1,",
			"timerA timerReset at row 0 is  1, and timerReset is 1 or empty"},
		{"row,value\n0,13\n1,0\n", "row,value1,value2\n0,13,1\n1,0,1\n", "tune 1: row 0:" +
			" Timer A: a source of 2 values a row on setR8, which reads 1"},
	}
	for _, cell := range []string{" ", "r8", "r8:", "r8:x", "R8:1", "r14:1", "r08:1", "8:1",
		"r8:1 x", "r8:1:2"} {
		cases = append(cases, struct{ from, to, line string }{"1,,,,61,,,,,,,",
			`1,,,,61,,,,"` + cell + `",,,`, `mapping is "` + cell + `"` + pairs})
	}
	for _, one := range cases {
		in := strings.Replace(thirteen, one.from, one.to, 1)
		if in == thirteen {
			t.Fatalf("the replacement moved no text for %q", one.line)
		}
		if _, err := csv.Read(in); err == nil || err.Error() != one.line {
			t.Errorf("%q reports %v, and csv.md 5.1 has %q", one.to, err, one.line)
		}
	}
}

// A start of version 13 with an empty target cell runs on the target its
// timer keeps, and leaves the cell empty where it is written; a source no
// row starts and a transformation no row maps through are in the tune, in
// block order, and cross back (csv.md 3.9, SPEC.md 1.9).
func TestAStartOfNoTargetAndAnUnstartedSourceCrossTheTables(t *testing.T) {
	again := strings.Replace(thirteen, "2,,,,,,,,,,,1", "2,1,,,,,,,,,,", 1)
	read, err := csv.Read(again)
	if err != nil {
		t.Fatal(err)
	}
	start, ok := read.Tunes[0].Table.Rows[2].Operations[ymxs.TimerA].(ymxs.Start)
	if !ok || start.Source != 1 || start.Target != nil || start.Change.Prescaler != nil {
		t.Errorf("row 2 reads as %#v", read.Tunes[0].Table.Rows[2].Operations[ymxs.TimerA])
	}
	if written, err := csv.Write(read); err != nil ||
		!strings.Contains(written, "\n2,1,,,,,,,,,,\n") {
		t.Errorf("the tables are written as\n%s", written)
	}
	listed := strings.Replace(thirteen, "### registers", "### source\nname,repeat\n"+
		"rest,\n\n### value\nrow,value\n0,0\n\n### transformation\nname\nhalf\n\n"+
		"### entry\nkey,entry\n0,0\n1,0\n\n### registers", 1)
	multi, err := csv.Read(listed)
	if err != nil {
		t.Fatalf("a source no row starts reads: %v", err)
	}
	tune := multi.Tunes[0]
	if len(tune.Sources) != 2 || tune.Sources[1].Name != "rest" ||
		len(tune.Transformations) != 1 || tune.Transformations[0].Name != "half" {
		t.Errorf("the tune lists %v and %v", tune.Sources, tune.Transformations)
	}
	written, err := csv.Write(multi)
	if err != nil || !strings.Contains(written, "\n### source\nname,repeat\nrest,\n\n"+
		"### value\nrow,value\n0,0\n\n### transformation\nname\nhalf\n\n") {
		t.Errorf("the tables are written as\n%s", written)
	}
	if back, err := csv.Read(written); err != nil || text.Write(back) != text.Write(multi) {
		t.Errorf("the tables read back: %v", err)
	}
}

// twelve is a tune of version 12 in this form: a rest, a note and a second
// note equal to the first, V05 then V15, a start of the note on setVoiceA
// through V15 on its volume at row 0 on Timer B and a remap through V05 at
// row 2, a start of the second note on setVoiceC at row 1 on Timer C, a
// start of the rest on setVoiceB at row 3 on Timer A, and a remap at row 2 on
// Timer D, where no row starts a source.
func twelve() string {
	entries := func(n int) string {
		var lines []string
		for key, entry := range volume(n).Entries {
			lines = append(lines, fmt.Sprintf("%d,%d", key, entry))
		}
		return strings.Join(lines, "\n")
	}
	source := func(named string, values string) string {
		return "### source\nname,repeat\n" + named + ",0\n\n### value\n" +
			"row,value1,value2,value3\n0," + values + "\n\n"
	}
	columns := "row,shape,target,source,prescaler,count,timerReset,placeReset,deferred," +
		"mapping,first,last\n"
	return "### multi\nformat,version,tunes\nymxs,12,1\n\n### tune\n" +
		"title,composer,writer,rate,rows,repeat\n,,t,50,4,0\n\n" +
		source("a rest", "0,0,0") + source("a note", "163,2,15") +
		source("a note", "163,2,15") +
		"### transformation\nname\nV05\n\n### entry\nkey,entry\n" + entries(5) + "\n\n" +
		"### transformation\nname\nV15\n\n### entry\nkey,entry\n" + entries(15) + "\n\n" +
		"### timerA\n" + columns + "3,0,18,1,50,60,1,1,0,0,0,0\n\n" +
		"### timerB\n" + columns + "0,0,17,2,50,60,1,1,0,0 0 2,0,0\n2,3,,,,,,,,0 0 1,,\n\n" +
		"### timerC\n" + columns + "1,0,19,3,50,60,1,1,0,0,0,0\n\n" +
		"### timerD\n" + columns + "2,3,,,,,,,,1,,\n"
}

// A file of version 12 reads into the lists of SPEC.md 1.9 of version 12:
// the sources in first-start order, two equal sources one, and the
// transformations in first-use order. A start sets the part of every
// register of its target, part i of its mapping for register i, and a
// remap the part of each register of the target of each start on its
// timer; a remap on a timer no row starts a source on sets no part, and the
// row leaves that timer (json.md 2.4).
func TestAFileOfVersion12ReadsIntoTheListsOfTheTune(t *testing.T) {
	multi, err := csv.Read(twelve())
	if err != nil {
		t.Fatal(err)
	}
	tune := multi.Tunes[0]
	var names []string
	for _, source := range tune.Sources {
		names = append(names, source.Name)
	}
	for _, transformation := range tune.Transformations {
		names = append(names, transformation.Name)
	}
	if !slices.Equal(names, []string{"a note", "a rest", "V15", "V05"}) {
		t.Errorf("the tune lists %v", names)
	}
	rows := tune.Table.Rows
	for _, one := range []struct {
		named   string
		at      int
		timer   ymxs.Timer
		source  int
		mapping map[ymxs.Register]int
	}{
		{"the note", 0, ymxs.TimerB, 1, map[ymxs.Register]int{ymxs.R0: 0, ymxs.R1: 0,
			ymxs.R8: 1}},
		{"the second note", 1, ymxs.TimerC, 1, map[ymxs.Register]int{ymxs.R4: 0,
			ymxs.R5: 0, ymxs.R10: 0}},
		{"the rest", 3, ymxs.TimerA, 2, map[ymxs.Register]int{ymxs.R2: 0, ymxs.R3: 0,
			ymxs.R9: 0}},
	} {
		start, ok := rows[one.at].Operations[one.timer].(ymxs.Start)
		if !ok || start.Source != one.source || !maps.Equal(start.Change.Mapping,
			one.mapping) {
			t.Errorf("%s reads as %#v", one.named, rows[one.at].Operations[one.timer])
		}
	}
	remap, ok := rows[2].Operations[ymxs.TimerB].(ymxs.Change)
	if !ok || !maps.Equal(remap.Mapping, map[ymxs.Register]int{ymxs.R0: 0, ymxs.R1: 0,
		ymxs.R8: 2}) {
		t.Errorf("the remap reads as %#v", rows[2].Operations[ymxs.TimerB])
	}
	if one, on := rows[2].Operations[ymxs.TimerD]; on {
		t.Errorf("the remap of Timer D reads as %#v", one)
	}
	written, err := csv.Write(multi)
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(written, "\n0,1,17,50,60,1,1,,r0:0 r1:0 r8:1,0,0,\n"+
		"2,,,,,,,,r0:0 r1:0 r8:2,,,\n") {
		t.Errorf("the tables of version 13 are\n%s", written)
	}
	back, err := csv.Read(written)
	if err != nil || text.Write(back) != text.Write(multi) {
		t.Errorf("the tables of version 13 read back: %v", err)
	}
}

// shaped is the columns of a timer block of version 12 and before, in the
// order an emitter of version 12 wrote them (csv.md 3.10).
var shaped = []string{"shape", "target", "source", "prescaler", "count", "timerReset",
	"placeReset", "deferred", "mapping", "first", "last"}

// shapes is tables of this version as tables of the version, each timer block
// in the shape layout of version 12 and before, every column of shaped in it:
// a row line that stops as shape 2, one that starts as shape 0 with every
// cell, one of a prescaler or a count as shape 1 with the two and the resets,
// one of a mapping as shape 3 with it alone, and one of a cut as shape 4
// with its two rows (json.md 2.4). A reset or a deferral the shape selects
// is 1 or 0. A mapping cell of pairs is the parts of the target of the start
// of its row, or of the first start of its timer, in the order of that
// target, 0 where the cell lists no part of a register (parted).
func shapes(tables string, version int) string {
	this := fmt.Sprintf("ymxs,%d,", text.Version)
	var out []string
	var header []string
	naming := false
	first := ""
	lines := strings.Split(tables, "\n")
	for at, line := range lines {
		switch {
		case strings.HasPrefix(line, csv.Table):
			naming, header = strings.HasPrefix(line, csv.Table+"timer"), nil
		case naming:
			header, naming = csv.Cells(line), false
			line = "row," + strings.Join(shaped, ",")
			// the target of the first start of the timer
			first = ""
			column := slices.Index(header, "target")
			for next := at + 1; next < len(lines) && lines[next] != "" && first == "" &&
				column >= 0; next++ {
				first = csv.Cells(lines[next])[column]
			}
		case header != nil && line != "":
			cells := map[string]string{}
			for at, one := range csv.Cells(line) {
				cells[header[at]] = one
			}
			if cells["mapping"] != "" {
				target := cells["target"]
				if target == "" {
					target = first
				}
				cells["mapping"] = parted(cells["mapping"], target)
			}
			line = cells["row"] + "," + strings.Join(shapedCells(cells), ",")
		case strings.HasPrefix(line, this):
			line = fmt.Sprintf("ymxs,%d,", version) + strings.TrimPrefix(line, this)
		}
		out = append(out, line)
	}
	return strings.Join(out, "\n")
}

// parted is a mapping cell of pairs rN:k as a mapping cell of version 12 on
// the target numbered target: the part of each register of the target in
// its order, one space between two, 0 where the pairs list none, and 0 alone
// where every part is 0.
func parted(pairs, target string) string {
	number, err := strconv.Atoi(target)
	if err != nil {
		panic(err)
	}
	on, err := ymxs.TargetAt(number)
	if err != nil {
		panic(err)
	}
	parts := map[string]string{}
	for _, pair := range strings.Fields(pairs) {
		named, part, _ := strings.Cut(pair, ":")
		parts[named] = part
	}
	var out []string
	identity := true
	for _, register := range ymxs.TargetRegisters(on) {
		part, ok := parts[text.Name(register)]
		if !ok {
			part = "0"
		}
		identity = identity && part == "0"
		out = append(out, part)
	}
	if identity {
		return "0"
	}
	return strings.Join(out, " ")
}

// shapedCells is the cells of shaped of a row line of version 13, cells by
// column name.
func shapedCells(cells map[string]string) []string {
	has := func(column string) bool {
		return cells[column] != ""
	}
	shape, selected := "", []string{}
	switch {
	case has("stop"):
		shape = "2"
	case has("source"):
		shape, selected = "0", shaped[1:]
	case has("prescaler") || has("count"):
		shape, selected = "1", []string{"prescaler", "count", "timerReset", "placeReset"}
	case has("mapping"):
		shape, selected = "3", []string{"mapping"}
	case has("first"):
		shape, selected = "4", []string{"first", "last"}
	}
	out := []string{shape}
	for _, column := range shaped[1:] {
		switch {
		case !slices.Contains(selected, column):
			out = append(out, "")
		case column == "timerReset" || column == "placeReset" || column == "deferred":
			if has(column) {
				out = append(out, "1")
			} else {
				out = append(out, "0")
			}
		default:
			out = append(out, cells[column])
		}
	}
	return out
}

// The sync lengths a row sets are the cells syncStepsA to syncStepsC of the
// registers block, after the sync cells: a whole number where the row sets
// the length, 1 among them, and empty where it leaves it; in a file of
// version 11 or before such a column is an error of the form, and a length
// outside 1 to 16 an error of the structure (csv.md 3.7, 5.1). The kit's tune
// of them crosses to the tables and back.
func TestASyncLengthCrossesTheTables(t *testing.T) {
	said, err := os.ReadFile("../../doc/conformance/tunes/sync-steps.json")
	if err != nil {
		t.Fatal(err)
	}
	multi, err := text.Read(string(said))
	if err != nil {
		t.Fatal(err)
	}
	written, err := csv.Write(multi)
	if err != nil {
		t.Fatal(err)
	}
	four := "4,,,,,,,,,,,,,,,1,1,3,16,\n"
	if !strings.Contains(written, ",r13,syncB,syncC,syncStepsA,syncStepsB,syncStepsC\n") ||
		!strings.Contains(written, four) ||
		!strings.Contains(written, "\n1,,,,,,,,,,,,,,,,,2,1,\n") ||
		!strings.Contains(written, "\n6,,,,,,,,,,,,,,,,,,,1\n") {
		t.Fatalf("the tables are\n%s", written)
	}
	back, err := csv.Read(written)
	if err != nil {
		t.Fatal(err)
	}
	if text.Write(back) != text.Write(multi) {
		t.Errorf("the tables read back as\n%s", text.Write(back))
	}
	if len(back.Tunes[0].Table.Rows[7].SyncSteps) != 0 {
		t.Errorf("an empty cell sets the sync lengths %v", back.Tunes[0].Table.Rows[7].SyncSteps)
	}
	ones := strings.Replace(written, four, "4,,,,,,,,,,,,,,,1,1,1,1,\n", 1)
	one, err := csv.Read(ones)
	if err != nil || !maps.Equal(one.Tunes[0].Table.Rows[4].SyncSteps,
		map[ymxs.Voice]int{ymxs.VoiceA: 1, ymxs.VoiceB: 1}) {
		t.Errorf("a cell of 1 reads as %v, %v", one, err)
	}
	if again, err := csv.Write(one); err != nil || again != ones {
		t.Errorf("a length of 1 is written as\n%s", again)
	}
	eleven := shapes(written, 11)
	if _, err := csv.Read(eleven); err == nil ||
		err.Error() != "syncStepsA, and version 11 has no sync lengths" {
		t.Errorf("a file of version 11 with sync lengths reads as %v", err)
	}
	x := strings.Replace(written, four, "4,,,,,,,,,,,,,,,1,1,x,16,\n", 1)
	if _, err := csv.Read(x); err == nil ||
		err.Error() != `syncStepsA is "x", and this form requires a whole number` {
		t.Errorf("a sync length cell of x reads as %v", err)
	}
	outside := strings.Replace(written, four, "4,,,,,,,,,,,,,,,1,1,17,16,\n", 1)
	if _, err := csv.Read(outside); err == nil || err.Error() !=
		"tune 1: row 4: a sync length of 17 for voice A: a sync is 1 to 16 steps" {
		t.Errorf("a sync length cell of 17 reads as %v", err)
	}
}

// A file of version 12 has the sync length of each voice at each row, a cell
// of 1 or empty a length of 1, and reads as the lengths the rows set: a row
// sets the length of a voice where it differs from its length at the row
// before, row 0 from 1, and the repeat row also where it differs from its
// length at the last row (csv.md 3.7).
func TestASyncLengthOfVersionTwelveReadsAsTheLengthsTheRowsSet(t *testing.T) {
	twelve := `### multi
format,version,tunes
ymxs,12,1

### tune
title,composer,writer,rate,rows,repeat
t,,TextTest,50,4,1

### registers
row,r7,syncStepsA,syncStepsC
0,56,2,
1,,2,1
2,,2,
3,,3,5
`
	read, err := csv.Read(twelve)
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
	json, err := text.Read(`{"format":"ymxs","version":12,"tunes":[{"title":"t",
		"composer":"","writer":"TextTest","rate":50,"rows":4,"repeat":1,"sources":[],
		"transformations":[],"registers":{"r7":[56,-1,-1,-1]},
		"syncSteps":{"a":[2,2,2,3],"c":[1,1,1,5]}}]}`)
	if err != nil || text.Write(json) != text.Write(read) {
		t.Errorf("the two forms of version 12 read as\n%s\nand\n%s, %v", text.Write(read),
			text.Write(json), err)
	}
}

// syncVoice is a start of a whole period on syncVoiceA at the length 4 row 0
// sets, a change of the count on row 1, which leaves the length, and a stop on
// row 2, which sets it to 1 (SPEC.md 3.9.5).
func syncVoice() ymxs.Multi {
	notes := ymxs.Source{Name: "notes", Table: ymxs.Repeating([][]int{{100, 1, 15},
		{90, 1, 12}}, 0)}
	rows := []ymxs.Row{
		{Registers: map[ymxs.Register]int{ymxs.R7: 62},
			Operations: map[ymxs.Timer]ymxs.Operation{ymxs.TimerA: ymxs.Starting(1,
				ymxs.SetVoice{Voice: ymxs.VoiceA, Sync: true}, ymxs.By4, 100, true, true,
				false, nil, ymxs.Whole(notes))},
			SyncSteps: map[ymxs.Voice]int{ymxs.VoiceA: 4}},
		{Operations: map[ymxs.Timer]ymxs.Operation{ymxs.TimerA: ymxs.Bend(ymxs.By4, 90)}},
		{Operations: map[ymxs.Timer]ymxs.Operation{ymxs.TimerA: ymxs.Stop{}},
			SyncSteps: map[ymxs.Voice]int{ymxs.VoiceA: 1}},
	}
	return ymxs.NewMulti(ymxs.Tune{Title: "sync voice", Writer: "TextTest", Rate: 50,
		Sources: []ymxs.Source{notes}, Table: ymxs.Repeating(rows, 0)})
}

// A target of 28 to 30 is a start's target cell in a file of this version,
// and an error of the form in a file of version 12 or before, which reaches 0
// to 27 (csv.md 3.9, 5.1).
func TestASyncVoiceTargetCrossesTheTables(t *testing.T) {
	written, err := csv.Write(syncVoice())
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(written, "\n0,1,28,4,100,1,1,,,0,1,\n") || !strings.Contains(written,
		",r13,syncStepsA\n0,,,,,,,,62,,,,,,,4\n2,,,,,,,,,,,,,,,1\n") {
		t.Fatalf("the tables are\n%s", written)
	}
	back, err := csv.Read(written)
	if err != nil {
		t.Fatal(err)
	}
	if text.Write(back) != text.Write(syncVoice()) {
		t.Errorf("the tables read back as\n%s", text.Write(back))
	}
	if _, err := csv.Read(strings.Replace(written, "\n0,1,28,", "\n0,1,31,", 1)); err == nil ||
		err.Error() != "no target 31: a tune reaches 0 to 30" {
		t.Errorf("a target of 31 reads as %v", err)
	}
	said, err := os.ReadFile("../../doc/conformance/tunes/sync.json")
	if err != nil {
		t.Fatal(err)
	}
	multi, err := text.Read(string(said))
	if err != nil {
		t.Fatal(err)
	}
	thirteen, err := csv.Write(multi)
	if err != nil {
		t.Fatal(err)
	}
	twelve := shapes(thirteen, 12)
	if !strings.Contains(twelve, "\n1,0,25,") {
		t.Fatalf("the tables of version 12 are\n%s", twelve)
	}
	if read, err := csv.Read(twelve); err != nil || text.Write(read) != text.Write(multi) {
		t.Errorf("a target of 25 in a file of version 12 reads as %v", err)
	}
	for _, one := range []struct {
		version, target int
	}{{12, 28}, {10, 30}} {
		in := strings.Replace(strings.Replace(twelve, "ymxs,12,1",
			fmt.Sprintf("ymxs,%d,1", one.version), 1), "\n1,0,25,",
			fmt.Sprintf("\n1,0,%d,", one.target), 1)
		line := fmt.Sprintf("target %d, and version %d reaches 0 to 27", one.target,
			one.version)
		if _, err := csv.Read(in); err == nil || err.Error() != line {
			t.Errorf("reports %v, and csv.md 5.1 has %q", err, line)
		}
	}
}

// A file of version 11 has a row's even syncs as the cells evenSyncA to
// evenSyncC, 1 or empty, each 1 a sync length of 2 at the row, read as a file
// of version 12 is; in a file of another version such a column is an error of
// the form (csv.md 3.10, 5.1).
func TestAnEvenSyncOfVersionElevenReadsAsTwoSteps(t *testing.T) {
	said, err := os.ReadFile("../../doc/conformance/tunes/even-syncs.json")
	if err != nil {
		t.Fatal(err)
	}
	multi, err := text.Read(string(said))
	if err != nil {
		t.Fatal(err)
	}
	written, err := csv.Write(multi)
	if err != nil {
		t.Fatal(err)
	}
	four := "\n4,,,,,,,,,,,,,,,1,,1,2,\n"
	if !strings.Contains(written, ",r13,syncB,syncC,syncStepsA,syncStepsB,syncStepsC\n") ||
		!strings.Contains(written, four) {
		t.Fatalf("the tables are\n%s", written)
	}
	// the lines of the registers block of version 11 end in the three even
	// sync cells, 1 where the voice's sync length at the row is 2
	eleven := strings.Replace(shapes(written, 11), "syncStepsA,syncStepsB,syncStepsC",
		"evenSyncA,evenSyncB,evenSyncC", 1)
	for _, pair := range [][2]string{
		{"\n2,,,,,,,,,,,,,,,,,2,,\n", "\n2,,,,,,,,,,,,,,,,,1,,\n"},
		{"\n3,190,,,,,,,,,,,,,,,,,,\n", "\n3,190,,,,,,,,,,,,,,,,1,,\n"},
		{four, "\n4,,,,,,,,,,,,,,,1,,,1,\n"},
		{"\n5,,,,,,,,,,,,,,,,1,,1,\n", "\n5,,,,,,,,,,,,,,,,1,,,\n"},
		{"\n6,,,,,,,,,,,,,,,,,,,2\n", "\n6,,,,,,,,,,,,,,,,,,,1\n"},
		{"\n7,,,,,,,,,,,,,,,,,,,1\n", "\n"},
	} {
		if !strings.Contains(eleven, pair[0]) {
			t.Fatalf("the tables have no %q:\n%s", pair[0], eleven)
		}
		eleven = strings.Replace(eleven, pair[0], pair[1], 1)
	}
	back, err := csv.Read(eleven)
	if err != nil {
		t.Fatal(err)
	}
	if text.Write(back) != text.Write(multi) {
		t.Errorf("the tables of version 11 read back as\n%s", text.Write(back))
	}
	for _, version := range []int{10, text.Version} {
		other := strings.Replace(eleven, "ymxs,11,1", fmt.Sprintf("ymxs,%d,1", version), 1)
		if _, err := csv.Read(other); err == nil || err.Error() !=
			fmt.Sprintf("evenSyncA, and version %d has no even syncs", version) {
			t.Errorf("a file of version %d with even syncs reads as %v", version, err)
		}
	}
	three := strings.Replace(eleven, "4,,,,,,,,,,,,,,,1,,,1,\n", "4,,,,,,,,,,,,,,,1,,,3,\n", 1)
	if _, err := csv.Read(three); err == nil ||
		err.Error() != "evenSyncB at row 4 is 3, and an even sync is 1 or empty" {
		t.Errorf("an even sync cell of 3 reads as %v", err)
	}
}

// fourteen is thirteen at version 14 with the claims and the restores of the
// Java tree's TextTest.claims: a claim of Timer A at row 0 and its restore at
// row 2, and a claim and a restore of Timer D at row 1, a block of the two
// columns alone.
const fourteen = `### multi
format,version,tunes
ymxs,14,1

### tune
title,composer,writer,rate,rows,repeat
,,t,50,3,0

### source
name,repeat
square,0

### value
row,value
0,13
1,0

### registers
row,r7
0,56

### timerA
row,source,target,prescaler,count,timerReset,placeReset,deferred,mapping,first,last,stop,claim,restore
0,1,8,50,60,1,1,,,,,,1,
1,,,,61,,,,,,,,,
2,,,,,,,,,,,1,,1

### timerD
row,claim,restore
1,1,1
`

// fifteen is the tune of fourteen at version 15, its claims and its restores
// in one cell a row line.
var fifteen = strings.NewReplacer("ymxs,14,1", "ymxs,15,1",
	"stop,claim,restore\n", "stop,claimRestore\n",
	"0,1,8,50,60,1,1,,,,,,1,\n1,,,,61,,,,,,,,,\n2,,,,,,,,,,,1,,1\n",
	"0,1,8,50,60,1,1,,,,,,1\n1,,,,61,,,,,,,,\n2,,,,,,,,,,,1,2\n",
	"row,claim,restore\n1,1,1\n", "row,claimRestore\n1,3\n").Replace(fourteen)

// A row's claims and restores are the cell claimRestore of a timer block,
// after stop, 1 for a claim plus 2 for a restore, written in the block of a
// timer some row claims or restores alone, and in a file of version 14 the
// cells claim and restore; a later row line of a row replaces its claim and
// its restore (csv.md 3.9, 3.10). The lines are those of the Java tree's
// CsvTest.
func TestAClaimAndARestoreCrossTheTables(t *testing.T) {
	var said []string
	for _, form := range []string{fourteen, fifteen} {
		read, err := csv.Read(form)
		if err != nil {
			t.Fatal(err)
		}
		rows := read.Tunes[0].Table.Rows
		d := [4]bool{false, false, false, true}
		if rows[0].Claims != [4]bool{true} || rows[0].Restores != [4]bool{} ||
			rows[1].Claims != d || rows[1].Restores != d ||
			rows[2].Claims != [4]bool{} || rows[2].Restores != [4]bool{true} {
			t.Errorf("the claims and the restores read as %+v", rows)
		}
		written, err := csv.Write(read)
		if err != nil {
			t.Fatal(err)
		}
		said = append(said, written)
		if back, err := csv.Read(written); err != nil || text.Write(back) != text.Write(read) {
			t.Errorf("the tables read back: %v", err)
		}
	}
	columns := "row,source,target,prescaler,count,timerReset,placeReset,deferred,mapping," +
		"first,last,stop,claimRestore\n"
	if !strings.Contains(said[1], "### timerA\n"+columns+
		"0,1,8,50,60,1,1,,,,,,1\n1,,,,61,,,,,,,,\n2,,,,,,,,,,,1,2\n") ||
		!strings.Contains(said[1], "### timerD\n"+columns+"1,,,,,,,,,,,,3\n") {
		t.Errorf("the tables are written as\n%s", said[1])
	}
	if said[0] != said[1] {
		t.Errorf("the tune of version 14 is written as\n%s", said[0])
	}
	plain, err := csv.Read(thirteen)
	if err != nil {
		t.Fatal(err)
	}
	if said, err := csv.Write(plain); err != nil || strings.Contains(said, "claim") {
		t.Errorf("a timer that no row claims or restores has a claim column: %v", err)
	}
	for _, form := range []string{
		strings.Replace(fourteen, "row,claim,restore\n1,1,1\n",
			"row,claim,restore\n1,1,1\n1,,\n", 1),
		strings.Replace(fifteen, "row,claimRestore\n1,3\n", "row,claimRestore\n1,3\n1,\n", 1),
	} {
		later, err := csv.Read(form)
		if err != nil || later.Tunes[0].Table.Rows[1].Claims != [4]bool{} ||
			later.Tunes[0].Table.Rows[1].Restores != [4]bool{} {
			t.Errorf("the later row line of row 1 reads as %+v, %v", later, err)
		}
	}
	const start = "0,1,8,50,60,1,1,,,,,,"
	for _, one := range []struct{ in, from, to, line string }{
		{fourteen, "ymxs,14,1", "ymxs,13,1", "timerA claim, and version 13 has no claims"},
		{fourteen, start + "1,", start + "2,",
			"timerA claim at row 0 is 2, and claim is 1 or empty"},
		{fourteen, "ymxs,14,1", "ymxs,15,1", "timerA claim, and version 15 has claimRestore"},
		{strings.Replace(fourteen, "ymxs,14,1", "ymxs,15,1", 1), "stop,claim,restore\n",
			"stop,other,restore\n", "timerA restore, and version 15 has claimRestore"},
		{fifteen, "ymxs,15,1", "ymxs,13,1",
			"timerA claimRestore, and version 13 has no claims"},
		{fifteen, "ymxs,15,1", "ymxs,14,1",
			"timerA claimRestore, and version 14 has claim and restore"},
		{fifteen, start + "1\n", start + "0\n",
			"timerA claimRestore at row 0 is 0, and claimRestore is 1, 2, 3 or empty"},
		{fifteen, start + "1\n", start + "4\n",
			"timerA claimRestore at row 0 is 4, and claimRestore is 1, 2, 3 or empty"},
		{fifteen, start + "1\n", start + "+1\n",
			"timerA claimRestore at row 0 is +1, and claimRestore is 1, 2, 3 or empty"},
	} {
		if !strings.Contains(one.in, one.from) {
			t.Fatalf("the tables have no %q", one.from)
		}
		if _, err := csv.Read(strings.Replace(one.in, one.from, one.to, 1)); err == nil ||
			err.Error() != one.line {
			t.Errorf("%q reads as %v", one.line, err)
		}
	}
}

// credited is doc/tunes/example.json with an author, and comments of four
// lines: a line, an empty line, a line that opens with spaces and has a
// comma, and an empty last line.
func credited(t *testing.T) ymxs.Multi {
	t.Helper()
	said, err := os.ReadFile("../../doc/tunes/example.json")
	if err != nil {
		t.Fatal(err)
	}
	multi, err := text.Read(string(said))
	if err != nil {
		t.Fatal(err)
	}
	multi.Tunes[0].Author = "Steen"
	multi.Tunes[0].Comments = "one\n\n  two, three\n"
	return multi
}

// A tune's author is a column after repeat, and its comments a block
// after its tune block, a row a line; each reads back as written, in both
// forms (csv.md 3.4; json.md 3.1).
func TestAnAuthorIsAColumnAndCommentsARowALine(t *testing.T) {
	multi := credited(t)
	said, err := csv.Write(multi)
	if err != nil {
		t.Fatal(err)
	}
	for _, line := range []string{
		"title,composer,writer,rate,rows,repeat,author\n" +
			"\"Four rows, one square\",,by hand,50,4,0,Steen\n",
		"### comments\nline\none\n\"\"\n\"  two, three\"\n\"\"\n",
	} {
		if !strings.Contains(said, line) {
			t.Errorf("the CSV has no %q:\n%s", line, said)
		}
	}
	if got, err := csv.Read(said); err != nil || !reflect.DeepEqual(got, multi) {
		t.Errorf("the CSV reads back as %+v, %v", got.Tunes[0], err)
	}
	json := text.Write(multi)
	if !strings.Contains(json, "\"title\": \"Four rows, one square\",\n"+
		"      \"author\": \"Steen\",\n      \"composer\": \"\",\n"+
		"      \"writer\": \"by hand\",\n"+
		"      \"comments\": \"one\\n\\n  two, three\\n\",\n") {
		t.Errorf("the JSON has the credits elsewhere:\n%s", json)
	}
	if got, err := text.Read(json); err != nil || !reflect.DeepEqual(got, multi) {
		t.Errorf("the JSON reads back as %+v, %v", got.Tunes[0], err)
	}
}

// A carriage return in the comments is the error of csv.md 5.4, as it is
// in a title: a reader strips it at the end of a line.
func TestACarriageReturnInTheCommentsIsAnError(t *testing.T) {
	multi := credited(t)
	multi.Tunes[0].Comments = "one\r\ntwo"
	if _, err := csv.Write(multi); err == nil || !strings.Contains(err.Error(),
		"a value with a line feed or a carriage return in it") {
		t.Errorf("comments with a carriage return write with %v", err)
	}
}
