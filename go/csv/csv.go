// Package csv reads and writes the CSV encoding of YMXS (doc/csv.md).
//
// A heading beginning "### " opens a block. The next nonblank line
// lists columns, followed by row lines up to the next heading. Blank
// cells leave registers unchanged.
//
// Blocks after a tune block belong to that tune. Value blocks append
// rows to the preceding source; entry blocks append lookup entries to
// the preceding transformation. Position determines these
// relationships. A mapping cell is the parts a row sets, a pair rN:k each,
// register N through part k, separated by white space. The first and last
// cells are the rows of a cut.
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

// Table opens a line that begins a table.
const Table = "### "

// --------------------------------------------------------------- out

// Write is the multi as tables, or the error of the first text with a line
// feed or a carriage return in it, in write order (tools.md 7.4).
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
	row(&out, text.Format, text.Version, len(multi.Tunes))
	for _, tune := range multi.Tunes {
		written(&out, tune)
	}
	return out.String(), nil
}

// unwritable is the line of a text this form cannot write. cell raises it,
// and Write returns it as an error.
type unwritable string

// written puts one tune down: its tune table, then the tables that belong
// to it.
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
		table(out, "comments", "line")
		for _, line := range strings.Split(tune.Comments, "\n") {
			row(out, line)
		}
	}

	for _, source := range tune.Sources {
		table(out, "source", "name", "repeat")
		row(out, source.Name, repeatOf(source.Table.Repeat))
		// the cell is value where the source has one value a row, and
		// value1 to valueU where it has more (csv.md 3.6)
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

	// each transformation in number order, a transformation block then an
	// entry block (csv.md 3.1)
	for _, transformation := range tune.Transformations {
		table(out, "transformation", "name")
		row(out, transformation.Name)
		table(out, "entry", "key", "entry")
		for key, entry := range transformation.Entries {
			row(out, key, entry)
		}
	}

	rows := ymxs.Rows(tune)
	// a voice's sync cell where some row syncs that voice, and its sync
	// length cell where some row sets its sync length (csv.md 3.8)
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

// acts writes one timer's block, where some row acts on that timer, claims
// it or restores it, with every column of text.Columns after row,
// claimRestore where some row claims or restores the timer. The values are the
// ones the JSON form writes, and a cell is empty where that form writes -1
// (csv.md 6.2, 6.3).
func acts(out *strings.Builder, timer ymxs.Timer, rows []ymxs.Row) {
	acted, explicit := false, false
	for _, row := range rows {
		acted = acted || text.Acts(row, timer)
		explicit = explicit || row.Claims[timer] || row.Restores[timer]
	}
	if !acted {
		return
	}
	columns := text.Columns
	if !explicit {
		columns = text.Columns[:text.ClaimRestore]
	}
	named := []any{"timer" + timer.String(), "row"}
	for _, column := range columns {
		named = append(named, column)
	}
	table(out, named...)
	for line, one := range rows {
		if !text.Acts(one, timer) {
			continue
		}
		cells := make([]any, 1+len(columns))
		cells[0] = line
		for at := 1; at < len(cells); at++ {
			cells[at] = ""
		}
		if cell := text.ClaimRestoreOf(one, timer); cell != text.None {
			cells[1+text.ClaimRestore] = cell
		}
		effect, on := one.Operations[timer]
		if !on {
			row(out, cells...)
			continue
		}
		var change ymxs.Change
		switch e := effect.(type) {
		case ymxs.Start:
			cells[1] = e.Source
			if e.Target != nil {
				cells[2] = ymxs.TargetNumber(e.Target)
			}
			cells[7] = flagOf(e.Deferred)
			change = e.Change
		case ymxs.Change:
			change = e
		case ymxs.Stop:
			cells[11] = flagOf(true)
			row(out, cells...)
			continue
		}
		if change.Prescaler != nil {
			cells[3] = ymxs.Divides(*change.Prescaler)
		}
		if change.Count != nil {
			cells[4] = *change.Count
		}
		cells[5] = flagOf(change.TimerReset)
		cells[6] = flagOf(change.PlaceReset)
		cells[8] = mappingCell(change.Mapping)
		if change.Cut != nil {
			cells[9], cells[10] = change.Cut.First, change.Cut.Last
		}
		row(out, cells...)
	}
}

// mappingCell is the cell of a mapping: a pair rN:k for each part it sets,
// in register order, one space between two, and empty where it sets none
// (csv.md 3.9).
func mappingCell(mapping map[ymxs.Register]int) string {
	var pairs []string
	for _, one := range ymxs.Ordered(mapping) {
		pairs = append(pairs, text.Name(one.Register)+":"+strconv.Itoa(one.Value))
	}
	return strings.Join(pairs, " ")
}

// table opens a table and names its columns, after a blank line.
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

// row puts one row down, each cell quoted where it has a comma, a quote or
// a leading or trailing white space, and a row of one empty cell as "": a
// reader skips a blank line (2.1, 2.5).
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

// flagOf is the cell of a field that is set or clear: 1, or empty (csv.md
// 6.3).
func flagOf(set bool) string {
	if set {
		return "1"
	}
	return ""
}

// ---------------------------------------------------------------- in

// block is one table: its name, its column names, and its rows.
type block struct {
	name    string
	columns []string
	rows    [][]string
}

// of is the cell named of a row, or empty text where the table defines no
// such column.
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

// Read is the multi in the text.
func Read(said string) (ymxs.Multi, error) {
	sections, err := sections(text.Unmarked(said))
	if err != nil {
		return ymxs.Multi{}, err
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

// tuneOf is one tune, from the table that opens it and the tables after
// it. A source opens a source table, and the values after it belong to
// that source.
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
	// A count below 1 is a tune of no rows, an error of the structure
	// (SPEC.md 1.11), and a line of the form reports the count as read.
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
			// the repeat cell is read at its source block (csv.md 4.1 step 5)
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
				// the first value is the value cell where it is filled, and
				// the value1 cell otherwise (csv.md 3.6), read as a whole
				// number whether filled or empty (csv.md 5.2)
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
			// in a file of version 6 or before each is a block of any other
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
					// csv.md 3.8: a whole number is the sync length the row
					// sets; in a file of version 12, 1 is the voice left out
					// and every other whole number its sync length at the row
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
					// csv.md 3.10: an even sync of version 11 is a sync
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
		// a claim or a restore column of another version (csv.md 3.10)
		if err := text.ClaimError(one.columns, timer, version); err != nil {
			return ymxs.Tune{}, err
		}
		for _, line := range one.rows {
			at, err := rowAt(count, one.of(line, "row"),
				fmt.Sprintf("tune %d sets an effect", number))
			if err != nil {
				return ymxs.Tune{}, err
			}
			// a file of version 12 or before has a timer block of a shape
			// column (json.md 2.4)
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
			// a row line of empty cells leaves the timer, and replaces an
			// earlier row line of that row (csv.md 3.9)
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
		Table: table}, nil
}

// SyncName is the name of a voice's sync cell in the registers table:
// syncA, syncB or syncC (csv.md 3.8).
func SyncName(voice ymxs.Voice) string {
	return "sync" + voice.String()
}

// StepsName is the cell of a voice's sync length in the registers block,
// syncStepsA to syncStepsC (csv.md 3.8).
func StepsName(voice ymxs.Voice) string {
	return "syncSteps" + voice.String()
}

// EvenName is the cell of a voice's even sync in the registers block of a
// file of version 11, evenSyncA to evenSyncC (csv.md 3.10).
func EvenName(voice ymxs.Voice) string {
	return "evenSync" + voice.String()
}

// foreign is the error of a block of tune number, its name outside those
// csv.md 4.1 step 5 reads in a file of that version (5.1).
func foreign(number int, name string) error {
	return fmt.Errorf("tune %d opens a \"%s\" table, which this form does not have",
		number, Table+name)
}

// shaped reads the rows of a source against one another and against the
// version: every row has as many values as the first, and a file of
// version 3 has one value a row (json.md 2.4).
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

// timerOf is the timer a table of that name is for.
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

// shapedOf is one row's operation on the effect of one timer in a file of
// version 3 to 12, its target, its deferral, its mapping and its cut read
// against the version (json.md 2.4), in the order of csv.md 4.1 step 6, and
// a start's source verified to have the values a row its target reads
// (text.Fits), an error of the form. A retune is a change of the prescaler
// and the count with its resets, and a recut a change of the cut, both
// resets clear.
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
		// source 0 is copy from frame, from version 9 (csv.md 3.10, SPEC.md 3.8)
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

// operationOf is one row's operation on the effect of one timer in a file of
// version 13 to 15, or nil where every cell of an operation in the row line
// is empty (csv.md 3.9). The cells are read in the order of text.Columns,
// each verified as it is read, an empty cell a field the row leaves, the
// claim and the restore into claims and restores, from claim and restore in a
// file of version 14, a later row line of the row replacing them; then the
// row line, as json.md 6.2 reads a row (text.RowError). A source and a part
// are read into the structure as they are, and one outside the lists of the
// tune is an error of the structure (SPEC.md 1.11).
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
		if run, err = text.TargetOf(number, text.Version); err != nil {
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
	if counted := acts.of(one, "count"); counted != "" {
		count, err := whole(counted, "count")
		if err != nil {
			return nil, err
		}
		change.Count = &count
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
		mapping, err := pairs(mapped)
		if err != nil {
			return nil, err
		}
		change.Mapping = mapping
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
	stop, err := setOf(acts, one, "stop", at, timer)
	if err != nil {
		return nil, err
	}
	if claims[timer], restores[timer], err = owned(acts, one, at, timer, version); err != nil {
		return nil, err
	}
	sets := []bool{said != "", run != nil, change.Prescaler != nil, change.Count != nil,
		flags[0], flags[1], flags[2], mapped != "", first != "", last != ""}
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

// pairs is the parts of a mapping cell of a file of version 13 to 15: a pair
// rN:k each, N 0 to 13 and k a whole number, separated by white space (csv.md
// 3.9). A pair of another form, and a register of two pairs, are errors of
// the form (csv.md 5.1); a part outside the transformations of the tune is an
// error of the structure.
func pairs(cell string) (map[ymxs.Register]int, error) {
	out := map[ymxs.Register]int{}
	split := strings.Fields(cell)
	wrong := fmt.Errorf("mapping is \"%s\", and this form requires pairs rN:k", cell)
	if len(split) == 0 {
		return nil, wrong
	}
	for _, pair := range split {
		named, number, found := strings.Cut(pair, ":")
		register, known := registerOf(named)
		if !found || !known {
			return nil, wrong
		}
		part, err := strconv.ParseInt(number, 10, 32)
		if err != nil {
			return nil, wrong
		}
		if _, twice := out[register]; twice {
			return nil, fmt.Errorf("mapping is \"%s\", and it sets %s twice", cell,
				text.Name(register))
		}
		out[register] = int(part)
	}
	return out, nil
}

// registerOf is the register a form calls named, r0 to r13, with true, and
// false for another text.
func registerOf(named string) (ymxs.Register, bool) {
	for _, register := range ymxs.Registers {
		if text.Name(register) == named {
			return register, true
		}
	}
	return 0, false
}

// setOf is a cell of a field that is set or clear in a file of version 13 to
// 15: 1 where it is set, and empty where it is clear (csv.md 3.9).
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

// owned is whether the row line claims the timer and whether it restores it:
// the claimRestore cell 1 for a claim, 2 for a restore and 3 for both, and in
// a file of version 14 the cells claim and restore (csv.md 3.9).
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

// cutOf is the cut of a start or a recut: the first cell, then the last
// cell, each a whole number. Its range against the source is an error of
// the structure (csv.md 5.3).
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

// mappingOf reads a mapping cell of a file of version 7 to 12 by splitting
// at white space and requiring whole numbers. A single 0 is the mapping of
// no parts, the identity for every value. Otherwise, reject all-zero lists,
// then verify each part number against the transformations of the file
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

// whole reads a whole number as csv.md 1.7 defines it: an optional sign and
// the digits 0 to 9, -2,147,483,648 to 2,147,483,647, with the white space
// around it removed, white space the Unicode property White_Space (1.3).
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

// flag reads a cell of 1 or 0, as the JSON form writes one: a whole number
// (csv.md 5.2), set where it is 1.
func flag(said string) (bool, error) {
	at, err := whole(said, "true or false")
	return at == 1, err
}

// retuneOf is the change of the prescaler and the count of a start or a
// retune of a file of version 3 to 12: the divisor and the count read, then
// timerReset and placeReset in that order.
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

// sections is the tables in the text, in file order.
func sections(said string) ([]*block, error) {
	var out []*block
	var here *block
	// The table whose column names the next line is, empty where the line
	// is a row of the table open.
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

// unfilled is the text without the commas and the white space at its end:
// a spreadsheet fills each line with commas to the length of the longest
// (csv.md 1.3, 1.4).
func unfilled(said string) string {
	return strings.TrimRightFunc(said, func(one rune) bool {
		return one == ',' || unicode.IsSpace(one)
	})
}

// rowOfEmptyCells is whether the line, of commas and white space alone, is
// the row of the table open: the one row of a source or of a
// transformation, whose every cell may be empty (csv.md 2.1).
func rowOfEmptyCells(here *block, line string) bool {
	return here != nil && len(here.rows) == 0 && strings.Contains(line, ",") &&
		(here.name == "source" || here.name == "transformation")
}

// unnamed is a table whose name is the last line of it.
func unnamed(name string) error {
	return fmt.Errorf("the \"%s\" table names no columns: the line after the name is the"+
		" column names", strings.TrimSpace(Table)+" "+name)
}

// Cells is one line's cells; a quoted cell is its content, and two quotes
// inside one encode a single quote.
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
