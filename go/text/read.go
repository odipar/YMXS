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

// Unmarked is the text without the byte order mark, U+FEFF, at its start
// (json.md 1.3, csv.md 1.2), which some editors write in a UTF-8 file.
func Unmarked(said string) string {
	return strings.TrimPrefix(said, "\uFEFF")
}

// Decoded is the text of a file. The error names the line, from 1, and the
// first byte outside UTF-8 (json.md 1.3, csv.md 1.2).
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

// ReadAll is every multi in the text, one after another. JSON puts no
// count in front of a stream of values, so a reader reads this
// where several files are handed to it as one.
func ReadAll(said string) ([]ymxs.Multi, error) {
	var out []ymxs.Multi
	decoder := json.NewDecoder(strings.NewReader(Unmarked(said)))
	decoder.UseNumber()
	for {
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
	}
	return out, nil
}

// Read is the first multi in the text, and what follows it is left where
// it is.
func Read(said string) (ymxs.Multi, error) {
	decoder := json.NewDecoder(strings.NewReader(Unmarked(said)))
	decoder.UseNumber()
	tree, err := parse(decoder)
	if err != nil {
		return ymxs.Multi{}, fmt.Errorf("this is not JSON: %w", err)
	}
	return multiOf(tree)
}

// members is a JSON object: its members by name, and the names in the
// order the file first has them. Of two members of one name the last is
// read (json.md 9.1), at the place of the first.
type members struct {
	names  []string
	values map[string]any
}

func (m *members) get(key string) (any, bool) {
	value, set := m.values[key]
	return value, set
}

// parse is the next JSON value of the decoder: an object as members, an
// array as []any, a number as json.Number written as the file has it, and
// a text, a boolean or null as encoding/json reads them. io.EOF is the end
// of the text before a value.
func parse(decoder *json.Decoder) (any, error) {
	token, err := decoder.Token()
	if err != nil {
		return nil, err
	}
	return value(decoder, token)
}

// value is the value that begins with the token.
func value(decoder *json.Decoder, token json.Token) (any, error) {
	delim, ok := token.(json.Delim)
	if !ok {
		return token, nil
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
			member, err := value(decoder, next)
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
			element, err := value(decoder, next)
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

// inside is the next token within a value, where the end of the text is
// an error rather than the end of the stream.
func inside(decoder *json.Decoder) (json.Token, error) {
	token, err := decoder.Token()
	if err == io.EOF {
		return nil, io.ErrUnexpectedEOF
	}
	return token, err
}

// multiOf is the multi in a JSON tree.
func multiOf(tree any) (ymxs.Multi, error) {
	at := object(tree)
	format, err := text(at, "format")
	if err != nil {
		return ymxs.Multi{}, err
	}
	if format != Format {
		return ymxs.Multi{}, fmt.Errorf("a tree of %s, and this reads %s", format, Format)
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

// tuneOf is one tune out of a JSON tree, in the steps of json.md 7.1: a file
// of version 3 has one value a row and a target of 0 to 13, and another shape
// in it is an error of the form; a file of version 4 or 3 has every start
// with deferred clear; a file of version 6 or before has every start with the
// identity for every register of its target, and its transformations and
// mapping are skipped; a file of version 7 or before has every start under
// the whole table of its source, and its first and last are skipped; a file
// of version 11 has each voice of a row's even syncs at a sync length of 2; a
// file of version 12 or before has a timer object of a shape column and a
// sync length of each voice at each row, and the lists and the sync lengths
// of its tune are built as Version12 builds them (json.md 2.4, 5.5); in a
// file of version 13 to 15 a column of registers, of syncSteps, of a timer
// object and of its mapping is read with its runs (json.md 1.9).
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
	// a file of version 6 or before has no transformations, and every
	// start of it reads with the identity for every register of its target
	// (json.md 2.4)
	var transformations []ymxs.Transformation
	if version >= Mapped {
		transformations, err = transformationsOf(at)
		if err != nil {
			return ymxs.Tune{}, err
		}
	}
	// A count below 1 is a tune of no rows, an error of the structure
	// (SPEC.md 1.11), and a line of the form reports the count as read.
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
			values, err := cells(column, rows, Name(register), version >= Change)
			if err != nil {
				return ymxs.Tune{}, err
			}
			for row := 0; row < rows; row++ {
				value, err := whole(values[row], fmt.Sprintf("%s at row %d",
					Name(register), row))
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
	// json.md 5.5: -1 is the length the row leaves, and every other whole
	// number the length it sets, so one outside 1 to 16 is an error of the
	// structure; in a file of version 12, 1 is the voice left out and every
	// other whole number its sync length at the row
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
	// json.md 2.4: a voice among the even syncs of a row of version 11 has a
	// sync length of 2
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
	read := reading{sources: sources, transformations: transformations, rows: rows,
		version: version, read: map[string][]any{}}
	claims := make([][4]bool, max(rows, 0))
	restores := make([][4]bool, max(rows, 0))
	for _, timer := range ymxs.Timers {
		written, set := at.get("timer" + timer.String())
		if !set {
			continue
		}
		columns, ok := written.(*members)
		if !ok {
			return ymxs.Tune{}, fmt.Errorf("timer%s is %s, and this form requires a"+
				" column a part of an effect", timer, other(written))
		}
		// a claim or a restore column of another version (json.md 2.4)
		if err := ClaimError(columns.names, timer, version); err != nil {
			return ymxs.Tune{}, err
		}
		for row := 0; row < rows; row++ {
			// a file of version 12 or before has a timer object of a shape
			// column (json.md 2.4)
			if version < Change {
				shape, err := read.shapedOf(columns, row, timer)
				if err != nil {
					return ymxs.Tune{}, err
				}
				if shape != nil {
					shapes[row][timer] = shape
				}
				continue
			}
			effect, on, err := read.operationOf(columns, row, timer, &claims[row],
				&restores[row])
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
		Table: table}, nil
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
		// json.md 4.1: a row is a number where the source has one value a
		// row, and an array of two or three where it has more, one shape
		// through the source
		rows := make([][]int, len(written))
		for at, row := range written {
			named := fmt.Sprintf("%s at row %d", reported, at)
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
					rows[at][value], err = whole(one, named)
					if err != nil {
						return nil, err
					}
				}
				continue
			}
			value, err := whole(row, named)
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

// transformationsOf reads transformations in file order: entries, name,
// then each entry in key order (json.md 7.1 step 7). Parsing checks
// whole numbers; the structure check later validates entry count and
// byte range.
func transformationsOf(at *members) ([]ymxs.Transformation, error) {
	written, err := array(at, "transformations")
	if err != nil {
		return nil, err
	}
	var out []ymxs.Transformation
	for _, one := range written {
		transformation := object(one)
		entries, err := array(transformation, "entries")
		if err != nil {
			return nil, err
		}
		name, err := text(transformation, "name")
		if err != nil {
			return nil, err
		}
		made := make([]int, len(entries))
		for key, entry := range entries {
			made[key], err = whole(entry, fmt.Sprintf("%s at entry %d", ymxs.Reported(name),
				key))
			if err != nil {
				return nil, err
			}
		}
		out = append(out, ymxs.Transformation{Name: name, Entries: made})
	}
	return out, nil
}

// reading is the figures the columns of a timer are read against: the
// sources and the transformations of the tune, its row count and the
// version of the file; and the cells of each column of a timer object of
// this version read so far, under the name of the column in its lines.
type reading struct {
	sources         []ymxs.Source
	transformations []ymxs.Transformation
	rows            int
	version         int
	read            map[string][]any
}

// shapedOf is one row's operation on the effect of one timer in a file of
// version 3 to 12, or nil where the row leaves it alone. Each column is read
// and verified before the next, in the order of json.md 7.1 step 8: for a
// start source, target, prescaler, count, timerReset, placeReset, in a file
// of version 5 or later deferred, in a file of version 7 or later mapping,
// and in a file of version 8 first and last; for a remap mapping; for a
// recut first and last. A start's source is then verified to have the
// values a row its target reads (Fits), an error of the form. A retune is a
// change of the prescaler and the count with its resets, and a recut a
// change of the cut, both resets clear (json.md 2.4).
func (r reading) shapedOf(columns *members, at int, timer ymxs.Timer) (Shape, error) {
	shape, err := column(columns, "shape", at, timer, r.rows)
	if err != nil || shape == None {
		return nil, err
	}
	switch {
	case shape == Start:
		source, err := column(columns, "source", at, timer, r.rows)
		if err != nil {
			return nil, err
		}
		// source 0 is copy from frame, from version 9 (json.md 2.4, SPEC.md 3.8)
		copies := source == 0 && r.version >= Frame
		if !copies && (source < 1 || source > len(r.sources)) {
			return nil, fmt.Errorf("row %d starts source %d, and the tune runs %d",
				at, source, len(r.sources))
		}
		target, err := column(columns, "target", at, timer, r.rows)
		if err != nil {
			return nil, err
		}
		run, err := TargetOf(target, r.version)
		if err != nil {
			return nil, err
		}
		change, err := retuneOf(columns, at, timer, r.rows)
		if err != nil {
			return nil, err
		}
		deferred := None
		if r.version >= Deferred {
			deferred, err = column(columns, "deferred", at, timer, r.rows)
			if err != nil {
				return nil, err
			}
		}
		var parts []int
		if r.version >= Mapped {
			parts, err = r.mappingOf(columns, at, timer)
			if err != nil {
				return nil, err
			}
		}
		var cut ymxs.Cut
		if r.version >= Cut {
			cut, err = cutOf(columns, at, timer, r.rows)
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
		change, err := retuneOf(columns, at, timer, r.rows)
		if err != nil {
			return nil, err
		}
		return Other{Operation: change}, nil
	case shape == Stop:
		return Other{Operation: ymxs.Stop{}}, nil
	case shape == Remap && r.version >= Mapped:
		parts, err := r.mappingOf(columns, at, timer)
		if err != nil {
			return nil, err
		}
		return Remapping{Parts: parts}, nil
	case shape == Recut && r.version >= Cut:
		cut, err := cutOf(columns, at, timer, r.rows)
		if err != nil {
			return nil, err
		}
		return Other{Operation: ymxs.Recut(cut)}, nil
	}
	return nil, fmt.Errorf("row %d sets shape %d on Timer %s, and a shape is"+
		" %d, %d, %d%s", at, shape, timer, None, Start, Retune, Shapes(r.version))
}

// Fits is the line of a start of a file of version 3 to 12 whose source has
// other values a row than its target reads (json.md 8.1), or nil. The CSV
// reader calls it too.
func Fits(source ymxs.Source, target ymxs.Target) error {
	if ymxs.SourceColumns(source) != ymxs.TargetColumns(target) {
		return fmt.Errorf("a source of %d values a row on %s, which reads %d",
			ymxs.SourceColumns(source), ymxs.TargetName(target), ymxs.TargetColumns(target))
	}
	return nil
}

// ClaimError is the error of a claim or a restore column that a file of the
// version does not have, or nil (json.md 2.4): claim, then restore, in a file
// of a version other than Claims, then claimRestore in a file of a version
// before OneColumn. columns is the names of the columns of the timer. The CSV
// reader calls it too.
func ClaimError(columns []string, timer ymxs.Timer, version int) error {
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

// operationOf is one row's operation on the effect of one timer in a file of
// version 13 to 15, and whether the row acts on it (json.md 6.2). The cells
// of the row are read in the order of Columns, each verified as it is read,
// an absent column a column of None, the mapping a column a register in
// register order, the claim and the restore into claims and restores, from
// claim and restore in a file of version 14; then the row (RowError). A
// source and a part are read into the structure as they are, and one outside
// the lists of the tune is an error of the structure (SPEC.md 1.11).
func (r reading) operationOf(columns *members, at int, timer ymxs.Timer, claims,
	restores *[4]bool) (ymxs.Operation, bool, error) {
	source, err := r.cell(columns, "source", at, timer)
	if err != nil {
		return nil, false, err
	}
	target, err := r.cell(columns, "target", at, timer)
	if err != nil {
		return nil, false, err
	}
	var run ymxs.Target
	if target != None {
		if run, err = TargetOf(target, Version); err != nil {
			return nil, false, err
		}
	}
	var change ymxs.Change
	divides, err := r.cell(columns, "prescaler", at, timer)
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
	count, err := r.cell(columns, "count", at, timer)
	if err != nil {
		return nil, false, err
	}
	if count != None {
		change.Count = &count
	}
	flags := make([]bool, 3)
	for i, named := range []string{"timerReset", "placeReset", "deferred"} {
		if flags[i], err = r.flag(columns, named, at, timer); err != nil {
			return nil, false, err
		}
	}
	change.TimerReset, change.PlaceReset = flags[0], flags[1]
	if change.Mapping, err = r.partsAt(columns, at, timer); err != nil {
		return nil, false, err
	}
	first, err := r.cell(columns, "first", at, timer)
	if err != nil {
		return nil, false, err
	}
	last, err := r.cell(columns, "last", at, timer)
	if err != nil {
		return nil, false, err
	}
	stop, err := r.flag(columns, "stop", at, timer)
	if err != nil {
		return nil, false, err
	}
	if claims[timer], restores[timer], err = r.owned(columns, at, timer); err != nil {
		return nil, false, err
	}
	sets := []bool{source != None, target != None, divides != None, count != None,
		flags[0], flags[1], flags[2], len(change.Mapping) != 0, first != None,
		last != None}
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
	if source == None {
		return change, true, nil
	}
	return ymxs.Start{Source: source, Target: run, Deferred: flags[2], Change: change}, true,
		nil
}

// partsAt is the parts the mapping of a timer object of this version sets at
// row at: the object of a column a register, each present column read in
// register order, a value other than None the number of the part of that
// register (json.md 6.7). A key other than r0 to r13 is skipped.
func (r reading) partsAt(columns *members, at int, timer ymxs.Timer) (map[ymxs.Register]int,
	error) {
	written, set := columns.get("mapping")
	if !set {
		return nil, nil
	}
	named := fmt.Sprintf("Timer %s's mapping", timer)
	mapping, ok := written.(*members)
	if !ok {
		return nil, fmt.Errorf("%s is %s, and this form requires a column a register", named,
			other(written))
	}
	var out map[ymxs.Register]int
	for _, register := range ymxs.Registers {
		column, set := mapping.get(Name(register))
		if !set {
			continue
		}
		value, err := r.cellOf(column, named+" "+Name(register), at)
		if err != nil {
			return nil, err
		}
		part, err := whole(value, fmt.Sprintf("%s %s at row %d", named, Name(register), at))
		if err != nil {
			return nil, err
		}
		if part != None {
			if out == nil {
				out = map[ymxs.Register]int{}
			}
			out[register] = part
		}
	}
	return out, nil
}

// RowError is the error of the form of a row of a timer of this version, or
// nil (json.md 6.2, csv.md 3.9): a stop with another column set, the first
// such in the order of Columns; a target, then a deferral, without a source;
// a first row of a cut without the last, or the reverse. sets is whether the
// row sets each column of Columns before stop. The CSV reader calls it too.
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

// cell is one value of a column of a whole number of a timer object of this
// version: None where the column is absent.
func (r reading) cell(columns *members, named string, at int, timer ymxs.Timer) (int, error) {
	written, set := columns.get(named)
	if !set {
		return None, nil
	}
	column := fmt.Sprintf("Timer %s's %s", timer, named)
	value, err := r.cellOf(written, column, at)
	if err != nil {
		return 0, err
	}
	return whole(value, fmt.Sprintf("%s at row %d", column, at))
}

// cellOf is cell at of the column written of a timer object of this version
// or of its mapping, named the column in its lines: the column is read into
// its R cells, the runs expanded (json.md 1.9), and verified at the first
// read of a cell of it, in the order of json.md 7.1 step 8.
func (r reading) cellOf(written any, named string, at int) (any, error) {
	read, set := r.read[named]
	if !set {
		var err error
		if read, err = cells(written, r.rows, named, true); err != nil {
			return nil, err
		}
		r.read[named] = read
	}
	return read[at], nil
}

// flag is one value of a column of a field that is set or clear, 1 or None
// (json.md 6.1): whether it is 1.
func (r reading) flag(columns *members, named string, at int, timer ymxs.Timer) (bool,
	error) {
	value, err := r.cell(columns, named, at, timer)
	if err != nil {
		return false, err
	}
	if value != 1 && value != None {
		return false, fmt.Errorf("timer%s %s at row %d is %d, and %s is 1 or %d", timer,
			named, at, value, named, None)
	}
	return value == 1, nil
}

// owned is whether the row claims the timer and whether it restores it: bits
// 0 and 1 of claimRestore, and in a file of version 14 the columns claim and
// restore (json.md 6.1).
func (r reading) owned(columns *members, at int, timer ymxs.Timer) (bool, bool, error) {
	if r.version < OneColumn {
		claim, err := r.flag(columns, "claim", at, timer)
		if err != nil {
			return false, false, err
		}
		restore, err := r.flag(columns, "restore", at, timer)
		return claim, restore, err
	}
	cell, err := r.cell(columns, "claimRestore", at, timer)
	if err != nil || cell == None {
		return false, false, err
	}
	if cell < 1 || cell > 3 {
		return false, false, fmt.Errorf("timer%s claimRestore at row %d is %d, and"+
			" claimRestore is 1, 2, 3 or %d", timer, at, cell, None)
	}
	return cell&1 != 0, cell&2 != 0, nil
}

// cutOf is the cut of a start or a recut: first, then last, each a whole
// number. Its range against the source is an error of the structure
// (json.md 6.6).
func cutOf(columns *members, at int, timer ymxs.Timer, rows int) (ymxs.Cut, error) {
	first, err := column(columns, "first", at, timer, rows)
	if err != nil {
		return ymxs.Cut{}, err
	}
	last, err := column(columns, "last", at, timer, rows)
	if err != nil {
		return ymxs.Cut{}, err
	}
	return ymxs.Cut{First: first, Last: last}, nil
}

// mappingOf reads the mapping of a start or a remap of a file of version 7
// to 12 (json.md 6.8). Verify the column exists and has the tune's row count,
// then read its value at the row (mappingAt).
func (r reading) mappingOf(columns *members, at int, timer ymxs.Timer) ([]int, error) {
	written, set := columns.get("mapping")
	if !set {
		return nil, fmt.Errorf("Timer %s has no %q column", timer, "mapping")
	}
	values, err := sized(written, r.rows, fmt.Sprintf("Timer %s's mapping", timer))
	if err != nil {
		return nil, err
	}
	return r.mappingAt(values[at], at, timer)
}

// mappingAt is the part numbers of a value of the mapping column of a file
// of version 7 to 12: scalar 0, the list of no parts, or an array of whole
// numbers. Reject arrays of only identity parts, including an empty array,
// before verifying each number against the transformations of the file
// (json.md 6.7).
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

// Parts verifies the part numbers of a file of version 7 to 12: 0 is the
// identity, and n selects transformation n of the file, 1 upward. A number
// outside 0 to the transformations of the file is an error of the form.
// The CSV reader uses the same verification.
func Parts(numbers []int, transformations int, at int) ([]int, error) {
	for _, number := range numbers {
		if number < 0 || number > transformations {
			return nil, fmt.Errorf("row %d maps through transformation %d, and the tune"+
				" has %d", at, number, transformations)
		}
	}
	return numbers, nil
}

// retuneOf is the change of the prescaler and the count of a start or a
// retune of a file of version 3 to 12: prescaler, count, timerReset and
// placeReset, each read and verified before the next.
func retuneOf(columns *members, at int, timer ymxs.Timer, rows int) (ymxs.Change, error) {
	prescaler, err := column(columns, "prescaler", at, timer, rows)
	if err != nil {
		return ymxs.Change{}, err
	}
	by, err := ymxs.PrescalerBy(prescaler)
	if err != nil {
		return ymxs.Change{}, err
	}
	count, err := column(columns, "count", at, timer, rows)
	if err != nil {
		return ymxs.Change{}, err
	}
	timerReset, err := column(columns, "timerReset", at, timer, rows)
	if err != nil {
		return ymxs.Change{}, err
	}
	placeReset, err := column(columns, "placeReset", at, timer, rows)
	if err != nil {
		return ymxs.Change{}, err
	}
	return ymxs.Retune(by, count, timerReset == 1, placeReset == 1), nil
}

// TargetOf is the target of a number, read against the version: a file of
// version 3 reaches 0 to 13, of version 4 to 9 0 to 24, and of version 10 to
// 12 0 to 27 (json.md 2.4). The CSV reader calls it too.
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
	return ymxs.TargetAt(number)
}

// column is one value of one of a timer's columns.
func column(columns *members, named string, at int, timer ymxs.Timer,
	rows int) (int, error) {
	written, set := columns.get(named)
	if !set {
		return 0, fmt.Errorf("Timer %s has no %q column", timer, named)
	}
	values, err := sized(written, rows, fmt.Sprintf("Timer %s's %s", timer, named))
	if err != nil {
		return 0, err
	}
	return whole(values[at], fmt.Sprintf("Timer %s's %s at row %d", timer, named, at))
}

// voices reads the object key of a voice's column each, syncs, sync lengths
// or even syncs (json.md 2.4, 5.4, 5.5): each cell of each column present, in
// voice order and row order, to cell, which verifies it as it is read. has
// is whether the file's version has the object, noun the plural in the line
// of another version, and runs whether its columns have runs (json.md 1.9).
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
			value, err := whole(values[row], fmt.Sprintf("%s at row %d", named, row))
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

// binary is a value of a column of syncs or of even syncs, 0 or 1 (json.md
// 5.4): whether it is 1. one is the singular of the error of another value.
func binary(key string, voice ymxs.Voice, row, value int, one string) (bool, error) {
	if value != 0 && value != 1 {
		return false, fmt.Errorf("%s %s at row %d is %d, and %s is 0 or 1", key,
			SyncName(voice), row, value, one)
	}
	return value == 1, nil
}

// sized reads a column, which is one value a row, so its length is the
// tune's row count.
func sized(written any, rows int, named string) ([]any, error) {
	return cells(written, rows, named, false)
}

// cells is the R cells of a column of a tune of R rows (json.md 1.5),
// verified to be a column of R cells: with runs, an element -n below -1 is n
// cells of None and every other element one cell (json.md 1.9); without,
// each element is one cell. The line of another number of cells has L, the
// cells once the runs are read (json.md 8.1).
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

// left is a cell of a run, None (json.md 1.9).
var left any = json.Number(strconv.Itoa(None))

// run is the number of cells of an element of a column of runs (json.md
// 1.9): n for a whole number -n below -1, and 1 for every other element.
func run(value any) int64 {
	if at, ok := wholeOf(value); ok && at < None {
		return -int64(at)
	}
	return 1
}

// wholeOf is the value of a whole number (json.md 1.4): a JSON number of
// an optional - and digits, -2,147,483,648 to 2,147,483,647. A number past
// an int is no value of this form, as one that is not whole is no value of
// it.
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

func whole(value any, named string) (int, error) {
	at, ok := wholeOf(value)
	if !ok {
		return 0, fmt.Errorf("%s is %s, and this form requires a whole number", named,
			rendered(value))
	}
	return at, nil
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

// optionalText is the text at key, or empty text where the tune has no
// such key (json.md 3.2).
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
	return whole(value, key)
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

// repeatOf is the row a table repeats to, and whether it repeats.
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

// object is the object a value is, and an empty one where the value is
// another kind: its line is then that of the first key read (json.md 8.2).
func object(value any) *members {
	if at, ok := value.(*members); ok {
		return at
	}
	return &members{values: map[string]any{}}
}

// other is a value of registers or of a timer object that is no object,
// for its line of json.md 8.1: an array as "an array", and another value as
// rendered writes it.
func other(value any) string {
	if _, ok := value.([]any); ok {
		return "an array"
	}
	return rendered(value)
}

// rendered is a value as the X of json.md 8.1 writes it: JSON text with no
// white space between tokens, each number as the file writes it, each text
// as json.md 9.7 defines, and the members of an object in file order.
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
