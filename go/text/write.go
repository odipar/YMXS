// Package text reads and writes YMXS JSON (doc/json.md).
//
// Tune data is encoded as columns: cell i across the columns is tune row i,
// a run of n cells of None the one element -n (json.md 1.9). A timer object
// has a column for each field some row sets on that timer, and a row starts,
// changes, stops or leaves the timer. A timer's mapping is an object of a
// column a register some row sets a part of, 0 for the identity and n for
// transformation n.
//
// The source of a start is its number, 1 upward into the sources of the
// tune and 0 for copy from frame, and a part is a number the same way into
// the transformations of the tune. A writer writes the sources and the
// transformations of a tune in list order, and a reader reads them in file
// order.
//
// Layout follows json.md 9: outer objects use one field per line, while
// long numeric arrays wrap at Wrap values.
package text

import (
	"slices"
	"strconv"
	"strings"

	"github.com/odipar/ymxs/go/ymxs"
)

// Format is the name the tree calls itself by.
const Format = "ymxs"

// Version is the version of the structure this maps, and the version a
// writer writes.
const Version = 15

// OneColumn is the first version with a row's claims and restores in one
// column of a timer object, claimRestore (json.md 6.1): in a file of a
// version before it that column is an error of the form, as claim and
// restore are in a file of this version (json.md 2.4).
const OneColumn = 15

// Claims is the first version with a row's claims and restores, and the one
// version with the columns claim and restore of a timer object (json.md
// 6.1): in a file of a version before it either column is an error of the
// form (json.md 2.4).
const Claims = 14

// Change is the first version with a start, a change and a stop, a timer
// object with a column for each field (json.md 6.1), sources and
// transformations a start and a mapping select by number, sync lengths a
// voice keeps (json.md 5.5) and the targets syncVoiceA to syncVoiceC: a file
// of a version before it has a shape column, and a start, a retune, a stop,
// a remap or a recut at a row, a sync length of each voice at each row, and
// a target of 28 to 30 is an error of the form there (json.md 2.4).
const Change = 13

// Steps is the first version with a row's sync lengths: in a file of a
// version before it syncSteps is an error of the form (json.md 2.4).
const Steps = 12

// Even is the one version with a row's even syncs, each a sync length of 2:
// in a file of another version evenSyncs is an error of the form (json.md
// 2.4).
const Even = 11

// Sync is the first version with a row's syncs and the targets syncToneA to
// syncToneC: in a file of a version before it syncs and a target of 25 to 27
// are errors of the form (json.md 2.4).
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
// in a file of a version before it every start reads with the identity for
// every register of its target, and shape 3 is an error of the form
// (json.md 2.4).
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
// to Version, "3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14 or 15".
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
	sources := tune.Sources
	transformations := tune.Transformations
	w.object(depth, func(o *entries) {
		o.text("title", tune.Title)
		if tune.Author != "" {
			o.text("author", tune.Author)
		}
		o.text("composer", tune.Composer)
		o.text("writer", tune.Writer)
		if tune.Comments != "" {
			o.text("comments", tune.Comments)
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
		// json.md 3.7: name, then entries, 20 a line, in the number order of
		// the tune's list (SPEC.md 1.9)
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
				w.timer(rows, timer, depth+1)
			})
		}
	})
}

// Columns is the columns of a timer object of this version, in the order an
// emitter writes them and a reader reads them (json.md 6.1). The CSV form
// writes them too.
var Columns = []string{"source", "target", "prescaler", "count", "timerReset",
	"placeReset", "deferred", "mapping", "first", "last", "stop", "claimRestore"}

// mapping is the place of the mapping among Columns.
var mapping = slices.Index(Columns, "mapping")

// ClaimRestore is the place of the claim and the restore among Columns.
var ClaimRestore = slices.Index(Columns, "claimRestore")

// timer writes one timer's object: the operation on that effect at every
// row, and None where the row leaves a field, each run of None one element
// (json.md 1.9), with a column for each field some row sets (json.md 6.1).
// Its mapping is an object of a column a register some row sets a part of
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
	var parts []ymxs.Register
	for _, register := range ymxs.Registers {
		if _, any := partColumn(rows, timer, register); any {
			parts = append(parts, register)
		}
	}
	w.object(depth, func(o *entries) {
		for column, named := range Columns {
			if column == mapping {
				if len(parts) == 0 {
					continue
				}
				o.field(named, func() {
					w.broken(depth+1, func(m *entries) {
						for _, register := range parts {
							values, _ := partColumn(rows, timer, register)
							m.field(Name(register), func() {
								w.values(depth+2, runs(values))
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

// partColumn is the part of the register each row's operation on the timer
// sets, and None where the row sets none, with whether some row sets one.
func partColumn(rows []ymxs.Row, timer ymxs.Timer, register ymxs.Register) ([]int, bool) {
	column := make([]int, len(rows))
	any := false
	for at, row := range rows {
		column[at] = None
		effect, on := row.Operations[timer]
		if !on {
			continue
		}
		for _, part := range ymxs.MappingOf(effect) {
			if part.Register == register {
				column[at] = part.Value
				any = true
			}
		}
	}
	return column, any
}

// cellsOf is the cells of one operation, in the order of Columns, the
// mapping left to its object, None in every cell of the nil operation, a
// row that leaves the timer: a start sets its source, its target where it
// has one and its deferral, and the fields of its change; a change sets the
// fields it has and its two resets; a stop sets stop (json.md 6.2).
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
		out[10] = 1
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
	return out
}

// runs is the elements of a column of cells: each run of n cells of None,
// between two other cells or between a cell and an end of the column, the
// one element -n, and every other cell one element, so a column has one
// encoding (json.md 1.9).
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

// flagged is the cell of a field that is set or clear: 1 or None.
func flagged(set bool) int {
	if set {
		return 1
	}
	return None
}

// ClaimRestoreOf is the cell of the claim and the restore of the timer at
// the row: 1 for a claim plus 2 for a restore, and None for neither (json.md
// 6.1). The CSV writer calls it too.
func ClaimRestoreOf(row ymxs.Row, timer ymxs.Timer) int {
	cell := flag(row.Claims[timer]) + 2*flag(row.Restores[timer])
	if cell == 0 {
		return None
	}
	return cell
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

// voicesOf is the value of a voice at a row the object key writes, with
// whether the row syncs the voice or sets its length: a sync, 1 or 0, for
// syncs, and the sync length the row sets, None where the row leaves it, for
// syncSteps (json.md 5.4, 5.5).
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

// listed is whether some row syncs some voice or sets its length.
func listed(rows []ymxs.Row, of func(ymxs.Row, ymxs.Voice) (int, bool)) bool {
	for _, voice := range ymxs.Voices {
		if _, any := voiceColumn(rows, voice, of); any {
			return true
		}
	}
	return false
}

// voiceColumn is one voice's column of syncs or of sync lengths: its value
// of at each row, with whether some row syncs the voice or sets its length.
// A voice has a column where some row does (json.md 5.4, 5.5).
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

// Acts is whether the row acts on the timer, claims it or restores it, so
// that the timer has an object in the form, and a row line in CSV.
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

// entries writes an object's fields, breaking the lines where the depth
// asks for it.
type entries struct {
	w      *writer
	depth  int
	breaks bool
	at     int
}

// object writes an object at that depth, its fields from write.
func (w *writer) object(depth int, write func(*entries)) {
	w.fields(depth, depth <= objects, write)
}

// broken writes an object a member of a timer at that depth, its fields
// from write, each on a separate line as a timer's are: the mapping
// (json.md 9.3).
func (w *writer) broken(depth int, write func(*entries)) {
	w.fields(depth, true, write)
}

// fields writes an object at that depth, its fields from write, each on a
// separate line where breaks is set.
func (w *writer) fields(depth int, breaks bool, write func(*entries)) {
	w.b.WriteByte('{')
	o := &entries{w: w, depth: depth, breaks: breaks}
	write(o)
	if breaks && o.at > 0 {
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
