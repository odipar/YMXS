// Package csv reads and writes a tune as CSV, for a spreadsheet (doc/csv.md).
// The package text does the same for JSON, and both have the same content.
//
// A file consists of blocks. A line that begins with "###" is the name of a
// block, the next line has the names of its columns, and each line after that
// is a row.
//
// The place of a block decides what it belongs to. The blocks after a tune
// block are part of that tune, a value block has the rows of the source
// before it, an entry block the entries of the transformation before it, and a
// step block those of the detune before it.
//
// An empty cell leaves its register or field as it is. A mapping is written
// as pairs rN:k, transformation k for register N, with spaces between them.
// After these level:k is the level part and shape:k the shape part.
package csv

import (
	"errors"
	"fmt"
	"slices"
	"strconv"
	"strings"
	"unicode"

	"github.com/odipar/ymxs/go/check"
	"github.com/odipar/ymxs/go/text"
	"github.com/odipar/ymxs/go/ymxs"
)

// Table is the beginning of a line with the name of a block.
const Table = "### "

// The target cell of a tone scale, and of a buzzer scale (csv.md 3.13).
const (
	tone   = "tone"
	buzzer = "buzzer"
)

// --------------------------------------------------------------- out

// Write returns the text of the multi. It returns an error where a text in it
// has a line feed or a carriage return, for the first one (tools.md 7.4).
func Write(multi ymxs.Multi) (said string, err error) {
	defer func() {
		if wrong := recover(); wrong != nil {
			line, ok := wrong.(unwritable)
			if !ok {
				panic(wrong)
			}
			said, err = "", errors.New(string(line))
		}
	}()
	var out strings.Builder
	table(&out, "multi", "format", "version", "tunes")
	row(&out, text.Format, text.VersionOf(multi), len(multi.Tunes))
	for _, tune := range multi.Tunes {
		written(&out, tune)
	}
	return out.String(), nil
}

// unwritable is that error. cell panics with it, and Write returns it.
type unwritable string

// written writes the blocks of one tune.
func written(out *strings.Builder, tune ymxs.Tune) {
	if tune.Author == "" {
		table(out, "tune", "title", "composer", "writer", "rate", "rows", "repeat")
		row(out, tune.Title, tune.Composer, tune.Writer, tune.Rate, len(tune.Table.Rows),
			repeatOf(tune.Table.Repeat))
	} else {
		table(out, "tune", "title", "composer", "writer", "rate", "rows", "repeat",
			"author")
		row(out, tune.Title, tune.Composer, tune.Writer, tune.Rate, len(tune.Table.Rows),
			repeatOf(tune.Table.Repeat), tune.Author)
	}
	if tune.Comments != "" {
		// the number keeps an empty line, and one that begins with ###, a row
		// after a spreadsheet has saved the file (csv.md 2.1, 3.4)
		table(out, "comments", "row", "line")
		for at, line := range strings.Split(tune.Comments, "\n") {
			row(out, at, line)
		}
	}

	for _, source := range tune.Sources {
		table(out, "source", "name", "repeat")
		row(out, source.Name, repeatOf(source.Table.Repeat))
		// the column is value where the source has one value a row, and
		// otherwise value1 and up (csv.md 3.6)
		named := []any{"value", "row"}
		if ymxs.SourceColumns(source) == 1 {
			named = append(named, "value")
		} else {
			for at := 1; at <= ymxs.SourceColumns(source); at++ {
				named = append(named, fmt.Sprintf("value%d", at))
			}
		}
		table(out, named...)
		for line, values := range source.Table.Rows {
			cells := []any{line}
			for _, value := range values {
				cells = append(cells, value)
			}
			row(out, cells...)
		}
	}

	// a transformation block and then its entry block, in the order of the
	// numbers (csv.md 3.1)
	for _, transformation := range tune.Transformations {
		table(out, "transformation", "name")
		row(out, transformation.Name)
		table(out, "entry", "key", "entry")
		for key, entry := range transformation.Entries {
			row(out, key, entry)
		}
	}

	// one block has the scales of the tune, and a detune is two blocks, as a
	// transformation is (csv.md 3.13 to 3.15)
	if tune.ToneScale != nil || tune.BuzzerScale != nil {
		table(out, "scale", "target", "period", "octave")
		if scale := tune.ToneScale; scale != nil {
			row(out, tone, scale.Period, scale.Octave)
		}
		if scale := tune.BuzzerScale; scale != nil {
			row(out, buzzer, scale.Period, scale.Octave)
		}
	}
	for _, detune := range tune.Detunes {
		table(out, "detune", "name")
		row(out, detune.Name)
		table(out, "step", "level", "step")
		for level, entry := range detune.Entries {
			row(out, level, entry)
		}
	}

	rows := ymxs.Rows(tune)
	// a voice has a sync column where some row syncs it, and a length column
	// where some row sets its length (csv.md 3.7)
	var synced, stepped []ymxs.Voice
	for _, voice := range ymxs.Voices {
		for _, one := range rows {
			if one.Syncs[voice] {
				synced = append(synced, voice)
				break
			}
		}
		for _, one := range rows {
			if _, set := one.SyncSteps[voice]; set {
				stepped = append(stepped, voice)
				break
			}
		}
	}
	named := []any{"registers", "row"}
	for _, register := range ymxs.Registers {
		named = append(named, text.Name(register))
	}
	for _, voice := range synced {
		named = append(named, SyncName(voice))
	}
	for _, voice := range stepped {
		named = append(named, StepsName(voice))
	}
	table(out, named...)
	for line, one := range rows {
		if len(one.Registers) == 0 && one.Syncs == [3]bool{} && len(one.SyncSteps) == 0 {
			continue
		}
		said := []any{line}
		for _, register := range ymxs.Registers {
			if value, set := one.Registers[register]; set {
				said = append(said, value)
			} else {
				said = append(said, "")
			}
		}
		for _, voice := range synced {
			if one.Syncs[voice] {
				said = append(said, 1)
			} else {
				said = append(said, "")
			}
		}
		for _, voice := range stepped {
			if steps, set := one.SyncSteps[voice]; set {
				said = append(said, steps)
			} else {
				said = append(said, "")
			}
		}
		row(out, said...)
	}

	for _, timer := range ymxs.Timers {
		acts(out, timer, rows)
	}
}

// whereUsed is the timer columns that a block has only where some row has a
// value in it (csv.md 3.9).
var whereUsed = []string{"note", "detune", "claimRestore"}

// acts writes the block of one timer, unless no row uses it. It has the
// columns of text.Columns, without the unused ones of whereUsed (csv.md 6.2,
// 6.3).
func acts(out *strings.Builder, timer ymxs.Timer, rows []ymxs.Row) {
	acted := false
	used := make([]bool, len(text.Columns))
	for _, one := range rows {
		if text.Acts(one, timer) {
			acted = true
			for column, cell := range cellsOf(one, timer) {
				used[column] = used[column] || cell != ""
			}
		}
	}
	if !acted {
		return
	}
	named := []any{"timer" + timer.String(), "row"}
	var columns []int
	for column, name := range text.Columns {
		if used[column] || !slices.Contains(whereUsed, name) {
			named = append(named, name)
			columns = append(columns, column)
		}
	}
	table(out, named...)
	for line, one := range rows {
		if text.Acts(one, timer) {
			cells := cellsOf(one, timer)
			said := []any{line}
			for _, column := range columns {
				said = append(said, cells[column])
			}
			row(out, said...)
		}
	}
}

// cellsOf returns the cells of one row on a timer, in the order of
// text.Columns. A cell is empty where JSON has -1 (csv.md 6.3).
func cellsOf(row ymxs.Row, timer ymxs.Timer) []any {
	cells := make([]any, len(text.Columns))
	for at := range cells {
		cells[at] = ""
	}
	if cell := text.ClaimRestoreOf(row, timer); cell != text.None {
		cells[text.ClaimRestore] = cell
	}
	var change ymxs.Change
	switch e := row.Operations[timer].(type) {
	case ymxs.Start:
		cells[0] = e.Source
		if e.Target != nil {
			cells[1] = ymxs.TargetNumber(e.Target)
		}
		cells[6] = flagOf(e.Deferred)
		change = e.Change
	case ymxs.Change:
		change = e
	case ymxs.Stop:
		cells[12] = flagOf(true)
		return cells
	default:
		return cells
	}
	if change.Prescaler != nil {
		cells[2] = ymxs.Divides(*change.Prescaler)
	}
	if change.Count != nil {
		cells[3] = *change.Count
	}
	cells[4] = flagOf(change.TimerReset)
	cells[5] = flagOf(change.PlaceReset)
	cells[7] = mappingCell(change)
	if change.Cut != nil {
		cells[8], cells[9] = change.Cut.First, change.Cut.Last
	}
	if change.Note != nil {
		cells[10] = *change.Note
	}
	if change.Detune != nil {
		cells[11] = *change.Detune
	}
	return cells
}

// mappingCell returns the cell of the mapping of a change: rN:k for each
// register it lists, then the level part and the shape part, with a space
// between them (csv.md 3.10).
func mappingCell(change ymxs.Change) string {
	var pairs []string
	for _, one := range ymxs.Ordered(change.Mapping) {
		pairs = append(pairs, text.Name(one.Register)+":"+strconv.Itoa(one.Value))
	}
	if part := change.LevelPart; part != nil {
		pairs = append(pairs, text.LevelName+":"+strconv.Itoa(*part))
	}
	if part := change.ShapePart; part != nil {
		pairs = append(pairs, text.ShapeName+":"+strconv.Itoa(*part))
	}
	return strings.Join(pairs, " ")
}

// table writes an empty line, the name of a block and the names of its
// columns.
func table(out *strings.Builder, named ...any) {
	if out.Len() > 0 {
		out.WriteByte('\n')
	}
	out.WriteString(strings.TrimSpace(Table))
	out.WriteByte(' ')
	out.WriteString(said(named[0]))
	out.WriteByte('\n')
	row(out, named[1:]...)
}

// row writes one row. A cell is quoted where it has a comma or a quote,
// starts with #, or starts or ends with white space. A row with one empty
// cell is written as "", since a reader skips an empty line (csv.md 2.1,
// 2.5).
func row(out *strings.Builder, cells ...any) {
	for at, one := range cells {
		if at > 0 {
			out.WriteByte(',')
		}
		out.WriteString(cell(said(one)))
	}
	if len(cells) == 1 && said(cells[0]) == "" {
		out.WriteString(`""`)
	}
	out.WriteByte('\n')
}

func said(value any) string {
	switch v := value.(type) {
	case string:
		return v
	case int:
		return strconv.Itoa(v)
	}
	return fmt.Sprint(value)
}

func cell(value string) string {
	if strings.ContainsAny(value, "\n\r") {
		panic(unwritable("a value with a line feed or a carriage return in it, which this " +
			"form cannot write: " + ymxs.Reported(value)))
	}
	quote := strings.ContainsAny(value, ",\"") || value != strings.TrimSpace(value) ||
		strings.HasPrefix(value, "#")
	if quote {
		return `"` + strings.ReplaceAll(value, `"`, `""`) + `"`
	}
	return value
}

func repeatOf(repeat func() (int, bool)) string {
	if at, repeats := repeat(); repeats {
		return strconv.Itoa(at)
	}
	return ""
}

// flagOf returns 1 for a flag that is set, and otherwise an empty cell
// (csv.md 6.3).
func flagOf(set bool) string {
	if set {
		return "1"
	}
	return ""
}

// ---------------------------------------------------------------- in

// block is a block: its name, the names of its columns, and its rows.
type block struct {
	name    string
	columns []string
	rows    [][]string
}

// of returns the cell of a row in the column named, or an empty text where
// the block has no such column.
func (b *block) of(row []string, named string) string {
	at := -1
	for i, one := range b.columns {
		if one == named {
			at = i
			break
		}
	}
	if at < 0 || at >= len(row) {
		return ""
	}
	return row[at]
}

// Read returns the multi in the text.
func Read(said string) (ymxs.Multi, error) {
	sections, err := sections(text.Unmarked(said))
	if err != nil {
		return ymxs.Multi{}, err
	}
	// Excel separates the cells with the list separator of the system, a
	// semicolon in many regions. The heading then ends with semicolons too
	// (csv.md 2.3).
	if len(sections) > 0 && strings.HasPrefix(sections[0].name, "multi") &&
		strings.Contains(sections[0].columns[0], ";") {
		return ymxs.Multi{}, errors.New(`the separator is ";", and this reads ","`)
	}
	if len(sections) == 0 || sections[0].name != "multi" {
		return ymxs.Multi{}, fmt.Errorf("the first table is not \"%s\"", Table+"multi")
	}
	multi := sections[0]
	if len(multi.rows) != 1 {
		return ymxs.Multi{}, fmt.Errorf("the multi table has %d rows, and one row opens it",
			len(multi.rows))
	}
	format := multi.of(multi.rows[0], "format")
	if format != text.Format {
		return ymxs.Multi{}, fmt.Errorf("a text of %s, and this reads %s", format,
			text.Format)
	}
	version, err := number(multi.of(multi.rows[0], "version"), "version")
	if err != nil {
		return ymxs.Multi{}, err
	}
	if version < text.Oldest || version > text.Version {
		return ymxs.Multi{}, fmt.Errorf("version %d, and this reads %s", version,
			text.Reads)
	}
	var tunes []ymxs.Tune
	at := 1
	for at < len(sections) {
		if sections[at].name != "tune" {
			return ymxs.Multi{}, fmt.Errorf("a \"%s\" table before any tune opens",
				Table+sections[at].name)
		}
		from := at
		at++
		var mine []*block
		for at < len(sections) && sections[at].name != "tune" {
			mine = append(mine, sections[at])
			at++
		}
		tune, err := tuneOf(sections[from], mine, len(tunes)+1, version)
		if err != nil {
			return ymxs.Multi{}, err
		}
		tunes = append(tunes, tune)
	}
	return check.MustMulti(ymxs.Multi{Tunes: tunes})
}

// tuneOf returns one tune: told is its tune block, and mine the blocks after
// it.
func tuneOf(told *block, mine []*block, number int, version int) (ymxs.Tune, error) {
	if len(told.rows) != 1 {
		return ymxs.Tune{}, fmt.Errorf("tune %d is opened by %d rows, and one row opens it",
			number, len(told.rows))
	}
	one := told.rows[0]
	count, err := whole(told.of(one, "rows"), "rows")
	if err != nil {
		return ymxs.Tune{}, err
	}
	if count > ymxs.MostRows {
		return ymxs.Tune{}, errors.New(check.TooManyRows(count))
	}
	var names []string
	var repeats []int
	var repeating []bool
	var values [][][]int
	var transformations []ymxs.Transformation
	scales := map[string]*ymxs.Scale{}
	var detunes []ymxs.Detune
	// A count below 1 is an error of the structure, and is found later
	// (SPEC.md 1.11).
	registers := make([]map[ymxs.Register]int, max(count, 0))
	operations := make([]map[ymxs.Timer]ymxs.Operation, max(count, 0))
	shapes := make([]map[ymxs.Timer]text.Shape, max(count, 0))
	syncs := make([][3]bool, max(count, 0))
	lengths := make([]map[ymxs.Voice]int, max(count, 0))
	for at := 0; at < count; at++ {
		registers[at] = map[ymxs.Register]int{}
		operations[at] = map[ymxs.Timer]ymxs.Operation{}
		shapes[at] = map[ymxs.Timer]text.Shape{}
		lengths[at] = map[ymxs.Voice]int{}
	}
	var lines []string
	var acts []*block
	for _, one := range mine {
		switch one.name {
		case "comments":
			for _, line := range one.rows {
				lines = append(lines, one.of(line, "line"))
			}
		case "source":
			if len(one.rows) != 1 {
				return ymxs.Tune{}, fmt.Errorf("tune %d opens a source with %d rows, and"+
					" one row opens it", number, len(one.rows))
			}
			names = append(names, one.of(one.rows[0], "name"))
			// the repeat cell is read with its source block (csv.md 4.1 step
			// 5)
			repeat, set := 0, false
			if said := one.of(one.rows[0], "repeat"); said != "" {
				read, err := whole(said, "repeat")
				if err != nil {
					return ymxs.Tune{}, err
				}
				repeat, set = read, true
			}
			repeats = append(repeats, repeat)
			repeating = append(repeating, set)
			values = append(values, [][]int{})
		case "value":
			if len(values) == 0 {
				return ymxs.Tune{}, fmt.Errorf("tune %d opens values before any source",
					number)
			}
			for _, line := range one.rows {
				// the first value is in the column value, or in value1 where
				// value is empty (csv.md 3.6)
				cell, named := one.of(line, "value"), "value"
				if cell == "" {
					cell, named = one.of(line, "value1"), "value1"
				}
				value, err := whole(cell, named)
				if err != nil {
					return ymxs.Tune{}, err
				}
				made := []int{value}
				for at := 2; at <= 3; at++ {
					named := fmt.Sprintf("value%d", at)
					cell := one.of(line, named)
					if cell == "" {
						continue
					}
					value, err := whole(cell, named)
					if err != nil {
						return ymxs.Tune{}, err
					}
					made = append(made, value)
				}
				values[len(values)-1] = append(values[len(values)-1], made)
			}
		case "transformation", "entry":
			// up to version 6 a block of this name is unknown, as any other
			// name (csv.md 3.10, 4.1 step 5)
			if version < text.Mapped {
				return ymxs.Tune{}, foreign(number, one.name)
			}
			if one.name == "transformation" {
				if len(one.rows) != 1 {
					return ymxs.Tune{}, fmt.Errorf("tune %d opens a transformation with %d"+
						" rows, and one row opens it", number, len(one.rows))
				}
				transformations = append(transformations, ymxs.Transformation{
					Name: one.of(one.rows[0], "name"), Entries: []int{}})
				continue
			}
			if len(transformations) == 0 {
				return ymxs.Tune{}, fmt.Errorf("tune %d opens entries before any"+
					" transformation", number)
			}
			last := &transformations[len(transformations)-1]
			for _, line := range one.rows {
				entry, err := whole(one.of(line, "entry"), "entry")
				if err != nil {
					return ymxs.Tune{}, err
				}
				last.Entries = append(last.Entries, entry)
			}
		case "scale", "detune", "step":
			// and before version 16 so is a block of one of these names
			if version < text.Pitches {
				return ymxs.Tune{}, foreign(number, one.name)
			}
			if one.name == "scale" {
				if err := scalesOf(one, scales, number); err != nil {
					return ymxs.Tune{}, err
				}
				continue
			}
			if one.name == "detune" {
				if len(one.rows) != 1 {
					return ymxs.Tune{}, fmt.Errorf("tune %d opens a detune with %d rows, and"+
						" one row opens it", number, len(one.rows))
				}
				detunes = append(detunes, ymxs.Detune{Name: one.of(one.rows[0], "name"),
					Entries: []int{}})
				continue
			}
			if len(detunes) == 0 {
				return ymxs.Tune{}, fmt.Errorf("tune %d opens steps before any detune",
					number)
			}
			last := &detunes[len(detunes)-1]
			for _, line := range one.rows {
				step, err := whole(one.of(line, "step"), "step")
				if err != nil {
					return ymxs.Tune{}, err
				}
				last.Entries = append(last.Entries, step)
			}
		case "registers":
			for _, voice := range ymxs.Voices {
				if version < text.Sync && slices.Contains(one.columns, SyncName(voice)) {
					return ymxs.Tune{}, fmt.Errorf("%s, and version %d has no syncs",
						SyncName(voice), version)
				}
				if version < text.Steps && slices.Contains(one.columns, StepsName(voice)) {
					return ymxs.Tune{}, fmt.Errorf("%s, and version %d has no sync lengths",
						StepsName(voice), version)
				}
				if version != text.Even && slices.Contains(one.columns, EvenName(voice)) {
					return ymxs.Tune{}, fmt.Errorf("%s, and version %d has no even syncs",
						EvenName(voice), version)
				}
			}
			for _, line := range one.rows {
				at, err := rowAt(count, one.of(line, "row"),
					fmt.Sprintf("tune %d sets a row", number))
				if err != nil {
					return ymxs.Tune{}, err
				}
				for _, register := range ymxs.Registers {
					said := one.of(line, text.Name(register))
					if said == "" {
						continue
					}
					value, err := whole(said, text.Name(register))
					if err != nil {
						return ymxs.Tune{}, err
					}
					registers[at][register] = value
				}
				for _, voice := range ymxs.Voices {
					said := one.of(line, SyncName(voice))
					if said == "1" {
						syncs[at][voice] = true
					} else if said != "" {
						return ymxs.Tune{}, fmt.Errorf("%s at row %d is %s, and a sync is 1"+
							" or empty", SyncName(voice), at, said)
					}
					// csv.md 3.8: a number is the length the row sets; in
					// version 12 every row has the length of each voice, and
					// 1 is the default
					if said := one.of(line, StepsName(voice)); said != "" {
						length, err := whole(said, StepsName(voice))
						if err != nil {
							return ymxs.Tune{}, err
						}
						if length == 1 && version < text.Change {
							delete(lengths[at], voice)
						} else {
							lengths[at][voice] = length
						}
					}
					// csv.md 3.10: an even sync, in version 11, is a sync
					// length of 2
					even := one.of(line, EvenName(voice))
					if even == "1" {
						lengths[at][voice] = 2
					} else if even != "" {
						return ymxs.Tune{}, fmt.Errorf("%s at row %d is %s, and an even sync"+
							" is 1 or empty", EvenName(voice), at, even)
					}
				}
			}
		default:
			if !strings.HasPrefix(one.name, "timer") {
				return ymxs.Tune{}, foreign(number, one.name)
			}
			acts = append(acts, one)
		}
	}
	var sources []ymxs.Source
	for at, name := range names {
		if err := shaped(name, values[at], version); err != nil {
			return ymxs.Tune{}, err
		}
		table := ymxs.Once(values[at])
		if repeating[at] {
			table = ymxs.Repeating(values[at], repeats[at])
		}
		sources = append(sources, ymxs.Source{Name: name, Table: table})
	}
	claims := make([][4]bool, max(count, 0))
	restores := make([][4]bool, max(count, 0))
	for _, one := range acts {
		timer, err := timerOf(one.name, number)
		if err != nil {
			return ymxs.Tune{}, err
		}
		// csv.md 3.10: only version 14 has claim and restore, only later ones
		// claimRestore, and only versions from 16 note and detune
		if err := text.ColumnError(one.columns, timer, version); err != nil {
			return ymxs.Tune{}, err
		}
		for _, line := range one.rows {
			at, err := rowAt(count, one.of(line, "row"),
				fmt.Sprintf("tune %d sets an effect", number))
			if err != nil {
				return ymxs.Tune{}, err
			}
			// up to version 12 a timer has a shape column (json.md 2.4)
			if version < text.Change {
				shape, err := shapedOf(one, line, sources, transformations, at, version)
				if err != nil {
					return ymxs.Tune{}, err
				}
				shapes[at][timer] = shape
				continue
			}
			effect, err := operationOf(one, line, at, timer, version, &claims[at],
				&restores[at])
			if err != nil {
				return ymxs.Tune{}, err
			}
			// a line without an operation leaves the timer as it is, and
			// replaces an earlier line of the same row (csv.md 3.9)
			if effect == nil {
				delete(operations[at], timer)
			} else {
				operations[at][timer] = effect
			}
		}
	}
	rows := make([]ymxs.Row, max(count, 0))
	for at := 0; at < count; at++ {
		rows[at] = ymxs.Row{Registers: registers[at], Operations: operations[at], Syncs: syncs[at],
			SyncSteps: lengths[at], Claims: claims[at], Restores: restores[at]}
	}
	rate, err := whole(told.of(one, "rate"), "rate")
	if err != nil {
		return ymxs.Tune{}, err
	}
	table := ymxs.Once(rows)
	if said := told.of(one, "repeat"); said != "" {
		repeat, err := whole(said, "repeat")
		if err != nil {
			return ymxs.Tune{}, err
		}
		table = ymxs.Repeating(rows, repeat)
	}
	title, composer, writer := told.of(one, "title"), told.of(one, "composer"),
		told.of(one, "writer")
	author, comments := told.of(one, "author"), strings.Join(lines, "\n")
	if version < text.Change {
		tune, err := text.Version12(title, composer, writer, rate, table, shapes, sources,
			transformations)
		tune.Author, tune.Comments = author, comments
		return tune, err
	}
	return ymxs.Tune{Title: title, Author: author, Composer: composer, Writer: writer,
		Comments: comments, Rate: rate, Sources: sources, Transformations: transformations,
		ToneScale: scales[tone], BuzzerScale: scales[buzzer], Detunes: detunes,
		Table: table}, nil
}

// scalesOf adds the scales of a block to those of the tune. The target cell of
// a line is tone or buzzer, and a tune has one scale for each (csv.md 3.13).
func scalesOf(one *block, scales map[string]*ymxs.Scale, tune int) error {
	for _, line := range one.rows {
		target := one.of(line, "target")
		if target != tone && target != buzzer {
			return fmt.Errorf("target is \"%s\", and this form requires tone or buzzer",
				target)
		}
		if scales[target] != nil {
			return fmt.Errorf("tune %d sets the %s scale twice", tune, target)
		}
		period, err := whole(one.of(line, "period"), "period")
		if err != nil {
			return err
		}
		octave, err := whole(one.of(line, "octave"), "octave")
		if err != nil {
			return err
		}
		scales[target] = &ymxs.Scale{Period: period, Octave: octave}
	}
	return nil
}

// SyncName returns the name of the column with the syncs of a voice, syncA to
// syncC (csv.md 3.7).
func SyncName(voice ymxs.Voice) string {
	return "sync" + voice.String()
}

// StepsName returns the name of the column with the sync lengths of a voice,
// syncStepsA to syncStepsC (csv.md 3.7).
func StepsName(voice ymxs.Voice) string {
	return "syncSteps" + voice.String()
}

// EvenName returns the name of the column with the even syncs of a voice in
// version 11, evenSyncA to evenSyncC (csv.md 3.10).
func EvenName(voice ymxs.Voice) string {
	return "evenSync" + voice.String()
}

// foreign returns the error of a block with an unknown name in this tune
// (csv.md 4.1 step 5, 5.1).
func foreign(number int, name string) error {
	return fmt.Errorf("tune %d opens a \"%s\" table, which this form does not have",
		number, Table+name)
}

// shaped checks that every row of a source has as many values as the first,
// and only one in version 3 (json.md 2.4).
func shaped(name string, rows [][]int, version int) error {
	for _, row := range rows {
		if len(row) != len(rows[0]) {
			return fmt.Errorf("source %s has rows of %d and of %d values, and a source"+
				" has one shape", ymxs.Reported(name), len(rows[0]), len(row))
		}
		if len(row) > 1 && version < text.Several {
			return fmt.Errorf("source %s has a row of several values, and version %d"+
				" has one value a row", ymxs.Reported(name), version)
		}
	}
	return nil
}

// timerOf returns the timer of a block with this name.
func timerOf(table string, tune int) (ymxs.Timer, error) {
	said := strings.TrimPrefix(table, "timer")
	for _, timer := range ymxs.Timers {
		if timer.String() == said {
			return timer, nil
		}
	}
	return 0, fmt.Errorf("tune %d opens a \"%s\" table, and a timer is timerA to timer%s",
		tune, Table+table, ymxs.Timers[len(ymxs.Timers)-1])
}

// shapedOf returns the operation of one row on a timer in a file up to
// version 12, read in the order of csv.md 4.1 step 6. text.Version12 makes
// the current operation of it (json.md 2.4).
func shapedOf(acts *block, one []string, sources []ymxs.Source,
	transformations []ymxs.Transformation, at int, version int) (text.Shape, error) {
	shape, err := whole(acts.of(one, "shape"), "shape")
	if err != nil {
		return nil, err
	}
	switch {
	case shape == text.Start:
		number, err := whole(acts.of(one, "source"), "source")
		if err != nil {
			return nil, err
		}
		// from version 9 a source of 0 is copy from frame (csv.md 3.10,
		// SPEC.md 3.8)
		copies := number == 0 && version >= text.Frame
		if !copies && (number < 1 || number > len(sources)) {
			return nil, fmt.Errorf("row %d starts source %d, and the tune runs %d",
				at, number, len(sources))
		}
		target, err := whole(acts.of(one, "target"), "target")
		if err != nil {
			return nil, err
		}
		run, err := text.TargetOf(target, version)
		if err != nil {
			return nil, err
		}
		change, err := retuneOf(acts, one)
		if err != nil {
			return nil, err
		}
		deferred := false
		if version >= text.Deferred {
			deferred, err = flag(acts.of(one, "deferred"))
			if err != nil {
				return nil, err
			}
		}
		var parts []int
		if version >= text.Mapped {
			parts, err = mappingOf(acts.of(one, "mapping"), transformations, at)
			if err != nil {
				return nil, err
			}
		}
		var cut ymxs.Cut
		if version >= text.Cut {
			cut, err = cutOf(acts, one)
			if err != nil {
				return nil, err
			}
		} else {
			cut = ymxs.Whole(sources[number-1])
		}
		begin := text.Begin{Source: number, Target: run, Prescaler: *change.Prescaler,
			Count: *change.Count, TimerReset: change.TimerReset,
			PlaceReset: change.PlaceReset, Deferred: deferred, Parts: parts, Cut: cut}
		if copies {
			begin.Source = ymxs.Frame
			return begin, nil
		}
		if err := text.Fits(sources[number-1], run); err != nil {
			return nil, err
		}
		return begin, nil
	case shape == text.Retune:
		change, err := retuneOf(acts, one)
		if err != nil {
			return nil, err
		}
		return text.Other{Operation: change}, nil
	case shape == text.Stop:
		return text.Other{Operation: ymxs.Stop{}}, nil
	case shape == text.Remap && version >= text.Mapped:
		parts, err := mappingOf(acts.of(one, "mapping"), transformations, at)
		if err != nil {
			return nil, err
		}
		return text.Remapping{Parts: parts}, nil
	case shape == text.Recut && version >= text.Cut:
		cut, err := cutOf(acts, one)
		if err != nil {
			return nil, err
		}
		return text.Other{Operation: ymxs.Recut(cut)}, nil
	}
	return nil, fmt.Errorf("row %d sets shape %d of an effect, and a shape is %d, %d%s",
		at, shape, text.Start, text.Retune, text.Shapes(version))
}

// operationOf returns the operation of one row on a timer in a file from
// version 13, or nil where the line has none (csv.md 3.9). The cells are read
// and checked first, in the order of text.Columns, and then the row as a
// whole, in text.RowError. A claim or a restore goes to claims and restores.
// Where a row has two lines the last one counts. A source or transformation
// that the tune does not have is found later, with the tune (SPEC.md 1.11).
func operationOf(acts *block, one []string, at int, timer ymxs.Timer, version int, claims,
	restores *[4]bool) (ymxs.Operation, error) {
	said := acts.of(one, "source")
	source := text.None
	if said != "" {
		number, err := whole(said, "source")
		if err != nil {
			return nil, err
		}
		source = number
	}
	targeted := acts.of(one, "target")
	var run ymxs.Target
	if targeted != "" {
		number, err := whole(targeted, "target")
		if err != nil {
			return nil, err
		}
		if run, err = text.TargetOf(number, version); err != nil {
			return nil, err
		}
	}
	var change ymxs.Change
	if divides := acts.of(one, "prescaler"); divides != "" {
		by, err := prescaler(acts, one)
		if err != nil {
			return nil, err
		}
		change.Prescaler = &by
	}
	var err error
	if change.Count, err = optional(acts, one, "count"); err != nil {
		return nil, err
	}
	flags := make([]bool, 3)
	for i, named := range []string{"timerReset", "placeReset", "deferred"} {
		set, err := setOf(acts, one, named, at, timer)
		if err != nil {
			return nil, err
		}
		flags[i] = set
	}
	change.TimerReset, change.PlaceReset = flags[0], flags[1]
	mapped := acts.of(one, "mapping")
	if mapped != "" {
		if err := pairs(mapped, version, &change); err != nil {
			return nil, err
		}
	}
	first, last := acts.of(one, "first"), acts.of(one, "last")
	var cut ymxs.Cut
	if first != "" {
		from, err := whole(first, "first")
		if err != nil {
			return nil, err
		}
		cut.First = from
	}
	if last != "" {
		to, err := whole(last, "last")
		if err != nil {
			return nil, err
		}
		cut.Last = to
	}
	if change.Note, err = optional(acts, one, "note"); err != nil {
		return nil, err
	}
	if change.Detune, err = optional(acts, one, "detune"); err != nil {
		return nil, err
	}
	stop, err := setOf(acts, one, "stop", at, timer)
	if err != nil {
		return nil, err
	}
	if claims[timer], restores[timer], err = owned(acts, one, at, timer, version); err != nil {
		return nil, err
	}
	sets := []bool{said != "", run != nil, change.Prescaler != nil, change.Count != nil,
		flags[0], flags[1], flags[2], mapped != "", first != "", last != "",
		change.Note != nil, change.Detune != nil}
	if err := text.RowError(at, timer, sets, stop); err != nil {
		return nil, err
	}
	if stop {
		return ymxs.Stop{}, nil
	}
	if !slices.Contains(sets, true) {
		return nil, nil
	}
	if first != "" {
		change.Cut = &cut
	}
	if said == "" {
		return change, nil
	}
	return ymxs.Start{Source: source, Target: run, Deferred: flags[2], Change: change}, nil
}

// pairs sets the parts of the change to those in a cell, from version 13:
// pairs rN:k with white space between them, N from 0 to 13, and from version
// 17 level:k and shape:k too (csv.md 3.10). Another text, or a name with two
// pairs, is an error (csv.md 5.1). A transformation that the tune does not have
// is found later, with the tune.
func pairs(cell string, version int, change *ymxs.Change) error {
	split := strings.Fields(cell)
	wrong := fmt.Errorf("mapping is \"%s\", and this form requires pairs rN:k", cell)
	if version >= text.PitchParts {
		wrong = fmt.Errorf("mapping is \"%s\", and this form requires pairs rN:k, level:k or"+
			" shape:k", cell)
	}
	if len(split) == 0 {
		return wrong
	}
	for _, pair := range split {
		named, number, found := strings.Cut(pair, ":")
		register, known := registerOf(named)
		level := version >= text.PitchParts && named == text.LevelName
		shape := version >= text.PitchParts && named == text.ShapeName
		if !found || !known && !level && !shape {
			return wrong
		}
		parsed, err := strconv.ParseInt(number, 10, 32)
		if err != nil {
			return wrong
		}
		part := int(parsed)
		_, twice := change.Mapping[register]
		switch {
		case known && !twice:
			if change.Mapping == nil {
				change.Mapping = map[ymxs.Register]int{}
			}
			change.Mapping[register] = part
		case level && change.LevelPart == nil:
			change.LevelPart = &part
		case shape && change.ShapePart == nil:
			change.ShapePart = &part
		default:
			return fmt.Errorf("mapping is \"%s\", and it sets %s twice", cell, named)
		}
	}
	return nil
}

// registerOf returns the register with this name, r0 to r13, or false for
// another text.
func registerOf(named string) (ymxs.Register, bool) {
	for _, register := range ymxs.Registers {
		if text.Name(register) == named {
			return register, true
		}
	}
	return 0, false
}

// setOf returns whether a flag is set, from version 13: 1, or an empty cell
// (csv.md 3.10).
func setOf(acts *block, one []string, named string, at int, timer ymxs.Timer) (bool, error) {
	cell := acts.of(one, named)
	if cell == "1" {
		return true, nil
	}
	if cell != "" {
		return false, fmt.Errorf("timer%s %s at row %d is %s, and %s is 1 or empty", timer,
			named, at, cell, named)
	}
	return false, nil
}

// owned returns whether the line claims the timer, and whether it restores it
// (csv.md 3.9).
func owned(acts *block, one []string, at int, timer ymxs.Timer, version int) (bool, bool,
	error) {
	if version < text.OneColumn {
		claim, err := setOf(acts, one, "claim", at, timer)
		if err != nil {
			return false, false, err
		}
		restore, err := setOf(acts, one, "restore", at, timer)
		return claim, restore, err
	}
	switch cell := acts.of(one, "claimRestore"); cell {
	case "":
		return false, false, nil
	case "1":
		return true, false, nil
	case "2":
		return false, true, nil
	case "3":
		return true, true, nil
	default:
		return false, false, fmt.Errorf("timer%s claimRestore at row %d is %s, and"+
			" claimRestore is 1, 2, 3 or empty", timer, at, cell)
	}
}

// cutOf returns the first and last row of a cut, up to version 12. Rows
// outside the source are found later, with the tune (csv.md 5.3).
func cutOf(acts *block, one []string) (ymxs.Cut, error) {
	first, err := whole(acts.of(one, "first"), "first")
	if err != nil {
		return ymxs.Cut{}, err
	}
	last, err := whole(acts.of(one, "last"), "last")
	if err != nil {
		return ymxs.Cut{}, err
	}
	return ymxs.Cut{First: first, Last: last}, nil
}

// mappingOf returns the mapping in a cell of a file of version 7 to 12:
// numbers with white space between them, or a single 0 for the identity in
// every part. A list with only zeros is an error, as it must be written as 0
// (csv.md 3.10).
func mappingOf(cell string, transformations []ymxs.Transformation, at int) ([]int, error) {
	parts := strings.Fields(cell)
	numbers := make([]int, len(parts))
	for i, part := range parts {
		number, err := strconv.ParseInt(part, 10, 32)
		if err != nil {
			parts = nil
			break
		}
		numbers[i] = int(number)
	}
	if len(parts) == 0 {
		return nil, fmt.Errorf("mapping is \"%s\", and this form requires a"+
			" whole number a part", cell)
	}
	if len(numbers) == 1 && numbers[0] == 0 {
		return nil, nil
	}
	identity := true
	for _, number := range numbers {
		if number != 0 {
			identity = false
		}
	}
	if identity {
		return nil, fmt.Errorf("mapping is \"%s\", and a mapping of the"+
			" identity in every part is 0", cell)
	}
	return text.Parts(numbers, len(transformations), at)
}

func prescaler(acts *block, one []string) (ymxs.Prescaler, error) {
	by, err := whole(acts.of(one, "prescaler"), "prescaler")
	if err != nil {
		return 0, err
	}
	return ymxs.PrescalerBy(by)
}

func rowAt(rows int, said, what string) (int, error) {
	at, err := whole(said, "row")
	if err != nil {
		return 0, err
	}
	if at < 0 || at >= rows {
		return 0, fmt.Errorf("%s at row %d, and the tune runs %d rows", what, at, rows)
	}
	return at, nil
}

// whole returns a whole number of 32 bits, with an optional sign. White space
// around it, as Unicode defines it, is ignored (csv.md 1.3, 1.7).
func whole(said, what string) (int, error) {
	at, err := strconv.ParseInt(strings.TrimSpace(said), 10, 32)
	if err != nil {
		return 0, fmt.Errorf("%s is \"%s\", and this form requires a whole number", what, said)
	}
	return int(at), nil
}

func number(said, what string) (int, error) {
	return whole(said, what)
}

// optional returns the whole number in the column named, or nil for an empty
// cell.
func optional(acts *block, one []string, named string) (*int, error) {
	cell := acts.of(one, named)
	if cell == "" {
		return nil, nil
	}
	at, err := whole(cell, named)
	return &at, err
}

// flag returns whether a flag is set, up to version 12: 1 sets it, and any
// other whole number is clear (csv.md 3.10).
func flag(said string) (bool, error) {
	at, err := whole(said, "true or false")
	return at == 1, err
}

// retuneOf returns the prescaler, count and resets of a start or a retune, up
// to version 12, read in that order.
func retuneOf(acts *block, one []string) (ymxs.Change, error) {
	by, err := prescaler(acts, one)
	if err != nil {
		return ymxs.Change{}, err
	}
	count, err := whole(acts.of(one, "count"), "count")
	if err != nil {
		return ymxs.Change{}, err
	}
	timerReset, err := flag(acts.of(one, "timerReset"))
	if err != nil {
		return ymxs.Change{}, err
	}
	placeReset, err := flag(acts.of(one, "placeReset"))
	if err != nil {
		return ymxs.Change{}, err
	}
	return ymxs.Retune(by, count, timerReset, placeReset), nil
}

// sections returns the blocks of the text, in order.
func sections(said string) ([]*block, error) {
	var out []*block
	var here *block
	// The name of a block whose column names are still to come.
	naming := ""
	for _, line := range strings.Split(said, "\n") {
		line = strings.TrimSuffix(line, "\r")
		if unfilled(line) == "" && (naming != "" || !rowOfEmptyCells(here, line)) {
			continue
		}
		if strings.HasPrefix(line, "###") {
			if naming != "" {
				return nil, unnamed(naming)
			}
			name := strings.TrimSpace(unfilled(line[3:]))
			if name == "" {
				return nil, fmt.Errorf("a table with no name: %s", line)
			}
			if strings.Contains(name, ",") {
				return nil, fmt.Errorf("the table name \"%s\" has a comma in it: a name"+
					" is alone on its line, and the column names on the line"+
					" after it", name)
			}
			here = &block{name: name}
			out = append(out, here)
			naming = name
			continue
		}
		if here == nil {
			return nil, fmt.Errorf("a row before any table opens: %s", line)
		}
		if naming != "" {
			here.columns = Cells(line)
			naming = ""
			continue
		}
		here.rows = append(here.rows, Cells(line))
	}
	if naming != "" {
		return nil, unnamed(naming)
	}
	return out, nil
}

// unfilled returns the line without the commas and white space at its end. A
// spreadsheet adds commas to make every line as long as the longest (csv.md
// 1.3, 1.4).
func unfilled(said string) string {
	return strings.TrimRightFunc(said, func(one rune) bool {
		return one == ',' || unicode.IsSpace(one)
	})
}

// rowOfEmptyCells reports whether a line of only commas and white space is a
// row. It is the first row of a source, a transformation or a detune, since
// every cell of such a row can be empty (csv.md 2.1). Elsewhere the line is
// skipped.
func rowOfEmptyCells(here *block, line string) bool {
	return here != nil && len(here.rows) == 0 && strings.Contains(line, ",") &&
		slices.Contains([]string{"source", "transformation", "detune"}, here.name)
}

// unnamed returns the error of a block that ends after its name.
func unnamed(name string) error {
	return fmt.Errorf("the \"%s\" table names no columns: the line after the name is the"+
		" column names", strings.TrimSpace(Table)+" "+name)
}

// Cells returns the cells of a line. Within a quoted cell, two quotes are one
// quote.
func Cells(line string) []string {
	var out []string
	var one strings.Builder
	quoted := false
	runes := []rune(line)
	for at := 0; at < len(runes); at++ {
		c := runes[at]
		switch {
		case quoted:
			if c == '"' {
				if at+1 < len(runes) && runes[at+1] == '"' {
					one.WriteByte('"')
					at++
				} else {
					quoted = false
				}
			} else {
				one.WriteRune(c)
			}
		case c == '"' && one.Len() == 0:
			quoted = true
		case c == ',':
			out = append(out, one.String())
			one.Reset()
		default:
			one.WriteRune(c)
		}
	}
	out = append(out, one.String())
	return out
}
