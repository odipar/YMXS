// Package check validates YMXS structures and writer rules.
//
// Tune checks transformations, starts, changes and register values,
// reporting every error in SPEC.md 1.12 order. A start selects its source
// and a mapping its transformations by number, so a number outside the
// lists of the tune, and a source of another width than its target writes,
// are conditions here (SPEC.md 1.11). Optional lookups require valid entry
// counts, keys and mapped register values. The mapping and the cut of a
// change are checked against every start on its timer, including earlier
// and later starts. Tune reads the starts on a timer once, at the first
// change on it with a mapping or a cut, and each mapping and each cut of a
// change once a timer. The values a timer keeps are read in row order from
// row 0 (SPEC.md 1.7).
//
// Writing separately reports breaches of the writer rules in SPEC.md 6.
// Form-specific parsing belongs to the text and csv packages.
package check

import (
	"errors"
	"fmt"
	"math"
	"strconv"
	"strings"

	"github.com/odipar/ymxs/go/ymxs"
)

// Multi lists what is wrong with the multi, or an empty list.
func Multi(multi ymxs.Multi) []string {
	var said []string
	if len(multi.Tunes) == 0 {
		said = append(said, "a multi of no tunes: a host plays one")
	}
	for at, tune := range multi.Tunes {
		for _, one := range Tune(tune) {
			said = append(said, fmt.Sprintf("tune %d: %s", at+1, one))
		}
	}
	return said
}

// Tune lists what is wrong with the tune, or an empty list, in the order
// of SPEC.md 1.12: the rate, the table, each transformation in number
// order under its number and its name, then each row.
func Tune(tune ymxs.Tune) []string {
	return tuneOf(tune, &work{})
}

// work counts what a tune check reads, for a test of its cost: the rows of
// the tune read for starts, the starts read, and the source rows read
// through the mapping of a change.
type work struct {
	rows    int
	starts  int
	sources int
}

// tuneOf is Tune, counting what it reads in w. The starts on a timer are
// read once, at the first change on it with a mapping or a cut, and each
// mapping and each cut once a timer.
func tuneOf(tune ymxs.Tune, w *work) []string {
	var said []string
	if tune.Rate < 1 {
		said = append(said, fmt.Sprintf("a rate of %d: a player is called at least once"+
			" a second", tune.Rate))
	}
	said = append(said, table(len(tune.Table.Rows), tune.Table.Repeat, "the tune")...)
	for at, transformation := range tune.Transformations {
		for _, one := range Transformation(transformation) {
			said = append(said, fmt.Sprintf("transformation %d, %s: %s", at+1,
				ymxs.Reported(transformation.Name), one))
		}
	}
	// the mapping and the cut of a change are read against every start on
	// its timer, at any row; the values a timer keeps are read in row order
	// from row 0 (SPEC.md 1.11)
	kept := ymxs.KeptAfter(tune.Table.Rows)
	starts := &changes{tune: tune, kept: kept}
	// the host has each explicit timer before row 0, and the claims and the
	// restores of the rows move it, read in row order (SPEC.md 1.11)
	explicit := ymxs.Explicit(tune)
	var claimed [4]bool
	before := make([][4]bool, len(tune.Table.Rows))
	for at, row := range tune.Table.Rows {
		before[at] = claimed
		lines := rowOf(starts, row, kept[at], w)
		lines = append(lines, ownership(row, explicit, &claimed)...)
		for _, one := range lines {
			said = append(said, fmt.Sprintf("row %d: %s", at, one))
		}
	}
	if repeat, repeats := tune.Table.Repeat(); repeats && repeat >= 0 &&
		repeat < len(tune.Table.Rows) {
		for _, timer := range explicit {
			if claimed[timer] == before[repeat][timer] {
				continue
			}
			if claimed[timer] {
				said = append(said, fmt.Sprintf("the tune has Timer %v after the last row,"+
					" and the host before the repeat row", timer))
			} else {
				said = append(said, fmt.Sprintf("the host has Timer %v after the last row,"+
					" and the tune before the repeat row", timer))
			}
		}
	}
	return said
}

// ownership lists what is wrong with the claims, the operations and the
// restores of one row on the explicit timers, SPEC.md 1.12 item 2.4.4:
// claimed is the explicit timers the tune has before the row, which this sets
// to those it has after the row. A timer the row claims is the tune's for
// the frame of the row, and one it restores the host's after it (4.7).
func ownership(row ymxs.Row, explicit []ymxs.Timer, claimed *[4]bool) []string {
	var said []string
	for _, timer := range explicit {
		if row.Claims[timer] {
			if claimed[timer] {
				said = append(said, fmt.Sprintf("Timer %v: a claim of a timer the tune has"+
					" already", timer))
			}
			claimed[timer] = true
		}
		if operation, ok := row.Operations[timer]; ok && !claimed[timer] {
			switch operation.(type) {
			case ymxs.Start:
				said = append(said, fmt.Sprintf("Timer %v: a start on a timer the host has",
					timer))
			case ymxs.Change:
				said = append(said, fmt.Sprintf("Timer %v: a change on a timer the host has",
					timer))
			case ymxs.Stop:
				said = append(said, fmt.Sprintf("Timer %v: a stop on a timer the host has",
					timer))
			}
		}
		if row.Restores[timer] {
			if !claimed[timer] {
				said = append(said, fmt.Sprintf("Timer %v: a restore of a timer the host"+
					" has already", timer))
			}
			claimed[timer] = false
		}
	}
	return said
}

// Transformation lists what is wrong with a transformation, or an empty
// list: the number of its entries, where it is outside 1 to 256, then each
// entry outside 0 to 255 in key order.
func Transformation(transformation ymxs.Transformation) []string {
	var said []string
	if _, counted := ymxs.LastKey(transformation); !counted {
		said = append(said, fmt.Sprintf("the transformation has %d entries, and a"+
			" transformation has 1 to %d", len(transformation.Entries), ymxs.MostEntries))
	}
	for key, entry := range transformation.Entries {
		if entry < 0 || entry > ymxs.MostEntry {
			said = append(said, fmt.Sprintf("entry %d is %d, and an entry is 0 to %d", key,
				entry, ymxs.MostEntry))
		}
	}
	return said
}

// rowOf lists what is wrong with a row of the tune: the registers, each
// timer with a start or a change, A to D, then the sync lengths it sets, A
// to C. kept is the values each timer keeps after the row, and the mapping
// and the cut of a change are read against the starts on its timer in the
// tune of starts. A voice keeps the length a row sets, so a length outside 1
// to 16 is the line of the row that sets it.
func rowOf(starts *changes, row ymxs.Row, kept map[ymxs.Timer]ymxs.Kept,
	w *work) []string {
	var said []string
	for _, one := range ymxs.Registered(row) {
		most := ymxs.Most(one.Register)
		if one.Value < 0 || one.Value > most {
			said = append(said, fmt.Sprintf("%s is 0 to %d, and this row sets it to %d",
				one.Register, most, one.Value))
		}
	}
	for _, one := range ymxs.Operations(row) {
		for _, line := range operationIn(starts, one.Timer, one.Operation, kept[one.Timer],
			w) {
			said = append(said, fmt.Sprintf("Timer %s: %s", one.Timer, line))
		}
	}
	for _, voice := range ymxs.Voices {
		if steps, set := row.SyncSteps[voice]; set && (steps < 1 || steps > ymxs.MostSteps) {
			said = append(said, fmt.Sprintf("a sync length of %d for voice %s: a sync is 1"+
				" to %d steps", steps, voice, ymxs.MostSteps))
		}
	}
	return said
}

// operationIn lists what is wrong with one row's operation on the effect of
// the timer, in the order of SPEC.md 1.12 item 2.4.2. kept is the values the
// timer keeps after the row: their target is the target of a start, their
// prescaler and their count the rate of a start and of a change with a
// prescaler or a count, and their parts the parts a start reads its source
// through. The mapping and the cut of a change are read against the starts
// on its timer in starts.
func operationIn(starts *changes, timer ymxs.Timer, effect ymxs.Operation, kept ymxs.Kept,
	w *work) []string {
	tune := starts.tune
	switch e := effect.(type) {
	case ymxs.Start:
		var said []string
		selects := ymxs.Selects(tune, e.Source)
		if !selects {
			said = append(said, fmt.Sprintf("a start of source %d, and the tune has %d",
				e.Source, len(tune.Sources)))
		}
		if kept.Target == nil {
			said = append(said, "a start of no target, and this timer keeps none")
		}
		if kept.Prescaler == nil {
			said = append(said, "a start of no prescaler, and this timer keeps none")
		}
		if kept.Count == nil {
			said = append(said, "a start of no count, and this timer keeps none")
		}
		said = append(said, rated(e.Change, kept)...)
		if selects && kept.Target != nil {
			said = append(said, runs(tune, e, kept.Target, kept)...)
		}
		return append(said, numbered(e.Change, tune)...)
	case ymxs.Change:
		var said []string
		if e.Prescaler == nil && e.Count == nil && len(e.Mapping) == 0 && e.Cut == nil &&
			!e.TimerReset && !e.PlaceReset {
			said = append(said, "a change of no field and no reset: a change sets one at"+
				" least")
		}
		// a change of the mapping or the cut alone leaves the rate as it was,
		// and its line is the line of the row that set it
		if e.Prescaler != nil || e.Count != nil {
			said = append(said, rated(e, kept)...)
		}
		said = append(said, numbered(e, tune)...)
		if len(e.Mapping) != 0 {
			said = append(said, starts.on(timer, w).ofMapping(e.Mapping, w)...)
		}
		if e.Cut != nil {
			said = append(said, starts.on(timer, w).ofCut(*e.Cut)...)
		}
		return said
	case ymxs.Stop:
		return nil
	}
	panic(fmt.Sprintf("no effect %T", effect))
}

// rated is the count of the change where it has one, then the rate of the
// prescaler and the count the timer keeps, where it keeps both (SPEC.md
// 1.11).
func rated(change ymxs.Change, kept ymxs.Kept) []string {
	var said []string
	if change.Count != nil {
		said = append(said, count(*change.Count)...)
	}
	if kept.Prescaler != nil && kept.Count != nil {
		said = append(said, rate(*kept.Prescaler, *kept.Count)...)
	}
	return said
}

// numbered is the line of each part of the mapping of the change outside 0
// to the transformations of the tune, in register order (SPEC.md 1.11,
// 1.12).
func numbered(change ymxs.Change, tune ymxs.Tune) []string {
	var said []string
	most := len(tune.Transformations)
	for _, one := range ymxs.Ordered(change.Mapping) {
		if one.Value < 0 || one.Value > most {
			said = append(said, fmt.Sprintf("a mapping through transformation %d, and the"+
				" tune has %d", one.Value, most))
		}
	}
	return said
}

// cutOf lists what is wrong with the cut of a start against its source of
// rows rows: the first row outside the source, the last row outside it, and
// a last row below the first. Each rests on the row count, so a source of
// no rows has none of them (SPEC.md 1.12). Copy from frame is a source of
// one row (SPEC.md 3.8.4).
func cutOf(cut ymxs.Cut, rows int) []string {
	if rows == 0 {
		return nil
	}
	return append(within(cut, rows), ordered(cut)...)
}

// within lists the lines of a cut whose first or last row is outside the
// rows of a source of rows rows, 1 or more (SPEC.md 3.7.1).
func within(cut ymxs.Cut, rows int) []string {
	var said []string
	if cut.First < 0 || cut.First >= rows {
		said = append(said, fmt.Sprintf("the source has %d rows and the cut begins at row %d",
			rows, cut.First))
	}
	if cut.Last < 0 || cut.Last >= rows {
		said = append(said, fmt.Sprintf("the source has %d rows and the cut ends at row %d",
			rows, cut.Last))
	}
	return said
}

// ordered is the line of a cut whose last row is below its first, or none
// (SPEC.md 3.7.1).
func ordered(cut ymxs.Cut) []string {
	if cut.Last < cut.First {
		return []string{fmt.Sprintf("a cut of rows %d to %d: a cut ends at or after the row"+
			" it begins at", cut.First, cut.Last)}
	}
	return nil
}

// begins is the line of a change of the cut whose first row is below 0, or
// none. The rows of each source are read apart from it, and a timer of no
// start has no source to read (SPEC.md 1.12).
func begins(cut ymxs.Cut) []string {
	if cut.First < 0 {
		return []string{fmt.Sprintf("a cut of rows %d to %d: a cut begins at row 0 or after"+
			" it", cut.First, cut.Last)}
	}
	return nil
}

// mostValues is the most values a row of a source has (SPEC.md 1.8).
const mostValues = 3

// Source lists what is wrong with a source apart from a target, or an empty
// list: its table, a row of a number of values outside 1 to 3, rows of two
// numbers of values, then each value below 0 in row order. The values
// against a register and a transformation rest on the start that runs it,
// and Tune reads those.
func Source(source ymxs.Source) []string {
	said := table(len(source.Table.Rows), source.Table.Repeat, "the source")
	said = append(said, widths(source)...)
	return append(said, below(source)...)
}

// widths lists the lines of the widths of the rows of a source: the first
// row of a number of values outside 1 to 3, then the first row of another
// number than row 0 (SPEC.md 1.11).
func widths(source ymxs.Source) []string {
	var said []string
	rows := source.Table.Rows
	for at, row := range rows {
		if len(row) < 1 || len(row) > mostValues {
			said = append(said, fmt.Sprintf("row %d has %d values, and a row of a source has"+
				" 1 to %d", at, len(row), mostValues))
			break
		}
	}
	for _, row := range rows {
		if len(row) != len(rows[0]) {
			said = append(said, fmt.Sprintf("the source has rows of %d and of %d values, and"+
				" a source has one width", len(rows[0]), len(row)))
			break
		}
	}
	return said
}

// below lists the line of each value of a source below 0, in row order.
func below(source ymxs.Source) []string {
	var said []string
	for at, row := range source.Table.Rows {
		for _, value := range row {
			if value < 0 {
				said = append(said, fmt.Sprintf("row %d is %d, and a register is 0 upward",
					at, value))
			}
		}
	}
	return said
}

// widthsOn lists the lines of the widths of a source of a start on the
// target: those of the source, then the line of a row 0 of another number of
// values than the target writes (SPEC.md 1.11).
func widthsOn(source ymxs.Source, target ymxs.Target) []string {
	said := widths(source)
	rows := source.Table.Rows
	if len(rows) > 0 && len(rows[0]) != ymxs.TargetColumns(target) {
		said = append(said, fmt.Sprintf("a source of %d values a row on %s, which reads %d",
			len(rows[0]), ymxs.TargetName(target), ymxs.TargetColumns(target)))
	}
	return said
}

// read is one row a check reads of the source of a start: its number, and
// its values, value i -1 where the row leaves it out. A value of -1 is
// under every most and every last key, and a transformation reads none.
type read struct {
	at     int
	values []int
}

// reads is the rows a check reads of source number of the tune on the
// target: each row of its table, or of copy from frame each row of the tune
// that sets a register of the target to a value 0 to its most, value i -1
// where that row leaves register i unset or sets it outside that (SPEC.md
// 3.8.4).
func reads(tune ymxs.Tune, number int, target ymxs.Target) []read {
	var out []read
	if source, ok := ymxs.SourceAt(tune, number); ok {
		for at, row := range source.Table.Rows {
			out = append(out, read{at: at, values: row})
		}
		return out
	}
	registers := ymxs.TargetRegisters(target)
	for at, row := range tune.Table.Rows {
		values := make([]int, len(registers))
		any := false
		for i, register := range registers {
			value, set := row.Registers[register]
			if set && value >= 0 && value <= ymxs.Most(register) {
				values[i] = value
				any = true
			} else {
				values[i] = -1
			}
		}
		if any {
			out = append(out, read{at: at, values: values})
		}
	}
	return out
}

// through is the transformation a part selects, with true, and false for
// the identity and for a number outside the transformations of the tune,
// which a check reports as the line of the mapping and reads no value
// through.
func through(tune ymxs.Tune, part int) (ymxs.Transformation, bool) {
	if part >= 1 && part <= len(tune.Transformations) {
		return tune.Transformations[part-1], true
	}
	return ymxs.Transformation{}, false
}

// key is the line of value i of row at of a source on the target, above the
// last key of the transformation it is read through, or of copy from frame
// where copies is set: row at of the tune sets register i of the target to
// it (SPEC.md 3.8.4).
func key(target ymxs.Target, copies bool, at, i, value, last int) string {
	if copies {
		return fmt.Sprintf("row %d sets %s to %d, which copy from frame on %s reads, and a"+
			" key is 0 to %d", at, ymxs.TargetRegisters(target)[i], value,
			ymxs.TargetName(target), last)
	}
	return fmt.Sprintf("a source on %s whose row %d is %d, and a key is 0 to %d",
		ymxs.TargetName(target), at, value, last)
}

// runs lists what is wrong with the source of a start on the target, the
// target the timer keeps after its row, read through the parts kept for the
// registers of that target: the table of the source, its widths, its values
// below 0; where its rows have the values the target writes, values above
// the register's most through the identity and keys above the last key of
// a transformation, then values mapped through a transformation above the
// register's most; then its cut (SPEC.md 1.12 item 2.4.2.4).
func runs(tune ymxs.Tune, start ymxs.Start, target ymxs.Target, kept ymxs.Kept) []string {
	source, ok := ymxs.SourceAt(tune, start.Source)
	copies := !ok
	var said []string
	fits := true
	if ok {
		said = append(said, table(len(source.Table.Rows), source.Table.Repeat,
			"the source")...)
		lines := widthsOn(source, target)
		said = append(said, lines...)
		fits = len(lines) == 0
		said = append(said, below(source)...)
	}
	if fits {
		mosts := ymxs.TargetMosts(target)
		parts := kept.PartsOf(target)
		rows := reads(tune, start.Source, target)
		for _, row := range rows {
			for i, value := range row.values {
				if value < 0 && copies {
					continue
				}
				if transformation, ok := through(tune, parts[i]); ok {
					if last, sized := ymxs.LastKey(transformation); sized && value > last {
						said = append(said, key(target, copies, row.at, i, value, last))
					}
				} else if parts[i] == ymxs.Identity && value > mosts[i] {
					said = append(said, fmt.Sprintf("a source on %s whose row %d is %d, and"+
						" the target is 0 to %d", ymxs.TargetName(target), row.at, value,
						mosts[i]))
				}
			}
		}
		said = append(said, mapped(tune, target, copies, rows, parts, false)...)
	}
	return append(said, cutOf(ymxs.StartCut(tune, start), ymxs.SizeOf(tune, start.Source))...)
}

// mapped lists mapped values above their target register limits, in
// source-row and value order, parts the part of each register of the
// target. Skip lookups with an invalid entry count, key or selected entry,
// and parts outside the transformations of the tune (SPEC.md 1.12).
//
// For the mapping of a change, also check identity values and report keys
// outside the lookup table here. A start checks those before this pass.
func mapped(tune ymxs.Tune, target ymxs.Target, copies bool, rows []read, parts []int,
	change bool) []string {
	var said []string
	mosts := ymxs.TargetMosts(target)
	for _, row := range rows {
		for i, value := range row.values {
			if value < 0 && copies {
				continue
			}
			var written int
			if transformation, ok := through(tune, parts[i]); ok {
				last, sized := ymxs.LastKey(transformation)
				if !sized || value < 0 {
					continue
				}
				if value > last {
					if change {
						said = append(said, key(target, copies, row.at, i, value, last))
					}
					continue
				}
				written = transformation.Entries[value]
				if written < 0 || written > ymxs.MostEntry {
					continue
				}
			} else if change && parts[i] == ymxs.Identity {
				written = value
			} else {
				continue
			}
			if written <= mosts[i] {
				continue
			}
			if copies {
				said = append(said, fmt.Sprintf("row %d sets %s to %d, which maps to %d on"+
					" %s, and the target is 0 to %d", row.at, ymxs.TargetRegisters(target)[i],
					value, written, ymxs.TargetName(target), mosts[i]))
			} else {
				said = append(said, fmt.Sprintf("value %d of row %d maps to %d on %s, and the"+
					" target is 0 to %d", i, row.at, written, ymxs.TargetName(target), mosts[i]))
			}
		}
	}
	return said
}

// changes is the starts of a tune that the mappings and the cuts of its
// changes are read against, the starts on a timer read at the first change on
// it with a mapping or a cut. A timer without one has its starts left
// unread. kept is the values each timer keeps after each row.
type changes struct {
	tune   ymxs.Tune
	kept   []map[ymxs.Timer]ymxs.Kept
	timers map[ymxs.Timer]*started
}

// on is the starts on the timer, read in one pass over the rows at the first
// call for it.
func (r *changes) on(timer ymxs.Timer, w *work) *started {
	if on, read := r.timers[timer]; read {
		return on
	}
	if r.timers == nil {
		r.timers = map[ymxs.Timer]*started{}
	}
	on := &started{tune: r.tune, mappings: map[string][]string{},
		cuts: map[ymxs.Cut][]string{}}
	for at, row := range ymxs.Rows(r.tune) {
		w.rows++
		if start, ok := row.Operations[timer].(ymxs.Start); ok {
			w.starts++
			on.add(at, start, r.kept[at][timer])
		}
	}
	r.timers[timer] = on
	return on
}

// begun is one start a change is read against: its row, its source, the
// target and the parts the timer keeps after its row, and whether the rows
// of its source have the values its target writes.
type begun struct {
	row    int
	source int
	target ymxs.Target
	kept   ymxs.Kept
	fits   bool
}

// started is the starts on one timer of a tune, read once for every change
// on it with a mapping or a cut: each start whose source the tune has and
// whose timer keeps a target after its row, in row order. mappings maps the
// key of each mapping read against them to its lines, and cuts each cut.
type started struct {
	tune     ymxs.Tune
	begun    []begun
	mappings map[string][]string
	cuts     map[ymxs.Cut][]string
}

// add reads a start at row at, kept the values its timer keeps after the
// row. A start of a source outside the tune, or of no target, is left out:
// a check reads no source of it (SPEC.md 1.12).
func (s *started) add(at int, start ymxs.Start, kept ymxs.Kept) {
	if !ymxs.Selects(s.tune, start.Source) || kept.Target == nil {
		return
	}
	source, ok := ymxs.SourceAt(s.tune, start.Source)
	s.begun = append(s.begun, begun{row: at, source: start.Source, target: kept.Target,
		kept: kept, fits: !ok || len(widthsOn(source, kept.Target)) == 0})
}

// ofCut lists what is wrong with a change of the cut to the cut on this
// timer: a first row below 0, a last row below the first, then for each
// source a start on the timer runs, in first-start order, the first row and
// the last row outside its rows, prefixed with "start of row S: " (SPEC.md
// 1.12). A source of no rows has those lines left out. Equal cuts have equal
// lines, so each is read once.
func (s *started) ofCut(cut ymxs.Cut) []string {
	if said, ok := s.cuts[cut]; ok {
		return said
	}
	said := append(begins(cut), ordered(cut)...)
	read := map[int]bool{}
	for _, one := range s.begun {
		if read[one.source] {
			continue
		}
		read[one.source] = true
		// copy from frame is a source of one row (SPEC.md 3.8.4)
		rows := ymxs.SizeOf(s.tune, one.source)
		if rows == 0 {
			continue
		}
		for _, line := range within(cut, rows) {
			said = append(said, fmt.Sprintf("start of row %d: ", one.row)+line)
		}
	}
	s.cuts[cut] = said
	return said
}

// ofMapping lists what is wrong with a change of the mapping to the mapping
// on this timer. Equal mappings have equal lines, so each is read once.
func (s *started) ofMapping(mapping map[ymxs.Register]int, w *work) []string {
	key := keyOf(mapping)
	if said, ok := s.mappings[key]; ok {
		return said
	}
	said := s.read(mapping, w)
	s.mappings[key] = said
	return said
}

// read checks the mapping against every start on the timer, including
// earlier and later starts: each start's source on the target its timer
// keeps after its row, through the part of the mapping for each register
// of the target it lists and the part the timer keeps at that start for the
// others. A source, a target and parts are read once, at their first start
// in row order, its errors prefixed "start of row S: ", keys and mapped
// values in source-row and value order (SPEC.md 1.12). A start whose source
// has other values a row than its target writes is left out.
func (s *started) read(mapping map[ymxs.Register]int, w *work) []string {
	var said []string
	seen := map[string]bool{}
	for _, one := range s.begun {
		if !one.fits {
			continue
		}
		registers := ymxs.TargetRegisters(one.target)
		parts := make([]int, len(registers))
		for at, register := range registers {
			if part, ok := mapping[register]; ok {
				parts[at] = part
			} else {
				parts[at] = one.kept.Part(register)
			}
		}
		key := fmt.Sprint(one.source, ymxs.TargetNumber(one.target), parts)
		if seen[key] {
			continue
		}
		seen[key] = true
		rows := reads(s.tune, one.source, one.target)
		w.sources += len(rows)
		for _, line := range mapped(s.tune, one.target, one.source == ymxs.Frame, rows, parts,
			true) {
			said = append(said, fmt.Sprintf("start of row %d: ", one.row)+line)
		}
	}
	return said
}

// keyOf is the key of a mapping: its parts in register order. Two mappings
// have one key where they list the same registers, each through the same
// part.
func keyOf(mapping map[ymxs.Register]int) string {
	var b []byte
	for _, one := range ymxs.Ordered(mapping) {
		b = strconv.AppendInt(b, int64(one.Register), 10)
		b = append(b, ':')
		b = strconv.AppendInt(b, int64(one.Value), 10)
		b = append(b, ';')
	}
	return string(b)
}

// rate reads what a rate must satisfy: a 68000 services the ticks it comes
// to. The count is read first, since a count outside the register makes no
// rate.
func rate(prescaler ymxs.Prescaler, at int) []string {
	if at < 0 || at > ymxs.MostCount {
		return nil
	}
	ticks := ymxs.Rate(prescaler, at)
	if ticks > ymxs.MostTicks {
		return []string{fmt.Sprintf("a rate of %d ticks a second: a 68000 at %d MHz"+
			" enters an interrupt and leaves it in %d cycles, so %d a second is every"+
			" cycle it has", ticks, ymxs.CpuClock/1000000, ymxs.TickCycles,
			ymxs.MostTicks)}
	}
	return nil
}

func count(at int) []string {
	if at < 0 || at > ymxs.MostCount {
		return []string{fmt.Sprintf("a count of %d: a timer's data register is a"+
			" byte, 0 to %d, and 0 counts %d", at, ymxs.MostCount, ymxs.ZeroCounts)}
	}
	return nil
}

// TooManyRows is the line of a tune of rows rows, more than a tune has
// (SPEC.md 1.11). A reader reports it before it builds the rows (json.md
// 8.1, csv.md 5.1).
func TooManyRows(rows int) string {
	return fmt.Sprintf("the tune has %d rows, and a tune has 1 to %d", rows, ymxs.MostRows)
}

func table(rows int, repeat func() (int, bool), what string) []string {
	var said []string
	if rows == 0 {
		said = append(said, what+" has no rows: a clock reads one")
	}
	if rows > ymxs.MostRows {
		said = append(said, TooManyRows(rows))
	}
	if at, repeats := repeat(); repeats && (at < 0 || at >= rows) {
		said = append(said, fmt.Sprintf("%s has %d rows and repeats to row %d",
			what, rows, at))
	}
	return said
}

// MustMulti is the multi itself, where the check finds no fault, and
// otherwise an error reporting everything that is.
func MustMulti(multi ymxs.Multi) (ymxs.Multi, error) {
	if said := Multi(multi); len(said) > 0 {
		return multi, errors.New(strings.Join(said, "\n"))
	}
	return multi, nil
}

// MustTune is the tune itself, where the check finds no fault, and
// otherwise an error reporting everything that is.
func MustTune(tune ymxs.Tune) (ymxs.Tune, error) {
	if said := Tune(tune); len(said) > 0 {
		return tune, errors.New(strings.Join(said, "\n"))
	}
	return tune, nil
}

// ------------------------------------------------------- SPEC.md 6

// effect is the effect of a start: the start, with the values the timer
// keeps after its row, the target among them, and the cut of the start,
// fixed at its row (SPEC.md 1.7). A pending start keeps these while a change
// sets the running effect.
type effect struct {
	start ymxs.Start
	kept  ymxs.Kept
	cut   ymxs.Cut
}

func (e effect) target() ymxs.Target {
	return e.kept.Target
}

// copies is whether the source of the effect is copy from frame.
func (e effect) copies() bool {
	return e.start.Source == ymxs.Frame
}

// running records one timer's run: the effect, the row it begins on, the
// row its source ends on, and the rows that set the target's register while
// it ran. begun is set where the effect begins at a row reckoned for the end
// of the one before it, a deferred start's.
type running struct {
	effect     effect
	from       int
	until      int
	begun      bool
	first      int
	last       int
	collisions int
}

func (r *running) target() ymxs.Target {
	return r.effect.target()
}

// reckoned is whether a reading of this run rests on the reckoning: its end
// is reckoned, or its first row is (SPEC.md 6.3).
func (r *running) reckoned() bool {
	return r.until != math.MaxInt32 || r.begun
}

// Writing reads the rules of SPEC.md 6 across the tune's rows. A tune that
// breaks one of them plays, but not as written.
//
// Every rule is read here (SPEC.md 6.3). A change neither ends a run nor
// begins one: its mapping changes the values written, and the registers
// an effect runs on are those of its target (SPEC.md 6.2).
//
// A source that plays once has a start in the rows and no end, so its
// duration is reckoned from its rate (ymxs.Frames). Every reading resting
// on that reckoning is reported as such.
func Writing(tune ymxs.Tune) []string {
	w := &writing{tune: tune,
		running: map[ymxs.Timer]*running{},
		pending: map[ymxs.Timer]effect{},
		kept:    map[ymxs.Timer]ymxs.Kept{}}
	return w.run()
}

// writing is a walk over a tune's rows, with what each timer runs at every
// row and the values each timer keeps.
type writing struct {
	tune    ymxs.Tune
	said    []string
	running map[ymxs.Timer]*running
	pending map[ymxs.Timer]effect
	kept    map[ymxs.Timer]ymxs.Kept
	set     map[ymxs.Register]bool // the registers the rows before set, for rule 4
}

func (w *writing) run() []string {
	w.set = map[ymxs.Register]bool{}
	for at, row := range w.tune.Table.Rows {
		w.begin(at)
		// The operations come first, in the order a frame performs them.
		for _, one := range ymxs.Operations(row) {
			w.kept[one.Timer] = w.kept[one.Timer].After(one.Operation)
			w.operation(at, one.Timer, one.Operation, row)
		}
		w.registers(at, row)
		w.syncs(at, row)
		w.restores(row)
		for register := range row.Registers {
			w.set[register] = true
		}
	}
	for _, timer := range ymxs.Timers {
		if runs, on := w.running[timer]; on {
			w.collided(timer, runs)
		}
	}
	w.wrap()
	return w.said
}

// begin starts each pending start at the row the effect before it has run
// out by, ahead of the row's operations (SPEC.md 6.3 step 1).
func (w *writing) begin(at int) {
	for _, timer := range ymxs.Timers {
		pending, on := w.pending[timer]
		if !on {
			continue
		}
		if _, runs := w.runs(timer, at); runs {
			continue
		}
		delete(w.pending, timer)
		w.starts(at, timer, pending, true)
	}
}

// repeats is whether this is the row the tune repeats to, where a writer
// stops every effect so that the wrap resumes from a known setting.
func (w *writing) repeats(at int) bool {
	to, on := w.tune.Table.Repeat()
	return on && to == at
}

// shared reads rule 2: where two timers write one register, the writer
// fixes the order. The rule is the writer's to settle, and the row where
// the second starts is where it arises.
func (w *writing) shared(at int, timer ymxs.Timer, target ymxs.Target, begun bool) {
	registers := written(target)
	for _, one := range ymxs.Timers {
		runs, on := w.running[one]
		if one == timer || !on || at >= runs.until {
			continue
		}
		for _, register := range registers {
			if !has(written(runs.target()), register) {
				continue
			}
			w.say(at, timer, fmt.Sprintf("starts on %s, where Timer %s runs: rule 2"+
				" leaves the order of two timers writing one register to the writer",
				register, one), runs.reckoned() || begun)
			break
		}
	}
}

// wrap reads rule 1 at the wrap: an effect running when the last row has
// played runs on through the row the tune repeats to, which no row of the
// next pass started.
func (w *writing) wrap() {
	to, on := w.tune.Table.Repeat()
	if !on {
		return
	}
	last := len(w.tune.Table.Rows) - 1
	for _, timer := range ymxs.Timers {
		runs, running := w.running[timer]
		if !running || last >= runs.until {
			continue
		}
		// copy from frame reads the rows, which rule 1(e) excludes
		if runs.effect.copies() {
			continue
		}
		// a change at the repeat row with no prescaler, no count and
		// timerReset clear leaves the effect running from the pass before, as a
		// row that leaves the timer alone does; one with any of them writes the
		// timer, as a start and a stop do (rule 1(d))
		set := false
		for _, one := range ymxs.Operations(w.tune.Table.Rows[to]) {
			change, changes := one.Operation.(ymxs.Change)
			if one.Timer == timer && !(changes && change.Prescaler == nil &&
				change.Count == nil && !change.TimerReset) {
				set = true
			}
		}
		if set {
			continue
		}
		said := fmt.Sprintf("the tune repeats to row %d, and Timer %s runs on %s when its"+
			" last row has played: the wrap resumes with the timer running from the pass"+
			" before", to, timer, written(runs.target())[0])
		if runs.reckoned() {
			said += reckoned
		}
		w.said = append(w.said, said)
	}
}

// collided is one run of an effect, with the rows that set its register
// reported as one line.
func (w *writing) collided(timer ymxs.Timer, runs *running) {
	if runs.collisions == 0 {
		return
	}
	register := written(runs.target())[0]
	if runs.collisions == 1 {
		w.say(runs.first, timer, fmt.Sprintf("runs on %s, and this row sets it", register),
			runs.reckoned())
		runs.collisions = 0
		return
	}
	said := fmt.Sprintf("rows %d to %d: Timer %s runs on %s from row %d, and %d of them"+
		" set it", runs.first, runs.last, timer, register, runs.from, runs.collisions)
	if runs.reckoned() {
		said += reckoned
	}
	w.said = append(w.said, said)
	runs.collisions = 0
}

// operation reads one operation, in the order a frame performs them. A
// change leaves the effect, its run and a pending start as they were
// (SPEC.md 6.3 step 2). A start of a source outside the tune, or of no
// target, is an error of the structure, and the walk leaves it out.
func (w *writing) operation(at int, timer ymxs.Timer, operation ymxs.Operation,
	row ymxs.Row) {
	switch o := operation.(type) {
	case ymxs.Start:
		after := w.kept[timer]
		if !ymxs.Selects(w.tune, o.Source) || after.Target == nil {
			return
		}
		started := effect{start: o, kept: after, cut: ymxs.StartCut(w.tune, o)}
		w.frame(at, timer, started, row)
		if runs, on := w.runs(timer, at); o.Deferred && on {
			// the effect plays its source once from here, and the start
			// follows it
			runs.until = min(runs.until, w.until(at, runs.effect, false))
			w.pending[timer] = started
			return
		}
		delete(w.pending, timer)
		w.starts(at, timer, started, false)
	case ymxs.Stop:
		delete(w.pending, timer)
		runs, on := w.running[timer]
		delete(w.running, timer)
		// A stop of a source that has run out by the reckoning is within
		// rule 3 (3(b)), and the row a tune repeats to stops every effect
		// so that the wrap resumes from a known setting. Neither is a
		// slip. A stop where this timer has run no source is one.
		if !on && !w.repeats(at) {
			w.say(at, timer, "stops an effect this timer has not started", false)
		}
		if on {
			w.collided(timer, runs)
		}
	}
}

// restores stops each timer the row restores after the registers of its
// row, and discards the start pending on it (SPEC.md 4.7): the effect has
// run at step 4 of the frame, and ends after it.
func (w *writing) restores(row ymxs.Row) {
	for _, timer := range ymxs.Timers {
		if !row.Restores[timer] {
			continue
		}
		delete(w.pending, timer)
		runs, on := w.running[timer]
		delete(w.running, timer)
		if on {
			w.collided(timer, runs)
		}
	}
}

// starts puts the effect of a start in the model from this row, replacing
// the one before it; begun where a pending start begins at a reckoned row.
func (w *writing) starts(at int, timer ymxs.Timer, started effect, begun bool) {
	w.shared(at, timer, started.target(), begun)
	if before, on := w.running[timer]; on {
		w.collided(timer, before)
	}
	w.running[timer] = &running{effect: started, from: at,
		until: w.until(at, started, true), begun: begun, first: -1, last: -1}
}

// frame reads rule 4: a start of copy from frame follows a row that sets
// each register its target writes, this row or one before it. Before the
// first such row the frame value of a register is 0 (SPEC.md 3.8.1).
func (w *writing) frame(at int, timer ymxs.Timer, started effect, row ymxs.Row) {
	if !started.copies() {
		return
	}
	for _, register := range written(started.target()) {
		if _, set := row.Registers[register]; set || w.set[register] {
			continue
		}
		w.say(at, timer, fmt.Sprintf("starts copy from frame on %s before a row sets %s:"+
			" its frame value is 0", ymxs.TargetName(started.target()), register), false)
	}
}

// registers reads rule 1: while an effect runs on a register, a row does
// not set that register. The rows set the registers of copy from frame,
// which rule 1(e) excludes.
func (w *writing) registers(at int, row ymxs.Row) {
	for _, timer := range ymxs.Timers {
		runs, on := w.running[timer]
		if !on || at >= runs.until {
			continue
		}
		if runs.effect.copies() {
			continue
		}
		hit := false
		for _, register := range written(runs.target()) {
			if register == ymxs.R13 {
				continue
			}
			if _, set := row.Registers[register]; set {
				hit = true
				break
			}
		}
		if !hit {
			continue
		}
		if runs.first < 0 {
			runs.first = at
		}
		runs.last = at
		runs.collisions++
	}
}

// syncs reads rule 1(f): a row that syncs a voice while an effect runs on
// a register of the voice's period at step 4, copy from frame included,
// leaves that sync to the effect (SPEC.md 3.9.3). The effect runs on a
// target of any kind that writes the period, a tone target and a voice
// target with Sync set among them.
func (w *writing) syncs(at int, row ymxs.Row) {
	for _, voice := range ymxs.Voices {
		if !row.Syncs[voice] {
			continue
		}
		period := []ymxs.Register{ymxs.Fine(voice), ymxs.Coarse(voice)}
		for _, timer := range ymxs.Timers {
			runs, on := w.runs(timer, at)
			if !on {
				continue
			}
			for _, register := range written(runs.target()) {
				if has(period, register) {
					w.say(at, timer, fmt.Sprintf("runs on %s, and this row syncs voice %s:"+
						" the frame leaves the sync to the effect", register, voice),
						runs.reckoned())
					break
				}
			}
		}
	}
}

func (w *writing) runs(timer ymxs.Timer, at int) (*running, bool) {
	runs, on := w.running[timer]
	if on && at < runs.until {
		return runs, true
	}
	return nil, false
}

// reckoned records what a reading rests on where the source is one that plays
// once: its end is reckoned from its rate rather than read off a row.
const reckoned = ", which rests on how long a source that plays once runs, reckoned" +
	" from its rate"

// until is the row the source of the effect ends on from row at, or no row
// where it repeats, as copy from frame does, and where repeating is set; a
// source that plays once is reckoned at the prescaler and the count of the
// effect (SPEC.md 6.4). A structure without either is outside the check,
// and its source runs on.
func (w *writing) until(at int, of effect, repeating bool) int {
	if repeating && ymxs.RepeatsOf(w.tune, of.start.Source) || of.kept.Prescaler == nil ||
		of.kept.Count == nil {
		return math.MaxInt32
	}
	return at + ymxs.Frames(ymxs.CutSize(of.cut), *of.kept.Prescaler, *of.kept.Count,
		w.tune.Rate)
}

// written is the registers a target writes, value i of a row to register
// i (ymxs.TargetRegisters).
func written(target ymxs.Target) []ymxs.Register {
	return ymxs.TargetRegisters(target)
}

// has is whether the registers have that one in them.
func has(registers []ymxs.Register, one ymxs.Register) bool {
	for _, register := range registers {
		if register == one {
			return true
		}
	}
	return false
}

func (w *writing) say(at int, timer ymxs.Timer, what string, rests bool) {
	said := ""
	if rests {
		said = reckoned
	}
	w.said = append(w.said, fmt.Sprintf("row %d: Timer %s %s%s", at, timer, what, said))
}
