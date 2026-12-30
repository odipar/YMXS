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
	"github.com/odipar/ymxs/go/internal/text"
	"github.com/odipar/ymxs/go/ymxs"
)

var tunes = []string{"circus", "digidrum", "example", "retrigger", "turrican-2", "two-tunes",
	"vibrato"}

// A tune that is written as CSV and read again is the same tune, as its JSON
// shows.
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

// saved returns the file as a spreadsheet saves it: with a byte order mark,
// with commas that make every line as long as the longest, and with a
// carriage return before each line feed (csv.md 1.2 to 1.4).
func saved(said string) string {
	lines := strings.Split(strings.TrimSuffix(said, "\n"), "\n")
	most := 0
	for _, line := range lines {
		most = max(most, len(csv.Cells(line)))
	}
	out := "\uFEFF"
	for _, line := range lines {
		// a spreadsheet leaves out the quotes that a cell does not need
		cells := csv.Cells(line)
		for at, cell := range cells {
			if strings.ContainsAny(cell, `,"`) {
				cells[at] = `"` + strings.ReplaceAll(cell, `"`, `""`) + `"`
			}
		}
		out += strings.Join(cells, ",") + strings.Repeat(",", most-len(cells)) + "\r\n"
	}
	return out
}

// A file that a spreadsheet saved reads as the same tune. A transformation
// without a name, and a source without a name that plays once, are rows with
// only commas there (csv.md 2.1).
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

// One byte order mark at the start of a file is skipped (csv.md 1.2).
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

// circus.csv and vibrato.csv in doc/tunes are written exactly as they are in
// the repository.
func TestTheDocumentsTablesAreTheTablesThisWrites(t *testing.T) {
	for _, tune := range []string{"circus", "vibrato"} {
		said, err := os.ReadFile("../../doc/tunes/" + tune + ".json")
		if err != nil {
			t.Fatal(err)
		}
		tables, err := os.ReadFile("../../doc/tunes/" + tune + ".csv")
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
			t.Errorf("the tables of %s moved:\n%s", tune, written)
		}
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

// The name of a block and the names of its columns are on two lines, so that
// in a spreadsheet each name is above its column.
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

// Three errors: a file with the name and the columns on one line, as an old
// version had them, a file that ends after the name of a block, and a file
// with semicolons, also after the first heading.
func TestAHeadingThisDoesNotReadIsNamed(t *testing.T) {
	for _, one := range []struct {
		said string
		of   string
	}{
		{"### multi,format,version,tunes\nymxs,1,1\n", "has a comma in it"},
		{"### multi\n", "names no columns"},
		{"### multi\nformat,version,tunes\nymxs,1,1\n\n### tune\n", "names no columns"},
		{"### multi\nformat;version;tunes\nymxs;15;1\n",
			"the separator is \";\", and this reads \",\""},
		{"### multi;;\r\nformat;version;tunes\r\nymxs;15;1\r\n",
			"the separator is \";\", and this reads \",\""},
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

// A file of another format, or of a version after this one, is an error with
// the name or the number in it (csv.md 5.1).
func TestATextOfAnotherFormatOrVersionIsTurnedAway(t *testing.T) {
	for said, want := range map[string]string{
		"### multi\nformat,version,tunes\nymxr,15,1\n": "a text of ymxr, and this reads ymxs",
		"### multi\nformat,version,tunes\nymxs,18,1\n": "version 18, and this " +
			"reads 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16 or 17",
	} {
		if _, err := csv.Read(said); err == nil || err.Error() != want {
			t.Errorf("%q reports %v, and csv.md 5.1 has %q", said, err, want)
		}
	}
}

// A tune with a source of three values a row reads back as it was, and its
// value block has the columns value1, value2 and value3 (csv.md 3.6).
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

// A file of version 3 can only have sources with one value a row and targets
// 0 to 13. Anything else is an error of the form (json.md 2.4, csv.md 5.1).
func TestAFileOfVersion3ReadsItsShapes(t *testing.T) {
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

// A text with a line feed or a carriage return cannot be written. The error
// is one line, with \n or \r in their place (tools.md 7.4).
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
		multi.Tunes[0].Metadata.Title = one.title
		written, err := csv.Write(multi)
		line := "a value with a line feed or a carriage return in it, which this form " +
			"cannot write: " + one.reported
		if err == nil || err.Error() != line || written != "" {
			t.Errorf("a title of %q writes %q and reports %v, and tools.md 7.4 has %q",
				one.title, written, err, line)
		}
	}
}

// example returns the block of a document that comes after this clause and
// this opening fence.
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

// The example of json.md 10, written as CSV, is the example of csv.md 8. It
// reads back as that JSON.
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

// volume returns the transformation Vn of SPEC.md 3.6.5: 16 entries, where
// entry k is k × n / 15.
func volume(n int) ymxs.Transformation {
	entries := make([]int, 16)
	for k := range entries {
		entries[k] = k * n / 15
	}
	return ymxs.Transformation{Name: fmt.Sprintf("V%02d", n), Entries: entries}
}

// fade returns a tune with a deferred start of a note on setVoiceA with V15
// for its volume, R8, a change of the count, two changes of the part of its
// volume, to V05 and to the identity, and a stop. The lists of the tune have
// the note, V15 and V05.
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
	return ymxs.NewMulti(ymxs.Tune{Metadata: ymxs.Metadata{Title: "a fade", Writer: "by hand"},
		Rate:    50,
		Sources: []ymxs.Source{note}, Transformations: []ymxs.Transformation{volume(15),
			volume(5)}, Table: ymxs.Repeating(rows, 0)})
}

// A tune with transformations reads back as it was. After the sources each
// transformation has a transformation block and an entry block, here of 16
// rows, in the order of the numbers. A mapping cell has a pair rN:k for each
// part that the row sets, and is empty for a change of the count and for a
// stop (csv.md 3.1, 3.9, 6.3).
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

// A reader accepts any number of entries, also 0. One outside 1 to 256 is an
// error of the structure, which the check reports with the number of the
// transformation (csv.md 3.12, SPEC.md 1.11, 1.12, per tune, step 2).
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

// Up to version 6 the mapping column is skipped, and every start has the
// identity for every register of its target. A transformation or an entry
// block is an unknown block there, and its cells are not read. Shape 3 is an
// error of the form (csv.md 3.10, 4.1 step 5, 5.1).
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
	// without the transformation blocks, and then with an entry block in
	// their place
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

// The errors of a transformation and a mapping in version 12, where a remap
// is shape 3 (csv.md 5.1). A mapping cell must have whole numbers, one of
// several must not be 0, and each must be 0 to M. The message has the cell as
// it is in the file. After the cells comes the first mapping with another
// number of parts than a target on its timer needs, and then the
// transformations that no row uses.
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

// A transformation whose name has a line feed cannot be written, and neither
// can such a source (tools.md 7.4).
func TestATransformationNameWithALineFeedIsAnErrorOfTheWriting(t *testing.T) {
	multi := fade()
	multi.Tunes[0].Transformations[0].Name = "V\n15"
	line := "a value with a line feed or a carriage return in it, which this form " +
		`cannot write: V\n15`
	if written, err := csv.Write(multi); err == nil || err.Error() != line || written != "" {
		t.Errorf("writes %q and reports %v, and tools.md 7.4 has %q", written, err, line)
	}
}

// A transformation with an empty name is the row "", since a reader skips an
// empty line. It reads back as it was (csv.md 2.5, 6.4).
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

// A carriage return in the name of a source or a transformation is written as
// \r, so that a message is always one line (SPEC.md 1.12, csv.md 5.1). The
// cases are an error of a transformation, a source and a transformation that
// no row uses in version 12, and a source with rows of different lengths. A
// name in CSV cannot have a line feed, which ends the line (csv.md 2.6).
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

// White space is as Unicode defines it, and a number has only the digits 0 to
// 9 (csv.md 1.3, 1.7).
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

// cuts returns a tune that starts a wave of six rows with a cut of rows 1 to
// 3, changes the cut to rows 2 to 5, and stops. It is the tune of the Java
// TextTest.cuts.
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
	return ymxs.NewMulti(ymxs.Tune{Metadata: ymxs.Metadata{Title: "cut", Writer: "a test"}, Rate: 50,
		Sources: []ymxs.Source{wave}, Table: ymxs.Once(rows)})
}

// The cut of a start or a change is in the cells first and last, which are
// empty where the row leaves the cut as it is (csv.md 3.9). A file of version
// 7 has no cuts, so every start plays its whole source, and shape 4 is an
// error of the form. Version 8 has them (csv.md 3.10, 5.1).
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

// thirteen is a tune of version 13: row 0 starts a square on R8, row 1
// changes the count, and row 2 stops. The Java CsvTest has the same tune.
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

// In version 13 a line is a start where source is filled, a stop where stop
// is 1, a change where any other cell is filled, and otherwise leaves the
// timer as it is. A column that is not in the file counts as empty in every
// line. shape is an unknown column, and is skipped (csv.md 3.9, 3.10). Where
// a row has two lines the last one counts. Here the block has every column.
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

// The errors of a line in version 13. First each cell is checked, in the
// order of csv.md 3.9, and then the line as a whole (csv.md 3.10, 5.1). A
// start with an empty target uses the one that its timer keeps. The number of
// a source or a transformation that the tune does not have is an error of the
// structure (SPEC.md 1.11). The lines are those of the Java CsvTest.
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

// A start with an empty target cell uses the one that its timer keeps, and is
// written with an empty cell too. A source that no row starts and a
// transformation that no row uses are part of the tune, and read back as they
// were (csv.md 3.9, SPEC.md 1.9).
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

// twelve returns a tune of version 12. Its sources are a rest, a note, and a
// second note equal to the first, and its transformations V05 and V15. Row 0
// starts the note on setVoiceA on Timer B, with V15 for its volume, and row 2
// has a remap to V05. Row 1 starts the second note on setVoiceC on Timer C,
// and row 3 the rest on setVoiceB on Timer A. Row 2 also has a remap on Timer
// D, which has no starts.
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

// From a file of version 12 the lists of the tune are made as SPEC.md 1.9 of
// version 12 defines: in the order in which the rows first use them, with
// equal ones once. In a start, part i of the mapping is for register i of its
// target. In a remap it is for register i of the target of every start on its
// timer, and a remap on a timer without starts is dropped (json.md 2.4).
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

// shaped has the columns of a timer block up to version 12, in the order in
// which version 12 wrote them (csv.md 3.10).
var shaped = []string{"shape", "target", "source", "prescaler", "count", "timerReset",
	"placeReset", "deferred", "mapping", "first", "last"}

// shapes converts a CSV file from the current version to one up to version
// 12, where each line of a timer has a shape and every column of shaped is
// there (json.md 2.4). A stop is shape 2, a start 0, a change of the
// prescaler or the count 1, of the mapping 3, and of the cut 4. A cell that
// the shape does not use is empty, and a flag is 1 or 0. The parts of a
// mapping are in the order of the target that the row starts, or of the first
// start on its timer (parted).
func shapes(tables string, version int) string {
	this := fmt.Sprintf("ymxs,%d,", text.OneColumn)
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
			// the target of the first start on the timer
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

// parted converts a mapping cell from pairs rN:k to version 12: the parts of
// the registers of this target, in its order, with a space between them. A
// register without a pair has 0, and a mapping with only zeros is written as
// one 0.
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

// shapedCells returns the cells of shaped for a line of version 13. cells has
// them by the name of their column.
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

// syncStepsA to syncStepsC in the registers block come after the syncs. A
// cell has the length that the row sets, which can be 1, or is empty. The
// columns are an error of a file before version 12, and a length outside 1 to
// 16 is an error of the structure (csv.md 3.7, 3.10, 5.1). The tune of the
// conformance kit reads back as it was.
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

// A file of version 12 has the sync length of every voice in every row, and
// an empty cell is 1. The tune has only the lengths that change: where a row
// differs from the row before, and before row 0 the length is 1, and where
// the repeat row differs from the last row (csv.md 3.8, json.md 5.5).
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

// syncVoice returns a tune that starts a source on syncVoiceA in row 0, with
// timerReset set and a sync length of 4. Row 1 changes the count, and row 2
// sets the length to 1 and stops the timer (SPEC.md 3.9.5).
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
	return ymxs.NewMulti(ymxs.Tune{Metadata: ymxs.Metadata{Title: "sync voice", Writer: "TextTest"},
		Rate:    50,
		Sources: []ymxs.Source{notes}, Table: ymxs.Repeating(rows, 0)})
}

// The targets 28 to 30 are an error of a file before version 13, where the
// highest one is 27 (csv.md 3.9, 3.10, 5.1).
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
		err.Error() != "target 31, and version 15 reaches 0 to 30" {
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

// A file of version 11 has evenSyncA to evenSyncC, 1 or empty. A 1 is a sync
// length of 2 in that row. In another version these columns are an error of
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
	// in version 11 the lines of the registers block end with the three even
	// syncs, 1 where the sync length of the voice is 2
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

// fourteen is thirteen in version 14, with the claims and restores of the
// Java TextTest.claims. Row 0 claims Timer A and row 2 restores it. Row 1
// claims and restores Timer D, whose block has only these two columns.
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

// fifteen is the same tune in version 15, where each timer has one column for
// claims and restores.
var fifteen = strings.NewReplacer("ymxs,14,1", "ymxs,15,1",
	"stop,claim,restore\n", "stop,claimRestore\n",
	"0,1,8,50,60,1,1,,,,,,1,\n1,,,,61,,,,,,,,,\n2,,,,,,,,,,,1,,1\n",
	"0,1,8,50,60,1,1,,,,,,1\n1,,,,61,,,,,,,,\n2,,,,,,,,,,,1,2\n",
	"row,claim,restore\n1,1,1\n", "row,claimRestore\n1,3\n").Replace(fourteen)

// claimRestore is 1 where a row claims the timer, 2 where it restores it, and
// 3 for both. It comes after stop, and is written only in the block of a
// timer that some row claims or restores. A timer without operations has a
// block for these lines too. Where a row has two lines the last one counts,
// also for the claim and the restore (csv.md 3.9, 3.10). A file of version 14
// has the columns claim and restore. The lines are those of the Java CsvTest.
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
		{fourteen, "ymxs,14,1", "ymxs,16,1", "timerA claim, and version 16 has claimRestore"},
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

// credited returns doc/tunes/example.json with an author, and with comments
// of four lines: a line, an empty line, a line that begins with spaces and
// has a comma, and an empty last line.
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
	multi.Tunes[0].Metadata.Author = "Steen"
	multi.Tunes[0].Metadata.Comments = "one\n\n  two, three\n"
	return multi
}

// The author is in a column after repeat, and the comments are in a block
// after the tune block, with one row for each line. Both read back as they
// were, in JSON and in CSV (csv.md 3.4, json.md 3.1).
func TestAnAuthorIsAColumnAndCommentsARowALine(t *testing.T) {
	multi := credited(t)
	said, err := csv.Write(multi)
	if err != nil {
		t.Fatal(err)
	}
	for _, line := range []string{
		"title,composer,writer,rate,rows,repeat,author\n" +
			"\"Four rows, one square\",,by hand,50,4,0,Steen\n",
		"### comments\nrow,line\n0,one\n1,\n2,\"  two, three\"\n3,\n",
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

// The comments are the same after a spreadsheet has saved the file, also an
// empty line and a line that begins with ### (csv.md 3.4).
func TestASpreadsheetKeepsEachLineOfTheComments(t *testing.T) {
	multi := credited(t)
	multi.Tunes[0].Metadata.Comments = "one\n\n### two\n"
	said, err := csv.Write(multi)
	if err != nil {
		t.Fatal(err)
	}
	if got, err := csv.Read(saved(said)); err != nil || !reflect.DeepEqual(got, multi) {
		t.Errorf("the saved file reads as %+v, %v", got, err)
	}
}

// A carriage return in the comments is an error, as it is in a title (csv.md
// 5.4). A reader would drop it at the end of a line.
func TestACarriageReturnInTheCommentsIsAnError(t *testing.T) {
	multi := credited(t)
	multi.Tunes[0].Metadata.Comments = "one\r\ntwo"
	if _, err := csv.Write(multi); err == nil || !strings.Contains(err.Error(),
		"a value with a line feed or a carriage return in it") {
		t.Errorf("comments with a carriage return write with %v", err)
	}
}
