// Package text reads and writes tunes as JSON (doc/json.md).
//
// A tune is written in columns. A register has one column, and a timer has
// one for each field. A column has a value for each row, or None where the
// row leaves the field alone. In the file a run of n such cells is the one
// number -n (json.md 1.9). The mapping of a timer is an object with a column
// for each register, one for the level part and one for the shape part.
//
// Sources, transformations and detunes have numbers from 1, in the order of the
// file. Source 0 is copy from frame, and transformation 0 the identity.
//
// json.md 9 defines the layout: each field of an outer object is on a
// separate line, and a long column has wrap values on a line.
package text

import (
	"slices"
	"strconv"
	"strings"

	"github.com/odipar/ymxs/go/ymxs"
)

// Format is the value of the format key.
const Format = "ymxs"

// Version is the newest version that can be read. VersionOf returns the one
// that is written.
const Version = 17

// PitchParts is the version from which a mapping can have the columns level
// and shape (json.md 6.7). Each constant from here to Several is the version
// in which something changed. Reading a file of another version is described
// in json.md 2.4.
const PitchParts = 17

// Pitches is the version from which a tune can have scales and detunes, a
// timer can have the columns note and detune, and there are the targets
// pitchToneA to pitchToneC and pitchBuzzer, 31 to 34. A multi with one of
// these is written in it, unless it has a level part or a shape part (json.md
// 2.1).
const Pitches = 16

// OneColumn is the version from which a timer has one column claimRestore
// (json.md 6.1). A multi without pitches is written in it (json.md 2.1).
const OneColumn = 15

// claims is the only version with the columns claim and restore. Earlier
// versions cannot claim a timer (json.md 6.1).
const claims = 14

// Change is the version from which an operation is a start, a change or a
// stop, with a column for each field. An earlier file has a shape column and
// five kinds of operation, which Version12 converts. Also from this version a
// voice keeps its sync length (json.md 5.5), and there are the targets
// syncVoiceA to syncVoiceC, 28 to 30.
const Change = 13

// Steps is the version from which a row can set sync lengths, in syncSteps.
const Steps = 12

// Even is the only version with evenSyncs, where a voice has a sync length of
// 1 or 2.
const Even = 11

// Sync is the version from which a row can sync a voice, and there are the
// targets syncToneA to syncToneC, 25 to 27.
const Sync = 10

// Frame is the version from which a start can select source 0, copy from
// frame.
const Frame = 9

// Cut is the version from which a start can have a cut. In an earlier file
// every start plays its whole source.
const Cut = 8

// Mapped is the version from which there are transformations. In an earlier
// file every value is written as it is.
const Mapped = 7

// Deferred is the version from which a start can be deferred.
const Deferred = 5

// Several is the version from which a source can have two or three values a
// row, and a target as many registers. Earlier files have only the targets 0
// to 13.
const Several = 4

// Oldest is the oldest version that can be read (json.md 2.4).
const Oldest = 3

// Reads is the versions that can be read, as text for a message.
var Reads = func() string {
	var said []string
	for version := Oldest; version < Version; version++ {
		said = append(said, strconv.Itoa(version))
	}
	return strings.Join(said, ", ") + " or " + strconv.Itoa(Version)
}()

// None is the value of a cell where the row leaves the field alone. No
// register and no field of an effect has this value.
const None = -1

// The values of the shape column, up to version 12.
const (
	Start  = 0
	Retune = 1
	Stop   = 2
	Remap  = 3
	Recut  = 4
)

// Shapes returns the values of shape that the version has after the stop, as
// text for a message. Version 7 added the remap and version 8 the recut. The
// CSV reader uses it too.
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

// The arrays up to this depth have each value on a separate line: the tunes,
// the sources and the transformations.
const arrays = 4

// The objects up to this depth have each field on a separate line: the file,
// a tune, and the columns of a tune.
const objects = 4

// wrap is the number of values on a line of a column.
const wrap = 20

const indent = "  "

// VersionOf returns the version that the multi is written in (json.md 2.1): 17
// where a tune has a level part or a shape part, 16 where one has a scale, a
// detune, a note or a pitch target, and otherwise 15. The CSV writer uses it
// too.
func VersionOf(multi ymxs.Multi) int {
	if slices.ContainsFunc(multi.Tunes, ymxs.MapsPitches) {
		return PitchParts
	}
	if slices.ContainsFunc(multi.Tunes, ymxs.Pitches) {
		return Pitches
	}
	return OneColumn
}

// Write returns the multi as JSON text, with a line feed at the end.
func Write(multi ymxs.Multi) string {
	var w writer
	w.object(1, func(o *entries) {
		o.text("format", Format)
		o.number("version", VersionOf(multi))
		o.field("tunes", func() {
			w.array(2, len(multi.Tunes), func(at int) {
				w.tune(multi.Tunes[at], 3)
			})
		})
	})
	w.b.WriteByte('\n')
	return w.b.String()
}

// tune writes one tune as an object at that depth.
func (w *writer) tune(tune ymxs.Tune, depth int) {
	rows := ymxs.Rows(tune)
	sources := tune.Sources
	transformations := tune.Transformations
	w.object(depth, func(o *entries) {
		metadata := tune.Metadata
		o.text("title", metadata.Title)
		if metadata.Author != "" {
			o.text("author", metadata.Author)
		}
		o.text("composer", metadata.Composer)
		o.text("writer", metadata.Writer)
		if metadata.Comments != "" {
			o.text("comments", metadata.Comments)
		}
		o.number("rate", tune.Rate)
		o.number("rows", len(rows))
		o.repeat("repeat", tune.Table)
		o.field("sources", func() {
			w.array(depth+1, len(sources), func(at int) {
				source := sources[at]
				w.object(depth+2, func(s *entries) {
					s.text("name", source.Name)
					s.repeat("repeat", source.Table)
					s.field("values", func() {
						w.rows(depth+3, source.Table.Rows)
					})
				})
			})
		})
		// json.md 3.4: in the order of their numbers (SPEC.md 1.9)
		o.field("transformations", func() {
			w.array(depth+1, len(transformations), func(at int) {
				w.list(depth+2, transformations[at].Name, transformations[at].Entries)
			})
		})
		// json.md 3.9, 3.10: these are left out where the tune does not have
		// them
		o.scale("toneScale", tune.ToneScale)
		o.scale("buzzerScale", tune.BuzzerScale)
		if detunes := tune.Detunes; len(detunes) != 0 {
			o.field("detunes", func() {
				w.array(depth+1, len(detunes), func(at int) {
					w.list(depth+2, detunes[at].Name, detunes[at].Entries)
				})
			})
		}
		o.field("registers", func() {
			w.object(depth+1, func(sets *entries) {
				for _, register := range ymxs.Registers {
					column, any := registerColumn(rows, register)
					if any {
						sets.field(Name(register), func() {
							w.values(depth+2, runs(column))
						})
					}
				}
			})
		})
		for _, key := range []string{"syncs", "syncSteps"} {
			of := voicesOf(key)
			if !listed(rows, of) {
				continue
			}
			o.field(key, func() {
				w.object(depth+1, func(sets *entries) {
					for _, voice := range ymxs.Voices {
						column, any := voiceColumn(rows, voice, of)
						if key == "syncSteps" {
							column = runs(column)
						}
						if any {
							sets.field(syncName(voice), func() {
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
				w.timer(rows, timer, depth+1)
			})
		}
	})
}

// list writes a transformation or a detune: a name and a list of entries
// (json.md 3.7, 3.10).
func (w *writer) list(depth int, name string, numbers []int) {
	w.object(depth, func(o *entries) {
		o.text("name", name)
		o.field("entries", func() {
			w.values(depth+1, numbers)
		})
	})
}

// Columns is the columns of a timer object, in the order in which they are
// written and read (json.md 6.1). CSV has the same columns.
var Columns = []string{"source", "target", "prescaler", "count", "timerReset",
	"placeReset", "deferred", "mapping", "first", "last", "note", "detune", "stop",
	"claimRestore"}

// mapping is the index of "mapping" in Columns.
var mapping = slices.Index(Columns, "mapping")

// ClaimRestore is the index of "claimRestore" in Columns.
var ClaimRestore = slices.Index(Columns, "claimRestore")

// The names of the level part and the shape part in mapping (json.md 6.7). The
// CSV form uses them too.
const (
	LevelName = "level"
	ShapeName = "shape"
)

// timer writes the object of one timer. Only the columns that some row sets
// are written (json.md 6.3), and mapping only has the parts that some row sets
// (json.md 6.7).
func (w *writer) timer(rows []ymxs.Row, timer ymxs.Timer, depth int) {
	columns := make([][]int, len(Columns))
	for column := range columns {
		columns[column] = make([]int, len(rows))
	}
	set := make([]bool, len(Columns))
	for at, row := range rows {
		cells := cellsOf(row.Operations[timer])
		cells[ClaimRestore] = ClaimRestoreOf(row, timer)
		for column, one := range cells {
			columns[column][at] = one
			set[column] = set[column] || one != None
		}
	}
	parts := partColumns(rows, timer)
	w.object(depth, func(o *entries) {
		for column, named := range Columns {
			if column == mapping {
				if len(parts) == 0 {
					continue
				}
				o.field(named, func() {
					w.broken(depth+1, func(m *entries) {
						for _, part := range parts {
							m.field(part.name, func() {
								w.values(depth+2, runs(part.cells))
							})
						}
					})
				})
			} else if set[column] {
				o.field(named, func() {
					w.values(depth+1, runs(columns[column]))
				})
			}
		}
	})
}

// partColumn is the name of a column of mapping and its cells, one for each
// row.
type partColumn struct {
	name  string
	cells []int
}

// partColumns returns the columns of mapping that some row sets: the part of
// each register, the level part and the shape part (json.md 6.7). A cell is
// None where the row leaves the part as it is.
func partColumns(rows []ymxs.Row, timer ymxs.Timer) []partColumn {
	var out []partColumn
	add := func(name string, of func(ymxs.Change) (int, bool)) {
		cells := make([]int, len(rows))
		any := false
		for at, row := range rows {
			part, set := of(changeOf(row.Operations[timer]))
			if !set {
				part = None
			}
			cells[at] = part
			any = any || set
		}
		if any {
			out = append(out, partColumn{name: name, cells: cells})
		}
	}
	for _, register := range ymxs.Registers {
		add(Name(register), func(change ymxs.Change) (int, bool) {
			part, set := change.Mapping[register]
			return part, set
		})
	}
	add(LevelName, func(change ymxs.Change) (int, bool) { return partOf(change.LevelPart) })
	add(ShapeName, func(change ymxs.Change) (int, bool) { return partOf(change.ShapePart) })
	return out
}

// partOf returns a level part or a shape part, and whether the row sets it.
func partOf(part *int) (int, bool) {
	if part == nil {
		return None, false
	}
	return *part, true
}

// changeOf returns the change of an operation. It has no fields for a stop,
// and for nil.
func changeOf(effect ymxs.Operation) ymxs.Change {
	switch e := effect.(type) {
	case ymxs.Start:
		return e.Change
	case ymxs.Change:
		return e
	}
	return ymxs.Change{}
}

// cellsOf returns the cells of one operation, in the order of Columns
// (json.md 6.2). For nil every cell is None. The mapping is written
// elsewhere, as an object.
func cellsOf(effect ymxs.Operation) []int {
	out := make([]int, len(Columns))
	for column := range out {
		out[column] = None
	}
	var change ymxs.Change
	switch e := effect.(type) {
	case ymxs.Start:
		out[0] = e.Source
		if e.Target != nil {
			out[1] = ymxs.TargetNumber(e.Target)
		}
		out[6] = flagged(e.Deferred)
		change = e.Change
	case ymxs.Change:
		change = e
	case ymxs.Stop:
		out[12] = 1
		return out
	default:
		return out
	}
	if change.Prescaler != nil {
		out[2] = ymxs.Divides(*change.Prescaler)
	}
	if change.Count != nil {
		out[3] = *change.Count
	}
	out[4] = flagged(change.TimerReset)
	out[5] = flagged(change.PlaceReset)
	if change.Cut != nil {
		out[8], out[9] = change.Cut.First, change.Cut.Last
	}
	if change.Note != nil {
		out[10] = *change.Note
	}
	if change.Detune != nil {
		out[11] = *change.Detune
	}
	return out
}

// runs returns the numbers in the file for a column of cells: a run of n
// cells None is the one number -n. A run is always written as long as it can
// be, so a column has only one encoding (json.md 1.9).
func runs(cells []int) []int {
	var out []int
	run := 0
	for _, cell := range cells {
		if cell == None {
			run++
			continue
		}
		if run > 0 {
			out = append(out, -run)
			run = 0
		}
		out = append(out, cell)
	}
	if run > 0 {
		out = append(out, -run)
	}
	return out
}

// flagged returns 1 for a flag that is set, and otherwise None.
func flagged(set bool) int {
	if set {
		return 1
	}
	return None
}

// ClaimRestoreOf returns 1 where the row claims the timer, 2 where it
// restores it, 3 for both, and None for neither (json.md 6.1). The CSV writer
// uses it too.
func ClaimRestoreOf(row ymxs.Row, timer ymxs.Timer) int {
	cell := flag(row.Claims[timer]) + 2*flag(row.Restores[timer])
	if cell == 0 {
		return None
	}
	return cell
}

// Name returns the key of a register: r0 to r13.
func Name(register ymxs.Register) string {
	return "r" + strconv.Itoa(ymxs.Number(register))
}

// registerColumn returns the value that each row sets the register to, or
// None, and whether some row sets it.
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

// syncName returns the key of a voice: a, b or c (json.md 5.4).
func syncName(voice ymxs.Voice) string {
	return strings.ToLower(voice.String())
}

// voicesOf returns the function that reads the object key from a row: for
// syncs 1 or 0, and for syncSteps the length, or None (json.md 5.4, 5.5). It
// also returns whether the row syncs the voice or sets its length.
func voicesOf(key string) func(ymxs.Row, ymxs.Voice) (int, bool) {
	if key == "syncSteps" {
		return func(row ymxs.Row, voice ymxs.Voice) (int, bool) {
			if steps, set := row.SyncSteps[voice]; set {
				return steps, true
			}
			return None, false
		}
	}
	return func(row ymxs.Row, voice ymxs.Voice) (int, bool) {
		return flag(row.Syncs[voice]), row.Syncs[voice]
	}
}

// listed reports whether some row syncs a voice or sets a length.
func listed(rows []ymxs.Row, of func(ymxs.Row, ymxs.Voice) (int, bool)) bool {
	for _, voice := range ymxs.Voices {
		if _, any := voiceColumn(rows, voice, of); any {
			return true
		}
	}
	return false
}

// voiceColumn returns the column of one voice, and whether some row syncs the
// voice or sets its length. Otherwise the column is left out (json.md 5.4,
// 5.5).
func voiceColumn(rows []ymxs.Row, voice ymxs.Voice,
	of func(ymxs.Row, ymxs.Voice) (int, bool)) ([]int, bool) {
	column := make([]int, len(rows))
	any := false
	for at, row := range rows {
		value, set := of(row, voice)
		column[at] = value
		any = any || set
	}
	return column, any
}

func acts(rows []ymxs.Row, timer ymxs.Timer) bool {
	for _, row := range rows {
		if Acts(row, timer) {
			return true
		}
	}
	return false
}

// Acts reports whether the row has an operation, a claim or a restore on the
// timer. The timer then has an object in JSON, and the row a line in CSV.
func Acts(row ymxs.Row, timer ymxs.Timer) bool {
	_, on := row.Operations[timer]
	return on || row.Claims[timer] || row.Restores[timer]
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

// entries writes the fields of an object.
type entries struct {
	w      *writer
	depth  int
	breaks bool
	at     int
}

// object writes an object at that depth, with the fields of write.
func (w *writer) object(depth int, write func(*entries)) {
	w.fields(depth, depth <= objects, write)
}

// broken writes an object with each field on a separate line, at any depth.
// The mapping of a timer is written so (json.md 9.3).
func (w *writer) broken(depth int, write func(*entries)) {
	w.fields(depth, true, write)
}

// fields writes an object at that depth, with each field on a separate line
// where breaks is set.
func (w *writer) fields(depth int, breaks bool, write func(*entries)) {
	w.b.WriteByte('{')
	o := &entries{w: w, depth: depth, breaks: breaks}
	write(o)
	if breaks && o.at > 0 {
		w.newline(depth - 1)
	}
	w.b.WriteByte('}')
}

// array writes an array of that many values, each with write.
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

// rows writes the rows of a source: a row of one value as a number, and a row
// of more as an array (json.md 4.2).
func (w *writer) rows(depth int, rows [][]int) {
	w.array(depth, len(rows), func(at int) {
		if depth > arrays && at > 0 && at%wrap == 0 {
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

// values writes a column, with wrap values on a line.
func (w *writer) values(depth int, column []int) {
	w.array(depth, len(column), func(at int) {
		if depth > arrays && at > 0 && at%wrap == 0 {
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

// before writes what comes before the value of a field: the comma, the line
// break and the key.
func (o *entries) before(named string) {
	if o.at == 0 {
		if o.breaks {
			o.w.newline(o.depth)
		}
	} else {
		o.w.b.WriteByte(',')
		if o.breaks {
			o.w.newline(o.depth)
		} else {
			o.w.b.WriteByte(' ')
		}
	}
	o.at++
	o.w.b.WriteString(quoted(named))
	o.w.b.WriteString(": ")
}

// field writes one field, with write for its value.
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

// scale writes a scale, unless the tune does not have it (json.md 3.9).
func (o *entries) scale(named string, scale *ymxs.Scale) {
	if scale == nil {
		return
	}
	o.field(named, func() {
		o.w.object(o.depth+1, func(s *entries) {
			s.number("period", scale.Period)
			s.number("octave", scale.Octave)
		})
	})
}

// repeat writes the repeat row of a table, or null where it plays once.
func (o *entries) repeat(named string, table any) {
	o.before(named)
	at, repeats := tableRepeat(table)
	if repeats {
		o.w.b.WriteString(strconv.Itoa(at))
	} else {
		o.w.b.WriteString("null")
	}
}

// tableRepeat returns the repeat row of a table, and whether it repeats.
func tableRepeat(table any) (int, bool) {
	switch t := table.(type) {
	case ymxs.Table[ymxs.Row]:
		return t.Repeat()
	case ymxs.Table[[]int]:
		return t.Repeat()
	}
	return 0, false
}

// quoted returns the text as JSON. The quote, the backslash and the control
// characters are escaped, and the rest stays as it is.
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
