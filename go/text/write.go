// Package text reads and writes YMXS JSON (doc/json.md).
//
// Tune data is encoded as columns: index i across the columns is tune
// row i. A timer object has a column for each field some row sets on that
// timer, and a row starts, changes, stops or leaves the timer. A mapping
// cell is 0 for identity at every value, or an array of part numbers when
// transformation lookups are used.
//
// Transformation numbers refer to the tune's transformation list.
// Writers list transformations in order of first use; readers resolve
// numbers in file order. Identity-only mappings read back as the zero
// Mapping.
//
// Layout follows json.md 9: outer objects use one field per line, while
// long numeric arrays wrap at Wrap values.
package text

import (
	"strconv"
	"strings"

	"github.com/odipar/ymxs/go/ymxs"
)

// Format is the name the tree calls itself by.
const Format = "ymxs"

// Version is the version of the structure this maps, and the version a
// writer writes.
const Version = 13

// Change is the first version with a start, a change and a stop, a timer
// object with a column for each field (json.md 6.1): a file of a version
// before it has a shape column, and a start, a retune, a stop, a remap or a
// recut at a row (json.md 2.4).
const Change = 13

// Steps is the first version with a row's sync lengths: in a file of a
// version before it syncSteps is an error of the form (json.md 2.4).
const Steps = 12

// Even is the one version with a row's even syncs, each a sync length of 2:
// in a file of another version evenSyncs is an error of the form (json.md
// 2.4).
const Even = 11

// Sync is the first version with a row's syncs and the targets of a sync,
// syncToneA to syncToneC: in a file of a version before it syncs and a
// target of 25 to 27 are errors of the form (json.md 2.4).
const Sync = 10

// Frame is the first version with copy from frame, a start of source 0: in
// a file of a version before it a source of 0 is an error of the form
// (json.md 2.4).
const Frame = 9

// Cut is the first version with a start's cut and a recut: in a file of a
// version before it every start reads with the cut of the whole table of
// its source, and shape 4 is an error of the form (json.md 2.4).
const Cut = 8

// Mapped is the first version with transformations, mappings and a remap:
// in a file of a version before it every start reads with the mapping of
// no parts, and shape 3 is an error of the form (json.md 2.4).
const Mapped = 7

// Deferred is the first version with a start's deferred: in a file of a
// version before it every start reads with it clear (json.md 2.4).
const Deferred = 5

// Several is the first version with sources of several values a row and
// targets of several registers: a file of a version before it has one value
// a row in every source and a target of 0 to 13 (json.md 2.4).
const Several = 4

// Oldest is the oldest version a reader reads; it reads every version from
// this one to Version (json.md 2.4).
const Oldest = 3

// Reads is the versions a reader reads, as its report lists them: Oldest
// to Version, "3, 4, 5, 6, 7, 8, 9, 10, 11, 12 or 13".
var Reads = func() string {
	var said []string
	for version := Oldest; version < Version; version++ {
		said = append(said, strconv.Itoa(version))
	}
	return strings.Join(said, ", ") + " or " + strconv.Itoa(Version)
}()

// None marks a column where the row left that value alone. It
// is free for this, since it fits neither a register nor a part of an
// effect.
const None = -1

// The value of each shape in a file of version 3 to 12.
const (
	Start  = 0
	Retune = 1
	Stop   = 2
	Remap  = 3
	Recut  = 4
)

// Shapes is the shapes of a version after the stop, as the line of a shape
// outside them lists them: none before Mapped, the remap before Cut, and
// the remap and the recut from it. The CSV reader calls it too.
func Shapes(version int) string {
	if version >= Cut {
		return ", " + strconv.Itoa(Stop) + ", " + strconv.Itoa(Remap) + " or " +
			strconv.Itoa(Recut)
	}
	if version >= Mapped {
		return ", " + strconv.Itoa(Stop) + " or " + strconv.Itoa(Remap)
	}
	return " or " + strconv.Itoa(Stop)
}

// Arrays this deep and shallower put each value on a separate line: the
// tunes, the sources, the transformations.
const arrays = 4

// Objects this deep and shallower put each field on a separate line: the
// file, a tune, and a tune's columns.
const objects = 4

// Wrap is the values on one line of a column before it wraps.
const Wrap = 20

const indent = "  "

// Write is the multi as JSON text, ending in a newline.
func Write(multi ymxs.Multi) string {
	var w writer
	w.object(1, func(o *entries) {
		o.text("format", Format)
		o.number("version", Version)
		o.field("tunes", func() {
			w.array(2, len(multi.Tunes), func(at int) {
				w.tune(multi.Tunes[at], 3)
			})
		})
	})
	w.b.WriteByte('\n')
	return w.b.String()
}

// tune writes one tune, its object at that depth.
func (w *writer) tune(tune ymxs.Tune, depth int) {
	rows := ymxs.Rows(tune)
	sources := ymxs.Sources(tune)
	transformations := ymxs.Transformations(tune)
	w.object(depth, func(o *entries) {
		o.text("title", tune.Title)
		o.text("composer", tune.Composer)
		o.text("writer", tune.Writer)
		o.number("rate", tune.Rate)
		o.number("rows", len(rows))
		o.repeat("repeat", tune.Table)
		o.field("sources", func() {
			w.array(depth+1, len(sources), func(at int) {
				source := sources[at]
				w.object(depth+2, func(s *entries) {
					s.text("name", ymxs.SourceName(source))
					s.repeat("repeat", ymxs.SourceRows(source))
					s.field("values", func() {
						w.rows(depth+3, ymxs.SourceRows(source).Rows)
					})
				})
			})
		})
		// json.md 3.7: name, then entries, 20 a line
		o.field("transformations", func() {
			w.array(depth+1, len(transformations), func(at int) {
				transformation := transformations[at]
				w.object(depth+2, func(t *entries) {
					t.text("name", transformation.Name)
					t.field("entries", func() {
						w.values(depth+3, transformation.Entries)
					})
				})
			})
		})
		o.field("registers", func() {
			w.object(depth+1, func(sets *entries) {
				for _, register := range ymxs.Registers {
					column, any := registerColumn(rows, register)
					if any {
						sets.field(Name(register), func() {
							w.values(depth+2, column)
						})
					}
				}
			})
		})
		for _, key := range []string{"syncs", "syncSteps"} {
			of, otherwise := voicesOf(key)
			if !listed(rows, of, otherwise) {
				continue
			}
			o.field(key, func() {
				w.object(depth+1, func(sets *entries) {
					for _, voice := range ymxs.Voices {
						column, any := voiceColumn(rows, voice, of, otherwise)
						if any {
							sets.field(SyncName(voice), func() {
								w.values(depth+2, column)
							})
						}
					}
				})
			})
		}
		for _, timer := range ymxs.Timers {
			if !acts(rows, timer) {
				continue
			}
			o.field("timer"+timer.String(), func() {
				w.timer(rows, sources, transformations, timer, depth+1)
			})
		}
	})
}

// Columns is the columns of a timer object of this version, in the order an
// emitter writes them and a reader reads them (json.md 6.1). The CSV form
// writes them too.
var Columns = []string{"source", "target", "prescaler", "count", "timerReset",
	"placeReset", "deferred", "mapping", "first", "last", "stop"}

// timer writes one timer's object: the operation on that effect at every
// row, and None where the row leaves a field, with a column for each field
// some row sets (json.md 6.1).
func (w *writer) timer(rows []ymxs.Row, sources []ymxs.Source,
	transformations []ymxs.Transformation, timer ymxs.Timer, depth int) {
	columns := make([][]cell, len(Columns))
	for column := range columns {
		columns[column] = make([]cell, len(rows))
	}
	set := make([]bool, len(Columns))
	for at, row := range rows {
		for column, one := range cellsOf(row.Operations[timer], sources, transformations) {
			columns[column][at] = one
			set[column] = set[column] || one.parts != nil || one.number != None
		}
	}
	w.object(depth, func(o *entries) {
		for column, named := range Columns {
			if set[column] {
				o.field(named, func() {
					w.mapping(depth+1, columns[column])
				})
			}
		}
	})
}

// cell is one value of a column of a timer object: a whole number, or an
// array of the numbers of the parts of a mapping where parts is set (json.md
// 6.7).
type cell struct {
	number int
	parts  []int
}

// cellsOf is the cells of one operation, in the order of Columns, None in
// every cell of the nil operation, a row that leaves the timer: a start sets
// its source, its target and its deferral, and the fields of its change; a
// change sets the fields it has and its two resets; a stop sets stop
// (json.md 6.2).
func cellsOf(effect ymxs.Operation, sources []ymxs.Source,
	transformations []ymxs.Transformation) []cell {
	out := make([]cell, len(Columns))
	for column := range out {
		out[column] = cell{number: None}
	}
	var change ymxs.Change
	switch e := effect.(type) {
	case ymxs.Start:
		out[0].number = ymxs.ConnectionNumber(sources, e.Connection)
		out[1].number = ymxs.TargetNumber(ymxs.ConnectionTarget(e.Connection))
		out[6].number = flagged(e.Deferred)
		change = e.Change
	case ymxs.Change:
		change = e
	case ymxs.Stop:
		out[10].number = 1
		return out
	default:
		return out
	}
	if change.Prescaler != nil {
		out[2].number = ymxs.Divides(*change.Prescaler)
	}
	if change.Count != nil {
		out[3].number = *change.Count
	}
	out[4].number = flagged(change.TimerReset)
	out[5].number = flagged(change.PlaceReset)
	if change.Mapping != nil {
		out[7] = mappingCell(*change.Mapping, transformations)
	}
	if change.Cut != nil {
		out[8].number, out[9].number = change.Cut.First, change.Cut.Last
	}
	return out
}

// flagged is the cell of a field that is set or clear: 1 or None.
func flagged(set bool) int {
	if set {
		return 1
	}
	return None
}

// mappingCell encodes an mapping with only identity parts as 0.
// Otherwise, it writes an array of part numbers: 0 for Identity and the
// transformation number for a lookup (json.md 6.7). The supplied list
// must include every transformation used by the mapping; a missing one
// panics.
func mappingCell(mapping ymxs.Mapping, transformations []ymxs.Transformation) cell {
	if ymxs.IsIdentity(mapping) {
		return cell{}
	}
	parts, err := ymxs.PartNumbers(mapping, transformations)
	if err != nil {
		panic(err)
	}
	return cell{parts: parts}
}

// Name is the name of a register in a form: r0 to r13.
func Name(register ymxs.Register) string {
	return "r" + strconv.Itoa(ymxs.Number(register))
}

// registerColumn is one register's value on every row, and None where the
// row does not set it, with whether any row sets it at all.
func registerColumn(rows []ymxs.Row, register ymxs.Register) ([]int, bool) {
	column := make([]int, len(rows))
	any := false
	for at, row := range rows {
		value, set := row.Registers[register]
		if set {
			column[at] = value
			any = true
		} else {
			column[at] = None
		}
	}
	return column, any
}

// SyncName is the key of a voice's column of syncs: a, b or c (json.md
// 5.4).
func SyncName(voice ymxs.Voice) string {
	return strings.ToLower(voice.String())
}

// voicesOf is the value of a voice at a row the object key writes, and the
// value a voice without a column has at every row: a sync, 1 or 0, for
// syncs, and the sync length, 1 where absent, for syncSteps (json.md 5.4,
// 5.5).
func voicesOf(key string) (func(ymxs.Row, ymxs.Voice) int, int) {
	if key == "syncSteps" {
		return ymxs.Steps, 1
	}
	return func(row ymxs.Row, voice ymxs.Voice) int { return flag(row.Syncs[voice]) }, 0
}

// listed is whether some voice has a value of other than otherwise at some
// row.
func listed(rows []ymxs.Row, of func(ymxs.Row, ymxs.Voice) int, otherwise int) bool {
	for _, voice := range ymxs.Voices {
		if _, any := voiceColumn(rows, voice, of, otherwise); any {
			return true
		}
	}
	return false
}

// voiceColumn is one voice's column of syncs or of sync lengths: its value
// of at each row, with whether some row has a value other than otherwise.
func voiceColumn(rows []ymxs.Row, voice ymxs.Voice, of func(ymxs.Row, ymxs.Voice) int,
	otherwise int) ([]int, bool) {
	column := make([]int, len(rows))
	any := false
	for at, row := range rows {
		column[at] = of(row, voice)
		any = any || column[at] != otherwise
	}
	return column, any
}

func acts(rows []ymxs.Row, timer ymxs.Timer) bool {
	for _, row := range rows {
		if _, on := row.Operations[timer]; on {
			return true
		}
	}
	return false
}

func indexOf(sources []ymxs.Source, source ymxs.Source) int {
	for i, one := range sources {
		if ymxs.SourceEqual(one, source) {
			return i
		}
	}
	return -1
}

func flag(set bool) int {
	if set {
		return 1
	}
	return 0
}

// ---------------------------------------------------------- the layout

type writer struct {
	b strings.Builder
}

// entries writes an object's fields, breaking the lines where the depth
// asks for it.
type entries struct {
	w     *writer
	depth int
	at    int
}

// object writes an object at that depth, its fields from write.
func (w *writer) object(depth int, write func(*entries)) {
	w.b.WriteByte('{')
	o := &entries{w: w, depth: depth}
	write(o)
	if depth <= objects && o.at > 0 {
		w.newline(depth - 1)
	}
	w.b.WriteByte('}')
}

// array writes an array of that many values at that depth, each from
// write.
func (w *writer) array(depth, values int, write func(int)) {
	w.b.WriteByte('[')
	for at := 0; at < values; at++ {
		if at == 0 {
			if depth <= arrays {
				w.newline(depth)
			}
		} else {
			w.b.WriteByte(',')
			if depth <= arrays {
				w.newline(depth)
			}
		}
		write(at)
	}
	if depth <= arrays && values > 0 {
		w.newline(depth - 1)
	}
	w.b.WriteByte(']')
}

// rows writes a source's rows: a number where the source has one value a
// row, and an array of its values where it has more (json.md 4.1).
func (w *writer) rows(depth int, rows [][]int) {
	w.array(depth, len(rows), func(at int) {
		if depth > arrays && at > 0 && at%Wrap == 0 {
			w.newline(depth)
		}
		if len(rows[at]) == 1 {
			w.b.WriteString(strconv.Itoa(rows[at][0]))
			return
		}
		w.array(depth+1, len(rows[at]), func(value int) {
			w.b.WriteString(strconv.Itoa(rows[at][value]))
		})
	})
}

// mapping writes a mapping column at that depth: 20 values a line, an
// array among them 20 numbers a line at the depth below (json.md 9.6).
func (w *writer) mapping(depth int, column []cell) {
	w.array(depth, len(column), func(at int) {
		if depth > arrays && at > 0 && at%Wrap == 0 {
			w.newline(depth)
		}
		if column[at].parts == nil {
			w.b.WriteString(strconv.Itoa(column[at].number))
			return
		}
		w.values(depth+1, column[at].parts)
	})
}

// values writes a column at that depth: one line, wrapping at Wrap.
func (w *writer) values(depth int, column []int) {
	w.array(depth, len(column), func(at int) {
		if depth > arrays && at > 0 && at%Wrap == 0 {
			w.newline(depth)
		}
		w.b.WriteString(strconv.Itoa(column[at]))
	})
}

func (w *writer) newline(at int) {
	w.b.WriteByte('\n')
	for i := 0; i < at; i++ {
		w.b.WriteString(indent)
	}
}

// before opens a field: the separator, the line break the depth asks for,
// and the name.
func (o *entries) before(named string) {
	if o.at == 0 {
		if o.depth <= objects {
			o.w.newline(o.depth)
		}
	} else {
		o.w.b.WriteByte(',')
		if o.depth <= objects {
			o.w.newline(o.depth)
		} else {
			o.w.b.WriteByte(' ')
		}
	}
	o.at++
	o.w.b.WriteString(quoted(named))
	o.w.b.WriteString(": ")
}

// field writes one field whose value write emits.
func (o *entries) field(named string, write func()) {
	o.before(named)
	write()
}

func (o *entries) text(named, said string) {
	o.before(named)
	o.w.b.WriteString(quoted(said))
}

func (o *entries) number(named string, value int) {
	o.before(named)
	o.w.b.WriteString(strconv.Itoa(value))
}

// repeat writes the row a table repeats to, null where it plays once.
func (o *entries) repeat(named string, table any) {
	o.before(named)
	at, repeats := tableRepeat(table)
	if repeats {
		o.w.b.WriteString(strconv.Itoa(at))
	} else {
		o.w.b.WriteString("null")
	}
}

// tableRepeat is the row a table repeats to, and whether it repeats.
func tableRepeat(table any) (int, bool) {
	switch t := table.(type) {
	case ymxs.Table[ymxs.Row]:
		return t.Repeat()
	case ymxs.Table[int]:
		return t.Repeat()
	case ymxs.Table[[]int]:
		return t.Repeat()
	}
	return 0, false
}

// quoted is a string as JSON: the quote, the backslash and the control
// characters escaped, and every other byte as it is.
func quoted(said string) string {
	var b strings.Builder
	b.WriteByte('"')
	for _, r := range said {
		switch r {
		case '"':
			b.WriteString("\\\"")
		case '\\':
			b.WriteString("\\\\")
		case '\b':
			b.WriteString("\\b")
		case '\f':
			b.WriteString("\\f")
		case '\n':
			b.WriteString("\\n")
		case '\r':
			b.WriteString("\\r")
		case '\t':
			b.WriteString("\\t")
		default:
			if r < 0x20 {
				b.WriteString("\\u")
				const hex = "0123456789ABCDEF"
				b.WriteString("00")
				b.WriteByte(hex[(r>>4)&0xF])
				b.WriteByte(hex[r&0xF])
			} else {
				b.WriteRune(r)
			}
		}
	}
	b.WriteByte('"')
	return b.String()
}
