package text

import (
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"math"
	"slices"
	"strconv"
	"strings"
	"unicode/utf8"

	"github.com/odipar/ymxs/go/check"
	"github.com/odipar/ymxs/go/ymxs"
)

// Unmarked returns the text without the byte order mark, U+FEFF, that some
// editors write at the start of a UTF-8 file (json.md 1.3, csv.md 1.2).
func Unmarked(said string) string {
	return strings.TrimPrefix(said, "\uFEFF")
}

// Decoded returns the text of a file in UTF-8. The error has the line, from
// 1, and the first wrong byte (json.md 1.3, csv.md 1.2).
func Decoded(file []byte) (string, error) {
	said := string(file)
	if utf8.ValidString(said) {
		return said, nil
	}
	line := 1
	for at := 0; ; {
		one, size := utf8.DecodeRuneInString(said[at:])
		if one == utf8.RuneError && size <= 1 {
			return "", fmt.Errorf("this is not UTF-8: line %d has the byte %02X", line,
				said[at])
		}
		if one == '\n' {
			line++
		}
		at += size
	}
}

// ReadAll returns every multi in the text. Several files can come one after
// another in one stream.
func ReadAll(said string) ([]ymxs.Multi, error) {
	var out []ymxs.Multi
	rest := Unmarked(said)
	for {
		decoder := json.NewDecoder(strings.NewReader(rest))
		decoder.UseNumber()
		tree, err := parse(decoder)
		if err == io.EOF {
			break
		} else if err != nil {
			return nil, fmt.Errorf("this is not JSON: %w", err)
		}
		multi, err := multiOf(tree)
		if err != nil {
			return nil, err
		}
		out = append(out, multi)
		// the next file can begin with a byte order mark too
		rest = Unmarked(strings.TrimLeft(rest[decoder.InputOffset():], " \t\r\n"))
	}
	return out, nil
}

// Read returns the first multi in the text, and ignores what follows it.
func Read(said string) (ymxs.Multi, error) {
	decoder := json.NewDecoder(strings.NewReader(Unmarked(said)))
	decoder.UseNumber()
	tree, err := parse(decoder)
	if err != nil {
		return ymxs.Multi{}, fmt.Errorf("this is not JSON: %w", err)
	}
	return multiOf(tree)
}

// members is a JSON object that keeps the order of its keys in the file.
// Where a key comes twice the last value counts, at the place of the first
// (json.md 8.1).
type members struct {
	names  []string
	values map[string]any
}

func (m *members) get(key string) (any, bool) {
	value, set := m.values[key]
	return value, set
}

// Deepest is the most arrays and objects that a value can be in, itself
// included (json.md 1.3).
const Deepest = 1000

// parse reads the next JSON value: an object as members, an array as []any,
// and a number as json.Number, which keeps it as it is written. It returns
// io.EOF at the end of the text.
func parse(decoder *json.Decoder) (any, error) {
	token, err := decoder.Token()
	if err != nil {
		return nil, err
	}
	return value(decoder, token, 1)
}

// value returns the value that begins with the token. depth is the number of
// arrays and objects that it is in, itself included.
func value(decoder *json.Decoder, token json.Token, depth int) (any, error) {
	delim, ok := token.(json.Delim)
	if !ok {
		return token, nil
	}
	if depth > Deepest {
		return nil, fmt.Errorf("a nesting depth above %d", Deepest)
	}
	switch delim {
	case '{':
		out := &members{values: map[string]any{}}
		for decoder.More() {
			key, err := inside(decoder)
			if err != nil {
				return nil, err
			}
			name, ok := key.(string)
			if !ok {
				return nil, fmt.Errorf("a member name of %v", key)
			}
			next, err := inside(decoder)
			if err != nil {
				return nil, err
			}
			member, err := value(decoder, next, depth+1)
			if err != nil {
				return nil, err
			}
			if _, seen := out.values[name]; !seen {
				out.names = append(out.names, name)
			}
			out.values[name] = member
		}
		if _, err := inside(decoder); err != nil {
			return nil, err
		}
		return out, nil
	case '[':
		out := []any{}
		for decoder.More() {
			next, err := inside(decoder)
			if err != nil {
				return nil, err
			}
			element, err := value(decoder, next, depth+1)
			if err != nil {
				return nil, err
			}
			out = append(out, element)
		}
		if _, err := inside(decoder); err != nil {
			return nil, err
		}
		return out, nil
	}
	return nil, fmt.Errorf("a %v before any value", delim)
}

// inside returns the next token of a value. The end of the text is an error
// here.
func inside(decoder *json.Decoder) (json.Token, error) {
	token, err := decoder.Token()
	if err == io.EOF {
		return nil, io.ErrUnexpectedEOF
	}
	return token, err
}

// multiOf returns the multi in a JSON tree.
func multiOf(tree any) (ymxs.Multi, error) {
	at := object(tree)
	format, err := text(at, "format")
	if err != nil {
		return ymxs.Multi{}, err
	}
	if format != Format {
		// escaped as in 9.7, so that the message is one line
		shown := quoted(format)
		return ymxs.Multi{}, fmt.Errorf("a tree of %s, and this reads %s",
			shown[1:len(shown)-1], Format)
	}
	version, err := number(at, "version")
	if err != nil {
		return ymxs.Multi{}, err
	}
	if version < Oldest || version > Version {
		return ymxs.Multi{}, fmt.Errorf("version %d, and this reads %s", version, Reads)
	}
	written, err := array(at, "tunes")
	if err != nil {
		return ymxs.Multi{}, err
	}
	var tunes []ymxs.Tune
	for _, one := range written {
		tune, err := tuneOf(one, version)
		if err != nil {
			return ymxs.Multi{}, err
		}
		tunes = append(tunes, tune)
	}
	return check.MustMulti(ymxs.Multi{Tunes: tunes})
}

// tuneOf reads one tune in a tree of this version, in the steps of json.md
// 7.1. An older file is converted to the current structure while it is read:
// fields that it cannot have get the value that means the same, and are
// skipped or an error where the file has them anyway (json.md 2.4, 5.5). The
// operations up to version 12 are converted by Version12.
func tuneOf(tree any, version int) (ymxs.Tune, error) {
	at := object(tree)
	rows, err := number(at, "rows")
	if err != nil {
		return ymxs.Tune{}, err
	}
	if rows > ymxs.MostRows {
		return ymxs.Tune{}, errors.New(check.TooManyRows(rows))
	}
	sources, err := sourcesOf(at, version)
	if err != nil {
		return ymxs.Tune{}, err
	}
	// a file up to version 6 has no transformations: every value is written
	// as it is (json.md 2.4)
	var transformations []ymxs.Transformation
	if version >= Mapped {
		err := lists(at, "transformations", func(name string, entries []int) {
			transformations = append(transformations,
				ymxs.Transformation{Name: name, Entries: entries})
		})
		if err != nil {
			return ymxs.Tune{}, err
		}
	}
	// json.md 2.4: a file before version 16 has no scales and no detunes, and
	// such a key is skipped there
	var toneScale, buzzerScale *ymxs.Scale
	var detunes []ymxs.Detune
	if version >= Pitches {
		if toneScale, err = scaleOf(at, "toneScale"); err != nil {
			return ymxs.Tune{}, err
		}
		if buzzerScale, err = scaleOf(at, "buzzerScale"); err != nil {
			return ymxs.Tune{}, err
		}
		if _, set := at.get("detunes"); set {
			err := lists(at, "detunes", func(name string, entries []int) {
				detunes = append(detunes, ymxs.Detune{Name: name, Entries: entries})
			})
			if err != nil {
				return ymxs.Tune{}, err
			}
		}
	}
	// A count below 1 is an error of the structure, and is found later
	// (SPEC.md 1.11).
	registers := make([]map[ymxs.Register]int, max(rows, 0))
	operations := make([]map[ymxs.Timer]ymxs.Operation, max(rows, 0))
	shapes := make([]map[ymxs.Timer]Shape, max(rows, 0))
	for i := 0; i < rows; i++ {
		registers[i] = map[ymxs.Register]int{}
		operations[i] = map[ymxs.Timer]ymxs.Operation{}
		shapes[i] = map[ymxs.Timer]Shape{}
	}
	if written, set := at.get("registers"); set {
		sets, ok := written.(*members)
		if !ok {
			return ymxs.Tune{}, fmt.Errorf("registers is %s, and this form requires a"+
				" column a register", other(written))
		}
		for _, register := range ymxs.Registers {
			column, set := sets.get(Name(register))
			if !set {
				continue
			}
			named := Name(register)
			values, err := cells(column, rows, named, version >= Change)
			if err != nil {
				return ymxs.Tune{}, err
			}
			for row := 0; row < rows; row++ {
				value, err := whole(values[row], named, "row", row)
				if err != nil {
					return ymxs.Tune{}, err
				}
				if value != None {
					registers[row][register] = value
				}
			}
		}
	}
	syncs := make([][3]bool, max(rows, 0))
	steps := make([]map[ymxs.Voice]int, max(rows, 0))
	for row := range steps {
		steps[row] = map[ymxs.Voice]int{}
	}
	err = voices(at, "syncs", rows, version, version >= Sync, "syncs", false,
		func(voice ymxs.Voice, row, value int) error {
			one, err := binary("syncs", voice, row, value, "a sync")
			syncs[row][voice] = one
			return err
		})
	if err != nil {
		return ymxs.Tune{}, err
	}
	// json.md 5.5: from version 13 a -1 leaves the length as it is; in
	// version 12 every row has the length of each voice, and 1 is the
	// default. A length outside 1 to 16 is an error of the structure, and is
	// found later
	left := 1
	if version >= Change {
		left = None
	}
	err = voices(at, "syncSteps", rows, version, version >= Steps, "sync lengths",
		version >= Change, func(voice ymxs.Voice, row, value int) error {
			if value != left {
				steps[row][voice] = value
			}
			return nil
		})
	if err != nil {
		return ymxs.Tune{}, err
	}
	// json.md 2.4: a voice with an even sync has a sync length of 2
	err = voices(at, "evenSyncs", rows, version, version == Even, "even syncs", false,
		func(voice ymxs.Voice, row, value int) error {
			one, err := binary("evenSyncs", voice, row, value, "an even sync")
			if one {
				steps[row][voice] = 2
			}
			return err
		})
	if err != nil {
		return ymxs.Tune{}, err
	}
	read := reading{sources: sources, transformations: transformations, version: version}
	claims := make([][4]bool, max(rows, 0))
	restores := make([][4]bool, max(rows, 0))
	for _, timer := range ymxs.Timers {
		written, set := at.get("timer" + timer.String())
		if !set {
			continue
		}
		object, ok := written.(*members)
		if !ok {
			return ymxs.Tune{}, fmt.Errorf("timer%s is %s, and this form requires a"+
				" column a part of an effect", timer, other(written))
		}
		// json.md 2.4: only version 14 has claim and restore, only later ones
		// claimRestore, and only versions from 16 note and detune
		if err := ColumnError(object.names, timer, version); err != nil {
			return ymxs.Tune{}, err
		}
		columns := columnsOf(object, timer, fmt.Sprintf("Timer %s's", timer), rows,
			version >= Change)
		for row := 0; row < rows; row++ {
			// up to version 12 a timer has a shape column (json.md 2.4)
			if version < Change {
				shape, err := read.shapedOf(columns, row)
				if err != nil {
					return ymxs.Tune{}, err
				}
				if shape != nil {
					shapes[row][timer] = shape
				}
				continue
			}
			effect, on, err := read.operationOf(columns, row, &claims[row], &restores[row])
			if err != nil {
				return ymxs.Tune{}, err
			}
			if on {
				operations[row][timer] = effect
			}
		}
	}
	built := make([]ymxs.Row, max(rows, 0))
	for row := 0; row < rows; row++ {
		built[row] = ymxs.Row{Registers: registers[row], Operations: operations[row],
			Syncs: syncs[row], SyncSteps: steps[row], Claims: claims[row],
			Restores: restores[row]}
	}
	title, err := text(at, "title")
	if err != nil {
		return ymxs.Tune{}, err
	}
	composer, err := text(at, "composer")
	if err != nil {
		return ymxs.Tune{}, err
	}
	writer, err := text(at, "writer")
	if err != nil {
		return ymxs.Tune{}, err
	}
	author, err := optionalText(at, "author")
	if err != nil {
		return ymxs.Tune{}, err
	}
	comments, err := optionalText(at, "comments")
	if err != nil {
		return ymxs.Tune{}, err
	}
	rate, err := number(at, "rate")
	if err != nil {
		return ymxs.Tune{}, err
	}
	repeat, repeats, err := repeatOf(at)
	if err != nil {
		return ymxs.Tune{}, err
	}
	table := ymxs.Once(built)
	if repeats {
		table = ymxs.Repeating(built, repeat)
	}
	if version < Change {
		tune, err := Version12(title, composer, writer, rate, table, shapes, sources,
			transformations)
		tune.Author, tune.Comments = author, comments
		return tune, err
	}
	return ymxs.Tune{Title: title, Author: author, Composer: composer, Writer: writer,
		Comments: comments, Rate: rate, Sources: sources, Transformations: transformations,
		ToneScale: toneScale, BuzzerScale: buzzerScale, Detunes: detunes, Table: table}, nil
}

func sourcesOf(at *members, version int) ([]ymxs.Source, error) {
	written, err := array(at, "sources")
	if err != nil {
		return nil, err
	}
	var out []ymxs.Source
	for _, one := range written {
		source := object(one)
		written, err := array(source, "values")
		if err != nil {
			return nil, err
		}
		name, err := text(source, "name")
		if err != nil {
			return nil, err
		}
		reported := ymxs.Reported(name)
		// json.md 4.2: a row of one value is a number, and a row of more an
		// array; all rows of a source are the same
		rows := make([][]int, len(written))
		for at, row := range written {
			if made, ok := row.([]any); ok {
				if version < Several {
					return nil, fmt.Errorf("source %s has a row of several values, and"+
						" version %d has one value a row", reported, version)
				}
				if len(made) < 2 || len(made) > 3 {
					return nil, fmt.Errorf("a row of %d values in source %s, and a row"+
						" is a number or two or three values", len(made), reported)
				}
				rows[at] = make([]int, len(made))
				for value, one := range made {
					rows[at][value], err = whole(one, reported, "row", at)
					if err != nil {
						return nil, err
					}
				}
				continue
			}
			value, err := whole(row, reported, "row", at)
			if err != nil {
				return nil, err
			}
			rows[at] = []int{value}
		}
		for _, row := range rows {
			if len(row) != len(rows[0]) {
				return nil, fmt.Errorf("source %s has rows of %d and of %d values, and a"+
					" source has one shape", reported, len(rows[0]), len(row))
			}
		}
		repeat, repeats, err := repeatOf(source)
		if err != nil {
			return nil, err
		}
		table := ymxs.Once(rows)
		if repeats {
			table = ymxs.Repeating(rows, repeat)
		}
		out = append(out, ymxs.Source{Name: name, Table: table})
	}
	return out, nil
}

// lists reads the transformations or the detunes, each in the order of json.md
// 7.1 step 6, and adds each with add. This checks only that the entries are
// whole numbers. Their number and size are checked later, with the tune.
func lists(at *members, key string, add func(name string, entries []int)) error {
	written, err := array(at, key)
	if err != nil {
		return err
	}
	for _, one := range written {
		list := object(one)
		entries, err := array(list, "entries")
		if err != nil {
			return err
		}
		name, err := text(list, "name")
		if err != nil {
			return err
		}
		reported := ymxs.Reported(name)
		made := make([]int, len(entries))
		for entry, value := range entries {
			made[entry], err = whole(value, reported, "entry", entry)
			if err != nil {
				return err
			}
		}
		add(name, made)
	}
	return nil
}

// scaleOf reads the scale key, or nil where the tune does not have it (json.md
// 3.9). The size of its two numbers is checked later, with the tune.
func scaleOf(at *members, key string) (*ymxs.Scale, error) {
	written, set := at.get(key)
	if !set {
		return nil, nil
	}
	scale, ok := written.(*members)
	if !ok {
		return nil, fmt.Errorf("%s is %s, and this form requires a period and an octave", key,
			other(written))
	}
	period, err := number(scale, "period")
	if err != nil {
		return nil, err
	}
	octave, err := number(scale, "octave")
	if err != nil {
		return nil, err
	}
	return &ymxs.Scale{Period: period, Octave: octave}, nil
}

// reading has what is needed to read the operations of a timer: the sources
// and transformations of the tune, and the version of the file.
type reading struct {
	sources         []ymxs.Source
	transformations []ymxs.Transformation
	version         int
}

// timerColumns has the columns of a timer object, or of its mapping. A column
// is converted and checked when its first cell is read, so that errors come in
// the order of json.md 7.1 step 8.
type timerColumns struct {
	object    *members
	timer     ymxs.Timer
	named     string // the object in a message, such as Timer A's
	rows      int
	runs      bool // whether a negative number is a run (json.md 1.9)
	read      map[string]*column
	mapping   *timerColumns
	registers []ymxs.Register // the registers of the mapping
}

// column is a column that was converted: its name in a message, and a cell for
// each row.
type column struct {
	named string
	cells []any
}

// columnsOf returns the columns of an object before the first is read. named is
// the object in a message.
func columnsOf(object *members, timer ymxs.Timer, named string, rows int,
	runs bool) *timerColumns {
	return &timerColumns{object: object, timer: timer, named: named, rows: rows, runs: runs,
		read: map[string]*column{}}
}

// column returns the column key, or nil where the object does not have it.
func (c *timerColumns) column(key string) (*column, error) {
	one, seen := c.read[key]
	if seen {
		return one, nil
	}
	if written, set := c.object.get(key); set {
		named := c.named + " " + key
		values, err := cells(written, c.rows, named, c.runs)
		if err != nil {
			return nil, err
		}
		one = &column{named: named, cells: values}
	}
	c.read[key] = one
	return one, nil
}

// present returns the column key, which a timer up to version 12 must have.
func (c *timerColumns) present(key string) (*column, error) {
	one, err := c.column(key)
	if err == nil && one == nil {
		err = fmt.Errorf("Timer %s has no %q column", c.timer, key)
	}
	return one, err
}

// required reads a whole number from a column that the timer must have.
func (c *timerColumns) required(key string, at int) (int, error) {
	one, err := c.present(key)
	if err != nil {
		return 0, err
	}
	return whole(one.cells[at], one.named, "row", at)
}

// cell reads a whole number, or None where the object has no such column.
func (c *timerColumns) cell(key string, at int) (int, error) {
	one, err := c.column(key)
	if err != nil || one == nil {
		return None, err
	}
	return whole(one.cells[at], one.named, "row", at)
}

// flag reads a 1 or None, and returns whether it is 1 (json.md 6.1).
func (c *timerColumns) flag(key string, at int) (bool, error) {
	value, err := c.cell(key, at)
	if err != nil {
		return false, err
	}
	if value != 1 && value != None {
		return false, fmt.Errorf("timer%s %s at row %d is %d, and %s is 1 or %d", c.timer,
			key, at, value, key, None)
	}
	return value == 1, nil
}

// shapedOf reads the operation of one row on a timer in a file up to version
// 12, or nil where there is none. The value of shape decides which columns
// are read, each checked before the next, in the order of json.md 7.1 step 8.
// Version12 makes the current operation of it (json.md 2.4).
func (r reading) shapedOf(columns *timerColumns, at int) (Shape, error) {
	shape, err := columns.required("shape", at)
	if err != nil || shape == None {
		return nil, err
	}
	switch {
	case shape == Start:
		source, err := columns.required("source", at)
		if err != nil {
			return nil, err
		}
		// from version 9 a source of 0 is copy from frame (json.md 2.4,
		// SPEC.md 3.8)
		copies := source == 0 && r.version >= Frame
		if !copies && (source < 1 || source > len(r.sources)) {
			return nil, fmt.Errorf("row %d starts source %d, and the tune runs %d",
				at, source, len(r.sources))
		}
		target, err := columns.required("target", at)
		if err != nil {
			return nil, err
		}
		run, err := TargetOf(target, r.version)
		if err != nil {
			return nil, err
		}
		change, err := retuneOf(columns, at)
		if err != nil {
			return nil, err
		}
		deferred := None
		if r.version >= Deferred {
			deferred, err = columns.required("deferred", at)
			if err != nil {
				return nil, err
			}
		}
		var parts []int
		if r.version >= Mapped {
			parts, err = r.mappingOf(columns, at)
			if err != nil {
				return nil, err
			}
		}
		var cut ymxs.Cut
		if r.version >= Cut {
			cut, err = cutOf(columns, at)
			if err != nil {
				return nil, err
			}
		} else {
			cut = ymxs.Whole(r.sources[source-1])
		}
		begin := Begin{Source: source, Target: run, Prescaler: *change.Prescaler,
			Count: *change.Count, TimerReset: change.TimerReset,
			PlaceReset: change.PlaceReset, Deferred: deferred == 1, Parts: parts, Cut: cut}
		if copies {
			begin.Source = ymxs.Frame
			return begin, nil
		}
		if err := Fits(r.sources[source-1], run); err != nil {
			return nil, err
		}
		return begin, nil
	case shape == Retune:
		change, err := retuneOf(columns, at)
		if err != nil {
			return nil, err
		}
		return Other{Operation: change}, nil
	case shape == Stop:
		return Other{Operation: ymxs.Stop{}}, nil
	case shape == Remap && r.version >= Mapped:
		parts, err := r.mappingOf(columns, at)
		if err != nil {
			return nil, err
		}
		return Remapping{Parts: parts}, nil
	case shape == Recut && r.version >= Cut:
		cut, err := cutOf(columns, at)
		if err != nil {
			return nil, err
		}
		return Other{Operation: ymxs.Recut(cut)}, nil
	}
	return nil, fmt.Errorf("row %d sets shape %d on Timer %s, and a shape is"+
		" %d, %d, %d%s", at, shape, columns.timer, None, Start, Retune, Shapes(r.version))
}

// Fits returns an error where the source of a start does not have the number
// of values that its target writes, up to version 12 (json.md 8.1). The CSV
// reader uses it too.
func Fits(source ymxs.Source, target ymxs.Target) error {
	if ymxs.SourceColumns(source) != ymxs.TargetColumns(target) {
		return fmt.Errorf("a source of %d values a row on %s, which reads %d",
			ymxs.SourceColumns(source), ymxs.TargetName(target), ymxs.TargetColumns(target))
	}
	return nil
}

// ColumnError returns the error of a timer column that this version of the file
// cannot have, or nil (json.md 2.4): one for claims and restores, and then note
// or detune. columns is the names of the columns of the timer. The CSV reader
// uses it too.
func ColumnError(columns []string, timer ymxs.Timer, version int) error {
	if err := claimError(columns, timer, version); err != nil || version >= Pitches {
		return err
	}
	for _, column := range []string{"note", "detune"} {
		if slices.Contains(columns, column) {
			return fmt.Errorf("timer%s %s, and version %d has no %ss", timer, column,
				version, column)
		}
	}
	return nil
}

func claimError(columns []string, timer ymxs.Timer, version int) error {
	for _, column := range []string{"claim", "restore"} {
		if version == Claims || !slices.Contains(columns, column) {
			continue
		}
		if version < Claims {
			return fmt.Errorf("timer%s %s, and version %d has no %ss", timer, column,
				version, column)
		}
		return fmt.Errorf("timer%s %s, and version %d has claimRestore", timer, column,
			version)
	}
	if version >= OneColumn || !slices.Contains(columns, "claimRestore") {
		return nil
	}
	if version < Claims {
		return fmt.Errorf("timer%s claimRestore, and version %d has no claims", timer,
			version)
	}
	return fmt.Errorf("timer%s claimRestore, and version %d has claim and restore", timer,
		version)
}

// operationOf reads the operation of one row on a timer in a file from
// version 13, and whether there is one (json.md 6.2). The cells are read and
// checked first, in the order of Columns, and then the row as a whole, in
// RowError. A claim or a restore goes to claims and restores. A source or
// transformation that the tune does not have is found later, with the tune
// (SPEC.md 1.11).
func (r reading) operationOf(columns *timerColumns, at int, claims,
	restores *[4]bool) (ymxs.Operation, bool, error) {
	timer := columns.timer
	source, err := columns.cell("source", at)
	if err != nil {
		return nil, false, err
	}
	target, err := columns.cell("target", at)
	if err != nil {
		return nil, false, err
	}
	var run ymxs.Target
	if target != None {
		if run, err = TargetOf(target, r.version); err != nil {
			return nil, false, err
		}
	}
	var change ymxs.Change
	divides, err := columns.cell("prescaler", at)
	if err != nil {
		return nil, false, err
	}
	if divides != None {
		by, err := ymxs.PrescalerBy(divides)
		if err != nil {
			return nil, false, err
		}
		change.Prescaler = &by
	}
	count, err := columns.cell("count", at)
	if err != nil {
		return nil, false, err
	}
	if count != None {
		change.Count = &count
	}
	flags := make([]bool, 3)
	for i, named := range []string{"timerReset", "placeReset", "deferred"} {
		if flags[i], err = columns.flag(named, at); err != nil {
			return nil, false, err
		}
	}
	change.TimerReset, change.PlaceReset = flags[0], flags[1]
	if err = columns.partsAt(at, r.version, &change); err != nil {
		return nil, false, err
	}
	first, err := columns.cell("first", at)
	if err != nil {
		return nil, false, err
	}
	last, err := columns.cell("last", at)
	if err != nil {
		return nil, false, err
	}
	note, err := columns.cell("note", at)
	if err != nil {
		return nil, false, err
	}
	detune, err := columns.cell("detune", at)
	if err != nil {
		return nil, false, err
	}
	stop, err := columns.flag("stop", at)
	if err != nil {
		return nil, false, err
	}
	if claims[timer], restores[timer], err = r.owned(columns, at); err != nil {
		return nil, false, err
	}
	sets := []bool{source != None, target != None, divides != None, count != None,
		flags[0], flags[1], flags[2], len(change.Mapping) != 0 || change.LevelPart != nil ||
			change.ShapePart != nil, first != None, last != None, note != None, detune != None}
	if err := RowError(at, timer, sets, stop); err != nil {
		return nil, false, err
	}
	if stop {
		return ymxs.Stop{}, true, nil
	}
	if !slices.Contains(sets, true) {
		return nil, false, nil
	}
	if first != None {
		change.Cut = &ymxs.Cut{First: first, Last: last}
	}
	if note != None {
		change.Note = &note
	}
	if detune != None {
		change.Detune = &detune
	}
	if source == None {
		return change, true, nil
	}
	return ymxs.Start{Source: source, Target: run, Deferred: flags[2], Change: change}, true,
		nil
}

// partsAt sets the parts of the change to those of the row: the number of a
// transformation for each register it lists, and from version 17 the level part
// and the shape part (json.md 6.7). Any other key of mapping is skipped.
func (c *timerColumns) partsAt(at, version int, change *ymxs.Change) error {
	if c.mapping == nil {
		written, set := c.object.get("mapping")
		if !set {
			return nil
		}
		named := c.named + " mapping"
		object, ok := written.(*members)
		if !ok {
			return fmt.Errorf("%s is %s, and this form requires a column a register", named,
				other(written))
		}
		c.mapping = columnsOf(object, c.timer, named, c.rows, c.runs)
		for _, register := range ymxs.Registers {
			if _, set := object.get(Name(register)); set {
				c.registers = append(c.registers, register)
			}
		}
	}
	for _, register := range c.registers {
		part, err := c.mapping.cell(Name(register), at)
		if err != nil {
			return err
		}
		if part != None {
			if change.Mapping == nil {
				change.Mapping = map[ymxs.Register]int{}
			}
			change.Mapping[register] = part
		}
	}
	if version < PitchParts {
		return nil
	}
	level, err := c.mapping.cell(LevelName, at)
	if err != nil {
		return err
	}
	shape, err := c.mapping.cell(ShapeName, at)
	if err != nil {
		return err
	}
	if level != None {
		change.LevelPart = &level
	}
	if shape != None {
		change.ShapePart = &shape
	}
	return nil
}

// RowError returns the error of a row as a whole, or nil (json.md 6.4, csv.md
// 3.10):
//
// - a stop has no other field of an operation;
// - a target or a deferral needs a source;
// - a cut has a first and a last row.
//
// sets has, for each column of Columns before stop, whether the row sets it.
// The CSV reader uses it too.
func RowError(at int, timer ymxs.Timer, sets []bool, stop bool) error {
	if stop {
		if other := slices.Index(sets, true); other >= 0 {
			return fmt.Errorf("row %d stops Timer %s and sets %s, and a stop sets no field",
				at, timer, Columns[other])
		}
		return nil
	}
	if !sets[0] {
		for _, column := range []int{1, 6} {
			if sets[column] {
				return fmt.Errorf("row %d sets %s on Timer %s without a source, and %s is a"+
					" field of a start", at, Columns[column], timer, Columns[column])
			}
		}
	}
	if sets[8] != sets[9] {
		set, other := Columns[8], Columns[9]
		if sets[9] {
			set, other = other, set
		}
		return fmt.Errorf("row %d sets %s on Timer %s without %s, and a cut is the two"+
			" together", at, set, timer, other)
	}
	return nil
}

// owned returns whether the row claims the timer, and whether it restores it
// (json.md 6.1).
func (r reading) owned(columns *timerColumns, at int) (bool, bool, error) {
	if r.version < OneColumn {
		claim, err := columns.flag("claim", at)
		if err != nil {
			return false, false, err
		}
		restore, err := columns.flag("restore", at)
		return claim, restore, err
	}
	cell, err := columns.cell("claimRestore", at)
	if err != nil || cell == None {
		return false, false, err
	}
	if cell < 1 || cell > 3 {
		return false, false, fmt.Errorf("timer%s claimRestore at row %d is %d, and"+
			" claimRestore is 1, 2, 3 or %d", columns.timer, at, cell, None)
	}
	return cell&1 != 0, cell&2 != 0, nil
}

// cutOf reads the first and last row of a cut, up to version 12. Rows outside
// the source are found later, with the tune (json.md 6.6).
func cutOf(columns *timerColumns, at int) (ymxs.Cut, error) {
	first, err := columns.required("first", at)
	if err != nil {
		return ymxs.Cut{}, err
	}
	last, err := columns.required("last", at)
	if err != nil {
		return ymxs.Cut{}, err
	}
	return ymxs.Cut{First: first, Last: last}, nil
}

// mappingOf reads the mapping of a start or a remap in a file of version 7 to
// 12 (json.md 6.8).
func (r reading) mappingOf(columns *timerColumns, at int) ([]int, error) {
	mapping, err := columns.present("mapping")
	if err != nil {
		return nil, err
	}
	return r.mappingAt(mapping.cells[at], at, columns.timer)
}

// mappingAt reads one value of that column (json.md 6.8). It is 0 for the
// identity in every part, or an array with a part for each register. An array
// with only identities is an error, as it must be written as 0.
func (r reading) mappingAt(value any, at int, timer ymxs.Timer) ([]int, error) {
	if number, ok := wholeOf(value); ok && number == 0 {
		return nil, nil
	}
	elements, ok := value.([]any)
	numbers := make([]int, len(elements))
	for i, element := range elements {
		numbers[i], ok = wholeOf(element)
		if !ok {
			break
		}
	}
	if !ok {
		return nil, fmt.Errorf("Timer %s's mapping at row %d is %s, and this"+
			" form requires 0 or an array of whole numbers", timer, at, rendered(value))
	}
	identity := true
	for _, number := range numbers {
		if number != 0 {
			identity = false
		}
	}
	if identity {
		return nil, fmt.Errorf("Timer %s's mapping at row %d is %s, and a"+
			" mapping of the identity in every part is 0", timer, at, rendered(value))
	}
	return Parts(numbers, len(r.transformations), at)
}

// Parts checks the numbers of transformations in a file of version 7 to 12,
// and returns them. A number that the file does not have is an error. The CSV
// reader uses it too.
func Parts(numbers []int, transformations int, at int) ([]int, error) {
	for _, number := range numbers {
		if number < 0 || number > transformations {
			return nil, fmt.Errorf("row %d maps through transformation %d, and the tune"+
				" has %d", at, number, transformations)
		}
	}
	return numbers, nil
}

// retuneOf reads the prescaler, count and resets of a start or a retune, up
// to version 12. Each is checked before the next is read.
func retuneOf(columns *timerColumns, at int) (ymxs.Change, error) {
	prescaler, err := columns.required("prescaler", at)
	if err != nil {
		return ymxs.Change{}, err
	}
	by, err := ymxs.PrescalerBy(prescaler)
	if err != nil {
		return ymxs.Change{}, err
	}
	count, err := columns.required("count", at)
	if err != nil {
		return ymxs.Change{}, err
	}
	timerReset, err := columns.required("timerReset", at)
	if err != nil {
		return ymxs.Change{}, err
	}
	placeReset, err := columns.required("placeReset", at)
	if err != nil {
		return ymxs.Change{}, err
	}
	return ymxs.Retune(by, count, timerReset == 1, placeReset == 1), nil
}

// TargetOf returns the target with this number, or an error where the version
// does not have it (json.md 2.4). The CSV reader uses it too.
func TargetOf(number, version int) (ymxs.Target, error) {
	if version < Several && number > 13 {
		return nil, fmt.Errorf("target %d, and version %d reaches 0 to 13", number,
			version)
	}
	if version < Sync && number > 24 {
		return nil, fmt.Errorf("target %d, and version %d reaches 0 to 24", number,
			version)
	}
	if version < Change && number > 27 {
		return nil, fmt.Errorf("target %d, and version %d reaches 0 to 27", number,
			version)
	}
	if version < Pitches && number > 30 {
		return nil, fmt.Errorf("target %d, and version %d reaches 0 to 30", number,
			version)
	}
	return ymxs.TargetAt(number)
}

// voices reads the object key, with a column for each voice: syncs, sync
// lengths or even syncs (json.md 2.4, 5.4, 5.5). Each cell goes to cell,
// which checks it. has is whether this version of the file can have the
// object, noun its contents as text for a message, and runs whether a
// negative number is a run (json.md 1.9).
func voices(at *members, key string, rows, version int, has bool, noun string, runs bool,
	cell func(voice ymxs.Voice, row, value int) error) error {
	written, set := at.get(key)
	if !set {
		return nil
	}
	if !has {
		return fmt.Errorf("%s, and version %d has no %s", key, version, noun)
	}
	sets, ok := written.(*members)
	if !ok {
		return fmt.Errorf("%s is %s, and this form requires a column a voice",
			key, other(written))
	}
	for _, voice := range ymxs.Voices {
		named := key + " " + SyncName(voice)
		column, set := sets.get(SyncName(voice))
		if !set {
			continue
		}
		values, err := cells(column, rows, named, runs)
		if err != nil {
			return err
		}
		for row := 0; row < rows; row++ {
			value, err := whole(values[row], named, "row", row)
			if err != nil {
				return err
			}
			if err := cell(voice, row, value); err != nil {
				return err
			}
		}
	}
	return nil
}

// binary reads a 0 or 1, and returns whether it is 1 (json.md 5.4). one is
// the name of the value in the error.
func binary(key string, voice ymxs.Voice, row, value int, one string) (bool, error) {
	if value != 0 && value != 1 {
		return false, fmt.Errorf("%s %s at row %d is %d, and %s is 0 or 1", key,
			SyncName(voice), row, value, one)
	}
	return value == 1, nil
}

// cells returns the cells of a column, one for each row (json.md 1.5). With
// runs a number -n is n cells of None (json.md 1.9). The message for a wrong
// length counts these cells too (json.md 8.1).
func cells(written any, rows int, named string, runs bool) ([]any, error) {
	values, ok := written.([]any)
	if !ok {
		return nil, fmt.Errorf("%s is %s, and this form requires a column", named,
			rendered(written))
	}
	length := int64(len(values))
	if runs {
		length = 0
		for _, value := range values {
			length += run(value)
		}
	}
	if length != int64(rows) {
		return nil, fmt.Errorf("%s is %d values long, and the tune has %d rows",
			named, length, rows)
	}
	if length == int64(len(values)) {
		return values, nil
	}
	out := make([]any, 0, rows)
	for _, value := range values {
		if cells := run(value); cells > 1 {
			for ; cells > 0; cells-- {
				out = append(out, left)
			}
			continue
		}
		out = append(out, value)
	}
	return out, nil
}

// left is a cell where the row leaves the field alone (json.md 1.9).
var left any = json.Number(strconv.Itoa(None))

// run returns the number of cells in an element: n for a run -n, and
// otherwise 1 (json.md 1.9).
func run(value any) int64 {
	if at, ok := wholeOf(value); ok && at < None {
		return -int64(at)
	}
	return 1
}

// wholeOf returns the value of a whole number of at most 32 bits, and whether
// the value is one (json.md 1.4).
func wholeOf(value any) (int, bool) {
	said, ok := value.(json.Number)
	if !ok {
		return 0, false
	}
	at, err := said.Int64()
	if err != nil || at < math.MinInt32 || at > math.MaxInt32 {
		return 0, false
	}
	return int(at), true
}

// whole returns the whole number at a place in a column or a list. named is the
// column or the list in a message, of is "row" or "entry", and at is its number.
// The text of the place is only made for an error, because most of a file is
// such numbers.
func whole(value any, named, of string, at int) (int, error) {
	number, ok := wholeOf(value)
	if !ok {
		return 0, notWhole(fmt.Sprintf("%s at %s %d", named, of, at), value)
	}
	return number, nil
}

// notWhole returns the error of a value that is not a whole number. named is
// its place or its key.
func notWhole(named string, value any) error {
	return fmt.Errorf("%s is %s, and this form requires a whole number", named,
		rendered(value))
}

func text(tree *members, key string) (string, error) {
	value, set := tree.get(key)
	if !set {
		return "", fmt.Errorf("%s is null, and this form requires a text", key)
	}
	said, ok := value.(string)
	if !ok {
		return "", fmt.Errorf("%s is %s, and this form requires a text", key,
			rendered(value))
	}
	return said, nil
}

// optionalText returns the text at key, or an empty text where the key is
// absent (json.md 3.2).
func optionalText(tree *members, key string) (string, error) {
	if _, set := tree.get(key); !set {
		return "", nil
	}
	return text(tree, key)
}

func number(tree *members, key string) (int, error) {
	value, set := tree.get(key)
	if !set {
		return 0, fmt.Errorf("%s is null, and this form requires a whole number", key)
	}
	at, ok := wholeOf(value)
	if !ok {
		return 0, notWhole(key, value)
	}
	return at, nil
}

func array(tree *members, key string) ([]any, error) {
	value, set := tree.get(key)
	if !set {
		return nil, fmt.Errorf("%s is null, and this form requires an array", key)
	}
	values, ok := value.([]any)
	if !ok {
		return nil, fmt.Errorf("%s is %s, and this form requires an array", key,
			rendered(value))
	}
	return values, nil
}

// repeatOf returns the repeat row of a table, and whether it repeats.
func repeatOf(tree *members) (int, bool, error) {
	value, set := tree.get("repeat")
	if !set || value == nil {
		return 0, false, nil
	}
	at, ok := wholeOf(value)
	if !ok {
		return 0, false, fmt.Errorf("repeat is %s, and this form requires a row number or"+
			" null", rendered(value))
	}
	return at, true, nil
}

// object returns the value as an object. For another kind it returns an empty
// one, so that the first key read from it is reported as missing (json.md
// 8.2).
func object(value any) *members {
	if at, ok := value.(*members); ok {
		return at
	}
	return &members{values: map[string]any{}}
}

// other returns the kind of a value that should have been an object, for the
// message of json.md 8.1: "an array", or the value itself.
func other(value any) string {
	if _, ok := value.([]any); ok {
		return "an array"
	}
	return rendered(value)
}

// rendered returns a value as it is written in a message (the X of json.md
// 8.1): JSON without spaces, with each number as in the file, each text as in
// json.md 9.7, and the keys of an object in the order of the file.
func rendered(value any) string {
	switch v := value.(type) {
	case nil:
		return "null"
	case bool:
		if v {
			return "true"
		}
		return "false"
	case json.Number:
		return string(v)
	case string:
		return quoted(v)
	case []any:
		var b strings.Builder
		b.WriteByte('[')
		for at, element := range v {
			if at > 0 {
				b.WriteByte(',')
			}
			b.WriteString(rendered(element))
		}
		b.WriteByte(']')
		return b.String()
	case *members:
		var b strings.Builder
		b.WriteByte('{')
		for at, name := range v.names {
			if at > 0 {
				b.WriteByte(',')
			}
			b.WriteString(quoted(name))
			b.WriteByte(':')
			b.WriteString(rendered(v.values[name]))
		}
		b.WriteByte('}')
		return b.String()
	}
	return fmt.Sprintf("%v", value)
}
