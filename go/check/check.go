// Package check validates YMXS structures and writer rules.
//
// Tune checks transformations, sources, operations and register values,
// reporting every error in SPEC.md 1.12 order. Optional lookups require
// valid entry counts, keys and mapped register values. The mapping and the
// cut of a change are checked against every start on its timer, including
// earlier and later starts. Tune reads the starts on a timer once, at the
// first change on it with a mapping or a cut, and each mapping and each cut
// of a change once a timer. The values a timer keeps are read in row order
// from row 0 (SPEC.md 1.7).
//
// Row and Operation lack tune context and leave the checks of the mapping
// and the cut of a change to Tune, Mapping or Cut. Writing separately
// reports breaches of the writer rules in SPEC.md 6. Form-specific parsing
// belongs to the text and csv packages.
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
// the tune read for starts, the starts read into the targets and the
// connections of their timers, the source rows read for the key of a
// connection, the connections compared by ymxs.SourceEqual, and the source
// rows read through the mapping of a change.
type work struct {
	rows     int
	starts   int
	keyed    int
	compared int
	sources  int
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
	for at, transformation := range ymxs.Transformations(tune) {
		for _, one := range Transformation(transformation) {
			said = append(said, fmt.Sprintf("transformation %d, %s: %s", at+1,
				ymxs.Reported(transformation.Name), one))
		}
	}
	// the mapping and the cut of a change are read against every start on
	// its timer, at any row; the values a timer keeps are read in row order
	// from row 0 (SPEC.md 1.11)
	starts := &changes{tune: tune}
	kept := ymxs.KeptAfter(tune.Table.Rows)
	for at, row := range tune.Table.Rows {
		for _, one := range rowOf(starts, row, kept[at], w) {
			said = append(said, fmt.Sprintf("row %d: %s", at, one))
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

// Row checks one row without tune context: each timer keeps the values its
// operation in the row sets on ymxs.KeptNone. It cannot validate the
// mapping or the cut of a change against the starts on its timer; call Tune
// for those checks.
func Row(row ymxs.Row) []string {
	return rowOf(&changes{}, row, ymxs.KeptAfter([]ymxs.Row{row})[0], &work{})
}

// rowOf lists what is wrong with a row of the tune: the registers, each
// timer with a start or a change, A to D, then the sync lengths, A to C.
// kept is the values each timer keeps after the row, and the mapping and the
// cut of a change are read against the starts on its timer in the tune of
// starts.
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
		if steps := ymxs.Steps(row, voice); steps < 1 || steps > ymxs.MostSteps {
			said = append(said, fmt.Sprintf("a sync length of %d for voice %s: a sync is 1"+
				" to %d steps", steps, voice, ymxs.MostSteps))
		}
	}
	return said
}

// Operation checks one operation without tune context: its timer keeps the
// values the operation sets on ymxs.KeptNone. It cannot validate the mapping
// or the cut of a change against the starts on its timer, nor copy from
// frame against the values the rows set; call Tune, Mapping or Cut for those
// checks.
func Operation(effect ymxs.Operation) []string {
	return operationIn(&changes{}, ymxs.TimerA, effect, ymxs.KeptNone.After(effect),
		&work{})
}

// operationIn lists what is wrong with one row's operation on the effect of
// the timer, in the order of SPEC.md 1.12 item 2.4.2. kept is the values the
// timer keeps after the row: their prescaler and their count are the rate of
// a start, and of a change with a prescaler or a count, and their mapping
// the mapping of a start. The mapping and the cut of a change are read
// against the starts on its timer in the tune of starts, whose rows copy from
// frame reads (SPEC.md 3.8.4).
func operationIn(starts *changes, timer ymxs.Timer, effect ymxs.Operation, kept ymxs.Kept,
	w *work) []string {
	switch e := effect.(type) {
	case ymxs.Start:
		var said []string
		if kept.Prescaler == nil {
			said = append(said, "a start of no prescaler, and this timer keeps none")
		}
		if kept.Count == nil {
			said = append(said, "a start of no count, and this timer keeps none")
		}
		said = append(said, rated(e.Change, kept)...)
		said = append(said, runs(e, kept.Mapping, starts.tune.Table.Rows)...)
		return append(said, cutOf(ymxs.StartCut(e), ymxs.ConnectionSize(e.Connection))...)
	case ymxs.Change:
		var said []string
		if e.Prescaler == nil && e.Count == nil && e.Mapping == nil && e.Cut == nil &&
			!e.TimerReset && !e.PlaceReset {
			said = append(said, "a change of no field and no reset: a change sets one at"+
				" least")
		}
		// a change of the mapping or the cut alone leaves the rate as it was,
		// and its line is the line of the row that set it
		if e.Prescaler != nil || e.Count != nil {
			said = append(said, rated(e, kept)...)
		}
		if e.Mapping != nil {
			said = append(said, starts.on(timer, w).ofMapping(*e.Mapping, w)...)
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

// Source checks the source table and negative values. Register limits
// and lookup-key limits depend on a start's target and mapping; use
// Tune for those checks.
func Source(source ymxs.Source) []string {
	rows := ymxs.SourceRows(source)
	said := table(len(rows.Rows), rows.Repeat, "the source")
	for at, row := range rows.Rows {
		for _, value := range row {
			if value < 0 {
				said = append(said, fmt.Sprintf("row %d is %d, and a register is 0 upward",
					at, value))
			}
		}
	}
	return said
}

// runs validates the source of the start, then the part count of the
// mapping, the mapping the timer keeps after the row of the start. With a
// valid part count, it checks identity values against register limits and
// lookup keys against transformation lengths, then checks selected entries
// against register limits. Invalid transformation lengths and entries are
// reported separately (SPEC.md 1.12).
func runs(start ymxs.Start, mapping ymxs.Mapping, tune []ymxs.Row) []string {
	target := ymxs.ConnectionTarget(start.Connection)
	source := ymxs.ConnectionSource(start.Connection)
	named := ymxs.TargetName(target)
	var said []string
	if source != nil {
		said = Source(source)
	}
	if reads := ymxs.TargetColumns(target); len(mapping.Parts) != 0 &&
		len(mapping.Parts) != reads {
		return append(said, fmt.Sprintf("a mapping of %d parts on %s, which reads %d",
			len(mapping.Parts), named, reads))
	}
	mosts := ymxs.TargetMosts(target)
	rows, numbers := rowsOf(start.Connection, tune)
	for at, row := range rows {
		for i, most := range mosts {
			part := ymxs.PartAt(mapping, i)
			if _, identity := part.(ymxs.Identity); identity {
				if row[i] > most {
					said = append(said, fmt.Sprintf("a source on %s whose row %d is %d,"+
						" and the target is 0 to %d", named, at, row[i], most))
				}
			} else if last, above := aboveKeys(part, row[i]); above {
				said = append(said, keyedOf(target, numbers, at, i, row[i], last))
			}
		}
	}
	for at, row := range rows {
		for i, most := range mosts {
			part := ymxs.PartAt(mapping, i)
			if _, identity := part.(ymxs.Identity); identity {
				continue
			}
			if written, read := ymxs.Through(part, row[i]); read && written > most {
				said = append(said, mappedOf(target, numbers, at, i, row[i], written, most))
			}
		}
	}
	return said
}

// rowsOf is the rows a check reads of the source of the connection, and
// nil numbers: each row of its table. Of copy from frame they are each row
// of the tune that sets a register of the target to a value 0 to its most,
// value i -1 where the row leaves register i unset or sets it outside that,
// and numbers the number of each such row in the tune (SPEC.md 3.8.4). A
// value of -1 is under every most and every last key, and Through reads
// none.
func rowsOf(connection ymxs.Connection, tune []ymxs.Row) ([][]int, []int) {
	copies, ok := connection.(ymxs.CopyFromFrame)
	if !ok {
		return ymxs.SourceRows(ymxs.ConnectionSource(connection)).Rows, nil
	}
	registers := ymxs.TargetRegisters(copies.Target)
	var rows [][]int
	var numbers []int
	for at, row := range tune {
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
			rows = append(rows, values)
			numbers = append(numbers, at)
		}
	}
	return rows, numbers
}

// keyedOf is the line of value i of row at of the rows rowsOf reads, above
// the last key of its transformation: keyed for a source, and for copy
// from frame, where numbers is set, the row of the tune that sets register
// i of the target to it (SPEC.md 3.8.4).
func keyedOf(target ymxs.Target, numbers []int, at, i, value, last int) string {
	if numbers == nil {
		return keyed(at, value, ymxs.TargetName(target), last)
	}
	return fmt.Sprintf("row %d sets %s to %d, which copy from frame on %s reads, and a key"+
		" is 0 to %d", numbers[at], ymxs.TargetRegisters(target)[i], value,
		ymxs.TargetName(target), last)
}

// mappedOf is the line of value i of row at of the rows rowsOf reads,
// written through a mapping above the most of register i of the target:
// mapped for a source, and for copy from frame the row of the tune that
// sets the register (SPEC.md 3.8.4).
func mappedOf(target ymxs.Target, numbers []int, at, i, value, written, most int) string {
	if numbers == nil {
		return mapped(i, at, written, ymxs.TargetName(target), most)
	}
	return fmt.Sprintf("row %d sets %s to %d, which maps to %d on %s, and the target is 0"+
		" to %d", numbers[at], ymxs.TargetRegisters(target)[i], value, written,
		ymxs.TargetName(target), most)
}

// Mapping checks a change of the mapping on the timer against every start on
// it, including earlier and later starts. First report incorrect part
// counts once per target. Then check each distinct target/source
// connection in first-start order, prefixing its errors with "start of
// row S: ". Check keys and mapped register values in source-row and
// value order. Through skips lookups with invalid counts, keys or
// selected entries (SPEC.md 1.12).
func Mapping(tune ymxs.Tune, timer ymxs.Timer, mapping ymxs.Mapping) []string {
	w := &work{}
	return startsOn(tune, timer, w).ofMapping(mapping, w)
}

// Cut checks a change of the cut on the timer against the source of every
// start on it, including earlier and later starts: a last row below the
// first, then each distinct source in first-start order, its lines prefixed
// with "start of row S: " (SPEC.md 1.12).
func Cut(tune ymxs.Tune, timer ymxs.Timer, cut ymxs.Cut) []string {
	return startsOn(tune, timer, &work{}).ofCut(cut)
}

// changes is the starts of a tune that the mappings and the cuts of its
// changes are read against, the starts on a timer read at the first change on
// it with a mapping or a cut. A timer without one has its starts left
// unread. Copy from frame reads the rows of the tune.
type changes struct {
	tune   ymxs.Tune
	timers map[ymxs.Timer]*started
}

// on is the starts on the timer, read at the first call for it.
func (r *changes) on(timer ymxs.Timer, w *work) *started {
	if on, read := r.timers[timer]; read {
		return on
	}
	if r.timers == nil {
		r.timers = map[ymxs.Timer]*started{}
	}
	on := startsOn(r.tune, timer, w)
	r.timers[timer] = on
	return on
}

// started is the starts on one timer of a tune, read once for every change
// on it with a mapping or a cut: each target once, in first-start order, and
// each connection once, in first-start order with the row of its first
// start. mappings maps the key of each mapping read against them to its
// lines, and cuts each cut; sources is each source once, read at the first
// change of the cut.
type started struct {
	tune        []ymxs.Row
	targets     []ymxs.Target
	connections []connectedAt
	seen        map[ymxs.Target]bool
	connected   map[connectionKey][]int
	mappings    map[string][]string
	key         []byte
	sources     []sourcedAt
	cuts        map[ymxs.Cut][]string
}

// sourcedAt is a source and the row of its first start on a timer, the
// source nil for copy from frame.
type sourcedAt struct {
	row    int
	source ymxs.Source
}

// sourceKey is the name, the row count and a hash of the rows and the
// repeat row of a source. Two equal sources have one key.
type sourceKey struct {
	name string
	rows int
	hash uint64
}

// connectedAt is a connection and the row of its first start on a timer.
type connectedAt struct {
	row        int
	connection ymxs.Connection
}

// connectionKey is the target of a connection, and the name, the row count
// and a hash of the rows and the repeat row of its source. Two equal
// connections have one key. The connections of one key are compared by
// ymxs.SourceEqual, and two of one key differ only where the hash collides.
type connectionKey struct {
	target ymxs.Target
	name   string
	rows   int
	hash   uint64
}

// startsOn reads the starts on the timer in one pass over the rows of the
// tune.
func startsOn(tune ymxs.Tune, timer ymxs.Timer, w *work) *started {
	on := &started{tune: ymxs.Rows(tune), seen: map[ymxs.Target]bool{},
		connected: map[connectionKey][]int{}, mappings: map[string][]string{}}
	for at, row := range ymxs.Rows(tune) {
		w.rows++
		if start, ok := row.Operations[timer].(ymxs.Start); ok {
			w.starts++
			on.add(at, start.Connection, w)
		}
	}
	return on
}

// add reads the connection of a start at row at into the targets and the
// connections.
func (s *started) add(at int, connection ymxs.Connection, w *work) {
	target, source := ymxs.ConnectionTarget(connection), ymxs.ConnectionSource(connection)
	if !s.seen[target] {
		s.seen[target] = true
		s.targets = append(s.targets, target)
	}
	if source == nil {
		// copy from frame on a target is one connection
		key := connectionKey{target: target, rows: -1}
		if len(s.connected[key]) > 0 {
			return
		}
		s.connected[key] = []int{len(s.connections)}
		s.connections = append(s.connections, connectedAt{row: at, connection: connection})
		return
	}
	rows, hash := hashed(source)
	w.keyed += rows
	key := connectionKey{target: target, name: ymxs.SourceName(source), rows: rows,
		hash: hash}
	for _, before := range s.connected[key] {
		w.compared++
		if ymxs.SourceEqual(ymxs.ConnectionSource(s.connections[before].connection), source) {
			return
		}
	}
	s.connected[key] = append(s.connected[key], len(s.connections))
	s.connections = append(s.connections, connectedAt{row: at, connection: connection})
}

// ofMapping lists what is wrong with a change of the mapping to the mapping
// on this timer. Equal mappings have equal lines, so each is read once.
func (s *started) ofMapping(mapping ymxs.Mapping, w *work) []string {
	s.key = keyOf(s.key[:0], mapping)
	if said, ok := s.mappings[string(s.key)]; ok {
		return said
	}
	said := s.read(mapping, w)
	s.mappings[string(s.key)] = said
	return said
}

// ofCut lists what is wrong with a change of the cut to the cut on this
// timer: a last row below the first, then for each source a start on the
// timer connects, in first-start order, the first row and the last row
// outside its rows, prefixed with "start of row S: " (SPEC.md 1.12). A
// source of no rows has those lines left out. Equal cuts have equal lines,
// so each is read once.
func (s *started) ofCut(cut ymxs.Cut) []string {
	if said, ok := s.cuts[cut]; ok {
		return said
	}
	said := ordered(cut)
	for _, one := range s.sourcesOf() {
		// copy from frame is a source of one row (SPEC.md 3.8.4)
		rows := 1
		if one.source != nil {
			rows = ymxs.SourceSize(one.source)
		}
		if rows == 0 {
			continue
		}
		for _, line := range within(cut, rows) {
			said = append(said, fmt.Sprintf("start of row %d: ", one.row)+line)
		}
	}
	if s.cuts == nil {
		s.cuts = map[ymxs.Cut][]string{}
	}
	s.cuts[cut] = said
	return said
}

// sourcesOf is the source of each connection once, in first-start order
// with the row of its first start, read from the connections at the first
// call. The first connection of a source has the first start of it, since
// the connections are in first-start order.
func (s *started) sourcesOf() []sourcedAt {
	if s.sources != nil {
		return s.sources
	}
	s.sources = []sourcedAt{}
	seen := map[sourceKey][]int{}
	copies := false
	for _, one := range s.connections {
		source := ymxs.ConnectionSource(one.connection)
		if source == nil {
			if !copies {
				copies = true
				s.sources = append(s.sources, sourcedAt{row: one.row})
			}
			continue
		}
		rows, hash := hashed(source)
		key := sourceKey{name: ymxs.SourceName(source), rows: rows, hash: hash}
		fresh := true
		for _, before := range seen[key] {
			if ymxs.SourceEqual(s.sources[before].source, source) {
				fresh = false
				break
			}
		}
		if fresh {
			seen[key] = append(seen[key], len(s.sources))
			s.sources = append(s.sources, sourcedAt{row: one.row, source: source})
		}
	}
	return s.sources
}

// read checks the mapping against the starts: the part count once a
// target, then each connection, its lines prefixed with "start of row S: ".
func (s *started) read(mapping ymxs.Mapping, w *work) []string {
	parts := len(mapping.Parts)
	var said []string
	for _, target := range s.targets {
		if reads := ymxs.TargetColumns(target); parts != 0 && parts != reads {
			said = append(said, fmt.Sprintf("a mapping of %d parts on %s, which reads %d",
				parts, ymxs.TargetName(target), reads))
		}
	}
	for _, one := range s.connections {
		target := ymxs.ConnectionTarget(one.connection)
		if reads := ymxs.TargetColumns(target); parts != 0 && parts != reads {
			continue
		}
		mosts := ymxs.TargetMosts(target)
		from := fmt.Sprintf("start of row %d: ", one.row)
		rows, numbers := rowsOf(one.connection, s.tune)
		for at, row := range rows {
			w.sources++
			for i, most := range mosts {
				part := ymxs.PartAt(mapping, i)
				if last, above := aboveKeys(part, row[i]); above {
					said = append(said, from+keyedOf(target, numbers, at, i, row[i], last))
				} else if written, read := ymxs.Through(part, row[i]); read && written > most {
					said = append(said, from+mappedOf(target, numbers, at, i, row[i], written,
						most))
				}
			}
		}
	}
	return said
}

// keyOf appends the key of the mapping to buf. Two mappings have one key
// where they have as many parts, and each part of one is the part of the
// other at its place, a transformation by ymxs.TransformationEqual: the
// name and every entry. Any other part, nil among them, has the key n, and
// Through panics on it.
func keyOf(buf []byte, mapping ymxs.Mapping) []byte {
	for _, part := range mapping.Parts {
		switch p := part.(type) {
		case ymxs.Identity:
			buf = append(buf, 'i')
		case ymxs.Transformation:
			buf = append(buf, 't')
			buf = strconv.AppendInt(buf, int64(len(p.Name)), 10)
			buf = append(buf, ':')
			buf = append(buf, p.Name...)
			for _, entry := range p.Entries {
				buf = append(buf, ',')
				buf = strconv.AppendInt(buf, int64(entry), 10)
			}
		default:
			buf = append(buf, 'n')
		}
		buf = append(buf, ';')
	}
	return buf
}

// hashed is the row count of a source, and an FNV-1a hash of its values
// in row order and of its repeat row.
func hashed(source ymxs.Source) (int, uint64) {
	hash := uint64(14695981039346656037)
	mix := func(value int) {
		hash = (hash ^ uint64(value)) * 1099511628211
	}
	var rows, repeat int
	var repeats bool
	switch s := source.(type) {
	case ymxs.Single:
		for _, value := range s.Table.Rows {
			mix(value)
		}
		rows = len(s.Table.Rows)
		repeat, repeats = s.Table.Repeat()
	case ymxs.Pair:
		for _, row := range s.Table.Rows {
			mix(row.First)
			mix(row.Second)
		}
		rows = len(s.Table.Rows)
		repeat, repeats = s.Table.Repeat()
	case ymxs.Triple:
		for _, row := range s.Table.Rows {
			mix(row.First)
			mix(row.Second)
			mix(row.Third)
		}
		rows = len(s.Table.Rows)
		repeat, repeats = s.Table.Repeat()
	default:
		panic(fmt.Sprintf("no source %T", source))
	}
	mix(repeat)
	if repeats {
		mix(1)
	}
	return rows, hash
}

// aboveKeys is the last key K of the part, and whether the value is above
// it, where the part is a transformation of 1 to 256 entries (SPEC.md
// 3.6.5). The second result is false through the identity and through a
// transformation of another number of entries.
func aboveKeys(part ymxs.Part, value int) (int, bool) {
	transformation, ok := part.(ymxs.Transformation)
	if !ok {
		return 0, false
	}
	last, counted := ymxs.LastKey(transformation)
	return last, counted && value > last
}

// keyed is the line of row N of a source on a target, whose value V is
// above the last key K of the transformation it is read through.
func keyed(at, value int, target string, last int) string {
	return fmt.Sprintf("a source on %s whose row %d is %d, and a key is 0 to %d", target, at,
		value, last)
}

// mapped is the line of value i of row N of a source, written through a
// mapping as a value above the most of register i of its target.
func mapped(i, at, written int, target string, most int) string {
	return fmt.Sprintf("value %d of row %d maps to %d on %s, and the target is 0 to %d", i,
		at, written, target, most)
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

// Declared lists what is wrong with the sources a form declares beside the
// tune its rows make, or nil.
//
// A form numbers its sources and names them, where the structure reaches a
// source through the row that starts it (ymxs.Sources). So a form may
// declare one no row starts, which is dropped where the form is read.
//
// A name reaches a reader of the form and no more: an effect names
// its source by the number of the table it is in, in JSON and in CSV
// alike, so two sources under one name are told apart by those numbers
// and are no fault.
func Declared(declared []ymxs.Source, tune ymxs.Tune) []string {
	var said []string
	run := ymxs.Sources(tune)
	for at, one := range declared {
		found := false
		for _, and := range run {
			if ymxs.SourceEqual(one, and) {
				found = true
				break
			}
		}
		if !found {
			said = append(said, fmt.Sprintf("source %d, %s, is started by no row, and a"+
				" source a tune does not run is dropped where this form is read",
				at+1, ymxs.Reported(ymxs.SourceName(one))))
		}
	}
	return said
}

// Used reports declared transformations unused by any start or change,
// in declared order. Such declarations would be lost when the file is
// read, because the structure reaches a transformation only through an
// operation's mapping.
func Used(declared []ymxs.Transformation, tune ymxs.Tune) []string {
	var said []string
	used := ymxs.Transformations(tune)
	for at, one := range declared {
		found := false
		for _, and := range used {
			if ymxs.TransformationEqual(one, and) {
				found = true
				break
			}
		}
		if !found {
			said = append(said, fmt.Sprintf("transformation %d, %s, is used by no row, and"+
				" a transformation a tune does not map through is dropped where this form"+
				" is read", at+1, ymxs.Reported(one.Name)))
		}
	}
	return said
}

func count(at int) []string {
	if at < 0 || at > ymxs.MostCount {
		return []string{fmt.Sprintf("a count of %d: a timer's data register is a"+
			" byte, 0 to %d, and 0 counts %d", at, ymxs.MostCount, ymxs.ZeroCounts)}
	}
	return nil
}

func table(rows int, repeat func() (int, bool), what string) []string {
	var said []string
	if rows == 0 {
		said = append(said, what+" has no rows: a clock reads one")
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
// keeps after its row and the cut of the start, fixed at its row (SPEC.md
// 1.7). A pending start keeps these while a change sets the running effect.
type effect struct {
	start ymxs.Start
	kept  ymxs.Kept
	cut   ymxs.Cut
}

func (e effect) target() ymxs.Target {
	return ymxs.ConnectionTarget(e.start.Connection)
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

func (r *running) connection() ymxs.Connection {
	return r.effect.start.Connection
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
		if _, copies := runs.connection().(ymxs.CopyFromFrame); copies {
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
// (SPEC.md 6.3 step 2).
func (w *writing) operation(at int, timer ymxs.Timer, operation ymxs.Operation,
	row ymxs.Row) {
	switch o := operation.(type) {
	case ymxs.Start:
		w.frame(at, timer, o, row)
		started := effect{start: o, kept: w.kept[timer], cut: ymxs.StartCut(o)}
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
func (w *writing) frame(at int, timer ymxs.Timer, start ymxs.Start, row ymxs.Row) {
	copies, ok := start.Connection.(ymxs.CopyFromFrame)
	if !ok {
		return
	}
	for _, register := range written(copies.Target) {
		if _, set := row.Registers[register]; set || w.set[register] {
			continue
		}
		w.say(at, timer, fmt.Sprintf("starts copy from frame on %s before a row sets %s:"+
			" its frame value is 0", ymxs.TargetName(copies.Target), register), false)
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
		if _, copies := runs.connection().(ymxs.CopyFromFrame); copies {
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
// leaves that sync to the effect (SPEC.md 3.9).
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
	if repeating && ymxs.ConnectionRepeats(of.start.Connection) || of.kept.Prescaler == nil ||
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
